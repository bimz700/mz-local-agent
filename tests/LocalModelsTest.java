import com.budi.aichat.AppState;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.List;

/**
 * Tes host v1.2: daftar model local terdownload untuk pemilih mode —
 * semua .gguf valid tampil dengan nama katalog, .part/file lain tidak.
 */
public class LocalModelsTest {
    static int passed = 0;

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) System.exit(1);
        passed++;
    }

    /** File GGUF dummy: magic GGUF + ukuran > 1 MB (syarat isGguf). */
    static void dummyGguf(File dir, String name, long size) throws Exception {
        File f = new File(dir, name);
        try (RandomAccessFile raf = new RandomAccessFile(f, "rw")) {
            raf.writeBytes("GGUF");
            raf.setLength(size);
        }
    }

    public static void main(String[] args) throws Exception {
        File dir = Files.createTempDirectory("local-models-test").toFile();
        check("folder kosong -> daftar kosong",
                AppState.downloadedLocalModels(dir).isEmpty());
        check("folder tidak ada -> daftar kosong",
                AppState.downloadedLocalModels(new File(dir, "tidak-ada")).isEmpty());

        // Skenario user: Qwen biasa sudah lama terdownload, Abliterated
        // baru selesai; plus satu impor manual dan file yang harus diabaikan.
        AppState.CatalogModel qwen = AppState.catalogById("qwen2.5-1.5b");
        AppState.CatalogModel abl = AppState.catalogById("qwen2.5-1.5b-abliterated");
        dummyGguf(dir, abl.file, 2L * 1024 * 1024);
        dummyGguf(dir, qwen.file, 3L * 1024 * 1024);
        dummyGguf(dir, "model-impor-sendiri.gguf", 1536L * 1024);
        dummyGguf(dir, "sedang-download.gguf.part", 2L * 1024 * 1024);
        Files.write(new File(dir, "catatan.txt").toPath(), "halo".getBytes("UTF-8"));
        dummyGguf(dir, "kecil.gguf", 512); // di bawah ambang isGguf

        List<AppState.LocalModel> models = AppState.downloadedLocalModels(dir);
        check("tiga model tampil", models.size() == 3);
        check("urutan katalog: Qwen biasa dulu",
                models.get(0).file.equals(qwen.file));
        check("nama tampil katalog, bukan nama file",
                models.get(0).name.equals(qwen.name)
                        && !models.get(0).name.endsWith(".gguf"));
        check("Abliterated ikut tampil", models.get(1).file.equals(abl.file)
                && models.get(1).name.equals(abl.name));
        check("ukuran dari disk", models.get(0).size == 3L * 1024 * 1024);
        check("impor manual terakhir, nama tanpa .gguf",
                models.get(2).catalog == null
                        && models.get(2).name.equals("model-impor-sendiri"));
        boolean adaPart = false;
        for (AppState.LocalModel m : models) {
            if (m.file.endsWith(".part") || m.file.equals("kecil.gguf")) adaPart = true;
        }
        check(".part dan file kecil tidak tampil", !adaPart);

        System.out.println("LocalModelsTest: " + passed + " lulus");
    }
}
