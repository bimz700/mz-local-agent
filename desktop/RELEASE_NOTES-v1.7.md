# Mz Local Agent v1.7

Rilis baru berisi APK Android dan installer desktop Windows/Linux/macOS.

## Android — MzLocalAgent-v1.7.apk

- Perbaikan kolom pesan: kolom tulis pesan yang sebelumnya tidak bisa
  digunakan kini berfungsi normal lagi.

## Desktop — v1.7.0 (Windows / Linux / macOS)

- **Kelola Model** kini jelas di sidebar dan topbar: katalog 14 model local
  (termasuk Uncensored) dengan rating/ukuran/RAM, status tiap model
  (belum download / mendownload % + kecepatan + ETA / dijeda / terdownload /
  aktif), tombol Download/Pause/Lanjut/Batal/Pakai/Hapus, lokasi folder
  model + tombol buka folder, total ruang terpakai dan ruang bebas, serta
  impor file GGUF dari disk.
- **Pengaturan Provider selengkap Android**: Bahasa (Otomatis region /
  Indonesia / English), Provider (OpenRouter/OpenAI/Groq/DeepSeek/Together/
  Custom), Base URL, API key per provider + Tampilkan/Hapus, Nama model +
  Ambil daftar model, Tes koneksi, Local server PC Ollama/LM Studio
  (URL + model + Tes + Pakai), System prompt, Temperature, Max tokens,
  Media (model gambar, endpoint dan API key fal.ai), Backup, dan Credit.
- Menu titik tiga (⋯) di tiap percakapan sidebar (Buka/Ganti nama/Hapus
  percakapan) dan per pesan (Salin pesan/Hapus pesan).
- **Panel Media setara Android**: tab Gambar/Edit/Video yang benar-benar
  berganti isi, Prompt, Pilih gambar sumber/Hapus sumber (Edit wajib,
  Video opsional), bagian **Gambar** (model gambar OpenRouter + rasio
  gambar), Video — fal.ai (API key terenkripsi, endpoint model, durasi,
  rasio video, JSON tambahan), checkbox Konfirmasi biaya sebelum generate,
  tombol Generate gambar/Edit gambar/Generate video, Simpan ke Galeri/
  Bagikan/Putar video, dan Galeri hasil media.

## Catatan

- API key milik pengguna sendiri, disimpan terenkripsi di perangkat,
  tidak ditanam di aplikasi, dan tidak ikut backup.
- Backup kompatibel dua arah Android ↔ Desktop (percakapan, pengaturan
  non-rahasia, model, galeri; tanpa API key).
- Installer desktop belum ditandatangani sertifikat berbayar, jadi
  SmartScreen/Gatekeeper mungkin menampilkan peringatan saat pertama dibuka.
- Syarat Android: Android 8.0+, CPU 64-bit arm64.

Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI).
Lisensi MIT.
