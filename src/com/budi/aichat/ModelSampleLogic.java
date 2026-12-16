package com.budi.aichat;

/**
 * Contoh/sample ringkas tiap model katalog (dites di host).
 * JUJUR: sample adalah ilustrasi tertanam, BUKAN hasil modelnya —
 * labelnya selalu ditampilkan. Tidak mengunduh file apa pun.
 * Play TTS local hanya aktif bila mesin modelnya benar-benar jalan.
 * Sample tiap kategori BERBEDA sesuai kemampuan (local & cloud):
 * kalimat "hai aku ai agent mu siap melayani" HANYA sample
 * Text to Speech, bukan prompt kategori lain.
 */
public final class ModelSampleLogic {
    private ModelSampleLogic() {}

    public static final String KIND_TEXT = "text";
    public static final String KIND_IMAGE = "image";
    public static final String KIND_BEFORE_AFTER = "before_after";
    public static final String KIND_VIDEO = "video";
    public static final String KIND_TTS = "tts";
    public static final String KIND_OMNI = "omni";

    public static final class Sample {
        public final String kind, title, prompt, body, label;
        Sample(String kind, String title, String prompt, String body,
               String label) {
            this.kind = kind; this.title = title; this.prompt = prompt;
            this.body = body; this.label = label;
        }
    }

    private static final String LABEL_ILUSTRASI =
            "Ilustrasi contoh — bukan hasil model ini. "
                    + "Hasil asli tergantung model, prompt, dan perangkat.";
    private static final String LABEL_TEKS =
            "Contoh ilustrasi — bukan hasil model ini. "
                    + "Hasil asli tergantung model dan prompt.";

    /** Kalimat sample Text to Speech saja (persis permintaan user). */
    public static final String TTS_SAMPLE_TEXT =
            "hai aku ai agent mu siap melayani";

    /** Sample Play per bahasa suara (makna sama, bahasa suara itu). */
    public static String ttsSampleForLanguage(String lang) {
        if ("ja".equals(lang)) return "こんにちは、私はあなたのAIエージェントです。お手伝いする準備ができています。";
        if ("ar".equals(lang)) return "مرحبا، أنا وكيل الذكاء الاصطناعي الخاص بك، وأنا جاهز لخدمتك.";
        if ("zh".equals(lang)) return "你好，我是你的AI助手，随时准备为你服务。";
        return TTS_SAMPLE_TEXT;
    }

    /**
     * Prompt sample per kategori, dipakai local (Contoh) dan cloud
     * (Sample provider) agar tidak sama antar kategori.
     */
    public static String samplePromptForCategory(String category) {
        if (AppState.CAT_TTS.equals(category)) return TTS_SAMPLE_TEXT;
        if (AppState.CAT_T2I.equals(category)) {
            return "Kucing oren duduk di jendela, cahaya sore, "
                    + "gaya foto realistis.";
        }
        if (AppState.CAT_I2I.equals(category)) {
            return "Ubah langit pada gambar ini jadi senja oranye, "
                    + "pertahankan subjek dan komposisinya.";
        }
        if (AppState.CAT_T2V.equals(category)) {
            return "Ombak kecil menyapu pantai pagi, kamera diam, "
                    + "cahaya keemasan, 5 detik.";
        }
        if (AppState.CAT_I2T.equals(category)) {
            return "Jelaskan isi gambar ini: objek utama, warna, "
                    + "dan suasananya.";
        }
        if (AppState.CAT_V2T.equals(category)) {
            return "Jelaskan isi video ini dan transkrip ucapan "
                    + "yang terdengar.";
        }
        if (AppState.CAT_OMNI.equals(category)) {
            return "Lihat gambar/video dan dengarkan suaranya, lalu "
                    + "jawab dengan teks dan suara: apa yang terjadi?";
        }
        return "Jelaskan fotosintesis dengan singkat, pakai contoh "
                + "sehari-hari.";
    }

    public static Sample sampleFor(AppState.CatalogModel m) {
        if (m == null) {
            return new Sample(KIND_TEXT, "Contoh", "", "", LABEL_TEKS);
        }
        switch (m.category) {
            case AppState.CAT_TTS:
                return new Sample(KIND_TTS, "Contoh suara",
                        "\u201c" + TTS_SAMPLE_TEXT + "\u201d",
                        "Tombol Play di kartu model langsung mengucapkan "
                                + "kalimat itu dengan suara model ini setelah "
                                + "paket selesai didownload dan mesinnya jalan.",
                        "Mesin model ini belum "
                                + "dibundel di versi ini, jadi "
                                + "Play nonaktif jujur. Yang berfungsi: TTS "
                                + "bawaan perangkat / provider TTS cloud, "
                                + "bukan file contoh statis.");

            case AppState.CAT_T2I:
                return new Sample(KIND_IMAGE, "Contoh gambar",
                        "Prompt: \"" + samplePromptForCategory(
                                AppState.CAT_T2I) + "\"",
                        "Model ini membuat gambar dari teks seperti ilustrasi "
                                + "di atas.",
                        LABEL_ILUSTRASI);
            case AppState.CAT_I2I:
                return new Sample(KIND_BEFORE_AFTER, "Contoh sebelum–sesudah",
                        "Prompt edit: \"" + samplePromptForCategory(
                                AppState.CAT_I2I) + "\"",
                        "Kiri: gambar asal. Kanan: hasil edit yang diminta.",
                        LABEL_ILUSTRASI);
            case AppState.CAT_T2V:
                return new Sample(KIND_VIDEO, "Contoh klip video",
                        "Prompt: \"" + samplePromptForCategory(
                                AppState.CAT_T2V) + "\"",
                        "Poster ilustrasi satu frame dari klip yang diminta; "
                                + "model ini membuat video pendek dari teks.",
                        LABEL_ILUSTRASI);
            case AppState.CAT_I2T:
                return new Sample(KIND_TEXT, "Contoh hasil teks",
                        "Pertanyaan: \"" + samplePromptForCategory(
                                AppState.CAT_I2T) + "\"",
                        "\"Gambar menunjukkan kucing oren duduk di dekat "
                                + "jendela. Di luar terlihat langit sore dan "
                                + "atap rumah tetangga.\"",
                        LABEL_TEKS);
            case AppState.CAT_V2T:
                return new Sample(KIND_TEXT, "Contoh transkrip",
                        "Prompt: \"" + samplePromptForCategory(
                                AppState.CAT_V2T) + "\"",
                        "\"Halo semuanya, hari ini kita akan membahas cara "
                                + "membuat kopi tubruk yang enak di rumah.\"",
                        LABEL_TEKS + " Mesin transkrip offline belum bisa "
                                + "dipakai; jalur sekarang frame video ke "
                                + "vision cloud/LAN.");
            case AppState.CAT_OMNI:
                return new Sample(KIND_OMNI, "Contoh kemampuan",
                        "Prompt: \"" + samplePromptForCategory(
                                AppState.CAT_OMNI) + "\"",
                        "• Chat teks: menjawab pertanyaan seperti model chat.\n"
                                + "• Lihat gambar: \"Ini foto kucing di jendela.\"\n"
                                + "• Lihat+dengar video: merangkum isi klip.\n"
                                + "• Dengar+bicara: percakapan suara.\n"
                                + "Generate gambar/video tetap model khusus "
                                + "terpisah.",
                        LABEL_TEKS + " Mesin omni belum bisa dipakai di "
                                + "versi ini.");
            default: { // Chat teks
                String extra = "Seimbang".equals(m.tier)
                        || "Berat".equals(m.tier)
                        ? " Model kelas ini biasanya menjawab lebih "
                                + "nyambung dan rapi."
                        : "Ringan".equals(m.tier)
                        ? " Model ringan menjawab singkat dan cepat."
                        : "";
                return new Sample(KIND_TEXT, "Contoh jawaban",
                        "Prompt: \"" + samplePromptForCategory("Chat") + "\"",
                        "\"Fotosintesis adalah cara tumbuhan membuat makanan "
                                + "dari cahaya matahari, air, dan karbon "
                                + "dioksida, sambil menghasilkan oksigen.\""
                                + extra,
                        LABEL_TEKS);
            }
        }
    }
}
