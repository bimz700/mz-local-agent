package com.budi.aichat;

import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Arsip migrasi "Mz Local Agent" (v0.8): satu file .zip berisi
 * manifest.json, conversations.json, settings.json (pengaturan
 * non-rahasia; API key TIDAK pernah ikut), models/*.gguf, media/*.
 *
 * File model/media ditulis STORED (tanpa kompresi) dan streaming,
 * jadi model GB-an tidak dimuat ke RAM dan prosesnya cepat.
 * Impor memvalidasi manifest (harus entri pertama), menolak entri
 * di luar daftar yang diizinkan, dan menolak zip-slip.
 *
 * Kelas ini murni Java (tanpa android.*) agar bisa dites di host.
 */
public final class BackupManager {
    public static final String FORMAT = "mz-local-agent-backup";
    public static final int FORMAT_VERSION = 1;
    public static final String SUGGESTED_NAME = "mz-local-agent-backup.zip";

    public interface Progress {
        void onProgress(long doneBytes, long totalBytes, String label);
    }

    public static final class Summary {
        public int conversations;
        public int models;
        public int media;
        public long totalBytes;
        public boolean hasSettings;
        public boolean hasMemory;
        public final List<String> modelNames = new ArrayList<>();
    }

    private BackupManager() {}

    // ================= ekspor =================

    /**
     * Tulis arsip backup ke out (streaming).
     *
     * @param conversationsJson isi conversations.json (boleh null)
     * @param settingsJson      isi settings.json (boleh null)
     * @param modelFiles        file .gguf yang sudah didownload
     * @param mediaFiles        file hasil generate di galeri internal
     */
    public static Summary exportBackup(OutputStream out, byte[] conversationsJson,
                                       byte[] settingsJson, List<File> modelFiles,
                                       List<File> mediaFiles, int conversationCount,
                                       Progress progress, AtomicBoolean cancelled)
            throws Exception {
        return exportBackup(out, conversationsJson, settingsJson, null,
                modelFiles, mediaFiles, conversationCount, progress, cancelled);
    }

    public static Summary exportBackup(OutputStream out, byte[] conversationsJson,
                                       byte[] settingsJson, byte[] memoryJson,
                                       List<File> modelFiles,
                                       List<File> mediaFiles, int conversationCount,
                                       Progress progress, AtomicBoolean cancelled)
            throws Exception {
        Summary s = new Summary();
        s.conversations = conversationCount;
        long total = 0;
        if (conversationsJson != null) total += conversationsJson.length;
        if (settingsJson != null) total += settingsJson.length;
        if (memoryJson != null) total += memoryJson.length;
        for (File f : modelFiles) total += f.length();
        for (File f : mediaFiles) total += f.length();
        s.totalBytes = total;

        JSONObject manifest = new JSONObject();
        manifest.put("format", FORMAT);
        manifest.put("version", FORMAT_VERSION);
        manifest.put("created_at", System.currentTimeMillis());
        manifest.put("conversations", conversationCount);
        manifest.put("models", modelFiles.size());
        manifest.put("media", mediaFiles.size());
        manifest.put("contains_api_keys", false);

        long[] done = {0};
        try (ZipOutputStream zip = new ZipOutputStream(
                new BufferedOutputStream(out, 256 * 1024))) {
            writeBytesEntry(zip, "manifest.json",
                    manifest.toString().getBytes(StandardCharsets.UTF_8));
            if (conversationsJson != null) {
                writeBytesEntry(zip, "conversations.json", conversationsJson);
                done[0] += conversationsJson.length;
                report(progress, done[0], total, "Percakapan");
            }
            if (settingsJson != null) {
                writeBytesEntry(zip, "settings.json", settingsJson);
                s.hasSettings = true;
                done[0] += settingsJson.length;
                report(progress, done[0], total, "Pengaturan");
            }
            if (memoryJson != null) {
                writeBytesEntry(zip, "memory.json", memoryJson);
                s.hasMemory = true;
                done[0] += memoryJson.length;
                report(progress, done[0], total, "Ingatan agent");
            }
            for (File f : modelFiles) {
                checkCancelled(cancelled);
                writeStoredFile(zip, "models/" + f.getName(), f,
                        done, total, progress, cancelled);
                s.models++;
                s.modelNames.add(f.getName());
            }
            for (File f : mediaFiles) {
                checkCancelled(cancelled);
                writeStoredFile(zip, "media/" + f.getName(), f,
                        done, total, progress, cancelled);
                s.media++;
            }
            zip.finish();
        }
        return s;
    }

    private static void writeBytesEntry(ZipOutputStream zip, String name, byte[] data)
            throws IOException {
        ZipEntry e = new ZipEntry(name);
        e.setMethod(ZipEntry.DEFLATED);
        zip.putNextEntry(e);
        zip.write(data);
        zip.closeEntry();
    }

    /** STORED butuh CRC + ukuran di muka; CRC dihitung streaming dulu. */
    private static void writeStoredFile(ZipOutputStream zip, String entryName, File f,
                                        long[] done, long total, Progress progress,
                                        AtomicBoolean cancelled) throws Exception {
        CRC32 crc = new CRC32();
        byte[] buf = new byte[256 * 1024];
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), buf.length)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                checkCancelled(cancelled);
                crc.update(buf, 0, n);
            }
        }
        ZipEntry e = new ZipEntry(entryName);
        e.setMethod(ZipEntry.STORED);
        e.setSize(f.length());
        e.setCompressedSize(f.length());
        e.setCrc(crc.getValue());
        zip.putNextEntry(e);
        try (InputStream in = new BufferedInputStream(new FileInputStream(f), buf.length)) {
            int n;
            while ((n = in.read(buf)) > 0) {
                checkCancelled(cancelled);
                zip.write(buf, 0, n);
                done[0] += n;
                report(progress, done[0], total, f.getName());
            }
        }
        zip.closeEntry();
    }

    // ================= impor =================

    /**
     * Ekstrak arsip ke destRoot (folder staging milik pemanggil):
     * destRoot/conversations.json, destRoot/settings.json,
     * destRoot/models/*, destRoot/media/*.
     * Manifest wajib entri pertama dan format/versi harus cocok,
     * kalau tidak arsip ditolak sebelum apa pun ditulis selain manifest.
     */
    public static Summary importBackup(InputStream in, File destRoot,
                                       Progress progress, AtomicBoolean cancelled)
            throws Exception {
        Summary s = new Summary();
        if (!destRoot.exists() && !destRoot.mkdirs()) {
            throw new IOException("Tidak bisa membuat folder staging impor.");
        }
        String destCanonical = destRoot.getCanonicalPath();
        boolean manifestOk = false;
        boolean first = true;
        long done = 0;
        byte[] buf = new byte[256 * 1024];
        try (ZipInputStream zip = new ZipInputStream(
                new BufferedInputStream(in, 256 * 1024))) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                checkCancelled(cancelled);
                String name = entry.getName();
                if (first) {
                    first = false;
                    if (!"manifest.json".equals(name)) {
                        throw new IOException("File ini bukan backup Mz Local Agent "
                                + "(manifest tidak ditemukan).");
                    }
                    byte[] data = readEntryFully(zip, 64 * 1024);
                    validateManifest(data);
                    manifestOk = true;
                    continue;
                }
                if (entry.isDirectory()) continue;
                File target = resolveEntry(destRoot, destCanonical, name);
                File parent = target.getParentFile();
                if (parent != null && !parent.exists()) parent.mkdirs();
                try (OutputStream fos = new BufferedOutputStream(
                        new FileOutputStream(target), 256 * 1024)) {
                    int n;
                    while ((n = zip.read(buf)) > 0) {
                        checkCancelled(cancelled);
                        fos.write(buf, 0, n);
                        done += n;
                        report(progress, done, -1, target.getName());
                    }
                }
                s.totalBytes += target.length();
                if (name.startsWith("models/")) {
                    s.models++;
                    s.modelNames.add(target.getName());
                } else if (name.startsWith("media/")) {
                    s.media++;
                } else if ("settings.json".equals(name)) {
                    s.hasSettings = true;
                } else if ("memory.json".equals(name)) {
                    s.hasMemory = true;
                }
            }
        }
        if (!manifestOk) {
            throw new IOException("File ini bukan backup Mz Local Agent "
                    + "(arsip kosong / manifest tidak ditemukan).");
        }
        File conv = new File(destRoot, "conversations.json");
        if (conv.exists()) {
            try {
                JSONObject root = new JSONObject(new String(
                        readFileFully(conv, 64 * 1024 * 1024), StandardCharsets.UTF_8));
                s.conversations = root.optJSONArray("conversations") == null
                        ? 0 : root.optJSONArray("conversations").length();
            } catch (Exception e) {
                throw new IOException("conversations.json di dalam backup rusak: "
                        + e.getMessage());
            }
        }
        return s;
    }

    private static void validateManifest(byte[] data) throws IOException {
        JSONObject m;
        try {
            m = new JSONObject(new String(data, StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IOException("Manifest backup rusak, arsip ditolak.");
        }
        if (!FORMAT.equals(m.optString("format"))) {
            throw new IOException("File ini bukan backup Mz Local Agent.");
        }
        int v = m.optInt("version", -1);
        if (v != FORMAT_VERSION) {
            throw new IOException("Versi backup (" + v + ") tidak didukung aplikasi ini.");
        }
    }

    /** Hanya entri yang dikenal; nama file polos; anti zip-slip. */
    private static File resolveEntry(File destRoot, String destCanonical, String name)
            throws IOException {
        boolean allowed = "conversations.json".equals(name)
                || "settings.json".equals(name)
                || "memory.json".equals(name)
                || name.startsWith("models/")
                || name.startsWith("media/");
        if (!allowed) {
            throw new IOException("Entri tidak dikenal di backup: " + name);
        }
        String leaf = name.substring(name.lastIndexOf('/') + 1);
        if (leaf.isEmpty() || leaf.contains("..") || leaf.contains("\\")) {
            throw new IOException("Nama file tidak aman di backup: " + name);
        }
        File target = new File(destRoot, name);
        String canonical = target.getCanonicalPath();
        if (!canonical.startsWith(destCanonical + File.separator)) {
            throw new IOException("Entri backup mencoba keluar folder (zip-slip): " + name);
        }
        return target;
    }

    private static byte[] readEntryFully(ZipInputStream zip, int maxBytes)
            throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zip.read(buf)) > 0) {
            bos.write(buf, 0, n);
            if (bos.size() > maxBytes) throw new IOException("Entri backup terlalu besar.");
        }
        return bos.toByteArray();
    }

    public static byte[] readFileFully(File f, int maxBytes) throws IOException {
        if (f.length() > maxBytes) throw new IOException("File terlalu besar: " + f.getName());
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        try (InputStream in = new BufferedInputStream(new FileInputStream(f))) {
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
        }
        return bos.toByteArray();
    }

    private static void checkCancelled(AtomicBoolean cancelled) throws IOException {
        if (cancelled != null && cancelled.get()) {
            throw new IOException("Dibatalkan.");
        }
    }

    private static void report(Progress p, long done, long total, String label) {
        if (p != null) p.onProgress(done, total, label);
    }
}
