# ui

## Overview

UI Compose, ViewModel utama, komponen, theme, update dialog.

## Responsibilities

- `KromaViewModel`: state dan orkestrasi.
- Komponen panel/overlay/sheet.
- Theme.

## Directory Structure

- `KromaViewModel.kt`
- `components/` — Komponen UI.
- `theme/` — Tema.
- `update/` — Dialog update.

## Important Files

- `KromaViewModel.kt`

## Architecture

Compose + ViewModel.

## Dependencies

Compose, coroutines, engine.

## Data Flow

User input -> ViewModel -> engine -> UI.

## Integration

MainActivity.

## Notes

KromaViewModel sangat besar.

## Related Modules

- [../README.md](../README.md)
- [../MainActivity.kt](../MainActivity.kt)
- [components/README.md](components/README.md)
## Catatan Perubahan Terbaru (v1.2.35-fix)

- TextHitTest, TextOutlinesOverlay, dan overlay teks diperbarui untuk hit-test dan tampilan kotak teks.
- Commit editor dan transform teks langsung diterapkan; composite dirender di belakang dan overlay menggambar teks sementara. Ketuk area kosong menutup editor dan melepas seleksi.
- Selama alat Teks/Pan, deretan teks polos teratas (maks. 60) dikeluarkan dari composite dan digambar overlay agar geser/putar/skala tanpa jeda.
