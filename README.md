<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="KromaReverse logo" width="112" height="112">
</p>

<h1 align="center">KromaReverse</h1>

<p align="center">
  A darkroom-style mobile studio for importing, inspecting, editing, compositing, and validating Photoshop assets (PSD/PSB, ATN, ASL, ABR, GRD, PAT, CUBE LUT), with offline retouch and inpainting tools.
</p>

<p align="center">
  <a href="https://github.com/vandarin200-sys/KromaReverse/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/vandarin200-sys/KromaReverse"></a>
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/license-MIT-2c7a2c"></a>
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-6a3fb5">
  <img alt="Built with Kotlin" src="https://img.shields.io/badge/built%20with-Kotlin-b35900">
  <img alt="Native engine in Rust" src="https://img.shields.io/badge/native-Rust-b7410e">
</p>

<p align="center">
  <b><a href="https://github.com/vandarin200-sys/KromaReverse/releases/latest">Download</a></b> ·
  <b><a href="https://github.com/vandarin200-sys/KromaReverse">Repository</a></b> ·
  <b><a href="https://github.com/vandarin200-sys/KromaReverse/issues">Report a bug</a></b>
</p>

> [!CAUTION]
> **Only install KromaReverse from [GitHub Releases](https://github.com/vandarin200-sys/KromaReverse/releases).** A modified copy from an untrusted source can harm your device or data.
>
> The authors are not responsible for any misuse of the application.

## Features

- Import and inspect Photoshop PSD/PSB documents.
- Compositing and layer style application.
- Offline retouch and inpainting tools, with an optional LaMa model.
- Text script queue and text style management.
- In-app updates directly from GitHub Releases.

## Download

Get the latest version from the **[Releases page](https://github.com/vandarin200-sys/KromaReverse/releases/latest)**.

| Platform | Requires | File |
|---|---|---|
| Android (phone, tablet) | Android 7.0 (API 24) | `.apk` |

## Building

Requires **JDK 21+**, the **Android SDK** (API 37), **Android NDK 27.2.12479018**, **Rust** and **cargo-ndk**.

Build the native Rust libraries first:

```sh
cd native
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o ../app/src/main/jniLibs \
  build --release -p kroma_core_rs -p kroma_remove_rs -p kroma_update_rs
cd ..
```

Install on a connected Android device:

```sh
./gradlew :app:installDebug
```

Build a release APK:

```sh
./gradlew :app:assembleRelease -PenableUpdateCpp=true
```

## Documentation

Full repository map and architecture: [peta.md](peta.md). Documentation update rules: [AGENTS.md](AGENTS.md).

## License

KromaReverse is released under the [MIT License](LICENSE).
