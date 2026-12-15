import com.budi.aichat.KeyboardLayoutLogic;

/** Tes v1.6: insets keyboard + auto-scroll yang menghormati posisi baca. */
public class KeyboardLayoutTest {
    private static int passed = 0;

    private static void check(String name, boolean ok) {
        if (!ok) throw new AssertionError("GAGAL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) {
        // Padding bawah root = terbesar antara IME dan navigation bar,
        // tidak dijumlah (tidak dobel).
        check("keyboard terbuka padding = tinggi IME",
                KeyboardLayoutLogic.bottomPadding(900, 60) == 900);
        check("keyboard tertutup padding = navigation bar",
                KeyboardLayoutLogic.bottomPadding(0, 60) == 60);
        check("inset negatif dianggap nol",
                KeyboardLayoutLogic.bottomPadding(-5, -1) == 0);

        // Ambang visibilitas IME (sisa animasi kecil bukan keyboard).
        check("IME besar terlihat", KeyboardLayoutLogic.imeVisible(900, 100));
        check("sisa animasi IME tidak terlihat",
                !KeyboardLayoutLogic.imeVisible(40, 100));
        check("IME nol tidak terlihat", !KeyboardLayoutLogic.imeVisible(0, 100));

        // Pinned: dekat bawah dalam ambang.
        check("tepat di bawah pinned",
                KeyboardLayoutLogic.isNearBottom(1600, 800, 2400, 200));
        check("dekat bawah pinned",
                KeyboardLayoutLogic.isNearBottom(1450, 800, 2400, 200));
        check("membaca riwayat di atas tidak pinned",
                !KeyboardLayoutLogic.isNearBottom(200, 800, 2400, 200));
        check("konten pendek selalu pinned",
                KeyboardLayoutLogic.isNearBottom(0, 800, 500, 200));
        check("viewport menyusut karena keyboard: posisi lama tidak lagi di bawah",
                !KeyboardLayoutLogic.isNearBottom(800, 800, 2400, 200));

        // Auto-scroll: hanya pinned atau dipaksa aksi user.
        check("pinned auto-scroll", KeyboardLayoutLogic.shouldAutoScroll(true, false));
        check("tidak pinned tidak ditarik turun",
                !KeyboardLayoutLogic.shouldAutoScroll(false, false));
        check("aksi user memaksa scroll",
                KeyboardLayoutLogic.shouldAutoScroll(false, true));

        System.out.println("SEMUA TES KEYBOARD LAYOUT LULUS (" + passed + ")");
    }
}
