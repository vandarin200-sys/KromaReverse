# cpp

## Overview

Native C++ opsional: legacy pixel engine dan helper auto-update.

## Responsibilities

- Menyediakan `libkroma_update_jni.so` (helper update) jika diaktifkan.
- Menyediakan legacy `libkroma_native.so` pixel engine (dinonaktifkan default).

## Directory Structure

- `CMakeLists.txt` — Konfigurasi CMake.
- `kroma_native.cpp` — Legacy pixel engine.
- `update_native.cpp` — Helper auto-update (JNI).

## Important Files

- `CMakeLists.txt`
- `update_native.cpp`

## Architecture

CMake build, diaktifkan via flag Gradle `enableUpdateCpp`/`enableNativeCpp`.

## Dependencies

- NDK, CMake 3.22.1, log library.

## Data Flow

CMake -> shared library .so -> JNI.

## Integration

Dipanggil dari Kotlin update module (helper).

## Notes

Legacy engine dinonaktifkan; runtime utama Rust.

## Related Modules

- [../../README.md](../../README.md)
- [../java/com/example/update/README.md](../java/com/example/update/README.md)
- [../../../../native/README.md](../../../../native/README.md)
