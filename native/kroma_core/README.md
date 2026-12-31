# kroma_core

## Overview

C++ native core (legacy/paritas): headers, shaders, src, tests.

## Responsibilities

- Menyediakan referensi C++ untuk parser, compositor, memory, retouch.

## Directory Structure

- `docs/` — Tool parity matrix.
- `include/kroma/` — Headers.
- `shaders/` — GLSL/Metal shaders.
- `src/` — Source C++.
- `tests/` — Test harness.

## Important Files

- `docs/tool_parity_matrix.md`

## Architecture

C++20, opsional.

## Dependencies

C++20, shader compilers (Belum terverifikasi).

## Data Flow

Belum digunakan default (legacy).

## Integration

Hanya jika flag enableNativeCpp.

## Notes

Runtime utama Rust.

## Related Modules

- [../README.md](../README.md)
- [src/README.md](src/README.md)
