# Panduan Berkontribusi (Contributing Guide)

> **English Summary:** WiFiSENSE is an open experimental PBL project from Jaringan Telekomunikasi Digital (Polinema) exploring camera-free Wi-Fi CSI occupancy sensing with ESP32, Python (`scikit-learn`), Supabase, and Android. To contribute, fork the repo, create a `feat/`, `fix/`, or `docs/` branch from `main`, run `python -m pytest` (Android builds/tests run on GitHub Actions), never commit secrets or unapproved raw data, update `changelog.md`, and make no unvalidated accuracy claims. All contributions are licensed under Apache-2.0.

Terima kasih telah tertarik berkontribusi pada **WiFiSENSE**! Proyek ini merupakan proyek PBL Kelompok 1 Kelas 3C&4U Program Studi Jaringan Telekomunikasi Digital, Politeknik Negeri Malang (Polinema), yang terbuka untuk dikembangkan oleh peneliti dan mahasiswa.

---

## a. Cara Memulai

### Lingkungan Python (Analisis, Skrip Jembatan, dan Tes)

```bash
git clone https://github.com/NagataRafi/WiFiSENSE.git
cd WiFiSENSE
python -m venv .venv
```

Aktifkan virtual environment lalu pasang dependensi dari `analysis/requirements.txt`:

```bash
# Windows PowerShell
.\.venv\Scripts\Activate.ps1
pip install -r analysis/requirements.txt

# Linux / macOS
source .venv/bin/activate
pip install -r analysis/requirements.txt
```

Jalankan seluruh unit test Python dengan:

```bash
python -m pytest
```

### Aplikasi Android (`mobile/`)

- Build debug APK dan unit test Android dijalankan otomatis oleh workflow GitHub Actions (`.github/workflows/android-ci.yml`).
- Untuk pengembangan lokal, folder `mobile/` dapat dibuka dan dibangun memakai Android Studio (JDK 17). Panduan konfigurasi tersedia di [`mobile/README.md`](mobile/README.md).

---

## b. Struktur Repositori

| Folder / Berkas | Deskripsi Singkat |
| --- | --- |
| `.devcontainer/` | Konfigurasi devcontainer untuk lingkungan pengembangan terstandar. |
| `.github/` | Workflow CI (`.github/workflows/android-ci.yml`), template issue, dan template pull request. |
| `analysis/` | Notebook eksplorasi, skrip akuisisi/jembatan/pelatihan (`analysis/scripts/`), dan `requirements.txt`. |
| `backend/` | Dokumentasi cadangan desain backend/API (`backend/README.md`). |
| `data/` | Manifest, skema data, data sintetis (`data/synthetic/`), dan catatan akuisisi (`data/README.md`). |
| `docs/` | Dokumentasi arsitektur, format data, audit dataset, dan panduan penggunaan jembatan live. |
| `firmware/` | Kode firmware ESP-IDF untuk ESP32 TX dan ESP32-C6 RX beserta konfigurasi bersama. |
| `mobile/` | Aplikasi Android (Kotlin + Jetpack Compose), skema SQL Supabase, dan tes unit mobile. |
| `models/` | Metadata model pilot (`model_meta.json`), panduan model (`models/README.md`), dan model lokal (diabaikan Git). |
| `processing/` | Dokumentasi modul parsing, preprocessing, dan ekstraksi fitur (`processing/*/README.md`). |
| `references/` | Daftar repositori referensi eksternal yang dicatat untuk audit (`references/REPOSITORIES.md`). |
| `tests/` | Unit test Python untuk parser, generator sintetis, dan jembatan live (`pytest`). |

---

## c. Alur Kontribusi

1. **Fork** repositori ini ke akun GitHub Anda, lalu sinkronkan dengan branch `main`.
2. Buat branch baru dari `main` dengan awalan yang sesuai:
   - `feat/<nama-fitur>` untuk fitur baru
   - `fix/<nama-perbaikan>` untuk perbaikan bug
   - `docs/<topik>` untuk pembaruan dokumentasi
3. Gunakan gaya pesan commit yang sudah dipakai di repositori ini (Conventional Commits), misalnya:
   - `feat(bridge): tambah validasi baris serial`
   - `fix(mobile): tangani nilai confidence null`
   - `docs: perbarui panduan kontribusi`
4. Ajukan **Pull Request** ke branch `main` menggunakan template PR yang tersedia.
5. Pastikan seluruh pemeriksaan CI (termasuk `android-ci.yml` bila menyentuh `mobile/`) berstatus hijau sebelum penggabungan.

---

## d. Aturan Wajib

- **Jangan pernah commit kunci atau rahasia**: `.env`, `local.properties`, kunci secret Supabase (`SUPABASE_SECRET_KEY`), token, atau kredensial pribadi.
- **Jangan commit data mentah baru** tanpa diskusi terlebih dahulu melalui GitHub Issue.
- **Catat perubahan di `changelog.md`** setiap kali ada perubahan struktur, fitur, atau dokumentasi (sesuai [`AGENTS.md`](AGENTS.md)).
- **Kode baru harus disertai tes** (`tests/` untuk Python atau `mobile/app/src/test/` untuk Android).
- **Jangan menyatakan hasil atau klaim akurasi/kinerja tanpa bukti validasi** yang terdokumentasi dan dapat direproduksi.

---

## e. Kebijakan Data & Etika Pengambilan Data

- **Pelabelan**: label kelas (`0 orang`, `1 orang`, `1 orang bergerak`, dst.) diambil langsung dari nama folder sesi, tidak ditimpa dari log atau tebakan.
- **Protokol fisik**: gunakan satu pengaturan fisik tetap (posisi TX–RX, tinggi perangkat, kanal Wi-Fi) per rangkaian sesi pengambilan data.
- **Pengacakan urutan**: urutan kelas antar-sesi wajib diacak (*interleaved*) agar waktu pengambilan data tidak menjadi fitur pembeda semu.
- **Batas klaim dataset eksternal**: jangan mengklaim hasil dari dataset eksternal (seperti WiCount) sebagai hasil perangkat WiFiSENSE sendiri.
- **Persetujuan partisipan**: setiap perekaman CSI yang melibatkan manusia wajib memperoleh persetujuan sadar dari partisipan dan **tidak boleh** menyimpan identitas pribadi apa pun.

---

## f. Area yang Membutuhkan Bantuan

Kontribusi sangat diharapkan pada area berikut:

1. Validasi model lintas hari dan lintas ruangan pada perangkat keras nyata.
2. Pengembangan model estimasi jumlah orang (`0, 1, 2, 3`) dengan jumlah data yang memadai.
3. Metode denoising, kalibrasi fase/amplitudo, dan pemilihan fitur CSI yang teruji.
4. Dukungan chip ESP32 lain selain pasangan `ESP32-D0WD-V3` (TX) dan `ESP32-C6` (RX).
5. Pengumpulan data CSI dari ruangan dan kondisi lingkungan yang beragam.
6. Pengujian tambahan pada aplikasi Android (UI test dan unit test).
7. Terjemahan dokumentasi proyek ke Bahasa Inggris.

---

## g. Lisensi Kontribusi

Dengan mengirimkan kontribusi ke repositori ini, Anda menyetujui bahwa kontribusi Anda dilisensikan di bawah **Apache License, Version 2.0** sesuai Bagian 5 (*Submission of Contributions*) pada berkas [`LICENSE`](LICENSE).
