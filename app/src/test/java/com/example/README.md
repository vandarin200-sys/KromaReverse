# example

## Overview

Unit test utama aplikasi (`com.example`).

## Responsibilities

- Menyimpan banyak test engine/UI.

## Directory Structure

- Banyak file `*Test.kt` (BlendCompositing, Brush, Canvas, Comic, Compositor, DocumentInvalidation, EngineLayerPlacement, KromaEngine, LayerStyleCompatibility, LayerTreeOps, LiveInk, MemoryBudget, MotionPredictor, PatchRemove, PerspectiveTransform, Phase6And7, ProjectRepositoryRoundTrip, PsdLargeLayerImport, PsdTextMapper, PsdTextPosition, ResourceEfficiency, StrokeGeometry, StrokePerformance, StudioFilter, TextColorAudit, TextManagement, TextWarp, TileGrid, ToneRetouch, ToolVisibilityConfig, UpdateSystem).
- `engine/` — Test subpackage.

## Important Files

- `KromaEngineTest.kt`
- `ProjectRepositoryRoundTripTest.kt`

## Architecture

Robolectric tests.

## Dependencies

JUnit, Robolectric.

## Data Flow

Gradle menjalankan.

## Integration

CI.

## Notes

Cakupan Belum terverifikasi.

## Related Modules

- [../../../README.md](../../../README.md)
- [engine/README.md](engine/README.md)
