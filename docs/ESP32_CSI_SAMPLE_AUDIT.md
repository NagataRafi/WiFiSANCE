# ESP32 CSI Sample Audit

**Tanggal:** 2026-11-19
**Cakupan:** audit struktural dan kualitas satu file capture ESP32 yang diberikan. Tidak ada perubahan pada file sumber, dataset WiCount, notebook baseline ML, atau firmware. Tidak ada training ML.

## Ringkasan

File `dataset_csi_20261118_220819.csv` berisi **5.030 baris data**. Header memiliki lima kolom (`timestamp,sample,rssi,length,csi_data`), tetapi setiap baris data memiliki **132 field**: empat field metadata diikuti 128 integer CSI tanpa quoting. Dengan demikian, field kelima CSV pada baris data adalah nilai CSI pertama; nilai berikutnya menjadi field tambahan. Seluruh baris memiliki `length=128` dan tepat 128 integer CSI.

Parser menghasilkan 5.030 baris metadata dan 5.030 baris nilai CSI tanpa menghapus nilai. Hash SHA-256 file sumber sebelum dan sesudah audit sama:

`5a00e578761cff6f9ca0616bc1e5d5614aa524417832d612a256ddafa5198149`

Parsing struktur berhasil, tetapi semantik `length`, `sample`, timestamp, encoding CSI, dan pemetaan integer ke subcarrier belum divalidasi terhadap firmware/format ESP-IDF yang menghasilkan capture. Tidak ada label okupansi.

## Metode dan parser

Notebook [esp32_csi_sample_audit.ipynb](../analysis/notebooks/esp32_csi_sample_audit.ipynb) menggunakan parser reusable [parse_esp32_csi_sample.py](../analysis/scripts/parse_esp32_csi_sample.py). Parser membaca CSV dengan `csv.reader`, mempertahankan urutan baris asli, memisahkan empat kolom metadata dari sisa nilai, dan memeriksa:

- jumlah field tiap record terhadap `4 + length`;
- jumlah CSI aktual terhadap `length` dan jumlah dominan yang konsisten;
- integer metadata/CSI dan timestamp ISO-8601;
- timestamp duplicate serta selisih timestamp antarbaris;
- duplicate dan selisih `sample` antarbaris;
- RSSI, jumlah nol, nilai hilang, serta statistik per posisi CSI.

Pemeriksaan interval dilakukan menggunakan `timestamp.diff()` pada urutan CSV asli; timestamp tidak diurutkan sebelum audit. Setiap record tetap dipertahankan pada file metadata, CSI, dan quality. Record yang gagal parse tidak dibuang; anomali kualitas dibedakan dari error parsing.

Notebook dijalankan end-to-end dengan Python 3.14.7 pada `.venv` proyek, menggunakan pandas 3.0.5, NumPy 2.5.2, dan Matplotlib 3.11.1 yang tersedia. Tidak ada dependency yang ditambahkan.

## Struktur data aktual

| Pemeriksaan | Hasil |
|---|---:|
| Field header | 5 |
| Field pada setiap baris data | 132 (seluruh 5.030 baris) |
| Kolom metadata aktual | 4: `timestamp`, `sample`, `rssi`, `length` |
| Nilai CSI per baris | 128 |
| Distribusi nilai `length` yang tercatat | 128: 5.030 baris |
| Jumlah integer CSI | 643.840 |
| Parse-invalid rows | 0 |
| Nilai CSI hilang/nonfinite pada hasil terstruktur | 0 |
| Label okupansi | Tidak tersedia |

`length=128` konsisten dengan jumlah nilai CSI yang terlihat di setiap baris. Audit hanya menyatakan kesesuaian struktur ini; angka 128 **bukan** jumlah subcarrier yang tervalidasi. Hasil verifikasi round-trip menunjukkan setiap nilai metadata dan seluruh 128 integer CSI pada semua baris sama dengan sumbernya.

## Timestamp dan urutan sampel

Seluruh timestamp berhasil diparse dan dianalisis dalam urutan baris asli. Nilai timestamp tidak memiliki penanda zona waktu, sehingga timezone tidak disimpulkan.

| Metrik interval `timestamp.diff()` | Hasil |
|---|---:|
| Timestamp valid | 5.030 |
| Timestamp duplicate | 0 |
| Interval nol | 0 |
| Interval negatif | 0 |
| Interval positif | 5.029 |
| Minimum | 0,002 s |
| Q1 | 0,033365 s |
| Median | 0,038478 s |
| Q3 | 0,086337 s |
| Rata-rata | 0,063062 s |
| Persentil 95 | 0,136340 s |
| Maksimum | 3,421802 s |

Rentang waktu adalah `2026-11-18T22:08:19.978286` sampai `2026-11-18T22:13:37.114868`, atau **317,136582 detik**. Interval positif tidak seragam; median dan rata-rata berbeda, dengan ekor panjang dari beberapa jeda.

Untuk membuat daftar pemeriksaan gap secara reproducible, audit menggunakan ambang heuristik `max(Q3 + 1,5 × IQR, 3 × median)`, yaitu **0,165795 detik**. Sebanyak **164 interval** melebihi ambang. Interval terpanjang adalah **3,421802 detik** sebelum `sample=6795`; berikutnya 3,353413 detik sebelum `sample=6802` dan 2,316241 detik sebelum `sample=6803`. Semua baris tersebut tetap parse-valid. Ambang ini adalah penanda investigasi statistik, bukan spesifikasi sampling hardware atau bukti data rusak.

Kolom `sample` memiliki nilai unik 2504–7533, tanpa duplikat. Seluruh **5.029 selisih antarbaris tepat +1**; tidak ditemukan selisih nol, negatif, atau positif non-unit. Kontinuitas field ini tidak membuktikan bahwa setiap paket radio/CSI yang dikirim telah tercatat: makna dan titik kenaikan counter `sample` perlu diverifikasi pada firmware.

## RSSI

5.030 nilai RSSI berhasil dibaca, tanpa nilai hilang. Statistik nilai yang tercatat:

- minimum `-81`, maksimum `-60`;
- median `-62`, rata-rata `-62,081`, simpangan baku `1,778`;
- nilai `-62` muncul 3.033 kali, dan `-61` muncul 1.611 kali.

Grafik dan tabel frekuensi menunjukkan distribusi tersebut. Satuan RSSI tidak tercatat dalam header; label sebagai dBm belum dikonfirmasi melalui kode firmware atau dokumentasi capture, sehingga file ini mempertahankan angka mentah.

## Nilai CSI, nol, dan pasangan kandidat

Di antara 643.840 integer CSI, nilai teramati berkisar **-128 sampai 127**, dengan Q1 `-15`, median `0`, Q3 `15`, rata-rata `0,269`, dan simpangan baku `21,487`. Ada **110.039 nilai nol (17,091%)** dan tidak ada sampel yang seluruh 128 nilainya nol. Sepuluh posisi selalu nol pada seluruh capture: `csi_0`–`csi_7`, `csi_64`, dan `csi_65`.

Nilai nol dipertahankan. Posisi konstan dapat mencerminkan struktur/padding atau perilaku capture, tetapi penyebabnya tidak dapat dipastikan dari file ini. Jangan menghapus posisi tersebut atau menganggapnya sebagai subcarrier guard/unused tanpa verifikasi dokumentasi firmware dan pengujian.

Untuk analisis eksploratif saja, notebook mengelompokkan posisi berurutan `(csi_0,csi_1)`, `(csi_2,csi_3)`, dan seterusnya menjadi 64 **pasangan kandidat**, lalu menghitung `sqrt(a²+b²)`. Pengelompokan ini **belum diverifikasi** sebagai real/imaginary; indeks pasangan juga **bukan** indeks subcarrier. Grafik berjudul *candidate-pair magnitude* karena itu bukan amplitudo CSI yang tervalidasi. Tidak dibuat tabel amplitudo final atau klaim skema kompleks. Perlu format firmware/API atau capture pembanding yang dikendalikan untuk mengesahkan interpretasinya.

## Sampel bermasalah dan validitas

Tidak ada baris dengan jumlah field, panjang CSI, integer CSI, metadata numerik, atau timestamp yang gagal diparse. Tidak ada timestamp duplicate atau sequence discontinuity. File `problem_samples.csv` berisi 164 record yang ditandai **hanya** karena interval timestamp melewati ambang gap heuristik; semua record itu tetap valid secara struktur. Tidak ada record yang dihapus atau diperbaiki secara destruktif.

## Kesiapan preprocessing DSP

Data sudah **siap untuk parsing dan pemeriksaan struktural**: semua baris dapat dibaca konsisten, metadata terpisah, nilai mentah terjaga, dan anomali waktu ditandai. Data belum siap untuk preprocessing DSP yang mengandalkan asumsi final tentang:

1. encoding/layout CSI kompleks atau pasangan real-imaginary;
2. jumlah dan urutan subcarrier aktif, serta arti posisi yang selalu nol;
3. unit, monotonic clock, timezone, serta apakah timestamp menandai callback, paket, atau waktu log;
4. arti `sample` dan hubungannya dengan sequence paket Wi-Fi;
5. laju sampling seragam—jeda teramati menunjukkan interval tidak seragam;
6. label ground truth, kondisi sesi, dan konfigurasi TX/RX.

Pertahankan data asli dan nol. Sebelum filter/window temporal, verifikasi unit timestamp dan strategi menangani interval tidak teratur; jangan menyamakan median interval dengan sampling rate tetap. File ini tidak memiliki label okupansi dan tidak digunakan untuk pelatihan atau evaluasi model.

## Artefak

### Parser dan notebook

- [analysis/scripts/parse_esp32_csi_sample.py](../analysis/scripts/parse_esp32_csi_sample.py)
- [analysis/notebooks/esp32_csi_sample_audit.ipynb](../analysis/notebooks/esp32_csi_sample_audit.ipynb)

### Data terstruktur dan laporan kualitas

- `analysis/processed/esp32_sample/esp32_metadata.csv`
- `analysis/processed/esp32_sample/esp32_csi_values.csv`
- `analysis/processed/esp32_sample/sample_quality.csv`
- `analysis/processed/esp32_sample/problem_samples.csv`
- `analysis/processed/esp32_sample/quality_summary.json`
- `analysis/processed/esp32_sample/csi_value_statistics.csv`
- `analysis/processed/esp32_sample/csi_integer_value_frequency.csv`
- `analysis/processed/esp32_sample/rssi_value_frequency.csv`
- `analysis/processed/esp32_sample/csi_pairing_hypothesis_statistics.csv`

### Visualisasi

- `analysis/outputs/esp32_csi_audit/csi_candidate_pair_magnitude_over_time.png`
- `analysis/outputs/esp32_csi_audit/rssi_over_time.png`
- `analysis/outputs/esp32_csi_audit/timestamp_interval_distribution.png`
- `analysis/outputs/esp32_csi_audit/csi_zero_counts_by_value_position.png`
- `analysis/outputs/esp32_csi_audit/csi_integer_value_distribution.png`

File sumber [dataset_csi_20261118_220819.csv](../dataset_csi_20261118_220819.csv) tidak ditulis ulang. Audit ini tidak mengubah `docs/DATA_FORMAT.md`; spesifikasi internal final tetap menunggu validasi format firmware.

## Langkah verifikasi berikutnya

- Catat versi firmware/ESP-IDF dan konfigurasi CSI yang menghasilkan capture ini.
- Cocokkan `length`, signedness, urutan byte/nilai, pasangan kompleks, dan `first_word_invalid` (jika tersedia) dengan API/format firmware yang persis digunakan.
- Uji apakah timestamp menandai setiap callback dan evaluasi jeda panjang dengan counter paket/callback/logging yang independen.
- Kumpulkan beberapa capture dengan metadata sesi/perangkat dan label okupansi yang diketahui sebelum DSP atau evaluasi model.
- Baru setelah pemetaan CSI dan waktu disahkan, putuskan apakah normalisasi nol, parsing pasangan, resampling, atau filtering diperlukan.
