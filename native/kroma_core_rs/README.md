# kroma_core_rs

## Overview

Crate Rust utama: engine terpadu (blend, filter, brush stabilizer, PSD, text script, inpaint core).

## Responsibilities

- Menyediakan `libkroma_core_rs.so`.
- JNI bridge ke Kotlin.

## Directory Structure

- `Cargo.toml`
- `src/` — Source Rust.
- `testdata/` — Data uji.

## Important Files

- `src/lib.rs`
- `src/jni_bridge/`

## Architecture

cdylib + rlib, JNI on Android.

## Dependencies

jni 0.21 (Android).

## Data Flow

Kotlin NativeRustCore -> JNI -> Rust.

## Integration

app build via cargo-ndk.

## Notes

Tidak ada crate eksternal lain.

## Related Modules

- [../README.md](../README.md)
- [src/README.md](src/README.md)
- [../../app/src/main/java/com/example/engine/core/NativeRustCore.kt](../../app/src/main/java/com/example/engine/core/NativeRustCore.kt)
