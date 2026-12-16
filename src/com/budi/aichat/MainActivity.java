package com.budi.aichat;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.Switch;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.os.PowerManager;
import android.media.MediaMetadataRetriever;
import android.provider.MediaStore;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.speech.tts.Voice;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.MediaController;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.VideoView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * AI Chat Semua Mode v0.6 — multi-percakapan + UI hitam elegan
 * Mode 1: Cloud/LAN per kemampuan kategori (OpenRouter, Gemini, Claude,
 *         OpenAI, ElevenLabs, Hugging Face, fal.ai, Replicate, Stability,
 *         Together, Groq, DeepSeek, Ollama/LM Studio LAN, Custom)
 * Mode 2: Local Offline (llama.cpp + model GGUF di HP, tanpa internet)
 * Plus: download model background + agent local siaga background,
 * lampiran file (edit dengan diff+backup) & gambar (vision cloud),
 * kategori composer memakai provider cloud yang mampu kategori itu.
 * v0.5: redesign UI hitam elegan — layar chat bersih, menu drawer,
 * panel sebagai overlay yang bisa hilang, composer pill + menu lampiran
 * melayang (Kamera/Foto/Video/File).
 * v0.6: multi-percakapan tersimpan (chat baru tidak menghapus chat lama),
 * optimasi konteks local, dan de-slop UI (ikon garis, tanpa emoji UI).
 */
public class MainActivity extends Activity {
    // ---------- warna ----------
    // Bahasa desain v0.5: hitam pekat + permukaan abu gelap + aksen biru.
    private static final int C_BG = Color.parseColor("#000000");
    private static final int C_SURFACE = Color.parseColor("#141416");
    private static final int C_SURFACE2 = Color.parseColor("#1F1F22");
    private static final int C_BORDER = Color.parseColor("#26262A");
    private static final int C_TEXT = Color.parseColor("#F5F5F7");
    private static final int C_MUTED = Color.parseColor("#A1A1AA");
    private static final int C_ACCENT = Color.parseColor("#0A84FF");
    private static final int C_USER = Color.parseColor("#26262B");
    private static final int C_AI = Color.parseColor("#000000");
    private static final int C_DANGER = Color.parseColor("#FF6B61");
    private static final int C_DANGER_BG = Color.parseColor("#3A2326");

    // Preset provider bawaan ada di ProviderStore (ditambah sekali klik
    // dari menu Provider); daftar provider user bebas nama/isi.

    // Sample per kategori: ModelSampleLogic.samplePromptForCategory
    // (kalimat TTS hanya untuk Text to Speech, local & cloud).

    private static final int REQ_IMPORT = 42;
    private static final int REQ_ATTACH_FILE = 43;
    private static final int REQ_ATTACH_IMAGE = 44;
    private static final int REQ_SAVE_NEW_FILE = 45;
    private static final int REQ_CAMERA = 47;
    private static final int REQ_ATTACH_VIDEO = 48;
    private static final int REQ_EXPORT_BACKUP = 49;
    private static final int REQ_IMPORT_BACKUP = 50;
    private static final int REQ_VIDEO_TO_TEXT = 51;

    // ---------- state ----------
    private SharedPreferences prefs;
    private final List<String[]> history = new ArrayList<>(); // snapshot percakapan aktif {role, content}
    private String activeConversationId = null;
    private String generationConversationId = null; // generasi terikat percakapan asal
    private String pendingAgentConversationId = null;
    private String renderedConversationId = null;
    private long renderedUpdated = -1;
    private int renderedCount = -1;
    private volatile boolean generating = false;
    private long lastHandledLocalTaskId = -1;
    private long localErrorDialogTaskId = -1;
    private volatile boolean localStopRequested = false;
    private ApiClient activeClient;
    private final Handler pollHandler = new Handler(Looper.getMainLooper());
    private TextView pendingAiBubble = null;
    private boolean initializing = true;
    private String startupWarning = "";
    private final List<ProviderStore.Provider> providers = new ArrayList<>();
    private String activeProviderId = null;
    private boolean providersLoaded = false;

    // ---------- view ----------
    private int currentMode = 0; // 0 = Cloud/LAN, 1 = Local Offline
    private TextView modeChip;
    private View drawerOverlay;
    private View attachMenuOverlay;
    private TextView drawerStatus;
    private LinearLayout drawerConvBox;
    private EditText drawerSearch;
    private Uri cameraPhotoUri;
    private File cameraPhotoFile;
    private FrameLayout rootFrame;
    private LinearLayout chatBox;
    private ScrollView chatScroll;
    // v1.6 keyboard: pinned = user sedang di dekat bawah daftar chat,
    // jadi keyboard/pesan baru boleh menggeser daftar ke pesan terakhir.
    private boolean chatPinnedToBottom = true;
    private EditText input;
    private FrameLayout sendBtn;
    private LineIconView sendIcon;
    private TextView statusText;
    private View settingsPanel;
    private View localPanel;
    private View agentPanel;
    private View creditPanel;
    private View backupPanel;
    private TextView backupSummary;
    private LinearLayout providerListBox;
    private EditText systemField, tempField;
    private TextView localStatus;
    private LinearLayout catalogBox;
    private final java.util.Map<String, TextView> catalogStatusViews = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogDownloadBtns = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogUseBtns = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogPlayBtns = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogDeleteBtns = new java.util.HashMap<>();
    private ProgressBar downloadProgress;
    private TextView downloadText;
    private Button pauseResumeBtn;
    private Button cancelDlBtn;
    private CheckBox wifiOnlyCheck;
    private Switch agentSwitch;
    private int agentModePos = 0; // 0 = Hemat, 1 = Cepat
    private Button[] agentModeBtns;
    private CheckBox batteryOverrideCheck;
    private TextView agentStatus;
    private TextView taskListText;
    private int localAnswerPos = 3; // 0 Singkat, 1 Normal, 2 Panjang, 3 Tanpa limit
    private Button[] localAnswerBtns;

    // lampiran chat (file teks / gambar)
    private LinearLayout attachRow;
    private ImageView attachThumb;
    private TextView attachLabel;
    private CheckBox attachEditCheck;
    private Button saveRevisionBtn;
    private Uri attachFileUri;
    private String attachFileName;
    private String attachFileContent;
    private long attachFileSize;
    private Bitmap attachImageBitmap;
    private String attachImageDataUrl;
    private String attachImageName;
    private Uri attachVideoUri;
    private String attachVideoName;
    // revisi file terakhir yang menunggu keputusan simpan user
    private String pendingRevisionConversationId;
    private String pendingRevisedContent;
    private String pendingRevisedName;
    private String pendingOriginalContent;
    private Uri pendingOriginalUri;
    private boolean editInFlight = false;

    // Pengaturan Gambar & Video (di menu Provider; generate hanya
    // lewat kategori composer, tidak ada panel media terpisah).
    private EditText mediaImageModelField;
    private Spinner mediaAspectSpinner;
    private EditText falKeyField;
    private EditText falEndpointField;
    private Spinner falDurationSpinner;
    private Spinner falAspectSpinner;
    private EditText falExtraJsonField;
    private CheckBox mediaCostCheck;
    private TextView agentModeDesc;
    private String mediaSourceDataUrl; // gambar sumber image-to-video (opsional)
    private File lastMediaFile;
    private volatile boolean mediaBusy = false;

    // kategori model v1.8: meta dinamis + kontrol TTS + prompt video-to-text
    private TextView catT2iMeta, catI2iMeta, catT2vMeta, catI2tMeta, catTtsMeta, catV2tMeta;
    private LinearLayout ttsVoiceList;
    private Button ttsVoiceToggleBtn;
    private boolean ttsVoiceExpanded = false;
    private Button ttsCatalogToggleBtn;
    private LinearLayout ttsCatalogBox;
    private boolean ttsCatalogExpanded = false;
    private Button sampleBtn;
    private final List<Voice> ttsVoices = new ArrayList<>();
    private TextView ttsRateLabel, ttsPitchLabel, ttsStatus;
    private EditText videoTextPromptField;
    private TextToSpeech tts;
    private boolean ttsReady = false;
    private boolean ttsInitStarted = false;
    private Button speakingBtn;
    private String speakingUtteranceId;
    private int ttsSeq = 0;
    private String composerCategory = "Chat";
    private FrameLayout categoryChip;
    private LineIconView categoryChipIcon;
    private View categorySheetOverlay;
    private LinearLayout categorySheet;
    private LinearLayout categoryGridBox;
    private String pendingVideoPrompt = "";


    // ---- Startup tahan banting (perbaikan force close 1.9.0) ----
    // Satu fitur/panel/data lama yang gagal tidak boleh menjatuhkan
    // aplikasi utama: langkah non-inti dibungkus, kegagalan dicatat
    // sebagai peringatan dan aplikasi tetap terbuka.
    private interface ViewBuilder { View build(); }

    private void safeStep(String name, Runnable step) {
        try {
            step.run();
        } catch (Throwable t) {
            if (startupWarning.isEmpty()) {
                startupWarning = name + " gagal dimuat, aplikasi tetap dibuka.";
            }
            try {
                prefs.edit().putString("startup_last_error",
                        name + ": " + t).apply();
            } catch (Throwable ignored) {}
        }
    }

    private View safePanel(String name, ViewBuilder builder) {
        try {
            return overlayPanel(builder.build());
        } catch (Throwable t) {
            if (startupWarning.isEmpty()) {
                startupWarning = name + " gagal dimuat, aplikasi tetap dibuka.";
            }
            LinearLayout c = new LinearLayout(this);
            c.setOrientation(LinearLayout.VERTICAL);
            c.addView(heading(name));
            c.addView(caption("Panel ini gagal dimuat di HP ini, "
                    + "tetapi chat utama tetap bisa dipakai. "
                    + "Coba tutup-buka aplikasi; data kamu tidak dihapus."));
            return overlayPanel(panelScroll(c));
        }
    }

    private void buildEmergencyUi(Throwable cause) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundColor(C_BG);
        c.setPadding(dp(24), dp(32), dp(24), dp(24));
        c.addView(label("Mz Local Agent", 22, C_TEXT, true));
        c.addView(caption("Tampilan utama gagal dimuat, tetapi data kamu "
                + "tidak dihapus. Tutup aplikasi lalu buka lagi. "
                + "Bila tetap begini, kirim screenshot ini ke pembuat."));
        Button retry = button("Coba lagi", C_ACCENT, Color.WHITE);
        retry.setOnClickListener(v -> recreate());
        c.addView(fullWidth(retry));
        setContentView(c);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("aichat", MODE_PRIVATE);
        // Migrasi: pilihan model yang mesinnya belum bisa jalan
        // (mis. Piper terlanjur aktif) dialihkan ke jalur berfungsi.
        // Semua langkah startup dibungkus safeStep: data lama rusak /
        // fitur baru gagal inisialisasi tidak boleh force close.
        final List<String> migrated = new ArrayList<>();
        safeStep("Migrasi model", () -> migrated.addAll(
                AppState.sanitizeUnavailableCategorySources(this)));
        safeStep("Mesin local", () -> LocalEngine.init(this));
        // Proses mati di tengah chat local (force-stop/dibunuh sistem):
        // tandai terputus agar jelas saat kembali, bukan diam.
        safeStep("Pemulihan tugas agent",
                () -> AgentService.recoverStaleTasks(this));
        safeStep("Channel notifikasi", () -> AppState.ensureChannels(this));
        safeStep("Pengingat", () -> ReminderStore.scheduleAll(this));
        try {
            buildUi();
        } catch (Throwable t) {
            try { prefs.edit().putString("startup_last_error",
                    "buildUi: " + t).apply(); } catch (Throwable ignored) {}
            buildEmergencyUi(t);
            initializing = false;
            return;
        }
        safeStep("Percakapan", this::initConversations);
        safeStep("Pengaturan provider", this::loadSettingsIntoUi);
        // Migrasi v1.8.9: kategori dulu global ("composer_category")
        // sehingga bisa nyangkut (mis. TTS) di percakapan lain.
        // Sekarang kategori tersimpan per percakapan; state global
        // lama dibuang aman, percakapan/model tidak disentuh.
        safeStep("Migrasi kategori",
                () -> prefs.edit().remove("composer_category").apply());
        safeStep("Kategori percakapan", this::applyActiveConversationCategory);
        safeStep("Status model local", this::refreshLocalStatus);
        initializing = false;
        safeStep("Tampilan percakapan", this::renderActiveConversation);
        safeStep("Scroll chat", this::scrollToBottom);
        safeStep("Status download", this::refreshDownloadUi);
        safeStep("Status agent", this::refreshAgentUi);
        safeStep("Revisi file", this::restorePendingRevision);
        safeStep("Tugas local terakhir", () -> {
            JSONObject latestLocal =
                    AgentService.latestChatTask(this, activeConversationId);
            if (latestLocal != null
                    && LocalJobLogic.isTerminal(latestLocal.optString("status"))
                    && !"error".equals(latestLocal.optString("status"))) {
                lastHandledLocalTaskId = latestLocal.optLong("id");
            }
        });
        // Agent siaga aktif / antrian chat local dari sesi sebelumnya:
        // nyalakan lagi foreground servicenya.
        safeStep("Agent background", () -> {
            if (prefs.getBoolean("agent_enabled", false)
                    || AgentService.hasPendingLocal(this)) {
                AgentService.start(this);
            }
        });
        safeStep("Sinkron generate local", this::syncLocalGeneratingState);
        safeStep("Cek tugas local", this::checkLocalTaskState);
        safeStep("Job media", () -> {
            if (MediaService.hasActiveJob(this)) MediaService.start(this);
        });
        safeStep("Intent lanjutkan", () -> handleResumeIntent(getIntent()));
        safeStep("Intent pengingat", () -> handleReminderIntent(getIntent()));
        if (!migrated.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String msg : migrated) {
                if (sb.length() > 0) sb.append("\n");
                sb.append(msg);
            }
            Toast.makeText(this, sb.toString(), Toast.LENGTH_LONG).show();
            safeStep("Baris model kategori", this::refreshCategoryModelRows);
        } else if (!startupWarning.isEmpty()) {
            Toast.makeText(this, startupWarning, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleResumeIntent(intent);
        if (handleReminderIntent(intent)) return;
        String openConv = intent == null ? null
                : intent.getStringExtra("open_conversation_id");
        if (openConv != null) openConversation(openConv, false);
        else refreshChatIfChanged(true);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode,
                                           String[] permissions,
                                           int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions,
                grantResults);
        if (requestCode != 1901) return;
        boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted && voiceConversationActive) {
            startVoiceListening();
        } else if (voiceStatus != null) {
            voiceStatus.setText("Izin mikrofon belum diberikan. "
                    + "Mode suara butuh izin itu untuk mendengarkan.");
        }
    }

    private void handleResumeIntent(Intent intent) {
        if (intent != null && intent.getBooleanExtra("resume_download", false)) {
            startDownloadService();
        }
        String openConv = intent == null ? null
                : intent.getStringExtra("open_conversation_id");
        if (openConv != null && drawerConvBox != null) openConversation(openConv, false);
    }

    @Override
    protected void onResume() {
        super.onResume();
        safeStep("Overlay", this::unstickOverlays);
        AgentService.appForeground = true;
        AgentService.foregroundConversationId = activeConversationId;
        safeStep("Pemulihan tugas agent",
                () -> AgentService.recoverStaleTasks(this));
        safeStep("Polling", this::startPolling);
        safeStep("Sinkron generate local", this::syncLocalGeneratingState);
        safeStep("Cek tugas local", this::checkLocalTaskState);
        safeStep("Hasil video", this::checkVideoJobResult);
        safeStep("Status download", this::refreshDownloadUi);
        safeStep("Status agent", this::refreshAgentUi);
        safeStep("Segarkan chat", () -> refreshChatIfChanged(false));
    }

    // ================= UI helpers =================
    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable rounded(int color, int radiusDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        return d;
    }

    private GradientDrawable roundedStroke(int color, int radiusDp, int strokeColor) {
        GradientDrawable d = rounded(color, radiusDp);
        d.setStroke(Math.max(1, dp(1)), strokeColor);
        return d;
    }

    /**
     * Dialog kustom satu bahasa desain de-slop (v0.8): latar #17171A,
     * radius 18dp, item list ikon garis target >=52dp, Hapus merah lembut,
     * Batal netral abu, biru hanya aksi utama. Menggantikan AlertDialog
     * bawaan Android yang tampil abu-abu kotak + tombol teal di sebagian HP.
     * Semua dialog aplikasi lewat helper ini.
     */
    private CustomDialog.Builder dialog() {
        return new CustomDialog().new Builder();
    }

    private final class CustomDialog implements DialogInterface {
        private Dialog dlg;
        private DialogInterface.OnDismissListener dismissListener;
        @Override public void cancel() { if (dlg != null) dlg.cancel(); }
        @Override public void dismiss() { if (dlg != null) dlg.dismiss(); }
        void show() { if (dlg != null) dlg.show(); }
        void setOnDismissListener(DialogInterface.OnDismissListener l) {
            dismissListener = l;
            if (dlg != null) dlg.setOnDismissListener(d -> { if (l != null) l.onDismiss(this); });
        }

        final class Builder {
            private String title, message;
            private View view;
            private CharSequence[] items;
            private DialogInterface.OnClickListener itemListener;
            private int singleChecked = -1;
            private String posText, negText, neuText;
            private DialogInterface.OnClickListener posListener, negListener, neuListener;
            private boolean cancelable = true;

            Builder setTitle(String t) { title = t; return this; }
            Builder setMessage(String m) { message = m; return this; }
            Builder setView(View v) { view = v; return this; }
            Builder setItems(CharSequence[] it, DialogInterface.OnClickListener l) {
                items = it; itemListener = l; return this;
            }
            Builder setSingleChoiceItems(CharSequence[] it, int checked,
                                         DialogInterface.OnClickListener l) {
                items = it; singleChecked = checked; itemListener = l; return this;
            }
            Builder setPositiveButton(String t, DialogInterface.OnClickListener l) {
                posText = t; posListener = l; return this;
            }
            Builder setNegativeButton(String t, DialogInterface.OnClickListener l) {
                negText = t; negListener = l; return this;
            }
            Builder setNeutralButton(String t, DialogInterface.OnClickListener l) {
                neuText = t; neuListener = l; return this;
            }
            Builder setCancelable(boolean c) { cancelable = c; return this; }

            CustomDialog create() {
                LinearLayout box = new LinearLayout(MainActivity.this);
                box.setOrientation(LinearLayout.VERTICAL);
                box.setBackground(roundedStroke(Color.parseColor("#17171A"), 18, C_BORDER));
                box.setPadding(dp(20), dp(18), dp(20), dp(14));

                if (title != null) {
                    TextView t = label(I18n.tr(MainActivity.this, title), 17, C_TEXT, true);
                    t.setLineSpacing(0, 1.15f);
                    box.addView(t);
                }

                LinearLayout content = new LinearLayout(MainActivity.this);
                content.setOrientation(LinearLayout.VERTICAL);
                if (message != null) {
                    TextView m = label(I18n.tr(MainActivity.this, message), 14, C_MUTED, false);
                    m.setLineSpacing(0, 1.3f);
                    m.setPadding(0, dp(8), 0, dp(4));
                    content.addView(m);
                }
                if (view != null) {
                    if (view instanceof VideoView) {
                        view.setLayoutParams(new LinearLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT, dp(240)));
                    }
                    content.addView(view);
                }
                if (items != null) {
                    for (int i = 0; i < items.length; i++) {
                        final int idx = i;
                        String text = String.valueOf(items[i]);
                        boolean danger = text.startsWith("Hapus");
                        LinearLayout r = row();
                        r.setMinimumHeight(dp(52));
                        r.setPadding(dp(4), dp(6), dp(4), dp(6));
                        int icon = text.startsWith("Ganti nama") ? LineIconView.EDIT
                                : danger ? LineIconView.CLOSE
                                : text.startsWith("Salin") ? LineIconView.COPY
                                : text.startsWith("Bagikan") ? LineIconView.SHARE
                                : text.startsWith("Simpan file")
                                        ? LineIconView.SAVE
                                : text.startsWith("Kirim ulang")
                                        || text.startsWith("Ulangi")
                                        ? LineIconView.RETRY
                                : text.startsWith("Buka") ? LineIconView.CHEVRON
                                : -1;
                        if (icon >= 0) {
                            LineIconView ic = new LineIconView(MainActivity.this, icon,
                                    danger ? C_DANGER : C_MUTED);
                            ic.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
                            r.addView(ic);
                        }
                        TextView t = label(I18n.tr(MainActivity.this, text), 15, danger ? C_DANGER : C_TEXT, false);
                        t.setPadding(dp(icon >= 0 ? 14 : 2), 0, 0, 0);
                        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                        r.addView(t);
                        if (singleChecked >= 0) {
                            TextView dot = label(idx == singleChecked ? "\u25CF" : "\u25CB",
                                    13, idx == singleChecked ? C_ACCENT : C_MUTED, false);
                            r.addView(dot);
                        }
                        r.setOnClickListener(v -> {
                            dismiss();
                            if (itemListener != null) itemListener.onClick(CustomDialog.this, idx);
                        });
                        content.addView(r);
                        if (i < items.length - 1) {
                            View line = new View(MainActivity.this);
                            line.setBackgroundColor(C_BORDER);
                            line.setLayoutParams(new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
                            content.addView(line);
                        }
                    }
                }
                if (content.getChildCount() > 0) {
                    ScrollView scroll = new ScrollView(MainActivity.this);
                    scroll.addView(content);
                    int maxH = (int) (getResources().getDisplayMetrics().heightPixels * 0.58);
                    scroll.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
                    scroll.post(() -> {
                        if (scroll.getHeight() > maxH) {
                            scroll.setLayoutParams(new LinearLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT, maxH));
                        }
                    });
                    box.addView(scroll);
                }

                int btnCount = (posText != null ? 1 : 0) + (negText != null ? 1 : 0)
                        + (neuText != null ? 1 : 0);
                int chars = (posText == null ? 0 : posText.length())
                        + (negText == null ? 0 : negText.length())
                        + (neuText == null ? 0 : neuText.length());
                if (btnCount > 0) {
                    boolean stack = btnCount >= 3 || chars > 34;
                    LinearLayout btns = new LinearLayout(MainActivity.this);
                    btns.setOrientation(stack ? LinearLayout.VERTICAL : LinearLayout.HORIZONTAL);
                    btns.setGravity(Gravity.END);
                    LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    blp.setMargins(0, dp(12), 0, 0);
                    btns.setLayoutParams(blp);
                    if (stack) {
                        addDialogButton(btns, posText, posListener, true, true);
                        addDialogButton(btns, neuText, neuListener, false, true);
                        addDialogButton(btns, negText, negListener, false, true);
                    } else {
                        addDialogButton(btns, negText, negListener, false, false);
                        addDialogButton(btns, neuText, neuListener, false, false);
                        addDialogButton(btns, posText, posListener, true, false);
                    }
                    box.addView(btns);
                }

                dlg = new Dialog(MainActivity.this);
                dlg.setContentView(box);
                dlg.setCancelable(cancelable);
                if (dlg.getWindow() != null) {
                    dlg.getWindow().setBackgroundDrawable(
                            new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
                    int w = Math.min(dp(420),
                            (int) (getResources().getDisplayMetrics().widthPixels * 0.92));
                    dlg.getWindow().setLayout(w, ViewGroup.LayoutParams.WRAP_CONTENT);
                    dlg.getWindow().setSoftInputMode(
                            android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
                }
                if (dismissListener != null) setOnDismissListener(dismissListener);
                return CustomDialog.this;
            }

            private void addDialogButton(LinearLayout parent, String text,
                                         DialogInterface.OnClickListener listener,
                                         boolean primary, boolean fullWidth) {
                if (text == null) return;
                boolean danger = text.startsWith("Hapus");
                Button b;
                if (primary && danger) b = button(text, C_DANGER_BG, C_DANGER);
                else if (primary) b = button(text, C_ACCENT, Color.WHITE);
                else b = button(text, C_SURFACE2, C_TEXT);
                if (fullWidth) {
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
                    lp.setMargins(0, dp(3), 0, dp(3));
                    b.setLayoutParams(lp);
                }
                b.setOnClickListener(v -> {
                    dismiss();
                    if (listener != null) {
                        listener.onClick(CustomDialog.this,
                                primary ? DialogInterface.BUTTON_POSITIVE
                                        : DialogInterface.BUTTON_NEGATIVE);
                    }
                });
                parent.addView(b);
            }

            CustomDialog show() {
                CustomDialog d = create();
                d.dlg.show();
                return d;
            }
        }
    }

    private TextView heading(String text) {
        TextView t = label(text, 19, C_TEXT, true);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView sectionTitle(String text) {
        TextView t = label(text, 15, C_TEXT, true);
        t.setPadding(0, dp(14), 0, dp(6));
        return t;
    }

    private TextView caption(String text) {
        TextView t = label(text, 12, C_MUTED, false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(0, dp(2), 0, dp(6));
        return t;
    }

    private TextView fieldLabel(String text) {
        TextView t = label(text, 12, C_MUTED, true);
        t.setPadding(dp(4), dp(10), 0, dp(2));
        return t;
    }

    /** Kartu permukaan gelap radius moderat untuk mengelompokkan isi panel. */
    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(roundedStroke(C_SURFACE, 14, C_BORDER));
        c.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(5), 0, dp(5));
        c.setLayoutParams(lp);
        return c;
    }

    private CheckBox checkBox(String text) {
        CheckBox cb = new CheckBox(this);
        cb.setText(I18n.tr(this, text));
        cb.setTextColor(C_TEXT);
        cb.setTextSize(14);
        cb.setMinHeight(dp(48));
        cb.setButtonTintList(ColorStateList.valueOf(C_ACCENT));
        return cb;
    }

    /** Segmented control: pilihan terpilih putih, sisanya abu (tanpa biru mencolok). */
    private LinearLayout segmented(String[] items, int selected,
                                   java.util.function.IntConsumer onPick,
                                   Button[] outBtns) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setBackground(rounded(C_SURFACE2, 999));
        wrap.setPadding(dp(4), dp(4), dp(4), dp(4));
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.setMargins(0, dp(4), 0, dp(8));
        wrap.setLayoutParams(wlp);
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            Button b = new Button(this);
            b.setText(I18n.tr(this, items[i]));
            b.setAllCaps(false);
            b.setTextSize(13);
            b.setMinHeight(dp(48));
            b.setPadding(dp(6), dp(6), dp(6), dp(6));
            b.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            b.setOnClickListener(v -> {
                styleSegmented(outBtns, idx);
                onPick.accept(idx);
            });
            outBtns[i] = b;
            wrap.addView(b);
        }
        styleSegmented(outBtns, selected);
        return wrap;
    }

    private void styleSegmented(Button[] btns, int selected) {
        if (btns == null) return;
        for (int i = 0; i < btns.length; i++) {
            if (btns[i] == null) continue;
            boolean on = i == selected;
            btns[i].setBackground(rounded(on ? C_TEXT : Color.TRANSPARENT, 999));
            btns[i].setTextColor(on ? Color.BLACK : C_MUTED);
            btns[i].setTypeface(on ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        }
    }

    /** Tombol ikon garis 48dp untuk top bar / composer (tanpa emoji/glyph). */
    private FrameLayout iconButton(int iconType, int bg, int fg) {
        FrameLayout b = new FrameLayout(this);
        b.setBackground(rounded(bg, 999));
        b.setClickable(true);
        b.setFocusable(true);
        b.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(48)));
        LineIconView icon = new LineIconView(this, iconType, fg);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(24), dp(24),
                Gravity.CENTER);
        b.addView(icon, lp);
        b.setTag(icon);
        return b;
    }

    private View hairline() {
        View v = new View(this);
        v.setBackgroundColor(C_BORDER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1)));
        lp.setMargins(0, dp(8), 0, dp(8));
        v.setLayoutParams(lp);
        return v;
    }

    private Button fullWidth(Button b) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private void equalRow(LinearLayout row) {
        for (int i = 0; i < row.getChildCount(); i++) {
            View child = row.getChildAt(i);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            child.setLayoutParams(lp);
        }
    }

    private void fadeIn(View v) {
        v.animate().cancel();
        v.setAlpha(0f);
        v.setVisibility(View.VISIBLE);
        v.animate().alpha(1f).setDuration(160).start();
    }

    private void fadeOut(View v) {
        if (v.getVisibility() != View.VISIBLE) return;
        v.animate().cancel();
        v.animate().alpha(0f).setDuration(130)
                .withEndAction(() -> { v.setVisibility(View.GONE); v.setAlpha(1f); })
                .start();
    }

    private TextView label(String text, int sizeSp, int color, boolean bold) {
        TextView t = new TextView(this);
        t.setText(I18n.tr(this, text));
        t.setTextSize(sizeSp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private Button button(String text, int bg, int fg) {
        Button b = new Button(this);
        b.setText(I18n.tr(this, text));
        b.setTextColor(fg);
        b.setTextSize(14);
        b.setAllCaps(false);
        b.setBackground(rounded(bg, 12));
        b.setMinHeight(dp(48));
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        return b;
    }

    private EditText field(String hint, boolean password, boolean multiline) {
        EditText e = new EditText(this);
        e.setHint(I18n.tr(this, hint));
        e.setHintTextColor(C_MUTED);
        e.setTextColor(C_TEXT);
        e.setTextSize(14);
        e.setBackground(roundedStroke(C_SURFACE2, 12, C_BORDER));
        e.setPadding(dp(14), dp(12), dp(14), dp(12));
        // inputType WAJIB eksplisit untuk semua field. Field polos tanpa
        // setInputType = TYPE_NULL: keyboard OEM (Infinix/XOS) tampil
        // tapi tidak meng-commit ketikan (terbukti: Base URL/Nama model
        // tidak bisa diketik, API key yang password bisa).
        if (password) {
            e.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_VARIATION_PASSWORD);
            e.setSingleLine(true);
        } else if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT
                    | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                    | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
            e.setMinLines(2);
            e.setMaxLines(5);
            e.setGravity(Gravity.TOP);
        } else {
            e.setInputType(InputType.TYPE_CLASS_TEXT);
            e.setSingleLine(true);
        }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(3), 0, dp(8));
        e.setLayoutParams(lp);
        return e;
    }

    private Spinner spinner(String[] items) {
        Spinner s = new Spinner(this);
        ArrayAdapter<String> ad = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_dropdown_item, items) {
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getView(pos, convert, parent);
                t.setTextColor(C_TEXT);
                t.setTextSize(14);
                t.setPadding(dp(12), dp(10), dp(12), dp(10));
                return t;
            }
            @Override public View getDropDownView(int pos, View convert, ViewGroup parent) {
                TextView t = (TextView) super.getDropDownView(pos, convert, parent);
                t.setTextColor(C_TEXT);
                t.setBackgroundColor(C_SURFACE2);
                t.setPadding(dp(14), dp(12), dp(14), dp(12));
                return t;
            }
        };
        s.setAdapter(ad);
        s.setBackground(roundedStroke(C_SURFACE2, 16, C_BORDER));
        s.setMinimumHeight(dp(48));
        s.setPadding(dp(6), dp(2), dp(6), dp(2));
        return s;
    }

    private LinearLayout row() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    // ================= bangun UI (v0.5 hitam elegan) =================
    private void buildUi() {
        rootFrame = new FrameLayout(this);
        rootFrame.setBackgroundColor(C_BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(C_BG);
        rootFrame.addView(root, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // ---- Top bar minimal: menu | chip mode | chat baru ----
        LinearLayout topBar = row();
        topBar.setPadding(dp(10), dp(8), dp(10), dp(4));
        FrameLayout menuBtn = iconButton(LineIconView.MENU, Color.TRANSPARENT, C_TEXT);
        menuBtn.setContentDescription("Menu");
        menuBtn.setOnClickListener(v -> openDrawer());
        topBar.addView(menuBtn);
        View sp1 = new View(this);
        topBar.addView(sp1, new LinearLayout.LayoutParams(0, 1, 1f));
        modeChip = label("", 13, C_TEXT, true);
        modeChip.setBackground(roundedStroke(Color.TRANSPARENT, 999, C_BORDER));
        modeChip.setPadding(dp(14), dp(10), dp(14), dp(10));
        modeChip.setMinHeight(dp(48));
        modeChip.setSingleLine(true);
        modeChip.setEllipsize(android.text.TextUtils.TruncateAt.END);
        modeChip.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.58));
        modeChip.setGravity(Gravity.CENTER);
        modeChip.setOnClickListener(v -> {
            if ("Chat".equals(composerCategory)) showModePicker();
            else showCategoryModelPicker(composerCategory);
        });
        topBar.addView(modeChip);
        View sp2 = new View(this);
        topBar.addView(sp2, new LinearLayout.LayoutParams(0, 1, 1f));
        FrameLayout newBtn = iconButton(LineIconView.EDIT, Color.TRANSPARENT, C_TEXT);
        newBtn.setContentDescription("Chat baru");
        newBtn.setOnClickListener(v -> startNewChat());
        topBar.addView(newBtn);
        root.addView(topBar);

        // ---- Area chat bersih (tanpa panel permanen) ----
        chatScroll = new ScrollView(this);
        chatScroll.setFillViewport(true);
        chatScroll.setClipToPadding(false);
        chatBox = new LinearLayout(this);
        chatBox.setOrientation(LinearLayout.VERTICAL);
        // Padding bawah lega: pesan terakhir tidak menempel status/composer.
        chatBox.setPadding(dp(10), dp(8), dp(10), dp(28));
        chatScroll.addView(chatBox);
        // v1.6: keyboard membuka/menutup menyusutkan viewport chat;
        // bila user di dekat bawah, geser ke pesan terakhir agar tidak
        // tertutup keyboard. Sentuhan user memperbarui status pinned.
        chatScroll.setOnTouchListener((v, ev) -> {
            if (ev.getAction() == MotionEvent.ACTION_UP
                    || ev.getAction() == MotionEvent.ACTION_CANCEL) {
                chatScroll.postDelayed(this::updateChatPinned, 350);
            }
            return false;
        });
        chatScroll.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if ((b - t) != (ob - ot)) scrollToBottomIfPinned();
        });
        chatBox.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if ((b - t) != (ob - ot)) scrollToBottomIfPinned();
        });
        root.addView(chatScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        statusText = label("", 12, C_MUTED, false);
        statusText.setPadding(dp(16), dp(4), dp(16), dp(4));
        statusText.setMaxLines(2);
        statusText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        statusText.setVisibility(View.GONE);
        root.addView(statusText);

        // ---- Chip lampiran ringkas (hanya muncul bila ada lampiran) ----
        attachRow = row();
        attachRow.setVisibility(View.GONE);
        attachRow.setBackground(roundedStroke(C_SURFACE, 20, C_BORDER));
        attachRow.setPadding(dp(8), dp(6), dp(8), dp(6));
        LinearLayout.LayoutParams arlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        arlp.setMargins(dp(10), dp(4), dp(10), dp(4));
        attachRow.setLayoutParams(arlp);
        attachThumb = new ImageView(this);
        attachThumb.setLayoutParams(new LinearLayout.LayoutParams(dp(44), dp(44)));
        attachThumb.setScaleType(ImageView.ScaleType.CENTER_CROP);
        attachThumb.setBackground(rounded(C_SURFACE2, 12));
        attachThumb.setClipToOutline(true);
        attachThumb.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(12));
            }
        });
        attachThumb.setVisibility(View.GONE);
        attachRow.addView(attachThumb);
        attachLabel = label("", 13, C_TEXT, false);
        attachLabel.setPadding(dp(10), 0, dp(6), 0);
        attachLabel.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        attachRow.addView(attachLabel);
        attachEditCheck = checkBox("Edit file");
        attachRow.addView(attachEditCheck);
        FrameLayout detachBtn = iconButton(LineIconView.CLOSE, Color.TRANSPARENT, C_MUTED);
        detachBtn.setContentDescription("Lepas lampiran");
        detachBtn.setOnClickListener(v -> clearAttachment());
        attachRow.addView(detachBtn);
        root.addView(attachRow);

        saveRevisionBtn = button("Simpan revisi file terakhir", C_SURFACE2, C_TEXT);
        saveRevisionBtn.setVisibility(View.GONE);
        LinearLayout.LayoutParams srlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        srlp.setMargins(dp(10), dp(4), dp(10), dp(4));
        saveRevisionBtn.setLayoutParams(srlp);
        saveRevisionBtn.setOnClickListener(v -> showRevisionDialog());
        root.addView(saveRevisionBtn);

        // ---- Composer pill: + | teks | kirim lingkaran biru ----
        LinearLayout composer = row();
        composer.setBackground(roundedStroke(C_SURFACE2, 28, C_BORDER));
        composer.setPadding(dp(6), dp(6), dp(6), dp(6));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(10), dp(6), dp(10), dp(10));
        composer.setLayoutParams(clp);
        FrameLayout plusBtn = iconButton(LineIconView.PLUS, Color.TRANSPARENT, C_TEXT);
        plusBtn.setContentDescription("Lampiran");
        plusBtn.setOnClickListener(v -> toggleAttachMenu());
        composer.addView(plusBtn);
        // Ikon kategori aktif saja di sebelah + (tanpa tulisan);
        // nama kategori hanya di grid pemilih.
        categoryChip = new FrameLayout(this);
        categoryChip.setBackground(roundedStroke(C_SURFACE, 999, C_BORDER));
        categoryChip.setClickable(true);
        categoryChip.setFocusable(true);
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(
                dp(48), dp(48));
        chipLp.setMargins(0, 0, dp(2), 0);
        categoryChip.setLayoutParams(chipLp);
        categoryChipIcon = new LineIconView(this,
                LineIconView.CHAT_BUBBLE, C_TEXT);
        categoryChip.addView(categoryChipIcon,
                new FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER));
        categoryChip.setContentDescription("Kategori: Chat");
        categoryChip.setOnClickListener(v -> showCategoryPicker());
        composer.addView(categoryChip);
        input = field("Tulis pesan…", false, true);
        input.setBackgroundColor(Color.TRANSPARENT);
        input.setMinLines(1);
        input.setMaxLines(5);
        input.setGravity(Gravity.CENTER_VERTICAL);
        input.setPadding(dp(6), dp(10), dp(6), dp(10));
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        ilp.setMargins(0, 0, dp(6), 0);
        input.setLayoutParams(ilp);
        // Composer = EditText polos persis perilaku v1.5 (terbukti bisa
        // ketik di HP user): tanpa listener sentuh/klik/fokus tambahan,
        // tanpa showSoftInput/restartInput manual, tanpa clearFocus.
        // Ketuk -> fokus standar Android -> IME terhubung -> ketik masuk.
        composer.addView(input);
        sendBtn = iconButton(LineIconView.ARROW_UP, C_ACCENT, Color.WHITE);
        sendIcon = (LineIconView) sendBtn.getTag();
        sendBtn.setContentDescription("Kirim");
        sendBtn.setOnClickListener(v -> {
            if (generating) stopGenerating();
            else onComposerSend();
        });
        composer.addView(sendBtn);
        root.addView(composer);

        // ---- Overlay panel-panel (sembunyi, muncul saat dibutuhkan) ----
        settingsPanel = safePanel("Provider", this::buildSettingsPanel);
        rootFrame.addView(settingsPanel);
        localPanel = safePanel("Model Local", this::buildLocalPanel);
        rootFrame.addView(localPanel);
        agentPanel = safePanel("Agent Siaga", this::buildAgentPanel);
        rootFrame.addView(agentPanel);
        creditPanel = safePanel("Credit", this::buildCreditPanel);
        rootFrame.addView(creditPanel);
        backupPanel = safePanel("Backup", this::buildBackupPanel);
        rootFrame.addView(backupPanel);
        voicePanel = safePanel("Mode Suara", this::buildVoicePanel);
        rootFrame.addView(voicePanel);
        memoryPanel = safePanel("Ingatan Agent", this::buildMemoryPanel);
        rootFrame.addView(memoryPanel);
        reminderPanel = safePanel("Pengingat Agent", this::buildReminderPanel);
        rootFrame.addView(reminderPanel);
        agentFilePanel = safePanel("Agent File", this::buildAgentFilePanel);
        rootFrame.addView(agentFilePanel);

        try {
            drawerOverlay = buildDrawer();
        } catch (Throwable t) {
            startupWarning = "Menu gagal dimuat, aplikasi tetap dibuka.";
            drawerOverlay = new FrameLayout(this);
            drawerOverlay.setVisibility(View.GONE);
        }
        rootFrame.addView(drawerOverlay);
        try {
            attachMenuOverlay = buildAttachMenu();
        } catch (Throwable t) {
            attachMenuOverlay = new FrameLayout(this);
            attachMenuOverlay.setVisibility(View.GONE);
        }
        rootFrame.addView(attachMenuOverlay);

        setContentView(rootFrame);
    }

    /** Status/meter di atas composer: sembunyi bila kosong. */
    private void setStatusText(String text) {
        if (statusText == null) return;
        String t = text == null ? "" : text;
        boolean changed = !t.equals(statusText.getText().toString());
        statusText.setText(t);
        statusText.setVisibility(t.trim().isEmpty() ? View.GONE : View.VISIBLE);
        if (changed) scrollToBottomIfPinned();
    }

    private void updateChatPinned() {
        if (chatScroll == null || chatBox == null) return;
        chatPinnedToBottom = KeyboardLayoutLogic.isNearBottom(
                chatScroll.getScrollY(), chatScroll.getHeight(),
                chatBox.getHeight(), dp(96));
    }

    /** Bungkus isi panel jadi layar penuh hitam yang bisa hilang (X / Back). */
    private View overlayPanel(View content) {
        LinearLayout overlay = new LinearLayout(this);
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setBackgroundColor(C_BG);
        overlay.setVisibility(View.GONE);
        LinearLayout bar = row();
        bar.setPadding(dp(10), dp(8), dp(10), dp(0));
        View sp = new View(this);
        bar.addView(sp, new LinearLayout.LayoutParams(0, 1, 1f));
        FrameLayout close = iconButton(LineIconView.CLOSE, Color.TRANSPARENT, C_MUTED);
        close.setContentDescription("Tutup panel");
        close.setOnClickListener(v -> hidePanels());
        bar.addView(close);
        overlay.addView(bar);
        overlay.addView(content, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return overlay;
    }

    private void hideKeyboard() {
        // Hanya sembunyikan IME; jangan clearFocus (jalur fokus standar
        // Android yang mengatur perpindahan fokus antar-field).
        View focus = getCurrentFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && focus != null) {
            imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private void showPanel(View panel) {
        hideKeyboard();
        hidePanelsInstant();
        panel.setTranslationY(dp(24));
        fadeIn(panel);
        panel.requestApplyInsets();
        panel.animate().translationY(0).setDuration(200).start();
    }

    private void hidePanelsInstant() {
        resetOverlay(settingsPanel);
        resetOverlay(localPanel);
        resetOverlay(agentPanel);
        resetOverlay(creditPanel);
        resetOverlay(backupPanel);
        resetOverlay(voicePanel);
        resetOverlay(memoryPanel);
        resetOverlay(reminderPanel);
        resetOverlay(agentFilePanel);
    }

    /** Overlay benar-benar hilang: animasi dibatalkan, alpha dipulihkan. */
    private void resetOverlay(View v) {
        if (v == null) return;
        v.animate().cancel();
        v.setAlpha(1f);
        v.setVisibility(View.GONE);
    }

    /**
     * Jaring pengaman v1.7: overlay transparan yang macet VISIBLE
     * (animasi terputus) akan memblokir semua sentuhan ke composer.
     * Saat kembali ke aplikasi, overlay nyaris tak terlihat dipaksa
     * hilang.
     */
    private void unstickOverlays() {
        View[] overlays = {settingsPanel, localPanel, agentPanel,
                creditPanel, backupPanel, voicePanel, memoryPanel,
                reminderPanel, agentFilePanel, drawerOverlay,
                attachMenuOverlay, categorySheetOverlay};
        for (View v : overlays) {
            if (v != null && v.getVisibility() == View.VISIBLE && v.getAlpha() < 0.05f) {
                resetOverlay(v);
            }
        }
    }

    private void hidePanels() {
        hideKeyboard();
        if (settingsPanel != null) fadeOut(settingsPanel);
        if (localPanel != null) fadeOut(localPanel);
        if (agentPanel != null) fadeOut(agentPanel);
        if (creditPanel != null) fadeOut(creditPanel);
        if (backupPanel != null) fadeOut(backupPanel);
        if (voicePanel != null) fadeOut(voicePanel);
        if (memoryPanel != null) fadeOut(memoryPanel);
        if (reminderPanel != null) fadeOut(reminderPanel);
        if (agentFilePanel != null) fadeOut(agentFilePanel);
    }

    private boolean anyPanelVisible() {
        return (settingsPanel != null && settingsPanel.getVisibility() == View.VISIBLE)
                || (localPanel != null && localPanel.getVisibility() == View.VISIBLE)
                || (agentPanel != null && agentPanel.getVisibility() == View.VISIBLE)
                || (creditPanel != null && creditPanel.getVisibility() == View.VISIBLE)
                || (backupPanel != null && backupPanel.getVisibility() == View.VISIBLE)
                || (voicePanel != null && voicePanel.getVisibility() == View.VISIBLE)
                || (memoryPanel != null && memoryPanel.getVisibility() == View.VISIBLE)
                || (reminderPanel != null && reminderPanel.getVisibility() == View.VISIBLE)
                || (agentFilePanel != null && agentFilePanel.getVisibility() == View.VISIBLE);
    }

    private void togglePanel(View panel) {
        if (panel.getVisibility() == View.VISIBLE) hidePanels();
        else showPanel(panel);
    }

    /**
     * Padding bawah konten scroll mengikuti inset keyboard (v1.9.0):
     * drawer/panel tetap bisa di-scroll sampai item terakhir saat
     * keyboard terbuka. Listener hanya mengubah padding konten
     * scroll ini; jalur fokus/IME composer tidak disentuh sama
     * sekali (perbaikan keyboard v1.7 tetap utuh), inset tidak
     * dikonsumsi.
     */
    private void applyKeyboardScrollPadding(View host, View content,
                                            int baseBottomPadding) {
        host.setOnApplyWindowInsetsListener((v, insets) -> {
            int ime = 0;
            int nav = 0;
            if (Build.VERSION.SDK_INT >= 30) {
                ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                nav = insets.getInsets(
                        WindowInsets.Type.navigationBars()).bottom;
            } else {
                nav = insets.getSystemWindowInsetBottom();
            }
            content.setPadding(content.getPaddingLeft(),
                    content.getPaddingTop(), content.getPaddingRight(),
                    KeyboardLayoutLogic.scrollContentBottomPadding(
                            baseBottomPadding, ime, nav));
            return insets;
        });
    }

    // ---- Drawer menu ----
    private View buildDrawer() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.parseColor("#B3000000"));
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> closeDrawer());
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Seluruh isi drawer SATU area scroll (v1.9.0): dulu sheet
        // LinearLayout tetap, menu fixed menghabiskan tinggi saat
        // keyboard terbuka sehingga daftar percakapan kecepit dan
        // versi di bawah ketutup keyboard tidak bisa di-scroll.
        ScrollView sheet = new ScrollView(this);
        sheet.setFillViewport(true);
        sheet.setClipToPadding(false);
        LinearLayout content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.parseColor("#111113"));
        sheetBg.setCornerRadii(new float[]{0, 0, dp(16), dp(16), dp(16), dp(16), 0, 0});
        sheet.setBackground(sheetBg);
        content.setPadding(dp(18), dp(20), dp(14), dp(16));
        sheet.setClickable(true);
        sheet.addView(content);
        int sheetW = Math.min(dp(320),
                (int) (getResources().getDisplayMetrics().widthPixels * 0.82));
        overlay.addView(sheet, new FrameLayout.LayoutParams(sheetW,
                ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START));

        boolean mz = AppState.isMz(this);
        if (mz) {
            int logoId = getResources().getIdentifier("logo_mz", "drawable",
                    getPackageName());
            if (logoId != 0) {
                ImageView logo = new ImageView(this);
                logo.setImageResource(logoId);
                LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(56), dp(56));
                llp.setMargins(0, 0, 0, dp(10));
                logo.setLayoutParams(llp);
                content.addView(logo);
            }
        }
        content.addView(label(mz ? "Mz Local Agent" : "AI Chat", 22, C_TEXT, true));
        content.addView(caption(mz ? "Cloud, local, agent, media — semua mode"
                : "Semua mode · cloud, local, agent, media"));
        drawerStatus = label("", 12, C_MUTED, false);
        drawerStatus.setBackground(roundedStroke(C_SURFACE, 12, C_BORDER));
        drawerStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dslp.setMargins(0, dp(6), 0, dp(12));
        drawerStatus.setLayoutParams(dslp);
        content.addView(drawerStatus);

        content.addView(menuRow(LineIconView.EDIT, "Chat baru", () -> { closeDrawer(); startNewChat(); }));
        content.addView(menuRow(LineIconView.SLIDERS, "Provider", () -> {
            closeDrawer(); refreshProviderList(); showPanel(settingsPanel);
        }));
        content.addView(menuRow(LineIconView.CHIP, "Model Local", () -> {
            closeDrawer(); showPanel(localPanel); refreshSectionDefaults();
            refreshLocalStatus(); refreshDownloadUi(); ensureTts();
        }));
        content.addView(menuRow(LineIconView.AGENT, "Agent Siaga", () -> {
            closeDrawer(); showPanel(agentPanel); refreshAgentUi();
        }));
        content.addView(menuRow(LineIconView.WAVE, "Mode Suara", () -> {
            closeDrawer(); showPanel(voicePanel); ensureTts();
        }));
        content.addView(menuRow(LineIconView.INFO, "Ingatan Agent", () -> {
            closeDrawer(); refreshMemoryList(); showPanel(memoryPanel);
        }));
        content.addView(menuRow(LineIconView.AGENT, "Pengingat Agent", () -> {
            closeDrawer(); refreshReminderList(); showPanel(reminderPanel);
        }));
        content.addView(menuRow(LineIconView.FILE, "Agent File", () -> {
            closeDrawer(); showPanel(agentFilePanel);
        }));
        content.addView(menuRow(LineIconView.IMAGE, "Galeri", () -> {
            closeDrawer(); showGalleryDialog();
        }));
        content.addView(menuRow(LineIconView.FILE, "Backup", () -> {
            closeDrawer(); showPanel(backupPanel); refreshBackupSummary();
        }));

        content.addView(menuRow(LineIconView.INFO, "Credit", () -> {
            closeDrawer(); showPanel(creditPanel);
        }));

        content.addView(hairline());
        TextView convTitle = label("Percakapan", 13, C_MUTED, true);
        convTitle.setPadding(dp(6), dp(4), 0, dp(6));
        content.addView(convTitle);
        drawerSearch = field("Cari percakapan", false, false);
        drawerSearch.setSingleLine(true);
        LinearLayout.LayoutParams searchLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        searchLp.setMargins(0, 0, 0, dp(4));
        drawerSearch.setLayoutParams(searchLp);
        drawerSearch.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) {
                refreshConversationList();
            }
            @Override public void afterTextChanged(Editable e) {}
        });
        content.addView(drawerSearch);
        drawerConvBox = new LinearLayout(this);
        drawerConvBox.setOrientation(LinearLayout.VERTICAL);
        content.addView(drawerConvBox);
        content.addView(caption((mz ? "Mz Local Agent v" : "AI Chat Semua Mode v") + appVersion()));
        applyKeyboardScrollPadding(overlay, content, dp(16));
        return overlay;
    }

    private View menuRow(int iconType, String text, Runnable action) {
        LinearLayout r = row();
        r.setPadding(dp(6), dp(4), dp(6), dp(4));
        r.setMinimumHeight(dp(56));
        r.setBackground(rounded(Color.TRANSPARENT, 16));
        LineIconView ic = new LineIconView(this, iconType, C_MUTED);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        icLp.setMargins(dp(6), 0, 0, 0);
        ic.setLayoutParams(icLp);
        r.addView(ic);
        TextView t = label(text, 15, C_TEXT, false);
        t.setPadding(dp(14), 0, 0, 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(t);
        LineIconView chev = new LineIconView(this, LineIconView.CHEVRON, C_MUTED);
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
        r.addView(chev);
        r.setOnClickListener(v -> action.run());
        return r;
    }

    private void openDrawer() {
        drawerOverlay.requestApplyInsets();
        refreshDrawerStatus();
        refreshConversationList();
        drawerOverlay.setTranslationX(-dp(40));
        fadeIn(drawerOverlay);
        drawerOverlay.animate().translationX(0).setDuration(200).start();
    }

    private void closeDrawer() {
        fadeOut(drawerOverlay);
    }

    private void refreshDrawerStatus() {
        if (drawerStatus == null) return;
        StringBuilder sb = new StringBuilder();
        ProviderStore.Provider ap = activeProvider();
        sb.append(currentMode == 1 ? "Local Offline"
                : ap == null ? "Belum ada provider" : ap.name);
        String model = currentMode == 1
                ? (currentModelFile().exists() ? currentModelFile().getName() : "model belum ada")
                : (ap == null ? "" : ap.model);
        if (!model.isEmpty()) sb.append("\n").append(model);
        String dl = prefs.getString("dl_state", "idle");
        if ("downloading".equals(dl) || "waiting_wifi".equals(dl)) {
            sb.append("\nDownload model berjalan di background");
        }
        if (prefs.getBoolean("agent_enabled", false)) {
            sb.append("\nAgent Siaga aktif")
                    .append(AgentService.running ? " · sedang mikir…" : "");
        }
        if (MediaService.hasActiveJob(this)) {
            sb.append("\nJob video berjalan di background");
        }
        drawerStatus.setText(I18n.tr(this, sb.toString()));
    }

    // ---- Menu lampiran melayang (Kamera/Foto/Video/File) ----
    private View buildAttachMenu() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.TRANSPARENT);
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> hideAttachMenu());
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setBackground(roundedStroke(C_SURFACE2, 16, C_BORDER));
        menu.setPadding(dp(8), dp(8), dp(8), dp(8));
        menu.setClickable(true);
        menu.setElevation(dp(4));
        FrameLayout.LayoutParams mlp = new FrameLayout.LayoutParams(dp(224),
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        mlp.setMargins(dp(14), 0, 0, dp(92));
        overlay.addView(menu, mlp);

        menu.addView(attachRowItem(LineIconView.CAMERA, "Kamera", () -> { hideAttachMenu(); takePhoto(); }));
        menu.addView(attachRowItem(LineIconView.IMAGE, "Foto", () -> { hideAttachMenu(); pickAttachImage(); }));
        menu.addView(attachRowItem(LineIconView.VIDEO, "Video", () -> { hideAttachMenu(); pickAttachVideo(); }));
        menu.addView(attachRowItem(LineIconView.FILE, "File", () -> { hideAttachMenu(); pickAttachFile(); }));
        return overlay;
    }

    private View attachRowItem(int iconType, String text, Runnable action) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(52));
        r.setPadding(dp(10), dp(4), dp(10), dp(4));
        LineIconView ic = new LineIconView(this, iconType, C_TEXT);
        LinearLayout.LayoutParams icLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        icLp.setMargins(dp(6), 0, 0, 0);
        ic.setLayoutParams(icLp);
        r.addView(ic);
        TextView t = label(text, 15, C_TEXT, false);
        t.setPadding(dp(10), 0, 0, 0);
        r.addView(t);
        r.setOnClickListener(v -> action.run());
        return r;
    }

    private void toggleAttachMenu() {
        if (attachMenuOverlay.getVisibility() == View.VISIBLE) {
            hideAttachMenu();
        } else {
            attachMenuOverlay.setScaleX(0.92f);
            attachMenuOverlay.setScaleY(0.92f);
            attachMenuOverlay.setPivotX(dp(40));
            attachMenuOverlay.setPivotY(getResources().getDisplayMetrics().heightPixels);
            fadeIn(attachMenuOverlay);
            attachMenuOverlay.animate().scaleX(1f).scaleY(1f).setDuration(170).start();
        }
    }

    private void hideAttachMenu() {
        if (attachMenuOverlay != null) fadeOut(attachMenuOverlay);
    }

    // ---- Ganti mode/provider cepat dari chip ----
    /**
     * Pemilih mode: daftar provider user (ketuk = provider aktif +
     * mode Cloud/LAN, memakai Base URL/key/model provider itu) dan
     * grup Local Offline berisi semua model GGUF terdownload/terimpor.
     */
    private void showModePicker() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final CustomDialog[] holder = new CustomDialog[1];

        box.addView(modePickerSection("Provider"));
        boolean anyChatProvider = false;
        for (ProviderStore.Provider prov : providers) {
            if (prov.can("Chat")) anyChatProvider = true;
        }
        if (!anyChatProvider) {
            box.addView(modePickerRow("Belum ada provider", "Ketuk untuk menambah",
                    false, () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        refreshProviderList();
                        showPanel(settingsPanel);
                    }));
        } else {
            for (ProviderStore.Provider prov : providers) {
                if (!prov.can("Chat")) continue;
                boolean selected = currentMode == 0
                        && prov.id.equals(activeProviderId);
                box.addView(modePickerRow(prov.name,
                        prov.model.isEmpty() ? prov.base : prov.model,
                        selected, () -> {
                            if (holder[0] != null) holder[0].dismiss();
                            setActiveProvider(prov.id);
                            setMode(0);
                        }));
            }
            box.addView(modePickerRow("Kelola provider", "", false, () -> {
                if (holder[0] != null) holder[0].dismiss();
                refreshProviderList();
                showPanel(settingsPanel);
            }));
        }

        box.addView(modePickerSection("Local Offline"));
        List<AppState.LocalModel> models = AppState.downloadedLocalModels(modelsDir());
        String activeFile = prefs.getString("local_model", AppState.MODEL_FILE);
        if (models.isEmpty()) {
            box.addView(modePickerRow(
                    "Belum ada model local",
                    "Ketuk untuk download di Model Local", false, () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        showPanel(localPanel);
                        refreshSectionDefaults();
                        refreshLocalStatus();
                        refreshDownloadUi();
                    }));
        } else {
            for (AppState.LocalModel lm : models) {
                boolean selected = currentMode == 1 && lm.file.equals(activeFile);
                String sub = humanSize(lm.size) + (lm.catalog != null
                        ? " · " + lm.catalog.badge : " · Impor");
                box.addView(modePickerRow(lm.name, sub, selected, () -> {
                    if (AgentService.running && !lm.file.equals(activeFile)) {
                        Toast.makeText(this,
                                "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    if (holder[0] != null) holder[0].dismiss();
                    if (!lm.file.equals(activeFile)
                            && LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
                        unloadLocalAsync();
                    }
                    prefs.edit().putString("local_model", lm.file).apply();
                    setMode(1);
                    refreshCatalogUi();
                }));
            }
        }

        holder[0] = dialog()
                .setTitle("Pilih mode")
                .setView(box)
                .setNegativeButton("Batal", null)
                .show();
    }

    private TextView modePickerSection(String text) {
        TextView t = label(text, 12, C_MUTED, true);
        t.setPadding(dp(2), dp(14), 0, dp(2));
        return t;
    }

    private View modePickerRow(String title, String subtitle, boolean selected,
                               Runnable onClick) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(52));
        r.setPadding(dp(4), dp(6), dp(4), dp(6));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView t = label(title, 15, C_TEXT, false);
        texts.addView(t);
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView s = label(subtitle, 12, C_MUTED, false);
            s.setPadding(0, dp(2), 0, 0);
            texts.addView(s);
        }
        r.addView(texts);
        TextView dot = label(selected ? "\u25CF" : "\u25CB", 13,
                selected ? C_ACCENT : C_MUTED, false);
        dot.setPadding(dp(10), 0, 0, 0);
        r.addView(dot);
        r.setOnClickListener(v -> onClick.run());
        return r;
    }

    /**
     * Baris pemilih yang tidak bisa dipilih (model mesin belum bisa
     * jalan): redup, tanpa titik pilihan, ketuk hanya penjelasan.
     */
    private View modePickerRowDisabled(String title, String subtitle,
                                       String explanation) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(52));
        r.setPadding(dp(4), dp(6), dp(4), dp(6));
        r.setAlpha(0.45f);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(label(title, 15, C_TEXT, false));
        if (subtitle != null && !subtitle.isEmpty()) {
            TextView sub = label(subtitle, 12, C_MUTED, false);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
        }
        r.addView(texts);
        r.setOnClickListener(v -> Toast.makeText(this,
                I18n.tr(this, explanation), Toast.LENGTH_LONG).show());
        return r;
    }

    private void setMode(int mode) {
        currentMode = mode;
        prefs.edit().putInt("mode", mode).apply();
        updateStatusForMode();
        refreshProviderList();
        if (mode == 1) refreshLocalStatus();
        ProviderStore.Provider ap = activeProvider();
        Toast.makeText(this, mode == 1
                ? "Local Offline"
                : ap == null ? "Belum ada provider" : ap.name,
                Toast.LENGTH_SHORT).show();
    }

    /** Provider aktif Chat: selalu yang mampu Chat. */
    private ProviderStore.Provider activeProvider() {
        ProviderStore.Provider p = ProviderStore.find(providers, activeProviderId);
        if (p != null && p.can("Chat")) return p;
        for (ProviderStore.Provider prov : providers) {
            if (prov.can("Chat")) return prov;
        }
        return null;
    }

    private ProviderStore.Provider firstCapableProvider(String category) {
        for (ProviderStore.Provider prov : providers) {
            if (prov.can(category)) return prov;
        }
        return null;
    }

    /**
     * Provider cloud terpilih untuk kategori ini. Pilihan tersimpan
     * yang providernya hilang/tidak mampu kategori ini tidak dipakai;
     * fallback-nya provider mampu pertama (atau aktif bila mampu).
     */
    private ProviderStore.Provider categoryProvider(String category) {
        String source = categorySource(category);
        if (source.startsWith("cloud:") && source.length() > 6
                && !"fal".equals(source.substring(6))) {
            ProviderStore.Provider p = ProviderStore.find(
                    providers, source.substring(6));
            if (p != null && p.can(category)) return p;
            return null;
        }
        if ("Chat".equals(category)) return activeProvider();
        ProviderStore.Provider ap = activeProvider();
        if (ap != null && ap.can(category)
                && !prefs.contains(CategoryLogic.categorySourceKey(category))) {
            return ap;
        }
        return firstCapableProvider(category);
    }

    private boolean providerKeyEmpty(ProviderStore.Provider p) {
        return p != null && p.needsKey()
                && ProviderStore.key(this, p).isEmpty();
    }

    /** Subtitle jujur provider di pemilih: model + status key/kuota. */
    private String providerSubtitle(ProviderStore.Provider p, String category) {
        String model = p.modelFor(category);
        StringBuilder sb = new StringBuilder();
        if (!model.isEmpty()) sb.append(model);
        if (providerKeyEmpty(p)) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append("API key belum diisi, ketuk untuk isi");
        } else {
            String quota = ProviderCatalog.quotaNote(p.kind);
            if (!quota.isEmpty()) {
                if (sb.length() > 0) sb.append(" · ");
                int dot = quota.indexOf(". ");
                sb.append(dot > 0 ? quota.substring(0, dot + 1) : quota);
            }
        }
        return sb.toString();
    }

    /** Buang pilihan cloud kategori yang providernya hilang/tidak mampu. */
    private void sanitizeCategoryCloudSources() {
        SharedPreferences.Editor e = prefs.edit();
        boolean changed = false;
        String[] cats = {"Chat", AppState.CAT_TTS, AppState.CAT_T2V,
                AppState.CAT_T2I, AppState.CAT_I2I, AppState.CAT_I2T,
                AppState.CAT_V2T};
        for (String cat : cats) {
            String key = CategoryLogic.categorySourceKey(cat);
            String source = prefs.getString(key, "");
            if (!source.startsWith("cloud:") || source.length() <= 6) continue;
            String id = source.substring(6);
            if ("fal".equals(id)) {
                ProviderStore.Provider fal =
                        ProviderStore.findByKind(providers, "fal");
                if (fal != null) {
                    e.putString(key, "cloud:" + fal.id);
                    changed = true;
                }
                continue;
            }
            ProviderStore.Provider p = ProviderStore.find(providers, id);
            if (p == null || !p.can(cat)) {
                if (AppState.CAT_TTS.equals(cat)) {
                    e.putString(key, "local:device");
                } else {
                    e.remove(key);
                }
                changed = true;
            }
        }
        if (changed) e.apply();
    }

    private void setActiveProvider(String id) {
        ProviderStore.Provider p = ProviderStore.find(providers, id);
        if (p != null && !p.can("Chat")) return;
        activeProviderId = id;
        ProviderStore.save(this, providers, activeProviderId);
        if (currentMode == 0) syncChatCategorySource();
        updateStatusForMode();
        refreshProviderList();
        refreshCategoryUi();
    }

    @Override
    public void onBackPressed() {
        if (categorySheetOverlay != null
                && categorySheetOverlay.getVisibility() == View.VISIBLE) {
            hideCategoryPicker();
        } else if (attachMenuOverlay != null
                && attachMenuOverlay.getVisibility() == View.VISIBLE) {
            hideAttachMenu();
        } else if (drawerOverlay != null
                && drawerOverlay.getVisibility() == View.VISIBLE) {
            closeDrawer();
        } else if (anyPanelVisible()) {
            hidePanels();
        } else {
            super.onBackPressed();
        }
    }

    private ScrollView panelScroll(LinearLayout content) {
        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.setClipToPadding(false);
        // Padding bawah lega + mengikuti inset keyboard agar field
        // terakhir bisa di-scroll sampai di atas keyboard.
        content.setPadding(dp(16), dp(4), dp(16), dp(56));
        sv.addView(content);
        applyKeyboardScrollPadding(sv, content, dp(56));
        return sv;
    }


    /** Versi aplikasi dinamis dari package (mis. "0.9"). */
    private String appVersion() {
        try {
            String v = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            return v != null ? v : "?";
        } catch (Exception e) {
            return "?";
        }
    }

    private void openLink(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Exception e) {
            Toast.makeText(this, I18n.tr(this, "Tidak ada browser untuk membuka tautan."),
                    Toast.LENGTH_SHORT).show();
        }
    }

    /** Baris kredit: nama teknologi/sumber + keterangan singkat. */
    private void creditRow(LinearLayout parent, String name, String desc) {
        TextView n = label(name, 14, C_TEXT, true);
        n.setPadding(0, dp(10), 0, 0);
        parent.addView(n);
        parent.addView(caption(desc));
    }

    private Button creditLink(String text, String url) {
        Button b = button(text, C_SURFACE2, C_ACCENT);
        b.setOnClickListener(v -> openLink(url));
        return fullWidth(b);
    }

    /** Baris tautan Credit (v0.10): nama platform + handle, ketuk membuka browser. */
    private void creditLinkRow(LinearLayout parent, String platform, String handle, String url) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(52));
        row.setPadding(0, dp(6), 0, dp(6));
        row.setClickable(true);
        row.setFocusable(true);
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(label(platform, 14, C_TEXT, true));
        TextView h = label(handle, 12, C_MUTED, false);
        h.setPadding(0, dp(1), 0, 0);
        texts.addView(h);
        row.addView(texts);
        LineIconView chevron = new LineIconView(this, LineIconView.CHEVRON, C_MUTED);
        chevron.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
        row.addView(chevron);
        row.setOnClickListener(v -> openLink(url));
        parent.addView(row);
    }

    /** Panel Credit (v0.10): pembuat, dukung kreator, media sosial, teknologi, sumber model. */

    // ================= fitur v1.9.0 =================
    private View voicePanel, memoryPanel, reminderPanel, agentFilePanel;
    private TextView voiceStatus, voiceTranscript;
    private CheckBox voiceSpeakCheck, voiceLoopCheck;
    private android.speech.SpeechRecognizer speechRecognizer;
    private boolean voiceListening = false;
    private boolean voiceConversationActive = false;
    private String voiceLastAnswerUtteranceId;
    private LinearLayout memoryListBox;
    private EditText memoryInput;
    private CheckBox memoryEnabledCheck;
    private LinearLayout reminderListBox;
    private EditText reminderInput, reminderPromptInput;
    private TextView reminderWhenLabel;
    private long reminderTriggerAt = 0;
    private int reminderRepeat = 0; // 0 sekali, 1 harian, 2 mingguan
    private Button[] reminderRepeatBtns;
    private EditText agentFileNameField, agentFileInstructionField;

    private View buildVoicePanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Mode Suara"));
        c.addView(caption("Ngobrol langsung: bicara, suara jadi teks, "
                + "agent menjawab teks dan suara Bahasa Indonesia. "
                + "Jawaban mengikuti mode aktif (cloud/local). "
                + "Transkrip memakai pengenal suara perangkat; "
                + "sebagian HP memprosesnya lewat layanan sistem."));
        LinearLayout card = card();
        c.addView(card);
        voiceStatus = label("Tekan Bicara lalu ucapkan pesanmu.", 14, C_TEXT, false);
        card.addView(voiceStatus);
        voiceTranscript = label("", 16, C_TEXT, true);
        voiceTranscript.setPadding(0, dp(10), 0, dp(10));
        card.addView(voiceTranscript);
        voiceSpeakCheck = checkBox("Jawaban dibacakan suara");
        voiceSpeakCheck.setChecked(prefs.getBoolean("voice_speak", true));
        voiceSpeakCheck.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("voice_speak", checked).apply());
        card.addView(voiceSpeakCheck);
        voiceLoopCheck = checkBox("Lanjut ngobrol otomatis setelah jawaban");
        voiceLoopCheck.setChecked(prefs.getBoolean("voice_loop", true));
        voiceLoopCheck.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("voice_loop", checked).apply());
        card.addView(voiceLoopCheck);
        Button talk = button("Bicara", C_ACCENT, Color.WHITE);
        talk.setOnClickListener(v -> startVoiceListening());
        card.addView(fullWidth(talk));
        Button stop = button("Berhenti", C_SURFACE2, C_TEXT);
        stop.setOnClickListener(v -> stopVoiceConversation());
        card.addView(fullWidth(stop));
        return panelScroll(c);
    }

    private void startVoiceListening() {
        voiceConversationActive = true;
        ensureTts();
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{
                    Manifest.permission.RECORD_AUDIO}, 1901);
            if (voiceStatus != null) voiceStatus.setText(
                    "Izinkan mikrofon dulu agar mode suara bisa mendengarkan.");
            return;
        }
        if (!android.speech.SpeechRecognizer.isRecognitionAvailable(this)) {
            if (voiceStatus != null) voiceStatus.setText(
                    "Pengenal suara tidak tersedia di HP ini. "
                            + "Cek aplikasi/layanan pengenal suara sistem.");
            return;
        }
        stopTts();
        if (speechRecognizer == null) {
            speechRecognizer = android.speech.SpeechRecognizer
                    .createSpeechRecognizer(this);
            speechRecognizer.setRecognitionListener(
                    new android.speech.RecognitionListener() {
                        @Override public void onReadyForSpeech(android.os.Bundle p) {
                            voiceListening = true;
                            if (voiceStatus != null) voiceStatus.setText(
                                    "Mendengarkan… bicara sekarang.");
                        }
                        @Override public void onBeginningOfSpeech() {}
                        @Override public void onRmsChanged(float rms) {}
                        @Override public void onBufferReceived(byte[] b) {}
                        @Override public void onEndOfSpeech() {
                            voiceListening = false;
                            if (voiceStatus != null) voiceStatus.setText(
                                    "Memproses suara…");
                        }
                        @Override public void onError(int error) {
                            voiceListening = false;
                            if (voiceStatus != null) voiceStatus.setText(
                                    "Suara tidak tertangkap (kode " + error
                                            + "). Tekan Bicara untuk coba lagi.");
                        }
                        @Override public void onResults(android.os.Bundle results) {
                            voiceListening = false;
                            java.util.ArrayList<String> texts = results
                                    .getStringArrayList(android.speech
                                            .SpeechRecognizer.RESULTS_RECOGNITION);
                            String text = texts == null || texts.isEmpty()
                                    ? "" : texts.get(0).trim();
                            onVoiceTranscript(text);
                        }
                        @Override public void onPartialResults(android.os.Bundle p) {
                            java.util.ArrayList<String> texts = p
                                    .getStringArrayList(android.speech
                                            .SpeechRecognizer.RESULTS_RECOGNITION);
                            if (texts != null && !texts.isEmpty()
                                    && voiceTranscript != null) {
                                voiceTranscript.setText(texts.get(0));
                            }
                        }
                        @Override public void onEvent(int type, android.os.Bundle p) {}
                    });
        }
        Intent intent = new Intent(android.speech.RecognizerIntent
                .ACTION_RECOGNIZE_SPEECH);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "id-ID");
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
        intent.putExtra(android.speech.RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        try {
            speechRecognizer.startListening(intent);
        } catch (Exception e) {
            if (voiceStatus != null) voiceStatus.setText(
                    "Gagal mulai mendengarkan: " + e.getMessage());
        }
    }

    private void onVoiceTranscript(String text) {
        if (voiceTranscript != null) voiceTranscript.setText(text);
        if (text.isEmpty()) {
            if (voiceStatus != null) voiceStatus.setText(
                    "Tidak ada kata tertangkap. Tekan Bicara lagi.");
            return;
        }
        if (voiceStatus != null) voiceStatus.setText("Agent menjawab…");
        setComposerCategory(CategoryLogic.CHAT, false);
        input.setText(text);
        hidePanels();
        sendMessage();
    }

    private void stopVoiceConversation() {
        voiceConversationActive = false;
        voiceListening = false;
        if (speechRecognizer != null) {
            try { speechRecognizer.stopListening(); } catch (Exception ignored) {}
            try { speechRecognizer.cancel(); } catch (Exception ignored) {}
        }
        stopTts();
        if (generating) stopGenerating();
        if (voiceStatus != null) voiceStatus.setText("Mode suara berhenti.");
    }

    /** Bacakan jawaban akhir mode suara; lanjut dengar bila loop aktif. */
    private void speakVoiceAnswer(String answer) {
        if (!voiceConversationActive || answer == null
                || answer.trim().isEmpty()) return;
        if (voiceSpeakCheck != null && !voiceSpeakCheck.isChecked()) {
            maybeContinueVoiceLoop();
            return;
        }
        String text = CategoryLogic.cleanForSpeech(answer);
        if (text.isEmpty()) return;
        ensureTts();
        if (!ttsReady || tts == null) {
            pollHandler.postDelayed(() -> speakVoiceAnswer(answer), 700);
            return;
        }
        try {
            tts.setLanguage(new Locale("id", "ID"));
            tts.setSpeechRate(CategoryLogic.percentToRate(
                    prefs.getInt("tts_rate", 100)));
            tts.setPitch(CategoryLogic.percentToRate(
                    prefs.getInt("tts_pitch", 100)));
        } catch (Exception ignored) {}
        List<String> chunks = CategoryLogic.speechChunks(text, 3200);
        String baseId = "mz-voice-" + (++ttsSeq);
        voiceLastAnswerUtteranceId = baseId + "-" + (chunks.size() - 1);
        for (int i = 0; i < chunks.size(); i++) {
            tts.speak(chunks.get(i),
                    i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD,
                    null, baseId + "-" + i);
        }
    }

    private void maybeContinueVoiceLoop() {
        if (voiceConversationActive && voiceLoopCheck != null
                && voiceLoopCheck.isChecked() && !generating) {
            pollHandler.postDelayed(() -> {
                if (voiceConversationActive && !generating) {
                    showPanel(voicePanel);
                    startVoiceListening();
                }
            }, 450);
        }
    }

    private View buildMemoryPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Ingatan Agent"));
        c.addView(caption("Ingatan jangka panjang antar percakapan, "
                + "tersimpan lokal di HP dan ikut backup tanpa API key. "
                + "Kamu bisa melihat, mengedit, dan menghapusnya kapan saja. "
                + "Di chat juga bisa tulis: ingat: nama saya …"));
        memoryEnabledCheck = checkBox("Pakai ingatan di jawaban agent");
        memoryEnabledCheck.setChecked(MemoryStore.isEnabled(this));
        memoryEnabledCheck.setOnCheckedChangeListener((b, checked) ->
                MemoryStore.setEnabled(this, checked));
        c.addView(memoryEnabledCheck);
        LinearLayout add = card();
        c.addView(add);
        memoryInput = field("Tulis ingatan baru…", false, true);
        add.addView(memoryInput);
        Button addBtn = button("Simpan ingatan", C_ACCENT, Color.WHITE);
        addBtn.setOnClickListener(v -> {
            String text = memoryInput.getText().toString().trim();
            if (text.isEmpty()) return;
            MemoryStore.add(this, text);
            memoryInput.setText("");
            refreshMemoryList();
        });
        add.addView(fullWidth(addBtn));
        c.addView(sectionTitle("Ingatan tersimpan"));
        memoryListBox = new LinearLayout(this);
        memoryListBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(memoryListBox);
        refreshMemoryList();
        return panelScroll(c);
    }

    private void refreshMemoryList() {
        if (memoryListBox == null) return;
        try { refreshMemoryListInner(); } catch (Throwable ignored) {}
    }

    private void refreshMemoryListInner() {
        memoryListBox.removeAllViews();
        List<MemoryStore.Entry> entries = MemoryStore.load(this);
        if (entries.isEmpty()) {
            memoryListBox.addView(caption("Belum ada ingatan."));
            return;
        }
        for (MemoryStore.Entry e : entries) {
            LinearLayout card = card();
            card.addView(label(e.text, 14, C_TEXT, false));
            LinearLayout row = row();
            Button edit = button("Edit", C_SURFACE2, C_TEXT);
            edit.setOnClickListener(v -> {
                EditText field = field("Ingatan", false, true);
                field.setText(e.text);
                field.setSelection(field.getText().length());
                dialog().setTitle("Edit ingatan").setView(field)
                        .setPositiveButton("Simpan", (d, w) -> {
                            MemoryStore.update(this, e.id,
                                    field.getText().toString().trim());
                            refreshMemoryList();
                        })
                        .setNegativeButton("Batal", null).show();
            });
            row.addView(edit);
            Button del = button("Hapus", C_DANGER_BG, C_DANGER);
            del.setOnClickListener(v -> {
                MemoryStore.delete(this, e.id);
                refreshMemoryList();
            });
            row.addView(del);
            card.addView(row);
            memoryListBox.addView(card);
        }
    }

    private String systemWithMemory() {
        String system = systemField == null ? ""
                : systemField.getText().toString().trim();
        String memory = MemoryStore.promptBlock(this);
        if (memory == null || memory.trim().isEmpty()) return system;
        return system.isEmpty() ? memory : system + "\n\n" + memory;
    }

    private View buildReminderPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Pengingat Agent"));
        c.addView(caption("Agent mengingatkan di jam tertentu lewat "
                + "notifikasi. Isi perintah agent bila ingin perintah itu "
                + "langsung dijalankan saat notifikasi diketuk; agent "
                + "tidak menjalankan perintah diam-diam di background."));
        Intent exactIntent = ReminderStore.exactAlarmSettingsIntent(this);
        if (exactIntent != null) {
            Button exact = button("Izinkan alarm tepat waktu",
                    C_SURFACE2, C_TEXT);
            exact.setOnClickListener(v -> {
                try { startActivity(exactIntent); }
                catch (Exception e) {
                    Toast.makeText(this,
                            "Pengaturan alarm tidak bisa dibuka di HP ini.",
                            Toast.LENGTH_LONG).show();
                }
            });
            c.addView(fullWidth(exact));
            c.addView(caption("Tanpa izin ini pengingat tetap dipasang, "
                    + "tetapi Android bisa menggeser waktunya."));
        }
        LinearLayout card = card();
        c.addView(card);
        reminderInput = field("Judul pengingat…", false, false);
        card.addView(reminderInput);
        reminderPromptInput = field("Perintah untuk agent (opsional)…",
                false, true);
        card.addView(reminderPromptInput);
        reminderWhenLabel = label("Waktu belum dipilih", 14, C_TEXT, false);
        card.addView(reminderWhenLabel);
        Button pick = button("Pilih tanggal & jam", C_SURFACE2, C_TEXT);
        pick.setOnClickListener(v -> pickReminderDateTime());
        card.addView(fullWidth(pick));
        reminderRepeatBtns = new Button[3];
        card.addView(segmented(new String[]{"Sekali", "Harian", "Mingguan"},
                reminderRepeat, pos -> reminderRepeat = pos,
                reminderRepeatBtns));
        Button save = button("Simpan pengingat", C_ACCENT, Color.WHITE);
        save.setOnClickListener(v -> {
            String title = reminderInput.getText().toString().trim();
            if (title.isEmpty() || reminderTriggerAt <= System.currentTimeMillis()) {
                Toast.makeText(this, "Isi judul dan pilih waktu di masa depan.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            requestNotificationPermission();
            ReminderStore.add(this, title,
                    reminderPromptInput.getText().toString().trim(),
                    reminderTriggerAt, reminderRepeat);
            reminderInput.setText("");
            reminderPromptInput.setText("");
            refreshReminderList();
            Toast.makeText(this, "Pengingat tersimpan.", Toast.LENGTH_SHORT).show();
        });
        card.addView(fullWidth(save));
        c.addView(sectionTitle("Pengingat aktif"));
        reminderListBox = new LinearLayout(this);
        reminderListBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(reminderListBox);
        refreshReminderList();
        return panelScroll(c);
    }

    private void pickReminderDateTime() {
        java.util.Calendar cal = java.util.Calendar.getInstance();
        if (reminderTriggerAt > 0) cal.setTimeInMillis(reminderTriggerAt);
        new android.app.DatePickerDialog(this, (view, year, month, day) -> {
            new android.app.TimePickerDialog(this, (v2, hour, minute) -> {
                java.util.Calendar when = java.util.Calendar.getInstance();
                when.set(year, month, day, hour, minute, 0);
                when.set(java.util.Calendar.MILLISECOND, 0);
                reminderTriggerAt = when.getTimeInMillis();
                reminderWhenLabel.setText(new SimpleDateFormat(
                        "EEEE, d MMMM yyyy HH:mm", new Locale("id", "ID"))
                        .format(new Date(reminderTriggerAt)));
            }, cal.get(java.util.Calendar.HOUR_OF_DAY),
                    cal.get(java.util.Calendar.MINUTE), true).show();
        }, cal.get(java.util.Calendar.YEAR),
                cal.get(java.util.Calendar.MONTH),
                cal.get(java.util.Calendar.DAY_OF_MONTH)).show();
    }

    private void refreshReminderList() {
        if (reminderListBox == null) return;
        try { refreshReminderListInner(); } catch (Throwable ignored) {}
    }

    private void refreshReminderListInner() {
        reminderListBox.removeAllViews();
        List<ReminderStore.Entry> entries = ReminderStore.load(this);
        if (entries.isEmpty()) {
            reminderListBox.addView(caption("Belum ada pengingat."));
            return;
        }
        for (ReminderStore.Entry e : entries) {
            LinearLayout card = card();
            card.addView(label(e.title, 15, C_TEXT, true));
            String when = new SimpleDateFormat("d MMM yyyy HH:mm",
                    new Locale("id", "ID")).format(new Date(e.triggerAt));
            String repeat = e.repeat == 1 ? " · harian"
                    : e.repeat == 2 ? " · mingguan" : " · sekali";
            card.addView(caption(when + repeat
                    + (e.prompt == null || e.prompt.isEmpty() ? ""
                            : "\nAgent: " + e.prompt)));
            Button del = button("Hapus", C_DANGER_BG, C_DANGER);
            del.setOnClickListener(v -> {
                ReminderStore.delete(this, e.id);
                refreshReminderList();
            });
            card.addView(fullWidth(del));
            reminderListBox.addView(card);
        }
    }

    /**
     * Ketuk notifikasi pengingat: perintah agent (bila ada) langsung
     * dijalankan di kategori Chat dengan mode cloud/local aktif.
     * Pengingat sekali sudah nonaktif setelah berbunyi, jadi lookup
     * memakai store penuh, bukan daftar aktif saja.
     */
    private boolean handleReminderIntent(Intent intent) {
        if (intent == null) return false;
        String id = intent.getStringExtra("open_reminder_id");
        if (id == null || id.isEmpty()) return false;
        intent.removeExtra("open_reminder_id");
        ReminderStore.Entry entry;
        try {
            entry = new ReminderStore(this).get(id);
        } catch (Exception e) {
            return false;
        }
        if (entry == null) return false;
        String prompt = entry.prompt == null ? "" : entry.prompt.trim();
        if (prompt.isEmpty()) {
            refreshReminderList();
            if (reminderPanel != null) showPanel(reminderPanel);
            return true;
        }
        clearAttachment();
        setComposerCategory(CategoryLogic.CHAT, false);
        input.setText(prompt);
        hidePanels();
        Toast.makeText(this, "Menjalankan perintah pengingat: "
                + entry.title, Toast.LENGTH_SHORT).show();
        sendMessage();
        return true;
    }

    private View buildAgentFilePanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Agent File"));
        c.addView(caption("Agent membuat atau mengubah file dari chat. "
                + "Hasilnya selalu pratinjau dulu dan hanya ditulis "
                + "setelah kamu konfirmasi simpan."));
        LinearLayout card = card();
        c.addView(card);
        agentFileNameField = field("Nama file, mis. catatan.txt / web.html",
                false, false);
        card.addView(agentFileNameField);
        agentFileInstructionField = field(
                "Perintah, mis. buat halaman web portofolio…", false, true);
        card.addView(agentFileInstructionField);
        Button create = button("Buat file baru", C_ACCENT, Color.WHITE);
        create.setOnClickListener(v -> startAgentFile(false));
        card.addView(fullWidth(create));
        Button modify = button("Ubah file terlampir", C_SURFACE2, C_TEXT);
        modify.setOnClickListener(v -> startAgentFile(true));
        card.addView(fullWidth(modify));
        card.addView(caption("Untuk mengubah: lampirkan file dulu lewat "
                + "tombol + di composer, tulis perintahnya di sini, "
                + "lalu tekan Ubah file terlampir."));
        return panelScroll(c);
    }

    private void startAgentFile(boolean modify) {
        String instruction = agentFileInstructionField.getText()
                .toString().trim();
        if (instruction.isEmpty()) {
            Toast.makeText(this, "Tulis perintah file-nya dulu.",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (modify) {
            if (attachFileContent == null) {
                Toast.makeText(this, "Lampirkan file dulu lewat tombol +.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            String lower = attachFileName == null ? ""
                    : attachFileName.toLowerCase(Locale.ROOT);
            if (lower.endsWith(".pdf") || lower.endsWith(".docx")
                    || lower.endsWith(".doc")) {
                Toast.makeText(this, "PDF/Word bisa dibaca dan diringkas, "
                        + "tetapi belum bisa diubah langsung. Lampirkan "
                        + "file teks/kode untuk diubah agent.",
                        Toast.LENGTH_LONG).show();
                return;
            }
            attachEditCheck.setChecked(true);
        } else {
            String name = agentFileNameField.getText().toString().trim()
                    .replaceAll("[^A-Za-z0-9._-]", "_");
            if (name.isEmpty()) name = "file-baru.txt";
            clearAttachment();
            attachFileUri = null;
            attachFileName = name;
            attachFileContent = "";
            attachFileSize = 0;
            attachLabel.setText("File baru: " + name);
            attachThumb.setVisibility(View.GONE);
            attachEditCheck.setVisibility(View.VISIBLE);
            attachEditCheck.setChecked(true);
            attachRow.setVisibility(View.VISIBLE);
        }
        setComposerCategory(CategoryLogic.CHAT, false);
        input.setText(instruction);
        hidePanels();
        sendMessage();
    }

    private View buildBackupPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Backup"));
        c.addView(caption("Backup untuk pindah ke device lain atau install ulang. "
                + "Isinya percakapan, ingatan agent, pengaturan non-rahasia, "
                + "model yang sudah didownload, dan galeri media. API key "
                + "tidak ikut backup, jadi isi ulang setelah impor di device baru."));

        c.addView(sectionTitle("Isi backup saat ini"));
        LinearLayout sumCard = card();
        c.addView(sumCard);
        backupSummary = label("", 13, C_TEXT, false);
        backupSummary.setLineSpacing(0, 1.3f);
        sumCard.addView(backupSummary);

        c.addView(sectionTitle("Ekspor"));
        LinearLayout expCard = card();
        c.addView(expCard);
        expCard.addView(caption("Simpan satu file mz-local-agent-backup.zip. "
                + "Siapkan ruang kosong minimal sebesar perkiraan ukuran backup."));
        Button expBtn = button("Ekspor backup", C_ACCENT, Color.WHITE);
        expBtn.setOnClickListener(v -> confirmExportBackup());
        expCard.addView(fullWidth(expBtn));

        c.addView(sectionTitle("Impor"));
        LinearLayout impCard = card();
        c.addView(impCard);
        impCard.addView(caption("Pulihkan dari file backup Mz Local Agent di device "
                + "lain, atau backup aplikasi lama. Data yang ada akan ditimpa "
                + "setelah konfirmasi."));
        Button impBtn = button("Impor backup", C_SURFACE2, C_TEXT);
        impBtn.setOnClickListener(v -> confirmImportBackup());
        impCard.addView(fullWidth(impBtn));

        c.addView(sectionTitle("Pindah ke device lain"));
        LinearLayout steps = card();
        c.addView(steps);
        steps.addView(caption("1. Di device lama: Backup, lalu Ekspor backup.\n"
                + "2. Kirim file zip-nya ke device baru (kabel, Drive, Bluetooth, "
                + "atau cara lain).\n"
                + "3. Install Mz Local Agent di device baru.\n"
                + "4. Di device baru: Backup, lalu Impor backup, pilih file zip tadi.\n"
                + "5. Isi ulang API key di menu Provider "
                + "(dan key fal.ai bila dipakai)."));
        refreshBackupSummary();
        return panelScroll(c);
    }

    private void refreshBackupSummary() {
        if (backupSummary == null) return;
        List<File> models = downloadedModelFiles();
        List<File> media = mediaGalleryFiles();
        long modelBytes = 0;
        for (File f : models) modelBytes += f.length();
        long mediaBytes = 0;
        for (File f : media) mediaBytes += f.length();
        File convFile = new File(getFilesDir(), "conversations.json");
        long convBytes = convFile.exists() ? convFile.length() : 0;
        int convCount = ConversationStore.loadAll(this).size();
        long estimate = modelBytes + mediaBytes + convBytes + 64 * 1024;
        backupSummary.setText(I18n.tr(this,
                convCount + " percakapan\n"
                + models.size() + " model terdownload (" + humanSize(modelBytes) + ")\n"
                + media.size() + " file galeri (" + humanSize(mediaBytes) + ")\n"
                + "Perkiraan ukuran file backup: " + humanSize(estimate)));
    }

    private View buildCreditPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Credit"));

        LinearLayout head = card();
        c.addView(head);
        int logoId = getResources().getIdentifier("logo_mz", "drawable", getPackageName());
        if (logoId != 0) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(logoId);
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(dp(84), dp(84));
            llp.setMargins(0, dp(6), 0, dp(10));
            logo.setLayoutParams(llp);
            head.addView(logo);
        }
        head.addView(label("Mz Local Agent", 20, C_TEXT, true));
        head.addView(caption("Versi " + appVersion()));
        head.addView(label("Dibuat oleh Bima Aldyansyah bersama Muse (Meta AI)",
                15, C_TEXT, true));
        head.addView(caption("Kontributor: Bima Aldyansyah (pembuat/pemilik) dan "
                + "Muse (Meta AI) (kontributor/pengembang bersama)."));
        head.addView(caption("Aplikasi chat AI semua mode: cloud, local offline di HP, "
                + "agent siaga di background, dan media gambar/video."));

        c.addView(sectionTitle("Dukung Kreator"));
        LinearLayout support = card();
        c.addView(support);
        creditLinkRow(support, "Sociabuzz", "bimaldysh",
                "https://sociabuzz.com/bimaldysh");
        creditLinkRow(support, "Saweria", "BimaGigu",
                "https://saweria.co/BimaGigu");

        c.addView(sectionTitle("Media Sosial"));
        LinearLayout social = card();
        c.addView(social);
        creditLinkRow(social, "Facebook", "bima.aldyansyah",
                "https://www.facebook.com/bima.aldyansyah");
        creditLinkRow(social, "TikTok", "@bimasianakpintar",
                "https://www.tiktok.com/@bimasianakpintar");
        creditLinkRow(social, "Instagram", "bimaldysh",
                "https://www.instagram.com/bimaldysh");
        creditLinkRow(social, "GitHub", "bimz700",
                "https://github.com/bimz700");

        c.addView(sectionTitle("Teknologi"));
        LinearLayout tech = card();
        c.addView(tech);
        creditRow(tech, "llama.cpp",
                "Mesin local offline yang menjalankan model GGUF langsung di HP. Lisensi MIT.");
        tech.addView(creditLink("llama.cpp di GitHub", "https://github.com/ggml-org/llama.cpp"));
        creditRow(tech, "Hugging Face",
                "Tempat katalog model local diunduh. Ketuk untuk membuka situsnya.");
        tech.addView(creditLink("Hugging Face", "https://huggingface.co"));
        creditRow(tech, "OpenRouter",
                "Provider cloud untuk chat dan generate/edit gambar, memakai API key pengguna.");
        creditRow(tech, "fal.ai",
                "Provider cloud untuk generate video, memakai API key dan saldo pengguna.");
        creditRow(tech, "Ollama / LM Studio",
                "Server local di PC yang bisa dihubungi aplikasi lewat WiFi rumah (LAN).");

        c.addView(sectionTitle("Model local"));
        LinearLayout models = card();
        c.addView(models);
        models.addView(caption("Model-model di katalog dibuat oleh para pembuatnya dan "
                + "diunduh dari Hugging Face:"));
        creditRow(models, "Qwen — Alibaba", "Qwen2.5 dan Qwen3, termasuk varian abliterated.");
        creditRow(models, "Llama — Meta", "Llama 3.2, dan basis Dolphin 3.0 Llama 3.2/3.1.");
        creditRow(models, "Gemma — Google", "Gemma 3 1B it.");
        creditRow(models, "Phi — Microsoft", "Phi-4-mini-instruct.");
        creditRow(models, "DeepSeek", "DeepSeek-R1-Distill-Qwen 1.5B.");
        creditRow(models, "Dolphin — Cognitive Computations",
                "Dolphin 3.0 (basis Qwen2.5 dan Llama), grup Uncensored.");
        creditRow(models, "Abliterated — huihui-ai / mradermacher",
                "Qwen2.5 1.5B Abliterated, grup Uncensored.");
        creditRow(models, "Muse-Glimmer — 0bserverx",
                "Muse-Glimmer-30B-Heretic, grup Eksperimental.");

        c.addView(sectionTitle("Catatan"));
        LinearLayout note = card();
        c.addView(note);
        note.addView(caption("Model dan layanan pihak ketiga adalah milik pemiliknya "
                + "masing-masing dan tunduk pada lisensi serta ketentuan mereka. "
                + "API key dan saldo provider adalah milik pengguna sendiri; aplikasi "
                + "ini tidak menanam API key dan tidak menjual saldo."));
        note.addView(caption("Fitur backup (ekspor/impor percakapan, pengaturan, model, "
                + "dan galeri) adalah bagian tetap aplikasi ini."));

        TextView foot = caption("Mz Local Agent v" + appVersion() + " · " + getPackageName());
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(0, dp(16), 0, dp(8));
        c.addView(foot);
        return panelScroll(c);
    }

    // ================= menu Provider =================
    // Daftar provider sederhana: tambah (preset sekali klik / custom),
    // edit, hapus. Provider aktif dipilih dari chip mode di chat;
    // ketuk baris di sini juga mengaktifkannya. Teks seminimal mungkin.
    private boolean providerAdvancedOpen = false;
    private boolean providerMediaOpen = false;
    private LinearLayout providerMediaBox;
    private TextView providerMediaToggle;
    private LinearLayout providerAdvancedBox;
    private TextView providerAdvancedToggle;

    private View buildSettingsPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Provider"));
        providerListBox = new LinearLayout(this);
        providerListBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(providerListBox);
        Button addBtn = button("+ Tambah provider", C_ACCENT, Color.WHITE);
        addBtn.setOnClickListener(v -> showAddProvider());
        c.addView(fullWidth(addBtn));

        // Gambar & Video: pengaturan generate dari kategori composer.
        // Satu tempat untuk model gambar (tanpa field dobel).
        LinearLayout mediaCard = card();
        c.addView(mediaCard);
        LinearLayout mediaHeader = row();
        mediaHeader.setMinimumHeight(dp(52));
        TextView mediaTitle = label("Gambar & Video", 15, C_TEXT, true);
        mediaTitle.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        mediaHeader.addView(mediaTitle);
        providerMediaToggle = label("Tampilkan", 13, C_MUTED, false);
        mediaHeader.addView(providerMediaToggle);
        mediaHeader.setOnClickListener(v -> {
            providerMediaOpen = !providerMediaOpen;
            refreshProviderMedia();
        });
        mediaCard.addView(mediaHeader);
        providerMediaBox = new LinearLayout(this);
        providerMediaBox.setOrientation(LinearLayout.VERTICAL);
        providerMediaBox.setVisibility(View.GONE);
        mediaCard.addView(providerMediaBox);
        providerMediaBox.addView(caption(
                "Provider + model tiap kategori dipilih di pemilih model "
                + "kategori (Cloud/Local) dan diedit di daftar provider "
                + "di atas. Di sini hanya rasio, durasi, dan konfirmasi biaya."));
        // Field legacy tetap dibuat (tidak ditampilkan) untuk migrasi
        // pengaturan fal/OpenRouter lama ke daftar provider.
        mediaImageModelField = field(MediaApi.DEFAULT_IMAGE_MODEL, false, false);
        mediaImageModelField.setText(prefs.getString("media_image_model",
                MediaApi.DEFAULT_IMAGE_MODEL));
        falKeyField = field("key_id:key_secret", true, false);
        falKeyField.setText(CryptoStore.decrypt(prefs.getString("fal_apikey", "")));
        falEndpointField = field(MediaApi.DEFAULT_FAL_ENDPOINT, false, false);
        falEndpointField.setText(prefs.getString("media_fal_endpoint",
                MediaApi.DEFAULT_FAL_ENDPOINT));
        falExtraJsonField = field("", false, false);
        falExtraJsonField.setText(prefs.getString("media_fal_extra", ""));
        providerMediaBox.addView(fieldLabel("Rasio gambar"));
        mediaAspectSpinner = spinner(new String[]{"1:1", "16:9", "9:16", "4:3", "3:4"});
        setSpinnerValue(mediaAspectSpinner,
                prefs.getString("media_aspect", "1:1"));
        providerMediaBox.addView(mediaAspectSpinner);
        LinearLayout falRow = row();
        LinearLayout durCol = new LinearLayout(this);
        durCol.setOrientation(LinearLayout.VERTICAL);
        durCol.addView(fieldLabel("Durasi video (detik)"));
        falDurationSpinner = spinner(new String[]{"5", "10"});
        setSpinnerValue(falDurationSpinner,
                prefs.getString("media_fal_duration", "5"));
        durCol.addView(falDurationSpinner);
        falRow.addView(durCol);
        LinearLayout ratioCol = new LinearLayout(this);
        ratioCol.setOrientation(LinearLayout.VERTICAL);
        ratioCol.addView(fieldLabel("Rasio video"));
        falAspectSpinner = spinner(new String[]{"16:9", "9:16", "1:1"});
        setSpinnerValue(falAspectSpinner,
                prefs.getString("media_fal_aspect", "16:9"));
        ratioCol.addView(falAspectSpinner);
        falRow.addView(ratioCol);
        equalRow(falRow);
        providerMediaBox.addView(falRow);
        mediaCostCheck = checkBox("Konfirmasi biaya sebelum generate");
        mediaCostCheck.setChecked(prefs.getBoolean("media_cost_confirm", true));
        mediaCostCheck.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("media_cost_confirm", checked).apply());
        providerMediaBox.addView(mediaCostCheck);
        Button mediaSaveBtn = button("Simpan", C_SURFACE2, C_TEXT);
        mediaSaveBtn.setOnClickListener(v -> {
            saveMediaSettings();
            Toast.makeText(this, I18n.tr(this, "Tersimpan"),
                    Toast.LENGTH_SHORT).show();
        });
        providerMediaBox.addView(fullWidth(mediaSaveBtn));

        // Lanjutan (dilipat): bahasa, system prompt, temperature.
        LinearLayout advCard = card();
        c.addView(advCard);
        LinearLayout advHeader = row();
        advHeader.setMinimumHeight(dp(52));
        TextView advTitle = label("Lanjutan", 15, C_TEXT, true);
        advTitle.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        advHeader.addView(advTitle);
        providerAdvancedToggle = label("Tampilkan", 13, C_MUTED, false);
        advHeader.addView(providerAdvancedToggle);
        advHeader.setOnClickListener(v -> {
            providerAdvancedOpen = !providerAdvancedOpen;
            refreshProviderAdvanced();
        });
        advCard.addView(advHeader);
        providerAdvancedBox = new LinearLayout(this);
        providerAdvancedBox.setOrientation(LinearLayout.VERTICAL);
        providerAdvancedBox.setVisibility(View.GONE);
        advCard.addView(providerAdvancedBox);
        providerAdvancedBox.addView(fieldLabel("Bahasa"));
        String langSetting = I18n.setting(this);
        int langPos = I18n.ID.equals(langSetting) ? 1
                : I18n.EN.equals(langSetting) ? 2 : 0;
        Button[] langBtns = new Button[3];
        providerAdvancedBox.addView(segmented(
                new String[]{"Otomatis", "Indonesia", "English"},
                langPos, pos -> {
                    String v = pos == 1 ? I18n.ID : pos == 2 ? I18n.EN : I18n.AUTO;
                    if (!v.equals(I18n.setting(this))) {
                        saveAllSettings();
                        prefs.edit().putString(I18n.PREF, v).apply();
                        recreate();
                    }
                }, langBtns));
        providerAdvancedBox.addView(fieldLabel("System prompt"));
        systemField = field("Instruksi untuk AI…", false, true);
        providerAdvancedBox.addView(systemField);
        providerAdvancedBox.addView(fieldLabel("Temperature (0–2)"));
        tempField = field("0.7", false, false);
        providerAdvancedBox.addView(tempField);
        Button saveBtn = button("Simpan", C_SURFACE2, C_TEXT);
        saveBtn.setOnClickListener(v -> {
            saveAllSettings();
            Toast.makeText(this, I18n.tr(this, "Tersimpan"),
                    Toast.LENGTH_SHORT).show();
        });
        providerAdvancedBox.addView(fullWidth(saveBtn));
        refreshProviderList();
        return panelScroll(c);
    }

    private void refreshProviderMedia() {
        if (providerMediaBox != null) {
            providerMediaBox.setVisibility(
                    providerMediaOpen ? View.VISIBLE : View.GONE);
        }
        if (providerMediaToggle != null) {
            providerMediaToggle.setText(I18n.tr(this,
                    providerMediaOpen ? "Sembunyikan" : "Tampilkan"));
        }
    }

    /** Buka menu Provider langsung ke bagian Gambar & Video. */
    private void openProviderMediaSettings() {
        providerMediaOpen = true;
        refreshProviderMedia();
        refreshProviderList();
        showPanel(settingsPanel);
    }

    private void setSpinnerValue(Spinner spinner, String value) {
        if (spinner == null || spinner.getAdapter() == null) return;
        for (int i = 0; i < spinner.getAdapter().getCount(); i++) {
            if (value.equals(String.valueOf(spinner.getAdapter().getItem(i)))) {
                spinner.setSelection(i);
                return;
            }
        }
    }

    private void refreshProviderAdvanced() {
        if (providerAdvancedBox != null) {
            providerAdvancedBox.setVisibility(
                    providerAdvancedOpen ? View.VISIBLE : View.GONE);
        }
        if (providerAdvancedToggle != null) {
            providerAdvancedToggle.setText(I18n.tr(this,
                    providerAdvancedOpen ? "Sembunyikan" : "Tampilkan"));
        }
    }

    /** Daftar provider: nama, kemampuan, Sample + Edit. */
    private void refreshProviderList() {
        if (providerListBox == null) return;
        providerListBox.removeAllViews();
        if (providers.isEmpty()) {
            providerListBox.addView(caption("Belum ada provider."));
            return;
        }
        for (ProviderStore.Provider prov : providers) {
            LinearLayout card = card();
            LinearLayout r = row();
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            texts.addView(label(prov.name, 15, C_TEXT, true));
            String sub = ProviderCatalog.capabilityLabel(prov.caps);
            String model = prov.can("Chat") ? prov.model
                    : prov.modelFor(firstCategoryOf(prov));
            if (!model.isEmpty()) sub += " · " + model;
            if (providerKeyEmpty(prov)) sub += " · API key belum diisi";
            TextView s = label(sub, 12, C_MUTED, false);
            s.setSingleLine(true);
            s.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(s);
            r.addView(texts);
            boolean active = prov.can("Chat")
                    && prov.id.equals(activeProviderId);
            TextView dot = label(active ? "\u25CF" : "\u25CB", 13,
                    active ? C_ACCENT : C_MUTED, false);
            dot.setPadding(dp(8), 0, dp(4), 0);
            r.addView(dot);
            Button sample = button("Sample", C_SURFACE2, C_TEXT);
            sample.setOnClickListener(v -> showCloudSampleChooser(prov, null));
            r.addView(sample);
            Button edit = button("Edit", C_SURFACE2, C_TEXT);
            edit.setOnClickListener(v -> showProviderEdit(prov.copy(), false));
            r.addView(edit);
            card.addView(r);
            card.setOnClickListener(v -> {
                if (prov.can("Chat")) {
                    setActiveProvider(prov.id);
                    if (currentMode != 0) setMode(0);
                    else Toast.makeText(this, prov.name,
                            Toast.LENGTH_SHORT).show();
                } else {
                    showProviderEdit(prov.copy(), false);
                }
            });
            providerListBox.addView(card);
        }
    }

    private String firstCategoryOf(ProviderStore.Provider p) {
        for (String cat : ProviderCatalog.CATEGORIES) {
            if (p.can(cat)) return cat;
        }
        return "Chat";
    }

    /**
     * Tambah provider: pilihan preset berkelompok per kategori
     * (Chat/TTS/Video/Gambar/Vision), chip ringkas 2 kolom. Memilih
     * preset mengisi nama + Base URL + kategori + model otomatis;
     * user tinggal isi API key (dan model bila mau ganti).
     */
    private void showAddProvider() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.addView(caption("Pilih preset — nama, Base URL, kategori, "
                + "dan model terisi otomatis. Tinggal API key."));
        String[] groupNames = {"Chat", "TTS", "Video", "Gambar", "Vision"};
        int[] groupCaps = {ProviderCatalog.CAP_CHAT,
                ProviderCatalog.CAP_TTS, ProviderCatalog.CAP_T2V,
                ProviderCatalog.CAP_T2I | ProviderCatalog.CAP_I2I,
                ProviderCatalog.CAP_VISION};
        final CustomDialog[] holder = new CustomDialog[1];
        for (int g = 0; g < groupNames.length; g++) {
            java.util.List<ProviderCatalog.Preset> inGroup =
                    new java.util.ArrayList<>();
            for (ProviderCatalog.Preset preset : ProviderCatalog.PRESETS) {
                if ((preset.caps & groupCaps[g]) == 0) continue;
                // Custom cukup sekali di grup Chat.
                if ("custom".equals(preset.kind) && g != 0) continue;
                inGroup.add(preset);
            }
            if (inGroup.isEmpty()) continue;
            box.addView(fieldLabel(groupNames[g]));
            LinearLayout chipRow = null;
            for (int i = 0; i < inGroup.size(); i++) {
                if (i % 2 == 0) {
                    chipRow = row();
                    box.addView(chipRow);
                }
                ProviderCatalog.Preset preset = inGroup.get(i);
                String shortName = preset.name
                        .replace(" (Anthropic)", "")
                        .replace("Google Gemini / AI Studio", "Gemini")
                        .replace("Custom (OpenAI-compatible)", "Custom");
                Button chip = button(shortName, C_SURFACE2, C_TEXT);
                chip.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                chip.setSingleLine(true);
                chip.setEllipsize(android.text.TextUtils.TruncateAt.END);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        0, dp(48), 1f);
                lp.setMargins(0, dp(3), dp(6), dp(3));
                chip.setLayoutParams(lp);
                chip.setOnClickListener(v -> {
                    if (holder[0] != null) holder[0].dismiss();
                    showProviderEdit(
                            ProviderStore.fromKind(preset.kind), true);
                });
                chipRow.addView(chip);
                if (i == inGroup.size() - 1 && i % 2 == 0) {
                    View spacer = new View(this);
                    spacer.setLayoutParams(new LinearLayout.LayoutParams(
                            0, dp(48), 1f));
                    chipRow.addView(spacer);
                }
            }
        }
        holder[0] = dialog().setTitle("Tambah provider")
                .setView(box)
                .setNegativeButton("Batal", null)
                .show();
    }

    /**
     * Edit/tambah satu provider: nama bebas, Base URL, API key
     * (terenkripsi, tidak ikut backup), kemampuan per kategori,
     * model/endpoint per kategori, suara TTS, catatan kuota jujur,
     * dan tombol Sample cloud per kategori.
     */
    private void showProviderEdit(ProviderStore.Provider draft, boolean isNew) {
        showProviderEdit(draft, isNew, null, null);
    }

    private void showProviderEdit(ProviderStore.Provider draft, boolean isNew,
                                  String presetKey) {
        showProviderEdit(draft, isNew, presetKey, null);
    }

    private void showProviderEdit(ProviderStore.Provider draft, boolean isNew,
                                  String presetKey,
                                  java.util.function.Consumer<ProviderStore.Provider> onSaved) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        ProviderCatalog.Preset preset = ProviderCatalog.byKind(draft.kind);
        if (preset != null) {
            box.addView(caption(ProviderCatalog.capabilityLabel(preset.caps)
                    + " · Kuota: " + preset.quota));
        }
        box.addView(fieldLabel("Nama (bebas)"));
        EditText nameF = field("mis. Gemini saya", false, false);
        nameF.setText(draft.name);
        box.addView(nameF);
        box.addView(fieldLabel("Base URL"));
        EditText baseF = field("https://…/v1", false, false);
        baseF.setText(draft.base);
        box.addView(baseF);
        box.addView(fieldLabel("API key"));
        EditText keyF = field(preset == null ? "sk-…" : preset.keyHint,
                true, false);
        if (presetKey != null) keyF.setText(presetKey);
        else if (!isNew) keyF.setText(ProviderStore.key(this, draft));
        box.addView(keyF);
        CheckBox showKey = checkBox("Tampilkan API key");
        showKey.setOnCheckedChangeListener((b, checked) -> keyF.setInputType(
                InputType.TYPE_CLASS_TEXT | (checked
                        ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_PASSWORD)));
        box.addView(showKey);

        box.addView(fieldLabel("Kategori"));
        java.util.Set<String> capSelected = new java.util.HashSet<>();
        LinearLayout capRow = null;
        String[] capLabels = {"Chat", "TTS", "Video", "Gambar",
                "Edit gambar", "Vision gambar", "Vision video"};
        for (int i = 0; i < ProviderCatalog.CATEGORIES.length; i++) {
            String cat = ProviderCatalog.CATEGORIES[i];
            if (draft.can(cat)) capSelected.add(cat);
            if (i % 3 == 0) {
                capRow = row();
                box.addView(capRow);
            }
            Button chip = button(capLabels[i], C_SURFACE2, C_TEXT);
            chip.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    0, dp(44), 1f);
            lp.setMargins(0, dp(3), dp(6), dp(3));
            chip.setLayoutParams(lp);
            Runnable paint = () -> {
                boolean on = capSelected.contains(cat);
                chip.setBackground(roundedStroke(
                        on ? C_SURFACE2 : C_SURFACE, 999,
                        on ? C_ACCENT : C_BORDER));
                chip.setTextColor(on ? C_TEXT : C_MUTED);
            };
            paint.run();
            chip.setOnClickListener(v -> {
                if (!capSelected.remove(cat)) capSelected.add(cat);
                paint.run();
            });
            capRow.addView(chip);
        }

        box.addView(fieldLabel(draft.can("Chat") ? "Model Chat" : "Model utama"));
        EditText modelF = field("mis. gemini-2.5-flash", false, false);
        modelF.setText(draft.model);
        box.addView(modelF);
        java.util.Map<String, EditText> modelFields = new java.util.HashMap<>();
        java.util.List<String> extraCats = new java.util.ArrayList<>();
        for (String cat : ProviderCatalog.CATEGORIES) {
            if ("Chat".equals(cat)) continue;
            if (!draft.can(cat) && (preset == null
                    || (preset.caps & ProviderCatalog.capabilityFor(cat)) == 0)) {
                continue;
            }
            extraCats.add(cat);
        }
        LinearLayout extraBox = new LinearLayout(this);
        extraBox.setOrientation(LinearLayout.VERTICAL);
        if (extraCats.size() > 1) {
            Button toggle = button("Model per kategori (" + extraCats.size()
                    + ")  ▸", C_SURFACE2, C_TEXT);
            toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            extraBox.setVisibility(View.GONE);
            toggle.setOnClickListener(v -> {
                boolean open = extraBox.getVisibility() != View.VISIBLE;
                extraBox.setVisibility(open ? View.VISIBLE : View.GONE);
                toggle.setText(I18n.tr(this, "Model per kategori ("
                        + extraCats.size() + ")" + (open ? "  ▾" : "  ▸")));
            });
            box.addView(fullWidth(toggle));
        }
        box.addView(extraBox);
        for (String cat : extraCats) {
            extraBox.addView(fieldLabel("Model " + cat));
            EditText f = field(preset == null ? "" : preset.defaultModel(cat),
                    false, false);
            f.setText(draft.modelFor(cat));
            modelFields.put(cat, f);
            extraBox.addView(f);
        }
        EditText voiceF = null;
        if (draft.can(AppState.CAT_TTS) || (preset != null
                && (preset.caps & ProviderCatalog.CAP_TTS) != 0)) {
            box.addView(fieldLabel("Suara TTS (voice id/nama)"));
            voiceF = field(preset == null ? "" : preset.voice, false, false);
            voiceF.setText(draft.voice);
            box.addView(voiceF);
        }
        final EditText voiceField = voiceF;

        java.util.function.Supplier<ProviderStore.Provider> draftFromFields = () -> {
            ProviderStore.Provider d = draft.copy();
            d.name = nameF.getText().toString().trim();
            d.base = baseF.getText().toString().trim();
            d.model = modelF.getText().toString().trim();
            int caps = 0;
            for (String cat : capSelected) {
                caps |= ProviderCatalog.capabilityFor(cat);
            }
            d.caps = caps;
            for (java.util.Map.Entry<String, EditText> e : modelFields.entrySet()) {
                String v = e.getValue().getText().toString().trim();
                if (v.isEmpty()) d.categoryModels.remove(e.getKey());
                else d.categoryModels.put(e.getKey(), v);
            }
            if (voiceField != null) {
                d.voice = voiceField.getText().toString().trim();
            }
            return d;
        };

        if (draft.can("Chat")) {
            LinearLayout btnRow = row();
            Button fetchBtn = button("Ambil daftar model", C_SURFACE2, C_TEXT);
            fetchBtn.setOnClickListener(v -> fetchModelsFor(draft.kind,
                    baseF.getText().toString(),
                    keyF.getText().toString().trim(),
                    model -> modelF.setText(model)));
            btnRow.addView(fetchBtn);
            Button testBtn = button("Tes Koneksi", C_SURFACE2, C_TEXT);
            testBtn.setOnClickListener(v -> testConnectionFor(draft.kind,
                    nameF.getText().toString().trim(),
                    baseF.getText().toString(),
                    keyF.getText().toString().trim(),
                    modelF.getText().toString().trim(), testBtn));
            btnRow.addView(testBtn);
            equalRow(btnRow);
            box.addView(btnRow);
        }

        Button sampleBtn = button("Sample cloud per kategori",
                C_SURFACE2, C_TEXT);
        sampleBtn.setOnClickListener(v -> showCloudSampleChooser(
                draftFromFields.get(), keyF.getText().toString().trim()));
        box.addView(fullWidth(sampleBtn));

        final CustomDialog[] holder = new CustomDialog[1];
        if (!isNew) {
            Button delBtn = button("Hapus provider", C_DANGER_BG, C_DANGER);
            delBtn.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                confirmDeleteProvider(draft);
            });
            box.addView(fullWidth(delBtn));
        }
        holder[0] = dialog().setTitle(isNew ? "Tambah provider" : "Edit provider")
                .setView(box)
                .setPositiveButton("Simpan", (d, w) -> {
                    ProviderStore.Provider edited = draftFromFields.get();
                    if (edited.name.isEmpty() || edited.base.isEmpty()) {
                        Toast.makeText(this, I18n.tr(this,
                                "Nama dan Base URL wajib diisi"),
                                Toast.LENGTH_SHORT).show();
                        showProviderEdit(edited, isNew,
                                keyF.getText().toString(), onSaved);
                        return;
                    }
                    if (edited.caps == 0) {
                        Toast.makeText(this, I18n.tr(this,
                                "Pilih minimal satu kategori"),
                                Toast.LENGTH_SHORT).show();
                        showProviderEdit(edited, isNew,
                                keyF.getText().toString(), onSaved);
                        return;
                    }
                    ProviderStore.Provider existing =
                            ProviderStore.find(providers, edited.id);
                    ProviderStore.Provider saved;
                    if (existing == null) {
                        providers.add(edited);
                        saved = edited;
                    } else {
                        existing.name = edited.name;
                        existing.base = edited.base;
                        existing.model = edited.model;
                        existing.kind = edited.kind;
                        existing.caps = edited.caps;
                        existing.categoryModels.clear();
                        existing.categoryModels.putAll(edited.categoryModels);
                        existing.voice = edited.voice;
                        saved = existing;
                    }
                    ProviderStore.setKey(this, saved,
                            keyF.getText().toString().trim());
                    // Provider media saja tidak menjadi provider Chat aktif.
                    if (saved.can("Chat")
                            && (isNew && onSaved == null
                                    || activeProvider() == null)) {
                        activeProviderId = saved.id;
                    }
                    ProviderStore.save(this, providers, activeProviderId);
                    sanitizeCategoryCloudSources();
                    refreshProviderList();
                    updateStatusForMode();
                    refreshCategoryUi();
                    refreshCategoryModelRows();
                    Toast.makeText(this, I18n.tr(this, "Tersimpan"),
                            Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.accept(saved);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDeleteProvider(ProviderStore.Provider prov) {
        dialog().setTitle("Hapus provider?")
                .setMessage(prov.name)
                .setPositiveButton("Hapus", (d, w) -> {
                    providers.removeIf(p -> p.id.equals(prov.id));
                    ProviderStore.removeKey(this, prov);
                    boolean presetLeft = false;
                    for (ProviderStore.Provider p : providers) {
                        if (p.preset == prov.preset && prov.preset >= 0) {
                            presetLeft = true;
                        }
                    }
                    if (prov.preset >= 0 && prov.preset < 8 && !presetLeft) {
                        prefs.edit().remove("apikey_" + prov.preset).apply();
                    }
                    if (prov.id.equals(activeProviderId)) {
                        ProviderStore.Provider firstChat =
                                firstCapableProvider("Chat");
                        activeProviderId = firstChat == null
                                ? null : firstChat.id;
                    }
                    ProviderStore.save(this, providers, activeProviderId);
                    sanitizeCategoryCloudSources();
                    refreshProviderList();
                    updateStatusForMode();
                    refreshCategoryUi();
                    refreshCategoryModelRows();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ================= sample cloud per provider =================
    /** Pilih kategori sample yang mampu dilayani provider ini. */
    private void showCloudSampleChooser(ProviderStore.Provider prov,
                                        String keyOverride) {
        java.util.List<String> cats = new java.util.ArrayList<>();
        for (String cat : ProviderCatalog.CATEGORIES) {
            if (prov.can(cat)) cats.add(cat);
        }
        if (cats.isEmpty()) {
            Toast.makeText(this, I18n.tr(this,
                    "Provider ini belum melayani kategori apa pun."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (cats.size() == 1) {
            confirmCloudSample(prov, cats.get(0), keyOverride);
            return;
        }
        String[] items = cats.toArray(new String[0]);
        dialog().setTitle("Sample " + prov.name)
                .setItems(items, (d, which) -> confirmCloudSample(
                        prov, items[which], keyOverride))
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Konfirmasi biaya/kuota sebelum sample cloud generate. */
    private void confirmCloudSample(ProviderStore.Provider prov, String category,
                                    String keyOverride) {
        String quota = ProviderCatalog.quotaNote(prov.kind);
        dialog().setTitle("Sample " + category)
                .setMessage("Generate sample lewat " + prov.name
                        + " (" + prov.modelFor(category) + ") dengan prompt sample " + category + ":\n\n“"
                        + ModelSampleLogic.samplePromptForCategory(category) + "”\n\n"
                        + (quota.isEmpty() ? "Biaya/kuota tergantung provider."
                                : "Kuota: " + quota)
                        + "\nSample ini memakai API key/saldo/kuotamu sendiri.")
                .setPositiveButton("Lanjut, generate", (d, w) ->
                        runCloudSample(prov, category, keyOverride))
                .setNegativeButton("Batal", null)
                .show();
    }

    private String sampleKey(ProviderStore.Provider prov, String keyOverride) {
        if (keyOverride != null) return keyOverride.trim();
        return ProviderStore.key(this, prov);
    }

    private void runCloudSample(ProviderStore.Provider prov, String category,
                                String keyOverride) {
        String key = sampleKey(prov, keyOverride);
        if (prov.needsKey() && key.isEmpty()) {
            dialog().setTitle("API key kosong")
                    .setMessage("Isi API key " + prov.name + " dulu.")
                    .setPositiveButton("Edit provider", (d, w) ->
                            showProviderEdit(prov.copy(),
                                    ProviderStore.find(providers, prov.id) == null))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        if (AppState.CAT_T2V.equals(category)) {
            // Job video background; hasil nempel di percakapan aktif.
            startVideoGenerateWithProvider(ModelSampleLogic.samplePromptForCategory(category), prov, key,
                    null, true);
            return;
        }
        if (mediaBusy) {
            Toast.makeText(this, I18n.tr(this,
                    "Media sedang diproses, tunggu sebentar"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        mediaBusy = true;
        setStatusText(I18n.tr(this, "Membuat sample " + category
                + " via " + prov.name + "…"));
        new Thread(() -> {
            try {
                if ("Chat".equals(category)
                        || AppState.CAT_I2T.equals(category)
                        || AppState.CAT_V2T.equals(category)) {
                    String answer = cloudSampleTextAnswer(prov, key, category);
                    runOnUiThread(() -> {
                        mediaBusy = false;
                        setStatusText("");
                        dialog().setTitle("Sample " + category + " · " + prov.name)
                                .setMessage(answer.isEmpty()
                                        ? "(jawaban kosong dari model)" : answer)
                                .setPositiveButton("Tutup", null)
                                .show();
                    });
                } else if (AppState.CAT_TTS.equals(category)) {
                    MediaApi.AudioResult audio = MediaApi.synthesizeSpeech(
                            prov.kind, prov.base, key,
                            prov.modelFor(category), prov.voice,
                            ModelSampleLogic.samplePromptForCategory(category));
                    File out = saveSampleFile("sample-audio", audio.extension,
                            audio.bytes);
                    runOnUiThread(() -> {
                        mediaBusy = false;
                        setStatusText("");
                        lastMediaFile = out;
                        showGalleryAudio(out);
                    });
                } else {
                    boolean edit = AppState.CAT_I2I.equals(category);
                    MediaApi.ImageResult result = MediaApi.generateImageProvider(
                            prov.kind, prov.base, key, prov.modelFor(category),
                            ModelSampleLogic.samplePromptForCategory(category),
                            prefs.getString("media_aspect", "1:1"),
                            edit ? sampleSourceImageDataUrl() : null);
                    File out = saveSampleFile("sample-gambar",
                            MediaApi.extensionForMime(result.mimeTypes.get(0)),
                            result.images.get(0));
                    runOnUiThread(() -> {
                        mediaBusy = false;
                        setStatusText("");
                        lastMediaFile = out;
                        showGalleryImage(out);
                    });
                }
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mediaBusy = false;
                    setStatusText(I18n.tr(this, "Sample gagal: "
                            + friendlyError(e)));
                    showError("Sample " + category + " via " + prov.name
                            + " gagal:\n" + friendlyError(e));
                });
            }
        }).start();
    }

    private File saveSampleFile(String prefix, String ext, byte[] bytes)
            throws Exception {
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                .format(new Date());
        File out = new File(AppState.mediaDir(this),
                prefix + "-" + stamp + "." + ext);
        try (FileOutputStream fos = new FileOutputStream(out)) {
            fos.write(bytes);
        }
        return out;
    }

    /** Gambar sumber contoh lokal untuk sample Image to Image/Vision. */
    private String sampleSourceImageDataUrl() {
        Bitmap bmp = Bitmap.createBitmap(640, 400, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        canvas.drawColor(Color.parseColor("#141416"));
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.parseColor("#0A84FF"));
        canvas.drawCircle(320, 170, 90, paint);
        paint.setColor(Color.WHITE);
        paint.setTextSize(34);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText("Mz Local Agent", 320, 320, paint);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);
        return "data:image/jpeg;base64," + Base64.encodeToString(
                jpeg.toByteArray(), Base64.NO_WRAP);
    }

    /** Sample Chat/Image to Text/Video to Text: prompt sesuai kategori. */
    private String cloudSampleTextAnswer(ProviderStore.Provider prov, String key,
                                         String category) throws Exception {
        JSONArray messages = new JSONArray();
        if ("Chat".equals(category)) {
            messages.put(new JSONObject().put("role", "user")
                    .put("content", ModelSampleLogic.samplePromptForCategory(category)));
        } else {
            JSONArray content = new JSONArray()
                    .put(new JSONObject().put("type", "text")
                            .put("text", ModelSampleLogic.samplePromptForCategory(category)));
            int frames = AppState.CAT_V2T.equals(category) ? 3 : 1;
            for (int i = 0; i < frames; i++) {
                content.put(new JSONObject().put("type", "image_url")
                        .put("image_url", new JSONObject()
                                .put("url", sampleSourceImageDataUrl())));
            }
            messages.put(new JSONObject().put("role", "user")
                    .put("content", content));
        }
        StringBuilder sb = new StringBuilder();
        ApiClient client = new ApiClient();
        String model = prov.modelFor(category);
        if ("claude".equals(prov.kind)) {
            client.streamAnthropic(prov.base, key, model, temperature(),
                    messages, token -> sb.append(token));
        } else {
            client.streamChat(prov.base, key, model, temperature(),
                    messages, token -> sb.append(token));
        }
        return sb.toString().trim();
    }

    /** Ambil daftar model dari server provider, pilih satu. */
    private void fetchModelsFor(String kind, String base, String key,
                                java.util.function.Consumer<String> onPick) {
        setStatusText(I18n.tr(this, "Mengambil daftar model…"));
        new Thread(() -> {
            try {
                List<String> models = new ApiClient().fetchModels(kind, base, key);
                runOnUiThread(() -> {
                    setStatusText("");
                    String[] arr = models.toArray(new String[0]);
                    dialog().setTitle("Pilih model (" + arr.length + ")")
                            .setItems(arr, (d, which) -> onPick.accept(arr[which]))
                            .setNegativeButton("Batal", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setStatusText("");
                    showError("Gagal mengambil daftar model:\n" + friendlyError(e));
                });
            }
        }).start();
    }

    /** Tes koneksi: ambil daftar model dari server provider. */
    private void testConnectionFor(String kind, String name, String base,
                                   String key, String chosenModel, Button btn) {
        btn.setEnabled(false);
        btn.setText(I18n.tr(this, "Menguji…"));
        new Thread(() -> {
            try {
                List<String> models = new ApiClient().fetchModels(kind, base, key);
                boolean found = chosenModel.isEmpty()
                        || models.contains(chosenModel);
                runOnUiThread(() -> {
                    btn.setEnabled(true);
                    btn.setText(I18n.tr(this, "Tes Koneksi"));
                    String msg = I18n.tr(this, "Koneksi berhasil. ")
                            + models.size() + I18n.tr(this, " model.")
                            + (found ? "" : "\n" + I18n.tr(this,
                                    "Model terpilih tidak ada di daftar server."));
                    dialog().setTitle(name.isEmpty() ? "Tes Koneksi" : name)
                            .setMessage(msg)
                            .setPositiveButton("OK", null).show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    btn.setEnabled(true);
                    btn.setText(I18n.tr(this, "Tes Koneksi"));
                    showError(I18n.tr(this, "Koneksi gagal: ")
                            + friendlyError(e));
                });
            }
        }).start();
    }

    // ================= panel Model Local =================
    // Kategori saja, bisa dilipat, TANPA subkategori bersarang:
    // membuka kategori langsung daftar model (Chat memakai filter
    // chip tier satu baris + label tier kecil di kartu). Saat pertama
    // dibuka SEMUA kategori terlipat. Header kategori berupa kartu
    // outline halus + ikon + nama + jumlah terdownload + chevron,
    // aksen redup berbeda per kategori (harmonis UI hitam).
    private final java.util.Map<String, LinearLayout> sectionBodies =
            new java.util.HashMap<>();
    private final java.util.Map<String, TextView> sectionSummaries =
            new java.util.HashMap<>();
    private final java.util.Map<String, View> sectionChevrons =
            new java.util.HashMap<>();
    private final java.util.Map<String, View> catalogCardViews =
            new java.util.HashMap<>();
    /** Filter tingkat per kategori (chip satu baris, bukan lipatan). */
    private final java.util.Map<String, String> tierFilters =
            new java.util.HashMap<>();
    private final java.util.Map<String, LinearLayout> tierFilterRows =
            new java.util.HashMap<>();
    private final java.util.Set<String> sectionUserToggled =
            new java.util.HashSet<>();

    private View buildLocalPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Model Local"));
        localStatus = label("", 13, C_TEXT, false);
        localStatus.setBackground(roundedStroke(C_SURFACE, 12, C_BORDER));
        localStatus.setPadding(dp(14), dp(10), dp(14), dp(10));
        c.addView(localStatus);

        catalogBox = new LinearLayout(this);
        catalogBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(catalogBox);
        buildModelCategories();

        c.addView(sectionTitle("Jawaban local"));
        localAnswerBtns = new Button[4];
        // v1.9.0: jawaban bebas tanpa limit jadi default untuk semua
        // user, termasuk yang dulu memilih Singkat/Normal/Panjang.
        // Pilihan lama tetap tersedia sesudah migrasi sekali ini.
        if (!prefs.getBoolean("answer_unlimited_v190", false)) {
            prefs.edit().putInt("local_answer_length", 3)
                    .putBoolean("answer_unlimited_v190", true).apply();
        }
        localAnswerPos = prefs.getInt("local_answer_length", 3);
        c.addView(segmented(new String[]{"Singkat", "Normal", "Panjang", "Tanpa limit"},
                localAnswerPos, pos -> {
                    localAnswerPos = pos;
                    prefs.edit().putInt("local_answer_length", pos).apply();
                }, localAnswerBtns));

        c.addView(sectionTitle("Download"));
        LinearLayout dlCard = card();
        c.addView(dlCard);
        wifiOnlyCheck = checkBox("Hanya saat WiFi");
        wifiOnlyCheck.setChecked(prefs.getBoolean("dl_wifi_only", true));
        wifiOnlyCheck.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("dl_wifi_only", checked).apply();
            if (!checked && "waiting_wifi".equals(prefs.getString("dl_state", "idle"))) {
                startDownloadService();
            }
            refreshDownloadUi();
        });
        dlCard.addView(wifiOnlyCheck);
        downloadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        downloadProgress.setMax(1000);
        downloadProgress.setProgressTintList(ColorStateList.valueOf(C_ACCENT));
        downloadProgress.setProgressBackgroundTintList(ColorStateList.valueOf(C_SURFACE2));
        downloadProgress.setMinimumHeight(dp(4));
        downloadProgress.setVisibility(View.GONE);
        dlCard.addView(downloadProgress);
        downloadText = label("", 12, C_MUTED, false);
        dlCard.addView(downloadText);
        LinearLayout dlRow = row();
        pauseResumeBtn = button("Pause", C_SURFACE2, C_TEXT);
        pauseResumeBtn.setOnClickListener(v -> {
            String state = prefs.getString("dl_state", "idle");
            if ("downloading".equals(state) || "waiting_wifi".equals(state)) {
                DownloadService.requestPause();
            } else {
                startDownloadService();
            }
            refreshDownloadUi();
        });
        dlRow.addView(pauseResumeBtn);
        cancelDlBtn = button("Batal", C_DANGER_BG, C_DANGER);
        cancelDlBtn.setOnClickListener(v -> confirmCancelDownload(
                AppState.catalogById(prefs.getString("dl_model_id", "qwen2.5-1.5b"))));
        dlRow.addView(cancelDlBtn);
        equalRow(dlRow);
        dlCard.addView(dlRow);

        c.addView(sectionTitle("Kelola"));
        LinearLayout manageCard = card();
        c.addView(manageCard);
        LinearLayout r1 = row();
        Button importBtn = button("Import .gguf", C_SURFACE2, C_TEXT);
        importBtn.setOnClickListener(v -> importModel());
        r1.addView(importBtn);
        Button chooseBtn = button("Model tersimpan", C_SURFACE2, C_TEXT);
        chooseBtn.setOnClickListener(v -> chooseSavedModel());
        r1.addView(chooseBtn);
        equalRow(r1);
        manageCard.addView(r1);
        LinearLayout r2 = row();
        Button loadBtn = button("Muat", C_SURFACE2, C_TEXT);
        loadBtn.setOnClickListener(v -> loadLocalModel(true));
        r2.addView(loadBtn);
        Button unloadBtn = button("Lepas", C_SURFACE2, C_TEXT);
        unloadBtn.setOnClickListener(v -> unloadLocalAsync());
        r2.addView(unloadBtn);
        Button deleteBtn = button("Hapus aktif", C_DANGER_BG, C_DANGER);
        deleteBtn.setOnClickListener(v -> confirmDeleteModel());
        r2.addView(deleteBtn);
        equalRow(r2);
        manageCard.addView(r2);

        Button galleryBtn = button("Galeri", C_SURFACE2, C_TEXT);
        galleryBtn.setOnClickListener(v -> showGalleryDialog());
        c.addView(fullWidth(galleryBtn));
        refreshCategoryUi();
        return panelScroll(c);
    }

    /**
     * Aksen redup per kategori: berbeda tapi harmonis dengan UI hitam
     * elegan (tidak neon/mencolok). Dipakai ikon, outline, dan titik.
     */
    private int categoryAccent(String category) {
        if ("Chat".equals(category)) return Color.parseColor("#7FA6C9");
        if (AppState.CAT_OMNI.equals(category)) return Color.parseColor("#A79BC7");
        if (AppState.CAT_TTS.equals(category)) return Color.parseColor("#7FB8A4");
        if (AppState.CAT_T2V.equals(category)) return Color.parseColor("#C9A86A");
        if (AppState.CAT_T2I.equals(category)) return Color.parseColor("#C98A9B");
        if (AppState.CAT_I2I.equals(category)) return Color.parseColor("#9BB87F");
        if (AppState.CAT_I2T.equals(category)) return Color.parseColor("#8A9CC9");
        if (AppState.CAT_V2T.equals(category)) return Color.parseColor("#C2A1A1");
        return C_MUTED;
    }

    /**
     * Header kategori: kartu outline halus aksen redup + ikon + nama
     * + jumlah terdownload + chevron. Awalnya selalu terlipat.
     */
    private LinearLayout collapsibleSection(LinearLayout parent, String key,
                                            String title) {
        int accent = categoryAccent(key);
        LinearLayout header = row();
        header.setMinimumHeight(dp(58));
        header.setPadding(dp(14), dp(10), dp(12), dp(10));
        header.setBackground(roundedStroke(C_SURFACE, 14,
                Color.argb(0x59, Color.red(accent), Color.green(accent),
                        Color.blue(accent))));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        hlp.setMargins(0, dp(4), 0, dp(4));
        header.setLayoutParams(hlp);
        LineIconView icon = new LineIconView(this, categoryIcon(key), accent);
        icon.setLayoutParams(new LinearLayout.LayoutParams(dp(22), dp(22)));
        header.addView(icon);
        View dot = new View(this);
        dot.setBackground(rounded(accent, 999));
        LinearLayout.LayoutParams dotLp =
                new LinearLayout.LayoutParams(dp(6), dp(6));
        dotLp.setMargins(dp(10), 0, dp(10), 0);
        dot.setLayoutParams(dotLp);
        header.addView(dot);
        TextView t = label(title, 15, C_TEXT, true);
        header.addView(t);
        TextView summary = label("", 12, C_MUTED, false);
        summary.setPadding(dp(10), 0, 0, 0);
        summary.setSingleLine(true);
        summary.setEllipsize(android.text.TextUtils.TruncateAt.END);
        summary.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        summary.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(summary);
        LineIconView chevron = new LineIconView(this, LineIconView.CHEVRON,
                C_MUTED);
        LinearLayout.LayoutParams clp =
                new LinearLayout.LayoutParams(dp(20), dp(20));
        clp.setMargins(dp(8), 0, 0, 0);
        chevron.setLayoutParams(clp);
        header.addView(chevron);
        parent.addView(header);
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE); // pertama buka: semua terlipat
        parent.addView(body);
        sectionBodies.put(key, body);
        sectionSummaries.put(key, summary);
        sectionChevrons.put(key, chevron);
        header.setOnClickListener(v -> {
            sectionUserToggled.add(key);
            setSectionOpen(key, body.getVisibility() != View.VISIBLE);
        });
        return body;
    }

    private void setSectionOpen(String key, boolean open) {
        LinearLayout body = sectionBodies.get(key);
        if (body != null) body.setVisibility(open ? View.VISIBLE : View.GONE);
        View chevron = sectionChevrons.get(key);
        if (chevron != null) chevron.setRotation(open ? 90f : 0f);
    }

    /** Ada file paket ini di HP (lengkap maupun sebagian)? */
    private boolean modelPresent(AppState.CatalogModel m) {
        if (AppState.packageBytes(m, modelsDir()) > 0) return true;
        return m.id.equals(prefs.getString("dl_model_id", ""))
                && !"idle".equals(prefs.getString("dl_state", "idle"))
                && !"done".equals(prefs.getString("dl_state", "idle"));
    }

    private boolean anyPresent(AppState.CatalogModel[] models, String filter,
                               boolean byTier) {
        for (AppState.CatalogModel m : models) {
            if (filter.equals(byTier ? m.tier : m.category) && modelPresent(m)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Keadaan awal Model Local: semua kategori terlipat (termasuk
     * pertama install/buka). Fungsi ini tidak pernah membuka kategori
     * sendiri; hanya user (ketuk header / diarahkan dari pemilih
     * model) yang membuka. Di sini cukup segarkan ringkasan.
     */
    private void refreshSectionDefaults() {
        refreshSectionSummaries();
    }

    /** Ringkasan header seksi: jumlah terdownload (kosong bila belum ada). */
    private void refreshSectionSummaries() {
        String[] cats = {"Chat", AppState.CAT_OMNI, AppState.CAT_TTS,
                AppState.CAT_T2V, AppState.CAT_T2I, AppState.CAT_I2I,
                AppState.CAT_I2T, AppState.CAT_V2T};
        for (String cat : cats) {
            TextView s = sectionSummaries.get(cat);
            if (s == null) continue;
            int n = 0;
            AppState.CatalogModel[] src = "Chat".equals(cat)
                    ? AppState.CATALOG
                    : AppState.CAT_OMNI.equals(cat)
                    ? AppState.OMNI_CATALOG : AppState.CATEGORY_CATALOG;
            for (AppState.CatalogModel m : src) {
                if (("Chat".equals(cat) || cat.equals(m.category))
                        && AppState.packageComplete(m, modelsDir())) n++;
            }
            s.setText(n + " terdownload");
        }
    }

    private void buildModelCategories() {
        catalogStatusViews.clear();
        catalogCardViews.clear();
        catalogDownloadBtns.clear();
        catalogUseBtns.clear();
        catalogPlayBtns.clear();
        catalogDeleteBtns.clear();

        // ---- Chat: langsung daftar model, filter chip tingkat ----
        LinearLayout chat = collapsibleSection(catalogBox, "Chat", "Chat");
        chat.addView(categoryModelRow("Chat"));
        addTierFilterRow(chat, "Chat");
        for (AppState.CatalogModel m : sortedByTier(AppState.CATALOG)) {
            addCatalogCard(chat, m);
        }
        applyTierFilter("Chat");

        // ---- Semua dalam Satu (omni) ----
        LinearLayout omni = collapsibleSection(catalogBox, AppState.CAT_OMNI, AppState.CAT_OMNI);
        LinearLayout omniCard = card(); omni.addView(omniCard);
        omniCard.addView(caption("Chat, gambar, video, suara dalam satu model. "
                + "Generate gambar/video tetap model khusus."));
        addTierFilterRow(omni, AppState.CAT_OMNI);
        for (AppState.CatalogModel m : sortedByTier(AppState.OMNI_CATALOG)) {
            addCatalogCard(omni, m);
        }
        applyTierFilter(AppState.CAT_OMNI);

        // ---- Text to Speech ----
        LinearLayout ttsBody = collapsibleSection(catalogBox, AppState.CAT_TTS, AppState.CAT_TTS);
        ttsBody.addView(categoryModelRow(AppState.CAT_TTS));
        LinearLayout ttsCard = card(); ttsBody.addView(ttsCard);
        catTtsMeta = caption(""); ttsCard.addView(catTtsMeta);
        ttsCard.addView(caption("Yang berfungsi sekarang: suara "
                + "perangkat ini (offline, tanpa download) dan provider "
                + "TTS cloud."));
        // Daftar suara perangkat bisa dilipat; default terlipat ringkas.
        ttsVoiceToggleBtn = button("Suara perangkat", C_SURFACE2, C_TEXT);
        ttsVoiceToggleBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        ttsVoiceToggleBtn.setOnClickListener(v -> {
            ttsVoiceExpanded = !ttsVoiceExpanded;
            if (ttsVoiceList != null) {
                ttsVoiceList.setVisibility(ttsVoiceExpanded
                        ? View.VISIBLE : View.GONE);
            }
            refreshTtsVoiceToggle();
        });
        ttsCard.addView(fullWidth(ttsVoiceToggleBtn));
        ttsVoiceList = new LinearLayout(this);
        ttsVoiceList.setOrientation(LinearLayout.VERTICAL);
        ttsVoiceList.setVisibility(View.GONE);
        ttsCard.addView(ttsVoiceList);
        rebuildTtsVoiceList();
        ttsRateLabel = caption(""); ttsCard.addView(ttsRateLabel);
        ttsCard.addView(ttsSeekBar("tts_rate", ttsRateLabel, "Kecepatan suara"));
        ttsPitchLabel = caption(""); ttsCard.addView(ttsPitchLabel);
        ttsCard.addView(ttsSeekBar("tts_pitch", ttsPitchLabel, "Nada suara (pitch)"));
        LinearLayout ttsRow = row();
        Button testBtn = button("Tes suara", C_TEXT, Color.BLACK);
        testBtn.setOnClickListener(v -> speakText(
                I18n.tr(this, "Halo, ini suara Mz Local Agent."), testBtn));
        ttsRow.addView(testBtn);
        Button stopTtsBtn = button("Berhenti", C_SURFACE2, C_TEXT);
        stopTtsBtn.setOnClickListener(v -> stopTts());
        ttsRow.addView(stopTtsBtn);
        equalRow(ttsRow);
        ttsCard.addView(ttsRow);
        ttsStatus = caption(""); ttsCard.addView(ttsStatus);
        // Katalog unduhan Piper: mesin sherpa-onnx (Apache-2.0,
        // tanpa espeak/GPL) sudah dibundel, jadi setelah download
        // model langsung bisa dipakai offline (Pakai/Play aktif).
        LinearLayout ttsWarn = card(); ttsBody.addView(ttsWarn);
        ttsWarn.addView(caption("Suara Bahasa Indonesia di urutan "
                + "atas: Supertonic kualitas terbaik, Piper paling "
                + "ringan. Semua bisa dipakai offline setelah "
                + "didownload, lalu tekan Pakai atau Play."));
        ttsCatalogToggleBtn = button("", C_SURFACE2, C_TEXT);
        ttsCatalogToggleBtn.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        ttsCatalogToggleBtn.setOnClickListener(v -> {
            ttsCatalogExpanded = !ttsCatalogExpanded;
            if (ttsCatalogBox != null) {
                ttsCatalogBox.setVisibility(ttsCatalogExpanded
                        ? View.VISIBLE : View.GONE);
            }
            refreshTtsCatalogToggle();
        });
        ttsWarn.addView(fullWidth(ttsCatalogToggleBtn));
        refreshTtsCatalogToggle();
        ttsCatalogBox = new LinearLayout(this);
        ttsCatalogBox.setOrientation(LinearLayout.VERTICAL);
        ttsCatalogBox.setVisibility(View.GONE);
        ttsBody.addView(ttsCatalogBox);
        addCategoryCatalog(ttsCatalogBox, AppState.CAT_TTS);

        // ---- Text to Video ----
        LinearLayout t2v = collapsibleSection(catalogBox, AppState.CAT_T2V, AppState.CAT_T2V);
        t2v.addView(categoryModelRow(AppState.CAT_T2V));
        catT2vMeta = categoryActionCard(t2v, "Buka di composer",
                () -> { hidePanels(); setComposerCategory(AppState.CAT_T2V); });
        addCategoryCatalog(t2v, AppState.CAT_T2V);

        // ---- Text to Image ----
        LinearLayout t2i = collapsibleSection(catalogBox, AppState.CAT_T2I, AppState.CAT_T2I);
        t2i.addView(categoryModelRow(AppState.CAT_T2I));
        catT2iMeta = categoryActionCard(t2i, "Buka di composer",
                () -> { hidePanels(); setComposerCategory(AppState.CAT_T2I); });
        addCategoryCatalog(t2i, AppState.CAT_T2I);

        // ---- Image to Image ----
        LinearLayout i2i = collapsibleSection(catalogBox, AppState.CAT_I2I, AppState.CAT_I2I);
        i2i.addView(categoryModelRow(AppState.CAT_I2I));
        catI2iMeta = categoryActionCard(i2i, "Buka di composer",
                () -> { hidePanels(); setComposerCategory(AppState.CAT_I2I); });
        addCategoryCatalog(i2i, AppState.CAT_I2I);

        // ---- Image to Text ----
        LinearLayout i2t = collapsibleSection(catalogBox, AppState.CAT_I2T, AppState.CAT_I2T);
        i2t.addView(categoryModelRow(AppState.CAT_I2T));
        LinearLayout i2tCard = card(); i2t.addView(i2tCard);
        catI2tMeta = caption(""); i2tCard.addView(catI2tMeta);
        i2tCard.addView(fieldLabel("Model vision cepat"));
        for (String vm : CategoryLogic.VISION_MODELS) {
            Button vb = button(vm, C_SURFACE2, C_TEXT);
            vb.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            vb.setOnClickListener(v -> {
                ProviderStore.Provider ap =
                        categoryProvider(AppState.CAT_I2T);
                if (ap == null) {
                    Toast.makeText(this, I18n.tr(this,
                            "Belum ada provider vision. Tambah di menu Provider."),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                ap.categoryModels.put(AppState.CAT_I2T, vm);
                ap.categoryModels.put(AppState.CAT_V2T, vm);
                setCategorySource(AppState.CAT_I2T, "cloud:" + ap.id);
                setCategorySource(AppState.CAT_V2T, "cloud:" + ap.id);
                ProviderStore.save(this, providers, activeProviderId);
                updateStatusForMode();
                refreshProviderList();
                refreshCategoryUi();
                Toast.makeText(this, vm, Toast.LENGTH_SHORT).show();
            });
            i2tCard.addView(fullWidth(vb));
        }
        Button attachImgBtn = button("Lampirkan gambar", C_TEXT, Color.BLACK);
        attachImgBtn.setOnClickListener(v -> openCategoryAction(AppState.CAT_I2T));
        i2tCard.addView(fullWidth(attachImgBtn));
        addCategoryCatalog(i2t, AppState.CAT_I2T);

        // ---- Video to Text ----
        LinearLayout v2t = collapsibleSection(catalogBox, AppState.CAT_V2T, AppState.CAT_V2T);
        v2t.addView(categoryModelRow(AppState.CAT_V2T));
        LinearLayout v2tCard = card(); v2t.addView(v2tCard);
        catV2tMeta = caption(""); v2tCard.addView(catV2tMeta);
        videoTextPromptField = field("Pertanyaan untuk video…", false, true);
        v2tCard.addView(videoTextPromptField);
        Button pickVideoBtn = button("Pilih video & jelaskan", C_TEXT, Color.BLACK);
        pickVideoBtn.setOnClickListener(v -> pickVideoForText());
        v2tCard.addView(fullWidth(pickVideoBtn));
        addCategoryCatalog(v2t, AppState.CAT_V2T);

        refreshSectionDefaults();
        refreshCatalogUi();
    }

    /** Kartu aksi ringkas kategori: satu baris meta + satu tombol. */
    private TextView categoryActionCard(LinearLayout parent, String btnText,
                                        Runnable action) {
        LinearLayout card = card();
        parent.addView(card);
        TextView meta = caption("");
        card.addView(meta);
        Button btn = button(btnText, C_SURFACE2, C_TEXT);
        btn.setOnClickListener(v -> action.run());
        card.addView(fullWidth(btn));
        return meta;
    }

    private void addCategoryCatalog(LinearLayout c, String category) {
        addTierFilterRow(c, category);
        java.util.List<AppState.CatalogModel> models =
                new java.util.ArrayList<>();
        for (AppState.CatalogModel m : AppState.CATEGORY_CATALOG) {
            if (category.equals(m.category)) models.add(m);
        }
        for (AppState.CatalogModel m : sortedByTier(
                models.toArray(new AppState.CatalogModel[0]))) {
            addCatalogCard(c, m);
        }
        applyTierFilter(category);
    }

    /**
     * Urut: rekomendasi Terbaik buat HP paling atas, lalu tingkat
     * Ringan..Uncensored; TTS Bahasa Indonesia sebelum Inggris,
     * lalu ukuran paket.
     */
    private AppState.CatalogModel[] sortedByTier(
            AppState.CatalogModel[] models) {
        AppState.CatalogModel[] out = models.clone();
        java.util.Arrays.sort(out, (a, b) -> {
            if (a.recommended != b.recommended) {
                return a.recommended ? -1 : 1;
            }
            if (a.recommended && b.recommended) {
                return a.name.compareTo(b.name);
            }
            int d = Integer.compare(tierRank(a.tier), tierRank(b.tier));
            if (d != 0) return d;
            int la = langRank(a.name), lb = langRank(b.name);
            if (la != lb) return Integer.compare(la, lb);
            boolean aF = a.name.contains("Cewek");
            boolean bF = b.name.contains("Cewek");
            if (aF != bF) return aF ? -1 : 1;
            return Long.compare(a.size, b.size);
        });
        return out;
    }

    /** Urutan bahasa TTS: Indonesia, Jepang, English US, Arab, Mandarin. */
    private int langRank(String name) {
        if (name.startsWith("Bahasa Indonesia")) return 0;
        if (name.startsWith("Bahasa Jepang")) return 1;
        if (name.startsWith("English US")) return 2;
        if (name.startsWith("Bahasa Arab")) return 3;
        if (name.startsWith("Bahasa Mandarin")) return 4;
        return 5;
    }

    private int tierRank(String tier) {
        if ("Ringan".equals(tier)) return 0;
        if ("Seimbang".equals(tier)) return 1;
        if ("Berat".equals(tier)) return 2;
        if ("Eksperimental".equals(tier)) return 3;
        if ("Uncensored".equals(tier)) return 4;
        return 5;
    }

    /** Baris chip filter tingkat satu baris untuk satu kategori. */
    private void addTierFilterRow(LinearLayout parent, String category) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(row);
        parent.addView(scroll);
        tierFilterRows.put(category, row);
        tierFilters.putIfAbsent(category, "Semua");
        rebuildTierFilterChips(category);
    }

    private SeekBar ttsSeekBar(String prefKey, TextView labelView, String labelText) {
        SeekBar bar = new SeekBar(this);
        bar.setMax(150); // 50%..200%
        int percent = CategoryLogic.clampPercent(prefs.getInt(prefKey, 100));
        bar.setProgress(percent - 50);
        bar.setProgressTintList(ColorStateList.valueOf(C_ACCENT));
        bar.setThumbTintList(ColorStateList.valueOf(C_TEXT));
        bar.setMinimumHeight(dp(48));
        labelView.setText(I18n.tr(this, labelText) + ": "
                + String.format(Locale.US, "%.2f×", percent / 100f));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                int pct = CategoryLogic.clampPercent(progress + 50);
                labelView.setText(I18n.tr(MainActivity.this, labelText) + ": "
                        + String.format(Locale.US, "%.2f×", pct / 100f));
                if (fromUser) prefs.edit().putInt(prefKey, pct).apply();
            }
            @Override public void onStartTrackingTouch(SeekBar sb) {}
            @Override public void onStopTrackingTouch(SeekBar sb) { applyTtsSettings(); }
        });
        return bar;
    }

    /** Meta satu baris per kategori (model/provider yang jalan sekarang). */
    private void refreshCategoryUi() {
        if (catT2iMeta == null) return;
        catT2iMeta.setText(categorySourceLabel(AppState.CAT_T2I));
        catI2iMeta.setText(categorySourceLabel(AppState.CAT_I2I));
        catT2vMeta.setText(categorySourceLabel(AppState.CAT_T2V));
        catI2tMeta.setText(categorySourceLabel(AppState.CAT_I2T));
        catTtsMeta.setText(categorySourceLabel(AppState.CAT_TTS));
        catV2tMeta.setText(categorySourceLabel(AppState.CAT_V2T)
                + " · frame video");
        refreshCategoryModelRows();
    }

    /** Aksi jalur berfungsi sekarang per kategori. */
    private void openCategoryAction(String category) {
        if (AppState.CAT_T2I.equals(category)
                || AppState.CAT_I2I.equals(category)
                || AppState.CAT_T2V.equals(category)) {
            hidePanels();
            setComposerCategory(category);
        }
        else if (AppState.CAT_I2T.equals(category)) {
            if (currentMode == 1) setMode(0);
            hidePanels();
            pickAttachImage();
        } else if (AppState.CAT_TTS.equals(category)) {
            speakText(I18n.tr(this, "Halo, ini suara Mz Local Agent. Tombol "
                    + "Dengarkan ada di tiap pesan asisten."), null);
        } else if (AppState.CAT_V2T.equals(category)) {
            pickVideoForText();
        }
    }

    private View buildAgentPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Agent Siaga"));
        c.addView(caption("Chat Local Offline selalu jalan sebagai foreground service: "
                + "kamu boleh keluar aplikasi, jawaban tetap dibuat di background dan "
                + "ada notifikasi saat balasan selesai. Agent Siaga menambahkan mode "
                + "siaga/antrian tugas dengan pengaman baterai dan panas."));

        LinearLayout agentCard = card();
        c.addView(agentCard);
        agentSwitch = new Switch(this);
        agentSwitch.setText("Agent Siaga aktif");
        agentSwitch.setTextColor(C_TEXT);
        agentSwitch.setTextSize(16);
        agentSwitch.setMinHeight(dp(56));
        agentSwitch.setThumbTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{Color.WHITE, C_MUTED}));
        agentSwitch.setTrackTintList(new ColorStateList(
                new int[][]{{android.R.attr.state_checked}, {}},
                new int[]{C_ACCENT, C_SURFACE2}));
        agentSwitch.setChecked(prefs.getBoolean("agent_enabled", false));
        agentSwitch.setOnCheckedChangeListener((b, checked) -> {
            if (initializing) return;
            prefs.edit().putBoolean("agent_enabled", checked).apply();
            if (checked) {
                requestNotificationPermission();
                try {
                    AgentService.start(this);
                    Toast.makeText(this, I18n.tr(this, "Agent local siaga"), Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    showError("Gagal menyalakan agent: " + e.getMessage());
                }
            } else {
                // Matikan siaga saja; chat local yang jalan diteruskan.
                if (AgentService.running
                        && LocalJobLogic.KIND_AGENT.equals(AgentService.currentKind)) {
                    AgentService.requestStopCurrent(this);
                }
                Toast.makeText(this, I18n.tr(this, "Agent dimatikan"), Toast.LENGTH_SHORT).show();
            }
            refreshAgentUi();
        });
        agentCard.addView(agentSwitch);

        agentCard.addView(fieldLabel("Mode siaga"));
        agentModePos = "cepat".equals(prefs.getString("agent_mode", "hemat")) ? 1 : 0;
        agentModeBtns = new Button[2];
        agentCard.addView(segmented(new String[]{"Hemat", "Cepat"}, agentModePos, pos -> {
            agentModePos = pos;
            if (initializing) return;
            prefs.edit().putString("agent_mode", pos == 1 ? "cepat" : "hemat").apply();
            updateAgentModeDesc();
            refreshAgentUi();
        }, agentModeBtns));
        agentModeDesc = caption("");
        agentCard.addView(agentModeDesc);
        updateAgentModeDesc();

        batteryOverrideCheck = checkBox("Tetap jalan walau baterai <20% & tidak dicas");
        batteryOverrideCheck.setChecked(prefs.getBoolean("agent_battery_override", false));
        batteryOverrideCheck.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("agent_battery_override", checked).apply();
            refreshAgentUi();
        });
        agentCard.addView(batteryOverrideCheck);

        agentStatus = label("", 13, C_TEXT, false);
        agentStatus.setLineSpacing(0, 1.2f);
        agentStatus.setBackground(roundedStroke(C_SURFACE, 18, C_BORDER));
        agentStatus.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(agentStatus);

        LinearLayout ar = row();
        Button stopTaskBtn = button("Stop tugas", C_SURFACE2, C_TEXT);
        stopTaskBtn.setOnClickListener(v -> AgentService.requestStopCurrent(this));
        ar.addView(stopTaskBtn);
        Button clearTasksBtn = button("Bersihkan daftar tugas", C_SURFACE2, C_TEXT);
        clearTasksBtn.setOnClickListener(v -> {
            synchronized (AppState.LOCK) {
                JSONArray tasks = AgentService.loadTasks(this);
                JSONArray keep = new JSONArray();
                for (int i = 0; i < tasks.length(); i++) {
                    JSONObject t = tasks.optJSONObject(i);
                    if (t != null && ("queued".equals(t.optString("status"))
                            || "running".equals(t.optString("status")))) keep.put(t);
                }
                AgentService.saveTasks(this, keep);
            }
            refreshAgentUi();
        });
        ar.addView(clearTasksBtn);
        equalRow(ar);
        c.addView(ar);

        taskListText = label("", 12, C_MUTED, false);
        taskListText.setLineSpacing(0, 1.2f);
        taskListText.setBackground(roundedStroke(C_SURFACE, 18, C_BORDER));
        taskListText.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(taskListText);

        Button batteryBtn = button("Izinkan jalan di background (baterai)", C_SURFACE2, C_TEXT);
        batteryBtn.setOnClickListener(v -> requestBatteryExemption());
        c.addView(fullWidth(batteryBtn));
        Button notifBtn = button("Izinkan notifikasi", C_SURFACE2, C_TEXT);
        notifBtn.setOnClickListener(v -> requestNotificationPermission());
        c.addView(fullWidth(notifBtn));
        c.addView(caption("Notifikasi wajib untuk download/agent background (aturan Android). "
                + "Izin baterai membantu agent tidak dibunuh penghemat baterai HP. "
                + "Agent hanya menjawab tugas teks — tidak mengakses file/aplikasi lain."));
        return panelScroll(c);
    }

    private void requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 77);
        }
    }

    private void requestBatteryExemption() {
        try {
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            if (pm != null && pm.isIgnoringBatteryOptimizations(getPackageName())) {
                Toast.makeText(this, I18n.tr(this, "Sudah diizinkan jalan di background"), Toast.LENGTH_SHORT).show();
                return;
            }
            Intent i = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Exception e) {
            try {
                Intent i = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
                i.setData(Uri.parse("package:" + getPackageName()));
                startActivity(i);
            } catch (Exception ignored) {}
        }
    }

    // ================= pengaturan =================
    private void loadSettingsIntoUi() {
        // Migrasi sekali dari preset lama (base/model/key tidak hilang).
        providers.clear();
        providers.addAll(ProviderStore.load(this));
        activeProviderId = ProviderStore.activeId(this);
        ProviderStore.Provider loadedActive =
                ProviderStore.find(providers, activeProviderId);
        if (loadedActive == null || !loadedActive.can("Chat")) {
            ProviderStore.Provider firstChat = firstCapableProvider("Chat");
            activeProviderId = firstChat == null ? null : firstChat.id;
        }
        sanitizeCategoryCloudSources();
        providersLoaded = true;
        systemField.setText(prefs.getString("system",
                "Kamu asisten AI yang membantu. Jawab dalam Bahasa Indonesia yang jelas dan ramah, "
                        + "kecuali user meminta bahasa lain."));
        tempField.setText(prefs.getString("temperature", "0.7"));
        currentMode = prefs.getInt("mode", 0);
        refreshProviderList();
        updateStatusForMode();
    }

    private void saveAllSettings() {
        if (providersLoaded) {
            ProviderStore.save(this, providers, activeProviderId);
        }
        prefs.edit()
                .putInt("mode", currentMode)
                .putString("system", systemField == null ? ""
                        : systemField.getText().toString())
                .putString("temperature", tempField == null ? "0.7"
                        : tempField.getText().toString().trim())
                .apply();
    }

    private double temperature() {
        try {
            double t = Double.parseDouble(tempField.getText().toString().trim().replace(',', '.'));
            return Math.max(0.0, Math.min(2.0, t));
        } catch (Exception e) {
            return 0.7;
        }
    }

    private void updateStatusForMode() {
        if (modeChip != null && !"Chat".equals(composerCategory)) {
            // Chip model mengikuti kategori aktif (Cloud/Local-nya).
            String label = categorySourceLabel(composerCategory);
            if (label.length() > 34) label = label.substring(0, 33) + "…";
            modeChip.setText(label);
        } else if (modeChip != null) {
            if (currentMode == 1) {
                File f = currentModelFile();
                AppState.CatalogModel cm = f.exists()
                        ? AppState.catalogByFile(f.getName()) : null;
                String name = cm != null ? cm.name.replace(" Instruct", "")
                        .replace(" Q4_K_M", "").replace(" TQ2_0", "")
                        : (f.exists() ? f.getName() : "belum ada model");
                if (name.length() > 26) name = name.substring(0, 25) + "…";
                modeChip.setText("Local · " + name);
            } else {
                ProviderStore.Provider ap = activeProvider();
                if (ap == null) {
                    modeChip.setText(I18n.tr(this, "Belum ada provider"));
                } else {
                    String model = ap.model;
                    if (model.length() > 24) model = model.substring(0, 23) + "…";
                    modeChip.setText(ap.name
                            + (model.isEmpty() ? "" : " · " + model));
                }
            }
        }
        if (statusText == null) return;
        if (currentMode == 1 && !currentModelFile().exists()) {
            setStatusText(I18n.tr(this, "Model local belum ada. Buka menu, lalu Model Local untuk download."));
        } else if (statusText.getText().toString().startsWith("Model local belum ada")) {
            setStatusText(I18n.tr(this, ""));
        }
    }

    private String friendlyError(Exception e) {
        String m = e.getMessage();
        if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        if (m.contains("Unable to resolve host") || m.contains("UnknownHost")) {
            return m + "\n\nCek koneksi internet / Base URL. Untuk Ollama/LM Studio: "
                    + "HP dan PC harus satu WiFi, IP PC benar, dan server di PC sudah jalan.";
        }
        if (m.contains("Failed to connect") || m.contains("Connection refused")
                || m.contains("connect timed out") || m.contains("timed out")) {
            return m + "\n\nServer tidak terjangkau. Untuk LAN: cek IP PC, port "
                    + "(Ollama 11434 / LM Studio 1234), firewall PC, dan server-nya sudah dinyalakan "
                    + "(Ollama: OLLAMA_HOST=0.0.0.0; LM Studio: Start Server).";
        }
        return m;
    }

    private void showError(String msg) {
        dialog()
                .setTitle("Ada masalah")
                .setMessage(msg)
                .setPositiveButton("OK", null)
                .show();
    }

    // ================= multi-percakapan & bubble =================
    /** Muat store (termasuk migrasi riwayat lama) dan tentukan percakapan aktif. */
    private void initConversations() {
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(this);
        activeConversationId = ConversationStore.activeId(this, convs);
        if (activeConversationId == null && !convs.isEmpty()) {
            activeConversationId = convs.get(0).id;
        }
        ConversationStore.saveAll(this, convs, activeConversationId);
    }

    private ConversationStore.Conversation activeConversation(
            List<ConversationStore.Conversation> convs) {
        ConversationStore.Conversation c = ConversationStore.find(convs, activeConversationId);
        if (c == null && !convs.isEmpty()) {
            c = ConversationStore.sortedByUpdated(convs).get(0);
            activeConversationId = c.id;
        }
        return c;
    }

    /** Gambar ulang area chat dari percakapan aktif. */
    private void renderActiveConversation() {
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(this);
        ConversationStore.Conversation c = activeConversation(convs);
        history.clear();
        chatBox.removeAllViews();
        pendingAiBubble = null;
        if (c == null || c.messages.isEmpty()) {
            showWelcome();
            renderedCount = 0;
            renderedUpdated = c == null ? 0 : c.updated;
        } else {
            for (int i = 0; i < c.messages.size(); i++) {
                ConversationStore.Msg m = c.messages.get(i);
                history.add(m.toPair());
                addBubble(m.role, m.content,
                        new MessageRef(c.id, i, m.role, m.content, m.ts));
            }
            renderedCount = c.messages.size();
            renderedUpdated = c.updated;
        }
        renderedConversationId = activeConversationId;
        if (c != null) {
            String cat = CategoryLogic.normalizeCategory(c.category);
            if (!cat.equals(composerCategory)) setComposerCategory(cat, false);
            else updateStatusForMode();
        }
        // Placeholder tugas agent yang masih antri/berjalan untuk percakapan ini
        JSONArray tasks = AgentService.loadTasks(this);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            String st = t.optString("status", "");
            if (!"queued".equals(st) && !"running".equals(st)) continue;
            String taskConv = t.optString("conversation_id", "");
            if (!taskConv.isEmpty() && !taskConv.equals(activeConversationId)) continue;
            boolean isRunning = "running".equals(st);
            String partial = isRunning && AgentService.currentTaskId == t.optLong("id")
                    && !AgentService.currentPartial.isEmpty()
                    ? AgentService.currentPartial : t.optString("partial", "");
            long started = t.optLong("started_at", t.optLong("created", 0));
            pendingAiBubble = addBubble("assistant",
                    !partial.isEmpty() ? partial
                            : LocalGenLogic.stageText(LocalGenLogic.STAGE_PROMPT, 0, 0, 0,
                                    started > 0 ? System.currentTimeMillis() - started : 0));
            pendingAgentConversationId = activeConversationId;
        }
        updateSaveRevisionVisibility();
        scrollToBottom();
    }

    private void updateSaveRevisionVisibility() {
        restorePendingRevision();
        boolean show = pendingRevisedContent != null
                && activeConversationId != null
                && activeConversationId.equals(pendingRevisionConversationId);
        saveRevisionBtn.setVisibility(show ? View.VISIBLE : View.GONE);
    }

    /** Chat baru: percakapan lama tetap tersimpan, tidak dihapus. */
    private void startNewChat() {
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(this);
        ConversationStore.Conversation active = activeConversation(convs);
        if (active != null && active.isEmpty()) {
            setComposerCategory(CategoryLogic.CHAT);
            Toast.makeText(this, I18n.tr(this, "Ini sudah percakapan baru"), Toast.LENGTH_SHORT).show();
            closeDrawer();
            return;
        }
        ConversationStore.Conversation fresh =
                ConversationStore.newConversation(System.currentTimeMillis());
        convs.add(fresh);
        activeConversationId = fresh.id;
        ConversationStore.saveAll(this, convs, activeConversationId);
        clearAttachment();
        input.setText("");
        setStatusText(I18n.tr(this, ""));
        setComposerCategory(CategoryLogic.CHAT, false);
        renderActiveConversation();
        refreshConversationList();
    }

    private void openConversation(String convId, boolean closeDrawerAfter) {
        if (convId == null) return;
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(this);
        if (ConversationStore.find(convs, convId) == null) return;
        activeConversationId = convId;
        ConversationStore.saveAll(this, convs, activeConversationId);
        clearAttachment();
        applyActiveConversationCategory();
        renderActiveConversation();
        refreshConversationList();
        if (closeDrawerAfter) closeDrawer();
    }

    private String relativeTime(long ts) {
        if (ts <= 0) return "";
        long diff = System.currentTimeMillis() - ts;
        if (diff < 60_000) return "baru saja";
        if (diff < 3_600_000) return (diff / 60_000) + " mnt lalu";
        if (diff < 86_400_000) return (diff / 3_600_000) + " jam lalu";
        if (diff < 7L * 86_400_000) return (diff / 86_400_000) + " hari lalu";
        return new SimpleDateFormat("d MMM yyyy", new Locale("id", "ID"))
                .format(new Date(ts));
    }

    /** Daftar percakapan di drawer: list bersih + hairline, bukan tumpukan kartu. */
    private void refreshConversationList() {
        if (drawerConvBox == null) return;
        String query = drawerSearch == null ? ""
                : drawerSearch.getText().toString().trim().toLowerCase(Locale.ROOT);
        List<ConversationStore.Conversation> convs =
                ConversationStore.sortedByUpdated(ConversationStore.loadAll(this));
        drawerConvBox.removeAllViews();
        int shown = 0;
        for (ConversationStore.Conversation c : convs) {
            if (!ConversationStore.matches(c, query)) continue;
            shown++;
            boolean active = c.id.equals(activeConversationId);
            LinearLayout rowWrap = new LinearLayout(this);
            rowWrap.setOrientation(LinearLayout.VERTICAL);
            LinearLayout r = row();
            r.setPadding(dp(8), dp(10), dp(2), dp(10));
            r.setMinimumHeight(dp(56));
            if (active) r.setBackground(rounded(C_SURFACE2, 12));
            LinearLayout texts = new LinearLayout(this);
            texts.setOrientation(LinearLayout.VERTICAL);
            texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView title = label(c.title, 14, C_TEXT, active);
            title.setSingleLine(true);
            title.setEllipsize(android.text.TextUtils.TruncateAt.END);
            texts.addView(title);
            String meta = c.snippet();
            String when = relativeTime(c.updated);
            if (!when.isEmpty()) meta = when + " · " + meta;
            TextView sub = label(meta, 12, C_MUTED, false);
            sub.setSingleLine(true);
            sub.setEllipsize(android.text.TextUtils.TruncateAt.END);
            sub.setPadding(0, dp(2), 0, 0);
            texts.addView(sub);
            r.addView(texts);
            if (active) {
                View dot = new View(this);
                dot.setBackground(rounded(C_ACCENT, 999));
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
                dotLp.setMargins(dp(8), 0, dp(4), 0);
                dot.setLayoutParams(dotLp);
                r.addView(dot);
            }
            FrameLayout dots = iconButton(LineIconView.DOTS, Color.TRANSPARENT, C_MUTED);
            dots.setContentDescription("Opsi percakapan");
            final ConversationStore.Conversation conv = c;
            dots.setOnClickListener(v -> showConversationMenu(conv));
            r.addView(dots);
            r.setOnClickListener(v -> openConversation(conv.id, true));
            r.setOnLongClickListener(v -> { showConversationMenu(conv); return true; });
            rowWrap.addView(r);
            View line = new View(this);
            line.setBackgroundColor(C_BORDER);
            line.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, dp(1))));
            rowWrap.addView(line);
            drawerConvBox.addView(rowWrap);
        }
        if (shown == 0) {
            TextView empty = label(query.isEmpty()
                    ? "Belum ada percakapan tersimpan."
                    : "Tidak ada percakapan yang cocok.", 13, C_MUTED, false);
            empty.setPadding(dp(8), dp(14), dp(8), dp(14));
            drawerConvBox.addView(empty);
        }
    }

    private void showConversationMenu(ConversationStore.Conversation conv) {
        dialog()
                .setTitle(conv.title)
                .setItems(new String[]{"Buka", "Ganti nama", "Hapus"}, (d, which) -> {
                    if (which == 0) openConversation(conv.id, true);
                    else if (which == 1) renameConversation(conv);
                    else confirmDeleteConversation(conv);
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void renameConversation(ConversationStore.Conversation conv) {
        EditText field = field("Judul percakapan", false, false);
        field.setText(conv.title);
        field.setSelection(field.getText().length());
        LinearLayout wrap = new LinearLayout(this);
        wrap.setPadding(dp(20), dp(8), dp(20), 0);
        wrap.addView(field);
        dialog()
                .setTitle("Ganti nama percakapan")
                .setView(wrap)
                .setPositiveButton("Simpan", (d, w) -> {
                    String name = field.getText().toString().trim();
                    if (name.isEmpty()) return;
                    List<ConversationStore.Conversation> convs =
                            ConversationStore.loadAll(this);
                    ConversationStore.Conversation c =
                            ConversationStore.find(convs, conv.id);
                    if (c != null) {
                        c.title = name;
                        ConversationStore.saveAll(this, convs, activeConversationId);
                    }
                    refreshConversationList();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDeleteConversation(ConversationStore.Conversation conv) {
        dialog()
                .setTitle("Hapus percakapan ini?")
                .setMessage("\"" + conv.title + "\" dan " + conv.messages.size()
                        + " pesannya akan dihapus. Percakapan lain tidak terpengaruh.")
                .setPositiveButton("Hapus", (d, w) -> {
                    List<ConversationStore.Conversation> convs =
                            ConversationStore.loadAll(this);
                    boolean wasActive = conv.id.equals(activeConversationId);
                    convs.removeIf(c -> c.id.equals(conv.id));
                    if (convs.isEmpty()) {
                        convs.add(ConversationStore.newConversation(
                                System.currentTimeMillis()));
                    }
                    if (wasActive) {
                        activeConversationId =
                                ConversationStore.sortedByUpdated(convs).get(0).id;
                    }
                    ConversationStore.saveAll(this, convs, activeConversationId);
                    if (wasActive) {
                        applyActiveConversationCategory();
                        renderActiveConversation();
                    }
                    refreshConversationList();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void showWelcome() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(8), dp(40), dp(8), dp(16));
        TextView hi = label("Mau mulai dari mana?", 20, C_TEXT, true);
        box.addView(hi);
        TextView body = label("Tulis pesan di bawah, atau lampirkan file dan foto "
                + "lewat tombol +. Kategori (chat, suara, gambar, video) dipilih "
                + "di sebelah tombol +.",
                14, C_MUTED, false);
        body.setLineSpacing(0, 1.3f);
        body.setPadding(0, dp(8), 0, 0);
        box.addView(body);
        Button imp = button("Backup", C_SURFACE2, C_TEXT);
        imp.setOnClickListener(v -> { showPanel(backupPanel); refreshBackupSummary(); });
        box.addView(fullWidth(imp));
        box.addView(caption("Punya file backup? Buka Backup untuk mengimpor dan "
                + "memulihkan percakapan, pengaturan, dan model local."));
        chatBox.addView(box);
    }

    /** Identitas pesan untuk menu tahan lama; index -1 = bubble sementara. */
    private static final class MessageRef {
        final String conversationId;
        final int index;
        final String role;
        final String content;
        final long ts;

        MessageRef(String conversationId, int index, String role,
                   String content, long ts) {
            this.conversationId = conversationId;
            this.index = index;
            this.role = role == null ? "user" : role;
            this.content = content == null ? "" : content;
            this.ts = ts;
        }
    }

    private TextView addBubble(String role, String text) {
        return addBubble(role, text, null);
    }

    private TextView addBubble(String role, String text, MessageRef ref) {
        boolean user = "user".equals(role);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(user ? Gravity.END : Gravity.START);
        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(15);
        bubble.setLineSpacing(0, 1.22f);
        // Tahan lama membuka menu pesan aplikasi (Salin/Bagikan/dll).
        // Selectable bawaan dimatikan agar long-press tidak berhenti
        // di seleksi teks OEM tanpa opsi; Salin menyalin isi persis.
        bubble.setTextIsSelectable(false);
        // Bubble tidak boleh mengambil fokus IME dari composer.
        bubble.setFocusable(false);
        bubble.setFocusableInTouchMode(false);
        bubble.setBackground(user ? rounded(C_USER, 18) : rounded(C_AI, 18));
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels
                * (user ? 0.82 : 0.94));
        bubble.setMaxWidth(maxW);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
        bubble.setLayoutParams(lp);
        attachMessageLongPress(bubble, ref, role, () ->
                bubble.getText() == null ? "" : bubble.getText().toString());
        attachMessageLongPress(wrap, ref, role, () ->
                bubble.getText() == null ? "" : bubble.getText().toString());
        if (user) {
            wrap.addView(bubble);
        } else {
            // Pesan asisten: bubble + tombol Dengarkan (TTS perangkat).
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(bubble);
            Button listen = button("Dengarkan", Color.TRANSPARENT, C_MUTED);
            listen.setTextSize(12);
            listen.setMinHeight(dp(44));
            listen.setPadding(dp(12), dp(4), dp(12), dp(4));
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.setMargins(dp(6), 0, 0, dp(2));
            listen.setLayoutParams(llp);
            listen.setOnClickListener(v -> speakText(
                    bubble.getText() == null ? "" : bubble.getText().toString(),
                    listen));
            col.addView(listen);
            wrap.addView(col);
        }
        chatBox.addView(wrap);
        if (!user) {
            String[] result = MediaResultLogic.parseResult(text);
            if (result != null) {
                File f = new File(AppState.mediaDir(this), result[1]);
                if (f.exists()) addMediaBubble(f, ref);
            }
        }
        return bubble;
    }

    private interface TextSupplier { String get(); }

    private void attachMessageLongPress(View view, MessageRef ref,
                                        String role, TextSupplier text) {
        if (view == null) return;
        view.setLongClickable(true);
        view.setOnLongClickListener(v -> {
            v.performHapticFeedback(
                    android.view.HapticFeedbackConstants.LONG_PRESS);
            String content = ref != null ? ref.content
                    : (text == null ? "" : text.get());
            MessageRef shown = ref != null ? ref : new MessageRef(
                    activeConversationId, -1, role, content, 0);
            showMessageMenu(shown, null);
            return true;
        });
    }

    private void attachFileLongPress(View view, MessageRef ref, File file) {
        if (view == null || file == null) return;
        view.setLongClickable(true);
        view.setOnLongClickListener(v -> {
            v.performHapticFeedback(
                    android.view.HapticFeedbackConstants.LONG_PRESS);
            String content = ref != null ? ref.content
                    : MediaResultLogic.resultText(mediaKind(file),
                            file.getName());
            MessageRef shown = ref != null ? ref : new MessageRef(
                    activeConversationId, -1, "assistant", content, 0);
            showMessageMenu(shown, file);
            return true;
        });
    }

    private String mediaKind(File file) {
        String name = file == null ? "" : file.getName().toLowerCase(Locale.US);
        if (name.endsWith(".mp4")) return MediaResultLogic.KIND_VIDEO;
        if (name.endsWith(".wav") || name.endsWith(".mp3")
                || name.endsWith(".m4a") || name.endsWith(".ogg")) {
            return MediaResultLogic.KIND_AUDIO;
        }
        return MediaResultLogic.KIND_IMAGE;
    }

    /**
     * Menu tahan lama pesan: Salin/Bagikan teks persis, Simpan/Bagikan
     * untuk hasil file, Kirim ulang/Ulangi bila relevan, Hapus pesan
     * tersimpan. Dialog kustom hitam elegan yang sama dengan menu lain.
     */
    private void showMessageMenu(MessageRef ref, File file) {
        if (ref == null) return;
        String[] result = MediaResultLogic.parseResult(ref.content);
        File resultFile = file;
        if (resultFile == null && result != null) {
            File candidate = new File(AppState.mediaDir(this), result[1]);
            if (candidate.exists()) resultFile = candidate;
        }
        final File menuFile = resultFile;
        boolean busy = generating || mediaBusy
                || AgentService.hasPendingLocal(this);
        MessageRef stored = busy ? null : resolveStoredMessage(ref);
        boolean canRetry = false;
        if ("user".equals(ref.role)) {
            canRetry = MessageMenuLogic.canResend(ref.content);
        } else if (stored != null) {
            List<ConversationStore.Conversation> convs =
                    ConversationStore.loadAll(this);
            ConversationStore.Conversation conv =
                    ConversationStore.find(convs, stored.conversationId);
            canRetry = conv != null
                    && MessageMenuLogic.canRetry(conv.messages, stored.index);
        }
        List<String> labels = MessageMenuLogic.options(ref.role,
                stored != null, menuFile != null && menuFile.exists(),
                canRetry, busy);
        dialog()
                .setTitle("Opsi pesan")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String action = labels.get(which);
                    switch (action) {
                        case MessageMenuLogic.COPY:
                            copyMessageText(ref.content);
                            break;
                        case MessageMenuLogic.SHARE_TEXT:
                            shareMessageText(ref.content);
                            break;
                        case MessageMenuLogic.SAVE_FILE:
                            if (menuFile != null) {
                                saveMediaFileToGallery(menuFile, true);
                            }
                            break;
                        case MessageMenuLogic.SHARE_FILE:
                            if (menuFile != null) shareMediaFile(menuFile);
                            break;
                        case MessageMenuLogic.RESEND:
                            resendUserMessage(ref.content);
                            break;
                        case MessageMenuLogic.RETRY:
                        case MessageMenuLogic.RETRY_GENERATE:
                            retryAssistantMessage(stored);
                            break;
                        case MessageMenuLogic.DELETE:
                            confirmDeleteMessage(stored, menuFile != null);
                            break;
                        default:
                            break;
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Bubble sementara dicocokkan ke pesan tersimpan terakhir yang persis. */
    private MessageRef resolveStoredMessage(MessageRef ref) {
        if (ref == null || ref.conversationId == null) return null;
        List<ConversationStore.Conversation> convs =
                ConversationStore.loadAll(this);
        ConversationStore.Conversation conv =
                ConversationStore.find(convs, ref.conversationId);
        if (conv == null) return null;
        int index = MessageMenuLogic.findExactIndex(conv.messages,
                ref.index, ref.role, ref.content, ref.ts);
        if (index < 0) return null;
        ConversationStore.Msg msg = conv.messages.get(index);
        return new MessageRef(conv.id, index, msg.role, msg.content, msg.ts);
    }

    private void copyMessageText(String content) {
        ClipboardManager clipboard = (ClipboardManager)
                getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard == null) return;
        clipboard.setPrimaryClip(ClipData.newPlainText(
                "Mz Local Agent", content == null ? "" : content));
        Toast.makeText(this, I18n.tr(this, "Pesan tersalin"),
                Toast.LENGTH_SHORT).show();
    }

    private void shareMessageText(String content) {
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType("text/plain");
        intent.putExtra(Intent.EXTRA_TEXT, content == null ? "" : content);
        try {
            startActivity(Intent.createChooser(intent,
                    I18n.tr(this, "Bagikan pesan")));
        } catch (Exception e) {
            showError("Tidak ada aplikasi untuk membagikan pesan.");
        }
    }

    private void confirmDeleteMessage(MessageRef ref, boolean hasFile) {
        if (ref == null) return;
        String preview = ref.content.replace('\n', ' ').trim();
        if (preview.length() > 120) {
            preview = preview.substring(0, 117).trim() + "…";
        }
        dialog()
                .setTitle("Hapus pesan ini?")
                .setMessage("\"" + preview + "\" akan dihapus dari "
                        + "percakapan ini."
                        + (hasFile
                                ? " File hasilnya tetap ada di Galeri."
                                : ""))
                .setPositiveButton("Hapus", (d, w) -> deleteMessage(ref))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void deleteMessage(MessageRef ref) {
        if (generating || mediaBusy || AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu proses selesai dulu untuk menghapus pesan."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        List<ConversationStore.Conversation> convs =
                ConversationStore.loadAll(this);
        ConversationStore.Conversation conv =
                ConversationStore.find(convs, ref.conversationId);
        if (conv == null) return;
        int index = MessageMenuLogic.findExactIndex(conv.messages,
                ref.index, ref.role, ref.content, ref.ts);
        if (index < 0) {
            Toast.makeText(this, I18n.tr(this,
                    "Pesan sudah tidak ada di percakapan."),
                    Toast.LENGTH_SHORT).show();
            renderActiveConversation();
            return;
        }
        conv.messages.remove(index);
        conv.updated = System.currentTimeMillis();
        if (conv.messages.isEmpty()) conv.title = "Percakapan baru";
        ConversationStore.saveAll(this, convs, activeConversationId);
        if (conv.id.equals(activeConversationId)) {
            renderActiveConversation();
        }
        refreshConversationList();
        Toast.makeText(this, I18n.tr(this, "Pesan dihapus"),
                Toast.LENGTH_SHORT).show();
    }

    private void resendUserMessage(String content) {
        if (generating || mediaBusy || AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu proses selesai dulu untuk mengirim ulang."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        MessageMenuLogic.ResendPrompt resend =
                MessageMenuLogic.parseResend(content);
        if (resend == null) {
            Toast.makeText(this, I18n.tr(this,
                    "Pesan lampiran ini tidak bisa dikirim ulang dari teksnya saja."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        clearAttachment();
        setComposerCategory(resend.category);
        input.setText(resend.prompt);
        input.setSelection(input.getText().length());
        onComposerSend();
    }

    /**
     * Ulangi jawaban terakhir: pasangan prompt+ jawaban lama diganti
     * satu kiriman baru, jadi prompt user tidak dobel di riwayat.
     * Bila generate berikutnya dibatalkan di konfirmasi biaya, prompt
     * tetap ada di composer dan bisa dikirim manual.
     */
    private void retryAssistantMessage(MessageRef ref) {
        if (ref == null || generating || mediaBusy
                || AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu proses selesai dulu untuk mengulangi jawaban."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        List<ConversationStore.Conversation> convs =
                ConversationStore.loadAll(this);
        ConversationStore.Conversation conv =
                ConversationStore.find(convs, ref.conversationId);
        if (conv == null) return;
        int index = MessageMenuLogic.findExactIndex(conv.messages,
                ref.index, ref.role, ref.content, ref.ts);
        if (!MessageMenuLogic.canRetry(conv.messages, index)) {
            Toast.makeText(this, I18n.tr(this,
                    "Jawaban ini tidak bisa diulangi dari menu pesan."),
                    Toast.LENGTH_LONG).show();
            renderActiveConversation();
            return;
        }
        String prompt = conv.messages.get(index - 1).content;
        conv.messages.remove(index);
        conv.messages.remove(index - 1);
        conv.updated = System.currentTimeMillis();
        ConversationStore.saveAll(this, convs, activeConversationId);
        renderActiveConversation();
        refreshConversationList();
        resendUserMessage(prompt);
    }

    private void addInfoBubble(String text) {
        TextView t = label(text, 13, C_MUTED, false);
        t.setLineSpacing(0, 1.25f);
        t.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        t.setLayoutParams(lp);
        chatBox.addView(t);
    }

    /** Paksa ke bawah (aksi user: kirim, buka percakapan, chat baru). */
    private void scrollToBottom() {
        chatPinnedToBottom = true;
        if (chatScroll != null) {
            chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
        }
    }

    /**
     * Ke bawah hanya bila user sedang di dekat bawah. Streaming,
     * keyboard, dan status tidak menarik turun user yang membaca riwayat.
     */
    private void scrollToBottomIfPinned() {
        if (chatScroll == null) return;
        if (!KeyboardLayoutLogic.shouldAutoScroll(chatPinnedToBottom, false)) return;
        chatScroll.post(() -> chatScroll.fullScroll(View.FOCUS_DOWN));
    }

    // ================= Text to Speech bawaan perangkat =================
    /** Siapkan TTS perangkat (lazy). Bahasa mengikuti pengaturan UI. */
    private void ensureTts() {
        if (tts != null || ttsInitStarted) return;
        ttsInitStarted = true;
        try {
            tts = new TextToSpeech(this, status -> {
                ttsReady = status == TextToSpeech.SUCCESS;
                runOnUiThread(() -> {
                    if (ttsReady) {
                        applyTtsSettings();
                        populateTtsVoices();
                        if (ttsStatus != null) ttsStatus.setText(I18n.tr(this,
                                "TTS bawaan perangkat siap. Kualitas suara tergantung "
                                        + "mesin TTS dan data suara di HP ini."));
                    } else if (ttsStatus != null) {
                        ttsStatus.setText(I18n.tr(this,
                                "TTS bawaan perangkat tidak tersedia di HP ini. "
                                        + "Cek pengaturan Text-to-speech di sistem."));
                    }
                    refreshCategoryUi();
                });
            });
            tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
                @Override public void onStart(String utteranceId) {}
                @Override public void onDone(String utteranceId) {
                    onTtsFileUtterance(utteranceId, false);
                    if (utteranceId != null && utteranceId.startsWith("mz-sample-")) {
                        runOnUiThread(() -> {
                            if (sampleBtn != null) {
                                sampleBtn.setText(I18n.tr(MainActivity.this,
                                        "Putar sample"));
                                sampleBtn = null;
                            }
                            applyTtsSettings();
                        });
                    }
                    if (utteranceId != null && utteranceId.equals(speakingUtteranceId)) {
                        runOnUiThread(() -> resetSpeakingButton());
                    }
                    if (utteranceId != null
                            && utteranceId.equals(voiceLastAnswerUtteranceId)) {
                        runOnUiThread(() -> maybeContinueVoiceLoop());
                    }
                }
                @Override public void onError(String utteranceId) {
                    onTtsFileUtterance(utteranceId, true);
                    if (utteranceId != null && utteranceId.equals(speakingUtteranceId)) {
                        runOnUiThread(() -> resetSpeakingButton());
                    }
                }
                @Override public void onStop(String utteranceId, boolean interrupted) {
                    onTtsFileUtterance(utteranceId, true);
                    if (utteranceId != null && utteranceId.equals(speakingUtteranceId)) {
                        runOnUiThread(() -> resetSpeakingButton());
                    }
                }
            });
        } catch (Exception e) {
            ttsReady = false;
            if (ttsStatus != null) ttsStatus.setText(I18n.tr(this,
                    "TTS bawaan perangkat tidak tersedia di HP ini."));
        }
    }

    private Locale ttsLocale() {
        return I18n.ID.equals(I18n.lang(this))
                ? new Locale("id", "ID") : Locale.US;
    }

    private void applyTtsSettings() {
        if (!ttsReady || tts == null) return;
        try {
            int langResult = tts.setLanguage(ttsLocale());
            if ((langResult == TextToSpeech.LANG_MISSING_DATA
                    || langResult == TextToSpeech.LANG_NOT_SUPPORTED)
                    && ttsStatus != null) {
                ttsStatus.setText(I18n.tr(this,
                        "Data suara untuk bahasa UI belum ada di HP ini; "
                                + "memakai suara bawaan mesin TTS. Unduh data suara "
                                + "di pengaturan Text-to-speech sistem bila perlu."));
            }
            tts.setSpeechRate(CategoryLogic.percentToRate(prefs.getInt("tts_rate", 100)));
            tts.setPitch(CategoryLogic.percentToRate(prefs.getInt("tts_pitch", 100)));
            String savedVoice = prefs.getString("tts_voice", "");
            if (!savedVoice.isEmpty() && tts.getVoices() != null) {
                for (Voice v : tts.getVoices()) {
                    if (savedVoice.equals(v.getName())) { tts.setVoice(v); break; }
                }
            }
        } catch (Exception ignored) {}
    }

    private void populateTtsVoices() {
        if (tts == null) return;
        ttsVoices.clear();
        try {
            java.util.Set<Voice> voices = tts.getVoices();
            if (voices != null) {
                for (Voice v : voices) {
                    if (v.getLocale() == null
                            || v.isNetworkConnectionRequired()) continue;
                    String lang = v.getLocale().getLanguage();
                    // Suara Indonesia + English (bahasa katalog TTS).
                    if ("id".equals(lang) || "in".equals(lang)
                            || "en".equals(lang)) {
                        ttsVoices.add(v);
                    }
                }
                ttsVoices.sort((a, b) -> {
                    int byLang = a.getLocale().getLanguage()
                            .compareTo(b.getLocale().getLanguage());
                    return byLang != 0 ? byLang
                            : a.getName().compareToIgnoreCase(b.getName());
                });
            }
        } catch (Exception ignored) {}
        rebuildTtsVoiceList();
    }

    /**
     * Daftar suara perangkat dengan nama manusiawi
     * ("Indonesia — Suara 1"); nama teknis mesin hanya kecil di bawah
     * nama. Tiap suara ada tombol Putar sample.
     */
    private void rebuildTtsVoiceList() {
        if (ttsVoiceList == null) return;
        ttsVoiceList.removeAllViews();
        String saved = prefs.getString("tts_voice", "");
        ttsVoiceList.addView(ttsVoiceRow(
                I18n.tr(this, "Suara bawaan perangkat"),
                I18n.tr(this, "Pilihan otomatis mesin TTS HP"),
                saved.isEmpty(),
                () -> {
                    prefs.edit().remove("tts_voice").apply();
                    if (ttsReady && tts != null) {
                        try { tts.setVoice(null); } catch (Exception ignored) {}
                    }
                    rebuildTtsVoiceList();
                },
                btn -> speakVoiceSample(null, ttsLocale().getLanguage(), btn)));
        if (ttsVoices.isEmpty()) {
            ttsVoiceList.addView(caption(ttsReady
                    ? "Tidak ada suara offline Indonesia/English terdeteksi "
                            + "di mesin TTS HP ini."
                    : "Memuat daftar suara perangkat…"));
            refreshTtsVoiceToggle();
            return;
        }
        java.util.Map<String, Integer> counter = new java.util.HashMap<>();
        for (Voice voice : ttsVoices) {
            String lang = voice.getLocale().getLanguage();
            int index = counter.containsKey(lang) ? counter.get(lang) + 1 : 1;
            counter.put(lang, index);
            String human = CategoryLogic.voiceDisplayName(lang, index);
            ttsVoiceList.addView(ttsVoiceRow(human, voice.getName(),
                    voice.getName().equals(saved),
                    () -> {
                        prefs.edit().putString("tts_voice", voice.getName())
                                .apply();
                        if (ttsReady && tts != null) {
                            try { tts.setVoice(voice); }
                            catch (Exception ignored) {}
                        }
                        rebuildTtsVoiceList();
                    },
                    btn -> speakVoiceSample(voice, lang, btn)));
        }
        refreshTtsVoiceToggle();
    }

    private void refreshTtsVoiceToggle() {
        if (ttsVoiceToggleBtn == null) return;
        int n = ttsVoices == null ? 0 : ttsVoices.size();
        String saved = prefs.getString("tts_voice", "");
        String current = saved.isEmpty() ? "Suara bawaan perangkat" : saved;
        ttsVoiceToggleBtn.setText(I18n.tr(this, "Suara perangkat ("
                + n + " suara) · Dipakai: " + current
                + (ttsVoiceExpanded ? "  ▾" : "  ▸")));
    }

    private void refreshTtsCatalogToggle() {
        if (ttsCatalogToggleBtn == null) return;
        int n = 0;
        for (AppState.CatalogModel m : AppState.CATEGORY_CATALOG) {
            if (AppState.CAT_TTS.equals(m.category)) n++;
        }
        ttsCatalogToggleBtn.setText(I18n.tr(this,
                "Model suara Piper (" + n + ")"
                        + (ttsCatalogExpanded ? "  ▾" : "  ▸")));
    }

    private interface SampleClick { void run(Button btn); }

    private View ttsVoiceRow(String title, String subtitle, boolean selected,
                             Runnable onSelect, SampleClick onSample) {
        LinearLayout r = row();
        r.setMinimumHeight(dp(56));
        r.setPadding(dp(4), dp(6), dp(4), dp(6));
        if (selected) r.setBackground(rounded(C_SURFACE2, 12));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        texts.addView(label(title + (selected ? "  ·  Dipakai" : ""),
                14, C_TEXT, selected));
        TextView sub = label(subtitle, 11, C_MUTED, false);
        sub.setPadding(0, dp(2), 0, 0);
        texts.addView(sub);
        r.addView(texts);
        Button sample = button("Putar sample", C_SURFACE2, C_TEXT);
        sample.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        sample.setOnClickListener(v -> onSample.run(sample));
        r.addView(sample);
        r.setOnClickListener(v -> onSelect.run());
        return r;
    }

    /** Putar kalimat contoh dengan suara perangkat tertentu. */
    private void speakVoiceSample(Voice voice, String language, Button btn) {
        if (btn != null && btn == sampleBtn) {
            stopTts();
            btn.setText(I18n.tr(this, "Putar sample"));
            sampleBtn = null;
            applyTtsSettings();
            return;
        }
        ensureTts();
        if (!ttsReady || tts == null) {
            pollHandler.postDelayed(() -> {
                if (ttsReady) {
                    populateTtsVoices();
                    speakVoiceSample(voice, language, btn);
                } else {
                    Toast.makeText(this, I18n.tr(this,
                            "TTS bawaan perangkat belum siap di HP ini."),
                            Toast.LENGTH_LONG).show();
                }
            }, 700);
            return;
        }
        try {
            Locale locale = voice != null && voice.getLocale() != null
                    ? voice.getLocale()
                    : "en".equals(language) ? Locale.US
                    : new Locale("id", "ID");
            tts.setLanguage(locale);
            if (voice != null) tts.setVoice(voice);
            tts.setSpeechRate(CategoryLogic.percentToRate(
                    prefs.getInt("tts_rate", 100)));
            tts.setPitch(CategoryLogic.percentToRate(
                    prefs.getInt("tts_pitch", 100)));
        } catch (Exception ignored) {}
        if (sampleBtn != null) {
            sampleBtn.setText(I18n.tr(this, "Putar sample"));
        }
        sampleBtn = btn;
        if (btn != null) btn.setText(I18n.tr(this, "Berhenti"));
        tts.speak(ModelSampleLogic.TTS_SAMPLE_TEXT,
                TextToSpeech.QUEUE_FLUSH, null,
                "mz-sample-" + (++ttsSeq));
    }

    /**
     * Play model TTS local: langsung generate/mengucapkan persis
     * "hai aku ai agent mu siap melayani" dengan suara model Piper
     * itu lewat sherpa-onnx, bukan file contoh statis.
     */
    private void playLocalTtsModel(AppState.CatalogModel m, Button btn) {
        if (!AppState.packageComplete(m, modelsDir())) {
            Toast.makeText(this, I18n.tr(this,
                    "Download paket " + m.name + " dulu sampai lengkap."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        if (btn != null) {
            btn.setEnabled(false);
            btn.setText(I18n.tr(this, "Membuat audio…"));
        }
        float speed = CategoryLogic.percentToRate(
                prefs.getInt("tts_rate", 100));
        new Thread(() -> {
            File out = new File(getCacheDir(),
                    "piper-sample-" + m.id + ".wav");
            String fail = null;
            try {
                PiperTtsEngine.synthesize(this, m, modelsDir(),
                        ModelSampleLogic.ttsSampleForLanguage(
                                PiperTtsEngine.languageOf(m)), speed, out);
            } catch (Throwable e) {
                fail = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
            }
            final String failMsg = fail;
            runOnUiThread(() -> {
                if (btn != null) {
                    btn.setEnabled(true);
                    btn.setText(I18n.tr(this, "Play"));
                }
                if (failMsg != null) {
                    showError("Play " + m.name + " gagal: " + failMsg);
                    return;
                }
                toggleAudioFile(out, btn);
            });
        }).start();
    }

    private void resetSpeakingButton() {
        if (speakingBtn != null) {
            speakingBtn.setText(I18n.tr(this, "Dengarkan"));
            speakingBtn = null;
        }
        speakingUtteranceId = null;
    }

    /** Berhenti membaca (pesan lain / keluar aplikasi / tombol Berhenti). */
    private void stopTts() {
        if (tts != null) {
            try { tts.stop(); } catch (Exception ignored) {}
        }
        resetSpeakingButton();
    }

    /**
     * Baca teks dengan TTS perangkat. Pesan lain yang didengarkan
     * menghentikan yang sebelumnya (QUEUE_FLUSH). Tombol yang sama
     * berfungsi sebagai Berhenti.
     */
    private void speakText(String rawText, Button btn) {
        if (ttsFileChunks != null) {
            Toast.makeText(this, I18n.tr(this,
                    "Audio sebelumnya masih dibuat, tunggu sebentar."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (btn != null && btn == speakingBtn) {
            stopTts();
            return;
        }
        String text = CategoryLogic.cleanForSpeech(rawText);
        if (text.isEmpty()
                || text.startsWith("Agent mengetik")
                || text.startsWith("Agent is typing")
                || "…".equals(text)) {
            Toast.makeText(this, I18n.tr(this,
                    "Belum ada jawaban untuk didengarkan."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        ensureTts();
        if (!ttsReady || tts == null) {
            // Mesin sedang disiapkan: coba sekali lagi sebentar lagi.
            pollHandler.postDelayed(() -> {
                if (ttsReady) speakText(rawText, btn);
                else Toast.makeText(this, I18n.tr(this,
                        "TTS bawaan perangkat belum siap di HP ini."),
                        Toast.LENGTH_LONG).show();
            }, 700);
            return;
        }
        applyTtsSettings();
        resetSpeakingButton();
        speakingBtn = btn;
        if (btn != null) btn.setText(I18n.tr(this, "Berhenti"));
        List<String> chunks = CategoryLogic.speechChunks(text, 3200);
        String baseId = "mz-tts-" + (++ttsSeq);
        speakingUtteranceId = baseId + "-" + (chunks.size() - 1);
        for (int i = 0; i < chunks.size(); i++) {
            tts.speak(chunks.get(i),
                    i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD,
                    null, baseId + "-" + i);
        }
    }

    // ---- Text to Speech jadi file audio di percakapan ----
    private List<String> ttsFileChunks;
    private List<File> ttsFileParts;
    private int ttsFileIndex = 0;
    private String ttsFileConvId;
    private TextView ttsFileBubble;
    private String ttsFileBaseId;

    /**
     * Kategori Text to Speech: sintesis ke file WAV (synthesizeToFile)
     * di folder media, lalu nempel di chat sebagai file audio yang
     * bisa diputar/disimpan/dibagikan + masuk Galeri/backup.
     * Teks panjang dipotong per potongan lalu WAV-nya digabung.
     */
    private void synthesizeTtsToChat(String rawText, String displayText) {
        String text = CategoryLogic.cleanForSpeech(rawText);
        if (text.isEmpty()) {
            Toast.makeText(this, I18n.tr(this,
                    "Belum ada teks untuk dijadikan audio."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (ttsFileChunks != null) {
            Toast.makeText(this, I18n.tr(this,
                    "Audio sebelumnya masih dibuat, tunggu sebentar."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String ttsSource = categorySource(AppState.CAT_TTS);
        if (ttsSource.startsWith("cloud:")) {
            ProviderStore.Provider prov = categoryProvider(AppState.CAT_TTS);
            if (prov == null) {
                offerSuitableModel(AppState.CAT_TTS,
                        "Belum ada provider TTS cloud yang mampu");
                return;
            }
            if (providerKeyEmpty(prov)) {
                dialog().setTitle("API key kosong")
                        .setMessage("Isi API key " + prov.name + " dulu.")
                        .setPositiveButton("Edit provider", (d, w) ->
                                showProviderEdit(prov.copy(), false))
                        .setNegativeButton("Batal", null)
                        .show();
                return;
            }
            Runnable go = () -> synthesizeCloudTtsToChat(prov, text, displayText);
            if (mediaCostCheck != null && mediaCostCheck.isChecked()) {
                dialog().setTitle("Konfirmasi biaya")
                        .setMessage("TTS cloud lewat " + prov.name + " ("
                                + prov.modelFor(AppState.CAT_TTS) + ").\n"
                                + "Kuota: "
                                + ProviderCatalog.quotaNote(prov.kind)
                                + "\n\nLanjut?")
                        .setPositiveButton("Lanjut", (d, w) -> go.run())
                        .setNegativeButton("Batal", null)
                        .show();
            } else {
                go.run();
            }
            return;
        }
        if (ttsSource.startsWith("local:")
                && !"local:device".equals(ttsSource)) {
            AppState.CatalogModel piper = null;
            for (AppState.CatalogModel c : AppState.allCatalog()) {
                if (c.id.equals(ttsSource.substring(6))) { piper = c; break; }
            }
            if (piper != null && piper.engineReady
                    && AppState.packageComplete(piper, modelsDir())) {
                synthesizePiperTtsToChat(piper, text, displayText);
                return;
            }
            Toast.makeText(this, I18n.tr(this,
                    "Model Piper belum lengkap, memakai TTS bawaan "
                            + "perangkat."),
                    Toast.LENGTH_LONG).show();
            setCategorySource(AppState.CAT_TTS, "local:device");
        }
        ensureTts();
        if (!ttsReady || tts == null) {
            pollHandler.postDelayed(() -> {
                if (ttsReady) synthesizeTtsToChat(rawText, displayText);
                else Toast.makeText(this, I18n.tr(this,
                        "TTS bawaan perangkat belum siap di HP ini."),
                        Toast.LENGTH_LONG).show();
            }, 700);
            return;
        }
        stopTts();
        stopAudioFile();
        applyTtsSettings();
        // Local TTS suara perangkat; Piper ditangani di atas.
        final String convId = activeConversationId;
        history.add(new String[]{"user", displayText});
        ConversationStore.appendMessage(this, convId, "user", displayText);
        addBubble("user", displayText);
        ttsFileBubble = addBubble("assistant",
                I18n.tr(this, "Membuat audio…"));
        scrollToBottom();
        ttsFileConvId = convId;
        ttsFileChunks = CategoryLogic.speechChunks(text, 3000);
        ttsFileParts = new ArrayList<>();
        ttsFileIndex = 0;
        ttsFileBaseId = "mz-ttsfile-" + (++ttsSeq);
        synthesizeNextTtsChunk();
    }

    /** TTS Piper offline: hasil WAV ditempel ke chat + Galeri. */
    private void synthesizePiperTtsToChat(AppState.CatalogModel piper,
                                          String text, String displayText) {
        if (mediaBusy) {
            Toast.makeText(this, I18n.tr(this,
                    "Media sedang diproses, tunggu sebentar"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        stopTts();
        stopAudioFile();
        final String convId = activeConversationId;
        history.add(new String[]{"user", displayText});
        ConversationStore.appendMessage(this, convId, "user", displayText);
        addBubble("user", displayText);
        TextView bubble = addBubble("assistant",
                I18n.tr(this, "Membuat audio via " + piper.name + "…"));
        scrollToBottom();
        mediaBusy = true;
        float speed = CategoryLogic.percentToRate(
                prefs.getInt("tts_rate", 100));
        new Thread(() -> {
            File saved = null;
            String fail = null;
            try {
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss",
                        Locale.US).format(new Date());
                saved = new File(AppState.mediaDir(this),
                        "audio-" + stamp + ".wav");
                PiperTtsEngine.synthesize(this, piper, modelsDir(),
                        text, speed, saved);
            } catch (Throwable e) {
                fail = e.getMessage() == null
                        ? e.getClass().getSimpleName() : e.getMessage();
                if (saved != null) saved.delete();
                saved = null;
            }
            final File out = saved;
            final String failMsg = fail;
            runOnUiThread(() -> {
                mediaBusy = false;
                if (out == null) {
                    String msg = I18n.tr(this, "Membuat file audio gagal: ")
                            + failMsg;
                    ConversationStore.appendMessage(this, convId,
                            "assistant", msg);
                    if (convId != null && convId.equals(activeConversationId)) {
                        bubble.setText(msg);
                        history.add(new String[]{"assistant", msg});
                    }
                    return;
                }
                lastMediaFile = out;
                String doneText = MediaResultLogic.resultText(
                        MediaResultLogic.KIND_AUDIO, out.getName());
                ConversationStore.appendMessage(this, convId,
                        "assistant", doneText);
                if (convId != null && convId.equals(activeConversationId)) {
                    bubble.setText(doneText);
                    history.add(new String[]{"assistant", doneText});
                    addMediaBubble(out);
                    scrollToBottomIfPinned();
                }
                refreshConversationList();
            });
        }).start();
    }

    /** TTS cloud: chunk, gabung WAV/MP3, tempel ke chat + Galeri. */
    private void synthesizeCloudTtsToChat(ProviderStore.Provider prov,
                                          String text, String displayText) {
        if (mediaBusy) {
            Toast.makeText(this, I18n.tr(this,
                    "Media sedang diproses, tunggu sebentar"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        stopTts();
        stopAudioFile();
        final String convId = activeConversationId;
        history.add(new String[]{"user", displayText});
        ConversationStore.appendMessage(this, convId, "user", displayText);
        addBubble("user", displayText);
        TextView bubble = addBubble("assistant",
                I18n.tr(this, "Membuat audio via " + prov.name + "…"));
        scrollToBottom();
        mediaBusy = true;
        String key = ProviderStore.key(this, prov);
        new Thread(() -> {
            File saved = null;
            String fail = null;
            try {
                java.util.List<byte[]> parts = new java.util.ArrayList<>();
                String ext = "mp3";
                for (String chunk : CategoryLogic.speechChunks(text, 2500)) {
                    MediaApi.AudioResult audio = MediaApi.synthesizeSpeech(
                            prov.kind, prov.base, key,
                            prov.modelFor(AppState.CAT_TTS), prov.voice, chunk);
                    parts.add(audio.bytes);
                    ext = audio.extension;
                }
                byte[] merged;
                if ("wav".equals(ext)) {
                    merged = MediaResultLogic.mergeWav(parts);
                    if (merged == null) {
                        throw new Exception("hasil WAV cloud tidak dikenal");
                    }
                } else {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    for (byte[] part : parts) bos.write(part);
                    merged = bos.toByteArray();
                }
                saved = saveSampleFile("audio", ext, merged);
            } catch (Exception e) {
                fail = friendlyError(e);
            }
            final File out = saved;
            final String failMsg = fail;
            runOnUiThread(() -> {
                mediaBusy = false;
                if (out == null) {
                    String msg = I18n.tr(this, "TTS cloud gagal: ") + failMsg;
                    ConversationStore.appendMessage(this, convId,
                            "assistant", msg);
                    if (convId != null && convId.equals(activeConversationId)) {
                        bubble.setText(msg);
                        history.add(new String[]{"assistant", msg});
                    }
                    return;
                }
                lastMediaFile = out;
                String doneText = MediaResultLogic.resultText(
                        MediaResultLogic.KIND_AUDIO, out.getName());
                ConversationStore.appendMessage(this, convId,
                        "assistant", doneText);
                if (convId != null && convId.equals(activeConversationId)) {
                    bubble.setText(doneText);
                    history.add(new String[]{"assistant", doneText});
                    addMediaBubble(out);
                    scrollToBottomIfPinned();
                }
                refreshConversationList();
            });
        }).start();
    }

    private void synthesizeNextTtsChunk() {
        if (ttsFileChunks == null) return;
        if (ttsFileIndex >= ttsFileChunks.size()) {
            finishTtsFile(null);
            return;
        }
        File part = new File(getCacheDir(),
                ttsFileBaseId + "-" + ttsFileIndex + ".wav");
        ttsFileParts.add(part);
        int result;
        try {
            result = tts.synthesizeToFile(ttsFileChunks.get(ttsFileIndex),
                    null, part, ttsFileBaseId + "-" + ttsFileIndex);
        } catch (Exception e) {
            result = TextToSpeech.ERROR;
        }
        if (result != TextToSpeech.SUCCESS) {
            finishTtsFile("Mesin TTS menolak sintesis ke file di HP ini.");
        }
    }

    /** Dipanggil listener utterance untuk id mz-ttsfile-*. */
    private void onTtsFileUtterance(String utteranceId, boolean error) {
        if (ttsFileBaseId == null || utteranceId == null
                || !utteranceId.startsWith(ttsFileBaseId)) return;
        runOnUiThread(() -> {
            if (error) {
                finishTtsFile("Sintesis audio gagal di mesin TTS HP ini.");
                return;
            }
            ttsFileIndex++;
            synthesizeNextTtsChunk();
        });
    }

    private void finishTtsFile(String error) {
        List<File> parts = ttsFileParts;
        String convId = ttsFileConvId;
        TextView bubble = ttsFileBubble;
        ttsFileChunks = null;
        ttsFileParts = null;
        ttsFileConvId = null;
        ttsFileBubble = null;
        ttsFileBaseId = null;
        if (error != null) {
            if (parts != null) for (File f : parts) f.delete();
            String msg = I18n.tr(this, error);
            ConversationStore.appendMessage(this, convId, "assistant", msg);
            if (convId != null && convId.equals(activeConversationId)) {
                if (bubble != null) bubble.setText(msg);
                history.add(new String[]{"assistant", msg});
                scrollToBottomIfPinned();
            }
            return;
        }
        new Thread(() -> {
            File out = null;
            String fail = null;
            try {
                List<byte[]> wavParts = new ArrayList<>();
                for (File f : parts) {
                    wavParts.add(java.nio.file.Files.readAllBytes(f.toPath()));
                }
                byte[] merged = MediaResultLogic.mergeWav(wavParts);
                if (merged == null || merged.length == 0) {
                    throw new Exception("hasil sintesis kosong/format tidak dikenal");
                }
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                        .format(new Date());
                out = new File(AppState.mediaDir(this), "audio-" + stamp + ".wav");
                try (FileOutputStream fos = new FileOutputStream(out)) {
                    fos.write(merged);
                }
            } catch (Exception e) {
                fail = e.getMessage();
            } finally {
                for (File f : parts) f.delete();
            }
            final File saved = out;
            final String failMsg = fail;
            runOnUiThread(() -> {
                if (saved == null) {
                    String msg = I18n.tr(this, "Membuat file audio gagal: ")
                            + failMsg;
                    ConversationStore.appendMessage(this, convId,
                            "assistant", msg);
                    if (convId != null && convId.equals(activeConversationId)) {
                        if (bubble != null) bubble.setText(msg);
                        history.add(new String[]{"assistant", msg});
                    }
                    return;
                }
                lastMediaFile = saved;
                String doneText = MediaResultLogic.resultText(
                        MediaResultLogic.KIND_AUDIO, saved.getName());
                ConversationStore.appendMessage(this, convId,
                        "assistant", doneText);
                if (convId != null && convId.equals(activeConversationId)) {
                    if (bubble != null) bubble.setText(doneText);
                    history.add(new String[]{"assistant", doneText});
                    addMediaBubble(saved);
                    scrollToBottomIfPinned();
                }
                refreshConversationList();
            });
        }).start();
    }

    // ================= pemilih kategori composer =================
    // Kategori dipilih lewat ikon di sebelah tombol + (sheet grid
    // berikon); generate jalan dari composer, pengaturan Gambar &
    // Video ada di menu Provider, hasil di Galeri.
    private static final String[] COMPOSER_CATEGORIES = {
            "Chat", AppState.CAT_TTS, AppState.CAT_T2V, AppState.CAT_T2I,
            AppState.CAT_I2I, AppState.CAT_I2T, AppState.CAT_V2T};
    private static final int[] COMPOSER_CATEGORY_ICONS = {
            LineIconView.CHAT_BUBBLE, LineIconView.WAVE, LineIconView.VIDEO,
            LineIconView.IMAGE, LineIconView.IMAGE_EDIT,
            LineIconView.IMAGE_TEXT, LineIconView.VIDEO_TEXT};

    private int categoryIcon(String category) {
        if (AppState.CAT_OMNI.equals(category)) return LineIconView.CHIP;
        for (int i = 0; i < COMPOSER_CATEGORIES.length; i++) {
            if (COMPOSER_CATEGORIES[i].equals(category)) {
                return COMPOSER_CATEGORY_ICONS[i];
            }
        }
        return LineIconView.CHAT_BUBBLE;
    }

    /**
     * Pemilih kategori: sheet bawah grid kartu 2 kolom berikon garis
     * (Chat lebar penuh di atas), nama hanya di sini, status aktif
     * jelas (bingkai aksen + titik), tanpa teks penjelasan.
     */
    private void showCategoryPicker() {
        if (categorySheetOverlay == null) {
            categorySheetOverlay = buildCategorySheet();
            rootFrame.addView(categorySheetOverlay);
        }
        refreshCategorySheet();
        refreshCategoryModelRows();
        categorySheetOverlay.setAlpha(0f);
        categorySheetOverlay.setVisibility(View.VISIBLE);
        categorySheetOverlay.animate().alpha(1f).setDuration(160).start();
        if (categorySheet != null) {
            categorySheet.setTranslationY(dp(48));
            categorySheet.animate().translationY(0).setDuration(200).start();
        }
    }

    private void hideCategoryPicker() {
        if (categorySheetOverlay != null) fadeOut(categorySheetOverlay);
    }

    private View buildCategorySheet() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.parseColor("#B3000000"));
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> hideCategoryPicker());
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.parseColor("#111113"));
        sheetBg.setCornerRadii(new float[]{dp(24), dp(24), dp(24), dp(24),
                0, 0, 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(16), dp(10), dp(16), dp(20));
        sheet.setClickable(true);
        categorySheet = sheet;

        View handle = new View(this);
        handle.setBackground(rounded(C_BORDER, 999));
        LinearLayout.LayoutParams handleLp = new LinearLayout.LayoutParams(
                dp(40), dp(4));
        handleLp.gravity = Gravity.CENTER_HORIZONTAL;
        handleLp.setMargins(0, 0, 0, dp(12));
        handle.setLayoutParams(handleLp);
        sheet.addView(handle);
        TextView title = label("Kategori", 16, C_TEXT, true);
        title.setPadding(dp(2), 0, 0, dp(10));
        sheet.addView(title);

        categoryGridBox = new LinearLayout(this);
        categoryGridBox.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(categoryGridBox);
        sheetModelRow = label("", 13, C_MUTED, false);
        sheetModelRow.setBackground(roundedStroke(C_SURFACE, 14, C_BORDER));
        sheetModelRow.setPadding(dp(14), dp(14), dp(14), dp(14));
        sheetModelRow.setMinHeight(dp(52));
        LinearLayout.LayoutParams smrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        smrLp.setMargins(dp(4), dp(8), dp(4), 0);
        sheetModelRow.setLayoutParams(smrLp);
        sheetModelRow.setOnClickListener(v ->
                showCategoryModelPicker(composerCategory));
        sheet.addView(sheetModelRow);

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        overlay.addView(sheet, slp);
        return overlay;
    }

    private void refreshCategorySheet() {
        if (categoryGridBox == null) return;
        categoryGridBox.removeAllViews();
        // Chat lebar penuh, sisanya grid 2 kolom.
        categoryGridBox.addView(categoryCard(COMPOSER_CATEGORIES[0], true));
        for (int i = 1; i < COMPOSER_CATEGORIES.length; i += 2) {
            LinearLayout row = row();
            row.addView(categoryCard(COMPOSER_CATEGORIES[i], false));
            if (i + 1 < COMPOSER_CATEGORIES.length) {
                row.addView(categoryCard(COMPOSER_CATEGORIES[i + 1], false));
            } else {
                View spacer = new View(this);
                spacer.setLayoutParams(new LinearLayout.LayoutParams(0, 1, 1f));
                row.addView(spacer);
            }
            categoryGridBox.addView(row);
        }
    }

    private View categoryCard(String category, boolean wide) {
        boolean active = category.equals(composerCategory);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(wide ? LinearLayout.HORIZONTAL
                : LinearLayout.VERTICAL);
        card.setGravity(wide ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
        GradientDrawable bg = roundedStroke(
                active ? C_SURFACE2 : C_SURFACE, 18,
                active ? C_ACCENT : C_BORDER);
        if (active) bg.setStroke(Math.max(1, dp(2)), C_ACCENT);
        card.setBackground(bg);
        card.setPadding(dp(14), dp(14), dp(14), dp(14));
        card.setMinimumHeight(dp(wide ? 64 : 96));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                wide ? ViewGroup.LayoutParams.MATCH_PARENT : 0,
                ViewGroup.LayoutParams.WRAP_CONTENT, wide ? 0f : 1f);
        lp.setMargins(dp(4), dp(4), dp(4), dp(4));
        card.setLayoutParams(lp);
        card.setContentDescription(category);

        FrameLayout iconWrap = new FrameLayout(this);
        iconWrap.setBackground(rounded(active ? C_ACCENT : C_SURFACE2, 999));
        int wrapSize = dp(48);
        iconWrap.setLayoutParams(new LinearLayout.LayoutParams(wrapSize, wrapSize));
        LineIconView icon = new LineIconView(this, categoryIcon(category),
                active ? Color.WHITE : C_TEXT);
        iconWrap.addView(icon, new FrameLayout.LayoutParams(dp(28), dp(28),
                Gravity.CENTER));
        card.addView(iconWrap);

        TextView name = label(category, 14, C_TEXT, active);
        name.setGravity(wide ? Gravity.START : Gravity.CENTER);
        name.setPadding(wide ? dp(14) : 0, wide ? 0 : dp(10), 0, 0);
        if (wide) {
            name.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        card.addView(name);
        if (active) {
            TextView dot = label("\u25CF", 12, C_ACCENT, false);
            if (!wide) dot.setPadding(0, dp(4), 0, 0);
            card.addView(dot);
        }
        card.setOnClickListener(v -> {
            hideCategoryPicker();
            setComposerCategory(category);
        });
        return card;
    }

    // ================= pemilih model per kategori (Cloud / Local) =================
    // Pilihan tersimpan per kategori: "cloud:<providerId|fal>" atau
    // "local:<modelId|file|device>". Chat benar-benar memakai pilihan
    // itu (provider aktif / model local aktif). Model kategori yang
    // mesin local-nya belum bisa jalan TIDAK bisa dipilih aktif;
    // pilihan lama seperti itu dialihkan otomatis (migrasi).
    private final java.util.Map<String, TextView> categoryModelRows =
            new java.util.HashMap<>();
    private TextView sheetModelRow;

    private String categorySource(String category) {
        String saved = prefs.getString(
                CategoryLogic.categorySourceKey(category), "");
        if (!saved.isEmpty()) return saved;
        return CategoryLogic.defaultCategorySource(category);
    }

    private void setCategorySource(String category, String source) {
        // Model yang mesinnya belum bisa jalan tidak boleh dipilih
        // aktif: alihkan ke jalur berfungsi dengan penjelasan.
        if (source != null && source.startsWith("local:")
                && !"local:device".equals(source)
                && !"Chat".equals(category)) {
            String id = source.substring(6);
            AppState.CatalogModel m = null;
            for (AppState.CatalogModel c : AppState.allCatalog()) {
                if (c.id.equals(AppState.legacyPackageId(id))) { m = c; break; }
            }
            if (m == null || !m.engineReady) {
                source = AppState.fallbackCategorySource(this, category);
                Toast.makeText(this, I18n.tr(this,
                        (m != null ? m.name : id)
                                + " belum bisa dipakai (mesin belum "
                                + "dibundel). Dipakai "
                                + AppState.workingPathText(category) + "."),
                        Toast.LENGTH_LONG).show();
            }
        }
        prefs.edit().putString(
                CategoryLogic.categorySourceKey(category), source).apply();
        refreshCategoryModelRows();
        updateStatusForMode();
    }

    /** Label ringkas pilihan model kategori, mis. "Cloud · OpenRouter". */
    private String categorySourceLabel(String category) {
        String source = categorySource(category);
        if ("Chat".equals(category) && !prefs.contains(
                CategoryLogic.categorySourceKey(category))) {
            if (currentMode == 1) {
                File f = currentModelFile();
                AppState.CatalogModel cm = f.exists()
                        ? AppState.catalogByFile(f.getName()) : null;
                return "Local · " + (cm != null ? cm.name
                        : f.exists() ? f.getName() : "belum ada model");
            }
            ProviderStore.Provider ap = activeProvider();
            return "Cloud · " + (ap == null ? "belum ada provider" : ap.name);
        }
        if (source.startsWith("cloud:")) {
            String id = source.substring(6);
            if ("fal".equals(id)) return "Cloud · fal.ai";
            ProviderStore.Provider p = categoryProvider(category);
            if (p != null) {
                String model = p.modelFor(category);
                return "Cloud · " + p.name
                        + (model.isEmpty() ? "" : " · " + model);
            }
            return "Cloud · belum ada provider yang mampu kategori ini";
        }
        if (source.startsWith("local:")) {
            String id = source.substring(6);
            if ("device".equals(id)) return "Local · TTS perangkat";
            AppState.CatalogModel m = null;
            for (AppState.CatalogModel c : AppState.allCatalog()) {
                if (c.id.equals(id) || c.file.equals(id)) { m = c; break; }
            }
            return "Local · " + (m != null ? m.name : id);
        }
        return source;
    }

    /** Baris "Model: Cloud/Local · X" yang membuka pemilih kategori. */
    private View categoryModelRow(String category) {
        LinearLayout card = card();
        LinearLayout r = row();
        r.setMinimumHeight(dp(52));
        TextView label = label("Model", 14, C_TEXT, true);
        r.addView(label);
        TextView value = label("", 13, C_MUTED, false);
        value.setSingleLine(true);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        value.setPadding(dp(12), 0, dp(8), 0);
        value.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r.addView(value);
        LineIconView chev = new LineIconView(this, LineIconView.CHEVRON, C_MUTED);
        chev.setLayoutParams(new LinearLayout.LayoutParams(dp(20), dp(20)));
        r.addView(chev);
        card.addView(r);
        categoryModelRows.put(category, value);
        card.setOnClickListener(v -> showCategoryModelPicker(category));
        value.setText(categorySourceLabel(category));
        return card;
    }

    private void refreshCategoryModelRows() {
        for (java.util.Map.Entry<String, TextView> e
                : categoryModelRows.entrySet()) {
            e.getValue().setText(categorySourceLabel(e.getKey()));
        }
        if (sheetModelRow != null) {
            sheetModelRow.setText("Model · "
                    + categorySourceLabel(composerCategory));
        }
    }

    /** Terdownload = paket lengkap, semua file ada+valid. */
    private boolean catalogDownloaded(AppState.CatalogModel m) {
        return AppState.packageComplete(m, modelsDir());
    }

    /** Buka Model Local langsung ke seksi kategori ini. */
    private void openModelLocalCategory(String category) {
        hideCategoryPicker();
        showPanel(localPanel);
        sectionUserToggled.add(category);
        setSectionOpen(category, true);
        refreshSectionDefaults();
        setSectionOpen(category, true);
        refreshLocalStatus();
        refreshDownloadUi();
    }

    /**
     * Baris Local satu model kategori: SELALU ditampilkan walau belum
     * didownload/mesin belum siap, dengan status jujur. Ketuk membuka
     * Model Local seksi kategori itu untuk download/lengkapi; model
     * yang mesinnya belum bisa jalan tidak pernah terpilih aktif.
     */
    private View localCategoryModelRow(AppState.CatalogModel m,
                                       String category, boolean prefix,
                                       Runnable dismiss) {
        boolean complete = catalogDownloaded(m);
        boolean partial = !complete
                && AppState.packageBytes(m, modelsDir()) > 0;
        boolean usable = complete && m.engineReady;
        boolean selected = ("local:" + m.id).equals(categorySource(category));
        String status = complete ? "terdownload lengkap"
                : partial ? "paket belum lengkap"
                : "belum didownload";
        String action = usable ? "ketuk untuk memakai"
                : complete ? "lihat di Model Local"
                : partial ? "ketuk untuk lengkapi di Model Local"
                : "ketuk untuk download di Model Local";
        return modePickerRow((prefix ? "Local · " : "") + m.name,
                humanSize(m.size) + " · " + status
                        + (m.engineReady ? "" : " · belum bisa dipakai")
                        + " · " + action,
                selected, () -> {
                    dismiss.run();
                    if (usable) {
                        setCategorySource(category, "local:" + m.id);
                        refreshCategoryModelRows();
                        refreshCategoryUi();
                        return;
                    }
                    openModelLocalCategory(category);
                    if (!m.engineReady) {
                        Toast.makeText(this, I18n.tr(this,
                                m.name + " belum bisa dipakai (mesin belum "
                                        + "dibundel). Download/lengkapi paketnya "
                                        + "di sini; yang berfungsi sekarang: "
                                        + AppState.workingPathText(category) + "."),
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    /**
     * Baris Cloud pemilih kategori: HANYA provider yang mampu
     * kategori ini, plus preset mampu yang belum ditambah (ketuk =
     * tambah provider itu). API key kosong tetap tampil dengan status.
     */
    private void addCloudProviderRows(LinearLayout box, String category,
                                      String current, boolean prefix,
                                      Runnable dismiss) {
        boolean anySaved = false;
        for (ProviderStore.Provider prov : providers) {
            if (!prov.can(category)) continue;
            anySaved = true;
            boolean selected = ("cloud:" + prov.id).equals(current)
                    || ("Chat".equals(category) && currentMode == 0
                            && prov.id.equals(activeProviderId)
                            && !prefs.contains(CategoryLogic
                                    .categorySourceKey(category)));
            box.addView(modePickerRow(
                    (prefix ? "Cloud · " : "") + prov.name,
                    providerSubtitle(prov, category), selected, () -> {
                        dismiss.run();
                        setCategorySource(category, "cloud:" + prov.id);
                        if ("Chat".equals(category)) {
                            setActiveProvider(prov.id);
                            if (currentMode != 0) setMode(0);
                        }
                        refreshCategoryModelRows();
                        refreshCategoryUi();
                        if (providerKeyEmpty(prov)) {
                            showProviderEdit(prov.copy(), false);
                        }
                    }));
        }
        // Legacy fal.ai (key lama, belum jadi provider di daftar).
        if (AppState.CAT_T2V.equals(category)
                && ProviderStore.findByKind(providers, "fal") == null
                && falKeyField != null
                && !falKeyField.getText().toString().trim().isEmpty()) {
            anySaved = true;
            box.addView(modePickerRow((prefix ? "Cloud · " : "") + "fal.ai",
                    "Generate video cloud · key lama",
                    "cloud:fal".equals(current), () -> {
                        dismiss.run();
                        setCategorySource(category, "cloud:fal");
                        refreshCategoryModelRows();
                    }));
        }
        for (ProviderCatalog.Preset preset : ProviderCatalog.PRESETS) {
            if ((preset.caps & ProviderCatalog.capabilityFor(category)) == 0) {
                continue;
            }
            if (ProviderStore.findByKind(providers, preset.kind) != null) {
                continue;
            }
            box.addView(modePickerRow(
                    (prefix ? "Cloud · " : "") + "Tambah " + preset.name,
                    preset.defaultModel(category) + " · " + preset.quota,
                    false, () -> {
                        dismiss.run();
                        showProviderEdit(ProviderStore.fromKind(preset.kind),
                                true, null, saved -> {
                                    setCategorySource(category,
                                            "cloud:" + saved.id);
                                    if ("Chat".equals(category)
                                            && saved.can("Chat")) {
                                        setActiveProvider(saved.id);
                                        if (currentMode != 0) setMode(0);
                                    }
                                    refreshCategoryModelRows();
                                    refreshCategoryUi();
                                });
                    }));
        }
        if (!anySaved) {
            // Preset di atas tetap tampil; baris ini hanya penanda
            // belum ada provider tersimpan yang mampu.
            box.addView(caption("Belum ada provider tersimpan untuk "
                    + category + "; tambah dari preset di atas."));
        }
    }

    /**
     * Pemilih model satu kategori: Cloud DAN Local selalu tampil,
     * walau API key kosong atau model local belum didownload.
     */
    private void showCategoryModelPicker(String category) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final CustomDialog[] holder = new CustomDialog[1];
        String current = categorySource(category);

        box.addView(modePickerSection("Cloud"));
        addCloudProviderRows(box, category, current, false, () -> {
            if (holder[0] != null) holder[0].dismiss();
        });

        box.addView(modePickerSection("Local"));
        boolean anyLocal = false;
        if ("Chat".equals(category)) {
            String activeFile = prefs.getString("local_model",
                    AppState.MODEL_FILE);
            for (AppState.LocalModel lm
                    : AppState.downloadedLocalModels(modelsDir())) {
                anyLocal = true;
                boolean selected = ("local:" + lm.file).equals(current)
                        || (currentMode == 1 && lm.file.equals(activeFile)
                                && !prefs.contains(CategoryLogic
                                        .categorySourceKey(category)));
                box.addView(modePickerRow(lm.name, humanSize(lm.size),
                        selected, () -> {
                            if (holder[0] != null) holder[0].dismiss();
                            if (AgentService.running
                                    && !lm.file.equals(activeFile)) {
                                Toast.makeText(this,
                                        "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                                        Toast.LENGTH_SHORT).show();
                                return;
                            }
                            if (!lm.file.equals(activeFile)
                                    && LocalEngine.isAvailable()
                                    && LocalEngine.nativeIsLoaded()) {
                                unloadLocalAsync();
                            }
                            prefs.edit().putString("local_model", lm.file)
                                    .apply();
                            setCategorySource(category, "local:" + lm.file);
                            if (currentMode != 1) setMode(1);
                            refreshCatalogUi();
                            refreshCategoryModelRows();
                        }));
            }
        } else {
            if (AppState.CAT_TTS.equals(category)) {
                anyLocal = true;
                box.addView(modePickerRow("TTS bawaan perangkat",
                        "Offline, jadi file audio",
                        "local:device".equals(current), () -> {
                            if (holder[0] != null) holder[0].dismiss();
                            setCategorySource(category, "local:device");
                        }));
            }
            // Semua model local kategori ini selalu tampil, walau
            // belum didownload: ketuk mengarah ke download paketnya.
            for (AppState.CatalogModel m : AppState.allCatalog()) {
                if (!category.equals(m.category)) continue;
                anyLocal = true;
                box.addView(localCategoryModelRow(m, category, false, () -> {
                    if (holder[0] != null) holder[0].dismiss();
                }));
            }
        }
        if ("Chat".equals(category)) {
            box.addView(modePickerRow(
                    anyLocal ? "Download model local lain"
                            : "Belum ada model local terdownload",
                    "Ketuk untuk download di Model Local", false, () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        openModelLocalCategory("Chat");
                    }));
        } else if (!anyLocal) {
            box.addView(modePickerRow("Belum ada model local kategori ini",
                    "Ketuk untuk lihat Model Local", false, () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        openModelLocalCategory(category);
                    }));
        }

        holder[0] = dialog()
                .setTitle(category)
                .setView(box)
                .setNegativeButton("Batal", null)
                .show();
    }

    /**
     * Gerbang jujur: kategori media pilihan Local tapi mesinnya belum
     * bisa jalan. Pilihan dialihkan ke jalur berfungsi; untuk TTS
     * langsung lanjut (suara perangkat), kategori lain berhenti dulu
     * agar user sadar pindah ke Cloud sebelum kirim.
     * @return true bila kirim harus berhenti.
     */
    private boolean categoryLocalUnavailable(String category) {
        String source = categorySource(category);
        if (!source.startsWith("local:")) return false;
        if ("local:device".equals(source)) return false;
        if ("Chat".equals(category)) return false;
        if (AppState.CAT_TTS.equals(category)) {
            for (AppState.CatalogModel c : AppState.allCatalog()) {
                if (c.id.equals(source.substring(6)) && c.engineReady
                        && AppState.packageComplete(c, modelsDir())) {
                    return false;
                }
            }
        }
        AppState.sanitizeUnavailableCategorySources(this);
        refreshCategoryModelRows();
        if (AppState.CAT_TTS.equals(category)) {
            Toast.makeText(this, I18n.tr(this,
                    "Model TTS local belum bisa dipakai; memakai TTS "
                            + "bawaan perangkat."),
                    Toast.LENGTH_LONG).show();
            return false;
        }
        Toast.makeText(this, I18n.tr(this,
                "Model local " + category + " belum bisa dipakai (mesin "
                        + "belum dibundel). Dialihkan ke "
                        + AppState.workingPathText(category)
                        + ", kirim lagi ya."),
                Toast.LENGTH_LONG).show();
        return true;
    }

    /** Samakan pilihan Chat dengan mode/provider/model aktif sekarang. */
    private void syncChatCategorySource() {
        if (currentMode == 1) {
            setCategorySource("Chat", "local:"
                    + prefs.getString("local_model", AppState.MODEL_FILE));
        } else {
            ProviderStore.Provider ap = activeProvider();
            if (ap != null) setCategorySource("Chat", "cloud:" + ap.id);
        }
    }

    /**
     * Kecocokan model aktif dengan kategori. @return alasan tidak cocok,
     * atau null bila cocok. Dipakai saat kategori dipilih: aplikasi
     * menawarkan model yang cocok, tidak error diam-diam.
     */
    private String categoryModelMismatch(String category) {
        String source = categorySource(category);
        if ("Chat".equals(category)) return null;
        if (AppState.CAT_TTS.equals(category)
                && "local:device".equals(source)) return null;
        if (source.startsWith("local:")) {
            if (AppState.CAT_TTS.equals(category)) {
                for (AppState.CatalogModel c : AppState.allCatalog()) {
                    if (c.id.equals(source.substring(6)) && c.engineReady
                            && AppState.packageComplete(c, modelsDir())) {
                        return null;
                    }
                }
                return "Model Piper belum lengkap, download dulu";
            }
            return "Model local " + category + " belum bisa dipakai";
        }
        if ("cloud:fal".equals(source)
                && AppState.CAT_T2V.equals(category)) {
            return falKeyField != null
                    && !falKeyField.getText().toString().trim().isEmpty()
                    ? null : "API key fal.ai belum diisi";
        }
        ProviderStore.Provider p = categoryProvider(category);
        if (p == null) {
            return "Belum ada provider cloud yang mampu " + category;
        }
        if (providerKeyEmpty(p)) {
            return "API key " + p.name + " belum diisi";
        }
        if ((AppState.CAT_I2T.equals(category)
                || AppState.CAT_V2T.equals(category))
                && !CategoryLogic.isVisionModel(p.modelFor(category))
                && !"claude".equals(p.kind) && !"gemini".equals(p.kind)) {
            return "Model " + p.name + " (" + p.modelFor(category)
                    + ") belum tentu bisa lihat gambar";
        }
        return null;
    }

    /** Tawaran ringkas ganti ke model yang cocok dengan kategori. */
    private void offerSuitableModel(String category, String reason) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final CustomDialog[] holder = new CustomDialog[1];
        box.addView(caption(reason + ". Pilih yang cocok:"));
        Runnable dismiss = () -> {
            if (holder[0] != null) holder[0].dismiss();
        };
        // Cloud DAN Local selalu tampil, walau API key kosong atau
        // model local belum didownload/mesin belum siap.
        box.addView(modePickerSection("Cloud"));
        addCloudProviderRows(box, category, categorySource(category), true,
                dismiss);
        box.addView(modePickerSection("Local"));
        if (AppState.CAT_TTS.equals(category)) {
            box.addView(modePickerRow("Local · TTS bawaan perangkat",
                    "Offline, jadi file audio", false, () -> {
                        dismiss.run();
                        setCategorySource(category, "local:device");
                        updateStatusForMode();
                    }));
        }
        boolean anyLocalModel = false;
        for (AppState.CatalogModel m : AppState.allCatalog()) {
            if (!category.equals(m.category)) continue;
            anyLocalModel = true;
            box.addView(localCategoryModelRow(m, category, true, dismiss));
        }
        if (!anyLocalModel && !AppState.CAT_TTS.equals(category)) {
            box.addView(modePickerRow("Local · belum ada model kategori ini",
                    "Ketuk untuk lihat Model Local", false, () -> {
                        dismiss.run();
                        openModelLocalCategory(category);
                    }));
        }
        holder[0] = dialog()
                .setTitle(category)
                .setView(box)
                .setNegativeButton("Batal", null)
                .show();
    }

    /** Saat kategori dipilih: tawarkan ganti bila model tidak cocok. */
    private void checkCategoryModelFit(String category) {
        if (initializing) return;
        String reason = categoryModelMismatch(category);
        if (reason != null) offerSuitableModel(category, reason);
    }

    /** Terapkan kategori percakapan aktif ke composer + chip model. */
    private void applyActiveConversationCategory() {
        List<ConversationStore.Conversation> convs =
                ConversationStore.loadAll(this);
        ConversationStore.Conversation c = activeConversation(convs);
        setComposerCategory(c == null ? CategoryLogic.CHAT
                : CategoryLogic.normalizeCategory(c.category), false);
    }

    private void setComposerCategory(String category) {
        setComposerCategory(category, true);
    }

    private void setComposerCategory(String category,
                                     boolean persistToConversation) {
        category = CategoryLogic.normalizeCategory(category);
        composerCategory = category;
        if (persistToConversation && activeConversationId != null) {
            List<ConversationStore.Conversation> convs =
                    ConversationStore.loadAll(this);
            ConversationStore.Conversation c =
                    ConversationStore.find(convs, activeConversationId);
            if (c != null && !category.equals(c.category)) {
                c.category = category;
                ConversationStore.saveAll(this, convs, activeConversationId);
            }
        }
        if (categoryChipIcon != null) {
            categoryChipIcon.setType(categoryIcon(category));
        }
        if (categoryChip != null) {
            categoryChip.setContentDescription(
                    I18n.tr(this, "Kategori: ") + category);
        }
        if (input == null) return;
        String hint;
        String status;
        switch (category) {
            case AppState.CAT_TTS:
                hint = "Tulis teks untuk jadi file audio…";
                status = "Text to Speech: kirim untuk membuat file audio "
                        + "(kosong = jawaban asisten terakhir).";
                break;
            case AppState.CAT_T2V:
                hint = "Prompt video…";
                status = "Text to Video: prompt dari kolom teks, generate "
                        + "via provider cloud terpilih di background.";
                break;
            case AppState.CAT_T2I:
                hint = "Prompt gambar…";
                status = "Text to Image: prompt dari kolom teks, generate "
                        + "via provider cloud terpilih.";
                break;
            case AppState.CAT_I2I:
                hint = "Perintah edit gambar…";
                status = "Image to Image: lampirkan gambar sumber lewat +, "
                        + "lalu tulis perintah editnya.";
                break;
            case AppState.CAT_I2T:
                hint = "Pertanyaan tentang gambar…";
                status = "Image to Text: lampirkan gambar lewat +, lalu "
                        + "tulis pertanyaannya.";
                break;
            case AppState.CAT_V2T:
                hint = "Pertanyaan tentang video…";
                status = "Video to Text: kirim untuk memilih video; "
                        + "dijelaskan dari frame, audio tidak ditranskripsi.";
                break;
            default:
                hint = "Tulis pesan…";
                status = "";
                break;
        }
        input.setHint(I18n.tr(this, hint));
        setStatusText(I18n.tr(this, status));
        updateStatusForMode();
        checkCategoryModelFit(category);
    }

    /** Tombol kirim composer: perilaku mengikuti kategori terpilih. */
    private void onComposerSend() {
        // Sumber kebenaran tunggal: kategori percakapan aktif.
        // Sinkronkan ulang sebelum kirim agar state lama tidak
        // mengirim pesan Chat ke jalur TTS/media.
        {
            List<ConversationStore.Conversation> convs =
                    ConversationStore.loadAll(this);
            ConversationStore.Conversation c = activeConversation(convs);
            String cat = c == null ? CategoryLogic.CHAT
                    : CategoryLogic.normalizeCategory(c.category);
            if (!cat.equals(composerCategory)) {
                setComposerCategory(cat, false);
            }
        }
        String text = input.getText().toString().trim();
        switch (composerCategory) {
            case AppState.CAT_TTS: {
                String toSpeak = text;
                if (toSpeak.isEmpty()) {
                    for (int i = history.size() - 1; i >= 0; i--) {
                        if ("assistant".equals(history.get(i)[0])
                                && MediaResultLogic.parseResult(
                                        history.get(i)[1]) == null) {
                            toSpeak = history.get(i)[1];
                            break;
                        }
                    }
                }
                if (!text.isEmpty()) input.setText("");
                synthesizeTtsToChat(toSpeak, "Text to Speech: "
                        + (text.isEmpty() ? "jawaban asisten terakhir" : text));
                break;
            }
            case AppState.CAT_T2I:
                if (text.isEmpty()) {
                    Toast.makeText(this, I18n.tr(this, "Prompt masih kosong"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                confirmComposerMediaGenerate(text, false, null);
                break;
            case AppState.CAT_I2I:
                if (text.isEmpty()) {
                    Toast.makeText(this, I18n.tr(this, "Prompt masih kosong"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                if (attachImageDataUrl == null) {
                    dialog()
                            .setTitle("Butuh gambar sumber")
                            .setMessage("Image to Image butuh gambar sumber. "
                                    + "Pilih gambarnya dulu, prompt tetap "
                                    + "tersimpan di composer.")
                            .setPositiveButton("Pilih gambar sumber",
                                    (d, w) -> pickAttachImage())
                            .setNegativeButton("Batal", null)
                            .show();
                    return;
                }
                confirmComposerMediaGenerate(text, true, attachImageDataUrl);
                break;
            case AppState.CAT_T2V:
                if (text.isEmpty()) {
                    Toast.makeText(this, I18n.tr(this, "Prompt masih kosong"),
                            Toast.LENGTH_SHORT).show();
                    return;
                }
                confirmComposerVideoGenerate(text);
                break;
            case AppState.CAT_I2T:
                if (categoryLocalUnavailable(AppState.CAT_I2T)) return;
                if (attachImageDataUrl == null) {
                    pickAttachImage();
                    setStatusText(I18n.tr(this,
                            "Pilih gambar, lalu tulis pertanyaan dan kirim."));
                    return;
                }
                sendMessage();
                break;
            case AppState.CAT_V2T:
                if (categoryLocalUnavailable(AppState.CAT_V2T)) return;
                if (attachVideoUri != null) {
                    Uri uri = attachVideoUri;
                    String name = attachVideoName;
                    clearAttachment();
                    input.setText("");
                    explainVideoFromFrames(uri, name, text);
                } else {
                    pendingVideoPrompt = text;
                    input.setText("");
                    pickVideoForText();
                }
                break;
            default:
                sendMessage();
                break;
        }
    }

    private void confirmComposerMediaGenerate(String prompt, boolean edit,
                                              String source) {
        if (categoryLocalUnavailable(edit ? AppState.CAT_I2I
                : AppState.CAT_T2I)) return;
        if (mediaBusy) {
            Toast.makeText(this, I18n.tr(this,
                    "Media sedang diproses, tunggu sebentar"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        Runnable go = () -> {
            input.setText("");
            String display = (edit ? "Image to Image: " : "Text to Image: ")
                    + prompt;
            history.add(new String[]{"user", display});
            ConversationStore.appendMessage(this, activeConversationId,
                    "user", display);
            addBubble("user", display);
            if (edit && attachImageBitmap != null) addImageBubble(attachImageBitmap);
            clearAttachment();
            TextView bubble = addBubble("assistant",
                    I18n.tr(this, edit ? "Mengedit gambar…" : "Membuat gambar…"));
            scrollToBottom();
            startImageGenerate(prompt, edit, source, bubble);
        };
        ProviderStore.Provider imgProv = categoryProvider(
                edit ? AppState.CAT_I2I : AppState.CAT_T2I);
        if (mediaCostCheck != null && mediaCostCheck.isChecked()) {
            dialog()
                    .setTitle("Konfirmasi biaya")
                    .setMessage("Generate/edit gambar lewat "
                            + (imgProv == null ? "provider cloud terpilih"
                                    : imgProv.name + " ("
                                            + imgProv.modelFor(edit
                                                    ? AppState.CAT_I2I
                                                    : AppState.CAT_T2I) + ")")
                            + ".\nKuota: "
                            + (imgProv == null ? "tergantung provider."
                                    : ProviderCatalog.quotaNote(imgProv.kind))
                            + "\n\nLanjut?")
                    .setPositiveButton("Lanjut, generate", (d, w) -> go.run())
                    .setNegativeButton("Batal", null)
                    .show();
        } else {
            go.run();
        }
    }

    private void confirmComposerVideoGenerate(String prompt) {
        if (categoryLocalUnavailable(AppState.CAT_T2V)) return;
        if (mediaBusy) {
            Toast.makeText(this, I18n.tr(this,
                    "Media sedang diproses, tunggu sebentar"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String source = categorySource(AppState.CAT_T2V);
        ProviderStore.Provider prov = categoryProvider(AppState.CAT_T2V);
        boolean legacyFal = "cloud:fal".equals(source) && prov == null;
        if (prov == null && !legacyFal) {
            offerSuitableModel(AppState.CAT_T2V,
                    "Belum ada provider Text to Video yang mampu");
            return;
        }
        String key = legacyFal
                ? falKeyField.getText().toString().trim()
                : ProviderStore.key(this, prov);
        String provName = legacyFal ? "fal.ai" : prov.name;
        if ((legacyFal || prov.needsKey()) && key.isEmpty()) {
            dialog()
                    .setTitle("API key kosong")
                    .setMessage("Isi API key " + provName + " dulu.")
                    .setPositiveButton(legacyFal ? "Buka Provider"
                                    : "Edit provider",
                            (d, w) -> {
                                if (legacyFal) openProviderMediaSettings();
                                else showProviderEdit(prov.copy(), false);
                            })
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        // Gambar sumber opsional untuk image-to-video.
        if (attachImageDataUrl != null) mediaSourceDataUrl = attachImageDataUrl;
        Runnable go = () -> {
            input.setText("");
            String display = "Text to Video: " + prompt;
            history.add(new String[]{"user", display});
            ConversationStore.appendMessage(this, activeConversationId,
                    "user", display);
            addBubble("user", display);
            clearAttachment();
            TextView bubble = addBubble("assistant",
                    I18n.tr(this, "Mengirim job video ke " + provName + "…"));
            scrollToBottom();
            startVideoGenerate(prompt, bubble);
        };
        if (mediaCostCheck != null && mediaCostCheck.isChecked()) {
            dialog()
                    .setTitle("Konfirmasi biaya")
                    .setMessage("Generate video adalah yang paling mahal — "
                            + "lewat " + provName
                            + (prov == null ? "" : " ("
                                    + prov.modelFor(AppState.CAT_T2V) + ")")
                            + ".\\nKuota: "
                            + ProviderCatalog.quotaNote(
                                    legacyFal ? "fal" : prov.kind)
                            + "\\n\\nLanjut?")
                    .setPositiveButton("Lanjut, generate", (d, w) -> go.run())
                    .setNegativeButton("Batal", null)
                    .show();
        } else {
            go.run();
        }
    }

    // ================= kirim pesan =================
    private void setGenerating(boolean g) {
        generating = g;
        runOnUiThread(() -> {
            sendBtn.setContentDescription(g ? "Stop" : "Kirim");
            sendBtn.setBackground(rounded(g ? C_SURFACE2 : C_ACCENT, 999));
            if (sendIcon != null) {
                // Ganti ikon panah <-> kotak stop dengan membuat ulang ikonnya
                sendBtn.removeView(sendIcon);
                sendIcon = new LineIconView(this,
                        g ? LineIconView.STOP : LineIconView.ARROW_UP,
                        g ? C_DANGER : Color.WHITE);
                sendBtn.addView(sendIcon, new FrameLayout.LayoutParams(dp(24), dp(24),
                        Gravity.CENTER));
            }
        });
    }

    private void stopGenerating() {
        ApiClient c = activeClient;
        if (c != null) c.cancel();
        localStopRequested = true;
        if (AgentService.hasPendingLocal(this)) {
            AgentService.requestStopCurrent(this);
        } else if (LocalEngine.isAvailable()) {
            LocalEngine.nativeStop();
        }
        setStatusText(I18n.tr(this, "Menghentikan…"));
    }

    private void sendMessage() {
        String text = input.getText().toString().trim();
        boolean hasFile = attachFileContent != null;
        boolean hasImage = attachImageDataUrl != null;
        if (attachVideoUri != null && !hasFile && !hasImage) {
            final Uri videoUri = attachVideoUri;
            final String videoName = attachVideoName;
            final String videoPrompt = text;
            dialog()
                    .setTitle("Jelaskan video dari frame?")
                    .setMessage("Video (" + videoName + ") akan dijelaskan dari "
                            + "beberapa frame yang diekstrak lalu dikirim ke vision "
                            + "cloud/LAN. Batasnya: hanya frame yang dilihat model, "
                            + "audio tidak ditranskripsi, gerakan di antara frame "
                            + "bisa terlewat. Untuk bikin video baru dari prompt/"
                            + "gambar, pilih kategori Text to Video di composer.")
                    .setPositiveButton("Jelaskan dari frame", (d, w) -> {
                        clearAttachment();
                        input.setText("");
                        explainVideoFromFrames(videoUri, videoName, videoPrompt);
                    })
                    .setNeutralButton("Buat video baru", (d, w) -> {
                        clearAttachment();
                        setComposerCategory(AppState.CAT_T2V);
                    })
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        if (text.isEmpty() && !hasFile && !hasImage) return;
        String lowerText = text.toLowerCase(Locale.ROOT);
        if (!hasFile && !hasImage && (lowerText.startsWith("ingat:")
                || lowerText.startsWith("ingat bahwa "))) {
            String memory = text.substring(text.indexOf(
                    lowerText.startsWith("ingat:") ? ':' : ' ') + 1).trim();
            if (!memory.isEmpty()) {
                MemoryStore.add(this, memory);
                input.setText("");
                history.add(new String[]{"user", text});
                ConversationStore.appendMessage(this,
                        activeConversationId, "user", text);
                addBubble("user", text);
                String ack = "Siap, sudah saya ingat: " + memory;
                history.add(new String[]{"assistant", ack});
                ConversationStore.appendMessage(this,
                        activeConversationId, "assistant", ack);
                addBubble("assistant", ack);
                scrollToBottom();
                refreshConversationList();
                speakVoiceAnswer(ack);
                return;
            }
        }
        boolean localMode = currentMode == 1;
        // Image to Text dengan provider vision cloud terpilih tetap
        // jalan walau mode chat sedang Local.
        if (localMode && hasImage
                && AppState.CAT_I2T.equals(composerCategory)
                && categoryProvider(AppState.CAT_I2T) != null) {
            localMode = false;
        }
        if (generating) {
            // Tombol kirim sudah jadi Stop; jalur lain (Enter/retry) juga
            // tidak boleh menumpuk generate kedua.
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu jawaban selesai dulu, atau pencet Stop."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (localMode && AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, I18n.tr(this,
                    "Agent masih mengerjakan pesan sebelumnya. Tunggu selesai "
                            + "atau pencet Stop."),
                    Toast.LENGTH_LONG).show();
            setStatusText(I18n.tr(this,
                    "Agent masih mengerjakan pesan sebelumnya. Tunggu selesai "
                            + "atau pencet Stop."));
            return;
        }
        if (hasImage && localMode) {
            dialog()
                    .setTitle("Vision local belum ada")
                    .setMessage("Model local di versi ini masih teks saja — fitur lihat gambar "
                            + "offline (vision local) menyusul di tahap berikutnya. Lampiran gambar sekarang "
                            + "bisa dikirim ke mode Cloud/LAN dengan model vision "
                            + "(Gemini, Claude, OpenAI, OpenRouter vision, Ollama, LM Studio).")
                    .setPositiveButton("Pindah ke Cloud/LAN", (d, w) -> {
                        setMode(0);
                        sendMessage();
                    })
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        saveAllSettings();
        input.setText("");
        String instruction = text;
        if (instruction.isEmpty()) {
            instruction = hasFile
                    ? (attachEditCheck.isChecked() ? "Perbaiki dan rapikan file ini."
                            : DocumentTextExtractor.isSupported(attachFileName)
                            ? "Ringkas dokumen ini: inti, poin penting, dan kesimpulan."
                            : "Jelaskan isi file ini.")
                    : "Jelaskan gambar ini.";
        }
        String display = instruction;
        String augmented = null;      // teks prompt sebenarnya (dengan isi file)
        JSONArray visionContent = null; // content array untuk lampiran gambar cloud
        editInFlight = false;
        if (hasFile) {
            display = "File: " + attachFileName + " (" + humanSize(attachFileSize) + ")\n" + instruction;
            boolean edit = attachEditCheck.isChecked();
            augmented = edit
                    ? EditProtocol.buildEditPrompt(attachFileName, attachFileContent, instruction)
                    : EditProtocol.buildAskPrompt(attachFileName, attachFileContent, instruction);
            if (edit) {
                editInFlight = true;
                pendingRevisedName = attachFileName;
                pendingOriginalContent = attachFileContent;
                pendingOriginalUri = attachFileUri;
            }
        } else if (hasImage) {
            display = (AppState.CAT_I2T.equals(composerCategory)
                    ? "Image to Text: " : "Foto: ")
                    + attachImageName + "\n" + instruction;
            try {
                visionContent = new JSONArray()
                        .put(new JSONObject().put("type", "text").put("text", instruction))
                        .put(new JSONObject().put("type", "image_url")
                                .put("image_url", new JSONObject().put("url", attachImageDataUrl)));
            } catch (Exception ignored) {}
        }
        final String convId = activeConversationId;
        generationConversationId = convId;
        if (editInFlight) pendingRevisionConversationId = convId;
        history.add(new String[]{"user", display});
        ConversationStore.appendMessage(this, convId, "user", display);
        // Snapshot konteks percakapan ini saja (aman bila user pindah percakapan)
        final List<String[]> contextSnapshot =
                MediaResultLogic.sanitizeChatContext(history);
        addBubble("user", display);
        if (hasImage && attachImageBitmap != null) addImageBubble(attachImageBitmap);
        scrollToBottom();
        // Lampiran dipakai sekali kirim; revisi pending tetap disimpan terpisah.
        clearAttachment();
        if (localMode) {
            // v1.6: chat local selalu foreground service; keluar aplikasi
            // tidak membatalkan generate, hasil masuk percakapan ini.
            pendingAiBubble = addBubble("assistant",
                    LocalGenLogic.stageText(LocalGenLogic.STAGE_PROMPT, 0, 0, 0, 0));
            pendingAgentConversationId = convId;
            scrollToBottom();
            setGenerating(true);
            enqueueLocalChat(augmented, convId, contextSnapshot);
            refreshAgentUi();
            return;
        }
        TextView aiBubble = addBubble("assistant", "…");
        scrollToBottom();
        setGenerating(true);
        sendCloud(aiBubble, augmented, visionContent, convId, contextSnapshot);
    }

    private void finishGeneration(TextView bubble, StringBuilder sb, String error) {
        finishGeneration(bubble, sb, error, generationConversationId, null);
    }

    private void finishGeneration(TextView bubble, StringBuilder sb, String error,
                                  String convId, String speedNote) {
        runOnUiThread(() -> {
            setGenerating(false);
            activeClient = null;
            boolean viewing = convId != null && convId.equals(activeConversationId);
            if (error != null) {
                editInFlight = false;
                if (viewing) {
                    bubble.setText((sb.length() > 0 ? sb + "\n\n" : "") + error);
                    setStatusText(I18n.tr(this, "Gagal. Cek pengaturan / koneksi, lalu coba lagi."));
                }
            } else if (sb.toString().trim().isEmpty() && !editInFlight) {
                // Placeholder jawaban kosong hanya tampil di bubble,
                // tidak disimpan agar tidak ikut prompt berikutnya.
                if (viewing) {
                    bubble.setText(I18n.tr(this, "(jawaban kosong dari model)"));
                    setStatusText(I18n.tr(this,
                            "Model berhenti tanpa jawaban. Coba kirim lagi atau chat baru."));
                    refreshConversationList();
                    scrollToBottomIfPinned();
                }
            } else {
                String answer = sb.toString().trim();
                if (MediaResultLogic.isMediaResultEcho(answer)) {
                    answer = "Halo! Ada yang bisa saya bantu?";
                }
                if (answer.isEmpty()) answer = "(jawaban kosong dari model)";
                if (editInFlight) {
                    editInFlight = false;
                    EditProtocol.Parsed parsed = EditProtocol.parseAnswer(answer);
                    if (parsed.revised != null) {
                        pendingRevisedContent = parsed.revised;
                        String diff = EditProtocol.diffSummary(
                                pendingOriginalContent == null ? "" : pendingOriginalContent,
                                parsed.revised, 40);
                        String shown = (parsed.explanation.isEmpty() ? "" : parsed.explanation + "\n\n")
                                + "Revisi " + pendingRevisedName + " siap.\n" + diff;
                        ConversationStore.appendMessage(this, convId, "assistant", shown);
                        if (viewing) {
                            bubble.setText(shown);
                            history.add(new String[]{"assistant", shown});
                            updateSaveRevisionVisibility();
                            showRevisionDialog();
                        }
                    } else {
                        // Tanpa penanda: jawaban chat biasa, tidak menawarkan simpan.
                        ConversationStore.appendMessage(this, convId, "assistant", answer);
                        if (viewing) {
                            bubble.setText(answer + "\n\n(Model tidak mengembalikan file revisi "
                                    + "dengan format penanda, jadi tidak ada yang bisa disimpan. "
                                    + "Coba kirim lagi, atau pakai model yang lebih pintar.)");
                            history.add(new String[]{"assistant", answer});
                        }
                    }
                } else {
                    ConversationStore.appendMessage(this, convId, "assistant", answer);
                    if (viewing) {
                        bubble.setText(answer);
                        history.add(new String[]{"assistant", answer});
                    }
                }
                if (viewing) {
                    updateStatusForMode();
                    if (speedNote != null) setStatusText(speedNote);
                }
                refreshConversationList();
                if (error == null) speakVoiceAnswer(sb.toString().trim());
            }
            if (viewing) scrollToBottomIfPinned();
        });
    }

    private void sendCloud(TextView aiBubble, String augmented, JSONArray visionContent,
                           String convId, List<String[]> snapshot) {
        sendCloud(aiBubble, augmented, visionContent, convId, snapshot, null);
    }

    private void sendCloud(TextView aiBubble, String augmented, JSONArray visionContent,
                           String convId, List<String[]> snapshot,
                           String categoryOverride) {
        // Provider mengikuti kategori: Chat = provider aktif,
        // Image/Video to Text = provider vision terpilih kategori itu.
        String category = categoryOverride;
        if (category == null && visionContent != null
                && (AppState.CAT_I2T.equals(composerCategory)
                        || AppState.CAT_V2T.equals(composerCategory))) {
            category = composerCategory;
        }
        ProviderStore.Provider ap = category == null
                ? activeProvider() : categoryProvider(category);
        if (ap == null && category != null) ap = activeProvider();
        if (ap == null) {
            finishGeneration(aiBubble, new StringBuilder(),
                    "Belum ada provider. Tambah dulu di menu Provider.",
                    convId, null);
            refreshProviderList();
            showPanel(settingsPanel);
            return;
        }
        String base = ap.base;
        String key = ProviderStore.key(this, ap);
        String model = category == null ? ap.modelFor("Chat")
                : ap.modelFor(category);
        final String kind = ap.kind;
        if (ap.needsKey() && key.isEmpty()) {
            finishGeneration(aiBubble, new StringBuilder(),
                    "API key " + ap.name + " masih kosong. "
                            + "Isi dulu di menu Provider.", convId, null);
            refreshProviderList();
            showPanel(settingsPanel);
            return;
        }
        setStatusText(I18n.tr(this, "Menghubungi " + ap.name + " …"));
        StringBuilder sb = new StringBuilder();
        ApiClient client = new ApiClient();
        activeClient = client;
        new Thread(() -> {
            try {
                JSONArray messages = new JSONArray();
                String system = systemWithMemory();
                if (!system.isEmpty()) {
                    messages.put(new JSONObject().put("role", "system").put("content", system));
                }
                int from = Math.max(0, snapshot.size() - 30);
                for (int i = from; i < snapshot.size(); i++) {
                    boolean last = i == snapshot.size() - 1;
                    JSONObject m = new JSONObject().put("role", snapshot.get(i)[0]);
                    if (last && visionContent != null) m.put("content", visionContent);
                    else if (last && augmented != null) m.put("content", augmented);
                    else m.put("content", snapshot.get(i)[1]);
                    messages.put(m);
                }
                ApiClient.StreamCallback onToken = token -> {
                    sb.append(token);
                    String partial = sb.toString();
                    runOnUiThread(() -> {
                        if (convId.equals(activeConversationId)) {
                            aiBubble.setText(partial);
                            scrollToBottomIfPinned();
                        }
                    });
                };
                if ("claude".equals(kind)) {
                    client.streamAnthropic(base, key, model, temperature(),
                            messages, onToken);
                } else {
                    client.streamChat(base, key, model, temperature(),
                            messages, onToken);
                }
                if (client.isCancelled() && sb.length() == 0) {
                    finishGeneration(aiBubble, sb, "Dihentikan.", convId, null);
                } else {
                    finishGeneration(aiBubble, sb, null, convId, null);
                }
            } catch (Exception e) {
                if (client.isCancelled()) {
                    finishGeneration(aiBubble, sb, sb.length() > 0 ? null : "Dihentikan.", convId, null);
                } else {
                    finishGeneration(aiBubble, sb, friendlyError(e), convId, null);
                }
            }
        }).start();
    }

    /**
     * Validasi lalu masukkan chat local ke foreground service (v1.6).
     * Generate tetap jalan saat user keluar aplikasi/menutup layar;
     * hasil masuk percakapan asal + notifikasi balasan selesai.
     */
    private void enqueueLocalChat(String augmented, String convId,
                                  List<String[]> snapshot) {
        if (!LocalEngine.isAvailable()) {
            finishLocalEnqueueError(AppState.localUnavailableMessage(), convId);
            return;
        }
        File model = currentModelFile();
        if (model == null || !model.exists()) {
            finishLocalEnqueueError(
                    "Model local aktif belum ada di HP. Buka \"Model Local\", download "
                            + "dari katalog (rekomendasi Qwen2.5 1.5B) atau import file .gguf.",
                    convId);
            showPanel(localPanel);
            refreshLocalStatus();
            return;
        }
        if (!AppState.isGguf(model)) {
            finishLocalEnqueueError(
                    "File model " + model.getName() + " bukan GGUF valid / mungkin korup. "
                            + "Download ulang atau import model lain di panel Model Local.",
                    convId);
            showPanel(localPanel);
            refreshLocalStatus();
            return;
        }
        AppState.CatalogModel catalog = AppState.catalogByFile(model.getName());
        if (catalog != null && model.length() != catalog.size) {
            finishLocalEnqueueError("File model " + catalog.name + " belum utuh ("
                    + humanSize(model.length()) + " dari " + humanSize(catalog.size)
                    + "). Download ulang model ini di panel Model Local sampai selesai.",
                    convId);
            showPanel(localPanel);
            refreshLocalStatus();
            return;
        }
        localStopRequested = false;
        requestNotificationPermission();
        if (editInFlight && pendingOriginalContent != null) {
            // Isi file asal persisten agar diff/revisi tetap bisa
            // ditampilkan walau Activity dibuat ulang.
            try {
                File orig = new File(AppState.backupsDir(this), "pending-original.txt");
                try (FileOutputStream out = new FileOutputStream(orig)) {
                    out.write(pendingOriginalContent.getBytes(StandardCharsets.UTF_8));
                }
            } catch (Exception ignored) {}
        }
        // Edit file juga tanpa limit: hasil revisi tidak boleh terpotong
        // di tengah hanya karena batas token aplikasi.
        int maxTokens = editInFlight ? ContextTrimmer.UNLIMITED_TOKENS
                : ContextTrimmer.maxTokensForSetting(localAnswerPos);
        String modelName = catalog != null ? catalog.name : model.getName();
        AgentService.enqueueChat(this, augmented,
                systemWithMemory(), temperature(),
                snapshot, convId, model.getName(), modelName, maxTokens,
                editInFlight, pendingRevisedName,
                pendingOriginalUri == null ? null : pendingOriginalUri.toString());
        setStatusText("");
    }

    private void finishLocalEnqueueError(String msg, String convId) {
        setGenerating(false);
        editInFlight = false;
        if (pendingAiBubble != null && convId != null
                && convId.equals(activeConversationId)) {
            pendingAiBubble.setText(msg);
        }
        setStatusText(I18n.tr(this, "Gagal. Cek pengaturan / koneksi, lalu coba lagi."));
    }

    /** Tombol kirim jadi Stop selama ada generate local background. */
    private void syncLocalGeneratingState() {
        boolean localPending = AgentService.hasPendingLocal(this);
        if (localPending) {
            if (!generating) setGenerating(true);
        } else if (generating && activeClient == null) {
            setGenerating(false);
        }
        AgentService.foregroundConversationId = activeConversationId;
    }

    /**
     * Tugas chat local selesai/gagal saat Activity hidup atau baru
     * kembali: tampilkan meter, revisi, atau dialog Coba lagi.
     * Dialog tidak muncul hanya karena user keluar aplikasi; hanya
     * bila generate benar-benar gagal/terputus.
     */
    private void checkLocalTaskState() {
        if (activeConversationId == null) return;
        JSONObject t = AgentService.latestChatTask(this, activeConversationId);
        if (t == null) return;
        String status = t.optString("status", "");
        long id = t.optLong("id");
        if (!LocalJobLogic.isTerminal(status)) return;
        if ("error".equals(status) && !t.optBoolean("error_shown", false)) {
            if (localErrorDialogTaskId == id) return;
            localErrorDialogTaskId = id;
            lastHandledLocalTaskId = id;
            setGenerating(false);
            editInFlight = false;
            String msg = t.optString("error", "Jawaban local tidak keluar.");
            setStatusText(I18n.tr(this, "Gagal. Cek pengaturan / koneksi, lalu coba lagi."));
            dialog()
                    .setTitle("Chat local bermasalah")
                    .setMessage(msg + "\n\nMau coba lagi dengan pesan yang sama, "
                            + "atau ganti model?")
                    .setPositiveButton("Coba lagi", (d, w) -> {
                        AgentService.markErrorShown(this, id);
                        localErrorDialogTaskId = -1;
                        pendingAiBubble = addBubble("assistant",
                                LocalGenLogic.stageText(
                                        LocalGenLogic.STAGE_PROMPT, 0, 0, 0, 0));
                        pendingAgentConversationId = activeConversationId;
                        scrollToBottom();
                        setGenerating(true);
                        requestNotificationPermission();
                        AgentService.retryChat(this, id);
                    })
                    .setNeutralButton("Ganti model", (d, w) -> {
                        AgentService.markErrorShown(this, id);
                        localErrorDialogTaskId = -1;
                        showPanel(localPanel);
                        refreshLocalStatus();
                    })
                    .setNegativeButton("Tutup", (d, w) -> {
                        AgentService.markErrorShown(this, id);
                        localErrorDialogTaskId = -1;
                    })
                    .show();
            return;
        }
        if (id == lastHandledLocalTaskId) return;
        lastHandledLocalTaskId = id;
        if ("done".equals(status)) {
            editInFlight = false;
            if (voiceConversationActive) {
                List<ConversationStore.Conversation> convs =
                        ConversationStore.loadAll(this);
                ConversationStore.Conversation conv =
                        ConversationStore.find(convs, activeConversationId);
                if (conv != null) {
                    for (int i = conv.messages.size() - 1; i >= 0; i--) {
                        if ("assistant".equals(conv.messages.get(i).role)) {
                            speakVoiceAnswer(conv.messages.get(i).content);
                            break;
                        }
                    }
                }
            }
            restorePendingRevision();
            updateSaveRevisionVisibility();
            String meter = t.optString("meter", "");
            if (!meter.isEmpty()) setStatusText(meter);
            if (t.optBoolean("edit", false) && pendingRevisedContent != null
                    && AgentService.appForeground) {
                showRevisionDialog();
            }
        } else if ("stopped".equals(status)) {
            editInFlight = false;
            setStatusText(I18n.tr(this, t.optString("error", "Dihentikan.")));
        }
    }

    /** Pulihkan revisi edit file yang selesai di background. */
    private void restorePendingRevision() {
        if (pendingRevisedContent != null) return;
        String conv = prefs.getString("pending_revision_conv", "");
        if (conv == null || conv.isEmpty()) return;
        try {
            File rev = new File(AppState.backupsDir(this), "pending-revision.txt");
            if (!rev.exists()) return;
            pendingRevisedContent = new String(java.nio.file.Files.readAllBytes(
                    rev.toPath()), StandardCharsets.UTF_8);
            pendingRevisionConversationId = conv;
            pendingRevisedName = prefs.getString("pending_revision_name", "");
            String uri = prefs.getString("pending_revision_uri", "");
            pendingOriginalUri = uri == null || uri.isEmpty() ? null : Uri.parse(uri);
            File orig = new File(AppState.backupsDir(this), "pending-original.txt");
            if (orig.exists()) {
                pendingOriginalContent = new String(java.nio.file.Files.readAllBytes(
                        orig.toPath()), StandardCharsets.UTF_8);
            }
        } catch (Exception ignored) {}
    }

    private void clearPendingRevisionPersisted() {
        prefs.edit().remove("pending_revision_conv")
                .remove("pending_revision_name")
                .remove("pending_revision_uri").apply();
        try {
            new File(AppState.backupsDir(this), "pending-revision.txt").delete();
            new File(AppState.backupsDir(this), "pending-original.txt").delete();
        } catch (Exception ignored) {}
    }

    /** Lepas model tanpa memblokir UI thread (generate memegang mutex native). */
    private void unloadLocalAsync() {
        if (!LocalEngine.isAvailable()) return;
        if (AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        localStopRequested = true;
        LocalEngine.nativeStop();
        new Thread(() -> {
            LocalEngine.unloadModel();
            runOnUiThread(this::refreshLocalStatus);
        }, "local-unload").start();
    }

    private int localThreads() {
        return AppState.localThreads();
    }

    /** Fallback bila model GGUF tidak membawa chat template: format ChatML (Qwen dkk). */
    private String chatMlFallback(List<String> roles, List<String> contents) {
        return LocalGenLogic.chatMlFallback(roles, contents);
    }

    // ================= model local manager =================
    private File modelsDir() {
        return AppState.modelsDir(this);
    }

    private File currentModelFile() {
        return AppState.currentModelFile(this);
    }

    private String humanSize(long bytes) {
        return AppState.humanSize(bytes);
    }

    private void refreshLocalStatus() {
        if (localStatus == null) return;
        File f = currentModelFile();
        StringBuilder sb = new StringBuilder();
        if (!LocalEngine.isAvailable()) {
            sb.append(AppState.localUnavailableMessage());
        } else if (f.exists()) {
            AppState.CatalogModel cm = AppState.catalogByFile(f.getName());
            sb.append("Aktif: ").append(cm != null ? cm.name : f.getName())
                    .append(" · ").append(humanSize(f.length()));
            if (LocalEngine.nativeIsLoaded()) sb.append(" · termuat");
        } else {
            sb.append("Belum ada model aktif. Download di Chat (Ringan) "
                    + "atau import .gguf.");
        }
        localStatus.setText(I18n.tr(this, sb.toString()));
        refreshCatalogUi();
        refreshCategoryUi();
        updateStatusForMode();
    }

    // ================= katalog model local =================
    /** Kartu ringkas: nama + info, ukuran · RAM, status, tombol. */
    private void addCatalogCard(LinearLayout box, AppState.CatalogModel m) {
        LinearLayout card = card();
        LinearLayout titleRow = row();
        TextView name = label(m.name, 15, C_TEXT, true);
        name.setLayoutParams(new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        titleRow.addView(name);
        Button contoh = button("Contoh", C_SURFACE2, C_TEXT);
        contoh.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(40)));
        contoh.setOnClickListener(v -> showModelSample(m));
        titleRow.addView(contoh);
        FrameLayout info = iconButton(LineIconView.INFO, Color.TRANSPARENT, C_MUTED);
        info.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
        info.setContentDescription("Info " + m.name);
        info.setOnClickListener(v -> showModelInfo(m));
        titleRow.addView(info);
        card.addView(titleRow);
        TextView meta = label((m.recommended
                ? "Terbaik buat HP · " : "") + m.tier + " · "
                + humanSize(m.size)
                + (m.isPackage() ? " · paket " + m.files.length + " file" : "")
                + " · RAM " + m.minRamGb + " GB+",
                12, m.experimental ? C_DANGER : C_MUTED, m.experimental);
        card.addView(meta);
        TextView status = label("", 12, C_MUTED, false);
        status.setPadding(0, dp(2), 0, dp(4));
        card.addView(status);
        catalogStatusViews.put(m.id, status);

        LinearLayout row = row();
        Button dl = button("Download", C_SURFACE2, C_TEXT);
        dl.setOnClickListener(v -> onCatalogPrimary(m));
        row.addView(dl);
        catalogDownloadBtns.put(m.id, dl);
        Button use = button("Pakai", C_SURFACE2, C_TEXT);
        use.setOnClickListener(v -> onCatalogSecondary(m));
        row.addView(use);
        catalogUseBtns.put(m.id, use);
        Button del = button("Hapus", C_DANGER_BG, C_DANGER);
        del.setOnClickListener(v -> confirmDeleteCatalogModel(m));
        row.addView(del);
        catalogDeleteBtns.put(m.id, del);
        equalRow(row);
        card.addView(row);
        if (AppState.CAT_TTS.equals(m.category)) {
            Button play = button("Play", C_SURFACE2, C_TEXT);
            play.setOnClickListener(v -> playLocalTtsModel(m, play));
            catalogPlayBtns.put(m.id, play);
            card.addView(fullWidth(play));
        }
        box.addView(card);
        catalogCardViews.put(m.id, card);
    }

    /** Chip filter tingkat satu baris per kategori (bukan lipatan). */
    private void rebuildTierFilterChips(String category) {
        LinearLayout row = tierFilterRows.get(category);
        if (row == null) return;
        row.removeAllViews();
        String selectedTier = tierFilters.getOrDefault(category, "Semua");
        String[] tiers = {"Semua", "Ringan", "Seimbang", "Berat",
                "Eksperimental", "Uncensored"};
        for (String tier : tiers) {
            boolean selected = tier.equals(selectedTier);
            Button chip = button(tier, selected ? C_SURFACE2 : C_SURFACE,
                    selected ? C_TEXT : C_MUTED);
            chip.setBackground(roundedStroke(
                    selected ? C_SURFACE2 : C_SURFACE, 999,
                    selected ? categoryAccent(category) : C_BORDER));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40));
            lp.setMargins(0, dp(4), dp(8), dp(4));
            chip.setLayoutParams(lp);
            chip.setOnClickListener(v -> {
                tierFilters.put(category, tier);
                rebuildTierFilterChips(category);
                applyTierFilter(category);
            });
            row.addView(chip);
        }
    }

    private void applyTierFilter(String category) {
        String filter = tierFilters.getOrDefault(category, "Semua");
        for (AppState.CatalogModel m : AppState.allCatalog()) {
            String key = m.isCategoryModel() ? m.category : "Chat";
            if (!category.equals(key)) continue;
            View card = catalogCardViews.get(m.id);
            if (card != null) {
                card.setVisibility("Semua".equals(filter)
                        || filter.equals(m.tier)
                        ? View.VISIBLE : View.GONE);
            }
        }
    }

    /** Detail model: catatan, isi paket, lisensi, status mesin. */
    private void showModelInfo(AppState.CatalogModel m) {
        StringBuilder sb = new StringBuilder();
        sb.append(m.tier).append(" · ").append(m.badge).append("\n")
                .append(humanSize(m.size)).append(" · ").append(m.ramText)
                .append("\n\n").append(m.note);
        if (m.isPackage()) {
            sb.append("\n\nSatu paket ").append(m.files.length)
                    .append(" file, satu tombol Download:");
            for (AppState.PackageFile pf : m.files) {
                sb.append("\n• ").append(pf.file)
                        .append(" (").append(humanSize(pf.size)).append(")")
                        .append(AppState.packageFileComplete(pf, modelsDir())
                                ? " ✓" : "");
            }
        }
        if (m.isCategoryModel()) {
            sb.append("\n\nLisensi: ").append(m.license)
                    .append("\nStatus mesin: ").append(m.engineStatus)
                    .append("\nYang berfungsi sekarang: ")
                    .append(AppState.workingPathText(m.category));
        }
        dialog().setTitle(m.name).setMessage(sb.toString())
                .setNeutralButton("Contoh", (d, w) -> showModelSample(m))
                .setPositiveButton("OK", null).show();
    }

    /**
     * Contoh/sample ringkas model: ilustrasi tertanam berlabel jujur
     * (bukan hasil model, tanpa unduhan) dan teks contoh. Play TTS
     * local hanya aktif bila mesin modelnya benar-benar jalan.
     */
    private void showModelSample(AppState.CatalogModel m) {
        ModelSampleLogic.Sample sample = ModelSampleLogic.sampleFor(m);
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        if (ModelSampleLogic.KIND_IMAGE.equals(sample.kind)
                || ModelSampleLogic.KIND_VIDEO.equals(sample.kind)
                || ModelSampleLogic.KIND_BEFORE_AFTER.equals(sample.kind)) {
            View art = sampleIllustration(sample.kind);
            art.setLayoutParams(new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(170)));
            box.addView(art);
        }
        TextView prompt = label(sample.prompt, 13, C_MUTED, false);
        prompt.setPadding(0, dp(10), 0, 0);
        box.addView(prompt);
        TextView body = label(sample.body, 14, C_TEXT, false);
        body.setPadding(0, dp(8), 0, 0);
        body.setLineSpacing(0, 1.3f);
        box.addView(body);
        TextView labelView = caption(sample.label);
        labelView.setPadding(0, dp(10), 0, 0);
        box.addView(labelView);
        if (ModelSampleLogic.KIND_TTS.equals(sample.kind)) {
            Button play = button("Play", C_TEXT, Color.BLACK);
            boolean canPlay = m.engineReady
                    && AppState.packageComplete(m, modelsDir());
            play.setEnabled(canPlay);
            play.setAlpha(canPlay ? 1f : 0.35f);
            play.setOnClickListener(v -> playLocalTtsModel(m, play));
            box.addView(fullWidth(play));
        }
        dialog().setTitle(sample.title + " · " + m.name)
                .setView(box)
                .setPositiveButton("Tutup", null).show();
    }

    /** Ilustrasi contoh kecil digambar lokal (tanpa aset/unduhan). */
    private View sampleIllustration(String kind) {
        return new View(this) {
            @Override protected void onDraw(Canvas canvas) {
                super.onDraw(canvas);
                int w = getWidth(), h = getHeight();
                Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
                boolean beforeAfter =
                        ModelSampleLogic.KIND_BEFORE_AFTER.equals(kind);
                boolean video = ModelSampleLogic.KIND_VIDEO.equals(kind);
                // Langit
                paint.setColor(Color.parseColor("#2B3A55"));
                canvas.drawRect(0, 0, w, h, paint);
                if (beforeAfter) {
                    paint.setColor(Color.parseColor("#B85C2E"));
                    canvas.drawRect(w / 2f, 0, w, h, paint);
                }
                // Matahari
                paint.setColor(Color.parseColor("#F5C66B"));
                canvas.drawCircle(w * (beforeAfter ? 0.78f : 0.72f),
                        h * 0.34f, dp(22), paint);
                if (beforeAfter) {
                    paint.setColor(Color.parseColor("#D8DEE9"));
                    canvas.drawCircle(w * 0.24f, h * 0.30f, dp(16), paint);
                }
                // Bukit/gelombang
                paint.setColor(Color.parseColor(video ? "#1D5C63" : "#274435"));
                android.graphics.Path path = new android.graphics.Path();
                path.moveTo(0, h * 0.72f);
                path.quadTo(w * 0.30f, h * 0.52f, w * 0.55f, h * 0.72f);
                path.quadTo(w * 0.80f, h * 0.90f, w, h * 0.74f);
                path.lineTo(w, h);
                path.lineTo(0, h);
                path.close();
                canvas.drawPath(path, paint);
                // Kucing sederhana (lingkaran + telinga) untuk gambar/edit
                if (!video) {
                    float cx = w * 0.38f, cy = h * 0.68f;
                    paint.setColor(Color.parseColor("#E08A3C"));
                    canvas.drawCircle(cx, cy, dp(20), paint);
                    android.graphics.Path ear = new android.graphics.Path();
                    ear.moveTo(cx - dp(16), cy - dp(12));
                    ear.lineTo(cx - dp(10), cy - dp(30));
                    ear.lineTo(cx - dp(2), cy - dp(16));
                    ear.close();
                    canvas.drawPath(ear, paint);
                    ear.reset();
                    ear.moveTo(cx + dp(16), cy - dp(12));
                    ear.lineTo(cx + dp(10), cy - dp(30));
                    ear.lineTo(cx + dp(2), cy - dp(16));
                    ear.close();
                    canvas.drawPath(ear, paint);
                } else {
                    // Tombol putar poster video
                    paint.setColor(Color.parseColor("#F5F5F7"));
                    android.graphics.Path play = new android.graphics.Path();
                    play.moveTo(w * 0.46f, h * 0.38f);
                    play.lineTo(w * 0.46f, h * 0.62f);
                    play.lineTo(w * 0.60f, h * 0.50f);
                    play.close();
                    canvas.drawPath(play, paint);
                }
                if (beforeAfter) {
                    paint.setColor(Color.parseColor("#F5F5F7"));
                    paint.setTextSize(dp(12));
                    canvas.drawText("Sebelum", dp(10), dp(20), paint);
                    canvas.drawText("Sesudah", w / 2f + dp(10), dp(20), paint);
                    paint.setStrokeWidth(dp(2));
                    canvas.drawLine(w / 2f, 0, w / 2f, h, paint);
                }
            }
        };
    }

    /**
     * State kartu ringkas per paket: download=[Pause][Batal],
     * jeda=[Lanjut][Batal], lengkap chat=[Pakai/Aktif][Hapus],
     * lengkap kategori=[Pakai nonaktif][Hapus] (mesin belum bisa
     * jalan), belum lengkap=[Lengkapi/Lanjut][Pakai nonaktif][Hapus],
     * belum ada=[Download]. Terdownload hanya bila paket lengkap.
     */
    private void refreshCatalogUi() {
        if (catalogBox == null) return;
        String activeFile = prefs.getString("local_model", AppState.MODEL_FILE);
        String dlState = prefs.getString("dl_state", "idle");
        String dlId = prefs.getString("dl_model_id", "");
        long dlSpeed = prefs.getLong("dl_speed", 0);
        for (AppState.CatalogModel m : AppState.allCatalog()) {
            TextView status = catalogStatusViews.get(m.id);
            Button dl = catalogDownloadBtns.get(m.id);
            Button use = catalogUseBtns.get(m.id);
            Button del = catalogDeleteBtns.get(m.id);
            if (status == null || dl == null || use == null || del == null) continue;
            boolean downloaded = AppState.packageComplete(m, modelsDir());
            int completeFiles = AppState.packageCompleteCount(m, modelsDir());
            boolean isActive = m.isCategoryModel()
                    ? ("local:" + m.id).equals(categorySource(m.category))
                    : m.file.equals(activeFile);
            boolean isDlModel = m.id.equals(dlId) && !downloaded;
            boolean downloading = isDlModel && "downloading".equals(dlState);
            boolean waitingWifi = isDlModel && "waiting_wifi".equals(dlState);
            boolean paused = isDlModel && "paused".equals(dlState);
            boolean dlError = isDlModel && "error".equals(dlState);
            long packageBytes = AppState.packageBytes(m, modelsDir());
            boolean partial = !downloaded && packageBytes > 0;
            long done = (downloading || waitingWifi)
                    ? Math.max(packageBytes, prefs.getLong("dl_done", 0))
                    : packageBytes;
            long pct = done * 100 / Math.max(1, m.size);
            String missing = m.isPackage() && !downloaded
                    ? " · kurang " + (m.files.length - completeFiles)
                            + " dari " + m.files.length + " file"
                    : "";

            StringBuilder sb = new StringBuilder();
            if (isActive && downloaded) {
                sb.append("Aktif · Terdownload lengkap");
            } else if (downloaded && m.isCategoryModel() && !m.engineReady) {
                sb.append("Terdownload lengkap · belum bisa dipakai");
            } else if (downloaded) {
                sb.append("Terdownload lengkap");
            } else if (downloading) {
                sb.append("Mendownload paket ").append(pct).append("%")
                        .append(missing)
                        .append(speedEtaSuffix(done, m.size, dlSpeed));
            } else if (waitingWifi) {
                sb.append("Menunggu WiFi · ").append(pct).append("%")
                        .append(missing);
            } else if (paused) {
                sb.append("Dijeda · ").append(pct).append("%").append(missing);
            } else if (dlError) {
                sb.append("Terputus · ").append(pct).append("%").append(missing);
            } else if (partial) {
                sb.append(completeFiles > 0 ? "Belum lengkap · " : "Parsial · ")
                        .append(pct).append("%").append(missing);
            } else {
                sb.append("Belum didownload");
                if (m.isCategoryModel() && !m.engineReady) {
                    sb.append(" · belum bisa dipakai");
                }
            }
            status.setText(I18n.tr(this, sb.toString()));
            status.setTextColor(isActive && downloaded ? C_ACCENT : C_MUTED);
            Button play = catalogPlayBtns.get(m.id);
            if (play != null) {
                boolean canPlay = downloaded && m.engineReady;
                play.setText(I18n.tr(this, canPlay ? "Play"
                        : downloaded ? "Play · belum bisa dipakai"
                        : "Play · download dulu"));
                setBtnState(play, canPlay);
            }

            dl.setVisibility(View.VISIBLE);
            use.setVisibility(View.VISIBLE);
            del.setVisibility(View.VISIBLE);
            if (downloading || waitingWifi) {
                dl.setText(I18n.tr(this, "Pause"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                use.setText(I18n.tr(this, "Batal"));
                setBtnStyle(use, C_DANGER_BG, C_DANGER);
                setBtnState(use, true);
                del.setVisibility(View.GONE);
            } else if (paused || dlError) {
                dl.setText(I18n.tr(this, "Lanjut"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                use.setText(I18n.tr(this, "Batal"));
                setBtnStyle(use, C_DANGER_BG, C_DANGER);
                setBtnState(use, true);
                del.setVisibility(View.GONE);
            } else if (downloaded) {
                dl.setVisibility(View.GONE);
                if (m.isCategoryModel() && !m.engineReady) {
                    // Mesin belum bisa jalan: Pakai tampil nonaktif.
                    use.setText(I18n.tr(this, "Pakai"));
                    setBtnStyle(use, C_SURFACE2, C_TEXT);
                    setBtnState(use, false);
                } else {
                    use.setText(I18n.tr(this, isActive ? "Aktif" : "Pakai"));
                    setBtnStyle(use, C_SURFACE2, C_TEXT);
                    setBtnState(use, !isActive);
                }
                del.setText(I18n.tr(this, "Hapus"));
                setBtnStyle(del, C_DANGER_BG, C_DANGER);
                setBtnState(del, true);
            } else if (partial) {
                dl.setText(I18n.tr(this,
                        completeFiles > 0 ? "Lengkapi" : "Lanjut"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                if (m.isCategoryModel() && !m.engineReady) {
                    use.setText(I18n.tr(this, "Pakai"));
                    setBtnStyle(use, C_SURFACE2, C_TEXT);
                    setBtnState(use, false);
                } else if (m.isCategoryModel()) {
                    use.setText(I18n.tr(this, "Pakai"));
                    setBtnStyle(use, C_SURFACE2, C_TEXT);
                    setBtnState(use, false);
                } else {
                    use.setVisibility(View.GONE);
                }
                del.setText(I18n.tr(this, "Hapus"));
                setBtnStyle(del, C_DANGER_BG, C_DANGER);
                setBtnState(del, true);
            } else {
                dl.setText(I18n.tr(this, "Download"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                use.setVisibility(View.GONE);
                del.setVisibility(View.GONE);
            }
        }
        refreshSectionSummaries();
    }

    private void setBtnStyle(Button b, int bg, int fg) {
        b.setBackground(rounded(bg, 12));
        b.setTextColor(fg);
    }

    /** " • 2 MB/s • sisa ~7m 30d" bila kecepatan diketahui. */
    private String speedEtaSuffix(long done, long total, long speedBps) {
        if (speedBps <= 0) return "";
        long etaSec = Math.max(0, (total - done) / speedBps);
        String eta;
        if (etaSec >= 3600) eta = (etaSec / 3600) + "j " + ((etaSec % 3600) / 60) + "m";
        else if (etaSec >= 60) eta = (etaSec / 60) + "m " + (etaSec % 60) + "d";
        else eta = etaSec + "d";
        return " • " + humanSize(speedBps) + "/s • sisa ~" + eta;
    }

    /** Tombol utama kartu: Download / Lanjut download / Pause sesuai state. */
    private void onCatalogPrimary(AppState.CatalogModel m) {
        String dlState = prefs.getString("dl_state", "idle");
        boolean isDlModel = m.id.equals(prefs.getString("dl_model_id", ""));
        if (isDlModel && ("downloading".equals(dlState) || "waiting_wifi".equals(dlState))) {
            DownloadService.requestPause();
            Toast.makeText(this, I18n.tr(this, "Download dijeda"), Toast.LENGTH_SHORT).show();
            refreshDownloadUi();
            return;
        }
        if (isDlModel && ("paused".equals(dlState) || "error".equals(dlState))) {
            startDownloadService(m.id);
            return;
        }
        confirmDownload(m);
    }

    /** Tombol kedua kartu: Pakai, atau Batal download saat download model ini. */
    private void onCatalogSecondary(AppState.CatalogModel m) {
        String dlState = prefs.getString("dl_state", "idle");
        boolean isDlModel = m.id.equals(prefs.getString("dl_model_id", ""));
        if (isDlModel && ("downloading".equals(dlState) || "waiting_wifi".equals(dlState)
                || "paused".equals(dlState) || "error".equals(dlState))) {
            confirmCancelDownload(m);
            return;
        }
        useCatalogModel(m);
    }

    /** Batal download selalu konfirmasi: file sebagian akan dihapus. */
    private void confirmCancelDownload(AppState.CatalogModel m) {
        long done = AppState.packageBytes(m, modelsDir());
        dialog()
                .setTitle("Batalkan download?")
                .setMessage("Download paket " + m.name + " akan dibatalkan dan "
                        + "file sebagian dihapus (progres paket "
                        + humanSize(done) + " dari " + humanSize(m.size)
                        + "). File paket yang sudah lengkap tetap disimpan "
                        + "dan bisa dilengkapi nanti. Kalau mau mempertahankan "
                        + "progres sebagian, pakai Pause saja.")
                .setPositiveButton("Batal download", (d, w) -> {
                    DownloadService.requestCancel();
                    if (!DownloadService.workerRunning) {
                        DownloadService.cleanupPartial(this);
                    }
                    Toast.makeText(this, I18n.tr(this, "Download dibatalkan"),
                            Toast.LENGTH_SHORT).show();
                    refreshDownloadUi();
                })
                .setNegativeButton("Kembali", null)
                .show();
    }

    /** Tombol nonaktif dibuat redup jelas, bukan cuma tidak bisa diklik. */
    private void setBtnState(Button b, boolean enabled) {
        b.setEnabled(enabled);
        b.setAlpha(enabled ? 1f : 0.35f);
    }

    private void useCatalogModel(AppState.CatalogModel m) {
        if (m.isCategoryModel() && m.engineReady) {
            if (!AppState.packageComplete(m, modelsDir())) {
                Toast.makeText(this, I18n.tr(this,
                        "Download paket " + m.name + " dulu sampai lengkap."),
                        Toast.LENGTH_LONG).show();
                return;
            }
            setCategorySource(m.category, "local:" + m.id);
            Toast.makeText(this, I18n.tr(this, "Model aktif: " + m.name),
                    Toast.LENGTH_SHORT).show();
            refreshCatalogUi();
            refreshCategoryModelRows();
            refreshCategoryUi();
            return;
        }
        if (m.isCategoryModel() || !m.engineReady) {
            // Tidak pernah dipilih aktif; arahkan ke jalur berfungsi.
            Toast.makeText(this, I18n.tr(this,
                    m.name + " belum bisa dipakai (mesin belum dibundel). "
                            + "Yang berfungsi sekarang: "
                            + AppState.workingPathText(m.category) + "."),
                    Toast.LENGTH_LONG).show();
            return;
        }
        File dest = new File(modelsDir(), m.file);
        if (!dest.exists() || !AppState.isGguf(dest)) {
            Toast.makeText(this, I18n.tr(this, "Model belum terdownload"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (AgentService.running) {
            Toast.makeText(this, "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        if (LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
            unloadLocalAsync();
        }
        prefs.edit().putString("local_model", m.file).apply();
        Toast.makeText(this, I18n.tr(this, "Model aktif: " + m.name), Toast.LENGTH_SHORT).show();
        refreshLocalStatus();
    }

    private void confirmDeleteCatalogModel(AppState.CatalogModel m) {
        if (AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        long total = AppState.packageBytes(m, modelsDir());
        boolean anyFile = total > 0;
        if (!anyFile) {
            for (AppState.PackageFile pf : m.files) {
                if (new File(modelsDir(), pf.file).exists()
                        || new File(modelsDir(), pf.file + ".part").exists()) {
                    anyFile = true;
                    break;
                }
            }
        }
        if (!anyFile) {
            Toast.makeText(this, I18n.tr(this, "Tidak ada file model ini di HP"),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String dlState = prefs.getString("dl_state", "idle");
        if (("downloading".equals(dlState) || "waiting_wifi".equals(dlState))
                && m.id.equals(prefs.getString("dl_model_id", ""))) {
            Toast.makeText(this, "Model ini sedang didownload — pause/batalkan dulu",
                    Toast.LENGTH_LONG).show();
            return;
        }
        boolean complete = AppState.packageComplete(m, modelsDir());
        dialog()
                .setTitle(complete ? "Hapus model?" : "Hapus file paket?")
                .setMessage(m.name + " (" + humanSize(total) + ", "
                        + m.files.length + " file paket) akan dihapus dari HP. "
                        + "Download ulang satu paket bila nanti dibutuhkan.")
                .setPositiveButton("Hapus", (d, w) -> {
                    boolean wasActive = m.file.equals(
                            prefs.getString("local_model", AppState.MODEL_FILE));
                    if (wasActive && LocalEngine.isAvailable()
                            && LocalEngine.nativeIsLoaded()) {
                        unloadLocalAsync();
                    }
                    for (AppState.PackageFile pf : m.files) {
                        File dest = new File(modelsDir(), pf.file);
                        if (dest.exists()) dest.delete();
                        SegmentedDownloader.deletePartial(
                                new File(modelsDir(), pf.file + ".part"));
                    }
                    if (wasActive) {
                        prefs.edit().putString("local_model",
                                AppState.MODEL_FILE).apply();
                    }
                    if (m.id.equals(prefs.getString("dl_model_id", ""))) {
                        prefs.edit().putString("dl_state", "idle")
                                .putLong("dl_done", 0).apply();
                    }
                    AppState.sanitizeUnavailableCategorySources(this);
                    refreshLocalStatus();
                    refreshDownloadUi();
                    refreshCategoryModelRows();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDownload(AppState.CatalogModel m) {
        if (AppState.packageComplete(m, modelsDir())) {
            Toast.makeText(this, m.isCategoryModel() && !m.engineReady
                    ? "Paket sudah lengkap (" + humanSize(m.size)
                            + "), tapi belum bisa dipakai: mesin belum "
                            + "dibundel. Yang berfungsi: "
                            + AppState.workingPathText(m.category) + "."
                    : "Model sudah ada (" + humanSize(m.size)
                            + "), tidak perlu download lagi",
                    Toast.LENGTH_LONG).show();
            if (!m.isCategoryModel() || m.engineReady) useCatalogModel(m);
            return;
        }
        String dlState = prefs.getString("dl_state", "idle");
        if (("downloading".equals(dlState) || "waiting_wifi".equals(dlState))
                && !m.id.equals(prefs.getString("dl_model_id", ""))) {
            AppState.CatalogModel cur = AppState.catalogById(prefs.getString("dl_model_id", ""));
            Toast.makeText(this, "Download " + cur.name + " sedang jalan. "
                    + "Hanya satu download dalam satu waktu — pause/selesaikan dulu.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        long existing = AppState.packageBytes(m, modelsDir());
        int completeFiles = AppState.packageCompleteCount(m, modelsDir());
        long remaining = Math.max(0, m.size - existing);
        long free = modelsDir().getUsableSpace();
        // Ruang aman: 1 GB untuk model besar, 100 MB untuk file kategori kecil.
        long margin = m.size > 1024L * 1024 * 1024
                ? 1024L * 1024 * 1024 : 100L * 1024 * 1024;
        if (free < remaining + margin) {
            dialog()
                    .setTitle("Storage tidak cukup")
                    .setMessage(m.name + " butuh download " + humanSize(remaining)
                            + " + ruang aman " + humanSize(margin)
                            + ", sedangkan ruang kosong HP tinggal " + humanSize(free)
                            + ".\n\nKosongkan storage dulu (mis. hapus model lain di katalog) "
                            + "lalu coba lagi.")
                    .setPositiveButton("Mengerti", null)
                    .show();
            return;
        }
        long ram = AppState.totalRamBytes(this);
        StringBuilder msg = new StringBuilder();
        if (m.isCategoryModel() && !m.engineReady) {
            msg.append("PERINGATAN: model ini BELUM BISA DIPAKAI di "
                    + "versi ini (mesin offline-nya belum dibundel). "
                    + "Download hanya untuk persiapan; tombol Pakai"
                    + (AppState.CAT_TTS.equals(m.category) ? "/Play" : "")
                    + " akan tetap nonaktif. Yang berfungsi sekarang: ")
                    .append(AppState.workingPathText(m.category))
                    .append(".\n\n");
        }
        msg.append(m.name).append("\n").append(m.badge)
                .append("\nUkuran paket: ").append(humanSize(m.size));
        if (m.isPackage()) {
            msg.append(" (").append(m.files.length)
                    .append(" file, satu tombol Download)");
            for (AppState.PackageFile pf : m.files) {
                msg.append("\n• ").append(pf.file).append(" (")
                        .append(humanSize(pf.size)).append(")")
                        .append(AppState.packageFileComplete(pf, modelsDir())
                                ? " — sudah ada" : "");
            }
        }
        if (existing > 0) {
            msg.append("\nSudah ada: ").append(humanSize(existing))
                    .append(", kurang diunduh: ").append(humanSize(remaining))
                    .append(". File yang sudah lengkap tidak diunduh ulang.");
        }
        msg.append("\nKebutuhan: ").append(m.ramText)
                .append("\nRAM total HP ini: ")
                .append(ram > 0 ? humanSize(ram) : "tidak diketahui")
                .append("\nRuang kosong HP: ").append(humanSize(free));
        if (ram > 0 && ram < (m.minRamGb - 0.7) * 1024 * 1024 * 1024) {
            msg.append("\n\nRAM HP ini (").append(humanSize(ram))
                    .append(") di bawah minimum model ini (").append(m.minRamGb)
                    .append(" GB): kemungkinan besar gagal dimuat / aplikasi dibunuh "
                            + "sistem / sangat lambat. Tetap download atas risikomu sendiri?");
        }
        if (m.isCategoryModel()) {
            msg.append("\n\nLisensi: ").append(m.license)
                    .append("\nStatus mesin: ").append(m.engineStatus)
                    .append(m.engineReady
                            ? ". Setelah download selesai model langsung "
                                    + "bisa dipakai offline."
                            : ". Model ini tidak bisa dipilih aktif sampai "
                                    + "mesinnya dibundel; yang berfungsi sekarang: "
                                    + AppState.workingPathText(m.category) + ".");
            if (m.experimental) {
                msg.append("\n\nKategori ini sangat berat/eksperimental di HP. "
                        + "Baca catatan di kartunya dulu; download ini belum membuat "
                        + "fiturnya jalan offline.");
            }
        } else if (m.experimental) {
            msg.append("\n\nModel eksperimental 30B (teks saja, tanpa vision). "
                    + "Butuh RAM bebas sekitar 10 GB+. Jawaban akan lambat dan HP panas.");
            if (ram > 0 && ram < 10.5 * 1024 * 1024 * 1024) {
                msg.append("\n\nRAM HP ini di bawah kelas 12 GB: model ini hampir pasti "
                        + "tidak bisa jalan (gagal dimuat / aplikasi dibunuh sistem). "
                        + "Download 8,37 GB kemungkinan besar sia-sia. "
                        + "Tetap lanjut atas risikomu sendiri?");
            } else if (ram > 0 && ram < 14.5 * 1024 * 1024 * 1024) {
                msg.append("\n\nRAM HP ini kelas 12 GB: mungkin bisa dimuat, tapi sangat "
                        + "mepet — tutup aplikasi lain, siap-siap lambat, panas, dan bisa gagal. "
                        + "Tetap lanjut?");
            } else {
                msg.append("\n\nRAM HP ini kelas 16 GB+: peluang jalan lebih besar, "
                        + "tapi tetap lambat & panas. Tetap lanjut?");
            }
        } else if (m.size > 4L * 1024 * 1024 * 1024) {
            msg.append("\n\nModel besar: di HP akan lambat dan panas, konteks dibatasi "
                    + "1024 token. Pastikan baterai cukup / sambil dicas.");
        }
        msg.append("\n\nDownload berjalan di background dengan notifikasi progress; "
                + "aplikasi boleh ditutup. Disarankan WiFi.");
        dialog()
                .setTitle(m.isCategoryModel() && !m.engineReady
                        ? "Belum bisa dipakai — tetap download?"
                        : completeFiles > 0 ? "Lengkapi paket?"
                        : existing > 0 ? "Lanjutkan download?"
                        : "Download model local?")
                .setMessage(msg.toString())
                .setPositiveButton(m.isCategoryModel() && !m.engineReady
                                ? "Tetap download"
                                : completeFiles > 0 ? "Lengkapi"
                                : existing > 0 ? "Lanjutkan" : "Download",
                        (d, w) -> startDownloadService(m.id))
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startDownloadService() {
        startDownloadService(prefs.getString("dl_model_id", "qwen2.5-1.5b"));
    }

    private void startDownloadService(String modelId) {
        requestNotificationPermission();
        prefs.edit().putBoolean("dl_wifi_only", wifiOnlyCheck == null || wifiOnlyCheck.isChecked()).apply();
        try {
            DownloadService.start(this, modelId);
            Toast.makeText(this, I18n.tr(this, "Download berjalan di background"), Toast.LENGTH_SHORT).show();
        } catch (Exception e) {
            showError("Gagal memulai download background: " + e.getMessage());
        }
        refreshDownloadUi();
    }

    private void refreshDownloadUi() {
        if (downloadText == null) return;
        AppState.CatalogModel m = AppState.catalogById(prefs.getString("dl_model_id", "qwen2.5-1.5b"));
        String state = prefs.getString("dl_state", "idle");
        long done = prefs.getLong("dl_done", 0);
        long total = prefs.getLong("dl_total", m.size);
        long speed = prefs.getLong("dl_speed", 0);
        long partBytes = AppState.packageBytes(m, modelsDir());
        if ("paused".equals(state) || "error".equals(state) || "idle".equals(state)) {
            done = partBytes;
            total = m.size;
        } else {
            done = Math.max(done, partBytes);
        }
        boolean active = "downloading".equals(state) || "waiting_wifi".equals(state);
        downloadProgress.setVisibility(active || "paused".equals(state) ? View.VISIBLE : View.GONE);
        downloadProgress.setProgress((int) (done * 1000 / Math.max(1, total)));
        pauseResumeBtn.setVisibility(active || "paused".equals(state) || "error".equals(state)
                ? View.VISIBLE : View.GONE);
        pauseResumeBtn.setText(I18n.tr(this, active ? "Pause" : "Lanjut"));
        cancelDlBtn.setVisibility(active || "paused".equals(state) || "error".equals(state)
                ? View.VISIBLE : View.GONE);
        switch (state) {
            case "downloading":
                downloadText.setText(m.name + " · " + (done * 100 / Math.max(1, total)) + "%"
                        + speedEtaSuffix(done, total, speed));
                break;
            case "waiting_wifi":
                downloadText.setText(I18n.tr(this, "Menunggu WiFi: ") + m.name);
                break;
            case "paused":
                downloadText.setText(m.name + " · " + I18n.tr(this, "Dijeda")
                        + " " + (done * 100 / Math.max(1, total)) + "%");
                break;
            case "error":
                downloadText.setText(prefs.getString("dl_error", "Download gagal"));
                break;
            case "done":
                downloadText.setText(I18n.tr(this, "Selesai: ") + m.name);
                break;
            default:
                if (partBytes > 0) {
                    downloadText.setText(m.name + " · " + humanSize(partBytes));
                } else {
                    downloadText.setText(I18n.tr(this, ""));
                }
                break;
        }
        refreshCatalogUi();
    }

    private void updateAgentModeDesc() {
        if (agentModeDesc == null) return;
        agentModeDesc.setText(agentModePos == 1
                ? "Cepat: model tetap di RAM dan memakai thread CPU penuh, tugas langsung jalan."
                : "Hemat: model dimuat saat ada tugas lalu dilepas, thread dibatasi, "
                        + "ada jeda antar tugas. Lebih hemat RAM dan baterai.");
    }

    private void refreshAgentUi() {
        if (agentStatus == null) return;
        boolean enabled = prefs.getBoolean("agent_enabled", false);
        if (agentSwitch.isChecked() != enabled) {
            initializing = true;
            agentSwitch.setChecked(enabled);
            initializing = false;
        }
        StringBuilder sb = new StringBuilder();
        sb.append(enabled
                ? "Status: siaga (" + ("cepat".equals(prefs.getString("agent_mode", "hemat"))
                        ? "Cepat, model di RAM" : "Hemat, model dimuat saat ada tugas") + ")"
                : "Status: mati");
        if (AgentService.running
                && LocalJobLogic.KIND_CHAT.equals(AgentService.currentKind)) {
            sb.append("\nChat local sedang jalan di background (")
                    .append(AgentService.currentModelName).append(").");
        } else if (AgentService.running) {
            sb.append("\nSedang mikir mengerjakan tugas…");
        }
        int[] bat = AppState.battery(this);
        sb.append("\nBaterai ").append(bat[0]).append("%")
                .append(bat[1] == 1 ? " (dicas)" : "");
        if (enabled && bat[0] < 20 && bat[1] == 0
                && !prefs.getBoolean("agent_battery_override", false)) {
            sb.append(" — tugas menunggu sampai dicas/override.");
        }
        agentStatus.setText(I18n.tr(this, sb.toString()));

        JSONArray tasks = AgentService.loadTasks(this);
        if (tasks.length() == 0) {
            taskListText.setText(I18n.tr(this, "Belum ada tugas. Nyalakan Agent Siaga, pilih mode Local Offline, "
                    + "lalu kirim pesan seperti biasa."));
            return;
        }
        StringBuilder tb = new StringBuilder("Tugas terakhir:\n");
        int from = Math.max(0, tasks.length() - 8);
        for (int i = tasks.length() - 1; i >= from; i--) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            String st = t.optString("status", "?");
            String icon = "done".equals(st) ? "Selesai" : "running".equals(st) ? "Berjalan"
                    : "queued".equals(st) ? "Antri" : "stopped".equals(st) ? "Berhenti" : "Gagal";
            String prompt = t.optString("prompt", "").replace('\n', ' ');
            if (prompt.length() > 60) prompt = prompt.substring(0, 60) + "…";
            tb.append(icon).append(" · ")
                    .append(LocalJobLogic.KIND_CHAT.equals(
                            LocalJobLogic.normalizeKind(t.optString("kind")))
                            ? "Chat" : "Agent")
                    .append(" — ").append(prompt);
            String err = t.optString("error", "");
            if (!err.isEmpty() && !"done".equals(st)) tb.append("\n    ").append(err);
            String meter = t.optString("meter", "");
            if (!meter.isEmpty()) tb.append("\n    ").append(meter);
            tb.append("\n");
        }
        taskListText.setText(I18n.tr(this, tb.toString()));
    }

    // ================= polling UI background =================
    private final Runnable pollRunnable = new Runnable() {
        @Override public void run() {
            refreshDownloadUi();
            refreshAgentUi();
            JSONObject pending = activeConversationId == null ? null
                    : AgentService.pendingTaskForConversation(MainActivity.this, activeConversationId);
            if (pending != null && pendingAiBubble != null
                    && activeConversationId.equals(pendingAgentConversationId)) {
                String partial = AgentService.currentTaskId == pending.optLong("id")
                        && !AgentService.currentPartial.isEmpty()
                        ? AgentService.currentPartial
                        : pending.optString("partial", "");
                if (!partial.isEmpty()) {
                    pendingAiBubble.setText(partial);
                } else {
                    long started = pending.optLong("started_at",
                            pending.optLong("created", 0));
                    pendingAiBubble.setText(I18n.tr(MainActivity.this, LocalGenLogic.stageText(
                            LocalGenLogic.STAGE_PROMPT, 0, 0, 0,
                            started > 0 ? System.currentTimeMillis() - started : 0)));
                }
                scrollToBottomIfPinned();
            }
            syncLocalGeneratingState();
            checkLocalTaskState();
            checkVideoJobResult();
            refreshChatIfChanged(false);
            pollHandler.postDelayed(this, 1000);
        }
    };

    private void startPolling() {
        pollHandler.removeCallbacks(pollRunnable);
        pollHandler.postDelayed(pollRunnable, 1000);
    }

    /** Muat ulang bubble bila riwayat berubah (mis. jawaban agent masuk). */
    private void refreshChatIfChanged(boolean force) {
        // Generasi langsung di percakapan yang sedang dibuka: bubble streaming
        // yang mengurus tampilan, jangan render ulang.
        if (generating && activeConversationId != null
                && activeConversationId.equals(generationConversationId)) return;
        List<ConversationStore.Conversation> convs = ConversationStore.loadAll(this);
        ConversationStore.Conversation c = activeConversation(convs);
        int pendingTasks = 0;
        JSONArray tasks = AgentService.loadTasks(this);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            String st = t.optString("status", "");
            if (!"queued".equals(st) && !"running".equals(st)) continue;
            String taskConv = t.optString("conversation_id", "");
            if (taskConv.isEmpty() || taskConv.equals(activeConversationId)) pendingTasks++;
        }
        boolean changed = c == null
                || !activeConversationId.equals(renderedConversationId)
                || c.updated != renderedUpdated
                || c.messages.size() != renderedCount
                || (pendingTasks > 0 && pendingAiBubble == null)
                || (pendingTasks == 0 && pendingAiBubble != null
                        && activeConversationId.equals(pendingAgentConversationId));
        if (force || changed) {
            renderActiveConversation();
            refreshConversationList();
        }
    }

    private void importModel() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        try {
            startActivityForResult(intent, REQ_IMPORT);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih file: " + e.getMessage());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_CAMERA) {
            if (resultCode == RESULT_OK) handleCameraResult(data);
            return;
        }
        if (resultCode != RESULT_OK || data == null) return;
        if (requestCode == REQ_EXPORT_BACKUP) {
            if (data.getData() != null) startExportBackup(data.getData());
            return;
        }
        if (requestCode == REQ_IMPORT_BACKUP) {
            if (data.getData() != null) startImportBackup(data.getData());
            return;
        }
        if (requestCode == REQ_ATTACH_VIDEO) {
            if (data.getData() != null) handleAttachVideo(data.getData());
            return;
        }
        if (requestCode == REQ_VIDEO_TO_TEXT) {
            if (data.getData() != null) {
                Uri uri = data.getData();
                String prompt = !pendingVideoPrompt.isEmpty() ? pendingVideoPrompt
                        : videoTextPromptField == null ? ""
                        : videoTextPromptField.getText().toString();
                pendingVideoPrompt = "";
                explainVideoFromFrames(uri, queryDisplayName(uri, "video.mp4"), prompt);
            }
            return;
        }
        if (requestCode == REQ_ATTACH_FILE) {
            if (data.getData() != null) handleAttachFile(data.getData());
            return;
        }
        if (requestCode == REQ_ATTACH_IMAGE) {
            if (data.getData() != null) handleAttachImage(data.getData());
            return;
        }
        if (requestCode == REQ_SAVE_NEW_FILE) {
            Uri dest = data.getData();
            if (dest != null && pendingRevisedContent != null) {
                final String revised = pendingRevisedContent;
                new Thread(() -> {
                    try {
                        writeTextToUri(dest, revised);
                        runOnUiThread(() -> {
                            pendingRevisedContent = null;
                            clearPendingRevisionPersisted();
                            saveRevisionBtn.setVisibility(View.GONE);
                            addInfoBubble("Revisi tersimpan sebagai file baru: "
                                    + queryDisplayName(dest, revisedFileName()));
                            scrollToBottom();
                        });
                    } catch (Exception e) {
                        runOnUiThread(() -> showError("Gagal menyimpan file baru: "
                                + e.getMessage()));
                    }
                }).start();
            }
            return;
        }
        if (requestCode != REQ_IMPORT) return;
        Uri uri = data.getData();
        if (uri == null) return;
        String name = "model-import.gguf";
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && cur.getString(idx) != null) name = cur.getString(idx);
            }
        } catch (Exception ignored) {}
        final String fileName = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (!fileName.toLowerCase(Locale.US).endsWith(".gguf")) {
            showError("File yang dipilih bukan .gguf: " + fileName
                    + "\nPilih model format GGUF ya.");
            return;
        }
        setStatusText(I18n.tr(this, "Mengimpor " + fileName + " …"));
        new Thread(() -> {
            File dest = new File(modelsDir(), fileName);
            File part = new File(modelsDir(), fileName + ".part");
            try (InputStream in = getContentResolver().openInputStream(uri);
                 OutputStream out = new FileOutputStream(part)) {
                if (in == null) throw new Exception("File tidak bisa dibaca.");
                byte[] buf = new byte[64 * 1024];
                int n;
                long done = 0;
                while ((n = in.read(buf)) != -1) {
                    out.write(buf, 0, n);
                    done += n;
                    final long d = done;
                    runOnUiThread(() -> downloadText.setText(I18n.tr(this, "Import: " + humanSize(d))));
                }
                if (dest.exists()) dest.delete();
                if (!part.renameTo(dest)) throw new Exception("Gagal menyimpan hasil import.");
                prefs.edit().putString("local_model", fileName).apply();
                runOnUiThread(() -> {
                    downloadText.setText(I18n.tr(this, "Import selesai: " + fileName));
                    refreshLocalStatus();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError("Import gagal: " + e.getMessage()));
            }
        }).start();
    }

    private void chooseSavedModel() {
        List<AppState.LocalModel> models = AppState.downloadedLocalModels(modelsDir());
        if (models.isEmpty()) {
            Toast.makeText(this, I18n.tr(this, "Belum ada model tersimpan"), Toast.LENGTH_SHORT).show();
            return;
        }
        String[] names = new String[models.size()];
        for (int i = 0; i < models.size(); i++) {
            names[i] = models.get(i).name + " (" + humanSize(models.get(i).size) + ")";
        }
        dialog()
                .setTitle("Pilih model local")
                .setItems(names, (d, which) -> {
                    if (LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
                        unloadLocalAsync();
                    }
                    prefs.edit().putString("local_model", models.get(which).file).apply();
                    refreshLocalStatus();
                    refreshCatalogUi();
                    updateStatusForMode();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void loadLocalModel(boolean toast) {
        if (!LocalEngine.isAvailable()) {
            showError(AppState.localUnavailableMessage());
            return;
        }
        if (AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, "Agent sedang mengerjakan tugas, tunggu/stop dulu", Toast.LENGTH_SHORT).show();
            return;
        }
        File f = currentModelFile();
        if (!f.exists()) {
            Toast.makeText(this, "Model belum ada, download/import dulu", Toast.LENGTH_LONG).show();
            return;
        }
        setStatusText(I18n.tr(this, "Memuat model local…"));
        new Thread(() -> {
            String err = LocalEngine.loadModel(f.getAbsolutePath(),
                    AppState.contextForModelFile(f), localThreads());
            runOnUiThread(() -> {
                if (err == null) {
                    if (toast) Toast.makeText(this, I18n.tr(this, "Model termuat"), Toast.LENGTH_SHORT).show();
                } else {
                    showError("Gagal memuat model: " + err
                            + " (RAM bebas mungkin kurang untuk model sebesar ini; "
                            + "tutup aplikasi berat lain, atau kembali pakai model kecil "
                            + "seperti Qwen2.5 1.5B dari katalog.)");
                }
                refreshLocalStatus();
            });
        }).start();
    }

    private void confirmDeleteModel() {
        if (AgentService.hasPendingLocal(this)) {
            Toast.makeText(this, "Agent sedang mengerjakan tugas, tunggu/stop dulu",
                    Toast.LENGTH_SHORT).show();
            return;
        }
        File f = currentModelFile();
        if (!f.exists()) {
            Toast.makeText(this, I18n.tr(this, "Tidak ada model untuk dihapus"), Toast.LENGTH_SHORT).show();
            return;
        }
        dialog()
                .setTitle("Hapus model?")
                .setMessage(f.getName() + " (" + humanSize(f.length()) + ") akan dihapus dari HP.")
                .setPositiveButton("Hapus", (d, w) -> {
                    if (LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
                        unloadLocalAsync();
                    }
                    f.delete();
                    refreshLocalStatus();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    // ================= Video to Text (frame -> vision) =================
    private void pickVideoForText() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_VIDEO_TO_TEXT);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih video: " + e.getMessage());
        }
    }

    /**
     * Ekstrak beberapa frame video (MediaMetadataRetriever) lalu kirim ke
     * vision cloud/LAN. Jujur: hanya frame, audio tidak ditranskripsi
     * (mesin Whisper offline belum dibundel).
     */
    private void explainVideoFromFrames(Uri uri, String name, String prompt) {
        if (generating) {
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu jawaban selesai dulu, atau pencet Stop."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        String instruction = prompt == null || prompt.trim().isEmpty()
                ? I18n.tr(this, "Jelaskan isi video ini.") : prompt.trim();
        setStatusText(I18n.tr(this, "Mengambil frame dari video…"));
        new Thread(() -> {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            List<String> dataUrls = new ArrayList<>();
            Bitmap firstThumb = null;
            try {
                retriever.setDataSource(this, uri);
                long durationMs = 0;
                String dur = retriever.extractMetadata(
                        MediaMetadataRetriever.METADATA_KEY_DURATION);
                if (dur != null) {
                    try { durationMs = Long.parseLong(dur); } catch (Exception ignored) {}
                }
                for (long tsMs : CategoryLogic.frameTimestampsMs(durationMs)) {
                    Bitmap frame = retriever.getFrameAtTime(tsMs * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC);
                    if (frame == null) continue;
                    int maxSide = 768;
                    if (Math.max(frame.getWidth(), frame.getHeight()) > maxSide) {
                        float scale = (float) maxSide
                                / Math.max(frame.getWidth(), frame.getHeight());
                        frame = Bitmap.createScaledBitmap(frame,
                                Math.max(1, Math.round(frame.getWidth() * scale)),
                                Math.max(1, Math.round(frame.getHeight() * scale)),
                                true);
                    }
                    ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                    frame.compress(Bitmap.CompressFormat.JPEG, 80, jpeg);
                    dataUrls.add("data:image/jpeg;base64,"
                            + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP));
                    if (firstThumb == null) firstThumb = frame;
                }
                if (dataUrls.isEmpty()) {
                    throw new Exception(I18n.tr(this,
                            "Tidak ada frame yang bisa diambil dari video ini "
                                    + "(format tidak didukung atau video rusak)."));
                }
                final Bitmap thumb = firstThumb;
                final int frameCount = dataUrls.size();
                runOnUiThread(() -> {
                    hidePanels();
                    String note = I18n.ID.equals(I18n.lang(this))
                            ? "\n\n(Gambar-gambar ini adalah " + frameCount
                                    + " frame dari satu video, berurutan dari awal "
                                    + "ke akhir. Jelaskan berdasarkan frame saja; "
                                    + "audio video tidak tersedia.)"
                            : "\n\n(These images are " + frameCount
                                    + " frames from one video, in order from start "
                                    + "to end. Explain from the frames only; the "
                                    + "video audio is not available.)";
                    sendVisionMessage(
                            "Video to Text: " + name + " (" + frameCount + " frame)\n"
                                    + instruction,
                            instruction + note, dataUrls, thumb);
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError(
                        I18n.tr(this, "Gagal membaca video: ") + e.getMessage()));
            } finally {
                try { retriever.release(); } catch (Exception ignored) {}
            }
        }).start();
    }

    /** Kirim pesan vision multi-gambar (frame video) ke cloud/LAN. */
    private void sendVisionMessage(String display, String instruction,
                                   List<String> imageDataUrls, Bitmap thumb) {
        if (generating) {
            Toast.makeText(this, I18n.tr(this,
                    "Tunggu jawaban selesai dulu, atau pencet Stop."),
                    Toast.LENGTH_SHORT).show();
            return;
        }
        saveAllSettings();
        JSONArray visionContent = new JSONArray();
        try {
            visionContent.put(new JSONObject().put("type", "text")
                    .put("text", instruction));
            for (String url : imageDataUrls) {
                visionContent.put(new JSONObject().put("type", "image_url")
                        .put("image_url", new JSONObject().put("url", url)));
            }
        } catch (Exception ignored) {}
        final String convId = activeConversationId;
        generationConversationId = convId;
        editInFlight = false;
        history.add(new String[]{"user", display});
        ConversationStore.appendMessage(this, convId, "user", display);
        final List<String[]> contextSnapshot =
                MediaResultLogic.sanitizeChatContext(history);
        addBubble("user", display);
        if (thumb != null) addImageBubble(thumb);
        scrollToBottom();
        TextView aiBubble = addBubble("assistant", "…");
        scrollToBottom();
        setGenerating(true);
        sendCloud(aiBubble, null, visionContent, convId, contextSnapshot,
                AppState.CAT_V2T);
    }

    // ================= lampiran file & gambar =================
    private void pickAttachFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*",
                "application/json", "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/msword"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_ATTACH_FILE);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih file: " + e.getMessage());
        }
    }

    private void pickAttachImage() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_ATTACH_IMAGE);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih gambar: " + e.getMessage());
        }
    }

    private void takePhoto() {
        try {
            File dir = new File(getCacheDir(), "camera");
            if (!dir.exists()) dir.mkdirs();
            String name = "foto-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)
                    .format(new Date()) + ".jpg";
            cameraPhotoFile = new File(dir, name);
            cameraPhotoUri = CameraFileProvider.uriFor(this, name);
            Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
            intent.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, cameraPhotoUri);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                    | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.setClipData(android.content.ClipData.newRawUri("foto", cameraPhotoUri));
            startActivityForResult(intent, REQ_CAMERA);
        } catch (Exception e) {
            // Fallback: kamera tanpa EXTRA_OUTPUT (hasil thumbnail).
            try {
                cameraPhotoFile = null;
                cameraPhotoUri = null;
                startActivityForResult(
                        new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE),
                        REQ_CAMERA);
            } catch (Exception e2) {
                showError("Tidak bisa membuka kamera: " + e2.getMessage());
            }
        }
    }

    private void handleCameraResult(Intent data) {
        if (cameraPhotoFile != null && cameraPhotoFile.exists()
                && cameraPhotoFile.length() > 0) {
            handleAttachImage(Uri.fromFile(cameraPhotoFile));
            return;
        }
        Object thumb = data == null ? null : data.getExtras() == null
                ? null : data.getExtras().get("data");
        if (thumb instanceof Bitmap) {
            setImageAttachment((Bitmap) thumb, "foto-kamera.jpg");
        } else {
            Toast.makeText(this, "Foto tidak tersimpan, coba lagi ya",
                    Toast.LENGTH_SHORT).show();
        }
    }

    private void pickAttachVideo() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("video/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_ATTACH_VIDEO);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih video: " + e.getMessage());
        }
    }

    private void handleAttachVideo(Uri uri) {
        String name = queryDisplayName(uri, "video.mp4");
        long size = 0;
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.SIZE);
                if (idx >= 0 && !cur.isNull(idx)) size = cur.getLong(idx);
            }
        } catch (Exception ignored) {}
        clearAttachment();
        attachVideoUri = uri;
        attachVideoName = name;
        attachThumb.setVisibility(View.GONE);
        attachLabel.setText("Video: " + name + (size > 0 ? " (" + humanSize(size) + ")" : ""));
        attachEditCheck.setVisibility(View.GONE);
        attachRow.setVisibility(View.VISIBLE);
        setStatusText(I18n.tr(this, "Video terlampir. Kirim untuk dijelaskan "
                + "dari frame-nya (audio tidak ditranskripsi), atau pilih "
                + "kategori Text to Video untuk membuat video baru."));
    }

    /** Pasang bitmap sebagai lampiran gambar chat (dipakai kamera thumbnail). */
    private void setImageAttachment(Bitmap bmp, String name) {
        setStatusText(I18n.tr(this, "Menyiapkan gambar " + name + " …"));
        new Thread(() -> {
            Bitmap shown = bmp;
            int maxSide = 1568;
            if (Math.max(shown.getWidth(), shown.getHeight()) > maxSide) {
                float scale = (float) maxSide
                        / Math.max(shown.getWidth(), shown.getHeight());
                shown = Bitmap.createScaledBitmap(shown,
                        Math.max(1, Math.round(shown.getWidth() * scale)),
                        Math.max(1, Math.round(shown.getHeight() * scale)), true);
            }
            ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
            shown.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);
            String dataUrl = "data:image/jpeg;base64,"
                    + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
            final Bitmap fShown = shown;
            runOnUiThread(() -> {
                clearAttachment();
                attachImageBitmap = fShown;
                attachImageDataUrl = dataUrl;
                attachImageName = name;
                attachThumb.setImageBitmap(fShown);
                attachThumb.setVisibility(View.VISIBLE);
                attachLabel.setText("Foto: " + name + " (" + fShown.getWidth()
                        + "×" + fShown.getHeight() + ")");
                attachEditCheck.setVisibility(View.GONE);
                attachRow.setVisibility(View.VISIBLE);
                setStatusText(currentMode == 1
                        ? "Foto terlampir — vision local menyusul di tahap berikutnya, "
                                + "kirim akan menawarkan pindah ke Cloud/LAN."
                        : "Foto terlampir. Tulis pertanyaan lalu kirim "
                                + "(butuh model vision di provider).");
            });
        }).start();
    }

    private String queryDisplayName(Uri uri, String fallback) {
        try (Cursor cur = getContentResolver().query(uri, null, null, null, null)) {
            if (cur != null && cur.moveToFirst()) {
                int idx = cur.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0 && cur.getString(idx) != null) return cur.getString(idx);
            }
        } catch (Exception ignored) {}
        return fallback;
    }

    private void handleAttachFile(Uri uri) {
        String name = queryDisplayName(uri, "file.txt");
        try {
            getContentResolver().takePersistableUriPermission(uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                            | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (Exception ignored) {}
        boolean document = DocumentTextExtractor.isSupported(name);
        String lowerName = name.toLowerCase(Locale.ROOT);
        boolean binaryDocument = lowerName.endsWith(".pdf")
                || lowerName.endsWith(".docx") || lowerName.endsWith(".doc");
        if (!document && !EditProtocol.isSupportedTextFile(name)) {
            showError("Jenis file ini belum didukung untuk dibaca/diedit: " + name
                    + "\nYang didukung: PDF, Word (.docx), txt, md, dan file "
                    + "kode/teks umum (java, kt, py, js, ts, html, css, xml, "
                    + "json, csv, log, sh, lua, dll).");
            return;
        }
        setStatusText(I18n.tr(this, "Membaca " + name + " …"));
        new Thread(() -> {
            try {
                byte[] bytes;
                try (InputStream in = getContentResolver().openInputStream(uri);
                     ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    if (in == null) throw new Exception("File tidak bisa dibaca.");
                    byte[] buf = new byte[32 * 1024];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        out.write(buf, 0, n);
                        int maxBytes = document
                                ? DocumentTextExtractor.MAX_BYTES
                                : EditProtocol.MAX_FILE_BYTES;
                        if (out.size() > maxBytes) {
                            throw new Exception("File terlalu besar (" + humanSize(out.size())
                                    + "+). Batas lampiran " + humanSize(maxBytes)
                                    + " supaya tidak kepenuhan konteks model. "
                                    + "Potong filenya atau kirim bagian yang perlu saja.");
                        }
                    }
                    bytes = out.toByteArray();
                }
                String content;
                if (document) {
                    content = DocumentTextExtractor.extract(name, bytes);
                    if (content == null || content.trim().isEmpty()) {
                        throw new Exception("Teks dokumen tidak ditemukan. "
                                + "PDF hasil scan gambar butuh OCR dan belum "
                                + "didukung; coba PDF/Word yang teksnya bisa dipilih.");
                    }
                } else {
                    for (byte b : bytes) {
                        if (b == 0) throw new Exception("File ini sepertinya biner, bukan teks: " + name);
                    }
                    content = new String(bytes, StandardCharsets.UTF_8);
                }
                runOnUiThread(() -> {
                    clearAttachment();
                    attachFileUri = uri;
                    attachFileName = name;
                    attachFileContent = content;
                    attachFileSize = bytes.length;
                    attachLabel.setText("File: " + name + " (" + humanSize(bytes.length) + ")");
                    attachThumb.setVisibility(View.GONE);
                    attachEditCheck.setVisibility(binaryDocument
                            ? View.GONE : View.VISIBLE);
                    attachEditCheck.setChecked(false);
                    attachRow.setVisibility(View.VISIBLE);
                    setStatusText(binaryDocument
                            ? "Dokumen terlampir. Tulis pertanyaan, atau kirim "
                                    + "kosong untuk ringkasan isi dokumen."
                            : "File terlampir. Centang \"Edit file\" untuk minta revisi, "
                                    + "atau lepas centang untuk sekadar tanya isinya. "
                                    + "Kirim kosong untuk ringkasan.");
                    updateStatusForMode();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError("Gagal melampirkan file: " + e.getMessage()));
            }
        }).start();
    }

    /** Decode gambar, perkecil maks sisi 1568px, kompres JPEG, jadikan data URL. */
    private void handleAttachImage(Uri uri) {
        String name = queryDisplayName(uri, "gambar.jpg");
        setStatusText(I18n.tr(this, "Menyiapkan gambar " + name + " …"));
        new Thread(() -> {
            try {
                Bitmap bmp;
                try (InputStream in = getContentResolver().openInputStream(uri)) {
                    if (in == null) throw new Exception("Gambar tidak bisa dibaca.");
                    bmp = BitmapFactory.decodeStream(in);
                }
                if (bmp == null) throw new Exception("Format gambar tidak dikenal: " + name);
                int maxSide = 1568;
                int w = bmp.getWidth(), h = bmp.getHeight();
                if (Math.max(w, h) > maxSide) {
                    float scale = (float) maxSide / Math.max(w, h);
                    bmp = Bitmap.createScaledBitmap(bmp,
                            Math.max(1, Math.round(w * scale)),
                            Math.max(1, Math.round(h * scale)), true);
                }
                ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
                bmp.compress(Bitmap.CompressFormat.JPEG, 85, jpeg);
                String dataUrl = "data:image/jpeg;base64,"
                        + Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP);
                final Bitmap shown = bmp;
                runOnUiThread(() -> {
                        clearAttachment();
                        attachImageBitmap = shown;
                        attachImageDataUrl = dataUrl;
                        attachImageName = name;
                        attachThumb.setImageBitmap(shown);
                        attachThumb.setVisibility(View.VISIBLE);
                        attachLabel.setText("Foto: " + name + " (" + shown.getWidth()
                                + "×" + shown.getHeight() + ")");
                        attachEditCheck.setVisibility(View.GONE);
                        attachRow.setVisibility(View.VISIBLE);
                        setStatusText(currentMode == 1
                                ? "Gambar terlampir — vision local menyusul di tahap berikutnya, "
                                        + "kirim akan menawarkan pindah ke Cloud/LAN."
                                : "Gambar terlampir. Tulis pertanyaan lalu Kirim "
                                        + "(butuh model vision di provider).");
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError("Gagal melampirkan gambar: " + e.getMessage()));
            }
        }).start();
    }

    private void clearAttachment() {
        attachFileUri = null;
        attachFileName = null;
        attachFileContent = null;
        attachFileSize = 0;
        attachImageBitmap = null;
        attachImageDataUrl = null;
        attachImageName = null;
        attachVideoUri = null;
        attachVideoName = null;
        if (attachRow != null) attachRow.setVisibility(View.GONE);
    }

    private void addImageBubble(Bitmap bmp) {
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.END);
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setBackground(rounded(C_SURFACE2, 20));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        LinearLayout.LayoutParams ivlp = new LinearLayout.LayoutParams(dp(190), dp(142));
        ivlp.setMargins(dp(2), dp(4), dp(2), dp(4));
        iv.setLayoutParams(ivlp);
        wrap.addView(iv);
        chatBox.addView(wrap);
    }

    /**
     * Hasil kategori berupa file nempel di percakapan: gambar tampil,
     * audio/video kartu file, semua dengan Simpan/Bagikan (+Putar
     * untuk audio/video). File ada di folder media (Galeri + backup).
     */
    private void addMediaBubble(File f) {
        addMediaBubble(f, null);
    }

    private void addMediaBubble(File f, MessageRef ref) {
        if (f == null || !f.exists()) return;
        String name = f.getName().toLowerCase(Locale.US);
        boolean video = name.endsWith(".mp4");
        boolean audio = name.endsWith(".wav") || name.endsWith(".mp3")
                || name.endsWith(".m4a") || name.endsWith(".ogg");
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setBackground(roundedStroke(C_SURFACE, 16, C_BORDER));
        col.setPadding(dp(12), dp(10), dp(12), dp(8));
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.setMargins(dp(2), dp(4), dp(2), dp(4));
        col.setLayoutParams(clp);
        attachFileLongPress(col, ref, f);
        if (!video && !audio) {
            Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
            if (bmp != null) {
                ImageView iv = new ImageView(this);
                iv.setImageBitmap(bmp);
                iv.setAdjustViewBounds(true);
                iv.setMaxWidth(dp(280));
                iv.setMaxHeight(dp(280));
                iv.setBackground(rounded(C_SURFACE2, 12));
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new ViewOutlineProvider() {
                    @Override public void getOutline(View view, Outline outline) {
                        outline.setRoundRect(0, 0, view.getWidth(),
                                view.getHeight(), dp(12));
                    }
                });
                attachFileLongPress(iv, ref, f);
                col.addView(iv);
            }
        }
        String kindLabel = video ? "Video" : audio ? "Audio" : "Gambar";
        TextView label = label(kindLabel + " — " + f.getName()
                + " (" + humanSize(f.length()) + ")", 12, C_MUTED, false);
        label.setPadding(0, dp(6), 0, dp(2));
        attachFileLongPress(label, ref, f);
        col.addView(label);
        LinearLayout actions = row();
        if (video) {
            Button play = smallActionButton("Putar");
            play.setOnClickListener(v -> playVideoFile(f));
            actions.addView(play);
        } else if (audio) {
            Button play = smallActionButton("Putar");
            play.setOnClickListener(v -> toggleAudioFile(f, play));
            actions.addView(play);
        }
        Button save = smallActionButton("Simpan");
        save.setOnClickListener(v -> saveMediaFileToGallery(f, true));
        actions.addView(save);
        Button share = smallActionButton("Bagikan");
        share.setOnClickListener(v -> shareMediaFile(f));
        actions.addView(share);
        col.addView(actions);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(Gravity.START);
        attachFileLongPress(wrap, ref, f);
        wrap.addView(col);
        chatBox.addView(wrap);
    }

    private Button smallActionButton(String text) {
        Button b = button(text, C_SURFACE2, C_TEXT);
        b.setTextSize(13);
        b.setMinHeight(dp(44));
        b.setPadding(dp(14), dp(4), dp(14), dp(4));
        return b;
    }

    // Pemutar audio hasil TTS di chat.
    private android.media.MediaPlayer audioPlayer;
    private File audioPlayingFile;
    private Button audioPlayBtn;

    private void toggleAudioFile(File f, Button btn) {
        if (audioPlayer != null && f.equals(audioPlayingFile)
                && audioPlayer.isPlaying()) {
            stopAudioFile();
            return;
        }
        stopAudioFile();
        stopTts();
        try {
            audioPlayer = new android.media.MediaPlayer();
            audioPlayer.setDataSource(f.getAbsolutePath());
            audioPlayer.setOnCompletionListener(mp -> stopAudioFile());
            audioPlayer.setOnErrorListener((mp, what, extra) -> {
                stopAudioFile();
                Toast.makeText(this, I18n.tr(this, "Audio tidak bisa diputar."),
                        Toast.LENGTH_SHORT).show();
                return true;
            });
            audioPlayer.prepare();
            audioPlayer.start();
            audioPlayingFile = f;
            audioPlayBtn = btn;
            if (btn != null) btn.setText(I18n.tr(this, "Berhenti"));
        } catch (Exception e) {
            stopAudioFile();
            showError("Audio tidak bisa diputar: " + e.getMessage());
        }
    }

    private void stopAudioFile() {
        if (audioPlayer != null) {
            try { audioPlayer.stop(); } catch (Exception ignored) {}
            try { audioPlayer.release(); } catch (Exception ignored) {}
            audioPlayer = null;
        }
        audioPlayingFile = null;
        if (audioPlayBtn != null) {
            audioPlayBtn.setText(I18n.tr(this, "Putar"));
            audioPlayBtn = null;
        }
    }

    // ================= simpan revisi file =================
    private void showRevisionDialog() {
        if (pendingRevisedContent == null) {
            Toast.makeText(this, I18n.tr(this, "Belum ada revisi file"), Toast.LENGTH_SHORT).show();
            return;
        }
        String diff = EditProtocol.diffSummary(
                pendingOriginalContent == null ? "" : pendingOriginalContent,
                pendingRevisedContent, 60);
        CustomDialog.Builder b = dialog()
                .setTitle("Simpan revisi " + pendingRevisedName + "?")
                .setMessage(diff + "\n\nTidak ada yang ditulis sebelum kamu memilih. "
                        + "\"Timpa file asal\" membuat backup otomatis dulu di folder "
                        + "backup aplikasi.")
                .setPositiveButton("Simpan sebagai file baru", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("text/plain");
                    intent.putExtra(Intent.EXTRA_TITLE, revisedFileName());
                    try {
                        startActivityForResult(intent, REQ_SAVE_NEW_FILE);
                    } catch (Exception e) {
                        showError("Tidak bisa membuka dialog simpan: " + e.getMessage());
                    }
                })
                .setNegativeButton("Nanti saja", null);
        if (pendingOriginalUri != null) {
            b.setNeutralButton("Timpa file asal (+backup)", (d, w) -> overwriteOriginalFile());
        }
        b.show();
    }

    private String revisedFileName() {
        String name = pendingRevisedName == null ? "file.txt" : pendingRevisedName;
        int dot = name.lastIndexOf('.');
        if (dot > 0) return name.substring(0, dot) + "-revisi" + name.substring(dot);
        return name + "-revisi";
    }

    private void writeTextToUri(Uri uri, String content) throws Exception {
        try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
            if (out == null) throw new Exception("File tujuan tidak bisa ditulis.");
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void overwriteOriginalFile() {
        if (pendingRevisedContent == null || pendingOriginalUri == null) return;
        final String revised = pendingRevisedContent;
        final String original = pendingOriginalContent == null ? "" : pendingOriginalContent;
        final Uri uri = pendingOriginalUri;
        final String name = pendingRevisedName;
        new Thread(() -> {
            try {
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
                File backup = new File(AppState.backupsDir(this),
                        stamp + "-" + (name == null ? "file" : name));
                try (FileOutputStream fos = new FileOutputStream(backup)) {
                    fos.write(original.getBytes(StandardCharsets.UTF_8));
                }
                writeTextToUri(uri, revised);
                runOnUiThread(() -> {
                    pendingRevisedContent = null;
                    clearPendingRevisionPersisted();
                    saveRevisionBtn.setVisibility(View.GONE);
                    addInfoBubble(name + " ditimpa dengan revisi AI. Backup isi lama: "
                            + backup.getName() + " (folder backup internal aplikasi).");
                    scrollToBottom();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError("Gagal menimpa file asal: " + e.getMessage()
                        + "\nMungkin file asal tidak writable dari aplikasi ini. "
                        + "Pakai \"Simpan sebagai file baru\" saja."));
            }
        }).start();
    }

    // ================= gambar & video =================
    // ================= gambar & video (dari kategori composer) =================
    /** Simpan pengaturan Gambar & Video dari menu Provider. */
    private void saveMediaSettings() {
        if (mediaAspectSpinner == null) return;
        prefs.edit()
                .putString("media_aspect", String.valueOf(mediaAspectSpinner.getSelectedItem()))
                .putString("media_fal_duration", String.valueOf(falDurationSpinner.getSelectedItem()))
                .putString("media_fal_aspect", String.valueOf(falAspectSpinner.getSelectedItem()))
                .apply();
        refreshCategoryUi();
    }

    /** Galeri ringkas: daftar hasil generate; ketuk untuk lihat/putar. */
    private void showGalleryDialog() {
        File[] files = AppState.mediaDir(this).listFiles();
        List<File> media = new ArrayList<>();
        if (files != null) {
            for (File f : files) if (f.isFile()) media.add(f);
        }
        media.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        if (media.isEmpty()) {
            dialog().setTitle("Galeri")
                    .setMessage("Belum ada hasil. Generate dari kategori "
                            + "Text to Image / Text to Video di composer.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final CustomDialog[] holder = new CustomDialog[1];
        int shown = 0;
        for (File f : media) {
            if (shown++ >= 30) break;
            String lower = f.getName().toLowerCase(Locale.US);
            boolean video = lower.endsWith(".mp4");
            boolean audio = lower.endsWith(".wav") || lower.endsWith(".mp3")
                    || lower.endsWith(".m4a") || lower.endsWith(".ogg");
            Button b = button((video ? "Video — " : audio ? "Audio — " : "Gambar — ")
                    + f.getName()
                    + "  (" + humanSize(f.length()) + ")", C_SURFACE, C_TEXT);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setBackground(roundedStroke(C_SURFACE, 14, C_BORDER));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.setMargins(0, dp(3), 0, dp(3));
            b.setLayoutParams(glp);
            b.setOnClickListener(v -> {
                if (holder[0] != null) holder[0].dismiss();
                lastMediaFile = f;
                if (video) playLastVideo();
                else if (audio) showGalleryAudio(f);
                else showGalleryImage(f);
            });
            box.addView(b);
        }
        holder[0] = dialog().setTitle("Galeri").setView(box)
                .setNegativeButton("Tutup", null).show();
    }

    private void showGalleryImage(File f) {
        Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
        if (bmp == null) {
            showError("Gambar tidak bisa dibuka: " + f.getName());
            return;
        }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(bmp);
        iv.setAdjustViewBounds(true);
        iv.setMaxHeight(dp(420));
        iv.setBackground(rounded(C_SURFACE, 16));
        iv.setClipToOutline(true);
        iv.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(16));
            }
        });
        dialog().setTitle(f.getName()).setView(iv)
                .setPositiveButton("Simpan ke Galeri HP",
                        (d, w) -> saveLastMediaToGallery(true))
                .setNeutralButton("Bagikan", (d, w) -> shareLastMedia())
                .setNegativeButton("Tutup", null)
                .show();
    }

    private void showGalleryAudio(File f) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        Button play = button("Putar", C_TEXT, Color.BLACK);
        play.setOnClickListener(v -> toggleAudioFile(f, play));
        box.addView(fullWidth(play));
        dialog().setTitle(f.getName()).setView(box)
                .setPositiveButton("Simpan ke Galeri HP",
                        (d, w) -> saveMediaFileToGallery(f, true))
                .setNeutralButton("Bagikan", (d, w) -> shareMediaFile(f))
                .setNegativeButton("Tutup", (d, w) -> stopAudioFile())
                .show();
    }

    private void startImageGenerate(String prompt, boolean edit,
                                    String source, TextView chatBubble) {
        saveMediaSettings();
        String category = edit ? AppState.CAT_I2I : AppState.CAT_T2I;
        ProviderStore.Provider prov = categoryProvider(category);
        if (prov == null) {
            offerSuitableModel(category,
                    "Belum ada provider gambar yang mampu " + category);
            if (chatBubble != null) {
                chatBubble.setText(I18n.tr(this,
                        "Belum ada provider gambar. Pilih/tambah provider "
                                + "di pemilih model kategori."));
            }
            return;
        }
        String key = ProviderStore.key(this, prov);
        if (prov.needsKey() && key.isEmpty()) {
            dialog()
                    .setTitle("API key kosong")
                    .setMessage("Isi API key " + prov.name + " dulu.")
                    .setPositiveButton("Edit provider", (d, w) ->
                            showProviderEdit(prov.copy(), false))
                    .setNegativeButton("Batal", null)
                    .show();
            if (chatBubble != null) {
                chatBubble.setText(I18n.tr(this,
                        "API key " + prov.name + " masih kosong."));
            }
            return;
        }
        String aspect = String.valueOf(mediaAspectSpinner.getSelectedItem());
        mediaBusy = true;
        setStatusText((edit ? "Mengedit" : "Membuat") + " gambar via "
                + prov.name + "…");
        new Thread(() -> {
            try {
                MediaApi.ImageResult result = MediaApi.generateImageProvider(
                        prov.kind, prov.base, key, prov.modelFor(category),
                        prompt, aspect, source);
                String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date());
                File last = null;
                for (int i = 0; i < result.images.size(); i++) {
                    String ext = MediaApi.extensionForMime(result.mimeTypes.get(i));
                    File out = new File(AppState.mediaDir(this),
                            "gambar-" + stamp + (result.images.size() > 1 ? "-" + (i + 1) : "")
                                    + "." + ext);
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        fos.write(result.images.get(i));
                    }
                    last = out;
                }
                final File saved = last;
                final String text = result.text;
                runOnUiThread(() -> {
                    mediaBusy = false;
                    lastMediaFile = saved;
                    String doneText = I18n.tr(this, "Gambar jadi: "
                            + (saved == null ? "" : saved.getName())
                            + (text == null || text.trim().isEmpty()
                                    ? "" : "\n" + text.trim()));
                    setStatusText(doneText);
                    if (chatBubble != null) {
                        chatBubble.setText(doneText);
                        ConversationStore.appendMessage(this,
                                activeConversationId, "assistant", doneText);
                        history.add(new String[]{"assistant", doneText});
                        if (saved != null) addMediaBubble(saved);
                        scrollToBottomIfPinned();
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mediaBusy = false;
                    setStatusText(I18n.tr(this, "Gagal: " + friendlyError(e)));
                    if (chatBubble != null) {
                        chatBubble.setText(I18n.tr(this,
                                "Generate/edit gambar gagal: ")
                                + friendlyError(e));
                    } else {
                        showError("Generate/edit gambar gagal:\n"
                                + friendlyError(e));
                    }
                });
            }
        }).start();
    }

    private void startVideoGenerate(String prompt, TextView chatBubble) {
        String source = categorySource(AppState.CAT_T2V);
        ProviderStore.Provider prov = categoryProvider(AppState.CAT_T2V);
        if (prov == null && "cloud:fal".equals(source)) {
            // Legacy fal.ai: key/endpoint lama, belum jadi provider.
            ProviderStore.Provider legacy = ProviderStore.fromKind("fal");
            legacy.name = "fal.ai";
            legacy.id = "";
            legacy.categoryModels.put(AppState.CAT_T2V,
                    falEndpointField.getText().toString().trim());
            startVideoGenerateWithProvider(prompt, legacy,
                    falKeyField.getText().toString().trim(), chatBubble,
                    false);
            return;
        }
        if (prov == null) {
            offerSuitableModel(AppState.CAT_T2V,
                    "Belum ada provider Text to Video yang mampu");
            return;
        }
        startVideoGenerateWithProvider(prompt, prov,
                ProviderStore.key(this, prov), chatBubble, false);
    }

    /**
     * Submit job video ke provider terpilih (fal/HF queue, Replicate,
     * Gemini Veo operation, Gemini Omni sinkron di MediaService).
     * Sample memakai jalur sama dengan prompt adegan Text to Video.
     */
    private void startVideoGenerateWithProvider(String prompt,
                                                ProviderStore.Provider prov,
                                                String key,
                                                TextView chatBubble,
                                                boolean sample) {
        saveMediaSettings();
        if (prov.needsKey() && (key == null || key.trim().isEmpty())) {
            showError("API key " + prov.name + " masih kosong. "
                    + "Isi di menu Provider.");
            return;
        }
        if (MediaService.hasActiveJob(this)) {
            showError("Masih ada job video yang berjalan di background. "
                    + "Tunggu selesai dulu ya (ada notifikasi saat jadi).");
            return;
        }
        String model = prov.modelFor(AppState.CAT_T2V);
        String duration = String.valueOf(falDurationSpinner.getSelectedItem());
        String aspect = String.valueOf(falAspectSpinner.getSelectedItem());
        String extra = falExtraJsonField.getText().toString();
        String source = sample ? null : mediaSourceDataUrl;
        mediaSourceDataUrl = null;
        final String convId = activeConversationId;
        mediaBusy = true;
        setStatusText(I18n.tr(this, "Mengirim job video ke " + prov.name + "…"));
        requestNotificationPermission();
        String fKey = key == null ? "" : key.trim();
        new Thread(() -> {
            try {
                JSONObject job = new JSONObject()
                        .put("provider_kind", prov.kind)
                        .put("provider_id", prov.id)
                        .put("provider_name", prov.name)
                        .put("model", model)
                        .put("prompt", prompt)
                        .put("duration", duration)
                        .put("aspect", aspect)
                        .put("created", System.currentTimeMillis())
                        .put("status", "queued")
                        .put("file", "")
                        .put("error", "")
                        .put("conversation_id", convId == null ? "" : convId)
                        .put("attached", false);
                switch (prov.kind) {
                    case "fal": {
                        JSONObject payload = MediaApi.buildFalPayload(
                                prompt, duration, aspect, source, extra);
                        MediaApi.FalSubmit submit =
                                MediaApi.falSubmit(model, fKey, payload);
                        job.put("request_id", submit.requestId)
                                .put("status_url", submit.statusUrl)
                                .put("response_url", submit.responseUrl)
                                .put("cancel_url", submit.cancelUrl);
                        break;
                    }
                    case "huggingface": {
                        JSONObject payload = MediaApi.buildFalPayload(
                                prompt, duration, aspect, source, extra);
                        MediaApi.FalSubmit submit =
                                MediaApi.hfFalSubmit(model, fKey, payload);
                        job.put("request_id", submit.requestId)
                                .put("status_url", submit.statusUrl)
                                .put("response_url", submit.responseUrl)
                                .put("cancel_url", submit.cancelUrl);
                        break;
                    }
                    case "replicate": {
                        JSONObject input = new JSONObject()
                                .put("prompt", prompt)
                                .put("aspect_ratio", aspect);
                        if (source != null && !source.isEmpty()) {
                            input.put("first_frame_image", source);
                        }
                        MediaApi.Prediction pred =
                                MediaApi.replicateSubmit(prov.base, fKey, model, input);
                        job.put("request_id", pred.id)
                                .put("poll_url", pred.getUrl);
                        break;
                    }
                    case "gemini": {
                        if (model.startsWith("veo-")) {
                            String operation = MediaApi.veoSubmit(
                                    fKey, model, prompt, aspect, duration);
                            job.put("operation", operation);
                        }
                        // Gemini Omni: MediaService menjalankan request
                        // sinkron dari prompt/model/aspect/duration job.
                        break;
                    }
                    default:
                        throw new Exception("Provider " + prov.name
                                + " belum mendukung Text to Video.");
                }
                MediaService.saveJob(this, job);
                runOnUiThread(() -> {
                    mediaBusy = false;
                    try {
                        MediaService.start(this);
                        String jobText = I18n.tr(this, "Job video terkirim dan berjalan di background. "
                                + "Boleh tinggal aplikasi — ada notifikasi saat selesai. "
                                + "Hasilnya ada di Galeri.");
                        setStatusText(jobText);
                        if (chatBubble != null) {
                            chatBubble.setText(jobText);
                            ConversationStore.appendMessage(this,
                                    convId, "assistant", jobText);
                            if (convId != null
                                    && convId.equals(activeConversationId)) {
                                history.add(new String[]{"assistant", jobText});
                            }
                        } else if (sample) {
                            Toast.makeText(this, I18n.tr(this,
                                    "Sample video jalan di background via "
                                            + prov.name + "."),
                                    Toast.LENGTH_LONG).show();
                        }
                    } catch (Exception e) {
                        setStatusText(I18n.tr(this, "Job terkirim, tapi service background gagal start: "
                                + e.getMessage() + " Buka aplikasi lagi untuk melanjutkan polling."));
                    }
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mediaBusy = false;
                    setStatusText(I18n.tr(this, "Gagal mengirim video: " + friendlyError(e)));
                    if (chatBubble != null) {
                        chatBubble.setText(I18n.tr(this,
                                "Generate video gagal dimulai: ")
                                + friendlyError(e));
                    } else {
                        showError("Generate video gagal dimulai:\n"
                                + friendlyError(e));
                    }
                });
            }
        }).start();
    }

    /**
     * Hasil video background nempel sebagai file di percakapan asal:
     * job selesai/gagal yang belum ditempel ditambahkan sekali sebagai
     * pesan "Video jadi: file.mp4" + kartu file (Putar/Simpan/Bagikan).
     */
    private void checkVideoJobResult() {
        JSONObject job = MediaService.loadJob(this);
        if (job == null || job.optBoolean("attached", false)) return;
        String status = job.optString("status", "");
        boolean done = "done".equals(status);
        boolean error = "error".equals(status);
        if (!done && !error) return;
        String convId = job.optString("conversation_id", "");
        if (convId.isEmpty()) convId = activeConversationId;
        File f = done ? new File(job.optString("file", "")) : null;
        String msg;
        if (done && f != null && f.exists()) {
            msg = MediaResultLogic.resultText(
                    MediaResultLogic.KIND_VIDEO, f.getName());
            lastMediaFile = f;
        } else if (done) {
            msg = I18n.tr(this, "Video selesai tapi file hasilnya tidak ditemukan. "
                    + "Cek Galeri.");
            f = null;
        } else {
            msg = I18n.tr(this, "Generate video gagal: ")
                    + job.optString("error", "");
        }
        try {
            job.put("attached", true);
            MediaService.saveJob(this, job);
        } catch (Exception ignored) {}
        if (convId == null) return;
        ConversationStore.appendMessage(this, convId, "assistant", msg);
        if (convId.equals(activeConversationId)) {
            history.add(new String[]{"assistant", msg});
            addBubble("assistant", msg);
            scrollToBottomIfPinned();
        }
        refreshConversationList();
    }

    private Uri saveLastMediaToGallery(boolean toast) {
        return saveMediaFileToGallery(lastMediaFile, toast);
    }

    /** Salin file hasil kategori ke galeri HP via MediaStore. */
    private Uri saveMediaFileToGallery(File f, boolean toast) {
        if (f == null || !f.exists()) {
            if (toast) Toast.makeText(this, I18n.tr(this, "Belum ada hasil media"), Toast.LENGTH_SHORT).show();
            return null;
        }
        String lower = f.getName().toLowerCase(Locale.US);
        boolean video = lower.endsWith(".mp4");
        boolean audio = lower.endsWith(".wav") || lower.endsWith(".mp3")
                || lower.endsWith(".m4a") || lower.endsWith(".ogg");
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            values.put(MediaStore.MediaColumns.MIME_TYPE,
                    video ? "video/mp4" : audio ? "audio/wav"
                    : (lower.endsWith(".jpg") ? "image/jpeg" : "image/png"));
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        (video ? Environment.DIRECTORY_MOVIES
                                : audio ? Environment.DIRECTORY_MUSIC
                                : Environment.DIRECTORY_PICTURES)
                                + "/AIChat");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            Uri collection = video
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                    : audio ? MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
                    : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
            Uri uri = getContentResolver().insert(collection, values);
            if (uri == null) throw new Exception("MediaStore menolak file.");
            try (InputStream in = new FileInputStream(f);
                 OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) throw new Exception("Tidak bisa menulis ke galeri.");
                byte[] buf = new byte[64 * 1024];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                getContentResolver().update(uri, done, null, null);
            }
            if (toast) Toast.makeText(this, I18n.tr(this, "Tersimpan ke Galeri"), Toast.LENGTH_SHORT).show();
            return uri;
        } catch (Exception e) {
            if (toast) showError("Gagal simpan ke galeri: " + e.getMessage());
            return null;
        }
    }

    private void shareLastMedia() {
        shareMediaFile(lastMediaFile);
    }

    private void shareMediaFile(File f) {
        Uri uri = saveMediaFileToGallery(f, false);
        if (uri == null || f == null) {
            Toast.makeText(this, I18n.tr(this, "Belum ada hasil media untuk dibagikan"), Toast.LENGTH_SHORT).show();
            return;
        }
        String lower = f.getName().toLowerCase(Locale.US);
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(lower.endsWith(".mp4") ? "video/mp4"
                : lower.endsWith(".wav") ? "audio/wav" : "image/*");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "Bagikan hasil media"));
        } catch (Exception e) {
            showError("Tidak bisa membagikan: " + e.getMessage());
        }
    }

    private void playLastVideo() {
        playVideoFile(lastMediaFile);
    }

    private void playVideoFile(File f) {
        if (f == null || !f.exists()
                || !f.getName().toLowerCase(Locale.US).endsWith(".mp4")) {
            Toast.makeText(this, "Belum ada video hasil. Generate dulu dari kategori Text to Video.",
                    Toast.LENGTH_LONG).show();
            return;
        }
        VideoView vv = new VideoView(this);
        vv.setVideoPath(f.getAbsolutePath());
        MediaController mc = new MediaController(this);
        mc.setAnchorView(vv);
        vv.setMediaController(mc);
        CustomDialog dialog = dialog()
                .setTitle(f.getName())
                .setView(vv)
                .setPositiveButton("Tutup", (d, w) -> vv.stopPlayback())
                .create();
        dialog.setOnDismissListener(d -> vv.stopPlayback());
        dialog.show();
        vv.start();
    }


    // ================= migrasi Mz Local Agent (v0.8) =================
    private List<File> downloadedModelFiles() {
        List<File> out = new ArrayList<>();
        File[] files = modelsDir().listFiles();
        if (files != null) {
            for (File f : files) {
                // Model teks .gguf + file model kategori offline v1.8
                // (onnx/json/bin/gguf katalog) ikut backup; .part tidak.
                if (f.isFile() && (f.getName().toLowerCase(Locale.US).endsWith(".gguf")
                        || AppState.catalogByFile(f.getName()) != null)) {
                    out.add(f);
                }
            }
        }
        return out;
    }

    private List<File> mediaGalleryFiles() {
        List<File> out = new ArrayList<>();
        File[] files = AppState.mediaDir(this).listFiles();
        if (files != null) {
            for (File f : files) if (f.isFile()) out.add(f);
        }
        return out;
    }

    private void confirmExportBackup() {
        saveAllSettings();
        List<File> models = downloadedModelFiles();
        List<File> media = mediaGalleryFiles();
        int convCount = ConversationStore.loadAll(this).size();
        long total = 0;
        for (File f : models) total += f.length();
        for (File f : media) total += f.length();
        dialog()
                .setTitle("Ekspor backup")
                .setMessage("Ekspor satu file backup berisi " + convCount
                        + " percakapan, pengaturan, " + models.size() + " model local ("
                        + humanSize(total) + "), dan " + media.size() + " file galeri.\n\n"
                        + "Siapkan ruang kosong minimal sebesar total model di tempat "
                        + "file backup disimpan.\n\n"
                        + "API key TIDAK ikut diekspor (tersimpan terenkripsi khusus "
                        + "aplikasi ini), jadi isi ulang di device tujuan.\n\n"
                        + "Setelah ekspor: kirim file ini ke device lain, install "
                        + "Mz Local Agent di sana, lalu buka Backup dan pilih "
                        + "Impor backup.")
                .setPositiveButton("Ekspor backup", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("application/zip");
                    intent.putExtra(Intent.EXTRA_TITLE, BackupManager.SUGGESTED_NAME);
                    try {
                        startActivityForResult(intent, REQ_EXPORT_BACKUP);
                    } catch (Exception e) {
                        showError("Tidak bisa membuka dialog simpan: " + e.getMessage());
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startExportBackup(Uri dest) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        ProgressHolder holder = showProgressDialog("Mengekspor backup", cancelled);
        new Thread(() -> {
            try {
                File convFile = new File(getFilesDir(), "conversations.json");
                byte[] convBytes = convFile.exists()
                        ? BackupManager.readFileFully(convFile, 64 * 1024 * 1024) : null;
                byte[] settingsBytes = AppState.exportSettings(this).toString()
                        .getBytes(StandardCharsets.UTF_8);
                byte[] memoryBytes = MemoryStore.exportJson(this)
                        .getBytes(StandardCharsets.UTF_8);
                int convCount = ConversationStore.loadAll(this).size();
                BackupManager.Summary sum;
                try (OutputStream out = getContentResolver().openOutputStream(dest, "wt")) {
                    if (out == null) throw new Exception("File tujuan tidak bisa ditulis.");
                    sum = BackupManager.exportBackup(out, convBytes, settingsBytes,
                            memoryBytes,
                            downloadedModelFiles(), mediaGalleryFiles(), convCount,
                            (done, total, label) -> holder.update(done, total, label),
                            cancelled);
                }
                runOnUiThread(() -> {
                    holder.dismiss();
                    refreshBackupSummary();
                    dialog()
                            .setTitle("Backup selesai")
                            .setMessage(queryDisplayName(dest, BackupManager.SUGGESTED_NAME)
                                    + " (" + humanSize(sum.totalBytes) + ") berisi "
                                    + sum.conversations + " percakapan, " + sum.models
                                    + " model, " + sum.media + " file galeri, dan pengaturan."
                                    + "\n\nLangkah berikutnya: kirim file ini ke device "
                                    + "tujuan, install Mz Local Agent di sana, lalu buka "
                                    + "Backup dan pilih Impor backup. Jangan hapus data "
                                    + "di device ini sampai impor terbukti berhasil. "
                                    + "API key diisi ulang di device tujuan.")
                            .setPositiveButton("Mengerti", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    holder.dismiss();
                    if (cancelled.get()) {
                        Toast.makeText(this, I18n.tr(this, "Ekspor dibatalkan. File backup parsial "
                                + "boleh dihapus."), Toast.LENGTH_LONG).show();
                    } else {
                        showError("Ekspor backup gagal: " + e.getMessage());
                    }
                });
            }
        }).start();
    }

    private boolean hasExistingData() {
        for (ConversationStore.Conversation c : ConversationStore.loadAll(this)) {
            if (!c.messages.isEmpty()) return true;
        }
        return !downloadedModelFiles().isEmpty();
    }

    private void confirmImportBackup() {
        String warn = hasExistingData()
                ? "Aplikasi ini sudah punya data. Impor akan MENIMPA percakapan dan "
                        + "pengaturan yang ada, dan model bernama sama diganti dari backup.\n\n"
                : "";
        dialog()
                .setTitle("Impor backup")
                .setMessage(warn + "Pilih file " + BackupManager.SUGGESTED_NAME
                        + " dari Mz Local Agent di device lain atau aplikasi lama. "
                        + "Percakapan, pengaturan, model local, dan galeri "
                        + "dipulihkan.\n\n"
                        + "API key tidak ikut backup, jadi setelah impor isi ulang API "
                        + "key di menu Provider (dan key fal.ai bila dipakai).")
                .setPositiveButton("Pilih file backup", (d, w) -> {
                    Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
                    intent.addCategory(Intent.CATEGORY_OPENABLE);
                    intent.setType("*/*");
                    try {
                        startActivityForResult(intent, REQ_IMPORT_BACKUP);
                    } catch (Exception e) {
                        showError("Tidak bisa membuka pemilih file: " + e.getMessage());
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void startImportBackup(Uri src) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        ProgressHolder holder = showProgressDialog("Mengimpor backup", cancelled);
        new Thread(() -> {
            File staging = new File(getCacheDir(), "import-staging");
            try {
                deleteRecursive(staging);
                BackupManager.Summary sum;
                try (InputStream in = getContentResolver().openInputStream(src)) {
                    if (in == null) throw new Exception("File backup tidak bisa dibaca.");
                    sum = BackupManager.importBackup(in, staging,
                            (done, total, label) -> holder.update(done, total, label),
                            cancelled);
                }
                // Pindahkan hasil staging ke tempatnya.
                File conv = new File(staging, "conversations.json");
                if (conv.exists()) {
                    copyFile(conv, new File(getFilesDir(), "conversations.json"));
                }
                File memory = new File(staging, "memory.json");
                if (memory.exists()) {
                    MemoryStore.importJson(this, new String(
                            BackupManager.readFileFully(memory, 4 * 1024 * 1024),
                            StandardCharsets.UTF_8));
                }
                File settings = new File(staging, "settings.json");
                if (settings.exists()) {
                    JSONObject root = new JSONObject(new String(
                            BackupManager.readFileFully(settings, 4 * 1024 * 1024),
                            StandardCharsets.UTF_8));
                    AppState.importSettings(this, root);
                }
                moveDirFiles(new File(staging, "models"), modelsDir());
                moveDirFiles(new File(staging, "media"), AppState.mediaDir(this));
                deleteRecursive(staging);
                runOnUiThread(() -> {
                    holder.dismiss();
                    dialog()
                            .setTitle("Impor selesai")
                            .setMessage(sum.conversations + " percakapan, " + sum.models
                                    + " model, dan " + sum.media + " file galeri dipulihkan"
                                    + (sum.hasSettings ? ", pengaturan ikut dipulihkan." : ".")
                                    + "\n\nTerakhir: isi ulang API key di menu "
                                    + "Provider. Aplikasi akan dimuat ulang sekarang.")
                            .setPositiveButton("Muat ulang", (d, w) -> recreate())
                            .setCancelable(false)
                            .show();
                });
            } catch (Exception e) {
                deleteRecursive(staging);
                runOnUiThread(() -> {
                    holder.dismiss();
                    if (cancelled.get()) {
                        Toast.makeText(this, "Impor dibatalkan, data tidak berubah.",
                                Toast.LENGTH_LONG).show();
                    } else {
                        showError("Impor backup gagal: " + e.getMessage());
                    }
                });
            }
        }).start();
    }

    private void copyFile(File from, File to) throws Exception {
        File tmp = new File(to.getParentFile(), to.getName() + ".tmp");
        try (InputStream in = new FileInputStream(from);
             OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[256 * 1024];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        }
        if (!tmp.renameTo(to)) {
            try (InputStream in = new FileInputStream(tmp);
                 OutputStream out = new FileOutputStream(to)) {
                byte[] buf = new byte[256 * 1024];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
            }
            tmp.delete();
        }
    }

    private void moveDirFiles(File fromDir, File toDir) throws Exception {
        File[] files = fromDir.listFiles();
        if (files == null) return;
        if (!toDir.exists()) toDir.mkdirs();
        for (File f : files) {
            if (f.isFile()) copyFile(f, new File(toDir, f.getName()));
        }
    }

    private void deleteRecursive(File f) {
        if (f == null || !f.exists()) return;
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteRecursive(k);
        f.delete();
    }

    /** Dialog progress kustom dengan tombol Batal (flag cancelled). */
    private final class ProgressHolder {
        private final TextView text;
        private final ProgressBar bar;
        private final CustomDialog dlg;
        private int lastPercent = -1;

        ProgressHolder(TextView text, ProgressBar bar, CustomDialog dlg) {
            this.text = text; this.bar = bar; this.dlg = dlg;
        }

        void update(long done, long total, String label) {
            int percent = total > 0 ? (int) (done * 100 / total) : -1;
            if (percent == lastPercent && total > 0) return;
            lastPercent = percent;
            runOnUiThread(() -> {
                if (total > 0) {
                    bar.setIndeterminate(false);
                    bar.setMax(100);
                    bar.setProgress(Math.max(0, percent));
                    text.setText(label + " — " + humanSize(done) + " / "
                            + humanSize(total) + " (" + percent + "%)");
                } else {
                    bar.setIndeterminate(true);
                    text.setText(label + " — " + humanSize(done));
                }
            });
        }

        void dismiss() { runOnUiThread(dlg::dismiss); }
    }

    private ProgressHolder showProgressDialog(String title, AtomicBoolean cancelled) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        TextView text = label("Menyiapkan…", 13, C_MUTED, false);
        text.setPadding(0, dp(8), 0, dp(8));
        box.addView(text);
        ProgressBar bar = new ProgressBar(this, null,
                android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        box.addView(bar);
        CustomDialog dlg = dialog()
                .setTitle(title)
                .setView(box)
                .setNegativeButton("Batal", (d, w) -> cancelled.set(true))
                .setCancelable(false)
                .show();
        return new ProgressHolder(text, bar, dlg);
    }

    @Override
    protected void onDestroy() {
        stopTts();
        if (tts != null) {
            try { tts.shutdown(); } catch (Exception ignored) {}
            tts = null;
            ttsReady = false;
            ttsInitStarted = false;
        }
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        stopTts();
        stopAudioFile(); // keluar aplikasi: bacaan berhenti
        AgentService.appForeground = false;
        pollHandler.removeCallbacks(pollRunnable);
        if (!initializing) { saveAllSettings(); saveMediaSettings(); }
    }
}
