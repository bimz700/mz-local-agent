package com.budi.aichat;

import java.util.ArrayList;
import java.util.List;

/**
 * Pemangkasan konteks model local berdasarkan perkiraan token (v0.6).
 *
 * Masalah lama: tiap generate mengolah ulang riwayat apa adanya (KV cache
 * dibersihkan), jadi fase "berpikir" makin lama saat chat makin panjang —
 * terbukti di HP user: jawaban panjang masuk riwayat, pesan "halo"
 * berikutnya macet di prompt processing. Anggaran lama 60% n_ctx (1228
 * token) terlalu besar untuk CPU HP. v1.3 anggaran 640 pun masih macet 0/595
 * selama 1 menit di HP user; v1.4 maks ~320 token model kecil,
 * pesan riwayat panjang dipotong tengahnya, pesan lama dibuang dari yang paling tua,
 * system + pesan terakhir dipertahankan. Perkiraan token kasar:
 * ~3,5 karakter/token + overhead template per pesan; batas keras tetap
 * dicek native (prompt >= n_ctx).
 */
public final class ContextTrimmer {
    private ContextTrimmer() {}

    public static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) return 0;
        // Campuran kata & karakter: ambil yang lebih besar agar aman.
        int byChars = (int) Math.ceil(text.length() / 3.5);
        int words = 0;
        boolean inWord = false;
        for (int i = 0; i < text.length(); i++) {
            boolean ws = Character.isWhitespace(text.charAt(i));
            if (!ws && !inWord) words++;
            inWord = !ws;
        }
        int byWords = (int) Math.ceil(words * 1.4);
        return Math.max(byChars, byWords);
    }

    /** Anggaran token prompt default (model kecil): maks 320 (v1.4). */
    public static int promptBudget(int nCtx) {
        return promptBudget(nCtx, 0);
    }

    /**
     * Anggaran token prompt adaptif ukuran model. Prompt processing di CPU
     * HP adalah biaya token pertama; model besar lebih lambat per token,
     * jadi anggarannya lebih kecil.
     */
    public static int promptBudget(int nCtx, long modelBytes) {
        int cap = modelBytes <= 2L * 1024 * 1024 * 1024 ? 320
                : modelBytes <= 5L * 1024 * 1024 * 1024 ? 256 : 192;
        return Math.max(160, Math.min(cap, (int) (nCtx * 0.60)));
    }

    /** Potong tengah teks agar estimasinya <= maxTokens (kepala+ekor dipertahankan). */
    static String truncateMiddle(String text, int maxTokens) {
        if (text == null || estimateTokens(text) <= maxTokens) return text;
        String marker = "\n[…dipotong agar cepat…]\n";
        int charBudget = Math.max(64, maxTokens * 3 - marker.length());
        if (text.length() <= charBudget) return text;
        int head = charBudget * 3 / 5;
        int tail = charBudget - head;
        return text.substring(0, head) + marker
                + text.substring(text.length() - tail);
    }

    public static final class Trimmed {
        public final List<String> roles = new ArrayList<>();
        public final List<String> contents = new ArrayList<>();
        public int estimatedTokens;
        public int droppedMessages;
        public int truncatedMessages;
    }

    /**
     * Susun pesan untuk model local: [system?] + riwayat terpangkas.
     * @param history pasangan {role, content}; elemen terakhir adalah pesan
     *                user terbaru (selalu dipertahankan utuh).
     * @param augmentedLast bila non-null, menggantikan isi pesan terakhir
     *                (mis. prompt edit file berisi isi file).
     */
    public static Trimmed trimForLocal(String system, List<String[]> history,
                                       String augmentedLast, int nCtx) {
        return trimForLocal(system, history, augmentedLast, nCtx, 0);
    }

    public static Trimmed trimForLocal(String system, List<String[]> history,
                                       String augmentedLast, int nCtx, long modelBytes) {
        Trimmed out = new Trimmed();
        int budget = promptBudget(nCtx, modelBytes);
        int overheadPerMsg = 8; // penanda template chat per pesan
        int perMsgCap = 120;    // satu pesan riwayat panjang tidak boleh mendominasi

        String systemText = (system == null || system.trim().isEmpty())
                ? null : truncateMiddle(system.trim(), 80);
        int systemTokens = systemText == null
                ? 0 : estimateTokens(systemText) + overheadPerMsg;

        // Buang placeholder/error dari riwayat (jawaban kosong, antrian
        // agent) agar tidak ikut prompt, dan runtuhkan pesan user
        // beruntun (user menekan kirim berkali-kali saat generate jalan)
        // menjadi pesan terakhir run-nya saja.
        java.util.List<String[]> filtered = new java.util.ArrayList<>();
        for (int i = 0; i < history.size(); i++) {
            String[] m = history.get(i);
            boolean isLastMsg = i == history.size() - 1;
            if (!isLastMsg && LocalGenLogic.isPlaceholderHistory(m[0], m[1])) {
                out.droppedMessages++;
                continue;
            }
            if (!filtered.isEmpty() && "user".equals(m[0])
                    && "user".equals(filtered.get(filtered.size() - 1)[0])
                    && augmentedLast == null) {
                filtered.set(filtered.size() - 1, m);
                out.droppedMessages++;
                continue;
            }
            filtered.add(m);
        }
        history = filtered;

        // Siapkan isi tiap pesan: riwayat non-terakhir dipotong per pesan,
        // pesan terakhir utuh kecuali raksasa tanpa augmented (edit file
        // lewat augmented tetap utuh, progres+watchdog yang menjaga).
        int n = history.size();
        String[] prepared = new String[n];
        for (int i = 0; i < n; i++) {
            boolean isLast = i == n - 1;
            String content = (isLast && augmentedLast != null)
                    ? augmentedLast : history.get(i)[1];
            if (!isLast) {
                String t = truncateMiddle(content, perMsgCap);
                if (!t.equals(content)) out.truncatedMessages++;
                content = t;
            } else if (augmentedLast == null) {
                int room = Math.max(128, budget - systemTokens - overheadPerMsg);
                String t = truncateMiddle(content, room);
                if (!t.equals(content)) out.truncatedMessages++;
                content = t;
            }
            prepared[i] = content;
        }

        // Hitung dari pesan terakhir ke belakang sampai anggaran habis.
        int used = systemTokens;
        int keepFrom = n;
        for (int i = n - 1; i >= 0; i--) {
            int cost = estimateTokens(prepared[i]) + overheadPerMsg;
            boolean isLast = i == n - 1;
            if (!isLast && used + cost > budget) break;
            used += cost;
            keepFrom = i;
            if (isLast && used > budget) break; // augmented raksasa: native yang menolak
        }
        out.droppedMessages += keepFrom;
        out.estimatedTokens = used;

        if (systemText != null) {
            out.roles.add("system");
            out.contents.add(systemText);
        }
        for (int i = keepFrom; i < n; i++) {
            out.roles.add(history.get(i)[0]);
            out.contents.add(prepared[i]);
        }
        return out;
    }

    private static String fmtNum(int n) {
        return java.text.NumberFormat.getIntegerInstance(
                new java.util.Locale("id", "ID")).format(n);
    }

    /**
     * Meter token local ringkas (v0.8). Token prompt adalah perkiraan
     * tokenizer kasar (dilabeli), token jawaban hitungan callback native,
     * konteks = prompt + jawaban dari kapasitas n_ctx. Local tidak ada
     * biaya/kuota token; ini murni info pemakaian konteks + kecepatan.
     */
    public static String tokenMeter(int promptTokensEst, int generatedTokens,
                                    int nCtx, double tokensPerSec, double firstTokenSec) {
        int used = Math.min(nCtx, promptTokensEst + generatedTokens);
        StringBuilder sb = new StringBuilder("Token local: prompt ~")
                .append(fmtNum(promptTokensEst)).append(" (perkiraan), jawaban ")
                .append(fmtNum(generatedTokens))
                .append(", konteks ").append(fmtNum(used)).append("/")
                .append(fmtNum(nCtx));
        if (tokensPerSec > 0) {
            sb.append(String.format(java.util.Locale.US, ", %.1f token/detik", tokensPerSec));
        }
        if (firstTokenSec > 0) {
            sb.append(String.format(java.util.Locale.US, ", kata pertama %.1f dtk", firstTokenSec));
        }
        sb.append(".");
        return sb.toString();
    }

    /** Panjang jawaban local dari pengaturan: 0=Singkat, 1=Normal, 2=Panjang. */
    public static int maxTokensForSetting(int setting) {
        if (setting <= 0) return 256;
        if (setting >= 2) return 1024;
        return 512;
    }
}
