# main

## Overview

Source production aplikasi: kode Kotlin/Java, native C++, manifest, dan resources.

## Responsibilities

- Menyimpan entry point Activity, engine, UI, native bridge.
- Menyimpan resources Android.

## Directory Structure

- `AndroidManifest.xml` — Manifest.
- `cpp/` — Native C++ (opsional).
- `java/` — Source Kotlin/Java.
- `res/` — Resources.

## Important Files

- `AndroidManifest.xml`

## Architecture

Entry point `com.example.MainActivity`.

## Dependencies

Mengikuti build.gradle.kts.

## Data Flow

Production code + resources -> APK.

## Integration

Terhubung ke test modules.

## Notes

Tidak ada.

## Related Modules

- [../README.md](../README.md)
- [java/README.md](java/README.md)
- [cpp/README.md](cpp/README.md)
- `res/` (Android resources; README omitted to avoid AAPT resource-name validation failures)
