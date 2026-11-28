package com.example.durakklondike;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.CookieManager;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;

/**
 * Мост между нативным UI часов и сервером https://durak.rstgames.com/play/.
 * Поддерживает подключение с cookies и токенами через фоновый WebView с JS-мостом
 * и/или прямой WebSocket.
 */
public class DurakBridge {
    public static final class CardItem {
        public final String id;
        public final int rank; // 6..14 (6..10, 11=J, 12=Q, 13=K, 14=A)
        public final int suit; // 0=♠, 1=♥, 2=♦, 3=♣

        public CardItem(String id, int rank, int suit) {
            this.id = id;
            this.rank = rank;
            this.suit = suit;
        }

        public boolean isRed() {
            return suit == 1 || suit == 2;
        }

        public String rankLabel() {
            switch (rank) {
                case 11: return "J";
                case 12: return "Q";
                case 13: return "K";
                case 14: return "A";
                default: return String.valueOf(rank);
            }
        }

        public String suitLabel() {
            String[] suits = {"♠", "♥", "♦", "♣"};
            return suits[Math.max(0, Math.min(3, suit))];
        }
    }

    public static final class TablePair {
        public final CardItem attack;
        public final CardItem defense; // null, если карта ещё не отбита

        public TablePair(CardItem attack, CardItem defense) {
            this.attack = attack;
            this.defense = defense;
        }
    }

    public static final class GameState {
        public boolean connected = false;
        public String statusIndicator = "Подключение...";
        public CardItem trumpCard = new CardItem("6_1", 6, 1);
        public int trumpSuit = 1;
        public int deckCount = 24;
        public int opponentCards = 6;
        public boolean isMyTurn = false;
        public boolean isDefending = false;
        public String actionButtonLabel = ""; // "Бито", "Взять", "Пас" или ""
        public final List<TablePair> table = new ArrayList<>();
        public final List<CardItem> hand = new ArrayList<>();
    }

    public interface StateListener {
        void onStateUpdated(GameState state);
    }

    private final Context context;
    private final StateListener listener;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private WebView bgWebView;
    private OkHttpClient httpClient;
    private WebSocket directSocket;
    private final GameState currentState = new GameState();

    public DurakBridge(Context context, StateListener listener) {
        this.context = context.getApplicationContext();
        this.listener = listener;
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    public void connect() {
        String url = SessionStore.getSavedUrl(context);
        if (AppConfig.isPlaceholderUrl(url)) {
            url = AppConfig.getSiteUrl(context);
        }
        final String targetUrl = url;
        final String cookies = SessionStore.getCookies(context);
        final String localStorageJson = SessionStore.getLocalStorageJson(context);
        final String token = SessionStore.getToken(context);

        SessionStore.applyCookiesToWebView(targetUrl, cookies);

        // 1. Фоновый WebView с JS-мостом (автоматически передаёт cookies и localStorage на https://durak.rstgames.com/play/)
        bgWebView = new WebView(context);
        WebSettings ws = bgWebView.getSettings();
        ws.setJavaScriptEnabled(true);
        ws.setDomStorageEnabled(true);
        ws.setDatabaseEnabled(true);

        CookieManager cm = CookieManager.getInstance();
        cm.setAcceptCookie(true);
        cm.setAcceptThirdPartyCookies(bgWebView, true);

        bgWebView.addJavascriptInterface(new JsBridge(), "WatchDurakBridge");
        bgWebView.setWebViewClient(new WebViewClient() {
            @Override
            public void onPageFinished(WebView view, String loadedUrl) {
                super.onPageFinished(view, loadedUrl);
                injectBridgeScript(view, localStorageJson, token);
                currentState.connected = true;
                currentState.statusIndicator = "В сети • Ожидание стола";
                notifyState();
            }
        });
        bgWebView.loadUrl(targetUrl);

        // 2. Если URL начинается с ws:// или wss://, также открываем прямой OkHttp WebSocket
        if (targetUrl.startsWith("ws://") || targetUrl.startsWith("wss://")) {
            connectDirectWebSocket(targetUrl, cookies, token);
        }
    }

    private void connectDirectWebSocket(String wsUrl, String cookies, String token) {
        httpClient = new OkHttpClient();
        Request.Builder rb = new Request.Builder().url(wsUrl);
        if (!cookies.isEmpty()) rb.addHeader("Cookie", cookies);
        if (!token.isEmpty()) rb.addHeader("Authorization", "Bearer " + token);

        directSocket = httpClient.newWebSocket(rb.build(), new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, Response response) {
                currentState.connected = true;
                currentState.statusIndicator = "Подключено (WS)";
                notifyState();
            }

            @Override
            public void onMessage(WebSocket webSocket, String text) {
                parseServerPayload(text);
            }

            @Override
            public void onFailure(WebSocket webSocket, Throwable t, Response response) {
                currentState.connected = false;
                currentState.statusIndicator = "Переподключение...";
                notifyState();
            }
        });
    }

    private void injectBridgeScript(WebView view, String lsJson, String token) {
        String safeLs = lsJson == null || lsJson.isEmpty() ? "{}" : lsJson;
        String tokenLiteral = org.json.JSONObject.quote(token == null ? "" : token);

        String js = "(function(){" +
                "try{var d=" + safeLs + ";for(var k in d){localStorage.setItem(k,d[k]);}}catch(e){}" +
                "if(" + tokenLiteral + "){try{localStorage.setItem('token'," + tokenLiteral + ");}catch(e){}}" +
                "if(!window.__watchHooked){" +
                "  window.__watchHooked=true;" +
                "  window.__watchSockets=[];" +
                "  var OrigWS=window.WebSocket;" +
                "  window.WebSocket=function(u,p){" +
                "    var s=p?new OrigWS(u,p):new OrigWS(u);" +
                "    window.__watchSockets.push(s);" +
                "    s.addEventListener('message',function(ev){" +
                "      if(typeof ev.data==='string'){WatchDurakBridge.onServerMessage(ev.data);}" +
                "    });" +
                "    return s;" +
                "  };" +
                "  window.WebSocket.prototype=OrigWS.prototype;" +
                "}" +
                "window.__sendWatchAction=function(jsonStr){" +
                "  var sent=false;" +
                "  for(var i=0;i<(window.__watchSockets||[]).length;i++){" +
                "    var s=window.__watchSockets[i];" +
                "    if(s&&s.readyState===1){s.send(jsonStr);sent=true;}" +
                "  }" +
                "  return sent;" +
                "};" +
                "})();";
        view.evaluateJavascript(js, null);
    }

    /**
     * Отправка действия игрока на сервер:
     * - play_card: походить картой или отбить карту на столе
     * - action_btn: нажатие главной кнопки ("Бито", "Взять", "Пас")
     */
    public void sendPlayCard(CardItem card, int targetTableIndex) {
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "play_card");
            msg.put("cardId", card.id);
            msg.put("rank", card.rank);
            msg.put("suit", card.suit);
            msg.put("targetIndex", targetTableIndex);
            sendRawJson(msg.toString());
        } catch (Exception ignored) {
        }
    }

    public void sendActionButton(String actionLabel) {
        try {
            JSONObject msg = new JSONObject();
            msg.put("type", "action");
            msg.put("action", actionLabel);
            sendRawJson(msg.toString());
        } catch (Exception ignored) {
        }
    }

    private void sendRawJson(final String json) {
        if (directSocket != null) {
            directSocket.send(json);
        }
        if (bgWebView != null) {
            final String escaped = org.json.JSONObject.quote(json);
            mainHandler.post(() -> {
                if (bgWebView != null) {
                    bgWebView.evaluateJavascript(
                            "if(window.__sendWatchAction)window.__sendWatchAction(" + escaped + ");",
                            null);
                }
            });
        }
    }

    private class JsBridge {
        @JavascriptInterface
        public void onServerMessage(String payload) {
            parseServerPayload(payload);
        }
    }

    /**
     * Парсит JSON-состояние партии от сервера и обновляет экран часов.
     */
    public void parseServerPayload(String raw) {
        if (raw == null || raw.isEmpty()) return;
        try {
            // Поддержка как чистого JSON, так и Socket.IO пакетов вида 42["state",{...}]
            String jsonText = raw;
            if (raw.startsWith("42[")) {
                int objStart = raw.indexOf('{');
                int objEnd = raw.lastIndexOf('}');
                if (objStart > 0 && objEnd > objStart) {
                    jsonText = raw.substring(objStart, objEnd + 1);
                }
            }
            if (!jsonText.startsWith("{")) return;

            JSONObject obj = new JSONObject(jsonText);
            if (obj.has("state") && obj.optJSONObject("state") != null) {
                obj = obj.getJSONObject("state");
            }

            if (obj.has("deckCount")) currentState.deckCount = obj.optInt("deckCount", currentState.deckCount);
            if (obj.has("opponentCards")) currentState.opponentCards = obj.optInt("opponentCards", currentState.opponentCards);
            if (obj.has("isMyTurn")) currentState.isMyTurn = obj.optBoolean("isMyTurn", currentState.isMyTurn);
            if (obj.has("isDefending")) currentState.isDefending = obj.optBoolean("isDefending", currentState.isDefending);

            if (obj.has("status")) {
                currentState.statusIndicator = obj.optString("status");
            } else {
                currentState.statusIndicator = currentState.isMyTurn
                        ? (currentState.isDefending ? "Отбивайтесь" : "Ваш ход")
                        : "Ход соперника";
            }

            if (obj.has("actionButton")) {
                currentState.actionButtonLabel = obj.optString("actionButton", "");
            } else if (currentState.isMyTurn && !currentState.table.isEmpty()) {
                currentState.actionButtonLabel = currentState.isDefending ? "Взять" : "Бито";
            } else {
                currentState.actionButtonLabel = "";
            }

            if (obj.has("trump") && obj.optJSONObject("trump") != null) {
                JSONObject tr = obj.getJSONObject("trump");
                CardItem tc = parseCard(tr);
                currentState.trumpCard = tc;
                currentState.trumpSuit = tc.suit;
            } else if (obj.has("trumpSuit")) {
                currentState.trumpSuit = obj.optInt("trumpSuit", currentState.trumpSuit);
                currentState.trumpCard = null;
            }

            if (obj.has("table") && obj.optJSONArray("table") != null) {
                JSONArray arr = obj.getJSONArray("table");
                currentState.table.clear();
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject pairObj = arr.getJSONObject(i);
                    CardItem atk = parseCard(pairObj.getJSONObject("attack"));
                    CardItem def = pairObj.has("defense") && !pairObj.isNull("defense")
                            ? parseCard(pairObj.getJSONObject("defense")) : null;
                    currentState.table.add(new TablePair(atk, def));
                }
            }

            if (obj.has("hand") && obj.optJSONArray("hand") != null) {
                JSONArray arr = obj.getJSONArray("hand");
                currentState.hand.clear();
                for (int i = 0; i < arr.length(); i++) {
                    currentState.hand.add(parseCard(arr.getJSONObject(i)));
                }
            }

            currentState.connected = true;
            notifyState();
        } catch (Exception ignored) {
        }
    }

    private CardItem parseCard(JSONObject c) {
        String id = c.optString("id", c.optInt("rank", 6) + "_" + c.optInt("suit", 0));
        int rank = c.optInt("rank", 6);
        int suit = c.optInt("suit", 0);
        return new CardItem(id, rank, suit);
    }

    private void notifyState() {
        mainHandler.post(() -> listener.onStateUpdated(currentState));
    }

    public void disconnect() {
        if (directSocket != null) {
            try { directSocket.close(1000, "exit"); } catch (Exception ignored) {}
            directSocket = null;
        }
        if (httpClient != null) {
            httpClient.dispatcher().executorService().shutdown();
            httpClient = null;
        }
        if (bgWebView != null) {
            bgWebView.destroy();
            bgWebView = null;
        }
    }
}
