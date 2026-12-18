package com.drobosoft.ZCatalog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.content.pm.PackageInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.Editable;
import android.text.Html;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.Log;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InterruptedIOException;
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private static final String TAG = "ZLibMain";
    private static final int SAVE_BOOK = 4712;
    private static final int PICK_DOWNLOAD_DIR = 4713;
    private static final int PRESSED_GREY = Color.rgb(220, 220, 220);

    private static final String[] LANG = {"czech", "slovak", "english", "german", "french", "spanish", "italian", "polish", "ukrainian", "russian", "chinese", "japanese"};
    private static final String[] LANG_LABEL = {"Čeština", "Slovenština", "Angličtina", "Němčina", "Francouzština", "Španělština", "Italština", "Polština", "Ukrajinština", "Ruština", "Čínština", "Japonština"};
    private static final String[] FORMATS = {"EPUB", "PDF", "MOBI", "AZW", "AZW3", "FB2", "DJV", "DJVU", "TXT", "RTF", "CBZ", "LIT"};
    private static final String[] ORDER_LABELS = {"Nejlepší shoda", "Popularita", "Nejnověji přidané", "Název (A–Z)", "Název (Z–A)", "Rok (od nejnovějšího)", "Rok (od nejstaršího)"};
    private static final String[] ORDER_VALUES = {"", "popular", "date", "title", "title_desc", "year_desc", "year_asc"};
    private static final String[][] CATEGORIES = {
            {"Beletrie / Fiction", "fiction"},
            {"Sci-Fi & Fantasy", "science fiction fantasy"},
            {"Historie", "history"},
            {"Počítače a IT", "programming computer science"},
            {"Věda a matematika", "science mathematics physics"},
            {"Byznys a ekonomie", "economics business"},
            {"Filozofie", "philosophy"},
            {"Psychologie", "psychology"},
            {"Medicína a zdraví", "medicine health"},
            {"Právo a politika", "law politics"},
            {"Umění a literatura", "art literature"},
            {"Biografie", "biography"},
            {"Jazyky a slovníky", "language dictionary"},
            {"Dětská literatura", "children"}
    };

    private final ExecutorService downloads = Executors.newSingleThreadExecutor();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probes = Executors.newFixedThreadPool(5);
    private final ExecutorService images = Executors.newFixedThreadPool(2);
    private final ExecutorService enricher = Executors.newSingleThreadExecutor();

    private final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    private final LruCache<String, JSONObject> detailCache = new LruCache<>(200);

    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable periodic = new Runnable() {
        @Override public void run() {
            if (!host.isEmpty() && autoCheck) check(false, null);
            timer.postDelayed(this, 300000);
        }
    };
    private final LinkedHashSet<String> langs = new LinkedHashSet<>(), formats = new LinkedHashSet<>();
    private final ArrayList<JSONObject> results = new ArrayList<>();

    private PendingDownload pendingDownload;
    private boolean downloading;
    private String downloadStatusText = "";
    private TextView detailDownloadInfo;
    private View lastErrorAction;

    private static final class PendingDownload {
        final String host, extension, fileName, mime;
        final Api.Session session;
        final JSONObject book;
        PendingDownload(String host, Api.Session session, JSONObject book, String extension, String fileName, String mime) {
            this.host = host; this.session = session; this.book = book;
            this.extension = extension; this.fileName = fileName; this.mime = mime;
        }
    }

    private SharedPreferences prefs;
    private Vault vault;
    private Api.Session session;
    private LinearLayout root, body;
    private ScrollView scroll;
    private TextView status;
    private EditText queryField;
    private Future<?> active, healthJob, enrichJob;
    private int generation, healthGeneration, page, discoverTab, categoryIndex;
    private int searchScrollY, discoverScrollY;
    private String host = "", screen = "", query = "", health = "Neověřeno", quotaText = "", resultKey = "", order = "";
    private String downloadTreeUri = "";
    private boolean autoCheck, remember, article, more, showCovers, authorFolders, detailFromDiscover;
    private String nameFormat = FileNames.DEFAULT;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setWindowAnimations(0);
        if (Build.VERSION.SDK_INT >= 29) {
            getWindow().getDecorView().setForceDarkAllowed(false);
        }
        getWindow().getDecorView().setBackgroundColor(Color.WHITE);

        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        vault = new Vault(this);
        showCovers = prefs.getBoolean("covers", true);
        nameFormat = prefs.getString("namefmt", FileNames.DEFAULT);
        host = prefs.getString("host", "");
        autoCheck = prefs.getBoolean("auto", true);
        remember = prefs.getBoolean("remember", true);
        downloadTreeUri = prefs.getString("download_tree_uri", "");
        authorFolders = prefs.getBoolean("author_folders", false);
        langs.addAll(prefs.getStringSet("languages", Collections.emptySet()));
        formats.addAll(prefs.getStringSet("formats", Collections.emptySet()));

        if (!host.isEmpty()) {
            try { session = vault.load(host); }
            catch (Exception e) { health = "Uložená relace není dostupná. Přihlas se znovu."; }
        }
        if (session != null) refreshQuota();
        if (host.isEmpty()) settings();
        else if (session == null) login();
        else search();
    }

    @Override protected void onStart() { super.onStart(); timer.post(periodic); }
    @Override protected void onStop() { timer.removeCallbacks(periodic); super.onStop(); }

    @Override protected void onDestroy() {
        generation++; healthGeneration++;
        if (active != null) active.cancel(true);
        if (healthJob != null) healthJob.cancel(true);
        if (enrichJob != null) enrichJob.cancel(true);
        worker.shutdownNow(); probes.shutdownNow(); images.shutdownNow(); downloads.shutdownNow(); enricher.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen.equals("about")) {
            settings();
        } else if (screen.equals("detail") && session != null) {
            if (detailFromDiscover) discover(); else search();
        } else if (screen.equals("import") && session == null) {
            login();
        } else if (!screen.equals("search") && session != null) {
            search();
        } else if (!screen.equals("login") && !host.isEmpty() && session == null) {
            login();
        } else {
            super.onBackPressed();
        }
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (scroll != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) {
            stepScroll(keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1);
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (scroll != null && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private void stepScroll(int direction) {
        if (scroll == null) return;
        int step = Math.max(dp(120), (int) (scroll.getHeight() * 0.85f));
        scroll.scrollBy(0, direction * step);
    }

    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    private LinearLayout column() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        return v;
    }

    private LinearLayout rowLayout() {
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.HORIZONTAL);
        return v;
    }

    private TextView text(String s, int size) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(Color.BLACK);
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    private void label(String s) { body.addView(text(s, 16)); }

    private void sectionTitle(String s) {
        TextView t = new TextView(this);
        t.setText(s.toUpperCase(Locale.ROOT));
        t.setTextSize(13);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        lp.bottomMargin = dp(6);
        body.addView(t, lp);
    }

    private LinearLayout settingsGroup() {
        LinearLayout g = column();
        g.setBackground(shape(Color.WHITE, 1));
        g.setPadding(dp(12), dp(10), dp(12), dp(10));
        return g;
    }

    private View divider() {
        View line = new View(this);
        line.setBackgroundColor(Color.BLACK);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(1));
        lp.topMargin = dp(4);
        lp.bottomMargin = dp(4);
        line.setLayoutParams(lp);
        return line;
    }

    private GradientDrawable shape(int fill, int strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setStroke(dp(strokeDp), Color.BLACK);
        g.setCornerRadius(dp(6));
        return g;
    }

    private void flat(View v, boolean invert, boolean selected) {
        StateListDrawable d = new StateListDrawable();
        if (selected) {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(Color.DKGRAY, 2));
            d.addState(new int[]{}, shape(Color.BLACK, 2));
        } else {
            d.addState(new int[]{android.R.attr.state_pressed}, shape(invert ? Color.BLACK : PRESSED_GREY, 2));
            d.addState(new int[]{}, shape(Color.WHITE, 2));
        }
        v.setBackground(d);
        v.setStateListAnimator(null);
        v.setMinimumHeight(dp(48));
        if (v instanceof TextView) {
            if (selected) {
                ((TextView) v).setTextColor(Color.WHITE);
            } else if (invert) {
                ((TextView) v).setTextColor(new ColorStateList(
                        new int[][]{{android.R.attr.state_pressed}, {}},
                        new int[]{Color.WHITE, Color.BLACK}));
            } else {
                ((TextView) v).setTextColor(Color.BLACK);
            }
        }
    }

    private LinearLayout.LayoutParams gap() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = dp(6);
        return p;
    }

    private Button button(LinearLayout target, String s, Runnable action) {
        return button(target, s, false, action);
    }

    private Button button(LinearLayout target, String s, boolean primary, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(17);
        b.setTypeface(null, primary ? Typeface.BOLD : Typeface.NORMAL);
        b.setPadding(dp(10), dp(6), dp(10), dp(6));
        flat(b, true, primary);
        b.setOnClickListener(v -> action.run());
        target.addView(b, gap());
        return b;
    }

    private void nav(LinearLayout target, String s, boolean activeTab, boolean rightMargin, Runnable action) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(15);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setTypeface(null, activeTab ? Typeface.BOLD : Typeface.NORMAL);
        b.setMinWidth(0);
        b.setPadding(dp(4), dp(4), dp(4), dp(4));
        flat(b, true, activeTab);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightMargin) lp.rightMargin = dp(4);
        target.addView(b, lp);
    }

    private void navTab(LinearLayout target, String s, boolean activeTab, Runnable action) {
        LinearLayout tabCol = column();
        tabCol.setGravity(Gravity.CENTER);
        tabCol.setClickable(true);
        tabCol.setOnClickListener(v -> action.run());

        TextView tv = new TextView(this);
        tv.setText(s);
        tv.setTextSize(17);
        tv.setTypeface(null, activeTab ? Typeface.BOLD : Typeface.NORMAL);
        tv.setTextColor(Color.BLACK);
        tv.setGravity(Gravity.CENTER);
        tv.setPadding(dp(8), dp(6), dp(8), dp(4));
        tabCol.addView(tv);

        View indicator = new View(this);
        indicator.setBackgroundColor(activeTab ? Color.BLACK : Color.TRANSPARENT);
        LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(-1, dp(3));
        ilp.leftMargin = dp(4);
        ilp.rightMargin = dp(4);
        tabCol.addView(indicator, ilp);

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        target.addView(tabCol, lp);
    }

    private interface ToggleListener { void onChange(boolean checked); }
    private View toggleRow(LinearLayout target, String textLabel, boolean initial, ToggleListener listener) {
        final boolean[] state = {initial};
        LinearLayout row = rowLayout();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), dp(8), dp(10), dp(8));
        flat(row, false, false);
        row.setClickable(true);

        TextView box = new TextView(this);
        box.setGravity(Gravity.CENTER);
        box.setTextSize(15);
        box.setTypeface(null, Typeface.BOLD);
        LinearLayout.LayoutParams boxLp = new LinearLayout.LayoutParams(dp(24), dp(24));
        boxLp.rightMargin = dp(10);
        row.addView(box, boxLp);

        TextView tv = new TextView(this);
        tv.setText(textLabel);
        tv.setTextSize(16);
        tv.setTextColor(Color.BLACK);
        row.addView(tv, new LinearLayout.LayoutParams(0, -2, 1));

        Runnable paint = () -> {
            box.setText(state[0] ? "✓" : "");
            box.setTextColor(state[0] ? Color.WHITE : Color.BLACK);
            box.setBackground(shape(state[0] ? Color.BLACK : Color.WHITE, 2));
        };
        paint.run();

        row.setOnClickListener(v -> {
            state[0] = !state[0];
            paint.run();
            if (listener != null) listener.onChange(state[0]);
        });
        target.addView(row, gap());
        return row;
    }

    private EditText field(LinearLayout target, String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setHintTextColor(Color.DKGRAY);
        e.setTextColor(Color.BLACK);
        e.setTextSize(17);
        e.setSingleLine(true);
        e.setInputType(type);
        e.setBackground(shape(Color.WHITE, 2));
        e.setPadding(dp(10), dp(10), dp(10), dp(10));
        e.setMinimumHeight(dp(48));
        target.addView(e, gap());
        return e;
    }

    private EditText field(String hint, int type) { return field(body, hint, type); }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private void frame(String id, String headingText) {
        if (scroll != null) {
            if ("search".equals(screen)) searchScrollY = scroll.getScrollY();
            else if ("discover".equals(screen)) discoverScrollY = scroll.getScrollY();
        }
        if (screen.equals("search") && queryField != null) query = queryField.getText().toString();
        generation++;
        if (active != null) active.cancel(true);
        if (enrichJob != null) enrichJob.cancel(true);
        screen = id;
        queryField = null;
        detailDownloadInfo = null;
        lastErrorAction = null;

        root = column();
        if (Build.VERSION.SDK_INT >= 29) root.setForceDarkAllowed(false);
        root.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
        root.setPadding(dp(12), dp(8), dp(12), dp(8));
        root.setBackgroundColor(Color.WHITE);

        LinearLayout navRow = rowLayout();
        navTab(navRow, "Hledat", "search".equals(id), () -> { if (session == null) login(); else search(); });
        navTab(navRow, "Discover", "discover".equals(id), () -> { if (session == null) login(); else discover(); });
        navTab(navRow, "Nastavení", "settings".equals(id) || "about".equals(id), this::settings);
        root.addView(navRow);

        status = new TextView(this);
        status.setTextSize(13);
        status.setTextColor(Color.BLACK);
        status.setPadding(0, dp(4), 0, dp(4));
        status.setMaxLines(2);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(status);
        setHealthLabel();

        if (headingText != null && !headingText.isEmpty()) {
            TextView heading = text(headingText, 21);
            heading.setTypeface(null, Typeface.BOLD);
            root.addView(heading);
        }
        root.addView(divider());

        FrameLayout fl = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 29) fl.setForceDarkAllowed(false);
        fl.setBackgroundColor(Color.WHITE);

        scroll = new ScrollView(this);
        if (Build.VERSION.SDK_INT >= 29) scroll.setForceDarkAllowed(false);
        scroll.setSmoothScrollingEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);
        fl.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        body = column();
        if (Build.VERSION.SDK_INT >= 29) body.setForceDarkAllowed(false);
        body.setPadding(0, dp(4), 0, dp(8));
        body.setBackgroundColor(Color.WHITE);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        if ("search".equals(id) || "discover".equals(id)) {
            Button topBtn = new Button(this);
            topBtn.setText("▲");
            topBtn.setTextSize(18);
            topBtn.setTypeface(null, Typeface.BOLD);
            flat(topBtn, true, false);
            topBtn.setOnClickListener(v -> scroll.scrollTo(0, 0));
            FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(dp(44), dp(44));
            btnLp.gravity = Gravity.BOTTOM | Gravity.END;
            btnLp.rightMargin = dp(16);
            btnLp.bottomMargin = dp(16);
            topBtn.setLayoutParams(btnLp);
            fl.addView(topBtn);
        }

        root.addView(fl, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        setContentView(root);
    }

    private void setHealthLabel() {
        if (status != null) {
            String h = host.isEmpty() ? "Server není nastaven" : host.replaceFirst("^https://", "");
            String q = quotaText.isEmpty() ? "" : " · " + quotaText;
            status.setText(h + " · " + health + q);
        }
    }

    private void refreshQuota() {
        final String targetHost = host;
        final Api.Session targetSession = session;
        if (targetHost.isEmpty() || targetSession == null) {
            quotaText = "";
            setHealthLabel();
            return;
        }
        try {
            probes.submit(() -> {
                try {
                    Api.Profile p = Api.profile(targetHost, targetSession);
                    runOnUiThread(() -> {
                        if (isFinishing() || !targetHost.equals(host) || session != targetSession) return;
                        if (p.downloadsToday >= 0 && p.downloadsLimit >= 0) {
                            quotaText = "Kvóta: " + p.downloadsToday + "/" + p.downloadsLimit;
                        } else if (p.downloadsLimit >= 0) {
                            quotaText = "Limit: " + p.downloadsLimit + "/den";
                        } else {
                            quotaText = "";
                        }
                        setHealthLabel();
                    });
                } catch (Exception ignored) { }
            });
        } catch (RejectedExecutionException ignored) { }
    }

    private void message(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

    private static String error(Exception e) {
        if (e instanceof Api.Failure || e instanceof IllegalArgumentException) return e.getMessage();
        if (e instanceof SSLException) return "Nepodařilo se ověřit TLS spojení. Zkontroluj doménu.";
        if (e instanceof UnknownHostException) return "Doména nebyla nalezena (DNS). Zkontroluj připojení nebo adresu serveru.";
        if (e instanceof SocketTimeoutException) return "Server včas neodpověděl (timeout). Zkus to znovu nebo vyber jiné zrcadlo.";
        return "Požadavek se nepodařilo dokončit. Zkontroluj připojení a nastavení.";
    }

    private void showErrorAction(TextView feedback, Exception e) {
        if (feedback == null || !(feedback.getParent() instanceof LinearLayout)) return;
        LinearLayout parent = (LinearLayout) feedback.getParent();
        boolean sessionExp = e instanceof Api.Failure && ((Api.Failure) e).sessionExpired;
        boolean needMirror = (e instanceof Api.Failure && ((Api.Failure) e).status == Api.BLOCKED)
                || e instanceof UnknownHostException || e instanceof SocketTimeoutException;
        if (!sessionExp && !needMirror) return;

        Button actionBtn = new Button(this);
        actionBtn.setAllCaps(false);
        actionBtn.setTextSize(15);
        actionBtn.setTypeface(null, Typeface.BOLD);
        flat(actionBtn, true, true);

        if (sessionExp) {
            actionBtn.setText("Znovu se přihlásit");
            actionBtn.setOnClickListener(v -> logout());
        } else {
            actionBtn.setText("Najít jiné zrcadlo");
            actionBtn.setOnClickListener(v -> {
                settings();
                check(true, null);
            });
        }
        lastErrorAction = actionBtn;
        try {
            parent.addView(actionBtn, parent.indexOfChild(feedback) + 1, gap());
        } catch (Exception ignored) { }
    }

    interface Job<T> { T run() throws Exception; }
    interface Done<T> { void accept(T value); }

    private <T> void run(Button trigger, TextView feedback, Job<T> job, Done<T> done) {
        if (active != null) active.cancel(true);
        if (lastErrorAction != null && lastErrorAction.getParent() instanceof ViewGroup) {
            ((ViewGroup) lastErrorAction.getParent()).removeView(lastErrorAction);
            lastErrorAction = null;
        }
        final int token = ++generation;
        if (trigger != null) trigger.setEnabled(false);
        if (feedback != null) feedback.setText("Načítám…");
        active = worker.submit(() -> {
            try {
                T value = job.run();
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    if (trigger != null) trigger.setEnabled(true);
                    if (feedback != null) feedback.setText("");
                    done.accept(value);
                });
            } catch (Exception e) {
                if (token == generation) Log.e(TAG, "Chyba při provádění úlohy: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    if (trigger != null) trigger.setEnabled(true);
                    if (feedback != null) {
                        feedback.setText(error(e));
                        showErrorAction(feedback, e);
                    }
                    if (e instanceof Api.Failure && ((Api.Failure) e).sessionExpired) {
                        session = null;
                        quotaText = "";
                        setHealthLabel();
                        try { vault.clear(); } catch (Exception ignored) { }
                    }
                });
            }
        });
    }

    private void login() {
        frame("login", "Přihlášení");
        if (host.isEmpty()) {
            label("Nejprve vyber a ověř doménu v Nastavení.");
            button(body, "Otevřít nastavení serveru", true, this::settings);
            return;
        }
        if (session != null) {
            label("Jsi přihlášený k serveru " + host + ".");
            button(body, "Přejít na vyhledávání", true, this::search);
            return;
        }
        label("Přihlašovací údaje se odešlou pouze na " + host + ".");
        EditText email = field("E-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = field("Heslo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.setSaveEnabled(false);
        password.setSaveEnabled(false);

        final boolean[] keepChecked = {remember};
        toggleRow(body, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = text("", 15);
        body.addView(info);

        Button go = button(body, "Přihlásit se", true, () -> {});
        go.setOnClickListener(v -> {
            hideKeyboard();
            String e = email.getText().toString().trim(), pw = password.getText().toString(), target = host;
            if (e.isEmpty() || pw.isEmpty()) { info.setText("Vyplň e-mail a heslo."); return; }
            boolean save = keepChecked[0];
            password.getText().clear();
            run(go, info, () -> Api.login(target, e, pw), s -> finishLogin(target, s, save));
        });
        button(body, "Použít existující relaci (cookies)", this::importSession);
    }

    private void finishLogin(String target, Api.Session s, boolean save) {
        if (!target.equals(host)) return;
        session = s;
        remember = save;
        prefs.edit().putBoolean("remember", save).apply();
        try {
            if (save) vault.save(target, s); else vault.clear();
        } catch (Exception ex) {
            Log.e(TAG, "Uložení do KeyStore se nezdařilo", ex);
            message("Přihlášeno, ale nastavení uložené relace se nepodařilo změnit.");
        }
        refreshQuota();
        search();
    }

    private void importSession() {
        if (host.isEmpty() || session != null) { login(); return; }
        frame("import", "Import existující relace");
        final String target = host;
        label("Použij pouze hodnoty ze svého účtu pro doménu: " + target);
        label("Vlož jednotlivé hodnoty, nikoli celý řádek Cookie.");
        EditText id = field("remix_userid", InputType.TYPE_CLASS_NUMBER);
        EditText key = field("remix_userkey", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        for (EditText input : new EditText[]{id, key}) {
            input.setSaveEnabled(false);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        id.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        key.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(512)});

        final boolean[] keepChecked = {remember};
        toggleRow(body, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = text("", 15);
        body.addView(info);

        Button go = button(body, "Ověřit a přihlásit se", true, () -> {});
        go.setOnClickListener(v -> {
            hideKeyboard();
            final Api.Session candidate;
            try { candidate = new Api.Session(id.getText().toString().trim(), key.getText().toString().trim()); }
            catch (IllegalArgumentException ex) {
                info.setText("Zkontroluj číselné ID a samotnou hodnotu klíče relace.");
                return;
            }
            final boolean save = keepChecked[0];
            key.getText().clear();
            run(go, info, () -> Api.verifyImportedSession(target, candidate), s -> finishLogin(target, s, save));
        });
        button(body, "Zpět k přihlášení heslem", this::login);
    }

    private void logout() {
        try { vault.clear(); }
        catch (Exception e) { message("Uloženou relaci se nepodařilo odstranit. Vymaž data aplikace v Androidu."); return; }
        session = null; quotaText = ""; results.clear(); resultKey = ""; query = ""; queryField = null; searchScrollY = 0; discoverScrollY = 0;
        setHealthLabel();
        login();
    }

    // --- Recent Searches ---
    private List<String> loadRecentSearches() {
        List<String> list = new ArrayList<>();
        String raw = prefs.getString("recent_searches", "[]");
        try {
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String q = arr.optString(i, "").trim();
                if (!q.isEmpty()) list.add(q);
            }
        } catch (JSONException ignored) { }
        return list;
    }

    private void saveRecentSearches(List<String> items) {
        JSONArray arr = new JSONArray();
        for (int i = 0; i < Math.min(10, items.size()); i++) arr.put(items.get(i));
        prefs.edit().putString("recent_searches", arr.toString()).apply();
    }

    private void addRecentSearch(String q) {
        String clean = q == null ? "" : q.trim();
        if (clean.isEmpty()) return;
        List<String> list = loadRecentSearches();
        list.removeIf(item -> item.equalsIgnoreCase(clean));
        list.add(0, clean);
        saveRecentSearches(list);
    }

    private void showRecentSearchesDialog() {
        List<String> list = loadRecentSearches();
        if (list.isEmpty()) {
            new AlertDialog.Builder(this).setTitle("Poslední hledání")
                    .setMessage("Historie hledání je zatím prázdná.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        new AlertDialog.Builder(this).setTitle("Poslední hledání")
                .setItems(list.toArray(new String[0]), (d, i) -> {
                    String chosen = list.get(i);
                    query = chosen;
                    if (queryField != null) {
                        queryField.setText(chosen);
                        queryField.setSelection(chosen.length());
                    }
                })
                .setNeutralButton("Vymazat vše", (d, w) -> saveRecentSearches(Collections.emptyList()))
                .setNegativeButton("Zavřít", null).show();
    }

    private String orderTitle() {
        for (int i = 0; i < ORDER_VALUES.length; i++) if (ORDER_VALUES[i].equals(order)) return ORDER_LABELS[i];
        return ORDER_LABELS[0];
    }

    private int activeFilterCount() {
        int c = 0;
        if (!langs.isEmpty()) c += langs.size();
        if (!formats.isEmpty()) c += formats.size();
        if (article) c++;
        if (!order.isEmpty()) c++;
        return c;
    }

    private void showFilterDialog() {
        String[] options = {
                filterTitle("Jazyky", langs),
                filterTitle("Formáty", formats),
                "Řadit: " + orderTitle(),
                (article ? "☑ " : "☐ ") + "Vědecké články"
        };
        new AlertDialog.Builder(this).setTitle("Filtry a řazení")
                .setItems(options, (d, i) -> {
                    if (i == 0) choose("Jazyky", LANG_LABEL, LANG, langs, true);
                    else if (i == 1) choose("Formáty", FORMATS, FORMATS, formats, true);
                    else if (i == 2) {
                        new AlertDialog.Builder(this).setTitle("Řazení výsledků")
                                .setItems(ORDER_LABELS, (dialog, idx) -> {
                                    order = ORDER_VALUES[idx];
                                    searchScrollY = 0;
                                    search();
                                }).show();
                    } else if (i == 3) {
                        article = !article;
                        searchScrollY = 0;
                        search();
                    }
                })
                .setPositiveButton("Zavřít", null).show();
    }

    private void search() {
        frame("search", null);

        // Search row: [ Search Box (input) | [×] | [🕒] | Hledat ]
        LinearLayout searchRow = rowLayout();
        searchRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout searchBox = rowLayout();
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(shape(Color.WHITE, 2));
        searchBox.setPadding(dp(8), dp(4), dp(8), dp(4));
        searchBox.setMinimumHeight(dp(48));

        queryField = new EditText(this);
        queryField.setHint("Název, autor nebo ISBN");
        queryField.setHintTextColor(Color.DKGRAY);
        queryField.setTextColor(Color.BLACK);
        queryField.setTextSize(17);
        queryField.setSingleLine(true);
        queryField.setInputType(InputType.TYPE_CLASS_TEXT);
        queryField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryField.setText(query);
        queryField.setBackground(null);
        queryField.setPadding(dp(4), dp(4), dp(4), dp(4));
        searchBox.addView(queryField, new LinearLayout.LayoutParams(0, -2, 1));

        Button clearBtn = new Button(this);
        clearBtn.setText("×");
        clearBtn.setTextSize(22);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setMinWidth(0);
        clearBtn.setPadding(0, 0, 0, 0);
        flat(clearBtn, true, false);
        clearBtn.setVisibility(queryField.getText().length() > 0 ? View.VISIBLE : View.GONE);
        clearBtn.setOnClickListener(v -> { queryField.setText(""); query = ""; queryField.requestFocus(); });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(dp(44), dp(48));
        clearLp.leftMargin = dp(6);
        clearBtn.setLayoutParams(clearLp);
        searchBox.addView(clearBtn);

        queryField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence c, int start, int before, int count) {
                clearBtn.setVisibility(c.length() > 0 ? View.VISIBLE : View.GONE);
            }
            @Override public void afterTextChanged(Editable e) { }
        });

        searchRow.addView(searchBox, new LinearLayout.LayoutParams(0, -2, 1));

        Button histBtn = new Button(this);
        histBtn.setText("🕒");
        histBtn.setTextSize(20);
        histBtn.setTypeface(null, Typeface.BOLD);
        histBtn.setMinWidth(0);
        histBtn.setPadding(0, 0, 0, 0);
        flat(histBtn, true, false);
        histBtn.setOnClickListener(v -> showRecentSearchesDialog());
        LinearLayout.LayoutParams histLp = new LinearLayout.LayoutParams(dp(44), dp(48));
        histLp.leftMargin = dp(6);
        histBtn.setLayoutParams(histLp);
        searchRow.addView(histBtn);

        Button go = new Button(this);
        go.setText("Hledat");
        go.setAllCaps(false);
        go.setTextSize(16);
        go.setTypeface(null, Typeface.BOLD);
        go.setMinWidth(0);
        go.setPadding(dp(12), 0, dp(12), 0);
        flat(go, true, true);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(-2, dp(48));
        goLp.leftMargin = dp(6);
        go.setLayoutParams(goLp);
        searchRow.addView(go);

        body.addView(searchRow, gap());

        // Compact Filter & Summary Bar: [ 🎛 Filtry · N ] [ Scrollable active badges ] [ X výsledků ]
        LinearLayout filterBar = rowLayout();
        filterBar.setGravity(Gravity.CENTER_VERTICAL);
        filterBar.setPadding(0, dp(6), 0, dp(6));

        int count = activeFilterCount();
        Button filterBtn = new Button(this);
        filterBtn.setText(count > 0 ? "🎛 Filtry · " + count : "🎛 Filtry");
        filterBtn.setAllCaps(false);
        filterBtn.setTextSize(14);
        filterBtn.setTypeface(null, Typeface.BOLD);
        filterBtn.setMinWidth(0);
        filterBtn.setPadding(dp(8), dp(4), dp(8), dp(4));
        flat(filterBtn, true, count > 0);
        filterBtn.setOnClickListener(v -> showFilterDialog());
        filterBar.addView(filterBtn);

        HorizontalScrollView badgeScroll = new HorizontalScrollView(this);
        if (Build.VERSION.SDK_INT >= 29) badgeScroll.setForceDarkAllowed(false);
        badgeScroll.setHorizontalScrollBarEnabled(false);
        badgeScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

        LinearLayout badgeRow = rowLayout();
        badgeRow.setGravity(Gravity.CENTER_VERTICAL);

        for (String fmt : formats) {
            TextView badge = new TextView(this);
            badge.setText(fmt);
            badge.setTextSize(13);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.BLACK);
            badge.setBackground(shape(Color.WHITE, 1));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.leftMargin = dp(6);
            badgeRow.addView(badge, bp);
        }
        for (String lang : langs) {
            TextView badge = new TextView(this);
            badge.setText(lang);
            badge.setTextSize(13);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.BLACK);
            badge.setBackground(shape(Color.WHITE, 1));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.leftMargin = dp(6);
            badgeRow.addView(badge, bp);
        }

        badgeScroll.addView(badgeRow);

        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(0, -2, 1);
        scrollLp.leftMargin = dp(4);
        scrollLp.rightMargin = dp(4);
        filterBar.addView(badgeScroll, scrollLp);

        TextView countLabel = new TextView(this);
        countLabel.setText(results.isEmpty() ? "" : results.size() + " výsledků");
        countLabel.setTextSize(13);
        countLabel.setTypeface(null, Typeface.BOLD);
        countLabel.setTextColor(Color.BLACK);
        filterBar.addView(countLabel);

        body.addView(filterBar);
        body.addView(divider());

        TextView info = text("", 15);
        body.addView(info);
        LinearLayout list = column();
        body.addView(list);

        Runnable start = () -> {
            hideKeyboard();
            query = queryField.getText().toString().trim();
            if (query.isEmpty()) { info.setText("Zadej název, autora nebo ISBN."); return; }
            searchScrollY = 0;
            loadList(false, 1, go, info, list);
        };
        go.setOnClickListener(v -> start.run());
        queryField.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH && go.isEnabled()) { start.run(); return true; }
            return false;
        });

        if (resultKey.equals(key(false))) {
            renderResults(false, go, info, list);
            final int y = searchScrollY;
            if (y > 0) scroll.post(() -> { if (scroll != null) scroll.scrollTo(0, y); });
        }
    }

    private Button addHalfButton(LinearLayout row, String labelText, Runnable action, boolean enabled, boolean rightGap) {
        Button b = new Button(this);
        b.setText(labelText);
        b.setAllCaps(false);
        b.setTextSize(14);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setMinWidth(0);
        b.setPadding(dp(6), dp(4), dp(6), dp(4));
        flat(b, true, false);
        b.setEnabled(enabled);
        if (!enabled) b.setAlpha(0.45f);
        b.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        if (rightGap) lp.rightMargin = dp(4);
        row.addView(b, lp);
        return b;
    }

    private String filterTitle(String title, Set<String> values) {
        return title + ": " + (values.isEmpty() ? "vše" : String.join(", ", values));
    }

    private void choose(String title, String[] labels, String[] values, LinkedHashSet<String> selected, boolean fromSearch) {
        LinkedHashSet<String> draft = new LinkedHashSet<>(selected);
        boolean[] checked = new boolean[values.length];
        for (int i = 0; i < values.length; i++) checked[i] = draft.contains(values[i]);
        new AlertDialog.Builder(this).setTitle(title).setMultiChoiceItems(labels, checked, (d, i, on) -> {
            if (on) draft.add(values[i]); else draft.remove(values[i]);
        }).setPositiveButton("Použít", (d, w) -> {
            selected.clear(); selected.addAll(draft);
            prefs.edit().putStringSet("languages", new HashSet<>(langs)).putStringSet("formats", new HashSet<>(formats)).apply();
            if (fromSearch) { searchScrollY = 0; search(); } else { discoverScrollY = 0; discover(); }
        }).setNeutralButton("Bez omezení", (d, w) -> {
            selected.clear();
            prefs.edit().putStringSet("languages", new HashSet<>(langs)).putStringSet("formats", new HashSet<>(formats)).apply();
            if (fromSearch) { searchScrollY = 0; search(); } else { discoverScrollY = 0; discover(); }
        }).setNegativeButton("Zrušit", null).show();
    }

    private void discover() {
        frame("discover", null);

        LinearLayout tabRow = rowLayout();
        nav(tabRow, "Populární", discoverTab == 0, true, () -> { if (discoverTab != 0) { discoverTab = 0; discoverScrollY = 0; discover(); } });
        nav(tabRow, "Doporučené", discoverTab == 1, true, () -> { if (discoverTab != 1) { discoverTab = 1; discoverScrollY = 0; discover(); } });
        nav(tabRow, "Kategorie", discoverTab == 2, false, () -> { if (discoverTab != 2) { discoverTab = 2; discoverScrollY = 0; discover(); } });
        body.addView(tabRow);

        if (discoverTab == 2) {
            button(body, "Kategorie: " + CATEGORIES[categoryIndex][0] + " ▼", true, () -> {
                String[] names = new String[CATEGORIES.length];
                for (int i = 0; i < CATEGORIES.length; i++) names[i] = CATEGORIES[i][0];
                new AlertDialog.Builder(this).setTitle("Vyber kategorii")
                        .setItems(names, (d, i) -> { categoryIndex = i; discoverScrollY = 0; discover(); })
                        .setNegativeButton("Zrušit", null).show();
            });
        }

        if (discoverTab == 0 || discoverTab == 2) {
            LinearLayout filterRow = rowLayout();
            addHalfButton(filterRow, filterTitle("Jazyky", langs), () -> choose("Jazyky", LANG_LABEL, LANG, langs, false), true, true);
            addHalfButton(filterRow, filterTitle("Formáty", formats), () -> choose("Formáty", FORMATS, FORMATS, formats, false), true, false);
            body.addView(filterRow, gap());
        } else {
            button(body, filterTitle("Preferované jazyky", langs), () -> choose("Jazyky", LANG_LABEL, LANG, langs, false));
        }

        TextView info = text("", 15);
        body.addView(info);
        LinearLayout list = column();
        body.addView(list);

        if (resultKey.equals(key(true))) {
            renderResults(true, null, info, list);
            final int y = discoverScrollY;
            if (y > 0) scroll.post(() -> { if (scroll != null) scroll.scrollTo(0, y); });
        } else {
            loadList(true, 1, null, info, list);
        }
    }

    private String key(boolean discover) {
        if (discover) {
            return "D:" + discoverTab + "|" + (discoverTab == 2 ? categoryIndex : 0) + "|" + langs + "|" + formats;
        }
        return "S:" + query.trim() + "|" + langs + "|" + formats + "|" + article + "|" + order;
    }

    private void loadList(boolean discover, int requested, Button go, TextView info, LinearLayout list) {
        String target = host, q = query.trim(), k = key(discover), sort = order;
        Api.Session s = session;
        boolean art = article;
        int dTab = discoverTab, catIdx = categoryIndex;
        Set<String> ls = new LinkedHashSet<>(langs), fs = new LinkedHashSet<>(formats);

        run(go, info, () -> {
            if (!discover) return Api.search(target, s, q, ls, fs, art, requested, sort);
            if (dTab == 0) return Api.popular(target, s, ls, fs, requested);
            if (dTab == 1) return Api.recommended(target, s, ls);
            return Api.categoryBooks(target, s, CATEGORIES[catIdx][1], ls, fs, requested);
        }, data -> {
            List<JSONObject> items = Api.books(data);
            if (!discover && requested == 1 && !items.isEmpty()) addRecentSearch(q);
            if (requested == 1 || !k.equals(resultKey)) results.clear();
            results.addAll(items);
            resultKey = k;
            page = requested;
            boolean popularFiltered = dTab == 0 && (!ls.isEmpty() || !fs.isEmpty());
            boolean supportsPaging = !discover || popularFiltered || dTab == 2;
            more = supportsPaging && !items.isEmpty() && Api.hasMore(data, page, items.size());
            renderResults(discover, go, info, list);
        });
    }

    private void renderResults(boolean discover, Button go, TextView info, LinearLayout list) {
        if (enrichJob != null) enrichJob.cancel(true);
        list.removeAllViews();
        if (results.isEmpty()) {
            list.addView(text("Žádné výsledky.", 16));
            return;
        }

        Map<String, LinearLayout> toEnrich = new HashMap<>();
        List<JSONObject> enrichOrder = new ArrayList<>();

        for (JSONObject b : results) {
            String id = Api.val(b, "id"), hash = Api.val(b, "hash");
            String ck = id + ":" + hash;
            JSONObject cached = !id.isEmpty() && !hash.isEmpty() ? detailCache.get(ck) : null;
            if (cached != null) mergeBookFields(b, cached);

            LinearLayout col = column();
            list.addView(row(b, col, () -> detail(b, discover)));

            if (discover && !id.isEmpty() && !hash.isEmpty() && needsEnrichment(b) && toEnrich.size() < 20) {
                toEnrich.put(ck, col);
                enrichOrder.add(b);
            }
        }

        if (!enrichOrder.isEmpty()) {
            enrichMissingMetadata(generation, enrichOrder, toEnrich);
        }

        if (more) {
            button(list, "Načíst další výsledky (strana " + (page + 1) + ")", true, () -> {
                if (!discover) {
                    if (go != null && !go.isEnabled()) return;
                    String draft = queryField == null ? query : queryField.getText().toString().trim();
                    if (!draft.equals(query.trim()) || !resultKey.equals(key(false))) {
                        info.setText("Filtry nebo dotaz se změnily. Spusť nové vyhledávání.");
                        return;
                    }
                }
                loadList(discover, page + 1, go, info, list);
            });
        }
    }

    private static boolean needsEnrichment(JSONObject b) {
        return cleanMeta(Api.val(b, "extension")).isEmpty()
                || cleanMeta(Api.val(b, "filesizeString")).isEmpty()
                || cleanMeta(Api.val(b, "year")).isEmpty();
    }

    private static void mergeBookFields(JSONObject target, JSONObject source) {
        for (String k : new String[]{"year", "publisher", "language", "extension", "filesizeString", "pages", "isbn", "description"}) {
            if (cleanMeta(Api.val(target, k)).isEmpty() && !cleanMeta(Api.val(source, k)).isEmpty()) {
                try { target.put(k, Api.val(source, k)); } catch (JSONException ignored) { }
            }
        }
    }

    private void enrichMissingMetadata(int token, List<JSONObject> items, Map<String, LinearLayout> cols) {
        final String targetHost = host;
        final Api.Session targetSession = session;
        if (targetHost.isEmpty() || targetSession == null) return;
        try {
            enrichJob = enricher.submit(() -> {
                for (JSONObject b : items) {
                    if (Thread.currentThread().isInterrupted() || token != generation) return;
                    String ck = Api.val(b, "id") + ":" + Api.val(b, "hash");
                    try {
                        JSONObject d = detailCache.get(ck);
                        if (d == null) {
                            Thread.sleep(200);
                            if (Thread.currentThread().isInterrupted() || token != generation) return;
                            d = Api.details(targetHost, targetSession, b);
                            detailCache.put(ck, d);
                        }
                        final JSONObject finalDetails = d;
                        runOnUiThread(() -> {
                            if (token != generation || isFinishing()) return;
                            mergeBookFields(b, finalDetails);
                            LinearLayout col = cols.get(ck);
                            if (col != null) populateRowDetails(col, b);
                        });
                    } catch (Api.Failure e) {
                        if (e.status == 429 || e.status == Api.BLOCKED || e.sessionExpired) return;
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        return;
                    } catch (Exception ignored) { }
                }
            });
        } catch (RejectedExecutionException ignored) { }
    }

    private static String cleanMeta(String v) {
        String s = v == null ? "" : v.trim();
        return s.isEmpty() || "0".equals(s) || "null".equalsIgnoreCase(s) ? "" : s;
    }

    private View row(JSONObject b, LinearLayout col, Runnable open) {
        LinearLayout r = rowLayout();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setPadding(dp(10), dp(10), dp(10), dp(10));
        flat(r, false, false);
        r.setClickable(true);
        r.setOnClickListener(v -> open.run());

        String extText = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        if (showCovers) {
            String coverUrl = Api.val(b, "cover");
            if (!coverUrl.isEmpty()) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
                iv.setBackground(shape(Color.WHITE, 1));
                iv.setPadding(dp(2), dp(2), dp(2), dp(2));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(86));
                p.rightMargin = dp(10);
                r.addView(iv, p);
                loadCover(iv, coverUrl, dp(58));
            } else {
                TextView ph = new TextView(this);
                ph.setText(extText.isEmpty() ? "KNIHA" : extText);
                ph.setTextSize(12);
                ph.setTypeface(null, Typeface.BOLD);
                ph.setTextColor(Color.BLACK);
                ph.setGravity(Gravity.CENTER);
                ph.setBackground(shape(Color.WHITE, 1));
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(58), dp(86));
                p.rightMargin = dp(10);
                r.addView(ph, p);
            }
        }

        populateRowDetails(col, b);
        r.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        TextView chevron = new TextView(this);
        chevron.setText(">");
        chevron.setTextSize(18);
        chevron.setTypeface(null, Typeface.BOLD);
        chevron.setTextColor(Color.DKGRAY);
        chevron.setPadding(dp(8), 0, 0, 0);
        r.addView(chevron);

        LinearLayout wrapper = column();
        wrapper.addView(r);
        wrapper.addView(divider());
        return wrapper;
    }

    private void populateRowDetails(LinearLayout col, JSONObject b) {
        col.removeAllViews();
        String titleText = cleanMeta(Api.val(b, "title"));
        TextView title = new TextView(this);
        title.setText(titleText.isEmpty() ? "Bez názvu" : titleText);
        title.setTextSize(16);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(Color.BLACK);
        col.addView(title);

        String authorText = cleanMeta(Api.val(b, "author"));
        if (!authorText.isEmpty()) {
            TextView author = new TextView(this);
            author.setText(authorText);
            author.setTextSize(14);
            author.setTextColor(Color.BLACK);
            author.setPadding(0, dp(2), 0, dp(2));
            col.addView(author);
        }

        String yearText = cleanMeta(Api.val(b, "year"));
        String publisherText = cleanMeta(Api.val(b, "publisher"));
        String langText = cleanMeta(Api.val(b, "language"));
        StringJoiner meta = new StringJoiner(" · ");
        if (!yearText.isEmpty()) meta.add(yearText);
        if (!publisherText.isEmpty()) meta.add(publisherText);
        if (!langText.isEmpty()) meta.add(langText.substring(0, 1).toUpperCase(Locale.ROOT) + langText.substring(1));
        if (meta.length() > 0) {
            TextView metaTv = new TextView(this);
            metaTv.setText(meta.toString());
            metaTv.setTextSize(13);
            metaTv.setTextColor(Color.BLACK);
            metaTv.setPadding(0, dp(1), 0, dp(2));
            col.addView(metaTv);
        }

        String extText = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        String sizeText = cleanMeta(Api.val(b, "filesizeString"));
        StringJoiner tech = new StringJoiner(" · ");
        if (!extText.isEmpty()) tech.add(extText);
        if (!sizeText.isEmpty()) tech.add(sizeText);
        if (tech.length() > 0) {
            TextView badge = new TextView(this);
            badge.setText(tech.toString());
            badge.setTextSize(12);
            badge.setTypeface(null, Typeface.BOLD);
            badge.setTextColor(Color.BLACK);
            badge.setBackground(shape(Color.WHITE, 1));
            badge.setPadding(dp(6), dp(2), dp(6), dp(2));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
            bp.topMargin = dp(3);
            col.addView(badge, bp);
        }
    }

    private void loadCover(ImageView iv, String url, int px) {
        if (url.isEmpty()) return;
        ColorMatrix gray = new ColorMatrix();
        gray.setSaturation(0);
        iv.setColorFilter(new ColorMatrixColorFilter(gray));
        final String key = url + "@" + px;
        iv.setTag(key);
        Bitmap hit = covers.get(key);
        if (hit != null) { iv.setImageBitmap(hit); return; }
        try {
            images.submit(() -> {
                try {
                    Bitmap bmp = Api.cover(url, px);
                    if (bmp == null) return;
                    covers.put(key, bmp);
                    runOnUiThread(() -> { if (!isFinishing() && key.equals(iv.getTag())) iv.setImageBitmap(bmp); });
                } catch (Exception ignored) { }
            });
        } catch (RejectedExecutionException ignored) { }
    }

    private void detail(JSONObject b, boolean fromDiscover) {
        detailFromDiscover = fromDiscover;
        frame("detail", "Detail knihy");

        LinearLayout actions = rowLayout();
        Button backBtn = new Button(this);
        backBtn.setText("← Zpět");
        backBtn.setAllCaps(false);
        backBtn.setTextSize(16);
        backBtn.setMinWidth(0);
        flat(backBtn, true, false);
        backBtn.setOnClickListener(v -> { if (fromDiscover) discover(); else search(); });
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(0, -2, 1);
        backLp.rightMargin = dp(4);
        actions.addView(backBtn, backLp);

        final JSONObject[] selected = {b};
        String ext = cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        Button dlBtn = new Button(this);
        dlBtn.setText(ext.isEmpty() ? "Stáhnout" : "Stáhnout (" + ext + ")");
        dlBtn.setAllCaps(false);
        dlBtn.setTextSize(16);
        dlBtn.setTypeface(null, Typeface.BOLD);
        dlBtn.setMinWidth(0);
        flat(dlBtn, true, true);
        dlBtn.setOnClickListener(v -> chooseDownloadDestination(selected[0]));
        actions.addView(dlBtn, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(actions);

        detailDownloadInfo = text(downloading ? "Stahuji soubor…" : downloadStatusText, 15);
        detailDownloadInfo.setTypeface(null, Typeface.BOLD);
        body.addView(detailDownloadInfo);

        LinearLayout fields = column();
        body.addView(fields);
        fill(fields, b);

        TextView info = text("", 15);
        body.addView(info);
        String target = host;
        Api.Session s = session;
        String ck = Api.val(b, "id") + ":" + Api.val(b, "hash");
        JSONObject cached = detailCache.get(ck);
        if (cached != null && !cleanMeta(Api.val(cached, "description")).isEmpty()) {
            mergeBookFields(b, cached);
            fill(fields, b);
            return;
        }

        run(null, info, () -> Api.details(target, s, b), d -> {
            try {
                for (String k : new String[]{"id", "hash", "title", "author", "extension"}) {
                    if (Api.val(d, k).isEmpty() && !Api.val(b, k).isEmpty()) d.put(k, Api.val(b, k));
                }
                detailCache.put(ck, d);
                selected[0] = d;
                String dExt = cleanMeta(Api.val(d, "extension")).toUpperCase(Locale.ROOT);
                if (!dExt.isEmpty()) dlBtn.setText("Stáhnout (" + dExt + ")");
            } catch (JSONException ignored) { selected[0] = b; }
            fill(fields, selected[0]);
        });
    }

    // --- Default Download Folder & Author Subfolders ---
    private Uri validDownloadTree() {
        if (downloadTreeUri.isEmpty()) return null;
        try {
            Uri uri = Uri.parse(downloadTreeUri);
            for (UriPermission p : getContentResolver().getPersistedUriPermissions()) {
                if (p.getUri().equals(uri) && p.isWritePermission()) return uri;
            }
        } catch (Exception ignored) { }
        downloadTreeUri = "";
        prefs.edit().remove("download_tree_uri").apply();
        return null;
    }

    private String readableTreeName(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            int colon = docId.indexOf(':');
            String path = colon >= 0 ? docId.substring(colon + 1) : docId;
            return path.isEmpty() ? "Kořenová složka" : path;
        } catch (Exception e) {
            return "Vybraná složka";
        }
    }

    private void chooseDownloadDestination(JSONObject book) {
        if (pendingDownload != null || downloading) {
            if (detailDownloadInfo != null) detailDownloadInfo.setText("Jedno stahování už probíhá.");
            else message("Jedno stahování už probíhá.");
            return;
        }
        if (session == null) { message("Nejprve se přihlas."); return; }
        if (!Api.val(book, "id").matches("[0-9]+") || !Api.val(book, "hash").matches("[A-Za-z0-9_-]+")) {
            message("Kniha nemá platné ID nebo hash."); return;
        }
        String ext = Api.val(book, "extension").trim().toLowerCase(Locale.ROOT);
        if (!ext.matches("[a-z0-9]{1,10}")) { message("U knihy chybí platný formát souboru."); return; }
        String name = FileNames.format(nameFormat, new FileNames.Parsed(Api.val(book, "title"), Api.val(book, "author"), "", ext));
        String mime = "epub".equals(ext) ? "application/epub+zip" : "pdf".equals(ext) ? "application/pdf" : "application/octet-stream";

        PendingDownload job = new PendingDownload(host, session, book, ext, name, mime);
        Uri treeUri = validDownloadTree();
        if (treeUri != null) {
            executeDownload(job, null, treeUri);
            return;
        }

        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name);
        pendingDownload = job;
        try { startActivityForResult(picker, SAVE_BOOK); }
        catch (android.content.ActivityNotFoundException e) {
            pendingDownload = null;
            message("Systémový dialog pro uložení není dostupný.");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == PICK_DOWNLOAD_DIR) {
            if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
            Uri treeUri = data.getData();
            try {
                int flags = data.getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                if (flags == 0) flags = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
                getContentResolver().takePersistableUriPermission(treeUri, flags);
                downloadTreeUri = treeUri.toString();
                prefs.edit().putString("download_tree_uri", downloadTreeUri).apply();
                if ("settings".equals(screen)) settings();
            } catch (Exception e) {
                message("Nepodařilo se získat trvalé oprávnění ke složce.");
            }
            return;
        }

        if (requestCode != SAVE_BOOK) return;
        PendingDownload job = pendingDownload;
        pendingDownload = null;
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (!"content".equals(uri.getScheme())) { message("Neplatný cíl uložení."); return; }
        executeDownload(job, uri, null);
    }

    private void executeDownload(PendingDownload job, Uri pickerUri, Uri treeUri) {
        downloading = true;
        downloadStatusText = "Stahuji soubor…";
        if (detailDownloadInfo != null) detailDownloadInfo.setText(downloadStatusText);

        downloads.execute(() -> {
            File staged = null;
            Uri targetUri = pickerUri;
            boolean createdInTree = false;
            String result;
            try {
                if (job == null) throw new Api.Failure(0, "Požadavek vypršel. Otevři detail knihy a zkus to znovu.");
                staged = File.createTempFile("book-", ".part", getCacheDir());
                if (treeUri != null) {
                    targetUri = createTargetFileInTree(getContentResolver(), treeUri, job);
                    createdInTree = true;
                }
                if (targetUri == null) throw new Api.Failure(0, "Cílový soubor nebyl vytvořen.");
                try (OutputStream out = getContentResolver().openOutputStream(targetUri, "w")) {
                    if (out == null) throw new IOException("Nelze otevřít výstupní proud souboru.");
                    Api.downloadBook(job.host, job.session, job.book, job.extension, staged);
                    try (FileInputStream in = new FileInputStream(staged)) {
                        byte[] buf = new byte[65536];
                        int n;
                        while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    }
                }
                result = createdInTree
                        ? "Uloženo: " + job.fileName + (authorFolders ? " (složka autora)" : "")
                        : "Soubor byl úspěšně uložen.";
            } catch (Exception e) {
                boolean removed = false;
                if (targetUri != null) {
                    try { removed = DocumentsContract.deleteDocument(getContentResolver(), targetUri); } catch (Exception ignored) { }
                }
                result = (e instanceof Api.Failure ? e.getMessage() : "Soubor se nepodařilo stáhnout nebo uložit.") +
                        (targetUri != null && !removed ? " V cíli mohl zůstat prázdný nebo neúplný soubor." : "");
            } finally {
                if (staged != null) staged.delete();
            }

            final String feedback = result;
            runOnUiThread(() -> {
                downloading = false;
                downloadStatusText = feedback;
                refreshQuota();
                if (isFinishing() || isDestroyed()) return;
                if (detailDownloadInfo != null && "detail".equals(screen)) {
                    detailDownloadInfo.setText(feedback);
                } else {
                    message(feedback);
                }
            });
        });
    }

    private Uri createTargetFileInTree(ContentResolver cr, Uri treeUri, PendingDownload job) throws IOException {
        String parentDocId = DocumentsContract.getTreeDocumentId(treeUri);
        Uri parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId);

        if (authorFolders) {
            String dirName = sanitizeFolderName(firstAuthorName(Api.val(job.book, "author")));
            Uri childDir = findChildDirectory(cr, treeUri, parentDocId, dirName);
            if (childDir == null) {
                try {
                    childDir = DocumentsContract.createDocument(cr, parentUri, DocumentsContract.Document.MIME_TYPE_DIR, dirName);
                } catch (Exception e) {
                    throw new IOException("Nelze vytvořit složku autora: " + dirName, e);
                }
            }
            if (childDir != null) parentUri = childDir;
        }

        try {
            Uri created = DocumentsContract.createDocument(cr, parentUri, job.mime, job.fileName);
            if (created == null) throw new IOException("Nelze vytvořit cílový soubor.");
            return created;
        } catch (Exception e) {
            throw new IOException("Nelze vytvořit cílový soubor ve zvolené složce.", e);
        }
    }

    private Uri findChildDirectory(ContentResolver cr, Uri treeUri, String parentDocId, String dirName) {
        Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId);
        String[] proj = {
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
        };
        try (Cursor c = cr.query(childrenUri, proj, null, null, null)) {
            if (c == null) return null;
            while (c.moveToNext()) {
                String docId = c.getString(0);
                String name = c.getString(1);
                String mime = c.getString(2);
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mime) && name != null && name.equalsIgnoreCase(dirName)) {
                    return DocumentsContract.buildDocumentUriUsingTree(treeUri, docId);
                }
            }
        } catch (Exception ignored) { }
        return null;
    }

    private static String firstAuthorName(String rawAuthor) {
        List<String> list = FileNames.authors(rawAuthor);
        return list.isEmpty() ? "" : list.get(0);
    }

    private static String sanitizeFolderName(String name) {
        String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim();
        s = s.replaceAll("^[.\\s]+|[.\\s]+$", "");
        if (s.isEmpty()) return "Neznámý autor";
        return s.length() > 80 ? s.substring(0, 80).trim() : s;
    }

    private void fill(LinearLayout fields, JSONObject b) {
        fields.removeAllViews();
        if (showCovers && !Api.val(b, "cover").isEmpty()) {
            ImageView iv = new ImageView(this);
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
            iv.setBackground(shape(Color.WHITE, 2));
            iv.setPadding(dp(3), dp(3), dp(3), dp(3));
            LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(140), dp(210));
            cp.bottomMargin = dp(8);
            fields.addView(iv, cp);
            loadCover(iv, Api.val(b, "cover"), dp(140));
        }
        TextView title = text(cleanMeta(Api.val(b, "title")), 20);
        title.setTypeface(null, Typeface.BOLD);
        fields.addView(title);

        String[][] keys = {
                {"author", "Autor"}, {"year", "Rok"}, {"publisher", "Nakladatel"},
                {"language", "Jazyk"}, {"extension", "Formát"}, {"filesizeString", "Velikost"},
                {"pages", "Stran"}, {"isbn", "ISBN"}
        };
        for (String[] pair : keys) {
            String value = cleanMeta(Api.val(b, pair[0]));
            if (!value.isEmpty()) fields.addView(text(pair[1] + ": " + value, 16));
        }
        String desc = Api.val(b, "description");
        if (!desc.isEmpty()) {
            fields.addView(divider());
            TextView descTv = text(Html.fromHtml(desc, Html.FROM_HTML_MODE_COMPACT).toString().trim(), 16);
            descTv.setLineSpacing(dp(2), 1.15f);
            fields.addView(descTv);
        }
    }

    private void settings() {
        frame("settings", "Nastavení");

        sectionTitle("Server a dostupnost");
        LinearLayout g1 = settingsGroup();
        g1.addView(text("Změna serveru vyžaduje potvrzení a nové přihlášení.", 15));
        EditText server = field(g1, "např. z-library.sk", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        server.setText(host);
        server.setImeOptions(EditorInfo.IME_ACTION_DONE);

        TextView serverInfo = text("", 15);
        Runnable submitServer = () -> {
            hideKeyboard();
            String candidate;
            try { candidate = Api.origin(server.getText().toString()); }
            catch (Exception e) { serverInfo.setText("Zadej platnou HTTPS doménu bez cesty."); return; }
            confirm(candidate, serverInfo);
        };
        server.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_DONE) { submitServer.run(); return true; }
            return false;
        });

        button(g1, "Ověřit a nastavit adresu", true, submitServer);
        g1.addView(serverInfo);

        Button altBtn = button(g1, "Zkontrolovat server a najít alternativy", () -> {});
        altBtn.setOnClickListener(v -> check(true, altBtn));

        toggleRow(g1, "Automaticky kontrolovat dostupnost (každých 5 min)", autoCheck, on -> {
            autoCheck = on;
            prefs.edit().putBoolean("auto", on).apply();
            if (on && !host.isEmpty()) check(false, null);
        });
        body.addView(g1, gap());

        sectionTitle("Stahování a názvy souborů");
        LinearLayout g2 = settingsGroup();
        Uri validTree = validDownloadTree();
        g2.addView(text("Výchozí složka: " + (validTree != null ? readableTreeName(validTree) : "Nevybrána (dotaz při každém stažení)"), 15));

        LinearLayout dirRow = rowLayout();
        Button pickDir = new Button(this);
        pickDir.setText(validTree != null ? "Změnit složku" : "Vybrat výchozí složku");
        pickDir.setAllCaps(false);
        pickDir.setTextSize(15);
        pickDir.setMinWidth(0);
        flat(pickDir, true, false);
        pickDir.setOnClickListener(v -> {
            Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            try { startActivityForResult(intent, PICK_DOWNLOAD_DIR); }
            catch (android.content.ActivityNotFoundException e) { message("Systémový výběr složky není dostupný."); }
        });
        LinearLayout.LayoutParams pickLp = new LinearLayout.LayoutParams(0, -2, 1);
        if (validTree != null) pickLp.rightMargin = dp(4);
        dirRow.addView(pickDir, pickLp);

        if (validTree != null) {
            Button clearDir = new Button(this);
            clearDir.setText("Zrušit");
            clearDir.setAllCaps(false);
            clearDir.setTextSize(15);
            clearDir.setMinWidth(0);
            flat(clearDir, true, false);
            clearDir.setOnClickListener(v -> {
                try {
                    getContentResolver().releasePersistableUriPermission(validTree, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
                } catch (Exception ignored) { }
                downloadTreeUri = "";
                prefs.edit().remove("download_tree_uri").apply();
                settings();
            });
            dirRow.addView(clearDir, new LinearLayout.LayoutParams(-2, -2));
        }
        g2.addView(dirRow, gap());

        toggleRow(g2, "Třídit stažené knihy do složek podle autora", authorFolders, on -> {
            authorFolders = on;
            prefs.edit().putBoolean("author_folders", on).apply();
        });

        g2.addView(text("Formát názvu souboru ({title}, {author}, {authors}, {author_first}, {author_last}, {sources}):", 15));
        EditText fmt = field(g2, "{author_last}, {author_first} - {title}", InputType.TYPE_CLASS_TEXT);
        fmt.setText(nameFormat);
        TextView preview = text("", 14);
        preview.setBackground(shape(Color.WHITE, 1));
        preview.setPadding(dp(8), dp(6), dp(8), dp(6));
        g2.addView(preview, gap());
        Runnable refresh = () -> preview.setText("Vzor: " + FileNames.SAMPLE + "\n→ " + FileNames.reformat(FileNames.SAMPLE, nameFormat));
        fmt.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence c, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable e) {
                nameFormat = e.toString().trim().isEmpty() ? FileNames.DEFAULT : e.toString();
                prefs.edit().putString("namefmt", nameFormat).apply();
                refresh.run();
            }
        });
        refresh.run();

        button(g2, "Vybrat z předvoleb formátu", () -> {
            String[] names = new String[FileNames.PRESETS.length];
            for (int i = 0; i < names.length; i++) names[i] = FileNames.PRESETS[i][0];
            new AlertDialog.Builder(this).setTitle("Formát názvu souboru")
                    .setItems(names, (d, i) -> fmt.setText(FileNames.PRESETS[i][1]))
                    .setNegativeButton("Zrušit", null).show();
        });
        body.addView(g2, gap());

        sectionTitle("Zobrazení a cache");
        LinearLayout g3 = settingsGroup();
        toggleRow(g3, "Zobrazovat obálky (šedotón)", showCovers, on -> {
            showCovers = on;
            prefs.edit().putBoolean("covers", on).apply();
            results.clear();
            resultKey = "";
        });

        TextView cacheInfo = text("Velikost cache obálek: " + (covers.size() / 1024) + " KB", 15);
        g3.addView(cacheInfo);
        button(g3, "Vymazat cache obálek a detailů", () -> {
            covers.evictAll();
            detailCache.evictAll();
            cacheInfo.setText("Cache obálek a detailů byla vymazána (0 KB).");
        });
        body.addView(g3, gap());

        sectionTitle("Účet a aplikace");
        LinearLayout g4 = settingsGroup();
        g4.addView(text(session == null ? "Nejsi přihlášený." : "Přihlášená relace ID: " + session.id + (quotaText.isEmpty() ? "" : "\n" + quotaText), 15));
        button(g4, session == null ? "Přihlásit se" : "Odhlásit se a smazat relaci", session == null, () -> {
            if (session == null) login(); else logout();
        });
        button(g4, "O aplikaci", this::about);
        body.addView(g4, gap());
    }

    private void about() {
        frame("about", "O aplikaci");
        String ver = "0.1.0";
        try {
            PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            if (pi.versionName != null) ver = pi.versionName;
        } catch (Exception ignored) { }

        button(body, "← Zpět do Nastavení", this::settings);

        sectionTitle("ZCatalog");
        label("Verze: " + ver + "\nMinimální Android: 8.0 (API 26)\nOptimalizováno pro e-ink displeje (čistý kontrast, bez animací).");

        sectionTitle("Aktuální stav");
        Uri validTree = validDownloadTree();
        label("Server: " + (host.isEmpty() ? "Nenastaven" : host)
                + "\nStav API: " + health
                + (quotaText.isEmpty() ? "" : "\n" + quotaText)
                + "\nCache obálek: " + (covers.size() / 1024) + " KB"
                + "\nVýchozí složka: " + (validTree != null ? readableTreeName(validTree) : "Dotaz při uložení"));

        sectionTitle("Soukromí a zabezpečení");
        label("• Heslo se neukládá; klíč relace je šifrován pomocí AES-256-GCM v Android Keystore."
                + "\n• Komunikace probíhá výhradně přes HTTPS bez sledování přesměrování na cizí domény."
                + "\n• Aplikace neobsahuje žádné reklamy ani telemetrii a blokuje snímání obrazovky (FLAG_SECURE).");

        sectionTitle("Licence a zdroje");
        label("Licence: GNU Affero General Public License v3.0 (AGPL-3.0)."
                + "\nSíťová vrstva a seznam zrcadel vycházejí z open-source pluginu ZlibraryKO/zlibrary.koplugin pro KOReader.");
    }

    private void confirm(String candidate, TextView serverInfo) {
        new AlertDialog.Builder(this).setTitle("Použít tento server?")
                .setMessage(candidate + "\n\nPokračuj jen tehdy, pokud doméně důvěřuješ.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton("Ověřit a použít", (d, w) -> run(null, serverInfo, () -> Api.healthy(candidate), ok -> {
                    if (!ok) { serverInfo.setText("Adresa neodpověděla očekávaným stavem API."); return; }
                    if (!candidate.equals(host)) {
                        try { vault.clear(); }
                        catch (Exception e) { serverInfo.setText("Starou relaci se nepodařilo odstranit. Server nebyl změněn."); return; }
                        if (healthJob != null) healthJob.cancel(true);
                        healthGeneration++;
                        host = candidate;
                        session = null;
                        quotaText = "";
                        results.clear();
                        detailCache.evictAll();
                        resultKey = "";
                        searchScrollY = 0;
                        discoverScrollY = 0;
                        prefs.edit().putString("host", host).apply();
                    }
                    health = "API odpovídá";
                    if (session == null) login(); else settings();
                })).show();
    }

    private void check(boolean alternatives, Button trigger) {
        if (!alternatives && healthJob != null && !healthJob.isDone()) return;
        final String target = host;
        final int gen = ++healthGeneration;
        if (trigger != null) trigger.setEnabled(false);
        health = "Ověřuji…";
        setHealthLabel();

        healthJob = probes.submit(() -> {
            try {
                if (target.isEmpty()) throw new Exception();
                boolean ok = Api.healthy(target);
                runOnUiThread(() -> {
                    if (gen != healthGeneration || isFinishing()) return;
                    if (trigger != null) trigger.setEnabled(true);
                    health = ok ? "API odpovídá" : "Server neodpovídá";
                    setHealthLabel();
                });
            } catch (Exception e) {
                if (alternatives) {
                    findAlternatives(gen, trigger);
                } else {
                    runOnUiThread(() -> {
                        if (gen != healthGeneration || isFinishing()) return;
                        if (trigger != null) trigger.setEnabled(true);
                        health = "Spojení selhalo";
                        setHealthLabel();
                    });
                }
            }
        });
    }

    private void findAlternatives(int gen, Button trigger) {
        health = "Hledám alternativy…";
        setHealthLabel();
        probes.submit(() -> {
            Set<String> candidates = new LinkedHashSet<>();
            Api.loadCachedDomains(this, candidates);
            try {
                JSONObject dir = Api.upstreamDirectory();
                Api.candidates(dir, candidates);
            } catch (Exception ignored) { }
            try {
                if (!host.isEmpty()) {
                    JSONObject single = Api.directory(host);
                    Api.candidates(single, candidates);
                }
            } catch (Exception ignored) { }

            List<String> list = new ArrayList<>(candidates);
            Collections.shuffle(list);
            String working = "";
            for (String c : list) {
                if (gen != healthGeneration || Thread.currentThread().isInterrupted()) return;
                try {
                    if (Api.healthy(c)) { working = c; break; }
                } catch (Exception ignored) { }
            }

            final String found = working;
            runOnUiThread(() -> {
                if (gen != healthGeneration || isFinishing()) return;
                if (trigger != null) trigger.setEnabled(true);
                if (!found.isEmpty()) {
                    host = found;
                    prefs.edit().putString("host", host).apply();
                    Api.saveCachedDomains(MainActivity.this, candidates);
                    health = "API odpovídá (nalezeno zrcadlo)";
                    setHealthLabel();
                    message("Nalezeno funkční zrcadlo: " + host);
                    if (session == null) login(); else search();
                } else {
                    health = "Žádné zrcadlo neodpovídá";
                    setHealthLabel();
                    message("Nepodařilo se najít žádné funkční zrcadlo.");
                }
            });
        });
    }
}
