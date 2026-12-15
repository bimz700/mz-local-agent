package com.budi.aichat;

import java.util.List;
import java.util.Locale;

/**
 * Logika murni generasi local (tanpa Android) agar bisa dites di host:
 * template fallback, batas watchdog token pertama, teks tahap, dan
 * keputusan retry. Dipakai MainActivity + AgentService (v1.3).
 */
public final class LocalGenLogic {
    // Tahap progres dari native (onProgress).
    public static final int STAGE_LOAD = 0;
    public static final int STAGE_PROMPT = 1;   // membaca prompt (prefill)
    public static final int STAGE_WRITE = 2;    // menulis jawaban

    private LocalGenLogic() {}

    /** Fallback ChatML (Qwen/Dolphin/abliterated) bila template GGUF tidak ada/gagal. */
    public static String chatMlFallback(List<String> roles, List<String> contents) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < roles.size(); i++) {
            sb.append("<|im_start|>").append(roles.get(i)).append('\n')
                    .append(contents.get(i)).append("<|im_end|>\n");
        }
        sb.append("<|im_start|>assistant\n");
        return sb.toString();
    }

    /**
     * Batas menunggu token pertama sebelum watchdog menghentikan generate.
     * Model kecil di HP lambat pun harusnya menghasilkan token pertama
     * jauh di bawah batas ini; melewatinya berarti macet, bukan lambat.
     */
    public static long firstTokenTimeoutMs(long modelBytes) {
        // v1.4: 45 dtk model kecil (90 dtk terasa menggantung bagi user;
        // prompt kini maks ~320 token + varian CPU dotprod/fp16).
        if (modelBytes <= 2L * 1024 * 1024 * 1024) return 45_000L;
        if (modelBytes <= 5L * 1024 * 1024 * 1024) return 90_000L;
        return 150_000L;
    }

    /** Setelah watchdog menekan Stop, beri waktu native benar-benar berhenti. */
    public static final long WATCHDOG_GRACE_MS = 10_000L;

    /**
     * Indikator generate local (v1.5): cukup "Agent mengetik… X dtk"
     * yang detiknya naik tiap detik. Tahap/progres token tetap dilacak
     * internal untuk watchdog/debug, tapi tidak ditampilkan di UI chat
     * (permintaan user: baris progres prompt jangan diadakan).
     * Parameter tahap/token dipertahankan agar pemanggil tidak berubah.
     */
    public static String stageText(int stage, int promptDone, int promptTotal,
                                   int answerTokens, long elapsedMs) {
        long sec = Math.max(0, elapsedMs / 1000);
        return "Agent mengetik… " + sec + " dtk";
    }

    /** Placeholder/error UI yang tidak boleh masuk konteks model. */
    public static boolean isPlaceholderHistory(String role, String content) {
        if (content == null) return true;
        String c = content.trim();
        if (c.isEmpty() || c.equals("…") || c.equals("...")) return true;
        if (!"assistant".equals(role)) return false;
        return c.startsWith("(jawaban kosong")
                || c.startsWith("Tugas masuk antrian agent")
                || c.startsWith("Model langsung berhenti tanpa jawaban")
                || c.startsWith("Model local tidak menghasilkan kata pertama")
                || c.startsWith("Generate local gagal")
                || c.startsWith("Dihentikan.");
    }

    /**
     * Generate selesai normal tapi nol token: model langsung mengeluarkan
     * token akhir (EOG). Bila prompt berasal dari template bawaan GGUF,
     * layak dicoba sekali lagi dengan fallback ChatML.
     */
    public static boolean shouldRetryWithChatMl(int rc, int tokenCount,
                                                boolean usedNativeTemplate,
                                                boolean alreadyRetried) {
        return rc == 0 && tokenCount == 0 && usedNativeTemplate && !alreadyRetried;
    }

    /** Pesan error watchdog yang jelas untuk user (bukan menggantung). */
    public static String watchdogMessage(long timeoutMs) {
        return "Model local tidak menghasilkan kata pertama dalam "
                + (timeoutMs / 1000) + " detik, jadi dihentikan agar tidak menggantung. "
                + "Ini bukan karena jaringan — mode local memang offline. "
                + "Coba lagi, mulai chat baru dengan pesan pendek, tutup aplikasi berat lain, "
                + "atau ganti model yang lebih kecil.";
    }

    /** Baris debug ringkas untuk status Model Local (buat screenshot). */
    public static String debugLine(String modelName, String stage, String detail,
                                   long epochMs) {
        java.text.SimpleDateFormat f =
                new java.text.SimpleDateFormat("HH:mm:ss", Locale.US);
        return "Debug local terakhir: " + (modelName == null ? "-" : modelName)
                + " • tahap " + stage + " • " + f.format(new java.util.Date(epochMs))
                + (detail == null || detail.isEmpty() ? "" : " • " + detail);
    }
}
