# data

## Overview

Repository data dan manajemen file/proyek/font/preset.

## Responsibilities

- Proyek: load/save, grouping.
- Font: repository, finder.
- Preset studio, action/style library.
- Atomic file writes.

## Directory Structure

- `ActionStyleLibraryRepository.kt`
- `AtomicFiles.kt`
- `FontFinderMatch.kt`, `FontFinderRepository.kt`
- `FontRepository.kt`
- `ProjectRepository.kt`
- `StudioPresets.kt`
- `TextManagementRepository.kt`

## Important Files

- `ProjectRepository.kt`
- `AtomicFiles.kt`
- `FontRepository.kt`

## Architecture

File-based persistence (tanpa Room aktif).

## Dependencies

Android content resolver, coroutines.

## Data Flow

UI -> repository -> file system.

## Integration

ViewModel dan UI.

## Notes

Room dependency dikomentari.

## Related Modules

- [../README.md](../README.md)
- [../../ui/KromaViewModel.kt](../../ui/KromaViewModel.kt)
