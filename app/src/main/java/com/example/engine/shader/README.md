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

## Dependencies

Android graphics, AGSL.

## Data Flow

Layer -> compositor -> canvas.

## Integration

Render, UI.

## Notes

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [../render/README.md](../render/README.md)
