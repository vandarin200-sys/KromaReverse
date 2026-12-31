# native

## Overview

Native code: C++ legacy dan Rust crates.

## Responsibilities

- Workspace Rust dengan 3 crate.
- kroma_core C++ (headers, shaders, src, tests).

## Directory Structure

- `Cargo.toml` — Workspace Rust.
- `kroma_core/` — C++ core (legacy/paritas).
- `kroma_core_rs/` — Rust core unified.
- `kroma_remove_rs/` — Rust inpainting.
- `kroma_update_rs/` — Rust update verification.

## Important Files

- `Cargo.toml`

## Architecture

Native libs dibuild via cargo-ndk.

## Dependencies

Rust, jni 0.21.

## Data Flow

cargo-ndk -> .so -> app/jniLibs.

## Integration

Kotlin native bridges.

## Notes

Tidak ada Cargo.lock (Belum terverifikasi).

## Related Modules

- [../README.md](../README.md)
- [../peta.md](../peta.md)
- [kroma_core_rs/README.md](kroma_core_rs/README.md)
