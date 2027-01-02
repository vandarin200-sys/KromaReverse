# Peta Repository KromaReverse

Dokumen ini adalah pusat navigasi dan gambaran besar proyek **KromaReverse**. Baca dokumen ini terlebih dahulu sebelum menelusuri source code. Setiap direktori memiliki `README.md` lokal yang menjelaskan detail modul tersebut.

## A. Project Overview

### Tujuan dan fungsi utama aplikasi

KromaReverse adalah aplikasi studio pengolahan gambar untuk Android. Aplikasi ini digunakan untuk mengimpor, memeriksa, mengedit, menggabungkan (compositing), dan memvalidasi aset Photoshop seperti PSD/PSB, ATN, ASL, ABR, GRD, PAT, dan CUBE LUT. Aplikasi juga menyediakan alat retouch dan inpainting offline, pengelolaan skrip teks, serta pembaruan aplikasi langsung dari GitHub Releases.

### Teknologi dan bahasa pemrograman

- Kotlin (utama, UI dan engine).
- Java (sebagian legacy, tidak dominan).
- Rust (native engine: kroma_core_rs, kroma_remove_rs, kroma_update_rs).
- C++ (opsional, hanya helper auto-update dan legacy pixel engine).
- Python (script build/metadata update).
- XML (Android resources, manifest, layout).
- Gradle Kotlin DSL (build).
- GLSL/Metal (shader native di native/kroma_core/shaders).

### Framework dan library utama

- Android SDK (minSdk 24, targetSdk/compileSdk 37).
- Jetpack Compose (UI).
- AndroidX (core, lifecycle, activity, work manager, test).
- Firebase BOM (opsional, sebagian dikomentari).
- ONNX Runtime Android (inpainting neural).
- Kotlin Coroutines.
- Robolectric (unit test).
- JNI (jnis 0.21 pada target Android).
- cargo-ndk (build Rust untuk Android).

### Arsitektur aplikasi secara keseluruhan

Aplikasi adalah aplikasi Android tunggal (modul `:app`) dengan engine internal dan tiga crate Rust native. UI dibangun dengan Jetpack Compose. State dan logika utama berada di `KromaViewModel`. Engine pemrosesan gambar berada di package `com.example.engine`. Rendering canvas menggunakan Android Canvas (Skia) dan bitmap layer. Native Rust dipanggil melalui JNI sebagai akselerasi opsional dengan fallback Kotlin murni.

### Pemisahan frontend, backend, native, dan engine

- Frontend/UI: `app/src/main/java/com/example/ui` dan `MainActivity.kt`.
- Engine: `app/src/main/java/com/example/engine` (brush, render, shader, parser, retouch, model, data, export, filter, text, comic).
- Native: `native/` (C++ dan Rust) + `app/src/main/cpp`.
- Tidak ada backend server; aplikasi offline-first. Update aplikasi menggunakan GitHub Releases.

## B. Complete Directory Tree

```
KromaReverse/
├── .env.example
├── .github/
│   └── workflows/
├── .gitignore
├── README.md
├── app/
│   ├── .gitignore
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── androidTest/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── cpp/
│       │   ├── java/com/example/...
│       │   └── res/
│       └── test/
├── build.gradle.kts
├── docs/
├── gradle/
│   ├── libs.versions.toml
│   └── wrapper/
├── gradle.properties
├── gradlew
├── metadata.json
├── native/
│   ├── Cargo.toml
│   ├── kroma_core/
│   ├── kroma_core_rs/
│   ├── kroma_remove_rs/
│   └── kroma_update_rs/
├── scripts/
├── settings.gradle.kts
├── tools/
├── update/
│   ├── README.md
│   └── update.json
└── peta.md
```

Struktur detail tersedia di `README.md` masing-masing direktori.

## C. Module Documentation

Tabel ringkasan modul utama:

| Modul | Lokasi | Fungsi | Status |
|---|---|---|---|
| UI utama | app/src/main/java/com/example/ui | Compose UI, panel, overlay, theme | Aktif |
| ViewModel | app/src/main/java/com/example/ui/KromaViewModel.kt | State utama, orkestrasi engine | Aktif |
| Engine brush | app/src/main/java/com/example/engine/brush | Brush, eraser, stroke session, stabilizer | Aktif |
| Engine render | app/src/main/java/com/example/engine/render | Invalidation, tile grid, memory budget, preview cache | Aktif |
| Engine shader | app/src/main/java/com/example/engine/shader | Compositor, layer style, AGSL blend, text renderer | Aktif |
| Engine retouch | app/src/main/java/com/example/engine/retouch | Selection, transform, inpaint, flood fill, tone | Aktif |
| Engine parser | app/src/main/java/com/example/engine/parser | PSD/ATN/ASL/GRD/PAT parser | Aktif |
| Engine export | app/src/main/java/com/example/engine/export | PSD export, GIF encoder | Aktif |
| Engine filter | app/src/main/java/com/example/engine/filter | Studio filter engine & model | Aktif |
| Engine text | app/src/main/java/com/example/engine/text | Skrip teks, model teks | Aktif |
| Engine comic | app/src/main/java/com/example/engine/comic | Comic & vector engine | Aktif |
| Engine model | app/src/main/java/com/example/engine/model | Model data dokumen, layer, blend, crop, ruler, text | Aktif |
| Engine data | app/src/main/java/com/example/engine/data | Repository proyek, font, preset, atomic file | Aktif |
| Engine core | app/src/main/java/com/example/engine/core | NativeRustCore bridge, ResourceManager | Aktif |
| Security | app/src/main/java/com/example/security | APK signature inspector, verifier | Aktif |
| Update | app/src/main/java/com/example/update | Auto-update dari GitHub Releases | Aktif |
| Native C++ | app/src/main/cpp | Legacy pixel engine (opsional), update helper | Legacy/opsional |
| Native Rust | native/ | Engine Rust (core, remove, update) | Aktif |
| Docs | docs/ | Dokumen audit, compatibility matrix | Aktif |
| Scripts | scripts/, tools/ | Generate metadata update, export manga LaMa | Aktif |
| Update metadata | update/ | Contoh update.json | Aktif |

File entry point aplikasi: `app/src/main/java/com/example/MainActivity.kt` (Activity launcher). Build entry: `settings.gradle.kts` dan `build.gradle.kts`.

## D. Architecture Mapping

### Application Architecture

- Satu modul Gradle `:app`. Tidak ada modul library terpisah.
- Entry point: `MainActivity` (Compose `setContent`).
- State pusat: `KromaViewModel` (AndroidViewModel).
- Data persistensi: `ProjectRepository` (file lokal), tanpa database Room aktif (dependency dikomentari).

### UI Architecture

- Jetpack Compose. Komponen UI di `com.example.ui.components`.
- Theme di `com.example.ui.theme`.
- Overlay dan sheet untuk panel alat.
- `CanvasViewport.kt` menangani pointer input untuk brush/eraser.

### Canvas Engine

- `CanvasViewport.kt` (UI) + `KromaViewModel` (state).
- Rendering dilakukan via Android Canvas pada bitmap layer.
- Invalidation dikelola `DocumentInvalidationManager.kt`.
- Tile grid (`TileGrid.kt`) dan memory budget (`MemoryBudget.kt`) untuk efisiensi.

### Layer Engine

- Model layer: `com.example.engine.model` (DocumentModels, LayerTreeOps).
- Operasi layer: `LayerTreeOps.kt`.
- Compositor: `CompositorEngine.kt` (shader) + `LayerStyleRenderer.kt`.
- Grup/clipping diuji di `CompositorGroupClippingTest`.

### Rendering Engine

- `CompositorEngine.kt`, `LayerStyleRenderer.kt`, `NativePixelEngine.kt`.
- AGSL blend shaders: `AgslBlendShaders.kt`.
- Native Rust shader ops: `native/kroma_core_rs/src/shader_ops.rs`.
- Cache konten layer raster berbatas byte di `CompositorEngine` (kunci `generationId` bitmap) dan token render per kanal (0 = preview UI, 1 = worker kuas) untuk membatalkan blend native lama (`nativeBlendBitmapCancellable`).
- `KromaViewModel.scheduleRender` memakai `Mutex` agar hanya satu composite berjalan pada satu waktu; langkah undo/redo melewati histogram dan diff.
- Commit goresan memakai frame akhir dari `StrokePreview` (cache bawah/atas, area penuh) sebagai hasil ringan lewat `preRenderedQuick`, jadi satu composite ringan per goresan tidak perlu dijalankan lagi. Cache ini juga disiapkan untuk mode `LiveInkStroke`.
- Fallback goresan (tanpa `StrokePreview`) menumpuk area kotor dan menyesuaikan interval frame dengan lama composite (`tookMs * 2`, 8–250 ms) supaya worker tetap sempat mengecat.
- NNAPI di `OnnxLamaEngine` hanya dicoba di Android 10+, run NNAPI diserialkan dengan kunci, pola memori ORT dimatikan untuk NNAPI, sesi NNAPI dibuang setelah gagal atau dibatalkan, dan NNAPI tidak dihentikan paksa lewat `terminateActiveRuns`.
- Riwayat undo memangkas entri berdasarkan byte bitmap yang hanya dirujuk riwayat; pratinjau riwayat dikunci oleh signature isi dokumen.
- Mask dilukis dengan copy-on-write per goresan supaya snapshot undo tidak berubah.

### Image Processing

- Decoder: `ImageDecoderService.kt`, `ImageImportProcessor.kt`.
- Crop: `CropOps.kt`.
- Tone retouch: `ToneRetouchEngine.kt`.
- Filter: `StudioFilterEngine.kt`.

### Brush Engine

- `BrushEngine.kt`, `BrushStabilizer.kt`, `StrokeGeometry.kt`, `BrushStrokeSession.kt`, `LiveInk.kt`, `StrokePreview.kt`, `MotionPredictor.kt`.
- Native Rust: `native/kroma_core_rs/src/brush.rs`, `motion_predictor.rs`.
- Audit: `docs/BRUSH_ENGINE_AUDIT.md`.

### Eraser Engine

- `EraserEngine.kt` (PorterDuff DST_OUT).

### Text Engine

- `TextRenderer.kt`, `TextWarpEngine.kt`, `TextScriptEngine.kt`, `TextFreeform.kt`, `TextHitTest.kt` (hit-test tunggal layer teks).
- Native: `text_script.rs`.
- Model: `TextSpanOps.kt`, `TextTransformMath.kt`.

### Selection Engine

- `SelectionEngine.kt` (retouch), native flood fill.

### Transform Engine

- `FreeTransformSession.kt`, `FreeTransformGeometry.kt`, `PerspectiveTransformEngine.kt`, `Homography.kt`.

### PSD Import/Export

- Parser: `PsdParser.kt`, `PsdAdjustmentMapper.kt`, `PsdTextMapper.kt`, binary readers.
- Export: `PsdExporter.kt`.
- Native Rust: `psd_parse.rs`, `psd_doc.rs`, `psd_preserve.rs`, `psd_text.rs`, `psd_adjust.rs`, `psd_bin.rs`.
- Kompatibilitas: `docs/psd-compatibility-matrix.md`.

### File Management

- `ProjectRepository.kt`, `AtomicFiles.kt`, `FontRepository.kt`, `FontFinderRepository.kt`.

### Native Integration

- JNI bridge Kotlin: `NativeRustCore.kt`, `NativePixelEngine.kt`, `NativeRustRemoveEngine.kt`, `NativeUpdateCore.kt`.
- Rust JNI: `native/kroma_core_rs/src/jni_bridge/`.

### Rust Integration

- Workspace `native/Cargo.toml` dengan 3 crate.
- Build via cargo-ndk ke `app/src/main/jniLibs`.

### Android dan iOS Integration

- Android: modul `:app`, manifest, gradle.
- iOS: workflow `.github/workflows/ios-build.yml` (Belum terverifikasi apakah ada source iOS di repo; tidak ditemukan direktori iOS pada inspeksi ini).

## E. Execution & Data Flow

1. Aplikasi dijalankan: `MainActivity.kt` -> `setContent` -> UI Compose.
2. Inisialisasi engine: `KromaViewModel` dibuat; `NativeRustCore.isLoaded` mencoba load `.so`; `AdaptiveResourceManager` klasifikasi perangkat.
3. Pemuatan dokumen: `ProjectRepository` memuat proyek; `DocumentModels` dibangun.
4. Import gambar/PSD: `ImageImportProcessor` / `PsdParser` -> model layer -> compositor.
5. Pengelolaan layer: `LayerTreeOps` + `KromaViewModel`.
6. Proses editing: brush/eraser/retouch/text memodifikasi bitmap layer.
7. Rendering canvas: `CompositorEngine` + `CanvasViewport`.
8. Penyimpanan dokumen: `ProjectRepository` + `AtomicFiles`.
9. Export hasil: `PsdExporter` / `GifEncoder`.

Fungsi spesifik di luar yang tercantum di atas: Belum terverifikasi (perlu inspeksi source lebih lanjut).

## F. Dependency Mapping

### Dependency internal

- UI -> KromaViewModel -> engine packages -> native bridge.
- Engine retouch -> engine model, render.
- Parser -> model, binary reader.

### Dependency eksternal (aktif)

- AndroidX Compose, lifecycle, activity, work-runtime-ktx.
- Kotlin coroutines.
- ONNX Runtime Android.
- Firebase BOM (platform, sebagian fitur dikomentari).

### Rust crates

- jni 0.21 (target Android).
- Tidak ada crate eksternal lain pada Cargo.toml yang terinspeksi.

### Native dependencies

- NDK 27.2.12479018, CMake 3.22.1.

### Build tools

- Gradle 9.1.1 AGP, Kotlin 2.4.21, KSP, Google Services plugin.
- Rust toolchain + cargo-ndk.

### CI/CD workflows

- `.github/workflows/android-build.yml`
- `.github/workflows/android-release.yml`
- `.github/workflows/core-ci.yml`
- `.github/workflows/export-manga-lama.yml`
- `.github/workflows/ios-build.yml`

## G. Critical Components

- `KromaViewModel.kt`: kompleksitas tinggi, banyak dependency.
- `CompositorEngine.kt` + `LayerStyleRenderer.kt`: rendering core.
- `PsdParser.kt` + Rust psd_*: import/export kompleks.
- `NativeRustCore.kt`: jembatan ke native; fallback Kotlin.
- `BrushEngine.kt` + `BrushStrokeSession.kt`: performa rendering stroke.
- `ResourceManager.kt` / `MemoryBudget.kt`: manajemen memori.

Potensi bottleneck: rendering canvas pada UI thread untuk stroke aktif (LiveInk). Potensi duplikasi: engine C++ legacy vs Rust (legacy dinonaktifkan default). Modul yang saling bergantung erat: UI components dengan KromaViewModel.

## H. Checklist Cakupan Dokumentasi

- [x] Semua direktori proyek memiliki README.md (kecuali excluded).
- [x] README lokal spesifik per direktori.
- [x] Struktur direktori di peta.md sesuai repository.
- [x] Tautan relatif antar dokumen.
- [x] Dependency dan data flow terdokumentasi.
- [ ] Verifikasi runtime perilaku: Belum dilakukan (tidak menjalankan app).

## I. Maintenance Rules

- Setiap direktori bertanggung jawab atas README-nya.
- `peta.md` adalah pusat navigasi.
- Perubahan arsitektur harus dicatat di README lokal terkait dan peta.md.
- Lihat `AGENTS.md` untuk aturan pembaruan dokumentasi oleh agent.
- Jangan duplikasi penjelasan panjang; gunakan tautan.

## Related

- [README.md (root)](README.md)
- [AGENTS.md](AGENTS.md)

## Perubahan v1.2.35-fix

- Perbaikan gestur, ketukan, keamanan simpan, kotak teks, hit-test freeform, dan unit test TextHitTest.
