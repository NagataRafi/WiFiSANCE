"""WiFiSENSE live/replay inference bridge to Supabase ``deteksi`` table.

Reads CSI frames from a replay CSV session (``data/dataset_v2``) or serial
interface, extracts windowed features via ``wifisense_features.py``, runs the
binary occupancy classifier (``models/model.joblib``), and sends detection rows
to Supabase REST API using the Python standard library (``urllib``).

Notes
-----
- The current model is binary (empty vs. occupied) and still under validation.
- No accuracy claims are made in logs or payloads.
- ``pyserial`` is imported lazily only when ``--source serial`` is selected.
"""

from __future__ import annotations

import argparse
import collections
import csv
import json
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path
from typing import Any, Deque, Iterator

import numpy as np

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parents[1]
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import wifisense_features as wf  # noqa: E402

CSI_COL_NAMES = [f"csi_{i}" for i in range(128)]
MAX_REPLAY_SLEEP_S = 3.0
HTTP_TIMEOUT_S = 5.0
MAX_QUEUE_SIZE = 100
LATENCY_REPORT_INTERVAL_S = 60.0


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
) -> dict[str, Any]:
    """Build a row payload matching the Supabase ``deteksi`` table."""
    if signal_status not in ("ok", "gap"):
        raise ValueError(f"Invalid signal_status: {signal_status}")
    if mode not in ("replay", "live", "synthetic"):
        raise ValueError(f"Invalid mode: {mode}")
    return {
        "device_id": device_id,
        "occupied": bool(occupied),
        "jumlah_orang": None,
        "confidence": None if signal_status == "gap" else confidence,
        "rssi": rssi,
        "rate_hz": round(float(rate_hz), 1),
        "signal_status": signal_status,
        "model_version": model_version,
        "mode": mode,
    }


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


class ReplaySource:
    """Replay CSI rows from a CSV file paced by ``timestamp_ms / speed``."""

    def __init__(self, csv_path: Path, speed: float = 1.0, loop: bool = False) -> None:
        if speed <= 0:
            raise ValueError("speed must be > 0")
        self.csv_path = csv_path
        self.speed = float(speed)
        self.loop = bool(loop)
        self.non_data_count = 0

    def __iter__(self) -> Iterator[tuple[float, float, np.ndarray, float]]:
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
    """Placeholder serial source until live firmware serial line format is confirmed."""

    def __init__(self, port: str, baud: int = 921600) -> None:
        try:
            import serial  # noqa: F401
        except ImportError as exc:
            raise RuntimeError(
                "Paket pyserial belum terpasang. Pasang pyserial terlebih dahulu "
                "atau gunakan --source replay."
            ) from exc
        self.port = port
        self.baud = baud
        self.non_data_count = 0

    def parse_line(self, line: str) -> tuple[float, float, np.ndarray] | None:
        """Parse one serial line; ignores META/EVENT lines and counts them."""
        stripped = line.strip()
        if not stripped or stripped.startswith("META") or stripped.startswith("EVENT"):
            self.non_data_count += 1
            return None
        raise NotImplementedError(
            "Format baris serial dari firmware ESP32 belum terdokumentasi di "
            "docs/DATA_FORMAT.md maupun source firmware di repo. "
            "Konfirmasi format baris serial dari firmware terlebih dahulu sebelum "
            "menggunakan --source serial."
        )

    def __iter__(self) -> Iterator[tuple[float, float, np.ndarray, float]]:
        self.parse_line("DATA_PLACEHOLDER")
        return iter(())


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


def run_check(poster: SupabasePoster) -> int:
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
    )
    ok, status, msg = poster.send_with_retry(payload)
    print(f"[CHECK] ok={ok} http_status={status} detail={msg}")
    return 0 if ok else 1


def run_bridge(args: argparse.Namespace, poster: SupabasePoster) -> int:
    """Run main replay/serial inference loop."""
    model_dir = Path(args.model_dir)
    if not model_dir.is_absolute():
        model_dir = REPO_ROOT / model_dir
    model, meta = load_model_and_meta(model_dir)

    win_s = float(meta["window_s"])
    step_s = float(meta["step_s"])
    min_samples = int(meta["min_samples"])
    max_gap_s = float(meta["max_gap_s"])
    active_idx = [int(i) for i in meta["active_subcarrier_idx"]]
    model_version = str(meta["model_version"])

    classes = list(getattr(model, "classes_", meta.get("classes", [0, 1])))
    class1_idx = classes.index(1)

    if args.source == "replay":
        if not args.replay_session:
            raise ValueError("--replay-session wajib diisi untuk --source replay")
        csv_path = find_replay_csv(args.replay_session, REPO_ROOT / "data" / "dataset_v2")
        source: Any = ReplaySource(csv_path, speed=args.speed, loop=args.loop)
        default_mode = "replay"
    else:
        if not args.port:
            raise ValueError("--port wajib diisi untuk --source serial")
        source = SerialSource(port=args.port, baud=args.baud)
        default_mode = "live"

    mode = args.mode_override or default_mode
    smoother = ProbabilitySmoother(window_size=args.smooth)

    buf_t: Deque[float] = collections.deque()
    buf_rssi: Deque[float] = collections.deque()
    buf_raw: Deque[np.ndarray] = collections.deque()

    next_eval_t: float | None = None
    last_valid_occupied: bool | None = None
    latencies_ms: list[float] = []
    last_latency_report = time.monotonic()

    for dev_t, rssi, raw_csi, wall_recv_t in source:
        buf_t.append(dev_t)
        buf_rssi.append(rssi)
        buf_raw.append(raw_csi)

        if next_eval_t is None:
            next_eval_t = dev_t + win_s

        while dev_t >= next_eval_t:
            w_end = next_eval_t
            w_start = w_end - win_s

            # Drop samples older than w_start - 1s to keep buffer bounded
            while buf_t and buf_t[0] < (w_start - 1.0):
                buf_t.popleft()
                buf_rssi.popleft()
                buf_raw.popleft()

            t_arr = np.asarray(buf_t, dtype=np.float64)
            i0 = int(np.searchsorted(t_arr, w_start, side="left"))
            i1 = int(np.searchsorted(t_arr, w_end, side="left"))

            t_win = t_arr[i0:i1]
            rssi_win = np.asarray(list(buf_rssi)[i0:i1], dtype=np.float64)
            rssi_mean, rate_hz = compute_window_metrics(t_win, rssi_win)

            is_valid = False
            if t_win.size >= min_samples:
                diffs = np.diff(t_win)
                if diffs.size == 0 or float(np.max(diffs)) <= max_gap_s:
                    is_valid = True

            payload: dict[str, Any] | None = None
            p_occ_log = "-"
            if is_valid:
                raw_win = np.stack(list(buf_raw)[i0:i1], axis=0)
                amp_win = wf.amplitude(raw_win)
                feat = wf.window_features(amp_win, active_idx)
                proba = float(model.predict_proba(feat.reshape(1, -1))[0, class1_idx])
                p_occ, occupied, confidence = smoother.update(proba)
                last_valid_occupied = occupied
                p_occ_log = f"{p_occ:.3f}"
                payload = build_payload(
                    device_id=args.device_id,
                    occupied=occupied,
                    confidence=confidence,
                    rssi=rssi_mean,
                    rate_hz=rate_hz,
                    signal_status="ok",
                    model_version=model_version,
                    mode=mode,
                )
            elif last_valid_occupied is not None:
                payload = build_payload(
                    device_id=args.device_id,
                    occupied=last_valid_occupied,
                    confidence=None,
                    rssi=rssi_mean,
                    rate_hz=rate_hz,
                    signal_status="gap",
                    model_version=model_version,
                    mode=mode,
                )

            if payload is not None:
                poster.send_with_retry(payload)
                post_done_t = time.monotonic()
                latencies_ms.append((post_done_t - wall_recv_t) * 1000.0)
                now_str = time.strftime("%H:%M:%S")
                print(
                    f"[{now_str}] occupied={payload['occupied']} p_occ={p_occ_log} "
                    f"signal_status={payload['signal_status']} rate_hz={payload['rate_hz']}"
                )

                if (post_done_t - last_latency_report) >= LATENCY_REPORT_INTERVAL_S and latencies_ms:
                    arr_lat = np.asarray(latencies_ms, dtype=np.float64)
                    med_ms = float(np.median(arr_lat))
                    p95_ms = float(np.percentile(arr_lat, 95))
                    print(
                        f"[LATENCY-LAPTOP] n={len(latencies_ms)} median={med_ms:.1f}ms "
                        f"p95={p95_ms:.1f}ms (sisi laptop saja, bukan sampai layar ponsel)"
                    )
                    latencies_ms.clear()
                    last_latency_report = post_done_t

            next_eval_t += step_s

    if source.non_data_count > 0:
        print(f"[INFO] Baris non-data (META/EVENT) diabaikan: {source.non_data_count}")
    return 0


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="WiFiSENSE Live/Replay Bridge")
    parser.add_argument("--source", choices=["replay", "serial"], default=None)
    parser.add_argument("--replay-session", type=str, default=None)
    parser.add_argument("--speed", type=float, default=1.0)
    parser.add_argument("--loop", action="store_true")
    parser.add_argument("--port", type=str, default=None)
    parser.add_argument("--baud", type=int, default=921600)
    parser.add_argument("--model-dir", type=str, default="models")
    parser.add_argument("--device-id", type=str, default="esp32-rx-01")
    parser.add_argument("--smooth", type=int, default=3)
    parser.add_argument(
        "--mode-override", choices=["replay", "live", "synthetic"], default=None
    )
    parser.add_argument("--dry-run", action="store_true")
    parser.add_argument("--check", action="store_true")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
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
        return run_check(poster)

    if not args.source:
        print("[ERROR] Pilih --source replay atau --source serial (atau --check).", file=sys.stderr)
        return 1

    return run_bridge(args, poster)


if __name__ == "__main__":
    raise SystemExit(main())
