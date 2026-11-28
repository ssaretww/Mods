package com.example.durakklondike;

import android.content.Context;
import android.util.DisplayMetrics;

/**
 * Оптимизация размеров, шрифтов и отступов под DPI часов (Galaxy Watch 4: 450x450 px, ~330-340 dpi)
 * с расчётом безопасных хорд круглого дисплея.
 */
public final class DpiHelper {
    public final float density;
    public final float scaledDensity;
    public final int screenW;
    public final int screenH;
    public final boolean isRound;
    public final float scaleFactor; // относительный масштаб к эталону 450px @ 2.0x

    public DpiHelper(Context ctx) {
        DisplayMetrics dm = ctx.getResources().getDisplayMetrics();
        this.density = Math.max(1.0f, dm.density);
        this.scaledDensity = Math.max(1.0f, dm.scaledDensity);
        this.screenW = dm.widthPixels;
        this.screenH = dm.heightPixels;
        this.isRound = ctx.getResources().getConfiguration().isScreenRound();
        float minDim = Math.min(screenW, screenH);
        this.scaleFactor = minDim / 450f;
    }

    public float dp(float dpVal) {
        return dpVal * density;
    }

    public float sp(float spVal) {
        // Ограничиваем слишком крупный системный масштаб шрифта, чтобы интерфейс часов не разъезжался
        float clampedFontScale = Math.min(1.15f, scaledDensity / density);
        return spVal * density * clampedFontScale;
    }

    /**
     * Вычисляет безопасный горизонтальный отступ слева/справа на высоте Y для круглого экрана,
     * чтобы кнопки и текст не обрезались краем циферблата.
     */
    public float roundInsetX(float y, float w, float h) {
        if (!isRound) return dp(8f);
        float r = Math.min(w, h) * 0.5f;
        float dy = Math.abs(y - h * 0.5f);
        if (dy >= r) return r * 0.85f;
        float halfChord = (float) Math.sqrt(Math.max(0f, r * r - dy * dy));
        float inset = (w * 0.5f - halfChord) + dp(6f);
        return Math.max(dp(8f), inset);
    }
}
