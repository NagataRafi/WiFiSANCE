import queue
import sys
import unittest
from pathlib import Path

PROJECT_ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(PROJECT_ROOT / "analysis" / "scripts"))

from capture_csi import (
    LivePlot,
    calculate_capture_summary,
    calculate_epoch_interval_statistics,
    calculate_interval_statistics,
    _offer_plot_sample,
    parse_data_line,
    parse_status_line,
)


class CaptureCsiParserTests(unittest.TestCase):
    def test_parses_raw_signed_csi_values_and_preserves_zero(self):
        row = parse_data_line(
            "100,1,-52,3,0,7,6,20:e7:c8:66:e9:cc,0,-1,127"
        )

        self.assertEqual(row["timestamp_ms"], 100)
        self.assertEqual(row["csi_len"], 3)
        self.assertEqual(row["csi_values"], [0, -1, 127])

    def test_rejects_row_when_column_count_disagrees_with_csi_len(self):
        with self.assertRaisesRegex(ValueError, "column count mismatch"):
            parse_data_line(
                "100,1,-52,3,0,7,6,20:e7:c8:66:e9:cc,0,-1"
            )

    def test_calculates_rate_percentiles_and_gaps(self):
        stats = calculate_interval_statistics([0, 20, 60, 310])

        self.assertAlmostEqual(stats["effective_hz"], 3000 / 310)
        self.assertEqual(stats["interval_median_ms"], 40)
        self.assertAlmostEqual(stats["interval_p95_ms"], 229)
        self.assertEqual(stats["gaps_over_200_ms"], 1)

    def test_single_timestamp_has_no_interval_statistics(self):
        stats = calculate_interval_statistics([42])

        self.assertEqual(stats["effective_hz"], 0)
        self.assertIsNone(stats["interval_median_ms"])
        self.assertIsNone(stats["interval_p95_ms"])
        self.assertEqual(stats["gaps_over_200_ms"], 0)

    def test_parses_meta_event_and_diag_status_lines(self):
        meta = parse_status_line("#META,boot_ms=1000,dropped=0", "#META")
        event = parse_status_line(
            "#EVENT,type=disconnect,reason=station_left", "#EVENT"
        )
        diag = parse_status_line(
            "#DIAG,mac=20:e7:c8:66:e9:cd,rssi=-48,rate=11,len=128",
            "#DIAG",
        )

        self.assertEqual(meta["boot_ms"], "1000")
        self.assertEqual(event["type"], "disconnect")
        self.assertEqual(diag["len"], "128")

    def test_epoch_statistics_exclude_receiver_reboot_gap(self):
        stats = calculate_epoch_interval_statistics([[0, 20, 40], [0, 20]])

        self.assertEqual(stats["sample_count"], 5)
        self.assertEqual(stats["interval_count"], 3)
        self.assertAlmostEqual(stats["effective_hz"], 50)

    def test_capture_summary_contains_requested_b3_fields(self):
        summary = calculate_capture_summary(
            "capture_20260102_030405",
            [[0, 20, 40, 640], [0, 20]],
            duration_actual_s=3.2,
            disconnect_count=1,
            reboot_count=1,
            channel=6,
        )

        self.assertEqual(summary["capture_id"], "capture_20260102_030405")
        self.assertEqual(summary["row_count"], 6)
        self.assertAlmostEqual(summary["effective_hz"], 4000 / 660)
        self.assertAlmostEqual(summary["interval_p95_ms"], 513)
        self.assertEqual(summary["gaps_over_500_ms"], 1)
        self.assertEqual(summary["disconnect_count"], 1)
        self.assertEqual(summary["reboot_count"], 1)
        self.assertEqual(summary["duration_actual_s"], 3.2)
        self.assertEqual(summary["channel"], 6)

    def test_live_moving_average_uses_trailing_time_window(self):
        averaged = LivePlot.moving_average(
            [0.0, 0.1, 0.25, 0.4],
            [0.0, 2.0, 4.0, 8.0],
            0.25,
        )

        self.assertEqual(averaged[:3], [0.0, 1.0, 2.0])
        self.assertEqual(averaged[3], 6.0)

    def test_live_rssi_variation_uses_one_second_population_deviation(self):
        deviations = LivePlot.moving_standard_deviation(
            [0.0, 1.0, 2.0],
            [0.0, 2.0, 0.0],
            1.0,
        )

        self.assertEqual(deviations, [0.0, 1.0, 1.0])

    def test_live_baseline_uses_only_initial_five_seconds(self):
        median, deviation = LivePlot.calculate_baseline(
            [0.0, 1.0, 4.99, 5.01],
            [-50.0, -52.0, -48.0, -100.0],
        )

        self.assertEqual(median, -50.0)
        self.assertAlmostEqual(deviation, (8 / 3) ** 0.5)

    def test_live_downsampling_keeps_the_newest_raw_point(self):
        times, values = LivePlot.downsample_for_plot(
            [0, 1, 2, 3, 4],
            [10, 11, 12, 13, 14],
            step=2,
        )

        self.assertEqual(times, [0, 2, 4])
        self.assertEqual(values, [10, 12, 14])

    def test_plot_queue_evicts_oldest_display_sample_when_full(self):
        plot_queue = queue.Queue(maxsize=2)
        plot_queue.put_nowait({"value": 1})
        plot_queue.put_nowait({"value": 2})

        self.assertTrue(_offer_plot_sample(plot_queue, {"value": 3}))
        self.assertEqual(plot_queue.get_nowait(), {"value": 2})
        self.assertEqual(plot_queue.get_nowait(), {"value": 3})


if __name__ == "__main__":
    unittest.main()
