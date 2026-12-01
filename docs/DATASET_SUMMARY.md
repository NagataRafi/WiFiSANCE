# Ringkasan Dataset Capture ESP32

**Tanggal audit:** 2 Desember 2026
**Sumber:** seluruh `csi_data.csv` di `data/dataset/`; metrik dihitung ulang dengan Pandas. Label hanya diambil dari folder kelas, bukan metadata atau log.
**Jumlah sesi:** 15; **sesi eligible:** 12; **label_status unknown:** 0.

## Ringkasan per kelas

Hanya sesi dengan folder kelas yang jelas dan label statis dihitung sebagai eligible. Jumlah baris dan rate efektif berikut mencakup sesi eligible saja. Rate dihitung sebagai `(rows - 1) / durasi_s`.

| Kelas | Sesi train_eligible | Baris eligible | Rate efektif per sesi |
|---|---:|---:|---|
| 0 | 3 | 2733 | capture_20261201_125406=9.175 Hz; capture_20261201_125627=7.219 Hz; capture_20261201_123909=17.014 Hz |
| 1 | 7 | 4389 | capture_20261201_125939=3.320 Hz; capture_20261201_130243=10.874 Hz; capture_20261201_123344=24.943 Hz; capture_20261201_123428=22.143 Hz; capture_20261201_123518=20.413 Hz; capture_20261201_123548=16.674 Hz; capture_20261201_123620=9.914 Hz |
| 2 | 1 | 1340 | capture_20261201_130658=8.127 Hz |
| 3 | 1 | 407 | capture_20261201_131418=12.335 Hz |
| 4 | 0 | 0 | - |

Kelas tanpa sesi eligible: **4**. Status `unknown` sekarang **0**. Sesi uji awal dicatat terpisah sebagai `test_excluded`, bukan sebagai unknown; nilai `label_folder=unknown` pada baris tersebut menandai tidak adanya folder kelas, bukan label okupansi.

## Sesi yang dikeluarkan dari training

| Sesi | exclude_reason | Catatan |
|---|---|---|
| data/dataset/capture_20261201_130955 | test_session | Uji awal sebelum capture data, tidak dipakai untuk pelatihan. |
| data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633 | dynamic_label | Label bersifat dinamis; tidak ada segmentasi waktu. |
| data/dataset/Skenario D- 1 Orang Keluar | dynamic_label | Label bersifat dinamis; tidak ada segmentasi waktu. |

## Tabel seluruh sesi

Durasi menggunakan rentang `timestamp_ms` (maksimum dikurangi minimum). Interval median, p95, dan maksimum dihitung dari delta timestamp berurutan; gap memakai batas ketat `>200 ms` dan `>500 ms`.

| Sesi | Label folder | Status | Eligible | Alasan eksklusi | Mismatch | Baris | Durasi (s) | Hz | Interval median / p95 / max (ms) | Gap >200 / >500 | RSSI min / max | Nol CSI (%) |
|---|---|---|---|---|---|---:|---:|---:|---:|---:|---:|---:|
| data/dataset/1 orang/capture_20261201_125939 | 1 orang | ok | yes | - | yes | 585 | 175.930 | 3.320 | 71.493 / 497.270 / 44526.760 | 101 / 29 | -79.000 / -64.000 | 13.945 |
| data/dataset/1 orang/capture_20261201_130243 | 1 orang | ok | yes | - | yes | 1515 | 139.227 | 10.874 | 28.052 / 190.782 / 35896.375 | 60 / 10 | -82.000 / -63.000 | 13.864 |
| data/dataset/2 orang/capture_20261201_130658 | 2 orang | ok | yes | - | yes | 1340 | 164.768 | 8.127 | 45.456 / 225.919 / 34876.165 | 82 / 17 | -84.000 / -58.000 | 13.811 |
| data/dataset/3 orang/capture_20261201_131418 | 3 orang | ok | yes | - | yes | 407 | 32.916 | 12.335 | 59.428 / 301.743 / 805.472 | 43 / 5 | -74.000 / -56.000 | 13.579 |
| data/dataset/capture_20261201_130955 | unknown | test_excluded | no | test_session | unknown | 666 | 171.611 | 3.875 | 93.823 / 650.535 / 31384.723 | 133 / 47 | -85.000 / -58.000 | 13.998 |
| data/dataset/Kosong/capture_20261201_125406 | Kosong | ok | yes | - | no | 1109 | 120.759 | 9.175 | 16.006 / 291.685 / 35591.850 | 98 / 28 | -81.000 / -58.000 | 13.911 |
| data/dataset/Kosong/capture_20261201_125627 | Kosong | ok | yes | - | no | 1029 | 142.407 | 7.219 | 35.876 / 299.537 / 19687.170 | 88 / 26 | -88.000 / -59.000 | 13.807 |
| data/dataset/Skenario A - Kosong/capture_20261201_123909 | Skenario A - Kosong | ok | yes | - | no | 595 | 34.912 | 17.014 | 34.462 / 193.720 / 694.701 | 29 / 6 | -66.000 / -59.000 | 13.871 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123344 | Skenario B -1 Orang | ok | yes | - | yes | 522 | 20.888 | 24.943 | 24.154 / 109.278 / 413.381 | 6 / 0 | -67.000 / -60.000 | 13.693 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123428 | Skenario B -1 Orang | ok | yes | - | yes | 722 | 32.561 | 22.143 | 24.591 / 122.638 / 492.707 | 15 / 0 | -71.000 / -57.000 | 13.778 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123518 | Skenario B -1 Orang | ok | yes | - | yes | 449 | 21.946 | 20.413 | 29.309 / 132.402 / 748.133 | 13 / 1 | -68.000 / -60.000 | 13.833 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123548 | Skenario B -1 Orang | ok | yes | - | yes | 399 | 23.870 | 16.674 | 31.882 / 198.758 / 717.207 | 20 / 1 | -75.000 / -59.000 | 13.886 |
| data/dataset/Skenario B -1 Orang/capture_20261201_123620 | Skenario B -1 Orang | ok | yes | - | yes | 197 | 19.770 | 9.914 | 53.703 / 372.022 / 921.619 | 27 / 5 | -69.000 / -60.000 | 13.940 |
| data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633 | Skenario C -1 Orang Masuk | ok | no | dynamic_label | yes | 595 | 56.157 | 10.578 | 53.109 / 266.627 / 5422.713 | 64 / 7 | -86.000 / -53.000 | 13.776 |
| data/dataset/Skenario D- 1 Orang Keluar | Skenario D- 1 Orang Keluar | ok | no | dynamic_label | yes | 530 | 125.957 | 4.200 | 101.079 / 610.648 / 20068.337 | 159 / 38 | -88.000 / -51.000 | 13.741 |

## Validasi kualitas dan anomali

- CSV tervalidasi: **15**; total **10660 baris**; setiap sesi memiliki **136 kolom**, **128 kolom nilai CSI**, dan `csi_len=128` konstan.
- Sel kosong pada CSV: **0**; CSI tidak numerik/tidak dapat diparse: **0**.
- Timestamp duplikat: **0**; interval timestamp nol/negatif: **0**.
- Transisi `fw_seq` yang tidak bertambah tepat 1, dihitung per sesi: **0**. Ini bukan bukti bahwa tidak ada packet loss Wi-Fi.
- Rentang CSI: **-64 sampai 83**; nilai nol **188,771 dari 1,364,480 (13.835%)**.
- Rentang RSSI pada `rssi_dbm`: **-88 sampai -51**; satuan belum diverifikasi dari firmware.
- Kolom yang seluruh nilainya nol di semua sesi: `csi_0, csi_1, csi_2, csi_3, csi_4, csi_5, csi_6, csi_7, csi_64, csi_65, csi_122, csi_123, csi_124, csi_125, csi_126, csi_127`. Tidak diberi interpretasi subcarrier.
- Interval >200 ms: **938**; interval >500 ms: **220**; maksimum: **44526.760 ms**.
- `motion_state` tidak tersedia pada metadata sesi sebelumnya; nilai manifest tetap `unknown`.

## Mismatch label dan label dinamis

Label kelas berasal dari nama folder saja. Catatan mismatch dipertahankan dari manifest sebelumnya; metadata dan log tidak dibaca untuk menentukan label pada audit ini.

Terdapat **11 mismatch**:
- `data/dataset/1 orang/capture_20261201_125939`: label folder `1 orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/1 orang/capture_20261201_130243`: label folder `1 orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/2 orang/capture_20261201_130658`: label folder `2 orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/3 orang/capture_20261201_131418`: label folder `3 orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario B -1 Orang/capture_20261201_123344`: label folder `Skenario B -1 Orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario B -1 Orang/capture_20261201_123428`: label folder `Skenario B -1 Orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario B -1 Orang/capture_20261201_123518`: label folder `Skenario B -1 Orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario B -1 Orang/capture_20261201_123548`: label folder `Skenario B -1 Orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario B -1 Orang/capture_20261201_123620`: label folder `Skenario B -1 Orang`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario C -1 Orang Masuk/capture_20261201_132633`: label folder `Skenario C -1 Orang Masuk`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).
- `data/dataset/Skenario D- 1 Orang Keluar`: label folder `Skenario D- 1 Orang Keluar`, nilai metadata terdahulu `0` (mismatch dipertahankan dari manifest sebelumnya).

Skenario C dan D tetap dikecualikan karena labelnya dinamis dan tidak ada segmentasi waktu. Keduanya tidak boleh digunakan sebagai label statis untuk training window-level tanpa segmentasi operator.

## Karakteristik perangkat dan keterbatasan

Nilai receiver ESP32-C6, ESP-IDF v6.1.1, dan channel 6 dipertahankan dari manifest sebelumnya; klaim itu tidak diverifikasi ulang dari firmware. Data ini tidak setara dengan dataset WiCount berbasis ESP32-S3. Laporan ini tidak mengartikan 128 nilai sebagai pasangan I/Q atau jumlah subcarrier tertentu, dan nilai nol tidak dihapus.

Rate efektif bervariasi dan banyak interval panjang; ringkasan ini tidak menyatakan data memenuhi target sampling 50 Hz. Ketidaksesuaian label folder dan metadata terdahulu tetap memerlukan konfirmasi operator sebelum evaluasi model.

## Pengelolaan file

CSV mentah, metadata, log, dan XLSX tidak diubah atau dimasukkan ke commit. Hanya manifest dan dokumentasi ringkasan yang diperbarui bersama changelog.
