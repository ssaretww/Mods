package com.example.durakklondike;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.net.Uri;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.EditText;

import androidx.annotation.NonNull;
import androidx.wear.remote.interactions.RemoteActivityHelper;

import com.google.android.gms.wearable.DataClient;
import com.google.android.gms.wearable.DataEvent;
import com.google.android.gms.wearable.DataEventBuffer;
import com.google.android.gms.wearable.DataItem;
import com.google.android.gms.wearable.DataMapItem;
import com.google.android.gms.wearable.MessageClient;
import com.google.android.gms.wearable.MessageEvent;
import com.google.android.gms.wearable.Node;
import com.google.android.gms.wearable.Wearable;
import com.google.common.util.concurrent.ListenableFuture;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Экран входа в Дурак Онлайн на часах (2 кнопки):
 * 1. «Войти через телефон» — отправляет команду на смартфон через RemoteActivityHelper,
 *    показывает статус ожидания и запускает игру при получении сессии по Bluetooth.
 * 2. «Войти на часах» — открывает адаптированный WebView прямо на часах.
 */
public class DurakAuthActivity extends Activity implements
        MessageClient.OnMessageReceivedListener,
        DataClient.OnDataChangedListener {

    private AuthView authView;
    private String statusText = "Выберите способ входа";
    private boolean waitingPhone = false;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        authView = new AuthView(this);
        setContentView(authView);
    }

    @Override
    protected void onResume() {
        super.onResume();
        try {
            Wearable.getMessageClient(this).addListener(this);
            Wearable.getDataClient(this).addListener(this);
        } catch (Throwable t) {
            statusText = "Нет связи с телефоном";
        }
        if (SessionStore.hasSession(this)) {
            launchGame();
        }
    }

    @Override
    protected void onPause() {
        try {
            Wearable.getMessageClient(this).removeListener(this);
            Wearable.getDataClient(this).removeListener(this);
        } catch (Throwable ignored) { }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        executor.shutdownNow();
        super.onDestroy();
    }

    private void ensureUrlConfigured(Runnable onReady) {
        String currentUrl = AppConfig.getSiteUrl(this);
        if (!AppConfig.isPlaceholderUrl(currentUrl)) {
            onReady.run();
            return;
        }
        final EditText input = new EditText(this);
        input.setHint("https://ваш-сайт.ru");
        new AlertDialog.Builder(this)
                .setTitle("Укажите URL сайта")
                .setMessage("В коде указан шаблон [УКАЖИ_URL_САЙТА]. Введите адрес сервера:")
                .setView(input)
                .setPositiveButton("Сохранить", (d, w) -> {
                    String entered = input.getText().toString().trim();
                    if (!entered.isEmpty()) {
                        AppConfig.setCustomSiteUrl(this, entered);
                        onReady.run();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void startPhoneAuth() {
        ensureUrlConfigured(() -> {
            waitingPhone = true;
            statusText = "Открываем вход на телефоне...";
            authView.invalidate();

            // 1. Открываем приложение-компаньон на смартфоне через RemoteActivityHelper
            RemoteActivityHelper helper = new RemoteActivityHelper(this, executor);
            Intent remoteIntent = new Intent(Intent.ACTION_VIEW)
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .setData(Uri.parse(AppConfig.REMOTE_AUTH_URI));

            ListenableFuture<Void> future = helper.startRemoteActivity(remoteIntent, null);
            future.addListener(() -> {
                try {
                    future.get();
                    runOnUiThread(() -> {
                        statusText = "Ожидание входа на телефоне...";
                        authView.invalidate();
                    });
                } catch (Exception e) {
                    runOnUiThread(() -> {
                        statusText = "Проверьте Bluetooth / телефон";
                        authView.invalidate();
                    });
                }
            }, executor);

            // 2. Дублируем сигнал через MessageClient на подключённые узлы
            Wearable.getNodeClient(this).getConnectedNodes().addOnSuccessListener(nodes -> {
                byte[] urlBytes = AppConfig.getSiteUrl(this).getBytes(StandardCharsets.UTF_8);
                for (Node node : nodes) {
                    Wearable.getMessageClient(this)
                            .sendMessage(node.getId(), AppConfig.PATH_AUTH_REQUEST, urlBytes);
                }
            });
        });
    }

    private void startWatchWebAuth() {
        ensureUrlConfigured(() -> {
            startActivity(new Intent(this, WatchWebAuthActivity.class));
        });
    }

    @Override
    public void onMessageReceived(@NonNull MessageEvent event) {
        if (AppConfig.PATH_AUTH_SESSION.equals(event.getPath())) {
            String payload = new String(event.getData(), StandardCharsets.UTF_8);
            onSessionReceived(payload);
        }
    }

    @Override
    public void onDataChanged(@NonNull DataEventBuffer dataEvents) {
        for (DataEvent event : dataEvents) {
            if (event.getType() == DataEvent.TYPE_CHANGED) {
                DataItem item = event.getDataItem();
                if (AppConfig.PATH_AUTH_SESSION.equals(item.getUri().getPath())) {
                    String payload = DataMapItem.fromDataItem(item)
                            .getDataMap()
                            .getString("session_json", "");
                    if (!payload.isEmpty()) {
                        onSessionReceived(payload);
                    }
                }
            }
        }
    }

    private void onSessionReceived(String sessionJson) {
        SessionStore.saveFromJson(this, sessionJson);
        runOnUiThread(() -> {
            waitingPhone = false;
            statusText = "Сессия получена! Запуск...";
            authView.invalidate();
            launchGame();
        });
    }

    private void launchGame() {
        Intent i = new Intent(this, DurakGameActivity.class);
        startActivity(i);
        finish();
    }

    // Блокировка кнопки Назад — выход только через кнопку Выход
    @Override public void onBackPressed() { }
    @Override public boolean onKeyDown(int k, KeyEvent e) {
        return k == KeyEvent.KEYCODE_BACK || super.onKeyDown(k, e);
    }

    private class AuthView extends View {
        private final DpiHelper dpi;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF btnPhone = new RectF();
        private final RectF btnWatch = new RectF();
        private final RectF btnExit = new RectF();
        private float W, H, downX, downY;
        private int pressed = -1;
        private final int slop;

        AuthView(Context ctx) {
            super(ctx);
            dpi = new DpiHelper(ctx);
            slop = ViewConfiguration.get(ctx).getScaledTouchSlop();
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            W = w;
            H = h;

            float t1 = H * 0.27f, b1 = H * 0.45f;
            float in1 = dpi.roundInsetX((t1 + b1) * 0.5f, W, H);
            btnPhone.set(in1, t1, W - in1, b1);

            float t2 = H * 0.49f, b2 = H * 0.67f;
            float in2 = dpi.roundInsetX((t2 + b2) * 0.5f, W, H);
            btnWatch.set(in2, t2, W - in2, b2);

            float t3 = H * 0.75f, b3 = H * 0.89f;
            float in3 = Math.max(W * 0.25f, dpi.roundInsetX((t3 + b3) * 0.5f, W, H));
            btnExit.set(in3, t3, W - in3, b3);
        }

        @Override
        protected void onDraw(Canvas cv) {
            cv.drawColor(0xFF0D1B2A);

            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(W * 0.062f, dpi.sp(14f)));
            cv.drawText("ДУРАК ОНЛАЙН", W * 0.5f, H * 0.14f, p);

            p.setColor(waitingPhone ? 0xFFFFCA28 : 0xFF90CAF9);
            p.setTextSize(Math.min(W * 0.046f, dpi.sp(11f)));
            cv.drawText(statusText, W * 0.5f, H * 0.22f, p);

            drawBtn(cv, btnPhone, "Войти через телефон",
                    pressed == 0 ? 0xFF0D47A1 : 0xFF1976D2, Math.min(btnPhone.height() * 0.36f, dpi.sp(14f)));
            drawBtn(cv, btnWatch, "Войти на часах",
                    pressed == 1 ? 0xFF00695C : 0xFF00897B, Math.min(btnWatch.height() * 0.38f, dpi.sp(15f)));
            drawBtn(cv, btnExit, "Выход",
                    pressed == 2 ? 0xFF7F0000 : 0xFFB71C1C, Math.min(btnExit.height() * 0.42f, dpi.sp(13f)));
        }

        private void drawBtn(Canvas cv, RectF r, String txt, int color, float sz) {
            float rad = r.height() * 0.5f;
            p.setStyle(Paint.Style.FILL);
            p.setColor(color);
            cv.drawRoundRect(r, rad, rad, p);

            p.setStyle(Paint.Style.STROKE);
            p.setStrokeWidth(Math.max(1.2f, dpi.dp(1f)));
            p.setColor(0x44FFFFFF);
            cv.drawRoundRect(r, rad, rad, p);

            p.setStyle(Paint.Style.FILL);
            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(sz);
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText(txt, r.centerX(), r.centerY() - (fm.ascent + fm.descent) * 0.5f, p);
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            float x = e.getX(), y = e.getY();
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = x; downY = y;
                    pressed = hit(x, y);
                    invalidate();
                    break;
                case MotionEvent.ACTION_UP:
                    int t = hit(x, y);
                    if (t >= 0 && t == pressed && Math.hypot(x - downX, y - downY) <= slop * 2f) {
                        pressed = -1;
                        invalidate();
                        if (t == 0) startPhoneAuth();
                        else if (t == 1) startWatchWebAuth();
                        else if (t == 2) finish();
                    } else {
                        pressed = -1;
                        invalidate();
                    }
                    break;
                case MotionEvent.ACTION_CANCEL:
                    pressed = -1;
                    invalidate();
                    break;
            }
            return true;
        }

        private int hit(float x, float y) {
            if (btnPhone.contains(x, y)) return 0;
            if (btnWatch.contains(x, y)) return 1;
            if (btnExit.contains(x, y)) return 2;
            return -1;
        }
    }
}
