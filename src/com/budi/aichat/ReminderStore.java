package com.budi.aichat;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.Settings;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Pengingat terjadwal persisten (v1.9.0): JSON di filesDir/reminders.json,
 * ditembak AlarmManager ke {@link ReminderReceiver} yang menampilkan notifikasi.
 *
 * Format file (sekaligus ekspor backup, tanpa API key/token):
 * {"format":"mz-local-agent-reminders","version":1,
 *  "reminders":[{"id","title","prompt","trigger_at","repeat","enabled",
 *                "created","updated","last_fired_at"}]}
 * repeat: "none" | "daily" | "weekly".
 *
 * Pola pakai dari UI (sederhana & anti-lupa):
 *   Entry r = store.add(judul, pesan, waktuMillis, ReminderStore.REPEAT_DAILY);
 *   store.scheduleAll(ctx);          // setelah tambah/edit/toggle/impor
 *   store.cancel(ctx, r.id);         // sebelum delete (alarm ikut dibatalkan)
 *   store.delete(r.id);
 * scheduleAll memasang alarm semua pengingat aktif dan membatalkan yang nonaktif.
 *
 * Alarm exact dipakai bila diizinkan (Android 12+: izin SCHEDULE_EXACT_ALARM,
 * cek {@link #canScheduleExact(Context)} / arahkan user lewat
 * {@link #exactAlarmSettingsIntent(Context)}); bila tidak, fallback inexact
 * setAndAllowWhileIdle — pengingat tetap datang, mungkin meleset beberapa menit.
 *
 * Pengingat sekali yang terlewat (HP mati/app dibunuh) tetap ditembak segera
 * saat scheduleAll berikutnya bila terlewatnya &lt;= 7 hari; lebih tua dari itu
 * dinonaktifkan. Pengingat berulang yang terlewat digeser ke jadwal berikutnya
 * (tidak menembak beruntun untuk mengejar ketertinggalan).
 *
 * Manifest (diintegrasikan agent utama): izin SCHEDULE_EXACT_ALARM +
 * receiver ReminderReceiver. Notifikasi memakai channel sendiri "pengingat".
 */
public final class ReminderStore {
    public static final String FILE_NAME = "reminders.json";
    public static final String FORMAT = "mz-local-agent-reminders";
    public static final String CHANNEL_ID = "pengingat";
    /** Suffix action broadcast tembakan alarm; action penuh = packageName + ini. */
    public static final String ACTION_FIRE_SUFFIX = ".REMINDER_FIRE";
    public static final String EXTRA_REMINDER_ID = "reminder_id";

    /** Kode repeat (dipakai UI): 0 sekali, 1 harian, 2 mingguan. */
    public static final int REPEAT_NONE = 0;
    public static final int REPEAT_DAILY = 1;
    public static final int REPEAT_WEEKLY = 2;

    public static final int MAX_REMINDERS = 200;
    public static final int MAX_TITLE_CHARS = 120;
    public static final int MAX_PROMPT_CHARS = 2000;
    /** Alias lama untuk batas prompt. */
    public static final int MAX_MESSAGE_CHARS = MAX_PROMPT_CHARS;
    private static final long MAX_FILE_BYTES = 2L * 1024 * 1024;
    private static final long MISSED_FIRE_WINDOW_MS = 7L * 24 * 60 * 60 * 1000;
    private static final long MISSED_FIRE_DELAY_MS = 3000;

    public static final class Entry {
        public String id;
        public String title;
        /** Perintah untuk agent / isi pengingat (boleh kosong). */
        public String prompt;
        /** Waktu tembak berikutnya (epoch millis). */
        public long triggerAt;
        public int repeat = REPEAT_NONE;
        public boolean enabled = true;
        public long created;
        public long updated;
        /** Terakhir ditembak (0 = belum pernah). */
        public long lastFiredAt;

        public Entry() {}

        Entry copy() {
            Entry r = new Entry();
            r.id = id;
            r.title = title;
            r.prompt = prompt;
            r.triggerAt = triggerAt;
            r.repeat = repeat;
            r.enabled = enabled;
            r.created = created;
            r.updated = updated;
            r.lastFiredAt = lastFiredAt;
            return r;
        }

        public JSONObject toJson() throws Exception {
            return new JSONObject()
                    .put("id", id == null ? "" : id)
                    .put("title", title == null ? "" : title)
                    .put("prompt", prompt == null ? "" : prompt)
                    .put("trigger_at", triggerAt)
                    .put("repeat", repeatName(repeat))
                    .put("enabled", enabled)
                    .put("created", created)
                    .put("updated", updated)
                    .put("last_fired_at", lastFiredAt);
        }
    }

    private final File dir;
    private final File file;
    private final List<Entry> reminders = new ArrayList<>();

    public ReminderStore(Context ctx) {
        this(ctx.getFilesDir());
    }

    public ReminderStore(File dir) {
        this.dir = dir;
        this.file = new File(dir, FILE_NAME);
        synchronized (this) {
            loadLocked();
        }
    }

    // ---------------- repeat / jadwal berikutnya ----------------
    /** Normalisasi nama repeat; nilai asing/kosong menjadi "none". */
    public static String normalizeRepeat(String repeat) {
        if (repeat == null) return "none";
        String r = repeat.trim().toLowerCase(Locale.US);
        if ("daily".equals(r) || "weekly".equals(r)) return r;
        return "none";
    }

    /** Kode repeat dari nama ("none"=0, "daily"=1, "weekly"=2). */
    public static int repeatCode(String repeat) {
        String r = normalizeRepeat(repeat);
        if ("daily".equals(r)) return REPEAT_DAILY;
        if ("weekly".equals(r)) return REPEAT_WEEKLY;
        return REPEAT_NONE;
    }

    /** Nama repeat dari kode; kode asing menjadi "none". */
    public static String repeatName(int repeat) {
        if (repeat == REPEAT_DAILY) return "daily";
        if (repeat == REPEAT_WEEKLY) return "weekly";
        return "none";
    }

    /** Normalisasi kode repeat; kode asing menjadi REPEAT_NONE. */
    public static int normalizeRepeatCode(int repeat) {
        return (repeat == REPEAT_DAILY || repeat == REPEAT_WEEKLY)
                ? repeat : REPEAT_NONE;
    }

    /**
     * Jadwal tembak berikutnya setelah {@code afterMillis}.
     * repeat none: triggerAt bila masih di masa depan, selain itu -1.
     * daily/weekly: digeser per hari/minggu kalender (jam dinding dipertahankan,
     * aman dari perubahan DST/zona) sampai melewati afterMillis.
     */
    public static long nextTriggerAfter(long triggerAt, String repeat, long afterMillis) {
        return nextTriggerAfter(triggerAt, repeatCode(repeat), afterMillis);
    }

    public static long nextTriggerAfter(long triggerAt, int repeat, long afterMillis) {
        int r = normalizeRepeatCode(repeat);
        if (r == REPEAT_NONE) {
            return triggerAt > afterMillis ? triggerAt : -1;
        }
        if (triggerAt > afterMillis) return triggerAt;
        int stepDays = r == REPEAT_WEEKLY ? 7 : 1;
        Calendar cal = Calendar.getInstance();
        cal.setTimeInMillis(triggerAt);
        long stepMs = stepDays * 24L * 60 * 60 * 1000;
        long steps = (afterMillis - triggerAt) / stepMs;
        if (steps > 0) cal.add(Calendar.DAY_OF_YEAR, (int) Math.min(steps * stepDays, 36500));
        int guard = 0;
        while (cal.getTimeInMillis() <= afterMillis && guard++ < 10000) {
            cal.add(Calendar.DAY_OF_YEAR, stepDays);
        }
        return cal.getTimeInMillis();
    }

    // ---------------- baca / tulis file ----------------
    private void loadLocked() {
        reminders.clear();
        if (!file.exists() || file.length() == 0) return;
        try {
            if (file.length() > MAX_FILE_BYTES) throw new Exception("file terlalu besar");
            reminders.addAll(parseJson(readFile(file)));
        } catch (Throwable e) {
            try {
                File bak = new File(dir, FILE_NAME + ".corrupt-"
                        + System.currentTimeMillis() + ".bak");
                if (!file.renameTo(bak)) file.delete();
            } catch (Throwable ignored) {}
            reminders.clear();
        }
    }

    private void saveLocked() {
        try {
            if (!dir.exists()) dir.mkdirs();
            JSONArray arr = new JSONArray();
            for (Entry r : reminders) arr.put(r.toJson());
            String text = new JSONObject()
                    .put("format", FORMAT)
                    .put("version", 1)
                    .put("reminders", arr)
                    .toString();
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
                    "Pengingat tidak bisa disimpan: " + e.getMessage(), e);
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

    private static List<Entry> parseJson(String json) throws Exception {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Data pengingat kosong.");
        }
        String trimmed = json.trim();
        JSONArray arr;
        if (trimmed.startsWith("[")) {
            arr = new JSONArray(trimmed);
        } else {
            JSONObject root = new JSONObject(trimmed);
            String format = root.optString("format", "");
            if (!format.isEmpty() && !FORMAT.equals(format)) {
                throw new IllegalArgumentException(
                        "File ini bukan backup pengingat Mz Local Agent.");
            }
            arr = root.optJSONArray("reminders");
            if (arr == null) arr = root.optJSONArray("items");
            if (arr == null) {
                throw new IllegalArgumentException(
                        "Data pengingat tidak ditemukan di file backup ini.");
            }
        }
        List<Entry> out = new ArrayList<>();
        for (int i = 0; i < arr.length() && out.size() < MAX_REMINDERS; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String title = o.optString("title", "").trim();
            long triggerAt = o.optLong("trigger_at", 0);
            if (title.isEmpty() || triggerAt <= 0) continue;
            Entry r = new Entry();
            String id = o.optString("id", "").trim();
            r.id = (id.isEmpty() || findIn(out, id) != null)
                    ? UUID.randomUUID().toString() : id;
            r.title = truncate(title, MAX_TITLE_CHARS);
            String promptText = o.optString("prompt", "");
            if (promptText.isEmpty()) promptText = o.optString("message", "");
            r.prompt = truncate(promptText.trim(), MAX_PROMPT_CHARS);
            r.triggerAt = triggerAt;
            Object repeatRaw = o.opt("repeat");
            r.repeat = repeatRaw instanceof Number
                    ? normalizeRepeatCode(((Number) repeatRaw).intValue())
                    : repeatCode(o.optString("repeat", "none"));
            r.enabled = o.optBoolean("enabled", true);
            long now = System.currentTimeMillis();
            r.created = o.optLong("created", now);
            r.updated = o.optLong("updated", r.created);
            r.lastFiredAt = o.optLong("last_fired_at", 0);
            out.add(r);
        }
        return out;
    }

    private static String truncate(String s, int max) {
        return s.length() > max ? s.substring(0, max).trim() : s;
    }

    private static Entry findIn(List<Entry> list, String id) {
        if (id == null) return null;
        for (Entry r : list) if (id.equals(r.id)) return r;
        return null;
    }

    private static void validate(String title, String prompt, long triggerAt) {
        if (title == null || title.trim().isEmpty()) {
            throw new IllegalArgumentException("Judul pengingat tidak boleh kosong.");
        }
        if (title.trim().length() > MAX_TITLE_CHARS) {
            throw new IllegalArgumentException(
                    "Judul pengingat kepanjangan (maks " + MAX_TITLE_CHARS + " karakter).");
        }
        if (prompt != null && prompt.trim().length() > MAX_PROMPT_CHARS) {
            throw new IllegalArgumentException(
                    "Perintah pengingat kepanjangan (maks " + MAX_PROMPT_CHARS + " karakter).");
        }
        if (triggerAt <= 0) {
            throw new IllegalArgumentException("Waktu pengingat belum dipilih.");
        }
    }

    // ---------------- CRUD ----------------
    /** Semua pengingat, jadwal terdekat di atas. */
    public synchronized List<Entry> list() {
        loadLocked();
        List<Entry> out = new ArrayList<>();
        for (Entry r : reminders) out.add(r.copy());
        Collections.sort(out, (a, b) -> Long.compare(a.triggerAt, b.triggerAt));
        return out;
    }

    public synchronized Entry get(String id) {
        loadLocked();
        Entry r = findIn(reminders, id);
        return r == null ? null : r.copy();
    }

    public synchronized int count() {
        loadLocked();
        return reminders.size();
    }

    /** Tambah pengingat aktif (instance; belum memasang alarm). */
    public synchronized Entry add(String title, String prompt,
                                     long triggerAt, int repeat) {
        validate(title, prompt, triggerAt);
        loadLocked();
        if (reminders.size() >= MAX_REMINDERS) {
            throw new IllegalArgumentException("Pengingat sudah penuh (maks "
                    + MAX_REMINDERS + "). Hapus yang tidak perlu dulu ya.");
        }
        long now = System.currentTimeMillis();
        Entry r = new Entry();
        r.id = UUID.randomUUID().toString();
        r.title = title.trim();
        r.prompt = prompt == null ? "" : prompt.trim();
        r.triggerAt = triggerAt;
        r.repeat = normalizeRepeatCode(repeat);
        r.enabled = true;
        r.created = now;
        r.updated = now;
        reminders.add(r);
        saveLocked();
        return r.copy();
    }

    public synchronized Entry add(String title, String prompt,
                                     long triggerAt, String repeat) {
        return add(title, prompt, triggerAt, repeatCode(repeat));
    }

    public synchronized Entry add(String title, long triggerAt) {
        return add(title, "", triggerAt, REPEAT_NONE);
    }

    /** Edit pengingat (mengaktifkan kembali). Null bila id tidak ditemukan. */
    public synchronized Entry update(String id, String title, String prompt,
                                        long triggerAt, int repeat) {
        validate(title, prompt, triggerAt);
        loadLocked();
        Entry r = findIn(reminders, id);
        if (r == null) return null;
        r.title = title.trim();
        r.prompt = prompt == null ? "" : prompt.trim();
        r.triggerAt = triggerAt;
        r.repeat = normalizeRepeatCode(repeat);
        r.enabled = true;
        r.updated = System.currentTimeMillis();
        saveLocked();
        return r.copy();
    }

    public synchronized Entry update(String id, String title, String prompt,
                                        long triggerAt, String repeat) {
        return update(id, title, prompt, triggerAt, repeatCode(repeat));
    }

    /** Hapus dari store. Panggil cancel(ctx, id) dulu agar alarmnya ikut mati. */
    public synchronized boolean delete(String id) {
        loadLocked();
        Entry r = findIn(reminders, id);
        if (r == null) return false;
        reminders.remove(r);
        saveLocked();
        return true;
    }

    public synchronized void clear() {
        loadLocked();
        reminders.clear();
        saveLocked();
    }

    public synchronized boolean setEnabled(String id, boolean value) {
        loadLocked();
        Entry r = findIn(reminders, id);
        if (r == null) return false;
        r.enabled = value;
        r.updated = System.currentTimeMillis();
        saveLocked();
        return true;
    }

    /** Balik toggle aktif, kembalikan keadaan baru. Throw bila id tidak ditemukan. */
    public synchronized boolean toggleEnabled(String id) {
        loadLocked();
        Entry r = findIn(reminders, id);
        if (r == null) throw new IllegalArgumentException("Pengingat tidak ditemukan.");
        r.enabled = !r.enabled;
        r.updated = System.currentTimeMillis();
        saveLocked();
        return r.enabled;
    }

    /**
     * Catat pengingat baru saja ditembak dan hitung jadwal berikutnya
     * (dipakai ReminderReceiver; murni store, tanpa AlarmManager):
     * berulang -> triggerAt digeser ke jadwal berikutnya, tetap aktif;
     * sekali -> dinonaktifkan (tetap tampil di daftar sebagai selesai).
     * Mengembalikan salinan terbaru, atau null bila id tidak ditemukan.
     */
    public synchronized Entry applyFired(String id, long nowMillis) {
        loadLocked();
        Entry r = findIn(reminders, id);
        if (r == null) return null;
        r.lastFiredAt = nowMillis;
        r.updated = nowMillis;
        if (normalizeRepeatCode(r.repeat) == REPEAT_NONE) {
            r.enabled = false;
        } else {
            long next = nextTriggerAfter(r.triggerAt, r.repeat, nowMillis);
            if (next > 0) r.triggerAt = next;
            r.enabled = true;
        }
        saveLocked();
        return r.copy();
    }

    // ---------------- ekspor / impor backup ----------------
    public synchronized String exportJson() {
        loadLocked();
        try {
            JSONArray arr = new JSONArray();
            for (Entry r : reminders) arr.put(r.toJson());
            return new JSONObject()
                    .put("format", FORMAT)
                    .put("version", 1)
                    .put("reminders", arr)
                    .toString();
        } catch (Exception e) {
            throw new IllegalStateException("Ekspor pengingat gagal: " + e.getMessage(), e);
        }
    }

    /**
     * Impor dari exportJson(). replace=true ganti semua; false gabung
     * (id sama ditimpa). Setelah impor panggil scheduleAll(ctx) agar alarm
     * terpasang. Mengembalikan jumlah yang diimpor.
     */
    public synchronized int importJson(String json, boolean replace) {
        List<Entry> parsed;
        try {
            parsed = parseJson(json);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Data pengingat di backup rusak atau tidak terbaca.");
        }
        loadLocked();
        if (replace) {
            reminders.clear();
            reminders.addAll(parsed);
        } else {
            for (Entry incoming : parsed) {
                Entry existing = findIn(reminders, incoming.id);
                if (existing != null) {
                    reminders.set(reminders.indexOf(existing), incoming);
                } else if (reminders.size() < MAX_REMINDERS) {
                    reminders.add(incoming);
                }
            }
        }
        saveLocked();
        return parsed.size();
    }

    // ---------------- AlarmManager ----------------
    /** True bila alarm exact boleh dipasang (selalu true di Android &lt; 12). */
    public static boolean canScheduleExact(Context ctx) {
        if (Build.VERSION.SDK_INT < 31) return true;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        return am != null && am.canScheduleExactAlarms();
    }

    /**
     * Intent ke pengaturan izin "Alarm & pengingat" aplikasi ini
     * (Android 12+), atau null di versi lama / bila sudah diizinkan.
     * UI: startActivity(intent) setelah menjelaskan ke user.
     */
    public static Intent exactAlarmSettingsIntent(Context ctx) {
        if (Build.VERSION.SDK_INT < 31 || canScheduleExact(ctx)) return null;
        Intent i = new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM);
        i.setData(Uri.parse("package:" + ctx.getPackageName()));
        return i;
    }

    private static PendingIntent pendingIntent(Context ctx, String reminderId) {
        Intent i = new Intent(ctx, ReminderReceiver.class);
        i.setAction(ctx.getPackageName() + ACTION_FIRE_SUFFIX);
        i.setData(Uri.parse("mzreminder://fire/" + Uri.encode(reminderId)));
        i.putExtra(EXTRA_REMINDER_ID, reminderId);
        int requestCode = reminderId.hashCode() & 0x7fffffff;
        return PendingIntent.getBroadcast(ctx, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Pasang alarm satu pengingat. Nonaktif -> alarm dibatalkan.
     * Mengembalikan true bila alarm terpasang. Waktu yang sudah lewat
     * ditangani seperti dijelaskan di javadoc class (tanpa mengubah store;
     * normalisasi persisten dilakukan scheduleAll).
     */
    public boolean schedule(Context ctx, Entry reminder) {
        if (reminder == null || reminder.id == null) return false;
        if (!reminder.enabled) {
            cancel(ctx, reminder.id);
            return false;
        }
        long now = System.currentTimeMillis();
        long when = effectiveTrigger(reminder, now);
        if (when <= 0) {
            cancel(ctx, reminder.id);
            return false;
        }
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return false;
        PendingIntent pi = pendingIntent(ctx, reminder.id);
        try {
            if (canScheduleExact(ctx)) {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            }
        } catch (SecurityException e) {
            // Izin exact dicabut di tengah jalan: tetap pasang versi inexact.
            try {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, when, pi);
            } catch (Exception ignored) {
                return false;
            }
        } catch (Exception e) {
            return false;
        }
        return true;
    }

    /** Batalkan alarm satu pengingat (aman dipanggil walau belum terpasang). */
    public void cancel(Context ctx, String reminderId) {
        if (reminderId == null) return;
        AlarmManager am = (AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        try {
            am.cancel(pendingIntent(ctx, reminderId));
        } catch (Exception ignored) {}
    }

    private static long effectiveTrigger(Entry r, long now) {
        if (r.triggerAt > now) return r.triggerAt;
        if (normalizeRepeatCode(r.repeat) != REPEAT_NONE) {
            return nextTriggerAfter(r.triggerAt, r.repeat, now);
        }
        // Sekali & terlewat: tembak segera bila belum terlalu lama.
        if (now - r.triggerAt <= MISSED_FIRE_WINDOW_MS) return now + MISSED_FIRE_DELAY_MS;
        return -1;
    }

    /**
     * Pasang ulang semua alarm dari store (setelah tambah/edit/toggle/impor,
     * boot, ganti zona waktu/jam). Jadwal berulang yang terlewat digeser &
     * disimpan; pengingat sekali yang terlewat &gt; 7 hari dinonaktifkan.
     */
    private synchronized void scheduleAllInternal(Context ctx) {
        loadLocked();
        long now = System.currentTimeMillis();
        boolean dirty = false;
        List<Entry> snapshot = new ArrayList<>();
        for (Entry r : reminders) {
            if (r.enabled && r.triggerAt <= now) {
                if (normalizeRepeatCode(r.repeat) != REPEAT_NONE) {
                    long next = nextTriggerAfter(r.triggerAt, r.repeat, now);
                    if (next > 0 && next != r.triggerAt) {
                        r.triggerAt = next;
                        r.updated = now;
                        dirty = true;
                    }
                } else if (now - r.triggerAt > MISSED_FIRE_WINDOW_MS) {
                    r.enabled = false;
                    r.updated = now;
                    dirty = true;
                }
            }
            snapshot.add(r.copy());
        }
        if (dirty) { try { saveLocked(); } catch (Throwable ignored) {} }
        for (Entry r : snapshot) schedule(ctx, r);
    }

    // ---------------- fasad statis untuk UI (Context) ----------------
    /**
     * Tambah pengingat + langsung pasang alarmnya. Judul/prompt kepanjangan
     * dipotong; judul kosong/waktu tidak valid diabaikan (null) agar UI
     * tidak crash. repeat: 0 sekali, 1 harian, 2 mingguan.
     */
    public static Entry add(Context ctx, String title, String prompt,
                            long triggerAt, int repeat) {
        if (title == null || title.trim().isEmpty() || triggerAt <= 0) return null;
        ReminderStore store = new ReminderStore(ctx);
        Entry e;
        try {
            e = store.add(truncate(title.trim(), MAX_TITLE_CHARS),
                    truncate(prompt == null ? "" : prompt.trim(), MAX_PROMPT_CHARS),
                    triggerAt, repeat);
        } catch (Throwable ex) {
            return null;
        }
        store.schedule(ctx, e);
        return e;
    }

    /** Pengingat aktif saja, jadwal terdekat di atas (untuk daftar UI). */
    public static List<Entry> load(Context ctx) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : new ReminderStore(ctx).list()) {
            if (e.enabled) out.add(e);
        }
        return out;
    }

    /** Batalkan alarm lalu hapus pengingat. */
    public static boolean delete(Context ctx, String id) {
        ReminderStore store = new ReminderStore(ctx);
        store.cancel(ctx, id);
        return store.delete(id);
    }

    /**
     * Pasang ulang semua alarm dari store (setelah boot, app dibuka,
     * impor, ganti zona waktu/jam). Aman dipanggil kapan saja.
     */
    public static void scheduleAll(Context ctx) {
        new ReminderStore(ctx).scheduleAllInternal(ctx);
    }

    /** Alias scheduleAll untuk BootReceiver/ReminderReceiver. */
    public static void rescheduleAll(Context ctx) {
        scheduleAll(ctx);
    }
}
