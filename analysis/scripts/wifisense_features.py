"""Shared pure feature-extraction functions for WiFiSENSE CSI windows.

Provides deterministic transformations used consistently between training
artifacts (``models/model_meta.json``) and live/replay inference
(``analysis/scripts/live_bridge.py``).
"""

from __future__ import annotations

from typing import Sequence

import numpy as np


def amplitude(raw: np.ndarray) -> np.ndarray:
    """Compute pairwise hypot of consecutive CSI columns (even, odd).

    Parameters
    ----------
    raw : np.ndarray
        Array of shape ``(n, 128)`` containing raw signed CSI bytes.

    Returns
    -------
    np.ndarray
        Array of shape ``(n, 64)`` of pairwise magnitudes ``hypot(csi_2k, csi_2k+1)``.
    """
    arr = np.asarray(raw, dtype=np.float64)
    if arr.ndim != 2 or arr.shape[1] != 128:
        raise ValueError(f"Expected raw array of shape (n, 128), got {arr.shape}")
    return np.hypot(arr[:, 0::2], arr[:, 1::2])


def window_features(amp_window: np.ndarray, active_idx: Sequence[int]) -> np.ndarray:
    """Extract concatenated [mean, std(ddof=0), p90 - p10] per active subcarrier.

    Parameters
    ----------
    amp_window : np.ndarray
        Array of shape ``(m, 64)`` from :func:`amplitude`.
    active_idx : Sequence[int]
        Indices of active subcarriers in ``0..63``.

    Returns
    -------
    np.ndarray
        1D float64 vector of length ``3 * len(active_idx)`` ordered as:
        ``mean[active]``, ``std[active]``, ``(p90 - p10)[active]``.
    """
    amp = np.asarray(amp_window, dtype=np.float64)
    if amp.ndim != 2 or amp.shape[0] == 0:
        raise ValueError(f"Expected non-empty 2D amp_window, got {amp.shape}")
    sub = amp[:, list(active_idx)]
    means = np.mean(sub, axis=0)
    stds = np.std(sub, axis=0, ddof=0)
    p90 = np.percentile(sub, 90, axis=0)
    p10 = np.percentile(sub, 10, axis=0)
    iqr_90_10 = p90 - p10
    return np.concatenate([means, stds, iqr_90_10], axis=0)


def make_windows(
    t: np.ndarray,
    win_s: float,
    step_s: float,
    min_samples: int,
    max_gap_s: float,
) -> list[tuple[int, int]]:
    """Generate valid ``(start_idx, end_idx)`` window slices over timestamps ``t`` (seconds).

    Starts at ``t[0]`` and advances by ``step_s`` while ``start + win_s <= t[-1]``.
    Uses left-sided ``np.searchsorted`` for both ``start`` and ``start + win_s``.
    A window is dropped if it has fewer than ``min_samples`` rows or if any
    inter-sample interval inside the window exceeds ``max_gap_s``.
    """
    ts = np.asarray(t, dtype=np.float64)
    if ts.ndim != 1 or ts.size == 0:
        return []
    if win_s <= 0 or step_s <= 0:
        raise ValueError("win_s and step_s must be positive")

    t0 = float(ts[0])
    t_end = float(ts[-1])
    windows: list[tuple[int, int]] = []

    k = 0
    while True:
        w_start = t0 + k * step_s
        w_end = w_start + win_s
        if w_end > t_end + 1e-12:
            break
        i0 = int(np.searchsorted(ts, w_start, side="left"))
        i1 = int(np.searchsorted(ts, w_end, side="left"))
        if (i1 - i0) >= min_samples:
            diffs = np.diff(ts[i0:i1])
            if diffs.size == 0 or float(np.max(diffs)) <= max_gap_s:
                windows.append((i0, i1))
        k += 1

    return windows
