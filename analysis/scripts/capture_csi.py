#!/usr/bin/env python3
"""Capture raw CSI rows and receiver status from the ESP32 serial stream."""

import argparse
import csv
import json
import multiprocessing
import queue
import statistics
import sys
import threading
import time
from collections import deque
from datetime import datetime
from pathlib import Path
from typing import Dict, List, Optional, Sequence


FIXED_COLUMNS = [
    "timestamp_ms",
    "sample",
    "rssi_dbm",
    "csi_len",
    "first_word_invalid",
    "fw_seq",
    "channel",
    "src_mac",
]


def parse_data_line(line: str) -> Dict[str, object]:
    """Parse one data row and validate its dynamic CSI tail length."""
    try:
        fields = next(csv.reader([line], strict=True))
    except (csv.Error, StopIteration) as exc:
        raise ValueError("invalid CSV syntax") from exc

    if len(fields) < len(FIXED_COLUMNS):
        raise ValueError("fewer than eight fixed columns")

    try:
        timestamp_ms = int(fields[0])
        sample = int(fields[1])
        rssi_dbm = int(fields[2])
        csi_len = int(fields[3])
        first_word_invalid = int(fields[4])
        fw_seq = int(fields[5])
        channel = int(fields[6])
    except ValueError as exc:
        raise ValueError("non-integer fixed field") from exc

    if timestamp_ms < 0 or sample < 1 or csi_len < 1:
        raise ValueError("invalid timestamp, sample, or CSI length")
    if first_word_invalid not in (0, 1):
        raise ValueError("first_word_invalid must be 0 or 1")
    if len(fields) != len(FIXED_COLUMNS) + csi_len:
        raise ValueError(
            f"column count mismatch: csi_len={csi_len}, columns={len(fields)}"
        )

    try:
        csi_values = [int(value) for value in fields[len(FIXED_COLUMNS):]]
    except ValueError as exc:
        raise ValueError("non-integer CSI byte") from exc

    if any(value < -128 or value > 127 for value in csi_values):
        raise ValueError("CSI byte outside signed int8 range")

    return {
        "fields": fields,
        "timestamp_ms": timestamp_ms,
        "sample": sample,
        "rssi_dbm": rssi_dbm,
        "csi_len": csi_len,
        "first_word_invalid": first_word_invalid,
        "fw_seq": fw_seq,
        "channel": channel,
        "src_mac": fields[7],
        "csi_values": csi_values,
    }


def parse_status_line(line: str, prefix: str) -> Dict[str, str]:
    """Parse a #META, #EVENT, or #DIAG line of comma-separated key/value pairs."""
    try:
        fields = next(csv.reader([line], strict=True))
    except (csv.Error, StopIteration) as exc:
        raise ValueError("invalid status CSV syntax") from exc
    if not fields or fields[0] != prefix:
        raise ValueError(f"expected {prefix} prefix")

    result: Dict[str, str] = {}
    for field in fields[1:]:
        if "=" not in field:
            raise ValueError(f"invalid key/value field: {field}")
        key, value = field.split("=", 1)
        result[key] = value
    return result


def _percentile(values: Sequence[float], percentile: float) -> Optional[float]:
    if not values:
        return None
    ordered = sorted(values)
    position = (len(ordered) - 1) * percentile
    lower = int(position)
    upper = min(lower + 1, len(ordered) - 1)
    fraction = position - lower
    return ordered[lower] + (ordered[upper] - ordered[lower]) * fraction


def calculate_interval_statistics(timestamps_ms: Sequence[int]) -> Dict[str, object]:
    """Calculate effective rate and interval statistics from receiver timestamps."""
    return calculate_epoch_interval_statistics([timestamps_ms])


def calculate_epoch_interval_statistics(
    timestamp_epochs: Sequence[Sequence[int]],
) -> Dict[str, object]:
    """Calculate interval statistics without counting time across receiver reboots."""
    intervals = [
        current - previous
        for timestamps in timestamp_epochs
        for previous, current in zip(timestamps, timestamps[1:])
    ]
    elapsed_ms = sum(
        timestamps[-1] - timestamps[0]
        for timestamps in timestamp_epochs
        if len(timestamps) > 1
    )
    sample_count = sum(len(timestamps) for timestamps in timestamp_epochs)
    effective_hz = (
        len(intervals) * 1000.0 / elapsed_ms
        if elapsed_ms > 0
        else 0.0
    )
    return {
        "sample_count": sample_count,
        "effective_hz": effective_hz,
        "interval_median_ms": statistics.median(intervals) if intervals else None,
        "interval_p95_ms": _percentile(intervals, 0.95),
        "gaps_over_200_ms": sum(interval > 200 for interval in intervals),
        "gaps_over_500_ms": sum(interval > 500 for interval in intervals),
        "interval_count": len(intervals),
    }


def calculate_capture_summary(
    capture_id: str,
    timestamp_epochs: Sequence[Sequence[int]],
    duration_actual_s: float,
    disconnect_count: int,
    reboot_count: int,
    channel: object,
) -> Dict[str, object]:
    """Build the final operator-facing and metadata capture summary."""
    stats = calculate_epoch_interval_statistics(timestamp_epochs)
    return {
        "capture_id": capture_id,
        "row_count": stats["sample_count"],
        "effective_hz": stats["effective_hz"],
        "interval_p95_ms": stats["interval_p95_ms"],
        "gaps_over_500_ms": stats["gaps_over_500_ms"],
        "disconnect_count": disconnect_count,
        "reboot_count": reboot_count,
        "duration_actual_s": duration_actual_s,
        "channel": channel,
    }


class LivePlot:
    """Live diagnostic plots; raw CSI bytes are not interpreted as I/Q pairs."""

    def __init__(self, include_heatmap: bool = False) -> None:
        import matplotlib.pyplot as pyplot
        import numpy
        from matplotlib.collections import PolyCollection
        from matplotlib.patches import Patch

        self.pyplot = pyplot
        self.numpy = numpy
        self.include_heatmap = include_heatmap
        self.samples = deque()
        self.baseline_samples = []
        self.baseline_rssi: Optional[float] = None
        self.baseline_std: Optional[float] = None
        self.baseline_locked = False
        self.closed = False
        self.last_render_monotonic = 0.0
        self.last_heatmap_monotonic = 0.0
        self.last_axes_autoscale = 0.0
        self.last_parse_monotonic: Optional[float] = None
        self.last_display_lag_ms: Optional[float] = None
        self.background = None

        pyplot.ion()
        panel_count = 4 if include_heatmap else 3
        axes = pyplot.subplots(
            panel_count,
            1,
            figsize=(10, 8 if include_heatmap else 7),
            constrained_layout=True,
            gridspec_kw={
                "height_ratios": (1.0, 1.0, 0.8, 1.2)
                if include_heatmap
                else (1.0, 1.0, 0.8)
            },
        )
        self.figure, panel_axes = axes
        self.rssi_axis, self.proxy_axis, self.variation_axis = panel_axes[:3]
        self.rssi_raw_line, = self.rssi_axis.plot(
            [], [], color="#9ecae1", linewidth=0.8, alpha=0.65, label="RSSI mentah"
        )
        self.rssi_average_line, = self.rssi_axis.plot(
            [], [], color="#08519c", linewidth=2.2, label="Rata-rata kausal 0,25 s"
        )
        self.baseline_line = self.rssi_axis.axhline(
            0, color="#636363", linestyle="--", linewidth=1.2, label="Garis dasar 5 s"
        )
        self.baseline_line.set_visible(False)
        self.rssi_axis.legend(
            handles=[
                self.rssi_raw_line,
                self.rssi_average_line,
                self.baseline_line,
                Patch(
                    facecolor="#fb6a4a",
                    alpha=0.18,
                    label="perubahan sinyal",
                ),
            ],
            loc="upper right",
            fontsize=8,
            ncol=2,
        )
        self.change_shading = PolyCollection(
            [],
            facecolors="#fb6a4a",
            alpha=0.18,
            edgecolors="none",
            zorder=0.5,
        )
        self.rssi_axis.add_collection(self.change_shading)

        self.proxy_raw_line, = self.proxy_axis.plot(
            [], [], color="#fdae6b", linewidth=0.8, alpha=0.65, label="Proxy mentah"
        )
        self.proxy_average_line, = self.proxy_axis.plot(
            [], [], color="#d94801", linewidth=2.2, label="Rata-rata kausal 0,25 s"
        )
        self.proxy_axis.legend(loc="upper right", fontsize=8)
        self.variation_line, = self.variation_axis.plot(
            [], [], color="#238b45", linewidth=1.8
        )
        self.heatmap_axis = None
        self.heatmap = None
        if include_heatmap:
            self.heatmap_axis = panel_axes[3]
            self.heatmap = self.heatmap_axis.imshow(
                numpy.zeros((1, 1)),
                aspect="auto",
                origin="lower",
                interpolation="nearest",
                vmin=-128,
                vmax=127,
                extent=(0, 1, -0.5, 0.5),
            )
            self.figure.colorbar(
                self.heatmap, ax=self.heatmap_axis, label="Raw int8 byte"
            )
        self.rssi_axis.set_ylabel("RSSI (dBm)")
        self.rssi_axis.set_title("RSSI dan perubahan terhadap garis dasar")
        self.proxy_axis.set_ylabel("Mean |raw CSI byte|")
        self.proxy_axis.set_title(
            "CSI mean(|raw byte|) proxy — bukan amplitude subcarrier terverifikasi"
        )
        self.variation_axis.set_ylabel("Simpangan baku (dB)")
        self.variation_axis.set_title("Variasi sinyal: simpangan baku RSSI bergerak 1 s")
        self.variation_axis.set_xlabel("Time relative to latest sample (s)")
        if self.heatmap_axis is not None:
            self.heatmap_axis.set_ylabel("CSI byte index")
            self.heatmap_axis.set_xlabel("Time relative to latest sample (s)")
            self.heatmap_axis.set_title(
                "Raw CSI byte values (index is not a verified subcarrier)"
            )
            self.heatmap_axis.set_xlim(-10.0, 0.0)
        for axis in (self.rssi_axis, self.proxy_axis, self.variation_axis):
            axis.set_xlim(-10.0, 0.0)
        self.rssi_axis.set_ylim(-100.0, -30.0)
        self.status_text = self.rssi_axis.text(
            0.01,
            0.96,
            "",
            transform=self.rssi_axis.transAxes,
            ha="left",
            va="top",
            fontsize=8,
            bbox={"facecolor": "white", "alpha": 0.75, "edgecolor": "none"},
        )
        self.lag_text = self.rssi_axis.text(
            0.99,
            0.04,
            "lag tampilan: -- ms",
            transform=self.rssi_axis.transAxes,
            ha="right",
            va="bottom",
            fontsize=8,
            bbox={"facecolor": "white", "alpha": 0.75, "edgecolor": "none"},
        )
        self.dynamic_artists = [
            self.change_shading,
            self.rssi_raw_line,
            self.rssi_average_line,
            self.baseline_line,
            self.proxy_raw_line,
            self.proxy_average_line,
            self.variation_line,
            self.status_text,
            self.lag_text,
        ]
        self.can_blit = bool(self.figure.canvas.supports_blit)
        if self.can_blit:
            for artist in self.dynamic_artists:
                artist.set_animated(True)
        self.figure.canvas.mpl_connect("draw_event", self._cache_background)
        self.figure.canvas.mpl_connect("close_event", self._on_close)
        self.figure.show()
        self.figure.canvas.draw()
        self._draw_dynamic_artists()
        self.last_axes_autoscale = time.monotonic()

    def _cache_background(self, _event: object) -> None:
        if self.can_blit:
            self.background = self.figure.canvas.copy_from_bbox(self.figure.bbox)

    def _draw_dynamic_artists(self) -> None:
        canvas = self.figure.canvas
        if not self.can_blit:
            canvas.draw_idle()
            canvas.flush_events()
            return
        if self.background is None:
            canvas.draw()
        canvas.restore_region(self.background)
        for artist in self.dynamic_artists:
            if artist.get_visible():
                artist.axes.draw_artist(artist)
        canvas.blit(self.figure.bbox)
        canvas.flush_events()

    def _on_close(self, _event: object) -> None:
        self.closed = True

    def is_open(self) -> bool:
        return not self.closed and self.pyplot.fignum_exists(self.figure.number)

    @staticmethod
    def downsample_for_plot(
        times_s: Sequence[float], values: Sequence[float], step: int = 2
    ) -> tuple:
        """Thin a display-only line while always retaining its newest point."""
        if step < 1:
            raise ValueError("step must be at least one")
        indexes = list(range(0, len(times_s), step))
        if times_s and indexes[-1] != len(times_s) - 1:
            indexes.append(len(times_s) - 1)
        return (
            [times_s[index] for index in indexes],
            [values[index] for index in indexes],
        )

    @staticmethod
    def moving_average(
        times_s: Sequence[float], values: Sequence[float], window_s: float
    ) -> List[float]:
        """Return trailing time-based averages, including the current sample."""
        averages = []
        first_in_window = 0
        running_sum = 0.0
        for index, value in enumerate(values):
            running_sum += value
            while (
                first_in_window < index
                and times_s[index] - times_s[first_in_window] > window_s
            ):
                running_sum -= values[first_in_window]
                first_in_window += 1
            averages.append(running_sum / (index - first_in_window + 1))
        return averages

    @staticmethod
    def moving_standard_deviation(
        times_s: Sequence[float], values: Sequence[float], window_s: float
    ) -> List[float]:
        """Return trailing population standard deviations over a time window."""
        deviations = []
        first_in_window = 0
        for index in range(len(values)):
            while (
                first_in_window < index
                and times_s[index] - times_s[first_in_window] > window_s
            ):
                first_in_window += 1
            deviations.append(
                statistics.pstdev(values[first_in_window:index + 1])
            )
        return deviations

    @staticmethod
    def calculate_baseline(
        times_s: Sequence[float], values: Sequence[float], duration_s: float = 5.0
    ) -> tuple:
        """Return median and population deviation during the initial baseline window."""
        baseline_values = [
            value for timestamp, value in zip(times_s, values)
            if timestamp <= duration_s
        ]
        if not baseline_values:
            return None, None
        return (
            statistics.median(baseline_values),
            statistics.pstdev(baseline_values),
        )

    def add_sample(
        self,
        record: Dict[str, object],
        elapsed_s: float,
        parse_completed_monotonic: float,
    ) -> None:
        csi_values = record["csi_values"]
        valid_values = (
            csi_values[4:] if record["first_word_invalid"] else csi_values
        )
        mean_absolute_raw_byte = (
            sum(abs(value) for value in valid_values) / len(valid_values)
            if valid_values
            else 0.0
        )
        self.samples.append(
            (elapsed_s, record["rssi_dbm"], mean_absolute_raw_byte, csi_values)
        )
        if not self.baseline_locked and elapsed_s <= 5.0:
            self.baseline_samples.append((elapsed_s, record["rssi_dbm"]))
        if not self.baseline_locked and elapsed_s >= 5.0:
            self.baseline_locked = True
        while self.samples and elapsed_s - self.samples[0][0] > 10.0:
            self.samples.popleft()
        self.last_parse_monotonic = parse_completed_monotonic

    def update(
        self,
        record: Optional[Dict[str, object]],
        elapsed_s: float,
        remaining_s: Optional[float],
        row_count: int,
        recent_rate_hz: float,
        gaps_over_500_ms: int,
        parse_completed_monotonic: Optional[float] = None,
    ) -> None:
        if record is not None:
            self.add_sample(
                record,
                elapsed_s,
                parse_completed_monotonic or time.monotonic(),
            )

        now = time.monotonic()
        if now - self.last_render_monotonic < 0.1:
            return
        self.last_render_monotonic = now

        redraw_static = now - self.last_axes_autoscale >= 5.0
        if (
            self.include_heatmap
            and now - self.last_heatmap_monotonic >= 1.0
        ):
            redraw_static = True

        if self.samples:
            times = [sample[0] for sample in self.samples]
            relative_times = [timestamp - times[-1] for timestamp in times]
            rssi_values = [sample[1] for sample in self.samples]
            proxy_values = [sample[2] for sample in self.samples]
            rssi_average = self.moving_average(times, rssi_values, 0.25)
            proxy_average = self.moving_average(times, proxy_values, 0.25)
            rssi_variation = self.moving_standard_deviation(
                times, rssi_values, 1.0
            )

            raw_rssi_times, raw_rssi_values = self.downsample_for_plot(
                relative_times, rssi_values
            )
            raw_proxy_times, raw_proxy_values = self.downsample_for_plot(
                relative_times, proxy_values
            )
            self.rssi_raw_line.set_data(raw_rssi_times, raw_rssi_values)
            self.rssi_average_line.set_data(relative_times, rssi_average)
            self.proxy_raw_line.set_data(raw_proxy_times, raw_proxy_values)
            self.proxy_average_line.set_data(relative_times, proxy_average)
            self.variation_line.set_data(relative_times, rssi_variation)

            baseline_times = [sample[0] for sample in self.baseline_samples]
            baseline_values = [sample[1] for sample in self.baseline_samples]
            self.baseline_rssi, self.baseline_std = self.calculate_baseline(
                baseline_times, baseline_values
            )
            if self.baseline_rssi is not None:
                self.baseline_line.set_ydata(
                    [self.baseline_rssi, self.baseline_rssi]
                )
                self.baseline_line.set_visible(True)
                if self.baseline_locked:
                    rssi_limits = (
                        self.baseline_rssi - 12.0,
                        self.baseline_rssi + 12.0,
                    )
                    if self.rssi_axis.get_ylim() != rssi_limits:
                        self.rssi_axis.set_ylim(*rssi_limits)
                        redraw_static = True
            else:
                self.baseline_line.set_visible(False)
            if self.baseline_rssi is not None and self.baseline_std is not None:
                threshold = max(3.0, 4.0 * self.baseline_std)
                changed = [
                    abs(value - self.baseline_rssi) > threshold
                    for value in rssi_average
                ]
                lower, upper = self.rssi_axis.get_ylim()
                regions = []
                index = 0
                while index < len(changed):
                    if not changed[index]:
                        index += 1
                        continue
                    end_index = index
                    while (
                        end_index + 1 < len(changed)
                        and changed[end_index + 1]
                    ):
                        end_index += 1
                    left = relative_times[index]
                    right = relative_times[end_index]
                    if right - left < 0.02:
                        left = max(-10.0, left - 0.01)
                        right = min(0.0, right + 0.01)
                    regions.append(
                        [
                            (left, lower),
                            (left, upper),
                            (right, upper),
                            (right, lower),
                        ]
                    )
                    index = end_index + 1
                self.change_shading.set_verts(regions)
            else:
                self.change_shading.set_verts([])

            if (
                self.include_heatmap
                and self.heatmap is not None
                and self.heatmap_axis is not None
                and now - self.last_heatmap_monotonic >= 1.0
            ):
                max_length = max(len(sample[3]) for sample in self.samples)
                matrix = self.numpy.full(
                    (max_length, len(self.samples)), self.numpy.nan
                )
                for column, sample in enumerate(self.samples):
                    values = sample[3]
                    matrix[:len(values), column] = values
                left = relative_times[0]
                right = 0.0
                self.heatmap.set_data(matrix)
                self.heatmap.set_extent((left, right, -0.5, max_length - 0.5))
                self.last_heatmap_monotonic = now
                redraw_static = True

            proxy_min = min(proxy_values + proxy_average)
            proxy_max = max(proxy_values + proxy_average)
            proxy_limits = self.proxy_axis.get_ylim()
            proxy_span = max(proxy_limits[1] - proxy_limits[0], 1.0)
            variation_max = max(rssi_variation) if rssi_variation else 0.0
            variation_limits = self.variation_axis.get_ylim()
            if (
                proxy_min < proxy_limits[0] - proxy_span * 0.1
                or proxy_max > proxy_limits[1] + proxy_span * 0.1
                or variation_max > max(variation_limits[1] * 1.5, 0.75)
            ):
                redraw_static = True

            if redraw_static:
                proxy_range = max(proxy_max - proxy_min, 1.0)
                proxy_margin = max(proxy_range * 0.2, 2.0)
                self.proxy_axis.set_ylim(
                    proxy_min - proxy_margin, proxy_max + proxy_margin
                )
                self.variation_axis.set_ylim(
                    0, max(variation_max * 1.25, 0.5)
                )
        remaining = "unlimited" if remaining_s is None else f"{remaining_s:.1f}s"
        self.status_text.set_text(
            f"remaining={remaining} | rows={row_count} | "
            f"rate_5s={recent_rate_hz:.2f} Hz | gaps>500ms={gaps_over_500_ms}"
        )
        self.status_text.set_color("green" if recent_rate_hz >= 20.0 else "red")
        self.last_display_lag_ms = (
            max(0.0, time.monotonic() - self.last_parse_monotonic) * 1000.0
            if self.last_parse_monotonic is not None
            else None
        )
        lag_label = (
            f"lag tampilan: {self.last_display_lag_ms:.0f} ms"
            if self.last_display_lag_ms is not None
            else "lag tampilan: -- ms"
        )
        self.lag_text.set_text(lag_label)
        if redraw_static:
            self.figure.canvas.draw()
            self.last_axes_autoscale = now
        self._draw_dynamic_artists()
        if self.last_parse_monotonic is not None:
            self.last_display_lag_ms = max(
                0.0, time.monotonic() - self.last_parse_monotonic
            ) * 1000.0


def _offer_plot_sample(plot_queue: object, sample: Dict[str, object]) -> bool:
    """Enqueue display-only data, evicting the oldest display sample if needed."""
    try:
        plot_queue.put_nowait(sample)
        return False
    except queue.Full:
        try:
            plot_queue.get_nowait()
        except queue.Empty:
            pass
        try:
            plot_queue.put_nowait(sample)
            return True
        except queue.Full:
            return True


def _live_plot_worker(
    plot_queue: object,
    lag_queue: object,
    stop_event: object,
    closed_event: object,
    ready_event: object,
    include_heatmap: bool,
) -> None:
    plot = LivePlot(include_heatmap=include_heatmap)
    ready_event.set()
    latest_status = {
        "elapsed_s": 0.0,
        "remaining_s": None,
        "row_count": 0,
        "recent_rate_hz": 0.0,
        "gaps_over_500_ms": 0,
    }
    latest_status_received = time.monotonic()
    last_render = 0.0
    try:
        while not stop_event.is_set():
            try:
                sample = plot_queue.get(timeout=0.02)
            except queue.Empty:
                sample = None
            samples = [sample] if sample is not None else []
            while True:
                try:
                    samples.append(plot_queue.get_nowait())
                except queue.Empty:
                    break
            for sample in samples:
                plot.add_sample(
                    sample["record"],
                    sample["elapsed_s"],
                    sample["parse_completed_monotonic"],
                )
                latest_status = sample
                latest_status_received = time.monotonic()

            now = time.monotonic()
            if now - last_render >= 0.1:
                elapsed_s = latest_status["elapsed_s"] + (
                    now - latest_status_received
                )
                remaining_s = latest_status["remaining_s"]
                if remaining_s is not None:
                    remaining_s = max(
                        0.0, remaining_s - (now - latest_status_received)
                    )
                recent_rate_hz = latest_status["recent_rate_hz"]
                if plot.last_parse_monotonic is None or (
                    now - plot.last_parse_monotonic > 5.0
                ):
                    recent_rate_hz = 0.0
                plot.update(
                    None,
                    elapsed_s,
                    remaining_s,
                    latest_status["row_count"],
                    recent_rate_hz,
                    latest_status["gaps_over_500_ms"],
                    plot.last_parse_monotonic,
                )
                if plot.last_display_lag_ms is not None:
                    try:
                        lag_queue.put_nowait(plot.last_display_lag_ms)
                    except queue.Full:
                        try:
                            lag_queue.get_nowait()
                        except queue.Empty:
                            pass
                        try:
                            lag_queue.put_nowait(plot.last_display_lag_ms)
                        except queue.Full:
                            pass
                last_render = now
                if not plot.is_open():
                    closed_event.set()
                    break
    finally:
        plot.pyplot.close(plot.figure)


def _parse_args(argv: Optional[Sequence[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--port", required=True, help="serial port, e.g. COM8")
    parser.add_argument("--baud", type=int, default=921600)
    parser.add_argument("--occupancy", required=True, type=int)
    parser.add_argument(
        "--motion-state",
        required=True,
        choices=("diam", "bergerak", "tidak_ada"),
    )
    parser.add_argument("--duration", type=float, help="capture duration in seconds")
    parser.add_argument("--out-root", default="data/dataset_v2")
    parser.add_argument(
        "--live",
        action="store_true",
        help="show live RSSI and raw CSI diagnostic plots",
    )
    parser.add_argument(
        "--heatmap",
        action="store_true",
        help="include the slower CSI byte heatmap (requires --live)",
    )
    args = parser.parse_args(argv)
    if args.occupancy < 0:
        parser.error("--occupancy must be zero or greater")
    if args.baud <= 0:
        parser.error("--baud must be greater than zero")
    if args.duration is not None and args.duration <= 0:
        parser.error("--duration must be greater than zero")
    if args.heatmap and not args.live:
        parser.error("--heatmap requires --live")
    return args


def _capture_directory(out_root: str, occupancy: int, timestamp: datetime) -> Path:
    root = Path(out_root).expanduser()
    if not root.is_absolute():
        root = Path(__file__).resolve().parents[2] / root
    parent = root / f"{occupancy} orang"
    parent.mkdir(parents=True, exist_ok=True)
    return parent / f"capture_{timestamp.strftime('%Y%m%d_%H%M%S')}"


def _write_csv(spool_path: Path, output_path: Path, max_csi_len: int) -> None:
    header = FIXED_COLUMNS + [f"csi_{index}" for index in range(max_csi_len)]
    with output_path.open("w", encoding="utf-8", newline="") as output_file:
        writer = csv.writer(output_file)
        writer.writerow(header)
        with spool_path.open("r", encoding="utf-8", newline="") as spool_file:
            for row in csv.reader(spool_file):
                csi_len = int(row[3])
                writer.writerow(row + [""] * (max_csi_len - csi_len))


def _integer_or_none(value: Optional[str]) -> Optional[int]:
    if value is None:
        return None
    try:
        return int(value)
    except ValueError:
        return None


def main(argv: Optional[Sequence[str]] = None) -> int:
    args = _parse_args(argv)
    try:
        import serial
    except ImportError as exc:
        print(
            f"Import serial gagal: {type(exc).__name__}: {exc}",
            file=sys.stderr,
        )
        print(
            "pyserial is required; install dependencies from "
            "analysis/requirements.txt.",
            file=sys.stderr,
        )
        return 2

    if args.live:
        try:
            import matplotlib.pyplot  # noqa: F401
            import numpy  # noqa: F401
        except ImportError:
            print(
                "Opsi --live memerlukan matplotlib dan numpy. "
                "Tidak ada paket yang dipasang; minta persetujuan sebelum instalasi.",
                file=sys.stderr,
            )
            return 2

    capture_started = datetime.now().astimezone()
    capture_id = f"capture_{capture_started.strftime('%Y%m%d_%H%M%S')}"
    capture_dir = _capture_directory(
        args.out_root, args.occupancy, capture_started
    )
    print(f"Occupancy: {args.occupancy} orang")
    print(f"Motion state: {args.motion_state}")
    print(f"Folder tujuan: {capture_dir.resolve()}")
    print("Pastikan label occupancy sesuai nama folder. Ketik Y untuk mulai, N untuk batal.")
    if capture_dir.exists():
        print(
            f"Capture folder sudah ada, tidak akan ditimpa: {capture_dir}",
            file=sys.stderr,
        )
        return 2

    try:
        confirmation = input("Konfirmasi [Y/N]: ").strip().upper()
    except EOFError:
        confirmation = "N"
    if confirmation != "Y":
        print("Capture dibatalkan.")
        return 2

    try:
        capture_dir.parent.mkdir(parents=True, exist_ok=True)
        capture_dir.mkdir(exist_ok=False)
    except FileExistsError:
        print(
            f"Capture folder sudah ada, tidak akan ditimpa: {capture_dir}",
            file=sys.stderr,
        )
        return 2

    log_path = capture_dir / "capture_log.txt"
    data_path = capture_dir / "csi_data.csv"
    metadata_path = capture_dir / "capture_metadata.json"
    spool_path = capture_dir / ".csi_rows.tmp"
    log_file = log_path.open("w", encoding="utf-8", newline="\n")

    def log(message: str) -> None:
        encoding = sys.stdout.encoding or "utf-8"
        console_message = message.encode(
            encoding, errors="backslashreplace"
        ).decode(encoding, errors="replace")
        print(console_message, flush=True)
        log_file.write(message + "\n")
        log_file.flush()

    timestamp_epochs: List[List[int]] = [[]]
    disconnect_events: List[Dict[str, str]] = []
    reboot_events: List[Dict[str, object]] = []
    channels = set()
    latest_meta: Dict[str, str] = {}
    rejected_rows = 0
    max_csi_len = 0
    capture_error: Optional[str] = None
    interrupted = False
    started_monotonic: Optional[float] = None
    next_report = 0.0
    exit_code = 0
    plot_process = None
    plot_queue = None
    plot_lag_queue = None
    plot_stop_event = None
    plot_closed_event = None
    plot_ready_event = None
    display_lags_ms: List[float] = []
    display_queue_drops = 0

    log(f"capture_id={capture_id}")
    log(f"capture_directory={capture_dir.resolve()}")
    log(f"serial_port={args.port} baud={args.baud}")
    log(f"occupancy_count={args.occupancy} motion_state={args.motion_state}")

    try:
        with spool_path.open("w", encoding="utf-8", newline="") as spool_file:
            spool_writer = csv.writer(spool_file)
            if args.live:
                plot_context = multiprocessing.get_context("spawn")
                plot_queue = plot_context.Queue(maxsize=64)
                plot_lag_queue = plot_context.Queue(maxsize=256)
                plot_stop_event = plot_context.Event()
                plot_closed_event = plot_context.Event()
                plot_ready_event = plot_context.Event()
                plot_process = plot_context.Process(
                    target=_live_plot_worker,
                    args=(
                        plot_queue,
                        plot_lag_queue,
                        plot_stop_event,
                        plot_closed_event,
                        plot_ready_event,
                        args.heatmap,
                    ),
                    name="csi_live_plot",
                )
                plot_process.start()
                startup_deadline = time.monotonic() + 20.0
                while (
                    not plot_ready_event.is_set()
                    and plot_process.is_alive()
                    and time.monotonic() < startup_deadline
                ):
                    plot_ready_event.wait(timeout=0.1)
                if not plot_ready_event.is_set():
                    plot_stop_event.set()
                    plot_process.join()
                    raise RuntimeError(
                        "Live plot process failed to initialize "
                        f"(exitcode={plot_process.exitcode})"
                    )
            try:
                with serial.Serial(args.port, args.baud, timeout=0.2) as serial_port:
                    started_monotonic = time.monotonic()
                    next_report = started_monotonic + 10.0
                    log("serial_connected=true")
                    serial_lines = queue.Queue()
                    reader_stop = threading.Event()

                    def read_serial_lines() -> None:
                        while not reader_stop.is_set():
                            try:
                                raw_line = serial_port.readline()
                            except serial.SerialException as exc:
                                serial_lines.put((exc, time.monotonic()))
                                return
                            if raw_line:
                                serial_lines.put((raw_line, time.monotonic()))

                    reader_thread = threading.Thread(
                        target=read_serial_lines,
                        name="csi_serial_reader",
                        daemon=True,
                    )
                    reader_thread.start()
                    previous_boot_ms: Optional[int] = None
                    last_timestamp_ms: Optional[int] = None
                    last_sample: Optional[int] = None
                    data_reboot_pending_meta = False
                    recent_arrivals = deque()
                    recent_parse_times = deque()
                    rows_written = 0
                    display_gaps_over_500_ms = 0
                    capture_finished = False
                    try:
                        while True:
                            now = time.monotonic()
                            elapsed = now - started_monotonic
                            if not capture_finished and (
                                args.duration is not None
                                and elapsed >= args.duration
                            ):
                                capture_finished = True
                            if (
                                not capture_finished
                                and plot_closed_event is not None
                                and plot_closed_event.is_set()
                            ):
                                log("Live plot closed; stopping capture cleanly.")
                                capture_finished = True
                            if (
                                not capture_finished
                                and plot_process is not None
                                and not plot_process.is_alive()
                                and plot_closed_event is not None
                                and not plot_closed_event.is_set()
                            ):
                                print(
                                    "Live plot process exited unexpectedly "
                                    f"(exitcode={plot_process.exitcode}).",
                                    file=sys.stderr,
                                    flush=True,
                                )
                                exit_code = 1
                                capture_finished = True
                            if capture_finished:
                                reader_stop.set()
                                reader_thread.join()

                            try:
                                raw, received_at = serial_lines.get(
                                    timeout=0 if capture_finished else 0.02
                                )
                            except queue.Empty:
                                if capture_finished:
                                    break
                                raw = None
                                received_at = now

                            record: Optional[Dict[str, object]] = None
                            plot_elapsed = max(0.0, received_at - started_monotonic)
                            if isinstance(raw, serial.SerialException):
                                capture_error = f"{type(raw).__name__}: {raw}"
                                exit_code = 1
                                log(f"Serial error: {capture_error}")
                                capture_finished = True
                                reader_stop.set()
                                reader_thread.join()
                                continue

                            line = (
                                raw.decode("utf-8", errors="replace").strip()
                                if raw
                                else ""
                            )
                            if line:
                                prefix = line.split(",", 1)[0]
                                if prefix in ("#META", "#EVENT", "#DIAG"):
                                    try:
                                        status = parse_status_line(line, prefix)
                                    except ValueError as exc:
                                        log(f"Invalid {prefix} line: {exc}; {line}")
                                    else:
                                        log(line)
                                        if prefix == "#META":
                                            latest_meta = status
                                            current_boot_ms = _integer_or_none(
                                                status.get("boot_ms")
                                            )
                                            if (
                                                current_boot_ms is not None
                                                and previous_boot_ms is not None
                                                and current_boot_ms < previous_boot_ms
                                            ):
                                                if data_reboot_pending_meta:
                                                    data_reboot_pending_meta = False
                                                else:
                                                    timestamp_epochs.append([])
                                                    reboot_events.append({
                                                        "detected_at": datetime.now().astimezone().isoformat(),
                                                        "previous_boot_ms": previous_boot_ms,
                                                        "current_boot_ms": current_boot_ms,
                                                        "reason": "META boot_ms decreased",
                                                    })
                                                    last_timestamp_ms = None
                                                    last_sample = None
                                            if current_boot_ms is not None:
                                                previous_boot_ms = current_boot_ms
                                        elif prefix == "#EVENT":
                                            if status.get("type") == "disconnect":
                                                disconnect_events.append(status)
                                            elif status.get("type") == "reboot":
                                                timestamp_epochs.append([])
                                                reboot_events.append({
                                                    "detected_at": datetime.now().astimezone().isoformat(),
                                                    "event": status,
                                                    "reason": "firmware reboot event",
                                                })
                                                last_timestamp_ms = None
                                                last_sample = None
                                elif line[0].isdigit():
                                    try:
                                        record = parse_data_line(line)
                                        parse_completed_monotonic = time.monotonic()
                                        if (
                                            last_timestamp_ms is not None
                                            and record["timestamp_ms"] <= last_timestamp_ms
                                        ):
                                            if (
                                                last_sample is not None
                                                and record["sample"] <= last_sample
                                                and record["timestamp_ms"] < last_timestamp_ms
                                            ):
                                                timestamp_epochs.append([])
                                                reboot_events.append({
                                                    "detected_at": datetime.now().astimezone().isoformat(),
                                                    "previous_sample": last_sample,
                                                    "current_sample": record["sample"],
                                                    "reason": "CSI sample and timestamp reset",
                                                })
                                                data_reboot_pending_meta = True
                                                last_timestamp_ms = None
                                                last_sample = None
                                            else:
                                                raise ValueError(
                                                    "timestamp_ms is not strictly increasing"
                                                )
                                    except ValueError as exc:
                                        rejected_rows += 1
                                        log(f"Rejected data row: {exc}; {line}")
                                        record = None
                                    if record is not None:
                                        if (
                                            plot_queue is not None
                                            and last_timestamp_ms is not None
                                            and record["timestamp_ms"] > last_timestamp_ms
                                            and record["timestamp_ms"] - last_timestamp_ms > 500
                                        ):
                                            display_gaps_over_500_ms += 1
                                        spool_writer.writerow(record["fields"])
                                        timestamp_epochs[-1].append(record["timestamp_ms"])
                                        last_timestamp_ms = record["timestamp_ms"]
                                        last_sample = record["sample"]
                                        channels.add(record["channel"])
                                        max_csi_len = max(max_csi_len, record["csi_len"])
                                        recent_arrivals.append(received_at)
                                        rows_written += 1
                                        if plot_queue is not None:
                                            recent_parse_times.append(
                                                parse_completed_monotonic
                                            )
                                            while (
                                                recent_parse_times
                                                and parse_completed_monotonic
                                                - recent_parse_times[0]
                                                > 5.0
                                            ):
                                                recent_parse_times.popleft()
                                            recent_rate_hz = (
                                                (len(recent_parse_times) - 1)
                                                / (
                                                    recent_parse_times[-1]
                                                    - recent_parse_times[0]
                                                )
                                                if len(recent_parse_times) > 1
                                                and recent_parse_times[-1]
                                                > recent_parse_times[0]
                                                else 0.0
                                            )
                                            display_queue_drops += int(
                                                _offer_plot_sample(
                                                    plot_queue,
                                                    {
                                                        "record": record,
                                                        "elapsed_s": max(
                                                            0.0,
                                                            parse_completed_monotonic
                                                            - started_monotonic,
                                                        ),
                                                        "remaining_s": (
                                                            max(
                                                                0.0,
                                                                args.duration
                                                                - (
                                                                    parse_completed_monotonic
                                                                    - started_monotonic
                                                                ),
                                                            )
                                                            if args.duration is not None
                                                            else None
                                                        ),
                                                        "row_count": rows_written,
                                                        "recent_rate_hz": recent_rate_hz,
                                                        "gaps_over_500_ms": (
                                                            display_gaps_over_500_ms
                                                        ),
                                                        "parse_completed_monotonic": (
                                                            parse_completed_monotonic
                                                        ),
                                                    },
                                                )
                                            )
                                else:
                                    log(f"SERIAL: {line}")

                            now = time.monotonic()
                            elapsed = now - started_monotonic
                            while recent_arrivals and now - recent_arrivals[0] > 5.0:
                                recent_arrivals.popleft()
                            if plot_lag_queue is not None:
                                while True:
                                    try:
                                        display_lags_ms.append(
                                            plot_lag_queue.get_nowait()
                                        )
                                    except queue.Empty:
                                        break

                            if now >= next_report:
                                stats = calculate_epoch_interval_statistics(timestamp_epochs)
                                firmware_dropped = _integer_or_none(
                                    latest_meta.get("dropped")
                                ) or 0
                                dropped = rejected_rows + firmware_dropped
                                report = (
                                    f"report elapsed_s={now - started_monotonic:.1f} "
                                    f"effective_hz={stats['effective_hz']:.2f} "
                                    f"interval_median_ms={stats['interval_median_ms']} "
                                    f"interval_p95_ms={stats['interval_p95_ms']} "
                                    f"gaps_over_500_ms={stats['gaps_over_500_ms']} "
                                    f"dropped={dropped}"
                                )
                                log(report)
                                next_report = now + 10.0
                    finally:
                        reader_stop.set()
                        reader_thread.join()
            except KeyboardInterrupt:
                interrupted = True
                log("Capture interrupted by Ctrl+C.")
            except serial.SerialException as exc:
                capture_error = f"{type(exc).__name__}: {exc}"
                exit_code = 1
                log(f"Serial error: {capture_error}")
    finally:
        if plot_stop_event is not None:
            plot_stop_event.set()
        if plot_process is not None:
            plot_process.join(timeout=5.0)
            if plot_process.is_alive():
                print(
                    "Live plot worker did not stop promptly; terminating the "
                    "display-only process.",
                    file=sys.stderr,
                    flush=True,
                )
                plot_process.terminate()
                plot_process.join(timeout=5.0)
        if plot_lag_queue is not None and (
            plot_process is None or plot_process.exitcode == 0
        ):
            while True:
                try:
                    display_lags_ms.append(plot_lag_queue.get_nowait())
                except (queue.Empty, EOFError, OSError):
                    break
        if plot_queue is not None:
            plot_queue.cancel_join_thread()
            plot_queue.close()
        if plot_lag_queue is not None:
            plot_lag_queue.close()
        duration_actual_s = (
            time.monotonic() - started_monotonic
            if started_monotonic is not None
            else 0.0
        )
        final_stats = calculate_epoch_interval_statistics(timestamp_epochs)
        firmware_dropped = _integer_or_none(latest_meta.get("dropped")) or 0
        _write_csv(spool_path, data_path, max_csi_len)
        if spool_path.exists():
            spool_path.unlink()

        observed_channels = sorted(channels)
        channel_metadata: object
        if len(observed_channels) == 1:
            channel_metadata = observed_channels[0]
        elif observed_channels:
            channel_metadata = observed_channels
        else:
            channel_metadata = _integer_or_none(latest_meta.get("channel"))
        summary = calculate_capture_summary(
            capture_id,
            timestamp_epochs,
            duration_actual_s,
            len(disconnect_events),
            len(reboot_events),
            channel_metadata,
        )
        final_report = (
            f"final rows={summary['row_count']} "
            f"effective_hz={summary['effective_hz']:.2f} "
            f"interval_p95_ms={summary['interval_p95_ms']} "
            f"gaps_over_500_ms={summary['gaps_over_500_ms']} "
            f"disconnects={summary['disconnect_count']} "
            f"reboots={summary['reboot_count']} "
            f"duration_actual_s={summary['duration_actual_s']:.2f} "
            f"channel={summary['channel']} "
            f"dropped={rejected_rows + firmware_dropped}"
        )
        log(final_report)
        log(f"capture_directory={capture_dir.resolve()}")
        ended = datetime.now().astimezone()
        observed_csi_length = max(
            max_csi_len,
            _integer_or_none(latest_meta.get("csi_buffer_length")) or 0,
        )
        metadata = {
            "capture_id": capture_id,
            "date": capture_started.isoformat(),
            "ended_at": ended.isoformat(),
            "occupancy_count": args.occupancy,
            "motion_state": args.motion_state,
            "tx_chip_type": latest_meta.get("tx_chip"),
            "rx_chip_type": latest_meta.get("rx_chip"),
            "esp_idf_version": latest_meta.get("idf_version"),
            "transmitter_mac": latest_meta.get("tx_mac"),
            "receiver_mac": latest_meta.get("rx_mac"),
            "channel": channel_metadata,
            "observed_channels": observed_channels,
            "csi_configuration": latest_meta.get("csi_config"),
            "csi_buffer_length": observed_csi_length or None,
            "csi_buffer_length_unit": "bytes",
            "csi_format_description": (
                "Each csi_i is the corresponding signed int8 byte from "
                "wifi_csi_info_t.buf. Raw bytes are preserved; firmware does "
                "not convert to amplitude or phase and does not filter or "
                "normalize. Subcarrier and I/Q mapping is not inferred."
            ),
            "interval_statistics": final_stats,
            "capture_summary": summary,
            "last_firmware_counters": latest_meta,
            "firmware_dropped": firmware_dropped,
            "rejected_rows": rejected_rows,
            "dropped_total": rejected_rows + firmware_dropped,
            "disconnect_events": disconnect_events,
            "disconnect_count": len(disconnect_events),
            "reboot_events": reboot_events,
            "reboot_count": len(reboot_events),
            "duration_actual_s": duration_actual_s,
            "interrupted_by_ctrl_c": interrupted,
            "capture_error": capture_error,
            "serial_port": args.port,
            "baud": args.baud,
        }
        with metadata_path.open("w", encoding="utf-8", newline="\n") as file:
            json.dump(metadata, file, ensure_ascii=False, indent=2)
            file.write("\n")
        log(f"data_file={data_path}")
        log(f"metadata_file={metadata_path}")
        log_file.close()

    if args.live:
        if display_lags_ms:
            print(
                f"display_lag samples={len(display_lags_ms)} "
                f"median_ms={statistics.median(display_lags_ms):.3f} "
                f"p95_ms={_percentile(display_lags_ms, 0.95):.3f} "
                f"display_queue_dropped={display_queue_drops}",
                flush=True,
            )
        else:
            print(
                "display_lag unavailable: no completed live plot refreshes",
                flush=True,
            )

    return exit_code


if __name__ == "__main__":
    raise SystemExit(main())
