# update

## Overview

Sistem auto-update dari GitHub Releases.

## Responsibilities

- Pemeriksaan update, download, verifikasi, instalasi.
- Native update core.

## Directory Structure

- `NativeUpdateCore.kt`, `NativeUpdateHelper.kt`
- `UpdateChecker.kt`, `UpdateDownloadService.kt`, `UpdateDownloader.kt`
- `UpdateHttp.kt`, `UpdateInstaller.kt`, `UpdateInstallReceiver.kt`
- `UpdateManager.kt`, `UpdateMetadataParser.kt`, `UpdateModels.kt`
- `UpdatePreferences.kt`, `UpdateSigningPayload.kt`
- `UpdateCheckWorker.kt`

## Important Files

- `UpdateManager.kt`
- `UpdateChecker.kt`
- `UpdateInstaller.kt`

## Architecture

WorkManager + service download.

## Dependencies

WorkManager, coroutines, native update.

## Data Flow

Cek release -> download APK -> verifikasi -> instal.

## Integration

UI update, security.

## Notes

Detail Belum terverifikasi.

## Related Modules

- [../README.md](../README.md)
- [../security/README.md](../security/README.md)
- [../../../../../../../native/kroma_update_rs/README.md](../../../../../../../native/kroma_update_rs/README.md)
