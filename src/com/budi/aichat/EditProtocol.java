package com.budi.aichat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Protokol edit file lewat chat: model diminta mengembalikan isi file revisi
 * UTUH di antara penanda unik, supaya aplikasi bisa mem-parse-nya dengan aman
 * dan menawarkan simpan. Tanpa penanda = jawaban chat biasa, tidak ada simpan.
 * Kelas ini murni Java (tanpa Android) supaya bisa dites di host.
 */
public final class EditProtocol {
    public static final String MARK_START = "===FILE-REVISI-MULAI===";
    public static final String MARK_END = "===FILE-REVISI-SELESAI===";
    public static final int MAX_FILE_BYTES = 512 * 1024;

    private static final String[] TEXT_EXT = {
            "txt", "md", "markdown", "java", "kt", "kts", "py", "js", "ts", "tsx", "jsx",
            "html", "htm", "css", "xml", "json", "csv", "tsv", "log", "sh", "bash", "lua",
            "c", "h", "cpp", "cc", "hpp", "cs", "go", "rs", "php", "rb", "swift", "sql",
            "yaml", "yml", "toml", "ini", "cfg", "conf", "properties", "gradle", "gitignore",
            "srt", "vtt", "tex", "r", "pl", "dart", "vue", "scss", "less"
    };

    private EditProtocol() {}

    public static boolean isSupportedTextFile(String name) {
        if (name == null) return false;
        String n = name.toLowerCase(Locale.US);
        int dot = n.lastIndexOf('.');
        if (dot < 0) return n.equals("dockerfile") || n.equals("makefile") || n.equals("readme");
        String ext = n.substring(dot + 1);
        for (String e : TEXT_EXT) if (e.equals(ext)) return true;
        return false;
    }

    /** Prompt edit: instruksi + isi file + aturan output ketat. */
    public static String buildEditPrompt(String fileName, String content, String instruction) {
        return "Tolong edit file berikut sesuai instruksi saya.\n\n"
                + "INSTRUKSI: " + instruction + "\n\n"
                + "ATURAN OUTPUT (wajib diikuti persis):\n"
                + "1. Tulis penjelasan singkat perubahanmu (maksimal 5 kalimat) di awal.\n"
                + "2. Setelah itu tulis baris penanda persis: " + MARK_START + "\n"
                + "3. Lalu isi file hasil revisi SECARA UTUH (seluruh file, bukan potongan/diff).\n"
                + "4. Akhiri dengan baris penanda persis: " + MARK_END + "\n"
                + "5. Jangan membungkus isi file revisi dengan blok kode markdown (```).\n"
                + "6. Jangan mengubah bagian yang tidak diminta instruksi.\n\n"
                + "NAMA FILE: " + fileName + "\n"
                + "ISI FILE SAAT INI:\n"
                + "----- AWAL FILE -----\n"
                + content
                + (content.endsWith("\n") ? "" : "\n")
                + "----- AKHIR FILE -----";
    }

    /** Prompt tanya isi file (tanpa edit). */
    public static String buildAskPrompt(String fileName, String content, String question) {
        return "Saya melampirkan file \"" + fileName + "\". Jawab pertanyaan saya "
                + "berdasarkan isi file ini.\n\nPERTANYAAN: " + question + "\n\n"
                + "ISI FILE:\n----- AWAL FILE -----\n"
                + content
                + (content.endsWith("\n") ? "" : "\n")
                + "----- AKHIR FILE -----";
    }

    /** Hasil parse jawaban model untuk edit file. */
    public static final class Parsed {
        public final String explanation; // teks di luar penanda (boleh kosong)
        public final String revised;     // null bila penanda tidak ditemukan

        Parsed(String explanation, String revised) {
            this.explanation = explanation;
            this.revised = revised;
        }
    }

    /**
     * Ambil isi revisi di antara penanda. Tahan banting terhadap variasi spasi
     * dan blok kode markdown yang membungkus. Bila penanda tidak lengkap,
     * revised = null (perlakukan sebagai chat biasa).
     */
    public static Parsed parseAnswer(String answer) {
        if (answer == null) return new Parsed("", null);
        int s = answer.indexOf(MARK_START);
        if (s < 0) return new Parsed(answer.trim(), null);
        int contentStart = s + MARK_START.length();
        int e = answer.indexOf(MARK_END, contentStart);
        if (e < 0) return new Parsed(answer.trim(), null);
        String revised = answer.substring(contentStart, e);
        // Buang newline tepat setelah penanda mulai / sebelum penanda selesai (satu saja).
        if (revised.startsWith("\r\n")) revised = revised.substring(2);
        else if (revised.startsWith("\n")) revised = revised.substring(1);
        if (revised.endsWith("\r\n")) revised = revised.substring(0, revised.length() - 2) + "\n";
        else if (!revised.endsWith("\n")) revised = revised + "\n";
        // Lepas bungkus blok kode bila model tetap memakainya.
        String trimmed = revised.trim();
        if (trimmed.startsWith("```") && trimmed.endsWith("```") && trimmed.length() > 6) {
            int firstNl = trimmed.indexOf('\n');
            int lastFence = trimmed.lastIndexOf("```");
            if (firstNl >= 0 && lastFence > firstNl) {
                revised = trimmed.substring(firstNl + 1, lastFence);
                if (!revised.endsWith("\n")) revised += "\n";
            }
        }
        String explanation = (answer.substring(0, s) + "\n" + answer.substring(e + MARK_END.length())).trim();
        return new Parsed(explanation, revised);
    }

    /**
     * Ringkasan diff baris sederhana: hitungan baris tambah/hapus + contoh
     * baris berubah (+/-). Memakai LCS untuk file kecil-menengah, fallback
     * hitung frekuensi baris untuk file sangat besar.
     */
    public static String diffSummary(String oldText, String newText, int maxShownLines) {
        String[] a = splitLines(oldText);
        String[] b = splitLines(newText);
        List<String> removed = new ArrayList<>();
        List<String> added = new ArrayList<>();
        if ((long) a.length * b.length <= 400_000L) {
            int[][] dp = new int[a.length + 1][b.length + 1];
            for (int i = a.length - 1; i >= 0; i--) {
                for (int j = b.length - 1; j >= 0; j--) {
                    dp[i][j] = a[i].equals(b[j]) ? dp[i + 1][j + 1] + 1
                            : Math.max(dp[i + 1][j], dp[i][j + 1]);
                }
            }
            int i = 0, j = 0;
            while (i < a.length && j < b.length) {
                if (a[i].equals(b[j])) { i++; j++; }
                else if (dp[i + 1][j] >= dp[i][j + 1]) removed.add(a[i++]);
                else added.add(b[j++]);
            }
            while (i < a.length) removed.add(a[i++]);
            while (j < b.length) added.add(b[j++]);
        } else {
            Map<String, Integer> countA = frequencies(a);
            Map<String, Integer> countB = frequencies(b);
            for (String line : a) {
                int inB = countB.getOrDefault(line, 0);
                if (inB > 0) countB.put(line, inB - 1);
                else removed.add(line);
            }
            for (String line : b) {
                int inA = countA.getOrDefault(line, 0);
                if (inA > 0) countA.put(line, inA - 1);
                else added.add(line);
            }
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Perubahan: +").append(added.size()).append(" baris, −")
                .append(removed.size()).append(" baris");
        sb.append(" (").append(a.length).append(" → ").append(b.length).append(" baris)\n");
        int shown = 0;
        for (String line : removed) {
            if (shown++ >= maxShownLines) break;
            sb.append("− ").append(truncateLine(line)).append('\n');
        }
        for (String line : added) {
            if (shown++ >= maxShownLines) break;
            sb.append("+ ").append(truncateLine(line)).append('\n');
        }
        int total = removed.size() + added.size();
        if (total > maxShownLines) {
            sb.append("… dan ").append(total - maxShownLines).append(" baris berubah lainnya.\n");
        }
        if (total == 0) sb.append("(Tidak ada perbedaan isi.)\n");
        return sb.toString().trim();
    }

    private static String[] splitLines(String s) {
        if (s == null || s.isEmpty()) return new String[0];
        String norm = s.replace("\r\n", "\n").replace('\r', '\n');
        if (norm.endsWith("\n")) norm = norm.substring(0, norm.length() - 1);
        if (norm.isEmpty()) return new String[0];
        return norm.split("\n", -1);
    }

    private static Map<String, Integer> frequencies(String[] lines) {
        Map<String, Integer> m = new HashMap<>();
        for (String l : lines) m.merge(l, 1, Integer::sum);
        return m;
    }

    private static String truncateLine(String line) {
        String t = line.replace("\t", "  ");
        return t.length() <= 140 ? t : t.substring(0, 140) + "…";
    }
}
