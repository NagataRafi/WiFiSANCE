# KONTEKS.md

## Dokumen Konteks Proyek WiFiSENSE

> Dokumen ini merangkum konteks proyek, keputusan teknis, progres,
> batasan, dan langkah lanjutan berdasarkan percakapan yang tersedia
> hingga 1 Desember 2026. Dokumen ini ditujukan sebagai konteks awal
> bagi ChatGPT, OpenCode, VS Code Agent, atau kolaborator proyek.
>
> Dokumen ini telah dibandingkan dengan isi repository pada 1 Desember
> 2026. Informasi yang tidak memiliki bukti di repository ditandai
> sebagai tidak terverifikasi.
>
> **Catatan:** Ada beberapa percakapan tooling yang tidak secara
> langsung menjadi bagian dari sistem WiFiSENSE, terutama pertanyaan
> tentang 9Router dan OpenCode. Informasi tersebut ditempatkan pada
> bagian terpisah agar tidak tercampur dengan arsitektur penelitian.

------------------------------------------------------------------------

# 1. Ringkasan Proyek

**Nama proyek:** WiFiSENSE\
**Topik penelitian:** *Adaptive CSI Feature Extraction untuk Deteksi
Keberadaan Manusia dalam Kondisi Diam dan Bergerak Menggunakan
Lightweight Machine Learning.*

WiFiSENSE merupakan prototipe sistem Wi-Fi sensing berbasis IoT dan
Machine Learning untuk mengestimasi keberadaan atau jumlah orang di
dalam ruangan menggunakan perubahan Channel State Information (CSI) dari
sinyal Wi-Fi.

Sistem ditujukan sebagai alternatif pemantauan okupansi ruangan tanpa
kamera. Target penerapan potensial meliputi ruang kelas, kantor, ruang
tunggu, dan smart building.

CSI dipengaruhi oleh propagasi sinyal, pantulan, difraksi, multipath,
serta perubahan lingkungan. Keberadaan atau pergerakan manusia dapat
mengubah karakteristik kanal tersebut. Perubahan CSI kemudian diolah
menjadi fitur untuk model machine learning.

**Penting:** CSI tidak secara langsung menunjukkan jumlah orang. Model
membutuhkan data berlabel berdasarkan kondisi aktual saat pengambilan
data (*ground truth*).

## 1.1 Tujuan

1.  Mengambil data CSI menggunakan perangkat ESP32.
2.  Memahami karakteristik sinyal CSI dalam kondisi ruangan yang
    berbeda.
3.  Melakukan preprocessing dan ekstraksi fitur CSI.
4.  Mengevaluasi metode ekstraksi fitur yang sesuai untuk kondisi
    manusia diam dan bergerak.
5.  Mengembangkan model lightweight machine learning untuk estimasi
    okupansi.
6.  Mengintegrasikan hasil estimasi ke aplikasi mobile.

## 1.2 Ruang Lingkup MVP

-   Pengujian awal dilakukan pada satu ruangan terkontrol.
-   Menggunakan dua board ESP32.
-   Fokus kelas okupansi awal: 0, 1, 2, dan 3 orang.
-   Pengambilan data dilakukan dalam beberapa sesi dan kondisi.
-   Pengolahan data awal menggunakan Python/Google Colab.
-   Aplikasi mobile menampilkan hasil estimasi dan informasi sistem.
-   Dataset eksternal dapat digunakan untuk eksplorasi dan baseline,
    tetapi tidak menggantikan validasi menggunakan perangkat sendiri.

------------------------------------------------------------------------

# 2. Arsitektur Sistem

## 2.1 Perangkat Keras

Perangkat utama yang direncanakan:

  -----------------------------------------------------------------------
  Komponen                            Fungsi
  ----------------------------------- -----------------------------------
  ESP32 DevKit V1 / ESP32-WROOM-32    Wi-Fi CSI Transmitter
  pertama                             

  ESP32 DevKit V1 / ESP32-WROOM-32    Wi-Fi CSI Receiver
  kedua                               

  Laptop Windows                      Firmware development, serial
                                      logging, dan analisis data

  Smartphone Android                  Menjalankan aplikasi mobile
  -----------------------------------------------------------------------

Kedua board yang direncanakan adalah ESP32 klasik berbasis
ESP32-WROOM-32, bukan ESP32-S3.

Tidak ada router eksternal dalam arsitektur utama. HC-SR04 bukan sensor
utama dan hanya dapat dipertimbangkan sebagai pembanding tambahan jika
diperlukan.

## 2.2 Alur Komunikasi

Arsitektur komunikasi yang direncanakan:

1.  ESP32 Transmitter membuat SoftAP dan mengirim paket Wi-Fi secara
    berkala.
2.  ESP32 Receiver terhubung sebagai Station ke SoftAP transmitter.
3.  Receiver menerima paket dan mengaktifkan callback CSI.
4.  Receiver membaca informasi CSI melalui `wifi_csi_info_t`.
5.  Receiver mengirimkan data melalui USB Serial ke laptop.
6.  Laptop menyimpan data dalam format CSV beserta metadata sesi.

Alur ringkas:

``` text
ESP32 Transmitter (SoftAP)
          |
          | Paket Wi-Fi
          v
   Propagasi di Ruangan
          |
          v
ESP32 Receiver (Station + CSI)
          |
          | USB Serial
          v
       Laptop
          |
          v
CSV + Metadata
          |
          v
Preprocessing dan Feature Extraction
          |
          v
Lightweight Machine Learning
          |
          v
API / Backend
          |
          v
Supabase
          |
          v
Flutter Mobile App
```

## 2.3 Pipeline Perangkat Lunak

Pipeline analisis yang direncanakan:

1.  Raw CSI acquisition.
2.  Data validation.
3.  CSI format verification.
4.  I/Q interpretation jika format buffer telah terverifikasi.
5.  Amplitude dan phase extraction jika data memang menyediakan pasangan
    I/Q.
6.  Subcarrier interpretation dan pemetaan null/guard/pilot jika dapat
    dibuktikan.
7.  Denoising.
8.  Windowing.
9.  Feature extraction.
10. Feature selection atau dimensionality reduction jika dibutuhkan.
11. Model training dan evaluation.
12. Integrasi model ke backend dan aplikasi mobile.

Jangan menganggap seluruh tahapan dapat dilakukan sebelum format data
dan konfigurasi firmware diverifikasi.

------------------------------------------------------------------------

# 3. Teknologi dan Lingkungan Pengembangan

## 3.1 Perangkat Pengembangan

-   Sistem operasi: Windows 10/11.
-   Editor: Visual Studio Code.
-   Firmware: ESP-IDF.
-   Bahasa firmware: C/C++.
-   Analisis data: Python dan Google Colab.
-   Visualisasi: Matplotlib, NumPy, Pandas.
-   Machine learning: scikit-learn untuk baseline.
-   Backend: hybrid backend/API.
-   Database: Supabase PostgreSQL.
-   Mobile: Flutter.
-   Version control: Git dan GitHub.
-   Coding agent: OpenCode dan/atau VS Code Agent.

## 3.2 Preferensi Workflow

-   Berikan instruksi bertahap dan dapat langsung disalin.
-   Gunakan notebook Google Colab yang sedang berjalan; jangan membuat
    notebook baru tanpa diminta.
-   Jangan mengulang cell atau proses yang sudah berhasil.
-   Jelaskan tujuan dan interpretasi setiap cell.
-   Utamakan perubahan kecil pada repository.
-   Hindari dependency runtime baru jika tidak diperlukan.
-   Jangan mengubah PRD, arsitektur, atau dokumen proyek tanpa
    instruksi.
-   Jangan melakukan commit atau push Git kecuali diminta.
-   Bedakan data milik sendiri dengan data milik rekan atau dataset
    eksternal.
-   Jangan mengklaim hasil dataset eksternal sebagai hasil eksperimen
    perangkat sendiri.

## 3.3 Lokasi Repository

Path repository yang pernah disebutkan:

``` text
G:\My Drive\github\projects\WiFiSANSE
```

**Perhatikan:** ejaan folder yang digunakan adalah `WiFiSANSE` (SANSE),
bukan `WiFiSENSE`. Jangan mengganti nama folder tanpa instruksi.

Struktur proyek yang pernah direncanakan mencakup:

``` text
WiFiSANSE/
├── docs/
├── firmware/
│   ├── transmitter/
│   └── receiver/
├── data/
│   ├── raw/
│   ├── processed/
│   └── labeled/
├── analysis/
│   ├── dataset/
│   ├── notebooks/
│   └── outputs/
├── models/
├── backend/
├── mobile/
├── AGENTS.md
├── PRD.md
├── roadmap.md
└── changelog.md
```

Struktur aktual repository harus diperiksa sebelum melakukan perubahan.
Struktur di atas merupakan struktur yang pernah direncanakan, bukan
jaminan seluruh folder masih sama.

Pada pemeriksaan 1 Desember 2026, struktur inti PRD masih tersedia.
Repository juga memiliki `.devcontainer/`, `components/` (kosong),
`processing/`, `references/`, `tests/`, `analysis/scripts/`, dokumen
audit firmware dan ESP32 di `docs/`, serta dua file diagram Draw.io.
`analysis/notebooks/analysis/` adalah direktori bertingkat tambahan dan
perlu dicek.

Ejaan nama yang ditemukan:

-   `WiFiSENSE` adalah nama proyek di `PRD.md`.
-   `WiFiSANSE` adalah nama folder kerja.
-   `WiFiSANCE` adalah nama repository di Git origin.

Jangan mengubah nama folder atau repository.

------------------------------------------------------------------------

# 4. ESP-IDF dan Firmware

## 4.1 Kondisi Setup yang Pernah Dilaporkan

-   Pengguna telah memasang ekstensi ESP-IDF di VS Code.
-   Versi ekstensi yang terlihat pada screenshot adalah 2.3.0.
-   Perintah `ESP-IDF: Open ESP-IDF Installation Manager` pernah gagal
    karena command `espidf.installManager` tidak ditemukan.
-   Pengguna kemudian membuka Espressif Installation Manager (EIM)
    secara langsung.
-   Pilihan instalasi yang pernah dibuat:
    -   Custom Installation.
    -   ESP-IDF v5.4.4.
    -   Mirror default.
    -   Core tools.
    -   Required tools default.
    -   QEMU tidak dipilih.
-   Proses instalasi sempat berjalan, tetapi belum ada konfirmasi final
    yang dapat dijadikan bukti bahwa seluruh instalasi berhasil.

Pada pemeriksaan 1 Desember 2026, `idf.py`, `IDF_PATH`, dan toolchain
Xtensa tidak ditemukan di terminal yang diperiksa. Instalasi ESP-IDF
v5.4.4 pernah dicoba tetapi belum terverifikasi.

Folder `firmware/transmitter/` dan `firmware/receiver/` hanya berisi
README. Target chip, versi ESP-IDF aktif, pemakaian API CSI, dan flag CSI
belum ada di kode firmware.

**Jangan menganggap ESP-IDF sudah terpasang sempurna.** Verifikasi
terlebih dahulu melalui terminal dan ESP-IDF Doctor/diagnostics yang
tersedia.

## 4.2 Target Firmware

Target rancangan adalah ESP32 klasik/Xtensa ESP32, bukan ESP32-S3.
Target chip yang benar-benar dikonfigurasi belum terverifikasi karena
belum ada konfigurasi atau kode firmware di repository.

API CSI yang relevan antara lain:

-   `esp_wifi_set_csi_rx_cb()`
-   `esp_wifi_set_csi_config()`
-   `esp_wifi_set_csi(true)`

Implementasi harus mengikuti versi ESP-IDF yang benar-benar terpasang.
Belum ada pemakaian API tersebut dalam kode firmware repository.

## 4.3 Hal yang Harus Diverifikasi

Sebelum menginterpretasikan isi CSI:

1.  Versi ESP-IDF yang digunakan.
2.  Target chip dan board.
3.  Definisi `wifi_csi_info_t`.
4.  Implementasi callback CSI.
5.  Isi dan panjang `info->buf` serta `info->len`.
6.  Konfigurasi `esp_wifi_set_csi_config()`.
7.  Flag CSI seperti `lltf`, `htltf`, `stbc`, `ltf_merge`,
    `channel_filter`, `manu_scale`, dan `shift`.
8.  Informasi `first_word_invalid`.
9.  Representasi signed integer dan urutan data buffer.
10. Cara firmware membentuk timestamp dan sequence number.
11. Format Serial yang dihasilkan.

Target, versi IDF, pemakaian API CSI, dan flag CSI belum ada di kode
firmware saat pemeriksaan 1 Desember 2026. Folder transmitter dan
receiver saat ini hanya berisi README.

**Larangan asumsi:** Jangan menyimpulkan bahwa 128 integer otomatis
berarti 64 pasangan I/Q atau 64 subcarrier. Jangan menghapus kolom nol
dan menyebutnya null/guard/pilot tanpa pemetaan format yang valid.

------------------------------------------------------------------------

# 5. Dataset Eksternal WiCount

Dataset eksternal yang pernah digunakan untuk eksplorasi:

-   Nama: WiCount.
-   Sumber: `https://huggingface.co/datasets/RS2002/WiCount`
-   Repository pendukung: `https://github.com/RS2002/CSI-BERT2`
-   Dataset berbasis ESP32-S3.
-   Kelas okupansi: 0, 1, 2, dan 3 orang.
-   CSV berisi timestamp, RSSI, local timestamp, dan payload CSI.
-   Payload CSI yang dianalisis memiliki 104 nilai numerik, ditafsirkan
    sebagai 52 pasangan real/imaginary berdasarkan format dataset
    tersebut.
-   Lisensi dataset belum berhasil dipastikan; jangan menyebutnya open
    license tanpa verifikasi.

## 5.1 Audit Dataset

Data yang pernah diaudit:

-   15 file CSV.
-   78.618 baris.
-   28 kolom.
-   Distribusi kelas:
    -   Kelas 0: 5.218.
    -   Kelas 1: 36.559.
    -   Kelas 2: 31.935.
    -   Kelas 3: 4.906.
-   Tidak ditemukan payload CSI malformed atau missing value pada audit
    tersebut.

## 5.2 Keterbatasan Dataset

-   Kelas 0 dan 3 hanya memiliki satu recording masing-masing.
-   Ada ketidakseimbangan jumlah sesi antarkelas.
-   Random row split berisiko data leakage karena sampel bertetangga
    berasal dari recording yang sama.
-   Evaluasi harus menggunakan pemisahan berdasarkan recording/session.
-   Dataset ESP32-S3 tidak boleh dianggap identik dengan format
    ESP32-WROOM-32.

Dataset ini digunakan untuk eksplorasi metode dan baseline, bukan bukti
bahwa sistem akan bekerja dengan akurasi yang sama pada perangkat
sendiri.

------------------------------------------------------------------------

# 6. Analisis CSI WiCount yang Telah Dilakukan

Notebook dan dokumen yang pernah dibuat:

``` text
analysis/notebooks/csi_visualization.ipynb
analysis/notebooks/csi_deep_analysis.ipynb
docs/WICOUNT_DATASET_AUDIT.md
docs/CSI_DEEP_ANALYSIS.md
```

Hasil analisis mendalam:

-   Total nilai amplitudo yang dihitung: 4.088.136.
-   Timestamp parse failures: 0.
-   Durasi recording sekitar 59,8--60,0 detik.
-   Statistik amplitudo per kelas:

  Kelas      Baris     Mean   Median     Std
  ------- -------- -------- -------- -------
  0          5.218   14,312   13,342   5,459
  1         36.559   14,043   13,038   5,799
  2         31.935   13,595   12,530   5,959
  3          4.906   13,549   12,806   5,797

Hasil tersebut menunjukkan bahwa perbedaan mean amplitudo antarkelas
tidak besar dan perlu dianalisis bersama fitur temporal/spasial lain.

------------------------------------------------------------------------

# 7. Signal Processing dan Feature Engineering

Notebook dan dokumen yang pernah dibuat:

``` text
analysis/notebooks/csi_signal_processing.ipynb
docs/CSI_SIGNAL_PROCESSING.md
```

Output pernah disimpan di:

``` text
analysis/outputs/signal_filtering/
analysis/outputs/feature_analysis/
analysis/outputs/windowing/
```

Ringkasan:

-   15 CSV.
-   78.618 baris.
-   Window size yang diuji: 25, 50, 100, dan 128.
-   Jumlah window:
    -   Size 25: 6.529.
    -   Size 50: 3.122.
    -   Size 100: 1.550.
    -   Size 128: 1.206.
-   Feature matrix window size 50: 3.122 baris × 999 kolom.
-   7 kolom metadata dan 992 fitur numerik.

Fitur yang pernah dihitung antara lain statistik per subcarrier dan
fitur lintas-subcarrier.

Definisi yang pernah digunakan:

-   MAD: mean absolute deviation dari mean.
-   RMS: akar dari mean kuadrat.
-   Energy: jumlah kuadrat.
-   ZCR: proporsi perubahan tanda terhadap mean.

Catatan penting:

-   `temporal_std` identik dengan `std` pada 52 subcarrier.
-   MAE terhadap sinyal mentah hanya mengukur deviasi filter dari raw
    signal; bukan bukti bahwa denoising menjadi lebih baik.
-   Tidak tersedia sinyal bersih sebagai ground truth untuk membuktikan
    kualitas denoising.

------------------------------------------------------------------------

# 8. Quality Assurance dan Validasi Timestamp

Notebook dan dokumen:

``` text
analysis/notebooks/csi_quality_assurance.ipynb
analysis/notebooks/csi_final_validation.ipynb
docs/CSI_QUALITY_ASSURANCE.md
docs/CSI_FINAL_VALIDATION.md
analysis/outputs/final_validation/
```

Hasil audit feature matrix:

-   3.122 baris × 999 kolom.
-   992 fitur numerik dan 7 metadata.
-   Tidak ditemukan NaN/inf.
-   `std` dan `temporal_std` identik untuk 52 subcarrier.
-   Tidak ada fitur konstan.
-   52 fitur memiliki varians di bawah 0,01; semuanya
    `sub_i_first_diff_mean`.
-   Varians fitur lintas-subcarrier tertentu merupakan kuadrat dari
    standar deviasi dan redundan.

Audit timestamp dalam urutan asli:

-   15 recording dan 78.618 baris.
-   Timestamp duplikat: 8.900.
-   Timestamp delta nol: 8.900.
-   Timestamp delta negatif: 0.
-   Timestamp delta positif: 69.703.
-   Sequence delta: seluruh 78.603 delta bernilai +1.
-   Ada 32 positive gap yang lebih besar dari tiga kali median interval.
-   Gap maksimum: 2.013 ms.
-   Tidak ada sequence jump yang terdeteksi.

Penyebab timestamp berulang belum diketahui. Jangan menyimpulkan packet
loss hanya berdasarkan timestamp atau interval.

Kandidat compact feature set yang pernah dianalisis berjumlah 211 fitur.
Ini rekomendasi untuk eksperimen ablation, bukan pengganti baseline
tanpa evaluasi.

------------------------------------------------------------------------

# 9. Baseline Machine Learning WiCount

Notebook dan dokumen:

``` text
analysis/notebooks/ml_baseline_experiment.ipynb
analysis/outputs/ml_baseline/
docs/ML_BASELINE_EXPERIMENT.md
```

Model yang dibandingkan:

-   Logistic Regression.
-   Random Forest.
-   SVM RBF.

Feature set:

-   Full: 992 fitur.
-   Compact: 211 fitur.

Evaluasi menggunakan 13 fold grouped by recording_id, dengan validasi
recording untuk kelas 1 dan 2. Kelas 0 dan 3 tetap berada pada training
di seluruh fold.

Hasil pilot:

  Model                 Fitur       Accuracy   Macro-F1
  --------------------- --------- ---------- ----------
  Logistic Regression   Full          79,89%     82,91%
  Random Forest         Full          85,51%     85,82%
  SVM RBF               Full          83,27%     85,87%
  Logistic Regression   Compact       78,86%     82,53%
  Random Forest         Compact       85,96%     86,37%
  SVM RBF               Compact       81,73%     84,96%

Kandidat pilot terbaik adalah Random Forest + compact features dengan
accuracy 85,96% dan Macro-F1 86,37%.

**Batasan wajib dicantumkan:** ini bukan evaluasi 4 kelas yang
sepenuhnya independen karena kelas 0 dan 3 tidak memiliki held-out
recording. Hasil ini bukan bukti performa pada data ESP32 milik
pengguna.

------------------------------------------------------------------------

# 10. CSV ESP32 dari Rekan

Beberapa file CSV yang berasal dari rekan telah dibahas. File-file ini
tidak boleh disebut sebagai hasil pengambilan data pribadi pengguna.

## 10.1 File `dataset_csi_20261118_220819.csv`

Struktur awal:

``` text
timestamp,sample,rssi,length,csi_data
```

Payload CSI ditulis sebagai nilai integer yang dipisahkan koma tanpa
quoting sehingga setiap baris terbaca sebagai 132 field: 4 metadata +
128 nilai CSI.

Hasil audit:

-   5.030 sampel.
-   Sequence 2504--7533.
-   Sequence delta seluruhnya +1.
-   128 integer CSI per sampel.
-   Total 643.840 integer CSI.
-   Timestamp valid.
-   Durasi 317,137 detik.
-   Median interval 38,478 ms.
-   Mean interval 63,062 ms.
-   Interval maksimum 3,421802 detik.
-   Nilai RSSI berkisar -81 sampai -60, dengan median -62. Satuan RSSI
    belum diverifikasi dari firmware atau metadata capture.
-   Nilai CSI berada pada rentang -128 sampai 127.
-   Jumlah nilai nol 110.039 atau 17,091%.
-   Kolom yang selalu nol: `csi_0` sampai `csi_7`, `csi_64`, dan
    `csi_65`.

Pasangan nilai berurutan sebagai I/Q hanya hipotesis sampai firmware dan
format buffer diverifikasi. Tidak ada kolom label okupansi.

File berada di root repository, bukan di `data/raw/`. File diabaikan
oleh aturan `*.csv` di `.gitignore` dan tidak terlacak Git.

## 10.2 File `dataset_csi_20261119_123737.csv`

File ini pernah dibahas, tetapi tidak ditemukan di working tree pada
1 Desember 2026. Keberadaannya di luar repository tidak terverifikasi.

Statistik berikut adalah informasi dari pembahasan sebelumnya; file
sumbernya tidak tersedia di working tree saat pemeriksaan:

-   1.219 sampel.
-   132 kolom.
-   4 metadata: timestamp, sample, rssi, length.
-   128 kolom CSI (`csi_0` sampai `csi_127`).
-   Tidak ditemukan missing values.
-   Timestamp parse failures: 0.
-   Timestamp duplikat: 0.
-   Sequence 429--1647.
-   RSSI -91 sampai -77 dBm, median -84 dBm.
-   Nilai CSI nol sekitar 20,05%.
-   Kolom yang selalu nol: 0--7, 64, dan 65.
-   Durasi sekitar 7 menit 50 detik.
-   Median interval sekitar 446 ms.
-   Mean interval sekitar 386 ms.
-   Interval maksimum sekitar 4.565 ms.
-   Tidak ada label okupansi dalam CSV.

Pernah disebut bahwa kondisi pengambilan data adalah satu orang. Label
tersebut hanya boleh ditambahkan ke metadata sesi jika dikonfirmasi oleh
operator, bukan ditebak dari sinyal.

**Penting:** kedua CSV memiliki statistik interval yang berbeda. Jangan
menggabungkan hasil audit atau menganggap kedua file berasal dari sesi
yang sama.

------------------------------------------------------------------------

# 11. Notebook Google Colab yang Sedang Dikerjakan

Riwayat percakapan menyebut visualisasi CSI di Google Colab, tetapi sesi
Google Colab tidak dapat diverifikasi dari repository. Notebook lokal
`esp32_csi_sample_audit.ipynb` tersedia di `analysis/notebooks/`.

Variabel yang pernah disebut telah digunakan:

-   `csi`: Pandas DataFrame berisi kolom CSI.
-   `csi_array`: representasi NumPy dari data CSI.

Notebook yang sedang berjalan harus dilanjutkan; jangan meminta pengguna
upload ulang data atau membuat notebook baru jika tidak diminta.

## 11.1 Heatmap yang Sudah Berhasil

Kode heatmap yang telah berhasil dijalankan:

``` python
# Batas warna berdasarkan persentil 5 dan 95
vmin = np.percentile(csi_array, 5)
vmax = np.percentile(csi_array, 95)

plt.figure(figsize=(16, 7))

plt.imshow(
    csi_array.T,
    aspect="auto",
    interpolation="nearest",
    cmap="viridis",
    vmin=vmin,
    vmax=vmax
)

plt.colorbar(label="Nilai CSI mentah")
plt.xlabel("Indeks Sampel")
plt.ylabel("Indeks Kolom CSI")
plt.title("CSI Heatmap - Percentile 5–95")

plt.show()
```

Persentil 5--95 di sini hanya mengatur rentang warna visualisasi. Nilai
asli `csi_array` tidak berubah.

## 11.2 Permintaan Visualisasi 3D dan Analisis Deskriptif

Pengguna kemudian meminta cell untuk:

1.  Visualisasi 3D Surface CSI.
2.  Statistik deskriptif seluruh kolom.
3.  Statistik per kolom CSI.
4.  Ringkasan kondisi dataset.

Cell yang telah diberikan menggunakan:

-   Subsampling maksimal sekitar 300 titik sampel untuk visualisasi 3D.
-   `plot_surface()` Matplotlib.
-   `DataFrame.describe()`, variance, median, range, jumlah dan
    persentase nilai nol.
-   Grafik standar deviasi dan mean per kolom.
-   Ringkasan jumlah sampel, kolom, nilai min/max/mean/median/std, nilai
    nol, dan kolom konstan.

Jika pengguna meminta lanjutan, jangan mengulang cell yang sudah
berhasil. Tanyakan output yang relevan atau lanjutkan dari variabel yang
tersedia.

## 11.3 Rencana Preprocessing

Tahapan preprocessing yang ingin dilakukan:

1.  Ekstraksi amplitude dan phase dari I/Q.
2.  Identifikasi dan pemetaan null, guard, dan pilot subcarriers.
3.  Denoising menggunakan Butterworth low-pass atau Hampel.
4.  Normalisasi atau Z-score.
5.  Feature extraction.

Namun, jangan menjalankan ekstraksi I/Q sebelum format buffer CSI dari
firmware dipastikan.

Catatan sampling:

-   Interval sampel pada salah satu CSV rekan sangat tidak teratur.
-   Butterworth digital filter membutuhkan sampling rate yang jelas dan
    idealnya regular.
-   Untuk sampling tidak teratur, perlu pertimbangkan
    resampling/interpolasi dengan hati-hati.
-   Hampel dapat digunakan untuk deteksi outlier pada deret waktu,
    tetapi hasilnya harus dievaluasi dan tidak boleh otomatis menghapus
    sampel.
-   Percentile color scaling bukan normalisasi data.
-   Z-score benar-benar mentransformasi skala data.

------------------------------------------------------------------------

# 12. Prompt untuk Agent Laptop Rekan: Standardisasi Output CSV

Pengguna meminta prompt untuk Agent pada laptop rekan yang sedang
mengambil data agar format output cocok untuk analisis.

Target format CSV yang diusulkan:

``` text
timestamp_ms,sample,rssi_dbm,csi_len,first_word_invalid,csi_0,...,csi_N
```

Jumlah kolom CSI harus mengikuti jumlah nilai aktual pada buffer, bukan
angka yang diasumsikan.

Metadata sesi disimpan terpisah:

``` text
capture_metadata.json
```

Isi metadata minimal:

-   `capture_id`
-   `capture_date`
-   `occupancy_count`
-   `room_description`
-   `esp32_board`
-   `esp_idf_version`
-   `receiver_mac`
-   `transmitter_mac` jika tersedia
-   `wifi_channel`
-   `csi_configuration`
-   `csi_buffer_length`
-   `csi_format_description`
-   `sampling_interval_target_ms` jika ditentukan
-   `notes`

Struktur output:

``` text
dataset/
└── capture_YYYYMMDD_HHMMSS/
    ├── csi_data.csv
    ├── capture_metadata.json
    └── capture_log.txt
```

Ketentuan penting:

-   Simpan raw CSI integer apa adanya.
-   Jangan lakukan amplitude/phase conversion pada firmware.
-   Jangan melakukan filtering atau normalisasi pada firmware.
-   Sequence bertambah satu per sampel yang berhasil dicatat.
-   Timestamp memiliki definisi dan satuan yang jelas.
-   Jangan mengklaim sequence membuktikan tidak ada packet loss Wi-Fi.
-   Jangan menimpa sesi sebelumnya.
-   Validasi CSV menggunakan Pandas.
-   Agent harus mengaudit firmware dan format CSI sebelum mengubah kode.
-   Tidak boleh mengasumsikan 128 nilai berarti 64 pasangan I/Q.
-   Tidak boleh menghapus kolom nol tanpa pemetaan subcarrier yang
    valid.
-   Tidak boleh commit/push Git.

------------------------------------------------------------------------

# 13. Evaluasi dan Ground Truth

Untuk dataset sendiri, setiap sesi harus memiliki label kondisi yang
dicatat operator.

Contoh kelas awal:

    Label Kondisi
  ------- -----------------
        0 Tidak ada orang
        1 Satu orang
        2 Dua orang
        3 Tiga orang

Untuk setiap kondisi, catat:

-   Jumlah orang aktual.
-   Posisi orang.
-   Kondisi diam atau bergerak.
-   Durasi sesi.
-   Lokasi/ruangan.
-   Jarak dan posisi transmitter/receiver.
-   Orientasi perangkat.
-   Konfigurasi Wi-Fi.
-   Waktu dan identitas sesi.

Jangan hanya mengambil satu recording untuk setiap kelas. Ulangi sesi
agar evaluasi dapat mengukur generalisasi lintas sesi.

Pembagian train/test harus menghindari kebocoran data antar-window dari
recording yang sama. Gunakan group split berdasarkan recording/session.

Metrik yang direncanakan:

-   Accuracy.
-   Precision.
-   Recall.
-   Macro-F1.
-   Confusion matrix.
-   MAE untuk estimasi jumlah orang.

------------------------------------------------------------------------

# 14. Backend, Database, dan Mobile App

## 14.1 Backend

Backend hybrid masih berupa rencana. Pemrosesan CSI dan model dapat
dijalankan pada layanan backend atau perangkat lokal sesuai kebutuhan
deployment. README backend menyatakan framework dan detail teknis masih
`TBD`; belum ada kode runtime.

## 14.2 Database

Supabase PostgreSQL masih merupakan rencana untuk penyimpanan data
terstruktur; keputusan implementasi belum terverifikasi dari repository.

Raw CSI dapat tetap disimpan sebagai CSV lokal pada tahap awal. Tidak
harus mengirim seluruh raw CSI ke database sebelum kebutuhan dan ukuran
data dipahami.

Data yang berpotensi disimpan pada backend:

-   Informasi perangkat.
-   Informasi sesi.
-   Hasil prediksi okupansi.
-   Timestamp hasil.
-   Status sistem.
-   Riwayat hasil estimasi.

## 14.3 Mobile App

Aplikasi direncanakan menggunakan Flutter. README mobile menyatakan
framework dan detail teknis masih `TBD`; belum ada kode runtime.

Fungsi yang dituju:

-   Menampilkan status perangkat.
-   Menampilkan estimasi jumlah orang.
-   Menampilkan riwayat okupansi.
-   Menampilkan informasi kondisi sistem.
-   Mengambil data dari backend.

Real-time mobile memungkinkan jika pipeline akuisisi, inference,
komunikasi backend, dan update UI sudah stabil. Jangan mengklaim
real-time sebelum latency end-to-end diukur.

------------------------------------------------------------------------

# 15. Tim dan Pembagian Pekerjaan

Tim proyek pernah disebut berjumlah 7 orang.

Penugasan yang sudah diketahui:

-   Yoan: Mobile Apps.
-   Dhamar: Mobile Apps.
-   Raffi: AI.

Tugas anggota lain pernah diminta untuk dibagi berdasarkan template
kelompok. Daftar lengkap nama dan penugasan final tidak tersedia dalam
dokumen konteks ini; periksa kembali daftar anggota dan kesepakatan
terbaru sebelum menetapkan tanggung jawab.

------------------------------------------------------------------------

# 16. Pertanyaan dan Konteks 9Router + OpenCode

Pada bagian akhir percakapan, pengguna bertanya cara menghubungkan
**9Router ke OpenCode** di Windows.

Jawaban awal menjelaskan konsep umum:

``` text
OpenCode
   |
   v
9Router
   |
   v
AI model providers
```

Informasi yang perlu diketahui sebelum memberikan konfigurasi spesifik:

1.  OpenCode V1 atau V2.
2.  9Router sudah terinstal lokal atau memakai hosted/cloud dashboard.
3.  Base URL 9Router.
4.  API Key.
5.  Model ID yang ingin digunakan.

API Key jangan dibagikan atau dimasukkan ke repository.

Contoh konfigurasi plugin yang sempat diberikan:

OpenCode V1:

``` json
{
  "$schema": "https://opencode.ai/config.json",
  "plugin": [
    "@vheins/opencode-9router@latest"
  ]
}
```

OpenCode V2:

``` json
{
  "$schema": "https://opencode.ai/config.json",
  "plugins": [
    "@vheins/opencode-9router@latest"
  ]
}
```

Konfigurasi tersebut belum diverifikasi pada instalasi pengguna. Jangan
menganggap plugin telah terpasang atau koneksi telah berhasil.

Pengguna belum menjawab apakah menggunakan OpenCode V1/V2 dan apakah
9Router lokal/hosted. Tanyakan kedua hal tersebut sebelum memberikan
langkah konfigurasi final.

------------------------------------------------------------------------

# 17. Status Proyek dan Langkah Berikutnya

## 17.1 Hal yang Sudah Pernah Dikerjakan

-   Perumusan topik WiFiSENSE.
-   Rancangan arsitektur dua ESP32.
-   Perencanaan firmware transmitter dan receiver.
-   Eksplorasi dataset eksternal WiCount.
-   Audit dataset dan analisis CSI.
-   Signal processing dan feature engineering pada WiCount.
-   Quality assurance dan final validation.
-   Baseline machine learning pada WiCount.
-   Audit CSV CSI dari rekan.
-   Audit satu CSV ESP32 dari rekan, parser, dan test tersedia di
    `docs/ESP32_CSI_SAMPLE_AUDIT.md`,
    `analysis/scripts/parse_esp32_csi_sample.py`, dan
    `tests/test_esp32_csi_sample_parser.py`; hasil audit tersedia di
    `analysis/processed/esp32_sample/`. Pekerjaan ini belum membuktikan
    format firmware.
-   Visualisasi heatmap CSI pada Google Colab.
-   Perencanaan visualisasi 3D dan statistik deskriptif.
-   Penyusunan prompt untuk standardisasi output CSV firmware rekan.

## 17.2 Hal yang Belum Boleh Dianggap Selesai

-   Instalasi ESP-IDF belum memiliki konfirmasi final dalam konteks yang
    tersedia.
-   Firmware transmitter/receiver untuk perangkat pengguna belum
    terbukti berjalan.
-   Format I/Q dari CSV rekan belum diverifikasi.
-   Pemetaan subcarrier belum diverifikasi.
-   Satuan RSSI dan timestamp belum diverifikasi dari firmware atau
    metadata capture.
-   Hubungan sequence number dengan paket Wi-Fi belum diverifikasi.
-   Preprocessing amplitude/phase untuk data rekan belum boleh dianggap
    valid.
-   Denoising belum dibuktikan meningkatkan kualitas sinyal.
-   Dataset milik pengguna sendiri belum boleh disamakan dengan data
    rekan.
-   Model belum tervalidasi pada dataset perangkat pengguna.
-   Integrasi backend dan Flutter belum dinyatakan selesai.
-   Koneksi 9Router dengan OpenCode belum dikonfirmasi berhasil.

## 17.3 Prioritas Langkah Lanjutan

1.  Pastikan firmware ESP32 rekan menghasilkan format CSV standar dan
    metadata sesi.
2.  Audit firmware dan dokumentasikan format CSI buffer secara
    eksplisit.
3.  Pastikan konfigurasi ESP-IDF serta board target.
4.  Jalankan capture berlabel dengan kondisi ruangan yang
    terdokumentasi.
5.  Lanjutkan notebook Colab yang sudah ada.
6.  Validasi struktur dan kualitas CSV.
7.  Verifikasi apakah buffer benar-benar berisi pasangan I/Q.
8.  Baru lakukan amplitude/phase extraction dan pemetaan subcarrier.
9.  Evaluasi filtering dan normalisasi.
10. Ekstrak fitur dan latih baseline dengan group split per sesi.
11. Validasi pada sesi dan perangkat yang relevan.
12. Integrasikan model dan hasil prediksi ke backend serta Flutter.

------------------------------------------------------------------------

## 17.4 Status Git per 1 Desember 2026

Status yang dilaporkan pada pemeriksaan terakhir:

-   Branch aktif: `main`.
-   Riwayat yang tersedia: lima commit.
-   Modified:
    -   `analysis/notebooks/ml_baseline_experiment.ipynb`
    -   `changelog.md`
    -   `roadmap.md`
-   Untracked:
    -   `.devcontainer/`
    -   `analysis/notebooks/esp32_csi_sample_audit.ipynb`
    -   `analysis/outputs/esp32_csi_audit/`
    -   `analysis/processed/`
    -   `analysis/scripts/parse_esp32_csi_sample.py`
    -   `docs/ESP32_CSI_SAMPLE_AUDIT.md`
    -   `docs/FIRMWARE_ENVIRONMENT_AUDIT.md`
    -   `docs/FIRMWARE_IMPLEMENTATION_PLAN.md`
    -   `docs/KONTEKS.md`
    -   `docs/KONTEKS_backup_20261201.md`
    -   `tests/test_esp32_csi_sample_parser.py`

`docs/KONTEKS.md` sendiri belum di-commit. File CSV mentah di root
diabaikan oleh `.gitignore` dan tidak muncul sebagai tracked file.

# 18. Aturan untuk Agent yang Melanjutkan Proyek

Sebelum mengubah file atau kode:

1.  Baca dokumen proyek yang sudah ada (`PRD.md`, `AGENTS.md`,
    `roadmap.md`, `changelog.md`, arsitektur, dan dokumentasi analisis).
2.  Periksa struktur repository aktual.
3.  Identifikasi pekerjaan yang sudah selesai agar tidak dibuat ulang.
4.  Jangan mengasumsikan file atau hasil yang disebut dalam konteks ini
    masih identik dengan kondisi repository sekarang.
5.  Pertahankan raw dataset.
6.  Jangan menimpa file hasil eksperimen lama.
7.  Jangan mengubah data mentah secara destruktif.
8.  Jangan mengarang hasil eksperimen.
9.  Jangan mengubah PRD/arsitektur tanpa alasan dan instruksi.
10. Jangan commit/push tanpa izin.
11. Laporkan file yang dibaca, file yang diubah, alasan perubahan, cara
    pengujian, hasil, dan keterbatasan.
12. Jika format CSI atau sumber data belum jelas, hentikan asumsi dan
    minta verifikasi.

**Prinsip utama:** integritas data dan keterlacakan eksperimen lebih
penting daripada menghasilkan visualisasi atau akurasi model yang
terlihat bagus.
