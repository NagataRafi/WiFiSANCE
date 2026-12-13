# Tests Module

Folder ini digunakan untuk menyimpan pengujian unit, integrasi, dan end-to-end.

## Fokus awal

- pengujian parsing CSI;
- pengujian preprocessing dan algoritma DSP;
- pengujian model baseline;
- pengujian backend dan konektivitas end-to-end.

## Status

Tes parser CSI capture dan statistik interval ada di `test_capture_csi.py`.
Jalankan seluruh suite dari root repository dengan:

```powershell
python -m unittest
```

Tes parser sample ESP32 yang sudah ada memerlukan `pandas` dari
`analysis/requirements.txt`; environment yang belum memiliki dependency tersebut
akan melaporkan error import untuk modul itu.
