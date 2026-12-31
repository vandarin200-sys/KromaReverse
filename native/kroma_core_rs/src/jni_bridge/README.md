# jni_bridge

## Overview

Jembatan JNI Rust-Android.

## Responsibilities

- `mod.rs`, `core.rs`, `gif_psd.rs`, `inpaint.rs`, `pixel.rs`, `psd_parse.rs`, `psd_text.rs`, `shader_ops.rs`.

## Directory Structure

- `mod.rs`
- `core.rs`
- `gif_psd.rs`
- `inpaint.rs`
- `pixel.rs`
- `psd_parse.rs`
- `psd_text.rs`
- `shader_ops.rs`

## Important Files

- `mod.rs`

## Architecture

JNI.

## Dependencies

jni crate.

## Data Flow

Kotlin -> JNI -> Rust.

## Integration

NativeRustCore.

## Notes

Belum terverifikasi.

## Related Modules

- [../../README.md](../../README.md)
- [../../../../app/src/main/java/com/example/engine/core/NativeRustCore.kt](../../../../app/src/main/java/com/example/engine/core/NativeRustCore.kt)
