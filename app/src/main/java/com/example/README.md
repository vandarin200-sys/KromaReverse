# example

## Overview

Package utama aplikasi (`com.example`). Berisi MainActivity, engine, UI, security, update.

## Responsibilities

- Host seluruh kode aplikasi.

## Directory Structure

- `MainActivity.kt` — Entry point Activity.
- `engine/` — Engine pemrosesan.
- `security/` — Keamanan APK.
- `ui/` — UI Compose.
- `update/` — Auto-update.

## Important Files

- `MainActivity.kt`

## Architecture

Entry point Compose.

## Dependencies

AndroidX, Compose.

## Data Flow

Activity -> Compose UI -> ViewModel.

## Integration

Mengorkestrasi seluruh modul.

## Notes

MainActivity sangat besar (~2685 baris).

- Semua pemilih gambar di `MainActivity` memakai pemilih berkas sistem (`OpenDocument`/`OpenMultipleDocuments`, `image/*`), bukan Photo Picker, supaya berkas di penyimpanan bisa dipilih.

## Related Modules

- [../../../README.md](../../../README.md)
- [engine/README.md](engine/README.md)
- [ui/README.md](ui/README.md)
- [update/README.md](update/README.md)
- [security/README.md](security/README.md)
