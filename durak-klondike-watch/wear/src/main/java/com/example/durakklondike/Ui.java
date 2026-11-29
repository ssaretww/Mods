package com.example.durakklondike;

import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

/** Общий стиль: зелёный фон с виньеткой и объёмные кнопки-«таблетки». */
final class Ui {
    private static RadialGradient bgShader;
    private static float bgW, bgH;

    private Ui() {}

    static void bg(Canvas cv, Paint p, float w, float h) {
        if (bgShader == null || bgW != w || bgH != h) {
            bgShader = new RadialGradient(w / 2f, h * 0.4f, w * 0.75f,
                    0xFF14704A, 0xFF04201A, Shader.TileMode.CLAMP);
            bgW = w; bgH = h;
        }
        p.setStyle(Paint.Style.FILL);
        p.setShader(bgShader);
        cv.drawRect(0, 0, w, h, p);
        p.setShader(null);
    }

    static void pill(Canvas cv, Paint p, RectF r, String label, int c1, int c2,
                     boolean pressed, float textSize) {
        float off = pressed ? r.height() * 0.03f : 0f;
        float rad = r.height() / 2f;
        float top = r.top + off, bot = r.bottom + off;

        // тень рисуется отдельной сплошной заливкой (тень + шейдер на одной краске даёт артефакты на ряде GPU)
        p.setStyle(Paint.Style.FILL);
        p.setShader(null);
        p.setColor(c2);
        p.setShadowLayer(pressed ? 4f : r.height() * 0.15f, 0, pressed ? 1f : r.height() * 0.06f, 0x99000000);
        cv.drawRoundRect(r.left, top, r.right, bot, rad, rad, p);
        p.clearShadowLayer();
        p.setShader(new LinearGradient(0, top, 0, bot, pressed ? c2 : c1, c2, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r.left, top, r.right, bot, rad, rad, p);
        p.setShader(null);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, r.height() * 0.02f));
        p.setColor(0x40FFFFFF);
        cv.drawRoundRect(r.left, top, r.right, bot, rad, rad, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setFakeBoldText(true);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(textSize);
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(label, r.centerX(), (top + bot) / 2f - (fm.ascent + fm.descent) / 2f, p);
        p.setFakeBoldText(false);
    }
}
