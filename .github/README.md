# .github

## Overview

Direktori konfigurasi GitHub, termasuk workflow CI/CD untuk build, release, dan pengujian.

## Responsibilities

- Menyimpan definisi workflow GitHub Actions.
- Mengatur pipeline build Android, Rust core, release APK, dan build iOS (eksperimental/Belum terverifikasi).

## Directory Structure

- `workflows/` — File workflow GitHub Actions.

## Important Files

- `workflows/android-build.yml` — Build debug APK dan Rust core.
- `workflows/android-release.yml` — Release APK bertanda tangan + metadata update.
- `workflows/core-ci.yml` — Pengujian core Rust.
- `workflows/export-manga-lama.yml` — Ekspor manga LaMa.
- `workflows/ios-build.yml` — Build iOS (Belum terverifikasi ada source iOS).

## Architecture

Tidak bagian dari runtime aplikasi. Hanya otomasi build/release.

## Dependencies

- GitHub Actions, Android SDK/NDK, Rust toolchain, Gradle.

## Data Flow

Kode push/tag -> workflow -> artefak (APK/IPA/metadata).

## Integration

Menggunakan `gradlew`, `cargo`, `scripts/generate-update-metadata.py`.

## Notes

Workflow bergantung pada secrets GitHub (keystore, dll).

## Related Modules

- [../README.md](../README.md)
- [../peta.md](../peta.md)
- [workflows/README.md](workflows/README.md)
