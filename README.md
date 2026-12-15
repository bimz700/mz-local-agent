# Mz Local Agent

Aplikasi chat AI Android dengan tiga jalur otak dalam satu aplikasi, plus
agent yang tetap bekerja di background.

Dibuat oleh **Bima Aldyansyah**.

## Fitur

- **Cloud provider** — OpenRouter, OpenAI, Groq, DeepSeek, Together AI,
  atau provider custom lain yang formatnya OpenAI-compatible.
- **Local server di PC (LAN)** — Ollama atau LM Studio di PC, diakses
  dari HP lewat WiFi yang sama.
- **Local Offline di HP** — model GGUF berjalan langsung di HP memakai
  [llama.cpp](https://github.com/ggml-org/llama.cpp), tanpa internet.
  Backend CPU dibangun dalam beberapa varian (armv8.0 sampai armv9.2)
  dan dipilih saat runtime sesuai fitur CPU HP.
- **Katalog model local + download background** — model GGUF pilihan
  (ringan, uncensored, sampai eksperimental) bisa didownload di
  background dengan Pause/Lanjut/Batal, resume, dan beberapa koneksi
  paralel.
- **Agent background** — kirim pesan local lalu keluar aplikasi;
  proses tetap jalan dan notifikasi **Balasan selesai** muncul saat
  jawaban siap.
- **Multi-percakapan** — chat baru tidak menghapus chat lama; semua
  percakapan tersimpan dan bisa dicari.
- **Lampiran file & gambar** — edit file teks/kode dengan pratinjau
  diff dan backup otomatis; kirim gambar ke model vision cloud/LAN.
- **Media cloud** — generate/edit gambar via OpenRouter, generate
  video via fal.ai di background.
- **Backup ekspor/impor** — pindahkan percakapan, pengaturan, model
  terdownload, dan galeri ke device lain. API key tidak ikut diekspor.
- **Bahasa UI otomatis** mengikuti region HP (Indonesia/English).
- UI hitam elegan, panel yang bisa hilang agar layar chat bersih.

Dokumentasi lengkap bahasa Indonesia ada di
[README-Indonesia.md](README-Indonesia.md).

## API key

Aplikasi ini **tidak membawa API key bawaan**. Untuk mode cloud dan
media, isi API key milikmu sendiri di Pengaturan Provider. API key
disimpan terenkripsi di HP (Android Keystore), tidak ditanam di APK,
dan tidak ikut diekspor dalam backup.

## Membangun dari source

Build manual tanpa Gradle: `aapt2` + `javac` + `d8` + `zipalign` +
`apksigner`, plus CMake untuk library native.

Kebutuhan:

- JDK 17
- Android SDK platform 34 + build-tools 34.0.0
- Android NDK r26d
- CMake 3.22+

Secara default `build.sh` mencari toolchain di `./tools/`
(`tools/jdk17`, `tools/android-sdk`, `tools/android-ndk-r26d`).
Lokasi lain bisa diatur lewat env `JAVA_HOME`, `ANDROID_SDK_ROOT`,
dan `ANDROID_NDK_HOME`.

Library native memakai llama.cpp yang **tidak disertakan** di repo
ini. Clone dulu ke `third_party/llama.cpp`:

```bash
git clone https://github.com/ggml-org/llama.cpp third_party/llama.cpp
```

Lalu build:

```bash
# Build library native (arm64-v8a) + APK
BUILD_NATIVE=1 ./build.sh

# Build APK saja (memakai native-libs/ yang sudah ada)
./build.sh
```

Hasil APK ada di `dist/`. Bila `debug.keystore` belum ada, build
membuat debug key sendiri untuk signing lokal. Keystore tidak pernah
di-commit ke repo ini; untuk rilis resmi gunakan keystore milikmu
sendiri dan simpan di luar repo.

Tes host (tanpa jaringan) ada di `tests/`. Tes membutuhkan
`tests/lib/json-20240303.jar` (org.json), yang tidak disertakan;
download dari Maven Central lalu jalankan:

```bash
./tests/run_tests.sh
```

## Kredit

**Dibuat oleh Bima Aldyansyah.**

### Dukung Kreator

- Sociabuzz: https://sociabuzz.com/bimaldysh
- Saweria: https://saweria.co/BimaGigu

### Media Sosial

- Facebook: https://www.facebook.com/bima.aldyansyah
- TikTok: https://www.tiktok.com/@bimasianakpintar
- Instagram: https://www.instagram.com/bimaldysh
- GitHub: https://github.com/bimz700

## Lisensi pihak ketiga

Source aplikasi ini berlisensi MIT (lihat [LICENSE](LICENSE)).
Komponen dan layanan pihak ketiga tetap milik pemiliknya dan tunduk
pada lisensi/ketentuan mereka masing-masing, antara lain:

- **llama.cpp / ggml** (mesin local offline) — lisensi MIT,
  https://github.com/ggml-org/llama.cpp
- **Model-model GGUF** di katalog (Qwen/Alibaba, Llama/Meta,
  Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive
  Computations, dan lainnya) diunduh dari Hugging Face dan tunduk
  pada lisensi model masing-masing.
- **Provider cloud** (OpenRouter, fal.ai, dan lainnya) serta
  **Ollama/LM Studio** untuk server local PC adalah layanan/produk
  pihak ketiga; API key dan saldo adalah milik pengguna.
