package com.budi.aichat;

import java.util.ArrayList;
import java.util.List;

/**
 * Logika murni kategori model v1.8 (dites di host):
 * pilihan model gambar/vision, pembersihan teks untuk TTS bawaan
 * perangkat, pemotongan ucapan panjang, dan jadwal frame untuk
 * Video to Text (frame saja, audio tidak ditranskripsi).
 */
public final class CategoryLogic {
    private CategoryLogic() {}

    /** Model gambar OpenRouter yang ditawarkan sebagai pilihan cepat. */
    public static final String[] IMAGE_MODELS = {
            "google/gemini-2.5-flash-image",
            "google/gemini-3-pro-image-preview",
            "openai/gpt-5-image-mini",
            "openai/gpt-5-image",
    };

    /** Model vision cloud yang ditawarkan sebagai pilihan cepat. */
    public static final String[] VISION_MODELS = {
            "openai/gpt-4o-mini",
            "google/gemini-2.5-flash",
            "qwen/qwen2.5-vl-72b-instruct",
    };

    public static final String CHAT = "Chat";
    public static final String[] COMPOSER_CATEGORIES = {
            CHAT, "Text to Speech", "Text to Video", "Text to Image",
            "Image to Image", "Image to Text", "Video to Text"};

    /** Kategori tidak dikenal/kosong (state lama nyangkut) -> Chat. */
    public static String normalizeCategory(String category) {
        if (category != null) {
            for (String c : COMPOSER_CATEGORIES) {
                if (c.equals(category)) return c;
            }
        }
        return CHAT;
    }

    /** Kunci prefs pilihan model per kategori (Cloud/Local). */
    public static String categorySourceKey(String category) {
        return "cat_source_" + (category == null ? "Chat" : category);
    }

    /** Pilihan bawaan per kategori sebelum user memilih sendiri. */
    public static String defaultCategorySource(String category) {
        if ("Text to Speech".equals(category)) return "local:device";
        if ("Text to Video".equals(category)) return "cloud:fal";
        return "cloud:";
    }

    /** Heuristik nama model vision cloud (untuk Image/Video to Text). */
    public static boolean isVisionModel(String model) {
        if (model == null) return false;
        String m = model.toLowerCase(java.util.Locale.US);
        return m.contains("vision") || m.contains("gpt-4o")
                || m.contains("gpt-5") || m.contains("gemini")
                || m.contains("claude") || m.contains("-vl")
                || m.contains("vl-") || m.contains("llava")
                || m.contains("moondream") || m.contains("pixtral")
                || m.contains("qwen2.5-vl") || m.contains("qwen2-vl")
                || m.contains("internvl") || m.contains("minicpm-v")
                || m.contains("minicpm-o") || m.contains("omni");
    }

    public static boolean isLocalSource(String source) {
        return source != null && source.startsWith("local:");
    }

    public static int clampPercent(int percent) {
        return Math.max(50, Math.min(200, percent));
    }

    public static float percentToRate(int percent) {
        return clampPercent(percent) / 100f;
    }

    /**
     * Bersihkan markdown/tanda baca dekoratif agar TTS tidak membaca
     * "bintang bintang" dsb. Isi kata dipertahankan.
     */
    public static String cleanForSpeech(String text) {
        if (text == null) return "";
        String t = text;
        // Blok kode: jangan dibacakan baris per baris.
        t = t.replaceAll("(?s)```.*?```", " ");
        // Tautan markdown [teks](url) -> teks; URL polos dibuang.
        t = t.replaceAll("\\[([^\\]]+)\\]\\([^)]*\\)", "$1");
        t = t.replaceAll("https?://\\S+", " ");
        // Penanda markdown di awal baris dan penekanan.
        t = t.replaceAll("(?m)^\\s{0,3}#{1,6}\\s+", "");
        t = t.replaceAll("(?m)^\\s*>\\s?", "");
        t = t.replaceAll("(?m)^\\s*[-*+]\\s+", "");
        t = t.replace("**", "").replace("__", "")
                .replace("`", "").replace("*", "").replace("#", "");
        t = t.replaceAll("[ \\t]+", " ");
        t = t.replaceAll("\\n{3,}", "\n\n");
        return t.trim();
    }

    /** Potong teks ucapan jadi potongan <= maxChars di batas kalimat/kata. */
    public static List<String> speechChunks(String text, int maxChars) {
        List<String> out = new ArrayList<>();
        String t = text == null ? "" : text.trim();
        int max = Math.max(100, maxChars);
        while (t.length() > max) {
            int cut = -1;
            for (int i = Math.min(max, t.length() - 1); i > max / 2; i--) {
                char ch = t.charAt(i);
                if (ch == '.' || ch == '!' || ch == '?' || ch == '\n') {
                    cut = i + 1;
                    break;
                }
            }
            if (cut < 0) {
                cut = t.lastIndexOf(' ', max);
                if (cut <= 0) cut = max;
            }
            String part = t.substring(0, cut).trim();
            if (!part.isEmpty()) out.add(part);
            t = t.substring(cut).trim();
        }
        if (!t.isEmpty()) out.add(t);
        return out;
    }

    /** Jumlah frame Video to Text menurut durasi (hemat biaya vision). */
    public static int frameCount(long durationMs) {
        if (durationMs <= 0) return 4;
        if (durationMs <= 8_000) return 4;
        if (durationMs <= 60_000) return 6;
        return 8;
    }

    /**
     * Timestamp frame tersebar merata, menghindari frame hitam persis
     * di awal/akhir video (5%..95% durasi).
     */
    public static long[] frameTimestampsMs(long durationMs) {
        int n = frameCount(durationMs);
        long[] out = new long[n];
        if (durationMs <= 0) {
            for (int i = 0; i < n; i++) out[i] = i * 1000L;
            return out;
        }
        long start = Math.max(0, durationMs / 20);
        long end = Math.max(start, durationMs - durationMs / 20);
        for (int i = 0; i < n; i++) {
            out[i] = n == 1 ? start
                    : start + (end - start) * i / (n - 1);
        }
        return out;
    }

    /**
     * Nama bahasa manusiawi untuk daftar suara TTS perangkat.
     * Nama teknis mesin (mis. id-id-x-dfz-local) tidak ditampilkan
     * sebagai nama utama; cukup kecil di info.
     */
    public static String languageDisplayName(String language) {
        if (language == null || language.isEmpty()) return "Suara";
        String lang = language.toLowerCase(java.util.Locale.US);
        if (lang.startsWith("id") || lang.startsWith("in")) return "Indonesia";
        if (lang.startsWith("en")) return "English";
        if (lang.startsWith("ms")) return "Melayu";
        if (lang.startsWith("ja")) return "Jepang";
        if (lang.startsWith("ko")) return "Korea";
        if (lang.startsWith("zh")) return "Mandarin";
        if (lang.startsWith("ar")) return "Arab";
        if (lang.startsWith("hi")) return "Hindi";
        if (lang.startsWith("es")) return "Spanyol";
        if (lang.startsWith("fr")) return "Prancis";
        if (lang.startsWith("de")) return "Jerman";
        if (lang.startsWith("pt")) return "Portugis";
        if (lang.startsWith("ru")) return "Rusia";
        String name = new java.util.Locale(lang)
                .getDisplayLanguage(new java.util.Locale("id"));
        if (name == null || name.isEmpty() || name.equals(lang)) {
            return lang.toUpperCase(java.util.Locale.US);
        }
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    /**
     * Nama tampil suara perangkat: "Indonesia — Suara 1",
     * "English — Suara 2". Nomor urut per bahasa (1-based), stabil
     * mengikuti urutan nama teknis yang sudah disortir pemanggil.
     */
    public static String voiceDisplayName(String language, int indexInLanguage) {
        return languageDisplayName(language) + " — Suara "
                + Math.max(1, indexInLanguage);
    }

    /** Kalimat sample TTS persis permintaan user, semua suara. */
    public static String sampleTextForLanguage(String language) {
        return "hai aku ai agent mu siap melayani";
    }
}
