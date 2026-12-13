# Roadmap WiFiSENSE

Dokumen ini merangkum roadmap tiga minggu yang sesuai dengan PRD. Status menggunakan kategori: `Not Started`, `In Progress`, dan `Completed`.

## Minggu 1: Hardware dan CSI Proof of Concept

| Item kerja | Status | Milestone | Acceptance criteria |
|---|---|---|---|
| Identifikasi tipe/varian ESP32 TX dan RX | In Progress | Verifikasi hardware dasar | Model board dan kapasitas komunikasi tercatat |
| Pemilihan toolchain dan konfigurasi firmware | In Progress | Toolchain yang akan dipakai disetujui tim | Toolchain ditulis di dokumentasi dan status siap diuji |
| Implementasi baseline firmware TX/RX dan script capture | Completed | Firmware terbangun dan CSI berhasil dicapture | Build kedua target berhasil; capture serial hardware 60 detik menghasilkan 3.000 baris CSI (~50 Hz), dropped=0 |
| Menjalankan TX dan RX | Completed | TX frame dapat disniff dan CSI diterima RX | Log TX 501 frame/10 detik; RX melaporkan 50 data frame/detik dan serial CSI dari MAC TX |
| Proof of concept CSI | Completed | Satu capture CSI tersedia untuk pemeriksaan | File capture yang diberikan berisi 5.030 sampel dan dapat diparse; pengulangan capture dan konfigurasi firmware belum diverifikasi |
| Audit repository referensi | In Progress | Repository yang relevan dicatat | Daftar repository, modul, lisensi, dan catatan ketersediaan terdokumentasi |
| Simpan contoh data mentah dan format awal | In Progress | Sampel mentah dipisah dari metadata dan nilai CSI | Sampel dan tabel terstruktur tersedia; semantik payload, timestamp, dan pemetaan CSI masih perlu validasi firmware |

### Milestone Minggu 1

- Verifikasi dua ESP32 sebagai komponen inti sistem.
- Dokumen toolchain awal dan konfigurasi komunikasi jenis `TBD` bila belum tersedia.
- Satu capture CSI tersedia dan berhasil diparse; reproduksibilitas capture dan format firmware masih perlu diuji.

### Acceptance Criteria Minggu 1

- Receiver mampu menghasilkan log atau file CSI yang dapat dibaca.
- Struktur data mentah tercatat dan dipisahkan dari hasil preprocessing.
- Status hardware dan keterbatasan terdokumentasi secara jujur.

Catatan progres: audit satu file capture ESP32 menemukan 5.030 baris berurutan dan 128 integer CSI per baris. Bukti satu capture ini tidak membuktikan stabilitas lintas sesi, pemetaan subcarrier, ataupun format kompleks CSI.

## Minggu 2: DSP, Dataset, dan AI Model

| Item kerja | Status | Milestone | Acceptance criteria |
|---|---|---|---|
| Parser CSI | Completed | Parser untuk WiCount dapat membaca format data valid | File parsing dapat diproses dengan validasi sederhana dan metadata rekaman tercatat |
| Validasi data | Completed | Data tidak valid teridentifikasi | Pencatatan error dan anomaly tersedia untuk seluruh 15 rekaman |
| Preprocessing dan filtering | Completed | Data bersih siap diproses | Parameter preprocessing dan filter terdokumentasi; filter raw, moving average, EMA, median, Savitzky-Golay dibandingkan |
| Ekstraksi fitur | Completed | Fitur CSI berhasil dibuat | Fitur statistik dan temporal disimpan untuk berbagai ukuran window dan disertai validasi jumlah fitur |
| Pengumpulan dataset berlabel | In Progress | Sesi capture ESP32 tersedia dan sedang divalidasi | 15 CSV terinventarisasi; metadata okupansi masih mismatch pada 11 sesi berlabel dan butuh konfirmasi operator |
| Integrasi dan audit dataset referensi WiCount | Completed | Dataset publik tersedia untuk eksplorasi awal | Arsip LFS terverifikasi, schema/label/keterbatasan dicatat; bukan pengganti dataset ESP32 WiFiSENSE |
| Visualisasi CSI awal dari WiCount | Completed | Notebook eksplorasi dapat dijalankan | Notebook menggunakan CSV asli untuk 2D dan 3D; gambar output tersimpan |
| Analisis mendalam seluruh rekaman WiCount | Completed | Statistik sesi/kelas dan kualitas CSI terdokumentasi | Seluruh 15 CSV dianalisis, visualisasi lintas sesi dibuat, risiko leakage dicatat; tanpa training model |
| Evaluasi DSP dan feature engineering pada WiCount | Completed | Preprocessing dan fitur dianalisis pada seluruh rekaman | Filter, normalisasi, windowing, dan matriks fitur disimpan sebagai artifacts analisis |
| Quality assurance pada fitur CSI, timestamp, redundansi, dan PCA | Completed | Audit kualitas preprocessing selesai | Notebook QA, plot, dan dokumen audit kualitas selesai; tidak ada training model |
| Validasi akhir dataset dan kesiapan ML | Completed | Kelayakan timestamp, fitur, dan group validation diperiksa | Timestamp/sequence diaudit dalam urutan asli, baseline fitur tidak diubah, rekomendasi reduksi dan keterbatasan evaluasi didokumentasikan; tidak ada training model |
| Eksperimen baseline ML WiCount terbatas | Completed | Perbandingan baseline awal tersedia | Tiga model dan dua skenario fitur dievaluasi pada 13 recording-level holdout untuk kelas 1 dan 2; kelas 0 dan 3 tetap training-only, bukan evaluasi empat kelas |
| Evaluasi independen empat kelas pada data WiFiSENSE | Not Started | Generalisasi semua kelas dapat diuji | Kumpulkan recording independen per kelas dari sesi/hardware WiFiSENSE, lalu evaluasi dengan split berbasis recording |

### Milestone Minggu 2

- Pipeline dari data CSI menuju fitur dan prediksi baseline berfungsi secara berulang.
- Dataset mencakup label jumlah manusia yang terdokumentasi.
- Pembagian train/validation/test dibangun dengan kehati-hatian agar tidak terjadinya leakage.

### Acceptance Criteria Minggu 2

- Parser dan preprocessing dapat dijalankan ulang dengan output yang terdokumentasi.
- Dataset berlabel mengandung metadata session, waktu, dan konfigurasi.
- Model baseline menghasilkan prediksi dan metrik evaluasi awal.

## Minggu 3: Integrasi, Testing, dan Pelaporan

| Item kerja | Status | Milestone | Acceptance criteria |
|---|---|---|---|
| Integrasi inference dengan backend | Not Started | Hasil prediksi dapat diterima backend | Endpoint atau alur kerja dasar tersedia |
| Aplikasi mobile/dashboard dasar | In Progress | Hasil estimasi ditampilkan | Aplikasi Android di `mobile/` tersedia (Beranda, Riwayat Deteksi, Pengaturan) dan rilis APK debug v1.0.0 dibuat; masih Mode Demo dengan data acak, belum menampilkan hasil inference CSI dari backend |
| Pengujian end-to-end | Not Started | Proses dari CSI ke hasil ditest | Hasil test terdokumentasi |
| Evaluasi error dan latency | Not Started | Keterbatasan sistem dipantau | Grafik/log latency dan error tersedia |
| Dokumentasi akhir dan laporan | Not Started | Laporan proyek dibuat | Keterbatasan dan bukti dokumentasi jelas |

### Milestone Minggu 3

- Hasil estimasi dapat ditampilkan dalam alur end-to-end sederhana.
- Pengujian dilakukan dan keterbatasan disampaikan jujur.
- Dokumentasi akhir sudah siap untuk dipresentasikan.

### Acceptance Criteria Minggu 3

- End-to-end sistem dijalankan atau status kegagalan terdokumentasi dengan bukti.
- Hasil evaluasi, error, dan keterbatasan ditulis dengan transparan.
- Struktur repository, dokumentasi, dan laporan selesai dengan konsisten.

## Ringkasan Status Proyek

- Minggu 1: `In Progress`
- Minggu 2: `In Progress`
- Minggu 3: `In Progress`

Dataset WiCount adalah data referensi eksternal. Pengumpulan dataset khusus dari perangkat ESP32 TX/RX WiFiSENSE dan pengembangan model belum selesai. Semua status dapat berubah sesuai keputusan teknis, eksperimen, dan validasi nyata.
