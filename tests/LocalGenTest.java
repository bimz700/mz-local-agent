import com.budi.aichat.ContextTrimmer;
import com.budi.aichat.LocalGenLogic;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Tes v1.5: prompt maks 320, watchdog 45 dtk, indikator mengetik ringkas, filter. */
public class LocalGenTest {
    private static int passed = 0;

    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError("GAGAL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Anggaran agresif adaptif (bukan 1228 lagi).
        check("anggaran model 1.5B maks 320",
                ContextTrimmer.promptBudget(1024, 986_049_088L) == 320);
        check("anggaran model 3B maks 320",
                ContextTrimmer.promptBudget(1024, 1_929_906_144L) == 320);
        check("anggaran model 7B maks 256",
                ContextTrimmer.promptBudget(1024, 4_683_074_240L) == 256);
        check("anggaran model raksasa maks 192",
                ContextTrimmer.promptBudget(1024, 8_365_904_480L) == 192);
        check("anggaran default maks 320", ContextTrimmer.promptBudget(1024) == 320);

        // Skenario screenshot user: beberapa jawaban panjang masuk riwayat,
        // lalu pesan pendek "halo" — prompt harus jauh di bawah anggaran lama.
        List<String[]> hist = new ArrayList<>();
        String longAnswer = ("Korupsi adalah penyalahgunaan kekuasaan untuk "
                + "keuntungan pribadi yang merugikan masyarakat dan negara. ")
                .repeat(30); // ~3300 karakter, jawaban panjang
        for (int i = 0; i < 4; i++) {
            hist.add(new String[]{"user", "jelaskan soal korupsi bagian " + i});
            hist.add(new String[]{"assistant", longAnswer});
        }
        hist.add(new String[]{"user", "halo"});
        ContextTrimmer.Trimmed t = ContextTrimmer.trimForLocal(
                "Kamu asisten yang membantu.", hist, null, 1024, 986_049_088L);
        check("prompt riwayat panjang <= 320 token",
                t.estimatedTokens <= 320);
        check("pesan terakhir halo utuh",
                "halo".equals(t.contents.get(t.contents.size() - 1)));
        check("system tetap ikut", "system".equals(t.roles.get(0)));
        check("riwayat lama dibuang/dipotong",
                t.droppedMessages > 0 || t.truncatedMessages > 0);
        int totalChars = 0;
        for (String c : t.contents) totalChars += c.length();
        check("total karakter prompt terkendali", totalChars < 1800);

        // Pesan terakhir raksasa tanpa augmented dipotong ke anggaran.
        List<String[]> huge = new ArrayList<>();
        huge.add(new String[]{"user", "x".repeat(20000)});
        ContextTrimmer.Trimmed ht = ContextTrimmer.trimForLocal("", huge, null, 1024, 0);
        check("pesan raksasa dipotong", ht.estimatedTokens <= 320
                && ht.contents.get(0).length() < 20000);

        // Augmented edit file tetap utuh (tidak dipotong diam-diam).
        String editPrompt = "ISI FILE:\n" + "baris kode\n".repeat(500);
        ContextTrimmer.Trimmed et = ContextTrimmer.trimForLocal(
                "", hist, editPrompt, 2048, 986_049_088L);
        check("augmented edit utuh",
                editPrompt.equals(et.contents.get(et.contents.size() - 1)));

        // Watchdog.
        check("watchdog model kecil 45 dtk",
                LocalGenLogic.firstTokenTimeoutMs(986_049_088L) == 45_000L);
        check("watchdog model besar lebih longgar",
                LocalGenLogic.firstTokenTimeoutMs(8_000_000_000L) == 150_000L);
        check("pesan watchdog jelas bukan jaringan",
                LocalGenLogic.watchdogMessage(45_000L).contains("bukan karena jaringan"));

        // Template fallback ChatML.
        String chatml = LocalGenLogic.chatMlFallback(
                Arrays.asList("system", "user"), Arrays.asList("sys", "halo"));
        check("chatml format", chatml.equals(
                "<|im_start|>system\nsys<|im_end|>\n"
                        + "<|im_start|>user\nhalo<|im_end|>\n"
                        + "<|im_start|>assistant\n"));

        // Retry nol token.
        check("retry chatml bila nol token template native",
                LocalGenLogic.shouldRetryWithChatMl(0, 0, true, false));
        check("tidak retry bila sudah ada token",
                !LocalGenLogic.shouldRetryWithChatMl(0, 5, true, false));
        check("tidak retry dua kali",
                !LocalGenLogic.shouldRetryWithChatMl(0, 0, true, true));
        check("tidak retry bila error",
                !LocalGenLogic.shouldRetryWithChatMl(-5, 0, true, false));

        // Indikator mengetik v1.5: cukup satu baris + detik, tanpa
        // baris progres prompt/token di UI chat (permintaan user).
        check("indikator mengetik saja tanpa progres prompt",
                LocalGenLogic.stageText(LocalGenLogic.STAGE_PROMPT, 0, 320, 0, 12000)
                        .equals("Agent mengetik… 12 dtk"));
        check("detik naik walau progres diam",
                LocalGenLogic.stageText(LocalGenLogic.STAGE_PROMPT, 0, 320, 0, 13000)
                        .equals("Agent mengetik… 13 dtk"));
        check("tahap muat tetap indikator mengetik saja",
                LocalGenLogic.stageText(LocalGenLogic.STAGE_LOAD, 0, 0, 0, 2000)
                        .equals("Agent mengetik… 2 dtk"));
        check("tahap menulis tanpa angka token",
                LocalGenLogic.stageText(LocalGenLogic.STAGE_WRITE, 0, 0, 20, 4000)
                        .equals("Agent mengetik… 4 dtk"));
        // Placeholder + pesan user beruntun tidak masuk prompt.
        List<String[]> messy = new ArrayList<>(Arrays.asList(
                new String[]{"user", "oi"}, new String[]{"user", "oi"},
                new String[]{"assistant", "(jawaban kosong dari model)"},
                new String[]{"user", "halo"}));
        ContextTrimmer.Trimmed mt = ContextTrimmer.trimForLocal(
                "", messy, null, 1024, 986_049_088L);
        check("placeholder dibuang dari prompt",
                !mt.contents.toString().contains("jawaban kosong"));
        check("user beruntun diruntuhkan",
                mt.contents.size() == 1 && "halo".equals(mt.contents.get(0)));
        check("placeholder dikenali",
                LocalGenLogic.isPlaceholderHistory("assistant", "(jawaban kosong dari model)"));
        check("debug line",
                LocalGenLogic.debugLine("Qwen2.5 1.5B", "watchdog", "macet", 0)
                        .contains("Qwen2.5 1.5B"));

        System.out.println("SEMUA TES LOCAL GEN LULUS (" + passed + ")");
    }
}
