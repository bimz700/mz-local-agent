package com.budi.aichat;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.RandomAccessFile;
import java.io.Writer;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Mesin download model multi-koneksi (v1.2), murni Java tanpa Android
 * agar bisa dites di host.
 *
 * Cara kerja: file dibagi jadi segmen-segmen rentang byte; tiap segmen
 * diunduh koneksi sendiri memakai HTTP Range (206) dan ditulis pada
 * posisinya di file .part (RandomAccessFile). Metadata segmen disimpan
 * di <file>.part.meta dan diperbarui berkala + saat berhenti, jadi
 * pause/resume/restart proses tetap benar: segmen lanjut dari byte
 * terakhirnya, bukan dari nol.
 *
 * Kompatibilitas file lama (single-stream v1.1 ke bawah): .part tanpa
 * .meta dianggap awalan utuh sepanjang file itu; sisa rentang dibagi
 * jadi segmen paralel. Download yang sedang jalan saat update tidak
 * rusak/hilang.
 *
 * Bila server tidak mendukung Range (menjawab 200 untuk permintaan
 * Range) atau segmen gagal berulang, pemanggil memakai
 * singleStreamDownload() sebagai fallback: file dipotong ke awalan
 * utuh (contiguous prefix) lalu dilanjutkan satu koneksi seperti dulu.
 *
 * Kecepatan akhir tetap dibatasi jaringan/server; multi-koneksi hanya
 * membantu bila satu koneksi dibatasi server/jaringan.
 */
public final class SegmentedDownloader {

    /** Sinyal berhenti + registrasi koneksi aktif (agar Pause/Batal memutus transfer). */
    public interface Control {
        boolean stopRequested();
        void register(HttpURLConnection c);
        void unregister(HttpURLConnection c);
        void disconnectAll();
    }

    public interface Progress {
        void onProgress(long done, long total);
    }

    public enum Result { COMPLETE, STOPPED, RANGE_UNSUPPORTED, FAILED }

    public static final class Outcome {
        public final Result result;
        public final String error;
        Outcome(Result r, String e) { result = r; error = e; }
    }

    static final class Segment {
        final long start;
        final long end; // eksklusif
        volatile long downloaded;
        Segment(long start, long end, long downloaded) {
            this.start = start; this.end = end; this.downloaded = downloaded;
        }
        long length() { return end - start; }
        boolean complete() { return downloaded >= length(); }
    }

    private static final int BUFFER = 128 * 1024;
    private static final int MAX_SEGMENT_ATTEMPTS = 3;

    private final String url;
    private final File part;
    private final long total;
    private final Control control;
    private final Progress progress;
    private final List<Segment> segments = new ArrayList<>();
    private final AtomicLong doneBytes = new AtomicLong();
    private final Object persistLock = new Object();
    private volatile boolean rangeUnsupported = false;
    private volatile String failure = null;
    private long lastProgressUi = 0;
    private long lastPersist = 0;

    public SegmentedDownloader(String url, File part, long total,
                               Control control, Progress progress) {
        this.url = url;
        this.part = part;
        this.total = total;
        this.control = control;
        this.progress = progress;
    }

    // ---------- metadata / state file ----------

    public static File metaFileFor(File part) {
        return new File(part.getPath() + ".meta");
    }

    /** Hapus file parsial + metadata (Batal download / hapus parsial). */
    public static void deletePartial(File part) {
        if (part.exists()) part.delete();
        File meta = metaFileFor(part);
        if (meta.exists()) meta.delete();
        File tmp = new File(meta.getPath() + ".tmp");
        if (tmp.exists()) tmp.delete();
    }

    /**
     * Byte yang benar-benar sudah terdownload. Dengan metadata segmen,
     * panjang file .part tidak berarti (file disiapkan sebesar total),
     * jadi jumlah dari metadata yang dipakai. Tanpa metadata (format
     * lama) panjang file adalah byte terdownload.
     */
    public static long downloadedBytes(File part, long total) {
        if (!part.exists()) return 0;
        List<Segment> segs = readMeta(metaFileFor(part), null, total);
        if (segs != null) {
            long sum = 0;
            for (Segment s : segs) sum += Math.min(s.downloaded, s.length());
            return Math.min(sum, total);
        }
        return Math.min(part.length(), total);
    }

    /** Awalan utuh dari byte 0 (untuk fallback single-stream). */
    public static long contiguousPrefix(File part, long total) {
        if (!part.exists()) return 0;
        List<Segment> segs = readMeta(metaFileFor(part), null, total);
        if (segs == null) return Math.min(part.length(), total);
        long prefix = 0;
        for (Segment s : segs) {
            if (s.start != prefix) break;
            prefix += Math.min(s.downloaded, s.length());
            if (!s.complete()) break;
        }
        return Math.min(prefix, total);
    }

    /** Jumlah koneksi paralel adaptif menurut ukuran file. */
    public static int connectionsFor(long total) {
        if (total < 64L * 1024 * 1024) return 1;
        if (total < 256L * 1024 * 1024) return 2;
        return 4;
    }

    /** Bagi rentang [from,total) jadi segmen-segmen seimbang. */
    static List<Segment> planSegments(long from, long total, int connections) {
        List<Segment> out = new ArrayList<>();
        long remaining = total - from;
        if (remaining <= 0) return out;
        int n = Math.max(1, Math.min(connections, (int) Math.max(1, remaining / (4L * 1024 * 1024))));
        long segSize = (remaining + n - 1) / n;
        long pos = from;
        while (pos < total) {
            long end = Math.min(total, pos + segSize);
            out.add(new Segment(pos, end, 0));
            pos = end;
        }
        return out;
    }

    private static List<Segment> readMeta(File meta, String expectUrl, long total) {
        if (!meta.exists()) return null;
        try (BufferedReader r = new BufferedReader(new InputStreamReader(
                new FileInputStream(meta), StandardCharsets.UTF_8))) {
            String line;
            String metaUrl = null;
            long metaTotal = -1;
            List<Segment> segs = new ArrayList<>();
            while ((line = r.readLine()) != null) {
                int eq = line.indexOf('=');
                if (eq < 0) continue;
                String key = line.substring(0, eq);
                String val = line.substring(eq + 1);
                if ("url".equals(key)) metaUrl = val;
                else if ("total".equals(key)) metaTotal = Long.parseLong(val.trim());
                else if ("seg".equals(key)) {
                    String[] p = val.split(",");
                    if (p.length != 3) return null;
                    long start = Long.parseLong(p[0].trim());
                    long end = Long.parseLong(p[1].trim());
                    long dl = Long.parseLong(p[2].trim());
                    if (start < 0 || end <= start || end > total || dl < 0) return null;
                    segs.add(new Segment(start, end, Math.min(dl, end - start)));
                }
            }
            if (metaTotal != total || segs.isEmpty()) return null;
            if (expectUrl != null && !expectUrl.equals(metaUrl)) return null;
            // Segmen harus menutupi [0,total) berurutan tanpa celah.
            long pos = 0;
            for (Segment s : segs) {
                if (s.start != pos) return null;
                pos = s.end;
            }
            if (pos != total) return null;
            return segs;
        } catch (Exception e) {
            return null;
        }
    }

    private void persistMeta(boolean force) {
        synchronized (persistLock) {
            long now = System.currentTimeMillis();
            if (!force && now - lastPersist < 2000) return;
            lastPersist = now;
            File meta = metaFileFor(part);
            File tmp = new File(meta.getPath() + ".tmp");
            try (Writer w = new OutputStreamWriter(
                    new FileOutputStream(tmp), StandardCharsets.UTF_8)) {
                w.write("v=1\n");
                w.write("url=" + url + "\n");
                w.write("total=" + total + "\n");
                for (Segment s : segments) {
                    w.write("seg=" + s.start + "," + s.end + "," + s.downloaded + "\n");
                }
            } catch (IOException e) {
                return;
            }
            if (meta.exists()) meta.delete();
            tmp.renameTo(meta);
        }
    }

    /** Muat metadata lama, atau buat rencana segmen (termasuk dari .part lama). */
    private void loadOrPlan() {
        segments.clear();
        List<Segment> saved = part.exists() ? readMeta(metaFileFor(part), url, total) : null;
        if (saved != null) {
            segments.addAll(saved);
        } else {
            long existing = part.exists() ? Math.min(part.length(), total) : 0;
            if (existing >= total && total > 0) {
                // File parsial lama sudah lengkap; verifikasi di pemanggil.
                segments.add(new Segment(0, total, total));
            } else {
                if (existing > 0) segments.add(new Segment(0, existing, existing));
                segments.addAll(planSegments(existing, total, connectionsFor(total)));
            }
        }
        long sum = 0;
        for (Segment s : segments) sum += Math.min(s.downloaded, s.length());
        doneBytes.set(sum);
    }

    // ---------- download paralel ----------

    public Outcome download() {
        loadOrPlan();
        if (doneBytes.get() >= total) {
            persistMeta(true);
            return new Outcome(Result.COMPLETE, null);
        }
        try {
            File parent = part.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            // Siapkan file sebesar total (sparse) agar tiap segmen bisa
            // menulis pada posisinya. Byte terdownload dilacak metadata.
            try (RandomAccessFile raf = new RandomAccessFile(part, "rw")) {
                if (raf.length() != total) raf.setLength(total);
            }
        } catch (IOException e) {
            return new Outcome(Result.FAILED, "Gagal menyiapkan file: " + e.getMessage());
        }
        persistMeta(true);
        reportProgress(true);

        List<Thread> threads = new ArrayList<>();
        for (Segment s : segments) {
            if (s.complete()) continue;
            Thread t = new Thread(() -> runSegment(s), "dl-seg-" + s.start);
            threads.add(t);
            t.start();
        }
        for (Thread t : threads) {
            boolean joined = false;
            while (!joined) {
                try { t.join(); joined = true; }
                catch (InterruptedException e) { /* lanjut menunggu */ }
            }
        }
        persistMeta(true);
        reportProgress(true);
        if (control.stopRequested()) return new Outcome(Result.STOPPED, null);
        if (rangeUnsupported) return new Outcome(Result.RANGE_UNSUPPORTED, null);
        boolean allComplete = true;
        for (Segment s : segments) if (!s.complete()) { allComplete = false; break; }
        if (allComplete) return new Outcome(Result.COMPLETE, null);
        return new Outcome(Result.FAILED,
                failure != null ? failure : "Download belum lengkap");
    }

    private void runSegment(Segment seg) {
        int attempts = 0;
        while (!seg.complete()) {
            if (control.stopRequested() || rangeUnsupported) return;
            attempts++;
            HttpURLConnection c = null;
            try {
                long pos = seg.start + seg.downloaded;
                c = (HttpURLConnection) new URL(url).openConnection();
                control.register(c);
                c.setConnectTimeout(20000);
                c.setReadTimeout(60000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("Range", "bytes=" + pos + "-" + (seg.end - 1));
                int code = c.getResponseCode();
                if (code == 200) {
                    // Server mengabaikan Range: multi-koneksi tidak aman.
                    rangeUnsupported = true;
                    control.disconnectAll();
                    return;
                }
                if (code == 416 && seg.complete()) return;
                if (code != 206) throw new IOException("HTTP " + code + " dari server model");
                String contentRange = c.getHeaderField("Content-Range");
                if (contentRange != null && !contentRange.startsWith("bytes " + pos + "-")) {
                    throw new IOException("Content-Range tidak cocok: " + contentRange);
                }
                try (InputStream in = c.getInputStream();
                     RandomAccessFile raf = new RandomAccessFile(part, "rw")) {
                    raf.seek(pos);
                    byte[] buf = new byte[BUFFER];
                    int n;
                    while (!seg.complete() && (n = in.read(buf)) != -1) {
                        if (control.stopRequested() || rangeUnsupported) break;
                        int write = (int) Math.min(n, seg.length() - seg.downloaded);
                        raf.write(buf, 0, write);
                        seg.downloaded += write;
                        doneBytes.addAndGet(write);
                        reportProgress(false);
                        persistMeta(false);
                    }
                }
                if (!seg.complete() && !control.stopRequested() && !rangeUnsupported) {
                    throw new IOException("Koneksi terputus di tengah download");
                }
            } catch (IOException e) {
                if (control.stopRequested() || rangeUnsupported) return;
                if (attempts >= MAX_SEGMENT_ATTEMPTS) {
                    failure = e.getMessage() != null ? e.getMessage() : "Download gagal";
                    return;
                }
                sleepInterruptible(attempts * 1500L);
            } finally {
                if (c != null) {
                    control.unregister(c);
                    c.disconnect();
                }
            }
        }
        persistMeta(true);
    }

    private void reportProgress(boolean force) {
        if (progress == null) return;
        synchronized (this) {
            long now = System.currentTimeMillis();
            if (!force && now - lastProgressUi < 500) return;
            lastProgressUi = now;
        }
        progress.onProgress(doneBytes.get(), total);
    }

    private void sleepInterruptible(long ms) {
        long until = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < until && !control.stopRequested()) {
            try { Thread.sleep(Math.min(250, until - System.currentTimeMillis())); }
            catch (InterruptedException e) { return; }
        }
    }

    // ---------- fallback single-stream (perilaku lama) ----------

    /**
     * Satu koneksi seperti v1.1 ke bawah: potong file ke awalan utuh,
     * hapus metadata, lalu append dengan Range dari posisi itu.
     * Bila server menjawab 200 (Range diabaikan), mulai dari nol.
     */
    public static Outcome singleStreamDownload(String url, File part, long total,
                                               Control control, Progress progress) {
        long prefix = contiguousPrefix(part, total);
        File meta = metaFileFor(part);
        if (meta.exists()) meta.delete();
        HttpURLConnection c = null;
        try {
            File parent = part.getParentFile();
            if (parent != null && !parent.exists()) parent.mkdirs();
            try (RandomAccessFile raf = new RandomAccessFile(part, "rw")) {
                raf.setLength(prefix);
            }
            if (prefix >= total) return new Outcome(Result.COMPLETE, null);
            c = (HttpURLConnection) new URL(url).openConnection();
            control.register(c);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setInstanceFollowRedirects(true);
            if (prefix > 0) c.setRequestProperty("Range", "bytes=" + prefix + "-");
            int code = c.getResponseCode();
            if (code == 416 && prefix >= total) return new Outcome(Result.COMPLETE, null);
            if (code != 200 && code != 206) {
                return new Outcome(Result.FAILED, "HTTP " + code + " dari server model");
            }
            long done = code == 206 ? prefix : 0;
            if (progress != null) progress.onProgress(done, total);
            long lastUi = 0;
            try (InputStream in = c.getInputStream();
                 RandomAccessFile raf = new RandomAccessFile(part, "rw")) {
                raf.seek(done);
                if (done == 0) raf.setLength(0);
                byte[] buf = new byte[BUFFER];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (control.stopRequested()) return new Outcome(Result.STOPPED, null);
                    int write = (int) Math.min(n, total - done);
                    if (write <= 0) break;
                    raf.write(buf, 0, write);
                    done += write;
                    long now = System.currentTimeMillis();
                    if (progress != null && now - lastUi >= 500) {
                        lastUi = now;
                        progress.onProgress(done, total);
                    }
                    if (done >= total) break;
                }
            }
            if (control.stopRequested()) return new Outcome(Result.STOPPED, null);
            if (done >= total) {
                if (progress != null) progress.onProgress(total, total);
                return new Outcome(Result.COMPLETE, null);
            }
            return new Outcome(Result.FAILED, "Koneksi terputus di tengah download");
        } catch (IOException e) {
            if (control.stopRequested()) return new Outcome(Result.STOPPED, null);
            return new Outcome(Result.FAILED,
                    e.getMessage() != null ? e.getMessage() : "Download gagal");
        } finally {
            if (c != null) {
                control.unregister(c);
                c.disconnect();
            }
        }
    }
}
