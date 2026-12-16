# WiFiSENSE

Aplikasi Android untuk menampilkan jumlah orang di dalam ruangan. Datanya dideteksi oleh
ESP32 berbasis Wi-Fi CSI, lalu disimpan di Supabase.

- **Beranda**: status hunian (realtime), chip `Ruangan Terisi` / `Ruangan Kosong` yang dapat diklik untuk membuka sheet **Detail Ruangan**, kekuatan sinyal, laju data, probabilitas model (`Bukan akurasi`, tampil `-` jika `null`), grafik 7 data terakhir, dan status tampilan `Live` / `Dijeda` / `Offline`.
- **Detail Ruangan (ModalBottomSheet)**:
  - **Jumlah orang**: menampilkan angka eksperimental dan batang probabilitas `0..3` orang jika tersedia, atau keterangan bahwa model saat ini hanya membedakan ada atau tidaknya orang ketika `jumlah_orang` bernilai `null`.
  - **Heatmap sinyal CSI**: 56 subcarrier × 60 kolom pembaruan terakhir digambar langsung dengan Compose `Canvas` (lapisan `Amplitudo` dari `profil_amp` dan `Variasi` dari `profil_var`, skala persentil 5–95 dengan palet biru tua → hijau → kuning, kolom tanpa profil berwarna abu-abu), dilengkapi tombol info (`i`) untuk dialog cara membaca heatmap. Diperbarui dari aliran Realtime setelah memuat 60 baris awal perangkat.
  - **Kualitas sinyal**: status tampilan, laju data, dan RSSI. Jika `Offline` atau belum ada data profil, menampilkan pesan `Belum ada data profil sinyal`.
- **Riwayat**: daftar deteksi per tanggal (default hari ini; bisa juga "Semua"),
  tarik ke bawah untuk refresh.
- **Pengaturan**: status koneksi, toggle notifikasi Realtime/hunian (bawaan aktif, disimpan di `SharedPreferences`), info ESP32, tombol "Tes Koneksi", serta kartu Tentang Aplikasi (versi `1.2.1` / `versionCode 4`, lisensi Apache-2.0, tautan kode sumber, dan penafian validasi model).
- **Notifikasi**: izin `POST_NOTIFICATIONS` diminta sopan di Android 13+; dua channel (`wifisense_connection` dan `wifisense_occupancy`) mengirim notifikasi sekali saat tersambung ke Realtime serta saat transisi ke ruangan terisi dengan cooldown minimal 15 detik (nonaktif pada Mode Demo/Sintetis dan pemuatan riwayat awal).

Aturan:
- Status ruangan diambil dari kolom `occupied` (`Terisi` / `Ada orang` jika `true`, `Kosong` jika `false`).
- Jika `jumlah_orang` bernilai `null`, tampilan menunjukkan status hunian (`Ada orang` / `Kosong`) tanpa angka jumlah orang.
- Status tampilan: `LIVE` (data < 10 detik dan `signal_status = ok`), `DIJEDA` (data < 10 detik dan `signal_status = gap`), `OFFLINE` (data >= 10 detik atau `signal_status = offline`).

## Teknologi

Kotlin, Jetpack Compose + Material 3 (minSdk 26), MVVM sederhana, `AppContainer` manual
(tanpa Hilt), Coroutines + StateFlow, Navigation Compose, `supabase-kt` (Postgrest + Realtime).
Grafik digambar sendiri dengan Canvas.

## Struktur folder

```
app/src/main/java/com/wifisense/app/
├── WiFiSenseApp.kt          # Application, menyimpan AppContainer
├── AppContainer.kt          # dependency manual: pilih Supabase atau Mode Demo
├── MainActivity.kt
├── data/
│   ├── Deteksi.kt           # model + DTO tabel `deteksi`
│   ├── Aturan.kt            # Terisi/Kosong, Online/Offline, format tanggal, filter tanggal
│   ├── DeteksiRepository.kt # interface repository
│   ├── SupabaseRepository.kt
│   └── DemoRepository.kt    # data dummy acak tiap 3 detik
├── notifikasi/              # DeteksiNotificationHelper, PelacakNotifikasi, PreferensiNotifikasi
└── ui/
    ├── UiState.kt           # Memuat / Berhasil / Kosong / Gagal
    ├── theme/Theme.kt
    ├── komponen/            # header, kartu, chip, grafik garis
    ├── detail/              # DetailRuanganSheet, DetailRuanganViewModel, HeatmapCsi (Canvas)
    ├── beranda/             # BerandaScreen + BerandaViewModel
    ├── riwayat/             # RiwayatScreen + RiwayatViewModel
    ├── pengaturan/          # PengaturanScreen + PengaturanViewModel
    └── navigasi/Navigasi.kt # NavHost + bottom navigation
app/src/test/...             # unit test
supabase/schema.sql          # SQL tabel, policy, dan Realtime
esp32/wifisense_uploader/    # contoh sketch ESP32
```

## Setup

1. Buka folder `WiFiSENSE` di Android Studio (JDK 17 atau JBR bawaan Android Studio).
2. Isi `local.properties` di root proyek (file ini tidak ikut git):

   ```properties
   sdk.dir=C\:\\Users\\NAMA\\AppData\\Local\\Android\\Sdk
   SUPABASE_URL=https://PROYEK-ANDA.supabase.co
   SUPABASE_ANON_KEY=ANON-KEY-ANDA
   ```

   **Biarkan `SUPABASE_URL` / `SUPABASE_ANON_KEY` kosong untuk Mode Demo.** Aplikasi tetap
   bisa dicoba tanpa backend dengan data acak 0–3 orang yang diperbarui setiap 3 detik.
   Jika kosong di `local.properties`, nilai juga dibaca dari environment variable dengan nama yang sama.

3. Jalankan aplikasi dari Android Studio, atau lewat terminal:

   ```bash
   ./gradlew assembleDebug          # build APK debug
   ./gradlew installDebug           # pasang ke emulator/HP yang terhubung
   ./gradlew testDebugUnitTest      # unit test
   ./gradlew lint                   # pemeriksaan lint
   ```

## Supabase

Skema di [`supabase/schema.sql`](supabase/schema.sql) sudah diterapkan di proyek Supabase yang baru:

```sql
create table if not exists public.deteksi (
  id bigint generated always as identity primary key,
  created_at timestamptz not null default now(),
  device_id text not null,
  occupied boolean not null,
  jumlah_orang integer check (jumlah_orang between 0 and 3),
  confidence double precision check (confidence between 0 and 100),
  rssi integer,
  rate_hz double precision check (rate_hz >= 0),
  signal_status text not null default 'ok' check (signal_status in ('ok', 'gap', 'offline')),
  model_version text not null,
  mode text not null check (mode in ('replay', 'live', 'synthetic'))
);
create index if not exists deteksi_created_at_idx on public.deteksi (created_at desc);
create index if not exists deteksi_device_created_idx on public.deteksi (device_id, created_at desc);
alter table public.deteksi enable row level security;
drop policy if exists "anon dan authenticated boleh membaca deteksi" on public.deteksi;
create policy "anon dan authenticated boleh membaca deteksi" on public.deteksi for select to anon, authenticated using (true);
revoke insert, update, delete, truncate, references, trigger on public.deteksi from anon, authenticated;
grant select on public.deteksi to anon, authenticated;
grant select, insert, update, delete on public.deteksi to service_role;
do $$ begin
  if not exists (select 1 from pg_publication_tables where pubname = 'supabase_realtime' and schemaname = 'public' and tablename = 'deteksi') then
    alter publication supabase_realtime add table public.deteksi;
  end if;
end $$;
```

> **Catatan keamanan & penulisan data:** Penulisan data ke tabel `public.deteksi` hanya dilakukan lewat skrip laptop menggunakan secret key (`service_role`). Aplikasi Android hanya memiliki akses baca (`SELECT` + Realtime) dengan kunci publishable/anon.
