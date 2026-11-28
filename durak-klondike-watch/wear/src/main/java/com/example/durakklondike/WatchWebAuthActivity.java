package com.example.durakklondike;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;

import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;

/**
 * Встроенный адаптированный WebView на экране часов (450x450 px)
 * для входа/регистрации на https://durak.rstgames.com/play/ без участия телефона.
 */
public class WatchWebAuthActivity extends Activity {
    private WebView webView;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String initialUrl = "";
    private String initialCookies = "";
    private boolean completed = false;

    private final Runnable pollAuthRunnable = new Runnable() {
        @Override
        public void run() {
            if (!completed && webView != null) {
                checkAuthState(webView.getUrl());
                handler.postDelayed(this, 1000);
            }
        }
    };

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        DpiHelper dpi = new DpiHelper(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        int padH = (int) (dpi.isRound ? dpi.screenW * 0.11f : dpi.dp(6f));
        int padTop = (int) (dpi.isRound ? dpi.screenH * 0.13f : dpi.dp(6f));
        int padBot = (int) (dpi.isRound ? dpi.screenH * 0.16f : dpi.dp(36f));

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        ws.setSupportZoom(true);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);
        ws.setTextZoom(90);
        String ua = ws.getUserAgentString();
        if (ua != null) {
            ws.setUserAgentString(ua.replace("; wv", "").replace("Version/4.0 ", ""));
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        initialUrl = AppConfig.getSiteUrl(this);
        initialCookies = cm.getCookie(initialUrl);
        if (initialCookies == null) initialCookies = "";

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                view.evaluateJavascript(
                        "(function(){" +
                        "var m=document.querySelector('meta[name=viewport]');" +
                        "if(!m){m=document.createElement('meta');m.name='viewport';document.head.appendChild(m);}" +
                        "m.content='width=device-width,initial-scale=1.0,maximum-scale=2.0';" +
                        "})();", null);
                checkAuthState(url);
            }
        });

        FrameLayout.LayoutParams wvLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT);
        wvLp.setMargins(padH, padTop, padH, padBot);
        root.addView(webView, wvLp);

        Button exitBtn = new Button(this);
        exitBtn.setText("Выход");
        exitBtn.setTextColor(Color.WHITE);
        exitBtn.setBackgroundColor(0xFFB71C1C);
        exitBtn.setTextSize(12f);
        exitBtn.setPadding((int) dpi.dp(14f), (int) dpi.dp(4f), (int) dpi.dp(14f), (int) dpi.dp(4f));
        exitBtn.setOnClickListener(v -> finish());

        FrameLayout.LayoutParams btnLp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                (int) dpi.dp(34f),
                Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        btnLp.bottomMargin = (int) dpi.dp(8f);
        root.addView(exitBtn, btnLp);

        setContentView(root);
        webView.loadUrl(initialUrl);
        handler.postDelayed(pollAuthRunnable, 1200);
    }

    private void checkAuthState(final String currentUrl) {
        if (completed || currentUrl == null || webView == null) return;
        final String cookies = CookieManager.getInstance().getCookie(currentUrl);
        final String safeCookies = cookies == null ? "" : cookies;

        webView.evaluateJavascript(
                "(function(){try{return JSON.stringify(window.localStorage);}catch(e){return '{}';}})()",
                lsRaw -> {
                    if (completed) return;
                    String lsJson = unescapeJsString(lsRaw);
                    String extractedToken = extractTokenFromStorage(lsJson);

                    boolean onGameDomain = currentUrl.contains("durak.rstgames.com")
                            || currentUrl.startsWith(initialUrl);
                    boolean hasAuthCookie = onGameDomain && containsAuthKey(safeCookies)
                            && !safeCookies.equals(initialCookies);
                    boolean hasStorageToken = onGameDomain && !extractedToken.isEmpty();
                    boolean urlMovedToGame = isAuthenticatedUrl(initialUrl, currentUrl)
                            && (!safeCookies.isEmpty() || lsJson.length() > 4);

                    if (hasAuthCookie || hasStorageToken || urlMovedToGame) {
                        completed = true;
                        handler.removeCallbacks(pollAuthRunnable);
                        try {
                            JSONObject out = new JSONObject();
                            out.put("cookies", safeCookies);
                            out.put("localStorage", lsJson);
                            out.put("token", extractedToken);
                            out.put("url", currentUrl);
                            SessionStore.saveFromJson(WatchWebAuthActivity.this, out.toString());
                        } catch (Exception ignored) {
                        }
                        startActivity(new Intent(WatchWebAuthActivity.this, DurakGameActivity.class));
                        finish();
                    }
                });
    }

    static String unescapeJsString(String raw) {
        if (raw == null || raw.equals("null")) return "{}";
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
            raw = raw.substring(1, raw.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        return raw;
    }

    static boolean containsAuthKey(String s) {
        if (s == null) return false;
        String low = s.toLowerCase(Locale.ROOT);
        return low.contains("token") || low.contains("session") || low.contains("sid=")
                || low.contains("auth") || low.contains("jwt") || low.contains("phpsessid")
                || low.contains("remember") || low.contains("uid=");
    }

    static String extractTokenFromStorage(String lsJson) {
        try {
            JSONObject obj = new JSONObject(lsJson);
            Iterator<String> keys = obj.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                String low = k.toLowerCase(Locale.ROOT);
                if (low.contains("token") || low.contains("auth") || low.contains("jwt")
                        || low.contains("session") || low.contains("user") || low.contains("uid")) {
                    String val = obj.optString(k, "");
                    if (!val.isEmpty() && !"null".equals(val) && !"undefined".equals(val) && !"{}".equals(val)) {
                        return val;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    static boolean isAuthenticatedUrl(String initUrl, String curUrl) {
        if (curUrl == null) return false;
        String low = curUrl.toLowerCase(Locale.ROOT);
        if (low.contains("/login") || low.contains("/signin") || low.contains("/register") || low.contains("/signup")) {
            return false;
        }
        return !curUrl.equals(initUrl) && (low.contains("/game") || low.contains("/lobby")
                || low.contains("/play") || low.contains("/room") || low.contains("/profile")
                || low.contains("/table"));
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(pollAuthRunnable);
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) {
        return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e);
    }
}
