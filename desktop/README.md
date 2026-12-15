# Mz Local Agent — Desktop (Windows)

Aplikasi chat AI desktop: cloud provider, local server PC, dan local offline
GGUF via llama.cpp. Versi desktop dari Mz Local Agent Android v1.6, dengan
format backup yang kompatibel dua arah HP ↔ PC.

**Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI).**

## Kontributor

- Bima Aldyansyah — pembuat & pemilik
- Muse (Meta AI) — kontributor / pengembang bersama

## Fitur

- Multi-percakapan tersimpan lokal, pencarian, sidebar percakapan.
- Menu Provider ringkas konsisten Android: tombol **Tambah provider**
  membuka preset berkelompok per kategori (Chat, TTS, Video, Gambar,
  Vision; ikon + nama ringkas), memilih preset mengisi nama + Base URL +
  kategori otomatis — user tinggal API key + model. Daftar provider aktif
  ringkas dengan chip kategori (Chat/TTS/Video/Gambar/Edit gambar/Vision)
  dan tombol Sample sesuai kategori provider itu. Cloud preset per
  kategori sesuai kemampuan (nama bebas diganti): Chat
  OpenRouter/OpenAI/Groq/DeepSeek/Together/Ollama/LM Studio/Custom + Claude +
  Gemini; Text to Speech ElevenLabs/OpenAI/Gemini/Hugging Face; Text to Video
  Gemini (Omni; Veo bila API tersedia untuk key pengguna)/fal.ai/Hugging
  Face/Replicate/Pollinations/Custom; Text/Image to Image
  OpenRouter/OpenAI/fal.ai/Stability/Replicate/Together/Hugging Face;
  Image/Video to Text Gemini/OpenRouter vision/OpenAI/Ollama/LM Studio.
  Pemilih Cloud per kategori hanya menampilkan provider yang mampu. API key
  milik pengguna, disimpan di keychain OS (safeStorage Electron) bila
  tersedia, tidak pernah ikut backup. Kuota/free tier tiap provider terbatas
  dan sebagian berbayar (mis. video Gemini tanpa free tier, Hugging Face
  Free tanpa kredit inference bulanan, Pollinations video berbayar) — tidak
  ada yang gratis tanpa batas; catatan batas tampil di menu Provider.
- Local server PC: Ollama / LM Studio lewat URL OpenAI-compatible.
- Local offline: katalog tepat 10 model per kategori (Chat, Semua dalam
  Satu, Text to Speech, Text to Video, Text to Image, Image to Image,
  Image to Text, Video to Text) dibagi tingkat Ringan/Seimbang/Berat/
  Eksperimental/Uncensored; URL+ukuran terverifikasi HEAD, paket satu
  Download, nama manusiawi, sample/play, status mesin jujur), download 4 koneksi paralel dengan Pause/Lanjut/Batal +
  kecepatan, chat streaming "Agent mengetik… X dtk", tombol Stop.
  Mesin: `llama-server` (llama.cpp) dibundel sebagai sidecar, CPU multi-core.
- Backup kategori wajib: ekspor/impor format yang sama dengan Android
  (`mz-local-agent-backup.zip`: percakapan, pengaturan non-rahasia, model,
  galeri; tanpa API key) — bisa pindah HP ↔ PC.
- Edit file teks/kode dengan pratinjau diff + backup `.bak`, lampiran foto
  untuk vision cloud, generate/edit gambar dan generate video multi-provider dari
  pemilih kategori di sebelah tombol + composer (Chat, Text to Speech, Text
  to Video, Text to Image, Image to Image, Image to Text, Video to Text) —
  tanpa menu Media terpisah; hasil masuk percakapan dan Galeri.
- Tiap kategori bisa memilih **Cloud** (provider dari menu Provider) atau
  **Local** (model offline terdownload dari katalog kategori itu) lewat chip
  model di atas / blok Cloud | Local di Kelola Model; pilihan tersimpan per
  kategori dan dipakai saat chat/generate kategori itu. Local yang mesinnya
  belum terpasang (gambar/video/TTS katalog) diberi badge dan error jujur,
  tidak diam-diam pindah Cloud; Text to Speech Cloud memakai provider
  pilihan (ElevenLabs/OpenAI/Gemini/Hugging Face), Local-nya suara perangkat
  Windows/SAPI yang berfungsi (daftarnya ringkas terlipat, dibuka manual).
  Model suara unduhan Piper/Kokoro mesinnya belum terpasang di v1.8.5, jadi
  bukan pilihan utama: tidak tampil di pemilih Local, katalognya terlipat di
  bawah suara perangkat dengan banner peringatan, dan download-nya wajib
  konfirmasi "belum bisa dipakai" dulu.
  Tombol Sample per provider/model Cloud meng-generate persis
  "hai aku ai agent mu siap melayani" sesuai kategori setelah konfirmasi
  biaya/kuota; Play di kartu model TTS yang sudah lengkap meng-generate
  kalimat yang sama dengan suara model itu (bukan file statis), dan jujur
  nonaktif bila mesin suaranya belum terpasang.
- Generate tetap jalan saat window diminimize; notifikasi hanya saat
  balasan selesai dan aplikasi tidak fokus.
- UI hitam elegan, bahasa Indonesia/English mengikuti locale (bisa diganti
  di Pengaturan).

## Download

Installer Windows dilampirkan di
[GitHub Releases](https://github.com/bimz700/mz-local-agent/releases)
berdampingan dengan APK Android. Platform final: Android dan Windows.

## Build dari source

Butuh Node.js 22+, CMake, compiler C++.

```bash
git clone --depth 1 https://github.com/ggml-org/llama.cpp ../llama.cpp
cmake -S ../llama.cpp -B ../llama-build -DCMAKE_BUILD_TYPE=Release \
  -DGGML_NATIVE=OFF -DGGML_BACKEND_DL=ON -DGGML_CPU_ALL_VARIANTS=ON \
  -DLLAMA_CURL=OFF -DLLAMA_BUILD_TESTS=OFF -DLLAMA_BUILD_EXAMPLES=OFF
cmake --build ../llama-build --config Release --target llama-server -j 4
mkdir resources\llama\win-x64
copy ..\llama-build\bin\Release\llama-server.exe resources\llama\win-x64\
copy ..\llama-build\bin\Release\*.dll resources\llama\win-x64\
npm install
npm test
npm start          # jalankan dev
npm run dist:win   # installer NSIS wizard Windows
```

CI: `.github/workflows/desktop.yml` membangun installer Windows
(+ `MzLocalAgent-Uninstaller.exe`) dan, saat dijalankan manual,
melampirkannya ke Release sesuai input tag.

## Credit

Dukung Kreator: [Sociabuzz](https://sociabuzz.com/bimaldysh) ·
[Saweria](https://saweria.co/BimaGigu)

Media Sosial: [Facebook](https://www.facebook.com/bima.aldyansyah) ·
[TikTok](https://www.tiktok.com/@bimasianakpintar) ·
[Instagram](https://www.instagram.com/bimaldysh) ·
[GitHub](https://github.com/bimz700)

Teknologi: llama.cpp (MIT), model katalog dari pembuatnya via Hugging Face
(Qwen/Alibaba, Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek,
Dolphin/Cognitive Computations, abliterated mradermacher, Muse-Glimmer
0bserverx), OpenRouter, OpenAI, Google Gemini, Claude, ElevenLabs, fal.ai,
Stability AI, Replicate, Together AI, Pollinations, Ollama, LM Studio. Model dan layanan pihak
ketiga milik pemiliknya masing-masing dan tunduk pada lisensi/ketentuan
mereka; API key dan saldo milik pengguna.

Lisensi MIT — lihat `LICENSE`.


## v1.7.0

- Bagian **Kelola Model** yang jelas di sidebar dan topbar: katalog 14 model
  (termasuk Uncensored) dengan status download/Pause/Lanjut/Batal/Pakai/Hapus,
  folder model + buka folder, total ruang terpakai, impor file GGUF dari disk.
- Pengaturan Provider selengkap Android: Bahasa (Otomatis region/Indonesia/
  English), Provider, Base URL, API key + tampilkan/hapus, Nama model +
  Ambil daftar model, Tes koneksi, Local server PC Ollama/LM Studio,
  System prompt, Temperature, Max tokens, Media (model gambar, endpoint dan
  API key fal.ai), Backup, dan Credit.
- Panel Media disamakan dengan Android: tab Gambar/Edit/Video, Prompt,
  Pilih/Hapus gambar sumber, model gambar + rasio, Video fal.ai (API key,
  endpoint, durasi, rasio, JSON tambahan), Konfirmasi biaya, Simpan ke
  Galeri/Bagikan/Putar video, dan Galeri hasil media.
- Menu titik tiga (⋯) di tiap percakapan sidebar (Buka/Ganti nama/Hapus)
  dan per pesan (Salin pesan/Hapus pesan).


## v1.7.1

- Perbaikan fokus mengetik di Windows: dialog ganti nama/hapus/konfirmasi kini
  dialog dalam aplikasi (bukan dialog native), composer otomatis fokus lagi
  setelah panel/menu/dialog ditutup, dan ketikan diarahkan ke composer bila
  fokus hilang.
- Aplikasi tidak mau terbuka lagi diperbaiki: single-instance (klik ikon lagi
  memfokuskan jendela yang sudah jalan), proses anak llama-server dimatikan
  tuntas saat aplikasi ditutup, sidecar yatim dibersihkan saat startup, state
  rusak dibackup dan direset aman, log di `startup.log` folder data aplikasi.
- Generate gambar multi-provider: OpenRouter, OpenAI, fal.ai, Stability AI,
  Replicate, Together AI, dan Custom OpenAI-compatible. Pilih di Pengaturan
  Provider atau Kelola Model per kategori; API key per provider tersimpan aman, model bisa
  diedit, hasil masuk Galeri. Edit gambar untuk provider yang mendukung
  (Stability/Together hanya generate baru di aplikasi ini).
- Installer Windows kini setup wizard (sambutan, License Agreement MIT,
  pilih folder instalasi, shortcut Desktop/Start Menu, progress, selesai +
  opsi jalankan aplikasi) dan terdaftar di Settings > Apps dengan
  uninstaller resmi. Ada juga `MzLocalAgent-Uninstaller.exe` mandiri:
  mematikan proses aplikasi + llama-server, menghapus folder instalasi,
  shortcut, dan entri registry, lalu menanyakan apakah data di
  `%APPDATA%\mz-local-agent` ikut dihapus (default: tidak).
- Scrollbar tipis gelap elegan di chat, sidebar, dan semua panel.
- Platform final hanya Android dan Windows; desktop Linux/macOS tidak lagi disediakan.


## v1.8.0

- Preset provider Cloud per kategori sesuai kemampuan (lihat Fitur di atas),
  nama bebas, satu API key bersama lintas kategori, pemilih Cloud per
  kategori hanya yang mampu, Local tetap selalu tampil. Catatan kuota/batas
  jujur tiap provider di menu Provider dan pemilih; tidak ada klaim gratis
  tanpa batas.
- Text to Video Cloud selain fal.ai: Google Gemini/AI Studio (Gemini Omni;
  Veo dicoba bila API tersedia untuk key pengguna — Veo di AI Studio sudah
  dimatikan Google Okt 2026, Veo GA ada di Vertex AI), Hugging Face
  Inference Providers, Replicate, Pollinations (video berbayar), dan Custom
  endpoint POST JSON sendiri.
- Katalog Local jadi 10 model per kategori (Chat tetap 14; Video to Text 13
  karena Whisper + vision/omni pembaca frame), URL+ukuran semua file
  terverifikasi HEAD, nama manusiawi, paket berpasangan satu Download,
  sample/play tiap kartu, status mesin jujur (yang mesinnya belum terpasang
  tidak bisa dipilih aktif).
- Sample Cloud per provider/model: tombol Sample di pemilih Cloud
  meng-generate persis "hai aku ai agent mu siap melayani" sesuai kategori,
  dengan konfirmasi biaya/kuota sebelum generate berbayar. Play sample TTS
  (suara Windows, kartu model Local yang mesinnya jalan, dan Cloud)
  mengucapkan kalimat persis yang sama secara langsung, bukan file statis;
  model Local yang mesinnya belum terpasang tombolnya jujur nonaktif.

## v1.8.5

- Katalog Local tepat 10 model di tiap kategori (Chat, Semua dalam Satu,
  Text to Speech, Text to Video, Text to Image, Image to Image, Image to
  Text, Video to Text), dibagi tingkat Ringan/Seimbang/Berat/Eksperimental/
  Uncensored dengan chip filter satu baris + label tingkat di kartu (bukan
  lipatan bersarang). Tingkat = beban relatif di kategorinya, ukuran + RAM
  tetap tampil di kartu; Uncensored hanya varian yang memang bebas (Chat
  abliterated/Dolphin, gambar Pony) — kategori lain tidak dipaksa label itu.
  Model Chat lama yang keluar katalog tetap muncul sebagai Impor bila
  filenya sudah terdownload.
- Text to Speech Local yang berfungsi adalah suara perangkat Windows/SAPI
  (ringkas terlipat: suara aktif + Sample, daftar lengkap dibuka manual).
  Katalog 10 model suara unduhan Piper/Kokoro tetap ada bertingkat, tetapi
  diturunkan jadi sub-bagian terlipat berlabel "belum bisa dipakai" karena
  mesinnya (ONNX + fonemizer; Piper ter-maintain/eSpeak NG GPL, tidak
  kompatibel dibundel ke aplikasi MIT ini) belum terpasang — tidak tampil
  sebagai pilihan di pemilih Local, Play sample-nya nonaktif dengan
  peringatan terlihat di kartu, dan download model mesin-mati mana pun
  wajib konfirmasi peringatan sebelum file turun.
- Sample tiap kategori beda sesuai kemampuannya, Local dan Cloud: kalimat
  "hai aku ai agent mu siap melayani" hanya sample Text to Speech; Chat
  contoh tanya-jawab, Text to Image prompt gambar, Image to Image contoh
  edit gaya/warna, Text to Video prompt adegan, Image to Text contoh
  penjelasan gambar, Video to Text contoh isi/transkrip, Semua dalam Satu
  contoh multimodal.
