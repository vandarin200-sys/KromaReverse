# Rencana Migrasi Kotlin → Rust

Dokumen ini adalah rencana, belum implementasi. Tujuannya memindahkan kerja berat
(loop per piksel, olah array besar, kompresi biner, pra/pasca-proses ML) dari Kotlin
ke Rust. UI, state, file/jaringan, dan gambar lewat Canvas Android tetap di Kotlin.

## Prinsip

1. **Kotlin tetap jadi lapisan API.** Semua pemanggil Kotlin tidak berubah; cukup
   ganti isi fungsi atau arahkan ke JNI.
2. **Satu sumber kebenaran.** Setelah fitur pindah, kode Kotlin lama dihapus.
   Salinan Kotlin hanya boleh ada bila dipakai sebagai pembanding di test JVM.
3. **Paritas dulu, optimasi kemudian.** Port harus menghasilkan output yang sama
   (atau selisih dalam toleransi yang diuji) sebelum diubah algoritmanya.
4. **Aman untuk JVM test dan perangkat tanpa `.so`.** Setiap JNI punya fallback
   atau status `false`, seperti `NativeRustRemoveEngine.isLoaded` sekarang.
5. **Jangan lempar exception Java dari Rust.** Kembalikan kode status/boolean;
   bungkus dengan `catch_unwind` bila perlu. Cek flag cancel di loop panjang.
6. **Hindari salin data.** Pakai `IntArray`/`ByteArray` langsung atau
   `ByteBuffer` langsung untuk gambar besar; jangan bikin salinan per piksel.

## Struktur crate yang disarankan

| Crate | Isi |
|---|---|
| `kroma_core_rs` | Gambar inti: filter, blend, adjust, layer style, gradient, PSD/GIF encode, pra/pasca-proses ML, operasi mask, parser biner. |
| `kroma_remove_rs` | Inpainting: PatchMatch, kontur, panel boundary, dab clone/heal, tone retouch, flood fill, model pack. |
| `kroma_update_rs` | Tidak berubah. |

Modul baru di `kroma_core_rs`: `inpaint_core.rs`, `layer_style.rs` (digabung ke
`shader_ops.rs`), `psd_encode.rs` (di `psd_bin.rs`), `gif_encode.rs`, `mask_ops.rs`
(di `shader_ops.rs`). Modul baru di `kroma_remove_rs`: `contour.rs`,
`panel_boundary.rs`, `dab.rs`, `tone.rs`, `flood_fill.rs`, `import_proc.rs`
(sebagian masih di Kotlin dan dipanggil lewat fallback).

## Fase 0 — Baseline dan pengaman

- Tambah benchmark kecil di test Rust/JVM untuk ukuran gambar nyata (mis. 1080×1920,
  6 MP) supaya percepatan bisa diukur, bukan diklaim.
- Simpan test parity: output Kotlin lama vs Rust baru pada fixture tetap.
- Pastikan `cargo test` dan `:app:testDebugUnitTest` tetap jalan di CI.
- Catat kontrak JNI: parameter, satuan (0..255 vs 0..1), ukuran array, nilai kembali.

Kriteria selesai: benchmark dan test parity ada, CI hijau.

## Fase 1 — Jalur retouch yang paling sering dipakai

Target: `engine/retouch/InpaintCore.kt` dan jalur fallback yang masih Kotlin.

| Pekerjaan | File Kotlin | Tujuan |
|---|---|---|
| Pra/pasca-proses LaMa: `components`, `planWindows`, `fillTensor`, `compose`, `pullPush` | `InpaintCore.kt` | `kroma_core_rs/src/inpaint_core.rs` |
| Isi kompartemen, kurva kontur, transfer tekstur | `ContourImagineEngine.kt` | `kroma_remove_rs/src/contour.rs` |
| Deteksi dan rekonstruksi gutter/garis panel | `PanelBoundaryInpainter.kt` | `kroma_remove_rs/src/panel_boundary.rs` |
| `spotHealDab`, `healingBrushDab`, `cloneStampDab`, `featherMaskBox`, `analyzeNeighborRing` | `PatchRemoveEngine.kt` | `kroma_remove_rs/src/dab.rs` |
| `applyToneDabPixels`, `fillLassoPolygon` | `ToneRetouchEngine.kt` | `kroma_remove_rs/src/tone.rs` |
| Flood fill | `FloodFillEngine.kt` | pakai `kroma_core_rs::retouch::flood_fill` yang sudah ada |
| Pindai piksel dan BFS | `ImageImportProcessor.kt` | `kroma_remove_rs/src/import_proc.rs` |

Catatan penting: mode `HYBRID` dan `AUTO` (manga/tepi) saat ini selalu memakai
`ContourImagineEngine` Kotlin walau `.so` Rust ada. Setelah port selesai, semua mode
harus lewat Rust.

Kriteria selesai: test parity lulus; di perangkat, mode Hybrid/Manga/Cepat tidak
memanggil loop piksel Kotlin; benchmark menunjukkan waktu proses turun atau setara.

## Fase 2 — Export dan komposit

| Pekerjaan | File Kotlin | Tujuan |
|---|---|---|
| Encode PackBits dan loop render layer PSD | `PsdExporter.kt` | `kroma_core_rs/src/psd_encode.rs`; pakai `NativeRustCore.encodePackBits` yang sudah ada sebagai titik awal |
| Kuantisasi palet dan LZW GIF | `GifEncoder.kt` | `kroma_core_rs/src/gif_encode.rs` |
| Layer style: shadow, stroke, glow, overlay | `LayerStyleRenderer.kt`, `CompositorEngine.kt` | `kroma_core_rs/src/layer_style.rs` |
| Gradien dan fallback blend/adjust/histogram | `CompositorEngine.kt` | modul Rust yang sudah ada di `blend.rs`/`adjust.rs` |
| Operasi mask dan seleksi aksi | `ActionRunner.kt` | `kroma_core_rs/src/mask_ops.rs` |

Kriteria selesai: export PSD/GIF dengan fixture uji menghasilkan berkas yang bisa
dibuka ulang oleh `PsdParser` / penampil GIF; komposit punya test parity.

## Fase 3 — Parser dan dekode gambar

| Pekerjaan | File Kotlin | Tujuan |
|---|---|---|
| Dekode channel plane dan susun bitmap PSD | `PsdParser.kt` | `kroma_core_rs/src/psd_bin.rs` (perluas) |
| (Opsional, prioritas rendah) parser ATN/ASL/ABR | `AtnAslAbrParsers.kt` | crate baru atau modul `kroma_core_rs` |

Parser ini jalur dingin. Kerjakan hanya bila profiling menunjukkan waktu muat besar.

Kriteria selesai: file PSD/ATN/ASL/ABR contoh terbaca sama seperti versi Kotlin.

## Fase 4 — Pembersihan

- [x] Hapus salinan Kotlin yang sudah tidak dipakai, kecuali versi referensi yang
  dipakai test parity (metode layer style mati di `CompositorEngine.kt` dihapus).
- [x] Samakan jalur `StudioFilterEngine.kt`: Rust jadi jalur utama, Kotlin hanya untuk
  test JVM tanpa `.so`.
- [x] Perbarui `docs/remove-tools.md` dan dokumentasi mesin lain (status migrasi,
  mode Rust offline, memori JNI).
- [ ] Cek ukuran APK/AAB dan jumlah `.so` per ABI di CI (tiga ABI, tiga library Rust
  plus helper update; NDK tidak tersedia di lingkungan pengembangan lokal).

Catatan status: Fase 1–3 sudah diport dan dipanggil lewat JNI. Yang sengaja belum
penuh: efek layer style berbasis Canvas/Skia dan parser opsional ATN/ASL/ABR.

Kriteria selesai: tidak ada loop piksel berat di Kotlin yang masih dipanggil di
perangkat; semua test dan build APK/AAB lulus.

## Urutan kerja per fitur

Untuk setiap fitur yang dipindah:

1. Tulis test parity Kotlin lama vs implementasi Rust baru pada fixture tetap.
2. Port fungsi ke Rust dengan nama dan satuan yang sama.
3. Tambah pembungkus JNI dan fungsi Kotlin yang memanggilnya.
4. Jalankan `cargo test` dan test JVM terkait.
5. Ukur waktu sebelum/sesudah dengan benchmark Fase 0.
6. Hapus kode Kotlin lama hanya setelah pemanggil beralih.
7. Commit kecil per fitur, jangan gabung semua dalam satu commit.

## Risiko dan mitigasi

| Risiko | Mitigasi |
|---|---|
| Hasil beda tipis dengan versi Kotlin | Toleransi selisih di test parity; uji visual di perangkat untuk retouch. |
| Crash karena panic Rust | `catch_unwind`, kode status, tidak ada panic di jalur input pengguna. |
| Salinan array besar bikin lambat | Ukur alokasi; pakai buffer langsung bila perlu. |
| JVM test tidak memuat `.so` | Pertahankan fallback atau test Rust terpisah untuk logika inti. |
| Konflik saat port besar | Satu fitur satu commit; branch `rust-migration` di-merge bertahap ke `main`. |
| Memori perangkat rendah | Batasi ukuran ROI/tile dan bebaskan buffer cepat. |

## Definisi selesai keseluruhan

- Semua item Fase 1–3 yang dipilih sudah di Rust dan dipanggil lewat JNI.
- Test parity, `cargo test`, test JVM CI, build Debug APK, dan build Release AAB lulus.
- Tidak ada regresi kualitas yang terlihat pada uji visual retouch, export, dan komposit.
