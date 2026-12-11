# WiFiSENSE Synthetic CSI Data

> **PERINGATAN**: Seluruh data di direktori ini adalah **data sintetis** yang dibuat secara programatis oleh [`analysis/scripts/generate_synthetic_csi.py`](../../analysis/scripts/generate_synthetic_csi.py), **bukan** hasil pengukuran perangkat keras ESP32 dan **bukan** simulasi fisika propagasi Wi-Fi yang sebenarnya.

## Tujuan Penggunaan

1. **`pipeline_test`** (`clean_interleaved`, `blocked_with_drift`, `no_signal_interleaved`, `degraded`):
   Menguji loader CSV/metadata, pemisahan fitur, deteksi gap/rate, dan validasi anti-leakage pada pipeline pemrosesan.
2. **`training_aux`** (`train_randomized`):
   Data tambahan untuk eksperimen pelatihan lintas-ruangan sintetis (`train` / `val` split berdasarkan `room_id`).

## Aturan Evaluasi & Batasan Wajib

- **Dilarang keras** memasukkan data sintetis ke set uji (`test set`) atau ke `data/dataset/` maupun `data/dataset_v2/`.
- **Dilarang keras** melaporkan metrik pada data sintetis sebagai performa sistem WiFiSENSE.
- Setiap model yang dilatih dengan bantuan data sintetis **wajib dievaluasi hanya pada data asli** (`data/dataset` / `data/dataset_v2`) dan **dibandingkan dengan baseline yang dilatih dari data asli saja**.
- Model sinyal pada generator adalah aproksimasi matematis sederhana (multipath acak, modulasi periodik/fluktuasi pita frekuensi, derau Gaussian, dan drift) dan **tidak meniru fisika Wi-Fi sebenarnya**.

## Reproduksibilitas

File sesi (`csi_data.csv` dan `capture_metadata.json`) diabaikan oleh `.gitignore` dan dapat dibuat ulang secara identik menggunakan `--seed` yang sama:

```bash
python analysis/scripts/generate_synthetic_csi.py --scenario all --seed 42 --duration 60 --rooms 12 --sessions-per-combo 2
```

Hanya skrip generator, `README.md` ini, dan file `manifest.csv` per skenario yang dilacak di Git.
