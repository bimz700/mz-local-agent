# Mz Local Agent — v1.9.0 (tanpa limit kata, mode suara, ingatan, dokumen, agent file, pengingat)

> **Baru di v1.9.0:** jawaban AI tanpa limit kata secara default
> (local context shifting, cloud lanjut otomatis bila provider
> memotong karena batas); drawer/menu bisa di-scroll saat keyboard
> terbuka; Mode Suara ngobrol langsung (transkrip perangkat ->
> agent cloud/local -> jawaban teks + suara Indonesia); Ingatan
> Agent jangka panjang yang bisa dilihat/diedit/dihapus dan ikut
> backup tanpa API key; baca dokumen PDF/DOCX/teks untuk ringkas/
> tanya isi; Agent File buat/ubah file teks-kode dengan pratinjau
> dan konfirmasi simpan; Pengingat Agent sekali/harian/mingguan
> dengan notifikasi (perintah dijalankan saat notifikasi diketuk).
> Katalog local ditambah 5 model per kategori: Chat 15, Semua
> dalam Satu 9, Text to Speech 15, Text to Video 9, Text to Image
> 11, Image to Image 9, Image to Text 15, Video to Text 15.
> Kategori yang belum 15 karena sebelumnya belum 10 dinyatakan
> jujur; URL/ukuran tidak dikarang. Mesin offline gambar/video/
> vision/ASR/omni tetap belum dibundel dan modelnya tidak bisa
> dipilih aktif; Chat dan TTS local yang mesinnya siap.

> **Baru di v1.8.5:** tiap kategori model local dibagi tingkat
> Ringan/Seimbang/Berat/Eksperimental/Uncensored (chip filter satu
> baris + label tingkat di kartu, tanpa lipatan bersarang). Sample
> tiap kategori berbeda sesuai kemampuan (local & cloud); kalimat
> "hai aku ai agent mu siap melayani" hanya sample Text to Speech.
> Daftar Suara perangkat bisa dilipat (default terlipat); katalog
> unduhan Piper/Kokoro bukan pilihan utama dan terlipat dengan
> peringatan jelas sebelum download karena mesin fonemnya
> (espeak-ng, GPL) belum dibundel agar aplikasi tetap MIT — yang
> berfungsi suara perangkat/provider TTS cloud. Tambah provider
> membuka preset berkelompok Chat/TTS/Video/Gambar/Vision
> (ElevenLabs, Gemini, Hugging Face, fal.ai, Claude, dll);
> memilih preset mengisi nama/Base URL/kategori/model otomatis,
> kategori di edit provider jadi chip ringkas.
>
> **Sebelumnya (v1.8.4):** menu Media terpisah dihapus. Kategori (Chat,
> Text to Speech, Text to Video, Text to Image, Image to Image,
> Image to Text, Video to Text) dipilih dari chip di sebelah tombol
> + di composer; prompt dari kolom teks. Di Model Local ada katalog
> model offline per kategori yang bisa didownload (Piper/Kokoro,
> Qwen2.5-VL, Whisper GGML, Stable Diffusion GGUF, Wan2.1
> eksperimental, omni) dengan lisensi + status mesin jujur.
>
> **Paket satu tombol:** model berpasangan diunduh sebagai SATU
> paket satu tombol Download (Piper+konfigurasi, Kokoro+voice+
> tokenizer, vision/omni+mmproj, Wan+UMT5+VAE; SD/Whisper satu
> file utuh), progress gabungan, Pause/Lanjut/Batal tetap jalan,
> status terdownload hanya bila semua file paket lengkap. File
> lama yang sudah terdownload dikenali — tombol **Lengkapi**
> hanya mengunduh yang kurang.
>
> **Belum bisa dipakai = tidak bisa dipilih:** mesin offline
> kategori/omni belum dibundel di versi ini, jadi modelnya tombol
> **Pakai**-nya nonaktif dan tidak bisa jadi model aktif; pilihan
> lama seperti itu dialihkan otomatis ke jalur berfungsi (TTS
> bawaan perangkat, gambar/video cloud, vision cloud/LAN, Video
> to Text dari frame). Pemilih model selalu menampilkan Cloud
> DAN Local walau API key kosong/model local belum didownload.
> Tiap model ada tombol **Contoh** (ilustrasi/teks contoh jujur,
> bukan hasil model); suara TTS perangkat bernama manusiawi
> ("Indonesia — Suara 1") dengan tombol **Putar sample** yang
> mengucapkan persis "hai aku ai agent mu siap melayani". Kartu
> model TTS katalog punya tombol **Play** untuk kalimat yang sama
> dengan suara model itu setelah download + mesin jalan; selama
> mesin belum dibundel Play nonaktif jujur, bukan file statis.
>
> **Provider sesuai kemampuan kategori:** preset Gemini/AI Studio,
> Claude, OpenAI, ElevenLabs, Hugging Face, fal.ai, Replicate,
> Stability, Together, OpenRouter, Groq, DeepSeek, Ollama, LM
> Studio, Custom. Nama bebas diedit; pemilih Cloud per kategori
> hanya menampilkan provider yang mampu kategori itu (+ preset
> mampu yang belum ditambahkan). API key milik pengguna,
> terenkripsi, tidak ikut backup. Status kuota ditulis jujur:
> video Gemini Omni/Veo dan sebagian besar provider berbayar,
> Hugging Face akun gratis tidak dapat kredit Inference Providers
> bulanan, ElevenLabs free plan kuota kecil. Tombol **Sample**
> per provider memakai prompt sesuai kategori provider itu
> (kalimat TTS hanya untuk Text to Speech) dan minta konfirmasi
> biaya/kuota dulu.
>
> **Jumlah katalog local v1.9.0:** Chat 15, Text to Speech 15,
> Video to Text 15, Image to Text 15, Text to Image 11,
> Image to Image 9, Text to Video 9, Semua dalam Satu 9.
> Tambahannya +5 per kategori; kategori yang belum 15 karena
> sebelumnya belum 10 dinyatakan jujur. Ukuran byte persis
> terverifikasi HEAD (wajib agar status paket lengkap bisa
> dipercaya); URL/ukuran tidak dikarang. Uncensored nyata ada di
> Chat dan Text to Image (Pony); kategori lain tidak dipaksakan
> label uncensored yang tidak nyata. Mesin gambar/video/vision/
> ASR/omni belum dibundel, jadi modelnya belum bisa dipilih aktif.
>
> **Skema versi:** angka pertama naik bila angka kedua sampai 9
> lalu kembali 0; angka kedua tambahan fitur; angka terakhir
> revisi sampai 99. versionCode = mayor×10000 + minor×100 +
> revisi (1.8.5 = 10805). Release hanya saat pengguna bilang;
> versi boleh loncat.

APK chat AI dengan tiga jalur otak, plus dua fitur background:

1. **Cloud provider** — OpenRouter, OpenAI, Groq, DeepSeek, Together AI, atau provider
   custom lain yang formatnya OpenAI-compatible.
2. **Local server di PC (LAN)** — Ollama atau LM Studio di PC, diakses HP lewat WiFi rumah.
3. **Local Offline di HP** — model GGUF jalan langsung di HP pakai llama.cpp, tanpa internet.
4. **Katalog model local + download background** — 15 model GGUF Chat pilihan (ringan,
   uncensored, sampai eksperimental 30B) dan katalog kategori lain bisa didownload
   di background walau aplikasi ditutup/dipindah, dengan notifikasi progress dan resume.
5. **Agent Local Background** — agent siaga di background; kirim tugas local, tinggal
   aplikasi, hasil masuk riwayat + notifikasi saat selesai.
6. **Lampiran file & gambar** — edit file teks/kode dengan pratinjau diff + backup
   otomatis; kirim gambar ke model vision cloud/LAN.
7. **Media Cloud** — generate/edit gambar, TTS, dan video via provider
   cloud sesuai kemampuan kategori (job video berjalan di background,
   notifikasi saat selesai).
8. **UI hitam elegan** — layar chat bersih, menu, composer pill dengan tombol
   tambah, menu lampiran melayang (Kamera/Foto/Video/File), dan panel yang
   hanya muncul saat dibutuhkan lalu bisa hilang lagi.
9. **Multi-percakapan (baru di v0.6)** — chat baru tidak menghapus chat lama.
   Semua percakapan tersimpan dan bisa dibuka lagi dari menu.
10. **Local lebih cepat** — konteks yang diolah model local
    dipangkas berdasarkan perkiraan token, ada indikator token/detik, dan
    pilihan panjang jawaban Singkat/Normal/Panjang/Tanpa limit
    (Tanpa limit adalah default sejak v1.9.0).

> **Status build ini (`MzLocalAgent-v1.6.apk`):** update menimpa
> Mz Local Agent v1.5 (package `com.mz.agent`, jangan uninstall).
> Dua perbaikan dari laporan pengguna:
>
> 1. **Keyboard tidak lagi menutupi chat.** Saat keyboard dibuka,
>    composer naik tepat di atas keyboard dan daftar chat bergeser
>    ke pesan terakhir (bila kamu memang sedang di bawah; kalau
>    sedang membaca riwayat di atas, posisi tidak ditarik turun).
>    Baris meter token tidak menimpa pesan terakhir, dan field di
>    panel Pengaturan/Model Local/Media/Agent/Backup/Credit digeser
>    agar terlihat di atas keyboard.
> 2. **Chat Local Offline jalan di background.** Mengirim pesan
>    local lalu keluar aplikasi/menutup layar tidak lagi membatalkan
>    generate: prosesnya foreground service (satu antrian dengan
>    Agent Siaga, tidak berebut model), hasil masuk percakapan asal.
>    Notifikasi progres foreground dibuat senyap/minimal (kewajiban
>    Android, tanpa bunyi/getar); yang berbunyi hanya notifikasi
>    **Balasan selesai** berisi cuplikan jawaban + nama model saat
>    aplikasi di background, ketuk membuka percakapan asal. Bila
>    kamu sedang membuka percakapan itu, tidak ada notifikasi
>    selesai yang mengganggu. Stop bisa dari tombol di aplikasi
>    atau notifikasi.
>
> Batas jujur Android: bila aplikasi di-force-stop atau prosesnya
> dibunuh sistem/penghemat baterai HP, generate tidak bisa lanjut
> dari titik itu. Saat aplikasi dibuka lagi statusnya jelas
> "terputus" dengan pilihan **Coba lagi** (mengulang pesan yang
> sama), bukan diam. Izin notifikasi diminta saat kirim pesan
> local; tanpa izin itu balasan tetap masuk percakapan, hanya
> notifikasinya tidak tampil.
>
> Semua fitur sebelumnya dipertahankan, termasuk kategori
> **Backup**, Credit, katalog 14 model, kontrol + kecepatan
> download, pemilih mode, indikator Agent mengetik… X dtk, dan
> optimasi native v1.4. Kamu penguji pertamanya di HP.

## Pindah ke Mz Local Agent (v0.8) — baca ini dulu

Mulai v0.8 aplikasi berganti nama jadi **Mz Local Agent** dengan package
baru `com.mz.agent`. Karena package berubah, Android menganggapnya
aplikasi baru, jadi pindahnya lewat ekspor/impor. Ada **dua APK**:

1. **`1-update-lama-ekspor-v0.8.apk`** — update aplikasi lama
   (package `com.budi.aichat`, menimpa v0.7, jangan uninstall).
   Install ini dulu, buka aplikasi, lalu menu **Pindah ke Mz Local
   Agent** (atau Pengaturan Provider → Ekspor backup). Simpan file
   `mz-local-agent-backup.zip` di tempat yang gampang ditemukan
   (mis. folder Download). Isinya: semua percakapan, pengaturan,
   model local yang sudah didownload, dan galeri media.
   **Siapkan ruang kosong** minimal sebesar total model yang sudah
   didownload (file backup kira-kira sebesar itu).
2. **`2-MzLocalAgent-v0.8.apk`** — aplikasi baru Mz Local Agent
   (package `com.mz.agent`, ikon logo flat Mz hitam). Install, buka, lalu menu
   **Backup → Impor backup** (juga ada di layar awal dan
   Pengaturan Provider → Buka Backup), pilih file backup tadi.
   Percakapan, pengaturan, model, dan galeri dipulihkan.
3. **Isi ulang API key** di Pengaturan Provider (dan key fal.ai di
   panel Media bila dipakai). API key sengaja TIDAK ikut backup
   karena tersimpan terenkripsi khusus aplikasi lama.
4. Cek chat local + cloud jalan normal di aplikasi baru. **Setelah
   terbukti beres, aplikasi lama boleh dihapus** (uninstall AI Chat
   Semua Mode) dan file backup boleh dihapus/disimpen sebagai cadangan.

Catatan: selama proses pindah kedua aplikasi bisa terinstall
berdampingan, tidak bentrok. Update berikutnya memakai package
`com.mz.agent` (Mz Local Agent) saja.

### Baru lain di v0.8

- **Dialog kustom gelap** di semua layar (menu percakapan, konfirmasi,
  biaya, RAM/storage, diff/simpan, pilih mode/model, error,
  ekspor/impor): latar gelap membulat, ikon garis, Hapus merah
  lembut, Batal abu netral. Tidak ada lagi dialog bawaan abu-abu
  kotak dengan tombol teal.
- **Meter token local**: setelah jawaban local (dan di status tugas
  Agent Siaga) tampil caption ringkas, mis. "Token local: prompt
  ~1.240 (perkiraan), jawaban 180, konteks 1.420/2.048, 12,3
  token/detik, kata pertama 2,5 dtk." Token prompt adalah perkiraan,
  token jawaban hitungan mesin. Local tidak ada biaya/kuota token;
  ini info pemakaian konteks + kecepatan saja.
- **Bahasa UI menyesuaikan region**: Pengaturan Provider → Bahasa:
  Otomatis (region HP) / Indonesia / English, default Otomatis
  (locale id → Indonesia, selain itu English). Ganti bahasa langsung
  terlihat dan tersimpan, ikut ekspor/impor pengaturan. UI utama
  (menu, panel, dialog, status, notifikasi, katalog label umum)
  diterjemahkan ke English; nama model/provider tetap, dan catatan
  panjang katalog model masih Bahasa Indonesia.

### Baru di v1.2: kontrol download di aplikasi + multi-koneksi

Kartu katalog model yang sedang didownload kini punya tombol
**Pause** dan **Batal download** langsung di aplikasi (sebelumnya
hanya di notifikasi), dengan status persen, MB terdownload/total,
kecepatan, dan perkiraan sisa waktu. Saat dijeda tombolnya jadi
**Lanjut download** + **Batal download** dan status "Dijeda di x%".
Batal meminta konfirmasi lalu menghapus file sebagian; file parsial
tanpa download aktif dibedakan sebagai **Hapus parsial**. Download
memakai 4 koneksi paralel (HTTP Range per segmen + metadata segmen
persisten) dengan fallback otomatis ke satu koneksi bila server
tidak mendukung Range. File sebagian dari versi sebelumnya tetap
bisa dilanjutkan. Kecepatan akhir tetap tergantung jaringan/server.
Dialog **Pilih mode** (ketuk chip mode di atas) juga diperbaiki:
grup Cloud / LAN dan grup Local Offline berisi semua model yang
sudah terdownload (nama katalog + ukuran, titik biru pada yang
aktif); ketuk model langsung mengaktifkannya.

### Baru di v1.1: kategori Backup penuh

Menu **Backup** di menu samping (juga layar awal dan Pengaturan
Provider → Buka Backup) membuka panel Backup: ringkasan isi saat ini
(jumlah percakapan, model + ukuran, galeri, perkiraan ukuran file),
tombol **Ekspor backup** dan **Impor backup**, serta langkah pindah
ke device lain. Ekspor sekarang berfungsi penuh di Mz Local Agent,
bukan hanya di aplikasi lama: ekspor di device lama, kirim file
`mz-local-agent-backup.zip` (kabel/Drive/Bluetooth/dll), install
Mz Local Agent di device baru, lalu **Backup → Impor backup** dan
isi ulang API key. Backup dari aplikasi lama tetap kompatibel.
API key tidak ikut backup. Bahasa panel mengikuti pengaturan
Bahasa (Indonesia/English).

### Baru di v1.0: Dukung Kreator + Media Sosial di Credit

Panel **Credit** kini memuat grup **Dukung Kreator** (Sociabuzz
`bimaldysh`, Saweria `BimaGigu`) dan **Media Sosial** (Facebook
`bima.aldyansyah`, TikTok `@bimasianakpintar`, Instagram
`bimaldysh`, GitHub `bimz700`). Tiap baris menampilkan nama platform
+ username dan bisa diketuk untuk membuka browser. Bahasa mengikuti
pengaturan Bahasa (Indonesia/English).

### Baru di v0.9: bagian Credit

Menu **Credit** (di menu samping, juga Pengaturan Provider → Lihat
Credit) membuka panel berisi logo, nama dan versi aplikasi,
**Dibuat oleh Bima Aldyansyah**, serta kredit teknologi dan sumber
model: llama.cpp (lisensi MIT), Hugging Face, OpenRouter, fal.ai,
Ollama/LM Studio, dan para pembuat model katalog (Qwen/Alibaba,
Llama/Meta, Gemma/Google, Phi/Microsoft, DeepSeek, Dolphin/Cognitive
Computations, abliterated huihui-ai/mradermacher, Muse-Glimmer
0bserverx). Model dan layanan pihak ketiga milik pemiliknya
masing-masing dan tunduk pada lisensi/ketentuan mereka; API key dan
saldo provider milik pengguna sendiri. Tautan llama.cpp dan
Hugging Face bisa diketuk untuk membuka browser. Bahasa panel
mengikuti pengaturan Bahasa (Indonesia/English).

---

Syarat HP: Android 8.0 (API 26) ke atas. Mode local offline butuh HP 64-bit (arm64),
yang mana hampir semua HP sekarang.

---

## Cara update dari versi sebelumnya (penting: jangan uninstall)

1. Salin `AIChat-semua-mode-v0.6.apk` ke HP, ketuk file-nya, pilih **Update/Install**.
   Ini menimpa versi lama (package dan tanda tangan sama, versi naik ke 0.6).
2. **Jangan uninstall dulu dan jangan hapus data aplikasi** — model yang sudah
   terdownload (mis. Qwen 1,04 GB), pengaturan, API key, dan riwayat chat tetap kepakai.
3. Riwayat chat lamamu otomatis menjadi percakapan pertama di menu;
   tidak ada yang hilang.

Install pertama kali: sama, ketuk APK-nya; kalau muncul peringatan
"install dari sumber tidak dikenal", izinkan untuk file manager/browser yang kamu pakai.
APK ini ditandatangani *debug key* (tes pribadi), bukan untuk Play Store.

## Tampilan & cara navigasi

- **Layar chat bersih**: latar hitam, di atas hanya tombol menu, chip mode
  aktif di tengah (ketuk untuk ganti Cloud/Local), dan tombol chat baru.
- **Menu**: Chat baru, Pengaturan Provider, Model Local, Agent Siaga,
  lalu daftar percakapan tersimpan.
- **Panel bisa hilang**: Pengaturan/Model Local/Media/Agent tampil layar
  penuh; tutup dengan tombol silang di kanan atas atau Back.
- **Composer pill**: tombol tambah di kiri, kolom teks di tengah, tombol
  kirim biru di kanan (berubah jadi Stop saat AI menjawab).
- **Menu lampiran**: Kamera, Foto, Video, File. Video belum bisa dibaca
  model chat; aplikasi akan menawarkan panel Media.

## Multi-percakapan (v0.6)

- Tombol **chat baru** (kanan atas, atau di menu) membuat percakapan kosong
  baru. **Chat lama tidak dihapus** dan tetap tersimpan.
- Buka **menu** untuk melihat semua percakapan: judul, cuplikan pesan
  terakhir, dan waktunya. Ketuk untuk membuka. Percakapan yang sedang
  dibuka ditandai titik biru.
- Judul dibuat otomatis dari pesan pertamamu. Tombol titik tiga di kanan
  tiap percakapan (atau tekan lama) untuk **Ganti nama** dan **Hapus**.
  Menghapus hanya menghilangkan percakapan itu.
- Ada kolom **Cari percakapan** untuk memfilter judul dan isi.
- Hasil tugas Agent Siaga masuk ke percakapan asal tugas itu, walau kamu
  sedang membuka percakapan lain. Notifikasinya membuka percakapan asal.
- Batas aman: maks 200 percakapan dan 1.000 pesan per percakapan. Bila
  lewat, yang paling lama tidak aktif dipangkas lebih dulu.
- Update dari versi lama: riwayat chat lama otomatis menjadi percakapan
  pertama. Model, pengaturan, dan API key tidak berubah.

## Kecepatan local (v1.4)

Fase sebelum kata pertama lama terutama karena model mengolah ulang
riwayat chat (prefill) di CPU HP setiap kirim. Di v1.4:

- Backend CPU llama.cpp dipilih saat runtime sesuai fitur CPU HP
  (dotprod/fp16/i8mm/SVE2/SME bila ada; armv8.0 untuk HP lama).
- Prompt riwayat dibatasi maks ~320 token untuk model kecil
  (system ringkas + 2-3 giliran terakhir), konteks 1024, prefill
  per 64 token. Pesan terakhirmu utuh; edit file augmented tetap
  bisa lebih besar dengan konteks 2048.
- Setelah jawaban selesai, status di bawah chat menunjukkan kecepatan,
  misalnya "Local: 8,5 token/detik, kata pertama 2,1 dtk".
- Di **Model Local** ada pilihan **Jawaban local: Singkat / Normal /
  Panjang**. Singkat paling cepat selesai. Edit file tetap dapat jatah besar.
- Jumlah thread CPU dipilih otomatis dari jumlah core HP dan ditampilkan
  di status Model Local.
- Yang belum dikerjakan: memakai ulang cache konteks antar-pesan
  (KV-cache reuse). Itu langkah berikutnya karena harus benar dulu —
  jawaban yang nyasar antar-percakapan lebih buruk daripada lambat.
- Kecepatan nyata tetap tergantung chipset, RAM, suhu HP, dan ukuran
  model. Model 1,5B jauh lebih cepat daripada 7B; DeepSeek R1 memang
  berpikir dulu sebelum menjawab.

## Mode Cloud: OpenRouter (paling gampang mulai)

1. Buat akun di <https://openrouter.ai>, lalu buat API key di menu **Keys**.
   Isi saldo / pakai model gratis yang tersedia di sana (cek daftar modelnya).
2. Di aplikasi: chip mode di atas pilih **Cloud / LAN**, lalu **menu → Pengaturan Provider**.
3. Provider pilih **OpenRouter** (Base URL otomatis `https://openrouter.ai/api/v1`).
4. Tempel **API key** milikmu.
5. Tekan **Ambil daftar model**, pilih modelnya (atau ketik manual, mis. `openai/gpt-4o-mini`).
6. Tekan **Simpan pengaturan**, tutup panel dengan tombol silang/Back, mulai chat.

Provider lain sama caranya: pilih preset-nya (OpenAI/Groq/DeepSeek/Together),
isi API key dari situs provider itu, ambil daftar model, simpan.
Untuk provider yang tidak ada di daftar, pilih **Custom** lalu isi Base URL-nya sendiri
(umumnya berakhiran `/v1`).

## Mode LAN: Ollama di PC

HP dan PC harus tersambung ke **WiFi yang sama**.

1. Install Ollama di PC dari <https://ollama.com>, lalu tarik model, contoh:
   `ollama pull llama3.2`
2. Supaya bisa diakses dari HP (bukan cuma dari PC sendiri), jalankan Ollama dengan
   host terbuka:
   - Windows: tutup Ollama dari system tray, buka PowerShell:
     `$env:OLLAMA_HOST="0.0.0.0"; ollama serve`
   - Linux/macOS: `OLLAMA_HOST=0.0.0.0 ollama serve`
3. Cari IP PC di jaringan rumah: Windows `ipconfig`, Linux/macOS `ip a` / `ifconfig`.
   Contoh hasilnya `192.168.1.10`.
4. Izinkan Ollama lewat firewall PC bila diminta (port `11434`).
5. Di aplikasi: **Pengaturan** → provider **Ollama (LAN PC)** →
   Base URL ganti jadi `http://IP-PC-KAMU:11434/v1` → API key **kosongkan** →
   **Ambil daftar model** → pilih model → **Simpan**.

## Mode LAN: LM Studio di PC

1. Buka LM Studio, download model, masuk tab **Developer / Local Server**,
   nyalakan server (port bawaan `1234`), aktifkan akses dari jaringan lokal
   ("Serve on Local Network") bila ada opsinya.
2. Di aplikasi: provider **LM Studio (LAN PC)** →
   Base URL `http://IP-PC-KAMU:1234/v1` → API key kosong →
   **Ambil daftar model** → pilih → **Simpan**.

> Koneksi LAN memakai HTTP biasa (tidak terenkripsi). Hanya pakai di WiFi rumah
> sendiri. Jangan arahkan ke server di WiFi publik/kantor orang, dan jangan isi API key
> cloud ke Base URL HTTP.

## Mode Local Offline + katalog model + download background

Di **menu → Model Local** ada **katalog 14 model** yang bisa didownload, dikelompokkan
per kebutuhan RAM. Tiap model menampilkan ukuran, kebutuhan RAM, status
(belum download / mendownload x% + kecepatan + sisa waktu / dijeda / parsial /
terdownload), dan tombol yang mengikuti state: **Download / Pakai / Hapus**,
saat download jalan **Pause / Batal download**, saat dijeda
**Lanjut download / Batal download**. Model yang sedang dipakai ditandai
**Aktif**. Hanya **satu download** yang jalan dalam satu waktu.

Rating tier: **Ringan**, **Seimbang**, **Berat**, **Uncensored**, **Eksperimental** (titik warna kecil di aplikasi).

| Rating | Model | Ukuran | RAM min / nyaman | Catatan |
|---|---|---:|---|---|
| Ringan | Llama 3.2 1B Instruct Q4_K_M | 0,75 GB | 4 GB / 6 GB | Inggris bagus, Indonesia cukup |
| Ringan | Gemma 3 1B IT Q4_K_M | 0,75 GB | 4 GB / 6 GB | Google Gemma mungil, multibahasa |
| Ringan | **Qwen2.5 1.5B Instruct Q4_K_M** | 1,04 GB | 4 GB / 6–8 GB | Rekomendasi utama, Bahasa Indonesia bagus |
| Seimbang | DeepSeek-R1 Distill Qwen 1.5B Q4_K_M | 1,04 GB | 6 GB / 8 GB | Reasoning: mikir dulu, jadi lebih lambat |
| Seimbang | Llama 3.2 3B Instruct Q4_K_M | 1,88 GB | 6 GB / 8 GB | Percakapan umum enak |
| Seimbang | Qwen2.5 3B Instruct Q4_K_M | 1,96 GB | 6 GB / 8 GB | Indonesia lebih enak dari 1.5B |
| Seimbang | Phi-4 Mini Instruct Q4_K_M | 2,32 GB | 8 GB / 8–12 GB | Kuat logika & koding |
| Berat | Qwen3 4B Q4_K_M | 2,33 GB | 8 GB / 12 GB | Lebih pintar, mulai berat |
| Berat | Qwen2.5 7B Instruct Q4_K_M | 4,36 GB | 8 GB mepet / 12 GB | Kualitas 7B, lambat & panas |
| Uncensored | Qwen2.5 1.5B Abliterated Q4_K_M | 0,92 GB | 4 GB / 6 GB | Uncensored paling ringan, Indonesia bagus |
| Uncensored | **Dolphin 3.0 Qwen2.5 3B Q4_K_M** | 1,80 GB | 6 GB / 8 GB | Rekomendasi uncensored buat HP |
| Uncensored | Dolphin 3.0 Llama 3.2 3B Q4_K_M | 1,88 GB | 6 GB / 8 GB | Basis Llama, Inggris lebih kuat |
| Uncensored | Dolphin 3.0 Llama 3.1 8B Q4_K_M | 4,58 GB | 8 GB mepet / 12 GB | Kualitas 8B, lambat & panas |
| Eksperimental | Muse-Glimmer-30B Heretic TQ2_0 | 7,79 GiB (8,37 GB) | 12 GB / 16 GB+ | Uncensored, lihat peringatan di bawah |

**Spek HP minimal (semua tier):** Android 8.0+, CPU 64-bit **arm64**, storage bebas
minimal **ukuran model + 1 GB**. Chipset kelas menengah ke atas disarankan untuk
Seimbang ke atas; flagship/kelas atas untuk Berat/Eksperimental. Kecepatan sangat
tergantung chipset, HP bisa panas — tutup aplikasi lain saat model besar jalan.
Sebelum download, aplikasi menampilkan RAM total HP-mu dan memberi peringatan bila
di bawah minimum model (kamu tetap bisa lanjut atas risiko sendiri), dan menolak
bila storage tidak cukup.

Panel **Pengaturan Media** (dari kartu kategori di Model Local) punya tab **Gambar / Edit / Video** yang benar-benar berganti isi: Gambar hanya prompt + OpenRouter, Edit wajib gambar sumber, Video hanya fal.ai (gambar sumber opsional).

Grup **Uncensored** menjawab lebih bebas daripada model biasa. Kualitas dan
kebenaran jawabannya tanggung jawabmu.

Semua model katalog dipakai untuk **teks saja** di aplikasi ini. Fitur lihat
gambar/vision (yang butuh file pendamping mmproj) **tidak termasuk**.

### Muse-Glimmer-30B (eksperimental)

Model 30B ini butuh RAM bebas sekitar **10 GB+**. Di HP RAM 8 GB hampir pasti
**gagal dimuat / aplikasi dibunuh sistem**; RAM 12 GB sangat mepet; RAM 16 GB pun
lambat dan panas. Sebelum download, aplikasi menampilkan dialog berisi ukuran
8,37 GB, RAM total HP-mu, ruang kosong, dan peringatan sesuai RAM — kamu tetap
boleh lanjut atas risikomu sendiri. Storage bebas harus minimal ukuran model + 1 GB.
Setelah download, file diverifikasi ukuran persis + format GGUF + **SHA256**.
Model besar (>4 GB) dimuat dengan konteks 1024 token demi hemat RAM; bila gagal
muat (RAM kurang), aplikasi menyarankan kembali ke Qwen2.5 1.5B.

### Download background

- Download jalan sebagai *foreground service*: aplikasi boleh ditutup/dipindah,
  chat cloud tetap bisa dipakai, progress (persen, MB, kecepatan, sisa waktu)
  kelihatan di **notifikasi**, di kartu katalog modelnya, dan di kartu
  Download background.
- **Pause / Lanjut download / Batal download** ada di kartu katalog, kartu
  Download background, dan notifikasi — semuanya sinkron. **Pause**
  benar-benar menghentikan transfer dan mempertahankan progres: lanjutkan
  kapan pun (resume, tidak mengulang dari nol), termasuk setelah HP restart.
  **Batal download** meminta konfirmasi lalu menghapus file sebagian.
  Kalau Android menolak melanjutkan otomatis setelah restart, muncul
  notifikasi "ketuk untuk melanjutkan".
- Download memakai **beberapa koneksi paralel** (4 untuk model katalog,
  HTTP Range per segmen, metadata segmen tersimpan agar pause/resume/restart
  tetap benar). Ini membantu bila satu koneksi dibatasi server/jaringan;
  kecepatan akhir tetap dibatasi jaringan dan server — bukan jaminan
  sekian kali lipat. Bila server tidak mendukung Range atau segmen gagal
  berulang, aplikasi otomatis kembali ke satu koneksi seperti sebelumnya.
  File sebagian dari versi lama tetap bisa dilanjutkan.
- Opsi **Download hanya saat WiFi** (default nyala) supaya kuota aman; kalau WiFi
  putus, download menunggu WiFi lagi.
- Sebelum mulai, aplikasi mengecek ruang kosong; setelah selesai, ukuran dan
  format GGUF diverifikasi (plus SHA256 untuk Muse-Glimmer). Model yang sudah
  ada tidak didownload ulang. Selesai download, model itu otomatis jadi aktif.
- **Import .gguf dari storage** tetap ada kalau kamu punya file model sendiri,
  plus **Pilih model tersimpan / Muat model / Lepas model / Hapus model**.

Catatan performa: model 1–3B adalah ukuran yang masuk akal untuk HP. Model 7B ke
atas lambat, panas, dan boros RAM di kebanyakan HP; 30B hanya untuk HP RAM sangat
besar dan kesabaran ekstra. Konteks chat local 2048 token (1024 untuk model
>4 GB) — kalau muncul pesan konteks kepenuhan, mulai **Chat baru**. Agent Siaga
memakai model aktif yang kamu pilih di katalog.

## Agent Local Background

Di **menu → Agent Siaga**:

1. Nyalakan **Agent Siaga aktif**. Muncul notifikasi status persisten
   (siaga/mikir, tombol **Stop tugas** dan **Matikan agent**).
2. Pilih mode **Local Offline**, kirim pesan seperti biasa. Pesan masuk
   **antrian tugas** (FIFO, satu generasi dalam satu waktu, status tiap tugas
   kelihatan di Agent Siaga). Kamu boleh tinggal aplikasi — hasil jawaban masuk
   riwayat chat dan ada notifikasi **"Tugas agent selesai"**.
3. Mode siaga:
   - **Siaga Hemat** (default): model dilepas saat idle, dimuat lagi saat ada tugas.
     Hemat RAM/baterai, tugas pertama butuh beberapa detik ekstra untuk memuat model.
   - **Siaga Cepat**: model tetap di RAM, langsung jawab, tapi RAM terpakai terus.
4. Pengaman otomatis:
   - Baterai **<20% dan tidak dicas** → tugas menunggu (bisa dioverride dengan
     centang "Tetap jalan walau baterai <20%").
   - HP **terlalu panas** → tugas ditunda/dihentikan anggun.
   - Wake lock hanya selama generasi berjalan, selalu dilepas setelahnya.
5. Agent nyala lagi setelah HP restart bila saklarnya masih aktif (bila Android
   membatasi, muncul notifikasi untuk menyalakannya lagi lewat aplikasi).

Agent hanya menjawab tugas teks memakai model local. Ia **tidak** mengakses file,
aplikasi lain, atau layar HP kamu (tidak ada izin accessibility).


## Lampiran file: tanya isi & edit file (tombol tambah → File)

1. Tekan tombol **tombol tambah** di composer → **File**, pilih file teks/kode dari HP
   (txt, md, java, kt, py, js, ts, html, css, xml, json, csv, log, sh, lua, dll;
   maks 512 KB).
2. Chip lampiran muncul. Centang **Edit file** bila kamu minta AI merevisi file;
   lepas centang bila hanya mau bertanya soal isinya.
3. Tulis instruksi, mis. "perbaiki errornya" atau "rapikan dan tambah komentar",
   lalu **Kirim**. Jalan di mode Cloud, LAN, maupun Local Offline (model local
   konteksnya kecil, jadi untuk file besar lebih enak pakai cloud/model besar).
4. Bila AI mengembalikan revisi, aplikasi menampilkan **pratinjau diff**
   (+ baris tambah, − baris hapus). Tidak ada yang ditulis sebelum kamu memilih:
   - **Simpan sebagai file baru** — kamu pilih nama/lokasi sendiri.
   - **Timpa file asal (+backup)** — hanya bila file asal writable; isi lama
     dibackup otomatis dulu ke folder backup internal aplikasi
     (`files/backups/`, nama diawali tanggal-jam).
   - **Nanti saja** — revisi tetap bisa disimpan lewat tombol
     "Simpan revisi file terakhir" di atas kolom pesan.
5. Bila model menjawab tanpa format revisi, jawaban tampil sebagai chat biasa
   dan tidak ada opsi simpan (coba lagi / pakai model lebih pintar).

Catatan privasi: isi file yang dilampirkan dikirim ke provider/mode yang aktif
(cloud = ke server provider; local = tidak keluar HP). Isi file tidak disimpan
ke riwayat chat, hanya nama file + instruksimu.

## Lampiran gambar: lihat gambar via cloud/LAN (tombol tambah → Kamera/Foto)

1. Tekan **tombol tambah → Kamera** untuk foto langsung, atau **tombol tambah → Foto** untuk pilih
   gambar dari galeri. Gambar diperkecil otomatis (maks sisi
   1568 px, JPEG) supaya hemat kuota, thumbnail-nya tampil di chat.
2. Tulis pertanyaan ("tulisan di screenshot ini apa?") lalu **Kirim** di mode
   **Cloud/LAN** dengan model yang bisa vision (mis. model Gemini/GPT di
   OpenRouter, atau model vision seperti llava/qwen2.5vl di Ollama PC).
3. Di mode Local Offline gambar belum bisa dibaca — vision local offline
   (Qwen2.5-VL/Gemma 3 + mmproj) adalah rencana tahap berikutnya. Aplikasi akan menawarkan
   pindah ke Cloud/LAN bila kamu mengirim gambar di mode local.

## Media: generate/edit gambar (OpenRouter)

1. Pilih kategori **Text to Image** / **Image to Image** di chip composer (model/key diatur di Pengaturan Media dari Model Local).
2. Tulis prompt. Untuk edit, tekan **Pilih gambar sumber** dulu.
3. Model gambar default `google/gemini-2.5-flash-image` (bisa diganti model
   image OpenRouter lain), pilih rasio (1:1, 16:9, 9:16, 4:3, 3:4).
4. Tekan **Generate**. Memakai API key OpenRouter yang sudah kamu simpan di
   Pengaturan (provider aktif harus OpenRouter) dan **memotong saldo
   OpenRouter** sesuai harga model — ada dialog konfirmasi biaya yang bisa
   dimatikan di Media.
5. Hasil tampil di Media + tersimpan di galeri media aplikasi. Tombol
   **Simpan ke Galeri** menyalin ke galeri HP (folder Pictures/AIChat),
   **Bagikan** mengirim ke aplikasi lain.

## Media: generate video (fal.ai)

1. Daftar di <https://fal.ai>, buat API key di **dashboard/keys**, isi saldo.
2. Isi API key fal di **Pengaturan Media** (dari Model Local), lalu pilih kategori **Text to Video** di composer. Tempel API key fal
   (disimpan terenkripsi di HP, sama seperti key lain).
3. Endpoint default `fal-ai/kling-video/v2.5-turbo/pro/text-to-video`
   (bisa diganti endpoint model video fal lain). Atur durasi (5/10 detik)
   dan rasio (16:9, 9:16, 1:1). Field JSON tambahan tersedia untuk yang
   mahir dan ingin mengirim parameter khusus skema endpoint.
4. Image-to-video: pilih gambar sumber, lalu ganti endpoint ke varian
   image-to-video modelmu (eksperimental — tergantung skema endpoint;
   gambar dikirim sebagai data URI di field `image_url`).
5. Tekan **Generate**. **Video adalah yang paling mahal** — biaya
   tergantung model/durasi di fal dan saldo fal-mu terpotong; dialog
   konfirmasi biaya muncul dulu.
6. Job berjalan **di background** (boleh tutup aplikasi): notifikasi status
   tampil, dan saat selesai ada notifikasi hasil. MP4 hasil tersimpan di
   galeri media aplikasi, bisa diputar (Putar video), disimpan ke galeri
   HP (Movies/AIChat), atau dibagikan. Job yang belum selesai dilanjutkan
   polling-nya setelah aplikasi dibuka lagi / HP restart.

## Troubleshooting Local Offline macet / lama

Mode Local Offline **tidak butuh jaringan sama sekali** setelah model
selesai didownload. Bila jawaban tidak keluar:

1. Pastikan download model **selesai 100%** di menu **Model Local**
   (status terdownload, bukan parsial/dijeda). File yang belum utuh
   sekarang ditolak dengan pesan jelas.
2. Tes di **chat baru** dengan pesan pendek, mis. "halo". Riwayat panjang
   dengan jawaban panjang membuat model membaca ulang riwayat tiap pesan;
   v1.4 memangkasnya ke maks ~320 token, tapi chat baru tetap paling ringan.
3. Perhatikan indikator **Agent mengetik… X dtk** (detiknya naik tiap
   detik) di bubble jawaban. Sejak v1.5 tidak ada lagi baris progres
   prompt/token saat menunggu; detail teknisnya tetap tercatat di
   baris "Debug local terakhir" panel Model Local.
4. Atur **Jawaban local: Singkat** di panel Model Local agar jawaban
   selesai lebih cepat di HP lambat/panas.
5. Tutup aplikasi berat lain dan biarkan HP adem; model 1.5B pun bisa
   sangat lambat bila RAM mepet atau HP kepanasan (thermal throttling).
6. Bila tidak ada kata pertama melewati batas watchdog, generate
   dihentikan otomatis dan muncul pilihan **Coba lagi / Ganti model**.
   Tombol **Stop** juga bisa dipakai kapan saja dan chat berikutnya
   tetap bisa jalan tanpa restart aplikasi.
7. Untuk laporan bug, screenshot panel **Model Local**: ada baris
   "Debug local terakhir" (model, tahap, jam, kecepatan prompt/
   generate, thread, n_ctx, batch, backend CPU terdeteksi).

## Roadmap tahap berikutnya (belum ada di v0.6)

- **Vision local offline**: model Qwen2.5-VL / Gemma 3 multimodal + file
  mmproj pendamping di katalog, supaya lampiran gambar bisa dibaca tanpa
  internet.
- **Generate gambar local eksperimental**: Stable Diffusion kecil di HP
  (download model 2–4 GB, RAM 8–12 GB, satu gambar bisa menit-menitan dan
  HP panas; kualitas di bawah cloud).
- Generate video local di HP tidak direncanakan (butuh GPU/RAM puluhan GB);
  video tetap lewat cloud.

## Izin yang diminta & kenapa

| Izin | Untuk apa |
|---|---|
| Internet + status jaringan | Cloud/LAN, download model, cek WiFi |
| Notifikasi (Android 13+) | Progress download, status agent, hasil tugas — wajib untuk background service |
| Foreground service (dataSync + specialUse) | Download model, agent, & polling job video tetap jalan saat aplikasi ditutup |
| Wake lock | CPU tidak tidur di tengah download/generasi (hanya selama aktif) |
| Nyala setelah restart | Lanjutkan download / agent siaga / polling job video setelah HP restart |
| Abaikan optimasi baterai (opsional, tombol di Agent Siaga) | Agent tidak dibunuh penghemat baterai HP (penting di Xiaomi/Oppo/Vivo dll) |

## Keamanan API key (BYOK — pakai key milikmu sendiri)

- **Tidak ada API key yang ditanam di APK ini.** Setiap pengguna mengisi key-nya sendiri.
- API key disimpan **terenkripsi di HP** memakai Android Keystore (AES-256-GCM).
  Kunci enkripsinya tidak bisa keluar dari HP.
- API key hanya dikirim ke provider yang kamu pilih, sebagai header `Authorization`.
- Jangan bagikan APK yang sudah kamu isi key — key-nya memang tidak ikut di file APK,
  tapi jangan juga membagikan key-nya ke orang lain. Kalau key bocor, hapus/rotasi
  di situs provider.
- API key fal.ai juga disimpan terenkripsi dengan cara yang sama.
- Riwayat chat, antrian tugas, hasil media, backup file edit, dan pengaturan
  tersimpan lokal di HP (tidak ada server kami).
  **Chat baru** menghapus riwayat dari HP.

## Fitur lain

- Chat streaming (jawaban muncul kata demi kata), tombol Stop saat AI menjawab.
- Riwayat chat tersimpan dan dimuat lagi saat aplikasi dibuka.
- **System prompt** dan **temperature** bisa diatur di Pengaturan.
- Pengaturan tiap provider diingat terpisah (Base URL, model, API key masing-masing).
- Pesan error HTTP ditampilkan apa adanya (401 = key salah, 404 = model/URL salah,
  429 = rate limit/saldo habis) supaya gampang didiagnosis.
- Pesan error local membedakan sebabnya: model belum ada, file korup/bukan GGUF,
  RAM kurang, konteks kepenuhan, atau HP bukan arm64.

## Keterbatasan v0.5

- Belum dites di HP fisik oleh pembuatnya — kamu penguji pertamanya, termasuk
  katalog model tambahan. Muse-Glimmer-30B belum dibuktikan bisa jalan di HP
  mana pun oleh pembuatnya; yang terverifikasi hanya URL/ukuran/checksum file
  dan dukungan arsitekturnya di llama.cpp yang terpasang.
- Kecepatan local bergantung HP; build native memakai varian CPU arm64 paling
  kompatibel (bukan yang tercepat untuk chipset tertentu).
- Lampiran gambar hanya bisa dibaca mode Cloud/LAN (vision local menyusul v0.6);
  generate gambar/video hanya via cloud (local menyusul/eksperimental).
  Fitur media cloud belum dites live melawan OpenRouter/fal oleh pembuatnya.
- Edit file hanya untuk file teks/kode maks 512 KB; PDF/DOCX belum bisa diedit.
- Belum ada suara atau markdown rendering — jawaban tampil sebagai teks biasa
  (bisa diseleksi & disalin).
- Satu riwayat chat saja (belum multi-percakapan). Jawaban agent masuk ke riwayat yang sama.
- Di sebagian HP, penghemat baterai pabrikan bisa tetap membunuh background service;
  pakai tombol "Izinkan jalan di background (baterai)" di Agent Siaga.

## Build dari source

Satu source, dibedakan parameter varian (v1.2 = varian mz):

- `VARIANT=legacy ./build.sh` → `1-update-lama-ekspor-v0.8.apk`
  (package `com.budi.aichat`, label AI Chat Semua Mode)
- `VARIANT=mz ./build.sh` → `MzLocalAgent-v1.2.apk`
  (package `com.mz.agent`, label Mz Local Agent, ikon `res-mz/`)

Manifest adalah template (`__PACKAGE__`/`__LABEL__` diisi build.sh);
nama class Java tetap `com.budi.aichat.*`, authority FileProvider dan
action intent diturunkan dari packageName saat runtime agar kedua
aplikasi tidak bentrok saat terinstall berdampingan.

Butuh JDK 17 + Android SDK (platform 34, build-tools 34) + NDK r26. Tanpa Gradle:

```bash
git clone https://github.com/ggml-org/llama.cpp third_party/llama.cpp
git -C third_party/llama.cpp checkout 622b7215475570b353851d3792e893f6656daabe
BUILD_NATIVE=1 ./build.sh   # APK semua-mode v0.5 (llama.cpp arm64 static)
./build.sh                  # tanpa native bila .so belum ada (cloud+LAN saja)
./tests/run_tests.sh        # tes host parser (ApiClient 14 + media/edit 36 tes)
```

Toolchain dicari di `~/workspace/tools/` (jdk17, android-sdk, android-ndk-r26d),
bisa dioverride lewat `JAVA_HOME` / `ANDROID_SDK_ROOT` / `ANDROID_NDK_HOME`.
Hasil APK ada di `~/workspace/your_files/ai-chat-apk/`.
llama.cpp yang dipakai: commit `622b7215475570b353851d3792e893f6656daabe`
(lisensi MIT, lihat repo ggml-org/llama.cpp).
