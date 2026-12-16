# Kebijakan Keamanan (Security Policy)

## Versi yang Didukung

Pembaruan keamanan saat ini ditujukan untuk branch dan rilis berikut:

| Versi / Branch | Status Dukungan |
| --- | --- |
| `main` | Didukung |
| Rilis terbaru | Didukung |
| Branch pengembangan lain / rilis lama | Tidak didukung |

## Cara Melaporkan Kerentanan

Jika Anda menemukan celah keamanan pada proyek ini, **jangan membuka issue publik**. Gunakan salah satu jalur privat berikut:

1. Fitur **Report a vulnerability** pada tab Security GitHub di:
   https://github.com/NagataRafi/WiFiSENSE/security/advisories/new
2. Jika fitur tersebut tidak tersedia, hubungi pengelola melalui `[KONTAK-MAINTAINER]`.

Sertakan langkah reproduksi, komponen terdampak, dan dampak potensial agar laporan dapat ditindaklanjuti dengan tepat. Kami tidak menjanjikan waktu respons yang pasti karena proyek ini dikelola secara kolaboratif oleh kontributor PBL.

## Cakupan Keamanan

Komponen yang termasuk dalam cakupan kebijakan keamanan ini:

- Aplikasi Android (`mobile/`)
- Skrip jembatan inferensi dan replay (`analysis/scripts/live_bridge.py`)
- Firmware ESP32 TX dan RX (`firmware/`)
- Konfigurasi backend dan policy Supabase (`mobile/supabase/schema.sql`)

### Catatan Konfigurasi & Kredensial

- **Kunci Supabase Publishable vs Secret**: Kunci publishable/anon Supabase pada aplikasi Android memang bersifat publik dan aksesnya dibatasi oleh Row Level Security (RLS) hanya untuk operasi baca (`SELECT`). Sebaliknya, kunci secret (`SUPABASE_SECRET_KEY`) pada skrip laptop **tidak boleh bocor** ke repositori, log, maupun tangkapan layar; jika terjadi kebocoran, segera lakukan rotasi kunci di Supabase Dashboard.
- **Kata Sandi SoftAP Bawaan Firmware**: Kata sandi SoftAP bawaan tercantum secara publik di `firmware/common/include/wifisense_config.h` untuk kebutuhan pengujian awal, sehingga **wajib diganti** sebelum perangkat dijalankan di lingkungan nyata.

## Di Luar Cakupan

- Kinerja, tingkat kesalahan prediksi, atau keterbatasan validasi model machine learning (sebagaimana dicatat pada dokumentasi proyek, model masih **belum tervalidasi** untuk penggunaan produksi).
