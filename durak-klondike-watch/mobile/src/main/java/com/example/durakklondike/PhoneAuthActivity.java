package com.example.durakklondike;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.google.android.gms.tasks.Tasks;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.PutDataMapRequest;
import com.google.android.gms.wearable.PutDataRequest;
import com.google.android.gms.wearable.Wearable;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Лёгкий компаньон для телефона:
 * 1. Автоматически открывается по сигналу RemoteActivityHelper с часов.
 * 2. Загружает страницу входа/регистрации https://durak.rstgames.com/play/ во встроенном WebView.
 * 3. Отслеживает завершение входа или регистрации (URL, CookieManager, localStorage).
 * 4. Отправляет сессию на часы по Bluetooth (MessageClient + DataClient) и сам закрывается (finish()).
 */
public class PhoneAuthActivity extends Activity {
    private WebView webView;
    private TextView statusBanner;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String initialUrl = "";
    private String initialCookies = "";
    private boolean sessionSent = false;
    private Button sendButton;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);

        statusBanner = new TextView(this);
        statusBanner.setBackgroundColor(0xFF0D47A1);
        statusBanner.setTextColor(Color.WHITE);
        statusBanner.setTextSize(14f);
        statusBanner.setGravity(Gravity.CENTER);
        statusBanner.setPadding(24, 20, 24, 20);
        statusBanner.setText("1) Войдите в Дурак Онлайн ниже\n2) Нажмите «Я вошёл — отправить на часы»");
        root.addView(statusBanner, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        webView = new WebView(this);
        WebSettings ws = webView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);
        ws.setUseWideViewPort(true);
        ws.setLoadWithOverviewMode(true);
        String ua = ws.getUserAgentString();
        if (ua != null) {
            ws.setUserAgentString(ua.replace("; wv", "").replace("Version/4.0 ", ""));
        }

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(webView, true);

        webView.setWebChromeClient(new WebChromeClient());
        webView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                CookieManager.getInstance().flush();
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        sendButton = new Button(this);
        sendButton.setText("Я вошёл — отправить на часы");
        sendButton.setAllCaps(false);
        sendButton.setTextSize(16f);
        sendButton.setOnClickListener(v -> collectAndSend());
        root.addView(sendButton, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);

        loadAuthPage(AppConfig.getSiteUrl(this));
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        sessionSent = false;
        loadAuthPage(AppConfig.getSiteUrl(this));
    }

    private void loadAuthPage(String url) {
        initialUrl = url;
        webView.loadUrl(url);
    }

    /** Забирает cookies и localStorage и отправляет на часы. Закрывается только при успехе. */
    private void collectAndSend() {
        if (sessionSent || webView == null) return;
        final String currentUrl = webView.getUrl() == null ? initialUrl : webView.getUrl();
        CookieManager.getInstance().flush();
        final String cookies = CookieManager.getInstance().getCookie(currentUrl);
        final String safeCookies = cookies == null ? "" : cookies;
        sendButton.setEnabled(false);
        statusBanner.setBackgroundColor(0xFF0D47A1);
        statusBanner.setText("Читаем данные входа…");
        webView.evaluateJavascript(
                "(function(){try{return JSON.stringify(window.localStorage);}catch(e){return '{}';}})()",
                rawLs -> {
                    String lsJson = unescapeJs(rawLs);
                    sendSessionToWatchAndClose(safeCookies, lsJson, extractToken(lsJson), currentUrl);
                });
    }

    private void sendSessionToWatchAndClose(String cookies, String lsJson, String token, String finalUrl) {
        statusBanner.setText("Отправка сессии на часы…");

        new Thread(() -> {
            String error = null;
            try {
                JSONObject payload = new JSONObject();
                payload.put("cookies", cookies);
                payload.put("localStorage", lsJson);
                payload.put("token", token);
                payload.put("url", finalUrl);
                payload.put("timestamp", System.currentTimeMillis());

                String jsonStr = payload.toString();
                byte[] bytes = jsonStr.getBytes(StandardCharsets.UTF_8);

                List<Node> nodes = Tasks.await(Wearable.getNodeClient(this).getConnectedNodes());
                if (nodes.isEmpty()) {
                    error = "Часы не найдены. Проверьте Bluetooth и что часы сопряжены с этим телефоном.";
                } else {
                    for (Node node : nodes) {
                        Tasks.await(Wearable.getMessageClient(this)
                                .sendMessage(node.getId(), AppConfig.PATH_AUTH_SESSION, bytes));
                    }
                    PutDataMapRequest dataMap = PutDataMapRequest.create(AppConfig.PATH_AUTH_SESSION);
                    dataMap.getDataMap().putString("session_json", jsonStr);
                    dataMap.getDataMap().putLong("ts", System.currentTimeMillis());
                    PutDataRequest req = dataMap.asPutDataRequest().setUrgent();
                    Tasks.await(Wearable.getDataClient(this).putDataItem(req));
                }
            } catch (Throwable t) {
                error = "Не удалось отправить: " + t.getMessage();
            }

            final String err = error;
            runOnUiThread(() -> {
                sendButton.setEnabled(true);
                if (err == null) {
                    sessionSent = true;
                    Toast.makeText(PhoneAuthActivity.this,
                            "Сессия передана на часы!", Toast.LENGTH_LONG).show();
                    finish();
                } else {
                    statusBanner.setBackgroundColor(0xFFB71C1C);
                    statusBanner.setText(err);
                }
            });
        }).start();
    }

    private static String unescapeJs(String raw) {
        if (raw == null || "null".equals(raw)) return "{}";
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
            raw = raw.substring(1, raw.length() - 1)
                    .replace("\\\"", "\"")
                    .replace("\\\\", "\\");
        }
        return raw;
    }

    private static boolean hasAuthCookie(String cookies) {
        String low = cookies.toLowerCase(Locale.ROOT);
        return low.contains("token") || low.contains("session") || low.contains("sid=")
                || low.contains("auth") || low.contains("jwt") || low.contains("phpsessid")
                || low.contains("remember") || low.contains("uid=");
    }

    private static String extractToken(String lsJson) {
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

    private static boolean isPostAuthUrl(String initUrl, String curUrl) {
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
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }
}
