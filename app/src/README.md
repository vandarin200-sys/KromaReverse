# src

## Overview

Direktori source Android yang berisi test, main source, dan resources.

## Responsibilities

- Memisahkan kode production (`main`) dan test (`test`, `androidTest`).

## Directory Structure

- `main/` — Kode production dan resources.
- `test/` — Unit test (Robolectric).
- `androidTest/` — Instrumented test.

## Important Files

Tidak ada file langsung; lihat subdirektori.

## Architecture

Struktur standar proyek Android.

## Dependencies

Mengikuti `app/build.gradle.kts`.

## Data Flow

Kode dikompilasi oleh Gradle ke APK.

## Integration

Terhubung ke build system.

## Notes

Tidak ada.

## Related Modules

- [../README.md](../README.md)
- [main/README.md](main/README.md)
- [test/README.md](test/README.md)
- [androidTest/README.md](androidTest/README.md)
