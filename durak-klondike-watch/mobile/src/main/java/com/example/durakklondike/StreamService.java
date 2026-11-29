package com.example.durakklondike;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Presentation;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.os.Bundle;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.Display;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Wearable;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Фоновая служба: держит сайт с Дураком в WebView на ВИРТУАЛЬНОМ экране (работает при
 * заблокированном телефоне и когда приложение не на экране), снимает кадры и шлёт их
 * на часы по Bluetooth. Касания и текст с часов вставляются в WebView.
 */
public class StreamService extends Service implements MessageClient.OnMessageReceivedListener {
    static final String P_HELLO = "/s/hello", P_BYE = "/s/bye", P_TOUCH = "/s/touch",
            P_TEXT = "/s/text", P_KEY = "/s/key", P_FRAME = "/s/frame", P_ERR = "/s/err";
    private static final String CHANNEL = "durak_stream";
    private static final int SIZE = 450, DPI = 210;

    static volatile boolean running = false;
    static volatile String status = "Остановлено";

    private final Handler main = new Handler(Looper.getMainLooper());
    private HandlerThread encThread;
    private Handler enc;
    private VirtualDisplay vd;
    private ImageReader reader;
    private Presentation pres;
    private WebView web;
    private PowerManager.WakeLock wl;

    private volatile String watchNode;
    private volatile long lastHello;
    private volatile String initError;
    private String currentUrl = "";
    private long downTime;

    private long lastSent;
    private int lastHash;
    private Bitmap bmp;
    private final AtomicInteger inflight = new AtomicInteger();

    @Override public IBinder onBind(Intent i) { return null; }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        startForeground(1, buildNotification("Ждём часы…"));
        if (!running) {
            running = true;
            status = "Запущено, ждём часы";
            PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
            wl = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DurakStream:wl");
            wl.acquire();
            encThread = new HandlerThread("durak-enc");
            encThread.start();
            enc = new Handler(encThread.getLooper());
            try {
                initRender();
            } catch (Throwable t) {
                initError = "Ошибка запуска на телефоне: " + t;
                status = initError;
            }
            Wearable.getMessageClient(this).addListener(this);
        }
        return START_STICKY;
    }

    private Notification buildNotification(String text) {
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "Дурак для часов",
                NotificationManager.IMPORTANCE_LOW));
        return new Notification.Builder(this, CHANNEL)
                .setContentTitle("Дурак для часов работает")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setOngoing(true)
                .build();
    }

    private void initRender() {
        reader = ImageReader.newInstance(SIZE, SIZE, PixelFormat.RGBA_8888, 2);
        DisplayManager dm = (DisplayManager) getSystemService(DISPLAY_SERVICE);
        vd = dm.createVirtualDisplay("durak-stream", SIZE, SIZE, DPI, reader.getSurface(),
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY
                        | DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
        if (vd == null) throw new IllegalStateException("virtual display null");
        pres = new Pres(this, vd.getDisplay());
        pres.show();
        reader.setOnImageAvailableListener(r -> onFrame(r), enc);
    }

    private class Pres extends Presentation {
        Pres(Context c, Display d) { super(c, d); }

        @Override
        protected void onCreate(Bundle b) {
            super.onCreate(b);
            web = new WebView(getContext());
            WebSettings ws = web.getSettings();
            ws.setJavaScriptEnabled(true);
            ws.setDomStorageEnabled(true);
            ws.setDatabaseEnabled(true);
            ws.setMediaPlaybackRequiresUserGesture(false);
            ws.setLoadWithOverviewMode(true);
            ws.setUseWideViewPort(true);
            CookieManager.getInstance().setAcceptCookie(true);
            CookieManager.getInstance().setAcceptThirdPartyCookies(web, true);
            web.setWebViewClient(new WebViewClient());
            setContentView(web, new ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
    }

    // ---------- кадры ----------
    private boolean wantFrames() {
        return watchNode != null && SystemClock.uptimeMillis() - lastHello < 12000;
    }

    private void onFrame(ImageReader r) {
        Image img = null;
        try {
            img = r.acquireLatestImage();
            if (img == null || !wantFrames()) return;
            long now = SystemClock.uptimeMillis();
            if (now - lastSent < 170 || inflight.get() >= 2) return;
            Image.Plane pl = img.getPlanes()[0];
            ByteBuffer buf = pl.getBuffer();
            int bw = pl.getRowStride() / pl.getPixelStride();
            if (bmp == null || bmp.getWidth() != bw) bmp = Bitmap.createBitmap(bw, SIZE, Bitmap.Config.ARGB_8888);
            buf.rewind();
            bmp.copyPixelsFromBuffer(buf);
            int h = 17;
            for (int y = 0; y < SIZE; y += 7) for (int x = 0; x < SIZE; x += 7) h = h * 31 + bmp.getPixel(x, y);
            if (h == lastHash && now - lastSent < 1500) return;
            lastHash = h; lastSent = now;
            Bitmap out = bw == SIZE ? bmp : Bitmap.createBitmap(bmp, 0, 0, SIZE, SIZE);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(40000);
            int q = 55;
            out.compress(Bitmap.CompressFormat.JPEG, q, bos);
            while (bos.size() > 90000 && q > 20) { q -= 15; bos.reset(); out.compress(Bitmap.CompressFormat.JPEG, q, bos); }
            send(P_FRAME, bos.toByteArray(), true);
        } catch (Throwable ignored) {
        } finally {
            if (img != null) img.close();
        }
    }

    private void send(String path, byte[] data, boolean frame) {
        String node = watchNode;
        if (node == null) return;
        if (frame) inflight.incrementAndGet();
        Wearable.getMessageClient(this).sendMessage(node, path, data)
                .addOnCompleteListener(t -> { if (frame) inflight.decrementAndGet(); });
    }

    // ---------- сообщения с часов ----------
    @Override
    public void onMessageReceived(@NonNull MessageEvent ev) {
        String path = ev.getPath();
        if (P_HELLO.equals(path)) {
            boolean first = watchNode == null || !watchNode.equals(ev.getSourceNodeId());
            watchNode = ev.getSourceNodeId();
            lastHello = SystemClock.uptimeMillis();
            String url = new String(ev.getData(), StandardCharsets.UTF_8).trim();
            status = "Часы подключены";
            if (initError != null) { send(P_ERR, initError.getBytes(StandardCharsets.UTF_8), false); return; }
            if (!url.isEmpty() && !url.equals(currentUrl)) {
                currentUrl = url;
                main.post(() -> { if (web != null) web.loadUrl(url); });
            }
            if (first) { lastHash = 0; lastSent = 0; }
        } else if (P_BYE.equals(path)) {
            watchNode = null; lastHello = 0; status = "Часы отключились";
        } else if (P_TOUCH.equals(path)) {
            String[] a = new String(ev.getData(), StandardCharsets.UTF_8).split(",");
            if (a.length < 3) return;
            try {
                final int action = Integer.parseInt(a[0]);
                final float x = Float.parseFloat(a[1]) * SIZE, y = Float.parseFloat(a[2]) * SIZE;
                main.post(() -> injectTouch(action, x, y));
            } catch (NumberFormatException ignored) { }
        } else if (P_TEXT.equals(path)) {
            final String t = new String(ev.getData(), StandardCharsets.UTF_8);
            main.post(() -> injectText(t));
        } else if (P_KEY.equals(path)) {
            try {
                final int code = Integer.parseInt(new String(ev.getData(), StandardCharsets.UTF_8).trim());
                main.post(() -> {
                    if (web == null) return;
                    web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
                    web.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
                });
            } catch (NumberFormatException ignored) { }
        }
    }

    private void injectTouch(int action, float x, float y) {
        if (web == null) return;
        long now = SystemClock.uptimeMillis();
        if (action == MotionEvent.ACTION_DOWN) downTime = now;
        MotionEvent e = MotionEvent.obtain(downTime, now, action, x, y, 0);
        web.dispatchTouchEvent(e);
        e.recycle();
    }

    private void injectText(String t) {
        if (web == null) return;
        String q = JSONObject.quote(t);
        web.evaluateJavascript("(function(t){var e=document.activeElement;if(e&&'value' in e){"
                + "e.value=(e.value||'')+t;e.dispatchEvent(new Event('input',{bubbles:true}));"
                + "e.dispatchEvent(new Event('change',{bubbles:true}));}})(" + q + ");", null);
    }

    @Override
    public void onDestroy() {
        running = false;
        status = "Остановлено";
        try { Wearable.getMessageClient(this).removeListener(this); } catch (Throwable ignored) { }
        try { if (pres != null) pres.dismiss(); } catch (Throwable ignored) { }
        try { if (web != null) { web.destroy(); web = null; } } catch (Throwable ignored) { }
        try { if (vd != null) vd.release(); } catch (Throwable ignored) { }
        try { if (reader != null) reader.close(); } catch (Throwable ignored) { }
        if (encThread != null) encThread.quitSafely();
        if (wl != null && wl.isHeld()) wl.release();
        super.onDestroy();
    }
}
