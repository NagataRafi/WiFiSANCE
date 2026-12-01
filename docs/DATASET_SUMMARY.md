# Ringkasan Dataset Capture ESP32

**Tanggal audit:** 2 Desember 2026
**Sumber:** seluruh `csi_data.csv` yang ditemukan di `data/dataset/`; statistik dihitung dengan Pandas.
**Jumlah sesi:** 15.

## Ringkasan per kelas

Label sesi diambil hanya dari nama folder kelas. Metadata okupansi dan log tidak digunakan untuk mengisi atau memperbaiki label. Kelas 0-3 mengikuti kelas proyek; kelas 4 tercantum sebagai contoh kelas pada PRD dan belum memiliki sesi.

| Label folder | Sesi | Baris CSI | Rentang rate efektif per sesi (Hz) |
|---|---:|---:|---:|
| 0 | 3 | 2733 | 7.219-17.014 |
| 1 | 9 | 5514 | 3.320-24.943 |
| 2 | 1 | 1340 | 8.127-8.127 |
| 3 | 1 | 407 | 12.335-12.335 |
| 4 | 0 | 0 | - |
| unknown | 1 | 666 | tidak dipakai untuk kelas |

Kelas tanpa sesi: **4** (hanya contoh rentang kelas dalam PRD; kelas ini bukan klaim sebagai target wajib). Kelas 2 dan 3 masing-masing baru memiliki satu sesi. Sesi `unknown` harus dikecualikan dari pelatihan sampai operator melabelinya.

## Tabel sesi

Durasi dihitung dari rentang `timestamp_ms` (maksimum dikurangi minimum). Rate efektif = `(rows - 1) / durasi`. Interval dihitung dari delta timestamp positif dalam urutan file; p95 menggunakan kuantil Pandas default (linear). Gap menggunakan batas ketat `>200 ms` dan `>500 ms`.

| Sesi | Label folder | Status | Meta okupansi | Mismatch | Baris | Durasi (s) | Hz | Interval median / p95 / max (ms) | Gap >200 / >500 | RSSI min / max | Nol CSI (%) |
|---|---|---|---:|---|---:|---:|---:|---:|---:|---:|---:|
| data/dataset/1 orang/capture_20261201_125939 | 1 orang | ok | 0 | yes | 585 | 175.930 | 3.320 | 71.493 / 497.270 / 44526.760 | 101 / 29 | -79.0 / -64.0 | 13.945 |
| data/dataset/1 orang/capture_20261201_130243 | 1 orang | ok | 0 | yes | 1515 | 139.227 | 10.874 | 28.052 / 190.782 / 35896.375 | 60 / 10 | -82.0 / -63.0 | 13.864 |
| data/dataset/2 orang/capture_20261201_130658 | 2 orang | ok | 0 | yes | 1340 | 164.768 | 8.127 | 45.456 / 225.919 / 34876.165 | 82 / 17 | -84.0 / -58.0 | 13.811 |
| data/dataset/3 orang/capture_20261201_131418 | 3 orang | ok | 0 | yes | 407 | 32.916 | 12.335 | 59.428 / 301.743 / 805.472 | 43 / 5 | -74.0 / -56.0 | 13.579 |
| data/dataset/capture_20261201_130955 | unknown | unknown | 0 | unknown | 666 | 171.611 | 3.875 | 93.823 / 650.535 / 31384.723 | 133 / 47 | -85.0 / -58.0 | 13.998 |
| data/dataset/Kosong/capture_20261201_125406 | Kosong | ok | 0 | no | 1109 | 120.759 | 9.175 | 16.006 / 291.685 / 35591.850 | 98 / 28 | -81.0 / -58.0 | 13.911 |
| data/dataset/Kosong/capture_20261201_125627 | Kosong | ok | 0 | no | 1029 | 142.407 | 7.219 | 35.876 / 299.537 / 19687.170 | 88 / 26 | -88.0 / -59.0 | 13.807 |
| data/dataset/Skenario A - Kosong/capture_20261201_123909 | Skenario A - Kosong | ok | 0 | no | 595 | 34.912 | 17.014 | 34.462 / 193.720 / 694.701 | 29 / 6 | -66.0 / -59.0 | 13.871 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123344 | Skenario B -1 Orang | ok | 0 | yes | 522 | 20.888 | 24.943 | 24.154 / 109.278 / 413.381 | 6 / 0 | -67.0 / -60.0 | 13.693 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123428 | Skenario B -1 Orang | ok | 0 | yes | 722 | 32.561 | 22.143 | 24.591 / 122.638 / 492.707 | 15 / 0 | -71.0 / -57.0 | 13.778 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123518 | Skenario B -1 Orang | ok | 0 | yes | 449 | 21.946 | 20.413 | 29.309 / 132.402 / 748.133 | 13 / 1 | -68.0 / -60.0 | 13.833 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123548 | Skenario B -1 Orang | ok | 0 | yes | 399 | 23.870 | 16.674 | 31.883 / 198.758 / 717.207 | 20 / 1 | -75.0 / -59.0 | 13.886 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123620 | Skenario B -1 Orang | ok | 0 | yes | 197 | 19.770 | 9.914 | 53.703 / 372.022 / 921.619 | 27 / 5 | -69.0 / -60.0 | 13.940 |
| data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633 | Skenario C -1 Orang Masuk | ok | 0 | yes | 595 | 56.157 | 10.578 | 53.109 / 266.627 / 5422.713 | 64 / 7 | -86.0 / -53.0 | 13.776 |
| data/dataset/Skenario D- 1 Orang Keluar | Skenario D- 1 Orang Keluar | ok | 0 | yes | 530 | 125.957 | 4.200 | 101.079 / 610.648 / 20068.337 | 159 / 38 | -88.0 / -51.0 | 13.741 |

## Validasi kualitas dan anomali

- CSV tervalidasi: **15**; total **10660 baris**.
- Lebar setiap sesi: **136 kolom**; semua baris terbaca konsisten oleh Pandas. Jumlah kolom CSI: **128** per sesi; `csi_len` tercatat konstan **128** pada setiap sesi.
- Sel kosong: **0**; nilai CSI non-numerik/tidak dapat diparse: **0**.
- Timestamp duplikat (baris duplikat setelah kemunculan pertama): **0**; interval timestamp nol/negatif: **0**.
- Transisi `fw_seq` yang tidak bertambah tepat 1: **0**. Kontinuitas ini hanya menjelaskan kolom yang terekam dan bukan bukti bahwa tidak ada packet loss Wi-Fi.
- Rentang nilai CSI integer yang diparse: **-64.0 sampai 83.0**; nilai nol: **188,771 dari 1,364,480 (13.835%)**.
- Rentang RSSI pada kolom `rssi_dbm`: **-88.0 sampai -51.0** (nama kolom menyebut dBm; audit ini tidak memverifikasi satuan dari firmware).
- Kolom yang seluruh nilainya nol pada **semua 15 sesi**: `csi_0, csi_1, csi_2, csi_3, csi_4, csi_5, csi_6, csi_7, csi_64, csi_65, csi_122, csi_123, csi_124, csi_125, csi_126, csi_127`. Ini hanya hasil nilai kolom; tidak digunakan untuk menyimpulkan subcarrier null/guard/pilot.
- Interval >200 ms: **938**; interval >500 ms: **220**. Maksimum lintas sesi: **44526.760 ms**.
- `motion_state` tidak tersedia pada metadata semua sesi; nilai manifest adalah `unknown`.

### Mismatch label

Terdapat **11 sesi mismatch**: label folder menunjukkan okupansi 1, 2, atau 3, sedangkan `occupancy_count` pada metadata bernilai 0. Tiga sesi berlabel 0 cocok dengan metadata. Sesi unknown tidak dibandingkan dan tidak ditafsirkan dari metadata.

- `data/dataset/1 orang/capture_20261201_125939`: label folder `1 orang`, metadata `0`.
- `data/dataset/1 orang/capture_20261201_130243`: label folder `1 orang`, metadata `0`.
- `data/dataset/2 orang/capture_20261201_130658`: label folder `2 orang`, metadata `0`.
- `data/dataset/3 orang/capture_20261201_131418`: label folder `3 orang`, metadata `0`.
- `data/dataset/Skenario B -1 Orang/capture_20261201_123344`: label folder `Skenario B -1 Orang`, metadata `0`.
- `data/dataset/Skenario B -1 Orang/capture_20261201_123428`: label folder `Skenario B -1 Orang`, metadata `0`.
- `data/dataset/Skenario B -1 Orang/capture_20261201_123518`: label folder `Skenario B -1 Orang`, metadata `0`.
- `data/dataset/Skenario B -1 Orang/capture_20261201_123548`: label folder `Skenario B -1 Orang`, metadata `0`.
- `data/dataset/Skenario B -1 Orang/capture_20261201_123620`: label folder `Skenario B -1 Orang`, metadata `0`.
- `data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633`: label folder `Skenario C -1 Orang Masuk`, metadata `0`.
- `data/dataset/Skenario D- 1 Orang Keluar`: label folder `Skenario D- 1 Orang Keluar`, metadata `0`.

Sesi `data/dataset/capture_20261201_130955` memiliki `label_folder=unknown`, `label_status=unknown`, dan tidak boleh digunakan untuk pelatihan sampai operator mengisi label. Nilai metadata 0 tidak dipakai untuk menetapkan label.

### Label dinamis

- `data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633`: nama skenario menunjukkan orang masuk; label bersifat dinamis dan tidak ada segmentasi waktu.
- `data/dataset/Skenario D- 1 Orang Keluar`: nama skenario menunjukkan orang keluar; label bersifat dinamis dan tidak ada segmentasi waktu.
- Keduanya memiliki label folder yang dapat dibaca sebagai 1, tetapi tidak memiliki label per waktu. Jangan menganggap seluruh window sesi memiliki okupansi statis yang sama tanpa konfirmasi/segmentasi operator.

## Karakteristik perangkat dan keterbatasan

Metadata seluruh sesi mencatat receiver **ESP32-C6**, ESP-IDF **v6.1.1**, dan Wi-Fi channel **6**. Ini adalah nilai dari metadata capture, bukan verifikasi independen terhadap binary firmware. Data ini berasal dari ESP32-C6 dan **tidak setara dengan dataset WiCount berbasis ESP32-S3**; format/performa tidak boleh disamakan.

Panjang `csi_len=128` adalah nilai byte yang tercatat dan 128 kolom `csi_0`-`csi_127` tersedia pada CSV. Laporan ini tidak mengartikan 128 nilai sebagai pasangan I/Q atau jumlah subcarrier tertentu. Nilai nol dipertahankan dan tidak diberi makna fisik.

## Pengelolaan file dan Git

Aturan `.gitignore` global mengabaikan `*.csv`; hanya `data/dataset_manifest.csv` diberi pengecualian eksplisit agar manifest dapat dilacak. CSV capture mentah tetap diabaikan. Ditemukan 15 file XLSX pendamping; tidak dimasukkan ke commit sesuai instruksi. Tidak ada file di `data/dataset/` yang melebihi 50 MiB, sehingga Git LFS tidak diperlukan untuk file yang diaudit. Isi XLSX tidak dibandingkan byte-per-byte dengan CSV.

Jangan gunakan sesi unknown untuk training sebelum dilabeli. Konfirmasi 11 mismatch okupansi, tambahkan `motion_state` yang hilang, dan segmentasikan atau keluarkan sesi dinamis sebelum membangun dataset window-level.
