package com.budi.aichat;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Mesin generate local background (foreground service tipe specialUse).
 *
 * v1.6: chat Local Offline biasa DAN Agent Siaga berbagi satu antrian
 * persisten di service ini, jadi keluar aplikasi / menutup layar tidak
 * membatalkan generate. Satu generate aktif dalam satu waktu (tidak
 * berebut model). Hasil masuk percakapan asal; notifikasi progres
 * foreground dibuat senyap/minimal (kewajiban Android), notifikasi
 * yang menarik perhatian hanya balasan selesai saat app di background.
 *
 * Saklar Agent Siaga di prefs: agent_enabled, agent_mode (cepat|hemat),
 * agent_battery_override. Antrian tugas persisten "agent_tasks":
 * {id, kind: chat|agent, prompt (augmented bila has_augmented), system,
 *  temperature, context, conversation_id, model_file, model_name,
 *  max_tokens, edit, revised_name, original_uri, status, result,
 *  partial, error, meter, created, started_at, error_shown}
 */
public class AgentService extends Service {
    public static final String ACTION_START = ".AGENT_START";
    public static final String ACTION_STOP_AGENT = ".AGENT_STOP";
    public static final String ACTION_STOP_TASK = ".AGENT_STOP_TASK";
    public static final String ACTION_PROCESS = ".AGENT_PROCESS";

    /** Teks parsial tugas berjalan (ditampilkan UI bila app terbuka). */
    public static volatile String currentPartial = "";
    public static volatile long currentTaskId = -1;
    public static volatile String currentKind = "";
    public static volatile String currentModelName = "";
    public static volatile long currentStartedAt = 0;
    public static volatile boolean running = false;
    /** Diisi MainActivity agar notifikasi hasil tidak mengganggu. */
    public static volatile boolean appForeground = false;
    public static volatile String foregroundConversationId = null;

    private Thread worker;
    private volatile boolean stopAgentRequested = false;
    private volatile boolean stopCurrentRequested = false;
    private PowerManager.WakeLock wakeLock;
    private final Handler tickerHandler = new Handler(Looper.getMainLooper());
    private final Runnable notifTicker = new Runnable() {
        @Override public void run() {
            if (!running) return;
            updateStatusNotification();
            tickerHandler.postDelayed(this, 1000);
        }
    };

    public static void start(Context ctx) {
        Intent i = new Intent(ctx, AgentService.class).setAction(ACTION_START);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    private static void startProcess(Context ctx) {
        Intent i = new Intent(ctx, AgentService.class).setAction(ACTION_PROCESS);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i);
        else ctx.startService(i);
    }

    /** Tugas Agent Siaga (perilaku lama). */
    public static void enqueue(Context ctx, String prompt, String system, double temperature,
                               List<String[]> context, String conversationId) {
        enqueueTask(ctx, LocalJobLogic.KIND_AGENT, prompt, true, system, temperature,
                context, conversationId, null, null, 0, false, null, null);
    }

    /**
     * Generate chat Local Offline biasa sebagai foreground service (v1.6):
     * tetap jalan walau user keluar aplikasi/menutup layar.
     * @return id tugas
     */
    public static long enqueueChat(Context ctx, String augmented, String system,
                                   double temperature, List<String[]> context,
                                   String conversationId, String modelFile,
                                   String modelName, int maxTokens, boolean edit,
                                   String revisedName, String originalUri) {
        return enqueueTask(ctx, LocalJobLogic.KIND_CHAT, augmented, augmented != null,
                system, temperature, context, conversationId, modelFile, modelName,
                maxTokens, edit, revisedName, originalUri);
    }

    private static long enqueueTask(Context ctx, String kind, String prompt,
                                    boolean hasAugmented, String system,
                                    double temperature, List<String[]> context,
                                    String conversationId, String modelFile,
                                    String modelName, int maxTokens, boolean edit,
                                    String revisedName, String originalUri) {
        long id = System.currentTimeMillis();
        synchronized (AppState.LOCK) {
            JSONArray tasks = loadTasks(ctx);
            try {
                // Id unik walau dua tugas dibuat di milidetik sama.
                boolean clash = true;
                while (clash) {
                    clash = false;
                    for (int i = 0; i < tasks.length(); i++) {
                        JSONObject t = tasks.optJSONObject(i);
                        if (t != null && t.optLong("id") == id) { clash = true; id++; break; }
                    }
                }
                JSONObject t = new JSONObject();
                t.put("id", id);
                t.put("kind", kind);
                t.put("prompt", prompt == null ? "" : prompt);
                t.put("has_augmented", hasAugmented);
                t.put("system", system == null ? "" : system);
                t.put("temperature", temperature);
                JSONArray ctxArr = new JSONArray();
                for (String[] m : context) {
                    ctxArr.put(new JSONObject().put("role", m[0]).put("content", m[1]));
                }
                t.put("context", ctxArr);
                t.put("conversation_id", conversationId == null ? "" : conversationId);
                t.put("model_file", modelFile == null ? "" : modelFile);
                t.put("model_name", modelName == null ? "" : modelName);
                t.put("max_tokens", maxTokens);
                t.put("edit", edit);
                t.put("revised_name", revisedName == null ? "" : revisedName);
                t.put("original_uri", originalUri == null ? "" : originalUri);
                t.put("created", System.currentTimeMillis());
                t.put("started_at", 0);
                t.put("status", "queued");
                t.put("result", "");
                t.put("partial", "");
                t.put("error", "");
                t.put("error_shown", false);
                tasks.put(t);
                while (tasks.length() > 30) {
                    // Buang yang tertua yang sudah selesai dulu.
                    int drop = -1;
                    for (int i = 0; i < tasks.length(); i++) {
                        JSONObject o = tasks.optJSONObject(i);
                        if (o != null && LocalJobLogic.isTerminal(o.optString("status"))) {
                            drop = i; break;
                        }
                    }
                    tasks.remove(drop >= 0 ? drop : 0);
                }
                saveTasks(ctx, tasks);
            } catch (Exception ignored) {}
        }
        startProcess(ctx);
        return id;
    }

    /** Ulangi tugas chat yang gagal/terputus dengan parameter yang sama. */
    public static long retryChat(Context ctx, long taskId) {
        JSONObject old = findTask(ctx, taskId);
        if (old == null) return -1;
        List<String[]> context = new ArrayList<>();
        JSONArray ctxArr = old.optJSONArray("context");
        if (ctxArr != null) {
            for (int i = 0; i < ctxArr.length(); i++) {
                JSONObject m = ctxArr.optJSONObject(i);
                if (m != null) {
                    context.add(new String[]{m.optString("role", "user"),
                            m.optString("content", "")});
                }
            }
        }
        return enqueueTask(ctx, LocalJobLogic.KIND_CHAT,
                old.optBoolean("has_augmented", false) ? old.optString("prompt", "") : null,
                old.optBoolean("has_augmented", false),
                old.optString("system", ""), old.optDouble("temperature", 0.7),
                context, old.optString("conversation_id", ""),
                old.optString("model_file", ""), old.optString("model_name", ""),
                old.optInt("max_tokens", 0), old.optBoolean("edit", false),
                old.optString("revised_name", ""), old.optString("original_uri", ""));
    }

    public static JSONObject findTask(Context ctx, long id) {
        JSONArray tasks = loadTasks(ctx);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t != null && t.optLong("id") == id) return t;
        }
        return null;
    }

    /** Ada tugas agent queued/running? (perilaku lama) */
    public static boolean hasPendingTask(Context ctx) {
        return hasPending(ctx, LocalJobLogic.KIND_AGENT);
    }

    /** Ada generate local apa pun (chat/agent) yang belum selesai? */
    public static boolean hasPendingLocal(Context ctx) {
        return hasPending(ctx, null);
    }

    private static boolean hasPending(Context ctx, String kind) {
        JSONArray tasks = loadTasks(ctx);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            if (kind != null && !kind.equals(
                    LocalJobLogic.normalizeKind(t.optString("kind")))) continue;
            if (LocalJobLogic.isPending(t.optString("status"))) return true;
        }
        return false;
    }

    /** Tugas pending untuk percakapan tertentu, atau null. */
    public static JSONObject pendingTaskForConversation(Context ctx, String convId) {
        JSONArray tasks = loadTasks(ctx);
        JSONObject found = null;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null || !LocalJobLogic.isPending(t.optString("status"))) continue;
            String tc = t.optString("conversation_id", "");
            if (tc.isEmpty() || tc.equals(convId)) found = t;
        }
        return found;
    }

    /** Tugas chat terakhir (apa pun statusnya) untuk percakapan tertentu. */
    public static JSONObject latestChatTask(Context ctx, String convId) {
        JSONArray tasks = loadTasks(ctx);
        JSONObject found = null;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            if (!LocalJobLogic.KIND_CHAT.equals(
                    LocalJobLogic.normalizeKind(t.optString("kind")))) continue;
            if (convId != null && !convId.equals(t.optString("conversation_id", ""))) continue;
            found = t;
        }
        return found;
    }

    public static JSONArray loadTasks(Context ctx) {
        try {
            String raw = AppState.prefs(ctx).getString("agent_tasks", "[]");
            return new JSONArray(raw == null ? "[]" : raw);
        } catch (Throwable e) {
            return new JSONArray();
        }
    }

    public static void saveTasks(Context ctx, JSONArray tasks) {
        try {
            AppState.prefs(ctx).edit()
                    .putString("agent_tasks", tasks.toString()).apply();
        } catch (Throwable ignored) {}
    }

    private static void updateTaskFields(Context ctx, long id, JSONObject fields) {
        synchronized (AppState.LOCK) {
            JSONArray tasks = loadTasks(ctx);
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject t = tasks.optJSONObject(i);
                if (t != null && t.optLong("id") == id) {
                    try {
                        java.util.Iterator<String> keys = fields.keys();
                        while (keys.hasNext()) {
                            String k = keys.next();
                            t.put(k, fields.get(k));
                        }
                    } catch (Exception ignored) {}
                    break;
                }
            }
            saveTasks(ctx, tasks);
        }
    }

    private static JSONObject fields(Object... kv) {
        JSONObject o = new JSONObject();
        try {
            for (int i = 0; i + 1 < kv.length; i += 2) o.put(String.valueOf(kv[i]), kv[i + 1]);
        } catch (Exception ignored) {}
        return o;
    }

    public static void markErrorShown(Context ctx, long id) {
        updateTaskFields(ctx, id, fields("error_shown", true));
    }

    /**
     * Pulihkan state setelah proses mati: tugas agent running diantrikan
     * ulang (perilaku lama); tugas chat running ditandai terputus dengan
     * pesan jelas + opsi Coba lagi (tidak diam, tidak mengulang diam-diam).
     * @return jumlah tugas chat yang ditandai terputus
     */
    public static int recoverStaleTasks(Context ctx) {
        int interrupted = 0;
        synchronized (AppState.LOCK) {
            JSONArray tasks = loadTasks(ctx);
            boolean changed = false;
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject t = tasks.optJSONObject(i);
                if (t == null || !"running".equals(t.optString("status"))) continue;
                String kind = LocalJobLogic.normalizeKind(t.optString("kind"));
                try {
                    if (LocalJobLogic.shouldMarkInterrupted(kind, "running", running)) {
                        t.put("status", "error");
                        t.put("error", LocalJobLogic.interruptedMessage());
                        t.put("result", t.optString("partial", ""));
                        t.put("error_shown", false);
                        interrupted++;
                        changed = true;
                    } else if (LocalJobLogic.KIND_AGENT.equals(kind) && !running) {
                        t.put("status", "queued");
                        changed = true;
                    }
                } catch (Exception ignored) {}
            }
            if (changed) saveTasks(ctx, tasks);
        }
        return interrupted;
    }

    /**
     * Stop generate yang sedang jalan (dari UI/notifikasi). Bila belum
     * jalan (queued), tugas pending pertama ditandai stopped.
     */
    public static void requestStopCurrent(Context ctx) {
        if (running) {
            // Flag statis dibaca worker; nativeStop memutus decode.
            stopCurrentFlag = true;
            if (LocalEngine.isAvailable()) LocalEngine.nativeStop();
            return;
        }
        synchronized (AppState.LOCK) {
            JSONArray tasks = loadTasks(ctx);
            for (int i = 0; i < tasks.length(); i++) {
                JSONObject t = tasks.optJSONObject(i);
                if (t != null && "queued".equals(t.optString("status"))) {
                    try {
                        t.put("status", "stopped");
                        t.put("error", "Dihentikan oleh user.");
                    } catch (Exception ignored) {}
                    break;
                }
            }
            saveTasks(ctx, tasks);
        }
    }

    private static volatile boolean stopCurrentFlag = false;

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        LocalEngine.init(this);
        AppState.ensureChannels(this);
        String action = intent == null ? ACTION_START : intent.getAction();
        if (ACTION_STOP_TASK.equals(action)) {
            requestStopCurrent(this);
            return START_STICKY;
        }
        if (ACTION_STOP_AGENT.equals(action)) {
            stopAgentRequested = true;
            prefs().edit().putBoolean("agent_enabled", false).apply();
            // Hanya stop tugas agent; chat local yang jalan diteruskan.
            if (running && LocalJobLogic.KIND_AGENT.equals(currentKind)) {
                requestStopCurrent(this);
            }
            if (worker == null || !worker.isAlive()) shutdown();
            return START_STICKY;
        }
        stopAgentRequested = false;
        recoverStaleTasks(this);
        startForegroundCompat(buildStatusNotification());
        if (worker == null || !worker.isAlive()) {
            worker = new Thread(this::runLoop, "agent-local");
            worker.start();
        }
        return START_STICKY;
    }

    private SharedPreferences prefs() {
        return AppState.prefs(this);
    }

    private boolean agentEnabled() {
        return prefs().getBoolean("agent_enabled", false);
    }

    private int loadedThreads = 0;
    private int loadedCtx = 0;
    private String loadedModelPath = "";

    private boolean modeCepat() {
        return "cepat".equals(prefs().getString("agent_mode", "hemat"));
    }

    private int threadsFor(String kind) {
        if (LocalJobLogic.KIND_CHAT.equals(kind)) return AppState.localThreads();
        return modeCepat() ? AppState.localThreads()
                : Math.min(2, AppState.localThreads());
    }

    private String statusText() {
        if (running) {
            long elapsed = currentStartedAt > 0
                    ? System.currentTimeMillis() - currentStartedAt : 0;
            return LocalJobLogic.notificationText(currentModelName, elapsed);
        }
        int queued = countQueued();
        return "Agent local siaga (" + (modeCepat() ? "Cepat" : "Hemat") + ")"
                + (queued > 0 ? " • " + queued + " tugas antri" : " • menunggu tugas");
    }

    private int countQueued() {
        JSONArray tasks = loadTasks(this);
        int n = 0;
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t != null && "queued".equals(t.optString("status"))) n++;
        }
        return n;
    }

    /** Tugas berikutnya yang boleh jalan (chat selalu, agent bila siaga aktif). */
    private JSONObject nextRunnable() {
        JSONArray tasks = loadTasks(this);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null || !"queued".equals(t.optString("status"))) continue;
            if (LocalJobLogic.isRunnable(t.optString("kind"), agentEnabled())) return t;
        }
        return null;
    }

    private void runLoop() {
        recoverStaleTasks(this);
        // Mode Cepat: muat model sejak siaga agar tugas pertama langsung jalan.
        if (agentEnabled() && modeCepat()) ensureModelLoaded(null);
        else if (!agentEnabled() && !hasPendingLocal(this)
                && LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded() && !running) {
            LocalEngine.unloadModel();
        }
        updateStatusNotification();
        while (true) {
            JSONObject task = nextRunnable();
            if (task == null) {
                if (agentEnabled() && !stopAgentRequested) {
                    sleepQuiet(1500);
                    continue;
                }
                break;
            }
            String kind = LocalJobLogic.normalizeKind(task.optString("kind"));
            if (LocalJobLogic.KIND_AGENT.equals(kind)) {
                // Pengaman baterai/panas hanya untuk tugas agent siaga;
                // chat yang baru dikirim user tidak ditunda diam-diam.
                int[] bat = AppState.battery(this);
                if (bat[0] < 20 && bat[1] == 0
                        && !prefs().getBoolean("agent_battery_override", false)) {
                    updateStatusNotification("Agent menunggu: baterai " + bat[0]
                            + "% dan tidak dicas. Colok charger atau aktifkan override di panel Agent.");
                    waitCheckingEnabled(30000);
                    continue;
                }
                if (AppState.thermalStatus(this) >= 3) {
                    updateStatusNotification("Agent menunggu: HP sedang panas, tugas ditunda sampai adem.");
                    waitCheckingEnabled(30000);
                    continue;
                }
            }
            runTask(task);
            updateStatusNotification();
            if (LocalJobLogic.KIND_AGENT.equals(kind) && !modeCepat()
                    && nextRunnable() != null && agentEnabled()) {
                updateStatusNotification("Agent Hemat: jeda sebentar antar tugas…");
                waitCheckingEnabled(5000);
            }
        }
        shutdown();
    }

    private void runTask(JSONObject task) {
        long id = task.optLong("id");
        String kind = LocalJobLogic.normalizeKind(task.optString("kind"));
        boolean isChat = LocalJobLogic.KIND_CHAT.equals(kind);
        running = true;
        currentTaskId = id;
        currentKind = kind;
        currentPartial = "";
        currentStartedAt = System.currentTimeMillis();
        stopCurrentFlag = false;
        stopCurrentRequested = false;
        File model = modelFileFor(task);
        currentModelName = modelDisplayName(task, model);
        updateTaskFields(this, id, fields(
                "status", "running", "started_at", currentStartedAt,
                "partial", "", "model_name", currentModelName));
        updateStatusNotification();
        tickerHandler.removeCallbacks(notifTicker);
        tickerHandler.postDelayed(notifTicker, 1000);
        acquireWakeLock();
        StringBuilder sb = new StringBuilder();
        final boolean[] genFinished = {false};
        try {
            if (!LocalEngine.isAvailable()) {
                throw new Exception(AppState.localUnavailableMessage());
            }
            if (!model.exists()) {
                throw new Exception("Model local belum ada di HP. Buka \"Model Local\", "
                        + "download dari katalog (rekomendasi Qwen2.5 1.5B) atau import file .gguf.");
            }
            if (!AppState.isGguf(model)) {
                throw new Exception("File model " + model.getName()
                        + " bukan GGUF valid / mungkin korup. Download ulang atau import model lain.");
            }
            AppState.CatalogModel catalog = AppState.catalogByFile(model.getName());
            if (catalog != null && model.length() != catalog.size) {
                throw new Exception("File model " + catalog.name + " belum utuh ("
                        + AppState.humanSize(model.length()) + " dari "
                        + AppState.humanSize(catalog.size)
                        + "). Download ulang model ini di panel Model Local sampai selesai.");
            }
            String loadErr = ensureModelLoaded(task);
            if (loadErr != null) throw new Exception(loadErr);

            String system = task.optString("system", "");
            List<String[]> contextPairs = new ArrayList<>();
            JSONArray ctxArr = task.optJSONArray("context");
            if (ctxArr != null) {
                for (int i = 0; i < ctxArr.length(); i++) {
                    JSONObject m = ctxArr.optJSONObject(i);
                    if (m != null) {
                        contextPairs.add(new String[]{
                                m.optString("role", "user"), m.optString("content", "")});
                    }
                }
            }
            // Tugas lama/antre pun dibersihkan: hasil media tidak
            // boleh jadi konteks chat teks.
            contextPairs = MediaResultLogic.sanitizeChatContext(contextPairs);
            String augmented = task.optBoolean("has_augmented", !isChat)
                    ? task.optString("prompt", "") : null;
            int nCtx = AppState.contextForLocalTask(model, augmented);
            ContextTrimmer.Trimmed trimmed = ContextTrimmer.trimForLocal(
                    system, contextPairs, augmented, nCtx, model.length());
            List<String> roles = trimmed.roles;
            List<String> contents = trimmed.contents;
            String formatted = null;
            try {
                formatted = LocalEngine.nativeFormatChat(
                        roles.toArray(new String[0]), contents.toArray(new String[0]));
            } catch (Throwable ignored) {}
            boolean usedNativeTemplate = formatted != null && !formatted.isEmpty();
            if (!usedNativeTemplate) formatted = chatMlFallback(roles, contents);

            float temp = (float) task.optDouble("temperature", 0.7);
            // max_tokens <= 0 berarti tanpa limit (default v1.9.0 dan
            // tugas lama/antre). Native berhenti saat model selesai
            // sendiri (EOG) atau user menekan Stop; konteks digeser
            // aman saat KV cache penuh, jawaban tidak dipotong.
            int maxTokens = task.optInt("max_tokens",
                    ContextTrimmer.UNLIMITED_TOKENS);
            final int[] tokenCount = {0};
            final boolean[] thermalStop = {false};
            final boolean[] watchdogFired = {false};
            final long genStart = currentStartedAt;
            final long[] firstTokenAt = {0};
            final long[] promptStartAt = {0};
            final long[] promptDoneAt = {0};
            final int[] promptTotal = {ContextTrimmer.estimateTokens(formatted)};
            final long timeoutMs = LocalGenLogic.firstTokenTimeoutMs(model.length());
            // Watchdog token pertama + grace: native macet tidak mengunci
            // antrian selamanya; tugas ditandai error walau thread native
            // belum kembali (hasil akhirnya diabaikan).
            new Thread(() -> {
                try {
                    Thread.sleep(timeoutMs);
                    if (genFinished[0] || firstTokenAt[0] != 0) return;
                    watchdogFired[0] = true;
                    if (LocalEngine.isAvailable()) LocalEngine.nativeStop();
                    Thread.sleep(LocalGenLogic.WATCHDOG_GRACE_MS);
                    if (genFinished[0]) return;
                    genFinished[0] = true;
                    String msg = LocalGenLogic.watchdogMessage(timeoutMs)
                            + " Mesin local tidak merespons Stop; tutup lalu buka lagi "
                            + "aplikasi bila chat local berikutnya ikut macet.";
                    finishTaskError(task, sb.toString().trim(), msg, null);
                } catch (InterruptedException ignored) {}
            }, "local-watchdog").start();

            final long[] lastPartialSave = {0};
            LocalEngine.TokenCallback callback = new LocalEngine.TokenCallback() {
                @Override public void onProgress(int stage, int done, int total) {
                    if (stage == LocalGenLogic.STAGE_PROMPT) {
                        if (promptStartAt[0] == 0) promptStartAt[0] = System.currentTimeMillis();
                        if (total > 0) promptTotal[0] = total;
                        if (total > 0 && done >= total) {
                            promptDoneAt[0] = System.currentTimeMillis();
                        }
                    }
                }
                @Override public void onToken(String token) {
                    if (firstTokenAt[0] == 0) firstTokenAt[0] = System.currentTimeMillis();
                    synchronized (sb) { sb.append(token); }
                    currentPartial = sb.toString();
                    tokenCount[0]++;
                    long now = System.currentTimeMillis();
                    if (now - lastPartialSave[0] >= 2000) {
                        lastPartialSave[0] = now;
                        updateTaskFields(AgentService.this, id,
                                fields("partial", currentPartial));
                    }
                    if (tokenCount[0] % 32 == 0
                            && AppState.thermalStatus(AgentService.this) >= 3) {
                        thermalStop[0] = true;
                        LocalEngine.nativeStop();
                    }
                }
            };
            int rc = 1;
            boolean retried = false;
            while (true) {
                if (stopCurrentFlag || stopCurrentRequested) { rc = 1; break; }
                rc = LocalEngine.nativeGenerate(formatted, temp, 0.9f, 40, maxTokens, callback);
                if (LocalGenLogic.shouldRetryWithChatMl(
                        rc, tokenCount[0], usedNativeTemplate, retried)
                        && !stopCurrentFlag) {
                    retried = true;
                    usedNativeTemplate = false;
                    formatted = chatMlFallback(roles, contents);
                    continue;
                }
                break;
            }
            if (genFinished[0]) return; // watchdog grace sudah menutup tugas
            genFinished[0] = true;
            if (watchdogFired[0] && tokenCount[0] == 0) rc = -7;
            String answer = sb.toString().trim();
            if (isChat && MediaResultLogic.isMediaResultEcho(answer)) {
                answer = "Halo! Ada yang bisa saya bantu?";
            }
            long elapsed = Math.max(1, System.currentTimeMillis() - genStart);
            double perSec = tokenCount[0] > 0 ? tokenCount[0] * 1000.0 / elapsed : 0;
            double firstSec = firstTokenAt[0] > 0
                    ? (firstTokenAt[0] - genStart) / 1000.0 : 0;
            String meter = null;
            if (tokenCount[0] > 0) {
                meter = ContextTrimmer.tokenMeter(
                        ContextTrimmer.estimateTokens(formatted), tokenCount[0],
                        nCtx, perSec, firstSec);
                if (trimmed.droppedMessages > 0 || trimmed.truncatedMessages > 0) {
                    meter += " Riwayat lama dipangkas agar cepat.";
                }
                double promptSec = promptDoneAt[0] > promptStartAt[0]
                        ? (promptDoneAt[0] - promptStartAt[0]) / 1000.0 : 0;
                double promptPerSec = promptSec > 0 && promptTotal[0] > 0
                        ? promptTotal[0] / promptSec : 0;
                recordDebug(model, "selesai", tokenCount[0] + " token, kata pertama "
                        + String.format(java.util.Locale.US, "%.1f", firstSec)
                        + " dtk, prompt " + promptTotal[0] + " token"
                        + (promptPerSec > 0 ? String.format(java.util.Locale.US,
                                " (%.1f token/dtk)", promptPerSec) : "")
                        + ", generate " + String.format(java.util.Locale.US,
                                "%.1f", perSec) + " token/dtk"
                        + ", thread " + threadsFor(kind) + "/"
                        + Runtime.getRuntime().availableProcessors()
                        + ", n_ctx " + nCtx + ", batch 256/128 chunk 64");
            }
            boolean userStopped = stopCurrentFlag || stopCurrentRequested;
            if (rc < 0) {
                String msg = rc == -7
                        ? LocalGenLogic.watchdogMessage(timeoutMs)
                        : rc == -4
                        ? "Konteks kepenuhan. Mulai chat baru lalu kirim lagi."
                        : rc == -8
                        ? "Model local ini tidak mendukung geser konteks, "
                                + "jadi jawaban sangat panjang berhenti di "
                                + "batas konteks model. Coba model local lain."
                        : "Generate local gagal (kode " + rc
                                + "). Coba lagi, atau lepas lalu muat ulang model "
                                + "di panel Model Local.";
                recordDebug(model, "generate", msg);
                finishTaskError(task, answer, msg, meter);
            } else if (rc == 1) {
                String reason = thermalStop[0]
                        ? "Dihentikan otomatis karena HP terlalu panas."
                        : "Dihentikan oleh user.";
                if (!answer.isEmpty() && !task.optBoolean("edit", false)) {
                    appendToTaskConversation(task, answer);
                }
                updateTaskFields(this, id, fields(
                        "status", "stopped", "result", answer,
                        "error", reason, "meter", meter == null ? "" : meter,
                        "partial", answer));
                if (isChat) {
                    notifyResult("Balasan local berhenti", reason, task);
                } else {
                    notifyResult("Tugas agent berhenti", reason, task);
                }
            } else if (answer.isEmpty()) {
                String msg = "Model langsung berhenti tanpa jawaban (token akhir "
                        + "di awal). Coba kirim lagi, mulai chat baru, atau ganti model.";
                recordDebug(model, "jawaban kosong", msg);
                finishTaskError(task, answer, msg, meter);
            } else if (task.optBoolean("edit", false)) {
                finishEditTask(task, answer, meter);
            } else {
                appendToTaskConversation(task, answer);
                updateTaskFields(this, id, fields(
                        "status", "done", "result", answer, "error", "",
                        "meter", meter == null ? "" : meter, "partial", answer));
                notifyResult(isChat ? "Balasan selesai" : "Tugas agent selesai",
                        preview(answer), task);
            }
            if (userStopped) stopCurrentFlag = false;
        } catch (Throwable t) {
            if (!genFinished[0]) {
                genFinished[0] = true;
                String msg = t.getMessage() == null
                        ? t.getClass().getSimpleName() : t.getMessage();
                recordDebug(model, "error", msg);
                finishTaskError(task, sb.toString().trim(), msg, null);
            }
        } finally {
            tickerHandler.removeCallbacks(notifTicker);
            releaseWakeLock();
            running = false;
            currentTaskId = -1;
            currentKind = "";
            currentModelName = "";
            currentStartedAt = 0;
            currentPartial = "";
            stopCurrentFlag = false;
            stopCurrentRequested = false;
            // Hemat: lepas model setelah tugas agent; chat berikutnya
            // memuat lagi. Bila tidak ada antrian dan agent mati, shutdown
            // yang melepas model.
            if (!isChat && agentEnabled() && !modeCepat()
                    && LocalEngine.isAvailable()) {
                LocalEngine.unloadModel();
                loadedModelPath = "";
            }
        }
    }

    private void finishTaskError(JSONObject task, String partialAnswer,
                                 String msg, String meter) {
        long id = task.optLong("id");
        boolean isChat = LocalJobLogic.KIND_CHAT.equals(
                LocalJobLogic.normalizeKind(task.optString("kind")));
        // Jawaban parsial yang sudah keluar tetap masuk percakapan asal
        // agar tidak hilang; teks errornya lewat dialog/notifikasi.
        if (partialAnswer != null && !partialAnswer.isEmpty()
                && !task.optBoolean("edit", false)) {
            appendToTaskConversation(task, partialAnswer);
        }
        updateTaskFields(this, id, fields(
                "status", "error", "result", partialAnswer == null ? "" : partialAnswer,
                "error", msg, "error_shown", false,
                "meter", meter == null ? "" : meter,
                "partial", partialAnswer == null ? "" : partialAnswer));
        notifyResult(isChat ? "Chat local bermasalah" : "Tugas agent gagal", msg, task);
    }

    /** Edit file selesai di background: simpan revisi pending persisten. */
    private void finishEditTask(JSONObject task, String answer, String meter) {
        long id = task.optLong("id");
        EditProtocol.Parsed parsed = EditProtocol.parseAnswer(answer);
        String shown;
        if (parsed.revised != null) {
            String original = "";
            // Isi file asal ada di prompt augmented; diff ringkas dari
            // revisi saja bila original tidak tersimpan terpisah.
            try {
                File origFile = new File(AppState.backupsDir(this), "pending-original.txt");
                if (origFile.exists()) {
                    original = new String(java.nio.file.Files.readAllBytes(
                            origFile.toPath()), StandardCharsets.UTF_8);
                }
            } catch (Exception ignored) {}
            String diff = EditProtocol.diffSummary(original, parsed.revised, 40);
            shown = (parsed.explanation.isEmpty() ? "" : parsed.explanation + "\n\n")
                    + "Revisi " + task.optString("revised_name", "file") + " siap.\n" + diff;
            try {
                File revFile = new File(AppState.backupsDir(this), "pending-revision.txt");
                try (FileOutputStream out = new FileOutputStream(revFile)) {
                    out.write(parsed.revised.getBytes(StandardCharsets.UTF_8));
                }
                prefs().edit()
                        .putString("pending_revision_conv",
                                task.optString("conversation_id", ""))
                        .putString("pending_revision_name",
                                task.optString("revised_name", ""))
                        .putString("pending_revision_uri",
                                task.optString("original_uri", ""))
                        .apply();
            } catch (Exception ignored) {}
        } else {
            shown = answer;
        }
        appendToTaskConversation(task, shown);
        updateTaskFields(this, id, fields(
                "status", "done", "result", shown, "error", "",
                "meter", meter == null ? "" : meter, "partial", shown));
        notifyResult("Balasan selesai", preview(shown), task);
    }

    private File modelFileFor(JSONObject task) {
        String name = task == null ? "" : task.optString("model_file", "");
        if (name == null || name.isEmpty()) return AppState.currentModelFile(this);
        return new File(AppState.modelsDir(this), name);
    }

    private String modelDisplayName(JSONObject task, File model) {
        String name = task == null ? "" : task.optString("model_name", "");
        if (name != null && !name.isEmpty()) return name;
        AppState.CatalogModel cm = model == null ? null
                : AppState.catalogByFile(model.getName());
        return cm != null ? cm.name : model == null ? "" : model.getName();
    }

    /** @return null bila model termuat, pesan error bila gagal. */
    private String ensureModelLoaded(JSONObject task) {
        if (!LocalEngine.isAvailable()) return AppState.localUnavailableMessage();
        File model = modelFileFor(task);
        String kind = task == null ? LocalJobLogic.KIND_AGENT
                : LocalJobLogic.normalizeKind(task.optString("kind"));
        String augmented = task != null && task.optBoolean("has_augmented", false)
                ? task.optString("prompt", "") : null;
        int nCtx = AppState.contextForLocalTask(model, augmented);
        int threads = threadsFor(kind);
        if (LocalEngine.nativeIsLoaded()) {
            if (loadedThreads == threads && loadedCtx == nCtx
                    && model.getAbsolutePath().equals(loadedModelPath)
                    && model.getAbsolutePath().equals(LocalEngine.loadedPath)) return null;
            LocalEngine.unloadModel();
        }
        if (!model.exists()) {
            return "Model local belum ada. Download/import model dulu di panel Model Local.";
        }
        if (!AppState.isGguf(model)) {
            return "File model " + model.getName() + " bukan GGUF valid / mungkin korup.";
        }
        loadedThreads = threads;
        loadedCtx = nCtx;
        loadedModelPath = model.getAbsolutePath();
        String err = LocalEngine.loadModel(model.getAbsolutePath(), nCtx, threads);
        if (err != null) {
            loadedModelPath = "";
            return "Gagal memuat model: " + err
                    + " (RAM bebas mungkin kurang untuk model sebesar ini; tutup aplikasi "
                    + "berat lain, atau kembali pakai model kecil seperti Qwen2.5 1.5B "
                    + "dari katalog.)";
        }
        return null;
    }

    private void recordDebug(File model, String stageName, String detail) {
        AppState.CatalogModel cm = model == null ? null
                : AppState.catalogByFile(model.getName());
        String name = cm != null ? cm.name : model == null ? "-" : model.getName();
        prefs().edit().putString("local_debug", LocalGenLogic.debugLine(
                name, stageName, detail, System.currentTimeMillis())).apply();
    }

    private String chatMlFallback(List<String> roles, List<String> contents) {
        return LocalGenLogic.chatMlFallback(roles, contents);
    }

    private String preview(String s) {
        String one = s == null ? "" : s.replace('\n', ' ').trim();
        return one.length() > 160 ? one.substring(0, 160) + "…" : one;
    }

    private void shutdown() {
        tickerHandler.removeCallbacks(notifTicker);
        running = false;
        currentTaskId = -1;
        currentKind = "";
        currentModelName = "";
        currentStartedAt = 0;
        currentPartial = "";
        releaseWakeLock();
        if (LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
            LocalEngine.unloadModel();
            loadedModelPath = "";
        }
        stopForeground(true);
        stopSelf();
    }

    private void startForegroundCompat(Notification n) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(AppState.NOTIF_AGENT, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        } else if (Build.VERSION.SDK_INT >= 29) {
            startForeground(AppState.NOTIF_AGENT, n,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
        } else {
            startForeground(AppState.NOTIF_AGENT, n);
        }
    }

    private PendingIntent actionIntent(String action, int code) {
        Intent i = new Intent(this, ServiceActionReceiver.class)
                .setAction(AppState.action(this, action));
        return PendingIntent.getBroadcast(this, code, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /**
     * Notifikasi foreground wajib Android, dibuat senyap/minimal:
     * channel importance LOW, tanpa bunyi/getar/heads-up. Yang menarik
     * perhatian hanya notifikasi balasan selesai (channel hasil).
     */
    private Notification buildStatusNotification() {
        boolean isChat = running && LocalJobLogic.KIND_CHAT.equals(currentKind);
        Notification.Builder b = new Notification.Builder(this, AppState.CH_AGENT)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(I18n.tr(this, isChat
                        ? AppState.appName(this) : "Agent local siaga"))
                .setContentText(statusText())
                .setContentIntent(AppState.openAppIntent(this, 21,
                        running ? currentConversationId() : null))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setDefaults(0)
                .setSound(null)
                .setVibrate(null)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setPriority(Notification.PRIORITY_LOW);
        if (running) {
            b.addAction(new Notification.Action.Builder(null, "Stop",
                    actionIntent(ACTION_STOP_TASK, 22)).build());
        }
        if (agentEnabled()) {
            b.addAction(new Notification.Action.Builder(null, "Matikan agent",
                    actionIntent(ACTION_STOP_AGENT, 23)).build());
        }
        return b.build();
    }

    private String currentConversationId() {
        JSONObject t = findTask(this, currentTaskId);
        return t == null ? null : t.optString("conversation_id", "");
    }

    private void updateStatusNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm != null) nm.notify(AppState.NOTIF_AGENT, buildStatusNotification());
    }

    private void updateStatusNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        Notification n = new Notification.Builder(this, AppState.CH_AGENT)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(I18n.tr(this, "Agent local siaga"))
                .setContentText(text)
                .setStyle(new Notification.BigTextStyle().bigText(text))
                .setContentIntent(AppState.openAppIntent(this, 21))
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setDefaults(0)
                .setSound(null)
                .setVibrate(null)
                .setCategory(Notification.CATEGORY_SERVICE)
                .setPriority(Notification.PRIORITY_LOW)
                .build();
        nm.notify(AppState.NOTIF_AGENT, n);
    }

    /** Hasil masuk ke percakapan asal tugas, bukan yang sedang dibuka. */
    private void appendToTaskConversation(JSONObject task, String answer) {
        String convId = task.optString("conversation_id", "");
        if (convId.isEmpty()) {
            AppState.appendHistory(this, "assistant", answer);
        } else {
            ConversationStore.appendMessage(this, convId, "assistant", answer);
        }
    }

    /**
     * Satu notifikasi hasil: cuplikan jawaban + nama model, bunyi/getar
     * mengikuti channel sistem, ketuk membuka percakapan asal. Tidak
     * ditampilkan bila user sedang membuka percakapan itu di foreground.
     */
    private void notifyResult(String title, String text, JSONObject task) {
        String convId = task == null ? "" : task.optString("conversation_id", "");
        if (!LocalJobLogic.shouldNotifyResult(
                appForeground, foregroundConversationId, convId)) return;
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        if (nm == null) return;
        String modelName = task == null ? "" : task.optString("model_name", "");
        String body = (modelName == null || modelName.isEmpty())
                ? text : text + "\n" + modelName;
        Notification n = new Notification.Builder(this, AppState.CH_RESULT)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(I18n.tr(this, title))
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(AppState.openAppIntent(this, 24,
                        convId.isEmpty() ? null : convId))
                .setAutoCancel(true)
                .setCategory(Notification.CATEGORY_MESSAGE)
                .build();
        nm.notify(AppState.NOTIF_RESULT, n);
    }

    private void acquireWakeLock() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm == null) return;
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "aichat:agent");
            wakeLock.setReferenceCounted(false);
            wakeLock.acquire(30L * 60 * 1000);
        } catch (Exception ignored) {}
    }

    private void releaseWakeLock() {
        try {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        } catch (Exception ignored) {}
        wakeLock = null;
    }

    private void waitCheckingEnabled(long totalMs) {
        long waited = 0;
        while (waited < totalMs && agentEnabled()) {
            // Chat yang masuk saat agent menunggu tetap dilayani.
            JSONObject next = nextRunnable();
            if (next != null && LocalJobLogic.KIND_CHAT.equals(
                    LocalJobLogic.normalizeKind(next.optString("kind")))) return;
            sleepQuiet(2000);
            waited += 2000;
        }
    }

    private void sleepQuiet(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException ignored) {}
    }

    @Override
    public void onDestroy() {
        tickerHandler.removeCallbacks(notifTicker);
        releaseWakeLock();
        super.onDestroy();
    }
}
