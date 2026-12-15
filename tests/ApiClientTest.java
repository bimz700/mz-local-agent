import com.budi.aichat.ApiClient;

import java.util.List;

/**
 * Tes host (tanpa jaringan) untuk logika parsing ApiClient yang sama persis
 * dengan yang dipakai di APK: normalizeBase, parse /models, parse SSE, pesan error.
 * Jaringan langsung dari JVM host diblokir sandbox VM, jadi jalur HTTP penuh
 * dites lewat mock_server.py secara manual / di HP.
 */
public class ApiClientTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // normalizeBase
        check("normalize trailing slash",
                ApiClient.normalizeBase("https://openrouter.ai/api/v1/")
                        .equals("https://openrouter.ai/api/v1"));
        check("normalize buang /chat/completions",
                ApiClient.normalizeBase("https://x.ai/v1/chat/completions")
                        .equals("https://x.ai/v1"));
        check("normalize buang /models",
                ApiClient.normalizeBase("https://x.ai/v1/models")
                        .equals("https://x.ai/v1"));
        check("normalize IP LAN jadi http",
                ApiClient.normalizeBase("192.168.1.10:11434/v1")
                        .equals("http://192.168.1.10:11434/v1"));
        check("normalize localhost jadi http",
                ApiClient.normalizeBase("localhost:1234/v1")
                        .equals("http://localhost:1234/v1"));
        check("normalize domain jadi https",
                ApiClient.normalizeBase("api.groq.com/openai/v1")
                        .equals("https://api.groq.com/openai/v1"));

        // parse /models
        List<String> models = ApiClient.parseModelsJson(
                "{\"data\":[{\"id\":\"model-a\"},{\"id\":\"model-b\"},{\"id\":\"\"}]}");
        check("parseModelsJson isi", models.equals(List.of("model-a", "model-b")));
        try {
            ApiClient.parseModelsJson("{\"data\":[]}");
            check("parseModelsJson kosong harus throw", false);
        } catch (Exception e) {
            check("parseModelsJson kosong throw", true);
        }

        // parse SSE streaming
        StringBuilder sb = new StringBuilder();
        String[] lines = {
                ": keep-alive",
                "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\",\"content\":\"\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\"Halo\"}}]}",
                "data: {\"choices\":[{\"delta\":{\"content\":\" dunia\"}}]}",
                "data: bukan-json",
                "data: {\"choices\":[{\"delta\":{\"content\":\"!\"}}]}",
                "data: [DONE]"
        };
        boolean done = false;
        for (String line : lines) {
            ApiClient.SseResult r = ApiClient.parseSseLine(line);
            if (r.content != null) sb.append(r.content);
            if (r.done) done = true;
        }
        check("SSE gabungan token", sb.toString().equals("Halo dunia!"));
        check("SSE [DONE] terdeteksi", done);

        // SSE error provider
        ApiClient.SseResult err = ApiClient.parseSseLine(
                "data: {\"error\":{\"message\":\"model tidak ada\"}}");
        check("SSE error provider", err.done && err.content.contains("model tidak ada"));

        // Pesan error HTTP
        check("error 401", ApiClient.httpErrorMessage(401,
                "{\"error\":{\"message\":\"Invalid API key\"}}")
                .contains("HTTP 401") );
        check("error 401 detail", ApiClient.httpErrorMessage(401,
                "{\"error\":{\"message\":\"Invalid API key\"}}")
                .contains("Invalid API key"));
        check("error 429", ApiClient.httpErrorMessage(429,
                "{\"error\":{\"message\":\"Rate limit exceeded\"}}")
                .contains("rate limit"));

        System.out.println("SEMUA TES LULUS (" + passed + ")");
    }
}
