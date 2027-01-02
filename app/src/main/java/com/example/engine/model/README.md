# model

## Overview

Model data dokumen, layer, blend, crop, ruler, text, tool visibility.

## Responsibilities

- Mendefinisikan struktur data utama aplikasi.

## Directory Structure

- `ActionsAndStylesModels.kt`
- `BlendMode.kt`
- `BrushAdvancedSettings.kt`
- `CompatibilityTier.kt`
- `CropOps.kt`
- `DocumentModels.kt`
- `LayerTreeOps.kt`
- `RulerModels.kt`
- `TextSpanOps.kt`
- `TextTransformMath.kt`
- `ToolVisibilityConfig.kt`

## Important Files

- `DocumentModels.kt`
- `LayerTreeOps.kt`
- `BlendMode.kt`

## Architecture

Digunakan oleh engine dan UI.

## Dependencies

Kotlin stdlib.

## Data Flow

Data mengalir melalui model ini.

## Integration

Semua modul.

## Notes

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [../render/README.md](../render/README.md)
## Catatan Perubahan Terbaru (v1.2.35-fix)

- TextHitTest, TextOutlinesOverlay, dan overlay teks diperbarui untuk hit-test dan tampilan kotak teks.
