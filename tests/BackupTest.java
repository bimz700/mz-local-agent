import com.budi.aichat.BackupManager;
import com.budi.aichat.ContextTrimmer;

import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Tes host arsip migrasi v0.8 + meter token. */
public class BackupTest {
    static int passed = 0;

    static void check(boolean cond, String name) {
        if (!cond) throw new AssertionError("GAGAL: " + name);
        passed++;
        System.out.println("ok - " + name);
    }

    public static void main(String[] args) throws Exception {
        File tmp = Files.createTempDirectory("backup-test").toFile();

        // Fixture: model dummy + media dummy + percakapan + pengaturan.
        File model = new File(tmp, "dolphin-dummy.gguf");
        byte[] modelBytes = new byte[300_000];
        System.arraycopy("GGUF".getBytes(StandardCharsets.UTF_8), 0, modelBytes, 0, 4);
        for (int i = 4; i < modelBytes.length; i++) modelBytes[i] = (byte) (i % 251);
        Files.write(model.toPath(), modelBytes);
        File media = new File(tmp, "hasil-1.jpg");
        Files.write(media.toPath(), "jpeg-dummy".getBytes(StandardCharsets.UTF_8));

        String convJson = "{\"version\":1,\"active_id\":\"a\",\"conversations\":["
                + "{\"id\":\"a\",\"title\":\"Halo\",\"messages\":[]},"
                + "{\"id\":\"b\",\"title\":\"Kedua\",\"messages\":[]}]}";
        JSONObject settings = new JSONObject()
                .put("strings", new JSONObject().put("local_model", "dolphin-dummy.gguf"))
                .put("ints", new JSONObject().put("mode", 1));

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        BackupManager.Summary exp = BackupManager.exportBackup(bos,
                convJson.getBytes(StandardCharsets.UTF_8),
                settings.toString().getBytes(StandardCharsets.UTF_8),
                Collections.singletonList(model), Collections.singletonList(media),
                2, null, new AtomicBoolean(false));
        check(exp.models == 1 && exp.media == 1 && exp.conversations == 2,
                "ekspor ringkasan benar");
        check(!new String(bos.toByteArray(), StandardCharsets.ISO_8859_1)
                .contains("apikey"), "arsip tidak memuat API key");

        // Roundtrip impor.
        File staging = new File(tmp, "staging");
        BackupManager.Summary imp = BackupManager.importBackup(
                new ByteArrayInputStream(bos.toByteArray()), staging,
                null, new AtomicBoolean(false));
        check(imp.conversations == 2, "impor jumlah percakapan");
        check(imp.models == 1 && imp.media == 1 && imp.hasSettings,
                "impor model/media/pengaturan");
        File restoredModel = new File(staging, "models/dolphin-dummy.gguf");
        check(Arrays.equals(Files.readAllBytes(restoredModel.toPath()), modelBytes),
                "model hasil impor identik byte-per-byte");
        check(new File(staging, "conversations.json").exists()
                && new File(staging, "settings.json").exists()
                && new File(staging, "media/hasil-1.jpg").exists(),
                "file hasil impor lengkap");

        // Zip-slip ditolak.
        ByteArrayOutputStream evil = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(evil)) {
            z.putNextEntry(new ZipEntry("manifest.json"));
            z.write(("{\"format\":\"" + BackupManager.FORMAT + "\",\"version\":1}")
                    .getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
            z.putNextEntry(new ZipEntry("models/../../evil.gguf"));
            z.write("x".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        boolean slipRejected = false;
        try {
            BackupManager.importBackup(new ByteArrayInputStream(evil.toByteArray()),
                    new File(tmp, "staging-evil"), null, new AtomicBoolean(false));
        } catch (Exception e) {
            slipRejected = e.getMessage() != null
                    && (e.getMessage().contains("zip-slip")
                        || e.getMessage().contains("tidak aman"));
        }
        check(slipRejected, "zip-slip ditolak");
        check(!new File(tmp, "evil.gguf").exists(), "zip-slip tidak menulis keluar");

        // Manifest rusak / bukan backup ditolak.
        ByteArrayOutputStream bad = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(bad)) {
            z.putNextEntry(new ZipEntry("manifest.json"));
            z.write("bukan json".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        boolean badRejected = false;
        try {
            BackupManager.importBackup(new ByteArrayInputStream(bad.toByteArray()),
                    new File(tmp, "staging-bad"), null, new AtomicBoolean(false));
        } catch (Exception e) {
            badRejected = e.getMessage() != null && e.getMessage().contains("Manifest");
        }
        check(badRejected, "manifest rusak ditolak");

        // Tanpa manifest ditolak.
        ByteArrayOutputStream noManifest = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(noManifest)) {
            z.putNextEntry(new ZipEntry("conversations.json"));
            z.write("{}".getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
        boolean noManifestRejected = false;
        try {
            BackupManager.importBackup(new ByteArrayInputStream(noManifest.toByteArray()),
                    new File(tmp, "staging-nm"), null, new AtomicBoolean(false));
        } catch (Exception e) {
            noManifestRejected = e.getMessage() != null
                    && e.getMessage().contains("bukan backup");
        }
        check(noManifestRejected, "arsip tanpa manifest ditolak");

        // Meter token: label perkiraan + konteks dari kapasitas.
        String meter = ContextTrimmer.tokenMeter(1240, 180, 2048, 12.34, 2.5);
        check(meter.contains("prompt ~1.240 (perkiraan)"), "meter prompt perkiraan: " + meter);
        check(meter.contains("jawaban 180"), "meter token jawaban");
        check(meter.contains("konteks 1.420/2.048"), "meter konteks");
        check(meter.contains("12.3 token/detik"), "meter kecepatan");
        check(!meter.toLowerCase().contains("kuota") && !meter.contains("Rp"),
                "meter tanpa kesan biaya/kuota");

        System.out.println("BackupTest: " + passed + " lulus");
    }
}
