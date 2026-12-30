<p align="center">
  <img src="https://raw.githubusercontent.com/vandarin200-sys/KromaReverse/main/app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="Ikon KromaReverse" width="128" />
</p>

<h1 align="center">KromaReverse</h1>

<p align="center">
  Studio pengolahan gambar untuk mengimpor, memeriksa, mengedit, menggabungkan, dan memvalidasi aset Photoshop seperti PSD/PSB, ATN, ASL, ABR, GRD, PAT, serta LUT CUBE.
</p>

<p align="center">
  <img src="https://img.shields.io/github/v/release/vandarin200-sys/KromaReverse?label=rileks&color=2196F3" alt="Rilis terbaru" />
  <img src="https://img.shields.io/badge/platform-Android-3F51B5" alt="Platform Android" />
  <img src="https://img.shields.io/badge/engine-Rust-orange" alt="Mesin Rust" />
  <img src="https://img.shields.io/badge/license-belum%20ditentukan-lightgrey" alt="Lisensi belum ditentukan" />
</p>

<p align="center">
  <a href="https://github.com/vandarin200-sys/KromaReverse/releases/latest">Unduh</a> ·
  <a href="https://github.com/vandarin200-sys/KromaReverse">Repositori</a> ·
  <a href="https://github.com/vandarin200-sys/KromaReverse/issues">Laporkan bug</a>
</p>

> [!CAUTION]
> **Perhatian**
>
> Unduh dan pasang KromaReverse hanya melalui halaman [GitHub Releases resmi](https://github.com/vandarin200-sys/KromaReverse/releases). Salinan aplikasi yang dimodifikasi atau berasal dari sumber tidak tepercaya berpotensi membahayakan perangkat maupun data Anda.
>
> Pengembang tidak bertanggung jawab atas penyalahgunaan aplikasi.

## Fitur

- Mengimpor dan memeriksa dokumen Photoshop PSD/PSB.
- Penggabungan komposisi gambar (compositing) dan penerapan gaya layer.
- Alat retouch dan inpainting menggunakan mesin Rust secara offline, dengan dukungan model LaMa opsional.
- Antrean skrip teks dan pengelolaan gaya teks.
- Pembaruan aplikasi langsung dari GitHub Releases.

## Unduhan

Unduh versi terbaru melalui halaman [Rilis KromaReverse](https://github.com/vandarin200-sys/KromaReverse/releases/latest).

| Platform | Persyaratan minimum | Format |
| --- | --- | --- |
| Android (ponsel dan tablet) | Android 7.0 (API 24) | `.apk` |

## Build dari sumber

### Persyaratan

- JDK 21 atau lebih baru.
- Android SDK (API 37).
- Android NDK versi 27.2.12479018.
- Rust dan `cargo-ndk`.

### Kompilasi library native Rust

Jalankan perintah berikut dari direktori utama repositori:

```shell
cd native
cargo ndk \
  -t arm64-v8a \
  -t armeabi-v7a \
  -t x86_64 \
  -o ../app/src/main/jniLibs \
  build --release -p kroma_core_rs -p kroma_remove_rs -p kroma_update_rs
cd ..
```

### Pasang ke perangkat Android

Hubungkan perangkat Android dengan USB debugging aktif, lalu jalankan:

```shell
./gradlew :app:installDebug
```

### Build versi release

```shell
./gradlew :app:assembleRelease -PenableUpdateCpp=true
```

## Lisensi

Lisensi proyek belum ditentukan secara eksplisit. Silakan periksa informasi lisensi di repositori sebelum menggunakan, memodifikasi, atau mendistribusikan KromaReverse.
