package com.budi.aichat;

import android.content.Context;

import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsKittenModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsMatchaModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsPocketModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsZipVoiceModelConfig;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Mesin TTS Piper offline: sherpa-onnx v2.0.4 (Apache-2.0, sudah
 * tanpa espeak-ng/GPL) + ONNX Runtime (MIT) dibundel di APK.
 * Fonem dibuat sendiri di aplikasi (G2P aturan Bahasa Indonesia /
 * Inggris, tanpa data GPL) lalu dikirim sebagai phoneme_codepoints,
 * jadi model Piper hasil download benar-benar bisa dipakai:
 * tombol Pakai aktif, Play mengucapkan kalimat sample, dan kategori
 * Text to Speech menghasilkan file WAV dari model itu.
 */
public final class PiperTtsEngine {
    private PiperTtsEngine() {}

    private static OfflineTts cached;
    private static String cachedKey = "";

    /** Bahasa model dari id katalog: "id" atau "en". */
    public static String languageOf(AppState.CatalogModel m) {
        if (m == null) return "en";
        if (m.id.startsWith("supertonic-")) {
            String[] parts = m.id.split("-");
            return parts.length > 1 ? parts[1] : "en";
        }
        if (m.id.startsWith("piper-zh")) return "zh";
        if (m.id.startsWith("piper-id")) return "id";
        return "en";
    }

    public static boolean isZhPiper(AppState.CatalogModel m) {
        return m != null && m.id.startsWith("piper-zh");
    }

    public static boolean isSupertonic(AppState.CatalogModel m) {
        return m != null && m.id.startsWith("supertonic-");
    }

    /**
     * Kecepatan efektif: slider 100% sengaja dibuat wajar, tidak
     * kecepetan. Piper lengthScale 1.18 (lihat createConfig) +
     * faktor ini; slider tetap proporsional.
     */
    public static float effectiveSpeed(AppState.CatalogModel m, float speed) {
        float base = speed > 0 ? speed : 1.0f;
        return base * (isSupertonic(m) ? 0.92f : 0.95f);
    }

    /**
     * Sintesis teks dengan model Piper terdownload menjadi file WAV
     * PCM16 mono. Dipanggil dari thread background.
     */
    public static synchronized File synthesize(Context ctx,
                                               AppState.CatalogModel m,
                                               File modelsDir,
                                               String text,
                                               float speed,
                                               File outWav) throws Exception {
        File[] files = validatePackage(m, modelsDir);
        File model = files[0];
        File tokens = files.length > 1 ? files[1] : model;
        StringBuilder kb = new StringBuilder(m.id);
        for (File f : files) {
            kb.append('|').append(f.getAbsolutePath())
                    .append(':').append(f.length());
        }
        String key = kb.toString();
        if (cached == null || !key.equals(cachedKey)) {
            if (cached != null) {
                try { cached.release(); } catch (Throwable ignored) {}
                cached = null;
                cachedKey = "";
            }
            try {
                // Model hasil download ada di filesystem, BUKAN assets:
                // AssetManager wajib null agar sherpa memakai
                // newFromFile. AssetManager non-null membuat path
                // absolut dicari di dalam APK dan native gagal dibuat.
                cached = new OfflineTts(null, isSupertonic(m)
                        ? createSupertonicConfig(files)
                        : isZhPiper(m)
                        ? createZhConfig(files)
                        : createConfig(model, tokens));
            } catch (Throwable e) {
                throw new Exception("Mesin suara " + m.name
                        + " gagal dimulai. File modelnya mungkin rusak; "
                        + "hapus model ini lalu download ulang. ("
                        + e.getMessage() + ")", e);
            }
            cachedKey = key;
        }
        float effSpeed = effectiveSpeed(m, speed);
        GenerationConfig gen;
        String genText;
        if (isZhPiper(m)) {
            genText = text == null ? "" : text.trim();
            if (genText.isEmpty()) {
                throw new Exception("Teksnya kosong, tulis dulu teks "
                        + "yang mau dibacakan.");
            }
            gen = new GenerationConfig(0.35f, effSpeed, 0, null, 0, "",
                    5, null, null, null);
        } else if (isSupertonic(m)) {
            // Supertonic membaca teks langsung (bukan fonem) dengan
            // bahasa eksplisit; singkatan/angka dieja dulu agar jelas.
            genText = expandForSpeech(text, languageOf(m));
            if (genText.trim().isEmpty()) {
                throw new Exception("Teksnya kosong, tulis dulu teks "
                        + "yang mau dibacakan.");
            }
            gen = createSupertonicGenerationConfig(
                    effSpeed, m.speakerId, languageOf(m));
        } else {
            int[][] codepoints = phonemeCodepoints(text, languageOf(m));
            if (codepoints.length == 0) {
                throw new Exception("Teksnya kosong, tulis dulu teks "
                        + "yang mau dibacakan.");
            }
            genText = "";
            gen = createGenerationConfig(effSpeed, codepoints);
        }
        GeneratedAudio audio;
        try {
            audio = cached.generateWithConfig(genText, gen);
        } catch (Throwable e) {
            throw new Exception("Suara " + m.name + " gagal dibuat. "
                    + "Coba teks yang lebih pendek, atau hapus lalu "
                    + "download ulang modelnya. (" + e.getMessage() + ")", e);
        }
        float[] samples = audio.getSamples();
        int sampleRate = audio.getSampleRate();
        if (samples == null || samples.length == 0 || sampleRate <= 0) {
            throw new Exception("hasil sintesis Piper kosong");
        }
        writeWav(outWav, samples, sampleRate);
        return outWav;
    }

    /**
     * Validasi paket Piper sebelum Play/sintesis: ukuran persis sesuai
     * katalog (menangkap file lama hasil Lengkapi yang beda versi),
     * model ONNX non-kosong, dan tokens.txt format sherpa
     * ("simbol id" per baris, id berurutan mulai 0). Pesan error
     * manusiawi + langkah perbaikan, bukan pesan native mentah.
     */
    public static File[] validatePackage(AppState.CatalogModel m,
                                         File modelsDir) throws Exception {
        if (isSupertonic(m)) {
            if (modelsDir == null || m.files.length < 7) {
                throw new Exception("Paket model suara tidak lengkap. "
                        + "Download dulu modelnya sampai selesai.");
            }
            File[] out = new File[m.files.length];
            for (int i = 0; i < m.files.length; i++) {
                out[i] = new File(modelsDir, m.files[i].file);
                if (!out[i].isFile() || out[i].length() != m.files[i].size) {
                    throw new Exception("File suara " + m.name
                            + " belum lengkap atau rusak. Tekan "
                            + "Lengkapi/Download ulang model ini, lalu "
                            + "coba Play lagi.");
                }
            }
            return out;
        }
        if (isZhPiper(m)) {
            if (modelsDir == null || m.files.length < 6) {
                throw new Exception("Paket model suara tidak lengkap. "
                        + "Download dulu modelnya sampai selesai.");
            }
            File[] out = new File[m.files.length];
            for (int i = 0; i < m.files.length; i++) {
                out[i] = new File(modelsDir, m.files[i].file);
                if (!out[i].isFile() || out[i].length() != m.files[i].size) {
                    throw new Exception("File suara " + m.name
                            + " belum lengkap atau rusak. Tekan "
                            + "Lengkapi/Download ulang model ini, lalu "
                            + "coba Play lagi.");
                }
            }
            return out;
        }
        if (m == null || m.files.length < 2 || modelsDir == null) {
            throw new Exception("Paket model suara tidak lengkap. "
                    + "Download dulu modelnya sampai selesai.");
        }
        File model = new File(modelsDir, m.files[0].file);
        File tokens = new File(modelsDir, m.files[1].file);
        if (!model.isFile() || model.length() != m.files[0].size) {
            throw new Exception("File suara " + m.name + " belum lengkap "
                    + "atau rusak. Tekan Lengkapi/Download ulang model "
                    + "ini, lalu coba Play lagi.");
        }
        if (!tokens.isFile() || tokens.length() != m.files[1].size
                || !isValidTokens(tokens)) {
            throw new Exception("File fonem " + m.name + " belum lengkap "
                    + "atau rusak. Tekan Lengkapi/Download ulang model "
                    + "ini, lalu coba Play lagi.");
        }
        return new File[]{model, tokens};
    }

    /**
     * tokens.txt sherpa: tiap baris "simbol id". Urutan baris TIDAK
     * selalu menurut id: sebagian suara (LibriTTS/Kristin/Bryce/Cori)
     * barisnya terurut simbol sehingga diawali "  3" (simbol spasi)
     * dan id-nya acak. Yang wajib: id unik menutupi 0..n-1 persis
     * dan simbol "_" ber-id 0 ada.
     */
    public static boolean isValidTokens(File tokens) {
        try {
            List<String> lines = Files.readAllLines(tokens.toPath(),
                    StandardCharsets.UTF_8);
            if (lines.size() < 20) return false;
            boolean[] seen = new boolean[lines.size()];
            boolean pad = false;
            for (String line : lines) {
                int sp = line.lastIndexOf(' ');
                if (sp < 0) return false;
                int id = Integer.parseInt(line.substring(sp + 1).trim());
                if (id < 0 || id >= lines.size() || seen[id]) return false;
                seen[id] = true;
                if (id == 0 && "_".equals(line.substring(0, sp))) pad = true;
            }
            return pad;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Konfigurasi sherpa-onnx v2 untuk Piper/VITS.
     *
     * PENTING: konstruktor Java tanpa argumen pada kelas Kotlin
     * sherpa-onnx MELEWATI nilai default Kotlin (string jadi null,
     * skala jadi 0), dan JNI menolaknya sebagai
     * "Invalid OfflineTtsConfig". Karena itu semua field diisi
     * eksplisit lewat konstruktor penuh, termasuk sub-konfigurasi
     * keluarga model lain (string kosong, skala default resmi).
     *
     * dataDir/dictDir/lexicon sengaja kosong: sejak sherpa-onnx
     * v2.0.0 espeak-ng dihapus (data_dir diabaikan) dan fonem
     * dikirim lewat GenerationConfig.phonemeCodepoints dari G2P
     * aplikasi sendiri, sesuai contoh resmi
     * test-offline-tts-piper-phonemize. ruleFsts/ruleFars kosong.
     */
    public static OfflineTtsConfig createConfig(File model, File tokens) {
        OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig(
                model.getAbsolutePath(), "", tokens.getAbsolutePath(),
                "", "", 0.667f, 0.8f, 1.18f);
        OfflineTtsModelConfig modelConfig = new OfflineTtsModelConfig(
                vits,
                new OfflineTtsMatchaModelConfig(
                        "", "", "", "", "", "", 0.667f, 1.0f),
                new OfflineTtsKokoroModelConfig(
                        "", "", "", "", "", "", "", 1.0f),
                new OfflineTtsZipVoiceModelConfig(
                        "", "", "", "", "", "",
                        0.1f, 0.5f, 0.1f, 1.0f),
                new OfflineTtsKittenModelConfig(
                        "", "", "", "", 1.0f, ""),
                new OfflineTtsPocketModelConfig(
                        "", "", "", "", "", "", "", 50),
                new OfflineTtsSupertonicModelConfig(
                        "", "", "", "", "", "", ""),
                2, false, "cpu");
        return new OfflineTtsConfig(modelConfig, "", "", 1, 0.35f);
    }

    /** GenerationConfig penuh: fonem dari G2P sendiri, tanpa lexicon. */
    public static GenerationConfig createGenerationConfig(
            float speed, int[][] codepoints) {
        return new GenerationConfig(0.35f, speed, 0, null, 0, "", 5,
                null, codepoints, null);
    }

    /**
     * Konfigurasi Piper Mandarin: lexicon hanzi->fonem + FST
     * angka/tanggal/telepon, teks hanzi dibaca langsung sherpa.
     */
    public static OfflineTtsConfig createZhConfig(File[] files) {
        String model = "", tokens = "", lexicon = "";
        StringBuilder fsts = new StringBuilder();
        for (File f : files) {
            String n = f.getName();
            if (n.endsWith(".onnx")) model = f.getAbsolutePath();
            else if (n.endsWith(".tokens.txt")) tokens = f.getAbsolutePath();
            else if (n.endsWith(".lexicon.txt")) lexicon = f.getAbsolutePath();
            else if (n.endsWith(".fst")) {
                if (fsts.length() > 0) fsts.append(',');
                fsts.append(f.getAbsolutePath());
            }
        }
        OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig(
                model, lexicon, tokens, "", "", 0.667f, 0.8f, 1.18f);
        OfflineTtsModelConfig modelConfig = new OfflineTtsModelConfig(
                vits,
                new OfflineTtsMatchaModelConfig(
                        "", "", "", "", "", "", 0.667f, 1.0f),
                new OfflineTtsKokoroModelConfig(
                        "", "", "", "", "", "", "", 1.0f),
                new OfflineTtsZipVoiceModelConfig(
                        "", "", "", "", "", "", 0.1f, 0.5f, 0.1f, 1.0f),
                new OfflineTtsKittenModelConfig(
                        "", "", "", "", 1.0f, ""),
                new OfflineTtsPocketModelConfig(
                        "", "", "", "", "", "", "", 50),
                new OfflineTtsSupertonicModelConfig(
                        "", "", "", "", "", "", ""),
                2, false, "cpu");
        return new OfflineTtsConfig(modelConfig, fsts.toString(), "", 1,
                0.35f);
    }

    /** Konfigurasi Supertonic 3 (paket 7 file sherpa-onnx). */
    public static OfflineTtsConfig createSupertonicConfig(File[] files) {
        java.util.Map<String, String> byName = new HashMap<>();
        for (File f : files) byName.put(f.getName(), f.getAbsolutePath());
        OfflineTtsSupertonicModelConfig sup = new OfflineTtsSupertonicModelConfig(
                byName.getOrDefault("duration_predictor.int8.onnx", ""),
                byName.getOrDefault("text_encoder.int8.onnx", ""),
                byName.getOrDefault("vector_estimator.int8.onnx", ""),
                byName.getOrDefault("vocoder.int8.onnx", ""),
                byName.getOrDefault("tts.json", ""),
                byName.getOrDefault("unicode_indexer.bin", ""),
                byName.getOrDefault("voice.bin", ""));
        OfflineTtsModelConfig modelConfig = new OfflineTtsModelConfig(
                new OfflineTtsVitsModelConfig(
                        "", "", "", "", "", 0.667f, 0.8f, 1.0f),
                new OfflineTtsMatchaModelConfig(
                        "", "", "", "", "", "", 0.667f, 1.0f),
                new OfflineTtsKokoroModelConfig(
                        "", "", "", "", "", "", "", 1.0f),
                new OfflineTtsZipVoiceModelConfig(
                        "", "", "", "", "", "", 0.1f, 0.5f, 0.1f, 1.0f),
                new OfflineTtsKittenModelConfig(
                        "", "", "", "", 1.0f, ""),
                new OfflineTtsPocketModelConfig(
                        "", "", "", "", "", "", "", 50),
                sup, 2, false, "cpu");
        return new OfflineTtsConfig(modelConfig, "", "", 1, 0.35f);
    }

    /** GenerationConfig Supertonic: sid suara + bahasa eksplisit. */
    public static GenerationConfig createSupertonicGenerationConfig(
            float speed, int sid, String lang) {
        java.util.Map<String, String> extra = new HashMap<>();
        extra.put("lang", lang);
        return new GenerationConfig(0.35f, speed, sid, null, 0, "", 8,
                extra, null, null);
    }

    /** Tulis WAV PCM16 mono dari sampel float [-1,1]. */
    static void writeWav(File out, float[] samples, int sampleRate)
            throws Exception {
        int dataLen = samples.length * 2;
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(new byte[]{'R', 'I', 'F', 'F'});
            writeIntLe(fos, 36 + dataLen);
            fos.write(new byte[]{'W', 'A', 'V', 'E', 'f', 'm', 't', ' '});
            writeIntLe(fos, 16);
            writeShortLe(fos, 1);          // PCM
            writeShortLe(fos, 1);          // mono
            writeIntLe(fos, sampleRate);
            writeIntLe(fos, sampleRate * 2);
            writeShortLe(fos, 2);          // block align
            writeShortLe(fos, 16);         // bits
            fos.write(new byte[]{'d', 'a', 't', 'a'});
            writeIntLe(fos, dataLen);
            byte[] buf = new byte[8192];
            int pos = 0;
            for (float s : samples) {
                float v = Math.max(-1f, Math.min(1f, s));
                int pcm = Math.round(v * 32767f);
                buf[pos++] = (byte) (pcm & 0xff);
                buf[pos++] = (byte) ((pcm >> 8) & 0xff);
                if (pos == buf.length) { fos.write(buf); pos = 0; }
            }
            if (pos > 0) fos.write(buf, 0, pos);
        }
    }

    private static void writeIntLe(FileOutputStream fos, int v)
            throws Exception {
        fos.write(v & 0xff); fos.write((v >> 8) & 0xff);
        fos.write((v >> 16) & 0xff); fos.write((v >> 24) & 0xff);
    }

    private static void writeShortLe(FileOutputStream fos, int v)
            throws Exception {
        fos.write(v & 0xff); fos.write((v >> 8) & 0xff);
    }

    // ================= G2P (tanpa espeak/GPL) =================

    /**
     * Teks -> phoneme codepoints per kalimat untuk sherpa-onnx.
     * Angka dieja, tanda baca jadi jeda fonem yang dikenal model.
     */
    public static int[][] phonemeCodepoints(String text, String lang) {
        List<int[]> sentences = new ArrayList<>();
        if (text == null) return new int[0][];
        String cleaned = expandNumbers(text.toLowerCase(Locale.ROOT), lang);
        for (String part : cleaned.split("[.!?\\n]+")) {
            String phonemes = phonemize(part.trim(), lang);
            if (phonemes.trim().isEmpty()) continue;
            int[] cps = phonemes.codePoints().toArray();
            sentences.add(cps);
        }
        return sentences.toArray(new int[0][]);
    }

    /** Satu kalimat -> string fonem IPA (spasi antar kata). */
    public static String phonemize(String sentence, String lang) {
        StringBuilder out = new StringBuilder();
        for (String raw : expandForSpeech(sentence, lang).split("\\s+")) {
            String word = raw.replaceAll("^[^\\p{L}']+|[^\\p{L}']+$", "");
            String tail = raw.endsWith(",") ? ","
                    : raw.endsWith(";") ? ";" : raw.endsWith(":") ? ":" : "";
            if (word.isEmpty()) continue;
            if (out.length() > 0) out.append(' ');
            out.append("id".equals(lang) ? wordId(word) : wordEn(word));
            // Jeda tanda baca natural: fonem jeda terpisah spasi agar
            // durasinya terbaca sebagai pause, bukan menempel kata.
            if (!tail.isEmpty()) out.append(' ').append(tail);
        }
        return out.toString();
    }

    private static final Map<String, String> DICT_ID = new HashMap<>();
    private static final Map<String, String> DICT_EN = new HashMap<>();
    static {
        // Kata sample + kata serapan/umum yang aturannya menyimpang.
        DICT_ID.put("hai", "haɪ");
        DICT_ID.put("aku", "aku");
        DICT_ID.put("ai", "aɪ");
        DICT_ID.put("agent", "edʒən");
        DICT_ID.put("mu", "mu");
        DICT_ID.put("siap", "siap");
        DICT_ID.put("melayani", "məlajani");
        DICT_ID.put("halo", "halo");
        DICT_ID.put("yang", "jaŋ");
        DICT_ID.put("dengan", "dəŋan");
        DICT_ID.put("untuk", "untuk");
        DICT_ID.put("tidak", "tidaʔ");
        DICT_ID.put("adalah", "adalah");
        DICT_ID.put("ini", "ini");
        DICT_ID.put("itu", "itu");
        DICT_ID.put("dan", "dan");
        DICT_ID.put("di", "di");
        DICT_ID.put("ke", "kə");
        DICT_ID.put("dari", "dari");
        DICT_ID.put("akan", "akan");
        DICT_ID.put("saya", "saja");
        DICT_ID.put("anda", "anda");
        DICT_ID.put("terima", "tərima");
        DICT_ID.put("kasih", "kasih");
        DICT_ID.put("selamat", "səlamat");
        DICT_ID.put("pagi", "pagi");
        DICT_ID.put("malam", "malam");
        DICT_ID.put("bisa", "bisa");
        DICT_ID.put("mau", "maʊ");
        DICT_ID.put("ada", "ada");
        DICT_ID.put("juga", "dʒuɡa");
        DICT_ID.put("sudah", "sudah");
        DICT_ID.put("belum", "bəlum");
        DICT_ID.put("karena", "karəna");
        DICT_ID.put("atau", "ataʊ");
        DICT_ID.put("kalau", "kalaʊ");
        DICT_ID.put("seperti", "səpərti");
        DICT_ID.put("tentang", "təntaŋ");
        DICT_ID.put("menjadi", "məndʒadi");
        DICT_ID.put("membuat", "məmbuat");
        DICT_ID.put("menggunakan", "məŋɡunakan");
        DICT_ID.put("aplikasi", "aplikasi");
        DICT_ID.put("model", "modɛl");
        DICT_ID.put("suara", "suara");
        DICT_ID.put("teks", "tɛks");
        DICT_ID.put("audio", "aʊdio");
        DICT_ID.put("video", "video");
        DICT_ID.put("gambar", "ɡambar");
        DICT_ID.put("chat", "tʃat");
        DICT_ID.put("online", "onlain");
        DICT_ID.put("offline", "oflain");
        DICT_ID.put("benar", "bənar"); DICT_ID.put("besar", "bəsar");
        DICT_ID.put("kecil", "kətʃil"); DICT_ID.put("cepat", "tʃəpat");
        DICT_ID.put("dekat", "dəkat"); DICT_ID.put("senang", "sənaŋ");
        DICT_ID.put("sedang", "sədaŋ"); DICT_ID.put("tentang", "təntaŋ");
        DICT_ID.put("kerja", "kərdʒa"); DICT_ID.put("pergi", "pərɡi");
        DICT_ID.put("bermain", "bərmain"); DICT_ID.put("belajar", "bəladʒar");
        DICT_ID.put("membaca", "məmbatʃa");
        DICT_ID.put("menulis", "mənulis");
        DICT_ID.put("mendengar", "məndəŋar");
        DICT_ID.put("berbicara", "bərbitʃara");
        DICT_ID.put("sekolah", "səkolah"); DICT_ID.put("teman", "təman");
        DICT_ID.put("enak", "enaʔ"); DICT_ID.put("sore", "sore");
        DICT_ID.put("sate", "sate"); DICT_ID.put("meja", "medʒa");
        DICT_ID.put("merah", "merah"); DICT_ID.put("sehat", "sehat");
        DICT_ID.put("bebas", "bebas"); DICT_ID.put("lebar", "lebar");
        DICT_ID.put("ketika", "kətika"); DICT_ID.put("segera", "səɡera");
        DICT_ID.put("semua", "səmua"); DICT_ID.put("sendiri", "səndiri");
        DICT_ID.put("sekarang", "səkaraŋ");
        DICT_ID.put("kemarin", "kəmarin");
        DICT_ID.put("besok", "besoʔ"); DICT_ID.put("nanti", "nanti");
        DICT_ID.put("baik", "baɪʔ"); DICT_ID.put("naik", "naɪʔ");
        DICT_ID.put("website", "websaɪt");
        DICT_ID.put("download", "daʊnlod");
        DICT_ID.put("upload", "aplod");
        DICT_ID.put("update", "apdet");
        DICT_ID.put("file", "fail"); DICT_ID.put("folder", "foldər");
        DICT_ID.put("error", "eror"); DICT_ID.put("server", "sərvər");
        DICT_ID.put("internet", "intərnet");
        DICT_ID.put("komputer", "komputər");
        DICT_ID.put("whatsapp", "watsap");
        DICT_ID.put("handphone", "henpon");

        DICT_EN.put("hai", "haɪ");
        DICT_EN.put("aku", "ɑku");
        DICT_EN.put("ai", "aɪ");
        DICT_EN.put("agent", "eɪdʒənt");
        DICT_EN.put("mu", "mu");
        DICT_EN.put("siap", "siɑp");
        DICT_EN.put("melayani", "mɛlɑjɑni");
        DICT_EN.put("the", "ðə");
        DICT_EN.put("a", "ə");
        DICT_EN.put("an", "ən");
        DICT_EN.put("and", "ænd");
        DICT_EN.put("to", "tu");
        DICT_EN.put("of", "ʌv");
        DICT_EN.put("in", "ɪn");
        DICT_EN.put("is", "ɪz");
        DICT_EN.put("you", "ju");
        DICT_EN.put("that", "ðæt");
        DICT_EN.put("it", "ɪt");
        DICT_EN.put("he", "hi");
        DICT_EN.put("was", "wʌz");
        DICT_EN.put("for", "fɔɹ");
        DICT_EN.put("on", "ɑn");
        DICT_EN.put("are", "ɑɹ");
        DICT_EN.put("with", "wɪð");
        DICT_EN.put("as", "æz");
        DICT_EN.put("i", "aɪ");
        DICT_EN.put("his", "hɪz");
        DICT_EN.put("they", "ðeɪ");
        DICT_EN.put("be", "bi");
        DICT_EN.put("at", "æt");
        DICT_EN.put("one", "wʌn");
        DICT_EN.put("have", "hæv");
        DICT_EN.put("this", "ðɪs");
        DICT_EN.put("from", "fɹʌm");
        DICT_EN.put("or", "ɔɹ");
        DICT_EN.put("had", "hæd");
        DICT_EN.put("by", "baɪ");
        DICT_EN.put("word", "wɝd");
        DICT_EN.put("but", "bʌt");
        DICT_EN.put("what", "wʌt");
        DICT_EN.put("some", "sʌm");
        DICT_EN.put("we", "wi");
        DICT_EN.put("can", "kæn");
        DICT_EN.put("out", "aʊt");
        DICT_EN.put("other", "ʌðɚ");
        DICT_EN.put("were", "wɝ");
        DICT_EN.put("all", "ɔl");
        DICT_EN.put("there", "ðɛɹ");
        DICT_EN.put("when", "wɛn");
        DICT_EN.put("up", "ʌp");
        DICT_EN.put("use", "juz");
        DICT_EN.put("your", "jɔɹ");
        DICT_EN.put("how", "haʊ");
        DICT_EN.put("said", "sɛd");
        DICT_EN.put("an", "ən");
        DICT_EN.put("each", "itʃ");
        DICT_EN.put("she", "ʃi");
        DICT_EN.put("which", "wɪtʃ");
        DICT_EN.put("their", "ðɛɹ");
        DICT_EN.put("will", "wɪl");
        DICT_EN.put("hello", "həloʊ");
        DICT_EN.put("hi", "haɪ");
        DICT_EN.put("ready", "ɹɛdi");
        DICT_EN.put("serve", "sɝv");
        DICT_EN.put("serving", "sɝvɪŋ");
        DICT_EN.put("voice", "vɔɪs");
        DICT_EN.put("text", "tɛkst");
        DICT_EN.put("model", "mɑdəl");
        DICT_EN.put("local", "loʊkəl");
        DICT_EN.put("offline", "ɔflaɪn");
        DICT_EN.put("online", "ɔnlaɪn");
    }

    /** G2P Bahasa Indonesia berbasis aturan (ejaan fonetis). */
    static String wordId(String w) {
        String dict = DICT_ID.get(w);
        if (dict != null) return dict;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < w.length()) {
            String rest = w.substring(i);
            if (rest.startsWith("ngg")) { sb.append("ŋɡ"); i += 3; }
            else if (rest.startsWith("ng")) { sb.append('ŋ'); i += 2; }
            else if (rest.startsWith("ny")) { sb.append('ɲ'); i += 2; }
            else if (rest.startsWith("sy")) { sb.append('ʃ'); i += 2; }
            else if (rest.startsWith("kh")) { sb.append('x'); i += 2; }
            else if (rest.startsWith("ai") && i + 2 == w.length()) {
                sb.append("aɪ"); i += 2;
            } else if (rest.startsWith("au") && i + 2 == w.length()) {
                sb.append("aʊ"); i += 2;
            } else if (rest.startsWith("oi") && i + 2 == w.length()) {
                sb.append("oɪ"); i += 2;
            } else {
                char c = w.charAt(i);
                switch (c) {
                    case 'c': sb.append("tʃ"); break;
                    case 'j': sb.append("dʒ"); break;
                    case 'y': sb.append('j'); break;
                    case 'g': sb.append('ɡ'); break;
                    case 'e': sb.append(eSoundId(w, i)); break;
                    case 'q': sb.append('k'); break;
                    case 'x': sb.append("ks"); break;
                    case '\'': sb.append('ʔ'); break;
                    case 'k':
                        // k akhir kata = hentian glotal (tidak, untuk).
                        sb.append(i == w.length() - 1 ? 'ʔ' : 'k');
                        break;
                    default:
                        if ("abdfhil mnoprstuvwz".replace(" ", "")
                                .indexOf(c) >= 0) sb.append(c);
                        break;
                }
                i++;
            }
        }
        return sb.toString();
    }

    /**
     * Bunyi e Bahasa Indonesia: pepet (ə) pada awalan me-/pe-/ber-/
     * ter-/per-/se-/ke- dan suku tertutup awal, taling (e) pada
     * suku akhir terbuka dan kata serapan umum. Kamus di atas
     * menang untuk kata yang menyimpang.
     */
    static char eSoundId(String w, int i) {
        String pre = w.substring(0, i + 1);
        if (pre.equals("me") || pre.equals("pe") || pre.equals("be")
                || pre.equals("te") || pre.equals("se")
                || pre.equals("ke") || pre.equals("nge")
                || pre.equals("mene") || pre.equals("pene")) {
            return 'ə';
        }
        // e di suku kata terakhir terbuka: sore, tape, sate -> taling.
        boolean lastSyllable = w.substring(i + 1)
                .matches("[^aiueo]*$");
        if (lastSyllable) return 'e';
        // e sebelum gugus konsonan di tengah: pepet umumnya.
        if (i + 2 < w.length()
                && "aiueo".indexOf(w.charAt(i + 1)) < 0
                && "aiueo".indexOf(w.charAt(i + 2)) < 0) {
            return 'ə';
        }
        return 'e';
    }

    /** G2P Inggris berbasis aturan sederhana + kamus kata umum. */
    static String wordEn(String w) {
        String dict = DICT_EN.get(w);
        if (dict != null) return dict;
        String s = w;
        // Akhiran -e senyap setelah konsonan (make, voice sudah kamus).
        boolean silentE = s.length() > 2 && s.endsWith("e")
                && "aeiou".indexOf(s.charAt(s.length() - 2)) < 0;
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (i < s.length()) {
            String rest = s.substring(i);
            if (rest.startsWith("tion")) { sb.append("ʃən"); i += 4; }
            else if (rest.startsWith("sion")) { sb.append("ʒən"); i += 4; }
            else if (rest.startsWith("ough")) { sb.append('ʌ'); i += 4; }
            else if (rest.startsWith("eigh")) { sb.append("eɪ"); i += 4; }
            else if (rest.startsWith("igh")) { sb.append("aɪ"); i += 3; }
            else if (rest.startsWith("tch")) { sb.append("tʃ"); i += 3; }
            else if (rest.startsWith("dge")) { sb.append("dʒ"); i += 3; }
            else if (rest.startsWith("ch")) { sb.append("tʃ"); i += 2; }
            else if (rest.startsWith("sh")) { sb.append('ʃ'); i += 2; }
            else if (rest.startsWith("th")) { sb.append('θ'); i += 2; }
            else if (rest.startsWith("ph")) { sb.append('f'); i += 2; }
            else if (rest.startsWith("wh")) { sb.append('w'); i += 2; }
            else if (rest.startsWith("ck")) { sb.append('k'); i += 2; }
            else if (rest.startsWith("ng")) { sb.append('ŋ'); i += 2; }
            else if (rest.startsWith("qu")) { sb.append("kw"); i += 2; }
            else if (rest.startsWith("ee") || rest.startsWith("ea")) {
                sb.append('i'); i += 2;
            } else if (rest.startsWith("oo")) { sb.append('u'); i += 2; }
            else if (rest.startsWith("ou") || rest.startsWith("ow")) {
                sb.append("aʊ"); i += 2;
            } else if (rest.startsWith("oi") || rest.startsWith("oy")) {
                sb.append("ɔɪ"); i += 2;
            } else if (rest.startsWith("ai") || rest.startsWith("ay")) {
                sb.append("eɪ"); i += 2;
            } else if (rest.startsWith("au") || rest.startsWith("aw")) {
                sb.append('ɔ'); i += 2;
            } else if (rest.startsWith("er") && i + 2 == s.length()) {
                sb.append('ɚ'); i += 2;
            } else if (rest.startsWith("ar")) { sb.append("ɑɹ"); i += 2; }
            else if (rest.startsWith("or")) { sb.append("ɔɹ"); i += 2; }
            else if (rest.startsWith("ir") || rest.startsWith("ur")) {
                sb.append('ɝ'); i += 2;
            } else {
                char c = s.charAt(i);
                boolean last = i == s.length() - 1;
                switch (c) {
                    case 'a': sb.append(silentE && i == s.length() - 3
                            ? "eɪ" : "æ"); break;
                    case 'e':
                        if (!(last && silentE)) sb.append('ɛ');
                        break;
                    case 'i': sb.append(silentE && i == s.length() - 3
                            ? "aɪ" : "ɪ"); break;
                    case 'o': sb.append(silentE && i == s.length() - 3
                            ? "oʊ" : "ɑ"); break;
                    case 'u': sb.append(silentE && i == s.length() - 3
                            ? "ju" : "ʌ"); break;
                    case 'y': sb.append(last ? "i" : "j"); break;
                    case 'c': sb.append(i + 1 < s.length()
                            && "eiy".indexOf(s.charAt(i + 1)) >= 0
                            ? "s" : "k"); break;
                    case 'g': sb.append(i + 1 < s.length()
                            && "eiy".indexOf(s.charAt(i + 1)) >= 0
                            ? "dʒ" : "ɡ"); break;
                    case 'j': sb.append("dʒ"); break;
                    case 'x': sb.append("ks"); break;
                    case 'r': sb.append('ɹ'); break;
                    case 'q': sb.append('k'); break;
                    default:
                        if ("bdfhklmnpstvwz".indexOf(c) >= 0) sb.append(c);
                        break;
                }
                i++;
            }
        }
        return sb.toString();
    }

    private static final Map<String, String> ABBR_ID = new HashMap<>();
    static {
        ABBR_ID.put("yg", "yang"); ABBR_ID.put("dgn", "dengan");
        ABBR_ID.put("utk", "untuk"); ABBR_ID.put("tdk", "tidak");
        ABBR_ID.put("krn", "karena"); ABBR_ID.put("dll", "dan lain lain");
        ABBR_ID.put("dsb", "dan sebagainya");
        ABBR_ID.put("dst", "dan seterusnya");
        ABBR_ID.put("tsb", "tersebut"); ABBR_ID.put("sbb", "sebagai berikut");
        ABBR_ID.put("rp", "rupiah"); ABBR_ID.put("km", "kilometer");
        ABBR_ID.put("kg", "kilogram"); ABBR_ID.put("cm", "sentimeter");
        ABBR_ID.put("mm", "milimeter"); ABBR_ID.put("ml", "mililiter");
        ABBR_ID.put("dr", "dokter"); ABBR_ID.put("jl", "jalan");
        ABBR_ID.put("no", "nomor"); ABBR_ID.put("tgl", "tanggal");
        ABBR_ID.put("bln", "bulan"); ABBR_ID.put("thn", "tahun");
        ABBR_ID.put("org", "orang"); ABBR_ID.put("bpk", "bapak");
        ABBR_ID.put("sdh", "sudah"); ABBR_ID.put("blm", "belum");
        ABBR_ID.put("hrs", "harus"); ABBR_ID.put("bisa", "bisa");
        ABBR_ID.put("gak", "tidak"); ABBR_ID.put("nggak", "tidak");
        ABBR_ID.put("aja", "saja"); ABBR_ID.put("banget", "sekali");
        ABBR_ID.put("kalo", "kalau"); ABBR_ID.put("gimana", "bagaimana");
        ABBR_ID.put("kenapa", "kenapa"); ABBR_ID.put("gpp", "tidak apa apa");
        ABBR_ID.put("makasih", "terima kasih");
        ABBR_ID.put("hp", "handphone"); ABBR_ID.put("wa", "whatsapp");
        ABBR_ID.put("ai", "ai");
    }

    /**
     * Teks siap dibaca: singkatan umum dikembangkan, angka dieja
     * (termasuk ribuan bertitik, desimal berkoma, persen).
     */
    public static String expandForSpeech(String text, String lang) {
        if (text == null) return "";
        String t = text;
        if ("id".equals(lang)) {
            t = t.replaceAll("(?i)\\bRp\\s*(\\d)", "rupiah $1");
            t = t.replaceAll("(\\d)\\s*%", "$1 persen");
            // Ribuan bertitik: 1.500.000 -> 1500000 sebelum dieja.
            t = t.replaceAll("(?<=\\d)\\.(?=\\d{3}\\b)", "");
            // Desimal berkoma: 2,5 -> dua koma lima (ditangani angka).
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("(\\d+),(\\d+)").matcher(t);
            StringBuffer sb = new StringBuffer();
            while (m.find()) {
                m.appendReplacement(sb, numberWords(
                        Integer.parseInt(m.group(1)), lang) + " koma "
                        + digitsWords(m.group(2), lang));
            }
            m.appendTail(sb);
            t = sb.toString();
        }
        t = expandNumbers(t, lang);
        if (!"id".equals(lang)) return t;
        StringBuilder out = new StringBuilder();
        for (String raw : t.split("(?<=\\s)|(?=\\s)")) {
            String core = raw.trim().toLowerCase(Locale.ROOT)
                    .replaceAll("[.,;:!?]+$", "");
            String exp = ABBR_ID.get(core);
            if (exp != null && !raw.trim().isEmpty()) {
                String tail = raw.trim().substring(
                        Math.min(core.length(), raw.trim().length()));
                out.append(exp).append(tail);
            } else {
                out.append(raw);
            }
        }
        return out.toString();
    }

    private static String digitsWords(String digits, String lang) {
        StringBuilder sb = new StringBuilder();
        for (char c : digits.toCharArray()) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(numberWords(c - '0', lang));
        }
        return sb.toString();
    }

    /** Eja angka (0-9999) agar terbaca, bukan dilewati. */
    static String expandNumbers(String text, String lang) {
        StringBuilder out = new StringBuilder();
        for (String tok : text.split("(?<=\\s)|(?=\\s)")) {
            String t = tok.trim();
            if (t.matches("\\d{1,7}")) {
                out.append(numberWords(Integer.parseInt(t), lang));
            } else {
                out.append(tok);
            }
        }
        return out.toString();
    }

    private static String numberWords(int n, String lang) {
        if ("id".equals(lang)) {
            String[] u = {"nol", "satu", "dua", "tiga", "empat", "lima",
                    "enam", "tujuh", "delapan", "sembilan", "sepuluh",
                    "sebelas"};
            if (n < 12) return u[n];
            if (n < 20) return u[n - 10] + " belas";
            if (n < 100) return u[n / 10] + " puluh"
                    + (n % 10 == 0 ? "" : " " + u[n % 10]);
            if (n < 200) return "seratus" + (n == 100 ? ""
                    : " " + numberWords(n - 100, lang));
            if (n < 1000) return u[n / 100] + " ratus"
                    + (n % 100 == 0 ? "" : " " + numberWords(n % 100, lang));
            if (n < 2000) return "seribu" + (n == 1000 ? ""
                    : " " + numberWords(n - 1000, lang));
            if (n < 1000000) return u[n / 1000] + " ribu"
                    + (n % 1000 == 0 ? "" : " " + numberWords(n % 1000, lang));
            return numberWords(n / 1000000, lang) + " juta"
                    + (n % 1000000 == 0 ? ""
                    : " " + numberWords(n % 1000000, lang));
        }
        String[] u = {"zero", "one", "two", "three", "four", "five", "six",
                "seven", "eight", "nine", "ten", "eleven", "twelve",
                "thirteen", "fourteen", "fifteen", "sixteen", "seventeen",
                "eighteen", "nineteen"};
        String[] tens = {"", "", "twenty", "thirty", "forty", "fifty",
                "sixty", "seventy", "eighty", "ninety"};
        if (n < 20) return u[n];
        if (n < 100) return tens[n / 10]
                + (n % 10 == 0 ? "" : " " + u[n % 10]);
        if (n < 1000) return u[n / 100] + " hundred"
                + (n % 100 == 0 ? "" : " " + numberWords(n % 100, lang));
        return u[n / 1000] + " thousand"
                + (n % 1000 == 0 ? "" : " " + numberWords(n % 1000, lang));
    }
}
