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
 * Klien OpenAI-compatible: OpenRouter/OpenAI/Groq/DeepSeek/Together/custom,
 * plus Ollama & LM Studio di LAN (endpoint /v1 mereka kompatibel).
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
        conn.setReadTimeout(120000);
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

        SseResult(String content, boolean done) {
            this.content = content;
            this.done = done;
        }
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
                    JSONObject delta = first.optJSONObject("delta");
                    if (delta != null) {
                        String content = delta.optString("content", "");
                        if (!content.isEmpty()) return new SseResult(content, false);
                    } else {
                        JSONObject msg = first.optJSONObject("message");
                        if (msg != null) {
                            String content = msg.optString("content", "");
                            if (!content.isEmpty()) return new SseResult(content, false);
                        }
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

    /**
     * POST {base}/chat/completions dengan stream:true (SSE).
     * Token dikirim ke callback. Fallback: bila server menjawab JSON biasa
     * (bukan SSE), isi message.content dikirim sekali.
     */
    public void streamChat(String baseUrl, String apiKey, String model, double temperature,
                           JSONArray messages, StreamCallback callback) throws Exception {
        String base = normalizeBase(baseUrl);
        if (base.isEmpty()) throw new Exception("Base URL masih kosong. Buka Pengaturan dulu ya.");
        if (model == null || model.trim().isEmpty()) {
            throw new Exception("Nama model masih kosong. Isi manual atau tekan \"Ambil daftar model\".");
        }
        cancelled = false;
        JSONObject payload = new JSONObject();
        payload.put("model", model.trim());
        payload.put("messages", messages);
        payload.put("temperature", temperature);
        payload.put("stream", true);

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
                    // Mungkin server tetap mengirim SSE tanpa content-type yang benar:
                    // baca baris pertama untuk memutuskan.
                    StringBuilder all = new StringBuilder();
                    String line;
                    boolean looksSse = false;
                    while ((line = r.readLine()) != null) {
                        if (cancelled) return;
                        if (line.startsWith("data:")) { looksSse = true; }
                        if (looksSse) {
                            if (!handleSseLine(line, callback)) return;
                        } else {
                            all.append(line).append('\n');
                        }
                    }
                    if (!looksSse) {
                        String text = parseNonStreamContent(all.toString());
                        if (text != null && !text.isEmpty()) callback.onToken(text);
                        else throw new Exception("Jawaban server tidak dikenal formatnya: "
                                + truncate(all.toString().trim(), 300));
                    }
                } else {
                    String line;
                    while ((line = r.readLine()) != null) {
                        if (cancelled) return;
                        if (!handleSseLine(line, callback)) return;
                    }
                }
            }
        } finally {
            conn.disconnect();
            active = null;
        }
    }

    /** @return false bila stream selesai ([DONE]). */
    private boolean handleSseLine(String line, StreamCallback callback) {
        SseResult r = parseSseLine(line);
        if (r.content != null) callback.onToken(r.content);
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

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
