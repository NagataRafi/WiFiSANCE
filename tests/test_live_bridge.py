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


if __name__ == "__main__":
    unittest.main(verbosity=2)
