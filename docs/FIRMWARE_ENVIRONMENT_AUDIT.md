# ESP32 Firmware Environment Audit

**Tanggal audit:** 2026-11-19
**Cakupan:** pemeriksaan read-only. Tidak ada firmware yang dibuat/diubah, toolchain/dependency yang dipasang, dataset/notebook/model yang diubah, atau perangkat yang diflash.

## Ringkasan

Repository belum memiliki framework atau build project firmware aktif. ESP-IDF adalah rekomendasi untuk tahap implementasi karena native API Wi-Fi/CSI dan FreeRTOS tersedia langsung. API CSI yang diminta didokumentasikan untuk target klasik `esp32`, tetapi belum dikompilasi atau diuji pada board WiFiSENSE.

**Penghambat sebelum build pertama:** lokasi repository saat ini adalah `G:\My Drive\github\projects\WiFiSANSE`. Panduan Windows ESP-IDF v5.4 menyatakan build ESP-IDF tidak mendukung spasi pada path project. Panduan tersebut juga melarang spasi/parentheses di path Python atau ESP-IDF dan membatasi panjang path instalasi ESP-IDF/tools hingga 90 karakter. Karena itu project perlu tersedia pada path tanpa spasi sebelum build, misalnya clone/worktree di `G:\esp\WiFiSANSE`. Audit ini tidak memindahkan repository.

## Kondisi repository dan lingkungan

Pemeriksaan lokal pada repository menunjukkan:

| Pemeriksaan | Hasil |
|---|---|
| Folder firmware | Hanya `firmware/transmitter/README.md` dan `firmware/receiver/README.md` |
| Status firmware saat ini | Kedua README menyatakan belum ada firmware aktif |
| ESP-IDF project/CMake | Tidak ditemukan `CMakeLists.txt`, `sdkconfig`, `sdkconfig.defaults`, atau `idf_component.yml` di area firmware |
| Arduino | Tidak ditemukan sketch `.ino` atau konfigurasi Arduino |
| PlatformIO | Tidak ditemukan `platformio.ini`; perintah `pio`/`platformio` tidak tersedia |
| `idf.py` | Tidak tersedia lewat `PATH`; `IDF_PATH`, `IDF_TOOLS_PATH`, `IDF_PYTHON_ENV_PATH`, dan `IDF_TARGET` tidak diset |
| Toolchain ESP32 | `xtensa-esp32-elf-gcc` dan `xtensa-esp32-elf-g++` tidak tersedia |
| Build/flash utilities | `cmake`, `ninja`, `openocd`, `esptool.py`, dan `idf_monitor.py` tidak tersedia lewat `PATH` |
| Lokasi ESP-IDF umum | Tidak ditemukan di `C:\Espressif`, `%USERPROFILE%\.espressif`, `%USERPROFILE%\esp`, atau lokasi umum lain yang diperiksa |
| Python sistem | Python 3.14.7 aktif; Python 3.12.14 juga terdaftar pada Python Launcher |
| Python `.venv` project | Python 3.14.7, `system-site-packages=true`; ini adalah environment analisis, bukan environment ESP-IDF |
| Versi ESP-IDF/toolchain terpasang | Tidak ada yang dapat diverifikasi |

Karena board fisik tidak terhubung/diperiksa selama audit, model modul, revisi silicon, flash, antenna, dan identitas chip aktual tetap berdasarkan informasi pengguna dan **belum diverifikasi pada perangkat**.

## Target chip

Board yang dinyatakan pengguna adalah ESP32 DevKit V1 dengan ESP32-WROOM-32. Target ESP-IDF yang sesuai untuk ESP32 klasik adalah **`esp32`**, bukan `esp32s3`. Chip ESP32 klasik menggunakan Xtensa LX6; toolchain yang diharapkan dari instalasi IDF untuk target ini adalah `xtensa-esp32-elf`.

Target ini sesuai dengan dokumentasi ESP-IDF yang diarahkan ke API `esp32` dan dengan cabang konfigurasi klasik dalam contoh CSI Espressif. Penetapan target aktual baru dapat diverifikasi saat SDK dikonfigurasi dengan `idf.py set-target esp32` dan board dihubungkan.

## API CSI

Pemeriksaan referensi dilakukan terhadap ESP-IDF v5.4 ESP32 Wi-Fi API/header dan contoh resmi `espressif/esp-csi`.

| API | Hasil verifikasi referensi |
|---|---|
| `esp_wifi_set_csi_rx_cb(wifi_csi_cb_t cb, void *ctx)` | Ada di `esp_wifi.h`; callback menerima `wifi_csi_info_t *` setiap data CSI diterima |
| `esp_wifi_set_csi_config(const wifi_csi_config_t *config)` | Ada di `esp_wifi.h`; konfigurasi CSI |
| `esp_wifi_set_csi(bool en)` | Ada di `esp_wifi.h`; mengaktifkan atau menonaktifkan CSI |

Dokumentasi API berada di referensi ESP32, dan header v5.4 mendeklarasikan fungsi-fungsi tersebut. API ini juga digunakan oleh contoh CSI resmi. Ini memverifikasi ketersediaan pada tingkat dokumentasi/header untuk framework tersebut, **bukan** hasil compile di workstation ini atau bukti hasil pengambilan CSI dari unit ESP32 tertentu.

Hal implementasi yang harus dipatuhi:

- Contoh ESP-CSI mengaktifkan `CONFIG_ESP_WIFI_CSI_ENABLED=y` dalam `sdkconfig.defaults`; konfigurasi build ini harus dipastikan aktif.
- CSI harus dikonfigurasi dan di-enable setelah Wi-Fi driver start sesuai urutan yang didukung oleh versi IDF terpilih. Contoh ESP-CSI juga mengaktifkan promiscuous mode sebelum konfigurasi CSI. Interaksi mode tersebut dengan asosiasi SoftAP–Station harus diuji pada target IDF dan topologi proyek.
- Dokumentasi header menyatakan buffer yang ditunjuk `wifi_csi_info_t` akan dibebaskan setelah callback kembali. Buffer CSI harus disalin ke storage milik aplikasi sebelum callback selesai.
- Callback tidak boleh mencetak CSV, melakukan socket/file I/O, menunggu queue, atau menjalankan pemrosesan berat. Gunakan copy minimal dan queue/ring buffer terbatas; catat overflow/drop.
- Nilai `len`, isi payload, dan layout CSI harus dicatat sebagai data aktual. Jangan menetapkan jumlah subcarrier, bentuk pasangan I/Q, atau panjang CSI berdasarkan WiCount atau board lain.

## Konfigurasi LLTF pada ESP32 klasik

Cabang non-C5/C6 dalam contoh resmi `esp-csi/examples/get-started/csi_recv/main/app_main.c` memakai konfigurasi klasik berikut:

```c
wifi_csi_config_t csi_config = {
    .lltf_en           = true,
    .htltf_en          = true,
    .stbc_htltf2_en    = true,
    .ltf_merge_en      = true,
    .channel_filter_en = true,
    .manu_scale        = false,
    .shift             = false,
};
```

Ini adalah konfigurasi CSI awal yang masuk akal untuk direproduksi dari contoh klasik: LLTF aktif bersama HT-LTF/STBC sesuai contoh, dengan merge/filter aktif dan scaling manual tidak dipakai. **Ini bukan konfigurasi LLTF-only** dan bukan jaminan panjang output yang tetap. Bila eksperimen membutuhkan LLTF-only, ubah/isolasi flag HT-LTF secara eksplisit setelah baseline dapat direproduksi, lalu validasi hasil dan `len` pada perangkat asli.

Nilai contoh tersebut adalah bukti konfigurasi referensi, bukan bukti board WiFiSENSE telah mengeluarkan payload dengan panjang atau format tertentu.

## Rekomendasi framework

**Rekomendasi: ESP-IDF native, dengan project CMake terpisah untuk TX dan RX.**

Alasan:

- Wi-Fi CSI API resmi, konfigurasi Kconfig, event loop, socket UDP, dan FreeRTOS queue terintegrasi langsung.
- Mudah menetapkan target eksplisit `esp32`, versi SDK, serta `CONFIG_ESP_WIFI_CSI_ENABLED`.
- Contoh CSI official menggunakan ESP-IDF dan mencakup receiver, sender, callback, serta konfigurasi classic CSI.
- Tidak ada Arduino atau PlatformIO project di repository yang perlu dipertahankan.

Rekomendasi awal untuk implementasi adalah memasang dan **mem-pin satu rilis ESP-IDF yang sama** pada kedua project; ESP-IDF 5.5.0 merupakan titik awal praktis karena `sdkconfig.defaults` contoh receiver ESP-CSI saat audit menyebut konfigurasi dibuat dengan 5.5.0. Versi ini tidak diuji di workstation ini. Versi final harus dicatat dan build diverifikasi untuk target `esp32` sebelum firmware dianggap siap. Gunakan ESP-IDF Tools Installer/environment resmi yang menyediakan Python, compiler, CMake, Ninja, OpenOCD, dan script export; jangan mengasumsikan Python project `.venv` 3.14 kompatibel dengan versi IDF yang dipilih.

Tidak direkomendasikan memulai firmware ini sebagai Arduino-only. PlatformIO dapat menjadi opsi IDE/build front-end, tetapi tidak memberi keuntungan yang diperlukan untuk CSI dibanding IDF native dan belum terpasang/terkonfigurasi di repository.

## Risiko dan tindak lanjut

1. Workspace path berisi spasi; pindahkan/clone ke path tanpa spasi sebelum build ESP-IDF.
2. Instalasi dan versi ESP-IDF/toolchain belum ada atau belum terdeteksi.
3. API CSI belum dikompilasi terhadap versi IDF yang dipilih maupun diuji pada board.
4. Panjang/layout payload CSI, metadata RX, laju paket aktual, dan CSI capture saat station terasosiasi belum diukur pada hardware.
5. Paket UDP periodik dan serial logging dapat menyebabkan packet loss, queue overflow, atau mengubah pola trafik; diperlukan pencacah sequence dan pengukuran drop.
6. Pilihan channel, security, IP/DHCP, interval UDP, ukuran queue, dan laju serial masih perlu dikonfigurasi serta diuji; jangan mengunci nilainya dari dataset eksternal.

## Referensi

- [ESP-IDF v5.4 — Wi-Fi API untuk ESP32](https://docs.espressif.com/projects/esp-idf/en/v5.4/esp32/api-reference/network/esp_wifi.html)
- [ESP-IDF v5.4 — header `esp_wifi.h`](https://github.com/espressif/esp-idf/blob/v5.4/components/esp_wifi/include/esp_wifi.h)
- [ESP-IDF v5.4 — Windows toolchain setup](https://docs.espressif.com/projects/esp-idf/en/v5.4/esp32/get-started/windows-setup.html)
- [ESP-IDF v5.4 — ESP32 getting started](https://docs.espressif.com/projects/esp-idf/en/v5.4/esp32/get-started/index.html)
- [ESP-IDF v5.4 — SoftAP example](https://github.com/espressif/esp-idf/blob/v5.4/examples/wifi/getting_started/softAP/main/softap_example_main.c)
- [Espressif `esp-csi` repository](https://github.com/espressif/esp-csi)
- [`csi_recv` example source](https://github.com/espressif/esp-csi/blob/master/examples/get-started/csi_recv/main/app_main.c)
- [`csi_recv` sdkconfig defaults](https://github.com/espressif/esp-csi/blob/master/examples/get-started/csi_recv/sdkconfig.defaults)
- [ESP-IDF v5.4 UDP socket client example](https://github.com/espressif/esp-idf/blob/v5.4/examples/protocols/sockets/udp_client/main/udp_client.c)

Contoh `esp-csi` di branch `master` dapat berubah; saat implementasi, catat commit atau tag yang benar-benar dijadikan referensi.

## Update verifikasi lokal — 2026-12-03

ESP-IDF v6.1.1 berhasil diaktifkan melalui
`C:\Espressif\tools\Microsoft.v6.1.1.PowerShell_profile.ps1`; `idf.py --version`
melaporkan `ESP-IDF v6.1.1`. Pembacaan read-only dengan `python -m esptool
--port COM9 chip_id` mengidentifikasi TX sebagai ESP32-D0WD-V3 revisi 3.1,
MAC `20:e7:c8:66:e9:cc`. Perintah yang sama pada COM8 mengidentifikasi RX
sebagai ESP32-C6 revisi v0.2, MAC `20:6e:f1:ff:fe:09:2e:fc`. Tidak ada firmware
yang diflash atau dihapus.

Kedua target chip sudah diketahui. Definisi CSI pada header v6.1.1 telah
diperiksa untuk ESP32 klasik dan ESP32-C6. Project TX dan RX berhasil
dikompilasi untuk target masing-masing; panjang CSI runtime dan laju capture
belum diukur karena firmware tidak diflash.
