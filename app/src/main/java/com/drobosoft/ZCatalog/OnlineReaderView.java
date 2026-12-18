package com.drobosoft.ZCatalog;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.CookieManager;
import android.webkit.SslErrorHandler;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class OnlineReaderView {
    private static final String HC_JS_ON =
            "(function(){"
            + "var css='html,body,main,article,section,p,span,li,h1,h2,h3,h4,h5,h6,td,th{background-color:#FFFFFF !important;color:#000000 !important;text-shadow:none !important;box-shadow:none !important;}'"
            + "+'a{color:#000000 !important;text-decoration:underline !important;}'"
            + "+'img,canvas,svg{filter:grayscale(100%) contrast(1.55) !important;}'"
            + "+'*{transition:none !important;animation:none !important;}';"
            + "function apply(doc){if(!doc||!doc.head)return;var s=doc.getElementById('zcatalog-eink-hc');"
            + "if(!s){s=doc.createElement('style');s.id='zcatalog-eink-hc';doc.head.appendChild(s);}s.textContent=css;}"
            + "apply(document);"
            + "try{var frames=document.querySelectorAll('iframe');for(var i=0;i<frames.length;i++){try{apply(frames[i].contentDocument);}catch(e){}}}catch(e){}"
            + "})();";

    private static final String HC_JS_OFF =
            "(function(){"
            + "function remove(doc){if(!doc)return;var s=doc.getElementById('zcatalog-eink-hc');if(s)s.remove();}"
            + "remove(document);"
            + "try{var frames=document.querySelectorAll('iframe');for(var i=0;i<frames.length;i++){try{remove(frames[i].contentDocument);}catch(e){}}}catch(e){}"
            + "})();";

    private final LinearLayout root;
    private final WebView webView;
    private final Map<String, String> headers;
    private final List<String> logs = new ArrayList<>();
    private boolean highContrast;
    private String currentUrl;

    @SuppressLint("SetJavaScriptEnabled")
    OnlineReaderView(MainActivity activity, String url, String mirrorHost, Api.Session session, Runnable onBack, Runnable onOpenExternal) {
        this.currentUrl = url;
        this.highContrast = activity.prefs.getBoolean("reader_high_contrast", true);
        this.headers = buildHeaders(session);
        log("INIT url=" + url);
        log("MIRROR=" + mirrorHost + " session=" + (session != null ? "yes" : "no"));

        root = UiKit.column(activity);
        if (Build.VERSION.SDK_INT >= 29) root.setForceDarkAllowed(false);
        root.setLayoutParams(new LinearLayout.LayoutParams(-1, -1));
        root.setBackgroundColor(Color.WHITE);

        LinearLayout topBar = UiKit.row(activity);
        topBar.setGravity(Gravity.CENTER_VERTICAL);
        topBar.setBackgroundColor(Color.WHITE);
        topBar.setPadding(UiKit.dp(activity, 8), UiKit.dp(activity, 6), UiKit.dp(activity, 8), UiKit.dp(activity, 6));

        Button backBtn = new Button(activity);
        backBtn.setText("← Zpět");
        backBtn.setAllCaps(false);
        backBtn.setTextSize(13);
        backBtn.setTypeface(null, Typeface.BOLD);
        backBtn.setMinWidth(0);
        backBtn.setPadding(UiKit.dp(activity, 10), UiKit.dp(activity, 4), UiKit.dp(activity, 10), UiKit.dp(activity, 4));
        UiKit.styleInteractive(activity, backBtn, true, false, 1.5f, 6);
        backBtn.setMinimumHeight(UiKit.dp(activity, 38));
        backBtn.setOnClickListener(v -> onBack.run());
        topBar.addView(backBtn);

        TextView progressLabel = new TextView(activity);
        progressLabel.setText("Načítám…");
        progressLabel.setTextSize(12);
        progressLabel.setTextColor(UiKit.SECONDARY_TEXT);
        progressLabel.setGravity(Gravity.CENTER);
        progressLabel.setPadding(UiKit.dp(activity, 4), 0, UiKit.dp(activity, 4), 0);
        topBar.addView(progressLabel, new LinearLayout.LayoutParams(0, -2, 1));

        Button logBtn = new Button(activity);
        logBtn.setText("LOG");
        logBtn.setAllCaps(false);
        logBtn.setTextSize(12);
        logBtn.setTypeface(null, Typeface.BOLD);
        logBtn.setMinWidth(0);
        logBtn.setPadding(UiKit.dp(activity, 8), UiKit.dp(activity, 4), UiKit.dp(activity, 8), UiKit.dp(activity, 4));
        UiKit.styleInteractive(activity, logBtn, true, false, 1f, 6);
        logBtn.setMinimumHeight(UiKit.dp(activity, 38));
        logBtn.setOnClickListener(v -> showLogs(activity));
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(-2, -2);
        logLp.rightMargin = UiKit.dp(activity, 6);
        topBar.addView(logBtn, logLp);

        Button contrastBtn = new Button(activity);
        contrastBtn.setAllCaps(false);
        contrastBtn.setTextSize(12);
        contrastBtn.setTypeface(null, Typeface.BOLD);
        contrastBtn.setMinWidth(0);
        contrastBtn.setPadding(UiKit.dp(activity, 8), UiKit.dp(activity, 4), UiKit.dp(activity, 8), UiKit.dp(activity, 4));
        contrastBtn.setMinimumHeight(UiKit.dp(activity, 38));
        Runnable paintContrast = () -> {
            contrastBtn.setText(highContrast ? "HC: ZAP" : "HC: VYP");
            UiKit.styleInteractive(activity, contrastBtn, true, highContrast, 1.5f, 6);
            contrastBtn.setMinimumHeight(UiKit.dp(activity, 38));
        };
        paintContrast.run();
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(-2, -2);
        cLp.rightMargin = UiKit.dp(activity, 6);
        topBar.addView(contrastBtn, cLp);

        Button extBtn = new Button(activity);
        extBtn.setText("Web");
        extBtn.setAllCaps(false);
        extBtn.setTextSize(12);
        extBtn.setTypeface(null, Typeface.BOLD);
        extBtn.setMinWidth(0);
        extBtn.setPadding(UiKit.dp(activity, 8), UiKit.dp(activity, 4), UiKit.dp(activity, 8), UiKit.dp(activity, 4));
        UiKit.styleInteractive(activity, extBtn, true, false, 1f, 6);
        extBtn.setMinimumHeight(UiKit.dp(activity, 38));
        extBtn.setOnClickListener(v -> onOpenExternal.run());
        topBar.addView(extBtn);

        root.addView(topBar);
        root.addView(UiKit.fullDivider(activity));

        webView = new WebView(activity);
        if (Build.VERSION.SDK_INT >= 29) webView.setForceDarkAllowed(false);
        webView.setBackgroundColor(Color.WHITE);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);

        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        ws.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);
        log("UA=" + ws.getUserAgentString());

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);
        if (session != null) {
            if (mirrorHost != null && !mirrorHost.isEmpty()) {
                cm.setCookie(mirrorHost, "remix_userId=" + session.id + "; Path=/");
                cm.setCookie(mirrorHost, "remix_userid=" + session.id + "; Path=/");
                cm.setCookie(mirrorHost, "remix_userkey=" + session.key + "; Path=/");
            }
            Uri parsed = Uri.parse(url);
            if (parsed.getHost() != null) {
                String origin = "https://" + parsed.getHost();
                cm.setCookie(origin, "remix_userId=" + session.id + "; Path=/");
                cm.setCookie(origin, "remix_userid=" + session.id + "; Path=/");
                cm.setCookie(origin, "remix_userkey=" + session.key + "; Path=/");
            }
            cm.flush();
        }

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int newProgress) {
                progressLabel.setText(newProgress < 100 ? "Načítám " + newProgress + " %" : "");
            }

            @Override public boolean onConsoleMessage(ConsoleMessage cm) {
                log("JS [" + cm.messageLevel() + "] " + cm.message() + " (" + cm.sourceId() + ":" + cm.lineNumber() + ")");
                return true;
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageStarted(WebView view, String startedUrl, android.graphics.Bitmap favicon) {
                log("START " + startedUrl);
                super.onPageStarted(view, startedUrl, favicon);
            }

            @Override public void doUpdateVisitedHistory(WebView view, String loadedUrl, boolean isReload) {
                if (loadedUrl != null) currentUrl = loadedUrl;
                super.doUpdateVisitedHistory(view, loadedUrl, isReload);
            }

            @Override public void onPageFinished(WebView view, String loadedUrl) {
                currentUrl = loadedUrl;
                progressLabel.setText("");
                log("FINISH " + loadedUrl);
                applyContrast();
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                log("NET_ERR " + error.getErrorCode() + " " + error.getDescription() + " -> " + request.getUrl());
                super.onReceivedError(view, request, error);
            }

            @Override public void onReceivedHttpError(WebView view, WebResourceRequest request, WebResourceResponse errorResponse) {
                log("HTTP_ERR " + errorResponse.getStatusCode() + " " + errorResponse.getReasonPhrase() + " -> " + request.getUrl());
                super.onReceivedHttpError(view, request, errorResponse);
            }

            @Override public void onReceivedSslError(WebView view, SslErrorHandler handler, SslError error) {
                log("SSL_ERR " + error.getPrimaryError() + " -> " + error.getUrl());
                super.onReceivedSslError(view, handler, error);
            }
        });

        contrastBtn.setOnClickListener(v -> {
            highContrast = !highContrast;
            activity.prefs.edit().putBoolean("reader_high_contrast", highContrast).apply();
            paintContrast.run();
            applyContrast();
        });

        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1.0f));
        webView.loadUrl(url, headers);
    }

    private void log(String entry) {
        if (logs.size() >= 120) logs.remove(0);
        logs.add(entry);
    }

    private void showLogs(MainActivity activity) {
        StringBuilder sb = new StringBuilder();
        for (String line : logs) sb.append(line).append('\n');
        String text = sb.length() == 0 ? "(žádné záznamy)" : sb.toString();
        new AlertDialog.Builder(activity)
                .setTitle("Reader debug log")
                .setMessage(text)
                .setPositiveButton("Kopírovat", (d, w) -> {
                    ClipboardManager cb = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cb != null) {
                        cb.setPrimaryClip(ClipData.newPlainText("ZCatalog Reader Log", text));
                        activity.message("Log zkopírován do schránky.");
                    }
                })
                .setNegativeButton("Zavřít", null)
                .show();
    }

    private static Map<String, String> buildHeaders(Api.Session session) {
        Map<String, String> h = new LinkedHashMap<>();
        if (session != null) {
            h.put("remix-userid", session.id);
            h.put("remix-userkey", session.key);
            h.put("Cookie", "remix_userId=" + session.id + "; remix_userid=" + session.id + "; remix_userkey=" + session.key);
        }
        h.put("Authorization", "aMaaSIA86Uq8mOzt");
        h.put("source", "android");
        h.put("ANDROID-APP-LANGUAGE", "en");
        h.put("ANDROID-APP-VERSION", "1.11.4");
        h.put("appversion", "1.11.4");
        h.put("ANDROID-OS-VERSION", Build.VERSION.RELEASE != null ? Build.VERSION.RELEASE : "11");
        h.put("ANDROID-MOBILE-VERSION", Build.MODEL != null ? Build.MODEL : "Android");
        return h;
    }

    View getView() {
        return root;
    }

    String getCurrentUrl() {
        return currentUrl;
    }

    private void applyContrast() {
        webView.evaluateJavascript(highContrast ? HC_JS_ON : HC_JS_OFF, null);
    }

    void handleVolumeKey(int direction) {
        String key = direction > 0 ? "ArrowRight" : "ArrowLeft";
        int keyCode = direction > 0 ? 39 : 37;
        String js = "(function(){"
                + "var v=document.querySelector('#viewer');"
                + "if(v){v.scrollTop+=" + (direction * 500) + ";}"
                + "var e=new KeyboardEvent('keydown',{key:'" + key + "',code:'" + key + "',keyCode:" + keyCode + ",which:" + keyCode + ",bubbles:true});"
                + "document.dispatchEvent(e);"
                + "})();";
        webView.evaluateJavascript(js, null);
        int step = Math.max(120, (int) (webView.getHeight() * 0.85f));
        webView.scrollBy(0, direction * step);
    }

    void destroy() {
        webView.stopLoading();
        webView.setWebViewClient(new WebViewClient());
        webView.setWebChromeClient(null);
        webView.destroy();
    }
}
