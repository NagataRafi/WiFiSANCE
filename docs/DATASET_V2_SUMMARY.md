# Ringkasan Audit `data/dataset_v2`

Audit terhadap 24 sesi pada `data/dataset_v2` (format `csi_data.csv` + `capture_metadata.json`). Label jumlah orang (`occupancy_folder`) dan status gerak (`motion_folder`) diturunkan **hanya** dari nama folder induk, lalu dibandingkan dengan `capture_metadata.json`.

Seluruh 24 file `csi_data.csv` tidak memuat baris `META` maupun `EVENT` (0 baris non-data), memiliki `csi_len` seragam `128`, 0 nilai kosong (`NaN`), 0 duplikat `timestamp_ms`, dan 16 kolom CSI yang selalu bernilai nol di setiap sesi (`csi_0`–`csi_7`, `csi_64`–`csi_65`, `csi_122`–`csi_127`). Perangkat keras dan konfigurasi seragam di seluruh sesi: RX `ESP32-C6`, TX `ESP32-D0WD-V3`, `esp_idf_version` `v6.1.1`, dan `channel` `6`.

Detail per sesi tersedia di [`data/dataset_v2_manifest.csv`](../data/dataset_v2_manifest.csv).

---

## a. Jumlah Sesi per Kombinasi Label dan Gerak

| `label_folder` | `occupancy_folder` | `motion_folder` | Jumlah Sesi |
| :--- | :---: | :---: | :---: |
| `0 orang` | 0 | `kosong` | 6 |
| `1 orang` | 1 | `diam` | 3 |
| `1 orang bergerak` | 1 | `bergerak` | 3 |
| `2 orang` | 2 | `diam` | 3 |
| `2 orang bergerak` | 2 | `bergerak` | 3 |
| `3 orang` | 3 | `diam` | 3 |
| `3 orang bergerak` | 3 | `bergerak` | 3 |
| **Total** | | | **24** |

Catatan: jika dikelompokkan hanya berdasarkan jumlah orang (`0`, `1`, `2`, `3`), masing-masing memiliki 6 sesi; namun untuk kombinasi label jumlah orang + status gerak, hanya `0 orang` yang memiliki 6 sesi, sedangkan 6 kombinasi lainnya masing-masing memiliki 3 sesi.

---

## b. Perbandingan dengan Target Protokol

| Kriteria Protokol | Target | Hasil Audit | Status |
| :--- | :--- | :--- | :--- |
| Minimal sesi per kelas | $\ge 6$ sesi per kelas | Hanya `0 orang` (6 sesi); 6 kombinasi label+gerak lainnya masing-masing 3 sesi | **Gagal** (6 dari 7 kelas < 6) |
| Minimal durasi per sesi | $\ge 3$ menit ($180{,}0$ detik) | Dari `timestamp_ms`: 12/24 sesi $\ge 180{,}0$ s; 12/24 sesi $< 180{,}0$ s (10 sesi di rentang $179{,}872$–$179{,}994$ s, dan 2 sesi jauh di bawah 180 s: `178.593` s dan `173.914` s). Pada `capture_metadata.json`, seluruh 24 sesi memiliki `duration_actual_s` $\ge 180{,}265$ s. | **Gagal** (12 sesi $< 180{,}0$ s menurut `timestamp_ms`) |
| Rate efektif minimum | $> 20$ Hz | 21/24 sesi $> 20$ Hz; 3/24 sesi $\le 20$ Hz | **Gagal** (3 sesi $\le 20$ Hz) |
| Target teknis rate efektif | $\ge 45$ Hz | 18/24 sesi $\ge 45$ Hz; 6/24 sesi $< 45$ Hz | **Gagal** (6 sesi $< 45$ Hz) |
| Interval p95 | $< 100$ ms | 22/24 sesi $< 100$ ms; 2/24 sesi $\ge 100$ ms | **Gagal** (2 sesi $\ge 100$ ms) |
| Gap di atas 500 ms | $0$ gap (`gaps_gt_500 == 0`) | 16/24 sesi memiliki 0 gap $> 500$ ms; 8/24 sesi memiliki $\ge 1$ gap $> 500$ ms | **Gagal** (8 sesi memiliki gap $> 500$ ms) |
| Disconnect | $0$ (`disconnect_count == 0`) | 24/24 sesi memiliki `disconnect_count = 0` (`disconnect_events = []`) | **Lulus** (24/24 sesi) |

Ringkasan kelulusan per sesi:
- Lulus **semua** kriteria per sesi secara ketat (`duration_s >= 180.0`, `effective_hz > 20`, `interval_p95_ms < 100`, `gaps_gt_500 == 0`, `disconnect_count == 0`): **10 dari 24 sesi**.
- Lulus kriteria kualitas sinyal & target teknis (`effective_hz >= 45`, `interval_p95_ms < 100`, `gaps_gt_500 == 0`, `disconnect_count == 0`, tanpa memperhitungkan selisih pembulatan `179.99` s terhadap `180.0` s): **16 dari 24 sesi**.

---

## c. Daftar Sesi yang Gagal Tiap Kriteria

### 1. Minimal 6 sesi per kelas (kombinasi label + gerak)
- `1 orang`: 3 sesi (kurang 3)
- `1 orang bergerak`: 3 sesi (kurang 3)
- `2 orang`: 3 sesi (kurang 3)
- `2 orang bergerak`: 3 sesi (kurang 3)
- `3 orang`: 3 sesi (kurang 3)
- `3 orang bergerak`: 3 sesi (kurang 3)

### 2. Minimal 3 menit ($180{,}0$ detik) berdasarkan `timestamp_ms`
- `capture_20261207_133422` (`0 orang`): `duration_s = 179.992` s (`duration_actual_s` metadata: `180.437` s)
- `capture_20261207_134455` (`0 orang`): `duration_s = 179.992` s (`duration_actual_s` metadata: `180.719` s)
- `capture_20261207_134814` (`0 orang`): `duration_s = 179.994` s (`duration_actual_s` metadata: `180.500` s)
- `capture_20261207_140110` (`1 orang`): `duration_s = 179.892` s (`duration_actual_s` metadata: `180.890` s)
- `capture_20261207_141034` (`1 orang`): `duration_s = 178.593` s (`duration_actual_s` metadata: `180.703` s)
- `capture_20261207_141609` (`1 orang`): `duration_s = 179.992` s (`duration_actual_s` metadata: `180.890` s)
- `capture_20261207_150526` (`2 orang`): `duration_s = 179.993` s (`duration_actual_s` metadata: `180.360` s)
- `capture_20261207_152028` (`2 orang bergerak`): `duration_s = 179.991` s (`duration_actual_s` metadata: `180.453` s)
- `capture_20261207_153052` (`3 orang`): `duration_s = 179.872` s (`duration_actual_s` metadata: `180.515` s)
- `capture_20261207_154037` (`3 orang`): `duration_s = 173.914` s (`duration_actual_s` metadata: `180.360` s)
- `capture_20261207_154434` (`3 orang bergerak`): `duration_s = 179.990` s (`duration_actual_s` metadata: `180.484` s)
- `capture_20261207_155202` (`3 orang bergerak`): `duration_s = 179.993` s (`duration_actual_s` metadata: `180.500` s)

### 3. Rate efektif $\le 20$ Hz (gagal batas minimum)
- `capture_20261207_141034` (`1 orang`): `effective_hz = 5.846` Hz (`rows = 1045`)
- `capture_20261207_153423` (`3 orang`): `effective_hz = 11.416` Hz (`rows = 2056`)
- `capture_20261207_154037` (`3 orang`): `effective_hz = 5.991` Hz (`rows = 1043`)

### 4. Rate efektif $< 45$ Hz (gagal target teknis, mencakup 3 sesi di atas)
- `capture_20261207_140110` (`1 orang`): `effective_hz = 31.113` Hz (`rows = 5598`)
- `capture_20261207_141034` (`1 orang`): `effective_hz = 5.846` Hz (`rows = 1045`)
- `capture_20261207_141609` (`1 orang`): `effective_hz = 24.679` Hz (`rows = 4443`)
- `capture_20261207_153052` (`3 orang`): `effective_hz = 24.523` Hz (`rows = 4412`)
- `capture_20261207_153423` (`3 orang`): `effective_hz = 11.416` Hz (`rows = 2056`)
- `capture_20261207_154037` (`3 orang`): `effective_hz = 5.991` Hz (`rows = 1043`)

### 5. Interval p95 $\ge 100$ ms
- `capture_20261207_141034` (`1 orang`): `interval_p95_ms = 280.0` ms
- `capture_20261207_153423` (`3 orang`): `interval_p95_ms = 195.2` ms

### 6. Gap di atas 500 ms (`gaps_gt_500 > 0`)
- `capture_20261207_140110` (`1 orang`): `gaps_gt_500 = 20`, `interval_max_ms = 10900.0` ms
- `capture_20261207_141034` (`1 orang`): `gaps_gt_500 = 35`, `interval_max_ms = 43278.0` ms
- `capture_20261207_141609` (`1 orang`): `gaps_gt_500 = 24`, `interval_max_ms = 12039.0` ms
- `capture_20261207_143138` (`1 orang bergerak`): `gaps_gt_500 = 4`, `interval_max_ms = 780.0` ms
- `capture_20261207_152028` (`2 orang bergerak`): `gaps_gt_500 = 1`, `interval_max_ms = 747.0` ms
- `capture_20261207_153052` (`3 orang`): `gaps_gt_500 = 28`, `interval_max_ms = 8475.0` ms
- `capture_20261207_153423` (`3 orang`): `gaps_gt_500 = 50`, `interval_max_ms = 28038.0` ms
- `capture_20261207_154037` (`3 orang`): `gaps_gt_500 = 12`, `interval_max_ms = 123155.0` ms

### 7. Disconnect (`disconnect_count > 0`)
- Tidak ada sesi yang gagal (0 sesi).

---

## d. Urutan Label Menurut Waktu Capture

Urutan `occupancy_folder` berdasarkan `capture_id` (kronologis dari `13:30:30` hingga `15:52:02`):

```text
0,0,0,0,0,0,1,1,1,1,1,1,2,2,2,2,2,2,3,3,3,3,3,3
```

Urutan lengkap (`label_folder`):
`0 orang` (×6) → `1 orang` (×3) → `1 orang bergerak` (×3) → `2 orang` (×3) → `2 orang bergerak` (×3) → `3 orang` (×3) → `3 orang bergerak` (×3).

Pengambilan data dilakukan secara **berurutan (blocked)** per kelas, **tidak diselingi (non-interleaved)**.

---

## e. Selisih Label Folder dan Metadata

- **Jumlah orang (`occupancy_folder` vs `occupancy_count`)**: Cocok 100% di seluruh 24 sesi (0 selisih).
- **Status gerak (`motion_folder` vs `motion_state`)**:
  - Ditemukan **3 sesi** dengan selisih status gerak pada folder `2 orang bergerak`:
    - `capture_20261207_151649`: folder `2 orang bergerak` (`motion_folder = bergerak`), metadata `motion_state = "diam"`
    - `capture_20261207_152028`: folder `2 orang bergerak` (`motion_folder = bergerak`), metadata `motion_state = "diam"`
    - `capture_20261207_152609`: folder `2 orang bergerak` (`motion_folder = bergerak`), metadata `motion_state = "diam"`
  - Pada folder `0 orang`, `motion_folder` dikodekan sebagai `kosong`, sedangkan metadata mencatat `motion_state = "tidak_ada"` (konsisten secara semantik, bukan selisih).

---

## f. Keterbatasan

1. **Pengambilan data tidak diselingi (non-interleaved)**: Seluruh sesi direkam berurutan dari kelas `0` hingga `3` dalam rentang ~2 jam 22 menit (`13:30`–`15:52`), sehingga perubahan kondisi lingkungan/kanal WiFi seiring waktu berpotensi berkorelasi dengan label kelas (risiko *confounding* waktu).
2. **Jumlah sesi per kombinasi kelas masih kurang**: Setiap kombinasi kelas jumlah orang + gerak (selain `0 orang`) hanya memiliki 3 sesi, di bawah target protokol minimal 6 sesi per kelas.
3. **Degradasi laju paket parah pada kelas diam tertentu**: Seluruh 3 sesi `1 orang` (diam) dan seluruh 3 sesi `3 orang` (diam) gagal memenuhi target teknis 45 Hz dan memiliki puluhan gap $> 500$ ms (dengan `interval_max_ms` mencapai `43278` ms pada `capture_20261207_141034` dan `123155` ms pada `capture_20261207_154037`), meskipun `disconnect_count = 0`.
4. **Selisih label gerak pada `2 orang bergerak`**: Metadata `motion_state` tercatat `"diam"` pada ketiga sesi `2 orang bergerak`, sehingga jika pipeline downstream membaca metadata alih-alih nama folder, label gerak akan keliru.
5. **Selisih definisi durasi**: Durasi dari selisih `timestamp_ms` awal-akhir pada 10 sesi bernilai `179.872`–`179.994` s (sedikit di bawah `180.0` s meskipun `duration_actual_s` pada metadata $> 180.26$ s), dan 2 sesi (`capture_20261207_141034` dan `capture_20261207_154037`) memiliki jeda panjang sehingga durasi paket efektifnya hanya `178.593` s dan `173.914` s.
6. **Sifat nilai CSI tidak ditafsirkan**: 128 kolom `csi_0`–`csi_127` dicatat apa adanya sesuai `capture_metadata.json` (`raw_signed_int8_bytes`) tanpa menafsirkan pemetaan I/Q atau subkarier.
