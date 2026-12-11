"""Unit tests for the WiFiSENSE synthetic CSI generator and generated scenarios."""

from __future__ import annotations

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

import generate_synthetic_csi as gen  # noqa: E402


EXPECTED_ALWAYS_ZERO = (
    [f"csi_{i}" for i in range(0, 8)]
    + ["csi_64", "csi_65"]
    + [f"csi_{i}" for i in range(122, 128)]
)
EXPECTED_CSI_COLS = [f"csi_{i}" for i in range(128)]
EXPECTED_HEADER = [
    "timestamp_ms",
    "sample",
    "rssi_dbm",
    "csi_len",
    "first_word_invalid",
    "fw_seq",
    "channel",
    "src_mac",
] + EXPECTED_CSI_COLS


class TestSyntheticCSIGenerator(unittest.TestCase):
    def test_01_schema_and_column_order_matches_real_data(self) -> None:
        real_csv = next((REPO_ROOT / "data" / "dataset_v2").glob("*/*/csi_data.csv"))
        real_cols = pd.read_csv(real_csv, nrows=0).columns.tolist()
        self.assertEqual(len(real_cols), 136)
        self.assertEqual(real_cols, EXPECTED_HEADER)

        room_params = gen.build_room_params("room_00", 42)
        df, _ = gen.generate_session_data(
            scenario="clean_interleaved",
            room_params=room_params,
            label_folder="1 orang",
            occupancy=1,
            motion_folder="diam",
            motion_meta="diam",
            duration_s=5.0,
            session_seed=101,
            session_index=0,
            total_sessions=1,
        )
        self.assertEqual(len(df.columns), 136)
        self.assertEqual(df.columns.tolist(), real_cols)

    def test_02_csi_len_value_range_and_always_zero_columns(self) -> None:
        room_params = gen.build_room_params("room_01", 42)
        df, _ = gen.generate_session_data(
            scenario="clean_interleaved",
            room_params=room_params,
            label_folder="3 orang bergerak",
            occupancy=3,
            motion_folder="bergerak",
            motion_meta="bergerak",
            duration_s=5.0,
            session_seed=202,
            session_index=0,
            total_sessions=1,
        )
        self.assertTrue((df["csi_len"] == 128).all())
        csi_vals = df[EXPECTED_CSI_COLS].to_numpy()
        self.assertGreaterEqual(int(csi_vals.min()), -128)
        self.assertLessEqual(int(csi_vals.max()), 127)
        for col in EXPECTED_ALWAYS_ZERO:
            self.assertTrue((df[col] == 0).all(), f"{col} should be all zeros")

    def test_03_monotonic_sample_timestamp_and_fw_seq(self) -> None:
        room_params = gen.build_room_params("room_00", 42)
        # Normal session
        df_clean, _ = gen.generate_session_data(
            scenario="clean_interleaved",
            room_params=room_params,
            label_folder="0 orang",
            occupancy=0,
            motion_folder="kosong",
            motion_meta="tidak_ada",
            duration_s=5.0,
            session_seed=303,
            session_index=0,
            total_sessions=1,
            force_degraded=False,
        )
        self.assertEqual(df_clean["sample"].tolist(), list(range(1, len(df_clean) + 1)))
        self.assertTrue((df_clean["timestamp_ms"].diff().dropna() >= 0).all())
        self.assertTrue((df_clean["fw_seq"].diff().dropna() == 1).all())

        # Degraded session with intentional gaps
        df_deg, meta_deg = gen.generate_session_data(
            scenario="degraded",
            room_params=room_params,
            label_folder="1 orang",
            occupancy=1,
            motion_folder="diam",
            motion_meta="diam",
            duration_s=30.0,
            session_seed=404,
            session_index=0,
            total_sessions=1,
            force_degraded=True,
        )
        self.assertEqual(df_deg["sample"].tolist(), list(range(1, len(df_deg) + 1)))
        self.assertTrue((df_deg["timestamp_ms"].diff().dropna() >= 0).all())
        gap_rows = {g["row_index"] for g in meta_deg["parameters"]["intentional_gaps"]}
        self.assertGreater(len(gap_rows), 0)
        fw_diffs = df_deg["fw_seq"].diff()
        for idx in range(1, len(df_deg)):
            if idx in gap_rows:
                self.assertGreater(int(fw_diffs.iloc[idx]), 1)
            else:
                self.assertEqual(int(fw_diffs.iloc[idx]), 1)

    def test_04_same_seed_produces_identical_files(self) -> None:
        with tempfile.TemporaryDirectory() as tmp1, tempfile.TemporaryDirectory() as tmp2:
            gen.generate_scenario(
                scenario="clean_interleaved",
                seed=123,
                duration_s=3.0,
                rooms=1,
                sessions_per_combo=1,
                out_root=Path(tmp1),
                repo_root=REPO_ROOT,
            )
            gen.generate_scenario(
                scenario="clean_interleaved",
                seed=123,
                duration_s=3.0,
                rooms=1,
                sessions_per_combo=1,
                out_root=Path(tmp2),
                repo_root=REPO_ROOT,
            )
            files1 = sorted(Path(tmp1).rglob("*"))
            files2 = sorted(Path(tmp2).rglob("*"))
            rel1 = [p.relative_to(tmp1) for p in files1 if p.is_file()]
            rel2 = [p.relative_to(tmp2) for p in files2 if p.is_file()]
            self.assertEqual(rel1, rel2)
            for r in rel1:
                self.assertEqual(
                    (Path(tmp1) / r).read_bytes(),
                    (Path(tmp2) / r).read_bytes(),
                    f"Mismatch in {r}",
                )

    def test_05_metadata_has_synthetic_true_and_purpose(self) -> None:
        synth_root = REPO_ROOT / "data" / "synthetic"
        meta_files = list(synth_root.glob("*/**/capture_metadata.json"))
        self.assertGreater(len(meta_files), 0)
        for mf in meta_files:
            with open(mf, "r", encoding="utf-8") as f:
                m = json.load(f)
            self.assertIs(m.get("synthetic"), True)
            self.assertIn(m.get("purpose"), ("pipeline_test", "training_aux"))

    def test_06_no_signal_interleaved_class_amplitudes_not_meaningfully_different(self) -> None:
        sc_dir = REPO_ROOT / "data" / "synthetic" / "no_signal_interleaved"
        manifest = pd.read_csv(sc_dir / "manifest.csv")
        active_cols = [f"csi_{i}" for i in gen.ACTIVE_INDICES]

        session_means = []
        for _, row in manifest.iterrows():
            csv_path = REPO_ROOT / row["session_path"] / "csi_data.csv"
            df = pd.read_csv(csv_path, usecols=active_cols)
            mean_abs = float(np.abs(df.to_numpy()).mean())
            session_means.append(
                {"label_folder": row["label_folder"], "mean_abs": mean_abs}
            )
        sm_df = pd.DataFrame(session_means)
        class_means = sm_df.groupby("label_folder")["mean_abs"].mean()
        overall_std = float(sm_df["mean_abs"].std())
        max_diff = float(class_means.max() - class_means.min())
        rel_diff_pct = (max_diff / float(class_means.mean())) * 100.0
        print(
            f"\n[Test 6 no_signal_interleaved] class_means={class_means.round(3).to_dict()}, "
            f"max_diff={max_diff:.4f} ({rel_diff_pct:.2f}%), session_std={overall_std:.4f}"
        )
        # Difference across class means should be small compared to within-group session variation
        self.assertLess(max_diff, overall_std * 1.5)

    def test_07_train_randomized_no_meaningful_time_label_correlation(self) -> None:
        manifest = pd.read_csv(
            REPO_ROOT / "data" / "synthetic" / "train_randomized" / "manifest.csv"
        )
        # Extract capture time in seconds from capture_id (synth_20990101_HHMMSS)
        hhmmss = manifest["capture_id"].str.split("_").str[-1]
        secs = (
            hhmmss.str[0:2].astype(int) * 3600
            + hhmmss.str[2:4].astype(int) * 60
            + hhmmss.str[4:6].astype(int)
        )
        corr_occ = float(secs.corr(manifest["occupancy_folder"]))
        motion_num = manifest["motion_folder"].map({"kosong": 0, "diam": 1, "bergerak": 2})
        corr_motion = float(secs.corr(motion_num))
        print(
            f"\n[Test 7 train_randomized] corr(capture_time, occupancy)={corr_occ:.4f}, "
            f"corr(capture_time, motion)={corr_motion:.4f}"
        )
        self.assertLess(abs(corr_occ), 0.15)
        self.assertLess(abs(corr_motion), 0.15)


if __name__ == "__main__":
    unittest.main(verbosity=2)
