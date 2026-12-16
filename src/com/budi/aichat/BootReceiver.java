package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Setelah HP restart:
 * - download model yang belum selesai dicoba dilanjutkan;
 * - agent local dinyalakan lagi bila saklarnya masih aktif.
 * Android membatasi start foreground service dari boot untuk sebagian tipe;
 * bila ditolak, tampilkan notifikasi "ketuk untuk melanjutkan" (tidak crash).
 */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        // Receiver tidak boleh menjatuhkan proses aplikasi.
        try { onReceiveInner(ctx, intent); } catch (Throwable ignored) {}
    }

    private void onReceiveInner(Context ctx, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (!Intent.ACTION_BOOT_COMPLETED.equals(action)
                && !"android.intent.action.QUICKBOOT_POWERON".equals(action)) {
            return;
        }
        AppState.ensureChannels(ctx);
        try { ReminderStore.scheduleAll(ctx); } catch (Exception ignored) {}
        SharedPreferences prefs = AppState.prefs(ctx);

        String dlState = prefs.getString("dl_state", "idle");
        if ("downloading".equals(dlState) || "waiting_wifi".equals(dlState)
                || "paused".equals(dlState) || "error".equals(dlState)) {
            prefs.edit().putString("dl_state", "paused").apply();
            try {
                DownloadService.start(ctx);
            } catch (Exception e) {
                ServiceActionReceiver.notifyTapToResume(ctx);
            }
        }

        if (MediaService.hasActiveJob(ctx)) {
            try {
                MediaService.start(ctx);
            } catch (Exception e) {
                NotificationManager nm =
                        (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    Notification n = new Notification.Builder(ctx, AppState.CH_MEDIA)
                            .setSmallIcon(android.R.drawable.stat_sys_download)
                            .setContentTitle(I18n.tr(ctx, "Job video belum dilanjutkan"))
                            .setContentText("Ketuk untuk membuka aplikasi dan melanjutkan "
                                    + "polling hasil video cloud.")
                            .setContentIntent(AppState.openAppIntent(ctx, 43))
                            .setAutoCancel(true)
                            .build();
                    nm.notify(AppState.NOTIF_MEDIA_RESULT, n);
                }
            }
        }

        if (prefs.getBoolean("agent_enabled", false)) {
            AgentService.recoverStaleTasks(ctx);
            try {
                AgentService.start(ctx);
            } catch (Exception e) {
                NotificationManager nm =
                        (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    Notification n = new Notification.Builder(ctx, AppState.CH_AGENT)
                            .setSmallIcon(android.R.drawable.stat_notify_chat)
                            .setContentTitle(I18n.tr(ctx, "Agent local belum jalan"))
                            .setContentText("Ketuk untuk membuka aplikasi dan menyalakan agent lagi.")
                            .setContentIntent(AppState.openAppIntent(ctx, 32))
                            .setAutoCancel(true)
                            .build();
                    nm.notify(AppState.NOTIF_RESUME, n);
                }
            }
        }
    }
}
