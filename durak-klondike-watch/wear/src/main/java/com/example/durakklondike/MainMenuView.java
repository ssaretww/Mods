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

        float durakTop = H * 0.24f;
        float durakBot = H * 0.44f;
        float inset1 = dpi.roundInsetX((durakTop + durakBot) * 0.5f, W, H);
        btnDurak.set(inset1, durakTop, W - inset1, durakBot);

        float klonTop = H * 0.48f;
        float klonBot = H * 0.68f;
        float inset2 = dpi.roundInsetX((klonTop + klonBot) * 0.5f, W, H);
        btnKlondike.set(inset2, klonTop, W - inset2, klonBot);

        float exitTop = H * 0.74f;
        float exitBot = H * 0.89f;
        float inset3 = Math.max(W * 0.24f, dpi.roundInsetX((exitTop + exitBot) * 0.5f, W, H));
        btnExit.set(inset3, exitTop, W - inset3, exitBot);
    }

    @Override
    protected void onDraw(Canvas cv) {
        // Тёмно-изумрудный карточный фон
        cv.drawColor(0xFF093824);

        // Заголовок в верхней части круга
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFE0F2F1);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(W * 0.068f, dpi.sp(15f)));
        cv.drawText("ВЫБОР ИГРЫ", W * 0.5f, H * 0.16f, p);

        // Пункт 1: Дурак
        drawPillButton(cv, btnDurak, "1. Дурак",
                pressedBtn == 0 ? 0xFF1565C0 : 0xFF1E88E5,
                0xFFFFFFFF, Math.min(btnDurak.height() * 0.44f, dpi.sp(19f)));

        // Пункт 2: Косынка
        drawPillButton(cv, btnKlondike, "2. Косынка",
                pressedBtn == 1 ? 0xFF2E7D32 : 0xFF388E3C,
                0xFFFFFFFF, Math.min(btnKlondike.height() * 0.44f, dpi.sp(19f)));

        // Кнопка Выход
        drawPillButton(cv, btnExit, "Выход",
                pressedBtn == 2 ? 0xFF8E0000 : 0xFFB71C1C,
                0xFFFFFFFF, Math.min(btnExit.height() * 0.44f, dpi.sp(14f)));
    }

    private void drawPillButton(Canvas cv, RectF rect, String label, int bgColor, int textColor, float textSize) {
        float r = rect.height() * 0.5f;
        p.setStyle(Paint.Style.FILL);
        p.setColor(bgColor);
        cv.drawRoundRect(rect, r, r, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, dpi.dp(1.2f)));
        p.setColor(0x55FFFFFF);
        cv.drawRoundRect(rect, r, r, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(textColor);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(textSize);
        Paint.FontMetrics fm = p.getFontMetrics();
        float textY = rect.centerY() - (fm.ascent + fm.descent) * 0.5f;
        cv.drawText(label, rect.centerX(), textY, p);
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
