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

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [../shader/README.md](../shader/README.md)
