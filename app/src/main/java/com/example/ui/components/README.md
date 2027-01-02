# components

## Overview

Komponen UI Compose: panel, sheet, overlay, viewport canvas.

## Responsibilities

- Menyediakan UI untuk alat, layer, filter, teks, transform, dll.

## Directory Structure

Daftar file (ringkas): `CanvasViewport.kt`, `LayersAtelierPanel.kt`, `BrushPickerPanel.kt`, `ColorPickerPanel.kt`, `FiltersStudioPanel.kt`, `TextManagementTabs.kt`, `FreeTransformOverlay.kt`, `PerspectiveTransformOverlay.kt`, `ImagePlacementOverlay.kt`, `VectorPathOverlay.kt`, `TextToolOverlay.kt`, `LandingScreen.kt`, `BottomDock.kt`, dll.

## Important Files

- `CanvasViewport.kt` — Input pointer canvas.
- `LayersAtelierPanel.kt` — Panel layer.
- `ActionsStudioPanel.kt` — Layar Actions: tombol rekam/buat dan daftar action satu per baris berikut langkahnya.
- `ToolbarSlotRenderer.kt` / `ToolbarLayoutEditor.kt`.

## Architecture

Compose components.

## Dependencies

Compose, Material3.

## Data Flow

User -> component -> ViewModel.

## Integration

MainActivity, KromaViewModel.

## Notes

Banyak file; detail Belum terverifikasi.

## Related Modules

- [../README.md](../README.md)
- [../../engine/README.md](../../engine/README.md)
## Catatan Perubahan Terbaru (v1.2.35-fix)

- TextHitTest, TextOutlinesOverlay, dan overlay teks diperbarui untuk hit-test dan tampilan kotak teks.
- Commit editor dan transform teks langsung diterapkan; composite dirender di belakang dan overlay menggambar teks sementara. Ketuk area kosong menutup editor dan melepas seleksi.
