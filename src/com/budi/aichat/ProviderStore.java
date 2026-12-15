package com.budi.aichat;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Daftar provider cloud/LAN yang bebas ditambah/edit/hapus user.
 *
 * Satu entri = nama bebas + Base URL + model default. API key TIDAK
 * pernah masuk JSON daftar ini: key disimpan terpisah per provider
 * ("provider_key_<id>") terenkripsi CryptoStore (Android Keystore),
 * sama seperti sebelumnya, dan tidak ikut backup. Daftar provider
 * (tanpa key) ikut backup lewat whitelist AppState.
 *
 * Migrasi dari pengaturan lama (preset + base_i/model_i/apikey_i):
 * tiap preset yang pernah disimpan user (atau preset aktif) menjadi
 * satu entri provider, key terenkripsinya disalin apa adanya, dan
 * preset aktif menjadi provider aktif. Prefs lama tidak dihapus dan
 * tetap disinkronkan untuk entri ber-preset, jadi downgrade/backup
 * lama tetap membaca nilai yang sama.
 */
public final class ProviderStore {
    public static final String PREF_LIST = "providers_json";
    public static final String PREF_ACTIVE = "provider_active_id";
    private static final String KEY_PREFIX = "provider_key_";

    // Preset bawaan: ditambah sekali klik dari menu Provider.
    public static final String[] PRESET_NAMES = {
            "OpenRouter", "ChatGPT (OpenAI)", "Groq", "DeepSeek", "Together",
            "Ollama", "LM Studio", "Custom",
            "Claude (Anthropic)", "Google Gemini / AI Studio", "ElevenLabs",
            "Hugging Face", "fal.ai", "Replicate", "Stability AI",
            "Grok (xAI)", "Qwen (Alibaba)", "Llama (Meta)", "Mistral",
            "Cohere", "Perplexity"
    };
    /** Kind preset per indeks legacy (sejajar PRESET_NAMES). */
    public static final String[] PRESET_KINDS = {
            "openrouter", "openai", "groq", "deepseek", "together",
            "ollama", "lmstudio", "custom",
            "claude", "gemini", "elevenlabs", "huggingface", "fal",
            "replicate", "stability", "grok", "qwen", "llama", "mistral",
            "cohere", "perplexity"
    };
    public static final String[] PRESET_BASE = {
            "https://openrouter.ai/api/v1",
            "https://api.openai.com/v1",
            "https://api.groq.com/openai/v1",
            "https://api.deepseek.com/v1",
            "https://api.together.xyz/v1",
            "http://192.168.1.10:11434/v1",
            "http://192.168.1.10:1234/v1",
            "",
            "https://api.anthropic.com/v1",
            "https://generativelanguage.googleapis.com/v1beta/openai",
            "https://api.elevenlabs.io/v1",
            "https://router.huggingface.co/v1",
            "https://queue.fal.run",
            "https://api.replicate.com/v1",
            "https://api.stability.ai",
            "https://api.x.ai/v1",
            "https://dashscope-intl.aliyuncs.com/compatible-mode/v1",
            "https://api.llama.com/compat/v1",
            "https://api.mistral.ai/v1",
            "https://api.cohere.ai/compatibility/v1",
            "https://api.perplexity.ai"
    };
    public static final String[] PRESET_MODEL = {
            "openai/gpt-4o-mini", "gpt-4o-mini", "llama-3.3-70b-versatile",
            "deepseek-chat", "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "llama3.2", "", "",
            "claude-sonnet-4-5", "gemini-2.5-flash",
            "eleven_multilingual_v2", "Qwen/Qwen2.5-72B-Instruct",
            "fal-ai/kling-video/v2.5-turbo/pro/text-to-video",
            "minimax/video-01", "sd3.5-medium",
            "grok-4.3", "qwen-plus",
            "Llama-4-Scout-17B-16E-Instruct-FP8", "mistral-small-latest",
            "command-a-03-2025", "sonar"
    };
    public static final boolean[] PRESET_NEEDS_KEY = {
            true, true, true, true, true, false, false, false,
            true, true, true, true, true, true, true,
            true, true, true, true, true, true
    };

    public static final class Provider {
        public String id;
        public String name;
        public String base;
        public String model;
        /** Indeks preset asal, -1 bila custom murni. */
        public int preset;
        /** Jalur API: openrouter/gemini/claude/elevenlabs/fal/dst. */
        public String kind;
        /** Bit kemampuan kategori (ProviderCatalog.CAP_*). */
        public int caps;
        /** Model/endpoint per kategori (nama kategori -> model). */
        public final Map<String, String> categoryModels =
                new LinkedHashMap<>();
        /** Suara TTS cloud (voice id/nama), "" bila tidak dipakai. */
        public String voice = "";

        public Provider(String id, String name, String base, String model, int preset) {
            this.id = id;
            this.name = name == null ? "" : name;
            this.base = base == null ? "" : base;
            this.model = model == null ? "" : model;
            this.preset = preset;
            this.kind = ProviderCatalog.inferKind(preset, this.base, this.name);
            this.caps = ProviderCatalog.defaultCaps(this.kind);
            ProviderCatalog.Preset def = ProviderCatalog.byKind(this.kind);
            if (def != null) {
                categoryModels.putAll(def.defaultModels());
                voice = def.voice;
            }
        }

        public Provider copy() {
            Provider p = new Provider(id, name, base, model, preset);
            p.kind = kind;
            p.caps = caps;
            p.categoryModels.clear();
            p.categoryModels.putAll(categoryModels);
            p.voice = voice;
            return p;
        }

        public boolean can(String category) {
            int cap = ProviderCatalog.capabilityFor(category);
            return cap != 0 && (caps & cap) != 0;
        }

        /** Model/endpoint untuk kategori ini (fallback model utama). */
        public String modelFor(String category) {
            String m = categoryModels.get(category);
            if (m != null && !m.trim().isEmpty()) return m.trim();
            if ("Image to Text".equals(category)
                    || "Video to Text".equals(category)) {
                m = categoryModels.get("Image to Text");
                if (m != null && !m.trim().isEmpty()) return m.trim();
            }
            ProviderCatalog.Preset def = ProviderCatalog.byKind(kind);
            if (def != null && !"Chat".equals(category)) {
                String d = def.defaultModel(category);
                if (d != null && !d.isEmpty()
                        && (model.isEmpty() || !can("Chat"))) return d;
            }
            return model == null ? "" : model.trim();
        }

        /** Key wajib hanya untuk provider cloud yang membutuhkannya. */
        public boolean needsKey() {
            ProviderCatalog.Preset def = ProviderCatalog.byKind(kind);
            if (def != null) return def.needsKey;
            return preset >= 0 && preset < PRESET_NEEDS_KEY.length
                    && PRESET_NEEDS_KEY[preset];
        }

        public boolean isOpenRouter() {
            return "openrouter".equals(kind) || preset == 0
                    || base.toLowerCase(Locale.US).contains("openrouter.ai");
        }
    }

    private ProviderStore() {}

    public static Provider fromPreset(int preset) {
        int p = Math.max(0, Math.min(PRESET_NAMES.length - 1, preset));
        Provider prov = new Provider(newId(), PRESET_NAMES[p],
                PRESET_BASE[p], PRESET_MODEL[p], p);
        prov.kind = PRESET_KINDS[p];
        prov.caps = ProviderCatalog.defaultCaps(prov.kind);
        ProviderCatalog.Preset def = ProviderCatalog.byKind(prov.kind);
        if (def != null) {
            prov.categoryModels.clear();
            prov.categoryModels.putAll(def.defaultModels());
            prov.voice = def.voice;
        }
        return prov;
    }

    public static Provider fromKind(String kind) {
        for (int i = 0; i < PRESET_KINDS.length; i++) {
            if (PRESET_KINDS[i].equals(kind)) return fromPreset(i);
        }
        return fromPreset(7);
    }

    public static String newId() {
        return "p" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }

    // ---------- JSON (tanpa API key) ----------
    public static String toJson(List<Provider> list) {
        JSONArray arr = new JSONArray();
        for (Provider p : list) {
            try {
                JSONObject models = new JSONObject();
                for (Map.Entry<String, String> e
                        : p.categoryModels.entrySet()) {
                    if (e.getValue() != null && !e.getValue().isEmpty()) {
                        models.put(e.getKey(), e.getValue());
                    }
                }
                arr.put(new JSONObject()
                        .put("id", p.id)
                        .put("name", p.name)
                        .put("base", p.base)
                        .put("model", p.model)
                        .put("preset", p.preset)
                        .put("kind", p.kind == null ? "custom" : p.kind)
                        .put("caps", p.caps)
                        .put("models", models)
                        .put("voice", p.voice == null ? "" : p.voice));
            } catch (Exception ignored) {}
        }
        return arr.toString();
    }

    public static List<Provider> fromJson(String json) {
        List<Provider> out = new ArrayList<>();
        if (json == null || json.trim().isEmpty()) return out;
        try {
            JSONArray arr = new JSONArray(json);
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (id.isEmpty()) id = newId();
                Provider prov = new Provider(id,
                        o.optString("name", "Provider"),
                        o.optString("base", ""), o.optString("model", ""),
                        o.optInt("preset", -1));
                String kind = o.optString("kind", "");
                if (!kind.isEmpty()) prov.kind = kind;
                if (o.has("caps")) prov.caps = o.optInt("caps", prov.caps);
                JSONObject models = o.optJSONObject("models");
                if (models != null) {
                    JSONArray names = models.names();
                    if (names != null) {
                        for (int j = 0; j < names.length(); j++) {
                            String k = names.optString(j, "");
                            String v = models.optString(k, "");
                            if (!k.isEmpty() && !v.isEmpty()) {
                                prov.categoryModels.put(k, v);
                            }
                        }
                    }
                }
                String voice = o.optString("voice", "");
                if (!voice.isEmpty()) prov.voice = voice;
                out.add(prov);
            }
        } catch (Exception ignored) {}
        return out;
    }

    public static Provider find(List<Provider> list, String id) {
        if (list == null || id == null) return null;
        for (Provider p : list) if (id.equals(p.id)) return p;
        return null;
    }

    public static Provider findOpenRouter(List<Provider> list) {
        if (list == null) return null;
        for (Provider p : list) if (p.isOpenRouter()) return p;
        return null;
    }

    public static Provider findByKind(List<Provider> list, String kind) {
        if (list == null || kind == null) return null;
        for (Provider p : list) if (kind.equals(p.kind)) return p;
        return null;
    }

    /**
     * Bangun daftar provider dari pengaturan lama. bases/models[i] null
     * berarti preset i tidak pernah disimpan user. Entri dibuat untuk
     * preset yang pernah disimpan + preset aktif; instalasi baru
     * (tidak ada yang tersimpan) mendapat satu OpenRouter bawaan.
     * Id deterministik "preset-i" agar migrasi ulang tidak menggandakan.
     */
    public static List<Provider> migrate(String[] bases, String[] models,
                                         boolean[] hasKey, int activePreset) {
        List<Provider> out = new ArrayList<>();
        int legacy = Math.min(8, PRESET_NAMES.length);
        int active = Math.max(0, Math.min(legacy - 1, activePreset));
        boolean anyStored = false;
        for (int i = 0; i < legacy; i++) {
            boolean stored = (bases != null && i < bases.length && bases[i] != null)
                    || (models != null && i < models.length && models[i] != null)
                    || (hasKey != null && i < hasKey.length && hasKey[i]);
            if (stored) anyStored = true;
            if (!stored && i != active) continue;
            String base = bases != null && i < bases.length && bases[i] != null
                    ? bases[i] : PRESET_BASE[i];
            String model = models != null && i < models.length && models[i] != null
                    ? models[i] : PRESET_MODEL[i];
            out.add(new Provider("preset-" + i, PRESET_NAMES[i], base, model, i));
        }
        if (!anyStored && out.isEmpty()) {
            out.add(new Provider("preset-0", PRESET_NAMES[0],
                    PRESET_BASE[0], PRESET_MODEL[0], 0));
        }
        return out;
    }

    // ---------- prefs ----------
    /**
     * Muat daftar provider; migrasi sekali dari prefs lama bila daftar
     * belum ada (termasuk menyalin key terenkripsi per preset).
     */
    public static List<Provider> load(Context ctx) {
        SharedPreferences prefs = AppState.prefs(ctx);
        if (prefs.contains(PREF_LIST)) {
            List<Provider> list = fromJson(prefs.getString(PREF_LIST, "[]"));
            migrateLegacyMedia(ctx, list);
            return list;
        }
        int n = Math.min(8, PRESET_NAMES.length);
        String[] bases = new String[n];
        String[] models = new String[n];
        boolean[] hasKey = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (prefs.contains("base_" + i)) bases[i] = prefs.getString("base_" + i, "");
            if (prefs.contains("model_" + i)) models[i] = prefs.getString("model_" + i, "");
            String k = prefs.getString("apikey_" + i, "");
            hasKey[i] = k != null && !k.isEmpty();
        }
        int activePreset = prefs.getInt("preset", 0);
        List<Provider> list = migrate(bases, models, hasKey, activePreset);
        SharedPreferences.Editor e = prefs.edit();
        for (Provider p : list) {
            if (p.preset >= 0) {
                String enc = prefs.getString("apikey_" + p.preset, "");
                if (enc != null && !enc.isEmpty()) {
                    e.putString(KEY_PREFIX + p.id, enc);
                } else {
                    e.remove(KEY_PREFIX + p.id);
                }
            }
        }
        Provider active = find(list, "preset-" + activePreset);
        if (active == null && !list.isEmpty()) active = list.get(0);
        e.putString(PREF_LIST, toJson(list));
        if (active != null) e.putString(PREF_ACTIVE, active.id);
        e.apply();
        migrateLegacyMedia(ctx, list);
        return list;
    }

    /**
     * Migrasi pengaturan media lama ke daftar provider: key/endpoint
     * fal.ai lama menjadi provider fal.ai (key terenkripsi disalin,
     * tidak pernah masuk backup), model gambar OpenRouter lama masuk
     * model per kategori provider OpenRouter. Idempoten.
     */
    public static void migrateLegacyMedia(Context ctx, List<Provider> list) {
        if (ctx == null || list == null) return;
        SharedPreferences prefs = AppState.prefs(ctx);
        boolean changed = false;
        String falEnc = prefs.getString("fal_apikey", "");
        boolean hasFalKey = falEnc != null && !falEnc.isEmpty();
        Provider fal = findByKind(list, "fal");
        if (fal == null && hasFalKey) {
            fal = fromKind("fal");
            fal.id = "preset-fal";
            String endpoint = prefs.getString("media_fal_endpoint", "");
            if (!endpoint.trim().isEmpty()) {
                fal.categoryModels.put("Text to Video", endpoint.trim());
                fal.model = endpoint.trim();
            }
            list.add(fal);
            prefs.edit().putString(KEY_PREFIX + fal.id, falEnc).apply();
            changed = true;
        }
        if (fal != null) {
            // Pilihan lama "cloud:fal" diarahkan ke provider fal.
            String key = CategoryLogic.categorySourceKey("Text to Video");
            if ("cloud:fal".equals(prefs.getString(key, ""))) {
                prefs.edit().putString(key, "cloud:" + fal.id).apply();
            }
            // Key provider fal yang masih kosong diisi dari key lama.
            String existing = prefs.getString(KEY_PREFIX + fal.id, "");
            if ((existing == null || existing.isEmpty()) && hasFalKey) {
                prefs.edit().putString(KEY_PREFIX + fal.id, falEnc).apply();
            }
        }
        Provider or = findOpenRouter(list);
        String imageModel = prefs.getString("media_image_model", "");
        if (or != null && !imageModel.trim().isEmpty()
                && !or.categoryModels.containsKey("Text to Image")) {
            or.categoryModels.put("Text to Image", imageModel.trim());
            or.categoryModels.put("Image to Image", imageModel.trim());
            changed = true;
        }
        if (changed) save(ctx, list, activeId(ctx));
    }

    public static void save(Context ctx, List<Provider> list, String activeId) {
        SharedPreferences.Editor e = AppState.prefs(ctx).edit();
        e.putString(PREF_LIST, toJson(list));
        if (activeId != null) e.putString(PREF_ACTIVE, activeId);
        else e.remove(PREF_ACTIVE);
        // Sinkronkan prefs lama untuk entri ber-preset (kompatibilitas
        // backup lama / downgrade). Key lama disinkronkan di setKey().
        Provider active = find(list, activeId);
        if (active != null && active.preset >= 0 && active.preset < 8) {
            e.putInt("preset", active.preset);
        }
        for (Provider p : list) {
            if (p.preset >= 0 && p.preset < 8) {
                e.putString("base_" + p.preset, p.base);
                e.putString("model_" + p.preset, p.model);
            }
        }
        e.apply();
    }

    public static String activeId(Context ctx) {
        return AppState.prefs(ctx).getString(PREF_ACTIVE, null);
    }

    /** API key provider (terdekripsi), "" bila belum diisi. */
    public static String key(Context ctx, Provider p) {
        if (p == null) return "";
        return CryptoStore.decrypt(
                AppState.prefs(ctx).getString(KEY_PREFIX + p.id, ""));
    }

    public static void setKey(Context ctx, Provider p, String plainKey) {
        if (p == null) return;
        String enc = CryptoStore.encrypt(plainKey == null ? "" : plainKey.trim());
        SharedPreferences.Editor e = AppState.prefs(ctx).edit();
        if (enc.isEmpty()) e.remove(KEY_PREFIX + p.id);
        else e.putString(KEY_PREFIX + p.id, enc);
        if (p.preset >= 0 && p.preset < 8) {
            if (enc.isEmpty()) e.remove("apikey_" + p.preset);
            else e.putString("apikey_" + p.preset, enc);
        }
        e.apply();
    }

    public static void removeKey(Context ctx, Provider p) {
        if (p == null) return;
        AppState.prefs(ctx).edit().remove(KEY_PREFIX + p.id).apply();
    }
}
