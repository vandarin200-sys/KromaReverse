# export

## Overview

Ekspor dokumen ke PSD dan GIF.

## Responsibilities

- `PsdExporter`: ekspor PSD.
- `GifEncoder`: ekspor GIF.

## Directory Structure

- `GifEncoder.kt`
- `PsdExporter.kt`

## Important Files

- `PsdExporter.kt`
- `GifEncoder.kt`

## Architecture

Dipanggil dari ViewModel saat export.

## Dependencies

Android graphics, parser models.

## Data Flow

Dokumen -> encoder -> file.

## Integration

UI export dialog.

## Notes

Belum terverifikasi detail format.

## Related Modules

- [../README.md](../README.md)
- [../parser/README.md](../parser/README.md)
