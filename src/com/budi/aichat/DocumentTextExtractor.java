package com.budi.aichat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Ekstrak teks dari dokumen lampiran (v1.9.0), murni Java tanpa library
 * tambahan (aman di host test maupun Android):
 * - PDF: content stream (polos maupun FlateDecode) diurai operator teks
 *   Tj/TJ/'/" + perpindahan baris Td/TD/T*. PDF hasil scan (gambar saja)
 *   dan PDF berpassword menghasilkan error manusiawi, bukan teks kosong.
 *   Catatan jujur: font dengan encoding kustom tanpa ToUnicode bisa
 *   menghasilkan sebagian karakter meleset; teks umum (WinAnsi/UTF-16BE)
 *   terbaca benar.
 * - DOCX: zip -> word/document.xml -> teks w:t, tab/baris baru/paragraf/
 *   tabel dipertahankan, entity XML di-decode.
 * - TXT/MD/CSV/JSON: decode UTF-8/UTF-16 (BOM & pola NUL dikenali).
 * - DOC lama (OLE), XLS/XLSX/PPT/PPTX/ODT/RTF/dll: error manusiawi yang
 *   menyarankan simpan ulang sebagai DOCX/PDF.
 *
 * Batas aman anti-OOM/zip-bomb: input maks {@link #MAX_INPUT_BYTES},
 * hasil maks {@link #MAX_TEXT_CHARS} karakter (Result.truncated=true bila
 * dipangkas), hasil inflate per-stream/entry & total dibatasi.
 */
public final class DocumentTextExtractor {
    public static final int MAX_INPUT_BYTES = 15 * 1024 * 1024;
    /** Alias MAX_INPUT_BYTES (dipakai pemilih lampiran UI). */
    public static final int MAX_BYTES = MAX_INPUT_BYTES;
    public static final int MAX_TEXT_CHARS = 200_000;
    private static final int MAX_INFLATED_PER_STREAM = 16 * 1024 * 1024;
    private static final int MAX_INFLATED_TOTAL = 48 * 1024 * 1024;
    private static final int MAX_ZIP_ENTRIES = 2000;

    private static final String[] SUPPORTED_EXT = {
            "pdf", "docx", "txt", "md", "markdown", "csv", "json"
    };

    /** Error dengan pesan siap tampil ke user (bahasa manusia). */
    public static final class ExtractException extends Exception {
        public ExtractException(String message) {
            super(message);
        }
    }

    public static final class Result {
        public final String text;
        public final String fileName;
        /** "pdf" | "docx" | "txt" | "md" | "csv" | "json" */
        public final String format;
        /** True bila teks dipangkas karena melewati batas karakter. */
        public final boolean truncated;
        public final int inputBytes;

        Result(String text, String fileName, String format,
               boolean truncated, int inputBytes) {
            this.text = text;
            this.fileName = fileName;
            this.format = format;
            this.truncated = truncated;
            this.inputBytes = inputBytes;
        }
    }

    private DocumentTextExtractor() {}

    // ---------------- API publik ----------------
    public static boolean isSupported(String fileName) {
        String ext = extensionOf(fileName);
        for (String e : SUPPORTED_EXT) if (e.equals(ext)) return true;
        return false;
    }

    public static String[] supportedExtensions() {
        return SUPPORTED_EXT.clone();
    }

    /** MIME type untuk Intent.EXTRA_MIME_TYPES pemilih file lampiran. */
    public static String[] mimeTypesForPicker() {
        return new String[]{
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "text/plain",
                "text/markdown",
                "text/csv",
                "application/json"
        };
    }

    /** Ekstensi huruf kecil tanpa titik; "" bila tidak ada. */
    public static String extensionOf(String fileName) {
        if (fileName == null) return "";
        String name = fileName.trim().toLowerCase(Locale.US);
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) name = name.substring(slash + 1);
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1);
    }

    public static Result extract(File file) throws ExtractException {
        if (file == null || !file.exists()) {
            throw new ExtractException("File dokumen tidak ditemukan.");
        }
        if (file.length() > MAX_INPUT_BYTES) throw tooLarge(file.length());
        try (InputStream in = new FileInputStream(file)) {
            return extract(in, file.getName());
        } catch (ExtractException e) {
            throw e;
        } catch (Exception e) {
            throw new ExtractException("File dokumen tidak bisa dibaca: " + e.getMessage());
        }
    }

    /** Baca stream sampai batas aman (tidak menelan file raksasa ke memori). */
    public static Result extract(InputStream in, String fileName) throws ExtractException {
        if (in == null) throw new ExtractException("File dokumen tidak bisa dibaca.");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > MAX_INPUT_BYTES) throw tooLarge(out.size());
            }
            return extract(out.toByteArray(), fileName);
        } catch (ExtractException e) {
            throw e;
        } catch (Exception e) {
            throw new ExtractException("File dokumen tidak bisa dibaca: " + e.getMessage());
        }
    }

    public static Result extract(byte[] data, String fileName) throws ExtractException {
        return extract(data, fileName, MAX_TEXT_CHARS);
    }

    /**
     * Varian ringkas untuk lampiran chat: langsung teksnya.
     * Bila dipangkas, catatan pemangkasan ditambahkan di akhir teks.
     * Melempar ExtractException berpesan manusiawi bila gagal.
     */
    public static String extract(String fileName, byte[] data) throws ExtractException {
        Result r = extract(data, fileName, MAX_TEXT_CHARS);
        if (!r.truncated) return r.text;
        return r.text + "\n\n[Teks dokumen dipangkas di "
                + MAX_TEXT_CHARS + " karakter pertama agar muat konteks model.]";
    }

    public static Result extract(byte[] data, String fileName, int maxTextChars)
            throws ExtractException {
        String name = fileName == null || fileName.trim().isEmpty()
                ? "dokumen" : fileName.trim();
        if (data == null || data.length == 0) {
            throw new ExtractException("File " + name + " kosong, tidak ada teksnya.");
        }
        if (data.length > MAX_INPUT_BYTES) throw tooLarge(data.length);
        int cap = maxTextChars > 0 ? maxTextChars : MAX_TEXT_CHARS;
        String ext = extensionOf(name);

        // Format lama/tidak didukung yang dikenal: pesan spesifik, jangan
        // coba-coba diurai sebagai teks (hasilnya sampah biner).
        if ("doc".equals(ext) || isOle(data)) {
            throw new ExtractException("File .doc (Word format lama) belum bisa dibaca. "
                    + "Buka file-nya di Word/Google Docs, simpan ulang sebagai .docx "
                    + "atau PDF, lalu lampirkan lagi ya.");
        }
        if (isKnownUnsupported(ext)) {
            throw new ExtractException("Format ." + ext + " belum didukung untuk dibaca "
                    + "sebagai dokumen. Yang didukung: PDF, DOCX, TXT, MD, CSV, dan JSON. "
                    + "Coba simpan/ekspor ulang file-nya ke salah satu format itu ya.");
        }

        // Sniffing isi menang atas nama (file bisa salah ekstensi).
        if (isPdf(data)) return finish(extractPdf(data, name), name, "pdf", cap, data.length);
        if (isZip(data)) return finish(extractDocx(data, name), name, "docx", cap, data.length);
        if ("pdf".equals(ext)) {
            throw new ExtractException("File " + name + " sepertinya bukan PDF yang valid "
                    + "atau rusak, jadi teksnya tidak bisa dibaca.");
        }
        if ("docx".equals(ext)) {
            throw new ExtractException("File " + name + " sepertinya bukan DOCX yang valid "
                    + "atau rusak, jadi teksnya tidak bisa dibaca.");
        }
        if (isTextExt(ext) || ext.isEmpty()) {
            String format = ext.isEmpty() ? "txt" : ("markdown".equals(ext) ? "md" : ext);
            return finish(decodeText(data, name), name, format, cap, data.length);
        }
        throw new ExtractException("Format file " + name + " belum didukung untuk dibaca "
                + "sebagai dokumen. Yang didukung: PDF, DOCX, TXT, MD, CSV, dan JSON.");
    }

    private static ExtractException tooLarge(long bytes) {
        return new ExtractException("File dokumen terlalu besar (" + humanSize(bytes)
                + "). Batasnya " + humanSize(MAX_INPUT_BYTES)
                + " supaya HP tidak kehabisan memori. Potong/kompres filenya dulu ya.");
    }

    private static String humanSize(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return String.format(Locale.US, "%.0f KB", bytes / 1024.0);
        return String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024));
    }

    private static Result finish(String raw, String name, String format,
                                 int cap, int inputBytes) throws ExtractException {
        String text = cleanup(raw);
        if (text.isEmpty()) {
            throw new ExtractException("Tidak ada teks yang bisa dibaca dari " + name + ".");
        }
        boolean truncated = text.length() > cap;
        if (truncated) text = text.substring(0, cap).trim();
        return new Result(text, name, format, truncated, inputBytes);
    }

    /** Rapikan spasi ujung baris + baris kosong beruntun (maks satu). */
    private static String cleanup(String raw) {
        if (raw == null) return "";
        String s = raw.replace("\r\n", "\n").replace('\r', '\n');
        StringBuilder sb = new StringBuilder(s.length());
        int blankRun = 0;
        for (String line : s.split("\n", -1)) {
            String t = rtrim(line);
            if (t.trim().isEmpty()) {
                blankRun++;
                if (blankRun > 1) continue;
                if (sb.length() == 0) continue;
                sb.append('\n');
            } else {
                blankRun = 0;
                if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n') sb.append('\n');
                sb.append(t);
            }
        }
        return sb.toString().trim();
    }

    private static String rtrim(String s) {
        int end = s.length();
        while (end > 0 && (s.charAt(end - 1) == ' ' || s.charAt(end - 1) == '\t')) end--;
        return s.substring(0, end);
    }

    // ---------------- deteksi format ----------------
    private static boolean isPdf(byte[] d) {
        int limit = Math.min(d.length, 1024);
        for (int i = 0; i + 4 < limit; i++) {
            if (d[i] == '%' && d[i + 1] == 'P' && d[i + 2] == 'D' && d[i + 3] == 'F'
                    && d[i + 4] == '-') return true;
        }
        return false;
    }

    private static boolean isZip(byte[] d) {
        return d.length >= 4 && d[0] == 'P' && d[1] == 'K'
                && (d[2] == 3 || d[2] == 5 || d[2] == 7) && (d[3] == 4 || d[3] == 6 || d[3] == 8);
    }

    private static boolean isOle(byte[] d) {
        int[] magic = {0xD0, 0xCF, 0x11, 0xE0, 0xA1, 0xB1, 0x1A, 0xE1};
        if (d.length < magic.length) return false;
        for (int i = 0; i < magic.length; i++) {
            if ((d[i] & 0xFF) != magic[i]) return false;
        }
        return true;
    }

    private static boolean isTextExt(String ext) {
        return "txt".equals(ext) || "md".equals(ext) || "markdown".equals(ext)
                || "csv".equals(ext) || "json".equals(ext);
    }

    private static boolean isKnownUnsupported(String ext) {
        switch (ext) {
            case "xls": case "xlsx": case "ppt": case "pptx":
            case "odt": case "ods": case "odp": case "rtf": case "epub":
            case "zip": case "rar": case "7z": case "tar": case "gz":
            case "png": case "jpg": case "jpeg": case "gif": case "webp":
            case "mp3": case "mp4": case "wav": case "ogg": case "exe": case "apk":
                return true;
            default:
                return false;
        }
    }

    // ---------------- teks polos ----------------
    private static String decodeText(byte[] data, String name) throws ExtractException {
        // BOM
        if (data.length >= 3 && (data[0] & 0xFF) == 0xEF
                && (data[1] & 0xFF) == 0xBB && (data[2] & 0xFF) == 0xBF) {
            return new String(data, 3, data.length - 3, StandardCharsets.UTF_8);
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xFE) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16LE);
        }
        if (data.length >= 2 && (data[0] & 0xFF) == 0xFE && (data[1] & 0xFF) == 0xFF) {
            return new String(data, 2, data.length - 2, StandardCharsets.UTF_16BE);
        }
        // UTF-16 tanpa BOM: separuh byte NUL berpola.
        int sample = Math.min(data.length, 4096);
        int nulEven = 0, nulOdd = 0, nulTotal = 0;
        for (int i = 0; i < sample; i++) {
            if (data[i] == 0) {
                nulTotal++;
                if (i % 2 == 0) nulEven++; else nulOdd++;
            }
        }
        if (sample >= 4 && nulOdd > sample / 4 && nulEven == 0) {
            return new String(data, StandardCharsets.UTF_16LE);
        }
        if (sample >= 4 && nulEven > sample / 4 && nulOdd == 0) {
            return new String(data, StandardCharsets.UTF_16BE);
        }
        int control = 0;
        for (int i = 0; i < sample; i++) {
            int b = data[i] & 0xFF;
            if ((b < 0x20 && b != '\t' && b != '\n' && b != '\r') || b == 0x7F) control++;
        }
        if (nulTotal > Math.max(4, sample / 20) || control > Math.max(4, sample / 20)) {
            throw new ExtractException("File " + name + " sepertinya biner, bukan teks, "
                    + "jadi tidak bisa dibaca sebagai dokumen.");
        }
        return new String(data, StandardCharsets.UTF_8);
    }

    // ---------------- DOCX ----------------
    private static String extractDocx(byte[] data, String name) throws ExtractException {
        byte[] documentXml = null;
        long skippedTotal = 0;
        int entries = 0;
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            byte[] buf = new byte[32 * 1024];
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries > MAX_ZIP_ENTRIES) {
                    throw new ExtractException("File " + name + " isinya terlalu banyak "
                            + "bagian, jadi tidak dibaca demi keamanan.");
                }
                boolean wanted = "word/document.xml".equals(entry.getName());
                ByteArrayOutputStream out = wanted ? new ByteArrayOutputStream() : null;
                int n;
                while ((n = zip.read(buf)) != -1) {
                    if (wanted) {
                        out.write(buf, 0, n);
                        if (out.size() > MAX_INFLATED_PER_STREAM) {
                            throw new ExtractException("Isi dokumen " + name
                                    + " terlalu besar untuk dibaca di HP.");
                        }
                    } else {
                        skippedTotal += n;
                        if (skippedTotal > MAX_INFLATED_TOTAL) {
                            throw new ExtractException("File " + name
                                    + " terlalu besar setelah dibuka, jadi tidak dibaca "
                                    + "demi keamanan.");
                        }
                    }
                }
                if (wanted) documentXml = out.toByteArray();
                zip.closeEntry();
            }
        } catch (ExtractException e) {
            throw e;
        } catch (Exception e) {
            throw new ExtractException("File " + name + " tidak bisa dibuka sebagai DOCX "
                    + "(mungkin rusak). Coba ekspor ulang dokumennya ya.");
        }
        if (documentXml == null) {
            throw new ExtractException("File " + name + " bukan dokumen Word (.docx) "
                    + "yang bisa dibaca — mungkin itu spreadsheet/presentasi yang "
                    + "diganti namanya. Simpan ulang sebagai .docx atau PDF ya.");
        }
        return parseDocumentXml(new String(documentXml, StandardCharsets.UTF_8));
    }

    /**
     * Urai word/document.xml tanpa parser XML platform (jalan di host test):
     * ambil teks w:t, w:tab -> tab, w:br/w:cr -> baris baru, akhir paragraf
     * -> baris baru, akhir sel tabel -> tab, akhir baris tabel -> baris baru.
     * Field code (w:instrText) dan teks terhapus (w:delText) dilewati.
     */
    static String parseDocumentXml(String xml) {
        StringBuilder sb = new StringBuilder(xml.length() / 4);
        boolean inText = false;
        int cellDepth = 0;
        int i = 0;
        int len = xml.length();
        while (i < len) {
            int lt = xml.indexOf('<', i);
            if (lt < 0) {
                if (inText) sb.append(decodeXmlEntities(xml.substring(i)));
                break;
            }
            if (inText && lt > i) {
                sb.append(decodeXmlEntities(xml.substring(i, lt)));
            }
            if (xml.startsWith("<!--", lt)) {
                int end = xml.indexOf("-->", lt + 4);
                i = end < 0 ? len : end + 3;
                continue;
            }
            if (xml.startsWith("<![CDATA[", lt)) {
                int end = xml.indexOf("]]>", lt + 9);
                if (inText) {
                    sb.append(end < 0 ? xml.substring(lt + 9) : xml.substring(lt + 9, end));
                }
                i = end < 0 ? len : end + 3;
                continue;
            }
            int gt = xml.indexOf('>', lt);
            if (gt < 0) break;
            String tag = xml.substring(lt + 1, gt).trim();
            i = gt + 1;
            boolean closing = tag.startsWith("/");
            if (closing) tag = tag.substring(1).trim();
            boolean selfClosing = tag.endsWith("/");
            if (selfClosing) tag = tag.substring(0, tag.length() - 1).trim();
            int space = indexOfWhitespace(tag);
            String qname = space >= 0 ? tag.substring(0, space) : tag;
            String local = qname;
            int colon = qname.lastIndexOf(':');
            if (colon >= 0) local = qname.substring(colon + 1);

            if ("t".equals(local)) {
                inText = !closing && !selfClosing;
            } else if (!closing && "tab".equals(local)) {
                sb.append('\t');
            } else if (!closing && ("br".equals(local) || "cr".equals(local))) {
                sb.append('\n');
            } else if (!closing && !selfClosing && "tc".equals(local)) {
                cellDepth++;
            } else if (closing && "p".equals(local)) {
                if (cellDepth == 0) sb.append('\n');
            } else if (closing && "tc".equals(local)) {
                if (cellDepth > 0) cellDepth--;
                sb.append('\t');
            } else if (closing && "tr".equals(local)) {
                sb.append('\n');
            }
        }
        return sb.toString();
    }

    private static int indexOfWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r') return i;
        }
        return -1;
    }

    static String decodeXmlEntities(String s) {
        if (s.indexOf('&') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c != '&') {
                sb.append(c);
                i++;
                continue;
            }
            int semi = s.indexOf(';', i);
            if (semi < 0 || semi - i > 12) {
                sb.append(c);
                i++;
                continue;
            }
            String ent = s.substring(i + 1, semi);
            String decoded = null;
            switch (ent) {
                case "amp": decoded = "&"; break;
                case "lt": decoded = "<"; break;
                case "gt": decoded = ">"; break;
                case "quot": decoded = "\""; break;
                case "apos": decoded = "'"; break;
                default:
                    try {
                        int code;
                        if (ent.startsWith("#x") || ent.startsWith("#X")) {
                            code = Integer.parseInt(ent.substring(2), 16);
                        } else if (ent.startsWith("#")) {
                            code = Integer.parseInt(ent.substring(1));
                        } else {
                            code = -1;
                        }
                        if (code >= 0 && code <= 0x10FFFF) {
                            decoded = new String(Character.toChars(code));
                        }
                    } catch (Exception ignored) {}
                    break;
            }
            if (decoded == null) {
                sb.append(s, i, semi + 1);
            } else {
                sb.append(decoded);
            }
            i = semi + 1;
        }
        return sb.toString();
    }

    // ---------------- PDF ----------------
    private static String extractPdf(byte[] data, String name) throws ExtractException {
        // ISO-8859-1: byte 0-255 -> char 0-255, aman untuk pencarian keyword.
        String raw = new String(data, StandardCharsets.ISO_8859_1);
        StringBuilder all = new StringBuilder();
        long inflatedTotal = 0;
        int pos = 0;
        while (pos < raw.length()) {
            int streamIdx = findStreamKeyword(raw, pos);
            if (streamIdx < 0) break;
            int dataStart = streamIdx + "stream".length();
            // Keyword stream diikuti CRLF atau LF (spesifikasi PDF).
            if (dataStart < raw.length() && raw.charAt(dataStart) == '\r') dataStart++;
            if (dataStart < raw.length() && raw.charAt(dataStart) == '\n') dataStart++;

            String dict = raw.substring(Math.max(0, streamIdx - 4096), streamIdx);
            int declaredLength = declaredStreamLength(dict);
            int dataEnd;
            int afterStream;
            if (declaredLength > 0 && dataStart + declaredLength <= data.length) {
                dataEnd = dataStart + declaredLength;
                int endIdx = raw.indexOf("endstream", dataEnd);
                afterStream = endIdx < 0 ? raw.length() : endIdx + "endstream".length();
            } else {
                int endIdx = raw.indexOf("endstream", dataStart);
                if (endIdx < 0) break;
                dataEnd = endIdx;
                // Buang EOL tepat sebelum endstream.
                if (dataEnd > dataStart && raw.charAt(dataEnd - 1) == '\n') dataEnd--;
                if (dataEnd > dataStart && raw.charAt(dataEnd - 1) == '\r') dataEnd--;
                afterStream = endIdx + "endstream".length();
            }
            pos = afterStream;

            if (isNonContentStream(dict)) continue;
            byte[] streamBytes = new byte[Math.max(0, dataEnd - dataStart)];
            System.arraycopy(data, dataStart, streamBytes, 0, streamBytes.length);

            byte[] content;
            if (dict.contains("/FlateDecode") || dict.contains("/Fl ")) {
                content = inflate(streamBytes);
                if (content == null) continue;
                inflatedTotal += content.length;
                if (inflatedTotal > MAX_INFLATED_TOTAL) break;
            } else if (dict.contains("/Filter")) {
                // DCTDecode (gambar), JBIG2, CCITT, LZW, ASCII85, dll: bukan teks.
                continue;
            } else {
                content = streamBytes;
            }
            String text = extractPdfContentText(content);
            if (!text.trim().isEmpty()) {
                if (all.length() > 0) all.append('\n');
                all.append(text.trim());
                if (all.length() > MAX_TEXT_CHARS * 2) break;
            }
        }

        String result = all.toString().trim();
        if (result.isEmpty()) {
            if (raw.contains("/Encrypt")) {
                throw new ExtractException("PDF " + name + " terkunci password/terenkripsi, "
                        + "jadi teksnya tidak bisa dibaca. Buka kuncinya dulu atau "
                        + "kirim versi tanpa password ya.");
            }
            throw new ExtractException("Tidak ada teks yang bisa dibaca dari PDF " + name
                    + " — kemungkinan isinya hasil scan/gambar. Coba kirim halamannya "
                    + "sebagai foto, atau pakai PDF yang teksnya bisa diseleksi.");
        }
        return result;
    }

    private static int findStreamKeyword(String raw, int from) {
        int idx = from;
        while (true) {
            idx = raw.indexOf("stream", idx);
            if (idx < 0) return -1;
            boolean isEnd = idx >= 3 && raw.startsWith("end", idx - 3);
            int after = idx + "stream".length();
            char next = after < raw.length() ? raw.charAt(after) : '\0';
            if (!isEnd && (next == '\n' || next == '\r')) return idx;
            idx = after;
        }
    }

    /** /Length langsung (bukan referensi tak langsung "12 0 R"); -1 bila tidak ada. */
    private static int declaredStreamLength(String dict) {
        int idx = dict.lastIndexOf("/Length");
        if (idx < 0) return -1;
        int i = idx + "/Length".length();
        // Hindari /Length1 (font file) dsb.
        if (i < dict.length() && Character.isLetterOrDigit(dict.charAt(i))) return -1;
        while (i < dict.length() && Character.isWhitespace(dict.charAt(i))) i++;
        int start = i;
        while (i < dict.length() && Character.isDigit(dict.charAt(i))) i++;
        if (start == i) return -1;
        long value;
        try {
            value = Long.parseLong(dict.substring(start, i));
        } catch (Exception e) {
            return -1;
        }
        // Bentuk tak langsung: "/Length 12 0 R" -> angka pertama nomor objek.
        int j = i;
        while (j < dict.length() && Character.isWhitespace(dict.charAt(j))) j++;
        int k = j;
        while (k < dict.length() && Character.isDigit(dict.charAt(k))) k++;
        if (k > j) {
            int m = k;
            while (m < dict.length() && Character.isWhitespace(dict.charAt(m))) m++;
            if (m < dict.length() && dict.charAt(m) == 'R') return -1;
        }
        if (value <= 0 || value > MAX_INPUT_BYTES) return -1;
        return (int) value;
    }

    private static boolean isNonContentStream(String dict) {
        return dict.contains("/Subtype /Image") || dict.contains("/Subtype/Image")
                || dict.contains("/Type /ObjStm") || dict.contains("/Type/ObjStm")
                || dict.contains("/Type /XRef") || dict.contains("/Type/XRef")
                || dict.contains("/Type /Metadata") || dict.contains("/Type/Metadata")
                || dict.contains("/Length1") || dict.contains("/FontFile");
    }

    /** Inflate FlateDecode (zlib; fallback raw deflate). Null bila gagal. */
    private static byte[] inflate(byte[] data) {
        byte[] out = inflateWith(data, null);
        if (out != null) return out;
        return inflateWith(data, new Inflater(true));
    }

    private static byte[] inflateWith(byte[] data, Inflater inflater) {
        try (InflaterInputStream in = inflater == null
                ? new InflaterInputStream(new ByteArrayInputStream(data))
                : new InflaterInputStream(new ByteArrayInputStream(data), inflater)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[32 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > MAX_INFLATED_PER_STREAM) {
                    // Stream raksasa: pakai yang sudah terbaca, jangan OOM.
                    break;
                }
            }
            return out.size() == 0 ? null : out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Urai content stream PDF: kumpulkan teks dari Tj/TJ/'/" dan baris baru
     * dari Td/TD (geser vertikal)/T* /ET. Operand lain diabaikan.
     */
    static String extractPdfContentText(byte[] content) {
        String s = new String(content, StandardCharsets.ISO_8859_1);
        StringBuilder out = new StringBuilder();
        List<Object> operands = new ArrayList<>();
        int i = 0;
        int len = s.length();
        while (i < len) {
            char c = s.charAt(i);
            if (c == '%') {
                while (i < len && s.charAt(i) != '\n' && s.charAt(i) != '\r') i++;
                continue;
            }
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '(') {
                ParseResult r = parseLiteralString(s, i);
                operands.add(r.bytes);
                i = r.next;
                continue;
            }
            if (c == '<') {
                if (i + 1 < len && s.charAt(i + 1) == '<') {
                    i = skipDict(s, i);
                    operands.add(null);
                } else {
                    ParseResult r = parseHexString(s, i);
                    operands.add(r.bytes);
                    i = r.next;
                }
                continue;
            }
            if (c == '[') {
                ParseResult r = parseArray(s, i);
                operands.add(r.array);
                i = r.next;
                continue;
            }
            if (c == '/') {
                int j = i + 1;
                while (j < len && !isDelimiter(s.charAt(j))) j++;
                operands.add(s.substring(i, j));
                i = j;
                continue;
            }
            if (isNumberStart(s, i)) {
                int j = i;
                while (j < len && "0123456789.+-".indexOf(s.charAt(j)) >= 0) j++;
                try {
                    operands.add(Double.parseDouble(s.substring(i, j)));
                } catch (Exception ignored) {
                    operands.add(null);
                }
                i = j;
                continue;
            }
            // Operator / kata lain.
            int j = i;
            while (j < len && !isDelimiter(s.charAt(j))) j++;
            if (j == i) {
                i++;
                continue;
            }
            String op = s.substring(i, j);
            i = j;
            applyPdfOperator(op, operands, out);
            operands.clear();
            if (out.length() > MAX_TEXT_CHARS * 2) break;
        }
        return out.toString();
    }

    private static void applyPdfOperator(String op, List<Object> operands,
                                         StringBuilder out) {
        switch (op) {
            case "Tj": {
                byte[] b = lastBytes(operands);
                if (b != null) out.append(decodePdfString(b));
                break;
            }
            case "'":
            case "\"": {
                byte[] b = lastBytes(operands);
                if (b != null) {
                    ensureNewline(out);
                    out.append(decodePdfString(b));
                }
                break;
            }
            case "TJ": {
                Object arr = operands.isEmpty() ? null : operands.get(operands.size() - 1);
                if (arr instanceof List) {
                    for (Object el : (List<?>) arr) {
                        if (el instanceof byte[]) {
                            out.append(decodePdfString((byte[]) el));
                        } else if (el instanceof Double) {
                            // Angka TJ negatif besar = celah antar-kata.
                            if ((Double) el < -120) ensureSpace(out);
                        }
                    }
                }
                break;
            }
            case "Td":
            case "TD": {
                Double ty = lastNumber(operands);
                if (ty != null && ty != 0) ensureNewline(out);
                else ensureSpace(out);
                break;
            }
            case "T*":
            case "ET":
                ensureNewline(out);
                break;
            default:
                break;
        }
    }

    private static byte[] lastBytes(List<Object> operands) {
        for (int i = operands.size() - 1; i >= 0; i--) {
            if (operands.get(i) instanceof byte[]) return (byte[]) operands.get(i);
        }
        return null;
    }

    private static Double lastNumber(List<Object> operands) {
        for (int i = operands.size() - 1; i >= 0; i--) {
            if (operands.get(i) instanceof Double) return (Double) operands.get(i);
        }
        return null;
    }

    private static void ensureNewline(StringBuilder out) {
        if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') out.append('\n');
    }

    private static void ensureSpace(StringBuilder out) {
        if (out.length() > 0) {
            char last = out.charAt(out.length() - 1);
            if (last != ' ' && last != '\n' && last != '\t') out.append(' ');
        }
    }

    private static boolean isDelimiter(char c) {
        return Character.isWhitespace(c) || "()<>[]{}/%".indexOf(c) >= 0;
    }

    private static boolean isNumberStart(String s, int i) {
        char c = s.charAt(i);
        if (Character.isDigit(c)) return true;
        if ((c == '+' || c == '-' || c == '.') && i + 1 < s.length()) {
            return Character.isDigit(s.charAt(i + 1));
        }
        return false;
    }

    private static final class ParseResult {
        byte[] bytes;
        List<Object> array;
        int next;
    }

    /** String literal PDF (...) dengan escape + kurung bersarang. */
    private static ParseResult parseLiteralString(String s, int start) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        int depth = 1;
        int i = start + 1;
        int len = s.length();
        while (i < len && depth > 0) {
            char c = s.charAt(i++);
            if (c == '\\') {
                if (i >= len) break;
                char e = s.charAt(i++);
                switch (e) {
                    case 'n': bytes.write('\n'); break;
                    case 'r': bytes.write('\r'); break;
                    case 't': bytes.write('\t'); break;
                    case 'b': bytes.write('\b'); break;
                    case 'f': bytes.write('\f'); break;
                    case '(': bytes.write('('); break;
                    case ')': bytes.write(')'); break;
                    case '\\': bytes.write('\\'); break;
                    case '\n': break; // line continuation
                    case '\r':
                        if (i < len && s.charAt(i) == '\n') i++;
                        break;
                    default:
                        if (e >= '0' && e <= '7') {
                            int value = e - '0';
                            for (int k = 0; k < 2 && i < len; k++) {
                                char d = s.charAt(i);
                                if (d < '0' || d > '7') break;
                                value = value * 8 + (d - '0');
                                i++;
                            }
                            bytes.write(value & 0xFF);
                        } else {
                            bytes.write(e & 0xFF);
                        }
                        break;
                }
            } else if (c == '(') {
                depth++;
                bytes.write('(');
            } else if (c == ')') {
                depth--;
                if (depth > 0) bytes.write(')');
            } else {
                bytes.write(c & 0xFF);
            }
        }
        ParseResult r = new ParseResult();
        r.bytes = bytes.toByteArray();
        r.next = i;
        return r;
    }

    /** String hex PDF &lt;...&gt; (digit ganjil ditambah 0 di akhir). */
    private static ParseResult parseHexString(String s, int start) {
        StringBuilder hex = new StringBuilder();
        int i = start + 1;
        while (i < s.length() && s.charAt(i) != '>') {
            char c = s.charAt(i++);
            if (!Character.isWhitespace(c)) hex.append(c);
        }
        if (i < s.length()) i++; // lewati '>'
        if (hex.length() % 2 == 1) hex.append('0');
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        for (int k = 0; k + 1 < hex.length(); k += 2) {
            try {
                bytes.write(Integer.parseInt(hex.substring(k, k + 2), 16));
            } catch (Exception ignored) {}
        }
        ParseResult r = new ParseResult();
        r.bytes = bytes.toByteArray();
        r.next = i;
        return r;
    }

    /** Array PDF [...] berisi string/hex/angka/nama (untuk TJ). */
    private static ParseResult parseArray(String s, int start) {
        List<Object> array = new ArrayList<>();
        int i = start + 1;
        int len = s.length();
        while (i < len) {
            char c = s.charAt(i);
            if (c == ']') {
                i++;
                break;
            }
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (c == '(') {
                ParseResult r = parseLiteralString(s, i);
                array.add(r.bytes);
                i = r.next;
                continue;
            }
            if (c == '<' && !(i + 1 < len && s.charAt(i + 1) == '<')) {
                ParseResult r = parseHexString(s, i);
                array.add(r.bytes);
                i = r.next;
                continue;
            }
            if (c == '/') {
                int j = i + 1;
                while (j < len && !isDelimiter(s.charAt(j))) j++;
                array.add(s.substring(i, j));
                i = j;
                continue;
            }
            if (isNumberStart(s, i)) {
                int j = i;
                while (j < len && "0123456789.+-".indexOf(s.charAt(j)) >= 0) j++;
                try {
                    array.add(Double.parseDouble(s.substring(i, j)));
                } catch (Exception ignored) {}
                i = j;
                continue;
            }
            i++;
        }
        ParseResult r = new ParseResult();
        r.array = array;
        r.next = i;
        return r;
    }

    private static int skipDict(String s, int start) {
        int depth = 0;
        int i = start;
        while (i + 1 < s.length()) {
            if (s.charAt(i) == '<' && s.charAt(i + 1) == '<') {
                depth++;
                i += 2;
            } else if (s.charAt(i) == '>' && s.charAt(i + 1) == '>') {
                depth--;
                i += 2;
                if (depth == 0) return i;
            } else {
                i++;
            }
        }
        return s.length();
    }

    /**
     * Decode byte string PDF: UTF-16BE/LE (BOM atau pola NUL), selain itu
     * Windows-1252 (mendekati WinAnsiEncoding; fallback ISO-8859-1).
     * Karakter kontrol selain tab/baris baru dibuang.
     */
    static String decodePdfString(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return "";
        String decoded;
        if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFE && (bytes[1] & 0xFF) == 0xFF) {
            decoded = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16BE);
        } else if (bytes.length >= 2 && (bytes[0] & 0xFF) == 0xFF
                && (bytes[1] & 0xFF) == 0xFE) {
            decoded = new String(bytes, 2, bytes.length - 2, StandardCharsets.UTF_16LE);
        } else if (bytes.length >= 4 && bytes.length % 2 == 0 && looksUtf16(bytes, true)) {
            decoded = new String(bytes, StandardCharsets.UTF_16BE);
        } else if (bytes.length >= 4 && bytes.length % 2 == 0 && looksUtf16(bytes, false)) {
            decoded = new String(bytes, StandardCharsets.UTF_16LE);
        } else {
            Charset cs;
            try {
                cs = Charset.forName("windows-1252");
            } catch (Exception e) {
                cs = StandardCharsets.ISO_8859_1;
            }
            decoded = new String(bytes, cs);
        }
        StringBuilder sb = new StringBuilder(decoded.length());
        for (int i = 0; i < decoded.length(); i++) {
            char c = decoded.charAt(i);
            if (c == '\n' || c == '\t' || c >= 0x20) {
                if (c != '\uFFFD') sb.append(c);
            }
        }
        return sb.toString();
    }

    private static boolean looksUtf16(byte[] bytes, boolean bigEndian) {
        int pairs = bytes.length / 2;
        int zeroHigh = 0;
        for (int i = 0; i < pairs; i++) {
            int high = bigEndian ? bytes[i * 2] : bytes[i * 2 + 1];
            int low = bigEndian ? bytes[i * 2 + 1] : bytes[i * 2];
            if (high == 0 && low != 0) zeroHigh++;
        }
        return zeroHigh >= Math.max(2, pairs * 3 / 4);
    }
}
