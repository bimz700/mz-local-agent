# Mz Local Agent v1.6

Aplikasi chat AI Android dengan tiga jalur otak: cloud provider,
local server di PC (LAN), dan Local Offline langsung di HP memakai
llama.cpp. Dibuat oleh **Bima Aldyansyah**.

## Unduhan

- `MzLocalAgent-v1.6.apk` — 13.744.517 byte
- SHA256: `32d7b896284ae2b307126ed253b4dc2684fbb2b0e3da07c57267484a4ec1035c`

## Syarat

- Android 8.0 (API 26) atau lebih baru
- CPU 64-bit arm64 (arm64-v8a)
- Untuk model local: storage bebas minimal ukuran model + 1 GB;
  RAM mengikuti rating tiap model di katalog (mulai 4 GB untuk model
  ringan)

## Fitur utama

- Cloud provider OpenAI-compatible (OpenRouter, OpenAI, Groq,
  DeepSeek, Together AI, custom)
- Local server PC via WiFi (Ollama / LM Studio)
- Local Offline model GGUF di HP (llama.cpp), backend CPU
  multi-varian armv8.0–armv9.2 dipilih otomatis
- Katalog model local + download background dengan
  Pause/Lanjut/Batal dan resume
- Agent background: kirim pesan local, keluar aplikasi, notifikasi
  balasan selesai saat jawaban siap
- Multi-percakapan tersimpan, lampiran file/gambar, edit file dengan
  pratinjau diff
- Generate/edit gambar (OpenRouter) dan generate video (fal.ai)
- Backup ekspor/impor untuk pindah device
- Bahasa UI otomatis Indonesia/English mengikuti region HP

## Perubahan v1.6

- Keyboard tidak lagi menutupi chat: composer naik tepat di atas
  keyboard dan daftar chat bergeser ke pesan terakhir.
- Chat Local Offline berjalan di background: keluar aplikasi atau
  menutup layar tidak membatalkan generate. Notifikasi progres
  dibuat senyap; yang berbunyi hanya notifikasi **Balasan selesai**
  saat aplikasi di background.

## Catatan API key

Aplikasi ini tidak membawa API key bawaan. Mode cloud dan media
memakai API key milik pengguna sendiri, diisi di Pengaturan
Provider dan disimpan terenkripsi di HP. API key tidak ikut
diekspor dalam backup.

## Kredit

Dibuat oleh Bima Aldyansyah.

- Sociabuzz: https://sociabuzz.com/bimaldysh
- Saweria: https://saweria.co/BimaGigu
- Facebook: https://www.facebook.com/bima.aldyansyah
- TikTok: https://www.tiktok.com/@bimasianakpintar
- Instagram: https://www.instagram.com/bimaldysh
- GitHub: https://github.com/bimz700
