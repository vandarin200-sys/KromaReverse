<p align="center">
  <img src="https://raw.githubusercontent.com/vandarin200-sys/KromaReverse/main/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="KromaReverse icon" width="128" />
</p>

<h1 align="center">KromaReverse</h1>

<p align="center">
  Precision darkroom mobile studio for importing, inspecting, compositing, and validating
Photoshop PSD/PSB, ATN, ASL, ABR, GRD, PAT, and CUBE LUT assets.

[Latest release](https://github.com/vandarin200-sys/KromaReverse/releases/latest) ·
[Report a bug](https://github.com/vandarin200-sys/KromaReverse/issues)
</p>

## Caution

Only install KromaReverse from [GitHub Releases](https://github.com/vandarin200-sys/KromaReverse/releases).
Anyone can build a modified copy, and a fake app can harm your data.

The authors are not responsible for any misuse of the application.

## Features

- Import and inspect PSD/PSB documents.
- Compositing and layer styles.
- Retouch and inpaint tools (offline Rust engine, optional LaMa model).
- Text script queue and text style management.
- In-app updates from GitHub Releases.

## Download

Get the latest version from the [Releases page](https://github.com/vandarin200-sys/KromaReverse/releases/latest).

| Platform | Requires | File |
| --- | --- | --- |
| Android (phone, tablet) | Android 7.0 (API 24) | `.apk` |

## Building

You need JDK 21+, the Android SDK (API 37), NDK 27.2.12479018, Rust, and `cargo-ndk`.

```shell
# Build Rust native libraries
cd native
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o ../app/src/main/jniLibs \
  build --release -p kroma_core_rs -p kroma_remove_rs -p kroma_update_rs
cd ..

# Install on a connected device
./gradlew :app:installDebug
```

Release build:

```shell
./gradlew :app:assembleRelease -PenableUpdateCpp=true
```

## License

License not specified yet.
