package com.budi.aichat;

import android.app.ActivityManager;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Konstanta + helper bersama Activity dan service background. */
public final class AppState {
    public static final String PREFS = "aichat";
    public static final String MODEL_URL =
            "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf";
    public static final String MODEL_FILE = "qwen2.5-1.5b-instruct-q4_k_m.gguf";
    public static final long MODEL_SIZE = 1117320736L; // terverifikasi via HEAD 2026-12-15

    // ---------- katalog model local yang bisa didownload ----------
    // Semua URL + ukuran persis terverifikasi HEAD (200 + accept-ranges: bytes)
    // pada 2026-12-15. File model TIDAK dibundel di APK; didownload user.
    /** Satu file dalam paket model (model + pasangan wajibnya). */
    public static final class PackageFile {
        public final String file, url, sha256;
        public final long size;
        PackageFile(String file, String url, long size, String sha256) {
            this.file = file; this.url = url; this.size = size;
            this.sha256 = sha256;
        }
    }

    private static PackageFile pf(String file, String url, long size) {
        return new PackageFile(file, url, size, null);
    }

    private static PackageFile pf(String file, String url, long size,
                                  String sha256) {
        return new PackageFile(file, url, size, sha256);
    }

    public static final class CatalogModel {
        public final String id, tier, name, badge, file, url, ramText, note, sha256;
        /** Kategori: "Text" (chat GGUF) atau kategori media v1.8. */
        public final String category;
        /** Lisensi model/dataset, ditampilkan di katalog. */
        public final String license;
        /** Status mesin offline yang jujur, ditampilkan di katalog. */
        public final String engineStatus;
        /** Ukuran TOTAL paket (semua file), bukan file utama saja. */
        public long size;
        /** Ukuran file utama saja. */
        public final long primarySize;
        /** Semua file paket: [0] file utama, sisanya pasangan wajib. */
        public PackageFile[] files;
        /**
         * Mesin offline-nya benar-benar bisa jalan di build ini?
         * Chat teks (llama.cpp) dan TTS (sherpa-onnx): true.
         * Kategori lain/omni: false, tidak boleh dipilih aktif.
         */
        public final boolean engineReady;
        public final int minRamGb;
        public final boolean experimental;
        /** Rekomendasi terbaik realistis buat HP di kategorinya. */
        public boolean recommended;
        /** Speaker id untuk model TTS multi-suara (Supertonic). */
        public int speakerId;

        CatalogModel(String id, String tier, String name, String badge, String file,
                     String url, long size, int minRamGb, String ramText, String note,
                     String sha256, boolean experimental) {
            this(id, tier, name, badge, file, url, size, minRamGb, ramText, note,
                    sha256, experimental, "Text", "Lihat lisensi model aslinya",
                    "Jalan offline di HP (llama.cpp)");
        }

        CatalogModel(String id, String tier, String name, String badge, String file,
                     String url, long size, int minRamGb, String ramText, String note,
                     String sha256, boolean experimental, String category,
                     String license, String engineStatus) {
            this.id = id; this.tier = tier; this.name = name; this.badge = badge;
            this.file = file; this.url = url; this.size = size;
            this.primarySize = size; this.minRamGb = minRamGb;
            this.ramText = ramText;
            this.note = note; this.sha256 = sha256; this.experimental = experimental;
            this.category = category; this.license = license;
            this.engineStatus = engineStatus;
            this.engineReady = "Text".equals(category) || CAT_TTS.equals(category);
            // Terbaik realistis buat HP per kategori (kualitas tertinggi
            // untuk RAM/ukuran wajar), ditandai + diurutkan paling atas.
            this.recommended = id.equals("qwen2.5-3b")
                    || id.equals("qwen25-omni-3b-q4_k_m")
                    || id.equals("supertonic-id-f1") || id.equals("supertonic-id-m1")
                    || id.equals("wan21-t2v-1.3b-q8_0")
                    || id.equals("sd-turbo-q8_0")
                    || id.equals("sd15-inpainting-q8_0")
                    || id.equals("qwen25-vl-3b-q4_k_m")
                    || id.equals("whisper-small-q5_1");
            this.files = new PackageFile[]{
                    new PackageFile(file, url, size, sha256)};
        }

        /**
         * Tambahkan file pasangan wajib (config/mmproj/voice/VAE/dll).
         * Satu entri katalog = satu paket satu tombol Download;
         * tidak ada entri pasangan terpisah lagi.
         */
        CatalogModel withFiles(PackageFile... extra) {
            PackageFile[] all = new PackageFile[files.length + extra.length];
            System.arraycopy(files, 0, all, 0, files.length);
            System.arraycopy(extra, 0, all, files.length, extra.length);
            files = all;
            long total = 0;
            for (PackageFile f : files) total += f.size;
            size = total;
            return this;
        }

        CatalogModel recommended() { recommended = true; return this; }
        CatalogModel speaker(int sid) { speakerId = sid; return this; }

        public boolean isCategoryModel() { return !"Text".equals(category); }
        public boolean isPackage() { return files.length > 1; }
    }

    public static final String CAT_T2I = "Text to Image";
    public static final String CAT_I2I = "Image to Image";
    public static final String CAT_T2V = "Text to Video";
    public static final String CAT_I2T = "Image to Text";
    public static final String CAT_TTS = "Text to Speech";
    public static final String CAT_V2T = "Video to Text";
    public static final String CAT_OMNI = "Semua dalam Satu";
    public static final String[] CATEGORIES = {
            CAT_T2I, CAT_I2I, CAT_T2V, CAT_I2T, CAT_TTS, CAT_V2T};

    // 15 model Chat sejak v1.9.0 (+5 dari 10; tambahan Ringan x2,
    // Seimbang, Berat, Uncensored). Kategori lain juga +5: TTS/I2T/V2T
    // jadi 15, T2I 11, I2I/T2V/Omni 9 karena sebelumnya belum 10.
    // Ukuran byte persis wajib terverifikasi HEAD, tidak dikarang.
    // Grup Uncensored (v0.7) terverifikasi HEAD 2026-12-15 (200 + accept-ranges).
    public static final CatalogModel[] CATALOG = {
            new CatalogModel("gemma3-1b", "Ringan",
                    "Gemma 3 1B IT Q4_K_M", "Ringan",
                    "google_gemma-3-1b-it-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF/resolve/main/google_gemma-3-1b-it-Q4_K_M.gguf",
                    806058496L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Google Gemma mungil, multibahasa. Teks saja di aplikasi ini. "
                            + "Spek min: Android 8.0+, CPU arm64 64-bit, storage bebas ukuran model + 1 GB.",
                    null, false),
            new CatalogModel("qwen2.5-1.5b", "Ringan",
                    "Qwen2.5 1.5B Instruct Q4_K_M", "Ringan · Indonesia bagus",
                    MODEL_FILE, MODEL_URL, MODEL_SIZE, 4, "RAM min 4 GB, nyaman 6–8 GB",
                    "Bahasa Indonesia bagus, keseimbangan terbaik buat HP. "
                            + "Spek min: Android 8.0+, CPU arm64 64-bit, storage bebas ukuran model + 1 GB.",
                    null, false),
            new CatalogModel("llama3.2-3b", "Seimbang",
                    "Llama 3.2 3B Instruct Q4_K_M", "Seimbang",
                    "Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Llama-3.2-3B-Instruct-GGUF/resolve/main/Llama-3.2-3B-Instruct-Q4_K_M.gguf",
                    2019377696L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Llama 3B: percakapan umum enak, terutama Inggris. "
                            + "Chipset kelas menengah ke atas disarankan.",
                    null, false),
            new CatalogModel("qwen2.5-3b", "Seimbang",
                    "Qwen2.5 3B Instruct Q4_K_M", "Terbaik buat HP",
                    "qwen2.5-3b-instruct-q4_k_m.gguf",
                    "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                    2104932768L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Naik kelas dari 1.5B: jawaban lebih nyambung & Indonesia lebih enak. "
                            + "Chipset kelas menengah ke atas disarankan.",
                    null, false).recommended(),
            new CatalogModel("phi4-mini", "Berat",
                    "Phi-4 Mini Instruct Q4_K_M", "Berat · logika & koding",
                    "microsoft_Phi-4-mini-instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/microsoft_Phi-4-mini-instruct-GGUF/resolve/main/microsoft_Phi-4-mini-instruct-Q4_K_M.gguf",
                    2491874688L, 8, "RAM min 8 GB, nyaman 8–12 GB",
                    "Microsoft Phi 3.8B: kuat di logika, matematika, dan koding untuk ukurannya. "
                            + "Chipset kelas menengah ke atas disarankan.",
                    null, false),
            new CatalogModel("qwen3-4b", "Eksperimental",
                    "Qwen3 4B Q4_K_M", "Eksperimental · hybrid thinking",
                    "Qwen3-4B-Q4_K_M.gguf",
                    "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
                    2497280256L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Qwen generasi baru 4B hybrid thinking: lebih pintar, mode mikirnya eksperimental di HP dan mulai berat. "
                            + "Chipset kelas atas/flagship disarankan; HP bisa panas, tutup app lain.",
                    null, false),
            new CatalogModel("qwen2.5-7b", "Berat",
                    "Qwen2.5 7B Instruct Q4_K_M", "Berat",
                    "Qwen2.5-7B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Qwen2.5-7B-Instruct-GGUF/resolve/main/Qwen2.5-7B-Instruct-Q4_K_M.gguf",
                    4683074240L, 8, "RAM min 8 GB (mepet), nyaman 12 GB",
                    "Kualitas kelas 7B, jauh di atas model kecil, tapi lambat & panas di HP. "
                            + "Chipset flagship disarankan; konteks dibatasi 1024 token.",
                    null, false),
            new CatalogModel("qwen2.5-1.5b-abliterated", "Uncensored",
                    "Qwen2.5 1.5B Abliterated Q4_K_M", "Uncensored",
                    "Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
                    "https://huggingface.co/mradermacher/Qwen2.5-1.5B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-abliterated.Q4_K_M.gguf",
                    986049088L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Versi uncensored (abliterated) dari Qwen2.5 1.5B: menjawab lebih bebas, "
                            + "Bahasa Indonesia tetap bagus untuk ukurannya. Paling ringan di grup ini.",
                    null, false),
            new CatalogModel("dolphin3-qwen2.5-3b", "Uncensored",
                    "Dolphin 3.0 Qwen2.5 3B Q4_K_M", "Uncensored · Rekomendasi",
                    "Dolphin3.0-Qwen2.5-3b-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Dolphin3.0-Qwen2.5-3b-GGUF/resolve/main/Dolphin3.0-Qwen2.5-3b-Q4_K_M.gguf",
                    1929906144L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Pilihan utama uncensored buat HP: basis Qwen2.5 3B, Indonesia enak, "
                            + "menjawab lebih bebas. Chipset kelas menengah ke atas disarankan.",
                    null, false),
            new CatalogModel("muse-glimmer-30b", "Eksperimental",
                    "Muse-Glimmer-30B Heretic TQ2_0", "Eksperimental · Uncensored",
                    "Muse-Glimmer-30B-Heretic-TQ2_0.gguf",
                    "https://huggingface.co/0bserverx/Muse-Glimmer-30B-Heretic-Uncensored-GGUF/resolve/main/Muse-Glimmer-30B-Heretic-TQ2_0.gguf",
                    8365904480L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Model 30B (teks saja, tanpa vision). Butuh RAM bebas ~10 GB+; "
                            + "di HP RAM 8 GB hampir pasti gagal, RAM 12–16 GB pun lambat & panas. "
                            + "Chipset flagship wajib; tutup app lain saat jalan.",
                    "867ff7fa393c6f88e92bbc7f13fcb76e9742dd19cba0faf368f3c2a33fc8f4a7", true),
            // Tambahan v1.9.0: 5 model Chat baru, HEAD terverifikasi 2026-12-16.
            new CatalogModel("smollm2-360m", "Ringan",
                    "SmolLM2 360M Instruct Q4_K_M", "Ringan · paling mungil",
                    "SmolLM2-360M-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/SmolLM2-360M-Instruct-GGUF/resolve/main/SmolLM2-360M-Instruct-Q4_K_M.gguf",
                    270590880L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Chat paling ringan di katalog, buat HP kentang. Inggris terutama; Indonesia terbatas.",
                    null, false),
            new CatalogModel("llama32-1b", "Ringan",
                    "Llama 3.2 1B Instruct Q4_K_M", "Ringan",
                    "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                    807694464L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Llama mungil 1B, cepat di HP. Kuat di Inggris, Indonesia seadanya.",
                    null, false),
            new CatalogModel("qwen3-1.7b", "Seimbang",
                    "Qwen3 1.7B Q4_K_M", "Seimbang · hybrid thinking",
                    "Qwen_Qwen3-1.7B-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Qwen_Qwen3-1.7B-GGUF/resolve/main/Qwen_Qwen3-1.7B-Q4_K_M.gguf",
                    1282439584L, 4, "RAM min 4 GB, nyaman 6-8 GB",
                    "Qwen3 kecil hybrid thinking, Indonesia bagus untuk ukurannya. Mode mikir bisa lambat.",
                    null, false),
            new CatalogModel("deepseek-r1-distill-qwen7b", "Berat",
                    "DeepSeek-R1 Distill Qwen 7B Q4_K_M", "Berat · reasoning",
                    "DeepSeek-R1-Distill-Qwen-7B-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-7B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-7B-Q4_K_M.gguf",
                    4683073504L, 8, "RAM min 8 GB (mepet), nyaman 12 GB",
                    "Model reasoning: mikir panjang dulu sebelum jawab, enak buat logika/matematika. Lambat & panas di HP.",
                    null, false),
            new CatalogModel("qwen25-3b-abliterated", "Uncensored",
                    "Qwen2.5 3B Abliterated Q4_K_M", "Uncensored",
                    "Qwen2.5-3B-Instruct-abliterated.Q4_K_M.gguf",
                    "https://huggingface.co/mradermacher/Qwen2.5-3B-Instruct-abliterated-GGUF/resolve/main/Qwen2.5-3B-Instruct-abliterated.Q4_K_M.gguf",
                    1929903520L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Versi uncensored (abliterated) Qwen2.5 3B: menjawab lebih bebas, Indonesia tetap enak.",
                    null, false),
    };


    // ---------- katalog kategori offline v1.8 ----------
    // Satu entri = SATU PAKET satu tombol Download: file utama +
    // pasangan wajibnya (config Piper, mmproj, voice+tokenizer Kokoro,
    // UMT5+VAE Wan) diunduh berurutan dengan progress gabungan; status
    // terdownload hanya bila SEMUA file paket lengkap. Tidak ada lagi
    // entri pasangan terpisah. SD 1.5/Turbo/Inpainting GGUF dan
    // Whisper GGML memang satu file utuh (tanpa pasangan).
    // URL + ukuran byte persis terverifikasi HEAD 2026-12-16 untuk
    // file lama; file pasangan Kokoro/Wan dari daftar file repo
    // Hugging Face (ukuran byte persis) 2026-12-16.
    // Mesin offline kategori/omni BELUM dibundel (engineReady=false):
    // modelnya tidak bisa dipilih aktif; jalur cloud/perangkat yang
    // sudah ada tetap yang berfungsi.
    private static final String ENGINE_KATALOG =
            "Belum bisa dipakai: mesin offline kategori ini belum dibundel di versi ini";
    public static final CatalogModel[] CATEGORY_CATALOG = {
            // ---- Text to Image (satu file GGUF utuh) ----
            new CatalogModel("sd15-q4_0", "Ringan",
                    "Stable Diffusion 1.5 — Gambar", "Offline · berat",
                    "stable-diffusion-v1-5-pruned-emaonly-Q4_0.gguf",
                    "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-pruned-emaonly-Q4_0.gguf",
                    1566768416L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Model gambar klasik paling ringan yang masuk akal (satu file "
                            + "GGUF utuh stable-diffusion.cpp, tanpa file pasangan). "
                            + "Di CPU HP generate satu gambar bisa menit-menitan dan "
                            + "HP panas. Belum bisa dipakai: mesin gambar offline "
                            + "belum dibundel. Generate sekarang via provider cloud gambar "
                            + "dari kategori Text to Image di composer.",
                    null, false, CAT_T2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("sd-turbo-q8_0", "Seimbang",
                    "SD-Turbo — Gambar Cepat", "Terbaik buat HP · 1-4 langkah",
                    "sd_turbo-f16-q8_0.gguf",
                    "https://huggingface.co/Green-Sky/SD-Turbo-GGUF/resolve/main/sd_turbo-f16-q8_0.gguf",
                    2023745376L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Varian Turbo satu file GGUF utuh: langkah sampling jauh lebih "
                            + "sedikit dari SD1.5 biasa, tapi file lebih besar dan "
                            + "tetap berat/panas di CPU HP. Belum bisa dipakai: mesin "
                            + "gambar offline belum dibundel. Generate sekarang via "
                            + "provider cloud dari kategori Text to Image di composer.",
                    null, false, CAT_T2I,
                    "Stability AI Community License", ENGINE_KATALOG),
            // ---- Image to Image (satu file GGUF utuh) ----
            new CatalogModel("sd15-inpainting-q4_0", "Ringan",
                    "Stable Diffusion 1.5 — Edit Gambar", "Offline · berat",
                    "stable-diffusion-v1-5-inpainting-Q4_0.gguf",
                    "https://huggingface.co/gpustack/stable-diffusion-v1-5-inpainting-GGUF/resolve/main/stable-diffusion-v1-5-inpainting-Q4_0.gguf",
                    1747219584L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Khusus edit/inpainting gambar yang sudah ada (satu file GGUF "
                            + "utuh, tanpa pasangan). Berat dan panas di CPU HP. "
                            + "Belum bisa dipakai: mesin gambar offline belum "
                            + "dibundel. Edit sekarang via provider cloud dari "
                            + "kategori Image to Image di composer.",
                    null, false, CAT_I2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            // ---- Text to Video (paket: diffusion + UMT5 + VAE) ----
            new CatalogModel("wan21-t2v-1.3b-q4_k_s", "Ringan",
                    "Wan2.1 — Video dari Teks", "Eksperimental · sangat berat",
                    "Wan2.1-T2V-1.3B-Q4_K_S.gguf",
                    "https://huggingface.co/samuelchristlie/Wan2.1-T2V-1.3B-GGUF/resolve/main/Wan2.1-T2V-1.3B-Q4_K_S.gguf",
                    892565728L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Satu paket 3 file: model video + text encoder UMT5-XXL + VAE "
                            + "(total sekitar 4,8 GB), diunduh sekali jalan. Ini model "
                            + "video terkecil yang realistis, tapi generate video "
                            + "offline di HP saat ini belum realistis (RAM, waktu "
                            + "berjam-jam, panas) dan mesinnya belum dibundel. "
                            + "Download hanya untuk persiapan/eksperimen; generate "
                            + "video sekarang via provider cloud dari kategori Text to Video "
                            + "di composer.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(
                            pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf",
                                    3655145312L),
                            pf("wan_2.1_vae.safetensors",
                                    "https://huggingface.co/off-grid-ai/Video-Companions-GGUF/resolve/main/wan_2.1_vae.safetensors",
                                    253815318L)),
            // ---- Image to Text (paket: model + mmproj) ----
            new CatalogModel("qwen25-vl-3b-q4_k_m", "Berat",
                    "Qwen2.5-VL 3B — Lihat Gambar", "Offline · vision",
                    "Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/Qwen2.5-VL-3B-Instruct-Q4_K_M.gguf",
                    1929901056L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Model vision ringan terbaik saat ini. Satu paket 2 file: model "
                            + "+ projector mmproj pasangannya, diunduh sekali jalan. "
                            + "Belum bisa dipakai: mesin multimodal (mtmd) belum "
                            + "dibundel, llama.cpp di aplikasi masih teks saja. Lihat "
                            + "gambar sekarang via vision cloud/LAN (lampiran foto).",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-Qwen2.5-VL-3B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen2.5-VL-3B-Instruct-GGUF/resolve/main/mmproj-Qwen2.5-VL-3B-Instruct-Q8_0.gguf",
                            844757728L)),
            // ---- Text to Speech (paket: suara + konfigurasi/voice) ----
            new CatalogModel("supertonic-id-f1", "Seimbang",
                    "Bahasa Indonesia — Cewek (Supertonic)", "Rekomendasi · Terbaik buat HP",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Indonesia kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(0)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-id-m1", "Seimbang",
                    "Bahasa Indonesia — Cowok (Supertonic)", "Rekomendasi · Terbaik buat HP",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Indonesia kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(5)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-ja-f1", "Seimbang",
                    "Bahasa Jepang — Cewek (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Jepang kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(0)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-ja-m1", "Seimbang",
                    "Bahasa Jepang — Cowok (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Jepang kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(5)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-en-f1", "Seimbang",
                    "English US — Cewek (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara English US kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(0)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-en-m1", "Seimbang",
                    "English US — Cowok (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara English US kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(5)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-ar-f1", "Seimbang",
                    "Bahasa Arab — Cewek (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Arab kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(0)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("supertonic-ar-m1", "Seimbang",
                    "Bahasa Arab — Cowok (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara Bahasa Arab kualitas terbaik offline "
                            + "(Supertonic 3, 31 bahasa termasuk Indonesia, "
                            + "10 suara). Satu paket 7 file total sekitar "
                            + "145 MB; paket yang sama untuk semua suara "
                            + "Supertonic, download sekali saja. Mesin "
                            + "sherpa-onnx sudah dibundel: Pakai/Play aktif, "
                            + "hasil jadi file audio WAV.",
                    null, false, CAT_TTS,
                    "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(5)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx",
                                    36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx",
                                    78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx",
                                    25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                                    8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                                    262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                                    517168L)),
            new CatalogModel("piper-zh-xiaoya", "Seimbang",
                    "Bahasa Mandarin — Cewek (Piper)", "Offline · Piper Mandarin",
                    "zh_CN-xiao_ya-medium.onnx",
                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/zh_CN-xiao_ya-medium.onnx",
                    63222141L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Suara Mandarin offline (Piper). Satu paket 6 file: "
                            + "suara + tokens + lexicon + FST angka/tanggal. "
                            + "Mesin sherpa-onnx sudah dibundel: Pakai/Play "
                            + "aktif, hasil jadi file audio WAV. Tulis teks "
                            + "Mandarin (hanzi) agar terbaca benar.",
                    null, false, CAT_TTS,
                    "Lihat lisensi dataset suara Piper zh_CN",
                    "Jalan offline di HP (sherpa-onnx)")
                    .withFiles(pf("zh_CN-xiao_ya-medium.tokens.txt",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/tokens.txt",
                                    485L),
                            pf("zh_CN-xiao_ya-medium.lexicon.txt",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/lexicon.txt",
                                    2064505L),
                            pf("zh_CN-xiao_ya-medium.date.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/date.fst",
                                    59154L),
                            pf("zh_CN-xiao_ya-medium.number.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/number.fst",
                                    64482L),
                            pf("zh_CN-xiao_ya-medium.phone.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-xiao_ya-medium/resolve/main/phone.fst",
                                    88630L)),
            new CatalogModel("piper-zh-chaowen", "Seimbang",
                    "Bahasa Mandarin — Cowok (Piper)", "Offline · Piper Mandarin",
                    "zh_CN-chaowen-medium.onnx",
                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/zh_CN-chaowen-medium.onnx",
                    63222141L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Suara Mandarin offline (Piper). Satu paket 6 file: "
                            + "suara + tokens + lexicon + FST angka/tanggal. "
                            + "Mesin sherpa-onnx sudah dibundel: Pakai/Play "
                            + "aktif, hasil jadi file audio WAV. Tulis teks "
                            + "Mandarin (hanzi) agar terbaca benar.",
                    null, false, CAT_TTS,
                    "Lihat lisensi dataset suara Piper zh_CN",
                    "Jalan offline di HP (sherpa-onnx)")
                    .withFiles(pf("zh_CN-chaowen-medium.tokens.txt",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/tokens.txt",
                                    485L),
                            pf("zh_CN-chaowen-medium.lexicon.txt",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/lexicon.txt",
                                    2064505L),
                            pf("zh_CN-chaowen-medium.date.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/date.fst",
                                    59154L),
                            pf("zh_CN-chaowen-medium.number.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/number.fst",
                                    64482L),
                            pf("zh_CN-chaowen-medium.phone.fst",
                                    "https://huggingface.co/csukuangfj2/vits-piper-zh_CN-chaowen-medium/resolve/main/phone.fst",
                                    88630L)),
            new CatalogModel("whisper-tiny-q5_1", "Ringan",
                    "Whisper Tiny — Transkrip Audio", "Offline · paling ringan",
                    "ggml-tiny-q5_1.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q5_1.bin",
                    32152673L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Transkripsi audio video paling ringan (satu file whisper.cpp "
                            + "GGML utuh, multibahasa termasuk Indonesia, akurasi "
                            + "terbatas). Belum bisa dipakai: mesin whisper.cpp belum "
                            + "dibundel, audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang: frame video dijelaskan vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-base-q5_1", "Seimbang",
                    "Whisper Base — Transkrip Audio", "Offline · rekomendasi",
                    "ggml-base-q5_1.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q5_1.bin",
                    59707625L, 3, "RAM min 3 GB, nyaman 6 GB",
                    "Transkripsi audio lebih akurat dari Tiny, tetap ringan buat HP "
                            + "(satu file whisper.cpp GGML utuh, multibahasa). Belum "
                            + "bisa dipakai: mesin whisper.cpp belum dibundel. Jalur "
                            + "yang jalan sekarang frame vision cloud/LAN, audio belum "
                            + "ditranskripsi.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-tiny-q8_0", "Ringan",
                    "Whisper Tiny Q8 — Transkrip Audio", "Offline · transkrip",
                    "ggml-tiny-q8_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-tiny-q8_0.bin",
                    43537433L, 2, "RAM min 2 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-base-q8_0", "Seimbang",
                    "Whisper Base Q8 — Transkrip Audio", "Offline · transkrip",
                    "ggml-base-q8_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-base-q8_0.bin",
                    81768585L, 3, "RAM min 3 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-small-q5_1", "Seimbang",
                    "Whisper Small — Transkrip Audio", "Offline · transkrip",
                    "ggml-small-q5_1.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small-q5_1.bin",
                    190085487L, 4, "RAM min 4 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-medium-q5_0", "Berat",
                    "Whisper Medium — Transkrip Audio", "Offline · transkrip",
                    "ggml-medium-q5_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-medium-q5_0.bin",
                    539212467L, 6, "RAM min 6 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-large-v3-turbo-q5_0", "Berat",
                    "Whisper Large Turbo — Transkrip Audio", "Offline · transkrip",
                    "ggml-large-v3-turbo-q5_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q5_0.bin",
                    574041195L, 6, "RAM min 6 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-large-v3-turbo-q8_0", "Berat",
                    "Whisper Large Turbo Q8 — Transkrip Audio", "Offline · transkrip",
                    "ggml-large-v3-turbo-q8_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-turbo-q8_0.bin",
                    874188075L, 8, "RAM min 8 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-large-v3-q5_0", "Eksperimental",
                    "Whisper Large v3 — Transkrip Audio", "Offline · transkrip",
                    "ggml-large-v3-q5_0.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3-q5_0.bin",
                    1081140203L, 8, "RAM min 8 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("whisper-large-v3-f16", "Eksperimental",
                    "Whisper Large v3 F16 — Transkrip Audio", "Offline · transkrip",
                    "ggml-large-v3.bin",
                    "https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-large-v3.bin",
                    3095033483L, 12, "RAM min 12 GB",
                    "Transkripsi audio video satu file whisper.cpp GGML utuh "
                            + "(multibahasa termasuk Indonesia). Belum bisa "
                            + "dipakai: mesin whisper.cpp belum dibundel, "
                            + "audio belum ditranskripsi offline. Jalur yang "
                            + "jalan sekarang frame video ke vision cloud/LAN.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG),
            new CatalogModel("smolvlm-256m-q8_0", "Ringan",
                    "SmolVLM 256M — Lihat Gambar", "Offline · paling ringan",
                    "SmolVLM-256M-Instruct-Q8_0.gguf",
                    "https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/SmolVLM-256M-Instruct-Q8_0.gguf",
                    175054528L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Vision paling ringan. Satu paket 2 file: model + mmproj "
                            + "pasangannya, satu tombol Download. Belum bisa "
                            + "dipakai: mesin multimodal belum dibundel. Lihat "
                            + "gambar sekarang via vision cloud/LAN.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-SmolVLM-256M-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/SmolVLM-256M-Instruct-GGUF/resolve/main/mmproj-SmolVLM-256M-Instruct-Q8_0.gguf",
                            103769856L)),
            new CatalogModel("moondream2-q4_k_m", "Seimbang",
                    "Moondream2 — Lihat Gambar", "Offline · vision",
                    "moondream2-text-q4_k_m.gguf",
                    "https://huggingface.co/Mati2451/zjedznaczas-moondream2-q4-k-m/resolve/main/moondream2-text-q4_k_m.gguf",
                    919494144L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Vision kecil Moondream2. Satu paket 2 file: model teks "
                            + "Q4_K_M + projector mmproj F16 pasangannya, satu "
                            + "tombol Download. Belum bisa dipakai: mesin "
                            + "multimodal belum dibundel. Lihat gambar sekarang "
                            + "via vision cloud/LAN.",
                    "6b04b0516b8e2687f1b17e7c26a07c4a7ff2a9707b5dd6b43c7c7bb2c9e0aa9d",
                    false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("moondream2-mmproj-f16-20250414.gguf",
                            "https://huggingface.co/ggml-org/moondream2-20250414-GGUF/resolve/main/moondream2-mmproj-f16-20250414.gguf",
                            909777984L,
                            "4cc1cb3660d87ff56432ebeb7884ad35d67c48c7b9f6b2856f305e39c38eed8f")),
            new CatalogModel("flux1-schnell-q4_k_s", "Eksperimental",
                    "FLUX.1 Schnell — Gambar", "Eksperimental · sangat berat",
                    "flux1-schnell-Q4_K_S.gguf",
                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/flux1-schnell-Q4_K_S.gguf",
                    6783943712L, 16, "RAM min 16 GB+",
                    "Satu paket 4 file: diffusion + T5-XXL FP8 + CLIP-L + VAE "
                            + "(total sekitar 12,3 GB), satu tombol Download. "
                            + "Sangat berat untuk HP dan mesin gambar offline "
                            + "belum dibundel. Generate sekarang via provider "
                            + "cloud gambar dari kategori Text to Image.",
                    "4fd16477b3a5296d0cf722c4b92a9fd7f30d09ac7495826e4465d8de9c9fd973",
                    true, CAT_T2I, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(
                            pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors",
                                    4893934904L,
                                    "7d330da4816157540d6bb7838bf63a0f02f573fc48ca4d8de34bb0cbfd514f09"),
                            pf("clip_l.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/clip_l.safetensors",
                                    246144152L,
                                    "660c6f5b1abae9dc498ac2d21e1347d2abdb0cf6c0c0c8576cd796491d9a6cdd"),
                            pf("ae.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/ae.safetensors",
                                    335304388L,
                                    "afc8e28272cd15db3919bacdb6918ce9c1ed22e96cb12c4d5ed0fba823529e38")),
            new CatalogModel("wan22-ti2v-5b-q4_k_m", "Eksperimental",
                    "Wan2.2 5B — Video dari Teks", "Eksperimental · sangat berat",
                    "Wan2.2-TI2V-5B-Q4_K_M.gguf",
                    "https://huggingface.co/QuantStack/Wan2.2-TI2V-5B-GGUF/resolve/main/Wan2.2-TI2V-5B-Q4_K_M.gguf",
                    3433116000L, 16, "RAM min 16 GB+",
                    "Satu paket 3 file: model video + text encoder UMT5-XXL + "
                            + "VAE Wan2.2 (total sekitar 8,5 GB), satu tombol "
                            + "Download. Generate video offline di HP belum "
                            + "realistis dan mesinnya belum dibundel. Generate "
                            + "sekarang via provider cloud Text to Video.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(
                            pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf",
                                    3655145312L),
                            pf("wan2.2_vae.safetensors",
                                    "https://huggingface.co/DanielMarius/wan2.2_vae.safetensors/resolve/main/wan2.2_vae.safetensors",
                                    1409400960L,
                                    "e40321bd36b9709991dae2530eb4ac303dd168276980d3e9bc4b6e2b75fed156")),
            // ---- tambahan v1.8.5: URL+ukuran HEAD terverifikasi
            // 2026-12-16 (200 + accept-ranges: bytes, Content-Length
            // persis). Tier relatif di dalam kategorinya. ----
            new CatalogModel("sd15-q8_0", "Ringan",
                    "Stable Diffusion 1.5 Q8 — Gambar", "Offline · kualitas lebih",
                    "stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                    "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                    1763578176L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "SD 1.5 kuantisasi Q8 satu file GGUF utuh: sedikit lebih "
                            + "setia dari Q4, tetap berat/panas di CPU HP. Belum "
                            + "bisa dipakai: mesin gambar offline belum dibundel. "
                            + "Generate sekarang via provider cloud Text to Image.",
                    null, false, CAT_T2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("lcm-dreamshaper-v7", "Seimbang",
                    "LCM DreamShaper — Gambar Cepat", "Offline · langkah sedikit",
                    "LCM_Dreamshaper_v7-f16.gguf",
                    "https://huggingface.co/Steward/lcm-dreamshaper-v7-gguf/resolve/main/LCM_Dreamshaper_v7-f16.gguf",
                    2134675232L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "DreamShaper + LCM satu file GGUF: dirancang untuk langkah "
                            + "sampling sedikit, gaya ilustrasi/fantasi. Tetap "
                            + "berat di CPU HP. Belum bisa dipakai: mesin gambar "
                            + "offline belum dibundel; pakai provider cloud.",
                    null, false, CAT_T2I,
                    "Lihat lisensi LCM-LoRA/DreamShaper aslinya", ENGINE_KATALOG),
            new CatalogModel("sdxl-turbo-q8_0", "Berat",
                    "SDXL Turbo — Gambar", "Offline · sangat berat",
                    "sd_xl_turbo_1.0.q8_0.gguf",
                    "https://huggingface.co/OlegSkutte/sdxl-turbo-GGUF/resolve/main/sd_xl_turbo_1.0.q8_0.gguf",
                    4098988672L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "SDXL Turbo Q8 satu file GGUF: kualitas di atas SD 1.5 tapi "
                            + "jauh lebih berat dan panas di HP. Belum bisa "
                            + "dipakai: mesin gambar offline belum dibundel; "
                            + "generate sekarang via provider cloud.",
                    null, true, CAT_T2I,
                    "Lihat lisensi SDXL Turbo (Stability AI)", ENGINE_KATALOG),
            new CatalogModel("sd15-inpainting-q8_0", "Seimbang",
                    "Stable Diffusion 1.5 Q8 — Edit Gambar", "Offline · edit",
                    "stable-diffusion-v1-5-inpainting-Q8_0.gguf",
                    "https://huggingface.co/gpustack/stable-diffusion-v1-5-inpainting-GGUF/resolve/main/stable-diffusion-v1-5-inpainting-Q8_0.gguf",
                    1881270304L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Inpainting/edit gambar Q8 satu file GGUF utuh. Berat dan "
                            + "panas di CPU HP. Belum bisa dipakai: mesin gambar "
                            + "offline belum dibundel; edit via provider cloud.",
                    null, false, CAT_I2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("sd15-inpainting-fp16", "Berat",
                    "Stable Diffusion 1.5 FP16 — Edit Gambar", "Offline · edit",
                    "stable-diffusion-v1-5-inpainting-FP16.gguf",
                    "https://huggingface.co/gpustack/stable-diffusion-v1-5-inpainting-GGUF/resolve/main/stable-diffusion-v1-5-inpainting-FP16.gguf",
                    2132613664L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Inpainting/edit gambar FP16 tanpa kuantisasi, satu file "
                            + "GGUF utuh. Paling setia di keluarga SD 1.5 ini, "
                            + "tetap berat/panas. Belum bisa dipakai: mesin "
                            + "gambar offline belum dibundel.",
                    null, false, CAT_I2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("flux1-kontext-q2_k", "Eksperimental",
                    "FLUX.1 Kontext — Edit Gambar", "Eksperimental · sangat berat",
                    "flux1-kontext-dev-Q2_K.gguf",
                    "https://huggingface.co/QuantStack/FLUX.1-Kontext-dev-GGUF/resolve/main/flux1-kontext-dev-Q2_K.gguf",
                    4023690528L, 16, "RAM min 16 GB+",
                    "Edit gambar mengikuti instruksi teks. Satu paket 4 file: "
                            + "diffusion Q2_K + T5-XXL FP8 + CLIP-L + VAE (total "
                            + "sekitar 9,5 GB; file pendamping sama dengan paket "
                            + "FLUX Schnell). Sangat berat untuk HP, mesin belum "
                            + "dibundel; edit sekarang via provider cloud.",
                    null, true, CAT_I2I,
                    "Lihat lisensi FLUX.1 Kontext dev", ENGINE_KATALOG)
                    .withFiles(
                            pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors",
                                    4893934904L),
                            pf("clip_l.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/clip_l.safetensors",
                                    246144152L),
                            pf("ae.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/ae.safetensors",
                                    335304388L)),
            new CatalogModel("wan21-t2v-1.3b-q8_0", "Seimbang",
                    "Wan2.1 Q8 — Video dari Teks", "Eksperimental · sangat berat",
                    "Wan2.1-T2V-1.3B-Q8_0.gguf",
                    "https://huggingface.co/samuelchristlie/Wan2.1-T2V-1.3B-GGUF/resolve/main/Wan2.1-T2V-1.3B-Q8_0.gguf",
                    1535768800L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Wan2.1 1.3B Q8 satu paket 3 file (model + UMT5-XXL + VAE, "
                            + "total sekitar 5,4 GB). Video offline di HP belum "
                            + "realistis dan mesin belum dibundel; generate via "
                            + "provider cloud Text to Video.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(
                            pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf",
                                    3655145312L),
                            pf("wan_2.1_vae.safetensors",
                                    "https://huggingface.co/off-grid-ai/Video-Companions-GGUF/resolve/main/wan_2.1_vae.safetensors",
                                    253815318L)),
            new CatalogModel("ltx-video-2b-q4_k_s", "Berat",
                    "LTX-Video 2B — Video dari Teks", "Eksperimental · sangat berat",
                    "ltx-video-2b-v0.9-Q4_K_S.gguf",
                    "https://huggingface.co/city96/LTX-Video-gguf/resolve/main/ltx-video-2b-v0.9-Q4_K_S.gguf",
                    1295184384L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "LTX-Video 2B satu paket 3 file (model + T5-XXL FP8 + VAE "
                            + "LTX, total sekitar 7,0 GB). Video offline di HP "
                            + "belum realistis dan mesin belum dibundel; "
                            + "generate via provider cloud Text to Video.",
                    null, true, CAT_T2V, "Lihat lisensi LTX-Video",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(
                            pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors",
                                    4893934904L),
                            pf("ltx-video-vae-bf16.safetensors",
                                    "https://huggingface.co/city96/LTX-Video-gguf/resolve/main/LTX-Video-VAE-BF16.safetensors",
                                    838411946L)),
            new CatalogModel("smolvlm-500m-q8_0", "Ringan",
                    "SmolVLM 500M — Lihat Gambar", "Offline · ringan",
                    "SmolVLM-500M-Instruct-Q8_0.gguf",
                    "https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/main/SmolVLM-500M-Instruct-Q8_0.gguf",
                    436806912L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Vision mungil satu paket 2 file (model + mmproj). Belum "
                            + "bisa dipakai: mesin multimodal belum dibundel; "
                            + "lihat gambar via vision cloud/LAN.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-SmolVLM-500M-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/SmolVLM-500M-Instruct-GGUF/resolve/main/mmproj-SmolVLM-500M-Instruct-Q8_0.gguf",
                            108783360L)),
            new CatalogModel("internvl25-1b-q8_0", "Seimbang",
                    "InternVL2.5 1B — Lihat Gambar", "Offline · vision",
                    "InternVL2_5-1B-Q8_0.gguf",
                    "https://huggingface.co/ggml-org/InternVL2_5-1B-GGUF/resolve/main/InternVL2_5-1B-Q8_0.gguf",
                    675206720L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Vision 1B satu paket 2 file (model + mmproj), kuat untuk "
                            + "ukurannya. Belum bisa dipakai: mesin multimodal "
                            + "belum dibundel; lihat gambar via vision cloud/LAN.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-InternVL2_5-1B-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/InternVL2_5-1B-GGUF/resolve/main/mmproj-InternVL2_5-1B-Q8_0.gguf",
                            332568160L)),
            new CatalogModel("smolvlm2-500m-video-q8_0", "Seimbang",
                    "SmolVLM2 500M — Lihat Gambar & Video", "Offline · vision",
                    "SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                    "https://huggingface.co/ggml-org/SmolVLM2-500M-Video-Instruct-GGUF/resolve/main/SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                    436808704L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Vision mungil yang juga dilatih untuk video, satu paket 2 "
                            + "file (model + mmproj). Belum bisa dipakai: mesin "
                            + "multimodal belum dibundel; pakai vision cloud/LAN.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/SmolVLM2-500M-Video-Instruct-GGUF/resolve/main/mmproj-SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                            108785184L)),
            new CatalogModel("qwen2-vl-2b-q4_k_m", "Berat",
                    "Qwen2-VL 2B — Lihat Gambar", "Offline · vision",
                    "Qwen2-VL-2B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Qwen2-VL-2B-Instruct-GGUF/resolve/main/Qwen2-VL-2B-Instruct-Q4_K_M.gguf",
                    986047232L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Vision Qwen generasi sebelumnya, satu paket 2 file (model "
                            + "+ mmproj F16). Belum bisa dipakai: mesin "
                            + "multimodal belum dibundel; pakai vision cloud/LAN.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-Qwen2-VL-2B-Instruct-f16.gguf",
                            "https://huggingface.co/bartowski/Qwen2-VL-2B-Instruct-GGUF/resolve/main/mmproj-Qwen2-VL-2B-Instruct-f16.gguf",
                            1331656192L)),
            new CatalogModel("llava15-7b-q4_k_m", "Berat",
                    "LLaVA 1.5 7B — Lihat Gambar", "Offline · vision klasik",
                    "llava-v1.5-7b-Q4_K_M.gguf",
                    "https://huggingface.co/second-state/Llava-v1.5-7B-GGUF/resolve/main/llava-v1.5-7b-Q4_K_M.gguf",
                    4081004320L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Vision klasik 7B satu paket 2 file (model + mmproj). "
                            + "Berat dan lambat di HP. Belum bisa dipakai: mesin "
                            + "multimodal belum dibundel; pakai vision cloud/LAN.",
                    null, false, CAT_I2T, "Llama 2 Community License",
                    ENGINE_KATALOG)
                    .withFiles(pf("llava-v1.5-7b-mmproj-model-f16.gguf",
                            "https://huggingface.co/second-state/Llava-v1.5-7B-GGUF/resolve/main/llava-v1.5-7b-mmproj-model-f16.gguf",
                            624434368L)),
            new CatalogModel("minicpm-v-26-q4_k_m", "Eksperimental",
                    "MiniCPM-V 2.6 — Lihat Gambar", "Offline · vision",
                    "MiniCPM-V-2_6-Q4_K_M.gguf",
                    "https://huggingface.co/openbmb/MiniCPM-V-2_6-gguf/resolve/main/ggml-model-Q4_K_M.gguf",
                    4681089344L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Vision 8B satu paket 2 file (model + mmproj), total "
                            + "sekitar 5,7 GB. Sangat berat di HP. Belum bisa "
                            + "dipakai: mesin multimodal belum dibundel; pakai "
                            + "vision cloud/LAN.",
                    null, true, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("MiniCPM-V-2_6-mmproj-f16.gguf",
                            "https://huggingface.co/openbmb/MiniCPM-V-2_6-gguf/resolve/main/mmproj-model-f16.gguf",
                            1044425152L)),
            new CatalogModel("qwen25-vl-7b-q4_k_m", "Eksperimental",
                    "Qwen2.5-VL 7B — Lihat Gambar", "Offline · vision",
                    "Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/Qwen2.5-VL-7B-Instruct-Q4_K_M.gguf",
                    4683072032L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Vision 7B satu paket 2 file (model + mmproj), total "
                            + "sekitar 5,5 GB. Sangat berat dan panas di HP. "
                            + "Belum bisa dipakai: mesin multimodal belum "
                            + "dibundel; pakai vision cloud/LAN.",
                    null, true, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen2.5-VL-7B-Instruct-GGUF/resolve/main/mmproj-Qwen2.5-VL-7B-Instruct-Q8_0.gguf",
                            853119712L)),
            // Tambahan v1.9.0 (HEAD terverifikasi 2026-12-16): +5 per kategori.
            // TTS: inti 5 bahasa sepasang cewek+cowok tetap; ini suara tambahan.
            new CatalogModel("supertonic-id-f2", "Seimbang",
                    "Bahasa Indonesia — Cewek 2 (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara cewek kedua Bahasa Indonesia (Supertonic 3). Paket 7 file yang sama dengan suara Supertonic lain, download sekali saja. Mesin sherpa-onnx sudah dibundel.",
                    null, false, CAT_TTS, "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(1)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx", 36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx", 78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx", 25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json", 8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin", 262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin", 517168L)),
            new CatalogModel("supertonic-id-m2", "Seimbang",
                    "Bahasa Indonesia — Cowok 2 (Supertonic)", "Offline · Supertonic",
                    "duration_predictor.int8.onnx",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/duration_predictor.int8.onnx",
                    3700147L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Suara cowok kedua Bahasa Indonesia (Supertonic 3). Paket 7 file yang sama dengan suara Supertonic lain, download sekali saja. Mesin sherpa-onnx sudah dibundel.",
                    null, false, CAT_TTS, "Lihat lisensi Supertonic 3 (Supertone)",
                    "Jalan offline di HP (sherpa-onnx)")
                    .speaker(6)
                    .withFiles(pf("text_encoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/text_encoder.int8.onnx", 36416150L),
                            pf("vector_estimator.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vector_estimator.int8.onnx", 78400833L),
                            pf("vocoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/vocoder.int8.onnx", 25991073L),
                            pf("tts.json",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json", 8253L),
                            pf("unicode_indexer.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin", 262144L),
                            pf("voice.bin",
                                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin", 517168L)),
            new CatalogModel("piper-en-amy-low", "Ringan",
                    "English US — Cewek Amy (Piper)", "Offline · Piper ringan",
                    "en_US-amy-low.onnx",
                    "https://huggingface.co/csukuangfj/vits-piper-en_US-amy-low/resolve/main/en_US-amy-low.onnx",
                    63104657L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Suara cewek English US ringan (Piper). Satu paket 2 file: suara + tokens. Mesin sherpa-onnx sudah dibundel; tulis teks Inggris.",
                    null, false, CAT_TTS, "Lihat lisensi dataset suara Piper en_US",
                    "Jalan offline di HP (sherpa-onnx)")
                    .withFiles(pf("en_US-amy-low.tokens.txt",
                            "https://huggingface.co/csukuangfj/vits-piper-en_US-amy-low/resolve/main/tokens.txt", 763L)),
            new CatalogModel("piper-en-ryan-medium", "Seimbang",
                    "English US — Cowok Ryan (Piper)", "Offline · Piper",
                    "en_US-ryan-medium.onnx",
                    "https://huggingface.co/csukuangfj/vits-piper-en_US-ryan-medium/resolve/main/en_US-ryan-medium.onnx",
                    63201425L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Suara cowok English US (Piper). Satu paket 2 file: suara + tokens. Mesin sherpa-onnx sudah dibundel; tulis teks Inggris.",
                    null, false, CAT_TTS, "Lihat lisensi dataset suara Piper en_US",
                    "Jalan offline di HP (sherpa-onnx)")
                    .withFiles(pf("en_US-ryan-medium.tokens.txt",
                            "https://huggingface.co/csukuangfj/vits-piper-en_US-ryan-medium/resolve/main/tokens.txt", 921L)),
            new CatalogModel("piper-en-gb-alan-medium", "Seimbang",
                    "English UK — Cowok Alan (Piper)", "Offline · Piper British",
                    "en_GB-alan-medium.onnx",
                    "https://huggingface.co/csukuangfj/vits-piper-en_GB-alan-medium/resolve/main/en_GB-alan-medium.onnx",
                    63201430L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Suara cowok English UK/British (Piper). Satu paket 2 file: suara + tokens. Mesin sherpa-onnx sudah dibundel; tulis teks Inggris.",
                    null, false, CAT_TTS, "Lihat lisensi dataset suara Piper en_GB",
                    "Jalan offline di HP (sherpa-onnx)")
                    .withFiles(pf("en_GB-alan-medium.tokens.txt",
                            "https://huggingface.co/csukuangfj/vits-piper-en_GB-alan-medium/resolve/main/tokens.txt", 921L)),
            // Text to Video tambahan v1.9.0 (semua eksperimental, mesin belum dibundel).
            new CatalogModel("wan21-t2v-1.3b-q3_k_s", "Ringan",
                    "Wan2.1 Q3 — Video dari Teks", "Eksperimental · sangat berat",
                    "Wan2.1-T2V-1.3B-Q3_K_S.gguf",
                    "https://huggingface.co/samuelchristlie/Wan2.1-T2V-1.3B-GGUF/resolve/main/Wan2.1-T2V-1.3B-Q3_K_S.gguf",
                    654903520L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Wan2.1 1.3B kuantisasi terkecil, satu paket 3 file total sekitar 4,6 GB. Video offline di HP belum realistis dan mesin belum dibundel.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", 3655145312L),
                            pf("wan_2.1_vae.safetensors",
                                    "https://huggingface.co/off-grid-ai/Video-Companions-GGUF/resolve/main/wan_2.1_vae.safetensors", 253815318L)),
            new CatalogModel("wan22-ti2v-5b-q2_k", "Seimbang",
                    "Wan2.2 5B Q2 — Video dari Teks", "Eksperimental · sangat berat",
                    "Wan2.2-TI2V-5B-Q2_K.gguf",
                    "https://huggingface.co/QuantStack/Wan2.2-TI2V-5B-GGUF/resolve/main/Wan2.2-TI2V-5B-Q2_K.gguf",
                    1853862240L, 16, "RAM min 16 GB+",
                    "Wan2.2 5B kuantisasi terkecil, satu paket 3 file total sekitar 6,9 GB. Video offline di HP belum realistis dan mesin belum dibundel.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", 3655145312L),
                            pf("wan2.2_vae.safetensors",
                                    "https://huggingface.co/DanielMarius/wan2.2_vae.safetensors/resolve/main/wan2.2_vae.safetensors", 1409400960L)),
            new CatalogModel("ltx-video-2b-q8_0", "Berat",
                    "LTX-Video 2B Q8 — Video dari Teks", "Eksperimental · sangat berat",
                    "ltx-video-2b-v0.9-Q8_0.gguf",
                    "https://huggingface.co/city96/LTX-Video-gguf/resolve/main/ltx-video-2b-v0.9-Q8_0.gguf",
                    2173891072L, 16, "RAM min 16 GB+",
                    "LTX-Video 2B Q8 satu paket 3 file total sekitar 7,9 GB. Video offline di HP belum realistis dan mesin belum dibundel.",
                    null, true, CAT_T2V, "Lihat lisensi LTX-Video",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors", 4893934904L),
                            pf("ltx-video-vae-bf16.safetensors",
                                    "https://huggingface.co/city96/LTX-Video-gguf/resolve/main/LTX-Video-VAE-BF16.safetensors", 838411946L)),
            new CatalogModel("wan21-t2v-14b-q3_k_s", "Eksperimental",
                    "Wan2.1 14B — Video dari Teks", "Eksperimental · di luar HP umum",
                    "wan2.1-t2v-14b-Q3_K_S.gguf",
                    "https://huggingface.co/city96/Wan2.1-T2V-14B-gguf/resolve/main/wan2.1-t2v-14b-Q3_K_S.gguf",
                    6987864704L, 16, "RAM min 16 GB+",
                    "Wan2.1 14B satu paket 3 file total sekitar 10,9 GB. Katalog eksperimental saja, bukan buat HP biasa.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", 3655145312L),
                            pf("wan_2.1_vae.safetensors",
                                    "https://huggingface.co/off-grid-ai/Video-Companions-GGUF/resolve/main/wan_2.1_vae.safetensors", 253815318L)),
            new CatalogModel("wan22-t2v-a14b-q2_k", "Eksperimental",
                    "Wan2.2 A14B — Video dari Teks", "Eksperimental · di luar HP umum",
                    "Wan2.2-T2V-A14B-HighNoise-Q2_K.gguf",
                    "https://huggingface.co/QuantStack/Wan2.2-T2V-A14B-GGUF/resolve/main/HighNoise/Wan2.2-T2V-A14B-HighNoise-Q2_K.gguf",
                    5299319296L, 16, "RAM min 16 GB+",
                    "Wan2.2 A14B dua model (high-noise + low-noise) satu paket 4 file total sekitar 14,5 GB. Katalog eksperimental saja.",
                    null, true, CAT_T2V, "Apache-2.0",
                    "Belum bisa dipakai: belum realistis offline di HP; katalog eksperimental saja")
                    .withFiles(pf("Wan2.2-T2V-A14B-LowNoise-Q2_K.gguf",
                                    "https://huggingface.co/QuantStack/Wan2.2-T2V-A14B-GGUF/resolve/main/LowNoise/Wan2.2-T2V-A14B-LowNoise-Q2_K.gguf", 5299319296L),
                            pf("umt5-xxl-encoder-Q4_K_M.gguf",
                                    "https://huggingface.co/city96/umt5-xxl-encoder-gguf/resolve/main/umt5-xxl-encoder-Q4_K_M.gguf", 3655145312L),
                            pf("wan_2.1_vae.safetensors",
                                    "https://huggingface.co/QuantStack/Wan2.2-T2V-A14B-GGUF/resolve/main/VAE/Wan2.1_VAE.safetensors", 253815318L)),
            // Text to Image tambahan v1.9.0 (mesin gambar offline belum dibundel).
            new CatalogModel("dreamshaper7-lcm-q4_0", "Ringan",
                    "DreamShaper 7 LCM — Gambar Cepat", "Offline · langkah sedikit",
                    "dreamshaper-7-lcm-q4_0.gguf",
                    "https://huggingface.co/darkmaniac7/TokForge-DreamShaper-LCM-GGUF-q4/resolve/main/dreamshaper-7-lcm-q4_0.gguf",
                    1625041920L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "DreamShaper 7 + LCM satu file GGUF utuh, gaya realistis, langkah sampling sedikit (4-8). Belum bisa dipakai: mesin gambar offline belum dibundel.",
                    null, false, CAT_T2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("sd35-medium-q4_0", "Seimbang",
                    "Stable Diffusion 3.5 Medium — Gambar", "Offline · berat",
                    "sd3.5_medium-Q4_0.gguf",
                    "https://huggingface.co/second-state/stable-diffusion-3.5-medium-GGUF/resolve/main/sd3.5_medium-Q4_0.gguf",
                    2079836768L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "SD3.5 Medium satu paket 5 file (model + CLIP-G + CLIP-L + T5 + VAE, total sekitar 5,5 GB). "
                            + "VAE dari repo komunitas kecil, belum teruji pasangan persisnya. Mesin gambar offline belum dibundel.",
                    null, false, CAT_T2I, "Stability AI Community License", ENGINE_KATALOG)
                    .withFiles(pf("clip_g-Q4_0.gguf",
                                    "https://huggingface.co/second-state/stable-diffusion-3.5-medium-GGUF/resolve/main/clip_g-Q4_0.gguf", 391439360L),
                            pf("clip_l-Q4_0.gguf",
                                    "https://huggingface.co/second-state/stable-diffusion-3.5-medium-GGUF/resolve/main/clip_l-Q4_0.gguf", 69384832L),
                            pf("t5xxl-Q4_0.gguf",
                                    "https://huggingface.co/second-state/stable-diffusion-3.5-medium-GGUF/resolve/main/t5xxl-Q4_0.gguf", 2752841312L),
                            pf("sd3.5-vae.safetensors",
                                    "https://huggingface.co/Shio-Koube/SD-3.5-vae/resolve/main/diffusion_pytorch_model.safetensors", 167666902L)),
            new CatalogModel("sdxl-base-q4_0", "Berat",
                    "SDXL 1.0 — Gambar", "Offline · sangat berat",
                    "stable-diffusion-xl-base-1.0-Q4_0.gguf",
                    "https://huggingface.co/gpustack/stable-diffusion-xl-base-1.0-GGUF/resolve/main/stable-diffusion-xl-base-1.0-Q4_0.gguf",
                    3940010720L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "SDXL base satu file GGUF utuh. Jauh lebih berat dari SD 1.5 di CPU HP. Mesin gambar offline belum dibundel.",
                    null, false, CAT_T2I, "CreativeML OpenRAIL++-M", ENGINE_KATALOG),
            new CatalogModel("pony-v6-xl-q8_0", "Uncensored",
                    "Pony Diffusion V6 XL — Gambar Anime", "Uncensored · gaya anime",
                    "pony_diffusion_v6_xl_Q8_0.gguf",
                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_diffusion_v6_xl_Q8_0.gguf",
                    2736430048L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Model gambar gaya anime/pony dengan filter longgar, satu paket 4 file (model + CLIP-G + CLIP-L + VAE, total sekitar 4,7 GB). Mesin gambar offline belum dibundel.",
                    null, false, CAT_T2I, "Lihat lisensi Pony Diffusion V6 XL", ENGINE_KATALOG)
                    .withFiles(pf("pony_clip_g.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_clip_g.safetensors", 1389363370L),
                            pf("pony_clip_l.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_clip_l.safetensors", 246144378L),
                            pf("pony_VAE_SDXL.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_VAE_SDXL.safetensors", 334641162L)),
            new CatalogModel("flux1-dev-q2_k", "Eksperimental",
                    "FLUX.1 Dev — Gambar", "Eksperimental · sangat berat",
                    "flux1-dev-Q2_K.gguf",
                    "https://huggingface.co/city96/FLUX.1-dev-gguf/resolve/main/flux1-dev-Q2_K.gguf",
                    4032341280L, 16, "RAM min 16 GB+",
                    "FLUX.1 Dev satu paket 4 file (model + T5 + CLIP-L + VAE, total sekitar 9,5 GB; pendamping sama dengan paket FLUX Schnell). Lisensi non-komersial. Mesin belum dibundel.",
                    null, true, CAT_T2I, "FLUX.1 Dev Non-Commercial License", ENGINE_KATALOG)
                    .withFiles(pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors", 4893934904L),
                            pf("clip_l.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/clip_l.safetensors", 246144152L),
                            pf("ae.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/ae.safetensors", 335304388L)),
            // Image to Image tambahan v1.9.0 (mesin gambar offline belum dibundel).
            new CatalogModel("sd15-inpainting-q4_1", "Ringan",
                    "Stable Diffusion 1.5 Q4_1 — Edit Gambar", "Offline · edit",
                    "stable-diffusion-v1-5-inpainting-Q4_1.gguf",
                    "https://huggingface.co/gpustack/stable-diffusion-v1-5-inpainting-GGUF/resolve/main/stable-diffusion-v1-5-inpainting-Q4_1.gguf",
                    1763975392L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Inpainting/edit gambar satu file GGUF utuh. Berat dan panas di CPU HP. Mesin gambar offline belum dibundel.",
                    null, false, CAT_I2I, "CreativeML OpenRAIL-M", ENGINE_KATALOG),
            new CatalogModel("sdxl-inpainting-q4_0", "Seimbang",
                    "SDXL Inpainting — Edit Gambar", "Offline · edit",
                    "SDXL_Inpainting_q4_0.gguf",
                    "https://huggingface.co/Ahmed3310/SDXL_Inpainting_gguf/resolve/main/SDXL_Inpainting_q4_0.gguf",
                    2598068288L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Inpainting SDXL satu paket 4 file total sekitar 4,6 GB; clip/VAE SDXL standar dari repo Pony, "
                            + "pasangan persisnya belum teruji. Mesin gambar offline belum dibundel.",
                    null, false, CAT_I2I, "CreativeML OpenRAIL++-M", ENGINE_KATALOG)
                    .withFiles(pf("pony_clip_g.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_clip_g.safetensors", 1389363370L),
                            pf("pony_clip_l.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_clip_l.safetensors", 246144378L),
                            pf("pony_VAE_SDXL.safetensors",
                                    "https://huggingface.co/morikomorizz/Pony-Diffusion-V6-XL-GGUF/resolve/main/pony_VAE_SDXL.safetensors", 334641162L)),
            new CatalogModel("flux1-fill-q2_k", "Berat",
                    "FLUX.1 Fill — Edit Gambar", "Offline · inpainting",
                    "flux1-fill-dev-Q2_K.gguf",
                    "https://huggingface.co/second-state/FLUX.1-Fill-dev-GGUF/resolve/main/flux1-fill-dev-Q2_K.gguf",
                    4155810976L, 16, "RAM min 16 GB+",
                    "Inpainting/outpainting FLUX satu paket 4 file total sekitar 9,6 GB. Lisensi non-komersial. Mesin belum dibundel.",
                    null, true, CAT_I2I, "FLUX.1 Dev Non-Commercial License", ENGINE_KATALOG)
                    .withFiles(pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors", 4893934904L),
                            pf("clip_l.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/clip_l.safetensors", 246144152L),
                            pf("ae.safetensors",
                                    "https://huggingface.co/second-state/FLUX.1-Fill-dev-GGUF/resolve/main/ae.safetensors", 335304388L)),
            new CatalogModel("flux1-kontext-q4_k_s", "Eksperimental",
                    "FLUX.1 Kontext Q4 — Edit Gambar", "Eksperimental · sangat berat",
                    "flux1-kontext-dev-Q4_K_S.gguf",
                    "https://huggingface.co/QuantStack/FLUX.1-Kontext-dev-GGUF/resolve/main/flux1-kontext-dev-Q4_K_S.gguf",
                    6797337888L, 16, "RAM min 16 GB+",
                    "Edit gambar mengikuti instruksi teks, kualitas di atas Q2_K yang sudah ada. Satu paket 4 file total sekitar 12,3 GB. Mesin belum dibundel.",
                    null, true, CAT_I2I, "Lihat lisensi FLUX.1 Kontext dev", ENGINE_KATALOG)
                    .withFiles(pf("t5xxl_fp8_e4m3fn.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/t5xxl_fp8_e4m3fn.safetensors", 4893934904L),
                            pf("clip_l.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/clip_l.safetensors", 246144152L),
                            pf("ae.safetensors",
                                    "https://huggingface.co/MRA-Labs/neverending-flux-schnell/resolve/main/ae.safetensors", 335304388L)),
            new CatalogModel("qwen-image-edit-2509-q2_k", "Eksperimental",
                    "Qwen-Image-Edit 2509 — Edit Gambar", "Eksperimental · di luar HP umum",
                    "Qwen-Image-Edit-2509-Q2_K.gguf",
                    "https://huggingface.co/QuantStack/Qwen-Image-Edit-2509-GGUF/resolve/main/Qwen-Image-Edit-2509-Q2_K.gguf",
                    7147452960L, 24, "RAM min 24 GB — di luar HP umum",
                    "Edit gambar kelas atas satu paket 3 file (model + text encoder Qwen2.5-VL FP8 + VAE, total sekitar 16,8 GB). Katalog eksperimental saja.",
                    null, true, CAT_I2I, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("qwen_2.5_vl_7b_fp8_scaled.safetensors",
                                    "https://huggingface.co/Comfy-Org/Qwen-Image_ComfyUI/resolve/main/split_files/text_encoders/qwen_2.5_vl_7b_fp8_scaled.safetensors", 9384670680L),
                            pf("qwen_image_vae.safetensors",
                                    "https://huggingface.co/Comfy-Org/Qwen-Image_ComfyUI/resolve/main/split_files/vae/qwen_image_vae.safetensors", 253806246L)),
            // Image to Text tambahan v1.9.0 (mesin multimodal belum dibundel).
            new CatalogModel("internvl3-1b-q8_0", "Ringan",
                    "InternVL3 1B — Lihat Gambar", "Offline · vision",
                    "InternVL3-1B-Instruct-Q8_0.gguf",
                    "https://huggingface.co/ggml-org/InternVL3-1B-Instruct-GGUF/resolve/main/InternVL3-1B-Instruct-Q8_0.gguf",
                    675206560L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Vision 1B generasi baru satu paket 2 file total sekitar 1,0 GB. Mesin multimodal belum dibundel.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-InternVL3-1B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/InternVL3-1B-Instruct-GGUF/resolve/main/mmproj-InternVL3-1B-Instruct-Q8_0.gguf", 332567840L)),
            new CatalogModel("lfm3-vl-2b-q4_k_m", "Seimbang",
                    "LFM3-VL 2B — Lihat Gambar & Video", "Offline · vision",
                    "LFM3-VL-2B-Q4_K_M.gguf",
                    "https://huggingface.co/LiquidAI/LFM3-VL-2B-GGUF/resolve/main/LFM3-VL-2B-Q4_K_M.gguf",
                    1099627808L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Vision LiquidAI 2B satu paket 2 file total sekitar 1,3 GB. Mesin multimodal belum dibundel.",
                    null, false, CAT_I2T, "Lihat lisensi LiquidAI LFM", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-LFM3-VL-2B-Q8_0.gguf",
                            "https://huggingface.co/LiquidAI/LFM3-VL-2B-GGUF/resolve/main/mmproj-LFM3-VL-2B-Q8_0.gguf", 203031872L)),
            new CatalogModel("smolvlm2-2.2b-q4_k_m", "Seimbang",
                    "SmolVLM2 2.2B — Lihat Gambar & Video", "Offline · vision",
                    "SmolVLM2-2.2B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/SmolVLM2-2.2B-Instruct-GGUF/resolve/main/SmolVLM2-2.2B-Instruct-Q4_K_M.gguf",
                    1112602656L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Vision SmolVLM2 terbesar di keluarga ini, satu paket 2 file total sekitar 1,7 GB. Mesin multimodal belum dibundel.",
                    null, false, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-SmolVLM2-2.2B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/SmolVLM2-2.2B-Instruct-GGUF/resolve/main/mmproj-SmolVLM2-2.2B-Instruct-Q8_0.gguf", 592523200L)),
            new CatalogModel("gemma3-4b-q4_k_m", "Berat",
                    "Gemma 3 4B — Lihat Gambar", "Offline · vision",
                    "gemma-3-4b-it-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/gemma-3-4b-it-GGUF/resolve/main/gemma-3-4b-it-Q4_K_M.gguf",
                    2489757856L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Vision Gemma 3 4B satu paket 2 file total sekitar 3,3 GB. Mesin multimodal belum dibundel.",
                    null, false, CAT_I2T, "Gemma Terms of Use", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-gemma-3-4b-it-f16.gguf",
                            "https://huggingface.co/ggml-org/gemma-3-4b-it-GGUF/resolve/main/mmproj-model-f16.gguf", 851251104L)),
            new CatalogModel("qwen3-vl-4b-q4_k_m", "Eksperimental",
                    "Qwen3-VL 4B — Lihat Gambar", "Offline · vision generasi baru",
                    "Qwen3VL-4B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct-GGUF/resolve/main/Qwen3VL-4B-Instruct-Q4_K_M.gguf",
                    2497281664L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Vision Qwen3-VL 4B satu paket 2 file total sekitar 3,0 GB. Mesin multimodal belum dibundel; butuh llama.cpp cukup baru.",
                    null, true, CAT_I2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("mmproj-Qwen3VL-4B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/Qwen/Qwen3-VL-4B-Instruct-GGUF/resolve/main/mmproj-Qwen3VL-4B-Instruct-Q8_0.gguf", 453974304L)),
            // Video to Text tambahan v1.9.0: ASR sherpa-onnx, mesin ASR belum di-wire.
            new CatalogModel("moonshine-tiny-en-int8", "Ringan",
                    "Moonshine Tiny — Transkrip Inggris", "Offline · paling ringan",
                    "moonshine-preprocess.onnx",
                    "https://huggingface.co/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/preprocess.onnx",
                    6800738L, 2, "RAM min 2 GB, nyaman 4 GB",
                    "Transkripsi Inggris sangat ringan, satu paket 5 file total sekitar 124 MB. Belum bisa dipakai: mesin ASR offline belum dibundel.",
                    null, false, CAT_V2T, "MIT", ENGINE_KATALOG)
                    .withFiles(pf("moonshine-encode.int8.onnx",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/encode.int8.onnx", 18249187L),
                            pf("moonshine-cached-decode.int8.onnx",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/cached_decode.int8.onnx", 45264830L),
                            pf("moonshine-uncached-decode.int8.onnx",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/uncached_decode.int8.onnx", 53216096L),
                            pf("moonshine-tiny-en.tokens.txt",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-moonshine-tiny-en-int8/resolve/main/tokens.txt", 436688L)),
            new CatalogModel("whisper-tiny-id-onnx", "Ringan",
                    "Whisper Tiny Indonesia — Transkrip", "Offline · Bahasa Indonesia",
                    "tiny-id-encoder.onnx",
                    "https://huggingface.co/sankity/sherpa-onnx-whisper-tiny-id/resolve/main/tiny-id-encoder.onnx",
                    37634686L, 3, "RAM min 3 GB, nyaman 4 GB",
                    "Whisper tiny fine-tune Bahasa Indonesia (sherpa-onnx), satu paket 3 file total sekitar 153 MB. Belum bisa dipakai: mesin ASR offline belum dibundel.",
                    null, false, CAT_V2T, "Apache-2.0", ENGINE_KATALOG)
                    .withFiles(pf("tiny-id-decoder.onnx",
                                    "https://huggingface.co/sankity/sherpa-onnx-whisper-tiny-id/resolve/main/tiny-id-decoder.onnx", 114492417L),
                            pf("tiny-id-tokens.txt",
                                    "https://huggingface.co/sankity/sherpa-onnx-whisper-tiny-id/resolve/main/tiny-id-tokens.txt", 816730L)),
            new CatalogModel("sense-voice-small-int8", "Seimbang",
                    "SenseVoice — Transkrip Asia", "Offline · transkrip",
                    "sense-voice-model.int8.onnx",
                    "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main/model.int8.onnx",
                    239233841L, 3, "RAM min 3 GB, nyaman 6 GB",
                    "Transkripsi Mandarin/Inggris/Jepang/Korea/Kanton (tidak ada Indonesia), satu paket 2 file total sekitar 240 MB. Mesin ASR belum dibundel.",
                    null, false, CAT_V2T, "Lihat lisensi SenseVoice (FunAudioLLM)", ENGINE_KATALOG)
                    .withFiles(pf("sense-voice.tokens.txt",
                            "https://huggingface.co/csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-2024-07-17/resolve/main/tokens.txt", 315894L)),
            new CatalogModel("parakeet-tdt-06b-int8", "Berat",
                    "Parakeet TDT 0.6B — Transkrip Inggris", "Offline · akurat Inggris",
                    "parakeet-encoder.int8.onnx",
                    "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main/encoder.int8.onnx",
                    652282309L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Transkripsi Inggris akurat dan cepat (NVIDIA Parakeet), satu paket 4 file total sekitar 661 MB. Mesin ASR belum dibundel.",
                    null, false, CAT_V2T, "CC-BY-4.0", ENGINE_KATALOG)
                    .withFiles(pf("parakeet-decoder.int8.onnx",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main/decoder.int8.onnx", 7257753L),
                            pf("parakeet-joiner.int8.onnx",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main/joiner.int8.onnx", 1739080L),
                            pf("parakeet-tdt.tokens.txt",
                                    "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/main/tokens.txt", 9384L)),
            new CatalogModel("perkutut-tdt-06b-int8", "Eksperimental",
                    "Perkutut TDT 0.6B — Transkrip Indonesia", "Offline · Bahasa Indonesia",
                    "perkutut-encoder.int8.onnx",
                    "https://huggingface.co/Xavrir/perkutut-tdt-0.6b-v1/resolve/main/releases/v1.0/sherpa_onnx/encoder.int8.onnx",
                    881596724L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Transkripsi Bahasa Indonesia + campur Inggris (fine-tune Parakeet), satu paket 4 file total sekitar 954 MB. Mesin ASR belum dibundel.",
                    null, true, CAT_V2T, "CC-BY-4.0", ENGINE_KATALOG)
                    .withFiles(pf("perkutut-decoder.onnx",
                                    "https://huggingface.co/Xavrir/perkutut-tdt-0.6b-v1/resolve/main/releases/v1.0/sherpa_onnx/decoder.onnx", 47233744L),
                            pf("perkutut-joiner.onnx",
                                    "https://huggingface.co/Xavrir/perkutut-tdt-0.6b-v1/resolve/main/releases/v1.0/sherpa_onnx/joiner.onnx", 25286331L),
                            pf("perkutut.tokens.txt",
                                    "https://huggingface.co/Xavrir/perkutut-tdt-0.6b-v1/resolve/main/releases/v1.0/sherpa_onnx/tokens.txt", 93939L)),
    };

    // ---------- katalog "Semua dalam Satu" (omni multimodal) ----------
    // Satu entri = satu paket (model + mmproj). JUJUR: belum ada satu
    // model kecil yang bisa semuanya — generate gambar/video TETAP
    // butuh model khusus terpisah, omni tidak bisa generate
    // gambar/video. Mesin omni belum dibundel (engineReady=false):
    // tidak bisa dipilih aktif.
    private static final String ENGINE_OMNI =
            "Belum bisa dipakai: mesin omni belum dibundel di versi ini; generate gambar/video tetap model khusus terpisah";
    public static final CatalogModel[] OMNI_CATALOG = {
            new CatalogModel("qwen25-omni-7b-q4_k_m", "Berat",
                    "Qwen2.5-Omni 7B — Semua dalam Satu", "Omni · chat+gambar+video+suara",
                    "Qwen2.5-Omni-7B-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/Qwen2.5-Omni-7B-GGUF/resolve/main/Qwen2.5-Omni-7B-Q4_K_M.gguf",
                    4683072384L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Satu model multimodal: chat teks, lihat gambar, lihat+dengar "
                            + "video, dengar dan bicara (speech). Satu paket 2 file: "
                            + "model + mmproj pasangannya (total sekitar 6,2 GB), "
                            + "diunduh sekali jalan. TIDAK bisa generate gambar/video "
                            + "— itu tetap model khusus terpisah. Berat, HP bisa "
                            + "panas dan lambat. Belum bisa dipakai: mesin omni belum "
                            + "dibundel di versi ini.",
                    null, true, CAT_OMNI,
                    "Qwen Research License (lihat LICENSE Qwen2.5-Omni-7B)",
                    ENGINE_OMNI)
                    .withFiles(pf("mmproj-Qwen2.5-Omni-7B-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen2.5-Omni-7B-GGUF/resolve/main/mmproj-Qwen2.5-Omni-7B-Q8_0.gguf",
                            1548488480L)),
            new CatalogModel("minicpm-o-26-q4_k_m", "Seimbang",
                    "MiniCPM-o 2.6 — Semua dalam Satu", "Omni · chat+gambar+video+suara",
                    "MiniCPM-o-2_6-Q4_K_M.gguf",
                    "https://huggingface.co/openbmb/MiniCPM-o-2_6-gguf/resolve/main/Model-7.6B-Q4_K_M.gguf",
                    4681260960L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Alternatif omni: chat teks, lihat gambar/video, dengar dan "
                            + "bicara (speech) dalam satu model. Satu paket 2 file: "
                            + "model + mmproj pasangannya (total sekitar 5,7 GB), "
                            + "diunduh sekali jalan. TIDAK bisa generate gambar/video "
                            + "— itu tetap model khusus terpisah. Berat dan panas di "
                            + "HP. Belum bisa dipakai: mesin omni belum dibundel di "
                            + "versi ini.",
                    null, true, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(pf("MiniCPM-o-2_6-mmproj-f16.gguf",
                            "https://huggingface.co/openbmb/MiniCPM-o-2_6-gguf/resolve/main/mmproj-model-f16.gguf",
                            1044425152L)),
            new CatalogModel("qwen25-omni-3b-q4_k_m", "Ringan",
                    "Qwen2.5-Omni 3B — Semua dalam Satu", "Omni · chat+gambar+video+suara",
                    "Qwen2.5-Omni-3B-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/Qwen2.5-Omni-3B-GGUF/resolve/main/Qwen2.5-Omni-3B-Q4_K_M.gguf",
                    2104931648L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Omni paling ringan di katalog ini: chat, lihat gambar/"
                            + "video, dengar dan bicara. Satu paket 2 file "
                            + "(model + mmproj, total sekitar 3,6 GB). TIDAK "
                            + "bisa generate gambar/video. Belum bisa dipakai: "
                            + "mesin omni belum dibundel.",
                    null, true, CAT_OMNI,
                    "Qwen Research License (lihat LICENSE Qwen2.5-Omni-3B)",
                    ENGINE_OMNI)
                    .withFiles(pf("mmproj-Qwen2.5-Omni-3B-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen2.5-Omni-3B-GGUF/resolve/main/mmproj-Qwen2.5-Omni-3B-Q8_0.gguf",
                            1538031328L)),
            new CatalogModel("minicpm-o-45-q4_k_m", "Eksperimental",
                    "MiniCPM-o 4.5 — Semua dalam Satu", "Omni · chat+gambar+video+suara",
                    "MiniCPM-o-4_5-Q4_K_M.gguf",
                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/MiniCPM-o-4_5-Q4_K_M.gguf",
                    5026714400L, 16, "RAM min 16 GB+",
                    "Omni generasi baru satu paket 10 file (model + vision + "
                            + "audio + TTS + projector + token2wav, total "
                            + "sekitar 8,9 GB). TIDAK bisa generate "
                            + "gambar/video. Sangat berat untuk HP dan mesin "
                            + "omni belum dibundel.",
                    null, true, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(
                            pf("MiniCPM-o-4_5-vision-F16.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/vision/MiniCPM-o-4_5-vision-F16.gguf",
                                    1095113184L),
                            pf("MiniCPM-o-4_5-audio-F16.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/audio/MiniCPM-o-4_5-audio-F16.gguf",
                                    660167904L),
                            pf("MiniCPM-o-4_5-tts-F16.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/tts/MiniCPM-o-4_5-tts-F16.gguf",
                                    1157244416L),
                            pf("MiniCPM-o-4_5-projector-F16.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/tts/MiniCPM-o-4_5-projector-F16.gguf",
                                    14948640L),
                            pf("minicpm-o-45-token2wav-encoder.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/token2wav-gguf/encoder.gguf",
                                    151339008L),
                            pf("minicpm-o-45-token2wav-flow-extra.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/token2wav-gguf/flow_extra.gguf",
                                    13663328L),
                            pf("minicpm-o-45-token2wav-flow-matching.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/token2wav-gguf/flow_matching.gguf",
                                    458250240L),
                            pf("minicpm-o-45-token2wav-hifigan2.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/token2wav-gguf/hifigan2.gguf",
                                    83242816L),
                            pf("minicpm-o-45-token2wav-prompt-cache.gguf",
                                    "https://huggingface.co/openbmb/MiniCPM-o-4_5-gguf/resolve/main/token2wav-gguf/prompt_cache.gguf",
                                    211613152L)),
            // Tambahan v1.9.0: 5 omni baru, HEAD terverifikasi 2026-12-16.
            new CatalogModel("qwen35-08b-omni", "Ringan",
                    "Qwen3.5 0.8B — Semua dalam Satu", "Omni · chat+gambar+video",
                    "Qwen3.5-0.8B-Q4_0.gguf",
                    "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/Qwen3.5-0.8B-Q4_0.gguf",
                    563036064L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Omni paling ringan: chat + lihat gambar/video, satu paket 2 file total sekitar 0,68 GB. "
                            + "Tidak dengar audio, tidak bicara. TIDAK bisa generate gambar/video. Belum bisa dipakai: mesin omni belum dibundel.",
                    null, false, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(pf("mmproj-Qwen3.5-0.8B-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen3.5-0.8B-GGUF/resolve/main/mmproj-Qwen3.5-0.8B-Q8_0.gguf",
                            115923616L)),
            new CatalogModel("lfm3-omni-2b", "Seimbang",
                    "LFM3-Omni 2B — Semua dalam Satu", "Omni · chat+gambar+audio",
                    "LFM3-Omni-2B-Q4_K_M.gguf",
                    "https://huggingface.co/LiquidAI/LFM3-Omni-2B-GGUF/resolve/main/LFM3-Omni-2B-Q4_K_M.gguf",
                    1099630080L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Omni kecil LiquidAI: chat + lihat gambar + dengar audio, satu paket 2 file total sekitar 1,39 GB. "
                            + "TIDAK bisa generate gambar/video. Belum bisa dipakai: mesin omni belum dibundel.",
                    null, false, CAT_OMNI, "Lihat lisensi LiquidAI LFM", ENGINE_OMNI)
                    .withFiles(pf("mmproj-LFM3-Omni-2B-Q4_K_M.gguf",
                            "https://huggingface.co/LiquidAI/LFM3-Omni-2B-GGUF/resolve/main/mmproj-LFM3-Omni-2B-Q4_K_M.gguf",
                            291586720L)),
            new CatalogModel("gemma4-e2b", "Seimbang",
                    "Gemma 4 E2B — Semua dalam Satu", "Omni · chat+gambar+audio",
                    "gemma-4-E2B-it-Q4_0.gguf",
                    "https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/main/gemma-4-E2B-it-Q4_0.gguf",
                    2841481184L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Gemma 4 E2B: chat + gambar + audio masuk, jawaban teks. Satu paket 2 file total sekitar 3,4 GB "
                            + "(file MTP opsional tidak ikut). TIDAK bisa generate gambar/video. Mesin omni belum dibundel.",
                    null, false, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(pf("mmproj-gemma-4-E2B-it-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/gemma-4-E2B-it-GGUF/resolve/main/mmproj-gemma-4-E2B-it-Q8_0.gguf",
                            557368096L)),
            new CatalogModel("gemma4-e4b", "Berat",
                    "Gemma 4 E4B — Semua dalam Satu", "Omni · chat+gambar+audio",
                    "gemma-4-E4B-it-Q4_0.gguf",
                    "https://huggingface.co/ggml-org/gemma-4-E4B-it-GGUF/resolve/main/gemma-4-E4B-it-Q4_0.gguf",
                    4590807392L, 12, "RAM min 12 GB, nyaman 16 GB+",
                    "Gemma 4 E4B lebih pintar dari E2B, satu paket 2 file total sekitar 5,15 GB. Berat dan panas di HP. "
                            + "TIDAK bisa generate gambar/video. Mesin omni belum dibundel.",
                    null, false, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(pf("mmproj-gemma-4-E4B-it-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/gemma-4-E4B-it-GGUF/resolve/main/mmproj-gemma-4-E4B-it-Q8_0.gguf",
                            559874848L)),
            new CatalogModel("qwen3-omni-30b", "Eksperimental",
                    "Qwen3-Omni 30B-A3B — Semua dalam Satu", "Eksperimental · di luar HP umum",
                    "Qwen3-Omni-30B-A3B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/ggml-org/Qwen3-Omni-30B-A3B-Instruct-GGUF/resolve/main/Qwen3-Omni-30B-A3B-Instruct-Q4_K_M.gguf",
                    18557053952L, 24, "RAM min 24 GB — di luar HP umum",
                    "Omni MoE 30B, satu paket 2 file total sekitar 19,9 GB. GGUF ini thinker saja (teks keluar), "
                            + "bagian bicara tidak ikut. TIDAK bisa generate gambar/video. Katalog eksperimental saja, bukan buat HP biasa.",
                    null, true, CAT_OMNI, "Apache-2.0", ENGINE_OMNI)
                    .withFiles(pf("mmproj-Qwen3-Omni-30B-A3B-Instruct-Q8_0.gguf",
                            "https://huggingface.co/ggml-org/Qwen3-Omni-30B-A3B-Instruct-GGUF/resolve/main/mmproj-Qwen3-Omni-30B-A3B-Instruct-Q8_0.gguf",
                            1325020128L)),
    };

    /** Semua entri katalog: chat + kategori + omni. */
    public static CatalogModel[] allCatalog() {
        CatalogModel[] all = new CatalogModel[CATALOG.length
                + CATEGORY_CATALOG.length + OMNI_CATALOG.length];
        System.arraycopy(CATALOG, 0, all, 0, CATALOG.length);
        System.arraycopy(CATEGORY_CATALOG, 0, all, CATALOG.length,
                CATEGORY_CATALOG.length);
        System.arraycopy(OMNI_CATALOG, 0, all,
                CATALOG.length + CATEGORY_CATALOG.length, OMNI_CATALOG.length);
        return all;
    }

    /**
     * Id entri pasangan terpisah versi lama -> id paketnya sekarang.
     * Migrasi: download/pilihan lama yang menunjuk file pasangan
     * (mis. .onnx.json Piper) diarahkan ke paket utuhnya.
     */
    public static String legacyPackageId(String id) {
        if (id == null) return null;
        switch (id) {
            case "piper-id-news-tts-json": return "piper-id-news-tts";
            case "piper-en-lessac-json": return "piper-en-lessac";
            case "qwen25-vl-3b-mmproj-q8_0": return "qwen25-vl-3b-q4_k_m";
            case "qwen25-omni-7b-mmproj-q8_0": return "qwen25-omni-7b-q4_k_m";
            case "minicpm-o-26-mmproj-f16": return "minicpm-o-26-q4_k_m";
            default: return id;
        }
    }

    public static CatalogModel catalogById(String id) {
        if (id != null) {
            String mapped = legacyPackageId(id);
            for (CatalogModel m : allCatalog()) {
                if (m.id.equals(mapped)) return m;
            }
        }
        for (CatalogModel m : CATALOG) {
            if ("qwen2.5-1.5b".equals(m.id)) return m;
        }
        return CATALOG[0];
    }

    /** Model katalog pemilik file ini (file utama maupun pasangan). */
    public static CatalogModel catalogByFile(String file) {
        if (file != null) {
            for (CatalogModel m : allCatalog()) {
                for (PackageFile pf : m.files) {
                    if (pf.file.equals(file)) return m;
                }
            }
        }
        return null;
    }

    /** File paket tertentu sudah lengkap+valid di folder models? */
    public static boolean packageFileComplete(PackageFile pf, File dir) {
        if (pf == null || dir == null) return false;
        File dest = new File(dir, pf.file);
        return dest.exists() && dest.length() == pf.size
                && isValidPackageFile(pf, dest);
    }

    /** Paket terdownload HANYA bila semua file-nya lengkap+valid. */
    public static boolean packageComplete(CatalogModel m, File dir) {
        if (m == null || dir == null) return false;
        for (PackageFile pf : m.files) {
            if (!packageFileComplete(pf, dir)) return false;
        }
        return true;
    }

    public static int packageCompleteCount(CatalogModel m, File dir) {
        int n = 0;
        if (m != null && dir != null) {
            for (PackageFile pf : m.files) {
                if (packageFileComplete(pf, dir)) n++;
            }
        }
        return n;
    }

    /**
     * Byte paket yang sudah ada: file lengkap dihitung penuh, file
     * belum lengkap dari progres .part-nya. File lama user (mis.
     * Piper .onnx 60 MB yang sudah terdownload) dikenali di sini,
     * jadi tombol Lengkapi hanya mengunduh yang kurang.
     */
    public static long packageBytes(CatalogModel m, File dir) {
        long sum = 0;
        if (m == null || dir == null) return 0;
        for (PackageFile pf : m.files) {
            if (packageFileComplete(pf, dir)) {
                sum += pf.size;
            } else {
                sum += SegmentedDownloader.downloadedBytes(
                        new File(dir, pf.file + ".part"), pf.size);
            }
        }
        return Math.min(sum, m.size);
    }

    /** Jalur yang benar-benar berfungsi sekarang untuk kategori ini. */
    public static String workingPathText(String category) {
        if (CAT_TTS.equals(category)) return "TTS bawaan perangkat";
        if (CAT_T2V.equals(category)) {
            return "Cloud Text to Video (Gemini/fal.ai/Hugging Face/Replicate)";
        }
        if (CAT_T2I.equals(category) || CAT_I2I.equals(category)) {
            return "provider cloud gambar";
        }
        if (CAT_I2T.equals(category) || CAT_V2T.equals(category)) {
            return "vision cloud/LAN";
        }
        if (CAT_OMNI.equals(category)) {
            return "chat local teks / provider cloud";
        }
        return "provider cloud / model local teks";
    }

    /** Pilihan pengganti yang berfungsi untuk kategori ini. */
    public static String fallbackCategorySource(Context ctx, String category) {
        if (CAT_TTS.equals(category)) return "local:device";
        if (ctx != null) {
            // Provider pertama yang mampu kategori ini.
            for (ProviderStore.Provider p : ProviderStore.load(ctx)) {
                if (p.can(category)) return "cloud:" + p.id;
            }
        }
        if (CAT_T2V.equals(category)) return "cloud:fal";
        String active = ctx == null ? "" : ProviderStore.activeId(ctx);
        return active == null || active.isEmpty() ? "cloud:" : "cloud:" + active;
    }

    /**
     * Migrasi pilihan aktif yang menunjuk model yang mesinnya belum
     * bisa jalan (kasus Piper terlanjur dipilih): dialihkan otomatis
     * ke jalur berfungsi. Juga: dl_model_id entri pasangan lama
     * diarahkan ke paketnya, dan local_model chat yang menunjuk file
     * kategori/omni direset. @return pesan ringkas per pengalihan
     * (kosong bila tidak ada yang diubah).
     */
    public static List<String> sanitizeUnavailableCategorySources(Context ctx) {
        List<String> messages = new ArrayList<>();
        if (ctx == null) return messages;
        SharedPreferences p = prefs(ctx);
        SharedPreferences.Editor e = p.edit();
        boolean changed = false;
        String dlId = p.getString("dl_model_id", "");
        String mappedDl = legacyPackageId(dlId);
        if (mappedDl != null && !mappedDl.equals(dlId)) {
            e.putString("dl_model_id", mappedDl);
            changed = true;
        }
        String[] cats = {CAT_T2I, CAT_I2I, CAT_T2V, CAT_I2T, CAT_TTS, CAT_V2T};
        for (String cat : cats) {
            String key = CategoryLogic.categorySourceKey(cat);
            String saved = p.getString(key, "");
            if (saved == null || !saved.startsWith("local:")) continue;
            String id = saved.substring(6);
            if ("device".equals(id)) continue;
            CatalogModel m = null;
            for (CatalogModel c : allCatalog()) {
                if (c.id.equals(legacyPackageId(id))) { m = c; break; }
                for (PackageFile pf : c.files) {
                    if (pf.file.equals(id)) { m = c; break; }
                }
                if (m != null) break;
            }
            if (m != null && m.engineReady) continue;
            String fallback = fallbackCategorySource(ctx, cat);
            e.putString(key, fallback);
            changed = true;
            messages.add((m != null ? m.name : id)
                    + " belum bisa dipakai (mesin belum dibundel), "
                    + "dialihkan ke " + workingPathText(cat) + ".");
        }
        String localModel = p.getString("local_model", MODEL_FILE);
        CatalogModel lm = catalogByFile(localModel);
        if (lm != null && lm.isCategoryModel()) {
            e.putString("local_model", MODEL_FILE);
            changed = true;
            messages.add(lm.name + " belum bisa dipakai sebagai model chat "
                    + "(mesin belum dibundel), model chat dikembalikan "
                    + "ke bawaan.");
        }
        if (changed) e.apply();
        return messages;
    }

    /** Model GGUF yang sudah ada di device (katalog terdownload / impor). */
    public static final class LocalModel {
        public final String file;       // nama file di folder models
        public final String name;       // nama tampil (katalog bila cocok)
        public final long size;         // byte di disk
        public final CatalogModel catalog; // null bila hasil impor manual

        LocalModel(String file, String name, long size, CatalogModel catalog) {
            this.file = file; this.name = name; this.size = size; this.catalog = catalog;
        }
    }

    /**
     * Semua model local yang sudah terdownload/terimpor di folder models,
     * untuk pemilih mode: hanya .gguf valid (magic GGUF), file .part dan
     * file lain tidak ikut. Urutan: model katalog mengikuti urutan
     * katalog, lalu impor manual menurut nama file. Nama tampil memakai
     * nama katalog bila file cocok, bukan nama file mentah.
     */
    public static List<LocalModel> downloadedLocalModels(File dir) {
        List<LocalModel> out = new ArrayList<>();
        if (dir == null) return out;
        File[] files = dir.listFiles();
        if (files == null) return out;
        List<File> ggufs = new ArrayList<>();
        for (File f : files) {
            if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".gguf")
                    && isGguf(f)) {
                ggufs.add(f);
            }
        }
        for (CatalogModel m : CATALOG) {
            for (File f : ggufs) {
                if (f.getName().equals(m.file)) {
                    out.add(new LocalModel(f.getName(), m.name, f.length(), m));
                }
            }
        }
        List<File> imported = new ArrayList<>();
        for (File f : ggufs) {
            if (catalogByFile(f.getName()) == null) imported.add(f);
        }
        imported.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        for (File f : imported) {
            String name = f.getName();
            if (name.toLowerCase(Locale.US).endsWith(".gguf")) {
                name = name.substring(0, name.length() - 5);
            }
            out.add(new LocalModel(f.getName(), name, f.length(), null));
        }
        return out;
    }

    /**
     * Konteks chat local v1.4: 1024 untuk semua model (prompt maks ~320
     * + jawaban maks 512-1024 dipotong native ke sisa konteks). Konteks
     * 2048 lama membuat alokasi KV + prefill lebih berat tanpa manfaat
     * karena riwayat memang dipangkas agresif.
     */
    public static int contextForModelFile(File f) {
        return 1024;
    }

    /** Edit file augmented besar butuh konteks lebih longgar (2048). */
    public static int contextForLocalTask(File f, String augmented) {
        if (augmented != null && augmented.length() > 2400
                && (f == null || f.length() <= 5L * 1024 * 1024 * 1024)) {
            return 2048;
        }
        return contextForModelFile(f);
    }

    /** RAM total perangkat (byte), 0 bila tidak diketahui. */
    public static long totalRamBytes(Context ctx) {
        try {
            ActivityManager am = (ActivityManager) ctx.getSystemService(Context.ACTIVITY_SERVICE);
            if (am == null) return 0;
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(mi);
            return mi.totalMem;
        } catch (Exception e) {
            return 0;
        }
    }

    public static final String CH_DOWNLOAD = "download";
    public static final String CH_AGENT = "agent";
    public static final String CH_RESULT = "hasil";
    public static final String CH_MEDIA = "media";

    public static final int NOTIF_DOWNLOAD = 1001;
    public static final int NOTIF_AGENT = 1002;
    public static final int NOTIF_RESULT = 1003;
    public static final int NOTIF_RESUME = 1004;
    public static final int NOTIF_MEDIA = 1005;
    public static final int NOTIF_MEDIA_RESULT = 1006;

    /** Kunci proses untuk riwayat + antrian tugas (Activity & service satu proses). */
    public static final Object LOCK = new Object();

    private AppState() {}

    public static SharedPreferences prefs(Context ctx) {
        return ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- varian aplikasi (v0.8: lama com.budi.aichat / baru com.mz.agent) ----------
    // Satu source untuk dua APK; identitas dibedakan package di manifest.
    // Authority/action diturunkan dari packageName agar kedua aplikasi bisa
    // terinstall berdampingan tanpa bentrok.
    public static final String PKG_MZ = "com.mz.agent";

    public static boolean isMz(Context ctx) {
        return PKG_MZ.equals(ctx.getPackageName());
    }

    public static String appName(Context ctx) {
        return isMz(ctx) ? "Mz Local Agent" : "AI Chat";
    }

    /** Action intent unik per aplikasi, mis. com.mz.agent.DL_PAUSE. */
    public static String action(Context ctx, String suffix) {
        return ctx.getPackageName() + suffix;
    }

    public static String fileProviderAuthority(Context ctx) {
        return ctx.getPackageName() + ".fileprovider";
    }

    // ---------- pengaturan untuk backup migrasi ----------
    // Whitelist kunci non-rahasia. API key (apikey_*, provider_key_*,
    // fal_apikey) SENGAJA tidak pernah diekspor: terenkripsi Keystore per
    // aplikasi, diisi ulang di aplikasi baru. Daftar provider
    // (providers_json: nama/Base URL/model, tanpa key) ikut backup.
    private static final String[] SETTING_STRING_KEYS = {
            "system", "temperature", "local_model", "agent_mode", "agent_tasks",
            "media_image_model", "media_fal_endpoint", "media_aspect",
            "media_fal_duration", "media_fal_aspect", "media_fal_extra", "conv_active_id", "ui_language",
            "tts_voice", ProviderStore.PREF_LIST, ProviderStore.PREF_ACTIVE,
            "cat_source_Chat", "cat_source_Text to Speech",
            "cat_source_Text to Video", "cat_source_Text to Image",
            "cat_source_Image to Image", "cat_source_Image to Text",
            "cat_source_Video to Text"
    };
    private static final String[] SETTING_INT_KEYS = {
            "mode", "preset", "local_answer_length", "tts_rate", "tts_pitch"
    };
    private static final String[] SETTING_BOOL_KEYS = {
            "dl_wifi_only", "agent_battery_override", "media_cost_confirm"
    };
    public static final int PRESET_COUNT = 8;

    public static JSONObject exportSettings(Context ctx) throws Exception {
        SharedPreferences p = prefs(ctx);
        JSONObject root = new JSONObject();
        JSONObject strings = new JSONObject();
        for (String k : SETTING_STRING_KEYS) {
            if (p.contains(k)) strings.put(k, p.getString(k, ""));
        }
        for (int i = 0; i < PRESET_COUNT; i++) {
            if (p.contains("base_" + i)) strings.put("base_" + i, p.getString("base_" + i, ""));
            if (p.contains("model_" + i)) strings.put("model_" + i, p.getString("model_" + i, ""));
        }
        JSONObject ints = new JSONObject();
        for (String k : SETTING_INT_KEYS) {
            if (p.contains(k)) ints.put(k, p.getInt(k, 0));
        }
        JSONObject bools = new JSONObject();
        for (String k : SETTING_BOOL_KEYS) {
            if (p.contains(k)) bools.put(k, p.getBoolean(k, false));
        }
        root.put("strings", strings);
        root.put("ints", ints);
        root.put("bools", bools);
        return root;
    }

    /** Terapkan settings.json hasil impor; hanya kunci whitelist yang diterima. */
    public static void importSettings(Context ctx, JSONObject root) {
        if (root == null) return;
        SharedPreferences.Editor e = prefs(ctx).edit();
        JSONObject strings = root.optJSONObject("strings");
        if (strings != null) {
            boolean legacyProvider = false;
            for (int i = 0; i < PRESET_COUNT; i++) {
                if (strings.has("base_" + i) || strings.has("model_" + i)) {
                    legacyProvider = true;
                }
            }
            JSONObject ints0 = root.optJSONObject("ints");
            if (!strings.has(ProviderStore.PREF_LIST)
                    && (legacyProvider
                            || (ints0 != null && ints0.has("preset")))) {
                // Backup lama (sebelum daftar provider): buang daftar
                // sekarang agar ProviderStore migrasi ulang dari
                // base_i/model_i/preset hasil impor ini.
                e.remove(ProviderStore.PREF_LIST);
                e.remove(ProviderStore.PREF_ACTIVE);
            }
            for (String k : SETTING_STRING_KEYS) {
                if (strings.has(k)) e.putString(k, strings.optString(k, ""));
            }
            for (int i = 0; i < PRESET_COUNT; i++) {
                if (strings.has("base_" + i)) e.putString("base_" + i, strings.optString("base_" + i, ""));
                if (strings.has("model_" + i)) e.putString("model_" + i, strings.optString("model_" + i, ""));
            }
        }
        JSONObject ints = root.optJSONObject("ints");
        if (ints != null) {
            for (String k : SETTING_INT_KEYS) {
                if (ints.has(k)) e.putInt(k, ints.optInt(k, 0));
            }
        }
        JSONObject bools = root.optJSONObject("bools");
        if (bools != null) {
            for (String k : SETTING_BOOL_KEYS) {
                if (bools.has(k)) e.putBoolean(k, bools.optBoolean(k, false));
            }
        }
        e.apply();
        // Backup lama bisa membawa pilihan model yang mesinnya belum
        // bisa jalan: alihkan ke jalur berfungsi, jangan dihidupkan lagi.
        sanitizeUnavailableCategorySources(ctx);
    }

    public static File modelsDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "models");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Folder hasil media (gambar/video generate) di penyimpanan internal app. */
    public static File mediaDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "media");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    /** Folder backup otomatis sebelum menimpa file hasil edit. */
    public static File backupsDir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "backups");
        if (!d.exists()) d.mkdirs();
        return d;
    }

    public static File currentModelFile(Context ctx) {
        String name = prefs(ctx).getString("local_model", MODEL_FILE);
        return new File(modelsDir(ctx), name);
    }

    public static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format(Locale.US, "%.0f MB", bytes / 1048576.0);
        return String.format(Locale.US, "%.2f GB", bytes / 1073741824.0);
    }

    /**
     * Thread CPU local otomatis: min(4, core-1), minimal 2. Satu core
     * disisakan untuk UI/sistem agar HP tidak terasa macet; di atas 4 thread
     * llama.cpp di HP biasanya tidak lebih cepat dan lebih panas.
     */
    public static int localThreads() {
        int cores = Runtime.getRuntime().availableProcessors();
        return Math.max(2, Math.min(4, cores - 1));
    }

    /** Cek magic bytes GGUF ("GGUF") di awal file. */
    public static boolean isGguf(File f) {
        if (f == null || !f.exists() || f.length() < 1024 * 1024) return false;
        try (InputStream in = new FileInputStream(f)) {
            byte[] magic = new byte[4];
            int n = in.read(magic);
            return n == 4 && magic[0] == 'G' && magic[1] == 'G' && magic[2] == 'U' && magic[3] == 'F';
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Validasi satu file paket sesuai formatnya (ukuran persis dicek
     * terpisah): GGUF magic, GGML whisper magic, JSON diawali {,
     * safetensors header JSON, ONNX/voice bin non-kosong masuk akal.
     */
    public static boolean isValidPackageFile(PackageFile pf, File f) {
        if (pf == null || f == null || !f.exists() || f.length() == 0) {
            return false;
        }
        String name = pf.file.toLowerCase(Locale.US);
        if (name.endsWith(".gguf")) return isGguf(f);
        try (InputStream in = new FileInputStream(f)) {
            byte[] head = new byte[16];
            int n = in.read(head);
            if (n <= 0) return false;
            if (name.endsWith(".json")) {
                for (int i = 0; i < n; i++) {
                    if (head[i] == ' ' || head[i] == '\n' || head[i] == '\r'
                            || head[i] == '\t') continue;
                    return head[i] == '{';
                }
                return false;
            }
            if (name.endsWith(".safetensors")) {
                // 8 byte pertama: panjang header JSON (little-endian),
                // lalu header diawali '{'.
                if (n < 9) return false;
                long headerLen = 0;
                for (int i = 7; i >= 0; i--) {
                    headerLen = (headerLen << 8) | (head[i] & 0xffL);
                }
                return headerLen > 0 && headerLen < f.length()
                        && head[8] == '{';
            }
            if (name.endsWith(".bin") && name.startsWith("ggml-")) {
                // Magic GGML whisper.cpp: "ggml" little-endian 0x67676d6c.
                return n >= 4 && ((head[0] == 'l' && head[1] == 'm'
                        && head[2] == 'g' && head[3] == 'g')
                        || (head[0] == 'g' && head[1] == 'g'
                        && head[2] == 'm' && head[3] == 'l'));
            }
            if (name.endsWith(".onnx")) return f.length() > 1024 * 1024;
            // tokens.txt Piper: daftar fonem kecil. TIDAK selalu
            // diawali "_": suara LibriTTS/Kristin/Bryce/Cori barisnya
            // terurut simbol, diawali "  3" (simbol spasi). Validasi
            // format penuh (id unik 0..n-1), bukan byte pertama —
            // byte pertama membuat download 100% tapi paket selalu
            // "kurang 1 file" dan Lanjut mengulang gagal.
            if (name.endsWith(".lexicon.txt")) {
                // Lexicon Mandarin: kata hanzi -> fonem, bukan tokens.
                return f.length() > 100;
            }
            if (name.endsWith(".txt")) {
                return f.length() > 100 && PiperTtsEngine.isValidTokens(f);
            }
            // Voice .bin Kokoro dsb: data float mentah, ukuran persis penentu.
            return f.length() > 1024;
        } catch (Exception e) {
            return false;
        }
    }

    /** Validasi file katalog (file utama atau pasangan) menurut namanya. */
    public static boolean isValidCatalogFile(CatalogModel m, File f) {
        if (m == null || f == null) return false;
        for (PackageFile pf : m.files) {
            if (pf.file.equals(f.getName())) return isValidPackageFile(pf, f);
        }
        return isValidPackageFile(m.files[0], f);
    }

    public static boolean isArm64() {
        for (String abi : Build.SUPPORTED_ABIS) {
            if ("arm64-v8a".equals(abi)) return true;
        }
        return false;
    }

    /** Pesan error akurat bila library native tidak bisa dimuat. */
    public static String localUnavailableMessage() {
        if (!isArm64()) {
            return "HP ini bukan arm64 (64-bit), jadi mesin local llama.cpp tidak bisa jalan. "
                    + "Mode Cloud/LAN tetap bisa dipakai.";
        }
        return "Mesin local (llama.cpp) gagal dimuat: " + LocalEngine.LOAD_ERROR
                + "\nCoba install ulang APK semua-mode terbaru (timpa saja, jangan uninstall "
                + "supaya model yang sudah terdownload tidak hilang).";
    }

    // ---------- riwayat chat (persisten, dipakai Activity + AgentService) ----------
    public static List<String[]> loadHistory(Context ctx) {
        List<String[]> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONArray(prefs(ctx).getString("history", "[]"));
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o != null) out.add(new String[]{o.optString("role", "user"), o.optString("content", "")});
            }
        } catch (Exception ignored) {}
        return out;
    }

    /**
     * Kompatibilitas lama: sekarang menulis ke percakapan aktif di
     * ConversationStore (v0.6). Riwayat prefs "history" hanya dibaca sekali
     * untuk migrasi, tidak lagi jadi sumber kebenaran.
     */
    public static void appendHistory(Context ctx, String role, String content) {
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(ctx);
        String active = ConversationStore.activeId(ctx, convs);
        ConversationStore.appendMessage(ctx, active, role, content);
    }

    // ---------- notifikasi ----------
    public static void ensureChannels(Context ctx) {
        try { ensureChannelsInner(ctx); } catch (Throwable ignored) {}
    }

    private static void ensureChannelsInner(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel dl = new NotificationChannel(CH_DOWNLOAD,
                I18n.tr(ctx, "Download model local"), NotificationManager.IMPORTANCE_LOW);
        dl.setDescription("Progress download model GGUF di background");
        nm.createNotificationChannel(dl);
        // Progres foreground: senyap/minimal (tanpa bunyi/getar/heads-up).
        NotificationChannel ag = new NotificationChannel(CH_AGENT,
                I18n.tr(ctx, "Agent local siaga"), NotificationManager.IMPORTANCE_LOW);
        ag.setDescription("Status agent local yang berjalan di background");
        ag.setSound(null, null);
        ag.enableVibration(false);
        ag.setShowBadge(false);
        nm.createNotificationChannel(ag);
        // Balasan selesai: bunyi/getar mengikuti pengaturan sistem user.
        NotificationChannel rs = new NotificationChannel(CH_RESULT,
                I18n.tr(ctx, "Balasan local selesai"), NotificationManager.IMPORTANCE_DEFAULT);
        rs.setDescription("Pemberitahuan balasan local/agent selesai");
        nm.createNotificationChannel(rs);
        NotificationChannel md = new NotificationChannel(CH_MEDIA,
                I18n.tr(ctx, "Generate media (gambar/video)"), NotificationManager.IMPORTANCE_LOW);
        md.setDescription("Status job generate video cloud di background");
        nm.createNotificationChannel(md);
    }

    public static PendingIntent openAppIntent(Context ctx, int requestCode) {
        return openAppIntent(ctx, requestCode, null);
    }

    /** Intent membuka aplikasi, opsional langsung ke percakapan tertentu. */
    public static PendingIntent openAppIntent(Context ctx, int requestCode,
                                              String conversationId) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (conversationId != null) i.putExtra("open_conversation_id", conversationId);
        return PendingIntent.getActivity(ctx, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    // ---------- baterai & panas ----------
    /** @return {persen 0-100, 1 bila sedang dicas} */
    public static int[] battery(Context ctx) {
        Intent i = ctx.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (i == null) return new int[]{100, 1};
        int level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
        int scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
        int pct = (level >= 0 && scale > 0) ? (int) (level * 100f / scale) : 100;
        int plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0);
        return new int[]{pct, plugged != 0 ? 1 : 0};
    }

    /** 0=normal … 3=severe, 4=critical (API 29+). Di bawah itu dianggap 0. */
    public static int thermalStatus(Context ctx) {
        if (Build.VERSION.SDK_INT < 29) return 0;
        PowerManager pm = (PowerManager) ctx.getSystemService(Context.POWER_SERVICE);
        if (pm == null) return 0;
        try {
            return pm.getCurrentThermalStatus();
        } catch (Exception e) {
            return 0;
        }
    }
}
