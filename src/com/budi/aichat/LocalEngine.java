package com.budi.aichat;

import android.content.Context;

/**
 * Jembatan JNI ke llama.cpp (native/local_jni.cpp).
 * Library native hanya untuk arm64-v8a.
 */
public final class LocalEngine {
    public interface TokenCallback {
        void onToken(String token);

        /**
         * Progres tahap dari native (v1.3): STAGE_PROMPT dengan
         * done/total token prompt saat prefill, STAGE_WRITE saat token
         * pertama mulai ditulis. Default kosong agar lambda tetap bisa.
         */
        default void onProgress(int stage, int done, int total) {}
    }

    public static final String LOAD_ERROR;

    /** Path model yang sedang termuat di native (null bila tidak ada). */
    public static volatile String loadedPath = null;
    public static volatile int loadedCtx = 0;
    public static volatile int loadedThreads = 0;
    private static volatile String nativeLibDir = null;
    private static volatile String systemInfoCache = null;

    /** Catat folder library native agar ggml bisa memuat varian CPU. */
    public static void init(Context ctx) {
        try {
            if (ctx != null && ctx.getApplicationInfo() != null) {
                nativeLibDir = ctx.getApplicationInfo().nativeLibraryDir;
            }
        } catch (Throwable ignored) {}
    }

    /** Info backend/CPU terdeteksi untuk debug (kosong bila belum termuat). */
    public static String systemInfo() {
        if (!isAvailable()) return "";
        if (systemInfoCache == null) {
            try { systemInfoCache = nativeSystemInfo(); }
            catch (Throwable t) { systemInfoCache = ""; }
        }
        return systemInfoCache == null ? "" : systemInfoCache;
    }

    static {
        String err = null;
        try {
            System.loadLibrary("aichat_local");
        } catch (Throwable t) {
            err = String.valueOf(t.getMessage());
        }
        LOAD_ERROR = err;
    }

    private LocalEngine() {}

    public static boolean isAvailable() {
        return LOAD_ERROR == null;
    }

    /** Muat model + catat path-nya. @return null bila sukses, pesan error bila gagal. */
    public static String loadModel(String modelPath, int nCtx, int nThreads) {
        String err = nativeLoad(modelPath, nativeLibDir, nCtx, nThreads);
        loadedPath = err == null ? modelPath : null;
        loadedCtx = err == null ? nCtx : 0;
        loadedThreads = err == null ? nThreads : 0;
        if (err == null) systemInfoCache = null;
        return err;
    }

    /** Lepas model. JANGAN dipanggil dari UI thread saat generate berjalan. */
    public static void unloadModel() {
        nativeStop();
        nativeUnload();
        loadedPath = null;
        loadedCtx = 0;
        loadedThreads = 0;
    }

    /** @return null bila sukses, pesan error bila gagal. */
    public static native String nativeLoad(String modelPath, String nativeLibDir,
                                           int nCtx, int nThreads);

    public static native String nativeSystemInfo();

    public static native boolean nativeIsLoaded();

    public static native void nativeUnload();

    public static native void nativeStop();

    /**
     * Terapkan chat template bawaan model GGUF.
     * @return prompt siap generate, atau null bila template tidak ada/gagal/
     *         mesin sedang sibuk (pemanggil memakai fallback ChatML).
     */
    public static native String nativeFormatChat(String[] roles, String[] contents);

    /**
     * Generate dengan streaming token via callback.
     * @return 0 = selesai normal, 1 = dihentikan user, negatif = error.
     */
    public static native int nativeGenerate(String prompt, float temperature, float topP,
                                            int topK, int maxTokens, TokenCallback callback);
}
