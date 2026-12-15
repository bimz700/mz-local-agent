package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Aksi dari notifikasi (Pause/Lanjut/Batal download, Stop tugas, Matikan agent).
 * Sinyal diberikan langsung lewat flag statis (satu proses) karena memulai
 * service dari background dibatasi Android; khusus "Lanjut download" dicoba
 * start foreground service dan bila ditolak sistem, user diarahkan membuka app.
 */
public class ServiceActionReceiver extends BroadcastReceiver {
    public static final String ACTION_DL_RESUME = ".DL_RESUME";

    @Override
    public void onReceive(Context ctx, Intent intent) {
        String action = intent == null ? "" : intent.getAction();
        if (action == null) return;
        AppState.ensureChannels(ctx);
        // Action berbentuk <package><suffix> agar unik per aplikasi
        // (com.budi.aichat.* di aplikasi lama, com.mz.agent.* di yang baru).
        String suffix = action.startsWith(ctx.getPackageName())
                ? action.substring(ctx.getPackageName().length()) : action;
        switch (suffix) {
            case DownloadService.ACTION_PAUSE:
                DownloadService.requestPause();
                break;
            case DownloadService.ACTION_CANCEL: {
                DownloadService.requestCancel();
                // Bila worker sedang tidak jalan (paused/error/idle),
                // hapus file parsial + metadata di sini; bila jalan,
                // worker membersihkan setelah transfer berhenti.
                if (!DownloadService.workerRunning) {
                    DownloadService.cleanupPartial(ctx);
                    cancelNotif(ctx, AppState.NOTIF_DOWNLOAD);
                }
                break;
            }
            case ACTION_DL_RESUME:
                try {
                    DownloadService.start(ctx);
                } catch (Exception e) {
                    // Android menolak start FGS dari background: minta user buka app.
                    notifyTapToResume(ctx);
                }
                break;
            case AgentService.ACTION_STOP_TASK:
                AgentService.requestStopCurrent(ctx);
                break;
            case AgentService.ACTION_STOP_AGENT:
                AppState.prefs(ctx).edit().putBoolean("agent_enabled", false).apply();
                // Hanya stop tugas agent; chat local yang jalan diteruskan
                // sampai selesai (foreground service tetap hidup untuknya).
                if (AgentService.running
                        && LocalJobLogic.KIND_AGENT.equals(AgentService.currentKind)) {
                    AgentService.requestStopCurrent(ctx);
                }
                break;
            default:
                break;
        }
    }

    private void cancelNotif(Context ctx, int id) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(id);
    }

    private static android.app.PendingIntent resumeIntent(Context ctx) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP
                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        i.putExtra("resume_download", true);
        return android.app.PendingIntent.getActivity(ctx, 31, i,
                android.app.PendingIntent.FLAG_UPDATE_CURRENT
                        | android.app.PendingIntent.FLAG_IMMUTABLE);
    }

    static void notifyTapToResume(Context ctx) {
        NotificationManager nm = (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification n = new Notification.Builder(ctx, AppState.CH_DOWNLOAD)
                .setSmallIcon(android.R.drawable.stat_sys_download)
                .setContentTitle(I18n.tr(ctx, "Download model belum selesai"))
                .setContentText("Ketuk untuk membuka aplikasi dan melanjutkan download (resume).")
                .setContentIntent(resumeIntent(ctx))
                .setAutoCancel(true)
                .build();
        nm.notify(AppState.NOTIF_RESUME, n);
    }
}
