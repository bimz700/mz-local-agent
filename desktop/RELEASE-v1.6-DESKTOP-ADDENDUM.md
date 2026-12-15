<!-- Draf tambahan catatan Release v1.6 yang sudah ada (bukan release baru).
     Tempelkan di bawah catatan Android yang sekarang. -->

## Desktop (Windows / Linux / macOS) — baru

Mz Local Agent sekarang juga tersedia untuk desktop, dilampirkan di release
yang sama ini berdampingan dengan APK Android:

- Windows: installer NSIS + versi portable (.exe)
- Linux: AppImage + tar.gz
- macOS (Apple Silicon): .dmg + .zip

Fitur desktop sama dengan Android v1.6: chat cloud (OpenRouter dan provider
OpenAI-compatible lain, API key milik pengguna), local server Ollama/LM
Studio, local offline GGUF via llama.cpp dengan katalog 14 model yang sama
(termasuk Uncensored) dan download Pause/Lanjut/Batal, multi-percakapan,
edit file dengan diff, Media gambar/video, dan kategori Backup yang
kompatibel dua arah HP ↔ PC (tanpa API key).

Catatan: installer desktop belum ditandatangani sertifikat berbayar, jadi
Windows SmartScreen / macOS Gatekeeper mungkin menampilkan peringatan
pertama kali. Di macOS klik kanan aplikasi → Open bila diblokir.

Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI). Lisensi MIT.
