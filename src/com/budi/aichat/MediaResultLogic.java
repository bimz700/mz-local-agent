package com.budi.aichat;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Logika murni hasil kategori berupa file di percakapan:
 * penanda pesan hasil ("Gambar jadi: x.png", "Video jadi: x.mp4",
 * "Audio jadi: x.wav") dan penggabungan potongan WAV hasil
 * TextToSpeech.synthesizeToFile menjadi satu file audio.
 */
public final class MediaResultLogic {
    private MediaResultLogic() {}

    public static final String KIND_IMAGE = "image";
    public static final String KIND_VIDEO = "video";
    public static final String KIND_AUDIO = "audio";

    /** @return {kind, namaFile} bila pesan adalah hasil kategori, else null. */
    public static String[] parseResult(String text) {
        if (text == null) return null;
        String first = text.trim();
        int nl = first.indexOf('\n');
        if (nl >= 0) first = first.substring(0, nl).trim();
        String[][] prefixes = {
                {"Gambar jadi: ", KIND_IMAGE},
                {"Video jadi: ", KIND_VIDEO},
                {"Audio jadi: ", KIND_AUDIO},
        };
        for (String[] p : prefixes) {
            if (first.startsWith(p[0])) {
                String file = first.substring(p[0].length()).trim();
                // Nama file saja, tanpa path (anti path traversal dari
                // pesan/backup yang dimanipulasi).
                if (file.isEmpty() || file.contains("/") || file.contains("\\")
                        || file.contains("..")) {
                    return null;
                }
                return new String[]{p[1], file};
            }
        }
        return null;
    }

    /** Prompt generate kategori yang tersimpan sebagai bubble user. */
    public static boolean isCategoryPrompt(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.startsWith("Text to Speech:")
                || t.startsWith("Text to Image:")
                || t.startsWith("Image to Image:")
                || t.startsWith("Text to Video:");
    }

    /**
     * Konteks chat teks bersih: hasil file media dan prompt generate
     * kategori TIDAK ikut prompt model chat. Tanpa ini model local
     * kecil meniru pola riwayat ("Audio jadi: ...wav") untuk pesan
     * biasa sesudah user memakai TTS lalu kembali ke Chat.
     */
    public static List<String[]> sanitizeChatContext(List<String[]> history) {
        List<String[]> out = new ArrayList<>();
        if (history == null) return out;
        for (String[] m : history) {
            if (m == null || m.length < 2 || m[1] == null) continue;
            String role = m[0] == null ? "user" : m[0];
            String text = m[1].trim();
            if (text.isEmpty()) continue;
            if ("assistant".equals(role) && parseResult(text) != null) continue;
            if ("user".equals(role) && isCategoryPrompt(text)) continue;
            if ("assistant".equals(role) && (text.startsWith("Membuat audio")
                    || text.startsWith("Membuat gambar")
                    || text.startsWith("Mengedit gambar")
                    || text.startsWith("Mengirim job video"))) continue;
            out.add(new String[]{role, m[1]});
        }
        return out;
    }

    /** Jawaban chat yang hanya mengulang penanda hasil media lama. */
    public static boolean isMediaResultEcho(String text) {
        return text != null && parseResult(text.trim()) != null;
    }

    public static String resultText(String kind, String fileName) {
        if (KIND_VIDEO.equals(kind)) return "Video jadi: " + fileName;
        if (KIND_AUDIO.equals(kind)) return "Audio jadi: " + fileName;
        return "Gambar jadi: " + fileName;
    }

    private static int leInt(byte[] b, int off) {
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8)
                | ((b[off + 2] & 0xff) << 16) | ((b[off + 3] & 0xff) << 24);
    }

    private static int leShort(byte[] b, int off) {
        return (b[off] & 0xff) | ((b[off + 1] & 0xff) << 8);
    }

    private static void putLeInt(ByteArrayOutputStream out, int v) {
        out.write(v & 0xff);
        out.write((v >> 8) & 0xff);
        out.write((v >> 16) & 0xff);
        out.write((v >> 24) & 0xff);
    }

    private static void putLeShort(ByteArrayOutputStream out, int v) {
        out.write(v & 0xff);
        out.write((v >> 8) & 0xff);
    }

    /** Potongan WAV terurai: format + data PCM. */
    static final class Wav {
        int audioFormat, channels, sampleRate, bitsPerSample;
        byte[] data;
    }

    static Wav parseWav(byte[] b) {
        if (b == null || b.length < 44) return null;
        if (!(b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'A' && b[10] == 'V' && b[11] == 'E')) {
            return null;
        }
        Wav w = new Wav();
        boolean haveFmt = false;
        int pos = 12;
        while (pos + 8 <= b.length) {
            String id = new String(b, pos, 4, java.nio.charset.StandardCharsets.US_ASCII);
            int size = leInt(b, pos + 4);
            int start = pos + 8;
            if (size < 0 || start + size > b.length) return null;
            if ("fmt ".equals(id) && size >= 16) {
                w.audioFormat = leShort(b, start);
                w.channels = leShort(b, start + 2);
                w.sampleRate = leInt(b, start + 4);
                w.bitsPerSample = leShort(b, start + 14);
                haveFmt = true;
            } else if ("data".equals(id)) {
                w.data = new byte[size];
                System.arraycopy(b, start, w.data, 0, size);
            }
            pos = start + size + (size % 2);
        }
        return haveFmt && w.data != null ? w : null;
    }

    /**
     * Gabung beberapa WAV (format sama, dari mesin TTS yang sama)
     * menjadi satu WAV. @return null bila format tidak cocok/rusak.
     */
    public static byte[] mergeWav(List<byte[]> parts) {
        if (parts == null || parts.isEmpty()) return null;
        if (parts.size() == 1) {
            return parseWav(parts.get(0)) == null ? null : parts.get(0);
        }
        Wav first = parseWav(parts.get(0));
        if (first == null) return null;
        ByteArrayOutputStream pcm = new ByteArrayOutputStream();
        for (byte[] part : parts) {
            Wav w = parseWav(part);
            if (w == null || w.audioFormat != first.audioFormat
                    || w.channels != first.channels
                    || w.sampleRate != first.sampleRate
                    || w.bitsPerSample != first.bitsPerSample) {
                return null;
            }
            pcm.write(w.data, 0, w.data.length);
        }
        byte[] data = pcm.toByteArray();
        int blockAlign = first.channels * first.bitsPerSample / 8;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write('R'); out.write('I'); out.write('F'); out.write('F');
        putLeInt(out, 36 + data.length);
        out.write('W'); out.write('A'); out.write('V'); out.write('E');
        out.write('f'); out.write('m'); out.write('t'); out.write(' ');
        putLeInt(out, 16);
        putLeShort(out, first.audioFormat);
        putLeShort(out, first.channels);
        putLeInt(out, first.sampleRate);
        putLeInt(out, first.sampleRate * blockAlign);
        putLeShort(out, blockAlign);
        putLeShort(out, first.bitsPerSample);
        out.write('d'); out.write('a'); out.write('t'); out.write('a');
        putLeInt(out, data.length);
        out.write(data, 0, data.length);
        return out.toByteArray();
    }
}
