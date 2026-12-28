# Remove Tools: pipeline LaMa

## Kontrak model
| Tensor | Bentuk | Isi |
|---|---|---|
| `image` | 1×3×512×512 | RGB, 0..1, piksel yang di-mask bernilai 0 |
| `mask` | 1×1×512×512 | 1 = isi ulang |
| `output` | 1×3×512×512 | 0..255 atau 0..1 (dideteksi otomatis) |

## Alur
1. Mask sapuan kuas diperlebar 2–6 px sesuai resolusi (hanya jika LaMa aktif).
2. Tiap komponen mask diproses sendiri. Komponen lain yang belum diisi disembunyikan dari model.
3. `InpaintCore.planWindows`: lubang kecil = satu jendela 512 px; teks lebar = tile 512 px berurutan;
   lubang padat besar = satu jendela yang diperkecil.
4. Perbedaan warna di tepi dalam lubang dikoreksi dan disebarkan ke dalam (maks. ±32).
5. Hanya piksel di dalam mask yang ditulis.

## Batasan
- Lubang padat yang besar diperkecil ke 512 px, sehingga hasilnya lebih lunak.
- Belum ada deteksi teks otomatis, adapter multi-model, atau model kedua untuk "AI Restore".
- Tes memakai pengganti jaringan yang sederhana; kualitas visual model asli perlu diuji di perangkat.
