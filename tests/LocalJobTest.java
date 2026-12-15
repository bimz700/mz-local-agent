import com.budi.aichat.LocalJobLogic;

/** Tes v1.6: state generate local background (chat + agent satu antrian). */
public class LocalJobTest {
    private static int passed = 0;

    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError("GAGAL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        check("kind chat dikenali", "chat".equals(LocalJobLogic.normalizeKind("chat")));
        check("kind lama dianggap agent",
                "agent".equals(LocalJobLogic.normalizeKind(null)));
        check("queued pending", LocalJobLogic.isPending("queued"));
        check("running pending", LocalJobLogic.isPending("running"));
        check("done bukan pending", !LocalJobLogic.isPending("done"));
        check("error terminal", LocalJobLogic.isTerminal("error"));
        check("stopped terminal", LocalJobLogic.isTerminal("stopped"));

        // Chat jalan walau Agent Siaga mati; agent menunggu saklar.
        check("chat runnable tanpa agent siaga",
                LocalJobLogic.isRunnable("chat", false));
        check("agent tidak runnable saat siaga mati",
                !LocalJobLogic.isRunnable("agent", false));
        check("agent runnable saat siaga aktif",
                LocalJobLogic.isRunnable("agent", true));

        // Proses mati di tengah chat: terputus, bukan diam/di-ulang.
        check("chat running tanpa worker = terputus",
                LocalJobLogic.shouldMarkInterrupted("chat", "running", false));
        check("chat running dengan worker hidup lanjut",
                !LocalJobLogic.shouldMarkInterrupted("chat", "running", true));
        check("chat queued bukan terputus",
                !LocalJobLogic.shouldMarkInterrupted("chat", "queued", false));
        check("agent running diantrikan ulang, bukan terputus",
                !LocalJobLogic.shouldMarkInterrupted("agent", "running", false));
        check("pesan terputus menyebut coba lagi",
                LocalJobLogic.interruptedMessage().contains("Coba lagi"));

        check("notifikasi mengetik + model",
                LocalJobLogic.notificationText("Qwen2.5 1.5B Abliterated", 8000)
                        .equals("Agent mengetik… 8 dtk\nQwen2.5 1.5B Abliterated"));
        check("notifikasi tanpa model tetap mengetik",
                LocalJobLogic.notificationText("", 1000)
                        .equals("Agent mengetik… 1 dtk"));

        check("hasil dinotifikasi saat app di background",
                LocalJobLogic.shouldNotifyResult(false, "a", "a"));
        check("hasil tidak dinotifikasi saat melihat percakapan asal",
                !LocalJobLogic.shouldNotifyResult(true, "a", "a"));
        check("hasil dinotifikasi saat melihat percakapan lain",
                LocalJobLogic.shouldNotifyResult(true, "b", "a"));

        System.out.println("SEMUA TES LOCAL JOB LULUS (" + passed + ")");
    }
}
