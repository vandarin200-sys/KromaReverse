# Remove Tools: pipeline LaMa dan mesin Rust offline

## Kontrak model LaMa
| Tensor | Bentuk | Isi |
|---|---|---|
| `image` | 1×3×512×512 | RGB, 0..1, piksel yang di-mask bernilai 0 |
| `mask` | 1×1×512×512 | 1 = isi ulang |
| `output` | 1×3×512×512 | 0..255 atau 0..1 (dideteksi otomatis) |

## Mesin inferensi
- `OnnxLamaEngine` memakai **XNNPACK** lebih dulu, lalu CPU biasa bila XNNPACK gagal dibuka.
  NNAPI tetap opsional (toggle pengaturan) dan tidak dipakai secara default.
- Jumlah thread intra-op mengikuti jumlah core perangkat, dibatasi 2–6.
- Satu sesi model disimpan tetap hangat antar-stroke. Model hanya dimuat ulang saat ganti model
  atau ganti setelan NNAPI.
- Bila inferensi gagal di XNNPACK/NNAPI, provider itu dinonaktifkan dan stroke yang sama diulang
  sekali di provider lain, sehingga hasil tidak diam-diam jatuh ke mesin klasik.
- Katalog saat ini hanya berisi `anime_manga_lama_fp32.onnx` (model FP32 khusus anime/manga).

## Mesin offline Rust (`kroma_remove_rs`)
Saat `libkroma_remove_rs.so` tersedia, semua mode offline lewat engine Rust yang sama
(`NativeRustRemoveEngine.inpaintRoiEx`). Kotlin `ContourImagineEngine` hanya fallback bila
`.so` tidak ada atau Rust mengembalikan gagal.

| Mode | Kode | Perilaku |
|---|---|---|
| Otomatis | 0 | Router `analyzeRegion` memilih mode; area garis komik/halftone memakai Manga/Teks atau PatchMatch, area gambar lain memakai LaMa bila model terpasang |
| LaMa AI | 1 | LaMa ONNX untuk area gambar |
| Hybrid AI | 2 | LaMa bila tersedia; tanpa LaMa memakai neural prior lokal + PatchMatch + Poisson |
| PatchMatch | 3 | Donor 192 kandidat, penghalusan lokal 2 langkah, Poisson mempertahankan tekstur |
| Manga/Teks | 4 | Interpolasi terarah dari ujung garis yang sepakat warna; garis tinta tidak dirata-rata jadi abu-abu |
| Cepat | 5 | Hole ≤ 2.500 piksel: fill harmonik Gauss-Seidel/SOR cepat, Poisson ringan, despeckle; hole lebih besar memakai jalur bertekstur |

Semua mode memakai snapshot ring onion-peel yang sama, harmonisasi warna pinggir, dan
pembersihan Poisson dengan kekuatan per mode. `kroma_core_rs` menangani pra/pasca-proses
LaMa (`InpaintCore`), operasi mask, ekspor PSD/GIF, parser PSD, komposit, dan layer style
piksel.

## Alur
1. Mask sapuan kuas diperlebar 2–6 px sesuai resolusi (hanya jika LaMa aktif).
2. Tiap komponen mask diproses sendiri. Komponen lain yang belum diisi disembunyikan dari model.
3. Mode **Otomatis** selalu memakai LaMa untuk area gambar bila model `.onnx` terpasang.
   Tanpa model (atau bila LaMa gagal), router `analyzeRegion` memilih mesin Rust.
4. `InpaintCore.planWindows` (implementasi Rust `inpaint_core.rs`):
   - lubang kecil (≤ 384 px) → satu jendela 512 px;
   - lubang padat dan besar di kedua arah → satu jendela yang diperkecil;
   - lubang tipis/teks lebar → tile 512 px pada skala asli, termasuk bila disapu rapat.
5. Perbedaan warna di tepi dalam lubang dikoreksi dan disebarkan ke dalam (maks. ±32).
6. Hanya piksel di dalam mask yang ditulis.

## Batasan
- Lubang lebar tidak pernah diperkecil; selalu memakai tile 512 px skala asli (satu inferensi per tile).
- Area teks yang sangat luas tetap butuh beberapa tile (satu inferensi per tile).
- Inferensi LaMa 512×512 di CPU masih berat; belum ada model FP16/INT8 di katalog.
- Belum ada deteksi teks otomatis, adapter multi-model, atau model kedua untuk "AI Restore".
- Tes JVM memakai fallback Kotlin; kualitas visual di perangkat perlu diuji manual.

## Catatan Fase 4
- Loop piksel berat di panel warna, komposit, ekspor, parser, retouch, dan mask sudah
  memanggil Rust lebih dulu. Salinan Kotlin yang tersisa dipakai sebagai fallback JVM dan
  referensi paritas test.
- `StudioFilterEngine.kt` memakai `NativeRustCore.applyFilter` sebagai jalur utama; kode
  Kotlinnya hanya fallback test JVM.
- Metode layer style mati `applyOuterLayerStyles` / `applyForegroundLayerStyles` di
  `CompositorEngine.kt` sudah dihapus.
- CI membangun tiga library Rust (`libkroma_core_rs.so`, `libkroma_remove_rs.so`,
  `libkroma_update_rs.so`) plus helper update `libkroma_update_jni.so` untuk ABI
  `arm64-v8a`, `armeabi-v7a`, dan `x86_64`. Ukuran APK/AAB final diukur di CI karena
  lingkungan pengembangan ini tidak memiliki NDK untuk membangun `.so` Android.
