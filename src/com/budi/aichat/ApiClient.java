package com.budi.aichat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Klien chat cloud/LAN: OpenAI-compatible (OpenRouter/OpenAI/Groq/
 * DeepSeek/Together/Gemini/Hugging Face/custom, Ollama & LM Studio LAN)
 * dan Anthropic Messages API native untuk Claude (chat + vision).
 * Semua method jaringan harus dipanggil dari background thread.
 */
public final class ApiClient {
    public interface StreamCallback {
        void onToken(String token);
    }

    private volatile HttpURLConnection active;
    private volatile boolean cancelled;

    public void cancel() {
        cancelled = true;
        HttpURLConnection c = active;
        if (c != null) c.disconnect();
    }

    public boolean isCancelled() {
        return cancelled;
    }

    /** Normalisasi Base URL: tambah skema bila perlu, buang slash & suffix endpoint. */
    public static String normalizeBase(String base) {
        String b = base == null ? "" : base.trim();
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (b.endsWith("/chat/completions")) b = b.substring(0, b.length() - "/chat/completions".length());
        if (b.endsWith("/models")) b = b.substring(0, b.length() - "/models".length());
        while (b.endsWith("/")) b = b.substring(0, b.length() - 1);
        if (!b.isEmpty() && !b.startsWith("http://") && !b.startsWith("https://")) {
            // IP LAN / localhost -> http, selain itu https
            String host = b.split("/")[0].split(":")[0];
            boolean lan = host.equals("localhost") || host.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");
            b = (lan ? "http://" : "https://") + b;
        }
        return b;
    }

    private HttpURLConnection open(String url, String apiKey, String method) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(0); // jawaban tanpa limit: jangan putus karena lama
        conn.setRequestProperty("Accept", "application/json, text/event-stream");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            conn.setRequestProperty("Authorization", "Bearer " + apiKey.trim());
        }
        if (url.contains("openrouter.ai")) {
            conn.setRequestProperty("HTTP-Referer", "https://aichat.local");
            conn.setRequestProperty("X-Title", "Mz Local Agent");
        }
        active = conn;
        return conn;
    }

    private static String readLimited(InputStream in, int maxChars) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[4096];
            int n;
            while ((n = r.read(buf)) != -1 && sb.length() < maxChars) {
                sb.append(buf, 0, Math.min(n, maxChars - sb.length()));
            }
        }
        return sb.toString();
    }

    private static String errorMessage(int code, String body) {
        String detail = body == null ? "" : body.trim();
        // Coba ambil pesan error JSON yang lebih manusiawi
        try {
            JSONObject o = new JSONObject(detail);
            if (o.has("error")) {
                Object e = o.get("error");
                if (e instanceof JSONObject) detail = ((JSONObject) e).optString("message", detail);
                else detail = String.valueOf(e);
            } else if (o.has("message")) {
                detail = o.optString("message", detail);
            }
        } catch (Exception ignored) {}
        if (detail.length() > 500) detail = detail.substring(0, 500) + "…";
        String hint = "";
        if (code == 401 || code == 403) hint = " (API key salah/kosong, atau tidak punya akses)";
        else if (code == 404) hint = " (Base URL atau nama model tidak ditemukan)";
        else if (code == 429) hint = " (kena rate limit / saldo habis, coba lagi nanti)";
        return "HTTP " + code + hint + (detail.isEmpty() ? "" : ": " + detail);
    }

    /** GET {base}/models -> daftar id model (kind-aware). */
    public List<String> fetchModels(String kind, String baseUrl, String apiKey)
            throws Exception {
        if ("claude".equals(kind)) {
            String base = normalizeBase(baseUrl);
            if (base.isEmpty()) base = "https://api.anthropic.com/v1";
            HttpURLConnection conn = openAnthropic(base + "/models", apiKey, "GET");
            try {
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    throw new Exception(errorMessage(code,
                            readLimited(conn.getErrorStream(), 4000)));
                }
                return parseModelsJson(readLimited(conn.getInputStream(), 2_000_000));
            } finally {
                conn.disconnect();
                active = null;
            }
        }
        return fetchModels(baseUrl, apiKey);
    }

    private HttpURLConnection openAnthropic(String url, String apiKey, String method)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(0); // jawaban tanpa limit: jangan putus karena lama
        conn.setRequestProperty("Accept", "application/json, text/event-stream");
        if (apiKey != null && !apiKey.trim().isEmpty()) {
            conn.setRequestProperty("x-api-key", apiKey.trim());
        }
        conn.setRequestProperty("anthropic-version", "2023-06-01");
        active = conn;
        return conn;
    }

    /** GET {base}/models -> daftar id model. */
    public List<String> fetchModels(String baseUrl, String apiKey) throws Exception {
        String base = normalizeBase(baseUrl);
        if (base.isEmpty()) throw new Exception("Base URL masih kosong.");
        HttpURLConnection conn = open(base + "/models", apiKey, "GET");
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception(errorMessage(code, readLimited(conn.getErrorStream(), 4000)));
            }
            String body = readLimited(conn.getInputStream(), 2_000_000);
            return parseModelsJson(body);
        } finally {
            conn.disconnect();
            active = null;
        }
    }

    /** Parse body GET /models (format OpenAI: {"data":[{"id":...}]}). */
    public static List<String> parseModelsJson(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        JSONArray data = o.optJSONArray("data");
        List<String> out = new ArrayList<>();
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject m = data.optJSONObject(i);
                if (m != null) {
                    String id = m.optString("id", "");
                    if (!id.isEmpty()) out.add(id);
                }
            }
        }
        if (out.isEmpty()) {
            throw new Exception("Server menjawab, tapi daftar model kosong/tidak dikenal formatnya.");
        }
        return out;
    }

    /** Hasil parse satu baris SSE. */
    public static final class SseResult {
        public final String content; // null bila tidak ada token di baris ini
        public final boolean done;   // true bila [DONE] / error provider
        public final String finishReason; // length/max_tokens bila terpotong

        SseResult(String content, boolean done) {
            this(content, done, null);
        }

        SseResult(String content, boolean done, String finishReason) {
            this.content = content;
            this.done = done;
            this.finishReason = finishReason;
        }
    }

    /** True bila jawaban terpotong batas output provider/model. */
    public static boolean isLengthFinish(String finishReason) {
        if (finishReason == null) return false;
        String f = finishReason.trim().toLowerCase(java.util.Locale.US);
        return f.equals("length") || f.equals("max_tokens")
                || f.equals("max_output_tokens")
                || f.equals("max_completion_tokens")
                || f.equals("token_limit") || f.equals("output_limit");
    }

    /**
     * Pesan lanjutan otomatis bila provider memotong jawaban karena
     * batas output: prompt asal + ekor jawaban yang sudah tampil +
     * instruksi lanjut tepat dari titik terpotong tanpa mengulang.
     * Ekor dibatasi agar konteks provider tidak ikut meledak; teks
     * yang sudah tampil di aplikasi tidak berubah/dipotong.
     */
    public static JSONArray continuationMessages(JSONArray messages,
                                                 String partial)
            throws Exception {
        JSONArray out = new JSONArray();
        for (int i = 0; i < messages.length(); i++) out.put(messages.get(i));
        String tail = partial == null ? "" : partial;
        int maxTail = 16000;
        if (tail.length() > maxTail) tail = tail.substring(tail.length() - maxTail);
        if (!tail.isEmpty()) {
            out.put(new JSONObject().put("role", "assistant").put("content", tail));
        }
        out.put(new JSONObject().put("role", "user").put("content",
                "Jawabanmu sebelumnya terpotong oleh batas sistem. "
                        + "Lanjutkan tepat dari titik terakhir jawaban itu, "
                        + "tanpa mengulang isi yang sudah ada, tanpa pengantar, "
                        + "tanpa menyebut instruksi ini, dan selesaikan jawabannya."));
        return out;
    }

    /** Parse satu baris SSE "data: {...}". */
    public static SseResult parseSseLine(String line) {
        String s = line == null ? "" : line.trim();
        if (!s.startsWith("data:")) return new SseResult(null, false);
        String data = s.substring(5).trim();
        if (data.equals("[DONE]")) return new SseResult(null, true);
        if (data.isEmpty()) return new SseResult(null, false);
        try {
            JSONObject o = new JSONObject(data);
            if (o.has("error")) {
                Object e = o.get("error");
                String msg = (e instanceof JSONObject)
                        ? ((JSONObject) e).optString("message", String.valueOf(e))
                        : String.valueOf(e);
                return new SseResult("\n[Error dari provider: " + msg + "]", true);
            }
            JSONArray choices = o.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject first = choices.optJSONObject(0);
                if (first != null) {
                    String finish = first.isNull("finish_reason") ? null
                            : first.optString("finish_reason", null);
                    String content = "";
                    JSONObject delta = first.optJSONObject("delta");
                    if (delta != null) {
                        content = delta.optString("content", "");
                    } else {
                        JSONObject msg = first.optJSONObject("message");
                        if (msg != null) content = msg.optString("content", "");
                    }
                    if (!content.isEmpty() || finish != null) {
                        return new SseResult(content.isEmpty() ? null : content,
                                false, finish);
                    }
                }
            }
        } catch (Exception ignored) {
            // Baris SSE rusak/keep-alive: lewati saja.
        }
        return new SseResult(null, false);
    }

    /** Pesan error HTTP yang manusiawi (dipakai juga oleh tes). */
    public static String httpErrorMessage(int code, String body) {
        return errorMessage(code, body);
    }

    private static final class RoundResult {
        final String text;
        final String finishReason;
        RoundResult(String text, String finishReason) {
            this.text = text;
            this.finishReason = finishReason;
        }
    }

    /**
     * POST {base}/chat/completions stream SSE, TANPA max_tokens dari
     * aplikasi (jawaban bebas berapa kata, v1.9.0). Bila provider/
     * model tetap memotong karena batas outputnya
     * (finish_reason=length), jawaban dilanjutkan otomatis dari
     * titik terpotong sampai model selesai sendiri atau user Stop.
     */
    public void streamChat(String baseUrl, String apiKey, String model, double temperature,
                           JSONArray messages, StreamCallback callback) throws Exception {
        cancelled = false;
        StringBuilder all = new StringBuilder();
        JSONArray current = messages;
        Integer maxTokens = null; // null = jangan kirim batas apa pun
        boolean useCompletionField = false;
        while (!cancelled) {
            RoundResult round;
            try {
                round = streamChatOnce(baseUrl, apiKey, model, temperature,
                        current, maxTokens, useCompletionField, token -> {
                            all.append(token);
                            callback.onToken(token);
                        });
            } catch (Exception e) {
                // Provider langka yang mewajibkan parameter batas:
                // coba nilai terbesar lalu turun bertahap, hanya bila
                // belum ada token yang tampil agar tidak mengulang isi.
                String msg = String.valueOf(e.getMessage()).toLowerCase(
                        java.util.Locale.US);
                boolean aboutMax = msg.contains("max_tokens")
                        || msg.contains("max_completion_tokens")
                        || msg.contains("max_output_tokens");
                if (cancelled || !aboutMax || all.length() > 0) throw e;
                useCompletionField = msg.contains("max_completion_tokens");
                int[] tiers = {128000, 64000, 32768, 16384, 8192, 4096};
                int next = -1;
                for (int tier : tiers) {
                    if (maxTokens == null || tier < maxTokens) { next = tier; break; }
                }
                if (next < 0) throw e;
                maxTokens = next;
                continue;
            }
            if (cancelled || !isLengthFinish(round.finishReason)) return;
            if (round.text.isEmpty()) {
                throw new Exception("Provider memotong jawaban karena batas "
                        + "output, tetapi tidak memberi isi untuk dilanjutkan.");
            }
            current = continuationMessages(messages, all.toString());
        }
    }

    private RoundResult streamChatOnce(String baseUrl, String apiKey, String model,
                                       double temperature, JSONArray messages,
                                       Integer maxTokens, boolean useCompletionField,
                                       StreamCallback callback) throws Exception {
        String base = normalizeBase(baseUrl);
        if (base.isEmpty()) throw new Exception("Base URL masih kosong. Cek menu Provider dulu ya.");
        if (model == null || model.trim().isEmpty()) {
            throw new Exception("Nama model masih kosong. Isi manual atau tekan \"Ambil daftar model\".");
        }
        JSONObject payload = new JSONObject();
        payload.put("model", model.trim());
        payload.put("messages", messages);
        payload.put("temperature", temperature);
        payload.put("stream", true);
        if (maxTokens != null) {
            payload.put(useCompletionField ? "max_completion_tokens" : "max_tokens",
                    maxTokens.intValue());
        }

        StringBuilder roundText = new StringBuilder();
        String[] finish = {null};
        StreamCallback collect = token -> {
            roundText.append(token);
            callback.onToken(token);
        };
        HttpURLConnection conn = open(base + "/chat/completions", apiKey, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try {
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception(errorMessage(code, readLimited(conn.getErrorStream(), 4000)));
            }
            String ctype = conn.getContentType();
            boolean sse = ctype != null && ctype.contains("text/event-stream");
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                if (!sse) {
                    StringBuilder all = new StringBuilder();
                    String line;
                    boolean looksSse = false;
                    while ((line = r.readLine()) != null) {
                        if (cancelled) return new RoundResult(roundText.toString(), finish[0]);
                        if (line.startsWith("data:")) { looksSse = true; }
                        if (looksSse) {
                            if (!handleSseLine(line, collect, finish)) break;
                        } else {
                            all.append(line).append('\n');
                        }
                    }
                    if (!looksSse) {
                        String text = parseNonStreamContent(all.toString());
                        finish[0] = parseNonStreamFinishReason(all.toString());
                        if (text != null && !text.isEmpty()) collect.onToken(text);
                        else throw new Exception("Jawaban server tidak dikenal formatnya: "
                                + truncate(all.toString().trim(), 300));
                    }
                } else {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (cancelled) return new RoundResult(roundText.toString(), finish[0]);
                        if (!handleSseLine(line, collect, finish)) break;
                    }
                }
            }
        } finally {
            conn.disconnect();
            active = null;
        }
        return new RoundResult(roundText.toString(), finish[0]);
    }

    /** @return false bila stream selesai ([DONE]). */
    private boolean handleSseLine(String line, StreamCallback callback,
                                  String[] finish) {
        SseResult r = parseSseLine(line);
        if (r.content != null) callback.onToken(r.content);
        if (r.finishReason != null) finish[0] = r.finishReason;
        return !r.done;
    }

    private static String parseNonStreamContent(String body) {
        try {
            JSONObject o = new JSONObject(body);
            JSONArray choices = o.optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject first = choices.optJSONObject(0);
                if (first != null) {
                    JSONObject msg = first.optJSONObject("message");
                    if (msg != null) return msg.optString("content", "");
                    return first.optString("text", "");
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    /** finish_reason respons non-stream OpenAI-compatible. */
    public static String parseNonStreamFinishReason(String body) {
        try {
            JSONArray choices = new JSONObject(body).optJSONArray("choices");
            if (choices != null && choices.length() > 0) {
                JSONObject first = choices.optJSONObject(0);
                if (first != null && !first.isNull("finish_reason")) {
                    return first.optString("finish_reason", null);
                }
            }
        } catch (Exception ignored) {}
        return null;
    }

    // ================= Anthropic Claude =================
    /**
     * Konversi messages format OpenAI (system + content string/array
     * text/image_url data URL) ke payload Anthropic Messages.
     * Gambar data URL menjadi blok image base64 native Claude.
     */
    /** Batas output terbesar yang umum didukung Claude terbaru. */
    public static final int ANTHROPIC_MAX_TOKENS = 64000;

    public static JSONObject buildAnthropicPayload(String model, double temperature,
                                                   JSONArray messages)
            throws Exception {
        return buildAnthropicPayload(model, temperature, messages,
                ANTHROPIC_MAX_TOKENS);
    }

    public static JSONObject buildAnthropicPayload(String model, double temperature,
                                                   JSONArray messages, int maxTokens)
            throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", model == null ? "" : model.trim());
        // Anthropic mewajibkan max_tokens: kirim maksimum umum, lalu
        // streamAnthropic menurunkan nilainya bila model menolak dan
        // melanjutkan otomatis bila tetap terpotong.
        payload.put("max_tokens", maxTokens);
        payload.put("temperature", Math.max(0.0, Math.min(1.0, temperature)));
        payload.put("stream", true);
        StringBuilder system = new StringBuilder();
        JSONArray out = new JSONArray();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.optJSONObject(i);
            if (m == null) continue;
            String role = m.optString("role", "user");
            Object content = m.opt("content");
            if ("system".equals(role)) {
                if (content instanceof String) {
                    if (system.length() > 0) system.append("\n\n");
                    system.append((String) content);
                }
                continue;
            }
            JSONArray blocks = new JSONArray();
            if (content instanceof JSONArray) {
                JSONArray arr = (JSONArray) content;
                for (int j = 0; j < arr.length(); j++) {
                    JSONObject part = arr.optJSONObject(j);
                    if (part == null) continue;
                    String type = part.optString("type", "");
                    if ("text".equals(type)) {
                        String text = part.optString("text", "");
                        if (!text.isEmpty()) {
                            blocks.put(new JSONObject().put("type", "text")
                                    .put("text", text));
                        }
                    } else if ("image_url".equals(type)) {
                        JSONObject iu = part.optJSONObject("image_url");
                        String url = iu == null ? "" : iu.optString("url", "");
                        JSONObject image = anthropicImageBlock(url);
                        if (image != null) blocks.put(image);
                    }
                }
            } else {
                String text = content == null ? "" : String.valueOf(content);
                if (!text.isEmpty()) {
                    blocks.put(new JSONObject().put("type", "text")
                            .put("text", text));
                }
            }
            if (blocks.length() == 0) continue;
            // Anthropic menolak dua pesan berurutan role sama pada
            // sebagian model: gabung bloknya.
            if (out.length() > 0) {
                JSONObject last = out.optJSONObject(out.length() - 1);
                if (last != null && role.equals(last.optString("role", ""))) {
                    JSONArray lastBlocks = last.optJSONArray("content");
                    for (int j = 0; j < blocks.length(); j++) {
                        lastBlocks.put(blocks.get(j));
                    }
                    continue;
                }
            }
            out.put(new JSONObject().put("role",
                    "assistant".equals(role) ? "assistant" : "user")
                    .put("content", blocks));
        }
        if (system.length() > 0) payload.put("system", system.toString());
        payload.put("messages", out);
        return payload;
    }

    private static JSONObject anthropicImageBlock(String url) throws Exception {
        if (url == null || url.isEmpty()) return null;
        if (url.startsWith("data:")) {
            int comma = url.indexOf(',');
            if (comma < 0) return null;
            String mime = MediaApi.mimeOfDataUrl(url);
            if (!mime.equals("image/jpeg") && !mime.equals("image/png")
                    && !mime.equals("image/gif") && !mime.equals("image/webp")) {
                mime = "image/jpeg";
            }
            return new JSONObject().put("type", "image")
                    .put("source", new JSONObject()
                            .put("type", "base64")
                            .put("media_type", mime)
                            .put("data", url.substring(comma + 1)));
        }
        return new JSONObject().put("type", "image")
                .put("source", new JSONObject()
                        .put("type", "url").put("url", url));
    }

    /** Parse satu baris SSE Anthropic; content = delta teks. */
    public static SseResult parseAnthropicSseLine(String line) {
        String s = line == null ? "" : line.trim();
        if (!s.startsWith("data:")) return new SseResult(null, false);
        String data = s.substring(5).trim();
        if (data.isEmpty() || data.equals("[DONE]")) {
            return new SseResult(null, data.equals("[DONE]"));
        }
        try {
            JSONObject o = new JSONObject(data);
            String type = o.optString("type", "");
            if ("error".equals(type)) {
                JSONObject e = o.optJSONObject("error");
                String msg = e == null ? data : e.optString("message", data);
                return new SseResult("\n[Error dari provider: " + msg + "]", true);
            }
            if ("message_delta".equals(type)) {
                JSONObject delta = o.optJSONObject("delta");
                String stop = delta == null || delta.isNull("stop_reason")
                        ? null : delta.optString("stop_reason", null);
                if (stop != null) return new SseResult(null, false, stop);
            }
            if ("message_stop".equals(type)) return new SseResult(null, true);
            if ("content_block_delta".equals(type)) {
                JSONObject delta = o.optJSONObject("delta");
                if (delta != null && "text_delta".equals(delta.optString("type", ""))) {
                    String text = delta.optString("text", "");
                    if (!text.isEmpty()) return new SseResult(text, false);
                }
            }
        } catch (Exception ignored) {}
        return new SseResult(null, false);
    }

    /** Parse respons Anthropic non-stream: content[].text. */
    public static String parseAnthropicContent(String body) {
        try {
            JSONObject o = new JSONObject(body);
            JSONArray content = o.optJSONArray("content");
            if (content == null) return null;
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < content.length(); i++) {
                JSONObject block = content.optJSONObject(i);
                if (block != null && "text".equals(block.optString("type", ""))) {
                    sb.append(block.optString("text", ""));
                }
            }
            return sb.length() == 0 ? null : sb.toString();
        } catch (Exception e) {
            return null;
        }
    }

    /** stop_reason respons non-stream Anthropic. */
    public static String parseAnthropicStopReason(String body) {
        try {
            JSONObject o = new JSONObject(body);
            return o.isNull("stop_reason") ? null
                    : o.optString("stop_reason", null);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * POST {base}/messages Anthropic stream SSE. max_tokens wajib di
     * API ini: dikirim maksimum umum (64000), diturunkan bertahap
     * bila model menolak, dan bila jawaban tetap terpotong
     * (stop_reason=max_tokens) dilanjutkan otomatis tanpa mengulang
     * isi sampai model selesai sendiri atau user Stop.
     */
    public void streamAnthropic(String baseUrl, String apiKey, String model,
                                double temperature, JSONArray messages,
                                StreamCallback callback) throws Exception {
        cancelled = false;
        StringBuilder all = new StringBuilder();
        JSONArray current = messages;
        int maxTokens = ANTHROPIC_MAX_TOKENS;
        while (!cancelled) {
            RoundResult round;
            try {
                round = streamAnthropicOnce(baseUrl, apiKey, model,
                        temperature, current, maxTokens, token -> {
                            all.append(token);
                            callback.onToken(token);
                        });
            } catch (Exception e) {
                String msg = String.valueOf(e.getMessage()).toLowerCase(
                        java.util.Locale.US);
                int[] tiers = {64000, 32000, 16384, 8192, 4096};
                int next = -1;
                for (int tier : tiers) {
                    if (tier < maxTokens) { next = tier; break; }
                }
                if (cancelled || all.length() > 0 || next < 0
                        || !msg.contains("max_tokens")) {
                    throw e;
                }
                maxTokens = next;
                continue;
            }
            if (cancelled || !isLengthFinish(round.finishReason)) return;
            if (round.text.isEmpty()) {
                throw new Exception("Claude memotong jawaban karena batas "
                        + "output, tetapi tidak memberi isi untuk dilanjutkan.");
            }
            current = continuationMessages(messages, all.toString());
        }
    }

    private RoundResult streamAnthropicOnce(String baseUrl, String apiKey,
                                            String model, double temperature,
                                            JSONArray messages, int maxTokens,
                                            StreamCallback callback)
            throws Exception {
        String base = normalizeBase(baseUrl);
        if (base.isEmpty()) base = "https://api.anthropic.com/v1";
        if (model == null || model.trim().isEmpty()) {
            throw new Exception("Nama model Claude masih kosong.");
        }
        JSONObject payload = buildAnthropicPayload(model, temperature,
                messages, maxTokens);
        StringBuilder roundText = new StringBuilder();
        String finish = null;
        HttpURLConnection conn = openAnthropic(base + "/messages", apiKey, "POST");
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        try {
            byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
            }
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception(errorMessage(code,
                        readLimited(conn.getErrorStream(), 4000)));
            }
            StringBuilder all = new StringBuilder();
            boolean sawSse = false;
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(),
                            StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    if (cancelled) break;
                    if (line.startsWith("data:") || line.startsWith("event:")) {
                        sawSse = true;
                        SseResult result = parseAnthropicSseLine(line);
                        if (result.content != null) {
                            roundText.append(result.content);
                            callback.onToken(result.content);
                        }
                        if (result.finishReason != null) {
                            finish = result.finishReason;
                        }
                        if (result.done) break;
                    } else if (!sawSse) {
                        all.append(line).append('\n');
                    }
                }
            }
            if (!sawSse && !cancelled) {
                String text = parseAnthropicContent(all.toString());
                finish = parseAnthropicStopReason(all.toString());
                if (text != null && !text.isEmpty()) {
                    roundText.append(text);
                    callback.onToken(text);
                } else {
                    throw new Exception("Jawaban Claude tidak dikenal formatnya: "
                            + truncate(all.toString().trim(), 300));
                }
            }
        } finally {
            conn.disconnect();
            active = null;
        }
        return new RoundResult(roundText.toString(), finish);
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
