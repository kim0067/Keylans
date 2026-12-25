# Keylans

**Keyboard Lansia Friendly** — Keyboard Android native (Kotlin + XML) yang ringan, kontras tinggi, tombol besar, dan dilengkapi mode suara ke teks (Bahasa Indonesia `id-ID`).

## Fitur Utama (MVP)
- **Top Bar selalu terlihat (50dp):**
  - **Clipboard:** membuka riwayat teks terakhir yang disalin untuk langsung ditempel.
  - **Pengaturan:** membuka halaman panduan singkat & izin mikrofon.
- **Mode Awal (Default):** 2 tombol super besar berdampingan (**KETIK** dan **BICARA**).
- **Mode Keyboard QWERTY:** tombol kontras tinggi, huruf besar & jelas, tombol **Spasi**, **Hapus**, **Kirim/Enter** lebar, toggle angka/simbol sederhana, serta tombol **Pilih Mode** untuk kembali.
- **Mode Voice-to-Text:** menggunakan `SpeechRecognizer` bawaan Android (`id-ID`) dengan tombol mikrofon besar untuk mulai/berhenti merekam.
- **Halaman Panduan (`MainActivity`):** 3 langkah aktivasi + kolom uji coba keyboard langsung di dalam aplikasi.

## Spesifikasi Teknis
- Package name: `com.hakim.keylans`
- Min SDK: `24` | Target SDK: `34` | Compile SDK: `34`
- Bahasa: Kotlin + XML Layout (ringan, tanpa animasi berat)
- Auto-build APK via GitHub Actions (`.github/workflows/build.yml`)

## Cara Mendapatkan APK
1. Buka tab **Actions** di repository GitHub ini.
2. Pilih workflow run terbaru **Build Keylans APK**.
3. Unduh artifact **Keylans-debug-apk**, ekstrak, lalu pasang `app-debug.apk` di HP Android.
