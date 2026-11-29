package com.example.durakklondike;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.net.wifi.WifiManager;
import android.os.Bundle;
import android.os.PowerManager;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import org.json.JSONObject;

/**
 * Онлайн-игра «Дурак»: настоящий сайт https://durak.rstgames.com/play/ в WebView
 * с сохранённой сессией (работает без телефона). Выход только кнопкой «Выход».
 * Блокировки: FLAG_KEEP_SCREEN_ON, WifiLock, WakeLock, Назад и свайп отключены.
 */
public class DurakGameActivity extends Activity {
    private WebView webView;
    private View menuPanel;
    private WifiManager.WifiLock wifiLock;
    private PowerManager.WakeLock wakeLock;
    private boolean lsInjected = false;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        initLocks();

        DpiHelper dpi = new DpiHelper(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);

        final String url = AppConfig.getSiteUrl(this);
        try {
            if (sameHost(url, SessionStore.getSavedUrl(this)))
                SessionStore.applyCookiesToWebView(url, SessionStore.getCookies(this));
            webView = new WebView(this);
        } catch (Throwable t) {
            android.widget.TextView tv = new android.widget.TextView(this);
            tv.setText("На часах нет WebView:\n" + t);
            tv.setTextColor(Color.WHITE);
            tv.setGravity(Gravity.CENTER);
            tv.setPadding(40, 40, 40, 40);
            tv.setOnClickListener(v -> finish());
            setContentView(tv);
            return;
        }
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setMediaPlaybackRequiresUserGesture(false);
        ws.setLoadWithOverviewMode(true);
        ws.setUseWideViewPort(true);
        CookieManager.getInstance().setAcceptCookie(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(webView, true);
        webView.setOverScrollMode(View.OVER_SCROLL_NEVER);
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String u) {
                super.onPageFinished(view, u);
                if (!lsInjected) {
                    lsInjected = true;
                    if (injectLocalStorage(view)) view.reload();
                }
            }
        });
        root.addView(webView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        // Меню выхода
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER);
        panel.setBackgroundColor(0xEE000000);
        panel.setVisibility(View.GONE);
        panel.addView(menuButton("Продолжить", v -> panel.setVisibility(View.GONE)), btnLp(dpi));
        panel.addView(menuButton("В меню", v -> finish()), btnLp(dpi));
        panel.addView(menuButton("Выйти из аккаунта", v -> {
            SessionStore.clear(DurakGameActivity.this);
            try {
                CookieManager.getInstance().removeAllCookies(null);
                android.webkit.WebStorage.getInstance().deleteAllData();
                CookieManager.getInstance().flush();
            } catch (Throwable ignored) { }
            finish();
        }), btnLp(dpi));
        menuPanel = panel;
        root.addView(panel, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        Button fab = menuButton("≡", v -> menuPanel.setVisibility(View.VISIBLE));
        int s = (int) dpi.dp(36f);
        FrameLayout.LayoutParams flp = new FrameLayout.LayoutParams(s, s, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        flp.bottomMargin = (int) (dpi.screenH * 0.04f);
        root.addView(fab, flp);

        setContentView(root);
        webView.loadUrl(url);
    }

    private Button menuButton(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundColor(0xFF37474F);
        b.setOnClickListener(l);
        return b;
    }

    private LinearLayout.LayoutParams btnLp(DpiHelper dpi) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                (int) (dpi.screenW * 0.6f), (int) dpi.dp(40f));
        lp.topMargin = (int) dpi.dp(6f);
        return lp;
    }

    /** @return true, если в localStorage что-то записано и нужна перезагрузка */
    private static boolean sameHost(String a, String b) {
        try {
            String ha = android.net.Uri.parse(a).getHost(), hb = android.net.Uri.parse(b).getHost();
            return ha != null && ha.equals(hb);
        } catch (Throwable t) { return false; }
    }

    private boolean injectLocalStorage(WebView view) {
        try {
            if (!sameHost(AppConfig.getSiteUrl(this), SessionStore.getSavedUrl(this))) return false;
            String ls = SessionStore.getLocalStorageJson(this);
            String token = SessionStore.getToken(this);
            boolean any = false;
            StringBuilder js = new StringBuilder("(function(){try{");
            JSONObject d = new JSONObject(ls == null || ls.isEmpty() ? "{}" : ls);
            java.util.Iterator<String> it = d.keys();
            while (it.hasNext()) {
                String k = it.next();
                js.append("localStorage.setItem(").append(JSONObject.quote(k)).append(",")
                  .append(JSONObject.quote(d.optString(k))).append(");");
                any = true;
            }
            if (token != null && !token.isEmpty()) {
                js.append("localStorage.setItem('token',").append(JSONObject.quote(token)).append(");");
                any = true;
            }
            js.append("}catch(e){}})();");
            if (any) view.evaluateJavascript(js.toString(), null);
            return any;
        } catch (Exception e) {
            return false;
        }
    }

    private void initLocks() {
        WifiManager wm = (WifiManager) getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        if (wm != null) {
            wifiLock = wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "DurakWatch:WifiLock");
            wifiLock.setReferenceCounted(false);
        }
        PowerManager pm = (PowerManager) getSystemService(Context.POWER_SERVICE);
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DurakWatch:WakeLock");
            wakeLock.setReferenceCounted(false);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (webView == null) return;
        webView.onResume();
        if (wifiLock != null && !wifiLock.isHeld()) wifiLock.acquire();
        if (wakeLock != null && !wakeLock.isHeld()) wakeLock.acquire(60 * 60 * 1000L);
    }

    @Override protected void onPause() {
        if (webView != null) {
            CookieManager.getInstance().flush();
            webView.onPause();
        }
        if (wifiLock != null && wifiLock.isHeld()) wifiLock.release();
        if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (webView != null) { webView.destroy(); webView = null; }
        super.onDestroy();
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) {
        return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e);
    }
    @Override public boolean onKeyUp(int k, KeyEvent e) {
        return k == KeyEvent.KEYCODE_BACK || super.onKeyUp(k, e);
    }
}
