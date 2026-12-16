"""Unit tests for wifisense_features.py and live_bridge.py (no network calls)."""

from __future__ import annotations

import contextlib
import io
import json
import sys
import tempfile
import unittest
from pathlib import Path

import numpy as np
import pandas as pd

REPO_ROOT = Path(__file__).resolve().parents[1]
SCRIPTS_DIR = REPO_ROOT / "analysis" / "scripts"
if str(SCRIPTS_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPTS_DIR))

import live_bridge as lb  # noqa: E402
import wifisense_features as wf  # noqa: E402


EXPECTED_PAYLOAD_KEYS = {
    "device_id",
    "occupied",
    "jumlah_orang",
    "confidence",
    "rssi",
    "rate_hz",
    "signal_status",
    "model_version",
    "mode",
}


class TestLiveBridge(unittest.TestCase):
    def test_01_feature_parity_with_golden_session(self) -> None:
        meta_path = REPO_ROOT / "models" / "model_meta.json"
        dataset_root = REPO_ROOT / "data" / "dataset_v2"
        if not meta_path.is_file() or not dataset_root.is_dir():
            self.skipTest("models/model_meta.json atau data/dataset_v2 tidak tersedia")

        with open(meta_path, "r", encoding="utf-8") as f:
            meta = json.load(f)

        golden_session = meta.get("golden_session")
        golden_list = meta.get("golden", [])
        if not golden_session or not golden_list:
            self.skipTest("golden_session atau golden tidak tersedia di model_meta.json")

        try:
            csv_path = lb.find_replay_csv(golden_session, dataset_root)
        except FileNotFoundError as exc:
            self.skipTest(str(exc))

        df = pd.read_csv(csv_path)
        t = df["timestamp_ms"].to_numpy(dtype=np.float64) / 1000.0
        raw = df[[f"csi_{i}" for i in range(128)]].to_numpy(dtype=np.float64)
        amp = wf.amplitude(raw)
        wins = wf.make_windows(
            t,
            win_s=float(meta["window_s"]),
            step_s=float(meta["step_s"]),
            min_samples=int(meta["min_samples"]),
            max_gap_s=float(meta["max_gap_s"]),
        )
        self.assertGreaterEqual(len(wins), 5)

        active_idx = meta["active_subcarrier_idx"]
        for g in golden_list[:5]:
            k = int(g["k"])
            i0, i1 = wins[k]
            feat = wf.window_features(amp[i0:i1], active_idx)
            expected = np.asarray(g["features"], dtype=np.float64)
            self.assertEqual(feat.shape, expected.shape)
            max_diff = float(np.max(np.abs(feat - expected)))
            self.assertLessEqual(
                max_diff,
                1e-4,
                f"Golden window k={k} mismatch: max_abs_diff={max_diff:.6f}",
            )

    def test_02_make_windows_gap_min_samples_and_regular_50hz(self) -> None:
        # Regular 50 Hz series of 20.0 s (1001 samples: 0.00, 0.02, ..., 20.00)
        # win_s=5.0, step_s=2.5 -> starts at 0.0, 2.5, 5.0, 7.5, 10.0, 12.5, 15.0 (7 windows)
        t_reg = np.arange(0, 1001, dtype=np.float64) * 0.02
        wins_reg = wf.make_windows(t_reg, win_s=5.0, step_s=2.5, min_samples=100, max_gap_s=1.0)
        self.assertEqual(len(wins_reg), 7)

        # Insert a 1.2 s gap inside [5.0, 10.0) by removing samples in (6.0, 7.2)
        t_gap = t_reg[(t_reg <= 6.0) | (t_reg >= 7.2)]
        wins_gap = wf.make_windows(t_gap, win_s=5.0, step_s=2.5, min_samples=100, max_gap_s=1.0)
        # Windows [2.5, 7.5) and [5.0, 10.0) both span the 1.2s gap and must be dropped -> 5 left
        self.assertEqual(len(wins_gap), 5)

        # Too few samples: 10 Hz over 10 s -> ~50 samples per 5 s window < min_samples=100
        t_sparse = np.arange(0, 101, dtype=np.float64) * 0.1
        wins_sparse = wf.make_windows(
            t_sparse, win_s=5.0, step_s=2.5, min_samples=100, max_gap_s=1.0
        )
        self.assertEqual(len(wins_sparse), 0)

    def test_03_probability_smoothing(self) -> None:
        smoother = lb.ProbabilitySmoother(window_size=3)

        p1, occ1, conf1 = smoother.update(0.20)
        self.assertAlmostEqual(p1, 0.20, places=6)
        self.assertFalse(occ1)
        self.assertAlmostEqual(conf1, 80.0, places=1)

        p2, occ2, conf2 = smoother.update(0.60)
        self.assertAlmostEqual(p2, 0.40, places=6)
        self.assertFalse(occ2)
        self.assertAlmostEqual(conf2, 60.0, places=1)

        p3, occ3, conf3 = smoother.update(0.95)
        self.assertAlmostEqual(p3, (0.20 + 0.60 + 0.95) / 3.0, places=6)
        self.assertTrue(occ3)
        self.assertAlmostEqual(conf3, round(100.0 * p3, 1), places=1)

        # Fourth value drops the first (0.20): mean(0.60, 0.95, 0.85) = 0.80
        p4, occ4, conf4 = smoother.update(0.85)
        self.assertAlmostEqual(p4, 0.80, places=6)
        self.assertTrue(occ4)
        self.assertAlmostEqual(conf4, 80.0, places=1)

    def test_04_payload_schema_and_gap_rules(self) -> None:
        ok_payload = lb.build_payload(
            device_id="esp32-rx-01",
            occupied=True,
            confidence=82.4,
            rssi=-74,
            rate_hz=49.5,
            signal_status="ok",
            model_version="pilot-v2-rf-binary",
            mode="replay",
        )
        self.assertEqual(set(ok_payload.keys()), EXPECTED_PAYLOAD_KEYS)
        self.assertIsNone(ok_payload["jumlah_orang"])
        self.assertGreaterEqual(ok_payload["confidence"], 0.0)
        self.assertLessEqual(ok_payload["confidence"], 100.0)
        self.assertIn(ok_payload["signal_status"], ("ok", "gap"))
        self.assertIn(ok_payload["mode"], ("replay", "live", "synthetic"))

        gap_payload = lb.build_payload(
            device_id="esp32-rx-01",
            occupied=True,
            confidence=99.0,  # must be forced to None when signal_status == "gap"
            rssi=-75,
            rate_hz=12.3,
            signal_status="gap",
            model_version="pilot-v2-rf-binary",
            mode="live",
        )
        self.assertEqual(set(gap_payload.keys()), EXPECTED_PAYLOAD_KEYS)
        self.assertIsNone(gap_payload["jumlah_orang"])
        self.assertIsNone(gap_payload["confidence"])
        self.assertEqual(gap_payload["signal_status"], "gap")

    def test_05_env_parser_never_prints_values(self) -> None:
        dummy_secret = "SUPER_SECRET_KEY_DO_NOT_PRINT_987654"
        with tempfile.TemporaryDirectory() as tmp:
            env_file = Path(tmp) / ".env"
            env_file.write_text(
                "# comment line\n\n"
                "SUPABASE_URL=https://example.supabase.co\n"
                f'SUPABASE_SECRET_KEY="{dummy_secret}"\n',
                encoding="utf-8",
            )
            out_buf = io.StringIO()
            err_buf = io.StringIO()
            with contextlib.redirect_stdout(out_buf), contextlib.redirect_stderr(err_buf):
                parsed = lb.load_env_file(env_file)

            self.assertEqual(parsed.get("SUPABASE_URL"), "https://example.supabase.co")
            self.assertEqual(parsed.get("SUPABASE_SECRET_KEY"), dummy_secret)
            self.assertNotIn(dummy_secret, out_buf.getvalue())
            self.assertNotIn(dummy_secret, err_buf.getvalue())
            self.assertEqual(out_buf.getvalue(), "")
            self.assertEqual(err_buf.getvalue(), "")

    def test_06_serial_parse_line_valid_and_invalid(self) -> None:
        dataset_root = REPO_ROOT / "data" / "dataset_v2"
        csv_files = list(dataset_root.rglob("csi_data.csv"))
        if not csv_files:
            self.skipTest("data/dataset_v2 tidak tersedia")
        with open(csv_files[0], "r", encoding="utf-8") as f:
            _header = f.readline()
            first_data_row = f.readline().strip()

        src = lb.SerialSource(port="COM99", _import_serial=False)

        # Valid line with CRLF
        parsed = src.parse_line(first_data_row + "\r\n")
        self.assertIsNotNone(parsed)
        dev_t_s, rssi, raw_csi = parsed
        self.assertGreater(dev_t_s, 0.0)
        self.assertEqual(raw_csi.shape, (128,))
        self.assertEqual(src.non_data_count, 0)

        # Invalid: text log line
        self.assertIsNone(src.parse_line("I (2299) wifi_csi: ready\r\n"))
        # Invalid: META line
        self.assertIsNone(src.parse_line("META,boot_ms=1000,channel=6\r\n"))
        # Invalid: wrong column count (truncated)
        parts = first_data_row.split(",")
        self.assertIsNone(src.parse_line(",".join(parts[:-1]) + "\r\n"))
        # Invalid: CSI value > 127
        bad_high = list(parts)
        bad_high[10] = "128"
        self.assertIsNone(src.parse_line(",".join(bad_high) + "\r\n"))
        # Invalid: CSI value < -128
        bad_low = list(parts)
        bad_low[10] = "-129"
        self.assertIsNone(src.parse_line(",".join(bad_low) + "\r\n"))
        # Invalid: corrupted non-numeric column
        bad_corrupt = list(parts)
        bad_corrupt[2] = "not_a_number"
        self.assertIsNone(src.parse_line(",".join(bad_corrupt) + "\r\n"))
        # Invalid: bad MAC address
        bad_mac = list(parts)
        bad_mac[7] = "not-a-mac"
        self.assertIsNone(src.parse_line(",".join(bad_mac) + "\r\n"))

        self.assertEqual(src.non_data_count, 7)

    def test_07_gap_and_offline_silence_logic(self) -> None:
        class DummyModel:
            classes_ = np.array([0, 1])

            def predict_proba(self, X: np.ndarray) -> np.ndarray:
                return np.array([[0.2, 0.8]])

        class RecordingPoster(lb.SupabasePoster):
            def __init__(self) -> None:
                super().__init__("", "", dry_run=True)
                self.sent: list[dict] = []

            def send_with_retry(self, payload: dict) -> tuple[bool, int | None, str]:
                self.sent.append(payload)
                return True, 200, "ok"

        fake_now = [100.0]
        meta = {
            "window_s": 1.0,
            "step_s": 1.0,
            "min_samples": 10,
            "max_gap_s": 0.5,
            "active_subcarrier_idx": list(range(4, 32)),
            "model_version": "test-bin",
        }
        poster = RecordingPoster()
        proc = lb.BridgeProcessor(
            model=DummyModel(),
            meta=meta,
            poster=poster,
            device_id="esp32-test",
            mode="live",
            smooth=1,
            clock=lambda: fake_now[0],
        )

        # Feed 25 samples over 1.2 s so 1 valid window is emitted
        raw_zeros = np.zeros(128, dtype=np.float64)
        for i in range(25):
            fake_now[0] = 100.0 + i * 0.05
            proc.handle_sample(i * 0.05, -70.0, raw_zeros, fake_now[0])

        self.assertEqual(len(poster.sent), 1)
        self.assertEqual(poster.sent[0]["signal_status"], "ok")
        self.assertTrue(poster.sent[0]["occupied"])

        last_wall = fake_now[0]
        # 2.0 s silence -> nothing new
        fake_now[0] = last_wall + 2.0
        proc.handle_idle(fake_now[0])
        self.assertEqual(len(poster.sent), 1)

        # 3.5 s silence -> emits gap with last valid occupied and confidence=None
        fake_now[0] = last_wall + 3.5
        proc.handle_idle(fake_now[0])
        self.assertEqual(len(poster.sent), 2)
        self.assertEqual(poster.sent[-1]["signal_status"], "gap")
        self.assertTrue(poster.sent[-1]["occupied"])
        self.assertIsNone(poster.sent[-1]["confidence"])
        self.assertIsNone(poster.sent[-1]["jumlah_orang"])

        # 10.5 s silence -> emits offline ONCE
        fake_now[0] = last_wall + 10.5
        proc.handle_idle(fake_now[0])
        self.assertEqual(len(poster.sent), 3)
        self.assertEqual(poster.sent[-1]["signal_status"], "offline")
        self.assertIsNone(poster.sent[-1]["confidence"])

        # 15.0 s silence -> stays silent (no second offline)
        fake_now[0] = last_wall + 15.0
        proc.handle_idle(fake_now[0])
        self.assertEqual(len(poster.sent), 3)

    def test_08_device_reboot_clears_buffer_and_continues(self) -> None:
        class DummyModel:
            classes_ = np.array([0, 1])

            def predict_proba(self, X: np.ndarray) -> np.ndarray:
                return np.array([[0.9, 0.1]])

        class RecordingPoster(lb.SupabasePoster):
            def __init__(self) -> None:
                super().__init__("", "", dry_run=True)
                self.sent: list[dict] = []

            def send_with_retry(self, payload: dict) -> tuple[bool, int | None, str]:
                self.sent.append(payload)
                return True, 200, "ok"

        meta = {
            "window_s": 1.0,
            "step_s": 1.0,
            "min_samples": 10,
            "max_gap_s": 0.5,
            "active_subcarrier_idx": list(range(4, 32)),
            "model_version": "test-bin",
        }
        poster = RecordingPoster()
        proc = lb.BridgeProcessor(
            model=DummyModel(),
            meta=meta,
            poster=poster,
            device_id="esp32-test",
            mode="live",
            smooth=1,
        )
        raw_zeros = np.zeros(128, dtype=np.float64)

        # Before reboot: timestamps 50.0 .. 50.5 s
        for i in range(11):
            proc.handle_sample(50.0 + i * 0.05, -72.0, raw_zeros, 200.0 + i * 0.05)
        self.assertEqual(proc.reboot_count, 0)
        self.assertEqual(len(proc.buf_t), 11)

        # Reboot: timestamp drops to 0.1 s (drop > 1000 ms)
        proc.handle_sample(0.10, -72.0, raw_zeros, 201.0)
        self.assertEqual(proc.reboot_count, 1)
        self.assertEqual(len(proc.buf_t), 1)

        # Continue after reboot: 25 samples -> valid window emitted cleanly
        for i in range(1, 25):
            proc.handle_sample(0.10 + i * 0.05, -72.0, raw_zeros, 201.0 + i * 0.05)
        self.assertGreaterEqual(len(poster.sent), 1)
        self.assertEqual(poster.sent[-1]["signal_status"], "ok")

    def test_09_truth_logger_and_summary(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            logger = lb.TruthLogger(truth_occupied=1, truth_note="uji ruangan", log_dir=Path(tmp))
            logger.record(device_timestamp_s=10.0, p_occ=0.85, occupied=True, signal_status="ok", rate_hz=49.5)
            logger.record(device_timestamp_s=12.5, p_occ=0.30, occupied=False, signal_status="ok", rate_hz=49.2)
            logger.record(device_timestamp_s=15.0, p_occ=None, occupied=False, signal_status="gap", rate_hz=0.0)
            summary = logger.format_summary()
            log_path = logger.log_path
            logger.close()

            self.assertEqual(logger.valid_predictions, 2)
            self.assertEqual(logger.matched, 1)
            self.assertEqual(logger.mismatched, 1)
            self.assertIn("Ini ringkasan satu sesi, bukan ukuran akurasi.", summary)
            self.assertNotIn("%", summary)

            df_log = pd.read_csv(log_path)
            self.assertEqual(
                df_log.columns.tolist(),
                [
                    "waktu_dinding",
                    "timestamp_perangkat",
                    "p_occ",
                    "occupied",
                    "signal_status",
                    "rate_hz",
                    "truth_occupied",
                    "truth_note",
                ],
            )
            self.assertEqual(len(df_log), 3)


if __name__ == "__main__":
    unittest.main(verbosity=2)
