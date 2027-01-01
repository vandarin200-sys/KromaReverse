# render

## Overview

Rendering, invalidation, tile grid, memory budget, preview cache.

## Responsibilities

- Mengelola invalidation dokumen.
- Tile grid untuk rendering efisien.
- Memory budget dan preview cache.

## Directory Structure

- `DocumentInvalidationManager.kt`
- `HistoryPreviewCache.kt`
- `MemoryBudget.kt`
- `TileGrid.kt`

## Important Files

- `DocumentInvalidationManager.kt`
- `TileGrid.kt`
- `MemoryBudget.kt`

## Architecture

Digunakan oleh compositor dan UI.

## Dependencies

Android graphics.

## Data Flow

Layer -> tile -> canvas.

## Integration

Compositor, ViewModel.

## Notes

- `HistoryPreviewCache` memakai kesamaan nilai pada kunci (`docKey` = signature isi dokumen dari `KromaViewModel.historySignature`, plus `renderKey`), bukan identitas objek, sehingga pratinjau tetap cocok setelah `doc.copy()`.
- `TileGrid` dan `DocumentInvalidationManager` masih berupa model pasif; compositor belum menggambar per tile. Lihat peta.md bagian potensi bottleneck.

## Related Modules

- [../README.md](../README.md)
- [../shader/README.md](../shader/README.md)
