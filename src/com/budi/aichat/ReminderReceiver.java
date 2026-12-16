package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Penerima tembakan alarm pengingat + pemulihan jadwal.
 *
 * Manifest yang perlu didaftarkan agent utama:
 *   <receiver android:name="com.budi.aichat.ReminderReceiver"
 *             android:exported="true">
 *       <intent-filter>
 *           <action android:name="android.intent.action.BOOT_COMPLETED" />
 *           <action android:name="android.intent.action.QUICKBOOT_POWERON" />
 *           <action android:name="android.intent.action.MY_PACKAGE_REPLACED" />
 *           <action android:name="android.intent.action.TIME_SET" />
 *           <action android:name="android.intent.action.TIMEZONE_CHANGED" />
 *       </intent-filter>
 *   </receiver>
 * Tembakan alarm adalah explicit intent (tanpa intent-filter), jadi tidak
 * perlu didaftarkan; id pengingat tetap divalidasi ke store sebelum
 * notifikasi ditampilkan.
 *
 * Alur tembak: validasi pengingat ada & aktif & sudah waktunya ->
 * notifikasi -> ReminderStore.applyFired (berulang digeser, sekali
 * dinonaktifkan) -> pasang alarm berikutnya bila masih aktif.
 */
public class ReminderReceiver extends BroadcastReceiver {
    /** Alarm yang datang jauh sebelum jadwal dianggap bukan waktunya: pasang ulang saja. */
    private static final long EARLY_TOLERANCE_MS = 120_000;

    @Override
    public void onReceive(Context ctx, Intent intent) {
        // Receiver tidak boleh menjatuhkan proses aplikasi.
        try { onReceiveInner(ctx, intent); } catch (Throwable ignored) {}
    }

    private void onReceiveInner(Context ctx, Intent intent) {
        if (ctx == null || intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action)
                || "android.intent.action.QUICKBOOT_POWERON".equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)) {
            ReminderStore.rescheduleAll(ctx);
            return;
        }

        String id = intent.getStringExtra(ReminderStore.EXTRA_REMINDER_ID);
        if (id == null || id.isEmpty()) return;
        ReminderStore store = new ReminderStore(ctx);
        ReminderStore.Entry r = store.get(id);
        if (r == null || !r.enabled) return;

        long now = System.currentTimeMillis();
        if (r.triggerAt > now + EARLY_TOLERANCE_MS) {
            // Belum waktunya (mis. intent asing / alarm lama): pasang ulang, jangan bunyi.
            store.schedule(ctx, r);
            return;
        }

        showNotification(ctx, r);
        ReminderStore.Entry updated = store.applyFired(id, now);
        if (updated != null && updated.enabled) {
            store.schedule(ctx, updated);
        }
    }

    /** Channel notifikasi pengingat (dibuat sekali, aman dipanggil berulang). */
    public static void ensureChannel(Context ctx) {
        if (Build.VERSION.SDK_INT < 26) return;
        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                ReminderStore.CHANNEL_ID,
                I18n.tr(ctx, "Pengingat"),
                NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Pengingat terjadwal yang kamu buat di Mz Local Agent");
        nm.createNotificationChannel(ch);
    }

    /** Tampilkan notifikasi pengingat; ketuk untuk membuka aplikasi. */
    public static void showNotification(Context ctx, ReminderStore.Entry r) {
        NotificationManager nm =
                (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null || r == null) return;
        ensureChannel(ctx);

        String title = r.title == null || r.title.trim().isEmpty()
                ? I18n.tr(ctx, "Pengingat") : r.title.trim();
        String text = r.prompt == null || r.prompt.trim().isEmpty()
                ? I18n.tr(ctx, "Pengingat dari Mz Local Agent") : r.prompt.trim();

        Notification.Builder b = new Notification.Builder(ctx, ReminderStore.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(openAppIntent(ctx, r.id));
        if (Build.VERSION.SDK_INT < 26) {
            b.setPriority(Notification.PRIORITY_HIGH);
            b.setDefaults(Notification.DEFAULT_ALL);
        }
        nm.notify(notificationId(r.id), b.build());
    }

    /** Id notifikasi stabil per pengingat (jauh dari id AppState 1001-1006). */
    public static int notificationId(String reminderId) {
        int h = reminderId == null ? 0 : reminderId.hashCode();
        return 2100 + (h & 0x3fff);
    }

    private static PendingIntent openAppIntent(Context ctx, String reminderId) {
        Intent i = ctx.getPackageManager()
                .getLaunchIntentForPackage(ctx.getPackageName());
        if (i == null) i = new Intent();
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra("open_reminder_id", reminderId);
        int requestCode = 3100 + ((reminderId == null ? 0 : reminderId.hashCode()) & 0x3fff);
        return PendingIntent.getActivity(ctx, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
