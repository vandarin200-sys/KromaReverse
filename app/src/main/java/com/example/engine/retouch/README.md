# retouch

## Overview

Engine retouch: selection, transform, inpaint, flood fill, tone, perspective, patch remove, contour.

## Responsibilities

- Seleksi, transform bebas, perspektif.
- Inpainting dan patch remove.
- Tone retouch.

## Directory Structure

- `ContourImagineEngine.kt`
- `FloodFillEngine.kt`
- `FreeTransformGeometry.kt`, `FreeTransformSession.kt`
- `Homography.kt`
- `ImageDecoderService.kt`, `ImageImportProcessor.kt`
- `InpaintCore.kt`
- `NativeRustRemoveEngine.kt`
- `OnnxLamaEngine.kt`
- `PanelBoundaryInpainter.kt`
- `PatchRemoveEngine.kt`
- `PerspectiveTransformEngine.kt`
- `RetouchModels.kt`
- `SelectionEngine.kt`
- `TextFreeform.kt`
- `ToneRetouchEngine.kt`

## Important Files

- `SelectionEngine.kt`
- `FreeTransformSession.kt`
- `PatchRemoveEngine.kt`
- `InpaintCore.kt`

## Architecture

Dipanggil dari UI retouch sheets.

## Dependencies

Android graphics, ONNX, native remove.

## Data Flow

Gambar -> retouch -> gambar.

## Integration

UI components retouch.

## Notes

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [../../ui/components/RetouchSheets.kt](../../ui/components/RetouchSheets.kt)
- [../../../../../../../../native/kroma_remove_rs/README.md](../../../../../../../../native/kroma_remove_rs/README.md)
