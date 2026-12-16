<div align="center">
  <img src="docs/assets/wifisense-logo.svg" alt="Logo WiFiSENSE" width="130" />
  <h1>WiFiSENSE</h1>
  <p>Prototipe pemantau hunian ruangan tanpa kamera berbasis Wi-Fi CSI (ESP32, Python, Supabase, dan Android)</p>
  <p align="center">
    <a href="https://github.com/NagataRafi/WiFiSENSE/actions/workflows/android-ci.yml"><img src="https://github.com/NagataRafi/WiFiSENSE/actions/workflows/android-ci.yml/badge.svg" alt="Android CI" /></a>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-Apache_2.0-blue.svg" alt="License: Apache-2.0" /></a>
    <a href="CONTRIBUTING.md"><img src="https://img.shields.io/badge/Contributions-welcome-brightgreen.svg" alt="Contributions welcome" /></a>
  </p>
</div>

**Indonesia:** WiFiSENSE adalah prototipe sistem pendeteksi hunian ruangan tanpa kamera berbasis *Wi-Fi Channel State Information* (CSI) yang memadukan `ESP32-C6` sebagai penerima (RX) dan `ESP32` sebagai pemancar (TX), pipeline inferensi Python (`scikit-learn`), backend penyimpanan dan Realtime Supabase, serta aplikasi pemantau Android (Jetpack Compose).

**English:** WiFiSENSE is an experimental camera-free room occupancy sensing system based on Wi-Fi Channel State Information (CSI), combining an `ESP32-C6` receiver (RX) and `ESP32` transmitter (TX), a Python (`scikit-learn`) inference pipeline, a Supabase Realtime backend, and an Android monitoring application.

---

## Status

- **Prototipe eksperimental**: sistem masih berada pada tahap eksperimen dan pengembangan terbuka.
- **Keterbatasan model**: model biner saat ini baru membedakan ada atau tidaknya orang (`occupied`) dan **belum tervalidasi** lintas hari maupun lintas ruangan.
- **Jumlah orang**: perkiraan jumlah orang (`0–3`) **belum tersedia** (kolom `jumlah_orang` dan `prob_jumlah` saat ini bernilai `null`).

## Peringatan

> **Peringatan:** Proyek ini **tidak ditujukan** untuk aplikasi keselamatan jiwa, sistem keamanan fisik, pemantauan medis, atau pengambilan keputusan kritis apa pun.

---

## Komponen

| Komponen | Deskripsi | Dokumentasi |
| --- | --- | --- |
| **Firmware** | Firmware ESP-IDF untuk `ESP32` TX dan `ESP32-C6` RX yang mengirimkan serta mencetak baris data CSI melalui antarmuka serial. | [`firmware/receiver/README.md`](firmware/receiver/README.md), [`docs/FIRMWARE_IMPLEMENTATION_PLAN.md`](docs/FIRMWARE_IMPLEMENTATION_PLAN.md) |
| **Skrip Jembatan** | Jembatan Python (`live_bridge.py`) yang membaca aliran serial atau replay CSV, menghitung fitur CSI bersama, menjalankan inferensi biner, dan mengirim hasil ke Supabase. | [`docs/LIVE_BRIDGE.md`](docs/LIVE_BRIDGE.md) |
| **Model** | Metadata dan pipeline pelatihan lokal `RandomForestClassifier` biner (`pilot-v2-rf-binary-local`) yang masih **belum tervalidasi**. | [`models/README.md`](models/README.md), [`docs/AI_MODEL.md`](docs/AI_MODEL.md) |
| **Backend** | Tabel `public.deteksi` di Supabase dengan akses baca publik terbatas RLS serta streaming pembaruan melalui Supabase Realtime. | [`mobile/supabase/schema.sql`](mobile/supabase/schema.sql), [`backend/README.md`](backend/README.md) |
| **Aplikasi** | Aplikasi Android (`v1.2.0`, Kotlin + Jetpack Compose) untuk memantau status ruangan, probabilitas model, heatmap CSI 56×60, notifikasi Realtime, dan riwayat deteksi. | [`mobile/README.md`](mobile/README.md) |

---

## Memulai

1. **Menjalankan skrip jembatan / replay / pelatihan lokal (Python)**: ikuti panduan lingkungan `.venv`, konfigurasi `.env`, mode `--dry-run`, dan mode serial di [`docs/LIVE_BRIDGE.md`](docs/LIVE_BRIDGE.md).
2. **Membangun atau menjalankan aplikasi Android**: ikuti panduan konfigurasi `local.properties` dan build Android Studio / Gradle di [`mobile/README.md`](mobile/README.md) (build dan unit test otomatis juga berjalan melalui `.github/workflows/android-ci.yml`).

---

## Tentang Proyek PBL

WiFiSENSE dikembangkan sebagai proyek *Project-Based Learning* (PBL) **Kelompok 1 Kelas 3C&4U Program Studi Jaringan Telekomunikasi Digital, Politeknik Negeri Malang (Polinema)**. Repositori ini dibuka sebagai proyek sumber terbuka untuk dipelajari, diuji ulang, dan dikembangkan bersama peneliti maupun mahasiswa.

## Berkontribusi

Kontribusi sangat diterima. Sebelum mengirim Pull Request, silakan baca:

- Panduan kontribusi & kebijakan data: [`CONTRIBUTING.md`](CONTRIBUTING.md)
- Kode etik komunitas: [`CODE_OF_CONDUCT.md`](CODE_OF_CONDUCT.md)
- Kebijakan pelaporan kerentanan keamanan: [`SECURITY.md`](SECURITY.md)

## Lisensi

- **Kode sumber & dokumentasi**: dilisensikan di bawah **Apache License, Version 2.0** — lihat berkas [`LICENSE`](LICENSE) dan [`NOTICE`](NOTICE).
- **Dataset**: dataset belum dilepas bersama kode di bawah lisensi yang sama; ketentuan penggunaan dan distribusi dataset akan ditetapkan secara terpisah.

## Sitasi

Jika Anda menggunakan atau merujuk proyek ini dalam penelitian atau tugas akademik, silakan gunakan metadata sitasi di [`CITATION.cff`](CITATION.cff).

## Sumber Eksternal

- Dataset **WiCount** (`analysis/dataset/WiCount/`) hanya dipakai untuk eksplorasi dan audit awal di notebook analisis; dataset tersebut **tidak** disebarkan ulang dalam repositori ini dan lisensinya masih **belum terverifikasi** (lihat [`docs/WICOUNT_DATASET_AUDIT.md`](docs/WICOUNT_DATASET_AUDIT.md)).

---

## Tujuan Proyek & Arsitektur Tingkat Tinggi

```text
ESP32 TX -> Wi-Fi signal propagation -> ESP32-C6 RX -> CSI serial stream -> Shared feature extraction -> Binary ML inference -> Supabase (`deteksi`) -> Android Realtime UI
```

- Menggunakan dua ESP32 (`ESP32-D0WD-V3` TX dan `ESP32-C6` RX) untuk komunikasi Wi-Fi dan akuisisi CSI.
- Menjaga pemisahan antara data mentah, modul fitur bersama (`analysis/scripts/wifisense_features.py`), skrip inferensi (`analysis/scripts/live_bridge.py`), backend Supabase, dan aplikasi mobile.
- Menghindari klaim akurasi atau generalisasi sebelum validasi lintas hari dan lintas ruangan selesai dilakukan.

## Capture CSI Perangkat

Jalankan capture dari root repository. Script membaca satu aliran serial RX, memvalidasi jumlah kolom berdasarkan `csi_len`, dan menyimpan data mentah tanpa mengubah nilai CSI. Sebelum membuka port, operator melihat occupancy, motion state, dan folder tujuan, lalu mengetik `Y` untuk mengonfirmasi label. Label occupancy berasal dari nama folder `<N> orang`; capture yang foldernya sudah ada tidak akan menimpa data.

Contoh satu sesi 3 menit:

```powershell
python analysis\scripts\capture_csi.py --port COM8 --baud 921600 --occupancy 2 --motion-state diam --duration 180 --live
```

Default folder hasil adalah `data\dataset_v2\<N> orang\capture_YYYYMMDD_HHMMSS\`, berisi:

- `csi_data.csv` — kolom tetap firmware diikuti nilai CSI signed int8 mentah;
- `capture_log.txt` — event serial dan laporan statistik;
- `capture_metadata.json` — konfigurasi yang dilaporkan firmware, statistik interval, ringkasan capture, disconnect, dan reboot yang terdeteksi.

Opsi `--live` memakai pembacaan serial yang sama dengan CSV. Grafik menampilkan RSSI, heatmap nilai byte CSI menurut indeks byte, dan `mean(abs(byte))` sebagai indikator diagnostik. Indikator terakhir bukan amplitude kompleks yang terkalibrasi: layout I/Q dan pemetaan byte menjadi subcarrier pada ESP32-C6 belum tervalidasi. Jika `first_word_invalid=1`, empat byte pertama dikecualikan hanya dari indikator grafik; CSV tetap menyimpan semuanya. Nilai byte nol dipertahankan apa adanya dan artinya belum diketahui, sehingga tidak boleh ditafsirkan sebagai subcarrier tertentu atau CSI yang tidak valid tanpa bukti tambahan. Menutup jendela grafik menghentikan capture dengan rapi dan tetap menulis data yang sudah diterima.

## Referensi Dokumentasi

- [`PRD.md`](PRD.md) — persyaratan produk dan batasan proyek.
- [`roadmap.md`](roadmap.md) — jadwal dan milestone proyek.
- [`AGENTS.md`](AGENTS.md) — aturan permanen dan prinsip kerja agen.
- [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) — arsitektur sistem.
- [`docs/DATA_FORMAT.md`](docs/DATA_FORMAT.md) — spesifikasi format data CSI.
- [`docs/DSP_PIPELINE.md`](docs/DSP_PIPELINE.md) — rencana pipeline pemrosesan sinyal.
- [`docs/AI_MODEL.md`](docs/AI_MODEL.md) — rencana dataset dan model.
- [`docs/TESTING_PLAN.md`](docs/TESTING_PLAN.md) — strategi pengujian.
- [`docs/LIVE_BRIDGE.md`](docs/LIVE_BRIDGE.md) — panduan jembatan replay/serial dan pelatihan lokal.
- [`docs/REPOSITORY_AUDIT.md`](docs/REPOSITORY_AUDIT.md) — audit repository referensi.
- [`docs/WICOUNT_DATASET_AUDIT.md`](docs/WICOUNT_DATASET_AUDIT.md) — fakta, keterbatasan, dan status lisensi dataset WiCount.
- [`references/REPOSITORIES.md`](references/REPOSITORIES.md) — daftar repositori referensi awal.
