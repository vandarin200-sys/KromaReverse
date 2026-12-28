# Remove Tools: pipeline LaMa

## Kontrak model
| Tensor | Bentuk | Isi |
|---|---|---|
| `image` | 1×3×512×512 | RGB, 0..1, piksel yang di-mask bernilai 0 |
| `mask` | 1×1×512×512 | 1 = isi ulang |
| `output` | 1×3×512×512 | 0..255 atau 0..1 (dideteksi otomatis) |

## Mesin inferensi
- `OnnxLamaEngine` memakai **XNNPACK** lebih dulu, lalu CPU biasa bila XNNPACK gagal dibuka.
  NNAPI tetap opsional (toggle pengaturan) dan tidak dipakai secara default.
- Jumlah thread intra-op mengikuti jumlah core perangkat, dibatasi 2–6 (sebelumnya 1–3).
- Satu sesi model disimpan tetap hangat antar-stroke. Model hanya dimuat ulang saat ganti model
  atau ganti setelan NNAPI.
- Bila inferensi gagal di XNNPACK/NNAPI, provider itu dinonaktifkan dan stroke yang sama diulang
  sekali di provider lain, sehingga hasil tidak diam-diam jatuh ke mesin klasik.

## Alur
1. Mask sapuan kuas diperlebar 2–6 px sesuai resolusi (hanya jika LaMa aktif).
2. Tiap komponen mask diproses sendiri. Komponen lain yang belum diisi disembunyikan dari model.
3. Mode **Otomatis** selalu memakai LaMa untuk area gambar bila model `.onnx` terpasang.
   Tanpa model (atau bila LaMa gagal), router `analyzeRegion` memilih mesin Rust/Kontur.
4. `InpaintCore.planWindows`:
   - lubang kecil (≤ 384 px) → satu jendela 512 px;
   - lubang padat dan besar di kedua arah → satu jendela yang diperkecil;
   - lubang tipis/teks lebar → tile 512 px pada skala asli, termasuk bila disapu rapat.
5. Perbedaan warna di tepi dalam lubang dikoreksi dan disebarkan ke dalam (maks. ±32).
6. Hanya piksel di dalam mask yang ditulis.

## Batasan
- Lubang padat yang besar diperkecil ke 512 px, sehingga hasilnya lebih lunak.
- Area teks yang sangat luas tetap butuh beberapa tile (satu inferensi per tile).
- Belum ada deteksi teks otomatis, adapter multi-model, atau model kedua untuk "AI Restore".
- Tes memakai pengganti jaringan yang sederhana; kualitas visual model asli perlu diuji di perangkat.
