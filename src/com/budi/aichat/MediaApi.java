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
 * Media cloud per provider (API key user sendiri):
 * - Gambar: OpenRouter chat image, OpenAI/Together images API, fal.ai,
 *   Stability multipart, Replicate predictions, Hugging Face router
 *   (fal-ai queue), Gemini generateContent image.
 * - TTS: ElevenLabs, OpenAI/Hugging Face audio/speech, Gemini TTS
 *   (PCM dibungkus WAV).
 * - Video: fal.ai queue, Hugging Face router fal-ai queue, Replicate
 *   predictions, Gemini Omni interactions (sinkron), Veo
 *   predictLongRunning bila model Veo dipilih user.
 * URL status/response queue WAJIB dipakai apa adanya dari respons submit.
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


    // ================= TTS cloud =================
    public static final class AudioResult {
        public final byte[] bytes;
        public final String extension;
        public final String mime;
        AudioResult(byte[] bytes, String extension, String mime) {
            this.bytes = bytes; this.extension = extension; this.mime = mime;
        }
    }

    public static JSONObject buildOpenAiSpeechPayload(String model, String voice,
                                                      String text) throws Exception {
        return new JSONObject()
                .put("model", model == null || model.trim().isEmpty()
                        ? "gpt-4o-mini-tts" : model.trim())
                .put("voice", voice == null || voice.trim().isEmpty()
                        ? "alloy" : voice.trim())
                .put("input", text)
                .put("response_format", "mp3");
    }

    public static JSONObject buildElevenLabsPayload(String model, String text)
            throws Exception {
        // Tempo santai + nada halus mendekati contoh natural:
        // stability cukup, style rendah, speed sedikit di bawah 1.
        JSONObject voiceSettings = new JSONObject()
                .put("stability", 0.55)
                .put("similarity_boost", 0.8)
                .put("style", 0.15)
                .put("speed", 0.95)
                .put("use_speaker_boost", true);
        return new JSONObject()
                .put("text", text)
                .put("model_id", model == null || model.trim().isEmpty()
                        ? "eleven_multilingual_v2" : model.trim())
                .put("voice_settings", voiceSettings);
    }

    public static JSONObject buildGeminiTtsPayload(String voice, String text)
            throws Exception {
        JSONObject speech = new JSONObject().put("voiceConfig",
                new JSONObject().put("prebuiltVoiceConfig",
                        new JSONObject().put("voiceName",
                                voice == null || voice.trim().isEmpty()
                                        ? "Kore" : voice.trim())));
        return new JSONObject()
                .put("contents", new JSONArray().put(new JSONObject()
                        .put("parts", new JSONArray().put(
                                new JSONObject().put("text", text)))))
                .put("generationConfig", new JSONObject()
                        .put("responseModalities", new JSONArray().put("AUDIO"))
                        .put("speechConfig", speech));
    }

    /** Bungkus PCM s16le mono jadi WAV. */
    public static byte[] wrapPcmWav(byte[] pcm, int sampleRate) {
        int rate = sampleRate > 0 ? sampleRate : 24000;
        byte[] out = new byte[44 + pcm.length];
        writeAscii(out, 0, "RIFF");
        writeIntLe(out, 4, 36 + pcm.length);
        writeAscii(out, 8, "WAVEfmt ");
        writeIntLe(out, 16, 16);
        writeShortLe(out, 20, 1);
        writeShortLe(out, 22, 1);
        writeIntLe(out, 24, rate);
        writeIntLe(out, 28, rate * 2);
        writeShortLe(out, 32, 2);
        writeShortLe(out, 34, 16);
        writeAscii(out, 36, "data");
        writeIntLe(out, 40, pcm.length);
        System.arraycopy(pcm, 0, out, 44, pcm.length);
        return out;
    }

    private static void writeAscii(byte[] b, int off, String s) {
        for (int i = 0; i < s.length(); i++) b[off + i] = (byte) s.charAt(i);
    }
    private static void writeIntLe(byte[] b, int off, int v) {
        b[off] = (byte) v; b[off + 1] = (byte) (v >> 8);
        b[off + 2] = (byte) (v >> 16); b[off + 3] = (byte) (v >> 24);
    }
    private static void writeShortLe(byte[] b, int off, int v) {
        b[off] = (byte) v; b[off + 1] = (byte) (v >> 8);
    }

    /** Parse respons Gemini TTS: inlineData PCM -> WAV. */
    public static byte[] parseGeminiTtsWav(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error")) {
            throw new Exception("Gemini TTS: " + truncate(String.valueOf(o.get("error")), 300));
        }
        JSONArray candidates = o.optJSONArray("candidates");
        if (candidates != null) {
            for (int i = 0; i < candidates.length(); i++) {
                JSONObject content = candidates.optJSONObject(i) == null ? null
                        : candidates.optJSONObject(i).optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) continue;
                for (int j = 0; j < parts.length(); j++) {
                    JSONObject inline = parts.optJSONObject(j) == null ? null
                            : parts.optJSONObject(j).optJSONObject("inlineData");
                    if (inline == null) {
                        inline = parts.optJSONObject(j) == null ? null
                                : parts.optJSONObject(j).optJSONObject("inline_data");
                    }
                    if (inline == null) continue;
                    String data = inline.optString("data", "");
                    if (data.isEmpty()) continue;
                    String mime = inline.optString("mimeType",
                            inline.optString("mime_type", ""));
                    byte[] raw = Base64.getMimeDecoder().decode(data);
                    if (mime.contains("wav") || mime.contains("mp3")
                            || mime.contains("mpeg")) return raw;
                    int rate = 24000;
                    java.util.regex.Matcher m = java.util.regex.Pattern
                            .compile("rate=(\\d+)").matcher(mime);
                    if (m.find()) rate = Integer.parseInt(m.group(1));
                    return wrapPcmWav(raw, rate);
                }
            }
        }
        throw new Exception("Respons Gemini TTS tidak berisi audio: " + truncate(body, 300));
    }

    /** Sintesis TTS cloud sesuai kind provider. */
    public static AudioResult synthesizeSpeech(String kind, String baseUrl, String apiKey,
                                               String model, String voice, String text)
            throws Exception {
        if ("elevenlabs".equals(kind)) {
            String v = voice == null || voice.trim().isEmpty()
                    ? "JBFqnCBsd6RMkjVDRZzb" : voice.trim();
            String base = trimSlash(baseUrl);
            if (base.isEmpty()) base = "https://api.elevenlabs.io/v1";
            HttpURLConnection conn = open(base + "/text-to-speech/" + v
                    + "?output_format=mp3_44100_128", "POST", null);
            conn.setRequestProperty("xi-api-key", apiKey == null ? "" : apiKey.trim());
            conn.setRequestProperty("Accept", "audio/mpeg");
            try {
                writeJson(conn, buildElevenLabsPayload(model, text));
                return new AudioResult(readBinaryResponse(conn, 60_000_000),
                        "mp3", "audio/mpeg");
            } finally { conn.disconnect(); }
        }
        if ("gemini".equals(kind)) {
            String m = model == null || model.trim().isEmpty()
                    ? "gemini-3.1-flash-tts-preview" : model.trim();
            HttpURLConnection conn = open("https://generativelanguage.googleapis.com"
                    + "/v1beta/models/" + m + ":generateContent", "POST", null);
            conn.setRequestProperty("x-goog-api-key", apiKey == null ? "" : apiKey.trim());
            conn.setReadTimeout(300000);
            try {
                writeJson(conn, buildGeminiTtsPayload(voice, text));
                int code = conn.getResponseCode();
                String body = readAll(code >= 200 && code < 300
                        ? conn.getInputStream() : conn.getErrorStream(), 60_000_000);
                if (code < 200 || code >= 300) {
                    throw new Exception("Gemini TTS " + ApiClient.httpErrorMessage(code, body));
                }
                return new AudioResult(parseGeminiTtsWav(body), "wav", "audio/wav");
            } finally { conn.disconnect(); }
        }
        // OpenAI / Hugging Face / custom OpenAI-compatible audio/speech.
        String base = ApiClient.normalizeBase(baseUrl);
        if (base.isEmpty()) {
            base = "huggingface".equals(kind)
                    ? "https://router.huggingface.co/v1" : "https://api.openai.com/v1";
        }
        String m = model;
        String v = voice;
        if ("huggingface".equals(kind)) {
            if (m == null || m.trim().isEmpty()) m = "hexgrad/Kokoro-82M";
            if (v == null || v.trim().isEmpty()) v = "af_heart";
        }
        HttpURLConnection conn = open(base + "/audio/speech", "POST",
                "Bearer " + (apiKey == null ? "" : apiKey.trim()));
        conn.setRequestProperty("Accept", "audio/mpeg");
        conn.setReadTimeout(300000);
        try {
            writeJson(conn, buildOpenAiSpeechPayload(m, v, text));
            return new AudioResult(readBinaryResponse(conn, 60_000_000),
                    "mp3", "audio/mpeg");
        } finally { conn.disconnect(); }
    }

    // ================= gambar multi-provider =================
    public static String imageSizeForAspect(String aspect) {
        if ("16:9".equals(aspect) || "4:3".equals(aspect)) return "1536x1024";
        if ("9:16".equals(aspect) || "3:4".equals(aspect)) return "1024x1536";
        return "1024x1024";
    }

    /** Parse respons images API (OpenAI/Together): data[].b64_json/url. */
    public static ImageResult parseImagesApiResponse(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error")) {
            Object e = o.get("error");
            throw new Exception("Error dari provider: " + truncate(String.valueOf(e), 300));
        }
        JSONArray data = o.optJSONArray("data");
        List<byte[]> images = new ArrayList<>();
        List<String> mimes = new ArrayList<>();
        if (data != null) {
            for (int i = 0; i < data.length(); i++) {
                JSONObject item = data.optJSONObject(i);
                if (item == null) continue;
                String b64 = item.optString("b64_json", "");
                if (!b64.isEmpty()) {
                    images.add(Base64.getMimeDecoder().decode(b64));
                    mimes.add("image/png");
                    continue;
                }
                String url = item.optString("url", "");
                if (!url.isEmpty()) {
                    byte[][] decoded = decodeDataUrl(url);
                    if (decoded != null) {
                        images.add(decoded[0]);
                        mimes.add(mimeOfDataUrl(url));
                    } else {
                        images.add(downloadBytes(url, 60_000_000));
                        mimes.add(url.toLowerCase().contains(".jpg")
                                ? "image/jpeg" : "image/png");
                    }
                }
            }
        }
        if (images.isEmpty()) {
            throw new Exception("Provider menjawab tanpa gambar: " + truncate(body, 300));
        }
        return new ImageResult("", images, mimes);
    }

    public static List<String> parseFalImageUrls(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        List<String> urls = new ArrayList<>();
        JSONArray images = o.optJSONArray("images");
        if (images != null) {
            for (int i = 0; i < images.length(); i++) {
                JSONObject im = images.optJSONObject(i);
                if (im != null && !im.optString("url", "").isEmpty()) {
                    urls.add(im.optString("url", ""));
                }
            }
        }
        JSONObject image = o.optJSONObject("image");
        if (urls.isEmpty() && image != null
                && !image.optString("url", "").isEmpty()) {
            urls.add(image.optString("url", ""));
        }
        if (urls.isEmpty()) {
            throw new Exception("Hasil tidak berisi URL gambar: " + truncate(body, 300));
        }
        return urls;
    }

    private static ImageResult downloadImageUrls(List<String> urls) throws Exception {
        List<byte[]> images = new ArrayList<>();
        List<String> mimes = new ArrayList<>();
        for (String url : urls) {
            byte[][] decoded = decodeDataUrl(url);
            if (decoded != null) {
                images.add(decoded[0]);
                mimes.add(mimeOfDataUrl(url));
            } else {
                images.add(downloadBytes(url, 60_000_000));
                mimes.add(url.toLowerCase().contains(".jpg")
                        || url.toLowerCase().contains(".jpeg")
                        ? "image/jpeg" : "image/png");
            }
        }
        return new ImageResult("", images, mimes);
    }

    /** Generate/edit gambar sesuai kind provider terpilih kategori. */
    public static ImageResult generateImageProvider(String kind, String baseUrl,
                                                    String apiKey, String model,
                                                    String prompt, String aspect,
                                                    String sourceDataUrl)
            throws Exception {
        String key = apiKey == null ? "" : apiKey.trim();
        if ("openrouter".equals(kind)) {
            return generateImage(baseUrl, key, model, prompt, aspect, sourceDataUrl);
        }
        if ("gemini".equals(kind)) return geminiImage(key, model, prompt, sourceDataUrl);
        if ("fal".equals(kind)) {
            String endpoint = model == null || model.trim().isEmpty()
                    ? (sourceDataUrl == null ? "fal-ai/flux/schnell"
                            : "fal-ai/flux/dev/image-to-image") : model.trim();
            JSONObject payload = new JSONObject().put("prompt", prompt);
            if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
                payload.put("image_url", sourceDataUrl).put("strength", 0.75);
            } else if (aspect != null && !aspect.isEmpty()) {
                payload.put("image_size", falImageSize(aspect));
            }
            String body = postJson("https://fal.run/" + endpoint, "Key " + key, payload);
            return downloadImageUrls(parseFalImageUrls(body));
        }
        if ("huggingface".equals(kind)) {
            String endpoint = model == null || model.trim().isEmpty()
                    ? (sourceDataUrl == null ? "fal-ai/flux/schnell"
                            : "fal-ai/flux/dev/image-to-image") : model.trim();
            JSONObject payload = new JSONObject().put("prompt", prompt);
            if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
                payload.put("image_url", sourceDataUrl).put("strength", 0.75);
            }
            FalSubmit submit = hfFalSubmit(endpoint, key, payload);
            String result = waitFalQueue(submit, "Bearer " + key);
            return downloadImageUrls(parseFalImageUrls(result));
        }
        if ("replicate".equals(kind)) {
            String m = model == null || model.trim().isEmpty()
                    ? (sourceDataUrl == null ? "black-forest-labs/flux-schnell"
                            : "black-forest-labs/flux-kontext-pro") : model.trim();
            JSONObject input = new JSONObject().put("prompt", prompt);
            if (aspect != null && !aspect.isEmpty()) input.put("aspect_ratio", aspect);
            if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
                input.put("input_image", sourceDataUrl);
            }
            Prediction pred = replicateSubmit(baseUrl, key, m, input);
            Prediction done = replicateWait(baseUrl, key, pred, 600_000);
            return downloadImageUrls(done.outputUrls);
        }
        if ("stability".equals(kind)) {
            return stabilityImage(baseUrl, key, model, prompt, aspect, sourceDataUrl);
        }
        // OpenAI / Together / custom OpenAI-compatible images API.
        String base = ApiClient.normalizeBase(baseUrl);
        if (base.isEmpty()) base = "https://api.openai.com/v1";
        if (sourceDataUrl != null && !sourceDataUrl.isEmpty()
                && !"together".equals(kind)) {
            return openAiImageEdit(base, key, model, prompt, aspect, sourceDataUrl);
        }
        JSONObject payload = new JSONObject()
                .put("model", model == null ? "" : model.trim())
                .put("prompt", prompt)
                .put("n", 1);
        if ("together".equals(kind)) {
            payload.put("response_format", "base64");
            String size = imageSizeForAspect(aspect);
            payload.put("width", Integer.parseInt(size.split("x")[0]));
            payload.put("height", Integer.parseInt(size.split("x")[1]));
            if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
                payload.put("image_url", sourceDataUrl);
            }
        } else {
            payload.put("size", imageSizeForAspect(aspect));
        }
        String body = postJson(base + "/images/generations", "Bearer " + key, payload);
        return parseImagesApiResponse(body);
    }

    public static String falImageSize(String aspect) {
        if ("16:9".equals(aspect)) return "landscape_16_9";
        if ("9:16".equals(aspect)) return "portrait_16_9";
        if ("4:3".equals(aspect)) return "landscape_4_3";
        if ("3:4".equals(aspect)) return "portrait_4_3";
        return "square_hd";
    }

    private static ImageResult openAiImageEdit(String base, String key, String model,
                                               String prompt, String aspect,
                                               String sourceDataUrl) throws Exception {
        byte[][] decoded = decodeDataUrl(sourceDataUrl);
        if (decoded == null) throw new Exception("Gambar sumber tidak valid.");
        String mime = mimeOfDataUrl(sourceDataUrl);
        String ext = extensionForMime(mime);
        Multipart mp = new Multipart();
        mp.field("model", model == null || model.trim().isEmpty()
                ? "gpt-image-1" : model.trim());
        mp.field("prompt", prompt);
        mp.field("size", imageSizeForAspect(aspect));
        mp.file("image", "sumber." + ext, mime, decoded[0]);
        HttpURLConnection conn = open(base + "/images/edits", "POST", "Bearer " + key);
        conn.setReadTimeout(300000);
        try {
            mp.writeTo(conn);
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 60_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception(ApiClient.httpErrorMessage(code, body));
            }
            return parseImagesApiResponse(body);
        } finally { conn.disconnect(); }
    }

    private static ImageResult stabilityImage(String baseUrl, String key, String model,
                                              String prompt, String aspect,
                                              String sourceDataUrl) throws Exception {
        String base = trimSlash(baseUrl);
        if (base.isEmpty()) base = "https://api.stability.ai";
        String m = model == null || model.trim().isEmpty()
                ? "sd3.5-medium" : model.trim();
        Multipart mp = new Multipart();
        mp.field("prompt", prompt);
        mp.field("output_format", "png");
        String url;
        if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
            byte[][] decoded = decodeDataUrl(sourceDataUrl);
            if (decoded == null) throw new Exception("Gambar sumber tidak valid.");
            url = base + "/v2beta/stable-image/generate/sd3";
            mp.field("model", m);
            mp.field("mode", "image-to-image");
            mp.field("strength", "0.65");
            mp.file("image", "sumber." + extensionForMime(mimeOfDataUrl(sourceDataUrl)),
                    mimeOfDataUrl(sourceDataUrl), decoded[0]);
        } else if (m.startsWith("sd3")) {
            url = base + "/v2beta/stable-image/generate/sd3";
            mp.field("model", m);
            mp.field("mode", "text-to-image");
            if (aspect != null && !aspect.isEmpty()) mp.field("aspect_ratio", aspect);
        } else if ("core".equals(m) || m.contains("core")) {
            url = base + "/v2beta/stable-image/generate/core";
            if (aspect != null && !aspect.isEmpty()) mp.field("aspect_ratio", aspect);
        } else {
            url = base + "/v2beta/stable-image/generate/ultra";
            if (aspect != null && !aspect.isEmpty()) mp.field("aspect_ratio", aspect);
        }
        HttpURLConnection conn = open(url, "POST", "Bearer " + key);
        conn.setRequestProperty("Accept", "image/*");
        conn.setReadTimeout(300000);
        try {
            mp.writeTo(conn);
            byte[] bytes = readBinaryResponse(conn, 60_000_000);
            List<byte[]> images = new ArrayList<>();
            List<String> mimes = new ArrayList<>();
            images.add(bytes);
            mimes.add("image/png");
            return new ImageResult("", images, mimes);
        } finally { conn.disconnect(); }
    }

    public static JSONObject buildGeminiImagePayload(String prompt, String sourceDataUrl)
            throws Exception {
        JSONArray parts = new JSONArray()
                .put(new JSONObject().put("text", prompt));
        if (sourceDataUrl != null && !sourceDataUrl.isEmpty()) {
            byte[][] decoded = decodeDataUrl(sourceDataUrl);
            if (decoded != null) {
                String b64 = sourceDataUrl.substring(sourceDataUrl.indexOf(',') + 1);
                parts.put(new JSONObject().put("inlineData", new JSONObject()
                        .put("mimeType", mimeOfDataUrl(sourceDataUrl))
                        .put("data", b64)));
            }
        }
        return new JSONObject()
                .put("contents", new JSONArray().put(
                        new JSONObject().put("parts", parts)))
                .put("generationConfig", new JSONObject().put(
                        "responseModalities",
                        new JSONArray().put("IMAGE").put("TEXT")));
    }

    public static ImageResult parseGeminiImageResponse(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error")) {
            throw new Exception("Gemini gambar: "
                    + truncate(String.valueOf(o.get("error")), 300));
        }
        List<byte[]> images = new ArrayList<>();
        List<String> mimes = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        JSONArray candidates = o.optJSONArray("candidates");
        if (candidates != null) {
            for (int i = 0; i < candidates.length(); i++) {
                JSONObject content = candidates.optJSONObject(i) == null ? null
                        : candidates.optJSONObject(i).optJSONObject("content");
                JSONArray parts = content == null ? null : content.optJSONArray("parts");
                if (parts == null) continue;
                for (int j = 0; j < parts.length(); j++) {
                    JSONObject part = parts.optJSONObject(j);
                    if (part == null) continue;
                    if (!part.optString("text", "").isEmpty()) {
                        text.append(part.optString("text", ""));
                    }
                    JSONObject inline = part.optJSONObject("inlineData");
                    if (inline == null) inline = part.optJSONObject("inline_data");
                    if (inline != null && !inline.optString("data", "").isEmpty()) {
                        images.add(Base64.getMimeDecoder()
                                .decode(inline.optString("data", "")));
                        mimes.add(inline.optString("mimeType",
                                inline.optString("mime_type", "image/png")));
                    }
                }
            }
        }
        if (images.isEmpty()) {
            throw new Exception("Gemini menjawab tanpa gambar"
                    + (text.length() == 0 ? "." : ": " + truncate(text.toString(), 300)));
        }
        return new ImageResult(text.toString(), images, mimes);
    }

    private static ImageResult geminiImage(String key, String model, String prompt,
                                           String sourceDataUrl) throws Exception {
        String m = model == null || model.trim().isEmpty()
                ? "gemini-2.5-flash-image" : model.trim();
        if (m.startsWith("google/")) m = m.substring("google/".length());
        HttpURLConnection conn = open("https://generativelanguage.googleapis.com"
                + "/v1beta/models/" + m + ":generateContent", "POST", null);
        conn.setRequestProperty("x-goog-api-key", key);
        conn.setReadTimeout(300000);
        try {
            writeJson(conn, buildGeminiImagePayload(prompt, sourceDataUrl));
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 60_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception("Gemini gambar "
                        + ApiClient.httpErrorMessage(code, body));
            }
            return parseGeminiImageResponse(body);
        } finally { conn.disconnect(); }
    }

    // ================= Replicate =================
    public static final class Prediction {
        public final String id, getUrl, status;
        public final List<String> outputUrls;
        Prediction(String id, String getUrl, String status, List<String> outputUrls) {
            this.id = id; this.getUrl = getUrl; this.status = status;
            this.outputUrls = outputUrls;
        }
    }

    public static Prediction parseReplicatePrediction(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error") && !o.isNull("error")
                && !String.valueOf(o.get("error")).isEmpty()
                && !"null".equals(String.valueOf(o.get("error")))) {
            // Prediction gagal membawa error + status failed; tetap parse
            // agar pemanggil bisa menampilkan pesannya.
            String status = o.optString("status", "");
            if (!"failed".equals(status) && !"canceled".equals(status)) {
                throw new Exception("Replicate: "
                        + truncate(String.valueOf(o.get("error")), 300));
            }
        }
        String id = o.optString("id", "");
        JSONObject urls = o.optJSONObject("urls");
        String get = urls == null ? "" : urls.optString("get", "");
        List<String> out = new ArrayList<>();
        Object output = o.opt("output");
        collectUrls(output, out);
        return new Prediction(id, get, o.optString("status", ""), out);
    }

    private static void collectUrls(Object value, List<String> out) {
        if (value == null || JSONObject.NULL.equals(value)) return;
        if (value instanceof String) {
            String s = (String) value;
            if (s.startsWith("http") || s.startsWith("data:")) out.add(s);
        } else if (value instanceof JSONArray) {
            JSONArray arr = (JSONArray) value;
            for (int i = 0; i < arr.length(); i++) collectUrls(arr.opt(i), out);
        } else if (value instanceof JSONObject) {
            JSONObject o = (JSONObject) value;
            String url = o.optString("url", "");
            if (!url.isEmpty()) out.add(url);
        }
    }

    public static Prediction replicateSubmit(String baseUrl, String key, String model,
                                             JSONObject input) throws Exception {
        String base = ApiClient.normalizeBase(baseUrl);
        if (base.isEmpty()) base = "https://api.replicate.com/v1";
        String m = model == null ? "" : model.trim();
        if (m.isEmpty()) throw new Exception("Model Replicate masih kosong.");
        String url;
        JSONObject payload = new JSONObject().put("input", input);
        if (m.contains(":")) {
            url = base + "/predictions";
            payload.put("version", m.substring(m.indexOf(':') + 1));
        } else {
            url = base + "/models/" + m + "/predictions";
        }
        String body = postJson(url, "Bearer " + key, payload);
        return parseReplicatePrediction(body);
    }

    public static Prediction replicateGet(String getUrl, String key) throws Exception {
        HttpURLConnection conn = open(getUrl, "GET", "Bearer " + key);
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 1_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception("Replicate status "
                        + ApiClient.httpErrorMessage(code, body));
            }
            return parseReplicatePrediction(body);
        } finally { conn.disconnect(); }
    }

    public static Prediction replicateWait(String baseUrl, String key,
                                           Prediction pred, long maxWaitMs)
            throws Exception {
        long deadline = System.currentTimeMillis() + maxWaitMs;
        Prediction current = pred;
        while (true) {
            if ("succeeded".equals(current.status)) {
                if (current.outputUrls.isEmpty()) {
                    throw new Exception("Replicate selesai tanpa output.");
                }
                return current;
            }
            if ("failed".equals(current.status) || "canceled".equals(current.status)) {
                throw new Exception("Replicate " + current.status + ".");
            }
            if (System.currentTimeMillis() > deadline) {
                throw new Exception("Menunggu Replicate kelamaan.");
            }
            Thread.sleep(5000);
            String get = current.getUrl;
            if (get == null || get.isEmpty()) {
                String base = ApiClient.normalizeBase(baseUrl);
                if (base.isEmpty()) base = "https://api.replicate.com/v1";
                get = base + "/predictions/" + current.id;
            }
            current = replicateGet(get, key);
        }
    }

    // ================= Hugging Face router (fal-ai queue) =================
    public static FalSubmit hfFalSubmit(String endpoint, String hfToken,
                                        JSONObject payload) throws Exception {
        String ep = endpoint == null ? "" : endpoint.trim();
        while (ep.startsWith("/")) ep = ep.substring(1);
        String url = "https://router.huggingface.co/fal-ai/" + ep
                + "?_subdomain=queue";
        String body = postJson(url, "Bearer " + hfToken, payload);
        FalSubmit raw = parseFalSubmit(body);
        return new FalSubmit(raw.requestId,
                absolutizeHfUrl(raw.statusUrl), absolutizeHfUrl(raw.responseUrl),
                absolutizeHfUrl(raw.cancelUrl));
    }

    public static String absolutizeHfUrl(String url) {
        if (url == null || url.isEmpty() || url.startsWith("http")) return url;
        if (url.startsWith("/fal-ai/")) return "https://router.huggingface.co" + url;
        if (url.startsWith("/")) return "https://router.huggingface.co/fal-ai" + url;
        return "https://router.huggingface.co/fal-ai/" + url;
    }

    public static String falStatusAuth(String statusUrl, String auth) throws Exception {
        HttpURLConnection conn = open(statusUrl, "GET", auth);
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 200_000);
            if (code < 200 || code >= 300) {
                throw new Exception("status " + ApiClient.httpErrorMessage(code, body));
            }
            return parseFalStatus(body);
        } finally { conn.disconnect(); }
    }

    public static String falResultBodyAuth(String responseUrl, String auth)
            throws Exception {
        HttpURLConnection conn = open(responseUrl, "GET", auth);
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 1_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception("hasil " + ApiClient.httpErrorMessage(code, body));
            }
            return body;
        } finally { conn.disconnect(); }
    }

    private static String waitFalQueue(FalSubmit submit, String auth) throws Exception {
        long deadline = System.currentTimeMillis() + 600_000;
        while (true) {
            String status = falStatusAuth(submit.statusUrl, auth);
            if ("COMPLETED".equals(status)) {
                return falResultBodyAuth(submit.responseUrl, auth);
            }
            if (System.currentTimeMillis() > deadline) {
                throw new Exception("Menunggu hasil kelamaan (>10 menit).");
            }
            Thread.sleep(5000);
        }
    }

    // ================= Gemini video (Omni / Veo) =================
    public static JSONObject buildGeminiOmniPayload(String model, String prompt,
                                                    String aspect, String duration)
            throws Exception {
        JSONObject format = new JSONObject().put("type", "video");
        if ("9:16".equals(aspect) || "16:9".equals(aspect)) {
            format.put("aspect_ratio", aspect);
        }
        if (duration != null && !duration.trim().isEmpty()) {
            String d = duration.trim();
            if (!d.endsWith("s")) d = d + "s";
            format.put("duration", d);
        }
        return new JSONObject()
                .put("model", model == null || model.trim().isEmpty()
                        ? "gemini-omni-1.2-flash" : model.trim())
                .put("input", prompt)
                .put("response_format", format);
    }

    /** Parse respons interactions: steps[].content[] type video data base64. */
    public static byte[] parseGeminiOmniVideo(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (o.has("error")) {
            throw new Exception("Gemini video: "
                    + truncate(String.valueOf(o.get("error")), 300));
        }
        JSONArray steps = o.optJSONArray("steps");
        if (steps != null) {
            for (int i = 0; i < steps.length(); i++) {
                JSONObject step = steps.optJSONObject(i);
                JSONArray content = step == null ? null : step.optJSONArray("content");
                if (content == null) continue;
                for (int j = 0; j < content.length(); j++) {
                    JSONObject part = content.optJSONObject(j);
                    if (part == null) continue;
                    String data = part.optString("data", "");
                    String mime = part.optString("mime_type",
                            part.optString("mimeType", ""));
                    if (!data.isEmpty() && (mime.contains("video")
                            || "video".equals(part.optString("type", "")))) {
                        return Base64.getMimeDecoder().decode(data);
                    }
                }
            }
        }
        throw new Exception("Respons Gemini video tidak berisi MP4: "
                + truncate(body, 300));
    }

    /** Generate video Gemini Omni (sinkron, bisa semenit lebih). */
    public static byte[] geminiOmniVideo(String key, String model, String prompt,
                                         String aspect, String duration)
            throws Exception {
        HttpURLConnection conn = open("https://generativelanguage.googleapis.com"
                + "/v1beta/interactions", "POST", null);
        conn.setRequestProperty("x-goog-api-key", key == null ? "" : key.trim());
        conn.setReadTimeout(900000);
        try {
            writeJson(conn, buildGeminiOmniPayload(model, prompt, aspect, duration));
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 200_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception("Gemini video "
                        + ApiClient.httpErrorMessage(code, body));
            }
            return parseGeminiOmniVideo(body);
        } finally { conn.disconnect(); }
    }

    public static JSONObject buildVeoPayload(String prompt, String aspect,
                                             String duration) throws Exception {
        JSONObject params = new JSONObject().put("aspectRatio",
                "9:16".equals(aspect) ? "9:16" : "16:9");
        if (duration != null && !duration.trim().isEmpty()) {
            try {
                params.put("durationSeconds",
                        Integer.parseInt(duration.trim().replace("s", "")));
            } catch (NumberFormatException ignored) {}
        }
        return new JSONObject()
                .put("instances", new JSONArray().put(
                        new JSONObject().put("prompt", prompt)))
                .put("parameters", params);
    }

    /** Submit Veo predictLongRunning; @return nama operation. */
    public static String veoSubmit(String key, String model, String prompt,
                                   String aspect, String duration) throws Exception {
        String m = model == null || model.trim().isEmpty()
                ? "veo-3.1-fast-generate-preview" : model.trim();
        HttpURLConnection conn = open("https://generativelanguage.googleapis.com"
                + "/v1beta/models/" + m + ":predictLongRunning", "POST", null);
        conn.setRequestProperty("x-goog-api-key", key == null ? "" : key.trim());
        try {
            writeJson(conn, buildVeoPayload(prompt, aspect, duration));
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 200_000);
            if (code < 200 || code >= 300) {
                throw new Exception("Veo submit "
                        + ApiClient.httpErrorMessage(code, body)
                        + " (Veo di Gemini API butuh tier berbayar; "
                        + "model Omni adalah pengganti jalur API key).");
            }
            String name = new JSONObject(body).optString("name", "");
            if (name.isEmpty()) {
                throw new Exception("Respons Veo tidak berisi operation: "
                        + truncate(body, 300));
            }
            return name;
        } finally { conn.disconnect(); }
    }

    public static final class VeoResult {
        public final boolean done;
        public final String videoUri;
        public final String error;
        VeoResult(boolean done, String videoUri, String error) {
            this.done = done; this.videoUri = videoUri; this.error = error;
        }
    }

    public static VeoResult parseVeoOperation(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        if (!o.optBoolean("done", false)) return new VeoResult(false, "", "");
        if (o.has("error")) {
            return new VeoResult(true, "",
                    truncate(String.valueOf(o.get("error")), 300));
        }
        JSONObject response = o.optJSONObject("response");
        JSONArray videos = response == null ? null
                : response.optJSONArray("generatedVideos");
        if (videos == null && response != null) {
            JSONObject gvr = response.optJSONObject("generateVideoResponse");
            if (gvr != null) videos = gvr.optJSONArray("generatedSamples");
        }
        if (videos != null && videos.length() > 0) {
            JSONObject video = videos.optJSONObject(0) == null ? null
                    : videos.optJSONObject(0).optJSONObject("video");
            String uri = video == null ? "" : video.optString("uri", "");
            if (!uri.isEmpty()) return new VeoResult(true, uri, "");
        }
        return new VeoResult(true, "", "Hasil Veo tidak berisi URI video: "
                + truncate(body, 300));
    }

    public static VeoResult veoPoll(String key, String operation) throws Exception {
        String op = operation == null ? "" : operation.trim();
        while (op.startsWith("/")) op = op.substring(1);
        HttpURLConnection conn = open("https://generativelanguage.googleapis.com"
                + "/v1beta/" + op, "GET", null);
        conn.setRequestProperty("x-goog-api-key", key == null ? "" : key.trim());
        try {
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 500_000);
            if (code < 200 || code >= 300) {
                throw new Exception("Veo status "
                        + ApiClient.httpErrorMessage(code, body));
            }
            return parseVeoOperation(body);
        } finally { conn.disconnect(); }
    }

    /** Download dengan header API key (URI hasil Veo). */
    public static byte[] downloadWithApiKey(String url, String key, int maxBytes)
            throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(20000);
        conn.setReadTimeout(300000);
        conn.setRequestProperty("x-goog-api-key", key == null ? "" : key.trim());
        try {
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new Exception("Download hasil Veo gagal: HTTP " + code);
            }
            return readStreamBytes(conn.getInputStream(), maxBytes);
        } finally { conn.disconnect(); }
    }

    // ================= helper bersama =================
    private static String trimSlash(String s) {
        String out = s == null ? "" : s.trim();
        while (out.endsWith("/")) out = out.substring(0, out.length() - 1);
        return out;
    }

    private static String postJson(String url, String auth, JSONObject payload)
            throws Exception {
        HttpURLConnection conn = open(url, "POST", auth);
        conn.setReadTimeout(300000);
        try {
            writeJson(conn, payload);
            int code = conn.getResponseCode();
            String body = readAll(code >= 200 && code < 300
                    ? conn.getInputStream() : conn.getErrorStream(), 60_000_000);
            if (code < 200 || code >= 300) {
                throw new Exception(ApiClient.httpErrorMessage(code, body));
            }
            return body;
        } finally { conn.disconnect(); }
    }

    private static byte[] readBinaryResponse(HttpURLConnection conn, int maxBytes)
            throws Exception {
        int code = conn.getResponseCode();
        if (code < 200 || code >= 300) {
            String body = readAll(conn.getErrorStream(), 4000);
            throw new Exception(ApiClient.httpErrorMessage(code, body));
        }
        return readStreamBytes(conn.getInputStream(), maxBytes);
    }

    private static byte[] readStreamBytes(InputStream in, int maxBytes)
            throws Exception {
        try (InputStream input = in;
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[64 * 1024];
            int n;
            while ((n = input.read(buf)) != -1) {
                out.write(buf, 0, n);
                if (out.size() > maxBytes) {
                    throw new Exception("File hasil terlalu besar (> "
                            + (maxBytes / 1048576) + " MB), download dibatalkan.");
                }
            }
            return out.toByteArray();
        }
    }

    /** Multipart/form-data sederhana (Stability, OpenAI image edit). */
    private static final class Multipart {
        private final String boundary = "MzLocalAgent"
                + System.currentTimeMillis();
        private final ByteArrayOutputStream body = new ByteArrayOutputStream();

        void field(String name, String value) throws Exception {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; "
                    + "name=\"" + name + "\"\r\n\r\n"
                    + (value == null ? "" : value) + "\r\n")
                    .getBytes(StandardCharsets.UTF_8));
        }

        void file(String name, String filename, String mime, byte[] bytes)
                throws Exception {
            body.write(("--" + boundary + "\r\nContent-Disposition: form-data; "
                    + "name=\"" + name + "\"; filename=\"" + filename + "\"\r\n"
                    + "Content-Type: " + mime + "\r\n\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            body.write(bytes);
            body.write("\r\n".getBytes(StandardCharsets.UTF_8));
        }

        void writeTo(HttpURLConnection conn) throws Exception {
            body.write(("--" + boundary + "--\r\n")
                    .getBytes(StandardCharsets.UTF_8));
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type",
                    "multipart/form-data; boundary=" + boundary);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(body.toByteArray());
            }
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
