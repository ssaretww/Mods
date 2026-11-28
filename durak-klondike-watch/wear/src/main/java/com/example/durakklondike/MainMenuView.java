package com.example.durakklondike;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/**
 * Главное меню на часах:
 * 1. Дурак (Онлайн)
 * 2. Косынка
 * + Кнопка "Выход" (единственный способ закрыть приложение).
 */
public class MainMenuView extends View {
    public interface Listener {
        void onSelectDurak();
        void onSelectKlondike();
        void onExitApp();
    }

    private final Listener listener;
    private final DpiHelper dpi;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF btnDurak = new RectF();
    private final RectF btnKlondike = new RectF();
    private final RectF btnExit = new RectF();

    private float W, H;
    private float downX, downY;
    private int pressedBtn = -1;
    private final int slop;

    public MainMenuView(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        this.dpi = new DpiHelper(context);
        this.slop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        W = w;
        H = h;

        float durakTop = H * 0.20f, durakBot = H * 0.40f;
        float i1 = dpi.roundInsetX((durakTop + durakBot) * 0.5f, W, H);
        btnDurak.set(i1, durakTop, W - i1, durakBot);

        float klonTop = H * 0.44f, klonBot = H * 0.64f;
        float i2 = dpi.roundInsetX((klonTop + klonBot) * 0.5f, W, H);
        btnKlondike.set(i2, klonTop, W - i2, klonBot);

        float exitTop = H * 0.72f, exitBot = H * 0.88f;
        float i3 = Math.max(W * 0.24f, dpi.roundInsetX((exitTop + exitBot) * 0.5f, W, H) + W * 0.09f);
        btnExit.set(i3, exitTop, W - i3, exitBot);
    }

    @Override
    protected void onDraw(Canvas cv) {
        Ui.bg(cv, p, W, H);

        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF8FD8B5);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(W * 0.058f, dpi.sp(14f)));
        cv.drawText("\u2660 \u2665  КАРТЫ  \u2666 \u2663", W * 0.5f, H * 0.15f, p);
        p.setFakeBoldText(false);

        Ui.pill(cv, p, btnDurak, "Дурак", 0xFF2F8CFF, 0xFF1550B8, pressedBtn == 0,
                Math.min(btnDurak.height() * 0.40f, dpi.sp(22f)));
        Ui.pill(cv, p, btnKlondike, "Косынка", 0xFF34C46A, 0xFF17803F, pressedBtn == 1,
                Math.min(btnKlondike.height() * 0.40f, dpi.sp(22f)));
        Ui.pill(cv, p, btnExit, "Выход", 0xFFE0443E, 0xFF8E1B1B, pressedBtn == 2,
                Math.min(btnExit.height() * 0.38f, dpi.sp(16f)));
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x;
                downY = y;
                pressedBtn = hitButton(x, y);
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - downX, y - downY) > slop) {
                    pressedBtn = -1;
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_UP:
                int target = hitButton(x, y);
                if (target >= 0 && target == pressedBtn && Math.hypot(x - downX, y - downY) <= slop * 2f) {
                    pressedBtn = -1;
                    invalidate();
                    if (target == 0) listener.onSelectDurak();
                    else if (target == 1) listener.onSelectKlondike();
                    else if (target == 2) listener.onExitApp();
                } else {
                    pressedBtn = -1;
                    invalidate();
                }
                break;
            case MotionEvent.ACTION_CANCEL:
                pressedBtn = -1;
                invalidate();
                break;
        }
        return true; // Поглощаем все свайпы, блокируя свайп-выход
    }

    private int hitButton(float x, float y) {
        if (btnDurak.contains(x, y)) return 0;
        if (btnKlondike.contains(x, y)) return 1;
        if (btnExit.contains(x, y)) return 2;
        return -1;
    }
}
