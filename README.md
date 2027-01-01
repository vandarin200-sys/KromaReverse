<p align="center">
  <img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="Logo KromaReverse" width="112" height="112">
</p>

<h1 align="center">KromaReverse</h1>

<p align="center">
  Studio seluler bergaya kamar gelap untuk mengimpor, memeriksa, mengedit, menggabungkan (compositing), dan memvalidasi aset Photoshop (PSD/PSB, ATN, ASL, ABR, GRD, PAT, CUBE LUT), lengkap dengan alat retouch dan inpainting offline.
</p>

<p align="center">
  <a href="https://github.com/vandarin200-sys/KromaReverse/releases/latest"><img alt="Rilis terbaru" src="https://img.shields.io/github/v/release/vandarin200-sys/KromaReverse"></a>
  <a href="LICENSE"><img alt="Lisensi: MIT" src="https://img.shields.io/badge/license-MIT-2c7a2c"></a>
  <img alt="Platform: Android" src="https://img.shields.io/badge/platform-Android-6a3fb5">
  <img alt="Dibuat dengan Kotlin" src="https://img.shields.io/badge/built%20with-Kotlin-b35900">
  <img alt="Mesin native dalam Rust" src="https://img.shields.io/badge/native-Rust-b7410e">
</p>

<p align="center">
  <b><a href="https://github.com/vandarin200-sys/KromaReverse/releases/latest">Unduh</a></b> ·
  <b><a href="https://github.com/vandarin200-sys/KromaReverse">Repositori</a></b> ·
  <b><a href="https://github.com/vandarin200-sys/KromaReverse/issues">Laporkan bug</a></b>
</p>

> [!CAUTION]
> **Hanya instal KromaReverse dari [GitHub Releases](https://github.com/vandarin200-sys/KromaReverse/releases).** Salinan yang telah dimodifikasi dari sumber yang tidak tepercaya dapat membahayakan perangkat atau data Anda.
>
> Para pengembang tidak bertanggung jawab atas segala penyalahgunaan aplikasi ini.

## Fitur

- Mengimpor dan memeriksa dokumen Photoshop PSD/PSB.
- Compositing dan penerapan layer style.
- Alat retouch dan inpainting offline, dengan dukungan opsional model LaMa.
- Antrean skrip teks dan manajemen gaya teks.
- Pembaruan di dalam aplikasi langsung dari GitHub Releases.

## Unduhan

Dapatkan versi terbaru dari **[Halaman Rilis](https://github.com/vandarin200-sys/KromaReverse/releases/latest)**.

| Platform | Membutuhkan | Berkas |
|---|---|---|
| Android (ponsel, tablet) | Android 7.0 (API 24) | `.apk` |

## Membangun Proyek (Building)

Membutuhkan **JDK 21+**, **Android SDK** (API 37), **Android NDK 27.2.12479018**, **Rust**, dan **cargo-ndk**.

Bangun pustaka native Rust terlebih dahulu:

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
Instal ke perangkat Android yang terhubung:
```sh
./gradlew :app:installDebug

```
Bangun APK rilis:
```sh
./gradlew :app:assembleRelease -PenableUpdateCpp=true

```
## Dokumentasi
Peta repositori lengkap dan arsitektur: peta.md. Aturan pembaruan dokumentasi: AGENTS.md.
## Lisensi
KromaReverse dirilis di bawah Lisensi MIT.
```

```
