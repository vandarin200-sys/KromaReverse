# engine

## Overview

Inti engine pemrosesan gambar KromaReverse: brush, render, shader, parser, retouch, model, data, export, filter, text, comic, core.

## Responsibilities

- Menyediakan logika pemrosesan gambar di luar UI.
- Menjembatani UI dengan native Rust.

## Directory Structure

- `brush/` — Brush & eraser.
- `comic/` — Comic & vector.
- `core/` — Native bridge & resource manager.
- `data/` — Repository data.
- `export/` — Export PSD/GIF.
- `filter/` — Studio filter.
- `model/` — Model data.
- `parser/` — Parser file Photoshop.
- `render/` — Rendering & memory.
- `retouch/` — Retouch & transform.
- `shader/` — Compositor & shader.
- `text/` — Teks.

## Important Files

Tidak ada file langsung.

## Architecture

Engine dipanggil oleh `KromaViewModel`.

## Dependencies

Android graphics, coroutines, native bridge.

## Data Flow

UI -> ViewModel -> engine -> native (opsional).

## Integration

Terhubung ke UI dan native.

## Notes

Kompleksitas tinggi.

## Related Modules

- [../README.md](../README.md)
- [../ui/KromaViewModel.kt](../ui/KromaViewModel.kt)
- [../peta.md](../../../../../../../peta.md)
