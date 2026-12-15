package com.budi.aichat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/**
 * Media cloud:
 * - Generate/edit gambar via OpenRouter chat completions
 *   (modalities ["image","text"], hasil di choices[0].message.images[]
 *    .image_url.url sebagai data URL base64; image_config.aspect_ratio).
 * - Generate video via fal.ai queue REST:
 *   POST https://queue.fal.run/{endpoint} header "Authorization: Key <key>",
 *   respons {request_id, status_url, response_url, cancel_url}; polling GET
 *   status_url sampai status COMPLETED, lalu GET response_url -> {video:{url}}.
 *   URL status/response WAJIB dipakai apa adanya dari respons submit.
 * Parser dibuat statis & defensif supaya bisa dites di host dengan fixture.
 * Semua method jaringan harus dipanggil dari background thread.
 */
public final class MediaApi {
    public static final String DEFAULT_IMAGE_MODEL = "google/gemini-2.5-flash-image";
    public static final String DEFAULT_FAL_ENDPOINT =
            "fal-ai/kling-video/v2.5-turbo/pro/text-to-video";

    private MediaApi() {}

    // ================= hasil =================
    public static final class ImageResult {
        public final String text;
        public final List<byte[]> images;
        public final List<String> mimeTypes;

        ImageResult(String text, List<byte[]> images, List<String> mimeTypes) {
            this.text = text;
            this.images = images;
            this.mimeTypes = mimeTypes;
        }
    }

    public static final class FalSubmit {
        public final String requestId, statusUrl, responseUrl, cancelUrl;

        FalSubmit(String requestId, String statusUrl, String responseUrl, String cancelUrl) {
            this.requestId = requestId;
            this.statusUrl = statusUrl;
            this.responseUrl = responseUrl;
            this.cancelUrl = cancelUrl;
        }
    }

    // ================= parser murni (dites di host) =================

    /** Bangun payload chat completions untuk generate/edit gambar OpenRouter. */
    public static JSONObject buildImagePayload(String model, String prompt, String aspectRatio,
                                               String sourceImageDataUrl) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("model", model == null || model.trim().isEmpty()
                ? DEFAULT_IMAGE_MODEL : model.trim());
        JSONArray content = new JSONArray();
        content.put(new JSONObject().put("type", "text").put("text", prompt));
        if (sourceImageDataUrl != null && !sourceImageDataUrl.isEmpty()) {
            content.put(new JSONObject().put("type", "image_url")
                    .put("image_url", new JSONObject().put("url", sourceImageDataUrl)));
        }
        JSONArray messages = new JSONArray();
        messages.put(new JSONObject().put("role", "user").put("content", content));
        payload.put("messages", messages);
        payload.put("modalities", new JSONArray().put("image").put("text"));
        if (aspectRatio != null && !aspectRatio.trim().isEmpty()) {
            payload.put("image_config",
                    new JSONObject().put("aspect_ratio", aspectRatio.trim()));
        }
        return payload;
    }

    /** Parse respons OpenRouter: teks + gambar data URL base64. */
    public static ImageResult parseOpenRouterImageResponse(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error")) {
            Object e = o.get("error");
            String msg = (e instanceof JSONObject)
                    ? ((JSONObject) e).optString("message", String.valueOf(e))
                    : String.valueOf(e);
            throw new Exception("Error dari provider: " + msg);
        }
        JSONArray choices = o.optJSONArray("choices");
        if (choices == null || choices.length() == 0) {
            throw new Exception("Respons provider tidak berisi choices: " + truncate(body, 300));
        }
        JSONObject msg = choices.optJSONObject(0) == null
                ? null : choices.optJSONObject(0).optJSONObject("message");
        if (msg == null) {
            throw new Exception("Respons provider tidak berisi message: " + truncate(body, 300));
        }
        String text = msg.optString("content", "");
        List<byte[]> images = new ArrayList<>();
        List<String> mimes = new ArrayList<>();
        JSONArray imgs = msg.optJSONArray("images");
        if (imgs != null) {
            for (int i = 0; i < imgs.length(); i++) {
                JSONObject im = imgs.optJSONObject(i);
                if (im == null) continue;
                JSONObject iu = im.optJSONObject("image_url");
                String url = iu == null ? im.optString("url", "") : iu.optString("url", "");
                byte[][] decoded = decodeDataUrl(url);
                if (decoded != null) {
                    images.add(decoded[0]);
                    mimes.add(mimeOfDataUrl(url));
                }
            }
        }
        if (images.isEmpty()) {
            throw new Exception("Provider menjawab tanpa gambar"
                    + (text.isEmpty() ? "." : ": " + truncate(text, 300))
                    + "\nPastikan modelnya model image (mis. " + DEFAULT_IMAGE_MODEL + ").");
        }
        return new ImageResult(text, images, mimes);
    }

    /** @return {bytes} bila url adalah data URL base64 valid, selain itu null. */
    public static byte[][] decodeDataUrl(String url) {
        if (url == null || !url.startsWith("data:")) return null;
        int comma = url.indexOf(',');
        if (comma < 0) return null;
        String meta = url.substring(5, comma);
        if (!meta.contains("base64")) return null;
        try {
            byte[] bytes = Base64.getMimeDecoder().decode(url.substring(comma + 1));
            return new byte[][]{bytes};
        } catch (Exception e) {
            return null;
        }
    }

    public static String mimeOfDataUrl(String url) {
        if (url == null || !url.startsWith("data:")) return "image/png";
        int semi = url.indexOf(';');
        int comma = url.indexOf(',');
        int end = semi > 5 ? semi : comma;
        if (end <= 5) return "image/png";
        String mime = url.substring(5, end).trim();
        return mime.isEmpty() ? "image/png" : mime;
    }

    public static String extensionForMime(String mime) {
        if (mime == null) return "png";
        if (mime.contains("jpeg") || mime.contains("jpg")) return "jpg";
        if (mime.contains("webp")) return "webp";
        if (mime.contains("mp4")) return "mp4";
        return "png";
    }

    /** Parse respons submit fal queue. */
    public static FalSubmit parseFalSubmit(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        String requestId = o.optString("request_id", "");
        String statusUrl = o.optString("status_url", "");
        String responseUrl = o.optString("response_url", "");
        String cancelUrl = o.optString("cancel_url", "");
        if (requestId.isEmpty() || statusUrl.isEmpty() || responseUrl.isEmpty()) {
            throw new Exception("Respons submit fal tidak lengkap (butuh request_id, "
                    + "status_url, response_url): " + truncate(body, 400));
        }
        return new FalSubmit(requestId, statusUrl, responseUrl, cancelUrl);
    }

    /** Status fal: IN_QUEUE / IN_PROGRESS / COMPLETED (gagal pun COMPLETED). */
    public static String parseFalStatus(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        String status = o.optString("status", "");
        if (status.isEmpty()) {
            throw new Exception("Respons status fal tidak berisi status: " + truncate(body, 400));
        }
        return status;
    }

    /**
     * Ambil URL video dari hasil fal. Bentuk umum {video:{url:...}};
     * defensif terhadap variasi {video_url} / {output:{video:{url}}}.
     * Bila ada field error/detail, lempar sebagai exception berisi pesan mentah.
     */
    public static String parseFalVideoUrl(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        String url = findVideoUrl(o);
        if (url != null && !url.isEmpty()) return url;
        String err = "";
        if (o.has("error")) err = String.valueOf(o.get("error"));
        else if (o.has("detail")) err = String.valueOf(o.get("detail"));
        throw new Exception("Hasil fal tidak berisi URL video"
                + (err.isEmpty() ? "" : " (error: " + truncate(err, 300) + ")")
                + ": " + truncate(body, 400));
    }

    private static String findVideoUrl(JSONObject o) {
        if (o == null) return null;
        JSONObject video = o.optJSONObject("video");
        if (video != null) {
            String u = video.optString("url", "");
            if (!u.isEmpty()) return u;
        }
        String direct = o.optString("video_url", "");
        if (!direct.isEmpty()) return direct;
        JSONObject output = o.optJSONObject("output");
        if (output != null) {
            String u = findVideoUrl(output);
            if (u != null) return u;
        }
        JSONArray videos = o.optJSONArray("videos");
        if (videos != null && videos.length() > 0) {
            JSONObject first = videos.optJSONObject(0);
            if (first != null) {
                String u = first.optString("url", "");
                if (!u.isEmpty()) return u;
            }
        }
        return null;
    }

    /**
     * Bangun payload submit fal. Field umum prompt/duration/aspect_ratio hanya
     * dikirim bila terisi; JSON tambahan user (opsional) digabung terakhir
     * sehingga bisa menimpa/menambah field sesuai skema endpoint.
     */
    public static JSONObject buildFalPayload(String prompt, String duration, String aspectRatio,
                                             String imageDataUrl, String extraJson) throws Exception {
        JSONObject payload = new JSONObject();
        payload.put("prompt", prompt);
        if (duration != null && !duration.trim().isEmpty()) {
            String d = duration.trim();
            try {
                payload.put("duration", Integer.parseInt(d));
            } catch (NumberFormatException e) {
                payload.put("duration", d);
            }
        }
        if (aspectRatio != null && !aspectRatio.trim().isEmpty()) {
            payload.put("aspect_ratio", aspectRatio.trim());
        }
        if (imageDataUrl != null && !imageDataUrl.isEmpty()) {
            payload.put("image_url", imageDataUrl);
        }
        if (extraJson != null && !extraJson.trim().isEmpty()) {
            JSONObject extra = new JSONObject(extraJson.trim());
            JSONArray names = extra.names();
            if (names != null) {
                for (int i = 0; i < names.length(); i++) {
                    String k = names.getString(i);
                    payload.put(k, extra.get(k));
                }
            }
        }
        return payload;
    }

    // ================= jaringan =================

    /** Generate/edit gambar via OpenRouter (atau base OpenAI-compatible sejenis). */
    public static ImageResult generateImage(String baseUrl, String apiKey, String model,
                                            String prompt, String aspectRatio,
                                            String sourceImageDataUrl) throws Exception {
        String base = ApiClient.normalizeBase(baseUrl);
        if (base.isEmpty()) base = "https://openrouter.ai/api/v1";
        JSONObject payload = buildImagePayload(model, prompt, aspectRatio, sourceImageDataUrl);
        HttpURLConnection conn = open(base + "/chat/completions", "POST", "Bearer " + apiKey);
        conn.setReadTimeout(300000);
        try {
            writeJson(conn, payload);
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 40_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception(ApiClient.httpErrorMessage(code, body));
            }
            return parseOpenRouterImageResponse(body);
        } finally {
            conn.disconnect();
        }
    }

    /** Submit job video ke fal queue. Endpoint mis. fal-ai/kling-video/.../text-to-video */
    public static FalSubmit falSubmit(String endpoint, String falKey, JSONObject payload)
            throws Exception {
        String ep = endpoint == null ? "" : endpoint.trim();
        while (ep.startsWith("/")) ep = ep.substring(1);
        while (ep.endsWith("/")) ep = ep.substring(0, ep.length() - 1);
        if (ep.isEmpty()) ep = DEFAULT_FAL_ENDPOINT;
        HttpURLConnection conn = open("https://queue.fal.run/" + ep, "POST", "Key " + falKey);
        try {
            writeJson(conn, payload);
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 200_000);
            if (code < 200 || code >= 300) {
                throw new Exception("fal submit " + ApiClient.httpErrorMessage(code, body));
            }
            return parseFalSubmit(body);
        } finally {
            conn.disconnect();
        }
    }

    /** GET status_url apa adanya dari respons submit. */
    public static String falStatus(String statusUrl, String falKey) throws Exception {
        HttpURLConnection conn = open(statusUrl, "GET", "Key " + falKey);
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 200_000);
            if (code < 200 || code >= 300) {
                throw new Exception("fal status " + ApiClient.httpErrorMessage(code, body));
            }
            return parseFalStatus(body);
        } finally {
            conn.disconnect();
        }
    }

    /** GET response_url apa adanya, kembalikan URL video hasil. */
    public static String falResultVideoUrl(String responseUrl, String falKey) throws Exception {
        HttpURLConnection conn = open(responseUrl, "GET", "Key " + falKey);
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 500_000);
            if (code < 200 || code >= 300) {
                throw new Exception("fal hasil " + ApiClient.httpErrorMessage(code, body));
            }
            return parseFalVideoUrl(body);
        } finally {
            conn.disconnect();
        }
    }

    /** Download file hasil (MP4) ke byte array dengan batas ukuran. */
    public static byte[] downloadBytes(String url, int maxBytes) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(300000);
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("Download hasil gagal: HTTP " + code);
            }
            try (InputStream in = conn.getInputStream();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    if (out.size() > maxBytes) {
                        throw new Exception("File hasil terlalu besar (> "
                                + (maxBytes / 1048576) + " MB), download dibatalkan.");
                    }
                }
                return out.toByteArray();
            }
        } finally {
            conn.disconnect();
        }
    }

    // ================= helper HTTP =================
    private static HttpURLConnection open(String url, String method, String auth) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setRequestMethod(method);
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(120000);
        conn.setRequestProperty("Accept", "application/json");
        if (auth != null && !auth.trim().isEmpty() && !auth.endsWith(" ")) {
            conn.setRequestProperty("Authorization", auth);
        }
        if (url.contains("openrouter.ai")) {
            conn.setRequestProperty("HTTP-Referer", "https://aichat.local");
            conn.setRequestProperty("X-Title", "Mz Local Agent");
        }
        return conn;
    }

    private static void writeJson(HttpURLConnection conn, JSONObject payload) throws Exception {
        conn.setDoOutput(true);
        conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
        byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(bytes);
        }
    }

    private static String readAll(InputStream in, int maxChars) throws Exception {
        if (in == null) return "";
        StringBuilder sb = new StringBuilder();
        try (BufferedReader r = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8))) {
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1 && sb.length() < maxChars) {
                sb.append(buf, 0, Math.min(n, maxChars - sb.length()));
            }
        }
        return sb.toString();
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
