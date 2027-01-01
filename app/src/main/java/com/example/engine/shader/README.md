# shader

## Overview

Compositor, layer style renderer, AGSL blend shaders, text renderer/warp, native pixel engine.

## Responsibilities

- Menggabungkan layer (compositing).
- Menerapkan layer style.
- Rendering teks dan warp.

## Directory Structure

- `ActionRunner.kt`
- `AgslBlendShaders.kt`
- `CompositorEngine.kt`
- `DiffValidator.kt`
- `LayerStyleRenderer.kt`
- `NativePixelEngine.kt`
- `StrokeDilation.kt`
- `TextRenderer.kt`
- `TextWarpEngine.kt`

## Important Files

- `CompositorEngine.kt`
- `LayerStyleRenderer.kt`
- `AgslBlendShaders.kt`

## Architecture

Core rendering path.

- `CompositorEngine.composite` menyimpan cache konten layer raster per kunci `layer.id + bitmap.generationId + ukuran preview + penempatan` (LruCache berbatas byte, diatur lewat `configureLayerCache`). Layer yang tidak berubah tidak dibaca ulang dari Bitmap.
- Setiap composite yang punya `Job` memakai token render per kanal (`NativePixelEngine.newRenderToken(channel)`; 0 = preview UI, 1 = worker kuas). Composite yang lebih baru pada kanal yang sama menaikkan token sehingga blend native lama berhenti lebih awal lewat `nativeBlendBitmapCancellable`.

## Dependencies

Android graphics, AGSL.

## Data Flow

Layer -> compositor -> canvas.

## Integration

Render, UI.

## Notes

- `configureLayerCache` dipanggil `KromaViewModel` saat init sesuai `AdaptiveBudget`; `clearLayerCaches` dipanggil saat memori rendah dan `onCleared`.
- `nativeBlendBitmap` lama tetap ada untuk kompatibilitas dengan library native yang belum memuat entry point cancellable.
- `ActionRunner`: bitmap yang dipakai sebagai lapisan tempel (hasil CAF yang di-upscale) atau yang pikselnya dihapus wajib `setHasAlpha(true)`. Salinan foto/screenshot tetap bertanda tanpa alpha, sehingga area transparannya bisa menimpa gambar asli.
- `ActionRunner` mengikuti perilaku Photoshop: Color Range hanya memilih di dalam seleksi aktif, seleksi ikut bergeser saat Canvas Size, Contract/Expand tanpa seleksi menghentikan action, dan Align dilewati bila Place sebelumnya dilewati.

## Related Modules

- [../README.md](../README.md)
- [../render/README.md](../render/README.md)
