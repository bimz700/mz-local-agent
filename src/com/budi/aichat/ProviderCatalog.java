package com.budi.aichat;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Preset provider per kemampuan kategori. Satu provider bisa melayani
 * beberapa kategori (mis. Gemini: Chat/TTS/Video/Gambar/Vision), dan
 * pemilih Cloud satu kategori hanya menampilkan provider yang memang
 * mampu kategori itu. Nama provider tetap bebas diedit user; "kind"
 * menentukan jalur API-nya, bukan namanya.
 *
 * Catatan kuota ditulis jujur dan ringkas: tidak ada klaim gratis
 * tanpa batas. Angka kuota bisa berubah oleh provider; teks di sini
 * adalah status umum saat preset dibuat, bukan janji.
 */
public final class ProviderCatalog {
    private ProviderCatalog() {}

    // Bit kemampuan per kategori composer.
    public static final int CAP_CHAT = 1;
    public static final int CAP_TTS = 2;
    public static final int CAP_T2V = 4;
    public static final int CAP_T2I = 8;
    public static final int CAP_I2I = 16;
    public static final int CAP_I2T = 32;
    public static final int CAP_V2T = 64;
    public static final int CAP_VISION = CAP_I2T | CAP_V2T;
    public static final int CAP_ALL = CAP_CHAT | CAP_TTS | CAP_T2V
            | CAP_T2I | CAP_I2I | CAP_VISION;

    public static final String[] CATEGORIES = {
            "Chat", "Text to Speech", "Text to Video", "Text to Image",
            "Image to Image", "Image to Text", "Video to Text"};

    public static int capabilityFor(String category) {
        if ("Chat".equals(category)) return CAP_CHAT;
        if ("Text to Speech".equals(category)) return CAP_TTS;
        if ("Text to Video".equals(category)) return CAP_T2V;
        if ("Text to Image".equals(category)) return CAP_T2I;
        if ("Image to Image".equals(category)) return CAP_I2I;
        if ("Image to Text".equals(category)) return CAP_I2T;
        if ("Video to Text".equals(category)) return CAP_V2T;
        return 0;
    }

    /** Label ringkas kemampuan, mis. "Chat · TTS · Video". */
    public static String capabilityLabel(int caps) {
        StringBuilder sb = new StringBuilder();
        if ((caps & CAP_CHAT) != 0) append(sb, "Chat");
        if ((caps & CAP_TTS) != 0) append(sb, "TTS");
        if ((caps & CAP_T2V) != 0) append(sb, "Video");
        if ((caps & CAP_T2I) != 0) append(sb, "Gambar");
        if ((caps & CAP_I2I) != 0) append(sb, "Edit gambar");
        if ((caps & CAP_VISION) != 0) append(sb, "Vision");
        return sb.length() == 0 ? "Belum ada kategori" : sb.toString();
    }

    private static void append(StringBuilder sb, String s) {
        if (sb.length() > 0) sb.append(" · ");
        sb.append(s);
    }

    public static final class Preset {
        public final String kind;
        public final String name;
        public final String base;
        public final String model; // model Chat / utama
        public final boolean needsKey;
        public final int caps;
        public final String quota;
        public final String keyHint;
        public final String voice; // suara TTS bawaan, "" bila bukan TTS
        private final Map<String, String> models;

        Preset(String kind, String name, String base, String model,
               boolean needsKey, int caps, String quota, String keyHint,
               String voice, String[][] categoryModels) {
            this.kind = kind;
            this.name = name;
            this.base = base;
            this.model = model;
            this.needsKey = needsKey;
            this.caps = caps;
            this.quota = quota;
            this.keyHint = keyHint;
            this.voice = voice == null ? "" : voice;
            this.models = new LinkedHashMap<>();
            if (categoryModels != null) {
                for (String[] pair : categoryModels) {
                    if (pair.length == 2) models.put(pair[0], pair[1]);
                }
            }
        }

        public String defaultModel(String category) {
            String m = models.get(category);
            if (m != null && !m.isEmpty()) return m;
            if ("Image to Text".equals(category)
                    || "Video to Text".equals(category)) {
                m = models.get("Image to Text");
                if (m != null && !m.isEmpty()) return m;
            }
            return model;
        }

        public Map<String, String> defaultModels() {
            return new LinkedHashMap<>(models);
        }
    }

    private static String[][] models(String... pairs) {
        String[][] out = new String[pairs.length / 2][2];
        for (int i = 0; i < out.length; i++) {
            out[i][0] = pairs[i * 2];
            out[i][1] = pairs[i * 2 + 1];
        }
        return out;
    }

    /**
     * Urutan preset di menu Tambah provider. Indeks legacy preset lama
     * (0..7) dipertahankan di ProviderStore.PRESET_*; daftar ini urutan
     * tampil saja.
     */
    public static final Preset[] PRESETS = {
            new Preset("openrouter", "OpenRouter",
                    "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
                    true, CAP_CHAT | CAP_T2I | CAP_I2I | CAP_VISION,
                    "Saldo prabayar; model bertanda :free terbatas rate limit, bukan gratis tanpa batas.",
                    "sk-or-…", "",
                    models("Text to Image", "google/gemini-2.5-flash-image",
                            "Image to Image", "google/gemini-2.5-flash-image",
                            "Image to Text", "openai/gpt-4o-mini",
                            "Video to Text", "openai/gpt-4o-mini")),
            new Preset("gemini", "Google Gemini / AI Studio",
                    "https://generativelanguage.googleapis.com/v1beta/openai",
                    "gemini-2.5-flash", true, CAP_ALL,
                    "Chat/TTS/gambar ada free tier terbatas (rate limit harian); video Omni/Veo berbayar, tidak ada free tier video.",
                    "AIza… (API key AI Studio)", "Kore",
                    models("Text to Speech", "gemini-3.1-flash-tts-preview",
                            "Text to Video", "gemini-omni-1.2-flash",
                            "Text to Image", "gemini-2.5-flash-image",
                            "Image to Image", "gemini-2.5-flash-image",
                            "Image to Text", "gemini-2.5-flash",
                            "Video to Text", "gemini-2.5-flash")),
            new Preset("claude", "Claude (Anthropic)",
                    "https://api.anthropic.com/v1", "claude-sonnet-4-5",
                    true, CAP_CHAT | CAP_VISION,
                    "Berbayar per token; tidak ada free tier API.",
                    "sk-ant-…", "",
                    models("Image to Text", "claude-sonnet-4-5",
                            "Video to Text", "claude-sonnet-4-5")),
            new Preset("openai", "ChatGPT (OpenAI)", "https://api.openai.com/v1",
                    "gpt-4o-mini", true,
                    CAP_CHAT | CAP_TTS | CAP_T2I | CAP_I2I | CAP_VISION,
                    "Berbayar per pemakaian; tidak ada free tier API.",
                    "sk-…", "alloy",
                    models("Text to Speech", "gpt-4o-mini-tts",
                            "Text to Image", "gpt-image-1",
                            "Image to Image", "gpt-image-1",
                            "Image to Text", "gpt-4o-mini",
                            "Video to Text", "gpt-4o-mini")),
            new Preset("elevenlabs", "ElevenLabs — Terbaik (cloud)",
                    "https://api.elevenlabs.io/v1", "eleven_multilingual_v2",
                    true, CAP_TTS,
                    "Kualitas suara cloud terbaik (termasuk Bahasa Indonesia). API key milikmu; free plan kuota karakter bulanan kecil, selebihnya berbayar per karakter.",
                    "API key ElevenLabs", "JBFqnCBsd6RMkjVDRZzb",
                    models("Text to Speech", "eleven_multilingual_v2")),
            new Preset("huggingface", "Hugging Face",
                    "https://router.huggingface.co/v1", "Qwen/Qwen2.5-72B-Instruct",
                    true, CAP_ALL,
                    "Akun gratis tidak dapat kredit Inference Providers bulanan; perlu beli kredit atau PRO (kredit kecil/bulan).",
                    "hf_… (izin Inference Providers)", "af_heart",
                    models("Text to Speech", "hexgrad/Kokoro-82M",
                            "Text to Video", "fal-ai/wan/v2.2-5b/text-to-video",
                            "Text to Image", "fal-ai/flux/schnell",
                            "Image to Image", "fal-ai/flux/dev/image-to-image",
                            "Image to Text", "Qwen/Qwen2.5-VL-72B-Instruct",
                            "Video to Text", "Qwen/Qwen2.5-VL-72B-Instruct")),
            new Preset("fal", "fal.ai", "https://queue.fal.run",
                    "fal-ai/kling-video/v2.5-turbo/pro/text-to-video",
                    true, CAP_T2V | CAP_T2I | CAP_I2I,
                    "Saldo prabayar per generate; promo gratis di web bukan free tier API.",
                    "key_id:key_secret", "",
                    models("Text to Video",
                            "fal-ai/kling-video/v2.5-turbo/pro/text-to-video",
                            "Text to Image", "fal-ai/flux/schnell",
                            "Image to Image", "fal-ai/flux/dev/image-to-image")),
            new Preset("replicate", "Replicate", "https://api.replicate.com/v1",
                    "minimax/video-01", true, CAP_T2V | CAP_T2I | CAP_I2I,
                    "Berbayar per run; sebagian model ada free test run terbatas, bukan gratis tanpa batas.",
                    "r8_…", "",
                    models("Text to Video", "minimax/video-01",
                            "Text to Image", "black-forest-labs/flux-schnell",
                            "Image to Image", "black-forest-labs/flux-kontext-pro")),
            new Preset("stability", "Stability AI", "https://api.stability.ai",
                    "sd3.5-medium", true, CAP_T2I | CAP_I2I,
                    "Kredit prabayar; akun baru biasanya dapat kredit awal kecil, lalu berbayar.",
                    "sk-…", "",
                    models("Text to Image", "sd3.5-medium",
                            "Image to Image", "sd3.5-medium")),
            new Preset("together", "Together", "https://api.together.xyz/v1",
                    "meta-llama/Llama-3.3-70B-Instruct-Turbo", true,
                    CAP_CHAT | CAP_T2I | CAP_I2I | CAP_VISION,
                    "Berbayar per pemakaian; model FLUX.1-schnell-Free terbatas rate limit.",
                    "API key Together", "",
                    models("Text to Image", "black-forest-labs/FLUX.1-schnell-Free",
                            "Image to Image", "black-forest-labs/FLUX.1-kontext-pro",
                            "Image to Text", "meta-llama/Llama-3.2-90B-Vision-Instruct-Turbo",
                            "Video to Text", "meta-llama/Llama-3.2-90B-Vision-Instruct-Turbo")),
            new Preset("groq", "Groq", "https://api.groq.com/openai/v1",
                    "llama-3.3-70b-versatile", true, CAP_CHAT,
                    "Ada free tier rate-limit untuk chat; selebihnya berbayar.",
                    "gsk_…", "", null),
            new Preset("deepseek", "DeepSeek", "https://api.deepseek.com/v1",
                    "deepseek-chat", true, CAP_CHAT,
                    "Saldo prabayar per token.",
                    "sk-…", "", null),
            new Preset("grok", "Grok (xAI)", "https://api.x.ai/v1",
                    "grok-4.3", true, CAP_CHAT | CAP_VISION,
                    "Berbayar per token dari saldo xAI milikmu; langganan Grok/X tidak otomatis jadi kredit API.",
                    "xai-…", "",
                    models("Image to Text", "grok-4.3",
                            "Video to Text", "grok-4.3")),
            new Preset("qwen", "Qwen (Alibaba)",
                    "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
                    "qwen-plus", true, CAP_CHAT | CAP_VISION,
                    "Berbayar per token; API key dan Base URL harus satu region/workspace Alibaba Cloud Model Studio.",
                    "sk-… (DashScope)", "",
                    models("Image to Text", "qwen-vl-plus",
                            "Video to Text", "qwen-vl-plus")),
            new Preset("llama", "Llama (Meta)",
                    "https://api.llama.com/compat/v1",
                    "Llama-4-Scout-17B-16E-Instruct-FP8", true,
                    CAP_CHAT | CAP_VISION,
                    "Akses API Meta Llama mengikuti akun/region; kuota dan harga mengikuti dashboard Meta.",
                    "API key Meta Llama", "",
                    models("Image to Text", "Llama-4-Scout-17B-16E-Instruct-FP8",
                            "Video to Text", "Llama-4-Scout-17B-16E-Instruct-FP8")),
            new Preset("mistral", "Mistral", "https://api.mistral.ai/v1",
                    "mistral-small-latest", true, CAP_CHAT | CAP_VISION,
                    "Ada plan gratis terbatas rate limit; selebihnya berbayar per token.",
                    "API key Mistral", "",
                    models("Image to Text", "mistral-small-latest",
                            "Video to Text", "mistral-small-latest")),
            new Preset("cohere", "Cohere",
                    "https://api.cohere.ai/compatibility/v1",
                    "command-a-03-2025", true, CAP_CHAT,
                    "Trial key terbatas untuk evaluasi; production key berbayar per pemakaian.",
                    "API key Cohere", "", null),
            new Preset("perplexity", "Perplexity", "https://api.perplexity.ai",
                    "sonar", true, CAP_CHAT,
                    "Berbayar per token + biaya pencarian; langganan Perplexity tidak otomatis jadi kredit API.",
                    "pplx-…", "", null),
            new Preset("ollama", "Ollama (LAN)", "http://192.168.1.10:11434/v1",
                    "llama3.2", false, CAP_CHAT | CAP_VISION,
                    "Server sendiri di LAN; gratis, tergantung model yang diunduh di PC (vision butuh model vision).",
                    "tanpa key (opsional)", "",
                    models("Image to Text", "llava",
                            "Video to Text", "llava")),
            new Preset("lmstudio", "LM Studio (LAN)", "http://192.168.1.10:1234/v1",
                    "", false, CAP_CHAT | CAP_VISION,
                    "Server sendiri di LAN; gratis, tergantung model yang dimuat (vision butuh model vision).",
                    "tanpa key (opsional)", "",
                    models("Image to Text", "", "Video to Text", "")),
            new Preset("custom", "Custom (OpenAI-compatible)", "", "",
                    false, CAP_CHAT | CAP_VISION,
                    "Tergantung server-nya; centang kategori lain di edit provider bila server mendukung.",
                    "API key server (bila ada)", "", null),
    };

    public static Preset byKind(String kind) {
        if (kind == null) return null;
        for (Preset p : PRESETS) if (p.kind.equals(kind)) return p;
        return null;
    }

    /** Tebak kind provider lama dari preset/base/nama (migrasi). */
    public static String inferKind(int preset, String base, String name) {
        String b = base == null ? "" : base.toLowerCase(Locale.US);
        String n = name == null ? "" : name.toLowerCase(Locale.US);
        if (b.contains("openrouter.ai")) return "openrouter";
        if (b.contains("generativelanguage.googleapis.com")
                || b.contains("aiplatform.googleapis.com")) return "gemini";
        if (b.contains("anthropic.com")) return "claude";
        if (b.contains("elevenlabs.io")) return "elevenlabs";
        if (b.contains("huggingface.co")) return "huggingface";
        if (b.contains("fal.run") || b.contains("fal.ai")) return "fal";
        if (b.contains("replicate.com")) return "replicate";
        if (b.contains("stability.ai")) return "stability";
        if (b.contains("api.openai.com")) return "openai";
        if (b.contains("groq.com")) return "groq";
        if (b.contains("deepseek.com")) return "deepseek";
        if (b.contains("together.")) return "together";
        if (b.contains("api.x.ai")) return "grok";
        if (b.contains("dashscope") || b.contains("maas.aliyuncs.com")) return "qwen";
        if (b.contains("api.llama.com")) return "llama";
        if (b.contains("mistral.ai")) return "mistral";
        if (b.contains("cohere.")) return "cohere";
        if (b.contains("perplexity.ai")) return "perplexity";
        if (b.contains(":11434")) return "ollama";
        if (b.contains(":1234")) return "lmstudio";
        switch (preset) {
            case 0: return "openrouter";
            case 1: return "openai";
            case 2: return "groq";
            case 3: return "deepseek";
            case 4: return "together";
            case 5: return "ollama";
            case 6: return "lmstudio";
            case 7: return "custom";
            default: break;
        }
        if (n.contains("claude") || n.contains("anthropic")) return "claude";
        if (n.contains("gemini") || n.contains("google")) return "gemini";
        return "custom";
    }

    public static int defaultCaps(String kind) {
        Preset p = byKind(kind);
        return p == null ? CAP_CHAT | CAP_VISION : p.caps;
    }

    public static String quotaNote(String kind) {
        Preset p = byKind(kind);
        return p == null ? "" : p.quota;
    }
}
