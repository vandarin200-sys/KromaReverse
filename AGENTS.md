# AGENTS.md — Aturan Pembaruan Dokumentasi KromaReverse

Dokumen ini mengatur bagaimana AI Coding Agent dan developer memperbarui dokumentasi repository.

## Prinsip Utama

1. Setiap perubahan kode, penambahan modul, atau perubahan arsitektur WAJIB disertai pembaruan `README.md` lokal pada direktori terkait.
2. `peta.md` di root adalah pusat navigasi. Jika perubahan memengaruhi arsitektur, dependency, atau data flow, perbarui `peta.md` juga.
3. Jangan mengubah source code hanya untuk dokumentasi.
4. Jangan menghapus README yang sudah ada.
5. Jangan membuat README kosong atau generik.

## Alur Pembaruan

1. Identifikasi direktori yang terdampak perubahan.
2. Buka README.md lokal direktori tersebut.
3. Perbarui bagian yang relevan (Overview, Responsibilities, Directory Structure, Important Files, Architecture, Dependencies, Data Flow, Integration, Notes, Related Modules).
4. Jika menambah direktori baru, buat README.md baru mengikuti format standar.
5. Jika menambah dependency eksternal baru, catat di README lokal dan peta.md bagian Dependency Mapping.
6. Jika menambah modul kritis, catat di peta.md bagian Critical Components.

## Format README Standar

Gunakan format yang terdokumentasi di `peta.md` / task. Setiap README harus memiliki:

- # Nama Direktori
- ## Overview
- ## Responsibilities
- ## Directory Structure
- ## Important Files
- ## Architecture
- ## Dependencies
- ## Data Flow
- ## Integration
- ## Notes
- ## Related Modules

## Larangan

- Jangan mendokumentasikan dependency eksternal seolah-olah kode milik proyek.
- Jangan membuat asumsi fungsi file; tandai "Belum terverifikasi" jika tidak yakin.
- Jangan menduplikasi penjelasan panjang; gunakan tautan relatif.
- Jangan memodifikasi konfigurasi build atau dependency.

## Direktori yang Dikecualikan

Jangan membuat README di `.git/`, `node_modules/`, `target/`, `build/`, `dist/`, `.gradle/`, `.idea/`, `.vscode/`, `vendor/` (dependency pihak ketiga), cache/temp.

## Pengecualian

- `README.md` di root repository tidak boleh diedit lagi kecuali diminta pengguna.

## Cakupan

Setiap direktori proyek (kecuali excluded) harus memiliki README.md. Periksa cakupan secara berkala.
