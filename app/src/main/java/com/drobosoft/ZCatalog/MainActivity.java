package com.drobosoft.ZCatalog;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.text.Editable;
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
import java.io.OutputStream;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import javax.net.ssl.SSLException;

public final class MainActivity extends Activity {
    private static final String TAG = "ZLibMain";
    private static final int SAVE_BOOK = 4712;
    static final int PICK_DOWNLOAD_DIR = 4713;

    private static final String[] LANG = {"czech", "slovak", "english", "german", "french", "spanish", "italian", "polish", "ukrainian", "russian", "chinese", "japanese"};
    private static final String[] LANG_LABEL = {"Čeština", "Slovenština", "Angličtina", "Němčina", "Francouzština", "Španělština", "Italština", "Polština", "Ukrajinština", "Ruština", "Čínština", "Japonština"};
    private static final String[] FORMATS = {"EPUB", "PDF", "MOBI", "AZW", "AZW3", "FB2", "DJV", "DJVU", "TXT", "RTF", "CBZ", "LIT"};
    private static final String[] ORDER_LABELS = {"Nejlepší shoda", "Popularita", "Nejnověji přidané", "Název (A–Z)", "Název (Z–A)", "Rok (od nejnovějšího)", "Rok (od nejstaršího)"};
    private static final String[] ORDER_VALUES = {"", "popular", "date", "title", "title_desc", "year_desc", "year_asc"};

    private final ExecutorService downloads = Executors.newSingleThreadExecutor();
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final ExecutorService probes = Executors.newFixedThreadPool(5);
    private final ExecutorService images = Executors.newFixedThreadPool(3);
    private final ExecutorService enricher = Executors.newSingleThreadExecutor();

    final LruCache<String, Bitmap> covers = new LruCache<String, Bitmap>(24 * 1024 * 1024) {
        @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
    };
    final LruCache<String, JSONObject> detailCache = new LruCache<>(200);

    private static final class DownloadedBook {
        final Uri uri;
        final String mime;
        DownloadedBook(Uri uri, String mime) { this.uri = uri; this.mime = mime; }
    }
    private final Map<String, DownloadedBook> downloadedBooks = new HashMap<>();

    private final Handler timer = new Handler(Looper.getMainLooper());
    private final Runnable periodic = new Runnable() {
        @Override public void run() {
            if (!host.isEmpty() && autoCheck) checkServer(false, null);
            timer.postDelayed(this, 300000);
        }
    };
    private final LinkedHashSet<String> langs = new LinkedHashSet<>(), formats = new LinkedHashSet<>();
    final ArrayList<JSONObject> results = new ArrayList<>();

    private PendingDownload pendingDownload;
    private boolean downloading, loadingMore;
    private String downloadStatusText = "", detailBookKey = "";
    private TextView detailDownloadInfo, loadMoreFooter, resultCountLabel;
    private Button detailDownloadBtn;
    private Runnable loadMoreTrigger;
    private View lastErrorAction;
    private OnlineReaderView readerView;
    private String activeReaderUrl = "";
    private JSONObject currentDetailBook;
    private String totalResultsLabel = "";

    private static final class PendingDownload {
        final String host, extension, fileName, mime, bookKey;
        final Api.Session session;
        final JSONObject book;
        PendingDownload(String host, Api.Session session, JSONObject book, String extension, String fileName, String mime, String bookKey) {
            this.host = host; this.session = session; this.book = book;
            this.extension = extension; this.fileName = fileName; this.mime = mime; this.bookKey = bookKey;
        }
    }

    SharedPreferences prefs;
    private Vault vault;
    Api.Session session;
    private LinearLayout root, body, historyDropdown;
    private ScrollView scroll;
    private TextView status;
    private EditText queryField;
    private Future<?> active, healthJob, enrichJob;
    private int generation, healthGeneration, page, homeTab;
    private int searchScrollY, homeScrollY;
    String host = "", screen = "", query = "", health = "Neověřeno", quotaText = "", resultKey = "", order = "";
    String downloadTreeUri = "";
    boolean autoCheck, remember, article, more, showCovers, authorFolders, inSearchResults;
    String nameFormat = FileNames.DEFAULT;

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
        if (readerView != null) { readerView.destroy(); readerView = null; activeReaderUrl = ""; }
        worker.shutdownNow(); probes.shutdownNow(); images.shutdownNow(); downloads.shutdownNow(); enricher.shutdownNow();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (screen.equals("reader")) {
            closeEmbeddedReader();
        } else if (screen.equals("about")) {
            settings();
        } else if (screen.equals("detail") && session != null) {
            search();
        } else if (screen.equals("search") && inSearchResults) {
            returnToHome();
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
        if (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            int dir = keyCode == KeyEvent.KEYCODE_VOLUME_DOWN ? 1 : -1;
            if (screen.equals("reader") && readerView != null) {
                readerView.handleVolumeKey(dir);
                return true;
            }
            if (scroll != null) {
                stepScroll(dir);
                return true;
            }
        }
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        if ((scroll != null || readerView != null) && (keyCode == KeyEvent.KEYCODE_VOLUME_DOWN || keyCode == KeyEvent.KEYCODE_VOLUME_UP)) return true;
        return super.onKeyUp(keyCode, event);
    }

    private void stepScroll(int direction) {
        if (scroll == null) return;
        int step = Math.max(UiKit.dp(this, 120), (int) (scroll.getHeight() * 0.85f));
        scroll.scrollBy(0, direction * step);
    }

    void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) {
            InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (imm != null) imm.hideSoftInputFromWindow(focus.getWindowToken(), 0);
        }
    }

    private void openLastReader() {
        if (session == null) {
            login();
            return;
        }
        if (readerView != null) {
            showExistingReader();
            return;
        }
        String lastUrl = prefs.getString("last_reader_url", "").trim();
        if (lastUrl.isEmpty()) {
            message("Zatím nebyla otevřena žádná kniha ve čtečce.");
            return;
        }
        openEmbeddedReader(lastUrl);
    }

    private void returnToHome() {
        inSearchResults = false;
        query = "";
        if (queryField != null) queryField.setText("");
        searchScrollY = 0;
        totalResultsLabel = "";
        search(false);
    }

    private void frame(String id, String headingText) {
        if (scroll != null && "search".equals(screen)) {
            if (inSearchResults) searchScrollY = scroll.getScrollY();
            else homeScrollY = scroll.getScrollY();
        }
        if (screen.equals("search") && queryField != null) query = queryField.getText().toString();
        generation++;
        if (active != null) active.cancel(true);
        if (enrichJob != null) enrichJob.cancel(true);
        screen = id;
        queryField = null;
        historyDropdown = null;
        detailDownloadInfo = null;
        detailDownloadBtn = null;
        detailBookKey = "";
        loadMoreFooter = null;
        loadMoreTrigger = null;
        resultCountLabel = null;
        loadingMore = false;
        lastErrorAction = null;

        root = UiKit.column(this);
        if (Build.VERSION.SDK_INT >= 29) root.setForceDarkAllowed(false);
        root.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
        root.setBackgroundColor(Color.WHITE);

        LinearLayout header = UiKit.column(this);
        header.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 6));
        header.setBackgroundColor(Color.WHITE);

        if (headingText != null && !headingText.isEmpty()) {
            TextView heading = new TextView(this);
            heading.setText(headingText.toUpperCase(Locale.ROOT));
            heading.setTextSize(15);
            heading.setTypeface(null, Typeface.BOLD);
            heading.setLetterSpacing(0.05f);
            heading.setTextColor(Color.BLACK);
            header.addView(heading);
        }

        status = new TextView(this);
        status.setTextSize(12);
        status.setTypeface(null, Typeface.BOLD);
        status.setTextColor(UiKit.SECONDARY_TEXT);
        status.setPadding(0, UiKit.dp(this, 2), 0, 0);
        status.setMaxLines(1);
        status.setEllipsize(TextUtils.TruncateAt.END);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        header.addView(status);
        setHealthLabel();

        root.addView(header);
        root.addView(UiKit.fullDivider(this));

        FrameLayout fl = new FrameLayout(this);
        if (Build.VERSION.SDK_INT >= 29) fl.setForceDarkAllowed(false);
        fl.setBackgroundColor(Color.WHITE);

        scroll = new ScrollView(this);
        if (Build.VERSION.SDK_INT >= 29) scroll.setForceDarkAllowed(false);
        scroll.setSmoothScrollingEnabled(false);
        scroll.setOverScrollMode(View.OVER_SCROLL_NEVER);
        scroll.setFillViewport(true);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.setOnScrollChangeListener((v, scrollX, scrollY, oldScrollX, oldScrollY) -> {
            if (!more || loadingMore || loadMoreTrigger == null) return;
            View child = scroll.getChildAt(0);
            if (child == null) return;
            int remaining = child.getBottom() - (scroll.getHeight() + scrollY);
            if (remaining <= UiKit.dp(this, 260)) {
                loadMoreTrigger.run();
            }
        });
        fl.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        body = UiKit.column(this);
        if (Build.VERSION.SDK_INT >= 29) body.setForceDarkAllowed(false);
        body.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 16));
        body.setBackgroundColor(Color.WHITE);
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));

        if ("search".equals(id)) {
            ImageView topBtn = new ImageView(this);
            topBtn.setImageResource(R.drawable.ic_arrow_up);
            topBtn.setColorFilter(Color.BLACK);
            topBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
            topBtn.setContentDescription("Nahoru");
            topBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10), UiKit.dp(this, 10));
            UiKit.styleInteractive(this, topBtn, false, false, 1.5f, 8);
            topBtn.setMinimumHeight(UiKit.dp(this, 42));
            topBtn.setOnClickListener(v -> scroll.scrollTo(0, 0));
            FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(UiKit.dp(this, 42), UiKit.dp(this, 42));
            btnLp.gravity = Gravity.BOTTOM | Gravity.END;
            btnLp.rightMargin = UiKit.dp(this, 14);
            btnLp.bottomMargin = UiKit.dp(this, 14);
            topBtn.setLayoutParams(btnLp);
            fl.addView(topBtn);
        }

        root.addView(fl, new LinearLayout.LayoutParams(-1, 0, 1.0f));

        root.addView(UiKit.fullDivider(this));
        root.addView(UiKit.bottomNavBar(
                this,
                id,
                () -> { if (session == null) login(); else search(); },
                this::openLastReader,
                this::settings
        ));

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

    void message(String s) { Toast.makeText(this, s, Toast.LENGTH_LONG).show(); }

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
        actionBtn.setTextSize(14);
        actionBtn.setTypeface(null, Typeface.BOLD);
        UiKit.flat(this, actionBtn, true, true);

        if (sessionExp) {
            actionBtn.setText("Znovu se přihlásit");
            actionBtn.setOnClickListener(v -> logout());
        } else {
            actionBtn.setText("Najít jiné zrcadlo");
            actionBtn.setOnClickListener(v -> {
                settings();
                checkServer(true, null);
            });
        }
        lastErrorAction = actionBtn;
        try {
            parent.addView(actionBtn, parent.indexOfChild(feedback) + 1, UiKit.gap(this));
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
                    loadingMore = false;
                    if (trigger != null) trigger.setEnabled(true);
                    if (feedback != null) feedback.setText("");
                    done.accept(value);
                });
            } catch (Exception e) {
                if (token == generation) Log.e(TAG, "Chyba při provádění úlohy: " + e.getMessage(), e);
                runOnUiThread(() -> {
                    if (token != generation || isFinishing()) return;
                    loadingMore = false;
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

    void login() {
        frame("login", "Přihlášení");
        LinearLayout card = UiKit.cardGroup(this);
        if (host.isEmpty()) {
            card.addView(UiKit.text(this, "Nejprve vyber a ověř doménu v Nastavení.", 15));
            UiKit.button(this, card, "Otevřít nastavení serveru", true, this::settings);
            body.addView(card, UiKit.gap(this));
            return;
        }
        if (session != null) {
            card.addView(UiKit.text(this, "Jsi přihlášený k serveru " + host + ".", 15));
            UiKit.button(this, card, "Přejít do knihovny", true, this::search);
            body.addView(card, UiKit.gap(this));
            return;
        }
        card.addView(UiKit.secondaryText(this, "Přihlašovací údaje se odešlou pouze na " + host + ".", 13));
        EditText email = UiKit.field(this, card, "E-mail", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        EditText password = UiKit.field(this, card, "Heslo", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        email.setSaveEnabled(false);
        password.setSaveEnabled(false);

        final boolean[] keepChecked = {remember};
        UiKit.toggleRow(this, card, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = UiKit.text(this, "", 14);
        card.addView(info);

        Button go = UiKit.button(this, card, "Přihlásit se", true, () -> {});
        go.setOnClickListener(v -> {
            hideKeyboard();
            String e = email.getText().toString().trim(), pw = password.getText().toString(), target = host;
            if (e.isEmpty() || pw.isEmpty()) { info.setText("Vyplň e-mail a heslo."); return; }
            boolean save = keepChecked[0];
            password.getText().clear();
            run(go, info, () -> Api.login(target, e, pw), s -> finishLogin(target, s, save));
        });
        UiKit.button(this, card, "Použít existující relaci (cookies)", false, this::importSession);
        body.addView(card, UiKit.gap(this));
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
        frame("import", "Import relace");
        final String target = host;
        LinearLayout card = UiKit.cardGroup(this);
        card.addView(UiKit.secondaryText(this, "Použij pouze hodnoty ze svého účtu pro doménu: " + target + "\nVlož jednotlivé hodnoty, nikoli celý řádek Cookie.", 13));
        EditText id = UiKit.field(this, card, "remix_userid", InputType.TYPE_CLASS_NUMBER);
        EditText key = UiKit.field(this, card, "remix_userkey", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        for (EditText input : new EditText[]{id, key}) {
            input.setSaveEnabled(false);
            input.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        }
        id.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(32)});
        key.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(512)});

        final boolean[] keepChecked = {remember};
        UiKit.toggleRow(this, card, "Zapamatovat šifrovanou relaci", remember, on -> keepChecked[0] = on);

        TextView info = UiKit.text(this, "", 14);
        card.addView(info);

        Button go = UiKit.button(this, card, "Ověřit a přihlásit se", true, () -> {});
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
        UiKit.button(this, card, "Zpět k přihlášení heslem", false, this::login);
        body.addView(card, UiKit.gap(this));
    }

    void logout() {
        try { vault.clear(); }
        catch (Exception e) { message("Uloženou relaci se nepodařilo odstranit. Vymaž data aplikace v Androidu."); return; }
        if (readerView != null) { readerView.destroy(); readerView = null; activeReaderUrl = ""; }
        session = null; quotaText = ""; results.clear(); totalResultsLabel = ""; resultKey = ""; query = ""; queryField = null;
        inSearchResults = false; searchScrollY = 0; homeScrollY = 0;
        setHealthLabel();
        login();
    }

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
        for (int i = 0; i < Math.min(12, items.size()); i++) arr.put(items.get(i));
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

    private void updateHistoryDropdown(String filterText, boolean show) {
        if (historyDropdown == null) return;
        if (!show) {
            historyDropdown.setVisibility(View.GONE);
            return;
        }
        List<String> all = loadRecentSearches();
        String needle = filterText == null ? "" : filterText.trim().toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String item : all) {
            if (needle.isEmpty() || item.toLowerCase(Locale.ROOT).contains(needle)) {
                matches.add(item);
                if (matches.size() >= 6) break;
            }
        }
        historyDropdown.removeAllViews();
        if (matches.isEmpty()) {
            historyDropdown.setVisibility(View.GONE);
            return;
        }
        for (int i = 0; i < matches.size(); i++) {
            final String item = matches.get(i);
            TextView row = new TextView(this);
            row.setText(item);
            row.setTextSize(14);
            row.setTextColor(Color.BLACK);
            row.setSingleLine(true);
            row.setEllipsize(TextUtils.TruncateAt.END);
            row.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 10), UiKit.dp(this, 12), UiKit.dp(this, 10));
            row.setClickable(true);
            row.setOnClickListener(v -> {
                historyDropdown.setVisibility(View.GONE);
                searchByQuery(item);
            });
            historyDropdown.addView(row, new LinearLayout.LayoutParams(-1, -2));
            if (i + 1 < matches.size()) {
                View line = new View(this);
                line.setBackgroundColor(Color.rgb(210, 210, 210));
                historyDropdown.addView(line, new LinearLayout.LayoutParams(-1, UiKit.dp(this, 1)));
            }
        }
        if (needle.isEmpty()) {
            View line = new View(this);
            line.setBackgroundColor(Color.BLACK);
            historyDropdown.addView(line, new LinearLayout.LayoutParams(-1, UiKit.dp(this, 1)));

            TextView clearAll = new TextView(this);
            clearAll.setText("Vymazat historii");
            clearAll.setTextSize(12);
            clearAll.setTypeface(null, Typeface.BOLD);
            clearAll.setTextColor(UiKit.SECONDARY_TEXT);
            clearAll.setGravity(Gravity.END);
            clearAll.setPadding(UiKit.dp(this, 12), UiKit.dp(this, 8), UiKit.dp(this, 12), UiKit.dp(this, 8));
            clearAll.setClickable(true);
            clearAll.setOnClickListener(v -> {
                saveRecentSearches(Collections.emptyList());
                historyDropdown.setVisibility(View.GONE);
            });
            historyDropdown.addView(clearAll, new LinearLayout.LayoutParams(-1, -2));
        }
        historyDropdown.setVisibility(View.VISIBLE);
    }

    private String orderTitle(String val) {
        for (int i = 0; i < ORDER_VALUES.length; i++) if (ORDER_VALUES[i].equals(val)) return ORDER_LABELS[i];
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

    private void addChipGrid(LinearLayout parent, String[] labels, String[] values, LinkedHashSet<String> draft, int cols) {
        for (int i = 0; i < values.length; i += cols) {
            LinearLayout row = UiKit.row(this);
            for (int j = 0; j < cols; j++) {
                int idx = i + j;
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                if (j + 1 < cols) lp.rightMargin = UiKit.dp(this, 6);
                if (idx >= values.length) {
                    row.addView(new View(this), lp);
                    continue;
                }
                final String val = values[idx];
                Button b = new Button(this);
                b.setText(labels[idx]);
                b.setAllCaps(false);
                b.setTextSize(12);
                b.setSingleLine(true);
                b.setEllipsize(TextUtils.TruncateAt.END);
                b.setTypeface(null, Typeface.BOLD);
                b.setMinWidth(0);
                b.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
                Runnable paint = () -> {
                    UiKit.styleInteractive(this, b, true, draft.contains(val), 1.5f, 6);
                    b.setMinimumHeight(UiKit.dp(this, 38));
                };
                paint.run();
                b.setOnClickListener(v -> {
                    if (draft.contains(val)) draft.remove(val); else draft.add(val);
                    paint.run();
                });
                row.addView(b, lp);
            }
            LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(-1, -2);
            rowLp.topMargin = UiKit.dp(this, 6);
            parent.addView(row, rowLp);
        }
    }

    private void showFilterDialog() {
        hideKeyboard();
        updateHistoryDropdown("", false);
        if (queryField != null) query = queryField.getText().toString();

        LinkedHashSet<String> draftLangs = new LinkedHashSet<>(langs);
        LinkedHashSet<String> draftFormats = new LinkedHashSet<>(formats);
        final boolean[] draftArticle = {article};
        final String[] draftOrder = {order};

        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(Color.WHITE);
        LinearLayout content = UiKit.column(this);
        content.setPadding(UiKit.dp(this, 16), UiKit.dp(this, 8), UiKit.dp(this, 16), UiKit.dp(this, 12));

        TextView orderLabel = UiKit.sectionTitle(this, "Řazení");
        ((LinearLayout.LayoutParams) orderLabel.getLayoutParams()).topMargin = UiKit.dp(this, 4);
        content.addView(orderLabel);

        Button orderBtn = UiKit.button(this, content, orderTitle(draftOrder[0]) + " ▾", false, () -> {});
        orderBtn.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Řazení výsledků")
                .setItems(ORDER_LABELS, (dialog, idx) -> {
                    draftOrder[0] = ORDER_VALUES[idx];
                    orderBtn.setText(orderTitle(draftOrder[0]) + " ▾");
                }).show());

        content.addView(UiKit.sectionTitle(this, "Typ obsahu"));
        UiKit.toggleRow(this, content, "Pouze vědecké články", draftArticle[0], on -> draftArticle[0] = on);

        content.addView(UiKit.sectionTitle(this, "Jazyky"));
        addChipGrid(content, LANG_LABEL, LANG, draftLangs, 2);

        content.addView(UiKit.sectionTitle(this, "Formáty"));
        addChipGrid(content, FORMATS, FORMATS, draftFormats, 3);

        sv.addView(content);

        new AlertDialog.Builder(this)
                .setTitle("Filtry vyhledávání")
                .setView(sv)
                .setPositiveButton("Použít", (d, w) -> {
                    langs.clear(); langs.addAll(draftLangs);
                    formats.clear(); formats.addAll(draftFormats);
                    article = draftArticle[0];
                    order = draftOrder[0];
                    prefs.edit().putStringSet("languages", new HashSet<>(langs))
                            .putStringSet("formats", new HashSet<>(formats)).apply();
                    searchScrollY = 0;
                    homeScrollY = 0;
                    resultKey = "";
                    search(inSearchResults && !query.trim().isEmpty());
                })
                .setNeutralButton("Vymazat filtry", (d, w) -> {
                    langs.clear();
                    formats.clear();
                    article = false;
                    order = "";
                    prefs.edit().putStringSet("languages", new HashSet<>())
                            .putStringSet("formats", new HashSet<>()).apply();
                    searchScrollY = 0;
                    homeScrollY = 0;
                    resultKey = "";
                    search(inSearchResults && !query.trim().isEmpty());
                })
                .setNegativeButton("Zrušit", null)
                .show();
    }

    private static String extractTotalLabel(JSONObject data) {
        if (data == null) return "";
        for (String key : new String[]{"exactBooksCount", "total", "total_count", "books_count"}) {
            if (!data.has(key) || data.isNull(key)) continue;
            String raw = String.valueOf(data.opt(key)).trim();
            if (!raw.isEmpty() && !"null".equalsIgnoreCase(raw) && !"-1".equals(raw)) {
                return raw;
            }
        }
        JSONObject p = data.optJSONObject("pagination");
        if (p != null) {
            long t = p.optLong("total_items", -1);
            if (t >= 0) {
                long pages = p.optLong("total_pages", -1);
                if (t == 500 && pages >= 10) return "500+";
                return String.valueOf(t);
            }
        }
        return "";
    }

    private String formatResultCount() {
        if (results.isEmpty()) return "";
        if (!totalResultsLabel.isEmpty()) return "Nalezeno: " + totalResultsLabel + " (" + results.size() + ")";
        return "Zobrazeno: " + results.size();
    }

    void searchByQuery(String q) {
        query = q == null ? "" : q.trim();
        if (queryField != null) queryField.setText(query);
        inSearchResults = !query.isEmpty();
        searchScrollY = 0;
        results.clear();
        totalResultsLabel = "";
        resultKey = "";
        search(inSearchResults);
    }

    void search() {
        search(false);
    }

    private void search(boolean autoRun) {
        frame("search", null);

        LinearLayout searchRow = UiKit.row(this);
        searchRow.setGravity(Gravity.CENTER_VERTICAL);

        LinearLayout searchBox = UiKit.row(this);
        searchBox.setGravity(Gravity.CENTER_VERTICAL);
        searchBox.setBackground(UiKit.shape(this, Color.WHITE, 1.5f, 8));
        searchBox.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 2), UiKit.dp(this, 4), UiKit.dp(this, 2));
        searchBox.setMinimumHeight(UiKit.dp(this, 46));

        queryField = new EditText(this);
        queryField.setHint("Hledat název, autora nebo ISBN…");
        queryField.setHintTextColor(UiKit.SECONDARY_TEXT);
        queryField.setTextColor(Color.BLACK);
        queryField.setTextSize(15);
        queryField.setSingleLine(true);
        queryField.setInputType(InputType.TYPE_CLASS_TEXT);
        queryField.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        queryField.setText(query);
        queryField.setBackground(null);
        queryField.setPadding(0, UiKit.dp(this, 4), UiKit.dp(this, 4), UiKit.dp(this, 4));
        searchBox.addView(queryField, new LinearLayout.LayoutParams(0, -2, 1));

        Button clearBtn = new Button(this);
        clearBtn.setText("×");
        clearBtn.setTextSize(18);
        clearBtn.setTypeface(null, Typeface.BOLD);
        clearBtn.setMinWidth(0);
        clearBtn.setPadding(0, 0, 0, 0);
        UiKit.styleInteractive(this, clearBtn, true, false, 1f, 6);
        clearBtn.setMinimumHeight(UiKit.dp(this, 34));
        clearBtn.setVisibility(queryField.getText().length() > 0 ? View.VISIBLE : View.GONE);
        clearBtn.setOnClickListener(v -> {
            queryField.setText("");
            query = "";
            queryField.requestFocus();
            updateHistoryDropdown("", true);
        });
        LinearLayout.LayoutParams clearLp = new LinearLayout.LayoutParams(UiKit.dp(this, 32), UiKit.dp(this, 34));
        clearLp.rightMargin = UiKit.dp(this, 4);
        searchBox.addView(clearBtn, clearLp);

        int count = activeFilterCount();
        ImageView filterIconBtn = new ImageView(this);
        filterIconBtn.setImageResource(R.drawable.ic_filter);
        filterIconBtn.setColorFilter(count > 0 ? Color.WHITE : Color.BLACK);
        filterIconBtn.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        filterIconBtn.setContentDescription("Filtry vyhledávání");
        filterIconBtn.setPadding(UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6), UiKit.dp(this, 6));
        UiKit.styleInteractive(this, filterIconBtn, true, count > 0, count > 0 ? 1.5f : 1f, 6);
        filterIconBtn.setMinimumHeight(UiKit.dp(this, 34));
        filterIconBtn.setOnClickListener(v -> showFilterDialog());
        searchBox.addView(filterIconBtn, new LinearLayout.LayoutParams(UiKit.dp(this, 34), UiKit.dp(this, 34)));

        queryField.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) updateHistoryDropdown(queryField.getText().toString(), true);
            else updateHistoryDropdown("", false);
        });
        queryField.setOnClickListener(v -> updateHistoryDropdown(queryField.getText().toString(), true));
        queryField.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence c, int start, int before, int count) {
                clearBtn.setVisibility(c.length() > 0 ? View.VISIBLE : View.GONE);
                if (queryField.hasFocus()) updateHistoryDropdown(c.toString(), true);
            }
            @Override public void afterTextChanged(Editable e) { }
        });

        searchRow.addView(searchBox, new LinearLayout.LayoutParams(0, -2, 1));

        Button go = new Button(this);
        go.setText("HLEDAT");
        go.setAllCaps(false);
        go.setTextSize(13);
        go.setTypeface(null, Typeface.BOLD);
        go.setMinWidth(0);
        go.setPadding(UiKit.dp(this, 10), 0, UiKit.dp(this, 10), 0);
        UiKit.flat(this, go, true, true);
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(-2, UiKit.dp(this, 46));
        goLp.leftMargin = UiKit.dp(this, 6);
        go.setLayoutParams(goLp);
        searchRow.addView(go);

        body.addView(searchRow);

        historyDropdown = UiKit.column(this);
        historyDropdown.setBackground(UiKit.shape(this, Color.WHITE, 1.5f, 8));
        historyDropdown.setVisibility(View.GONE);
        LinearLayout.LayoutParams dropLp = new LinearLayout.LayoutParams(-1, -2);
        dropLp.topMargin = UiKit.dp(this, 4);
        body.addView(historyDropdown, dropLp);

        if (inSearchResults) {
            LinearLayout metaBar = UiKit.row(this);
            metaBar.setGravity(Gravity.CENTER_VERTICAL);
            metaBar.setPadding(0, UiKit.dp(this, 8), 0, UiKit.dp(this, 2));

            Button backHomeBtn = new Button(this);
            backHomeBtn.setText("← Zpět");
            backHomeBtn.setAllCaps(false);
            backHomeBtn.setTextSize(12);
            backHomeBtn.setTypeface(null, Typeface.BOLD);
            backHomeBtn.setMinWidth(0);
            backHomeBtn.setPadding(UiKit.dp(this, 10), UiKit.dp(this, 4), UiKit.dp(this, 10), UiKit.dp(this, 4));
            UiKit.styleInteractive(this, backHomeBtn, true, false, 1.5f, 6);
            backHomeBtn.setMinimumHeight(UiKit.dp(this, 34));
            backHomeBtn.setOnClickListener(v -> returnToHome());
            LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(-2, UiKit.dp(this, 34));
            backLp.rightMargin = UiKit.dp(this, 8);
            metaBar.addView(backHomeBtn, backLp);

            HorizontalScrollView badgeScroll = new HorizontalScrollView(this);
            if (Build.VERSION.SDK_INT >= 29) badgeScroll.setForceDarkAllowed(false);
            badgeScroll.setHorizontalScrollBarEnabled(false);
            badgeScroll.setOverScrollMode(View.OVER_SCROLL_NEVER);

            LinearLayout badgeRow = UiKit.row(this);
            badgeRow.setGravity(Gravity.CENTER_VERTICAL);
            if (article) addMetaBadge(badgeRow, "Články");
            if (!order.isEmpty()) addMetaBadge(badgeRow, orderTitle(order));
            for (String fmt : formats) addMetaBadge(badgeRow, fmt);
            for (String lang : langs) addMetaBadge(badgeRow, lang);
            badgeScroll.addView(badgeRow);

            LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(0, -2, 1);
            scrollLp.rightMargin = UiKit.dp(this, 6);
            metaBar.addView(badgeScroll, scrollLp);

            resultCountLabel = new TextView(this);
            resultCountLabel.setText(formatResultCount());
            resultCountLabel.setTextSize(12);
            resultCountLabel.setTypeface(null, Typeface.BOLD);
            resultCountLabel.setTextColor(Color.BLACK);
            metaBar.addView(resultCountLabel);

            body.addView(metaBar);
            body.addView(UiKit.divider(this));
        } else {
            LinearLayout tabRow = UiKit.row(this);
            LinearLayout.LayoutParams tabLp = new LinearLayout.LayoutParams(-1, -2);
            tabLp.topMargin = UiKit.dp(this, 10);
            tabLp.bottomMargin = UiKit.dp(this, 6);
            UiKit.segmentButton(this, tabRow, "Doporučené", homeTab == 0, true, () -> {
                if (homeTab != 0) { homeTab = 0; homeScrollY = 0; search(false); }
            });
            UiKit.segmentButton(this, tabRow, "Populární", homeTab == 1, false, () -> {
                if (homeTab != 1) { homeTab = 1; homeScrollY = 0; search(false); }
            });
            body.addView(tabRow, tabLp);
        }

        TextView info = UiKit.text(this, "", 14);
        body.addView(info);
        LinearLayout list = UiKit.column(this);
        body.addView(list);

        loadMoreFooter = UiKit.secondaryText(this, "", 13);
        loadMoreFooter.setGravity(Gravity.CENTER);
        loadMoreFooter.setPadding(0, UiKit.dp(this, 10), 0, UiKit.dp(this, 10));
        body.addView(loadMoreFooter);

        Runnable start = () -> {
            hideKeyboard();
            updateHistoryDropdown("", false);
            String q = queryField.getText().toString().trim();
            if (q.isEmpty()) { info.setText("Zadej název, autora nebo ISBN."); return; }
            query = q;
            searchScrollY = 0;
            if (!inSearchResults) {
                inSearchResults = true;
                results.clear();
                totalResultsLabel = "";
                resultKey = "";
                search(true);
            } else {
                loadList(false, 1, go, info, list);
            }
        };
        go.setOnClickListener(v -> start.run());
        queryField.setOnEditorActionListener((v, action, event) -> {
            if (action == EditorInfo.IME_ACTION_SEARCH && go.isEnabled()) { start.run(); return true; }
            return false;
        });

        boolean isHome = !inSearchResults;
        if (autoRun && inSearchResults && !query.isEmpty()) {
            loadList(false, 1, go, info, list);
        } else if (resultKey.equals(key(isHome))) {
            renderResults(isHome, go, info, list, false, results);
            final int y = isHome ? homeScrollY : searchScrollY;
            if (y > 0) scroll.post(() -> { if (scroll != null) scroll.scrollTo(0, y); });
        } else if (isHome) {
            loadList(true, 1, null, info, list);
        }
    }

    private void addMetaBadge(LinearLayout row, String label) {
        TextView b = UiKit.badge(this, label);
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-2, -2);
        bp.rightMargin = UiKit.dp(this, 6);
        row.addView(b, bp);
    }

    private String key(boolean home) {
        if (home) {
            return "H:" + homeTab + "|" + langs + "|" + formats;
        }
        return "S:" + query.trim() + "|" + langs + "|" + formats + "|" + article + "|" + order;
    }

    private void loadList(boolean home, int requested, Button go, TextView info, LinearLayout list) {
        String target = host, q = query.trim(), k = key(home), sort = order;
        Api.Session s = session;
        boolean art = article;
        int hTab = homeTab;
        Set<String> ls = new LinkedHashSet<>(langs), fs = new LinkedHashSet<>(formats);
        boolean isAppend = requested > 1 && k.equals(resultKey);
        if (isAppend) {
            loadingMore = true;
            if (loadMoreFooter != null) loadMoreFooter.setText("Načítám další výsledky…");
        }

        run(isAppend ? null : go, isAppend ? loadMoreFooter : info, () -> {
            if (!home) return Api.search(target, s, q, ls, fs, art, requested, sort);
            if (hTab == 0) return Api.recommended(target, s, ls);
            return Api.popular(target, s, ls, fs, requested);
        }, data -> {
            List<JSONObject> items = Api.books(data);
            if (!home && requested == 1 && !items.isEmpty()) addRecentSearch(q);
            if (!isAppend) {
                results.clear();
                totalResultsLabel = home ? "" : extractTotalLabel(data);
            } else if (!home && totalResultsLabel.isEmpty()) {
                totalResultsLabel = extractTotalLabel(data);
            }
            results.addAll(items);
            resultKey = k;
            page = requested;
            boolean popularFiltered = hTab == 1 && (!ls.isEmpty() || !fs.isEmpty());
            boolean supportsPaging = !home || popularFiltered;
            more = supportsPaging && !items.isEmpty() && Api.hasMore(data, page, items.size());
            renderResults(home, go, info, list, isAppend, isAppend ? items : results);
        });
    }

    private void renderResults(boolean home, Button go, TextView info, LinearLayout list, boolean append, List<JSONObject> batch) {
        if (!append) {
            if (enrichJob != null) enrichJob.cancel(true);
            list.removeAllViews();
        }
        if (resultCountLabel != null) {
            resultCountLabel.setText(formatResultCount());
        }
        if (results.isEmpty()) {
            list.addView(UiKit.secondaryText(this, "Žádné výsledky.", 15));
            loadMoreTrigger = null;
            if (loadMoreFooter != null) loadMoreFooter.setText("");
            return;
        }

        if (home && showCovers) {
            int widthDp = Math.round(getResources().getDisplayMetrics().widthPixels / getResources().getDisplayMetrics().density) - 24;
            int cols = Math.max(3, Math.min(6, widthDp / 105));
            int gapPx = UiKit.dp(this, 6);
            int cellW = Math.max(UiKit.dp(this, 84), (getResources().getDisplayMetrics().widthPixels - UiKit.dp(this, 24) - gapPx * (cols - 1)) / cols);
            int cellH = Math.round(cellW * 1.48f);

            for (int i = 0; i < batch.size(); i += cols) {
                LinearLayout row = UiKit.row(this);
                for (int j = 0; j < cols; j++) {
                    int idx = i + j;
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
                    if (j + 1 < cols) lp.rightMargin = gapPx;
                    if (idx >= batch.size()) {
                        row.addView(new View(this), lp);
                        continue;
                    }
                    final JSONObject b = batch.get(idx);
                    row.addView(BookRenderer.bookGridCard(this, b, cellW, cellH, this::loadCover, () -> detail(b)), lp);
                }
                LinearLayout.LayoutParams rLp = new LinearLayout.LayoutParams(-1, -2);
                rLp.topMargin = gapPx;
                list.addView(row, rLp);
            }
        } else {
            Map<String, LinearLayout> toEnrich = new HashMap<>();
            List<JSONObject> enrichOrder = new ArrayList<>();

            for (JSONObject b : batch) {
                String id = Api.val(b, "id"), hash = Api.val(b, "hash");
                String ck = id + ":" + hash;
                JSONObject cached = !id.isEmpty() && !hash.isEmpty() ? detailCache.get(ck) : null;
                if (cached != null) BookRenderer.mergeBookFields(b, cached);

                LinearLayout col = UiKit.column(this);
                list.addView(BookRenderer.bookRow(this, b, col, showCovers, this::loadCover, () -> detail(b)));

                if (home && !id.isEmpty() && !hash.isEmpty() && BookRenderer.needsEnrichment(b) && toEnrich.size() < 20) {
                    toEnrich.put(ck, col);
                    enrichOrder.add(b);
                }
            }

            if (!enrichOrder.isEmpty()) {
                enrichMissingMetadata(generation, enrichOrder, toEnrich);
            }
        }

        if (more) {
            loadMoreTrigger = () -> {
                if (loadingMore) return;
                if (!home) {
                    if (go != null && !go.isEnabled()) return;
                    String draft = queryField == null ? query : queryField.getText().toString().trim();
                    if (!draft.equals(query.trim()) || !resultKey.equals(key(false))) return;
                }
                loadList(home, page + 1, go, info, list);
            };
            if (loadMoreFooter != null) loadMoreFooter.setText("");
        } else {
            loadMoreTrigger = null;
            if (loadMoreFooter != null) loadMoreFooter.setText(home ? "" : "Konec výsledků");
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
                            BookRenderer.mergeBookFields(b, finalDetails);
                            LinearLayout col = cols.get(ck);
                            if (col != null) BookRenderer.populateRowDetails(MainActivity.this, col, b);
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

    private void detail(JSONObject b) {
        currentDetailBook = b;
        frame("detail", "Detail knihy");
        final String ck = Api.val(b, "id") + ":" + Api.val(b, "hash");
        detailBookKey = ck;

        LinearLayout actions = UiKit.row(this);
        Button backBtn = new Button(this);
        backBtn.setText("← Zpět");
        backBtn.setAllCaps(false);
        backBtn.setTextSize(15);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setMinWidth(0);
        UiKit.flat(this, backBtn, true, false);
        backBtn.setOnClickListener(v -> search());
        LinearLayout.LayoutParams backLp = new LinearLayout.LayoutParams(0, -2, 1);
        backLp.rightMargin = UiKit.dp(this, 6);
        actions.addView(backBtn, backLp);

        final JSONObject[] selected = {b};
        String ext = BookRenderer.cleanMeta(Api.val(b, "extension")).toUpperCase(Locale.ROOT);
        Button dlBtn = new Button(this);
        dlBtn.setAllCaps(false);
        dlBtn.setTextSize(15);
        dlBtn.setTypeface(null, Typeface.BOLD);
        dlBtn.setMinWidth(0);
        UiKit.flat(this, dlBtn, true, true);
        detailDownloadBtn = dlBtn;

        DownloadedBook existing = downloadedBooks.get(ck);
        if (existing != null) {
            dlBtn.setText("Číst knihu");
            dlBtn.setOnClickListener(v -> openDownloadedBook(existing));
        } else {
            dlBtn.setText(ext.isEmpty() ? "Stáhnout" : "Stáhnout (" + ext + ")");
            dlBtn.setOnClickListener(v -> chooseDownloadDestination(selected[0], ck));
        }
        actions.addView(dlBtn, new LinearLayout.LayoutParams(0, -2, 1));
        body.addView(actions);

        Button onlineBtn = UiKit.button(this, body, "Číst online", false, () -> {});
        detailDownloadInfo = UiKit.text(this, downloading ? "Stahuji soubor…" : downloadStatusText, 14);
        detailDownloadInfo.setTypeface(null, Typeface.BOLD);
        body.addView(detailDownloadInfo);

        onlineBtn.setOnClickListener(v -> openOnlineReader(selected[0], onlineBtn, detailDownloadInfo));

        LinearLayout fields = UiKit.column(this);
        body.addView(fields);
        BookRenderer.MetaClickListener metaClick = this::searchByQuery;
        BookRenderer.fillDetail(this, fields, b, showCovers, this::loadCover, metaClick);

        TextView info = UiKit.text(this, "", 14);
        body.addView(info);
        String target = host;
        Api.Session s = session;
        JSONObject cached = detailCache.get(ck);
        if (cached != null && !BookRenderer.cleanMeta(Api.val(cached, "description")).isEmpty()) {
            BookRenderer.mergeBookFields(b, cached);
            selected[0] = b;
            currentDetailBook = b;
            BookRenderer.fillDetail(this, fields, b, showCovers, this::loadCover, metaClick);
            return;
        }

        run(null, info, () -> Api.details(target, s, b), d -> {
            try {
                for (String k : new String[]{"id", "hash", "title", "author", "extension"}) {
                    if (Api.val(d, k).isEmpty() && !Api.val(b, k).isEmpty()) d.put(k, Api.val(b, k));
                }
                detailCache.put(ck, d);
                selected[0] = d;
                currentDetailBook = d;
                if (!downloadedBooks.containsKey(ck)) {
                    String dExt = BookRenderer.cleanMeta(Api.val(d, "extension")).toUpperCase(Locale.ROOT);
                    if (!dExt.isEmpty()) dlBtn.setText("Stáhnout (" + dExt + ")");
                }
            } catch (JSONException ignored) { selected[0] = b; }
            BookRenderer.fillDetail(this, fields, selected[0], showCovers, this::loadCover, metaClick);
        });
    }

    private void openDownloadedBook(DownloadedBook db) {
        Intent view = new Intent(Intent.ACTION_VIEW);
        view.setDataAndType(db.uri, db.mime);
        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(view);
        } catch (ActivityNotFoundException e) {
            message("V zařízení není aplikace pro otevření tohoto formátu.");
        }
    }

    private static String extractReaderUrl(JSONObject obj) {
        if (obj == null) return "";
        for (String k : new String[]{"readOnlineUrl", "read_online_url", "readerLink", "reader_link", "url"}) {
            String v = BookRenderer.cleanMeta(Api.val(obj, k));
            if (!v.isEmpty() && (v.startsWith("http://") || v.startsWith("https://") || v.startsWith("/"))) return v;
        }
        JSONObject file = obj.optJSONObject("file");
        if (file != null) {
            String nested = extractReaderUrl(file);
            if (!nested.isEmpty()) return nested;
        }
        JSONObject resp = obj.optJSONObject("response");
        if (resp != null) {
            String nested = extractReaderUrl(resp);
            if (!nested.isEmpty()) return nested;
        }
        return "";
    }

    private void openOnlineReader(JSONObject book, Button trigger, TextView feedback) {
        if (session == null || host.isEmpty()) { message("Nejprve se přihlas."); return; }
        String direct = extractReaderUrl(book);
        if (!direct.isEmpty()) {
            openEmbeddedReader(direct);
            return;
        }
        String id = Api.val(book, "id"), hash = Api.val(book, "hash");
        if (!id.matches("[0-9]+") || !hash.matches("[A-Za-z0-9_-]+")) {
            message("Kniha nemá platné ID nebo hash pro online čtení.");
            return;
        }
        final String target = host;
        final Api.Session s = session;
        run(trigger, feedback, () -> {
            try {
                JSONObject r = Api.json(target, "/eapi/book/" + id + "/" + hash + "/read", null, s, true);
                String u = extractReaderUrl(r);
                if (!u.isEmpty()) return u;
            } catch (Exception ignored) { }
            JSONObject d = Api.details(target, s, book);
            String u = extractReaderUrl(d);
            if (!u.isEmpty()) return u;
            String href = BookRenderer.cleanMeta(Api.val(d, "href"));
            if (!href.isEmpty()) return Api.origin(target) + (href.startsWith("/") ? href : "/" + href);
            throw new Api.Failure(0, "Online čtečka není pro tuto knihu na tomto zrcadle dostupná.");
        }, this::openEmbeddedReader);
    }

    private void showExistingReader() {
        if (readerView == null) return;
        View rv = readerView.getView();
        if (rv.getParent() instanceof ViewGroup) {
            ((ViewGroup) rv.getParent()).removeView(rv);
        }
        scroll = null;
        screen = "reader";
        setContentView(rv);
    }

    private void openEmbeddedReader(String url) {
        String resolved = url.startsWith("/") ? Api.origin(host) + url : url;
        if (readerView != null && resolved.equals(activeReaderUrl)) {
            showExistingReader();
            return;
        }
        if (readerView != null) {
            readerView.destroy();
            readerView = null;
        }
        activeReaderUrl = resolved;
        scroll = null;
        screen = "reader";
        readerView = new OnlineReaderView(
                this,
                resolved,
                host,
                session,
                this::closeEmbeddedReader,
                () -> launchBrowserUrl(readerView != null ? readerView.getCurrentUrl() : resolved)
        );
        setContentView(readerView.getView());
    }

    private void closeEmbeddedReader() {
        if (currentDetailBook != null && session != null) {
            detail(currentDetailBook);
        } else if (session != null) {
            search();
        } else {
            login();
        }
    }

    private void launchBrowserUrl(String url) {
        String resolved = url.startsWith("/") ? Api.origin(host) + url : url;
        Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(resolved));
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            message("V zařízení není prohlížeč pro otevření online čtečky.");
        }
    }

    Uri validDownloadTree() {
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

    String readableTreeName(Uri treeUri) {
        try {
            String docId = DocumentsContract.getTreeDocumentId(treeUri);
            int colon = docId.indexOf(':');
            String path = colon >= 0 ? docId.substring(colon + 1) : docId;
            return path.isEmpty() ? "Kořenová složka" : path;
        } catch (Exception e) {
            return "Vybraná složka";
        }
    }

    private void chooseDownloadDestination(JSONObject book, String bookKey) {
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

        PendingDownload job = new PendingDownload(host, session, book, ext, name, mime, bookKey);
        Uri treeUri = validDownloadTree();
        if (treeUri != null) {
            executeDownload(job, null, treeUri);
            return;
        }

        Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType(mime).putExtra(Intent.EXTRA_TITLE, name);
        pendingDownload = job;
        try { startActivityForResult(picker, SAVE_BOOK); }
        catch (ActivityNotFoundException e) {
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
            boolean success = false;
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
                success = true;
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
            final boolean ok = success;
            final Uri savedUri = targetUri;
            runOnUiThread(() -> {
                downloading = false;
                downloadStatusText = feedback;
                refreshQuota();
                if (ok && job != null && savedUri != null) {
                    DownloadedBook db = new DownloadedBook(savedUri, job.mime);
                    downloadedBooks.put(job.bookKey, db);
                    if ("detail".equals(screen) && job.bookKey.equals(detailBookKey) && detailDownloadBtn != null) {
                        detailDownloadBtn.setText("Číst knihu");
                        detailDownloadBtn.setOnClickListener(v -> openDownloadedBook(db));
                    }
                }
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

    void settings() {
        frame("settings", "Nastavení");
        SettingsView.renderSettings(this, body);
    }

    void about() {
        frame("about", "O aplikaci");
        SettingsView.renderAbout(this, body);
    }

    void confirmServer(String candidate, TextView serverInfo) {
        new AlertDialog.Builder(this).setTitle("Použít tento server?")
                .setMessage(candidate + "\n\nPokračuj jen tehdy, pokud doméně důvěřuješ.")
                .setNegativeButton("Zrušit", null)
                .setPositiveButton("Ověřit a použít", (d, w) -> run(null, serverInfo, () -> Api.healthy(candidate), ok -> {
                    if (!ok) { serverInfo.setText("Adresa neodpověděla očekávaným stavem API."); return; }
                    if (!candidate.equals(host)) {
                        try { vault.clear(); }
                        catch (Exception e) { serverInfo.setText("Starou relaci se nepodařilo odstranit. Server nebyl změněn."); return; }
                        if (healthJob != null) healthJob.cancel(true);
                        if (readerView != null) { readerView.destroy(); readerView = null; activeReaderUrl = ""; }
                        healthGeneration++;
                        host = candidate;
                        session = null;
                        quotaText = "";
                        results.clear();
                        totalResultsLabel = "";
                        detailCache.evictAll();
                        resultKey = "";
                        inSearchResults = false;
                        searchScrollY = 0;
                        homeScrollY = 0;
                        prefs.edit().putString("host", host).apply();
                    }
                    health = "API odpovídá";
                    if (session == null) login(); else settings();
                })).show();
    }

    void checkServer(boolean alternatives, Button trigger) {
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
