# Panduan WiFiSENSE Live Bridge

Dokumen ini menjelaskan cara menjalankan jembatan inferensi [`analysis/scripts/live_bridge.py`](../analysis/scripts/live_bridge.py) yang membaca data CSI (dari file replay atau serial), mengekstrak fitur bersama melalui [`analysis/scripts/wifisense_features.py`](../analysis/scripts/wifisense_features.py), menjalankan model biner (`models/model.joblib`), dan mengirim hasil ke tabel Supabase `deteksi` untuk dibaca aplikasi Android lewat Realtime.

## Prasyarat & Aturan Kunci

1. Salin `.env.example` menjadi `.env` di root repositori, lalu isi `SUPABASE_SECRET_KEY`:
   ```text
   SUPABASE_URL=https://gcgteveqpqpkxgdrpxyy.supabase.co
   SUPABASE_SECRET_KEY=<isi_kunci_anda>
   ```
2. **Jangan pernah** meng-commit file `.env` atau mencetak nilai `SUPABASE_SECRET_KEY` di log, terminal, maupun dokumentasi. File `.env` dan `models/*.joblib` sudah masuk `.gitignore`.
3. Skrip memakai `numpy`, `pandas`, `scikit-learn`, `joblib`, dan pustaka standar Python (`urllib`). Versi `scikit-learn` harus cocok dengan `sklearn_version` di `models/model_meta.json`; jika berbeda, skrip akan berhenti dengan pesan kesalahan.

### Melatih Ulang Bila Versi `scikit-learn` Berubah

Jika versi `scikit-learn` di lingkungan lokal berbeda dari `sklearn_version` pada `models/model_meta.json`, jangan mematikan penjaga versi atau mengubah field `sklearn_version` secara manual. Jalankan [`analysis/scripts/train_pilot_model.py`](../analysis/scripts/train_pilot_model.py) memakai lingkungan Python lokal untuk memverifikasi paritas fitur terhadap `models/kaggle_sklearn161/model_meta.json` lalu menghasilkan ulang `models/model.joblib` dan `models/model_meta.json` (`model_version: "pilot-v2-rf-binary-local"`):

```bash
python analysis/scripts/train_pilot_model.py
```

## Cara Pakai

### 1. Mode Dry-Run (tanpa jaringan, tidak memerlukan `.env`)
Menjalankan replay sesi dari `data/dataset_v2` dan mencetak payload JSON yang akan dikirim ke terminal tanpa melakukan permintaan HTTP:

```bash
python analysis/scripts/live_bridge.py --source replay --replay-session capture_20261207_133030 --speed 10 --dry-run
```

### 2. Mode Check (uji koneksi satu baris ke Supabase)
Mengirim satu baris uji (`device_id: "conn-test"`, `model_version: "conn-test"`, `mode: "synthetic"`, `occupied: false`) ke `SUPABASE_URL/rest/v1/deteksi` dan mencetak status HTTP tanpa menghapus data apa pun:

```bash
python analysis/scripts/live_bridge.py --check
```

Tambahkan `--dry-run` bersama `--check` jika hanya ingin memeriksa format payload tanpa mengirim permintaan jaringan.

### 3. Mode Replay ke Supabase
Memutar ulang sesi dari `data/dataset_v2` sesuai selisih `timestamp_ms / speed` (tidur maksimum per baris dibatasi 3 detik; deteksi gap tetap memakai timestamp perangkat di file):

```bash
python analysis/scripts/live_bridge.py --source replay --replay-session capture_20261207_133030 --speed 1.0 --smooth 3
```

Opsi tambahan:
- `--loop`: mengulang sesi replay secara terus-menerus.
- `--device-id`: ID perangkat (bawaan `esp32-rx-01`).
- `--mode-override`: menimpa kolom `mode` (`replay`, `live`, atau `synthetic`).
- `--model-dir`: lokasi `model.joblib` dan `model_meta.json` (bawaan `models`).

### 4. Mode Serial
`--source serial` (dengan `--port` dan `--baud`, bawaan `921600`) mengimpor `pyserial` hanya saat dipilih. Saat ini `SerialSource.parse_line` belum diimplementasikan (`NotImplementedError`) karena format baris serial langsung dari firmware ESP32 belum terdokumentasi di `docs/DATA_FORMAT.md` maupun source firmware di repositori.

## Keterbatasan

- **Model biner saja**: model saat ini hanya mengklasifikasikan dua kelas (`occupied`: kosong atau ada orang). Kolom `jumlah_orang` selalu dikirim `null`.
- **Belum tervalidasi lintas hari**: sebagaimana dicatat di `models/model_meta.json`, model pilot v2 belum tervalidasi lintas hari dan data latihnya masih berpotensi dipengaruhi waktu capture. Hasil prediksi masih dalam tahap validasi.
- **Latensi sisi laptop saja**: metrik median dan p95 latensi yang dicetak setiap 60 detik hanya mengukur selisih waktu dari sampel terakhir window diterima hingga HTTP POST selesai di laptop, bukan latensi menyeluruh sampai tampilan layar ponsel Android.
- **Status gap**: jika window tidak memenuhi `min_samples` atau memiliki jeda antar-sampel lebih dari `max_gap_s`, skrip mengirim `signal_status: "gap"` dengan `occupied` terakhir yang valid dan `confidence: null` (tidak mengirim apa pun jika belum ada prediksi valid).
