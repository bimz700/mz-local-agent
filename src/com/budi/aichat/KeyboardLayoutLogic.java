package com.budi.aichat;

/**
 * Logika murni layout keyboard (v1.6), dipisah agar bisa dites di host.
 *
 * Akar bug screenshot user: manifest sudah adjustResize, tetapi saat
 * keyboard terbuka viewport daftar chat menyusut sementara posisi scroll
 * tetap, sehingga pesan/jawaban terakhir tertutup di bawah viewport.
 * Perbaikannya: root diberi padding bawah sebesar inset IME (di atas
 * navigation bar) pada API 30+ dengan decorFitsSystemWindows=false agar
 * tidak dobel dengan adjustResize, dan daftar chat digeser ke bawah
 * hanya bila user memang sedang berada di dekat bawah (pinned).
 */
public final class KeyboardLayoutLogic {
    private KeyboardLayoutLogic() {}

    /** Titik sentuh di dalam batas view (koordinat layar)? */
    public static boolean isInside(float x, float y, int left, int top,
                                   int width, int height) {
        return width > 0 && height > 0
                && x >= left && x <= left + width
                && y >= top && y <= top + height;
    }

    /** Padding bawah root: keyboard menutupi navigation bar, ambil terbesar. */
    public static int bottomPadding(int imeBottom, int navigationBottom) {
        return Math.max(Math.max(0, imeBottom), Math.max(0, navigationBottom));
    }

    /** IME dianggap tampil bila insetnya melewati ambang (bukan sisa animasi). */
    public static boolean imeVisible(int imeBottom, int thresholdPx) {
        return imeBottom > Math.max(0, thresholdPx);
    }

    /**
     * Apakah posisi scroll cukup dekat ke bawah untuk dianggap "pinned"
     * (mengikuti pesan baru / keyboard). Konten lebih pendek dari
     * viewport selalu pinned.
     */
    public static boolean isNearBottom(int scrollY, int viewportHeight,
                                       int contentHeight, int thresholdPx) {
        if (contentHeight <= viewportHeight) return true;
        int distance = contentHeight - (scrollY + viewportHeight);
        return distance <= Math.max(0, thresholdPx);
    }

    /**
     * Auto-scroll hanya bila pinned, atau bila dipaksa oleh aksi user
     * sendiri (kirim pesan, buka percakapan, chat baru). User yang
     * sedang membaca riwayat di atas tidak ditarik turun.
     */
    public static boolean shouldAutoScroll(boolean pinnedToBottom, boolean force) {
        return force || pinnedToBottom;
    }
}
