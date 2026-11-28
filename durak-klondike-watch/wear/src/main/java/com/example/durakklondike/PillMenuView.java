package com.example.durakklondike;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Простое меню из кнопок-«таблеток» в общем стиле приложения. */
public class PillMenuView extends View {
    public interface Listener { void onPick(int index); }

    private final Listener listener;
    private final DpiHelper dpi;
    private final String title;
    private final String[] labels;
    private final int[][] colors;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF[] rects;
    private float W, H, downX, downY;
    private int pressed = -1;
    private final int slop;

    public PillMenuView(Context c, String title, String[] labels, int[][] colors, Listener l) {
        super(c);
        this.title = title; this.labels = labels; this.colors = colors; this.listener = l;
        this.dpi = new DpiHelper(c);
        this.slop = ViewConfiguration.get(c).getScaledTouchSlop();
        rects = new RectF[labels.length];
        for (int i = 0; i < rects.length; i++) rects[i] = new RectF();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        int n = labels.length;
        float top0 = H * 0.22f, bot0 = H * 0.86f, gap = H * 0.035f;
        float bh = (bot0 - top0 - gap * (n - 1)) / n;
        bh = Math.min(bh, H * 0.19f);
        float total = bh * n + gap * (n - 1);
        float start = (H - total) / 2f + H * 0.04f;
        for (int i = 0; i < n; i++) {
            float t = start + i * (bh + gap), b = t + bh;
            float inset = Math.max(W * 0.12f, dpi.roundInsetX((t + b) / 2f, W, H));
            rects[i].set(inset, t, W - inset, b);
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        Ui.bg(cv, p, W, H);
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF8FD8B5);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(W * 0.058f, dpi.sp(14f)));
        cv.drawText(title, W / 2f, H * 0.15f, p);
        p.setFakeBoldText(false);
        for (int i = 0; i < labels.length; i++) {
            Ui.pill(cv, p, rects[i], labels[i], colors[i][0], colors[i][1], pressed == i,
                    Math.min(rects[i].height() * 0.40f, dpi.sp(20f)));
        }
    }

    private int hit(float x, float y) {
        for (int i = 0; i < rects.length; i++) if (rects[i].contains(x, y)) return i;
        return -1;
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x; downY = y; pressed = hit(x, y); invalidate(); break;
            case MotionEvent.ACTION_MOVE:
                if (Math.hypot(x - downX, y - downY) > slop) { pressed = -1; invalidate(); }
                break;
            case MotionEvent.ACTION_UP:
                int t = hit(x, y);
                boolean fire = t >= 0 && t == pressed;
                pressed = -1; invalidate();
                if (fire) listener.onPick(t);
                break;
            case MotionEvent.ACTION_CANCEL:
                pressed = -1; invalidate(); break;
        }
        return true;
    }
}
