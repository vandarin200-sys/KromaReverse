# core

## Overview

Jembatan ke native Rust dan manajemen resource/memori.

## Responsibilities

- `NativeRustCore`: JNI bridge ke `libkroma_core_rs.so` dengan fallback Kotlin.
- `ResourceManager`: klasifikasi perangkat dan budget memori.

## Directory Structure

- `NativeRustCore.kt` — JNI bridge.
- `ResourceManager.kt` — Adaptive budget & snapshot.

## Important Files

- `NativeRustCore.kt`
- `ResourceManager.kt`

## Architecture

Native dipanggil opsional; fallback jika .so tidak ada.

## Dependencies

JNI, Android ActivityManager.

## Data Flow

Engine -> NativeRustCore -> native .so.

## Integration

Digunakan banyak engine.

## Notes

Tidak ada native .so pada repo source (hasil build).

## Related Modules

- [../README.md](../README.md)
- [../../../../../../../../native/kroma_core_rs/README.md](../../../../../../../../native/kroma_core_rs/README.md)
