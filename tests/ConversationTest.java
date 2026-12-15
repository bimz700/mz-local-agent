import com.budi.aichat.ContextTrimmer;
import com.budi.aichat.ConversationStore;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Tes host v0.6: store multi-percakapan, migrasi riwayat lama (fixture JSON),
 * judul otomatis, batas aman, pencarian, dan pemangkasan konteks local.
 */
public class ConversationTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // --- Migrasi fixture riwayat lama format prefs "history" ---
        String legacyJson = "[{\"role\":\"user\",\"content\":\"halo, bantu bikin puisi\"},"
                + "{\"role\":\"assistant\",\"content\":\"Siap, ini puisinya.\"},"
                + "{\"role\":\"user\",\"content\":\"makasih\"}]";
        ConversationStore.Conversation migrated =
                ConversationStore.fromLegacyHistory(new JSONArray(legacyJson), 1000L);
        check("migrasi: 3 pesan utuh", migrated.messages.size() == 3);
        check("migrasi: judul dari pesan user pertama",
                "halo, bantu bikin puisi".equals(migrated.title));
        check("migrasi: isi pesan pertama utuh",
                "halo, bantu bikin puisi".equals(migrated.messages.get(0).content));

        ConversationStore.Conversation onlyAssistant = ConversationStore.fromLegacyHistory(
                new JSONArray("[{\"role\":\"assistant\",\"content\":\"halo\"}]"), 1000L);
        check("migrasi tanpa pesan user: judul Percakapan lama",
                "Percakapan lama".equals(onlyAssistant.title));

        ConversationStore.Conversation empty =
                ConversationStore.fromLegacyHistory(new JSONArray("[]"), 1000L);
        check("migrasi kosong: percakapan kosong", empty.isEmpty());

        // --- Serialisasi bolak-balik ---
        List<ConversationStore.Conversation> convs = new ArrayList<>();
        convs.add(migrated);
        ConversationStore.Conversation second = ConversationStore.newConversation(2000L);
        second.title = "Chat kedua";
        second.messages.add(new ConversationStore.Msg("user", "isi kedua", 2000L));
        convs.add(second);
        JSONObject root = ConversationStore.toJson(convs, second.id);
        List<ConversationStore.Conversation> parsed =
                ConversationStore.parseConversations(new JSONObject(root.toString()));
        check("roundtrip: 2 percakapan", parsed.size() == 2);
        check("roundtrip: pesan percakapan pertama utuh",
                parsed.get(0).messages.size() == 3
                        && "makasih".equals(parsed.get(0).messages.get(2).content));
        check("roundtrip: active_id tersimpan",
                second.id.equals(root.optString("active_id")));
        check("parse root kosong aman",
                ConversationStore.parseConversations(new JSONObject("{}")).isEmpty());

        // --- Judul otomatis ---
        List<ConversationStore.Msg> attach = new ArrayList<>();
        attach.add(new ConversationStore.Msg("user",
                "File: catatan.txt (1 KB)\nringkas file ini dong", 0));
        check("judul lampiran dari instruksi",
                "ringkas file ini dong".equals(ConversationStore.titleFromMessages(attach)));
        List<ConversationStore.Msg> longMsg = new ArrayList<>();
        longMsg.add(new ConversationStore.Msg("user",
                "tolong jelaskan panjang lebar tentang sejarah kerajaan majapahit ya", 0));
        String longTitle = ConversationStore.titleFromMessages(longMsg);
        check("judul panjang dipotong rapi", longTitle.length() <= 48
                && longTitle.endsWith("…"));

        // --- Urutan & pencarian ---
        migrated.updated = 5000L;
        second.updated = 9000L;
        List<ConversationStore.Conversation> sorted =
                ConversationStore.sortedByUpdated(convs);
        check("urut terbaru dulu", sorted.get(0) == second);
        check("cari judul", ConversationStore.matches(second, "kedua"));
        check("cari isi pesan", ConversationStore.matches(migrated, "puisi"));
        check("cari tidak cocok", !ConversationStore.matches(migrated, "xyzabc"));
        check("cari kosong cocok semua", ConversationStore.matches(migrated, ""));

        // --- Batas aman ---
        List<ConversationStore.Conversation> many = new ArrayList<>();
        for (int i = 0; i < 205; i++) {
            ConversationStore.Conversation c = ConversationStore.newConversation(i);
            c.id = "c" + i;
            c.updated = i;
            many.add(c);
        }
        ConversationStore.trimLimits(many, "c0");
        check("batas 200 percakapan", many.size() == 200);
        check("percakapan aktif tidak dipangkas",
                ConversationStore.find(many, "c0") != null);
        check("yang dipangkas non-aktif tertua",
                ConversationStore.find(many, "c1") == null
                        && ConversationStore.find(many, "c204") != null);
        ConversationStore.Conversation big = ConversationStore.newConversation(0);
        for (int i = 0; i < 1005; i++) {
            big.messages.add(new ConversationStore.Msg("user", "m" + i, i));
        }
        List<ConversationStore.Conversation> one = new ArrayList<>();
        one.add(big);
        ConversationStore.trimLimits(one, big.id);
        check("batas 1000 pesan, tertua dibuang",
                big.messages.size() == 1000
                        && "m5".equals(big.messages.get(0).content));

        // --- Pemangkasan konteks local ---
        check("anggaran agresif maks 320 (v1.4)", ContextTrimmer.promptBudget(1024) == 320);
        check("anggaran minimum", ContextTrimmer.promptBudget(128) == 160);
        check("panjang jawaban singkat/normal/panjang",
                ContextTrimmer.maxTokensForSetting(0) == 256
                        && ContextTrimmer.maxTokensForSetting(1) == 512
                        && ContextTrimmer.maxTokensForSetting(2) == 1024);

        List<String[]> hist = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            hist.add(new String[]{i % 2 == 0 ? "user" : "assistant",
                    "pesan lama nomor " + i + " " + "kata ".repeat(60)});
        }
        hist.add(new String[]{"user", "pertanyaan terakhir"});
        ContextTrimmer.Trimmed trimmed =
                ContextTrimmer.trimForLocal("kamu asisten", hist, null, 2048);
        check("system prompt selalu ikut",
                "system".equals(trimmed.roles.get(0))
                        && "kamu asisten".equals(trimmed.contents.get(0)));
        check("pesan terakhir utuh",
                "pertanyaan terakhir".equals(
                        trimmed.contents.get(trimmed.contents.size() - 1)));
        check("pesan lama dibuang dari yang paling tua",
                trimmed.droppedMessages > 0
                        && !trimmed.contents.toString().contains("nomor 0 "));
        check("estimasi dalam anggaran",
                trimmed.estimatedTokens <= ContextTrimmer.promptBudget(2048) + 16);

        ContextTrimmer.Trimmed augmented = ContextTrimmer.trimForLocal("", hist,
                "PROMPT EDIT FILE LENGKAP", 2048);
        check("augmented menggantikan pesan terakhir",
                "PROMPT EDIT FILE LENGKAP".equals(
                        augmented.contents.get(augmented.contents.size() - 1)));

        List<String[]> huge = new ArrayList<>();
        huge.add(new String[]{"user", "x".repeat(20000)});
        ContextTrimmer.Trimmed hugeTrimmed =
                ContextTrimmer.trimForLocal("", huge, null, 1024);
        check("pesan terakhir raksasa dipotong ke anggaran (v1.3)",
                hugeTrimmed.contents.size() == 1
                        && hugeTrimmed.contents.get(0).length() < 20000
                        && hugeTrimmed.estimatedTokens <= 320);

        System.out.println("SEMUA TES PERCAKAPAN LULUS (" + passed + ")");
    }
}
