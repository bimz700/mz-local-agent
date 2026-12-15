package com.budi.aichat;

/**
 * Logika murni state generate local background (v1.6), dites di host.
 *
 * Chat Local Offline dan Agent Siaga berbagi satu antrian foreground
 * service agar tidak berebut model: satu generate aktif dalam satu
 * waktu. Chat selalu boleh jalan (user baru saja mengirim pesan);
 * tugas agent hanya jalan bila Agent Siaga aktif.
 */
public final class LocalJobLogic {
    public static final String KIND_CHAT = "chat";
    public static final String KIND_AGENT = "agent";

    private LocalJobLogic() {}

    public static String normalizeKind(String kind) {
        return KIND_CHAT.equals(kind) ? KIND_CHAT : KIND_AGENT;
    }

    public static boolean isPending(String status) {
        return "queued".equals(status) || "running".equals(status);
    }

    public static boolean isTerminal(String status) {
        return "done".equals(status) || "error".equals(status)
                || "stopped".equals(status);
    }

    /** Tugas boleh diambil worker sekarang? */
    public static boolean isRunnable(String kind, boolean agentEnabled) {
        return KIND_CHAT.equals(normalizeKind(kind)) || agentEnabled;
    }

    /**
     * Tugas chat berstatus running tetapi tidak ada worker hidup di
     * proses ini berarti proses aplikasi mati di tengah generate
     * (force-stop / dibunuh sistem): tandai terputus, jangan diam dan
     * jangan mengulang diam-diam. Tugas agent lama tetap diantrikan
     * ulang seperti sebelumnya.
     */
    public static boolean shouldMarkInterrupted(String kind, String status,
                                                boolean workerRunningInProcess) {
        return KIND_CHAT.equals(normalizeKind(kind))
                && "running".equals(status) && !workerRunningInProcess;
    }

    public static String interruptedMessage() {
        return "Jawaban local terputus karena aplikasi berhenti di tengah "
                + "generate (force-stop atau dibunuh sistem). Generate tidak "
                + "bisa lanjut dari titik itu. Pencet Coba lagi untuk "
                + "mengulang pesan yang sama.";
    }

    /** Teks notifikasi foreground saat generate berjalan. */
    public static String notificationText(String modelName, long elapsedMs) {
        String typing = LocalGenLogic.stageText(
                LocalGenLogic.STAGE_WRITE, 0, 0, 0, elapsedMs);
        if (modelName == null || modelName.trim().isEmpty()) return typing;
        return typing + "\n" + modelName.trim();
    }

    /**
     * Notifikasi hasil hanya perlu bila user tidak sedang melihat
     * percakapan asal di aplikasi yang terbuka.
     */
    public static boolean shouldNotifyResult(boolean appForeground,
                                             String foregroundConversationId,
                                             String taskConversationId) {
        if (!appForeground) return true;
        if (taskConversationId == null || taskConversationId.isEmpty()) return true;
        return !taskConversationId.equals(foregroundConversationId);
    }
}
