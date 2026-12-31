# kroma_update_rs

## Overview

Crate Rust verifikasi update (SHA-256, integritas).

## Responsibilities

- Streaming SHA-256, file integrity, JNI bridge.

## Directory Structure

- `Cargo.toml`
- `src/` (`integrity.rs`, `jni_bridge.rs`, `lib.rs`, `sha256.rs`)

## Important Files

- `src/lib.rs`

## Architecture

cdylib + rlib.

## Dependencies

jni 0.21.

## Data Flow

Kotlin NativeUpdateCore -> JNI -> Rust.

## Integration

app build.

## Notes

Belum terverifikasi.

## Related Modules

- [../README.md](../README.md)
- [src/README.md](src/README.md)
- [../../app/src/main/java/com/example/update/NativeUpdateCore.kt](../../app/src/main/java/com/example/update/NativeUpdateCore.kt)
