"""Synthetic WiFi CSI data generator for WiFiSENSE.

Generates synthetic CSI sessions in the same 136-column CSV + JSON metadata
format as the ESP32 captures in ``data/dataset_v2`` for two purposes:
1. ``pipeline_test``: sanity-checking data loading, splitting, and leakage checks.
2. ``training_aux``: auxiliary training data for synthetic cross-room experiments.

Signal Model (synthetic approximation; does NOT simulate real Wi-Fi physics):
---------------------------------------------------------------------------
1. Room base channel (``room_id``):
   Each room has 3 to 6 synthetic multipath components with random delays
   and complex gains evaluated across 56 active subcarrier slots (112 bytes:
   ``csi_8..csi_63`` and ``csi_66..csi_121``).
   Columns ``csi_0..csi_7``, ``csi_64``, ``csi_65``, and ``csi_122..csi_127``
   are always 0 (16 columns).
2. Per-sample Gaussian noise:
   Complex Gaussian noise is added per sample and subcarrier. ``rssi_dbm``
   is weakly correlated with the mean amplitude across active subcarriers.
3. Label-independent per-session variation:
   Random gain offset, slow linear/sinusoidal drift, and sampling-interval
   jitter independent of class label (except in ``blocked_with_drift`` where
   baseline drift intentionally correlates with capture time).
4. Human effect (explicit parameters recorded in ``capture_metadata.json``):
   - ``kosong`` (0 orang): base channel + noise + drift only.
   - ``diam`` (1/2/3 orang): 0.20-0.35 Hz periodic modulation on a random
     per-room subset of active subcarriers; amplitude scales with occupancy
     and a wide per-session strength factor (including weak values).
   - ``bergerak`` (1/2/3 orang bergerak): larger 0.5-3.0 Hz random multi-tone
     fluctuations; amplitude scales with occupancy and per-session strength.
"""

from __future__ import annotations

import argparse
import json
import os
import zlib
from datetime import datetime, timedelta
from pathlib import Path
from typing import Any

import numpy as np
import pandas as pd

GENERATOR_VERSION = "1.0.0"

ALWAYS_ZERO_INDICES = list(range(0, 8)) + [64, 65] + list(range(122, 128))
ACTIVE_INDICES = [i for i in range(128) if i not in set(ALWAYS_ZERO_INDICES)]
ACTIVE_SUBCARRIER_PAIRS = [
    (ACTIVE_INDICES[2 * k], ACTIVE_INDICES[2 * k + 1]) for k in range(56)
]

CSI_HEADER_COLS = (
    [
        "timestamp_ms",
        "sample",
        "rssi_dbm",
        "csi_len",
        "first_word_invalid",
        "fw_seq",
        "channel",
        "src_mac",
    ]
    + [f"csi_{i}" for i in range(128)]
)

CLASS_COMBOS = [
    ("0 orang", 0, "kosong", "tidak_ada"),
    ("1 orang", 1, "diam", "diam"),
    ("1 orang bergerak", 1, "bergerak", "bergerak"),
    ("2 orang", 2, "diam", "diam"),
    ("2 orang bergerak", 2, "bergerak", "bergerak"),
    ("3 orang", 3, "diam", "diam"),
    ("3 orang bergerak", 3, "bergerak", "bergerak"),
]

SCENARIO_PURPOSE = {
    "train_randomized": "training_aux",
    "clean_interleaved": "pipeline_test",
    "blocked_with_drift": "pipeline_test",
    "no_signal_interleaved": "pipeline_test",
    "degraded": "pipeline_test",
}


def build_room_params(room_id: str, seed: int) -> dict[str, Any]:
    """Generate deterministic multipath and subcarrier-subset parameters per room."""
    room_num = int(room_id.split("_")[-1]) if "_" in room_id else 0
    rng = np.random.default_rng(seed * 10007 + room_num * 97 + 13)
    n_paths = int(rng.integers(3, 7))
    delays = rng.uniform(0.05, 0.85, size=n_paths)
    gains = rng.uniform(4.0, 14.0, size=n_paths) * np.exp(
        1j * rng.uniform(0.0, 2.0 * np.pi, size=n_paths)
    )
    subcarrier_freqs = np.linspace(-0.5, 0.5, 56)
    base_channel = np.zeros(56, dtype=np.complex128)
    for tau, g in zip(delays, gains):
        base_channel += g * np.exp(-2j * np.pi * subcarrier_freqs * tau)

    n_subset = int(rng.integers(10, 22))
    static_subcarriers = sorted(
        rng.choice(56, size=n_subset, replace=False).tolist()
    )
    return {
        "room_id": room_id,
        "n_paths": n_paths,
        "delays": [round(float(x), 4) for x in delays],
        "gains_abs": [round(float(np.abs(x)), 4) for x in gains],
        "base_channel": base_channel,
        "static_subcarriers": static_subcarriers,
    }


def generate_session_data(
    *,
    scenario: str,
    room_params: dict[str, Any],
    label_folder: str,
    occupancy: int,
    motion_folder: str,
    motion_meta: str,
    duration_s: float,
    session_seed: int,
    session_index: int,
    total_sessions: int,
    force_degraded: bool = False,
) -> tuple[pd.DataFrame, dict[str, Any]]:
    """Generate one synthetic CSI session DataFrame and its metadata dict."""
    rng = np.random.default_rng(session_seed)

    # Nominal 20 ms -> ~49 Hz (mean interval ~20.4 ms)
    nominal_dt = 20.0
    if force_degraded:
        # Degraded rate: larger nominal interval + intentional 1-30 s gaps
        base_dt = float(rng.uniform(24.0, 60.0))
        n_gaps = int(rng.integers(3, 10))
        gap_durations = rng.uniform(1000.0, 30000.0, size=n_gaps)
        total_gap_ms = float(np.sum(gap_durations))
        active_ms = max(10000.0, duration_s * 1000.0 - total_gap_ms)
        n_samples = max(120, int(active_ms / base_dt))
        dts = rng.normal(loc=base_dt, scale=base_dt * 0.15, size=n_samples - 1)
        dts = np.clip(np.round(dts), 5.0, 450.0)
        gap_positions = sorted(
            rng.choice(
                np.arange(10, max(11, n_samples - 10)),
                size=min(n_gaps, max(1, n_samples - 20)),
                replace=False,
            ).tolist()
        )
        fw_jumps: dict[int, int] = {}
        gaps_meta = []
        for pos, g_ms in zip(gap_positions, gap_durations):
            g_int = float(np.round(g_ms))
            dts[pos] = g_int
            fw_jumps[pos] = int(max(2, round(g_int / nominal_dt)))
            gaps_meta.append({"row_index": int(pos + 1), "gap_ms": g_int})
    else:
        n_samples = max(2, int(round(duration_s * 49.0)))
        jitter_scale = float(rng.uniform(0.8, 2.2))
        dts = np.round(rng.normal(loc=20.4, scale=jitter_scale, size=n_samples - 1))
        dts = np.clip(dts, 10.0, 80.0)
        fw_jumps = {}
        gaps_meta = []

    t_ms = np.zeros(n_samples, dtype=np.int64)
    t_ms[0] = int(rng.integers(10000, 250000))
    for i in range(1, n_samples):
        t_ms[i] = t_ms[i - 1] + int(dts[i - 1])
    t_sec = (t_ms - t_ms[0]) / 1000.0

    samples = np.arange(1, n_samples + 1, dtype=np.int64)
    fw_seq = np.zeros(n_samples, dtype=np.int64)
    fw_seq[0] = 1
    for i in range(1, n_samples):
        fw_seq[i] = fw_seq[i - 1] + fw_jumps.get(i - 1, 1)

    # Label-independent session variation
    gain_offset = float(rng.uniform(0.75, 1.30))
    drift_slope = float(rng.uniform(-0.02, 0.02))
    drift_amp = float(rng.uniform(0.0, 1.5))
    drift_freq = float(rng.uniform(0.01, 0.04))
    drift_phase = float(rng.uniform(0.0, 2.0 * np.pi))

    if scenario == "blocked_with_drift":
        # Time-dependent baseline shift so capture time alone separates classes
        progress = session_index / max(1, total_sessions - 1)
        gain_offset = 0.65 + 0.85 * progress + float(rng.uniform(-0.03, 0.03))
        drift_slope = 0.03 * (progress - 0.5)

    drift_curve = 1.0 + drift_slope * (t_sec / max(1.0, duration_s)) + (
        drift_amp * 0.02 * np.sin(2.0 * np.pi * drift_freq * t_sec + drift_phase)
    )

    base = room_params["base_channel"][None, :]  # (1, 56)
    signal = gain_offset * drift_curve[:, None] * base

    # Human effect
    if scenario == "no_signal_interleaved" or occupancy == 0:
        effect_strength = 0.0
        mod_freq_hz = 0.0
        affected_subcarriers: list[int] = []
    else:
        if scenario == "blocked_with_drift":
            effect_strength = float(rng.uniform(0.05, 0.25))
        else:
            effect_strength = float(rng.uniform(0.15, 1.25))

        occ_scale = 0.6 + 0.45 * occupancy
        if motion_folder == "diam":
            mod_freq_hz = float(rng.uniform(0.20, 0.35))
            affected_subcarriers = room_params["static_subcarriers"]
            phase = float(rng.uniform(0.0, 2.0 * np.pi))
            mod = (
                effect_strength
                * occ_scale
                * 3.5
                * np.sin(2.0 * np.pi * mod_freq_hz * t_sec + phase)
            )
            sub_mask = np.zeros(56, dtype=np.float64)
            sub_mask[affected_subcarriers] = 1.0
            sub_phases = np.exp(1j * rng.uniform(0.0, 2.0 * np.pi, size=56))
            signal = signal + mod[:, None] * sub_mask[None, :] * sub_phases[None, :]
        else:  # bergerak
            mod_freq_hz = float(rng.uniform(0.50, 3.00))
            affected_subcarriers = list(range(56))
            n_tones = 5
            freqs = rng.uniform(0.50, 3.00, size=n_tones)
            tones = np.zeros((n_samples, 56), dtype=np.complex128)
            for f in freqs:
                ph = rng.uniform(0.0, 2.0 * np.pi, size=56)
                tones += np.sin(2.0 * np.pi * f * t_sec[:, None] + ph[None, :])
            tones = (tones / np.sqrt(n_tones)) * (effect_strength * occ_scale * 6.0)
            signal = signal + tones * np.exp(
                1j * rng.uniform(0.0, 2.0 * np.pi, size=56)
            )[None, :]

    # Gaussian noise per sample
    noise_std = float(rng.uniform(1.5, 3.0))
    noise = rng.normal(0.0, noise_std, size=(n_samples, 56)) + 1j * rng.normal(
        0.0, noise_std, size=(n_samples, 56)
    )
    signal = signal + noise

    # Pack 56 pairs into 128-byte signed int8 array with 16 fixed zero columns
    csi_arr = np.zeros((n_samples, 128), dtype=np.int16)
    re_vals = np.clip(np.round(signal.real), -128, 127).astype(np.int16)
    im_vals = np.clip(np.round(signal.imag), -128, 127).astype(np.int16)
    for k, (idx_re, idx_im) in enumerate(ACTIVE_SUBCARRIER_PAIRS):
        csi_arr[:, idx_re] = re_vals[:, k]
        csi_arr[:, idx_im] = im_vals[:, k]

    # RSSI weakly correlated with mean amplitude
    mean_amp = np.mean(np.abs(signal), axis=1)
    rssi_vals = np.clip(
        np.round(-82.0 + 0.18 * (mean_amp - 20.0) + rng.normal(0.0, 1.5, size=n_samples)),
        -95,
        -35,
    ).astype(np.int16)

    data_dict: dict[str, Any] = {
        "timestamp_ms": t_ms,
        "sample": samples,
        "rssi_dbm": rssi_vals,
        "csi_len": np.full(n_samples, 128, dtype=np.int16),
        "first_word_invalid": np.zeros(n_samples, dtype=np.int16),
        "fw_seq": fw_seq,
        "channel": np.full(n_samples, 6, dtype=np.int16),
        "src_mac": ["00:00:00:00:00:00"] * n_samples,
    }
    for i in range(128):
        data_dict[f"csi_{i}"] = csi_arr[:, i]

    df = pd.DataFrame(data_dict, columns=CSI_HEADER_COLS)

    meta = {
        "synthetic": True,
        "purpose": SCENARIO_PURPOSE[scenario],
        "scenario": scenario,
        "room_id": room_params["room_id"],
        "seed": int(session_seed),
        "generator_version": GENERATOR_VERSION,
        "occupancy_count": occupancy,
        "motion_state": motion_meta,
        "label_folder": label_folder,
        "tx_chip_type": "SYNTHETIC",
        "rx_chip_type": "SYNTHETIC",
        "esp_idf_version": "synthetic",
        "channel": 6,
        "csi_buffer_length": 128,
        "disconnect_count": 0,
        "disconnect_events": [],
        "parameters": {
            "duration_target_s": float(duration_s),
            "n_paths": room_params["n_paths"],
            "multipath_delays": room_params["delays"],
            "multipath_gains_abs": room_params["gains_abs"],
            "gain_offset": round(gain_offset, 4),
            "drift_slope": round(drift_slope, 5),
            "drift_amp": round(drift_amp, 4),
            "drift_freq_hz": round(drift_freq, 4),
            "noise_std": round(noise_std, 4),
            "human_effect_strength": round(effect_strength, 4),
            "modulation_freq_hz": round(mod_freq_hz, 4),
            "affected_subcarriers_count": len(affected_subcarriers),
            "force_degraded": force_degraded,
            "intentional_gaps": gaps_meta,
        },
    }
    return df, meta


def compute_manifest_row(
    *,
    session_dir: Path,
    repo_root: Path,
    out_root: Path,
    capture_id: str,
    label_folder: str,
    occ_folder: int,
    motion_folder: str,
    meta: dict[str, Any],
    split_val: str,
) -> dict[str, Any]:
    """Compute manifest statistics directly from the generated csi_data.csv."""
    csv_path = session_dir / "csi_data.csv"
    df = pd.read_csv(csv_path)
    rows = len(df)
    ts = df["timestamp_ms"]
    diffs = ts.diff().dropna()
    duration_s = float((ts.iloc[-1] - ts.iloc[0]) / 1000.0) if rows > 1 else 0.0
    effective_hz = float((rows - 1) / duration_s) if duration_s > 0 else 0.0
    interval_median_ms = float(diffs.median()) if len(diffs) > 0 else 0.0
    interval_p95_ms = float(diffs.quantile(0.95)) if len(diffs) > 0 else 0.0
    interval_max_ms = float(diffs.max()) if len(diffs) > 0 else 0.0
    gaps_gt_200 = int((diffs > 200).sum())
    gaps_gt_500 = int((diffs > 500).sum())

    csi_cols = [f"csi_{i}" for i in range(128)]
    csi_vals = df[csi_cols]
    zero_pct = float((csi_vals == 0).sum().sum() / csi_vals.size * 100.0)
    always_zero = [c for c in csi_cols if (csi_vals[c] == 0).all()]

    try:
        rel_path = session_dir.relative_to(repo_root).as_posix()
    except ValueError:
        rel_path = session_dir.relative_to(out_root).as_posix()

    return {
        "session_path": rel_path,
        "capture_id": capture_id,
        "label_folder": label_folder,
        "occupancy_folder": occ_folder,
        "motion_folder": motion_folder,
        "occupancy_metadata": meta["occupancy_count"],
        "label_mismatch": False,
        "rows": rows,
        "duration_s": round(duration_s, 3),
        "effective_hz": round(effective_hz, 3),
        "interval_median_ms": round(interval_median_ms, 2),
        "interval_p95_ms": round(interval_p95_ms, 2),
        "interval_max_ms": round(interval_max_ms, 2),
        "gaps_gt_200": gaps_gt_200,
        "gaps_gt_500": gaps_gt_500,
        "disconnect_count": meta["disconnect_count"],
        "csi_len": int(df["csi_len"].iloc[0]),
        "zero_pct": round(zero_pct, 2),
        "always_zero_columns": ";".join(always_zero),
        "chip_rx": meta["rx_chip_type"],
        "chip_tx": meta["tx_chip_type"],
        "esp_idf_version": meta["esp_idf_version"],
        "channel": meta["channel"],
        "synthetic": "yes",
        "purpose": meta["purpose"],
        "scenario": meta["scenario"],
        "room_id": meta["room_id"],
        "split": split_val,
    }


def generate_scenario(
    *,
    scenario: str,
    seed: int,
    duration_s: float,
    rooms: int,
    sessions_per_combo: int,
    out_root: Path,
    repo_root: Path,
) -> pd.DataFrame:
    """Generate all sessions and manifest.csv for a single scenario."""
    scenario_dir = out_root / scenario
    scenario_dir.mkdir(parents=True, exist_ok=True)
    sc_hash = zlib.crc32(scenario.encode("utf-8")) % 100000
    rng = np.random.default_rng(seed + sc_hash)

    tasks: list[tuple[str, str, int, str, str, str]] = []
    if scenario == "train_randomized":
        for r_idx in range(rooms):
            room_id = f"room_{r_idx:02d}"
            split_val = "val" if (r_idx % 10) in (0, 1) else "train"
            room_tasks = []
            for label_folder, occ, m_folder, m_meta in CLASS_COMBOS:
                for _ in range(sessions_per_combo):
                    room_tasks.append(
                        (room_id, label_folder, occ, m_folder, m_meta, split_val)
                    )
            perm = rng.permutation(len(room_tasks))
            for idx in perm:
                tasks.append(room_tasks[int(idx)])
    else:
        room_id = "room_00"
        split_val = "pipeline_test"
        for label_folder, occ, m_folder, m_meta in CLASS_COMBOS:
            for _ in range(6):
                tasks.append((room_id, label_folder, occ, m_folder, m_meta, split_val))
        if scenario != "blocked_with_drift":
            perm = rng.permutation(len(tasks))
            tasks = [tasks[int(idx)] for idx in perm]

    degraded_indices: set[int] = set()
    if scenario == "degraded":
        n_deg = min(10, max(6, len(tasks) // 4))
        degraded_indices = set(
            rng.choice(len(tasks), size=n_deg, replace=False).tolist()
        )

    room_cache: dict[str, dict[str, Any]] = {}
    base_dt = datetime(2099, 1, 1, 8, 0, 0)
    manifest_rows = []

    for s_idx, (room_id, label_folder, occ, m_folder, m_meta, split_val) in enumerate(
        tasks
    ):
        if room_id not in room_cache:
            room_cache[room_id] = build_room_params(room_id, seed)

        cap_dt = base_dt + timedelta(minutes=4 * s_idx)
        capture_id = f"synth_{cap_dt.strftime('%Y%m%d_%H%M%S')}"
        session_seed = int(seed * 100000 + s_idx * 31 + (zlib.crc32(scenario.encode("utf-8")) % 997))

        if scenario == "train_randomized":
            session_dir = scenario_dir / room_id / label_folder / capture_id
        else:
            session_dir = scenario_dir / label_folder / capture_id
        session_dir.mkdir(parents=True, exist_ok=True)

        df, meta = generate_session_data(
            scenario=scenario,
            room_params=room_cache[room_id],
            label_folder=label_folder,
            occupancy=occ,
            motion_folder=m_folder,
            motion_meta=m_meta,
            duration_s=duration_s,
            session_seed=session_seed,
            session_index=s_idx,
            total_sessions=len(tasks),
            force_degraded=(s_idx in degraded_indices),
        )
        meta["capture_id"] = capture_id
        meta["date"] = cap_dt.strftime("%Y-%m-%dT%H:%M:%S+07:00")

        df.to_csv(session_dir / "csi_data.csv", index=False)
        with open(session_dir / "capture_metadata.json", "w", encoding="utf-8") as mf:
            json.dump(meta, mf, indent=2)

        manifest_rows.append(
            compute_manifest_row(
                session_dir=session_dir,
                repo_root=repo_root,
                out_root=out_root,
                capture_id=capture_id,
                label_folder=label_folder,
                occ_folder=occ,
                motion_folder=m_folder,
                meta=meta,
                split_val=split_val,
            )
        )

    manifest_df = (
        pd.DataFrame(manifest_rows).sort_values("capture_id").reset_index(drop=True)
    )
    manifest_df.to_csv(scenario_dir / "manifest.csv", index=False)
    return manifest_df


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="WiFiSENSE Synthetic CSI Generator")
    parser.add_argument(
        "--scenario",
        type=str,
        required=True,
        choices=list(SCENARIO_PURPOSE.keys()) + ["all"],
        help="Scenario to generate, or 'all'.",
    )
    parser.add_argument("--seed", type=int, default=42)
    parser.add_argument("--duration", type=float, default=60.0)
    parser.add_argument("--rooms", type=int, default=12)
    parser.add_argument("--sessions-per-combo", type=int, default=2)
    parser.add_argument("--out-root", type=str, default="data/synthetic")
    return parser.parse_args()


def main() -> None:
    args = parse_args()
    repo_root = Path(__file__).resolve().parents[2]
    out_root = Path(args.out_root)
    if not out_root.is_absolute():
        out_root = repo_root / out_root

    scenarios = (
        list(SCENARIO_PURPOSE.keys()) if args.scenario == "all" else [args.scenario]
    )
    for sc in scenarios:
        mdf = generate_scenario(
            scenario=sc,
            seed=args.seed,
            duration_s=args.duration,
            rooms=args.rooms,
            sessions_per_combo=args.sessions_per_combo,
            out_root=out_root,
            repo_root=repo_root,
        )
        print(
            f"[{sc}] sessions={len(mdf)}, total_rows={int(mdf['rows'].sum())}, "
            f"manifest={out_root / sc / 'manifest.csv'}"
        )


if __name__ == "__main__":
    main()
