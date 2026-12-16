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
 * Ingatan jangka panjang lokal (v1.9.0): fakta/preferensi pengguna yang
 * diingat agent antar-percakapan, disimpan JSON di filesDir/memory.json.
 *
 * Format file (sekaligus format ekspor backup, TANPA API key/token apa pun):
 * {"format":"mz-local-agent-memory","version":1,"enabled":true,
 *  "memories":[{"id","text","enabled","created","updated"}]}
 *
 * - Tulis atomik via file .tmp + rename (pola sama seperti ConversationStore).
 * - File rusak tidak ditimpa diam-diam: digeser jadi memory.json.corrupt-*.bak
 *   lalu mulai kosong.
 * - Setiap operasi membaca ulang file dari disk (file kecil), jadi beberapa
 *   instance (UI/service) tidak saling menimpa data basi. Entry yang
 *   dikembalikan adalah salinan lepas; ubah lewat update/setEnabled/delete.
 * - Toggle aktif ada dua lapis: global (isEnabled/setEnabled(boolean)) dan
 *   per-entry (Entry.enabled). Keduanya harus aktif agar masuk system prompt.
 *
 * Semua method aman dipanggil dari thread mana pun.
 */
public final class MemoryStore {
    public static final String FILE_NAME = "memory.json";
    public static final String FORMAT = "mz-local-agent-memory";
    public static final int MAX_ENTRIES = 500;
    public static final int MAX_TEXT_CHARS = 2000;
    /** Batas karakter blok ingatan di system prompt (hemat konteks model). */
    public static final int MAX_PROMPT_CHARS = 4000;
    private static final long MAX_FILE_BYTES = 4L * 1024 * 1024;

    public static final class Entry {
        public String id;
        public String text;
        public boolean enabled = true;
        public long created;
        public long updated;

        public Entry() {}

        public Entry(String id, String text, boolean enabled, long created, long updated) {
            this.id = id;
            this.text = text == null ? "" : text;
            this.enabled = enabled;
            this.created = created;
            this.updated = updated;
        }

        Entry copy() {
            return new Entry(id, text, enabled, created, updated);
        }

        public JSONObject toJson() throws Exception {
            return new JSONObject()
                    .put("id", id == null ? "" : id)
                    .put("text", text == null ? "" : text)
                    .put("enabled", enabled)
                    .put("created", created)
                    .put("updated", updated);
        }
    }

    private final File dir;
    private final File file;
    private final List<Entry> entries = new ArrayList<>();
    private boolean enabled = true;

    /** Store di filesDir aplikasi (pemakaian normal dari UI/service). */
    public MemoryStore(Context ctx) {
        this(ctx.getFilesDir());
    }

    /** Store di folder tertentu (tes host / folder khusus). */
    public MemoryStore(File dir) {
        this.dir = dir;
        this.file = new File(dir, FILE_NAME);
        synchronized (this) {
            loadLocked();
        }
    }

    // ---------------- baca / tulis file ----------------
    private void loadLocked() {
        entries.clear();
        enabled = true;
        if (!file.exists() || file.length() == 0) return;
        try {
            if (file.length() > MAX_FILE_BYTES) throw new Exception("file terlalu besar");
            String text = readFile(file);
            Parsed parsed = parseJson(text);
            entries.addAll(parsed.entries);
            enabled = parsed.enabled;
        } catch (Exception e) {
            // Jangan timpa diam-diam: simpan file rusak untuk diselamatkan manual.
            try {
                File bak = new File(dir, FILE_NAME + ".corrupt-"
                        + System.currentTimeMillis() + ".bak");
                if (!file.renameTo(bak)) file.delete();
            } catch (Exception ignored) {}
            entries.clear();
            enabled = true;
        }
    }

    private void saveLocked() {
        try {
            if (!dir.exists()) dir.mkdirs();
            String text = buildJson(entries, enabled).toString();
            File tmp = new File(dir, FILE_NAME + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
                out.flush();
                out.getFD().sync();
            }
            if (!tmp.renameTo(file)) {
                try (FileOutputStream out = new FileOutputStream(file)) {
                    out.write(text.getBytes(StandardCharsets.UTF_8));
                }
                tmp.delete();
            }
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Ingatan tidak bisa disimpan: " + e.getMessage(), e);
        }
    }

    private static String readFile(File f) throws Exception {
        try (FileInputStream in = new FileInputStream(f)) {
            byte[] buf = new byte[(int) Math.min(f.length(), MAX_FILE_BYTES)];
            int off = 0;
            int n;
            while (off < buf.length && (n = in.read(buf, off, buf.length - off)) != -1) {
                off += n;
            }
            return new String(buf, 0, off, StandardCharsets.UTF_8);
        }
    }

    // ---------------- serialisasi (ekspor/impor backup) ----------------
    private static JSONObject buildJson(List<Entry> list, boolean globalEnabled)
            throws Exception {
        JSONArray arr = new JSONArray();
        for (Entry e : list) arr.put(e.toJson());
        return new JSONObject()
                .put("format", FORMAT)
                .put("version", 1)
                .put("enabled", globalEnabled)
                .put("memories", arr);
    }

    private static final class Parsed {
        final List<Entry> entries = new ArrayList<>();
        boolean enabled = true;
    }

    /**
     * Parse JSON ekspor. Menerima format ekspor kita, {"entries":[...]}, atau
     * array polos. Hanya field yang dikenal yang dibaca — field asing
     * (mis. api_key dari file lain) dibuang dan tidak pernah ikut tereksport.
     */
    private static Parsed parseJson(String json) throws Exception {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Data ingatan kosong.");
        }
        String trimmed = json.trim();
        JSONArray arr;
        Parsed parsed = new Parsed();
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            JSONObject root = new JSONObject(trimmed);
            String format = root.optString("format", "");
            if (!format.isEmpty() && !FORMAT.equals(format)) {
                throw new IllegalArgumentException(
                        "File ini bukan backup ingatan Mz Local Agent.");
            }
            parsed.enabled = root.optBoolean("enabled", true);
            arr = root.optJSONArray("memories");
            if (arr == null) arr = root.optJSONArray("entries");
            if (arr == null) arr = root.optJSONArray("items");
            if (arr == null) {
                throw new IllegalArgumentException(
                        "Data ingatan tidak ditemukan di file backup ini.");
            }
        }
        for (int i = 0; i < arr.length() && parsed.entries.size() < MAX_ENTRIES; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String text = sanitize(o.optString("text", ""));
            if (text.isEmpty()) continue;
            if (text.length() > MAX_TEXT_CHARS) {
                text = text.substring(0, MAX_TEXT_CHARS).trim();
            }
            String id = o.optString("id", "").trim();
            if (id.isEmpty() || findIn(parsed.entries, id) != null) {
                id = UUID.randomUUID().toString();
            }
            long now = System.currentTimeMillis();
            long created = o.optLong("created", now);
            Entry e = new Entry(id, text, o.optBoolean("enabled", true),
                    created, o.optLong("updated", created));
            parsed.entries.add(e);
        }
        return parsed;
    }

    private static Entry findIn(List<Entry> list, String id) {
        if (id == null) return null;
        for (Entry e : list) if (id.equals(e.id)) return e;
        return null;
    }

    private static String sanitize(String text) {
        return text == null ? "" : text.trim();
    }

    private static String validateText(String text) {
        String t = sanitize(text);
        if (t.isEmpty()) {
            throw new IllegalArgumentException("Isi ingatan tidak boleh kosong.");
        }
        if (t.length() > MAX_TEXT_CHARS) {
            throw new IllegalArgumentException("Isi ingatan kepanjangan (maks "
                    + MAX_TEXT_CHARS + " karakter). Ringkas dulu ya.");
        }
        return t;
    }

    // ---------------- CRUD ----------------
    /** Semua ingatan, paling baru diubah di atas. */
    public synchronized List<Entry> list() {
        loadLocked();
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) out.add(e.copy());
        Collections.sort(out, (a, b) -> Long.compare(b.updated, a.updated));
        return out;
    }

    public synchronized Entry get(String id) {
        loadLocked();
        Entry e = findIn(entries, id);
        return e == null ? null : e.copy();
    }

    public synchronized int count() {
        loadLocked();
        return entries.size();
    }

    /** Jumlah ingatan per-entry aktif (belum memperhitungkan toggle global). */
    public synchronized int enabledCount() {
        loadLocked();
        int n = 0;
        for (Entry e : entries) if (e.enabled) n++;
        return n;
    }

    /** Tambah ingatan baru (aktif). Melempar IllegalArgumentException bila tidak valid/penuh. */
    public synchronized Entry add(String text) {
        String t = validateText(text);
        loadLocked();
        if (entries.size() >= MAX_ENTRIES) {
            throw new IllegalArgumentException("Ingatan sudah penuh (maks "
                    + MAX_ENTRIES + "). Hapus yang tidak perlu dulu ya.");
        }
        long now = System.currentTimeMillis();
        Entry e = new Entry(UUID.randomUUID().toString(), t, true, now, now);
        entries.add(e);
        saveLocked();
        return e.copy();
    }

    /** Edit isi ingatan. Mengembalikan entry terbaru, atau null bila id tidak ditemukan. */
    public synchronized Entry update(String id, String text) {
        String t = validateText(text);
        loadLocked();
        Entry e = findIn(entries, id);
        if (e == null) return null;
        e.text = t;
        e.updated = System.currentTimeMillis();
        saveLocked();
        return e.copy();
    }

    public synchronized boolean delete(String id) {
        loadLocked();
        Entry e = findIn(entries, id);
        if (e == null) return false;
        entries.remove(e);
        saveLocked();
        return true;
    }

    public synchronized void clear() {
        loadLocked();
        entries.clear();
        saveLocked();
    }

    // ---------------- toggle aktif ----------------
    /** Toggle global: bila mati, tidak ada ingatan yang masuk system prompt. */
    public synchronized boolean isEnabled() {
        loadLocked();
        return enabled;
    }

    public synchronized void setEnabled(boolean value) {
        loadLocked();
        enabled = value;
        saveLocked();
    }

    /** Toggle per-entry. Mengembalikan false bila id tidak ditemukan. */
    public synchronized boolean setEnabled(String id, boolean value) {
        loadLocked();
        Entry e = findIn(entries, id);
        if (e == null) return false;
        e.enabled = value;
        e.updated = System.currentTimeMillis();
        saveLocked();
        return true;
    }

    /**
     * Balik toggle per-entry dan kembalikan keadaan barunya.
     * Melempar IllegalArgumentException bila id tidak ditemukan.
     */
    public synchronized boolean toggleEnabled(String id) {
        loadLocked();
        Entry e = findIn(entries, id);
        if (e == null) {
            throw new IllegalArgumentException("Ingatan tidak ditemukan.");
        }
        e.enabled = !e.enabled;
        e.updated = System.currentTimeMillis();
        saveLocked();
        return e.enabled;
    }

    // ---------------- system prompt ----------------
    /** Blok ingatan siap ditempel ke system prompt; "" bila mati/kosong. */
    public synchronized String formatForSystemPrompt() {
        return formatForSystemPrompt(MAX_PROMPT_CHARS);
    }

    public synchronized String formatForSystemPrompt(int maxChars) {
        loadLocked();
        return formatForSystemPrompt(entries, enabled, maxChars);
    }

    /**
     * Format daftar ingatan untuk system prompt. Hanya entry aktif yang
     * masuk, dipangkas rapi per-entry agar tidak melewati maxChars
     * (entry pertama yang kepanjangan dipotong, sisanya dilewati).
     */
    public static String formatForSystemPrompt(List<Entry> list,
                                               boolean globalEnabled, int maxChars) {
        if (!globalEnabled || list == null || maxChars <= 0) return "";
        List<Entry> active = new ArrayList<>();
        for (Entry e : list) {
            if (e != null && e.enabled && !sanitize(e.text).isEmpty()) active.add(e);
        }
        if (active.isEmpty()) return "";
        Collections.sort(active, (a, b) -> Long.compare(b.updated, a.updated));

        String header = "Ingatan jangka panjang tentang pengguna:\n";
        String footer = "\nGunakan ingatan ini hanya bila relevan dengan percakapan.";
        if (header.length() + footer.length() >= maxChars) return "";
        StringBuilder sb = new StringBuilder(header);
        int budget = maxChars - header.length() - footer.length();
        boolean any = false;
        for (Entry e : active) {
            String line = "- " + sanitize(e.text).replace("\n", "\n  ");
            int need = line.length() + (any ? 1 : 0);
            if (need > budget) {
                if (!any && budget > 8) {
                    // Satu-satunya entry kepanjangan: potong, jangan hilang total.
                    sb.append(line, 0, budget - 1).append("…");
                    any = true;
                }
                break;
            }
            if (any) sb.append('\n');
            sb.append(line);
            budget -= need;
            any = true;
        }
        if (!any) return "";
        sb.append(footer);
        return sb.toString();
    }

    // ---------------- ekspor / impor backup ----------------
    /**
     * JSON string untuk dimasukkan ke arsip backup (mis. "memory.json").
     * Hanya berisi ingatan + toggle; tidak ada API key/token.
     */
    public synchronized String exportJson() {
        loadLocked();
        try {
            return buildJson(entries, enabled).toString();
        } catch (Exception e) {
            throw new IllegalStateException("Ekspor ingatan gagal: " + e.getMessage(), e);
        }
    }

    /**
     * Impor dari JSON hasil exportJson().
     * replace=true: ganti semua ingatan + toggle global (restore backup).
     * replace=false: gabung; id yang sama ditimpa versi impor, toggle global
     * dipertahankan. Mengembalikan jumlah entry yang diimpor.
     * Melempar IllegalArgumentException bila JSON tidak valid/bukan backup ingatan.
     */
    public synchronized int importJson(String json, boolean replace) {
        Parsed parsed;
        try {
            parsed = parseJson(json);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Data ingatan di backup rusak atau tidak terbaca.");
        }
        loadLocked();
        if (replace) {
            entries.clear();
            entries.addAll(parsed.entries);
            enabled = parsed.enabled;
        } else {
            for (Entry incoming : parsed.entries) {
                Entry existing = findIn(entries, incoming.id);
                if (existing != null) {
                    existing.text = incoming.text;
                    existing.enabled = incoming.enabled;
                    existing.updated = incoming.updated;
                } else if (entries.size() < MAX_ENTRIES) {
                    entries.add(incoming);
                }
            }
        }
        saveLocked();
        return parsed.entries.size();
    }

    // ---------------- fasad statis untuk UI (Context) ----------------
    // Varian ini tidak melempar exception validasi (teks kepanjangan
    // dipotong, yang kosong/penuh diabaikan) agar pemanggil UI sederhana
    // tidak crash; API instance di atas tetap ketat untuk pemanggil lain.

    /** Semua ingatan, paling baru diubah di atas. */
    public static List<Entry> load(Context ctx) {
        return new MemoryStore(ctx).list();
    }

    public static boolean isEnabled(Context ctx) {
        return new MemoryStore(ctx).isEnabled();
    }

    public static void setEnabled(Context ctx, boolean value) {
        new MemoryStore(ctx).setEnabled(value);
    }

    /** Tambah ingatan; null bila kosong/penuh. Teks kepanjangan dipotong. */
    public static Entry add(Context ctx, String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String t = text.trim();
        if (t.length() > MAX_TEXT_CHARS) t = t.substring(0, MAX_TEXT_CHARS).trim();
        try {
            return new MemoryStore(ctx).add(t);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static Entry update(Context ctx, String id, String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String t = text.trim();
        if (t.length() > MAX_TEXT_CHARS) t = t.substring(0, MAX_TEXT_CHARS).trim();
        try {
            return new MemoryStore(ctx).update(id, t);
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static boolean delete(Context ctx, String id) {
        return new MemoryStore(ctx).delete(id);
    }

    /** Blok ingatan untuk system prompt; "" bila toggle mati/kosong. */
    public static String promptBlock(Context ctx) {
        return new MemoryStore(ctx).formatForSystemPrompt();
    }

    /** JSON ekspor untuk arsip backup (tanpa API key). */
    public static String exportJson(Context ctx) {
        return new MemoryStore(ctx).exportJson();
    }

    /**
     * Impor restore backup (replace). Data rusak diabaikan (0) agar impor
     * backup keseluruhan tidak gagal hanya karena bagian ingatan.
     */
    public static int importJson(Context ctx, String json) {
        try {
            return new MemoryStore(ctx).importJson(json, true);
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
