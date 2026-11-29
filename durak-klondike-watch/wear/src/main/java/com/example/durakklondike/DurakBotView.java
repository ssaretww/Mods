package com.example.durakklondike;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.core.view.InputDeviceCompat;
import androidx.core.view.MotionEventCompat;
import androidx.core.view.ViewConfigurationCompat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Офлайн-Дурак против бота для круглого экрана часов.
 * Верх: статус, козырь, колода. Центр: стол (атака/защита). Низ: рука (свайп или безель).
 * Ход: тап по карте или перетаскивание карты на стол (при защите — на нужную карту).
 */
public class DurakBotView extends View {
    private static final long FLY = 230, BOT_DELAY = 700;

    private final DurakEngine eng = new DurakEngine(new Random());
    private final DpiHelper dpi;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF actionRect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int slop;

    private float W, H, tcw, tch, hcw, hch, handY;
    private float handScroll = 0f;
    private boolean menu = false;
    private String status = "";
    private final RectF[] menuRects = {new RectF(), new RectF(), new RectF()};

    // касания
    private float downX, downY, lastX;
    private int downCard = -1;
    private boolean scrolling, dragging, downOnAction, downOnMenu;
    private float dragX, dragY;
    private DurakEngine.Card dragCard;

    // анимация полёта карт на стол
    private final List<DurakEngine.Card> flyC = new ArrayList<>();
    private final List<float[]> flyFrom = new ArrayList<>();
    private final List<Long> flyT0 = new ArrayList<>();

    private final Runnable tick = new Runnable() {
        @Override public void run() { advance(); }
    };

    public DurakBotView(Context c) {
        super(c);
        dpi = new DpiHelper(c);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setFocusable(true);
        setFocusableInTouchMode(true);
        announceStart();
        schedule(BOT_DELAY);
    }

    private void announceStart() {
        status = "Бот: " + DurakEngine.LEVELS[eng.difficulty] + ". "
                + (eng.attacker == DurakEngine.HUMAN ? "Ваш ход" : "Ходит бот");
    }

    private void newGame() {
        eng.newGame();
        flyC.clear(); flyFrom.clear(); flyT0.clear();
        handScroll = 0; menu = false;
        announceStart();
        schedule(BOT_DELAY);
        invalidate();
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void schedule(long delay) {
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, delay);
    }

    /** Один шаг автоматики: завершение раунда или ход бота. */
    private void advance() {
        if (eng.over) { refreshStatus(); invalidate(); return; }
        if (menu) { schedule(300); return; }
        if (eng.autoFinish()) { refreshStatus(); invalidate(); schedule(BOT_DELAY); return; }
        if (eng.actor() == DurakEngine.BOT) {
            int before = eng.table.size();
            List<DurakEngine.Pair> snapshot = new ArrayList<>(eng.table);
            if (eng.botStep()) {
                markNewTableCards(snapshot, true);
                refreshStatus();
                invalidate();
                schedule(BOT_DELAY);
                return;
            }
        }
        refreshStatus();
        invalidate();
    }

    private void markNewTableCards(List<DurakEngine.Pair> old, boolean fromBot) {
        for (DurakEngine.Pair pr : eng.table) {
            boolean known = false;
            for (DurakEngine.Pair o : old) if (o == pr) { known = true; if (o.def == null && pr.def != null) startFly(pr.def, W / 2f, -hch); }
            if (!known) startFly(pr.atk, W / 2f, -hch);
        }
    }

    private void startFly(DurakEngine.Card c, float fx, float fy) {
        flyC.add(c); flyFrom.add(new float[]{fx, fy}); flyT0.add(SystemClock.uptimeMillis());
        postInvalidateOnAnimation();
    }

    private void refreshStatus() {
        if (eng.over) {
            status = eng.winner == -1 ? "Ничья" : (eng.winner == DurakEngine.HUMAN ? "Вы победили!" : "Вы — дурак");
            return;
        }
        int a = eng.actor();
        if (a == DurakEngine.BOT) { status = "Бот думает…"; return; }
        if (eng.attacker == DurakEngine.HUMAN) {
            if (eng.table.isEmpty()) status = "Ваш ход";
            else if (eng.taking) status = "Бот берёт — подкиньте";
            else status = "Подкиньте или «Бито»";
        } else status = eng.canTransferAny() ? "Отбейте или переведите" : "Отбивайтесь";
    }

    private String actionLabel() {
        if (eng.over || eng.actor() != DurakEngine.HUMAN) return null;
        if (eng.attacker == DurakEngine.HUMAN) {
            if (eng.table.isEmpty()) return null;
            return eng.taking ? "Пас" : "Бито";
        }
        return "Взять";
    }

    private List<DurakEngine.Card> hand() {
        List<DurakEngine.Card> h = new ArrayList<>(eng.hands.get(DurakEngine.HUMAN));
        Collections.sort(h, new Comparator<DurakEngine.Card>() {
            @Override public int compare(DurakEngine.Card a, DurakEngine.Card b) {
                int ka = (a.suit == eng.trump ? 100 : 0) + a.rank;
                int kb = (b.suit == eng.trump ? 100 : 0) + b.rank;
                return ka - kb;
            }
        });
        return h;
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        W = w; H = h;
        tcw = W * 0.125f; tch = tcw * 1.4f;
        hcw = W * 0.145f; hch = hcw * 1.4f;
        handY = H * 0.70f;
        float aw = W * 0.40f, ah = H * 0.095f;
        actionRect.set(W / 2f - aw / 2f, H * 0.575f, W / 2f + aw / 2f, H * 0.575f + ah);
        for (int i = 0; i < 3; i++) {
            float top = H * (0.27f + i * 0.18f), bot = top + H * 0.14f;
            float inset = Math.max(W * 0.2f, dpi.roundInsetX((top + bot) * 0.5f, W, H));
            menuRects[i].set(inset, top, W - inset, bot);
        }
    }

    private float menuCx() { return W * 0.16f; }
    private float menuCy() { return actionRect.centerY(); }
    private float menuR() { return Math.max(W * 0.045f, dpi.dp(11f)); }

    private float[] pairPos(int i) {
        float sp = W * 0.175f;
        int col = i % 3, row = i / 3;
        float x = W / 2f + (col - 1) * sp - tcw / 2f - tcw * 0.1f;
        float y = H * 0.19f + row * (tch + H * 0.03f);
        return new float[]{x, y};
    }

    // ---- рука ----
    private float handStep(int n) { return n <= 1 ? 0 : Math.min(hcw * 0.72f, (W * 0.84f - hcw) / (n - 1)); }

    private float handWidth(int n) { return n == 0 ? 0 : handStep(n) * (n - 1) + hcw; }

    private float handX0(int n) {
        float tw = handWidth(n);
        float minStep = hcw * 0.45f;
        float needed = minStep * (n - 1) + hcw;
        if (needed <= W * 0.88f) return (W - tw) / 2f;
        return W * 0.06f + handScroll;
    }

    private float handStepEff(int n) {
        if (n <= 1) return 0;
        float norm = handStep(n);
        float minStep = hcw * 0.45f;
        return Math.max(minStep, norm);
    }

    private float handLeft(int n) {
        float step = handStepEff(n);
        float tw = step * (n - 1) + hcw;
        if (tw <= W * 0.88f) return (W - tw) / 2f;
        float minScroll = -(tw - W * 0.88f);
        handScroll = Math.max(minScroll, Math.min(0, handScroll));
        return W * 0.06f + handScroll;
    }

    private int handIndexAt(float x, float y, int n) {
        if (y < handY - hch * 0.2f || y > handY + hch + dpi.dp(4f)) return -1;
        float step = handStepEff(n), left = handLeft(n);
        for (int i = n - 1; i >= 0; i--) {
            float cx = left + i * step;
            float right = (i == n - 1) ? cx + hcw : cx + step;
            if (x >= cx && x <= right) return i;
        }
        return -1;
    }

    // ---- рисование ----
    @Override
    protected void onDraw(Canvas cv) {
        Ui.bg(cv, p, W, H);
        drawTop(cv);
        drawTable(cv);
        drawAction(cv);
        drawHand(cv);
        if (dragging && dragCard != null) drawFace(cv, dragX - hcw / 2f, dragY - hch * 0.6f, dragCard, hcw, hch, true);
        if (eng.over) {
            cv.drawColor(0xCC000000);
            p.setStyle(Paint.Style.FILL); p.setColor(0xFFFFD24A); p.setTextAlign(Paint.Align.CENTER);
            p.setFakeBoldText(true);
            p.setTextSize(Math.max(W * 0.085f, dpi.sp(18f)));
            cv.drawText(status, W / 2f, H * 0.46f, p);
            p.setFakeBoldText(false); p.setColor(0xFFFFFFFF);
            p.setTextSize(Math.max(W * 0.05f, dpi.sp(12f)));
            cv.drawText("Нажмите — новая игра", W / 2f, H * 0.57f, p);
        }
        if (menu) drawMenu(cv);
        if (!flyC.isEmpty()) postInvalidateOnAnimation();
    }

    private void drawTop(Canvas cv) {
        p.setStyle(Paint.Style.FILL);
        p.setTextAlign(Paint.Align.CENTER);
        p.setColor(0xFFE0F2F1);
        p.setFakeBoldText(true);
        p.setTextSize(Math.min(W * 0.052f, dpi.sp(13f)));
        cv.drawText(status, W / 2f, H * 0.085f, p);
        p.setFakeBoldText(false);

        String info = "  колода " + eng.deck.size() + "  ·  бот " + eng.hands.get(DurakEngine.BOT).size();
        p.setTextSize(Math.min(W * 0.045f, dpi.sp(11f)));
        String suit = new DurakEngine.Card(6, eng.trump).suitLabel();
        float wInfo = p.measureText(info);
        p.setTextSize(Math.min(W * 0.065f, dpi.sp(16f)));
        float wSuit = p.measureText(suit);
        float x0 = W / 2f - (wInfo + wSuit) / 2f;
        p.setTextAlign(Paint.Align.LEFT);
        p.setColor(eng.trump == 1 || eng.trump == 2 ? 0xFFFF8A80 : 0xFFFFFFFF);
        cv.drawText(suit, x0, H * 0.145f, p);
        p.setColor(0xFF9FD3BB);
        p.setTextSize(Math.min(W * 0.045f, dpi.sp(11f)));
        cv.drawText(info, x0 + wSuit, H * 0.145f, p);
    }

    private float[] flightPos(DurakEngine.Card c, float tx, float ty) {
        for (int i = 0; i < flyC.size(); i++) {
            if (flyC.get(i) != c) continue;
            float t = (SystemClock.uptimeMillis() - flyT0.get(i)) / (float) FLY;
            if (t >= 1f) { flyC.remove(i); flyFrom.remove(i); flyT0.remove(i); return new float[]{tx, ty}; }
            float e = 1f - (1f - t) * (1f - t) * (1f - t);
            float[] f = flyFrom.get(i);
            return new float[]{f[0] + (tx - f[0]) * e, f[1] + (ty - f[1]) * e};
        }
        return new float[]{tx, ty};
    }

    private void drawTable(Canvas cv) {
        for (int i = 0; i < eng.table.size(); i++) {
            DurakEngine.Pair pr = eng.table.get(i);
            float[] pos = pairPos(i);
            float[] a = flightPos(pr.atk, pos[0], pos[1]);
            drawFace(cv, a[0], a[1], pr.atk, tcw, tch, false);
            if (pr.def != null) {
                float[] d = flightPos(pr.def, pos[0] + tcw * 0.28f, pos[1] + tch * 0.16f);
                drawFace(cv, d[0], d[1], pr.def, tcw, tch, false);
            }
        }
    }

    private void drawAction(Canvas cv) {
        // кнопка меню
        p.setStyle(Paint.Style.FILL); p.setColor(0x40FFFFFF);
        cv.drawCircle(menuCx(), menuCy(), menuR(), p);
        p.setColor(0xFFFFFFFF);
        float lw = menuR(), lh = Math.max(dpi.dp(1.5f), menuR() * 0.14f);
        for (int i = -1; i <= 1; i++) {
            r.set(menuCx() - lw / 2, menuCy() + i * menuR() * 0.38f - lh / 2,
                  menuCx() + lw / 2, menuCy() + i * menuR() * 0.38f + lh / 2);
            cv.drawRect(r, p);
        }
        String lbl = actionLabel();
        if (lbl == null) return;
        boolean take = "Взять".equals(lbl);
        Ui.pill(cv, p, actionRect, lbl, take ? 0xFFE0443E : 0xFF34C46A, take ? 0xFF8E1B1B : 0xFF17803F,
                downOnAction, Math.min(actionRect.height() * 0.46f, dpi.sp(15f)));
    }

    private void drawHand(Canvas cv) {
        List<DurakEngine.Card> h = hand();
        int n = h.size();
        float step = handStepEff(n), left = handLeft(n);
        for (int i = 0; i < n; i++) {
            DurakEngine.Card c = h.get(i);
            if (dragging && c == dragCard) continue;
            float lift = (downCard == i && !dragging && !scrolling) ? -hch * 0.12f : 0f;
            drawFace(cv, left + i * step, handY + lift, c, hcw, hch, false);
        }
    }

    private void drawFace(Canvas cv, float x, float y, DurakEngine.Card c, float w, float h, boolean glow) {
        r.set(x, y, x + w, y + h);
        float rad = w * 0.1f;
        p.setStyle(Paint.Style.FILL);
        p.setShader(new LinearGradient(0, y, 0, y + h, 0xFFFFFFFF, 0xFFE9EDF0, Shader.TileMode.CLAMP));
        cv.drawRoundRect(r, rad, rad, p);
        p.setShader(null);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(glow ? Math.max(dpi.dp(2f), W * 0.01f) : Math.max(dpi.dp(0.8f), W * 0.003f));
        p.setColor(glow ? 0xFFFFC107 : (c.suit == eng.trump ? 0xFFE0A800 : 0xFF444444));
        cv.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(c.red() ? 0xFFD32F2F : 0xFF17202A);
        p.setTextAlign(Paint.Align.LEFT);
        p.setFakeBoldText(true);
        p.setTextSize(w * 0.36f);
        cv.drawText(c.rankLabel(), x + w * 0.07f, y + w * 0.36f, p);
        p.setFakeBoldText(false);
        p.setTextSize(w * 0.30f);
        cv.drawText(c.suitLabel(), x + w * 0.07f, y + w * 0.64f, p);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(w * 0.62f);
        cv.drawText(c.suitLabel(), x + w * 0.58f, y + h * 0.86f, p);
    }

    private void drawMenu(Canvas cv) {
        cv.drawColor(0xCC000000);
        String[] names = {"Продолжить", "Новая игра", "Выход"};
        int[][] cols = {{0xFF34C46A, 0xFF17803F}, {0xFF2F8CFF, 0xFF1550B8}, {0xFFE0443E, 0xFF8E1B1B}};
        for (int i = 0; i < 3; i++)
            Ui.pill(cv, p, menuRects[i], names[i], cols[i][0], cols[i][1], false,
                    Math.min(menuRects[i].height() * 0.42f, dpi.sp(16f)));
    }

    // ---- действия игрока ----
    private void playCard(DurakEngine.Card c, float fromX, float fromY, float dropX, float dropY) {
        if (eng.actor() != DurakEngine.HUMAN) return;
        List<DurakEngine.Pair> snap = new ArrayList<>(eng.table);
        boolean ok;
        if (eng.attacker == DurakEngine.HUMAN) {
            ok = eng.attack(c);
            if (ok) startFly(c, fromX, fromY);
        } else {
            int idx = -1;
            boolean onPair = false;
            if (dropY >= 0) {
                for (int i = 0; i < eng.table.size(); i++) {
                    float[] pos = pairPos(i);
                    if (dropX >= pos[0] - tcw * 0.2f && dropX <= pos[0] + tcw * 1.4f
                            && dropY >= pos[1] - tch * 0.1f && dropY <= pos[1] + tch * 1.3f) {
                        onPair = true;
                        if (eng.table.get(i).def == null && eng.beats(eng.table.get(i).atk, c)) { idx = i; break; }
                    }
                }
            }
            // перетащили на пустое место стола — перевод (если можно)
            if (dropY >= 0 && !onPair && eng.canTransfer(c)) {
                ok = eng.transfer(c);
            } else {
                if (idx < 0) idx = eng.firstBeatable(c);
                if (idx >= 0) ok = eng.defend(idx, c);
                else ok = eng.transfer(c); // побить нечем — пробуем перевести
            }
            if (ok) startFly(c, fromX, fromY);
        }
        if (!ok) { status = "Так нельзя"; invalidate(); handler.postDelayed(new Runnable() {
            @Override public void run() { refreshStatus(); invalidate(); } }, 900); return; }
        refreshStatus();
        invalidate();
        schedule(BOT_DELAY);
    }

    private void pressAction() {
        String l = actionLabel();
        if (l == null) return;
        if ("Взять".equals(l)) eng.take(); else eng.done();
        refreshStatus();
        invalidate();
        schedule(400);
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
        float x = e.getX(), y = e.getY();
        List<DurakEngine.Card> h = hand();
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = x; downY = y; lastX = x;
                scrolling = false; dragging = false; dragCard = null;
                downOnAction = actionLabel() != null && actionRect.contains(x, y);
                downOnMenu = Math.hypot(x - menuCx(), y - menuCy()) <= menuR() * 1.5f;
                downCard = (menu || eng.over) ? -1 : handIndexAt(x, y, h.size());
                invalidate();
                break;
            case MotionEvent.ACTION_MOVE:
                if (downCard >= 0 && !dragging && !scrolling) {
                    float dx = x - downX, dy = y - downY;
                    if (Math.hypot(dx, dy) > slop) {
                        if (Math.abs(dy) > Math.abs(dx) && dy < 0) {
                            dragging = true; dragCard = h.get(downCard);
                        } else scrolling = true;
                    }
                }
                if (scrolling) { handScroll += x - lastX; invalidate(); }
                if (dragging) { dragX = x; dragY = y; invalidate(); }
                lastX = x;
                break;
            case MotionEvent.ACTION_UP:
                handleUp(x, y, h);
                break;
            case MotionEvent.ACTION_CANCEL:
                dragging = false; scrolling = false; downCard = -1; downOnAction = false; invalidate();
                break;
        }
        return true;
    }

    private void handleUp(float x, float y, List<DurakEngine.Card> h) {
        boolean moved = Math.hypot(x - downX, y - downY) > slop * 2f;
        if (menu) {
            for (int i = 0; i < 3; i++) if (menuRects[i].contains(x, y)) {
                if (i == 0) menu = false;
                else if (i == 1) newGame();
                else ((android.app.Activity) getContext()).finish();
            }
            clearTouch(); invalidate(); return;
        }
        if (eng.over) { if (!moved) newGame(); clearTouch(); return; }
        if (dragging && dragCard != null) {
            DurakEngine.Card c = dragCard;
            boolean toTable = y < handY - hch * 0.3f;
            dragging = false;
            if (toTable) playCard(c, x - hcw / 2f, y - hch * 0.6f, x, y);
            clearTouch(); invalidate(); return;
        }
        if (!scrolling && !moved) {
            if (downOnAction && actionRect.contains(x, y)) pressAction();
            else if (downOnMenu && Math.hypot(x - menuCx(), y - menuCy()) <= menuR() * 1.5f) menu = true;
            else if (downCard >= 0 && downCard < h.size()) {
                float step = handStepEff(h.size()), left = handLeft(h.size());
                playCard(h.get(downCard), left + downCard * step, handY, -1, -1);
            }
        }
        clearTouch(); invalidate();
    }

    private void clearTouch() { downCard = -1; scrolling = false; dragging = false; dragCard = null; downOnAction = false; downOnMenu = false; }

    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_SCROLL
                && event.isFromSource(InputDeviceCompat.SOURCE_ROTARY_ENCODER)) {
            float axis = -event.getAxisValue(MotionEventCompat.AXIS_SCROLL);
            float factor = ViewConfigurationCompat.getScaledHorizontalScrollFactor(
                    ViewConfiguration.get(getContext()), getContext());
            if (factor <= 0f) factor = dpi.dp(44f);
            handScroll -= axis * factor;
            invalidate();
            return true;
        }
        return super.onGenericMotionEvent(event);
    }
}
