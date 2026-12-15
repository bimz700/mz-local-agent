package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Job generate video fal.ai di background (foreground service dataSync).
 * State persisten di prefs "media_job" (JSON):
 *   {request_id, status_url, response_url, prompt, endpoint, created,
 *    status: queued|running|downloading|done|error, file, error}
 * Polling status_url apa adanya dari respons submit fal; selesai -> ambil
 * response_url -> download MP4 ke filesDir/media -> notifikasi hasil.
 * API key fal dibaca dari prefs terenkripsi "fal_apikey" (Keystore).
 */
public class MediaService extends Service {
    public static final String ACTION_START = ".MEDIA_START";
    public static final String ACTION_CANCEL = ".MEDIA_CANCEL";
    private static final long POLL_MS = 10_000;
    private static final long MAX_WAIT_MS = 45L * 60 * 1000;
    private static final int MAX_VIDEO_BYTES = 200 * 1024 * 1024;

    public static volatile boolean running = false;
    private Thread worker;
    private volatile boolean cancelRequested = false;
    private PowerManager.WakeLock wakeLock;

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, MediaService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    public static JSONObject loadJob(Context ctx) {
        try {
            String s = AppState.prefs(ctx).getString("media_job", "");
            return s.isEmpty() ? null : new JSONObject(s);
        } catch (Exception e) {
            return null;
        }
    }

    public static void saveJob(Context ctx, JSONObject job) {
        AppState.prefs(ctx).edit().putString("media_job",
                job == null ? "" : job.toString()).apply();
    }

    public static boolean hasActiveJob(Context ctx) {
        JSONObject job = loadJob(ctx);
        if (job == null) return false;
        String st = job.optString("status", "");
        return "queued".equals(st) || "running".equals(st) || "downloading".equals(st);
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        AppState.ensureChannels(this);
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            cancelRequested = true;
            JSONObject job = loadJob(this);
            if (job != null && hasActiveJob(this)) {
                updateJob("error", null, "Dibatalkan user (job di server fal mungkin "
                        + "tetap berjalan & tertagih; cek dashboard fal).");
            }
            stopSelf();
            return START_NOT_STICKY;
        }
        cancelRequested = false;
        startForegroundCompat(buildNotification("Menyiapkan job video…"));
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(this::runJob, "media-video");
            worker.start();
        }
        return START_STICKY;
    }

    private SharedPreferences prefs() {
        return AppState.prefs(this);
    }

    private void updateJob(String status, String file, String error) {
        synchronized (AppState.LOCK) {
            JSONObject job = loadJob(this);
            if (job == null) job = new JSONObject();
            try {
                if (status != null) job.put("status", status);
                if (file != null) job.put("file", file);
                if (error != null) job.put("error", error);
            } catch (Exception ignored) {}
            saveJob(this, job);
        }
    }

    private void runJob() {
        running = true;
        acquireWakeLock();
        try {
            JSONObject job = loadJob(this);
            if (job == null) return;
            String statusUrl = job.optString("status_url", "");
            String responseUrl = job.optString("response_url", "");
            if (statusUrl.isEmpty() || responseUrl.isEmpty()) {
                fail("State job video tidak lengkap. Submit ulang dari panel Media.");
                return;
            }
            String falKey = CryptoStore.decrypt(prefs().getString("fal_apikey", ""));
            if (falKey.isEmpty()) {
                fail("API key fal.ai belum diisi. Buka panel Media dan isi key-nya.");
                return;
            }
            long deadline = System.currentTimeMillis() + MAX_WAIT_MS;
            updateJob("running", null, "");
            while (!cancelRequested) {
                String status;
                try {
                    status = MediaApi.falStatus(statusUrl, falKey);
                } catch (Exception e) {
                    // Gangguan jaringan sesaat: coba lagi sampai deadline.
                    notifyStatus("Koneksi bermasalah, mencoba lagi… (" + shortMsg(e) + ")");
                    if (System.currentTimeMillis() > deadline) {
                        fail("Polling status fal gagal terus: " + e.getMessage());
                        return;
                    }
                    sleep();
                    continue;
                }
                if ("COMPLETED".equals(status)) {
                    downloadResult(responseUrl, falKey, job.optString("prompt", ""));
                    return;
                }
                notifyStatus("Video sedang dibuat di server fal ("
                        + ("IN_QUEUE".equals(status) ? "antri" : "diproses") + ")… "
                        + "Boleh tinggal aplikasi.");
                if (System.currentTimeMillis() > deadline) {
                    fail("Menunggu hasil video kelamaan (>45 menit). Cek dashboard fal.ai; "
                            + "job mungkin masih berjalan di server.");
                    return;
                }
                sleep();
            }
        } finally {
            running = false;
            releaseWakeLock();
            stopForegroundCompat();
            stopSelf();
        }
    }

    private void downloadResult(String responseUrl, String falKey, String prompt) {
        try {
            updateJob("downloading", null, "");
            notifyStatus("Video jadi, mengunduh hasil…");
            String videoUrl = MediaApi.falResultVideoUrl(responseUrl, falKey);
            byte[] bytes = MediaApi.downloadBytes(videoUrl, MAX_VIDEO_BYTES);
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
            File out = new File(AppState.mediaDir(this), "video-" + stamp + ".mp4");
            try (FileOutputStream fos = new FileOutputStream(out)) {
                fos.write(bytes);
            }
            updateJob("done", out.getAbsolutePath(), "");
            notifyResult("Video selesai",
                    (prompt.isEmpty() ? "Hasil generate video" : prompt)
                            + "\nTersimpan di galeri media aplikasi ("
                            + AppState.humanSize(out.length()) + "). Ketuk untuk membuka.");
        } catch (Exception e) {
            fail("Gagal mengambil hasil video: " + e.getMessage());
        }
    }

    private void fail(String message) {
        updateJob("error", null, message);
        notifyResult("Generate video gagal", message);
    }

    private void sleep() {
        try {
            Thread.sleep(POLL_MS);
        } catch (InterruptedException ignored) {}
    }

    private String shortMsg(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        return m.length() <= 80 ? m : m.substring(0, 80) + "…";
    }

    // ---------- notifikasi ----------
    private Notification buildNotification(String text) {
        Notification.Builder b = new Notification.Builder(this, AppState.CH_MEDIA)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(I18n.tr(this, "Generate video (fal.ai)"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(AppState.openAppIntent(this, 41))
                .setOngoing(true)
                .setOnlyAlertOnce(true);
        return b.build();
    }

    private void notifyStatus(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(AppState.NOTIF_MEDIA, buildNotification(text));
    }

    private void notifyResult(String title, String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.cancel(AppState.NOTIF_MEDIA);
        Notification n = new Notification.Builder(this, AppState.CH_RESULT)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(I18n.tr(this, title))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(AppState.openAppIntent(this, 42))
                .setAutoCancel(true)
                .build();
        nm.notify(AppState.NOTIF_MEDIA_RESULT, n);
    }

    private void startForegroundCompat(Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(AppState.NOTIF_MEDIA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(AppState.NOTIF_MEDIA, n);
            }
        } catch (Exception ignored) {}
    }

    private void stopForegroundCompat() {
        try {
            stopForeground(STOP_FOREGROUND_REMOVE);
        } catch (Exception ignored) {}
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null) {
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aichat:media");
                wakeLock.setReferenceCounted(false);
                wakeLock.acquire(MAX_WAIT_MS + 5 * 60 * 1000);
            }
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {}
        wakeLock = null;
    }
}
