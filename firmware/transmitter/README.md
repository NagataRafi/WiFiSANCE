# Firmware Transmitter

Project ESP-IDF TX untuk board ESP32 klasik yang terverifikasi pada COM9
(ESP32-D0WD-V3, revisi 3.1).

## Konfigurasi

- SoftAP memakai SSID/password lab pada `firmware/common/include/wifisense_config.h`;
  kredensial ini khusus jaringan uji WiFiSENSE, bukan jaringan pribadi.
- Channel 6, bandwidth HT20, dan Wi-Fi power save dinonaktifkan.
- Frame data non-QoS 802.11 broadcast dikirim setiap 20 ms dengan rate PHY tetap
  6 Mbps melalui `esp_wifi_80211_tx(WIFI_IF_AP, ...)`. Header memakai DA
  broadcast, SA/BSSID dari MAC interface SoftAP, ToDS=0, dan FromDS=1.
- UDP broadcast lama dinonaktifkan agar tidak bercampur dengan frame uji.
- Counter hasil pemanggilan API sukses/gagal dan return terakhir diringkas
  setiap 10 detik; event station memuat MAC dan AID/alasan disconnect.

Rate 50 frame/detik adalah cadence yang dikonfigurasi, bukan hasil pengukuran
CSI. Keberhasilan API TX tidak membuktikan frame berhasil diterima RX; verifikasi
dilakukan dari counter promiscuous dan CSI di receiver. Pengujian 2026-12-06
mencatat 501 frame diterima API TX dan 0 gagal dalam interval 10 detik
(50,01/s, `last_ret=ESP_OK`); RX menangkap frame dan menghasilkan CSI.

## Build

Aktifkan ESP-IDF v6.1.1 di PowerShell:

```powershell
. "C:\Espressif\tools\Microsoft.v6.1.1.PowerShell_profile.ps1"
```

Project ini menggunakan target `esp32`. Jalankan `idf.py set-target esp32`
hanya bila project belum memiliki `sdkconfig`, lalu `idf.py build`. Tidak ada
langkah flash dalam instruksi ini.
