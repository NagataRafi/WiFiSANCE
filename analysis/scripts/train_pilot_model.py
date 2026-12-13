"""Local training script for the WiFiSENSE binary pilot occupancy model.

Reproduces ``models/model.joblib`` and ``models/model_meta.json`` using the
locally installed ``scikit-learn`` version so ``analysis/scripts/live_bridge.py``
can load the model without bypassing its version guard.

Notes
-----
- Labels come strictly from ``occupancy_folder > 0`` in
  ``data/dataset_v2_manifest.csv`` (never from session metadata).
- Window and feature parameters are read from
  ``models/kaggle_sklearn161/model_meta.json``.
- Shared feature logic is imported from ``wifisense_features.py``.
- No accuracy claims are made; the sanity check printed at the end is computed
  on training data only and is not a performance metric.
"""

from __future__ import annotations

import copy
import json
import sys
from datetime import datetime
from pathlib import Path

import joblib
import numpy as np
import pandas as pd
import sklearn
from sklearn.ensemble import RandomForestClassifier

SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parents[1]
if str(SCRIPT_DIR) not in sys.path:
    sys.path.insert(0, str(SCRIPT_DIR))

import wifisense_features as wf  # noqa: E402

PARITY_TOL = 1e-4


def find_session_csv(capture_id: str, dataset_root: Path) -> Path:
    """Locate ``csi_data.csv`` for ``capture_id`` via rglob under ``dataset_root``."""
    for p in dataset_root.rglob("csi_data.csv"):
        if p.parent.name == capture_id:
            return p
    raise FileNotFoundError(
        f"csi_data.csv untuk sesi '{capture_id}' tidak ditemukan di {dataset_root}"
    )


def load_session_arrays(csv_path: Path, csi_len: int) -> tuple[np.ndarray, np.ndarray]:
    """Load timestamps (seconds) and raw CSI array ``(n, csi_len)`` from CSV."""
    csi_cols = [f"csi_{i}" for i in range(csi_len)]
    df = pd.read_csv(csv_path, usecols=["timestamp_ms"] + csi_cols)
    t_sec = df["timestamp_ms"].to_numpy(dtype=np.float64) / 1000.0
    raw = df[csi_cols].to_numpy(dtype=np.float64)
    return t_sec, raw


def verify_golden_parity(old_meta: dict, dataset_root: Path) -> float:
    """Verify first 5 windows of ``golden_session`` against ``old_meta['golden']``."""
    golden_session = old_meta["golden_session"]
    golden_items = old_meta["golden"][:5]
    csv_path = find_session_csv(golden_session, dataset_root)

    t_sec, raw = load_session_arrays(csv_path, int(old_meta["csi_len"]))
    amp = wf.amplitude(raw)
    wins = wf.make_windows(
        t_sec,
        win_s=float(old_meta["window_s"]),
        step_s=float(old_meta["step_s"]),
        min_samples=int(old_meta["min_samples"]),
        max_gap_s=float(old_meta["max_gap_s"]),
    )

    active_idx = [int(i) for i in old_meta["active_subcarrier_idx"]]
    overall_max_diff = 0.0
    for g in golden_items:
        k = int(g["k"])
        if k >= len(wins):
            raise RuntimeError(
                f"Uji paritas gagal: window k={k} tidak tersedia (hanya {len(wins)} window)."
            )
        i0, i1 = wins[k]
        feat = wf.window_features(amp[i0:i1], active_idx)
        expected = np.asarray(g["features"], dtype=np.float64)
        abs_diff = np.abs(feat - expected)
        max_diff = float(np.max(abs_diff))
        overall_max_diff = max(overall_max_diff, max_diff)
        if max_diff > PARITY_TOL:
            bad_idx = np.where(abs_diff > PARITY_TOL)[0].tolist()
            raise RuntimeError(
                f"Uji paritas gagal pada window k={k}: max_abs_diff={max_diff:.8f} "
                f"(toleransi {PARITY_TOL}), indeks fitur berbeda={bad_idx}. "
                "Pelatihan dibatalkan."
            )
    return overall_max_diff


def main() -> int:
    manifest_path = REPO_ROOT / "data" / "dataset_v2_manifest.csv"
    dataset_root = REPO_ROOT / "data" / "dataset_v2"
    old_meta_path = REPO_ROOT / "models" / "kaggle_sklearn161" / "model_meta.json"
    out_model_path = REPO_ROOT / "models" / "model.joblib"
    out_meta_path = REPO_ROOT / "models" / "model_meta.json"

    with open(old_meta_path, "r", encoding="utf-8") as f:
        old_meta = json.load(f)

    # 1. Uji paritas sebelum melatih
    max_parity_diff = verify_golden_parity(old_meta, dataset_root)

    # 2. Baca manifest dan ekstrak seluruh window
    manifest = pd.read_csv(manifest_path)
    win_s = float(old_meta["window_s"])
    step_s = float(old_meta["step_s"])
    min_samples = int(old_meta["min_samples"])
    max_gap_s = float(old_meta["max_gap_s"])
    active_idx = [int(i) for i in old_meta["active_subcarrier_idx"]]
    csi_len = int(old_meta["csi_len"])

    X_list: list[np.ndarray] = []
    y_list: list[int] = []
    session_count = 0

    for _, row in manifest.iterrows():
        capture_id = str(row["capture_id"])
        label_occupied = int(int(row["occupancy_folder"]) > 0)
        csv_path = find_session_csv(capture_id, dataset_root)
        t_sec, raw = load_session_arrays(csv_path, csi_len)
        amp = wf.amplitude(raw)
        wins = wf.make_windows(
            t_sec,
            win_s=win_s,
            step_s=step_s,
            min_samples=min_samples,
            max_gap_s=max_gap_s,
        )
        for i0, i1 in wins:
            X_list.append(wf.window_features(amp[i0:i1], active_idx))
            y_list.append(label_occupied)
        session_count += 1

    X = np.vstack(X_list)
    y = np.asarray(y_list, dtype=np.int64)

    # 3. Latih RandomForestClassifier
    clf = RandomForestClassifier(
        n_estimators=300,
        class_weight="balanced_subsample",
        random_state=42,
        n_jobs=-1,
    )
    clf.fit(X, y)

    # 4. Simpan model dan metadata baru
    joblib.dump(clf, out_model_path, compress=3)
    model_size_bytes = out_model_path.stat().st_size

    new_meta = copy.deepcopy(old_meta)
    new_meta["model_version"] = "pilot-v2-rf-binary-local"
    new_meta["trained_at"] = datetime.now().strftime("%Y-%m-%dT%H:%M:%S")
    new_meta["train_windows"] = int(len(y))
    new_meta["train_sessions"] = int(session_count)
    new_meta["sklearn_version"] = sklearn.__version__
    new_meta["numpy_version"] = np.__version__
    new_meta["trained_on"] = (
        "laptop, dilatih ulang karena beda versi scikit-learn dengan Kaggle"
    )
    # Field validation dipertahankan sama persis dengan meta lama

    with open(out_meta_path, "w", encoding="utf-8") as f:
        json.dump(new_meta, f, indent=2)

    # 5. Uji kewajaran pada data latih (bukan ukuran performa)
    classes = list(clf.classes_)
    c1_idx = classes.index(1)
    probas_c1 = clf.predict_proba(X)[:, c1_idx]
    mean_p1_empty = float(np.mean(probas_c1[y == 0]))
    mean_p1_occ = float(np.mean(probas_c1[y == 1]))
    n_empty = int(np.sum(y == 0))
    n_occ = int(np.sum(y == 1))

    print(f"Jumlah sesi            : {session_count}")
    print(f"Jumlah window per kelas: kelas 0 (kosong)={n_empty}, kelas 1 (berorang)={n_occ}, total={len(y)}")
    print(f"Jumlah fitur           : {X.shape[1]}")
    print(f"Uji paritas golden     : LULUS (max_abs_diff={max_parity_diff:.8f} <= {PARITY_TOL})")
    print(f"Ukuran file model      : {model_size_bytes} bytes ({model_size_bytes / 1024.0:.1f} KB)")
    print(
        f"Uji kewajaran (data latih, BUKAN ukuran performa): "
        f"rata-rata P(kelas 1) window kosong={mean_p1_empty:.4f}, "
        f"window berorang={mean_p1_occ:.4f}"
    )
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
