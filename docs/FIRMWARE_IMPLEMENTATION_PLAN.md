# Rencana Implementasi Firmware CSI — WiFiSENSE

**Status:** rancangan saja; belum ada kode firmware.
**Target perangkat:** dua ESP32 DevKit V1 / ESP32-WROOM-32 sesuai informasi pengguna.
**Framework yang direkomendasikan:** ESP-IDF native, target `esp32`.

Rancangan ini mengikuti arsitektur PRD: satu TX, satu RX, CSI diukur pada receiver, dan HC-SR04 bukan bagian sistem inti. Ukuran CSI dan struktur data final belum ditentukan sebelum diuji pada board asli.

## 1. Arsitektur TX dan RX

```text
ESP32 TX (SoftAP)
  ├─ Wi-Fi SoftAP + DHCP server
  ├─ UDP endpoint untuk registrasi Station
  └─ FreeRTOS sender task: UDP data periodik
                  │ 2.4 GHz Wi-Fi, satu channel
                  ▼
ESP32 RX (Station)
  ├─ connect ke SoftAP + DHCP client
  ├─ menerima datagram UDP
  ├─ CSI callback untuk frame yang diterima
  ├─ callback → copy metadata/data → bounded FreeRTOS queue
  └─ logger task → CSV melalui UART/USB serial ke host
```

TX menghasilkan trafik unicast periodik menuju RX agar frame data masuk ke RX dan CSI dapat ditangkap pada sisi RX. RX dapat mengirim satu pesan registrasi/heartbeat ke UDP endpoint TX setelah memperoleh IP; TX menggunakan sumber IP tersebut atau event penetapan IP untuk mengetahui tujuan. Urutan aktual antara association, DHCP, registrasi, mulai kirim, dan CSI enable harus diuji.

Keduanya adalah dua project/binari ESP-IDF terpisah. Tidak ada komputer/router yang diperlukan untuk jalur Wi-Fi TX–RX. Komputer dipakai untuk build/flash serta menerima serial log dari receiver.

## 2. Konfigurasi Wi-Fi dan UDP

### TX

- Mode: `WIFI_MODE_AP`.
- SoftAP: SSID/password konfigurasi lokal, bukan secret yang disimpan ke repository.
- Channel: satu channel 2.4 GHz yang diizinkan untuk lokasi dan ditetapkan sama selama eksperimen. Nomor final belum diputuskan.
- Channel width/protocol: mulai dari baseline sederhana HT20/802.11 b/g/n yang kompatibel, bila didukung konfigurasi IDF dan board; catat nilai aktual dan jangan menganggap semua frame menggunakan mode PHY yang sama.
- IP/DHCP: gunakan konfigurasi SoftAP/DHCP yang eksplisit dan catat alamat yang benar-benar didapat Station. Jangan hard-code default address tanpa memeriksa konfigurasi interface.
- Socket: UDP receiver untuk registrasi RX; UDP sender mengirim datagram unicast ke IP/port RX setelah RX siap.

### RX

- Mode: `WIFI_MODE_STA`.
- Connect ke SSID TX dan gunakan autentikasi/password yang sama.
- DHCP client mendapat alamat IP dari SoftAP; setelah event mendapat IP, kirim registrasi ke TX.
- Mulai dari `WIFI_PS_NONE` sebagai kondisi pengukuran awal bila uji stabilitas mendukungnya; catat konfigurasi karena konsumsi daya berbeda.
- Tidak perlu menghubungkan router eksternal atau menggunakan internet.

### Format datagram

UDP payload sebaiknya memuat magic/protocol version, monotonic `tx_packet_seq`, dan informasi minimal untuk diagnostik. Serialize integer dalam byte order yang ditentukan (mis. network byte order), jangan mengirim C struct mentah yang padding/endianness-nya tidak ditetapkan. Datagram dibuat ringkas agar tidak mengalami fragmentasi IP.

Interval pengiriman adalah parameter eksperimen `TBD`. Mulai dengan laju rendah, verifikasi association, sequence, CSI dan queue, lalu naikkan bertahap sambil mengukur kehilangan. UDP bersifat best-effort; sequence gap tidak boleh disamakan otomatis dengan kehilangan CSI tanpa mencocokkan RX counters, callback, UDP socket, dan serial log.

## 3. Rancangan CSI callback dan FreeRTOS queue

1. Inisialisasi NVS, `esp_netif`, default event loop, Wi-Fi driver, netif AP/STA, mode dan konfigurasi.
2. Start Wi-Fi; tunggu Station terasosiasi dan memiliki IP sebelum TX mulai mengirim CSI traffic periodik.
3. Pada RX, pastikan build mengaktifkan `CONFIG_ESP_WIFI_CSI_ENABLED=y`.
4. Ikuti urutan API yang sesuai dengan versi IDF terpilih: promiscuous/CSI configuration sesuai persyaratan API, `esp_wifi_set_csi_config()`, `esp_wifi_set_csi_rx_cb()`, lalu `esp_wifi_set_csi(true)`. Periksa status setiap pemanggilan dan catat error.
5. Untuk konfigurasi awal ESP32 klasik, gunakan baseline contoh ESP-CSI: `lltf_en=true`, `htltf_en=true`, `stbc_htltf2_en=true`, `ltf_merge_en=true`, `channel_filter_en=true`, `manu_scale=false`, `shift=0`. Ini bukan LLTF-only; eksperimen terpisah dapat menonaktifkan HT-LTF/STBC bila ada alasan dan validasi.
6. CSI callback hanya memvalidasi pointer/metadata minimum, mengambil sample index, menyalin CSI bytes dan metadata yang diperlukan ke buffer milik aplikasi, kemudian `xQueueSend(..., 0)`/equivalent bounded send. Callback bukan tempat untuk `printf`, CSV formatting, socket I/O, alokasi besar, filter, atau blocking wait.
7. CSI data pointer tidak boleh dipakai setelah callback return. Queue harus menyimpan salinan aplikasi atau descriptor pool yang masa hidupnya dikendalikan aplikasi.
8. Tentukan batas ukuran entry/pool dan depth queue setelah `len` maksimum, RAM, callback rate, dan serial throughput diukur pada perangkat. Jangan mengarang ukuran buffer dari jumlah subcarrier WiCount. Jika sample melebihi kapasitas hasil konfigurasi, hitung dan laporkan drop/truncation; jangan menulis payload terpotong seolah-olah valid.
9. Logger task membaca queue dan membentuk baris CSV, menulis ke UART/USB serial. Statistik `callback_count`, `queue_drop_count`, `udp_rx_count`, `sequence_gap_count`, dan logger error perlu tersedia agar loss terdeteksi.
10. Event handler Wi-Fi menangani AP start, station connect/disconnect, IP assigned, reconnect dan sender pause/resume. Hindari memanggil fungsi berat dari callback/event yang waktunya sensitif.

CSI callback dari contoh Espressif juga memeriksa MAC sumber; implementasi RX sebaiknya menerima/menyimpan MAC dan PHY metadata agar traffic yang dianalisis dapat dibatasi ke TX proyek. Korelasi langsung antara CSI sample dan `tx_packet_seq` harus dibuktikan dari API callback/payload pada versi IDF terpilih; jika belum tersedia, simpan sequence UDP/socket terpisah dan jangan mengarang pasangan satu-ke-satu.

## 4. Format CSV awal

CSV berikut adalah **skema usulan**, bukan format final. Simpan metadata sesi terpisah atau ulangi field sesi per baris untuk memudahkan parsing. Nilai CSI ditulis sebagai satu field hex agar byte payload mentah tetap dapat direkonstruksi tanpa mengasumsikan jumlah subcarrier, pasangan real/imaginary, atau panjang tetap.

```csv
schema_version,session_id,rx_sample_index,tx_packet_seq,rx_timestamp_raw,rx_timestamp_unit,source_mac,rssi_dbm,channel,phy_mode,mcs,bandwidth,rx_sig_len,csi_len_bytes,first_word_invalid,csi_raw_hex
```

Ketentuan:

- `schema_version`: versi skema logger yang disimpan pada setiap baris.
- `session_id`: ID capture yang ditetapkan di luar parser; sumber pembuatannya perlu disepakati.
- `rx_sample_index`: counter lokal monotonik setiap callback CSI yang berhasil dicatat.
- `tx_packet_seq`: sequence pada UDP payload bila callback menyediakan data yang dapat dipetakan secara valid; jika belum dapat dikorelasikan, kosongkan dan catat keterbatasan.
- `rx_timestamp_raw` dan `rx_timestamp_unit`: simpan nilai mentah; unit dan wraparound harus diverifikasi dari API/dokumen versi IDF dan pengukuran sebelum diberi interpretasi.
- `source_mac`, RSSI, channel, PHY/rate/bandwidth, signal length: simpan jika tersedia pada metadata RX API; uji kolom dan satuan sebelum mengunci parser.
- `csi_len_bytes`: nilai aktual length buffer pada sampel.
- `first_word_invalid`: pertahankan flag CSI jika API menyediakan.
- `csi_raw_hex`: byte CSI aktual, panjang variabel; jangan mengasumsikan jumlah nilai atau layout yang tidak diverifikasi.

Header CSV tidak mengubah spesifikasi data CSI internal WiFiSENSE. Setelah perangkat menghasilkan sampel pertama, validasi layout, timestamp, field yang tersedia, ukuran maksimum, nilai invalid, parser, dan round-trip hex sebelum menyatakan format tervalidasi. Firmware tidak boleh diam-diam mengubah byte raw menjadi magnitude atau menyingkirkan subcarrier.

## 5. Rancangan struktur folder dan file

Folder firmware saat ini hanya berisi README. Struktur berikut diusulkan untuk implementasi berikutnya; belum dibuat dalam audit ini:

```text
firmware/
├── common/
│   └── include/
│       └── wifisense_udp_protocol.h
├── transmitter/
│   ├── CMakeLists.txt
│   ├── sdkconfig.defaults
│   ├── README.md
│   └── main/
│       ├── CMakeLists.txt
│       └── main.c
└── receiver/
    ├── CMakeLists.txt
    ├── sdkconfig.defaults
    ├── README.md
    └── main/
        ├── CMakeLists.txt
        └── main.c
```

- `transmitter/` dan `receiver/` adalah project ESP-IDF independen, masing-masing ditetapkan target `esp32`.
- `sdkconfig.defaults` berisi hanya opsi firmware dasar yang disetujui; RX mengaktifkan CSI compile option. Jangan menyimpan credential Wi-Fi di file tracked.
- `main.c` awal dapat dipecah menjadi `wifi_app.c/.h`, `udp_tx.c/.h`, `csi_capture.c/.h`, dan `csv_logger.c/.h` setelah baseline minimal bekerja; hindari abstraksi sebelum fungsi teruji.
- `common/include/wifisense_udp_protocol.h` memuat konstanta/definisi wire protocol yang dibagikan. Encoding byte tetap harus eksplisit dan tahan terhadap padding/endian.
- Tambahkan `idf_component.yml` hanya bila dependency eksternal benar-benar dibutuhkan; baseline CSI/Wi-Fi sebaiknya memakai komponen IDF bawaan.
- Gunakan path project tanpa spasi untuk build sesuai batasan ESP-IDF Windows.

## 6. Tahapan pengujian

### Tahap 0 — Siapkan toolchain

- Tentukan rilis ESP-IDF dan install dengan ESP-IDF Tools Installer.
- Pindahkan/clone project ke path tanpa spasi.
- Verifikasi IDF path, Python environment IDF, Xtensa compiler, CMake, Ninja, OpenOCD, dan `idf.py`.
- Jalankan `idf.py set-target esp32` pada kedua project ketika sudah dibuat; catat versi SDK dan konfigurasi efektif.

### Tahap 1 — Wi-Fi SoftAP–Station tanpa CSI

- Build/flash TX dan RX dengan SSID/channel/security yang sama.
- Verifikasi event SoftAP start, asosiasi Station, DHCP/IP assignment, reconnect setelah disconnect, dan ping/socket sederhana.
- Catat board identifier/revisi dan port serial aktual.

### Tahap 2 — UDP periodik dan urutan paket

- Kirim datagram UDP dengan `tx_packet_seq` dan laju konfigurabel.
- Verifikasi penerimaan, alamat tujuan, sequence gap, sender restart, dan bahwa TX UDP memang menghasilkan frame CSI di RX.
- Mulai laju rendah lalu naikkan bertahap; tentukan cadence final dari hasil terukur.

### Tahap 3 — CSI callback

- Aktifkan `CONFIG_ESP_WIFI_CSI_ENABLED`, gunakan config LLTF baseline, dan register callback.
- Verifikasi callback terhadap traffic dari MAC TX; catat nilai `len`, metadata, `first_word_invalid`, dan timestamp mentah.
- Bandingkan callback count dengan UDP receive/sequence dan cek efek promiscuous mode terhadap koneksi.
- Jangan menetapkan jumlah subcarrier atau bentuk CSI sampai payload asli diparse/diuji secara independen.

### Tahap 4 — Queue dan logger

- Uji copy buffer sebelum callback return, queue occupancy/high-water mark, queue overflow, UART throughput, dan kehilangan baris.
- Bandingkan raw bytes yang diterima dan `csi_raw_hex` hasil capture dengan checker host yang hanya memverifikasi encoding/length.
- Pastikan baris tidak rusak ketika queue penuh atau serial logger lambat; semua drop harus terlihat.

### Tahap 5 — Reproducibility

- Rekam versi IDF, target, sdkconfig, firmware build ID, board, channel, channel width, interval UDP, session ID, kondisi ruangan dan setup TX/RX.
- Jalankan beberapa capture berulang; audit timestamp, sequence, packet/queue drops, dan variasi panjang CSI.
- Baru setelah format aktual tervalidasi, dokumentasikan perubahan `DATA_FORMAT.md` dan implementasikan adapter parser.

## Referensi desain

- [ESP-IDF v5.4 Wi-Fi API untuk ESP32](https://docs.espressif.com/projects/esp-idf/en/v5.4/esp32/api-reference/network/esp_wifi.html)
- [ESP-IDF v5.4 Windows setup dan batasan path](https://docs.espressif.com/projects/esp-idf/en/v5.4/esp32/get-started/windows-setup.html)
- [ESP-IDF v5.4 SoftAP example](https://github.com/espressif/esp-idf/blob/v5.4/examples/wifi/getting_started/softAP/main/softap_example_main.c)
- [ESP-IDF v5.4 UDP socket client example](https://github.com/espressif/esp-idf/blob/v5.4/examples/protocols/sockets/udp_client/main/udp_client.c)
- [Espressif ESP-CSI receiver example](https://github.com/espressif/esp-csi/blob/master/examples/get-started/csi_recv/main/app_main.c)
