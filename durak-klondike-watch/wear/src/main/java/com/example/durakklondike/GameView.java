package com.example.durakklondike;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Косынка (Klondike, по 1 карте): перетаскивание, двойной тап, анимации. Оптимизировано под DPI часов. */
public class GameView extends View {
    static final class Card {
        final int id; boolean up;
        Card(int id, boolean up) { this.id = id; this.up = up; }
        int rank() { return id % 13; }
        int suit() { return id / 13; }
        boolean red() { int s = id / 13; return s == 1 || s == 2; }
    }

    static final String[] RANKS = {"A","2","3","4","5","6","7","8","9","10","J","Q","K"};
    static final String[] SUITS = {"♠", "♥", "♦", "♣"};
    static final long DUR = 200;

    final List<Card> stock = new ArrayList<>(), waste = new ArrayList<>();
    final List<List<Card>> found = new ArrayList<>(), tab = new ArrayList<>();
    int selSrc = -1, selIdx = -1;      // 0..6 = колонка, 7 = сброс
    boolean menu = false, won = false;

    // анимация полёта карт
    final List<Card> flyC = new ArrayList<>();
    final List<float[]> flyFrom = new ArrayList<>();
    long flyT0;

    // перетаскивание
    boolean dragging;
    int pSrc = -1, pIdx = -1;
    final List<Card> dragC = new ArrayList<>();
    final float[] dragOff = new float[24];
    float gx, gy, dragX, dragY;

    // история ходов для отмены
    final List<int[][]> undo = new ArrayList<>();
    final Path pa = new Path();

    final DpiHelper dpi;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF r = new RectF();
    float W, H, m, cw, cardW, cardH, topY, tabY;
    final boolean round;
    float downX, downY;
    final int slop;

    public GameView(Context c) {
        super(c);
        dpi = new DpiHelper(c);
        round = dpi.isRound;
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        for (int i = 0; i < 4; i++) found.add(new ArrayList<Card>());
        for (int i = 0; i < 7; i++) tab.add(new ArrayList<Card>());
        newGame();
    }

    void newGame() {
        stock.clear(); waste.clear(); flyC.clear(); flyFrom.clear(); undo.clear();
        for (List<Card> l : found) l.clear();
        for (List<Card> l : tab) l.clear();
        List<Integer> d = new ArrayList<>();
        for (int i = 0; i < 52; i++) d.add(i);
        Collections.shuffle(d);
        int k = 0;
        for (int c = 0; c < 7; c++)
            for (int j = 0; j <= c; j++) tab.get(c).add(new Card(d.get(k++), j == c));
        while (k < 52) stock.add(new Card(d.get(k++), false));
        selSrc = -1; menu = false; won = false; dragging = false;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        topY = round ? H * 0.19f : H * 0.14f;
        // Расчёт горизонтального отступа с учётом DPI и кривизны круглого циферблата на уровне topY
        float chordInset = round ? dpi.roundInsetX(topY, W, H) * 0.62f : dpi.dp(4f);
        m = Math.max(round ? W * 0.095f : W * 0.02f, chordInset);
        cw = (W - 2 * m) / 7f;
        cardW = cw * 0.92f;
        cardH = cardW * 1.38f;
        tabY = topY + cardH + Math.max(H * 0.025f, dpi.dp(4f));
    }

    float sx(int i) { return m + i * cw + (cw - cardW) / 2f; }

    float[] ys(List<Card> l) {
        int n = l.size();
        float[] y = new float[n];
        float down = cardH * 0.13f, up = cardH * 0.30f, total = 0;
        for (int i = 0; i < n - 1; i++) total += l.get(i).up ? up : down;
        float avail = (round ? H * 0.94f : H * 0.96f) - tabY - cardH;
        float s = (total > avail && total > 0) ? avail / total : 1f;
        float cur = tabY;
        for (int i = 0; i < n; i++) { y[i] = cur; cur += (l.get(i).up ? up : down) * s; }
        return y;
    }

    float[] posOf(Card c) {
        for (int f = 0; f < 4; f++) {
            List<Card> l = found.get(f);
            if (!l.isEmpty() && l.get(l.size() - 1) == c) return new float[]{sx(3 + f), topY};
        }
        if (!waste.isEmpty() && waste.get(waste.size() - 1) == c) return new float[]{sx(1), topY};
        for (int t = 0; t < 7; t++) {
            List<Card> l = tab.get(t);
            int i = l.indexOf(c);
            if (i >= 0) return new float[]{sx(t), ys(l)[i]};
        }
        return null;
    }

    boolean hidden(Card c) { return flyC.contains(c) || (dragging && dragC.contains(c)); }

    Card topVisible(List<Card> l) {
        for (int i = l.size() - 1; i >= 0; i--) if (!hidden(l.get(i))) return l.get(i);
        return null;
    }

    @Override
    protected void onDraw(Canvas cv) {
        long now = SystemClock.uptimeMillis();
        float t = flyC.isEmpty() ? 1f : (now - flyT0) / (float) DUR;
        if (t >= 1f && !flyC.isEmpty()) { flyC.clear(); flyFrom.clear(); }

        Ui.bg(cv, p, W, H);
        if (stock.isEmpty()) drawSlot(cv, sx(0), topY, "↻"); else drawBack(cv, sx(0), topY);
        Card wt = topVisible(waste);
        if (wt == null) drawSlot(cv, sx(1), topY, null);
        else drawFace(cv, sx(1), topY, wt, selSrc == 7, true);
        drawMenuBtn(cv);
        drawUndoBtn(cv);
        for (int f = 0; f < 4; f++) {
            Card ft = topVisible(found.get(f));
            if (ft == null) drawSlot(cv, sx(3 + f), topY, SUITS[f]);
            else drawFace(cv, sx(3 + f), topY, ft, false, true);
        }
        for (int c = 0; c < 7; c++) {
            List<Card> l = tab.get(c);
            if (l.isEmpty()) { drawSlot(cv, sx(c), tabY, null); continue; }
            float[] y = ys(l);
            Card last = topVisible(l);
            for (int i = 0; i < l.size(); i++) {
                Card k = l.get(i);
                if (hidden(k)) continue;
                if (!k.up) drawBack(cv, sx(c), y[i]);
                else drawFace(cv, sx(c), y[i], k, selSrc == c && i >= selIdx, k == last);
            }
        }
        if (!flyC.isEmpty()) {
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            for (int i = 0; i < flyC.size(); i++) {
                float[] to = posOf(flyC.get(i)), from = flyFrom.get(i);
                if (to == null) continue;
                drawFace(cv, from[0] + (to[0] - from[0]) * e, from[1] + (to[1] - from[1]) * e,
                        flyC.get(i), false, i == flyC.size() - 1);
            }
            postInvalidateOnAnimation();
        }
        if (dragging) {
            for (int i = 0; i < dragC.size(); i++)
                drawFace(cv, dragX - gx, dragY - gy + dragOff[i], dragC.get(i), true, i == dragC.size() - 1);
        }
        if (won) {
            cv.drawColor(0xCC000000);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER); p.setTextSize(Math.max(W * 0.11f, dpi.sp(22f)));
            cv.drawText("Победа!", W / 2, H * 0.48f, p);
            p.setTextSize(Math.max(W * 0.06f, dpi.sp(13f)));
            cv.drawText("Нажмите — новая игра", W / 2, H * 0.58f, p);
        }
        if (menu) drawMenu(cv);
    }

    void drawSlot(Canvas cv, float x, float y, String label) {
        r.set(x, y, x + cardW, y + cardH);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(dpi.dp(1f), W * 0.004f));
        p.setColor(0x66FFFFFF);
        cv.drawRoundRect(r, cardW * 0.1f, cardW * 0.1f, p);
        if (label != null) {
            p.setStyle(Paint.Style.FILL); p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(cardW * 0.6f);
            cv.drawText(label, x + cardW / 2, y + cardH * 0.64f, p);
        }
    }

    void drawBack(Canvas cv, float x, float y) {
        r.set(x, y, x + cardW, y + cardH);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(x, y, x + cardW, y + cardH,
                0xFF2D63C9, 0xFF183A85, android.graphics.Shader.TileMode.CLAMP));
        p.setShadowLayer(cardW * 0.08f, 0, cardW * 0.03f, 0x66000000);
        cv.drawRoundRect(r, cardW * 0.1f, cardW * 0.1f, p);
        p.clearShadowLayer(); p.setShader(null);
        p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(dpi.dp(1f), W * 0.004f));
        p.setColor(0xFFFFFFFF);
        cv.drawRoundRect(r, cardW * 0.1f, cardW * 0.1f, p);
    }

    void drawFace(Canvas cv, float x, float y, Card c, boolean sel, boolean full) {
        r.set(x, y, x + cardW, y + cardH);
        p.setStyle(Paint.Style.FILL);
        p.setShader(new android.graphics.LinearGradient(0, y, 0, y + cardH,
                0xFFFFFFFF, 0xFFE9EDF0, android.graphics.Shader.TileMode.CLAMP));
        p.setShadowLayer(cardW * 0.08f, 0, cardW * 0.03f, 0x66000000);
        cv.drawRoundRect(r, cardW * 0.1f, cardW * 0.1f, p);
        p.clearShadowLayer(); p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(sel ? Math.max(dpi.dp(2f), W * 0.012f) : Math.max(dpi.dp(0.8f), W * 0.003f));
        p.setColor(sel ? 0xFFFFC107 : 0xFF444444);
        cv.drawRoundRect(r, cardW * 0.1f, cardW * 0.1f, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(c.red() ? 0xFFD32F2F : 0xFF17202A);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(cardW * 0.37f);
        cv.drawText(RANKS[c.rank()] + SUITS[c.suit()], x + cardW * 0.07f, y + cardW * 0.37f, p);
        if (full) {
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(cardW * 0.72f);
            cv.drawText(SUITS[c.suit()], x + cardW / 2, y + cardH * 0.8f, p);
        }
    }

    void drawMenuBtn(Canvas cv) {
        float cx = sx(2) + cardW / 2, cy = topY + cardH / 2, rad = Math.max(cardW * 0.48f, dpi.dp(11f));
        p.setStyle(Paint.Style.FILL); p.setColor(0x40FFFFFF);
        cv.drawCircle(cx, cy, rad, p);
        p.setColor(0xFFFFFFFF);
        float lw = rad * 1.0f, lh = Math.max(dpi.dp(1.5f), rad * 0.14f);
        for (int i = -1; i <= 1; i++) {
            r.set(cx - lw / 2, cy + i * rad * 0.38f - lh / 2, cx + lw / 2, cy + i * rad * 0.38f + lh / 2);
            cv.drawRect(r, p);
        }
    }

    float undoR() { return Math.max(round ? W * 0.06f : W * 0.045f, dpi.dp(12f)); }

    void drawUndoBtn(Canvas cv) {
        float cx = W / 2f, cy = topY * 0.5f, rad = undoR();
        boolean on = !undo.isEmpty();
        p.setStyle(Paint.Style.FILL);
        p.setColor(on ? 0x40FFFFFF : 0x15FFFFFF);
        cv.drawCircle(cx, cy, rad, p);
        p.setColor(on ? 0xFFFFFFFF : 0x55FFFFFF);
        pa.reset();
        pa.moveTo(cx - rad * 0.55f, cy);
        pa.lineTo(cx - rad * 0.05f, cy - rad * 0.45f);
        pa.lineTo(cx - rad * 0.05f, cy + rad * 0.45f);
        pa.close();
        cv.drawPath(pa, p);
        cv.drawRect(cx - rad * 0.05f, cy - rad * 0.13f, cx + rad * 0.5f, cy + rad * 0.13f, p);
    }

    static final String[] MENU = {"Продолжить", "Новая игра", "Выход"};

    RectF btnRect(int i) {
        float top = H * (0.27f + i * 0.18f);
        float bot = top + H * 0.14f;
        float inset = Math.max(W * 0.2f, dpi.roundInsetX((top + bot) * 0.5f, W, H));
        return new RectF(inset, top, W - inset, bot);
    }

    void drawMenu(Canvas cv) {
        cv.drawColor(0xCC000000);
        int[][] cols = {{0xFF34C46A, 0xFF17803F}, {0xFF2F8CFF, 0xFF1550B8}, {0xFFE0443E, 0xFF8E1B1B}};
        for (int i = 0; i < 3; i++) {
            RectF b = btnRect(i);
            Ui.pill(cv, p, b, MENU[i], cols[i][0], cols[i][1], false,
                    Math.min(b.height() * 0.42f, dpi.sp(16f)));
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) {
            getParent().requestDisallowInterceptTouchEvent(true);
        }
        float x = e.getX(), y = e.getY();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                flyC.clear(); flyFrom.clear();
                downX = x; downY = y; dragging = false;
                pickAt(x, y);
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (!dragging && pSrc >= 0 && Math.hypot(x - downX, y - downY) > slop) startDrag();
                if (dragging) { dragX = x; dragY = y; invalidate(); }
                break;
            case MotionEvent.ACTION_UP:
                if (dragging) { dragX = x; dragY = y; drop(); }
                else if (Math.hypot(x - downX, y - downY) <= slop * 2f) tap(x, y);
                pSrc = -1;
                break;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) { dragX = x; dragY = y; dropBack(); }
                pSrc = -1;
                break;
        }
        return true; // свайпы поглощаются, выход только через меню -> Выход
    }

    int slotAt(float x) {
        if (x < m) return -1;
        int s = (int) ((x - m) / cw);
        return s > 6 ? -1 : s;
    }

    int hitIdx(List<Card> l, float y) {
        float[] ys = ys(l);
        int n = l.size();
        for (int i = n - 1; i >= 0; i--) {
            float bottom = (i == n - 1) ? ys[i] + cardH : ys[i + 1];
            if (y >= ys[i] && y < bottom) return i;
        }
        return -1;
    }

    void pickAt(float x, float y) {
        pSrc = -1; pIdx = -1;
        if (menu || won) return;
        int s = slotAt(x);
        if (s < 0) return;
        if (y >= topY && y <= topY + cardH) {
            if (s == 1 && !waste.isEmpty()) { pSrc = 7; pIdx = waste.size() - 1; }
            return;
        }
        if (y < tabY) return;
        List<Card> l = tab.get(s);
        if (l.isEmpty()) return;
        int idx = hitIdx(l, y);
        if (idx >= 0 && l.get(idx).up) { pSrc = s; pIdx = idx; }
    }

    void startDrag() {
        List<Card> src = pSrc == 7 ? waste : tab.get(pSrc);
        dragC.clear();
        dragC.addAll(src.subList(pIdx, src.size()));
        float[] p0 = posOf(dragC.get(0));
        if (p0 == null) return;
        gx = downX - p0[0]; gy = downY - p0[1];
        for (int i = 0; i < dragC.size() && i < dragOff.length; i++) {
            float[] pi = posOf(dragC.get(i));
            dragOff[i] = pi == null ? 0 : pi[1] - p0[1];
        }
        dragX = downX; dragY = downY;
        selSrc = -1;
        dragging = true;
    }

    List<float[]> dragStarts() {
        List<float[]> st = new ArrayList<>();
        for (int i = 0; i < dragC.size(); i++)
            st.add(new float[]{dragX - gx, dragY - gy + dragOff[i]});
        return st;
    }

    void dropBack() {
        List<float[]> st = dragStarts();
        List<Card> seq = new ArrayList<>(dragC);
        dragging = false;
        selSrc = -1;
        fly(seq, st);
        invalidate();
    }

    void drop() {
        List<float[]> st = dragStarts();
        List<Card> seq = new ArrayList<>(dragC);
        dragging = false;
        selSrc = pSrc; selIdx = pIdx;
        float cx = dragX - gx + cardW / 2, cy = dragY - gy + cardH / 2;
        int s = slotAt(cx);
        boolean ok = false;
        if (s >= 0) {
            if (cy < tabY - cardH * 0.15f) {
                if (seq.size() == 1) ok = tryFound(st);
            } else {
                ok = moveTo(s, st);
            }
        }
        if (!ok) { selSrc = -1; fly(seq, st); }
        invalidate();
    }

    void tap(float x, float y) {
        if (menu) {
            for (int i = 0; i < 3; i++) if (btnRect(i).contains(x, y)) {
                if (i == 0) { menu = false; invalidate(); }
                else if (i == 1) newGame();
                else ((Activity) getContext()).finish();
            }
            return;
        }
        if (won) { newGame(); return; }
        if (Math.hypot(x - W / 2f, y - topY * 0.5f) <= undoR() * 1.5f) { doUndo(); return; }
        int s = slotAt(x);
        if (s < 0) return;
        if (y >= topY && y <= topY + cardH) {
            if (s == 0) drawStock();
            else if (s == 1) {
                if (waste.isEmpty()) return;
                if (selSrc == 7) { if (!autoMove()) deselect(); }
                else select(7, waste.size() - 1);
            }
            else if (s == 2) { menu = true; invalidate(); }
            else if (selSrc >= 0) { if (!tryFound(null)) deselect(); }
            return;
        }
        if (y < tabY) return;
        List<Card> l = tab.get(s);
        if (l.isEmpty()) {
            if (selSrc >= 0 && !moveTo(s, null)) deselect();
            return;
        }
        int idx = hitIdx(l, y);
        if (idx < 0) return;
        Card c = l.get(idx);
        if (!c.up) { if (idx == l.size() - 1) { pushUndo(); c.up = true; selSrc = -1; invalidate(); } return; }
        if (selSrc == s && selIdx == idx) { if (!autoMove()) deselect(); return; }
        if (selSrc >= 0 && selSrc != s && moveTo(s, null)) return;
        select(s, idx);
    }

    void select(int src, int idx) { selSrc = src; selIdx = idx; invalidate(); }
    void deselect() { selSrc = -1; invalidate(); }

    void fly(List<Card> seq, List<float[]> st) {
        if (flyC.isEmpty()) flyT0 = SystemClock.uptimeMillis();
        for (int i = 0; i < seq.size(); i++) { flyC.add(seq.get(i)); flyFrom.add(st.get(i)); }
    }

    List<float[]> startsOf(List<Card> seq) {
        List<float[]> st = new ArrayList<>();
        for (Card c : seq) {
            float[] pos = posOf(c);
            st.add(pos == null ? new float[]{sx(0), topY} : pos);
        }
        return st;
    }

    void drawStock() {
        selSrc = -1;
        if (stock.isEmpty() && waste.isEmpty()) return;
        pushUndo();
        if (!stock.isEmpty()) {
            Card c = stock.remove(stock.size() - 1); c.up = true; waste.add(c);
            List<Card> one = new ArrayList<>(); one.add(c);
            List<float[]> st = new ArrayList<>(); st.add(new float[]{sx(0), topY});
            fly(one, st);
        } else {
            while (!waste.isEmpty()) { Card c = waste.remove(waste.size() - 1); c.up = false; stock.add(c); }
        }
        invalidate();
    }

    boolean canTab(List<Card> col, Card c) {
        if (col.isEmpty()) return true;
        Card t = col.get(col.size() - 1);
        return t.up && t.red() != c.red() && t.rank() == c.rank() + 1;
    }

    boolean moveTo(int d, List<float[]> st) {
        if (selSrc == d) return false;
        boolean fromWaste = selSrc == 7;
        List<Card> src = fromWaste ? waste : tab.get(selSrc);
        int from = fromWaste ? src.size() - 1 : selIdx;
        List<Card> dst = tab.get(d);
        if (from < 0 || from >= src.size() || !canTab(dst, src.get(from))) return false;
        List<Card> seq = new ArrayList<>(src.subList(from, src.size()));
        if (st == null) st = startsOf(seq);
        pushUndo();
        src.subList(from, src.size()).clear();
        dst.addAll(seq);
        int col = fromWaste ? -1 : selSrc;
        fly(seq, st);
        afterMove(col, fromWaste);
        return true;
    }

    boolean tryFound(List<float[]> st) {
        boolean fromWaste = selSrc == 7;
        List<Card> src = fromWaste ? waste : tab.get(selSrc);
        if (src.isEmpty()) return false;
        int from = fromWaste ? src.size() - 1 : selIdx;
        if (from != src.size() - 1) return false;
        Card c = src.get(from);
        List<Card> f = found.get(c.suit());
        if (c.rank() != f.size()) return false;
        List<Card> seq = new ArrayList<>(); seq.add(c);
        if (st == null) st = startsOf(seq);
        pushUndo();
        src.remove(from); f.add(c);
        int col = fromWaste ? -1 : selSrc;
        fly(seq, st);
        afterMove(col, fromWaste);
        return true;
    }

    int[] enc(List<Card> l) {
        int[] a = new int[l.size()];
        for (int i = 0; i < a.length; i++) a[i] = l.get(i).id * 2 + (l.get(i).up ? 1 : 0);
        return a;
    }

    void dec(List<Card> l, int[] a) {
        l.clear();
        for (int v : a) l.add(new Card(v >> 1, (v & 1) == 1));
    }

    void pushUndo() {
        int[][] s = new int[13][];
        s[0] = enc(stock); s[1] = enc(waste);
        for (int i = 0; i < 4; i++) s[2 + i] = enc(found.get(i));
        for (int i = 0; i < 7; i++) s[6 + i] = enc(tab.get(i));
        undo.add(s);
        if (undo.size() > 300) undo.remove(0);
    }

    void doUndo() {
        if (undo.isEmpty()) return;
        int[][] s = undo.remove(undo.size() - 1);
        dec(stock, s[0]); dec(waste, s[1]);
        for (int i = 0; i < 4; i++) dec(found.get(i), s[2 + i]);
        for (int i = 0; i < 7; i++) dec(tab.get(i), s[6 + i]);
        flyC.clear(); flyFrom.clear();
        selSrc = -1; dragging = false; won = false;
        invalidate();
    }

    boolean autoMove() {
        if (selSrc < 0) return false;
        if (tryFound(null)) return true;
        List<Card> src = selSrc == 7 ? waste : tab.get(selSrc);
        int from = selSrc == 7 ? src.size() - 1 : selIdx;
        if (from < 0 || from >= src.size()) return false;
        Card c = src.get(from);
        for (int pass = 0; pass < 2; pass++) {
            for (int d = 0; d < 7; d++) {
                if (d == selSrc) continue;
                List<Card> dst = tab.get(d);
                if ((pass == 0) == dst.isEmpty()) continue;
                if (pass == 1 && selSrc != 7 && from == 0) continue;
                if (canTab(dst, c)) return moveTo(d, null);
            }
        }
        return false;
    }

    void afterMove(int col, boolean fromWaste) {
        selSrc = -1;
        if (col >= 0) {
            List<Card> l = tab.get(col);
            if (!l.isEmpty()) l.get(l.size() - 1).up = true;
        }
        if (fromWaste && waste.isEmpty() && !stock.isEmpty()) {
            Card c = stock.remove(stock.size() - 1); c.up = true; waste.add(c);
            List<Card> one = new ArrayList<>(); one.add(c);
            List<float[]> st = new ArrayList<>(); st.add(new float[]{sx(0), topY});
            fly(one, st);
        }
        int total = 0;
        for (List<Card> f : found) total += f.size();
        if (total == 52) won = true;
        invalidate();
    }
}
