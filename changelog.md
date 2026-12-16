# Changelog

## [0.1.0] - 2026-11-12

### Added

- Initial project structure.
- Initial project documentation.
- PRD, roadmap, and agent instructions.

## [Unreleased]

### Added

- Added capture operator confirmation, explicit session path reporting, #DIAG parsing, reboot-aware interval summaries, and final metadata fields for row count, effective rate, p95 interval, gaps over 500 ms, disconnects, reboots, actual duration, and channel.
- Added `--live` plots using the same parsed rows written to CSV, with one serial reader feeding a queue. The CSI chart is explicitly a raw-byte diagnostic proxy/heatmap; ESP32-C6 I/Q and subcarrier mapping remain unverified.
- Verified a 30-second live serial parse on COM8: 1,500 CSI rows, 30 `#META` lines, no rejected rows, `csi_len=128`, and source MAC `20:e7:c8:66:e9:cd`.
- Verified the 60-second `--live` capture at `data/dataset_v2/0 orang/capture_20261206_014557`: 3,001 rows, 50.00 Hz, p95 24 ms, zero gaps over 500 ms, zero disconnects/reboots, zero dropped/rejected rows, duration 60.08 seconds, channel 6.
- Added seven focused capture parser/statistics tests. The full `python -m unittest` run found seven passing tests but could not import the existing ESP32 sample-parser test because `pandas` is absent from the active Python environment; no package was installed.
- Added an OFDM 6 Mbps raw non-QoS AP broadcast frame at 50 Hz via `esp_wifi_80211_tx`; disabled the UDP test sender to avoid interference. RX now counts TX-origin management/beacon, data, and addressable control frames via a promiscuous callback and reports per-second rates in `#META`.
- Verified on hardware: TX API accepted 501 frames with 0 failures in 10 seconds (50.01/s); RX captured 3,000 CSI rows in a 60-second serial run, all from the TX MAC, with 128-byte CSI, at least 23 rows in each measured second bin, dropped=0, and no observed fault/reset.
- Added TX AP MAC/channel startup event during the earlier UDP broadcast test; the current raw-frame test supersedes that sender.
- Reworked RX into an unassociated channel-6 sniffer using a data-frame promiscuous filter and CSI legacy/HT20; removed IP association and UDP listener dependencies. `#DIAG` now reports the first 20 callbacks after sniffer startup. Initial 30-second hardware test received no CSI from TX, so capture/live work remains blocked.
- Added temporary RX CSI callback diagnostics for the first 20 callbacks after `got_ip`, emitted by the serial task. A-test used 802.11b/g only; Uji B restores the default STA protocol and disables AMPDU RX.
- Moved RX promiscuous mode, CSI callback registration, CSI configuration, and CSI enable to run after `IP_EVENT_STA_GOT_IP`; callback registration is guarded to occur once, while config/enable are reapplied after reconnect.
- Fixed RX serial-task stack overflow by moving the 8 KiB CSI line buffer to static storage, checking a compile-time worst-case size for 1,024 signed CSI values, and increasing the `csi_serial` task stack to 12 KiB.
- Corrected receiver CSI source-MAC filter to the TX SoftAP MAC `20:e7:c8:66:e9:cd`; CSI callback, configuration, and enable setup remain before station connect because the API does not require reactivation on connected/got-IP events.
- Added first ESP-IDF v6.1.1 TX (ESP32) and RX (ESP32-C6) firmware projects, shared lab AP settings, CSI raw-byte queue/logger, and a pyserial capture CLI targeting `data/dataset_v2`; hardware capture and >45 Hz stability remain unverified.
- Documented the serial CSI row schema, runtime CSI length limitations, verified board identities, firmware build instructions, and capture workflow; added focused capture parser and interval-statistics tests.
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
- Added shared CSI feature module (`analysis/scripts/wifisense_features.py`), replay/serial Supabase bridge (`analysis/scripts/live_bridge.py`), `.env.example`, `docs/LIVE_BRIDGE.md`, and unit tests (`tests/test_live_bridge.py`).
- Moved Kaggle scikit-learn 1.6.1 model artifacts to `models/kaggle_sklearn161/` (ignored in `.gitignore`), added local retraining script `analysis/scripts/train_pilot_model.py` using shared `wifisense_features.py` with golden parity verification, and documented local retraining in `docs/LIVE_BRIDGE.md`.
- Implemented live ESP32 `SerialSource` (DTR/RTS disabled before `open()`, strict 136-column CSI validation, auto-reconnect, reboot detection, 3s gap / 10s offline handling), `--list-ports`, and `--truth-occupied` / `--truth-note` local logging (`data/live_logs/`, ignored in `.gitignore`) in `analysis/scripts/live_bridge.py`, with unit tests and updated `docs/LIVE_BRIDGE.md`.
- Updated the Android app under `mobile/` for the new `public.deteksi` Supabase schema (`occupied`, nullable `jumlah_orang`, `rate_hz`, `signal_status`, `model_version`, `mode`, 10-second offline / `LIVE`-`DIJEDA`-`OFFLINE` handling, updated unit tests, `mobile/.gitattributes`, and read-only RLS schema/docs) and added `.github/workflows/android-ci.yml` for GitHub Actions unit tests and debug APK builds (not yet executed locally).
- Extended `analysis/scripts/live_bridge.py` payload with `profil_amp`, `profil_var` (derived from `wifisense_features.py` mean/std slices for active subcarriers, `null` on `gap`/`offline`/non-finite), and `prob_jumlah` (`null`, reserved for future multi-class people-count model), plus `--no-profile`, 60-second average payload size logging, unit tests, and updated `docs/LIVE_BRIDGE.md`.
- Updated the Android app (`mobile/`) on `feat/mobile-detail` with nullable `confidence` ("Probabilitas model" / "Bukan akurasi"), `profilAmp`/`profilVar`/`probJumlah` DTO validation and `ambilTerbaruPerangkat` repository query, a read-only Material 3 "Detail Ruangan" `ModalBottomSheet` featuring people-count status, signal quality, and a 56×60 Compose `Canvas` CSI heatmap (`Amplitudo` / `Variasi`, p5–p95 scale), plus unit tests (`DeteksiDtoTest`, `HeatmapCsiMathTest`, `DetailRuanganViewModelTest`) and updated `mobile/README.md`.
- Prepared the repository for open-source collaboration on `docs/open-source`: added Apache-2.0 `LICENSE`, `NOTICE`, Contributor Covenant 2.1 `CODE_OF_CONDUCT.md`, `CONTRIBUTING.md`, `SECURITY.md`, `CITATION.cff`, `.github/ISSUE_TEMPLATE/` forms (`bug_report.yml`, `feature_request.yml`, `research_question.yml`, `config.yml`), `.github/PULL_REQUEST_TEMPLATE.md`, and updated `README.md` with bilingual summary, status/warnings, component links, and external dataset attribution.
- Prepared Android app release `v1.1.0` (`versionCode = 2`) on `chore/release-1.1.0`: replaced old Pengaturan "Tentang Aplikasi" text with localized `strings.xml` disclaimers, license (`Apache-2.0`), and clickable source link (`LocalUriHandler`), added `.github/workflows/android-release.yml` for draft prerelease debug APK builds on `v*` tags, and updated version notes in `README.md` and `mobile/README.md`.
- Added centered app logo (`docs/assets/wifisense-logo.svg`, derived from `mobile/app/src/main/res/` launcher icon), title, subtitle, and badge row (Android CI, Apache-2.0 license, and contributions) to the top of `README.md`.
- Added Android notifications (`POST_NOTIFICATIONS` permission on API 33+, `DeteksiNotificationHelper` with `wifisense_connection` and `wifisense_occupancy` channels, `PelacakNotifikasi` with one-shot connect alert and 15s cooldown occupancy transition alert excluded from initial load and Demo/Synthetic mode, plus `SharedPreferences` toggle in Pengaturan) and bumped app version to `1.2.0` (`versionCode = 3`) in `mobile/app/build.gradle.kts`, `README.md`, and `mobile/README.md`.
- Added an info button (`Icons.Outlined.Info`) and Material 3 explanation `AlertDialog` ("Cara Membaca Heatmap CSI") on the Detail Ruangan heatmap card using `strings.xml` resources, added ViewModel/string tests in `DetailRuanganViewModelTest.kt`, and bumped app version to `1.2.1` (`versionCode = 4`).

### Planned

- Repeatable CSI acquisition and hardware format verification.
- WiFiSENSE-specific ESP32 data collection and ground-truth labeling workflow.
- ML baseline and evaluation.
- Backend/API and mobile presentation layer.
