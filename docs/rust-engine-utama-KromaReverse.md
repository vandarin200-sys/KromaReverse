# Rust Engine Utama KromaReverse

> **Status:** Rancangan implementasi dan roadmap migrasi.  
> **Target:** Rust menjadi core engine komputasi KromaReverse; Kotlin tetap menangani UI dan integrasi Android.  
> **Strategi:** Migrasi bertahap, terukur, kompatibel dengan project lama, dan dapat dibatalkan per tahap.

## 1. Tujuan dan prinsip

KromaReverse tidak perlu ditulis ulang seluruhnya ke Rust. UI Android, lifecycle, permission, navigasi, dialog, dan integrasi komponen Android tetap menggunakan Kotlin. Operasi komputasi intensif dipindahkan ke Rust agar penggunaan memori lebih terkendali, pemrosesan gambar lebih efisien, serta logika editor dapat diuji secara terpisah.

Prinsip wajib:
1. Jangan menghapus implementasi Kotlin/C++ lama sebelum pengganti Rust lulus uji fungsional dan performa.
2. Migrasikan satu subsistem pada satu waktu dengan adapter atau feature flag sementara.
3. Hindari salinan bitmap besar yang bolak-balik melewati JNI.
4. Gunakan buffer native dengan aturan ownership dan lifetime yang jelas.
5. Pertahankan kompatibilitas format project, layer, teks, mask, dan riwayat edit.
6. Semua operasi berat berjalan di worker thread, bukan main/UI thread.
7. Ukur APK/AAB, peak RAM, waktu operasi, frame time, dan baterai sebelum serta sesudah migrasi.

## 2. Peta komponen dan bahasa

| Komponen | Bahasa / teknologi | Tanggung jawab |
|---|---|---|
| UI Android | Kotlin | Layar, toolbar, panel tools, dialog, navigasi, input dan aksesibilitas |
| Canvas Engine | Rust | Viewport, koordinat, zoom/pan/rotate, invalidasi area dan sinkronisasi render |
| Image Processing | Rust | Crop, resize, rotate, flip, color conversion, filter dan pixel buffer |
| Layer Engine | Rust | Model layer, urutan, visibility, opacity, blend mode, clipping, mask dan compositing |
| Brush Engine | Rust | Sampling stroke, pressure, smoothing, spacing, rasterisasi dan preview |
| Selection Engine | Rust | Selection mask, transformasi, add/subtract/intersect dan feather |
| Undo/Redo Engine | Rust | Command history, transaksi, checkpoint, redo dan pembatasan memori |
| Text Rendering Integration | Kotlin + Rust | Kotlin menangani input, IME dan font Android; Rust menangani model teks, geometri, transformasi dan bounds |
| AI Inpainting | Rust + ONNX Runtime | Preprocessing, tensor, inference, post-processing, cancellation dan model lifecycle |
| Native Integration | Rust | C ABI/JNI boundary, handle, buffer, error mapping dan koordinasi thread |
| Android Lifecycle | Kotlin | Activity/Compose lifecycle, permission, storage picker, background/foreground dan pemulihan proses |

## 3. Arsitektur target

```text
┌─────────────────────────────────────────────────────┐
│ Android Application                                 │
│ Kotlin: UI, tools, panels, text input, lifecycle     │
└────────────────────────┬────────────────────────────┘
                         │ typed API / commands
┌────────────────────────▼────────────────────────────┐
│ Kotlin Native Adapter                               │
│ JNI boundary, coroutine dispatch, callbacks         │
└────────────────────────┬────────────────────────────┘
                         │ C ABI / JNI
┌────────────────────────▼────────────────────────────┐
│ Rust Core Engine                                    │
│ Canvas | Layers | Brush | Selection | History       │
│ Image Processing | Compositor | Project Model       │
│ AI pipeline adapter (ONNX Runtime)                  │
└────────────────────────┬────────────────────────────┘
                         │ native buffers / model files
┌────────────────────────▼────────────────────────────┐
│ Android NDK / OS / ONNX Runtime / GPU delegates     │
└─────────────────────────────────────────────────────┘
```

Rust menjadi pemilik state dokumen dan buffer gambar utama. Kotlin mengirim perintah dan menerima hasil/status. UI tidak boleh mengakses pointer native secara langsung.

## 4. Struktur direktori yang disarankan

Sesuaikan dengan struktur repository yang sudah ada. Jangan memindahkan package atau modul Android secara massal hanya demi mengikuti contoh ini.

```text
app/
  src/main/java/.../
    ui/
    lifecycle/
    nativebridge/
      RustEngine.kt
      NativeResult.kt
    text/
      AndroidTextRenderer.kt

rust/
  Cargo.toml
  crates/
    krm-core/
    krm-canvas/
    krm-image/
    krm-layers/
    krm-brush/
    krm-selection/
    krm-history/
    krm-text/
    krm-ai/
    krm-android/
  tests/
  benches/

docs/
  rust-engine-utama-KromaReverse.md
```

Nama crate dan lokasi tersebut adalah target usulan, bukan asumsi bahwa direktori itu sudah ada. Audit struktur aktual terlebih dahulu dan gunakan kembali implementasi yang sehat.

## 5. Kontrak integrasi Kotlin–Rust

### 5.1 API tingkat aplikasi

Kotlin berkomunikasi melalui satu API bertipe, bukan memanggil banyak fungsi JNI dari setiap layar. Bentuk konseptual:

```kotlin
interface RustEngine : AutoCloseable {
    suspend fun openProject(source: ProjectSource): EngineResult<ProjectInfo>
    suspend fun execute(command: EditorCommand): EngineResult<CommandResult>
    suspend fun render(request: RenderRequest): EngineResult<RenderedFrame>
    suspend fun undo(): EngineResult<HistoryState>
    suspend fun redo(): EngineResult<HistoryState>
    fun cancel(operationId: Long)
}
```

Sesuaikan nama tipe dan package dengan konvensi proyek yang sebenarnya.

### 5.2 Aturan native boundary

- Gunakan opaque handle/ID untuk instance engine dan validasi pada setiap pemanggilan.
- Ekspor fungsi C ABI yang stabil atau JNI wrapper tipis. Jangan mengekspos tipe Rust seperti String, Vec, atau trait object langsung melewati ABI.
- Setiap fungsi mengembalikan status/error code dan menyediakan cara mengambil pesan error yang aman.
- Tangkap panic di boundary native; jangan biarkan panic melewati FFI.
- Validasi ukuran, stride, format pixel, dimensi, offset dan overflow sebelum alokasi.
- Tetapkan ownership: siapa mengalokasikan, siapa membebaskan, dan kapan buffer boleh dipakai.
- Jangan mengirim bitmap penuh Kotlin → Rust → Kotlin pada setiap frame. Pertahankan dokumen/buffer di sisi Rust dan kirim dirty region atau preview yang diperlukan.
- Jangan memanggil callback Kotlin setelah Activity/owner dihancurkan; gunakan callback lifecycle-aware dan cancellation.

### 5.3 Threading

- Main thread: UI dan event ringan saja.
- Kotlin coroutine: orkestrasi operasi asynchronous.
- Rust worker pool: operasi CPU intensif.
- Hindari membuat thread baru untuk setiap stroke atau command.
- Operasi panjang harus mendukung cancellation dan progress event.
- Terapkan serialisasi command per dokumen agar operasi yang bergantung tidak mengubah state bersamaan.

## 6. Langkah implementasi per komponen

### Tahap 0 — Audit dan baseline

1. Catat modul Kotlin, C++, Rust, JNI, renderer, format project, model AI dan dependency yang benar-benar digunakan.
2. Petakan aliran data: import → decode → canvas → layer → tool → render → export.
3. Identifikasi duplikasi buffer dan konversi format pixel yang mahal.
4. Catat fitur yang wajib kompatibel: teks, brush, selection, layer, undo/redo, AI tools, save/load dan export.
5. Buat baseline pada perangkat kelas rendah dan menengah: cold start, waktu buka project, render, brush, undo/redo, inpainting, peak RAM, ukuran APK per ABI dan AAB.
6. Siapkan benchmark yang dapat dijalankan ulang.

**Kriteria selesai:** arsitektur aktual dan baseline terdokumentasi; belum ada kode lama yang dihapus.

### Tahap 1 — Fondasi Rust dan native bridge

1. Buat Cargo workspace dan crate krm-core.
2. Tentukan tipe bersama: DocumentId, LayerId, OperationId, PixelFormat dan EngineError.
3. Tambahkan Android NDK build untuk ABI yang memang didukung aplikasi.
4. Integrasikan library Rust ke Gradle sesuai konfigurasi proyek.
5. Buat adapter Kotlin untuk create/destroy engine, command, status dan error.
6. Uji lifecycle handle, invalid handle, error, cancellation dan pemanggilan bersamaan.
7. Pastikan build debug dan release berjalan pada semua ABI target.

**Kriteria selesai:** aplikasi dapat membuat dan menghancurkan engine Rust tanpa crash, leak, atau pemanggilan UI di luar lifecycle.

### Tahap 2 — Image Processing

1. Definisikan buffer kanonis: dimensi, stride, pixel format, color space dan alpha mode.
2. Implementasikan crop, resize, rotate, flip dan konversi warna.
3. Tambahkan validasi dimensi, overflow dan batas memori.
4. Gunakan operasi in-place bila aman; jika tidak, gunakan buffer reuse/pool.
5. Buat tes pembanding hasil terhadap implementasi lama, termasuk alpha dan orientasi EXIF.
6. Pindahkan operasi satu per satu setelah hasil pixel terbukti setara.

**Kriteria selesai:** output sesuai toleransi dan benchmark menunjukkan manfaat tanpa lonjakan RAM.

### Tahap 3 — Layer Engine dan compositing

1. Buat model dokumen dan layer dengan ID stabil.
2. Implementasikan urutan layer, visibility, opacity, blend mode, clipping dan mask sesuai fitur yang ada.
3. Terapkan dirty region agar perubahan satu layer tidak selalu merender seluruh dokumen.
4. Pisahkan model layer dari representasi UI.
5. Pertahankan format serialisasi lama atau sediakan migrator berversi.
6. Uji banyak layer, transparansi, layer tersembunyi dan blend mode.

**Kriteria selesai:** project lama dapat dibuka, diedit, disimpan dan dibuka kembali tanpa kehilangan struktur atau tampilan.

### Tahap 4 — Canvas Engine

1. Pindahkan model viewport dan transformasi koordinat ke Rust.
2. Definisikan konversi screen ↔ canvas ↔ layer secara konsisten.
3. Implementasikan zoom, pan, rotate, anchor transform dan batas canvas.
4. Sinkronkan gesture Kotlin dengan state canvas melalui command/event.
5. Tambahkan dirty-region rendering dan preview transform bila sesuai renderer aplikasi.
6. Uji pinch zoom, rotasi, drag, ukuran preview di tengah canvas dan perubahan orientasi layar.

**Kriteria selesai:** gesture responsif, koordinat tool akurat, dan tidak ada drift saat zoom/rotate.

### Tahap 5 — Brush Engine

1. Definisikan input stroke: posisi, timestamp, pressure, tilt bila tersedia dan pointer ID.
2. Implementasikan sampling, smoothing, spacing dan interpolasi.
3. Pisahkan preview stroke dari commit stroke.
4. Rasterisasi ke layer target dengan clipping dan alpha blending konsisten.
5. Gunakan dirty region dan buffer reuse.
6. Uji stroke cepat/lambat, tekanan, garis pendek, perubahan zoom, cancellation dan undo.

**Kriteria selesai:** tidak ada gap stroke, preview akurat, dan latency minimal setara atau lebih baik dari engine lama.

### Tahap 6 — Selection Engine

1. Tentukan representasi selection mask dan resolusinya.
2. Implementasikan replace, add, subtract, intersect, invert dan feather sesuai fitur.
3. Implementasikan transformasi seleksi dan sinkronisasi koordinat canvas.
4. Pastikan image, brush, fill dan inpainting menghormati selection mask.
5. Uji mask kosong/penuh, batas seleksi, feather dan dokumen besar.

**Kriteria selesai:** semua tool menghormati mask dan tidak mengubah pixel di luar area yang diizinkan.

### Tahap 7 — Undo/Redo Engine

1. Definisikan command yang dapat dibalik untuk setiap operasi editor.
2. Gunakan transaksi agar satu tindakan pengguna menjadi satu entri history.
3. Gunakan delta/region snapshot bila lebih hemat daripada menyalin seluruh bitmap.
4. Tambahkan checkpoint dan batas memori history.
5. Pastikan undo/redo mengembalikan layer, mask, teks dan pixel secara konsisten.
6. Uji operasi berurutan, redo setelah undo, perubahan project dan tekanan memori.

**Kriteria selesai:** undo/redo deterministik, tidak merusak project, dan penggunaan memori history dibatasi.

### Tahap 8 — Text Rendering Integration

1. Kotlin tetap menangani IME, pemilihan font Android, font fallback dan input teks.
2. Buat model teks lintas platform: isi, font identifier, ukuran, weight, style, line spacing, alignment, tracking, warna, transformasi dan bounds.
3. Rust menangani model, geometri, transformasi, hit-testing dan integrasi ke layer.
4. Gunakan renderer teks Android untuk menghasilkan glyph/bitmap/vector yang diperlukan; Rust tidak mengakses objek Android secara langsung.
5. Pastikan perubahan character/style langsung memperbarui preview tanpa menunggu dialog ditutup.
6. Uji font hilang, emoji, teks multibaris, rotasi, resize dan project reopening.

**Kriteria selesai:** editing teks tetap native dan responsif, sedangkan model dan transformasinya konsisten dengan engine Rust.

### Tahap 9 — AI Inpainting dengan ONNX Runtime

1. Audit pipeline dan versi ONNX Runtime yang sudah digunakan; hindari memasukkan runtime kedua tanpa alasan.
2. Rust mengatur preprocessing, validasi dimensi, mask, tensor, post-processing dan cancellation.
3. Pertahankan kontrak model: ukuran, channel order, normalisasi, dtype, mask convention dan warna.
4. Gunakan binding/FFI ONNX Runtime yang kompatibel dan teruji untuk Android ABI target.
5. Pertimbangkan custom/minimal runtime hanya setelah operator model diketahui dan hasil inference terbukti sama.
6. Atur model loading/cache agar model tidak dimuat ulang untuk setiap permintaan.
7. Laporkan progress, kegagalan dan pembatalan ke UI.
8. Jalankan inference di worker thread dan ukur preprocessing, inference, post-processing serta peak RAM secara terpisah.
9. Pertahankan fallback pipeline lama selama validasi.

**Kriteria selesai:** hasil visual setara atau lebih baik, tidak ada freeze UI, cancellation bekerja, dan RAM terkendali.

### Tahap 10 — Konsolidasi Native Integration

1. Satukan entry point native pada satu adapter.
2. Hapus JNI/FFI duplikat hanya setelah seluruh pemanggil dialihkan.
3. Tambahkan API versioning dan validasi kemampuan runtime.
4. Audit ownership buffer, thread safety, panic boundary dan resource cleanup.
5. Tambahkan logging native yang aman tanpa mencatat isi gambar atau data pribadi.
6. Pastikan crash native menghasilkan informasi diagnostik yang dapat ditindaklanjuti.

### Tahap 11 — Android Lifecycle

Kotlin tetap bertanggung jawab atas lifecycle Android.

1. Simpan status project melalui persistence aplikasi; jangan mengandalkan object engine tetap hidup ketika proses Android dihentikan.
2. Saat Activity/owner dihentikan, hentikan atau jeda pekerjaan yang aman dan lepaskan resource sementara.
3. Saat aplikasi kembali, pulihkan project dari checkpoint/autosave lalu buat kembali instance engine.
4. Simpan file melalui Storage Access Framework atau mekanisme storage yang sudah digunakan.
5. Buat save atomik: tulis file sementara, validasi, lalu ganti file tujuan.
6. Tangani low-memory callback dan kegagalan alokasi dengan error yang dapat dipahami pengguna.
7. Uji rotasi layar, background/foreground, process death, force stop dan pembukaan ulang project.

**Kriteria selesai:** project dapat dipulihkan ketika aplikasi keluar mendadak atau proses Android dihentikan; pemulihan diuji di perangkat nyata.

## 7. Urutan migrasi dan kompatibilitas

Urutan yang disarankan:
1. Audit + baseline.
2. Fondasi Rust + native bridge.
3. Image Processing.
4. Layer Engine.
5. Canvas Engine.
6. Brush Engine.
7. Selection Engine.
8. Undo/Redo Engine.
9. Text integration.
10. AI Inpainting.
11. Konsolidasi native dan lifecycle hardening.

Urutan dapat disesuaikan dengan dependency aktual. Jangan memigrasikan subsistem sebelum kontrak data dan test pembanding tersedia.

Untuk setiap subsistem:
- Buat adapter agar UI tidak mengetahui implementasi lama atau baru.
- Jalankan implementasi lama dan baru pada fixture yang sama bila memungkinkan.
- Bandingkan hasil pixel/state dan performa.
- Aktifkan Rust secara bertahap.
- Pertahankan fallback sampai pengujian perangkat dan project nyata lulus.
- Hapus kode lama melalui perubahan terpisah setelah tidak ada pemanggil tersisa.

## 8. Build, ABI, dan ukuran aplikasi

1. Inventarisasi ABI yang benar-benar didukung aplikasi, misalnya arm64-v8a dan ABI lain jika diperlukan.
2. Bangun library Rust hanya untuk ABI target.
3. Uji optimasi release seperti opt-level = "s" atau "z", LTO, codegen-units dan strip symbol.
4. Jangan mengubah strategi panic/unwind sebelum kompatibilitas FFI dan crash reporting diuji.
5. Hindari dependency crate yang tidak diperlukan.
6. Audit ukuran setiap shared library, ONNX Runtime, model AI, font dan asset secara terpisah.
7. Bandingkan APK per ABI dan AAB; jangan menyimpulkan ukuran aplikasi dari ukuran satu library.
8. Periksa lisensi seluruh dependency native dan model.

Contoh konfigurasi release awal; nilai final harus ditentukan dengan benchmark:

```toml
[profile.release]
opt-level = "s"
lto = true
codegen-units = 1
strip = "symbols"
```

## 9. Standar kualitas dan pengujian

### Unit test Rust
- Koordinat canvas dan transformasi.
- Pixel operations dan alpha.
- Layer ordering/compositing.
- Brush sampling/rasterization.
- Selection boolean operations.
- History transaction dan memory budget.
- Validasi tensor dan preprocessing AI.

### Integration test Android
- Create/destroy engine berulang kali.
- Import, edit, save, close dan reopen project.
- Lifecycle background/foreground dan process recreation.
- Gesture canvas dan tool interaction.
- Teks dengan font berbeda.
- AI cancellation dan error handling.
- Perangkat dengan RAM terbatas.

### Regression test
Gunakan fixture gambar dan project yang sama. Bandingkan pixel dengan toleransi eksplisit untuk operasi floating-point, serta bandingkan metadata project secara struktural.

### Benchmark wajib

| Metrik | Yang diukur |
|---|---|
| APK/AAB size | Ukuran total dan per ABI |
| Native library size | Ukuran setiap shared library |
| Cold start | Waktu hingga UI siap |
| Project open | Waktu membuka project kecil/besar |
| Canvas | Frame time saat pan/zoom/rotate |
| Brush | Input-to-preview latency dan frame drops |
| Image processing | Waktu operasi dan peak allocation |
| Undo/redo | Latency dan memori history |
| Inpainting | Preprocess, inference, postprocess dan peak RAM |
| Stability | Crash, ANR, OOM dan native leak |

Jangan menetapkan target peningkatan tanpa baseline. Tentukan target numerik setelah pengukuran perangkat nyata.

## 10. CI dan Definition of Done

Pipeline CI minimal:
1. Format dan lint Rust.
2. Jalankan unit test seluruh crate.
3. Build native untuk seluruh ABI target.
4. Jalankan Android Kotlin compile dan unit test.
5. Build APK/AAB debug dan release.
6. Jalankan integration/regression test yang tersedia.
7. Simpan ukuran artifact dan hasil benchmark sebagai laporan.
8. Gagal jika ABI hilang, test regresi gagal, atau dependency native tidak terkemas.

Subsistem dinyatakan selesai hanya jika:
- Build debug dan release berhasil.
- Test unit dan integration relevan lulus.
- Tidak ada regresi fitur editor.
- Tidak ada pointer/lifetime violation atau kebocoran resource yang diketahui.
- UI tidak terblokir operasi berat.
- Format project kompatibel atau migrasi format telah diuji.
- Hasil benchmark dibandingkan dengan baseline.
- Fallback lama baru dihapus setelah validasi.

## 11. Risiko dan mitigasi

| Risiko | Mitigasi |
|---|---|
| Rewrite menyebabkan fitur lama hilang | Migrasi per subsistem dan regression fixture |
| JNI crash atau memory corruption | API tipis, handle tervalidasi, ownership jelas, panic boundary |
| Bitmap disalin berulang kali | Rust menjadi pemilik buffer utama; kirim dirty region |
| APK justru membesar | Audit dependency, ABI, ONNX Runtime dan model |
| UI macet | Worker pool, coroutine, cancellation |
| Undo/redo boros RAM | Delta, checkpoint dan memory budget |
| Project lama tidak kompatibel | Versioned schema dan migrator |
| Performa berbeda antar perangkat | Benchmark low/mid/high-end dan fallback |
| AI tetap lambat | Profiling tiap tahap; optimasi runtime/model terukur |

## 12. Hasil akhir yang dituju

- Kotlin mengelola UI Android dan lifecycle.
- Rust menjadi pemilik utama document state dan core editor.
- Operasi gambar, layer, brush, selection, canvas dan history dijalankan Rust.
- Text input dan integrasi font Android tetap melalui Kotlin, dengan model/transformasi terhubung ke Rust.
- Pipeline AI berjalan melalui Rust dan ONNX Runtime yang kompatibel dengan Android.
- Native boundary terpusat, aman dan terdokumentasi.
- Build hanya menyertakan ABI dan dependency yang diperlukan.
- Kualitas, ukuran, RAM dan performa dibuktikan melalui benchmark, bukan asumsi.

---

**Catatan:** Dokumen ini adalah spesifikasi langkah migrasi. Penambahan file ini tidak dengan sendirinya memindahkan kode aplikasi ke Rust atau mengubah build. Implementasi kode harus dilakukan bertahap mengikuti audit repository dan kriteria selesai di atas.
