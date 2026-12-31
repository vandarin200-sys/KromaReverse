# filter

## Overview

Studio filter engine dan model.

## Responsibilities

- Menerapkan filter studio (10 kernel) dengan parameter.

## Directory Structure

- `StudioFilterEngine.kt`
- `StudioFilterModels.kt`

## Important Files

- `StudioFilterEngine.kt`

## Architecture

Dipanggil dari UI filter panel; native opsional.

## Dependencies

Android graphics, native shader ops.

## Data Flow

Gambar -> filter -> gambar.

## Integration

UI `FiltersStudioPanel.kt`.

## Notes

Belum terverifikasi daftar filter.

## Related Modules

- [../README.md](../README.md)
- [../../ui/components/FiltersStudioPanel.kt](../../ui/components/FiltersStudioPanel.kt)
