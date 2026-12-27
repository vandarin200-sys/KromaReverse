# KromaReverse Auto Update

File `update/update.json` di folder ini hanya contoh format. File asli dibuat oleh
`.github/workflows/android-release.yml` dan diunggah ke GitHub Releases bersama APK.

## Cara merilis

```bash
git tag v2.0.0
git push origin v2.0.0
```

Tag `vX.Y.Z` menghasilkan rilis **stable** (`versionCode = major*10000 + minor*100 + patch`).
Tag `vX.Y.Z-beta.N` menghasilkan rilis **beta** (prerelease, `releaseType = "beta"`).

Workflow akan menjalankan tes Rust, tes Kotlin, build library Rust untuk `arm64-v8a`,
`armeabi-v7a`, `x86_64`, build C++ helper via NDK, membuat APK release bertanda tangan,
memverifikasi tanda tangan APK, menghitung SHA-256, membuat changelog, menandatangani
metadata, lalu menerbitkan GitHub Release berisi `app-release.apk`, `update.json`, dan
`app-release.apk.sha256`.

## Secrets yang wajib ada

- `ANDROID_KEYSTORE_BASE64` — isi file keystore `.jks` dalam base64 (`base64 -w0 my-upload-key.jks`)
- `ANDROID_STORE_PASSWORD` — password keystore
- `ANDROID_KEY_PASSWORD` — password key alias `upload`

## Opsional

- Repository variable `UPDATE_MANDATORY=true` membuat rilis berikutnya wajib diunduh
  (tombol "Nanti" tidak ditampilkan).

## Keamanan

- `update.json` ditandatangani memakai kunci privat keystore rilis (hanya ada di GitHub Secrets).
- Public key-nya diekspor otomatis dan ditanam ke `BuildConfig.UPDATE_PUBLIC_KEY_BASE64` saat
  build rilis. Aplikasi memverifikasi tanda tangan metadata dengan public key itu (atau dengan
  sertifikat penanda tangan APK sendiri).
- Aplikasi menolak update jika: metadata tidak valid, tanda tangan salah, `versionCode` lebih
  kecil/sama (proteksi downgrade), nama paket berbeda, tanda tangan APK berbeda, atau SHA-256
  APK tidak cocok. Semua unduhan wajib HTTPS ke host GitHub.
- Pastikan keystore rilis tidak pernah berubah. APK dengan kunci berbeda tidak bisa memasang
  update di atas aplikasi lama.

## Saluran update (channel)

- **Stable** (default): hanya menerima `releaseType = "stable"` dari rilis terbaru non-prerelease.
- **Beta**: memeriksa daftar rilis GitHub (termasuk prerelease) dan menerima `beta` maupun `stable`.
  Kanal bisa diganti di Pengaturan → Pembaruan Aplikasi.

## Uji manual skrip

```bash
python3 scripts/generate-update-metadata.py \
  --apk dist/app-release.apk \
  --version 2.0.0 --version-code 20000 --release-type stable \
  --repo vandarin200-sys/KromaReverse \
  --notes "Performance improvements and bug fixes" \
  --keystore my-upload-key.jks --store-password "$STORE_PASSWORD" --key-password "$KEY_PASSWORD" \
  --output dist/update.json
```
