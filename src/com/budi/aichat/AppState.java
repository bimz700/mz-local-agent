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
    public static final class CatalogModel {
        public final String id, tier, name, badge, file, url, ramText, note, sha256;
        public final long size;
        public final int minRamGb;
        public final boolean experimental;

        CatalogModel(String id, String tier, String name, String badge, String file,
                     String url, long size, int minRamGb, String ramText, String note,
                     String sha256, boolean experimental) {
            this.id = id; this.tier = tier; this.name = name; this.badge = badge;
            this.file = file; this.url = url; this.size = size; this.minRamGb = minRamGb;
            this.ramText = ramText;
            this.note = note; this.sha256 = sha256; this.experimental = experimental;
        }
    }

    // 14 model: Ringan x3, Seimbang x4, Berat x2, Uncensored x4, Eksperimental x1.
    // Grup Uncensored (v0.7) terverifikasi HEAD 2026-12-15 (200 + accept-ranges).
    public static final CatalogModel[] CATALOG = {
            new CatalogModel("llama3.2-1b", "Ringan",
                    "Llama 3.2 1B Instruct Q4_K_M", "Ringan",
                    "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
                    807694464L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Meta Llama versi mungil. Inggrisnya bagus, Indonesia cukup bisa. "
                            + "Spek min: Android 8.0+, CPU arm64 64-bit, storage bebas ukuran model + 1 GB.",
                    null, false),
            new CatalogModel("gemma3-1b", "Ringan",
                    "Gemma 3 1B IT Q4_K_M", "Ringan",
                    "google_gemma-3-1b-it-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/google_gemma-3-1b-it-GGUF/resolve/main/google_gemma-3-1b-it-Q4_K_M.gguf",
                    806058496L, 4, "RAM min 4 GB, nyaman 6 GB",
                    "Google Gemma mungil, multibahasa. Teks saja di aplikasi ini. "
                            + "Spek min: Android 8.0+, CPU arm64 64-bit, storage bebas ukuran model + 1 GB.",
                    null, false),
            new CatalogModel("qwen2.5-1.5b", "Ringan",
                    "Qwen2.5 1.5B Instruct Q4_K_M", "Rekomendasi utama",
                    MODEL_FILE, MODEL_URL, MODEL_SIZE, 4, "RAM min 4 GB, nyaman 6–8 GB",
                    "Bahasa Indonesia bagus, keseimbangan terbaik buat HP. "
                            + "Spek min: Android 8.0+, CPU arm64 64-bit, storage bebas ukuran model + 1 GB.",
                    null, false),
            new CatalogModel("deepseek-r1-1.5b", "Seimbang",
                    "DeepSeek-R1 Distill Qwen 1.5B Q4_K_M", "Reasoning (mikir dulu)",
                    "DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/DeepSeek-R1-Distill-Qwen-1.5B-GGUF/resolve/main/DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf",
                    1117320800L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Model mikir: proses berpikir dulu baru jawab, jadi lebih lambat. "
                            + "Enak buat soal/logika. Chipset kelas menengah ke atas disarankan.",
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
                    "Qwen2.5 3B Instruct Q4_K_M", "Seimbang",
                    "qwen2.5-3b-instruct-q4_k_m.gguf",
                    "https://huggingface.co/Qwen/Qwen2.5-3B-Instruct-GGUF/resolve/main/qwen2.5-3b-instruct-q4_k_m.gguf",
                    2104932768L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Naik kelas dari 1.5B: jawaban lebih nyambung & Indonesia lebih enak. "
                            + "Chipset kelas menengah ke atas disarankan.",
                    null, false),
            new CatalogModel("phi4-mini", "Seimbang",
                    "Phi-4 Mini Instruct Q4_K_M", "Logika & koding",
                    "microsoft_Phi-4-mini-instruct-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/microsoft_Phi-4-mini-instruct-GGUF/resolve/main/microsoft_Phi-4-mini-instruct-Q4_K_M.gguf",
                    2491874688L, 8, "RAM min 8 GB, nyaman 8–12 GB",
                    "Microsoft Phi 3.8B: kuat di logika, matematika, dan koding untuk ukurannya. "
                            + "Chipset kelas menengah ke atas disarankan.",
                    null, false),
            new CatalogModel("qwen3-4b", "Berat",
                    "Qwen3 4B Q4_K_M", "Berat",
                    "Qwen3-4B-Q4_K_M.gguf",
                    "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
                    2497280256L, 8, "RAM min 8 GB, nyaman 12 GB",
                    "Qwen generasi baru 4B: lebih pintar, mulai berat. "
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
            new CatalogModel("dolphin3-llama3.2-3b", "Uncensored",
                    "Dolphin 3.0 Llama 3.2 3B Q4_K_M", "Uncensored",
                    "Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Dolphin3.0-Llama3.2-3B-GGUF/resolve/main/Dolphin3.0-Llama3.2-3B-Q4_K_M.gguf",
                    2019382400L, 6, "RAM min 6 GB, nyaman 8 GB",
                    "Basis Llama 3.2 3B: karakter beda dari Qwen, Inggris lebih kuat, "
                            + "Indonesia cukup bisa. Menjawab lebih bebas.",
                    null, false),
            new CatalogModel("dolphin3-llama3.1-8b", "Uncensored",
                    "Dolphin 3.0 Llama 3.1 8B Q4_K_M", "Uncensored · Berat",
                    "Dolphin3.0-Llama3.1-8B-Q4_K_M.gguf",
                    "https://huggingface.co/bartowski/Dolphin3.0-Llama3.1-8B-GGUF/resolve/main/Dolphin3.0-Llama3.1-8B-Q4_K_M.gguf",
                    4920749472L, 8, "RAM min 8 GB (mepet), nyaman 12 GB",
                    "Kualitas kelas 8B uncensored, tapi lambat & panas di HP. "
                            + "Chipset flagship disarankan; konteks dibatasi 1024 token.",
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
    };

    public static CatalogModel catalogById(String id) {
        if (id != null) {
            for (CatalogModel m : CATALOG) if (m.id.equals(id)) return m;
        }
        return CATALOG[2]; // default Qwen2.5-1.5B
    }

    public static CatalogModel catalogByFile(String file) {
        if (file != null) {
            for (CatalogModel m : CATALOG) if (m.file.equals(file)) return m;
        }
        return null;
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
    // Whitelist kunci non-rahasia. API key (apikey_*, fal_apikey) SENGAJA
    // tidak pernah diekspor: terenkripsi Keystore per aplikasi, diisi ulang
    // di aplikasi baru.
    private static final String[] SETTING_STRING_KEYS = {
            "system", "temperature", "local_model", "agent_mode", "agent_tasks",
            "media_image_model", "media_fal_endpoint", "conv_active_id", "ui_language"
    };
    private static final String[] SETTING_INT_KEYS = {
            "mode", "preset", "local_answer_length"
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
