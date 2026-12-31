# parser

## Overview

Parser file Photoshop dan Adobe: PSD, ATN, ASL, ABR, GRD, PAT, LUT.

## Responsibilities

- Membaca dan menulis format Photoshop.
- Pemetaan adjustment dan teks PSD.

## Directory Structure

- `AtnAslAbrParsers.kt`
- `AtnAslWriter.kt`
- `BinaryReader.kt`
- `GrdPatLutParsers.kt`
- `PsdAdjustmentMapper.kt`
- `PsdParser.kt`
- `PsdTextMapper.kt`

## Important Files

- `PsdParser.kt`
- `BinaryReader.kt`

## Architecture

Dipanggil saat import/export PSD.

## Dependencies

Kotlin IO, model.

## Data Flow

File -> parser -> model layer.

## Integration

ProjectRepository, export.

## Notes

Kompatibilitas: `docs/psd-compatibility-matrix.md`.

## Related Modules

- [../README.md](../README.md)
- [../export/README.md](../export/README.md)
- [../../../../../../../../docs/psd-compatibility-matrix.md](../../../../../../../../docs/psd-compatibility-matrix.md)
