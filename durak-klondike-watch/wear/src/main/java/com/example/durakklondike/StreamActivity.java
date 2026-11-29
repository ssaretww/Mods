package com.example.durakklondike;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.EditText;

import androidx.annotation.NonNull;

import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Онлайн-Дурак через телефон: игра работает на телефоне (в фоне), часы показывают кадры
 * и отправляют касания/текст. WebView на часах не нужен.
 */
public class StreamActivity extends Activity implements MessageClient.OnMessageReceivedListener {
    static final String P_HELLO = "/s/hello", P_BYE = "/s/bye", P_TOUCH = "/s/touch",
            P_TEXT = "/s/text", P_KEY = "/s/key", P_FRAME = "/s/frame", P_ERR = "/s/err";

    private SView view;
    private String url;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final ExecutorService dec = Executors.newSingleThreadExecutor();
    private volatile List<String> nodes = new ArrayList<>();
    private Bitmap frame;
    private String error = "";
    private long lastFrameAt = 0;

    private final Runnable hello = new Runnable() {
        @Override public void run() {
            Wearable.getNodeClient(StreamActivity.this).getConnectedNodes().addOnSuccessListener(list -> {
                List<String> ids = new ArrayList<>();
                for (Node n : list) ids.add(n.getId());
                nodes = ids;
                sendAll(P_HELLO, url.getBytes(StandardCharsets.UTF_8));
            });
            view.invalidate();
            h.postDelayed(this, 3000);
        }
    };

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        url = getIntent().getStringExtra("url");
        if (url == null) url = DurakSitesActivity.URLS[0];
        view = new SView(this);
        setContentView(view);
    }

    @Override protected void onResume() {
        super.onResume();
        Wearable.getMessageClient(this).addListener(this);
        h.post(hello);
    }

    @Override protected void onPause() {
        h.removeCallbacks(hello);
        try { Wearable.getMessageClient(this).removeListener(this); } catch (Throwable ignored) { }
        sendAll(P_BYE, new byte[0]);
        super.onPause();
    }

    @Override protected void onDestroy() { dec.shutdownNow(); super.onDestroy(); }

    private void sendAll(String path, byte[] data) {
        for (String id : nodes) Wearable.getMessageClient(this).sendMessage(id, path, data);
    }

    @Override
    public void onMessageReceived(@NonNull MessageEvent ev) {
        if (P_FRAME.equals(ev.getPath())) {
            final byte[] d = ev.getData();
            dec.execute(() -> {
                Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length);
                if (bm == null) return;
                h.post(() -> { frame = bm; error = ""; lastFrameAt = System.currentTimeMillis(); view.invalidate(); });
            });
        } else if (P_ERR.equals(ev.getPath())) {
            final String e = new String(ev.getData(), StandardCharsets.UTF_8);
            h.post(() -> { error = e; view.invalidate(); });
        }
    }

    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e); }
    @Override public boolean onKeyUp(int k, KeyEvent e) { return k == KeyEvent.KEYCODE_BACK || super.onKeyUp(k, e); }

    private void keyboard() {
        final EditText et = new EditText(this);
        et.setHint("Текст");
        new AlertDialog.Builder(this)
                .setView(et)
                .setPositiveButton("Отправить", (d, w) -> sendAll(P_TEXT, et.getText().toString().getBytes(StandardCharsets.UTF_8)))
                .setNeutralButton("Enter", (d, w) -> {
                    String t = et.getText().toString();
                    if (!t.isEmpty()) sendAll(P_TEXT, t.getBytes(StandardCharsets.UTF_8));
                    sendAll(P_KEY, "66".getBytes(StandardCharsets.UTF_8));
                })
                .setNegativeButton("⌫", (d, w) -> sendAll(P_KEY, "67".getBytes(StandardCharsets.UTF_8)))
                .show();
    }

    private class SView extends View {
        private final DpiHelper dpi;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF dst = new RectF(), btn = new RectF();
        private final RectF[] mr = {new RectF(), new RectF(), new RectF()};
        private boolean menu = false, onBtn = false;
        private float W, H, downX, downY;
        private long lastMove;
        private int pressed = -1;

        SView(Context c) { super(c); dpi = new DpiHelper(c); }

        @Override
        protected void onSizeChanged(int w, int h2, int ow, int oh) {
            W = w; H = h2;
            dst.set(0, 0, W, H);
            float r = Math.max(W * 0.05f, dpi.dp(12f));
            btn.set(W / 2f - r, H * 0.93f - r, W / 2f + r, H * 0.93f + r);
            for (int i = 0; i < 3; i++) {
                float t = H * (0.27f + i * 0.18f), b = t + H * 0.14f;
                float in = Math.max(W * 0.2f, dpi.roundInsetX((t + b) / 2f, W, H));
                mr[i].set(in, t, W - in, b);
            }
        }

        @Override
        protected void onDraw(Canvas cv) {
            cv.drawColor(0xFF000000);
            if (frame != null) cv.drawBitmap(frame, null, dst, null);
            else {
                Ui.bg(cv, p, W, H);
                p.setStyle(Paint.Style.FILL); p.setColor(0xFFE0F2F1); p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(Math.min(W * 0.052f, dpi.sp(13f)));
                String[] lines = nodes.isEmpty()
                        ? new String[]{"Телефон не найден", "Проверьте Bluetooth"}
                        : new String[]{"Ждём телефон…", "Откройте «Дурак для часов»", "и нажмите «Включить»"};
                for (int i = 0; i < lines.length; i++) cv.drawText(lines[i], W / 2f, H * (0.38f + i * 0.09f), p);
                if (!error.isEmpty()) {
                    p.setColor(0xFFFF8A80);
                    cv.drawText(error.length() > 40 ? error.substring(0, 40) : error, W / 2f, H * 0.75f, p);
                }
            }
            p.setStyle(Paint.Style.FILL); p.setColor(0x66000000);
            cv.drawCircle(btn.centerX(), btn.centerY(), btn.width() / 2f, p);
            p.setColor(0xFFFFFFFF);
            for (int i = -1; i <= 1; i++) cv.drawRect(btn.centerX() - btn.width() * 0.25f, btn.centerY() + i * btn.width() * 0.17f - 1.5f,
                    btn.centerX() + btn.width() * 0.25f, btn.centerY() + i * btn.width() * 0.17f + 1.5f, p);
            if (menu) {
                cv.drawColor(0xCC000000);
                String[] n = {"Продолжить", "Клавиатура", "Выход"};
                int[][] c = {{0xFF34C46A, 0xFF17803F}, {0xFF2F8CFF, 0xFF1550B8}, {0xFFE0443E, 0xFF8E1B1B}};
                for (int i = 0; i < 3; i++)
                    Ui.pill(cv, p, mr[i], n[i], c[i][0], c[i][1], pressed == i,
                            Math.min(mr[i].height() * 0.42f, dpi.sp(16f)));
            }
        }

        private void touch(int action, float x, float y) {
            float nx = Math.max(0f, Math.min(1f, x / W)), ny = Math.max(0f, Math.min(1f, y / H));
            sendAll(P_TOUCH, (action + "," + nx + "," + ny).getBytes(StandardCharsets.UTF_8));
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float x = e.getX(), y = e.getY();
            if (menu) {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { pressed = hitMenu(x, y); invalidate(); }
                else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                    int t = hitMenu(x, y);
                    if (t >= 0 && t == pressed) {
                        if (t == 0) menu = false;
                        else if (t == 1) { menu = false; keyboard(); }
                        else { sendAll(P_BYE, new byte[0]); finish(); }
                    }
                    pressed = -1; invalidate();
                }
                return true;
            }
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x; downY = y;
                    onBtn = Math.hypot(x - btn.centerX(), y - btn.centerY()) <= btn.width();
                    if (!onBtn) touch(MotionEvent.ACTION_DOWN, x, y);
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!onBtn && System.currentTimeMillis() - lastMove > 40) { lastMove = System.currentTimeMillis(); touch(MotionEvent.ACTION_MOVE, x, y); }
                    break;
                case MotionEvent.ACTION_UP:
                    if (onBtn) { if (Math.hypot(x - downX, y - downY) < dpi.dp(10f)) { menu = true; invalidate(); } }
                    else touch(MotionEvent.ACTION_UP, x, y);
                    onBtn = false;
                    break;
                case MotionEvent.ACTION_CANCEL:
                    if (!onBtn) touch(MotionEvent.ACTION_UP, x, y);
                    onBtn = false;
                    break;
            }
            return true;
        }

        private int hitMenu(float x, float y) {
            for (int i = 0; i < 3; i++) if (mr[i].contains(x, y)) return i;
            return -1;
        }
    }
}
