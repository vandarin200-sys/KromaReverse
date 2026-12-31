# app

## Overview

Modul aplikasi Android utama KromaReverse. Berisi source code Kotlin/Java, resources, native C++ entry, dan konfigurasi build modul.

## Responsibilities

- Host aplikasi Android (`:app`).
- Menyimpan UI Compose, engine, tests, resources.
- Konfigurasi build modul (Gradle Kotlin DSL).

## Directory Structure

- `src/` — Source code dan resources.
- `build.gradle.kts` — Konfigurasi modul app.
- `proguard-rules.pro` — Aturan ProGuard/R8.
- `.gitignore` — Abaikan file build lokal.

## Important Files

- `build.gradle.kts` — SDK, dependencies, native build options.
- `src/main/AndroidManifest.xml` — Manifest aplikasi.

## Architecture

Modul tunggal `:app`. Entry point Activity `com.example.MainActivity`.

## Dependencies

- AndroidX, Compose, ONNX Runtime, WorkManager, Firebase (opsional).
- Rust `.so` di `src/main/jniLibs` (hasil build).

## Data Flow

Build menghasilkan APK dengan resources dan native libs.

## Integration

Terhubung ke workspace Rust via cargo-ndk output.

## Notes

Native C++ hanya aktif dengan flag Gradle tertentu.

## Related Modules

- [../README.md](../README.md)
- [../peta.md](../peta.md)
- [src/README.md](src/README.md)
