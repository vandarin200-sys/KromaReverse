# workflows

## Overview

Kumpulan workflow GitHub Actions untuk CI/CD KromaReverse.

## Responsibilities

- Build dan uji aplikasi Android.
- Build library Rust native untuk Android.
- Rilis APK dan metadata update bertanda tangan.
- Pengujian core Rust.
- Build iOS (Belum terverifikasi).

## Directory Structure

- `android-build.yml`
- `android-release.yml`
- `core-ci.yml`
- `export-manga-lama.yml`
- `ios-build.yml`

## Important Files

- `android-build.yml` — Build debug APK, setup NDK/Rust, cache.
- `android-release.yml` — Release penuh dengan signing dan update metadata.
- `core-ci.yml` — Tes Rust core.
- `export-manga-lama.yml` — Pipeline ekspor manga LaMa.
- `ios-build.yml` — Build iOS (Belum terverifikasi).

## Architecture

Pipeline eksternal; tidak memengaruhi runtime app.

## Dependencies

- actions/checkout, setup-java, setup-gradle, rust-toolchain, cargo-ndk.

## Data Flow

Push/PR/tag -> job build/test -> artefak di-upload.

## Integration

Memanggil `./gradlew`, `cargo ndk`, script Python.

## Notes

Sebagian job memerlukan secrets (keystore, sertifikat iOS).

## Related Modules

- [../../README.md](../../README.md)
- [../../peta.md](../../peta.md)
