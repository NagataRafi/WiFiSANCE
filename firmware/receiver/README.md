# Firmware Receiver

Project ESP-IDF RX untuk board ESP32-C6 yang terverifikasi pada COM8
(ESP32-C6, revisi v0.2).

## Akuisisi

- STA tidak melakukan asosiasi; Wi-Fi dikunci pada channel 6 dalam mode
  promiscuous untuk menerima frame data broadcast dari TX tanpa bergantung pada
  DHCP atau event `got_ip`.
- Filter promiscuous mengikutkan frame management, data, dan control agar
  callback diagnostik dapat menghitung frame yang benar-benar berasal dari TX.
  Urutan setup: set channel, set filter, daftarkan promiscuous callback,
  aktifkan promiscuous, daftarkan CSI callback, terapkan konfigurasi CSI,
  lalu enable CSI.
- Filter CSI memakai MAC interface SoftAP TX `20:e7:c8:66:e9:cd` (berbeda dari
  base MAC chip yang dibaca esptool).
- CSI diaktifkan melalui konfigurasi C6 `wifi_csi_config_t`: legacy dan HT20
  diaktifkan; HT40 dan mode HE dinonaktifkan untuk pasangan TX ESP32 klasik.
- Callback hanya memeriksa MAC TX, menyalin metadata dan byte CSI mentah ke
  queue non-blocking, tanpa mencetak atau memproses CSI.
- Queue memuat 64 pointer sampel. Pada cadence target 50 Hz, kapasitas ini
  menampung sekitar 1,28 detik antrean untuk menyerap jeda sementara logger;
  ini adalah ukuran desain, bukan hasil pengukuran.
- Batas aplikasi 1024 byte per sampel adalah batas keselamatan buffer, bukan
  klaim panjang CSI maksimum hardware. Sampel lebih besar dihitung sebagai
  `oversize` dan `dropped`, tidak dipotong.
- Logger USB/UART berjalan pada 921600 baud. Panjang CSI adalah nilai runtime
  `wifi_csi_info_t.len`; nilai `csi_i` mempertahankan byte bertanda aslinya.
  Tidak ada konversi amplitude/phase, filtering, normalisasi, atau pemetaan
  subcarrier/I-Q.
- Baris data berisi timestamp sejak boot, counter sampel dan firmware, RSSI,
  panjang aktual, flag invalid, channel, MAC sumber, lalu nilai CSI. `#META`
  dan `#EVENT` adalah baris status terpisah. `#DIAG` mencatat paling banyak
  20 callback CSI pertama untuk verifikasi awal.
- META satu detik mencatat laju management, beacon, data, dan control dari MAC
  TX serta rate/format PHY terakhir yang dilaporkan rx control.

## Verifikasi hardware

Pada 2026-12-06, capture serial 60 detik menghasilkan 3.000 baris CSI dari
MAC TX `20:e7:c8:66:e9:cd`, dengan `csi_len=128` byte. Bin per detik yang
terukur berkisar 23-50 baris; firmware melaporkan `dropped=0`, dan tidak ada
fault/reset yang terlihat pada log. META terakhir menunjukkan
`callbacks=5498`, `mac_pass=5491`, dan `serial_sent=5491` (counter kumulatif
sejak boot). Konfigurasi TX rate 6 Mbps; diagnostik RX melaporkan `rate=11`,
`cur_bb_format=1` (11G), `rx_channel_estimate_info_vld=1`, dan
`rx_state=0`.

## Build

Aktifkan ESP-IDF v6.1.1 di PowerShell:

```powershell
. "C:\Espressif\tools\Microsoft.v6.1.1.PowerShell_profile.ps1"
```

Target project adalah `esp32c6`. Jalankan `idf.py set-target esp32c6` hanya
bila project belum memiliki `sdkconfig`, lalu `idf.py build`. Tidak ada
langkah flash dalam instruksi ini.

## Capture host

Instal dependency yang tercantum di `analysis/requirements.txt` secara manual
sesuai persetujuan tim, lalu jalankan dari root repository:

```powershell
python analysis/scripts/capture_csi.py --port COM8 --occupancy 0 --motion-state tidak_ada
```

Script meminta konfirmasi ulang okupansi dan menyimpan sesi ke
`data/dataset_v2/<N> orang/capture_<timestamp>`. Panjang CSI per paket dapat
bervariasi; header CSV memakai panjang maksimum yang benar-benar tertangkap dan
kolom yang tidak ada pada baris lebih pendek dibiarkan kosong.
