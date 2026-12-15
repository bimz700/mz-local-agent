import com.budi.aichat.EditProtocol;
import com.budi.aichat.MediaApi;

import org.json.JSONObject;

/**
 * Tes host parser v0.4: protokol edit file, respons gambar OpenRouter,
 * submit/status/hasil fal.ai — memakai fixture JSON contoh (tanpa jaringan,
 * tanpa API key). Bentuk JSON mengikuti dokumentasi publik kedua provider.
 */
public class MediaParserTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // ---------- EditProtocol ----------
        check("ekstensi txt didukung", EditProtocol.isSupportedTextFile("catatan.txt"));
        check("ekstensi py didukung", EditProtocol.isSupportedTextFile("main.py"));
        check("ekstensi gguf tidak didukung", !EditProtocol.isSupportedTextFile("model.gguf"));
        check("ekstensi png tidak didukung", !EditProtocol.isSupportedTextFile("foto.png"));

        String prompt = EditProtocol.buildEditPrompt("a.py", "print(1)\n", "ganti jadi 2");
        check("prompt edit berisi penanda", prompt.contains(EditProtocol.MARK_START)
                && prompt.contains(EditProtocol.MARK_END));
        check("prompt edit berisi isi file", prompt.contains("print(1)"));

        String answer = "Sudah saya ganti angkanya.\n"
                + EditProtocol.MARK_START + "\nprint(2)\n" + EditProtocol.MARK_END;
        EditProtocol.Parsed p = EditProtocol.parseAnswer(answer);
        check("parse revisi ketemu", "print(2)\n".equals(p.revised));
        check("parse penjelasan", p.explanation.contains("Sudah saya ganti"));

        EditProtocol.Parsed noMark = EditProtocol.parseAnswer("Ini jawaban biasa tanpa penanda.");
        check("tanpa penanda revised null", noMark.revised == null);

        EditProtocol.Parsed halfMark = EditProtocol.parseAnswer(
                "x\n" + EditProtocol.MARK_START + "\nprint(3)\n(tidak ditutup)");
        check("penanda tidak lengkap revised null", halfMark.revised == null);

        String fenced = EditProtocol.MARK_START + "\n```python\nprint(4)\n```\n"
                + EditProtocol.MARK_END;
        check("bungkus blok kode dilepas",
                "print(4)\n".equals(EditProtocol.parseAnswer(fenced).revised));

        String diff = EditProtocol.diffSummary("a\nb\nc\n", "a\nB\nc\nd\n", 40);
        check("diff hitungan", diff.contains("+2 baris") && diff.contains("−1 baris"));
        check("diff tampilkan baris", diff.contains("− b") && diff.contains("+ B")
                && diff.contains("+ d"));
        check("diff sama persis", EditProtocol.diffSummary("x\n", "x\n", 10)
                .contains("Tidak ada perbedaan"));

        // ---------- OpenRouter image ----------
        JSONObject payload = MediaApi.buildImagePayload(
                "google/gemini-2.5-flash-image", "kucing oren", "16:9", null);
        check("payload modalities", payload.getJSONArray("modalities").toString()
                .contains("image"));
        check("payload aspect", "16:9".equals(payload.getJSONObject("image_config")
                .getString("aspect_ratio")));
        JSONObject editPayload = MediaApi.buildImagePayload(
                "", "ganti background", "1:1", "data:image/jpeg;base64,AAAA");
        check("payload edit ada image_url", editPayload.toString().contains("image_url"));
        check("payload model default", MediaApi.DEFAULT_IMAGE_MODEL.equals(
                editPayload.getString("model")));

        // PNG 1x1 transparan sebagai fixture base64
        String png1x1 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8Xw8AAwMCAO+ip1sAAAAASUVORK5CYII=";
        String orBody = "{\"choices\":[{\"message\":{\"content\":\"Ini gambarnya\","
                + "\"images\":[{\"type\":\"image_url\",\"image_url\":{\"url\":"
                + "\"data:image/png;base64," + png1x1 + "\"}}]}}]}";
        MediaApi.ImageResult img = MediaApi.parseOpenRouterImageResponse(orBody);
        check("parse gambar OpenRouter jumlah", img.images.size() == 1);
        check("parse gambar OpenRouter bytes PNG", img.images.get(0).length > 8
                && (img.images.get(0)[0] & 0xFF) == 0x89
                && img.images.get(0)[1] == 'P');
        check("parse gambar OpenRouter teks", img.text.contains("Ini gambarnya"));
        check("mime data url", "image/png".equals(
                MediaApi.mimeOfDataUrl("data:image/png;base64,AAAA")));
        try {
            MediaApi.parseOpenRouterImageResponse(
                    "{\"choices\":[{\"message\":{\"content\":\"maaf tidak bisa\"}}]}");
            check("tanpa gambar harus throw", false);
        } catch (Exception e) {
            check("tanpa gambar throw", e.getMessage().contains("tanpa gambar"));
        }
        try {
            MediaApi.parseOpenRouterImageResponse(
                    "{\"error\":{\"message\":\"insufficient credits\"}}");
            check("error provider harus throw", false);
        } catch (Exception e) {
            check("error provider throw", e.getMessage().contains("insufficient credits"));
        }

        // ---------- fal.ai ----------
        JSONObject falPayload = MediaApi.buildFalPayload(
                "ombak di pantai", "5", "16:9", null, "{\"negative_prompt\":\"blur\"}");
        check("payload fal prompt", "ombak di pantai".equals(falPayload.getString("prompt")));
        check("payload fal duration int", falPayload.getInt("duration") == 5);
        check("payload fal extra json", "blur".equals(falPayload.getString("negative_prompt")));
        JSONObject falI2v = MediaApi.buildFalPayload(
                "bergerak", "", "", "data:image/jpeg;base64,AAAA", "");
        check("payload fal image_url", falI2v.getString("image_url").startsWith("data:image"));

        String submitBody = "{\"request_id\":\"req-123\","
                + "\"status_url\":\"https://queue.fal.run/fal-ai/kling-video/requests/req-123/status\","
                + "\"response_url\":\"https://queue.fal.run/fal-ai/kling-video/requests/req-123\","
                + "\"cancel_url\":\"https://queue.fal.run/fal-ai/kling-video/requests/req-123/cancel\"}";
        MediaApi.FalSubmit submit = MediaApi.parseFalSubmit(submitBody);
        check("parse fal submit id", "req-123".equals(submit.requestId));
        check("parse fal submit status_url apa adanya",
                submit.statusUrl.endsWith("/requests/req-123/status"));
        try {
            MediaApi.parseFalSubmit("{\"request_id\":\"x\"}");
            check("submit tidak lengkap harus throw", false);
        } catch (Exception e) {
            check("submit tidak lengkap throw", true);
        }

        check("status IN_QUEUE", "IN_QUEUE".equals(
                MediaApi.parseFalStatus("{\"status\":\"IN_QUEUE\",\"queue_position\":3}")));
        check("status COMPLETED", "COMPLETED".equals(
                MediaApi.parseFalStatus("{\"status\":\"COMPLETED\"}")));

        String resultBody = "{\"video\":{\"url\":\"https://v3.fal.media/files/abc/video.mp4\","
                + "\"content_type\":\"video/mp4\"},\"seed\":42}";
        check("parse fal video url", MediaApi.parseFalVideoUrl(resultBody)
                .endsWith("video.mp4"));
        check("parse fal video url variasi output", MediaApi.parseFalVideoUrl(
                "{\"output\":{\"video\":{\"url\":\"https://x/y.mp4\"}}}").endsWith("y.mp4"));
        try {
            MediaApi.parseFalVideoUrl("{\"detail\":\"prompt ditolak moderasi\"}");
            check("hasil error harus throw", false);
        } catch (Exception e) {
            check("hasil error throw berisi detail",
                    e.getMessage().contains("prompt ditolak"));
        }

        System.out.println("SEMUA TES PARSER V0.4 LULUS (" + passed + ")");
    }
}
