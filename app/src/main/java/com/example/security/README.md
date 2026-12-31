# security

## Overview

Inspeksi dan verifikasi tanda tangan APK.

## Responsibilities

- `ApkSignatureInspector`, `SignatureVerifier`.

## Directory Structure

- `ApkSignatureInspector.kt`
- `SignatureVerifier.kt`

## Important Files

- `SignatureVerifier.kt`

## Architecture

Digunakan oleh update system.

## Dependencies

Android PackageManager.

## Data Flow

APK -> inspector -> hasil.

## Integration

Update module.

## Notes

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [../update/README.md](../update/README.md)
