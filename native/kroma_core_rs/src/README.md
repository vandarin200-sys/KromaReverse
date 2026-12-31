# src

## Overview

Source Rust core.

## Responsibilities

- Modul: adjust, blend, motion_predictor, brush, filters, gif_encode, inpaint_core, psd_*, retouch, shader_ops, text_script.

## Directory Structure

- `lib.rs`
- `adjust.rs`, `blend.rs`, `brush.rs`, `filters.rs`, `gif_encode.rs`, `inpaint_core.rs`
- `motion_predictor.rs`, `psd_adjust.rs`, `psd_bin.rs`, `psd_doc.rs`, `psd_parse.rs`, `psd_preserve.rs`, `psd_text.rs`
- `retouch.rs`, `shader_ops.rs`, `text_script.rs`
- `jni_bridge/` (mod.rs + core/gif_psd/inpaint/pixel/psd_parse/psd_text/shader_ops)

## Important Files

- `lib.rs`
- `jni_bridge/mod.rs`

## Architecture

Modul Rust.

## Dependencies

jni (Android).

## Data Flow

JNI calls.

## Integration

Kotlin.

## Notes

Belum terverifikasi detail tiap modul.

## Related Modules

- [../README.md](../README.md)
- [jni_bridge/README.md](jni_bridge/README.md)
