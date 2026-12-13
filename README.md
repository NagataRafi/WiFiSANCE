# WiFiSENSE

WiFiSENSE adalah proyek PBL yang mengeksplorasi penggunaan Channel State Information (CSI) Wi-Fi untuk memperkirakan jumlah manusia di suatu area tanpa bergantung pada kamera sebagai sensor utama. Sistem inti dibangun dari dua ESP32: satu sebagai transmitter (TX) dan satu sebagai receiver (RX), dengan pipeline pemrosesan yang mencakup CSI, DSP, Machine Learning, backend, dan aplikasi mobile.

## Tujuan Proyek

- Menggunakan dua ESP32 sebagai perangkat utama untuk komunikasi Wi-Fi dan akuisisi CSI.
- Mengumpulkan data CSI dari receiver dan memastikan format data terdokumentasi dengan baik.
- Membangun pipeline parsing, preprocessing, filtering, dan ekstraksi fitur CSI.
- Menyusun dataset berlabel jumlah manusia berdasarkan ground truth.
- Menciptakan model pembelajaran mesin baseline untuk estimasi jumlah manusia.
- Menyediakan backend untuk menerima hasil estimasi dan mobile/dashboard untuk visualisasi.

## Teknologi dan Arsitektur Tingkat Tinggi

Arsitektur utama proyek mengikuti alur berikut:

ESP32 TX -> Wi-Fi signal propagation -> ESP32 RX -> CSI acquisition -> DSP pipeline -> Feature extraction -> ML inference -> Backend API -> Mobile/dashboard

Komponen utama dalam repositori ini dipisahkan berdasarkan fungsi:

- Firmware ESP32: sistem komunikasi dan akuisisi CSI.
- Processing: parsing, validasi, preprocessing, dan feature engineering.
- Models: dataset, training, evaluasi, dan artefak model.
- Backend: REST API, log status, dan penyimpanan hasil.
- Mobile: antarmuka pengguna untuk menampilkan estimasi.

## Status Pengembangan

Status proyek saat ini mencakup fondasi repository serta eksplorasi awal dataset WiCount eksternal untuk visualisasi CSI. Dataset tersebut bukan data yang diakuisisi oleh perangkat WiFiSENSE. Aplikasi Android awal sudah tersedia di `mobile/` (rilis APK debug v1.0.0), tetapi masih berjalan dalam Mode Demo dengan data acak dan belum terhubung ke inference CSI maupun backend WiFiSENSE. Firmware produksi, model AI, backend runtime, dan aplikasi mobile final belum dibuat.

Segala keputusan yang belum dikonfirmasi akan tetap ditandai sebagai `TBD`.

## Struktur Direktori

```text
WiFiSANSE/
├── AGENTS.md
├── README.md
├── PRD.md
├── roadmap.md
├── changelog.md
├── .gitignore
├── docs/
│   ├── ARCHITECTURE.md
│   ├── REPOSITORY_AUDIT.md
│   ├── DATA_FORMAT.md
│   ├── DSP_PIPELINE.md
│   ├── AI_MODEL.md
│   └── TESTING_PLAN.md
├── firmware/
│   ├── transmitter/
│   │   └── README.md
│   └── receiver/
│       └── README.md
├── data/
│   ├── raw/
│   │   └── .gitkeep
│   ├── processed/
│   │   └── .gitkeep
│   ├── labeled/
│   │   └── .gitkeep
│   └── README.md
├── processing/
│   ├── parser/
│   │   └── README.md
│   ├── preprocessing/
│   │   └── README.md
│   └── feature_extraction/
│       └── README.md
├── models/
│   └── README.md
├── backend/
│   └── README.md
├── mobile/
│   ├── README.md
│   ├── app/
│   ├── esp32/
│   └── supabase/
├── tests/
│   └── README.md
├── references/
│   └── REPOSITORIES.md
├── analysis/
│   ├── dataset/
│   │   └── WiCount/
│   ├── notebooks/
│   │   └── csi_visualization.ipynb
│   ├── scripts/
│   ├── outputs/
│   └── requirements.txt
└── .gitignore
```

## Cara Memulai Pengembangan

1. Baca `PRD.md` sebagai dokumen kebutuhan utama.
2. Review `AGENTS.md` untuk aturan AI agent dan alur kerja proyek.
3. Gunakan `roadmap.md` untuk memahami urutan pekerjaan 3 minggu.
4. Notebook visualisasi WiCount tersedia di `analysis/notebooks/csi_visualization.ipynb`; audit dataset ada di `docs/WICOUNT_DATASET_AUDIT.md`.
5. Untuk memakai environment analisis, gunakan `.venv` dan dependency yang tercatat di `analysis/requirements.txt`.
6. Mulai dari modul `firmware`, `processing`, dan `docs` untuk memvalidasi CSI dan format data milik WiFiSENSE.
7. Hindari pembuatan firmware, model, backend, atau aplikasi final sebelum kebutuhan dan eksperimen terdokumentasi.

## Capture CSI Perangkat

Jalankan capture dari root repository. Script membaca satu aliran serial RX,
memvalidasi jumlah kolom berdasarkan `csi_len`, dan menyimpan data mentah tanpa
mengubah nilai CSI. Sebelum membuka port, operator melihat occupancy, motion
state, dan folder tujuan, lalu mengetik `Y` untuk mengonfirmasi label. Label
occupancy berasal dari nama folder `<N> orang`; capture yang foldernya sudah ada
tidak akan menimpa data.

Contoh satu sesi 3 menit:

```powershell
python analysis\scripts\capture_csi.py --port COM8 --baud 921600 --occupancy 2 --motion-state diam --duration 180 --live
```

Default folder hasil adalah
`data\dataset_v2\<N> orang\capture_YYYYMMDD_HHMMSS\`, berisi:

- `csi_data.csv` — kolom tetap firmware diikuti nilai CSI signed int8 mentah;
- `capture_log.txt` — event serial dan laporan statistik;
- `capture_metadata.json` — konfigurasi yang dilaporkan firmware, statistik
  interval, ringkasan capture, disconnect, dan reboot yang terdeteksi.

Opsi `--live` memakai pembacaan serial yang sama dengan CSV. Grafik menampilkan
RSSI, heatmap nilai byte CSI menurut indeks byte, dan `mean(abs(byte))` sebagai
indikator diagnostik. Indikator terakhir bukan amplitude kompleks yang
terkalibrasi: layout I/Q dan pemetaan byte menjadi subcarrier pada ESP32-C6
belum tervalidasi. Jika `first_word_invalid=1`, empat byte pertama dikecualikan
hanya dari indikator grafik; CSV tetap menyimpan semuanya. Nilai byte nol
dipertahankan apa adanya dan artinya belum diketahui, sehingga tidak boleh
ditafsirkan sebagai subcarrier tertentu atau CSI yang tidak valid tanpa bukti
tambahan. Menutup jendela grafik menghentikan capture dengan rapi dan tetap
menulis data yang sudah diterima.

## Referensi Dokumentasi

- `PRD.md` — persyaratan produk dan batasan proyek.
- `roadmap.md` — jadwal 3 minggu dan milestone.
- `docs/ARCHITECTURE.md` — arsitektur sistem.
- `docs/DATA_FORMAT.md` — spesifikasi data internasional CSI.
- `docs/DSP_PIPELINE.md` — rencana pipeline pemrosesan sinyal.
- `docs/AI_MODEL.md` — rencana dataset dan model.
- `docs/TESTING_PLAN.md` — strategi pengujian.
- `docs/REPOSITORY_AUDIT.md` — audit repository referensi.
- `docs/WICOUNT_DATASET_AUDIT.md` — fakta, keterbatasan, dan kompatibilitas dataset WiCount.
- `references/REPOSITORIES.md` — daftar repositori referensi yang perlu diaudit.

## Catatan

Proyek ini bertujuan untuk membangun fondasi yang jujur, terdokumentasi, dan modular. Semua asumsi hardware, konfigurasi firmware, kelas target, dan framework teknis yang belum divalidasi tetap ditandai sebagai `TBD`.
