import com.budi.aichat.SegmentedDownloader;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Tes host v1.2: download multi-koneksi Range + metadata segmen +
 * pause/resume + kompatibilitas .part lama + fallback single-stream,
 * melawan server HTTP lokal (tanpa download model besar).
 */
public class DownloadTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    static final class TestControl implements SegmentedDownloader.Control {
        final AtomicBoolean stop = new AtomicBoolean(false);
        final Set<HttpURLConnection> conns = ConcurrentHashMap.newKeySet();
        public boolean stopRequested() { return stop.get(); }
        public void register(HttpURLConnection c) { conns.add(c); }
        public void unregister(HttpURLConnection c) { conns.remove(c); }
        public void disconnectAll() { for (HttpURLConnection c : conns) c.disconnect(); }
    }

    static byte[] pattern(int size, long seed) {
        byte[] data = new byte[size];
        new Random(seed).nextBytes(data);
        return data;
    }

    /** Server lokal: mode range (206) atau abaikan Range (200). */
    static HttpServer startServer(byte[] data, boolean honorRange,
                                  List<String> rangeHeaders, int throttleMs)
            throws Exception {
        // ::1 (bukan 127.0.0.1): sandbox VM mengintersep HTTP IPv4 localhost dari Java.
        HttpServer server = HttpServer.create(new InetSocketAddress("::1", 0), 0);
        server.setExecutor(Executors.newCachedThreadPool());
        server.createContext("/model.gguf", ex -> {
            try {
                String range = ex.getRequestHeaders().getFirst("Range");
                if (range != null) rangeHeaders.add(range);
                long start = 0;
                long end = data.length - 1L;
                boolean partial = false;
                if (honorRange && range != null && range.startsWith("bytes=")) {
                    String spec = range.substring(6);
                    int dash = spec.indexOf('-');
                    start = Long.parseLong(spec.substring(0, dash));
                    String endStr = spec.substring(dash + 1);
                    if (!endStr.isEmpty()) end = Math.min(end, Long.parseLong(endStr));
                    partial = true;
                }
                if (start >= data.length) {
                    ex.sendResponseHeaders(416, -1);
                    return;
                }
                long len = end - start + 1;
                if (partial) {
                    ex.getResponseHeaders().set("Content-Range",
                            "bytes " + start + "-" + end + "/" + data.length);
                    ex.sendResponseHeaders(206, len);
                } else {
                    ex.sendResponseHeaders(200, len);
                }
                try (OutputStream out = ex.getResponseBody()) {
                    long pos = start;
                    while (pos <= end) {
                        int chunk = (int) Math.min(64 * 1024, end - pos + 1);
                        out.write(data, (int) pos, chunk);
                        out.flush();
                        pos += chunk;
                        if (throttleMs > 0) Thread.sleep(throttleMs);
                    }
                }
            } catch (Exception ignored) {
                // klien memutus koneksi (pause/batal) — wajar
            } finally {
                ex.close();
            }
        });
        server.start();
        return server;
    }

    static String url(HttpServer s) {
        return "http://[::1]:" + s.getAddress().getPort() + "/model.gguf";
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("dl-test").toFile();

        // --- rencana segmen + jumlah koneksi adaptif ---
        check("koneksi file kecil = 1", SegmentedDownloader.connectionsFor(10L << 20) == 1);
        check("koneksi file sedang = 2", SegmentedDownloader.connectionsFor(100L << 20) == 2);
        check("koneksi model katalog = 4", SegmentedDownloader.connectionsFor(986_049_088L) == 4);

        // --- download paralel 2 koneksi, hasil byte-identical ---
        byte[] big = pattern(70 * 1024 * 1024 + 12345, 42);
        List<String> ranges = Collections.synchronizedList(new ArrayList<>());
        HttpServer server = startServer(big, true, ranges, 0);
        File part = new File(dir, "big.gguf.part");
        SegmentedDownloader.Outcome out = new SegmentedDownloader(
                url(server), part, big.length, new TestControl(), null).download();
        check("paralel selesai (" + out.result + ": " + out.error + ")",
                out.result == SegmentedDownloader.Result.COMPLETE);
        check("paralel byte-identical", Arrays.equals(big, Files.readAllBytes(part.toPath())));
        check("paralel memakai >1 koneksi Range", ranges.size() >= 2);
        check("metadata ada setelah selesai", SegmentedDownloader.metaFileFor(part).exists());
        check("downloadedBytes = total",
                SegmentedDownloader.downloadedBytes(part, big.length) == big.length);
        server.stop(0);

        // --- pause di tengah lalu resume dari metadata ---
        byte[] data = pattern(8 * 1024 * 1024 + 777, 7);
        ranges.clear();
        server = startServer(data, true, ranges, 4);
        File part2 = new File(dir, "pause.gguf.part");
        TestControl ctl = new TestControl();
        out = new SegmentedDownloader(url(server), part2, data.length, ctl,
                (done, total) -> { if (done > 2L * 1024 * 1024) ctl.stop.set(true); }).download();
        check("pause menghentikan download", out.result == SegmentedDownloader.Result.STOPPED);
        long pausedBytes = SegmentedDownloader.downloadedBytes(part2, data.length);
        check("progres pause tersimpan di metadata", pausedBytes > 0 && pausedBytes < data.length);
        out = new SegmentedDownloader(url(server), part2, data.length,
                new TestControl(), null).download();
        check("resume selesai", out.result == SegmentedDownloader.Result.COMPLETE);
        check("resume byte-identical", Arrays.equals(data, Files.readAllBytes(part2.toPath())));
        server.stop(0);

        // --- .part lama single-stream tanpa metadata dilanjutkan ---
        File part3 = new File(dir, "legacy.gguf.part");
        int legacyBytes = 3 * 1024 * 1024;
        try (FileOutputStream fos = new FileOutputStream(part3)) {
            fos.write(data, 0, legacyBytes);
        }
        check("legacy downloadedBytes = panjang file",
                SegmentedDownloader.downloadedBytes(part3, data.length) == legacyBytes);
        ranges.clear();
        server = startServer(data, true, ranges, 0);
        out = new SegmentedDownloader(url(server), part3, data.length,
                new TestControl(), null).download();
        check("legacy selesai", out.result == SegmentedDownloader.Result.COMPLETE);
        check("legacy byte-identical", Arrays.equals(data, Files.readAllBytes(part3.toPath())));
        boolean reDownloadedPrefix = false;
        for (String r : ranges) {
            long start = Long.parseLong(r.substring(6, r.indexOf('-')));
            if (start < legacyBytes) reDownloadedPrefix = true;
        }
        check("legacy tidak mengulang awalan lama", !reDownloadedPrefix);
        server.stop(0);

        // --- server tanpa Range: segmented menolak, fallback single-stream ---
        File part4 = new File(dir, "norange.gguf.part");
        server = startServer(data, false, ranges, 0);
        TestControl ctl4 = new TestControl();
        out = new SegmentedDownloader(url(server), part4, data.length, ctl4, null).download();
        check("tanpa Range terdeteksi",
                out.result == SegmentedDownloader.Result.RANGE_UNSUPPORTED);
        out = SegmentedDownloader.singleStreamDownload(
                url(server), part4, data.length, ctl4, null);
        check("fallback single-stream selesai",
                out.result == SegmentedDownloader.Result.COMPLETE);
        check("fallback byte-identical", Arrays.equals(data, Files.readAllBytes(part4.toPath())));
        server.stop(0);

        // --- fallback dari metadata segmen parsial (potong ke awalan utuh) ---
        File part5 = new File(dir, "fallback.gguf.part");
        server = startServer(data, true, ranges, 4);
        TestControl ctl5 = new TestControl();
        out = new SegmentedDownloader(url(server), part5, data.length, ctl5,
                (done, total) -> { if (done > 1024 * 1024) ctl5.stop.set(true); }).download();
        check("parsial untuk fallback berhenti", out.result == SegmentedDownloader.Result.STOPPED);
        long prefix = SegmentedDownloader.contiguousPrefix(part5, data.length);
        check("awalan utuh masuk akal", prefix >= 0 && prefix < data.length);
        out = SegmentedDownloader.singleStreamDownload(
                url(server), part5, data.length, new TestControl(), null);
        check("fallback dari parsial selesai",
                out.result == SegmentedDownloader.Result.COMPLETE);
        check("fallback dari parsial byte-identical",
                Arrays.equals(data, Files.readAllBytes(part5.toPath())));
        server.stop(0);

        // --- metadata rusak: abaikan, pakai panjang file ---
        File part6 = new File(dir, "corrupt.gguf.part");
        try (FileOutputStream fos = new FileOutputStream(part6)) {
            fos.write(data, 0, 1024 * 1024);
        }
        Files.write(SegmentedDownloader.metaFileFor(part6).toPath(),
                "bukan metadata valid".getBytes("UTF-8"));
        check("metadata rusak diabaikan",
                SegmentedDownloader.downloadedBytes(part6, data.length) == 1024 * 1024);

        // --- batal: hapus parsial + metadata ---
        SegmentedDownloader.deletePartial(part2);
        check("deletePartial menghapus part+meta",
                !part2.exists() && !SegmentedDownloader.metaFileFor(part2).exists());
        check("downloadedBytes setelah batal = 0",
                SegmentedDownloader.downloadedBytes(part2, data.length) == 0);

        System.out.println("DownloadTest: " + passed + " lulus");
    }
}
