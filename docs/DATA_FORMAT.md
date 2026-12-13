# Data Format Specification

Dokumen ini menjelaskan format internal data CSI yang akan dipakai oleh WiFiSENSE. Karena tidak ada contoh data nyata yang sudah diverifikasi pada tahap awal, banyak detail spesifik masih dinyatakan sebagai `TBD`.

## Prinsip format data

- Data mentah harus disimpan terpisah dari data hasil preprocessing.
- Tiap file CSI harus melengkapi metadata sesi dan waktu akuisisi.
- Format internal harus konsisten dan tidak berubah tanpa dokumentasi.
- Struktur data harus mengikuti kebutuhan pipeline dari ESP32 RX ke model ML.

## Struktur data yang disarankan

```text
session_id
timestamp
device_role
device_model
sample_index
raw_csi_payload
metadata:
  - room/location
  - tx_device
  - rx_device
  - firmware_version
  - configuration
  - experiment_note
```

## Field yang masih TBD

Karena validasi firmware dan contoh data CSI belum tersedia, field berikut tetap belum final:

- jumlah subcarrier yang benar-benar dipakai;
- sampel per frame atau per paket;
- skema representasi kompleks CSI (real/imaginary, magnitude, phase, atau kombinasi);
- sampling rate yang dipakai dalam eksperimen;
- format file raw (CSV, JSON, binary, atau log text);
- struktur array atau tabel untuk tiap packet/frame.

## Rekomendasi pengelolaan dataset

1. Simpan CSI mentah di `data/raw/`.
2. Simpan hasil preprocessing di `data/processed/`.
3. Simpan dataset berlabel di `data/labeled/`.
4. Catat metadata yang relevan pada setiap file atau manifest sesi.
5. Hindari menimpa data mentah dengan hasil transformasi.

## Catatan penting

Tujuan dari format ini bukan untuk mengklaim struktur final dari device yang belum teruji. Dokumen ini berfungsi sebagai spesifikasi awal yang bisa diperbarui setelah data real dan perangkat valid terpasang.

## Format serial firmware CSI v1 (belum tervalidasi pada hardware)

Firmware RX mengirim baris data CSV dengan field tetap berikut, lalu tepat
`csi_len` nilai integer CSI:

```text
timestamp_ms,sample,rssi_dbm,csi_len,first_word_invalid,fw_seq,channel,src_mac,csi_0,...,csi_(csi_len-1)
```

`timestamp_ms` adalah waktu `esp_timer` receiver dalam milidetik sejak boot.
`sample` mulai dari 1 dan hanya bertambah untuk baris yang berhasil dikirim
serial. `fw_seq` bertambah untuk setiap callback yang lolos filter MAC TX,
termasuk sampel yang kemudian drop, sehingga gap dapat terlihat. `csi_len`
adalah jumlah byte runtime dari `wifi_csi_info_t.len`. Setiap `csi_i` adalah
byte signed `int8_t` yang sama dari `wifi_csi_info_t.buf`; nilai nol dan
`first_word_invalid` dipertahankan.

Firmware tidak mengubah byte CSI menjadi amplitude, phase, pasangan I/Q,
subcarrier, fitur, atau nilai ternormalisasi. Walaupun dokumentasi IDF
menjelaskan encoding tertentu untuk beberapa target/PHY, pemetaan CSI board
ESP32-C6 ini belum diverifikasi dari capture firmware dan tidak disimpulkan
dari jumlah nilai.

`#META` dan `#EVENT` adalah baris serial non-data dengan prefix khusus.
Metadata serial membawa counter, konfigurasi, chip, versi IDF, MAC, dan panjang
CSI maksimum yang teramati. Capture host memvalidasi setiap baris terhadap
`csi_len`, menghitung panjang kolom maksimum yang benar-benar tertangkap untuk
header file, dan mengisi kolom CSI yang tidak tersedia pada baris lebih pendek
dengan field kosong. Nilai CSI yang ada tidak diubah.

Konfigurasi C6 yang disiapkan mengaktifkan akuisisi legacy dan HT20. Panjang
buffer tidak ditetapkan oleh definisi `wifi_csi_info_t`; hanya field `len`
runtime yang tersedia. Karena header/dokumentasi IDF 6.1.1 yang terpasang
tidak memberikan tabel ukuran khusus ESP32-C6, panjang aktual tetap harus
diukur dari firmware pada hardware sebelum format ini dinyatakan tervalidasi.

Sebagai pembanding saja, tabel CSI ESP-IDF 6.1.1 untuk ESP32 klasik pada
channel 20 MHz tanpa secondary channel menyebut 128 byte untuk paket non-HT,
256 byte untuk HT non-STBC (LLTF + HT-LTF), dan 384 byte untuk HT STBC
(LLTF + HT-LTF + STBC-HT-LTF), saat field LTF terkait diaktifkan. Angka ini
tidak dipakai sebagai panjang buffer ESP32-C6; `len` runtime tetap menjadi
rujukan untuk setiap baris.
