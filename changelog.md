# Changelog

## [0.1.0] - 2026-11-12

### Added

- Initial project structure.
- Initial project documentation.
- PRD, roadmap, and agent instructions.

## [Unreleased]

### Added

- WiCount dataset clone and verified archive at `analysis/dataset/WiCount/`.
- Dataset schema, class counts, CSI representation, and limitations audit.
- CSI visualization notebook and 3D comparison output based on original dataset rows.
- Analysis requirements and a project `.venv` reusing available scientific packages, with only missing Jupyter packages installed.
- README and roadmap updated to reflect the external dataset analysis and its scope.
- Deep descriptive CSI analysis of all 15 WiCount recordings, including session/class statistics, quality checks, six figures, and grouped-split leakage guidance; no ML training.
- DSP and feature-engineering notebook covering filter comparison, normalization review, windowing experiments, and feature matrix export on the full WiCount archive.
- Generated artifacts for signal filtering, feature analysis, and windowing under `analysis/outputs` and `analysis/processed` without moving into ML training.
- CSI quality-assurance notebook and report covering feature-definition validation, duplicate timestamp analysis, redundancy review, PCA standardization, and leakage-safe split guidance; no ML training.
- Final WiCount dataset validation notebook and report, including original-row-order timestamp/sequence audit, non-destructive feature reduction recommendations, group-split feasibility, preprocessing leakage review, and generated validation plots; no ML training.
- Limited WiCount ML baseline experiment with 13 recording-level holdout folds for classes 1 and 2, comparing full and frozen compact features across Logistic Regression, Random Forest, and RBF-SVM; OOF metrics and error artifacts generated.
- Added pinned scikit-learn 1.9.1 to analysis requirements for the requested baseline classifiers, plus experiment documentation and roadmap status updates; no ESP32, backend, or mobile implementation.
- Added a reusable parser and executed notebook for the supplied ESP32 CSI capture; produced separated metadata/CSI tables, timestamp/sequence/RSSI/CSI quality summaries, candidate-pair diagnostics, and plots. The source CSV hash was unchanged; no CSI layout or subcarrier mapping was inferred and no ML training was performed.
- Added a focused standard-library unit test for unquoted CSI-tail parsing, preserving zero values, and flagging malformed CSI rows.
- Added a Pandas-validated manifest and summary for 15 ESP32-C6 capture sessions, recording folder-label mismatches, unknown/dynamic labels, and data-quality metrics; raw CSV and XLSX files were not added.
- Recomputed the ESP32 dataset manifest and summary from all 15 raw CSI sessions, adding training eligibility and exclusions for the initial test session and dynamic-label scenarios; raw capture files were unchanged.
- Added an Android app (Kotlin + Jetpack Compose, minSdk 26) under `mobile/` with Beranda, Riwayat Deteksi, and Pengaturan screens, Supabase table schema, an example ESP32 uploader sketch, unit tests, and `mobile/.gitignore`; the existing `mobile/README.md` was extended, not replaced. Without Supabase configuration the app runs in Demo Mode with random data; it is not yet connected to CSI inference or the WiFiSENSE backend.
- Published GitHub Release v1.0.0 with a debug-signed APK built in Demo Mode (no Supabase URL/key embedded); not a release-keystore build.
- Added the capture schedule workbook and tracked the raw ESP32 capture sessions with their CSV, metadata, logs, and workbook exports; updated ignore rules without modifying capture data.
- Added synthetic CSI generator (`analysis/scripts/generate_synthetic_csi.py`) for `pipeline_test` and `training_aux` scenarios under `data/synthetic/`, with per-scenario `manifest.csv`, unit tests (`tests/test_synthetic_csi_generator.py`), `data/synthetic/README.md`, and `.gitignore` exclusions for generated session files.
- Updated the Android app under `mobile/` for the new `public.deteksi` Supabase schema (`occupied`, nullable `jumlah_orang`, `rate_hz`, `signal_status`, `model_version`, `mode`, 10-second offline / `LIVE`-`DIJEDA`-`OFFLINE` handling, updated unit tests, `mobile/.gitattributes`, and read-only RLS schema/docs) and added `.github/workflows/android-ci.yml` for GitHub Actions unit tests and debug APK builds (not yet executed locally).

### Planned

- Repeatable CSI acquisition and hardware format verification.
- WiFiSENSE-specific ESP32 data collection and ground-truth labeling workflow.
- ML baseline and evaluation.
- Backend/API and mobile presentation layer.
