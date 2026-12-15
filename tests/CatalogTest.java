import com.budi.aichat.AppState;

import java.util.HashSet;
import java.util.Set;

/** Tes host v0.7: katalog memuat grup Uncensored dengan URL/ukuran terverifikasi. */
public class CatalogTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    public static void main(String[] args) {
        check("katalog total 14 model", AppState.CATALOG.length == 14);
        Set<String> ids = new HashSet<>();
        int uncensored = 0;
        for (AppState.CatalogModel m : AppState.CATALOG) {
            check("id unik " + m.id, ids.add(m.id));
            check("url gguf " + m.id,
                    m.url.startsWith("https://huggingface.co/") && m.url.endsWith(".gguf"));
            check("ukuran masuk akal " + m.id, m.size > 100_000_000L);
            if ("Uncensored".equals(m.tier)) uncensored++;
        }
        check("grup Uncensored 4 model", uncensored == 4);
        AppState.CatalogModel rec = AppState.catalogById("dolphin3-qwen2.5-3b");
        check("rekomendasi uncensored Dolphin Qwen 3B",
                rec != null && rec.size == 1929906144L && rec.minRamGb == 6
                        && rec.badge.contains("Rekomendasi"));
        check("qwen abliterated ukuran persis",
                AppState.catalogById("qwen2.5-1.5b-abliterated").size == 986049088L);
        check("dolphin llama3.2 ukuran persis",
                AppState.catalogById("dolphin3-llama3.2-3b").size == 2019382400L);
        check("dolphin llama3.1 8b ukuran persis",
                AppState.catalogById("dolphin3-llama3.1-8b").size == 4920749472L);
        check("muse-glimmer berlabel uncensored",
                AppState.catalogById("muse-glimmer-30b").badge.contains("Uncensored"));
        check("default tetap Qwen2.5 1.5B",
                "qwen2.5-1.5b".equals(AppState.catalogById("tidak-ada").id));
        System.out.println("CatalogTest: " + passed + " lulus");
    }
}
