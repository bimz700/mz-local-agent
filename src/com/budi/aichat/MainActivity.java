package com.budi.aichat;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.content.res.ColorStateList;
import android.graphics.Outline;
import android.graphics.Rect;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.Switch;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Environment;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.inputmethod.InputMethodManager;
import android.view.View;
import android.view.ViewGroup;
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
 * Mode 1: Cloud/LAN (OpenAI-compatible: OpenRouter, OpenAI, Groq, DeepSeek,
 *         Together, Custom, Ollama LAN, LM Studio LAN)
 * Mode 2: Local Offline (llama.cpp + model GGUF di HP, tanpa internet)
 * Plus: download model background + agent local siaga background,
 * lampiran file (edit dengan diff+backup) & gambar (vision cloud),
 * panel Media cloud: generate/edit gambar (OpenRouter) + video (fal.ai).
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

    // ---------- preset provider ----------
    private static final String[] PRESET_NAMES = {
            "OpenRouter", "OpenAI", "Groq", "DeepSeek", "Together AI",
            "Ollama (LAN PC)", "LM Studio (LAN PC)", "Custom"
    };
    private static final String[] PRESET_BASE = {
            "https://openrouter.ai/api/v1",
            "https://api.openai.com/v1",
            "https://api.groq.com/openai/v1",
            "https://api.deepseek.com/v1",
            "https://api.together.xyz/v1",
            "http://192.168.1.10:11434/v1",
            "http://192.168.1.10:1234/v1",
            ""
    };
    private static final String[] PRESET_MODEL = {
            "openai/gpt-4o-mini", "gpt-4o-mini", "llama-3.3-70b-versatile",
            "deepseek-chat", "meta-llama/Llama-3.3-70B-Instruct-Turbo",
            "llama3.2", "", ""
    };
    private static final boolean[] PRESET_NEEDS_KEY = {
            true, true, true, true, true, false, false, false
    };

    private static final int REQ_IMPORT = 42;
    private static final int REQ_ATTACH_FILE = 43;
    private static final int REQ_ATTACH_IMAGE = 44;
    private static final int REQ_SAVE_NEW_FILE = 45;
    private static final int REQ_MEDIA_SOURCE_IMAGE = 46;
    private static final int REQ_CAMERA = 47;
    private static final int REQ_ATTACH_VIDEO = 48;
    private static final int REQ_EXPORT_BACKUP = 49;
    private static final int REQ_IMPORT_BACKUP = 50;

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
    private int currentPreset = 0;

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
    private int imeBottomPx = 0;
    private EditText input;
    private FrameLayout sendBtn;
    private LineIconView sendIcon;
    private TextView statusText;
    private View settingsPanel;
    private View localPanel;
    private View agentPanel;
    private View mediaPanel;
    private View creditPanel;
    private View backupPanel;
    private TextView backupSummary;
    private Spinner presetSpinner;
    private EditText baseField, keyField, modelField, systemField, tempField;
    private TextView localStatus;
    private LinearLayout catalogBox;
    private final java.util.Map<String, TextView> catalogStatusViews = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogDownloadBtns = new java.util.HashMap<>();
    private final java.util.Map<String, Button> catalogUseBtns = new java.util.HashMap<>();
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
    private int localAnswerPos = 1; // 0 Singkat, 1 Normal, 2 Panjang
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

    // panel media
    private int mediaModePos = 0; // 0 generate, 1 edit, 2 video
    private Button[] mediaModeBtns;
    private EditText mediaPromptField;
    private EditText mediaImageModelField;
    private Spinner mediaAspectSpinner;
    private EditText falKeyField;
    private EditText falEndpointField;
    private Spinner falDurationSpinner;
    private Spinner falAspectSpinner;
    private EditText falExtraJsonField;
    private CheckBox mediaCostCheck;
    private TextView mediaStatus;
    private ImageView mediaResultImage;
    private TextView mediaSourceLabel;
    private TextView mediaTabDesc;
    private LinearLayout mediaSourceBox;
    private LinearLayout mediaImageSection;
    private LinearLayout mediaVideoSection;
    private Button mediaGenBtn;
    private ImageView mediaSourceThumb;
    private TextView agentModeDesc;
    private TextView localAnswerDesc;
    private LinearLayout mediaGalleryBox;
    private String mediaSourceDataUrl;
    private String mediaSourceName;
    private File lastMediaFile;
    private volatile boolean mediaBusy = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences("aichat", MODE_PRIVATE);
        LocalEngine.init(this);
        // Proses mati di tengah chat local (force-stop/dibunuh sistem):
        // tandai terputus agar jelas saat kembali, bukan diam.
        AgentService.recoverStaleTasks(this);
        AppState.ensureChannels(this);
        buildUi();
        initConversations();
        loadSettingsIntoUi();
        refreshLocalStatus();
        initializing = false;
        renderActiveConversation();
        scrollToBottom();
        refreshDownloadUi();
        refreshAgentUi();
        restorePendingRevision();
        JSONObject latestLocal = AgentService.latestChatTask(this, activeConversationId);
        if (latestLocal != null && LocalJobLogic.isTerminal(latestLocal.optString("status"))
                && !"error".equals(latestLocal.optString("status"))) {
            lastHandledLocalTaskId = latestLocal.optLong("id");
        }
        // Agent siaga aktif / antrian chat local dari sesi sebelumnya:
        // nyalakan lagi foreground servicenya.
        if (prefs.getBoolean("agent_enabled", false)
                || AgentService.hasPendingLocal(this)) {
            try { AgentService.start(this); } catch (Exception ignored) {}
        }
        syncLocalGeneratingState();
        checkLocalTaskState();
        if (MediaService.hasActiveJob(this)) {
            try { MediaService.start(this); } catch (Exception ignored) {}
        }
        refreshMediaUi();
        handleResumeIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        handleResumeIntent(intent);
        String openConv = intent == null ? null
                : intent.getStringExtra("open_conversation_id");
        if (openConv != null) openConversation(openConv, false);
        else refreshChatIfChanged(true);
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
        AgentService.appForeground = true;
        AgentService.foregroundConversationId = activeConversationId;
        AgentService.recoverStaleTasks(this);
        startPolling();
        syncLocalGeneratingState();
        checkLocalTaskState();
        refreshDownloadUi();
        refreshAgentUi();
        refreshChatIfChanged(false);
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
        v.setAlpha(0f);
        v.setVisibility(View.VISIBLE);
        v.animate().alpha(1f).setDuration(160).start();
    }

    private void fadeOut(View v) {
        if (v.getVisibility() != View.VISIBLE) return;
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
        if (password) e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        else if (multiline) {
            e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            e.setMinLines(2);
            e.setMaxLines(5);
            e.setGravity(Gravity.TOP);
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
        modeChip.setOnClickListener(v -> showModePicker());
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
        input.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) scrollToBottomIfPinned();
        });
        input.setOnClickListener(v -> scrollToBottomIfPinned());
        composer.addView(input);
        sendBtn = iconButton(LineIconView.ARROW_UP, C_ACCENT, Color.WHITE);
        sendIcon = (LineIconView) sendBtn.getTag();
        sendBtn.setContentDescription("Kirim");
        sendBtn.setOnClickListener(v -> {
            if (generating) stopGenerating();
            else sendMessage();
        });
        composer.addView(sendBtn);
        root.addView(composer);

        // ---- Overlay panel-panel (sembunyi, muncul saat dibutuhkan) ----
        settingsPanel = overlayPanel(buildSettingsPanel());
        rootFrame.addView(settingsPanel);
        localPanel = overlayPanel(buildLocalPanel());
        rootFrame.addView(localPanel);
        agentPanel = overlayPanel(buildAgentPanel());
        rootFrame.addView(agentPanel);
        mediaPanel = overlayPanel(buildMediaPanel());
        rootFrame.addView(mediaPanel);
        creditPanel = overlayPanel(buildCreditPanel());
        rootFrame.addView(creditPanel);
        backupPanel = overlayPanel(buildBackupPanel());
        rootFrame.addView(backupPanel);

        drawerOverlay = buildDrawer();
        rootFrame.addView(drawerOverlay);
        attachMenuOverlay = buildAttachMenu();
        rootFrame.addView(attachMenuOverlay);

        installKeyboardInsets(rootFrame);
        setContentView(rootFrame);
        // Field panel yang baru fokus digeser agar terlihat di atas keyboard.
        getWindow().getDecorView().getViewTreeObserver()
                .addOnGlobalFocusChangeListener((oldFocus, newFocus) -> {
                    if (newFocus instanceof EditText && newFocus != input) {
                        ensureFocusedFieldVisible();
                    }
                });
    }

    /**
     * v1.6: tangani inset keyboard secara eksplisit di API 30+.
     * decorFitsSystemWindows=false + padding root sebesar inset IME
     * (terbesar dari navigation bar) membuat composer selalu tepat di
     * atas keyboard dan area chat menyusut, tanpa dobel dengan
     * adjustResize di manifest. API 26-29 tetap mengandalkan
     * adjustResize + listener layout daftar chat.
     */
    private void installKeyboardInsets(FrameLayout root) {
        if (Build.VERSION.SDK_INT < 30) return;
        getWindow().setDecorFitsSystemWindows(false);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            android.graphics.Insets sys = insets.getInsets(
                    WindowInsets.Type.systemBars());
            android.graphics.Insets ime = insets.getInsets(
                    WindowInsets.Type.ime());
            boolean wasVisible = KeyboardLayoutLogic.imeVisible(imeBottomPx, dp(40));
            boolean nowVisible = KeyboardLayoutLogic.imeVisible(ime.bottom, dp(40));
            imeBottomPx = ime.bottom;
            int bottom = KeyboardLayoutLogic.bottomPadding(ime.bottom, sys.bottom);
            if (v.getPaddingLeft() != sys.left || v.getPaddingTop() != sys.top
                    || v.getPaddingRight() != sys.right
                    || v.getPaddingBottom() != bottom) {
                v.setPadding(sys.left, sys.top, sys.right, bottom);
            }
            if (wasVisible != nowVisible) {
                scrollToBottomIfPinned();
                ensureFocusedFieldVisible();
            }
            return WindowInsets.CONSUMED;
        });
    }

    /** Geser field panel yang fokus agar tidak tertutup keyboard. */
    private void ensureFocusedFieldVisible() {
        View focus = getCurrentFocus();
        if (!(focus instanceof EditText) || focus == input) return;
        focus.postDelayed(() -> {
            if (focus.isShown() && focus.getWidth() > 0) {
                focus.requestRectangleOnScreen(new Rect(0, 0,
                        focus.getWidth(), focus.getHeight()), false);
            }
        }, 280);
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
        View focus = getCurrentFocus();
        if (focus != null) focus.clearFocus();
        InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && focus != null) {
            imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (ev.getAction() == MotionEvent.ACTION_DOWN) {
            View focus = getCurrentFocus();
            if (focus instanceof EditText) {
                int[] loc = new int[2];
                focus.getLocationOnScreen(loc);
                float x = ev.getRawX(), y = ev.getRawY();
                if (x < loc[0] || x > loc[0] + focus.getWidth()
                        || y < loc[1] || y > loc[1] + focus.getHeight()) {
                    hideKeyboard();
                }
            }
        }
        return super.dispatchTouchEvent(ev);
    }

    private void showPanel(View panel) {
        hideKeyboard();
        hidePanelsInstant();
        panel.setTranslationY(dp(24));
        fadeIn(panel);
        panel.animate().translationY(0).setDuration(200).start();
    }

    private void hidePanelsInstant() {
        if (settingsPanel != null) settingsPanel.setVisibility(View.GONE);
        if (localPanel != null) localPanel.setVisibility(View.GONE);
        if (agentPanel != null) agentPanel.setVisibility(View.GONE);
        if (mediaPanel != null) mediaPanel.setVisibility(View.GONE);
        if (creditPanel != null) creditPanel.setVisibility(View.GONE);
        if (backupPanel != null) backupPanel.setVisibility(View.GONE);
    }

    private void hidePanels() {
        hideKeyboard();
        if (settingsPanel != null) fadeOut(settingsPanel);
        if (localPanel != null) fadeOut(localPanel);
        if (agentPanel != null) fadeOut(agentPanel);
        if (mediaPanel != null) fadeOut(mediaPanel);
        if (creditPanel != null) fadeOut(creditPanel);
        if (backupPanel != null) fadeOut(backupPanel);
    }

    private boolean anyPanelVisible() {
        return (settingsPanel != null && settingsPanel.getVisibility() == View.VISIBLE)
                || (localPanel != null && localPanel.getVisibility() == View.VISIBLE)
                || (agentPanel != null && agentPanel.getVisibility() == View.VISIBLE)
                || (mediaPanel != null && mediaPanel.getVisibility() == View.VISIBLE)
                || (creditPanel != null && creditPanel.getVisibility() == View.VISIBLE)
                || (backupPanel != null && backupPanel.getVisibility() == View.VISIBLE);
    }

    private void togglePanel(View panel) {
        if (panel.getVisibility() == View.VISIBLE) hidePanels();
        else showPanel(panel);
    }

    // ---- Drawer menu ----
    private View buildDrawer() {
        FrameLayout overlay = new FrameLayout(this);
        overlay.setBackgroundColor(Color.parseColor("#B3000000"));
        overlay.setVisibility(View.GONE);
        overlay.setOnClickListener(v -> closeDrawer());
        overlay.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable sheetBg = new GradientDrawable();
        sheetBg.setColor(Color.parseColor("#111113"));
        sheetBg.setCornerRadii(new float[]{0, 0, dp(16), dp(16), dp(16), dp(16), 0, 0});
        sheet.setBackground(sheetBg);
        sheet.setPadding(dp(18), dp(20), dp(14), dp(16));
        sheet.setClickable(true);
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
                sheet.addView(logo);
            }
        }
        sheet.addView(label(mz ? "Mz Local Agent" : "AI Chat", 22, C_TEXT, true));
        sheet.addView(caption(mz ? "Cloud, local, agent, media — semua mode"
                : "Semua mode · cloud, local, agent, media"));
        drawerStatus = label("", 12, C_MUTED, false);
        drawerStatus.setBackground(roundedStroke(C_SURFACE, 12, C_BORDER));
        drawerStatus.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams dslp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        dslp.setMargins(0, dp(6), 0, dp(12));
        drawerStatus.setLayoutParams(dslp);
        sheet.addView(drawerStatus);

        sheet.addView(menuRow(LineIconView.EDIT, "Chat baru", () -> { closeDrawer(); startNewChat(); }));
        sheet.addView(menuRow(LineIconView.SLIDERS, "Pengaturan Provider", () -> {
            closeDrawer(); showPanel(settingsPanel);
        }));
        sheet.addView(menuRow(LineIconView.CHIP, "Model Local", () -> {
            closeDrawer(); showPanel(localPanel); refreshLocalStatus(); refreshDownloadUi();
        }));
        sheet.addView(menuRow(LineIconView.IMAGE, "Media", () -> {
            closeDrawer(); showPanel(mediaPanel); refreshMediaUi();
        }));
        sheet.addView(menuRow(LineIconView.AGENT, "Agent Siaga", () -> {
            closeDrawer(); showPanel(agentPanel); refreshAgentUi();
        }));
        sheet.addView(menuRow(LineIconView.FILE, "Backup", () -> {
            closeDrawer(); showPanel(backupPanel); refreshBackupSummary();
        }));

        sheet.addView(menuRow(LineIconView.INFO, "Credit", () -> {
            closeDrawer(); showPanel(creditPanel);
        }));

        sheet.addView(hairline());
        TextView convTitle = label("Percakapan", 13, C_MUTED, true);
        convTitle.setPadding(dp(6), dp(4), 0, dp(6));
        sheet.addView(convTitle);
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
        sheet.addView(drawerSearch);
        ScrollView convScroll = new ScrollView(this);
        convScroll.setFillViewport(true);
        drawerConvBox = new LinearLayout(this);
        drawerConvBox.setOrientation(LinearLayout.VERTICAL);
        convScroll.addView(drawerConvBox);
        sheet.addView(convScroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        sheet.addView(caption((mz ? "Mz Local Agent v" : "AI Chat Semua Mode v") + appVersion()));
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
        sb.append(currentMode == 1 ? "Local Offline" : PRESET_NAMES[currentPreset]);
        String model = currentMode == 1
                ? (currentModelFile().exists() ? currentModelFile().getName() : "model belum ada")
                : (modelField == null ? "" : modelField.getText().toString().trim());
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
        menu.addView(attachRowItem(LineIconView.IMAGE, "Foto", () -> { hideAttachMenu(); pickAttachImage(false); }));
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

    // ---- Ganti mode cepat dari chip ----
    /**
     * Pemilih mode: grup Cloud / LAN (provider aktif) dan grup Local
     * Offline berisi SEMUA model GGUF yang sudah terdownload/terimpor
     * (nama katalog + ukuran), bukan hanya model aktif. Ketuk model
     * local langsung mengaktifkannya + mode Local. Daftar bisa scroll
     * (konten dialog dibatasi tinggi + ScrollView).
     */
    private void showModePicker() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        final CustomDialog[] holder = new CustomDialog[1];

        box.addView(modePickerSection("Cloud / LAN"));
        String cloudModel = modelField == null ? ""
                : modelField.getText().toString().trim();
        box.addView(modePickerRow(PRESET_NAMES[currentPreset],
                cloudModel.isEmpty() ? "Provider aktif" : cloudModel,
                currentMode == 0, () -> {
                    if (holder[0] != null) holder[0].dismiss();
                    setMode(0);
                }));

        box.addView(modePickerSection("Local Offline"));
        List<AppState.LocalModel> models = AppState.downloadedLocalModels(modelsDir());
        String activeFile = prefs.getString("local_model", AppState.MODEL_FILE);
        if (models.isEmpty()) {
            box.addView(modePickerRow(
                    "Belum ada model local — download di Model Local",
                    "Ketuk untuk membuka katalog model", false, () -> {
                        if (holder[0] != null) holder[0].dismiss();
                        showPanel(localPanel);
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
                .setNeutralButton("Pengaturan…", (d, w) -> showPanel(settingsPanel))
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

    private void setMode(int mode) {
        currentMode = mode;
        prefs.edit().putInt("mode", mode).apply();
        updateStatusForMode();
        if (mode == 1) refreshLocalStatus();
        Toast.makeText(this, mode == 1
                ? "Mode Local Offline — jalan di HP, tanpa internet"
                : "Mode Cloud / LAN — " + PRESET_NAMES[currentPreset],
                Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onBackPressed() {
        if (attachMenuOverlay != null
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
        // Padding bawah lega agar field terakhir bisa digeser ke atas keyboard.
        content.setPadding(dp(16), dp(4), dp(16), dp(56));
        sv.addView(content);
        sv.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, orr, ob) -> {
            if ((b - t) != (ob - ot)) ensureFocusedFieldVisible();
        });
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

    private View buildBackupPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Backup"));
        c.addView(caption("Backup untuk pindah ke device lain atau install ulang. "
                + "Isinya percakapan, pengaturan non-rahasia, model yang sudah "
                + "didownload, dan galeri media. API key tidak ikut backup, "
                + "jadi isi ulang setelah impor di device baru."));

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
                + "5. Isi ulang API key di Pengaturan Provider "
                + "(dan key fal.ai di Media bila dipakai)."));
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
        head.addView(label("Dibuat oleh Bima Aldyansyah", 15, C_TEXT, true));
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

    private View buildSettingsPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Pengaturan Provider"));
        c.addView(caption("Cloud / LAN — OpenRouter, provider lain, atau Ollama/LM Studio di PC."));
        LinearLayout langCard = card();
        c.addView(langCard);
        langCard.addView(fieldLabel("Bahasa"));
        langCard.addView(caption("Bahasa UI mengikuti region HP secara otomatis, atau pilih manual."));
        String langSetting = I18n.setting(this);
        int langPos = I18n.ID.equals(langSetting) ? 1 : I18n.EN.equals(langSetting) ? 2 : 0;
        Button[] langBtns = new Button[3];
        langCard.addView(segmented(new String[]{"Otomatis (region HP)", "Indonesia", "English"},
                langPos, pos -> {
                    String v = pos == 1 ? I18n.ID : pos == 2 ? I18n.EN : I18n.AUTO;
                    if (!v.equals(I18n.setting(this))) {
                        prefs.edit().putString(I18n.PREF, v).apply();
                        recreate();
                    }
                }, langBtns));
        LinearLayout providerCard = card();
        c.addView(providerCard);
        providerCard.addView(fieldLabel("Provider"));
        presetSpinner = spinner(PRESET_NAMES);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.setMargins(0, dp(6), 0, dp(8));
        presetSpinner.setLayoutParams(plp);
        presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
                if (initializing || pos == currentPreset) return;
                savePresetFields(currentPreset);
                currentPreset = pos;
                loadPresetFields(pos);
                prefs.edit().putInt("preset", pos).apply();
                updateStatusForMode();
            }
            @Override public void onNothingSelected(AdapterView<?> p) {}
        });
        providerCard.addView(presetSpinner);

        providerCard.addView(fieldLabel("Base URL"));
        baseField = field("https://openrouter.ai/api/v1", false, false);
        providerCard.addView(baseField);

        providerCard.addView(fieldLabel("API key (kosongkan untuk Ollama/LM Studio LAN)"));
        keyField = field("sk-… / key dari provider", true, false);
        providerCard.addView(keyField);
        CheckBox showKey = checkBox("Tampilkan API key");
        showKey.setOnCheckedChangeListener((b, checked) -> keyField.setInputType(
                InputType.TYPE_CLASS_TEXT | (checked
                        ? InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                        : InputType.TYPE_TEXT_VARIATION_PASSWORD)));
        providerCard.addView(showKey);
        providerCard.addView(caption("API key disimpan terenkripsi di HP ini (Android Keystore), "
                + "tidak ditanam di APK dan tidak dikirim ke mana pun selain provider pilihanmu."));

        LinearLayout modelCard = card();
        c.addView(modelCard);
        modelCard.addView(fieldLabel("Nama model"));
        modelField = field("mis. openai/gpt-4o-mini", false, false);
        modelCard.addView(modelField);
        Button fetchBtn = button("Ambil daftar model", C_SURFACE2, C_TEXT);
        fetchBtn.setOnClickListener(v -> fetchModels());
        modelCard.addView(fullWidth(fetchBtn));

        LinearLayout behaviorCard = card();
        c.addView(behaviorCard);
        behaviorCard.addView(fieldLabel("System prompt"));
        systemField = field("Instruksi untuk AI…", false, true);
        behaviorCard.addView(systemField);

        behaviorCard.addView(fieldLabel("Temperature (0–2, default 0.7)"));
        tempField = field("0.7", false, false);
        tempField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        behaviorCard.addView(tempField);

        Button saveBtn = button("Simpan pengaturan", C_ACCENT, Color.WHITE);
        saveBtn.setOnClickListener(v -> {
            saveAllSettings();
            Toast.makeText(this, I18n.tr(this, "Pengaturan tersimpan"), Toast.LENGTH_SHORT).show();
            updateStatusForMode();
        });
        c.addView(fullWidth(saveBtn));
        c.addView(caption("Ollama/LM Studio memakai HTTP di jaringan rumahmu. "
                + "Hanya pakai di WiFi rumah sendiri, jangan di WiFi publik. "
                + "Ganti 192.168.1.10 dengan IP PC-mu."));

        LinearLayout migCard = card();
        c.addView(migCard);
        migCard.addView(fieldLabel("Backup"));
        migCard.addView(caption("Ekspor atau impor percakapan, pengaturan, model local, "
                + "dan galeri untuk pindah ke device lain atau install ulang. "
                + "API key tidak ikut backup."));
        Button migBtn = button("Buka Backup", C_SURFACE2, C_TEXT);
        migBtn.setOnClickListener(v -> { showPanel(backupPanel); refreshBackupSummary(); });
        migCard.addView(fullWidth(migBtn));

        LinearLayout creditCard = card();
        c.addView(creditCard);
        creditCard.addView(fieldLabel("Credit"));
        creditCard.addView(caption("Pembuat aplikasi, teknologi, dan sumber model yang dipakai."));
        Button creditBtn = button("Lihat Credit", C_SURFACE2, C_TEXT);
        creditBtn.setOnClickListener(v -> showPanel(creditPanel));
        creditCard.addView(fullWidth(creditBtn));
        return panelScroll(c);
    }

    private View buildLocalPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Model Local"));
        c.addView(caption("llama.cpp jalan langsung di HP, tanpa internet."));
        localStatus = label("", 13, C_TEXT, false);
        localStatus.setLineSpacing(0, 1.2f);
        localStatus.setBackground(roundedStroke(C_SURFACE, 12, C_BORDER));
        localStatus.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(localStatus);

        c.addView(sectionTitle("Jawaban local"));
        localAnswerDesc = caption("");
        c.addView(localAnswerDesc);
        localAnswerBtns = new Button[3];
        localAnswerPos = prefs.getInt("local_answer_length", 1);
        c.addView(segmented(new String[]{"Singkat", "Normal", "Panjang"},
                localAnswerPos, pos -> {
                    localAnswerPos = pos;
                    prefs.edit().putInt("local_answer_length", pos).apply();
                    updateLocalAnswerDesc();
                    Toast.makeText(this, "Jawaban local: "
                            + (pos == 0 ? "Singkat (maks 256 token)"
                                    : pos == 2 ? "Panjang (maks 1024 token)"
                                    : "Normal (maks 512 token)"),
                            Toast.LENGTH_SHORT).show();
                }, localAnswerBtns));
        updateLocalAnswerDesc();

        c.addView(sectionTitle("Katalog model"));
        c.addView(caption("14 model, dikelompokkan Ringan, Seimbang, Berat, "
                + "Uncensored, dan Eksperimental. Pilih sesuai RAM HP. Model yang "
                + "dipakai ditandai Aktif. Download satu model dalam satu waktu, "
                + "berjalan di background, dan bisa dilanjutkan."));
        c.addView(caption("Grup Uncensored menjawab lebih bebas daripada model "
                + "biasa. Kualitas dan kebenaran jawabannya tanggung jawabmu."));
        c.addView(caption("Spek HP minimal (semua tier): Android 8.0+, CPU 64-bit arm64, "
                + "storage bebas minimal ukuran model + 1 GB. Chipset kelas menengah ke "
                + "atas disarankan untuk Seimbang ke atas; flagship/kelas atas untuk "
                + "Berat/Eksperimental. Kecepatan sangat tergantung chipset, HP bisa "
                + "panas — tutup aplikasi lain saat model besar jalan."));
        catalogBox = new LinearLayout(this);
        catalogBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(catalogBox);
        buildCatalogUi();
        c.addView(sectionTitle("Download background"));
        LinearLayout dlCard = card();
        c.addView(dlCard);
        wifiOnlyCheck = checkBox("Download hanya saat WiFi (hemat kuota)");
        wifiOnlyCheck.setChecked(prefs.getBoolean("dl_wifi_only", true));
        wifiOnlyCheck.setOnCheckedChangeListener((b, checked) -> {
            prefs.edit().putBoolean("dl_wifi_only", checked).apply();
            Toast.makeText(this, I18n.tr(this, checked
                    ? "Download hanya jalan saat WiFi"
                    : "Download boleh memakai data seluler"), Toast.LENGTH_SHORT).show();
            if (!checked && "waiting_wifi".equals(prefs.getString("dl_state", "idle"))) {
                startDownloadService();
            }
            refreshDownloadUi();
        });
        dlCard.addView(wifiOnlyCheck);
        LinearLayout dlRow = row();
        pauseResumeBtn = button("Pause", C_SURFACE2, C_TEXT);
        pauseResumeBtn.setOnClickListener(v -> {
            String state = prefs.getString("dl_state", "idle");
            if ("downloading".equals(state) || "waiting_wifi".equals(state)) {
                DownloadService.requestPause();
                Toast.makeText(this, I18n.tr(this, "Download dijeda"), Toast.LENGTH_SHORT).show();
            } else {
                startDownloadService();
            }
            refreshDownloadUi();
        });
        dlRow.addView(pauseResumeBtn);
        cancelDlBtn = button("Batal download", C_DANGER_BG, C_DANGER);
        cancelDlBtn.setOnClickListener(v -> confirmCancelDownload(
                AppState.catalogById(prefs.getString("dl_model_id", "qwen2.5-1.5b"))));
        dlRow.addView(cancelDlBtn);
        equalRow(dlRow);
        dlCard.addView(dlRow);
        downloadProgress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        downloadProgress.setMax(1000);
        downloadProgress.setProgressTintList(ColorStateList.valueOf(C_ACCENT));
        downloadProgress.setProgressBackgroundTintList(ColorStateList.valueOf(C_SURFACE2));
        downloadProgress.setMinimumHeight(dp(4));
        downloadProgress.setVisibility(View.GONE);
        dlCard.addView(downloadProgress);
        downloadText = label("", 12, C_MUTED, false);
        dlCard.addView(downloadText);
        dlCard.addView(caption("Download memakai beberapa koneksi paralel agar lebih cepat "
                + "bila satu koneksi dibatasi server/jaringan. Kecepatan akhir tetap "
                + "tergantung jaringan dan server. Pause mempertahankan progres untuk "
                + "dilanjutkan; Batal download menghapus file sebagian."));

        c.addView(sectionTitle("Kelola model"));
        LinearLayout manageCard = card();
        c.addView(manageCard);
        LinearLayout r1 = row();
        Button importBtn = button("Import .gguf dari storage", C_SURFACE2, C_TEXT);
        importBtn.setOnClickListener(v -> importModel());
        r1.addView(importBtn);
        Button chooseBtn = button("Pilih model tersimpan", C_SURFACE2, C_TEXT);
        chooseBtn.setOnClickListener(v -> chooseSavedModel());
        r1.addView(chooseBtn);
        equalRow(r1);
        manageCard.addView(r1);

        LinearLayout r2 = row();
        Button loadBtn = button("Muat model", C_SURFACE2, C_TEXT);
        loadBtn.setOnClickListener(v -> loadLocalModel(true));
        r2.addView(loadBtn);
        Button unloadBtn = button("Lepas model", C_SURFACE2, C_TEXT);
        unloadBtn.setOnClickListener(v -> unloadLocalAsync());
        r2.addView(unloadBtn);
        Button deleteBtn = button("Hapus model", C_DANGER_BG, C_DANGER);
        deleteBtn.setOnClickListener(v -> confirmDeleteModel());
        r2.addView(deleteBtn);
        equalRow(r2);
        manageCard.addView(r2);

        manageCard.addView(caption("Model kecil 1–3B paling masuk akal di HP. Makin besar model, "
                + "makin lambat & panas. Mode ini jalan 100% offline setelah model terdownload. "
                + "Semua model katalog dipakai untuk teks saja di aplikasi ini "
                + "(fitur lihat gambar/vision tidak termasuk)."));
        return panelScroll(c);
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
        currentPreset = prefs.getInt("preset", 0);
        presetSpinner.setSelection(currentPreset);
        loadPresetFields(currentPreset);
        systemField.setText(prefs.getString("system",
                "Kamu asisten AI yang membantu. Jawab dalam Bahasa Indonesia yang jelas dan ramah, "
                        + "kecuali user meminta bahasa lain."));
        tempField.setText(prefs.getString("temperature", "0.7"));
        currentMode = prefs.getInt("mode", 0);
        updateStatusForMode();
    }

    private void loadPresetFields(int preset) {
        baseField.setText(prefs.getString("base_" + preset, PRESET_BASE[preset]));
        modelField.setText(prefs.getString("model_" + preset, PRESET_MODEL[preset]));
        keyField.setText(CryptoStore.decrypt(prefs.getString("apikey_" + preset, "")));
    }

    private void savePresetFields(int preset) {
        prefs.edit()
                .putString("base_" + preset, baseField.getText().toString().trim())
                .putString("model_" + preset, modelField.getText().toString().trim())
                .putString("apikey_" + preset,
                        CryptoStore.encrypt(keyField.getText().toString().trim()))
                .apply();
    }

    private void saveAllSettings() {
        savePresetFields(currentPreset);
        prefs.edit()
                .putInt("preset", currentPreset)
                .putInt("mode", currentMode)
                .putString("system", systemField.getText().toString())
                .putString("temperature", tempField.getText().toString().trim())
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
        if (modeChip != null) {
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
                String model = modelField == null ? ""
                        : modelField.getText().toString().trim();
                if (model.length() > 24) model = model.substring(0, 23) + "…";
                modeChip.setText(PRESET_NAMES[currentPreset]
                        + (model.isEmpty() ? "" : " · " + model));
            }
        }
        if (statusText == null) return;
        if (currentMode == 1 && !currentModelFile().exists()) {
            setStatusText(I18n.tr(this, "Model local belum ada. Buka menu, lalu Model Local untuk download."));
        } else if (statusText.getText().toString().startsWith("Model local belum ada")) {
            setStatusText(I18n.tr(this, ""));
        }
    }

    private void fetchModels() {
        saveAllSettings();
        String base = baseField.getText().toString();
        String key = keyField.getText().toString();
        setStatusText(I18n.tr(this, "Mengambil daftar model dari " + ApiClient.normalizeBase(base) + " …"));
        new Thread(() -> {
            try {
                List<String> models = new ApiClient().fetchModels(base, key);
                runOnUiThread(() -> {
                    setStatusText(I18n.tr(this, "Dapat " + models.size() + " model. Pilih salah satu:"));
                    String[] arr = models.toArray(new String[0]);
                    dialog()
                            .setTitle("Pilih model (" + arr.length + ")")
                            .setItems(arr, (d, which) -> {
                                modelField.setText(arr[which]);
                                saveAllSettings();
                                updateStatusForMode();
                            })
                            .setNegativeButton("Batal", null)
                            .show();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    setStatusText(I18n.tr(this, "Gagal ambil model."));
                    showError("Gagal mengambil daftar model:\n" + friendlyError(e));
                });
            }
        }).start();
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
            for (ConversationStore.Msg m : c.messages) {
                history.add(m.toPair());
                addBubble(m.role, m.content);
            }
            renderedCount = c.messages.size();
            renderedUpdated = c.updated;
        }
        renderedConversationId = activeConversationId;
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
                    if (wasActive) renderActiveConversation();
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
                + "lewat tombol +. Mode cloud, local, dan media ada di menu.",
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

    private TextView addBubble(String role, String text) {
        boolean user = "user".equals(role);
        LinearLayout wrap = new LinearLayout(this);
        wrap.setOrientation(LinearLayout.HORIZONTAL);
        wrap.setGravity(user ? Gravity.END : Gravity.START);
        TextView bubble = new TextView(this);
        bubble.setText(text);
        bubble.setTextColor(Color.WHITE);
        bubble.setTextSize(15);
        bubble.setLineSpacing(0, 1.22f);
        bubble.setTextIsSelectable(true);
        bubble.setBackground(user ? rounded(C_USER, 18) : rounded(C_AI, 18));
        bubble.setPadding(dp(14), dp(10), dp(14), dp(10));
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels
                * (user ? 0.82 : 0.94));
        bubble.setMaxWidth(maxW);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(2), dp(4), dp(2), dp(4));
        bubble.setLayoutParams(lp);
        wrap.addView(bubble);
        chatBox.addView(wrap);
        return bubble;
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
            dialog()
                    .setTitle("Video belum bisa dibaca model chat")
                    .setMessage("Lampiran video (" + attachVideoName + ") tidak bisa "
                            + "diproses model teks/vision di chat ini, jadi tidak gue "
                            + "kirim diam-diam. Untuk bikin video baru dari prompt/gambar, "
                            + "pakai panel Media. Atau lepas lampiran video ini dan "
                            + "kirim pesan teks seperti biasa.")
                    .setPositiveButton("Buka Media", (d, w) -> {
                        clearAttachment();
                        showPanel(mediaPanel);
                        refreshMediaUi();
                    })
                    .setNeutralButton("Lepas lampiran", (d, w) -> clearAttachment())
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        if (text.isEmpty() && !hasFile && !hasImage) return;
        boolean localMode = currentMode == 1;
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
                            + "(mis. model Gemini/GPT di OpenRouter, atau model vision di Ollama).")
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
            display = "Foto: " + attachImageName + "\n" + instruction;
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
        final List<String[]> contextSnapshot = new ArrayList<>();
        for (String[] m : history) contextSnapshot.add(new String[]{m[0], m[1]});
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
            }
            if (viewing) scrollToBottomIfPinned();
        });
    }

    private void sendCloud(TextView aiBubble, String augmented, JSONArray visionContent,
                           String convId, List<String[]> snapshot) {
        String base = baseField.getText().toString();
        String key = keyField.getText().toString().trim();
        String model = modelField.getText().toString().trim();
        if (PRESET_NEEDS_KEY[currentPreset] && key.isEmpty()) {
            finishGeneration(aiBubble, new StringBuilder(),
                    "API key " + PRESET_NAMES[currentPreset] + " masih kosong. "
                            + "Buka Pengaturan dan isi API key milikmu dulu ya.", convId, null);
            settingsPanel.setVisibility(View.VISIBLE);
            return;
        }
        setStatusText(I18n.tr(this, "Menghubungi " + PRESET_NAMES[currentPreset] + " …"));
        StringBuilder sb = new StringBuilder();
        ApiClient client = new ApiClient();
        activeClient = client;
        new Thread(() -> {
            try {
                JSONArray messages = new JSONArray();
                String system = systemField.getText().toString().trim();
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
                client.streamChat(base, key, model, temperature(), messages, token -> {
                    sb.append(token);
                    String partial = sb.toString();
                    runOnUiThread(() -> {
                        if (convId.equals(activeConversationId)) {
                            aiBubble.setText(partial);
                            scrollToBottomIfPinned();
                        }
                    });
                });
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
        int maxTokens = editInFlight ? 1536
                : ContextTrimmer.maxTokensForSetting(localAnswerPos);
        String modelName = catalog != null ? catalog.name : model.getName();
        AgentService.enqueueChat(this, augmented,
                systemField.getText().toString().trim(), temperature(),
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
            sb.append(AppState.localUnavailableMessage()).append("\n");
        } else if (LocalEngine.nativeIsLoaded()) {
            sb.append("Status: model termuat, siap chat offline.\n");
        } else {
            sb.append("Status: model belum dimuat (otomatis dimuat saat kirim pesan).\n");
        }
        if (f.exists()) {
            AppState.CatalogModel cm = AppState.catalogByFile(f.getName());
            sb.append("Model aktif: ").append(cm != null ? cm.name : f.getName())
                    .append(" (").append(humanSize(f.length())).append(")");
            if (f.length() > 4L * 1024 * 1024 * 1024) {
                sb.append("\nModel besar: konteks 1024 token demi hemat RAM.");
            }
        } else {
            sb.append("Model aktif belum ada di HP. Download dari katalog di bawah "
                    + "(rekomendasi: Qwen2.5 1.5B) atau import .gguf.");
        }
        sb.append("\nThread CPU: ").append(localThreads())
                .append(" dari ").append(Runtime.getRuntime().availableProcessors())
                .append(" core (otomatis). Prompt riwayat dibatasi maks ")
                .append(ContextTrimmer.promptBudget(
                        AppState.contextForModelFile(f), f.exists() ? f.length() : 0))
                .append(" token agar kata pertama cepat.")
                .append("\nKonteks ").append(AppState.contextForModelFile(f))
                .append(", batch 256/128, prompt per 64 token, watchdog kata pertama ")
                .append(LocalGenLogic.firstTokenTimeoutMs(f.exists() ? f.length() : 0) / 1000)
                .append(" dtk.");
        String sysInfo = LocalEngine.systemInfo();
        if (!sysInfo.isEmpty()) sb.append("\nBackend CPU: ").append(sysInfo);
        String debug = prefs.getString("local_debug", "");
        if (!debug.isEmpty()) sb.append("\n").append(debug);
        localStatus.setText(I18n.tr(this, sb.toString()));
        refreshCatalogUi();
        updateStatusForMode();
    }

    // ================= katalog model local =================
    private int tierColor(String tier) {
        if (tier.contains("Ringan")) return Color.parseColor("#34D399");
        if (tier.contains("Seimbang")) return Color.parseColor("#FBBF24");
        if (tier.contains("Berat")) return Color.parseColor("#FB923C");
        if (tier.contains("Uncensored")) return Color.parseColor("#A78BFA");
        return Color.parseColor("#F87171");
    }

    private void buildCatalogUi() {
        if (catalogBox == null) return;
        catalogBox.removeAllViews();
        catalogStatusViews.clear();
        catalogDownloadBtns.clear();
        catalogUseBtns.clear();
        catalogDeleteBtns.clear();
        String lastTier = null;
        for (AppState.CatalogModel m : AppState.CATALOG) {
            if (!m.tier.equals(lastTier)) {
                lastTier = m.tier;
                LinearLayout tierRow = row();
                tierRow.setPadding(dp(4), dp(18), 0, dp(6));
                View dot = new View(this);
                dot.setBackground(rounded(tierColor(m.tier), 999));
                LinearLayout.LayoutParams dotLp = new LinearLayout.LayoutParams(dp(7), dp(7));
                dotLp.setMargins(0, 0, dp(8), 0);
                dot.setLayoutParams(dotLp);
                tierRow.addView(dot);
                tierRow.addView(label(m.tier, 13, C_MUTED, true));
                catalogBox.addView(tierRow);
            }
            LinearLayout card = card();
            LinearLayout titleRow = row();
            TextView name = label(m.name, 15, C_TEXT, true);
            name.setLayoutParams(new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            titleRow.addView(name);
            TextView badge = label(m.badge, 11, C_MUTED, false);
            badge.setPadding(dp(8), dp(2), 0, dp(2));
            titleRow.addView(badge);
            card.addView(titleRow);
            TextView meta = label(humanSize(m.size) + "  •  " + m.ramText,
                    12, m.experimental ? C_DANGER : C_MUTED, m.experimental);
            meta.setPadding(0, dp(5), 0, dp(2));
            card.addView(meta);
            card.addView(caption(m.note));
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
            catalogBox.addView(card);
        }
        refreshCatalogUi();
    }

    /**
     * Kartu katalog berstate jelas (v1.2):
     * - sedang download model ini: [Pause] [Batal download]
     * - dijeda/terputus model ini: [Lanjut download] [Batal download]
     * - parsial tanpa download aktif: [Lanjut download] [Pakai nonaktif] [Hapus parsial]
     * - terdownload: [Sudah ada] [Pakai/Aktif] [Hapus]
     * - belum: [Download] [Pakai nonaktif] [Hapus nonaktif]
     */
    private void refreshCatalogUi() {
        if (catalogBox == null) return;
        String activeFile = prefs.getString("local_model", AppState.MODEL_FILE);
        String dlState = prefs.getString("dl_state", "idle");
        String dlId = prefs.getString("dl_model_id", "");
        long dlSpeed = prefs.getLong("dl_speed", 0);
        for (AppState.CatalogModel m : AppState.CATALOG) {
            TextView status = catalogStatusViews.get(m.id);
            Button dl = catalogDownloadBtns.get(m.id);
            Button use = catalogUseBtns.get(m.id);
            Button del = catalogDeleteBtns.get(m.id);
            if (status == null || dl == null || use == null || del == null) continue;
            File dest = new File(modelsDir(), m.file);
            File part = new File(modelsDir(), m.file + ".part");
            boolean downloaded = dest.exists() && AppState.isGguf(dest);
            boolean isActive = m.file.equals(activeFile);
            boolean isDlModel = m.id.equals(dlId) && !downloaded;
            boolean downloading = isDlModel && "downloading".equals(dlState);
            boolean waitingWifi = isDlModel && "waiting_wifi".equals(dlState);
            boolean paused = isDlModel && "paused".equals(dlState);
            boolean dlError = isDlModel && "error".equals(dlState);
            long partBytes = SegmentedDownloader.downloadedBytes(part, m.size);
            boolean partial = partBytes > 0;
            long done = (downloading || waitingWifi)
                    ? Math.max(partBytes, prefs.getLong("dl_done", 0)) : partBytes;
            long pct = done * 100 / Math.max(1, m.size);

            StringBuilder sb = new StringBuilder();
            if (isActive && downloaded) sb.append("Aktif — ");
            if (downloaded) {
                sb.append("Terdownload ").append(humanSize(dest.length()));
            } else if (downloading) {
                sb.append("Mendownload ").append(pct).append("% (")
                        .append(humanSize(done)).append(" / ")
                        .append(humanSize(m.size)).append(")")
                        .append(speedEtaSuffix(done, m.size, dlSpeed));
            } else if (waitingWifi) {
                sb.append("Menunggu WiFi — ").append(pct).append("% (")
                        .append(humanSize(done)).append(" / ")
                        .append(humanSize(m.size)).append(")");
            } else if (paused) {
                sb.append("Dijeda di ").append(pct).append("% (")
                        .append(humanSize(done)).append(" / ")
                        .append(humanSize(m.size)).append(")");
            } else if (dlError) {
                sb.append("Terputus di ").append(pct).append("% (")
                        .append(humanSize(done)).append(" / ")
                        .append(humanSize(m.size)).append(") — lanjutkan untuk resume");
            } else if (partial) {
                sb.append("Parsial ").append(pct).append("% (")
                        .append(humanSize(partBytes)).append(" / ")
                        .append(humanSize(m.size)).append(") — download untuk melanjutkan");
            } else {
                sb.append("Belum didownload");
            }
            status.setText(I18n.tr(this, sb.toString()));
            status.setTextColor(isActive && downloaded ? C_ACCENT : C_MUTED);

            if (downloading || waitingWifi) {
                dl.setText(I18n.tr(this, "Pause"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                use.setText(I18n.tr(this, "Batal download"));
                setBtnStyle(use, C_DANGER_BG, C_DANGER);
                setBtnState(use, true);
                del.setVisibility(View.GONE);
            } else if (paused || dlError) {
                dl.setText(I18n.tr(this, "Lanjut download"));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, true);
                use.setText(I18n.tr(this, "Batal download"));
                setBtnStyle(use, C_DANGER_BG, C_DANGER);
                setBtnState(use, true);
                del.setVisibility(View.GONE);
            } else {
                del.setVisibility(View.VISIBLE);
                dl.setText(I18n.tr(this, downloaded ? "Sudah ada"
                        : (partial ? "Lanjut download" : "Download")));
                setBtnStyle(dl, C_SURFACE2, C_TEXT);
                setBtnState(dl, !downloaded);
                use.setText(I18n.tr(this, isActive && downloaded ? "Aktif" : "Pakai"));
                setBtnStyle(use, C_SURFACE2, C_TEXT);
                setBtnState(use, downloaded && !isActive);
                del.setText(I18n.tr(this, !downloaded && partial ? "Hapus parsial" : "Hapus"));
                setBtnState(del, downloaded || partial);
            }
        }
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
        File part = new File(modelsDir(), m.file + ".part");
        long done = SegmentedDownloader.downloadedBytes(part, m.size);
        dialog()
                .setTitle("Batalkan download?")
                .setMessage("Download " + m.name + " akan dibatalkan dan file sebagian ("
                        + humanSize(done) + " dari " + humanSize(m.size)
                        + ") dihapus. Kalau mau mempertahankan progres, pakai Pause saja.")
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
        File dest = new File(modelsDir(), m.file);
        File part = new File(modelsDir(), m.file + ".part");
        if (!dest.exists() && !part.exists()) {
            Toast.makeText(this, I18n.tr(this, "Tidak ada file model ini di HP"), Toast.LENGTH_SHORT).show();
            return;
        }
        String dlState = prefs.getString("dl_state", "idle");
        if (("downloading".equals(dlState) || "waiting_wifi".equals(dlState))
                && m.id.equals(prefs.getString("dl_model_id", ""))) {
            Toast.makeText(this, "Model ini sedang didownload — pause/batalkan dulu",
                    Toast.LENGTH_LONG).show();
            return;
        }
        boolean partialOnly = !dest.exists();
        long total = (dest.exists() ? dest.length() : 0)
                + SegmentedDownloader.downloadedBytes(part, m.size);
        dialog()
                .setTitle(partialOnly ? "Hapus file sebagian?" : "Hapus model?")
                .setMessage(m.name + " (" + humanSize(total)
                        + (partialOnly
                                ? ") file sebagian akan dihapus dari HP. Download berikutnya mulai dari nol."
                                : ") akan dihapus dari HP. Download ulang bila nanti dibutuhkan."))
                .setPositiveButton(partialOnly ? "Hapus parsial" : "Hapus", (d, w) -> {
                    boolean wasActive = m.file.equals(
                            prefs.getString("local_model", AppState.MODEL_FILE));
                    if (wasActive && LocalEngine.isAvailable() && LocalEngine.nativeIsLoaded()) {
                        unloadLocalAsync();
                    }
                    if (dest.exists()) dest.delete();
                    SegmentedDownloader.deletePartial(part);
                    if (wasActive) {
                        // Kembali ke rekomendasi bila ada; kalau tidak, status jadi belum ada.
                        prefs.edit().putString("local_model", AppState.MODEL_FILE).apply();
                    }
                    if (m.id.equals(prefs.getString("dl_model_id", ""))) {
                        prefs.edit().putString("dl_state", "idle")
                                .putLong("dl_done", 0).apply();
                    }
                    refreshLocalStatus();
                    refreshDownloadUi();
                })
                .setNegativeButton("Batal", null)
                .show();
    }

    private void confirmDownload(AppState.CatalogModel m) {
        File dest = new File(modelsDir(), m.file);
        if (dest.exists() && AppState.isGguf(dest)) {
            Toast.makeText(this, "Model sudah ada (" + humanSize(dest.length())
                    + "), tidak perlu download lagi", Toast.LENGTH_LONG).show();
            useCatalogModel(m);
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
        File part = new File(modelsDir(), m.file + ".part");
        long existing = SegmentedDownloader.downloadedBytes(part, m.size);
        long remaining = Math.max(0, m.size - existing);
        long free = modelsDir().getUsableSpace();
        long margin = 1024L * 1024 * 1024; // storage bebas: sisa download + 1 GB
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
        msg.append(m.name).append("\n").append(m.badge)
                .append("\nUkuran download: ").append(humanSize(m.size));
        if (existing > 0) msg.append("\nSudah terdownload: ").append(humanSize(existing))
                .append(" (dilanjutkan/resume)");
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
        if (m.experimental) {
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
                .setTitle(existing > 0 ? "Lanjutkan download?" : "Download model local?")
                .setMessage(msg.toString())
                .setPositiveButton(existing > 0 ? "Lanjutkan" : "Download",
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
        File part = new File(modelsDir(), m.file + ".part");
        long partBytes = SegmentedDownloader.downloadedBytes(part, m.size);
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
        pauseResumeBtn.setText(I18n.tr(this, active ? "Pause" : "Lanjut download"));
        cancelDlBtn.setVisibility(active || "paused".equals(state) || "error".equals(state)
                ? View.VISIBLE : View.GONE);
        switch (state) {
            case "downloading":
                downloadText.setText(I18n.tr(this, "Download background: " + m.name + " — " + humanSize(done) + " / "
                        + humanSize(total) + " (" + (done * 100 / Math.max(1, total)) + "%)"
                        + speedEtaSuffix(done, total, speed)));
                break;
            case "waiting_wifi":
                downloadText.setText(I18n.tr(this, "Menunggu WiFi: " + m.name + " " + humanSize(done) + " / "
                        + humanSize(total)
                        + ". Matikan opsi WiFi saja bila mau pakai data seluler."));
                break;
            case "paused":
                downloadText.setText(I18n.tr(this, "Download " + m.name + " dijeda di "
                        + (done * 100 / Math.max(1, total)) + "% (" + humanSize(done)
                        + " / " + humanSize(total) + "). Tekan Lanjut download untuk meneruskan."));
                break;
            case "error":
                downloadText.setText(prefs.getString("dl_error", "Download gagal")
                        + "\nTekan Lanjut download untuk resume.");
                break;
            case "done":
                downloadText.setText(I18n.tr(this, "Download selesai: " + m.name + " ("
                        + humanSize(new File(modelsDir(), m.file).length()) + ")"));
                break;
            default:
                if (partBytes > 0) {
                    downloadText.setText(I18n.tr(this, "Ada file sebagian " + m.name + " " + humanSize(partBytes)
                            + ". Download lagi untuk melanjutkan."));
                } else {
                    downloadText.setText(I18n.tr(this, ""));
                }
                break;
        }
        refreshCatalogUi();
    }

    private void updateLocalAnswerDesc() {
        if (localAnswerDesc == null) return;
        int tokens = ContextTrimmer.maxTokensForSetting(localAnswerPos);
        String name = localAnswerPos == 0 ? "Singkat" : localAnswerPos == 2 ? "Panjang" : "Normal";
        localAnswerDesc.setText(name + ": jawaban local maks " + tokens + " token"
                + (localAnswerPos == 0 ? ", paling cepat selesai."
                        : localAnswerPos == 2 ? ", ruang jawaban paling besar tapi lebih lama."
                        : ", seimbang.")
                + " Edit file tetap dapat jatah besar.");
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
            if (mediaPanel != null && mediaPanel.getVisibility() == View.VISIBLE) {
                refreshMediaUi();
            }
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
        if (requestCode == REQ_ATTACH_FILE) {
            if (data.getData() != null) handleAttachFile(data.getData());
            return;
        }
        if (requestCode == REQ_ATTACH_IMAGE) {
            if (data.getData() != null) handleAttachImage(data.getData(), false);
            return;
        }
        if (requestCode == REQ_MEDIA_SOURCE_IMAGE) {
            if (data.getData() != null) handleAttachImage(data.getData(), true);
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

    // ================= lampiran file & gambar =================
    private void pickAttachFile() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/*", "application/json"});
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_ATTACH_FILE);
        } catch (Exception e) {
            showError("Tidak bisa membuka pemilih file: " + e.getMessage());
        }
    }

    private void pickAttachImage(boolean forMedia) {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("image/*");
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(intent, forMedia ? REQ_MEDIA_SOURCE_IMAGE : REQ_ATTACH_IMAGE);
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
            handleAttachImage(Uri.fromFile(cameraPhotoFile), false);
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
        setStatusText(I18n.tr(this, "Video terlampir. Model chat belum bisa membaca video — "
                + "kirim akan menawarkan panel Media."));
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
        if (!EditProtocol.isSupportedTextFile(name)) {
            showError("Jenis file ini belum didukung untuk dibaca/diedit: " + name
                    + "\nYang didukung: txt, md, dan file kode/teks umum "
                    + "(java, kt, py, js, ts, html, css, xml, json, csv, log, sh, lua, dll).");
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
                        if (out.size() > EditProtocol.MAX_FILE_BYTES) {
                            throw new Exception("File terlalu besar (" + humanSize(out.size())
                                    + "+). Batas lampiran teks " + humanSize(EditProtocol.MAX_FILE_BYTES)
                                    + " supaya tidak kepenuhan konteks model. "
                                    + "Potong filenya atau kirim bagian yang perlu diedit saja.");
                        }
                    }
                    bytes = out.toByteArray();
                }
                for (byte b : bytes) {
                    if (b == 0) throw new Exception("File ini sepertinya biner, bukan teks: " + name);
                }
                String content = new String(bytes, StandardCharsets.UTF_8);
                runOnUiThread(() -> {
                    clearAttachment();
                    attachFileUri = uri;
                    attachFileName = name;
                    attachFileContent = content;
                    attachFileSize = bytes.length;
                    attachLabel.setText("File: " + name + " (" + humanSize(bytes.length) + ")");
                    attachThumb.setVisibility(View.GONE);
                    attachEditCheck.setVisibility(View.VISIBLE);
                    attachRow.setVisibility(View.VISIBLE);
                    setStatusText("File terlampir. Centang \"Edit file\" untuk minta revisi, "
                            + "atau lepas centang untuk sekadar tanya isinya.");
                    updateStatusForMode();
                });
            } catch (Exception e) {
                runOnUiThread(() -> showError("Gagal melampirkan file: " + e.getMessage()));
            }
        }).start();
    }

    /** Decode gambar, perkecil maks sisi 1568px, kompres JPEG, jadikan data URL. */
    private void handleAttachImage(Uri uri, boolean forMedia) {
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
                    if (forMedia) {
                        mediaSourceDataUrl = dataUrl;
                        mediaSourceName = name;
                        if (mediaSourceLabel != null) {
                            mediaSourceLabel.setText("Gambar sumber: " + name
                                    + " (" + shown.getWidth() + "×" + shown.getHeight() + ")");
                        }
                        if (mediaSourceThumb != null) {
                            mediaSourceThumb.setImageBitmap(shown);
                            mediaSourceThumb.setVisibility(View.VISIBLE);
                        }
                        setStatusText(I18n.tr(this, "Gambar sumber media siap: " + name));
                    } else {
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
                    }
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

    // ================= panel Media =================
    private View buildMediaPanel() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.addView(heading("Media"));
        mediaTabDesc = caption("");
        c.addView(mediaTabDesc);

        mediaModeBtns = new Button[3];
        c.addView(segmented(new String[]{"Gambar", "Edit", "Video"},
                mediaModePos, pos -> {
                    mediaModePos = pos;
                    refreshMediaUi();
                }, mediaModeBtns));

        LinearLayout promptCard = card();
        c.addView(promptCard);
        promptCard.addView(fieldLabel("Prompt"));
        mediaPromptField = field("mis. kucing oren memakai jaket kulit, gaya foto sinematik…",
                false, true);
        promptCard.addView(mediaPromptField);

        mediaSourceBox = new LinearLayout(this);
        mediaSourceBox.setOrientation(LinearLayout.VERTICAL);
        promptCard.addView(mediaSourceBox);
        LinearLayout srcRow = row();
        Button srcBtn = button("Pilih gambar sumber", C_SURFACE2, C_TEXT);
        srcBtn.setOnClickListener(v -> pickAttachImage(true));
        srcRow.addView(srcBtn);
        Button srcClearBtn = button("Hapus sumber", C_SURFACE2, C_TEXT);
        srcClearBtn.setOnClickListener(v -> {
            mediaSourceDataUrl = null;
            mediaSourceName = null;
            if (mediaSourceThumb != null) mediaSourceThumb.setVisibility(View.GONE);
            refreshMediaUi();
        });
        srcRow.addView(srcClearBtn);
        equalRow(srcRow);
        mediaSourceBox.addView(srcRow);
        mediaSourceThumb = new ImageView(this);
        mediaSourceThumb.setAdjustViewBounds(true);
        mediaSourceThumb.setMaxHeight(dp(160));
        mediaSourceThumb.setBackground(rounded(C_SURFACE2, 12));
        mediaSourceThumb.setClipToOutline(true);
        mediaSourceThumb.setVisibility(View.GONE);
        mediaSourceBox.addView(mediaSourceThumb);
        mediaSourceLabel = caption("");
        mediaSourceBox.addView(mediaSourceLabel);

        mediaImageSection = new LinearLayout(this);
        mediaImageSection.setOrientation(LinearLayout.VERTICAL);
        c.addView(mediaImageSection);
        mediaImageSection.addView(sectionTitle("Gambar — OpenRouter"));
        LinearLayout imageCard = card();
        mediaImageSection.addView(imageCard);
        imageCard.addView(fieldLabel("Model gambar OpenRouter"));
        mediaImageModelField = field(MediaApi.DEFAULT_IMAGE_MODEL, false, false);
        mediaImageModelField.setText(prefs.getString("media_image_model",
                MediaApi.DEFAULT_IMAGE_MODEL));
        imageCard.addView(mediaImageModelField);
        imageCard.addView(fieldLabel("Rasio gambar"));
        mediaAspectSpinner = spinner(new String[]{"1:1", "16:9", "9:16", "4:3", "3:4"});
        imageCard.addView(mediaAspectSpinner);

        mediaVideoSection = new LinearLayout(this);
        mediaVideoSection.setOrientation(LinearLayout.VERTICAL);
        c.addView(mediaVideoSection);
        mediaVideoSection.addView(sectionTitle("Video — fal.ai"));
        LinearLayout videoCard = card();
        mediaVideoSection.addView(videoCard);
        videoCard.addView(fieldLabel("API key fal.ai (disimpan terenkripsi)"));
        falKeyField = field("key_id:key_secret dari fal.ai/dashboard/keys", true, false);
        falKeyField.setText(CryptoStore.decrypt(prefs.getString("fal_apikey", "")));
        videoCard.addView(falKeyField);
        videoCard.addView(caption("Belum punya key fal? Daftar di fal.ai, buat API key di menu "
                + "dashboard/keys, isi saldo, lalu tempel key-nya di sini. "
                + "Tanpa key, generate video tidak bisa jalan."));
        videoCard.addView(fieldLabel("Endpoint model video fal"));
        falEndpointField = field(MediaApi.DEFAULT_FAL_ENDPOINT, false, false);
        falEndpointField.setText(prefs.getString("media_fal_endpoint",
                MediaApi.DEFAULT_FAL_ENDPOINT));
        videoCard.addView(falEndpointField);
        LinearLayout falRow = row();
        LinearLayout durCol = new LinearLayout(this);
        durCol.setOrientation(LinearLayout.VERTICAL);
        durCol.addView(fieldLabel("Durasi (detik)"));
        falDurationSpinner = spinner(new String[]{"5", "10"});
        durCol.addView(falDurationSpinner);
        falRow.addView(durCol);
        LinearLayout ratioCol = new LinearLayout(this);
        ratioCol.setOrientation(LinearLayout.VERTICAL);
        ratioCol.addView(fieldLabel("Rasio video"));
        falAspectSpinner = spinner(new String[]{"16:9", "9:16", "1:1"});
        ratioCol.addView(falAspectSpinner);
        falRow.addView(ratioCol);
        equalRow(falRow);
        videoCard.addView(falRow);
        videoCard.addView(fieldLabel("JSON tambahan fal (opsional, untuk yang mahir)"));
        falExtraJsonField = field("mis. {\"negative_prompt\":\"blur\"}", false, false);
        videoCard.addView(falExtraJsonField);
        videoCard.addView(caption("Image-to-video: pilih gambar sumber lalu ganti endpoint ke varian "
                + "image-to-video modelmu (eksperimental, tergantung skema endpoint)."));

        mediaCostCheck = checkBox("Konfirmasi biaya sebelum generate");
        mediaCostCheck.setChecked(prefs.getBoolean("media_cost_confirm", true));
        mediaCostCheck.setOnCheckedChangeListener((b, checked) ->
                prefs.edit().putBoolean("media_cost_confirm", checked).apply());
        c.addView(mediaCostCheck);

        mediaGenBtn = button("Generate gambar", C_TEXT, Color.BLACK);
        mediaGenBtn.setOnClickListener(v -> confirmMediaGenerate());
        c.addView(fullWidth(mediaGenBtn));

        mediaStatus = label("", 13, C_TEXT, false);
        mediaStatus.setLineSpacing(0, 1.2f);
        mediaStatus.setBackground(roundedStroke(C_SURFACE, 18, C_BORDER));
        mediaStatus.setPadding(dp(14), dp(12), dp(14), dp(12));
        c.addView(mediaStatus);
        mediaResultImage = new ImageView(this);
        mediaResultImage.setAdjustViewBounds(true);
        mediaResultImage.setMaxHeight(dp(340));
        mediaResultImage.setBackground(rounded(C_SURFACE, 20));
        mediaResultImage.setClipToOutline(true);
        mediaResultImage.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(20));
            }
        });
        mediaResultImage.setVisibility(View.GONE);
        c.addView(mediaResultImage);
        LinearLayout resRow = row();
        Button saveGalleryBtn = button("Simpan ke Galeri", C_SURFACE2, C_TEXT);
        saveGalleryBtn.setOnClickListener(v -> saveLastMediaToGallery(true));
        resRow.addView(saveGalleryBtn);
        Button shareBtn = button("Bagikan", C_SURFACE2, C_TEXT);
        shareBtn.setOnClickListener(v -> shareLastMedia());
        resRow.addView(shareBtn);
        Button playBtn = button("Putar video", C_SURFACE2, C_TEXT);
        playBtn.setOnClickListener(v -> playLastVideo());
        resRow.addView(playBtn);
        equalRow(resRow);
        c.addView(resRow);

        c.addView(sectionTitle("Galeri hasil media"));
        mediaGalleryBox = new LinearLayout(this);
        mediaGalleryBox.setOrientation(LinearLayout.VERTICAL);
        c.addView(mediaGalleryBox);
        applyMediaTab(false);
        return panelScroll(c);
    }

    private void saveMediaSettings() {
        if (mediaImageModelField == null) return;
        prefs.edit()
                .putString("media_image_model", mediaImageModelField.getText().toString().trim())
                .putString("media_fal_endpoint", falEndpointField.getText().toString().trim())
                .putString("fal_apikey",
                        CryptoStore.encrypt(falKeyField.getText().toString().trim()))
                .apply();
    }

    /** Tampilkan hanya bagian yang relevan dengan tab Media aktif. */
    private void applyMediaTab(boolean animate) {
        if (mediaImageSection == null) return;
        int mode = mediaModePos;
        mediaSourceBox.setVisibility(mode == 0 ? View.GONE : View.VISIBLE);
        mediaImageSection.setVisibility(mode == 2 ? View.GONE : View.VISIBLE);
        mediaVideoSection.setVisibility(mode == 2 ? View.VISIBLE : View.GONE);
        mediaTabDesc.setText(mode == 0
                ? "Buat gambar baru dari prompt lewat OpenRouter."
                : mode == 1
                ? "Ubah gambar yang sudah ada: pilih gambar sumber, lalu tulis perintah editnya."
                : "Buat video dari prompt lewat fal.ai, jalan di background. "
                        + "Gambar sumber opsional untuk image-to-video.");
        mediaGenBtn.setText(mode == 0 ? "Generate gambar"
                : mode == 1 ? "Edit gambar" : "Generate video");
        if (mediaSourceLabel != null && mediaSourceDataUrl == null) {
            mediaSourceLabel.setText(mode == 1
                    ? "Belum ada gambar sumber — wajib dipilih untuk Edit."
                    : "Belum ada gambar sumber — opsional, kosongkan untuk text-to-video.");
        }
        if (animate) {
            for (View v : new View[]{mediaSourceBox, mediaImageSection, mediaVideoSection}) {
                if (v.getVisibility() == View.VISIBLE) {
                    v.setAlpha(0f);
                    v.animate().alpha(1f).setDuration(160).start();
                }
            }
        }
    }

    private void refreshMediaUi() {
        if (mediaStatus == null) return;
        applyMediaTab(true);
        JSONObject job = MediaService.loadJob(this);
        if (job != null) {
            String st = job.optString("status", "");
            String file = job.optString("file", "");
            if ("done".equals(st) && !file.isEmpty()) {
                File f = new File(file);
                if (f.exists()) lastMediaFile = f;
                mediaStatus.setText(I18n.tr(this, "Video terakhir selesai: " + f.getName()
                        + " (" + humanSize(f.length()) + "). Tekan Putar video."));
            } else if ("error".equals(st)) {
                mediaStatus.setText(I18n.tr(this, "Job video terakhir gagal: " + job.optString("error", "")));
            } else if (!st.isEmpty()) {
                mediaStatus.setText(I18n.tr(this, "Job video berjalan di background (" + st
                        + ")… boleh tinggal aplikasi, ada notifikasi saat selesai."));
            }
        }
        refreshMediaGallery();
    }

    private void refreshMediaGallery() {
        if (mediaGalleryBox == null) return;
        mediaGalleryBox.removeAllViews();
        File[] files = AppState.mediaDir(this).listFiles();
        if (files == null || files.length == 0) {
            mediaGalleryBox.addView(caption("Belum ada hasil. Generate gambar/video pertama yuk."));
            return;
        }
        java.util.Arrays.sort(files, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        int shown = 0;
        for (File f : files) {
            if (shown++ >= 12) break;
            boolean video = f.getName().toLowerCase(Locale.US).endsWith(".mp4");
            Button b = button((video ? "Video — " : "Gambar — ") + f.getName()
                    + "  (" + humanSize(f.length()) + ")", C_SURFACE, C_TEXT);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setBackground(roundedStroke(C_SURFACE, 18, C_BORDER));
            LinearLayout.LayoutParams glp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            glp.setMargins(0, dp(3), 0, dp(3));
            b.setLayoutParams(glp);
            b.setOnClickListener(v -> {
                lastMediaFile = f;
                if (video) {
                    playLastVideo();
                } else {
                    Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                    if (bmp != null) {
                        mediaResultImage.setImageBitmap(bmp);
                        mediaResultImage.setVisibility(View.VISIBLE);
                    }
                    mediaStatus.setText(I18n.tr(this, "Menampilkan " + f.getName()));
                }
            });
            mediaGalleryBox.addView(b);
        }
    }

    private void confirmMediaGenerate() {
        saveMediaSettings();
        int mode = mediaModePos;
        String prompt = mediaPromptField.getText().toString().trim();
        if (prompt.isEmpty()) {
            Toast.makeText(this, I18n.tr(this, "Prompt masih kosong"), Toast.LENGTH_SHORT).show();
            return;
        }
        if (mode == 1 && mediaSourceDataUrl == null) {
            showError("Tab Edit butuh gambar sumber. Tekan \"Pilih gambar sumber\" dulu.");
            return;
        }
        if (mode == 2 && falKeyField.getText().toString().trim().isEmpty()) {
            showError("Tab Video butuh API key fal.ai. Isi dulu di bagian Video — fal.ai "
                    + "di tab ini (daftar di fal.ai, menu dashboard/keys).");
            return;
        }
        if (mediaBusy) {
            Toast.makeText(this, "Media sedang diproses, tunggu sebentar", Toast.LENGTH_SHORT).show();
            return;
        }
        Runnable go = () -> {
            if (mode == 2) startVideoGenerate(prompt);
            else startImageGenerate(prompt, mode == 1);
        };
        if (mediaCostCheck.isChecked()) {
            String what = mode == 2
                    ? "Generate video adalah yang paling mahal — biayanya tergantung model "
                            + "dan durasi di fal.ai, dan saldo fal-mu akan terpotong."
                    : "Generate/edit gambar memakai saldo API OpenRouter milikmu, "
                            + "biayanya tergantung model gambar yang dipilih.";
            dialog()
                    .setTitle("Konfirmasi biaya")
                    .setMessage(what + "\n\nLanjut?")
                    .setPositiveButton("Lanjut, generate", (d, w) -> go.run())
                    .setNegativeButton("Batal", null)
                    .show();
        } else {
            go.run();
        }
    }

    private void startImageGenerate(String prompt, boolean edit) {
        String orKey = CryptoStore.decrypt(prefs.getString("apikey_0", ""));
        if (currentPreset != 0) {
            dialog()
                    .setTitle("Butuh OpenRouter")
                    .setMessage("Generate/edit gambar memakai API key OpenRouter. "
                            + "Provider aktifmu sekarang " + PRESET_NAMES[currentPreset]
                            + ". Pindah ke OpenRouter dulu?")
                    .setPositiveButton("Pindah ke OpenRouter", (d, w) -> {
                        savePresetFields(currentPreset);
                        currentPreset = 0;
                        presetSpinner.setSelection(0);
                        loadPresetFields(0);
                        prefs.edit().putInt("preset", 0).apply();
                        updateStatusForMode();
                        startImageGenerate(prompt, edit);
                    })
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        String key = keyField.getText().toString().trim();
        if (key.isEmpty()) key = orKey;
        if (key.isEmpty()) {
            dialog()
                    .setTitle("API key OpenRouter kosong")
                    .setMessage("Isi API key OpenRouter dulu di Pengaturan, lalu kembali ke panel Media.")
                    .setPositiveButton("Buka Pengaturan", (d, w) -> togglePanel(settingsPanel))
                    .setNegativeButton("Batal", null)
                    .show();
            return;
        }
        String base = baseField.getText().toString();
        String model = mediaImageModelField.getText().toString().trim();
        String aspect = String.valueOf(mediaAspectSpinner.getSelectedItem());
        String source = edit ? mediaSourceDataUrl : null;
        final String fKey = key;
        mediaBusy = true;
        mediaStatus.setText((edit ? "Mengedit" : "Membuat") + " gambar via OpenRouter…");
        new Thread(() -> {
            try {
                MediaApi.ImageResult result = MediaApi.generateImage(
                        base, fKey, model, prompt, aspect, source);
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
                    if (saved != null) {
                        Bitmap bmp = BitmapFactory.decodeFile(saved.getAbsolutePath());
                        if (bmp != null) {
                            mediaResultImage.setImageBitmap(bmp);
                            mediaResultImage.setVisibility(View.VISIBLE);
                        }
                    }
                    mediaStatus.setText(I18n.tr(this, "Gambar jadi: " + (saved == null ? "" : saved.getName())
                            + (text == null || text.trim().isEmpty() ? "" : "\n" + text.trim())));
                    refreshMediaGallery();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mediaBusy = false;
                    mediaStatus.setText(I18n.tr(this, "Gagal: " + friendlyError(e)));
                    showError("Generate/edit gambar gagal:\n" + friendlyError(e));
                });
            }
        }).start();
    }

    private void startVideoGenerate(String prompt) {
        String falKey = falKeyField.getText().toString().trim();
        if (falKey.isEmpty()) {
            showError("API key fal.ai masih kosong.\n\nCara dapatnya: daftar di fal.ai, "
                    + "buat API key di dashboard/keys, isi saldo, lalu tempel key-nya "
                    + "di panel Media ini. Key disimpan terenkripsi di HP.");
            return;
        }
        if (MediaService.hasActiveJob(this)) {
            showError("Masih ada job video yang berjalan di background. "
                    + "Tunggu selesai dulu ya (ada notifikasi saat jadi).");
            return;
        }
        String endpoint = falEndpointField.getText().toString().trim();
        String duration = String.valueOf(falDurationSpinner.getSelectedItem());
        String aspect = String.valueOf(falAspectSpinner.getSelectedItem());
        String extra = falExtraJsonField.getText().toString();
        String source = mediaSourceDataUrl;
        mediaBusy = true;
        mediaStatus.setText(I18n.tr(this, "Mengirim job video ke fal.ai…"));
        requestNotificationPermission();
        new Thread(() -> {
            try {
                JSONObject payload = MediaApi.buildFalPayload(
                        prompt, duration, aspect, source, extra);
                MediaApi.FalSubmit submit = MediaApi.falSubmit(endpoint, falKey, payload);
                JSONObject job = new JSONObject()
                        .put("request_id", submit.requestId)
                        .put("status_url", submit.statusUrl)
                        .put("response_url", submit.responseUrl)
                        .put("cancel_url", submit.cancelUrl)
                        .put("prompt", prompt)
                        .put("endpoint", endpoint)
                        .put("created", System.currentTimeMillis())
                        .put("status", "queued")
                        .put("file", "")
                        .put("error", "");
                MediaService.saveJob(this, job);
                runOnUiThread(() -> {
                    mediaBusy = false;
                    try {
                        MediaService.start(this);
                        mediaStatus.setText(I18n.tr(this, "Job video terkirim dan berjalan di background. "
                                + "Boleh tinggal aplikasi — ada notifikasi saat selesai."));
                    } catch (Exception e) {
                        mediaStatus.setText(I18n.tr(this, "Job terkirim, tapi service background gagal start: "
                                + e.getMessage() + " Buka aplikasi lagi untuk melanjutkan polling."));
                    }
                    refreshMediaGallery();
                });
            } catch (Exception e) {
                runOnUiThread(() -> {
                    mediaBusy = false;
                    mediaStatus.setText(I18n.tr(this, "Gagal mengirim video: " + friendlyError(e)));
                    showError("Generate video gagal dimulai:\n" + friendlyError(e));
                });
            }
        }).start();
    }

    /** Salin file media terakhir ke galeri HP via MediaStore. @return Uri galeri atau null. */
    private Uri saveLastMediaToGallery(boolean toast) {
        File f = lastMediaFile;
        if (f == null || !f.exists()) {
            if (toast) Toast.makeText(this, I18n.tr(this, "Belum ada hasil media"), Toast.LENGTH_SHORT).show();
            return null;
        }
        boolean video = f.getName().toLowerCase(Locale.US).endsWith(".mp4");
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, f.getName());
            values.put(MediaStore.MediaColumns.MIME_TYPE,
                    video ? "video/mp4" : (f.getName().endsWith(".jpg") ? "image/jpeg" : "image/png"));
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                        (video ? Environment.DIRECTORY_MOVIES : Environment.DIRECTORY_PICTURES)
                                + "/AIChat");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            Uri collection = video
                    ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI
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
        Uri uri = saveLastMediaToGallery(false);
        if (uri == null || lastMediaFile == null) {
            Toast.makeText(this, I18n.tr(this, "Belum ada hasil media untuk dibagikan"), Toast.LENGTH_SHORT).show();
            return;
        }
        boolean video = lastMediaFile.getName().toLowerCase(Locale.US).endsWith(".mp4");
        Intent intent = new Intent(Intent.ACTION_SEND);
        intent.setType(video ? "video/mp4" : "image/*");
        intent.putExtra(Intent.EXTRA_STREAM, uri);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(Intent.createChooser(intent, "Bagikan hasil media"));
        } catch (Exception e) {
            showError("Tidak bisa membagikan: " + e.getMessage());
        }
    }

    private void playLastVideo() {
        File f = lastMediaFile;
        if (f == null || !f.exists()
                || !f.getName().toLowerCase(Locale.US).endsWith(".mp4")) {
            Toast.makeText(this, "Belum ada video hasil. Generate dulu di panel Media.",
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
                if (f.isFile() && f.getName().toLowerCase(Locale.US).endsWith(".gguf")) {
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
                int convCount = ConversationStore.loadAll(this).size();
                BackupManager.Summary sum;
                try (OutputStream out = getContentResolver().openOutputStream(dest, "wt")) {
                    if (out == null) throw new Exception("File tujuan tidak bisa ditulis.");
                    sum = BackupManager.exportBackup(out, convBytes, settingsBytes,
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
                        + "key di Pengaturan Provider (dan key fal.ai di Media bila dipakai).")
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
                                    + "\n\nTerakhir: isi ulang API key di Pengaturan "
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
    protected void onPause() {
        super.onPause();
        AgentService.appForeground = false;
        pollHandler.removeCallbacks(pollRunnable);
        if (!initializing) { saveAllSettings(); saveMediaSettings(); }
    }
}
