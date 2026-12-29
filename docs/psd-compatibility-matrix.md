# PSD/PSB Compatibility Matrix — KromaReverse

Status per fitur setelah implementasi bertahap. Label: Fully supported, Partially supported, Preserved but not editable, Rasterized fallback, Unsupported.

| Fitur | Import | Export | Status |
|---|---|---|---|
| PSD header (v1) | Ya | Ya | Fully supported |
| PSB header (v2) | Ya | Belum | Partially supported |
| RGB / RGBA | Ya | Ya | Fully supported |
| Grayscale | Emulasi sRGB | Emulasi sRGB | Partially supported |
| 8-bit per channel | Ya | Ya | Fully supported |
| 16/32-bit per channel | Dikonversi ke 8-bit | Belum | Partially supported |
| Layer name (Unicode, luni) | Ya | Ya | Fully supported |
| Layer order / hierarchy / groups | Ya | Ya | Fully supported |
| Layer visibility / opacity / fill | Ya | Ya | Fully supported |
| Blend modes (catalog) | Ya | Ya | Fully supported |
| Clipping / alpha lock / lock | Ya | Ya | Fully supported |
| Layer mask (user mask) | Ya | Ya | Fully supported |
| Vector mask | Belum | Belum | Unsupported |
| Layer effects (lfx2) | Ya | Ya | Partially supported |
| Solid color fill (SoCo) | Ya | Ya | Fully supported |
| Gradient fill (GdFl) | Ya | Ya | Fully supported |
| Adjustment layers | Kind saja | Kind saja | Preserved but not editable |
| Smart Objects | Preview cache | Preview cache | Rasterized fallback |
| Editable text layer (KromaReverse KrTx) | Ya | Ya | Partially supported (styled span belum disimpan) |
| Editable text layer (Photoshop TySh) | Teks, font, ukuran, warna, alignment, tracking, leading, posisi, rotasi, skala | TySh + EngineData minimal | Partially supported, belum diuji di Photoshop |
| Mixed character formatting | Format pertama saja, dengan peringatan | Belum | Unsupported |
| Text box / point text distinction | Belum | Belum | Partially supported |
| Font mapping / missing font notice | Peringatan dan nama asli disimpan | Nama asli ditulis ulang | Partially supported (belum ada pencocokan font) |
| Unicode / multibahasa | Ya (luni, Txt) | Ya (luni, Txt) | Partially supported |
| Transparency (alpha) | Ya | Ya (white-matte composite) | Fully supported |
| Masks offset / density / inversion | Ya | Ya | Partially supported |
| Round-trip (export lalu re-import) | Ya | Ya | Partially supported |
| Rust sebagai engine utama PSD | Decode channel plane + header | PackBits encode | Partially supported |

Catatan: Status "Fully supported" berarti lulus uji round-trip di KromaReverse, bukan verifikasi di Adobe Photoshop. Verifikasi Photoshop belum dilakukan.