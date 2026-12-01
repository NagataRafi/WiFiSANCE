"""Parse and audit the observed ESP32 CSI CSV layout without modifying its source."""

from __future__ import annotations

import csv
import hashlib
import json
from collections import Counter
from dataclasses import dataclass
from pathlib import Path
from typing import Any

import numpy as np
import pandas as pd


EXPECTED_HEADER = ["timestamp", "sample", "rssi", "length", "csi_data"]
METADATA_COLUMNS = ["timestamp", "sample", "rssi", "length"]


@dataclass
class ParsedSample:
    source_row: int
    raw_fields: list[str]
    timestamp: str | None
    sample: int | None
    rssi: int | None
    declared_length: int | None
    csi_values: list[int | None]
    csi_tokens: list[str]
    issues: list[str]


@dataclass
class AuditResult:
    metadata: pd.DataFrame
    csi_values: pd.DataFrame
    sample_quality: pd.DataFrame
    problem_samples: pd.DataFrame
    csi_value_statistics: pd.DataFrame
    candidate_pair_statistics: pd.DataFrame
    summary: dict[str, Any]


def _integer(value: str) -> int | None:
    try:
        return int(value.strip())
    except (TypeError, ValueError):
        return None


def _sha256(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for chunk in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def parse_esp32_csv(input_path: str | Path) -> tuple[pd.DataFrame, pd.DataFrame, pd.DataFrame, int]:
    """Parse metadata followed by an unquoted, variable-width CSI integer tail.

    The CSV header contains five cells, but each data row begins with four
    metadata cells. Thus, the first CSI integer occupies the header's
    ``csi_data`` position and the remaining CSI integers appear as extra cells.
    """
    path = Path(input_path)
    records: list[ParsedSample] = []
    with path.open("r", encoding="utf-8-sig", newline="") as source:
        reader = csv.reader(source)
        try:
            header = next(reader)
        except StopIteration as exc:
            raise ValueError(f"CSV is empty: {path}") from exc

        normalized_header = [cell.strip() for cell in header]
        if normalized_header != EXPECTED_HEADER:
            raise ValueError(
                f"Unexpected CSV header {normalized_header!r}; expected {EXPECTED_HEADER!r}"
            )

        for source_row, fields in enumerate(reader, start=1):
            issues: list[str] = []
            if len(fields) < len(METADATA_COLUMNS):
                issues.append("fewer_than_four_metadata_fields")

            padded = fields + [""] * max(0, len(METADATA_COLUMNS) - len(fields))
            timestamp_raw = padded[0].strip() or None
            sample = _integer(padded[1])
            rssi = _integer(padded[2])
            declared_length = _integer(padded[3])
            if timestamp_raw is None:
                issues.append("missing_timestamp")
            if sample is None:
                issues.append("invalid_sample")
            if rssi is None:
                issues.append("invalid_rssi")
            if declared_length is None:
                issues.append("invalid_length")
            elif declared_length < 0:
                issues.append("negative_length")

            csi_tokens = fields[len(METADATA_COLUMNS) :] if len(fields) >= len(METADATA_COLUMNS) else []
            csi_values = [_integer(token) for token in csi_tokens]
            if any(value is None for value in csi_values):
                issues.append("non_integer_csi_value")
            if declared_length is not None and declared_length >= 0:
                if len(csi_tokens) != declared_length:
                    issues.append("csi_count_length_mismatch")
                if len(fields) != len(METADATA_COLUMNS) + declared_length:
                    issues.append("row_width_length_mismatch")

            records.append(
                ParsedSample(
                    source_row=source_row,
                    raw_fields=fields,
                    timestamp=timestamp_raw,
                    sample=sample,
                    rssi=rssi,
                    declared_length=declared_length,
                    csi_values=csi_values,
                    csi_tokens=csi_tokens,
                    issues=issues,
                )
            )

    if not records:
        raise ValueError(f"CSV has a header but no data rows: {path}")

    consistent_counts = [
        len(record.csi_values)
        for record in records
        if record.declared_length is not None
        and record.declared_length == len(record.csi_values)
        and all(value is not None for value in record.csi_values)
    ]
    if consistent_counts:
        counts = Counter(consistent_counts)
    else:
        counts = Counter(len(record.csi_values) for record in records)
    expected_count = min(counts, key=lambda count: (-counts[count], count))
    matrix_width = max(expected_count, max(len(record.csi_values) for record in records))

    metadata = pd.DataFrame(
        {
            "timestamp": [record.timestamp for record in records],
            "sample": pd.array([record.sample for record in records], dtype="Int64"),
            "rssi": pd.array([record.rssi for record in records], dtype="Int64"),
            "length": pd.array([record.declared_length for record in records], dtype="Int64"),
        }
    )
    csi_columns = [f"csi_{index}" for index in range(matrix_width)]
    csi_rows = []
    for record in records:
        values = record.csi_values[:matrix_width]
        csi_rows.append(values + [None] * (matrix_width - len(values)))
    csi_values = pd.DataFrame(
        {column: pd.array([row[index] for row in csi_rows], dtype="Int64")
         for index, column in enumerate(csi_columns)}
    )
    csi_values.insert(0, "sample", metadata["sample"])

    raw_widths = Counter(len(record.raw_fields) for record in records)
    parse_rows = []
    for record in records:
        parse_rows.append(
            {
                "source_row": record.source_row,
                "source_line_number": record.source_row + 1,
                "sample": record.sample,
                "raw_field_count": len(record.raw_fields),
                "declared_length": record.declared_length,
                "actual_csi_value_count": len(record.csi_values),
                "expected_csi_value_count": expected_count,
                "parse_valid": not record.issues,
                "parse_issue_codes": ";".join(record.issues),
                "non_integer_csi_positions": ";".join(
                    str(index) for index, value in enumerate(record.csi_values) if value is None
                ),
                "non_integer_csi_tokens": ";".join(
                    token for token, value in zip(record.csi_tokens, record.csi_values)
                    if value is None
                ),
            }
        )
    parse_quality = pd.DataFrame(parse_rows)
    parse_quality["timestamp_parsed"] = pd.to_datetime(
        metadata["timestamp"], format="ISO8601", errors="coerce"
    )
    return metadata, csi_values, parse_quality, expected_count


def _describe(values: pd.Series) -> dict[str, Any]:
    numeric = pd.to_numeric(values, errors="coerce").dropna()
    if numeric.empty:
        return {
            "count": 0, "min": None, "q1": None, "median": None, "q3": None,
            "p95": None, "max": None, "mean": None, "std": None,
        }
    return {
        "count": int(numeric.count()),
        "min": float(numeric.min()),
        "q1": float(numeric.quantile(0.25)),
        "max": float(numeric.max()),
        "q3": float(numeric.quantile(0.75)),
        "p95": float(numeric.quantile(0.95)),
        "mean": float(numeric.mean()),
        "median": float(numeric.median()),
        "std": float(numeric.std()),
    }


def _write_plots(
    metadata: pd.DataFrame,
    csi_values: pd.DataFrame,
    sample_quality: pd.DataFrame,
    candidate_pair_count: int,
    output_dir: Path,
) -> None:
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    timestamps = sample_quality["timestamp_parsed"]
    valid_time = timestamps.notna()
    csi_columns = [column for column in csi_values.columns if column.startswith("csi_")]

    if candidate_pair_count > 0:
        pair_magnitudes = []
        for pair_index in range(candidate_pair_count):
            first = pd.to_numeric(csi_values[f"csi_{2 * pair_index}"], errors="coerce")
            second = pd.to_numeric(csi_values[f"csi_{2 * pair_index + 1}"], errors="coerce")
            pair_magnitudes.append(np.hypot(first, second))
        pair_frame = pd.concat(pair_magnitudes, axis=1)
        candidate_mean = pair_frame.mean(axis=1)
        candidate_median = pair_frame.median(axis=1)

        fig, ax = plt.subplots(figsize=(13, 5))
        ax.plot(timestamps[valid_time], candidate_mean[valid_time], linewidth=0.7,
                label="Mean candidate-pair magnitude")
        ax.plot(timestamps[valid_time], candidate_median[valid_time], linewidth=0.7,
                alpha=0.8, label="Median candidate-pair magnitude")
        ax.set_title("CSI candidate-pair magnitude over time (unverified adjacent I/Q hypothesis)")
        ax.set_xlabel("Timestamp in original row order")
        ax.set_ylabel("Magnitude of adjacent integer pairs (diagnostic only)")
        ax.legend()
        ax.grid(alpha=0.25)
        fig.tight_layout()
        fig.savefig(output_dir / "csi_candidate_pair_magnitude_over_time.png", dpi=160)
        plt.close(fig)

    rssi = pd.to_numeric(metadata["rssi"], errors="coerce")
    fig, ax = plt.subplots(figsize=(13, 4))
    ax.plot(timestamps[valid_time], rssi[valid_time], linewidth=0.7)
    ax.set_title("ESP32 receiver RSSI over time")
    ax.set_xlabel("Timestamp in original row order")
    ax.set_ylabel("RSSI (raw logged units; expected dBm, not hardware-verified)")
    ax.grid(alpha=0.25)
    fig.tight_layout()
    fig.savefig(output_dir / "rssi_over_time.png", dpi=160)
    plt.close(fig)

    intervals = sample_quality["timestamp_diff_seconds"].dropna()
    fig, ax = plt.subplots(figsize=(9, 4))
    positive = intervals[intervals > 0]
    ax.hist(positive, bins=50, color="#4472C4", alpha=0.85)
    ax.set_title("Positive timestamp intervals (original CSV row order)")
    ax.set_xlabel("Interval (seconds)")
    ax.set_ylabel("Count")
    ax.grid(axis="y", alpha=0.25)
    fig.tight_layout()
    fig.savefig(output_dir / "timestamp_interval_distribution.png", dpi=160)
    plt.close(fig)

    values = csi_values[csi_columns].apply(pd.to_numeric, errors="coerce")
    zero_counts = (values == 0).sum(axis=0)
    fig, ax = plt.subplots(figsize=(13, 4))
    ax.bar(np.arange(len(zero_counts)), zero_counts, width=0.9, color="#70AD47")
    ax.set_title("Zero-value count by raw CSI value position")
    ax.set_xlabel("Raw CSI value index (not a validated subcarrier index)")
    ax.set_ylabel("Zero count")
    ax.grid(axis="y", alpha=0.25)
    fig.tight_layout()
    fig.savefig(output_dir / "csi_zero_counts_by_value_position.png", dpi=160)
    plt.close(fig)


def run_audit(input_path: str | Path, processed_dir: str | Path, output_dir: str | Path) -> AuditResult:
    """Run parsing, row-order quality checks, descriptive stats, and plots."""
    input_path = Path(input_path)
    processed_dir = Path(processed_dir)
    output_dir = Path(output_dir)
    processed_dir.mkdir(parents=True, exist_ok=True)
    output_dir.mkdir(parents=True, exist_ok=True)
    source_hash_before = _sha256(input_path)

    metadata, csi_values, parse_quality, expected_count = parse_esp32_csv(input_path)
    timestamp_parsed = parse_quality["timestamp_parsed"]
    timestamp_diff = timestamp_parsed.diff().dt.total_seconds()
    sample_numeric = pd.to_numeric(metadata["sample"], errors="coerce")
    sample_diff = sample_numeric.diff()

    valid_timestamp = timestamp_parsed.notna()
    duplicate_timestamp = pd.Series(False, index=metadata.index)
    duplicate_timestamp.loc[valid_timestamp] = timestamp_parsed.loc[valid_timestamp].duplicated(
        keep=False
    )
    sequence_present = sample_numeric.notna()
    duplicate_sequence = pd.Series(False, index=metadata.index)
    duplicate_sequence.loc[sequence_present] = sample_numeric.loc[sequence_present].duplicated(
        keep=False
    )

    positive_intervals = timestamp_diff[timestamp_diff > 0]
    if positive_intervals.empty:
        gap_threshold = None
    else:
        q1 = float(positive_intervals.quantile(0.25))
        q3 = float(positive_intervals.quantile(0.75))
        median_interval = float(positive_intervals.median())
        gap_threshold = max(q3 + 1.5 * (q3 - q1), 3 * median_interval)

    suspicious_gap = (
        timestamp_diff > gap_threshold
        if gap_threshold is not None
        else pd.Series(False, index=metadata.index)
    )
    timestamp_zero = timestamp_diff.eq(0)
    timestamp_negative = timestamp_diff.lt(0)
    sequence_diff_not_one = sample_diff.notna() & sample_diff.ne(1)

    quality_rows = []
    for index in metadata.index:
        flags = []
        parse_issues = parse_quality.at[index, "parse_issue_codes"]
        if parse_issues:
            flags.extend(parse_issues.split(";"))
        if pd.isna(timestamp_parsed.iloc[index]):
            if "timestamp_parse_failed" not in flags:
                flags.append("timestamp_parse_failed")
        if duplicate_timestamp.iloc[index]:
            flags.append("duplicate_timestamp")
        if timestamp_zero.iloc[index]:
            flags.append("timestamp_interval_zero")
        if timestamp_negative.iloc[index]:
            flags.append("timestamp_interval_negative")
        if suspicious_gap.iloc[index]:
            flags.append("timestamp_gap_suspect")
        if duplicate_sequence.iloc[index]:
            flags.append("duplicate_sequence")
        if sequence_diff_not_one.iloc[index]:
            flags.append("sequence_delta_not_one")
        quality_rows.append(
            {
                "source_row": int(parse_quality.at[index, "source_row"]),
                "source_line_number": int(parse_quality.at[index, "source_line_number"]),
                "sample": metadata.at[index, "sample"],
                "timestamp": metadata.at[index, "timestamp"],
                "timestamp_parsed": timestamp_parsed.iloc[index],
                "timestamp_diff_seconds": timestamp_diff.iloc[index],
                "sequence_diff": sample_diff.iloc[index],
                "parse_valid": bool(parse_quality.at[index, "parse_valid"]),
                "quality_flags": ";".join(flags),
            }
        )
    sample_quality = pd.DataFrame(quality_rows)
    problem_samples = sample_quality.loc[sample_quality["quality_flags"] != ""].copy()

    csi_columns = [column for column in csi_values.columns if column.startswith("csi_")]
    numeric_csi = csi_values[csi_columns].apply(pd.to_numeric, errors="coerce")
    csi_statistics = pd.DataFrame(
        {
            "value_index": np.arange(len(csi_columns)),
            "column": csi_columns,
            "count": numeric_csi.count().to_numpy(),
            "missing_count": numeric_csi.isna().sum().to_numpy(),
            "zero_count": numeric_csi.eq(0).sum().to_numpy(),
            "zero_fraction": (
                numeric_csi.eq(0).sum() / numeric_csi.count().replace(0, np.nan)
            ).to_numpy(),
            "unique_value_count": numeric_csi.nunique(dropna=True).to_numpy(),
            "min": numeric_csi.min().to_numpy(),
            "q1": numeric_csi.quantile(0.25).to_numpy(),
            "median": numeric_csi.median().to_numpy(),
            "mean": numeric_csi.mean().to_numpy(),
            "q3": numeric_csi.quantile(0.75).to_numpy(),
            "max": numeric_csi.max().to_numpy(),
            "std": numeric_csi.std().to_numpy(),
        }
    )
    csi_frequency = (
        numeric_csi.stack()
        .value_counts()
        .sort_index()
        .rename_axis("raw_integer_value")
        .rename("count")
        .reset_index()
    )
    csi_frequency["fraction"] = csi_frequency["count"] / int(numeric_csi.count().sum())
    rssi_frequency = (
        pd.to_numeric(metadata["rssi"], errors="coerce")
        .value_counts()
        .sort_index()
        .rename_axis("rssi_raw_value")
        .rename("count")
        .reset_index()
    )

    candidate_pair_count = len(csi_columns) // 2
    pair_rows = []
    for pair_index in range(candidate_pair_count):
        first_column = f"csi_{2 * pair_index}"
        second_column = f"csi_{2 * pair_index + 1}"
        first = pd.to_numeric(csi_values[first_column], errors="coerce")
        second = pd.to_numeric(csi_values[second_column], errors="coerce")
        magnitude = np.hypot(first, second)
        pair_rows.append(
            {
                "candidate_pair_index": pair_index,
                "first_raw_value_column": first_column,
                "second_raw_value_column": second_column,
                "complete_pair_count": int(magnitude.count()),
                "both_zero_count": int(((first == 0) & (second == 0)).sum()),
                "candidate_magnitude_mean": float(magnitude.mean()),
                "candidate_magnitude_median": float(magnitude.median()),
                "candidate_magnitude_std": float(magnitude.std()),
                "candidate_magnitude_max": float(magnitude.max()),
            }
        )
    candidate_pair_statistics = pd.DataFrame(pair_rows)

    parsed_timestamps = timestamp_parsed[valid_timestamp]
    valid_sample_ids = sample_numeric.dropna()
    rssi = pd.to_numeric(metadata["rssi"], errors="coerce")
    flat_csi = numeric_csi.to_numpy(dtype=float).ravel()
    finite_csi = flat_csi[np.isfinite(flat_csi)]
    interval_stats = _describe(timestamp_diff[timestamp_diff.notna()])
    sequence_stats = _describe(sample_diff[sample_diff.notna()])
    rssi_stats = _describe(rssi)
    csi_stats = _describe(pd.Series(finite_csi))
    parsed_duplicate_occurrences = int(
        parsed_timestamps.duplicated(keep="first").sum()
    )
    duplicate_timestamp_values = int(
        parsed_timestamps.value_counts().gt(1).sum()
    )
    duplicate_sequence_occurrences = int(
        valid_sample_ids.duplicated(keep="first").sum()
    )
    sequence_delta_one_count = int((sample_diff == 1).sum())
    all_zero_csi_rows = int(
        (numeric_csi.eq(0).all(axis=1) & numeric_csi.notna().all(axis=1)).sum()
    )
    summary: dict[str, Any] = {
        "input_file": str(input_path),
        "input_sha256": source_hash_before,
        "raw_header_fields": len(EXPECTED_HEADER),
        "data_rows": int(len(metadata)),
        "data_row_field_width_distribution": {
            str(width): int(count)
            for width, count in Counter(parse_quality["raw_field_count"]).items()
        },
        "declared_length_distribution": {
            str(int(value)): int(count)
            for value, count in metadata["length"].value_counts(dropna=True).items()
        },
        "header_field_names": EXPECTED_HEADER,
        "metadata_columns": METADATA_COLUMNS,
        "expected_csi_value_count": int(expected_count),
        "csi_output_column_count": int(len(csi_columns)),
        "rows_with_csi_count_mismatch": int(
            parse_quality["parse_issue_codes"].str.contains(
                "csi_count_length_mismatch", regex=False
            ).sum()
        ),
        "parse_invalid_rows": int((~parse_quality["parse_valid"]).sum()),
        "valid_timestamp_rows": int(valid_timestamp.sum()),
        "timestamp_parse_failures": int((~valid_timestamp).sum()),
        "timestamp_duplicate_occurrences_excluding_first": parsed_duplicate_occurrences,
        "timestamp_duplicate_rows_involved": int(
            duplicate_timestamp.sum()
        ),
        "distinct_timestamp_values_repeated": duplicate_timestamp_values,
        "timestamp_diff_zero_count": int(timestamp_zero.sum()),
        "timestamp_diff_negative_count": int(timestamp_negative.sum()),
        "timestamp_diff_positive_count": int((timestamp_diff > 0).sum()),
        "timestamp_interval_seconds": interval_stats,
        "timestamp_interval_zero_count": int(timestamp_zero.sum()),
        "timestamp_interval_negative_count": int(timestamp_negative.sum()),
        "timestamp_interval_positive_count": int((timestamp_diff > 0).sum()),
        "timestamp_positive_interval_min_seconds": (
            float(positive_intervals.min()) if not positive_intervals.empty else None
        ),
        "timestamp_positive_interval_median_seconds": (
            float(positive_intervals.median()) if not positive_intervals.empty else None
        ),
        "timestamp_positive_interval_max_seconds": (
            float(positive_intervals.max()) if not positive_intervals.empty else None
        ),
        "timestamp_gap_heuristic_threshold_seconds": gap_threshold,
        "timestamp_gap_suspect_count": int(suspicious_gap.sum()),
        "timestamp_first_valid": (
            parsed_timestamps.iloc[0].isoformat() if not parsed_timestamps.empty else None
        ),
        "timestamp_last_valid": (
            parsed_timestamps.iloc[-1].isoformat() if not parsed_timestamps.empty else None
        ),
        "timestamp_range_duration_seconds": (
            float((parsed_timestamps.max() - parsed_timestamps.min()).total_seconds())
            if not parsed_timestamps.empty else None
        ),
        "timestamp_original_order_elapsed_seconds": (
            float((timestamp_parsed.iloc[-1] - timestamp_parsed.iloc[0]).total_seconds())
            if len(timestamp_parsed) > 1
            and pd.notna(timestamp_parsed.iloc[0])
            and pd.notna(timestamp_parsed.iloc[-1]) else None
        ),
        "sample_id_min": int(valid_sample_ids.min()) if not valid_sample_ids.empty else None,
        "sample_id_max": int(valid_sample_ids.max()) if not valid_sample_ids.empty else None,
        "sample_id_unique_count": int(valid_sample_ids.nunique()),
        "sample_id_duplicate_occurrences_excluding_first": duplicate_sequence_occurrences,
        "sample_sequence_delta_one_count": sequence_delta_one_count,
        "sample_sequence_delta_not_one_count": int(sequence_diff_not_one.sum()),
        "sample_sequence_diff_negative_count": int((sample_diff < 0).sum()),
        "sample_sequence_diff_zero_count": int((sample_diff == 0).sum()),
        "sample_sequence_diff_positive_nonunit_count": int(
            ((sample_diff > 0) & (sample_diff != 1)).sum()
        ),
        "sample_sequence_interval": sequence_stats,
        "rssi_statistics": rssi_stats,
        "rssi_missing_count": int(rssi.isna().sum()),
        "csi_integer_value_statistics": csi_stats,
        "csi_integer_value_zero_count": int((finite_csi == 0).sum()),
        "csi_integer_value_zero_fraction": (
            float((finite_csi == 0).mean()) if finite_csi.size else None
        ),
        "csi_all_zero_sample_count": all_zero_csi_rows,
        "csi_nonfinite_or_missing_value_count": int(numeric_csi.isna().sum().sum()),
        "candidate_adjacent_pair_count": int(candidate_pair_count),
        "candidate_pairing_interpretation": (
            "Unverified diagnostic hypothesis: adjacent raw integers are grouped as pairs; "
            "no real/imaginary or subcarrier mapping is asserted."
        ),
        "problem_sample_count": int(len(problem_samples)),
        "source_sha256_after_analysis": _sha256(input_path),
    }

    metadata.to_csv(processed_dir / "esp32_metadata.csv", index=False)
    csi_values.to_csv(processed_dir / "esp32_csi_values.csv", index=False)
    sample_quality.drop(columns=["timestamp_parsed"]).to_csv(
        processed_dir / "sample_quality.csv", index=False
    )
    problem_samples.drop(columns=["timestamp_parsed"]).to_csv(
        processed_dir / "problem_samples.csv", index=False
    )
    csi_statistics.to_csv(processed_dir / "csi_value_statistics.csv", index=False)
    csi_frequency.to_csv(processed_dir / "csi_integer_value_frequency.csv", index=False)
    rssi_frequency.to_csv(processed_dir / "rssi_value_frequency.csv", index=False)
    candidate_pair_statistics.to_csv(
        processed_dir / "csi_pairing_hypothesis_statistics.csv", index=False
    )
    with (processed_dir / "quality_summary.json").open("w", encoding="utf-8") as output:
        json.dump(summary, output, ensure_ascii=False, indent=2, allow_nan=False)
        output.write("\n")

    _write_plots(
        metadata, csi_values, sample_quality, candidate_pair_count, output_dir
    )
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    if finite_csi.size:
        fig, ax = plt.subplots(figsize=(11, 4))
        value_min = int(np.min(finite_csi))
        value_max = int(np.max(finite_csi))
        ax.hist(
            finite_csi,
            bins=np.arange(value_min - 0.5, value_max + 1.5, 1),
            color="#ED7D31",
            alpha=0.85,
        )
        ax.set_title("Distribution of raw CSI integer values")
        ax.set_xlabel("Raw CSI integer value (not a subcarrier index)")
        ax.set_ylabel("Count")
        ax.grid(axis="y", alpha=0.25)
        fig.tight_layout()
        fig.savefig(output_dir / "csi_integer_value_distribution.png", dpi=160)
        plt.close(fig)
    return AuditResult(
        metadata=metadata,
        csi_values=csi_values,
        sample_quality=sample_quality.drop(columns=["timestamp_parsed"]),
        problem_samples=problem_samples.drop(columns=["timestamp_parsed"]),
        csi_value_statistics=csi_statistics,
        candidate_pair_statistics=candidate_pair_statistics,
        summary=summary,
    )
