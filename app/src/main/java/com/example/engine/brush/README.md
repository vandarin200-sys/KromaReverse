# brush

## Overview

Engine brush dan eraser: stabilizer, geometry stroke, session bitmap, live ink, preview.

## Responsibilities

- Merender stroke brush dan eraser.
- Mengelola session bitmap kerja.
- Stabilisasi dan prediksi gerakan.

## Directory Structure

- `BrushEngine.kt` — Renderer tip brush (20+ style).
- `BrushStabilizer.kt` — Smoothing eksponensial.
- `BrushStrokeSession.kt` — Bitmap kerja, commit.
- `EraserEngine.kt` — Eraser (DST_OUT).
- `LiveInk.kt` — Overlay stroke aktif.
- `MotionPredictor.kt` — Prediksi gerakan.
- `StrokeGeometry.kt` — Resampler Catmull-Rom.
- `StrokePreview.kt` — Dirty-rect blit.

## Important Files

- `BrushEngine.kt`, `BrushStrokeSession.kt`, `StrokeGeometry.kt`.

## Architecture

Dipanggil dari ViewModel saat stroke brush/eraser.

## Dependencies

Android Canvas, native stabilizer (opsional).

## Data Flow

Pointer input -> stabilizer -> geometry -> stamps -> bitmap -> commit.

## Integration

CanvasViewport -> ViewModel -> brush engine.

## Notes

Audit: `docs/BRUSH_ENGINE_AUDIT.md`.

## Related Modules

- [../README.md](../README.md)
- [../../ui/components/CanvasViewport.kt](../../ui/components/CanvasViewport.kt)
- [../../../../../../../../docs/BRUSH_ENGINE_AUDIT.md](../../../../../../../../docs/BRUSH_ENGINE_AUDIT.md)
