# kroma_remove_rs

## Overview

Crate Rust inpainting on-device.

## Responsibilities

- Multi-scale PatchMatch, Poisson blending, neural backend hook.

## Directory Structure

- `Cargo.toml`
- `src/` (`exemplar.rs`, `lib.rs`, `local_ai.rs`, `model_pack.rs`)

## Important Files

- `src/lib.rs`

## Architecture

cdylib + rlib.

## Dependencies

jni 0.21.

## Data Flow

Kotlin NativeRustRemoveEngine -> JNI -> Rust.

## Integration

app build.

## Notes

Belum terverifikasi detail.

## Related Modules

- [../README.md](../README.md)
- [src/README.md](src/README.md)
- [../../app/src/main/java/com/example/engine/retouch/NativeRustRemoveEngine.kt](../../app/src/main/java/com/example/engine/retouch/NativeRustRemoveEngine.kt)
