"""WiFiSENSE live/replay inference bridge to Supabase ``deteksi`` table.

Reads CSI frames from a replay CSV session (``data/dataset_v2``) or live ESP32
serial interface, extracts windowed features via ``wifisense_features.py``,
runs the binary occupancy classifier (``models/model.joblib``), and sends
detection rows to Supabase REST API using the Python standard library
(``urllib``).

Notes
-----
- The current model is binary (empty vs. occupied) and still under validation.
- No accuracy claims are made in logs or payloads.
- ``pyserial`` is imported lazily only when ``--source serial`` or
  ``--list-ports`` is selected.
"""

from __future__ import annotations

import argparse
import collections
import csv
import json
import re
import sys
import time
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path
from typing import Any, Callable, Deque, Iterable, Iterator

import numpy as np

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parents[1]
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import wifisense_features as wf  # noqa: E402

CSI_COL_NAMES = [f"csi_{i}" for i in range(128)]
EXPECTED_CSI_LEN = 128
MAC_PATTERN = re.compile(r"^([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}$")

MAX_REPLAY_SLEEP_S = 3.0
HTTP_TIMEOUT_S = 5.0
MAX_QUEUE_SIZE = 100
LATENCY_REPORT_INTERVAL_S = 60.0
SKIPPED_REPORT_INTERVAL_S = 60.0
REBOOT_DROP_THRESHOLD_S = 1.0
SILENCE_GAP_S = 3.0
SILENCE_OFFLINE_S = 10.0
INVALID_DATA_WARN_S = 10.0
SERIAL_RECONNECT_DELAY_S = 2.0


def load_env_file(env_path: Path) -> dict[str, str]:
    """Parse a simple KEY=VALUE .env file without printing or logging values.

    Ignores blank lines and lines starting with ``#``. Strips optional
    matching single or double quotes around values.
    """
    env: dict[str, str] = {}
    if not env_path.is_file():
        return env
    with open(env_path, "r", encoding="utf-8") as f:
        for raw_line in f:
            line = raw_line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, val = line.split("=", 1)
            key = key.strip()
            val = val.strip()
            if len(val) >= 2 and val[0] == val[-1] and val[0] in ("'", '"'):
                val = val[1:-1]
            if key:
                env[key] = val
    return env


class ProbabilitySmoother:
    """Rolling-mean smoother over the last ``k`` class-1 probabilities."""

    def __init__(self, window_size: int = 3) -> None:
        if window_size < 1:
            raise ValueError("smooth window_size must be >= 1")
        self._buf: Deque[float] = collections.deque(maxlen=window_size)

    def update(self, prob_class1: float) -> tuple[float, bool, float]:
        """Push a new class-1 probability and return ``(p_occ, occupied, confidence)``."""
        self._buf.append(float(prob_class1))
        p_occ = float(sum(self._buf) / len(self._buf))
        occupied = bool(p_occ >= 0.5)
        conf_raw = p_occ if occupied else (1.0 - p_occ)
        confidence = round(100.0 * conf_raw, 1)
        return p_occ, occupied, confidence


def extract_subcarrier_profiles(
    feat: np.ndarray, n_active: int
) -> tuple[list[float] | None, list[float] | None]:
    """Slice mean and std per active subcarrier from ``window_features`` vector.

    Returns ``(profil_amp, profil_var)`` rounded to 1 and 2 decimals respectively,
    or ``(None, None)`` if any value is non-finite or length mismatches.
    """
    arr = np.asarray(feat, dtype=np.float64)
    if arr.ndim != 1 or arr.size < 2 * n_active or n_active <= 0:
        return None, None
    means = arr[:n_active]
    stds = arr[n_active : 2 * n_active]
    if not (np.all(np.isfinite(means)) and np.all(np.isfinite(stds))):
        return None, None
    profil_amp = [round(float(x), 1) for x in means]
    profil_var = [round(float(x), 2) for x in stds]
    return profil_amp, profil_var


def build_payload(
    *,
    device_id: str,
    occupied: bool,
    confidence: float | None,
    rssi: int | None,
    rate_hz: float,
    signal_status: str,
    model_version: str,
    mode: str,
    profil_amp: list[float] | None = None,
    profil_var: list[float] | None = None,
    include_profile: bool = True,
) -> dict[str, Any]:
    """Build a row payload matching the Supabase ``deteksi`` table."""
    if signal_status not in ("ok", "gap", "offline"):
        raise ValueError(f"Invalid signal_status: {signal_status}")
    if mode not in ("replay", "live", "synthetic"):
        raise ValueError(f"Invalid mode: {mode}")
    is_non_ok = signal_status in ("gap", "offline")
    payload: dict[str, Any] = {
        "device_id": device_id,
        "occupied": bool(occupied),
        "jumlah_orang": None,
        # Disiapkan untuk model estimasi jumlah orang (0, 1, 2, 3) yang belum tersedia.
        "prob_jumlah": None,
        "confidence": None if is_non_ok else confidence,
        "rssi": rssi,
        "rate_hz": round(float(rate_hz), 1),
        "signal_status": signal_status,
        "model_version": model_version,
        "mode": mode,
    }
    if include_profile:
        payload["profil_amp"] = None if is_non_ok else profil_amp
        payload["profil_var"] = None if is_non_ok else profil_var
    return payload


def compute_window_metrics(t_win: np.ndarray, rssi_win: np.ndarray) -> tuple[int | None, float]:
    """Compute rounded mean RSSI and effective rate_hz for a window."""
    if rssi_win.size == 0:
        return None, 0.0
    rssi_mean = int(round(float(np.mean(rssi_win))))
    if t_win.size < 2:
        return rssi_mean, 0.0
    dt = float(t_win[-1] - t_win[0])
    rate_hz = round((t_win.size - 1) / dt, 1) if dt > 0 else 0.0
    return rssi_mean, rate_hz


def load_model_and_meta(model_dir: Path) -> tuple[Any, dict[str, Any]]:
    """Load ``model.joblib`` and ``model_meta.json``, checking sklearn version and n_features."""
    try:
        import joblib
        import sklearn
    except ImportError as exc:
        raise RuntimeError(
            f"Paket yang dibutuhkan belum tersedia: {exc}. "
            "Jalankan dengan virtual environment proyek (.venv) yang memiliki scikit-learn dan joblib."
        ) from exc

    meta_path = model_dir / "model_meta.json"
    model_path = model_dir / "model.joblib"
    if not meta_path.is_file():
        raise FileNotFoundError(f"File metadata model tidak ditemukan: {meta_path}")
    if not model_path.is_file():
        raise FileNotFoundError(f"File model tidak ditemukan: {model_path}")

    with open(meta_path, "r", encoding="utf-8") as f:
        meta = json.load(f)

    expected_sklearn = meta.get("sklearn_version")
    actual_sklearn = sklearn.__version__
    if expected_sklearn and actual_sklearn != expected_sklearn:
        raise RuntimeError(
            f"Versi scikit-learn tidak cocok: terpasang {actual_sklearn}, "
            f"tetapi model_meta.json membutuhkan {expected_sklearn}. "
            "Hentikan eksekusi untuk mencegah ketidakkonsistenan deserialisasi model."
        )

    expected_n_features = int(meta["n_features"])
    active_idx = meta["active_subcarrier_idx"]
    if 3 * len(active_idx) != expected_n_features:
        raise ValueError(
            f"Jumlah fitur tidak konsisten di model_meta.json: "
            f"3 * {len(active_idx)} != {expected_n_features}"
        )

    model = joblib.load(model_path)
    model_n_features = getattr(model, "n_features_in_", None)
    if model_n_features is not None and int(model_n_features) != expected_n_features:
        raise ValueError(
            f"n_features model ({model_n_features}) tidak sama dengan "
            f"model_meta.json ({expected_n_features})"
        )
    return model, meta


def find_replay_csv(capture_id: str, dataset_root: Path) -> Path:
    """Locate ``csi_data.csv`` for ``capture_id`` under ``data/dataset_v2`` using rglob."""
    for p in dataset_root.rglob("csi_data.csv"):
        if p.parent.name == capture_id:
            return p
    raise FileNotFoundError(
        f"Sesi replay '{capture_id}' tidak ditemukan di {dataset_root}"
    )


def parse_serial_csv_line(line: str) -> tuple[float, float, np.ndarray] | None:
    """Validate and parse a headerless 136-column ESP32 CSI CSV serial line.

    A line is accepted ONLY if:
    1. Column count equals ``8 + csi_len`` (136) with ``csi_len == 128``.
    2. Columns 1..7 (``timestamp_ms`` .. ``channel``) are numeric.
    3. Column 8 (``src_mac``) matches ``XX:XX:XX:XX:XX:XX``.
    4. All 128 CSI values are integers in ``[-128, 127]``.

    Returns ``(device_time_s, rssi_dbm, raw_csi_128)`` or ``None`` if invalid.
    """
    stripped = line.strip()
    if not stripped:
        return None
    parts = stripped.split(",")
    if len(parts) != 8 + EXPECTED_CSI_LEN:
        return None

    # Validate columns 1..7 are numeric and csi_len == 128
    try:
        ts_ms = float(parts[0])
        int(parts[1])  # sample
        rssi = float(parts[2])
        csi_len = int(parts[3])
        int(parts[4])  # first_word_invalid
        int(parts[5])  # fw_seq
        int(parts[6])  # channel
    except ValueError:
        return None

    if csi_len != EXPECTED_CSI_LEN:
        return None
    if not MAC_PATTERN.match(parts[7].strip()):
        return None

    csi_vals = np.empty(EXPECTED_CSI_LEN, dtype=np.float64)
    try:
        for i in range(EXPECTED_CSI_LEN):
            v = int(parts[8 + i])
            if v < -128 or v > 127:
                return None
            csi_vals[i] = float(v)
    except ValueError:
        return None

    return ts_ms / 1000.0, rssi, csi_vals


def list_serial_ports() -> int:
    """List available serial ports and descriptions using pyserial."""
    try:
        from serial.tools import list_ports
    except ImportError as exc:
        print(f"[ERROR] Paket pyserial belum terpasang: {exc}", file=sys.stderr)
        return 1

    ports = list(list_ports.comports())
    if not ports:
        print("Tidak ada port serial yang terdeteksi.")
        return 0
    for p in ports:
        print(f"{p.device}: {p.description}")
    return 0


class ReplaySource:
    """Replay CSI rows from a CSV file paced by ``timestamp_ms / speed``."""

    def __init__(self, csv_path: Path, speed: float = 1.0, loop: bool = False) -> None:
        if speed <= 0:
            raise ValueError("speed must be > 0")
        self.csv_path = csv_path
        self.speed = float(speed)
        self.loop = bool(loop)
        self.non_data_count = 0

    def __iter__(self) -> Iterator[tuple[float, float, np.ndarray, float] | None]:
        """Yield ``(device_time_s, rssi_dbm, raw_csi_128, wall_received_s)``."""
        time_offset_s = 0.0
        while True:
            prev_ts_ms: float | None = None
            last_device_t = time_offset_s
            with open(self.csv_path, "r", encoding="utf-8", errors="replace") as f:
                header_line = f.readline()
                if not header_line:
                    break
                header = [c.strip() for c in header_line.split(",")]
                col_idx = {name: i for i, name in enumerate(header)}
                csi_indices = [col_idx[c] for c in CSI_COL_NAMES]
                ts_idx = col_idx["timestamp_ms"]
                rssi_idx = col_idx["rssi_dbm"]

                reader = csv.reader(f)
                for row in reader:
                    if not row:
                        continue
                    first = row[0].strip()
                    if first.startswith("META") or first.startswith("EVENT"):
                        self.non_data_count += 1
                        continue
                    ts_ms = float(row[ts_idx])
                    if prev_ts_ms is not None:
                        dt_s = max(0.0, (ts_ms - prev_ts_ms) / 1000.0)
                        sleep_s = min(dt_s / self.speed, MAX_REPLAY_SLEEP_S)
                        if sleep_s > 0:
                            time.sleep(sleep_s)
                    prev_ts_ms = ts_ms
                    device_t_s = time_offset_s + (ts_ms / 1000.0)
                    last_device_t = device_t_s
                    rssi = float(row[rssi_idx])
                    raw_csi = np.array([int(row[i]) for i in csi_indices], dtype=np.float64)
                    yield device_t_s, rssi, raw_csi, time.monotonic()

            if not self.loop:
                break
            time_offset_s = last_device_t + 0.02


class SerialSource:
    """Live ESP32 serial CSI reader with DTR/RTS disabled before ``open()``."""

    def __init__(
        self,
        port: str,
        baud: int = 921600,
        *,
        reset_on_open: bool = False,
        read_timeout_s: float = 0.5,
        reconnect_delay_s: float = SERIAL_RECONNECT_DELAY_S,
        _import_serial: bool = True,
    ) -> None:
        self._serial_mod: Any = None
        if _import_serial:
            try:
                import serial
            except ImportError as exc:
                raise RuntimeError(
                    "Paket pyserial belum terpasang. Pasang pyserial terlebih dahulu "
                    "atau gunakan --source replay."
                ) from exc
            self._serial_mod = serial
        self.port = port
        self.baud = int(baud)
        self.reset_on_open = bool(reset_on_open)
        self.read_timeout_s = float(read_timeout_s)
        self.reconnect_delay_s = float(reconnect_delay_s)
        self.non_data_count = 0

    def parse_line(self, line: str) -> tuple[float, float, np.ndarray] | None:
        """Parse one serial line using strict 136-column CSI validation."""
        parsed = parse_serial_csv_line(line)
        if parsed is None:
            self.non_data_count += 1
            return None
        return parsed

    def _open_port(self) -> Any:
        ser = self._serial_mod.Serial()
        ser.port = self.port
        ser.baudrate = self.baud
        ser.timeout = self.read_timeout_s
        ser.dtr = False
        ser.rts = False
        ser.open()
        if self.reset_on_open:
            ser.rts = True
            time.sleep(0.1)
            ser.rts = False
        return ser

    def __iter__(self) -> Iterator[tuple[float, float, np.ndarray, float] | None]:
        """Yield valid parsed frames or ``None`` on idle timeout for silence tracking."""
        ser: Any = None
        last_skipped_report = time.monotonic()
        last_valid_wall = time.monotonic()
        first_invalid_burst_wall: float | None = None
        last_invalid_warn_wall = 0.0

        try:
            while True:
                if ser is None:
                    try:
                        ser = self._open_port()
                        print(f"[INFO] Serial terhubung ke {self.port} @ {self.baud} baud (dtr=False, rts=False)")
                    except Exception as exc:
                        print(
                            f"[ERROR] Gagal membuka port serial {self.port}: {exc}. "
                            f"Mencoba ulang dalam {self.reconnect_delay_s:.0f} detik...",
                            file=sys.stderr,
                        )
                        yield None
                        time.sleep(self.reconnect_delay_s)
                        continue

                try:
                    raw_bytes = ser.readline()
                except Exception as exc:
                    print(
                        f"[ERROR] Kesalahan baca / port serial terputus ({self.port}): {exc}. "
                        f"Menyambung ulang dalam {self.reconnect_delay_s:.0f} detik...",
                        file=sys.stderr,
                    )
                    try:
                        ser.close()
                    except Exception:
                        pass
                    ser = None
                    yield None
                    time.sleep(self.reconnect_delay_s)
                    continue

                now = time.monotonic()
                if (now - last_skipped_report) >= SKIPPED_REPORT_INTERVAL_S:
                    print(f"[INFO] Baris dilewati (non-data/tidak valid): {self.non_data_count}")
                    last_skipped_report = now

                if not raw_bytes:
                    yield None
                    continue

                line = raw_bytes.decode("utf-8", errors="replace")
                parsed = self.parse_line(line)
                if parsed is not None:
                    last_valid_wall = now
                    first_invalid_burst_wall = None
                    dev_t_s, rssi, raw_csi = parsed
                    yield dev_t_s, rssi, raw_csi, now
                else:
                    if first_invalid_burst_wall is None:
                        first_invalid_burst_wall = now
                    if (
                        (now - last_valid_wall) >= INVALID_DATA_WARN_S
                        and (now - first_invalid_burst_wall) >= INVALID_DATA_WARN_S
                        and (now - last_invalid_warn_wall) >= INVALID_DATA_WARN_S
                    ):
                        print(
                            "[WARN] Data terbaca dari serial tetapi tidak ada baris lolos "
                            "validasi selama 10 detik; kemungkinan baud rate atau firmware salah.",
                            file=sys.stderr,
                        )
                        last_invalid_warn_wall = now
                    yield None
        finally:
            if ser is not None:
                try:
                    ser.close()
                except Exception:
                    pass


class TruthLogger:
    """Logs live/replay predictions with user-supplied ground-truth occupancy."""

    HEADER = [
        "waktu_dinding",
        "timestamp_perangkat",
        "p_occ",
        "occupied",
        "signal_status",
        "rate_hz",
        "truth_occupied",
        "truth_note",
    ]

    def __init__(
        self,
        truth_occupied: int,
        truth_note: str = "",
        log_dir: Path | None = None,
    ) -> None:
        self.truth_occupied = int(truth_occupied)
        self.truth_bool = bool(self.truth_occupied)
        self.truth_note = str(truth_note or "")
        self.valid_predictions = 0
        self.matched = 0
        self.mismatched = 0

        target_dir = log_dir if log_dir is not None else (REPO_ROOT / "data" / "live_logs")
        target_dir.mkdir(parents=True, exist_ok=True)
        stamp = datetime.now().strftime("%Y%m%d_%H%M%S")
        self.log_path = target_dir / f"live_{stamp}.csv"
        self._file = open(self.log_path, "w", newline="", encoding="utf-8")
        self._writer = csv.writer(self._file)
        self._writer.writerow(self.HEADER)
        self._file.flush()

    def record(
        self,
        *,
        device_timestamp_s: float | None,
        p_occ: float | None,
        occupied: bool,
        signal_status: str,
        rate_hz: float,
    ) -> None:
        wall_iso = datetime.now().strftime("%Y-%m-%dT%H:%M:%S")
        dev_ts_str = f"{device_timestamp_s:.3f}" if device_timestamp_s is not None else ""
        p_occ_str = f"{p_occ:.4f}" if p_occ is not None else ""
        self._writer.writerow(
            [
                wall_iso,
                dev_ts_str,
                p_occ_str,
                int(bool(occupied)),
                signal_status,
                round(float(rate_hz), 1),
                self.truth_occupied,
                self.truth_note,
            ]
        )
        self._file.flush()

        if signal_status == "ok":
            self.valid_predictions += 1
            if bool(occupied) == self.truth_bool:
                self.matched += 1
            else:
                self.mismatched += 1

    def format_summary(self) -> str:
        return (
            f"[TRUTH SUMMARY] prediksi_valid={self.valid_predictions}, "
            f"sesuai_truth={self.matched}, tidak_sesuai={self.mismatched}. "
            f"Ini ringkasan satu sesi, bukan ukuran akurasi. (log: {self.log_path})"
        )

    def close(self) -> None:
        try:
            self._file.close()
        except Exception:
            pass


class SupabasePoster:
    """HTTP POST sender to Supabase ``/rest/v1/deteksi`` with retry queue."""

    def __init__(
        self,
        supabase_url: str,
        secret_key: str,
        *,
        dry_run: bool = False,
        timeout_s: float = HTTP_TIMEOUT_S,
        max_queue: int = MAX_QUEUE_SIZE,
    ) -> None:
        self.endpoint = f"{supabase_url.rstrip('/')}/rest/v1/deteksi" if supabase_url else ""
        self._secret_key = secret_key
        self.dry_run = dry_run
        self.timeout_s = timeout_s
        self.queue: Deque[dict[str, Any]] = collections.deque(maxlen=max_queue)

    def _post_one(self, payload: dict[str, Any]) -> tuple[bool, int | None, str]:
        if self.dry_run:
            print(f"[DRY-RUN] {json.dumps(payload, ensure_ascii=False)}")
            return True, 200, "dry-run"

        body = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            self.endpoint,
            data=body,
            method="POST",
            headers={
                "apikey": self._secret_key,
                "Content-Type": "application/json",
                "Prefer": "return=minimal",
            },
        )
        try:
            with urllib.request.urlopen(req, timeout=self.timeout_s) as resp:
                status = int(resp.status)
                return True, status, "ok"
        except urllib.error.HTTPError as exc:
            err_body = ""
            try:
                err_body = exc.read().decode("utf-8", errors="replace").strip()
            except Exception:
                err_body = str(exc.reason)
            if exc.code == 401:
                msg = f"HTTP 401 Unauthorized: {err_body}"
            else:
                msg = f"HTTP {exc.code}: {err_body}"
            return False, int(exc.code), msg
        except Exception as exc:
            return False, None, f"Network/transport error: {exc}"

    def send_with_retry(self, payload: dict[str, Any]) -> tuple[bool, int | None, str]:
        """Flush queued rows first, then send ``payload``; enqueue on failure."""
        while self.queue:
            queued_item = self.queue[0]
            ok, _, msg = self._post_one(queued_item)
            if ok:
                self.queue.popleft()
            else:
                print(f"[ERROR] Gagal mengirim antrian ({len(self.queue)}): {msg}", file=sys.stderr)
                break

        ok, status, msg = self._post_one(payload)
        if not ok:
            print(f"[ERROR] Gagal kirim ke Supabase: {msg}", file=sys.stderr)
            self.queue.append(payload)
        return ok, status, msg


class BridgeProcessor:
    """Shared stream processor for both replay and serial CSI sources."""

    def __init__(
        self,
        *,
        model: Any,
        meta: dict[str, Any],
        poster: SupabasePoster,
        device_id: str,
        mode: str,
        smooth: int = 3,
        include_profile: bool = True,
        truth_logger: TruthLogger | None = None,
        clock: Callable[[], float] = time.monotonic,
    ) -> None:
        self.model = model
        self.poster = poster
        self.device_id = device_id
        self.mode = mode
        self.include_profile = bool(include_profile)
        self.truth_logger = truth_logger
        self.clock = clock

        self.win_s = float(meta["window_s"])
        self.step_s = float(meta["step_s"])
        self.min_samples = int(meta["min_samples"])
        self.max_gap_s = float(meta["max_gap_s"])
        self.active_idx = [int(i) for i in meta["active_subcarrier_idx"]]
        self.model_version = str(meta["model_version"])

        classes = list(getattr(model, "classes_", meta.get("classes", [0, 1])))
        self.class1_idx = classes.index(1)
        self.smoother = ProbabilitySmoother(window_size=smooth)

        self.buf_t: Deque[float] = collections.deque()
        self.buf_rssi: Deque[float] = collections.deque()
        self.buf_raw: Deque[np.ndarray] = collections.deque()

        self.prev_dev_t: float | None = None
        self.next_eval_t: float | None = None
        self.last_valid_occupied: bool | None = None
        self.last_data_wall: float | None = None
        self.last_silence_gap_sent_wall: float | None = None
        self.offline_sent = False
        self.reboot_count = 0

        self.latencies_ms: list[float] = []
        self.payload_sizes_bytes: list[int] = []
        self.last_latency_report = self.clock()

    def _emit_payload(
        self,
        payload: dict[str, Any],
        *,
        wall_recv_t: float,
        dev_t: float | None,
        p_occ: float | None,
    ) -> None:
        payload_bytes = len(json.dumps(payload).encode("utf-8"))
        self.payload_sizes_bytes.append(payload_bytes)
        self.poster.send_with_retry(payload)
        post_done_t = self.clock()
        self.latencies_ms.append((post_done_t - wall_recv_t) * 1000.0)

        p_occ_log = f"{p_occ:.3f}" if p_occ is not None else "-"
        now_str = time.strftime("%H:%M:%S")
        print(
            f"[{now_str}] occupied={payload['occupied']} p_occ={p_occ_log} "
            f"signal_status={payload['signal_status']} rate_hz={payload['rate_hz']}"
        )

        if self.truth_logger is not None:
            self.truth_logger.record(
                device_timestamp_s=dev_t,
                p_occ=p_occ,
                occupied=payload["occupied"],
                signal_status=payload["signal_status"],
                rate_hz=payload["rate_hz"],
            )

        if (post_done_t - self.last_latency_report) >= LATENCY_REPORT_INTERVAL_S and self.latencies_ms:
            arr_lat = np.asarray(self.latencies_ms, dtype=np.float64)
            med_ms = float(np.median(arr_lat))
            p95_ms = float(np.percentile(arr_lat, 95))
            avg_payload_bytes = float(np.mean(self.payload_sizes_bytes))
            print(
                f"[LATENCY-LAPTOP] n={len(self.latencies_ms)} median={med_ms:.1f}ms "
                f"p95={p95_ms:.1f}ms (sisi laptop saja, bukan sampai layar ponsel)"
            )
            print(
                f"[PAYLOAD-SIZE] n={len(self.payload_sizes_bytes)} avg={avg_payload_bytes:.1f} bytes"
            )
            self.latencies_ms.clear()
            self.payload_sizes_bytes.clear()
            self.last_latency_report = post_done_t

    def handle_idle(self, now_wall: float | None = None) -> None:
        """Check wall-clock silence durations: 3s -> gap, 10s -> offline once."""
        if self.last_data_wall is None or self.last_valid_occupied is None:
            return
        now = self.clock() if now_wall is None else now_wall
        silent_s = now - self.last_data_wall

        if silent_s >= SILENCE_OFFLINE_S:
            if not self.offline_sent:
                payload = build_payload(
                    device_id=self.device_id,
                    occupied=self.last_valid_occupied,
                    confidence=None,
                    rssi=None,
                    rate_hz=0.0,
                    signal_status="offline",
                    model_version=self.model_version,
                    mode=self.mode,
                    include_profile=self.include_profile,
                )
                self._emit_payload(payload, wall_recv_t=now, dev_t=self.prev_dev_t, p_occ=None)
                self.offline_sent = True
            return

        if silent_s >= SILENCE_GAP_S:
            if (
                self.last_silence_gap_sent_wall is None
                or (now - self.last_silence_gap_sent_wall) >= self.step_s
            ):
                payload = build_payload(
                    device_id=self.device_id,
                    occupied=self.last_valid_occupied,
                    confidence=None,
                    rssi=None,
                    rate_hz=0.0,
                    signal_status="gap",
                    model_version=self.model_version,
                    mode=self.mode,
                    include_profile=self.include_profile,
                )
                self._emit_payload(payload, wall_recv_t=now, dev_t=self.prev_dev_t, p_occ=None)
                self.last_silence_gap_sent_wall = now

    def handle_sample(
        self, dev_t: float, rssi: float, raw_csi: np.ndarray, wall_recv_t: float
    ) -> None:
        """Process one valid CSI sample through reboot check, buffering, and windowing."""
        self.last_data_wall = wall_recv_t
        self.last_silence_gap_sent_wall = None
        self.offline_sent = False

        if self.prev_dev_t is not None and (self.prev_dev_t - dev_t) > REBOOT_DROP_THRESHOLD_S:
            drop_ms = (self.prev_dev_t - dev_t) * 1000.0
            self.buf_t.clear()
            self.buf_rssi.clear()
            self.buf_raw.clear()
            self.next_eval_t = None
            self.reboot_count += 1
            print(
                f"[WARN] Perangkat terdeteksi reboot (timestamp turun {drop_ms:.0f} ms); "
                "buffer dikosongkan."
            )

        self.prev_dev_t = dev_t
        self.buf_t.append(dev_t)
        self.buf_rssi.append(rssi)
        self.buf_raw.append(raw_csi)

        if self.next_eval_t is None:
            self.next_eval_t = dev_t + self.win_s

        while dev_t >= self.next_eval_t:
            w_end = self.next_eval_t
            w_start = w_end - self.win_s

            while self.buf_t and self.buf_t[0] < (w_start - 1.0):
                self.buf_t.popleft()
                self.buf_rssi.popleft()
                self.buf_raw.popleft()

            t_arr = np.asarray(self.buf_t, dtype=np.float64)
            i0 = int(np.searchsorted(t_arr, w_start, side="left"))
            i1 = int(np.searchsorted(t_arr, w_end, side="left"))

            t_win = t_arr[i0:i1]
            rssi_win = np.asarray(list(self.buf_rssi)[i0:i1], dtype=np.float64)
            rssi_mean, rate_hz = compute_window_metrics(t_win, rssi_win)

            is_valid = False
            if t_win.size >= self.min_samples:
                diffs = np.diff(t_win)
                if diffs.size == 0 or float(np.max(diffs)) <= self.max_gap_s:
                    is_valid = True

            payload: dict[str, Any] | None = None
            p_occ_val: float | None = None
            if is_valid:
                raw_win = np.stack(list(self.buf_raw)[i0:i1], axis=0)
                amp_win = wf.amplitude(raw_win)
                feat = wf.window_features(amp_win, self.active_idx)
                proba = float(self.model.predict_proba(feat.reshape(1, -1))[0, self.class1_idx])
                p_occ_val, occupied, confidence = self.smoother.update(proba)
                self.last_valid_occupied = occupied
                profil_amp, profil_var = (
                    extract_subcarrier_profiles(feat, len(self.active_idx))
                    if self.include_profile
                    else (None, None)
                )
                payload = build_payload(
                    device_id=self.device_id,
                    occupied=occupied,
                    confidence=confidence,
                    rssi=rssi_mean,
                    rate_hz=rate_hz,
                    signal_status="ok",
                    model_version=self.model_version,
                    mode=self.mode,
                    profil_amp=profil_amp,
                    profil_var=profil_var,
                    include_profile=self.include_profile,
                )
            elif self.last_valid_occupied is not None:
                payload = build_payload(
                    device_id=self.device_id,
                    occupied=self.last_valid_occupied,
                    confidence=None,
                    rssi=rssi_mean,
                    rate_hz=rate_hz,
                    signal_status="gap",
                    model_version=self.model_version,
                    mode=self.mode,
                    include_profile=self.include_profile,
                )

            if payload is not None:
                self._emit_payload(
                    payload,
                    wall_recv_t=wall_recv_t,
                    dev_t=w_end,
                    p_occ=p_occ_val,
                )

            self.next_eval_t += self.step_s

    def process_stream(
        self, source: Iterable[tuple[float, float, np.ndarray, float] | None]
    ) -> None:
        """Consume a replay or serial source stream through the unified pipeline."""
        try:
            for item in source:
                if item is None:
                    self.handle_idle()
                else:
                    dev_t, rssi, raw_csi, wall_recv_t = item
                    self.handle_sample(dev_t, rssi, raw_csi, wall_recv_t)
        except KeyboardInterrupt:
            print("\n[INFO] Dihentikan oleh pengguna (Ctrl+C).")
        finally:
            if self.truth_logger is not None:
                print(self.truth_logger.format_summary())
                self.truth_logger.close()


def run_check(poster: SupabasePoster, *, include_profile: bool = True) -> int:
    """Send one connection-test row and print HTTP status."""
    payload = build_payload(
        device_id="conn-test",
        occupied=False,
        confidence=None,
        rssi=None,
        rate_hz=0.0,
        signal_status="ok",
        model_version="conn-test",
        mode="synthetic",
        include_profile=include_profile,
    )
    ok, status, msg = poster.send_with_retry(payload)
    print(f"[CHECK] ok={ok} http_status={status} detail={msg}")
    return 0 if ok else 1


def run_bridge(args: argparse.Namespace, poster: SupabasePoster) -> int:
    """Run main replay/serial inference loop via shared ``BridgeProcessor``."""
    model_dir = Path(args.model_dir)
    if not model_dir.is_absolute():
        model_dir = REPO_ROOT / model_dir
    model, meta = load_model_and_meta(model_dir)

    if args.source == "replay":
        if not args.replay_session:
            raise ValueError("--replay-session wajib diisi untuk --source replay")
        csv_path = find_replay_csv(args.replay_session, REPO_ROOT / "data" / "dataset_v2")
        source: Any = ReplaySource(csv_path, speed=args.speed, loop=args.loop)
        default_mode = "replay"
    else:
        if not args.port:
            raise ValueError("--port wajib diisi untuk --source serial")
        source = SerialSource(
            port=args.port,
            baud=args.baud,
            reset_on_open=args.reset_on_open,
        )
        default_mode = "live"

    mode = args.mode_override or default_mode
    truth_logger = (
        TruthLogger(truth_occupied=args.truth_occupied, truth_note=args.truth_note)
        if args.truth_occupied is not None
        else None
    )

    processor = BridgeProcessor(
        model=model,
        meta=meta,
        poster=poster,
        device_id=args.device_id,
        mode=mode,
        smooth=args.smooth,
        include_profile=not args.no_profile,
        truth_logger=truth_logger,
    )
    processor.process_stream(source)

    if getattr(source, "non_data_count", 0) > 0:
        print(f"[INFO] Baris dilewati (non-data/tidak valid): {source.non_data_count}")
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="WiFiSENSE Live/Replay Bridge")
    parser.add_argument("--source", choices=["replay", "serial"], default=None)
    parser.add_argument("--replay-session", type=str, default=None)
    parser.add_argument("--speed", type=float, default=1.0)
    parser.add_argument("--loop", action="store_true")
    parser.add_argument("--port", type=str, default=None)
    parser.add_argument("--baud", type=int, default=921600)
    parser.add_argument(
        "--reset-on-open",
        action="store_true",
        help="Berikan satu pulsa RTS saat membuka port serial (bawaan mati).",
    )
    parser.add_argument(
        "--list-ports",
        action="store_true",
        help="Cetak daftar port serial yang tersedia lalu keluar.",
    )
    parser.add_argument("--model-dir", type=str, default="models")
    parser.add_argument("--device-id", type=str, default="esp32-rx-01")
    parser.add_argument("--smooth", type=int, default=3)
    parser.add_argument(
        "--mode-override", choices=["replay", "live", "synthetic"], default=None
    )
    parser.add_argument("--truth-occupied", type=int, choices=[0, 1], default=None)
    parser.add_argument("--truth-note", type=str, default="")
    parser.add_argument(
        "--no-profile",
        action="store_true",
        help="Jangan kirim kolom profil_amp dan profil_var ke Supabase.",
    )
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--check", action="store_true")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if args.list_ports:
        return list_serial_ports()

    env = load_env_file(REPO_ROOT / ".env")
    supabase_url = env.get("SUPABASE_URL", "").strip()
    secret_key = env.get("SUPABASE_SECRET_KEY", "").strip()

    if not args.dry_run and (not supabase_url or not secret_key):
        print(
            "[ERROR] SUPABASE_URL dan SUPABASE_SECRET_KEY harus diisi di file .env "
            "di root repo (atau gunakan --dry-run untuk pengujian tanpa jaringan).",
            file=sys.stderr,
        )
        return 1

    poster = SupabasePoster(supabase_url, secret_key, dry_run=args.dry_run)
    if args.check:
        return run_check(poster, include_profile=not args.no_profile)

    if not args.source:
        print(
            "[ERROR] Pilih --source replay atau --source serial (atau --check / --list-ports).",
            file=sys.stderr,
        )
        return 1

    return run_bridge(args, poster)


if __name__ == "__main__":
    raise SystemExit(main())
