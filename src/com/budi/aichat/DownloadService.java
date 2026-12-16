package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import java.io.File;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Download paket model di background (foreground service tipe dataSync).
 * Satu entri katalog = satu paket: semua file-nya (model + pasangan
 * wajib) diunduh berurutan dalam satu job dengan progress gabungan;
 * file yang sudah lengkap dilewati (migrasi file lama user).
 * State disimpan di prefs agar bisa dilanjutkan setelah proses mati / restart:
 *   dl_state: idle | downloading | paused | waiting_wifi | error | done
 *   dl_model_id (id katalog AppState.CATALOG), dl_done, dl_total, dl_error,
 *   dl_speed (byte/detik), dl_wifi_only
 * File parsial: models/<file katalog>.part + metadata segmen .part.meta
 * (SegmentedDownloader: multi-koneksi Range, fallback single-stream,
 * kompatibel .part lama tanpa metadata). Hanya satu download aktif.
 *
 * Pause menghentikan transfer (semua koneksi diputus) dan mempertahankan
 * file parsial untuk resume. Batal menghapus file parsial + metadata.
 */
public class DownloadService extends Service {
    public static final String ACTION_START = ".DL_START";
    public static final String ACTION_PAUSE = ".DL_PAUSE";
    public static final String ACTION_CANCEL = ".DL_CANCEL";

    // Statis agar UI/notifikasi bisa memberi sinyal tanpa startService
    // dari background yang dibatasi Android (satu proses).
    static volatile boolean pauseRequested = false;
    static volatile boolean cancelRequested = false;
    static volatile boolean workerRunning = false;
    private static final Set<HttpURLConnection> ACTIVE_CONNS = ConcurrentHashMap.newKeySet();
    private Thread worker;
    private PowerManager.WakeLock wakeLock;

    /** Putus semua koneksi download aktif (Pause/Batal benar-benar berhenti). */
    public static void disconnectAll() {
        for (HttpURLConnection c : ACTIVE_CONNS) {
            try { c.disconnect(); } catch (Exception ignored) {}
        }
    }

    public static void requestPause() {
        pauseRequested = true;
        disconnectAll();
    }

    public static void requestCancel() {
        cancelRequested = true;
        pauseRequested = true;
        disconnectAll();
    }

    /**
     * Batal saat worker tidak jalan (paused/error/idle): hapus file
     * parsial + metadata model tercatat dan reset state. Bila worker
     * jalan, worker sendiri yang membersihkan setelah transfer berhenti.
     */
    public static void cleanupPartial(Context ctx) {
        AppState.CatalogModel m = AppState.catalogById(
                AppState.prefs(ctx).getString("dl_model_id", "qwen2.5-1.5b"));
        // Hapus file sebagian semua file paket; file yang sudah
        // lengkap dipertahankan agar bisa dilengkapi nanti.
        for (AppState.PackageFile pf : m.files) {
            SegmentedDownloader.deletePartial(
                    new File(AppState.modelsDir(ctx), pf.file + ".part"));
        }
        AppState.prefs(ctx).edit().putString("dl_state", "idle")
                .putLong("dl_done",
                        AppState.packageBytes(m, AppState.modelsDir(ctx)))
                .putLong("dl_total", m.size)
                .putLong("dl_speed", 0).apply();
    }

    /** Lanjutkan download model yang tercatat di prefs (dl_model_id). */
    public static void start(Context ctx) {
        start(ctx, AppState.prefs(ctx).getString("dl_model_id", "qwen2.5-1.5b"));
    }

    public static void start(Context ctx, String modelId) {
        AppState.prefs(ctx).edit().putString("dl_model_id", modelId).apply();
        Intent i = new Intent(ctx, DownloadService.class).setAction(ACTION_START);
        i.putExtra("model_id", modelId);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    /** Model katalog yang sedang/terakhir didownload menurut prefs. */
    private AppState.CatalogModel model() {
        return AppState.catalogById(prefs().getString("dl_model_id", "qwen2.5-1.5b"));
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        AppState.ensureChannels(this);
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_PAUSE.equals(action)) {
            requestPause();
            return START_STICKY;
        }
        if (ACTION_CANCEL.equals(action)) {
            requestCancel();
            if (!workerRunning) {
                cleanupPartial(this);
                stopForeground(true);
                stopSelf();
            }
            return START_STICKY;
        }
        // START / resume
        String requestedId = intent == null ? null : intent.getStringExtra("model_id");
        if (workerRunning && requestedId != null
                && !requestedId.equals(prefs().getString("dl_model_id", ""))) {
            // Satu download aktif saja: tolak model lain sampai yang ini selesai/dijeda.
            notifySimple("Download lain sedang jalan",
                    "Selesaikan/jeda dulu download " + model().name
                            + ", baru download model lain.");
            return START_STICKY;
        }
        if (requestedId != null) {
            prefs().edit().putString("dl_model_id", requestedId).apply();
        }
        pauseRequested = false;
        cancelRequested = false;
        startForegroundCompat(buildNotification(
                "Menyiapkan download " + model().name + "…", -1, true));
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(this::runDownload, "model-download");
            worker.start();
        }
        return START_STICKY;
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(AppState.NOTIF_DOWNLOAD, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(AppState.NOTIF_DOWNLOAD, n);
        }
    }

    private SharedPreferences prefs() {
        return AppState.prefs(this);
    }

    private void setState(String state, String error) {
        prefs().edit().putString("dl_state", state).putString("dl_error", error).apply();
    }

    private void setProgress(long done, long total, long speedBps) {
        prefs().edit().putLong("dl_done", done).putLong("dl_total", total)
                .putLong("dl_speed", speedBps).apply();
    }

    private boolean onWifi() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        Network net = cm.getActiveNetwork();
        if (net == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(net);
        if (caps == null) return false;
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET);
    }

    private SegmentedDownloader.Control control() {
        return new SegmentedDownloader.Control() {
            @Override public boolean stopRequested() {
                return pauseRequested || cancelRequested;
            }
            @Override public void register(HttpURLConnection c) { ACTIVE_CONNS.add(c); }
            @Override public void unregister(HttpURLConnection c) { ACTIVE_CONNS.remove(c); }
            @Override public void disconnectAll() { DownloadService.disconnectAll(); }
        };
    }

    /** Callback progress: kecepatan EMA + prefs + notifikasi, throttle ~750ms. */
    /**
     * Progress satu file diterjemahkan ke progress gabungan paket:
     * offset = byte paket di luar file ini (file lengkap + parsial
     * lain), total = ukuran total paket.
     */
    private final class ProgressReporter implements SegmentedDownloader.Progress {
        private final long offset;
        private final long packageTotal;
        private long lastUi = 0;
        private long lastBytes = -1;
        private long lastTime = 0;
        private long speed = 0;

        ProgressReporter(long offset, long packageTotal) {
            this.offset = offset;
            this.packageTotal = packageTotal;
        }

        @Override
        public synchronized void onProgress(long done, long total) {
            long combined = Math.min(packageTotal, offset + done);
            long now = System.currentTimeMillis();
            if (lastBytes < 0) {
                lastBytes = combined;
                lastTime = now;
            }
            if (now - lastUi < 750 && combined < packageTotal) return;
            long dt = Math.max(1, now - lastTime);
            long inst = Math.max(0, (combined - lastBytes) * 1000 / dt);
            speed = speed == 0 ? inst : (speed * 3 + inst) / 4;
            lastBytes = combined;
            lastTime = now;
            lastUi = now;
            setProgress(combined, packageTotal, speed);
            updateNotification(progressText(combined, packageTotal, speed),
                    (int) (combined * 100 / Math.max(1, packageTotal)), true);
        }
    }

    private void runDownload() {
        workerRunning = true;
        AppState.CatalogModel m = model();
        File dir = AppState.modelsDir(this);
        acquireWakeLock();
        try {
            // Satu paket: unduh berurutan file yang belum lengkap.
            // File lama yang sudah lengkap (mis. Piper .onnx user)
            // dilewati; hanya yang kurang yang diunduh.
            for (AppState.PackageFile pf : m.files) {
                if (AppState.packageFileComplete(pf, dir)) continue;
                if (!downloadOneFile(m, pf, dir)) return;
            }
            if (cancelRequested || pauseRequested) return;
            finishPackage(m, dir);
        } catch (Exception e) {
            if (cancelRequested) {
                cleanupPartial(this);
                notifySimple("Download dibatalkan",
                        "Download " + m.name + " dibatalkan dan file sebagian dihapus.");
            } else if (pauseRequested) {
                setProgress(AppState.packageBytes(m, dir), m.size, 0);
                setState("paused", "");
                notifyPaused();
            } else {
                String msg = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                setState("error", msg);
                notifySimple("Download model terputus",
                        msg + "\nKetuk untuk membuka aplikasi dan melanjutkan (resume).");
            }
        } finally {
            workerRunning = false;
            releaseWakeLock();
            stopForeground(true);
            stopSelf();
        }
    }

    /**
     * Unduh satu file paket sampai lengkap. @return false bila job
     * harus berhenti (pause/batal/error/storage/wifi menunggu tetap
     * di dalam loop); true bila file ini selesai, lanjut file berikut.
     */
    private boolean downloadOneFile(AppState.CatalogModel m,
                                    AppState.PackageFile pf, File dir) {
        File part = new File(dir, pf.file + ".part");
        File dest = new File(dir, pf.file);
        int noProgressRetries = 0;
        long lastDone = -1;
        while (true) {
            if (cancelRequested) {
                cleanupPartial(this);
                notifySimple("Download dibatalkan",
                        "Download " + m.name + " dibatalkan dan file sebagian "
                                + "dihapus. File paket yang sudah lengkap tetap "
                                + "disimpan dan bisa dilengkapi nanti.");
                return false;
            }
            if (pauseRequested) {
                setProgress(AppState.packageBytes(m, dir), m.size, 0);
                setState("paused", "");
                notifyPaused();
                return false;
            }
            if (prefs().getBoolean("dl_wifi_only", true) && !onWifi()) {
                long done = AppState.packageBytes(m, dir);
                setProgress(done, m.size, 0);
                setState("waiting_wifi", "");
                updateNotification("Menunggu WiFi untuk download model…",
                        percent(m, done), true);
                for (int i = 0; i < 15 && !pauseRequested && !cancelRequested; i++) {
                    sleepQuiet(1000);
                }
                continue;
            }
            // Storage: sisa seluruh paket + ruang aman. Bagian yang
            // sudah disiapkan sebagai file .part sebesar total tidak
            // dihitung dobel.
            long packageDone = AppState.packageBytes(m, dir);
            long remaining = Math.max(0, m.size - packageDone);
            long prepared = 0;
            for (AppState.PackageFile f : m.files) {
                File fp = new File(dir, f.file + ".part");
                if (SegmentedDownloader.metaFileFor(fp).exists()
                        && fp.exists() && fp.length() >= f.size
                        && !AppState.packageFileComplete(f, dir)) {
                    prepared += Math.max(0, f.size
                            - SegmentedDownloader.downloadedBytes(fp, f.size));
                }
            }
            long need = Math.max(0, remaining - prepared)
                    + 100L * 1024 * 1024;
            if (dir.getUsableSpace() < need) {
                setState("error", "Storage tidak cukup. Butuh sekitar "
                        + AppState.humanSize(need)
                        + " ruang kosong, tersedia "
                        + AppState.humanSize(dir.getUsableSpace()) + ".");
                notifySimple("Download model gagal", prefs().getString("dl_error", ""));
                return false;
            }

            long offset = Math.max(0, packageDone
                    - SegmentedDownloader.downloadedBytes(part, pf.size));
            setState("downloading", "");
            setProgress(packageDone, m.size, 0);
            ProgressReporter reporter = new ProgressReporter(offset, m.size);
            // File pendamping kecil (tokens.txt <1 KB dsb): langsung
            // satu koneksi tanpa Range — server sering menjawab 200
            // untuk Range file sekecil ini dan jalur segmen hanya
            // menambah titik gagal. Retry-nya di loop bawah.
            SegmentedDownloader.Outcome outcome = pf.size < 1024L * 1024
                    ? SegmentedDownloader.singleStreamDownload(
                            pf.url, part, pf.size, control(), reporter)
                    : new SegmentedDownloader(
                            pf.url, part, pf.size, control(), reporter).download();
            if (pf.size >= 1024L * 1024
                    && (outcome.result == SegmentedDownloader.Result.RANGE_UNSUPPORTED
                    || outcome.result == SegmentedDownloader.Result.FAILED)) {
                if (pauseRequested || cancelRequested) continue;
                outcome = SegmentedDownloader.singleStreamDownload(
                        pf.url, part, pf.size, control(), reporter);
            }
            long doneNow = SegmentedDownloader.downloadedBytes(part, pf.size);
            setProgress(AppState.packageBytes(m, dir), m.size, 0);
            switch (outcome.result) {
                case COMPLETE:
                    return finishOneFile(m, pf, part, dest);
                case STOPPED:
                    continue;
                default:
                    break;
            }
            if (doneNow == lastDone) {
                // File kecil murah diulang: beri kesempatan lebih
                // banyak sebelum menyerah (redirect/kuota sesaat HF).
                int maxRetries = pf.size < 1024L * 1024 ? 6 : 3;
                if (++noProgressRetries >= maxRetries) {
                    String msg = outcome.error != null ? outcome.error
                            : "Download tidak maju-maju";
                    setState("error", msg + " (berhenti di "
                            + AppState.humanSize(AppState.packageBytes(m, dir))
                            + " dari paket " + AppState.humanSize(m.size)
                            + "). Cek koneksi lalu tekan Lanjut untuk resume.");
                    notifySimple("Download model terputus",
                            prefs().getString("dl_error", ""));
                    return false;
                }
            } else {
                noProgressRetries = 0;
                lastDone = doneNow;
            }
            long combined = AppState.packageBytes(m, dir);
            updateNotification("Koneksi terputus, mencoba lanjut… "
                            + progressText(combined, m.size, 0),
                    percent(m, combined), true);
            for (int i = 0; i < 5 && !pauseRequested && !cancelRequested; i++) {
                sleepQuiet(1000);
            }
        }
    }

    /** Verifikasi satu file paket (ukuran+format+SHA256), lalu rename. */
    private boolean finishOneFile(AppState.CatalogModel m,
                                  AppState.PackageFile pf, File part, File dest) {
        if (part.length() != pf.size) {
            setState("error", "Ukuran file " + pf.file + " tidak cocok ("
                    + AppState.humanSize(part.length()) + " dari "
                    + AppState.humanSize(pf.size)
                    + "). Download lagi untuk melanjutkan/memverifikasi.");
            notifySimple("Download model belum beres", prefs().getString("dl_error", ""));
            return false;
        }
        if (!AppState.isValidPackageFile(pf, part)) {
            // Hapus .part yang sudah seukuran tapi tidak valid:
            // kalau dipertahankan, Lanjut menganggapnya lengkap,
            // validasi gagal lagi, dan download berputar selamanya
            // di "100% · kurang 1 file". Dihapus = Lanjut benar-benar
            // mengunduh ulang file ini saja.
            SegmentedDownloader.deletePartial(part);
            setState("error", "File " + pf.file + " hasil download tidak valid "
                    + "untuk formatnya (mungkin korup) dan sudah dihapus. "
                    + "Tekan Lanjut untuk mengunduh ulang file ini.");
            notifySimple("Model korup", prefs().getString("dl_error", ""));
            return false;
        }
        if (pf.sha256 != null && !pf.sha256.isEmpty()) {
            updateNotification("Memverifikasi SHA256 " + pf.file + "…", -1, false);
            String actual = sha256Streaming(part);
            if (actual == null || !actual.equalsIgnoreCase(pf.sha256)) {
                setState("error", "SHA256 tidak cocok untuk " + pf.file
                        + " (file korup/berbeda). Batalkan/hapus file sebagian "
                        + "lalu download ulang.");
                notifySimple("Verifikasi model gagal", prefs().getString("dl_error", ""));
                return false;
            }
        }
        if (dest.exists()) dest.delete();
        if (!part.renameTo(dest)) {
            setState("error", "Gagal menyimpan file model ke penyimpanan aplikasi.");
            notifySimple("Download model gagal", prefs().getString("dl_error", ""));
            return false;
        }
        File meta = SegmentedDownloader.metaFileFor(part);
        if (meta.exists()) meta.delete();
        setProgress(AppState.packageBytes(m, AppState.modelsDir(this)), m.size, 0);
        return true;
    }

    /** Semua file paket lengkap: barulah status selesai. */
    private void finishPackage(AppState.CatalogModel m, File dir) {
        if (!AppState.packageComplete(m, dir)) {
            setState("error", "Paket " + m.name + " belum lengkap ("
                    + AppState.packageCompleteCount(m, dir) + " dari "
                    + m.files.length + " file). Tekan Lengkapi untuk "
                    + "mengunduh yang kurang.");
            notifySimple("Paket model belum lengkap",
                    prefs().getString("dl_error", ""));
            return;
        }
        // Model chat teks jadi model local aktif; model kategori
        // yang mesinnya jalan (Piper TTS) jadi pilihan kategori aktif.
        if (!m.isCategoryModel() && m.engineReady) {
            prefs().edit().putString("local_model", m.file).apply();
        } else if (m.isCategoryModel() && m.engineReady) {
            prefs().edit().putString(
                    CategoryLogic.categorySourceKey(m.category),
                    "local:" + m.id).apply();
        }
        setProgress(m.size, m.size, 0);
        setState("done", "");
        notifySimple(m.isCategoryModel() ? "Paket model terdownload lengkap"
                        : "Model local siap",
                m.name + " (" + AppState.humanSize(m.size)
                        + ", " + m.files.length + " file) selesai diunduh."
                        + (m.isCategoryModel() && !m.engineReady
                                ? " " + m.engineStatus + ". Yang berfungsi "
                                        + "sekarang: "
                                        + AppState.workingPathText(m.category) + "."
                                : " Jadi model aktif. Sekarang bisa dipakai "
                                        + "tanpa internet."));
    }

    private int percent(AppState.CatalogModel m, long done) {
        return (int) (done * 100 / Math.max(1, m.size));
    }

    /** SHA256 streaming (buffer kecil, tidak memuat file ke RAM). */
    private String sha256Streaming(File f) {
        try (InputStream in = new java.io.FileInputStream(f)) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] buf = new byte[256 * 1024];
            int n;
            long done = 0;
            long lastUi = 0;
            while ((n = in.read(buf)) != -1) {
                md.update(buf, 0, n);
                done += n;
                long now = System.currentTimeMillis();
                if (now - lastUi >= 2000) {
                    lastUi = now;
                    updateNotification("Memverifikasi SHA256… "
                            + AppState.humanSize(done) + " / " + AppState.humanSize(f.length()),
                            (int) (done * 100 / Math.max(1, f.length())), false);
                }
            }
            StringBuilder sb = new StringBuilder();
            for (byte b : md.digest()) sb.append(String.format(Locale.US, "%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    static String progressText(long done, long total, long speedBps) {
        StringBuilder sb = new StringBuilder();
        sb.append(AppState.humanSize(done)).append(" / ").append(AppState.humanSize(total))
                .append(" (").append(done * 100 / Math.max(1, total)).append("%)");
        if (speedBps > 0) {
            sb.append(" • ").append(AppState.humanSize(speedBps)).append("/s");
            long etaSec = Math.max(0, (total - done) / speedBps);
            if (etaSec >= 3600) sb.append(String.format(Locale.US, " • sisa ~%dj %dm", etaSec / 3600, (etaSec % 3600) / 60));
            else if (etaSec >= 60) sb.append(String.format(Locale.US, " • sisa ~%dm %dd", etaSec / 60, etaSec % 60));
            else sb.append(" • sisa ~").append(etaSec).append("d");
        }
        return sb.toString();
    }

    private PendingIntent actionIntent(String action, int code) {
        Intent i = new Intent(this, ServiceActionReceiver.class)
                .setAction(AppState.action(this, action));
        return PendingIntent.getBroadcast(this, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private Notification buildNotification(String text, int percent, boolean withActions) {
        Notification.Builder b = new Notification.Builder(this, AppState.CH_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(I18n.tr(this, "Download model local (background)"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(AppState.openAppIntent(this, 11))
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        if (percent >= 0) b.setProgress(100, percent, false);
        if (withActions) {
            b.addAction(new Notification.Action.Builder(null, I18n.tr(this, "Pause"),
                    actionIntent(ACTION_PAUSE, 12)).build());
            b.addAction(new Notification.Action.Builder(null, I18n.tr(this, "Batal"),
                    actionIntent(ACTION_CANCEL, 13)).build());
        }
        return b.build();
    }

    private void updateNotification(String text, int percent, boolean withActions) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(AppState.NOTIF_DOWNLOAD, buildNotification(text, percent, withActions));
    }

    private void notifyPaused() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        AppState.CatalogModel m = model();
        long done = AppState.packageBytes(m, AppState.modelsDir(this));
        Notification n = new Notification.Builder(this, AppState.CH_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(I18n.tr(this, "Download model dijeda"))
                .setContentText(m.name + ": " + AppState.humanSize(done) + " / "
                        + AppState.humanSize(m.size) + " — ketuk Lanjut untuk meneruskan")
                .setContentIntent(AppState.openAppIntent(this, 14))
                .setAutoCancel(false)
                .addAction(new Notification.Action.Builder(null, I18n.tr(this, "Lanjut"),
                        actionIntent(ServiceActionReceiver.ACTION_DL_RESUME, 15)).build())
                .addAction(new Notification.Action.Builder(null, I18n.tr(this, "Batal"),
                        actionIntent(ACTION_CANCEL, 16)).build())
                .build();
        nm.notify(AppState.NOTIF_DOWNLOAD, n);
    }

    private void notifySimple(String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification n = new Notification.Builder(this, AppState.CH_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download_done)
                .setContentTitle(I18n.tr(this, title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(AppState.openAppIntent(this, 17))
                .setAutoCancel(true)
                .build();
        nm.notify(AppState.NOTIF_DOWNLOAD, n);
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aichat:download");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(6L * 60 * 60 * 1000); // maks 6 jam, dilepas di finally
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {}
        wakeLock = null;
    }

    private void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    @Override
    public void onDestroy() {
        releaseWakeLock();
        super.onDestroy();
    }
}
