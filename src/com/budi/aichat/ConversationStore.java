package com.budi.aichat;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Store multi-percakapan persisten (v0.6).
 *
 * File: filesDir/conversations.json (tulis atomik via file .tmp + rename).
 * Format: {"version":1,"active_id":"...","conversations":[
 *   {"id","title","created","updated","messages":[{"role","content","ts"}]}]}
 *
 * Migrasi: bila file belum ada dan prefs lama "history" berisi pesan,
 * riwayat itu menjadi percakapan pertama ("Percakapan lama" / judul dari
 * pesan user pertama) — tidak ada yang hilang. Setelah migrasi, store ini
 * sumber kebenaran; prefs "history" tidak lagi dipakai.
 *
 * Batas aman: maks 200 percakapan (yang paling lama tidak aktif dipangkas
 * bila lewat) dan 1000 pesan per percakapan (pesan tertua dipangkas).
 */
public final class ConversationStore {
    public static final int MAX_CONVERSATIONS = 200;
    public static final int MAX_MESSAGES = 1000;
    private static final String FILE_NAME = "conversations.json";
    private static final String PREF_ACTIVE = "conv_active_id";

    public static final class Msg {
        public String role;
        public String content;
        public long ts;

        public Msg(String role, String content, long ts) {
            this.role = role == null ? "user" : role;
            this.content = content == null ? "" : content;
            this.ts = ts;
        }

        public String[] toPair() {
            return new String[]{role, content};
        }
    }

    public static final class Conversation {
        public String id;
        public String title;
        public long created;
        public long updated;
        /** Kategori composer percakapan ini; percakapan lama = Chat. */
        public String category = CategoryLogic.CHAT;
        public final List<Msg> messages = new ArrayList<>();

        public boolean isEmpty() {
            return messages.isEmpty();
        }

        public String snippet() {
            for (int i = messages.size() - 1; i >= 0; i--) {
                String c = messages.get(i).content.replace('\n', ' ').trim();
                if (!c.isEmpty()) {
                    return c.length() > 90 ? c.substring(0, 90) + "…" : c;
                }
            }
            return "Belum ada pesan";
        }
    }

    private ConversationStore() {}

    // ---------------- judul ----------------
    /** Judul otomatis dari pesan user pertama, dipotong rapi. */
    public static String titleFromMessages(List<Msg> messages) {
        for (Msg m : messages) {
            if ("user".equals(m.role)) {
                String raw = m.content.trim();
                // Pesan lampiran: judul dari instruksinya (baris setelah nama file).
                if (raw.startsWith("File: ") || raw.startsWith("Foto: ")
                        || raw.startsWith("\uD83D\uDCCE")
                        || raw.startsWith("\uD83D\uDDBC")) {
                    int nl = raw.indexOf('\n');
                    if (nl > 0 && !raw.substring(nl + 1).trim().isEmpty()) {
                        raw = raw.substring(nl + 1).trim();
                    }
                }
                String t = raw.replace('\n', ' ').trim();
                if (!t.isEmpty()) {
                    return t.length() > 48 ? t.substring(0, 47).trim() + "…" : t;
                }
            }
        }
        return "Percakapan baru";
    }

    public static Conversation newConversation(long now) {
        Conversation c = new Conversation();
        c.id = UUID.randomUUID().toString();
        c.title = "Percakapan baru";
        c.created = now;
        c.updated = now;
        return c;
    }

    // ---------------- serialisasi ----------------
    public static JSONObject toJson(List<Conversation> convs, String activeId) throws Exception {
        JSONObject root = new JSONObject();
        root.put("version", 1);
        root.put("active_id", activeId == null ? "" : activeId);
        JSONArray arr = new JSONArray();
        for (Conversation c : convs) {
            JSONObject o = new JSONObject();
            o.put("id", c.id);
            o.put("title", c.title);
            o.put("created", c.created);
            o.put("updated", c.updated);
            o.put("category", CategoryLogic.normalizeCategory(c.category));
            JSONArray msgs = new JSONArray();
            for (Msg m : c.messages) {
                msgs.put(new JSONObject()
                        .put("role", m.role)
                        .put("content", m.content)
                        .put("ts", m.ts));
            }
            o.put("messages", msgs);
            arr.put(o);
        }
        root.put("conversations", arr);
        return root;
    }

    public static List<Conversation> parseConversations(JSONObject root) {
        List<Conversation> out = new ArrayList<>();
        if (root == null) return out;
        JSONArray arr = root.optJSONArray("conversations");
        if (arr == null) return out;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            Conversation c = new Conversation();
            c.id = o.optString("id", UUID.randomUUID().toString());
            c.title = o.optString("title", "Percakapan");
            c.created = o.optLong("created", 0);
            c.updated = o.optLong("updated", c.created);
            // Migrasi aman: JSON lama tanpa kategori (kategori global
            // lama bisa nyangkut, mis. TTS) selalu mulai dari Chat;
            // pesan/model tidak disentuh.
            c.category = CategoryLogic.normalizeCategory(
                    o.optString("category", CategoryLogic.CHAT));
            JSONArray msgs = o.optJSONArray("messages");
            if (msgs != null) {
                for (int j = 0; j < msgs.length(); j++) {
                    JSONObject m = msgs.optJSONObject(j);
                    if (m != null) {
                        c.messages.add(new Msg(m.optString("role", "user"),
                                m.optString("content", ""), m.optLong("ts", 0)));
                    }
                }
            }
            out.add(c);
        }
        return out;
    }

    /** Bangun percakapan dari riwayat lama format prefs "history" (migrasi). */
    public static Conversation fromLegacyHistory(JSONArray legacy, long now) {
        Conversation c = newConversation(now);
        if (legacy != null) {
            for (int i = 0; i < legacy.length(); i++) {
                JSONObject o = legacy.optJSONObject(i);
                if (o != null) {
                    c.messages.add(new Msg(o.optString("role", "user"),
                            o.optString("content", ""), 0));
                }
            }
        }
        c.title = c.messages.isEmpty() ? "Percakapan baru"
                : titleFromMessages(c.messages);
        if ("Percakapan baru".equals(c.title) && !c.messages.isEmpty()) {
            c.title = "Percakapan lama";
        }
        return c;
    }

    // ---------------- file IO ----------------
    private static File storeFile(Context ctx) {
        return new File(ctx.getFilesDir(), FILE_NAME);
    }

    /**
     * Muat semua percakapan; migrasi dari prefs "history" bila file belum ada.
     * Selalu mengembalikan minimal satu percakapan (kosong bila belum ada apa-apa).
     */
    public static List<Conversation> loadAll(Context ctx) {
        synchronized (AppState.LOCK) {
            File f = storeFile(ctx);
            if (f.exists() && f.length() > 0) {
                try {
                    String text = readFile(f);
                    List<Conversation> convs = parseConversations(new JSONObject(text));
                    if (!convs.isEmpty()) return convs;
                } catch (Exception ignored) {
                    // File rusak: jangan timpa diam-diam; coba migrasi legacy di bawah
                    // hanya bila legacy ada, kalau tidak mulai kosong tapi file lama
                    // digeser jadi .bak agar bisa diselamatkan manual.
                    try {
                        File bak = new File(ctx.getFilesDir(), FILE_NAME + ".bak");
                        if (!bak.exists()) f.renameTo(bak);
                    } catch (Exception ignored2) {}
                }
            }
            // Migrasi riwayat lama (format v0.1–v0.5: prefs "history")
            List<Conversation> convs = new ArrayList<>();
            try {
                JSONArray legacy = new JSONArray(
                        AppState.prefs(ctx).getString("history", "[]"));
                if (legacy.length() > 0) {
                    convs.add(fromLegacyHistory(legacy, System.currentTimeMillis()));
                }
            } catch (Exception ignored) {}
            if (convs.isEmpty()) convs.add(newConversation(System.currentTimeMillis()));
            saveAllLocked(ctx, convs, convs.get(0).id);
            return convs;
        }
    }

    public static void saveAll(Context ctx, List<Conversation> convs, String activeId) {
        synchronized (AppState.LOCK) {
            saveAllLocked(ctx, convs, activeId);
        }
    }

    private static void saveAllLocked(Context ctx, List<Conversation> convs, String activeId) {
        trimLimits(convs, activeId);
        try {
            String text = toJson(convs, activeId).toString();
            File tmp = new File(ctx.getFilesDir(), FILE_NAME + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            File dest = storeFile(ctx);
            if (!tmp.renameTo(dest)) {
                // Fallback: tulis langsung
                try (FileOutputStream out = new FileOutputStream(dest)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
            if (activeId != null) {
                AppState.prefs(ctx).edit().putString(PREF_ACTIVE, activeId).apply();
            }
        } catch (Exception ignored) {}
    }

    /** Pangkas batas aman: pesan per percakapan & jumlah percakapan (non-aktif tertua). */
    public static void trimLimits(List<Conversation> convs, String activeId) {
        for (Conversation c : convs) {
            while (c.messages.size() > MAX_MESSAGES) c.messages.remove(0);
        }
        if (convs.size() > MAX_CONVERSATIONS) {
            List<Conversation> byOldest = new ArrayList<>(convs);
            Collections.sort(byOldest, (a, b) -> Long.compare(a.updated, b.updated));
            for (Conversation c : byOldest) {
                if (convs.size() <= MAX_CONVERSATIONS) break;
                if (c.id != null && c.id.equals(activeId)) continue;
                convs.remove(c);
            }
        }
    }

    private static String readFile(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), 64L * 1024 * 1024)];
            int off = 0;
            int n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) != -1) {
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }

    // ---------------- operasi tingkat tinggi ----------------
    public static String activeId(Context ctx, List<Conversation> convs) {
        String id = AppState.prefs(ctx).getString(PREF_ACTIVE, null);
        if (id != null) {
            for (Conversation c : convs) if (id.equals(c.id)) return id;
        }
        // Pilih yang paling baru diubah
        Conversation best = null;
        for (Conversation c : convs) {
            if (best == null || c.updated > best.updated) best = c;
        }
        return best == null ? null : best.id;
    }

    public static Conversation find(List<Conversation> convs, String id) {
        if (id == null) return null;
        for (Conversation c : convs) if (id.equals(c.id)) return c;
        return null;
    }

    /**
     * Tambahkan pesan ke percakapan tertentu (dibuat ulang bila sudah dihapus,
     * agar jawaban agent tidak hilang). Judul otomatis diisi dari pesan user
     * pertama. Mengembalikan id percakapan tujuan.
     */
    public static String appendMessage(Context ctx, String convId, String role, String content) {
        synchronized (AppState.LOCK) {
            List<Conversation> convs = loadAll(ctx);
            Conversation c = find(convs, convId);
            if (c == null) {
                c = newConversation(System.currentTimeMillis());
                if (convId != null && !convId.isEmpty()) c.id = convId;
                c.title = "Hasil agent";
                convs.add(c);
            }
            boolean firstUser = "user".equals(role) && c.messages.isEmpty();
            c.messages.add(new Msg(role, content, System.currentTimeMillis()));
            c.updated = System.currentTimeMillis();
            if (firstUser || "Percakapan baru".equals(c.title)) {
                String t = titleFromMessages(c.messages);
                if (!"Percakapan baru".equals(t)) c.title = t;
            }
            String active = activeId(ctx, convs);
            saveAllLocked(ctx, convs, active);
            return c.id;
        }
    }

    /** Urut terbaru diubah dulu (untuk daftar drawer). */
    public static List<Conversation> sortedByUpdated(List<Conversation> convs) {
        List<Conversation> out = new ArrayList<>(convs);
        Collections.sort(out, (a, b) -> Long.compare(b.updated, a.updated));
        return out;
    }

    public static boolean matches(Conversation c, String queryLower) {
        if (queryLower == null || queryLower.isEmpty()) return true;
        if (c.title != null && c.title.toLowerCase().contains(queryLower)) return true;
        for (Msg m : c.messages) {
            if (m.content != null && m.content.toLowerCase().contains(queryLower)) return true;
        }
        return false;
    }
}
