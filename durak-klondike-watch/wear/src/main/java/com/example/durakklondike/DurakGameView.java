package com.example.durakklondike;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

import androidx.core.view.InputDeviceCompat;
import androidx.core.view.MotionEventCompat;
import androidx.core.view.ViewConfigurationCompat;

import java.util.ArrayList;
import java.util.List;

/**
 * Минималистичный игровой экран «Дурак Онлайн» под круглый дисплей Galaxy Watch 4 (450x450 px):
 * - Сверху: козырь, остаток колоды и индикатор хода + кнопка меню ☰.
 * - По центру: карты на столе (атака и защита) с крупными мастями и номиналами.
 * - Снизу: лента карт в руке с прокруткой безелем (RotaryEncoder / onGenericMotionEvent).
 * - Кнопка действия: одна крупная кнопка («Бито», «Взять» или «Пас»).
 */
public class DurakGameView extends View {
    public interface GameCallbacks {
        void onPlayCard(DurakBridge.CardItem card, int targetTableIndex);
        void onActionButtonClicked(String label);
        void onLogoutAndExit();
        void onExitToMainMenu();
    }

    private final GameCallbacks callbacks;
    private final DpiHelper dpi;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final RectF actionBtnRect = new RectF();
    private final RectF menuBtnRect = new RectF();

    private DurakBridge.GameState state = new DurakBridge.GameState();
    private float W, H;
    private float handScrollX = 0f;
    private int selectedHandIdx = -1;
    private boolean showMenu = false;

    private float downX, downY, lastDragX;
    private boolean scrollingHand = false;
    private final int slop;

    public DurakGameView(Context context, GameCallbacks callbacks) {
        super(context);
        this.callbacks = callbacks;
        this.dpi = new DpiHelper(context);
        this.slop = ViewConfiguration.get(context).getScaledTouchSlop();

        // Обязательно для получения событий вращения безеля (RotaryEncoder)
        setFocusable(true);
        setFocusableInTouchMode(true);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        requestFocus();
    }

    @Override
    public void onWindowFocusChanged(boolean hasWindowFocus) {
        super.onWindowFocusChanged(hasWindowFocus);
        if (hasWindowFocus) requestFocus();
    }

    public void updateState(DurakBridge.GameState newState) {
        this.state = newState;
        if (selectedHandIdx >= state.hand.size()) {
            selectedHandIdx = state.hand.isEmpty() ? -1 : state.hand.size() - 1;
        }
        clampHandScroll();
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        W = w;
        H = h;

        // Кнопка меню ☰ в верхней безопасной хорде
        float menuCy = H * 0.14f;
        float menuInset = dpi.roundInsetX(menuCy, W, H);
        float menuRad = Math.max(W * 0.052f, dpi.dp(14f));
        menuBtnRect.set(menuInset, menuCy - menuRad, menuInset + menuRad * 2f, menuCy + menuRad);

        // Крупная кнопка действия в нижней безопасной хорде ("Бито", "Взять", "Пас")
        float actTop = H * 0.80f;
        float actBot = H * 0.93f;
        float actInset = Math.max(W * 0.22f, dpi.roundInsetX((actTop + actBot) * 0.5f, W, H));
        actionBtnRect.set(actInset, actTop, W - actInset, actBot);

        clampHandScroll();
    }

    // ---------- Прокрутка карт в руке БЕЗЕЛЕМ ----------
    @Override
    public boolean onGenericMotionEvent(MotionEvent event) {
        if (event.getAction() == MotionEvent.ACTION_SCROLL &&
                event.isFromSource(InputDeviceCompat.SOURCE_ROTARY_ENCODER)) {
            float axis = -event.getAxisValue(MotionEventCompat.AXIS_SCROLL);
            float factor = ViewConfigurationCompat.getScaledHorizontalScrollFactor(
                    ViewConfiguration.get(getContext()), getContext());
            if (factor <= 0f) factor = dpi.dp(44f);
            handScrollX += axis * factor;
            clampHandScroll();
            autoSelectCenterCard();
            invalidate();
            return true;
        }
        return super.onGenericMotionEvent(event);
    }

    private float handCardW() {
        return Math.max(W * 0.145f, dpi.dp(32f));
    }

    private float handCardH() {
        return handCardW() * 1.36f;
    }

    private float handStep() {
        return handCardW() * 0.82f;
    }

    private void clampHandScroll() {
        int n = state.hand.size();
        if (n <= 1) {
            handScrollX = 0f;
            return;
        }
        float maxScroll = (n - 1) * handStep() * 0.5f;
        if (handScrollX < -maxScroll) handScrollX = -maxScroll;
        if (handScrollX > maxScroll) handScrollX = maxScroll;
    }

    private void autoSelectCenterCard() {
        int n = state.hand.size();
        if (n == 0) {
            selectedHandIdx = -1;
            return;
        }
        float step = handStep();
        float startX = W * 0.5f - ((n - 1) * step) * 0.5f - handScrollX;
        int bestIdx = 0;
        float bestDist = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float cx = startX + i * step;
            float dist = Math.abs(cx - W * 0.5f);
            if (dist < bestDist) {
                bestDist = dist;
                bestIdx = i;
            }
        }
        selectedHandIdx = bestIdx;
    }

    // ---------- Отрисовка круглого экрана 450x450 ----------
    @Override
    protected void onDraw(Canvas cv) {
        cv.drawColor(0xFF0A472A);

        drawTopHud(cv);
        drawCenterTable(cv);
        drawBottomHand(cv);
        drawActionButton(cv);

        if (showMenu) {
            drawPauseMenu(cv);
        }
    }

    /**
     * Верхняя зона: козырь, остаток колоды и индикатор хода.
     */
    private void drawTopHud(Canvas cv) {
        // Кнопка меню ☰ слева сверху
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFF1E2D2F);
        cv.drawOval(menuBtnRect, p);
        p.setColor(0xFFFFFFFF);
        float cx = menuBtnRect.centerX(), cy = menuBtnRect.centerY();
        float lw = menuBtnRect.width() * 0.48f, lh = Math.max(dpi.dp(1.5f), menuBtnRect.height() * 0.08f);
        for (int i = -1; i <= 1; i++) {
            r.set(cx - lw * 0.5f, cy + i * lh * 2.4f - lh * 0.5f, cx + lw * 0.5f, cy + i * lh * 2.4f + lh * 0.5f);
            cv.drawRect(r, p);
        }

        // Козырь и остаток колоды по центру сверху
        float trumpW = Math.max(W * 0.085f, dpi.dp(18f));
        float trumpH = trumpW * 1.32f;
        float trumpX = W * 0.36f;
        float trumpY = H * 0.065f;

        if (state.trumpCard != null && state.deckCount > 0) {
            drawMiniCard(cv, trumpX, trumpY, trumpW, trumpH, state.trumpCard, false);
        } else {
            // Колода пуста — рисуем крупный символ козырной масти
            String[] suits = {"♠", "♥", "♦", "♣"};
            int s = Math.max(0, Math.min(3, state.trumpSuit));
            p.setStyle(Paint.Style.FILL);
            p.setColor((s == 1 || s == 2) ? 0xFFFF5252 : 0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(W * 0.08f, dpi.sp(18f)));
            cv.drawText(suits[s], trumpX + trumpW * 0.5f, trumpY + trumpH * 0.78f, p);
        }

        // Остаток колоды и карты соперника
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(Math.min(W * 0.048f, dpi.sp(12f)));
        cv.drawText("Кол: " + state.deckCount + "  Соп: " + state.opponentCards,
                trumpX + trumpW + dpi.dp(6f), trumpY + trumpH * 0.68f, p);

        // Индикатор хода (плашка прямо под козырем)
        float indY = H * 0.225f;
        float indInset = Math.max(W * 0.18f, dpi.roundInsetX(indY, W, H));
        r.set(indInset, indY - dpi.dp(11f), W - indInset, indY + dpi.dp(11f));
        p.setStyle(Paint.Style.FILL);
        p.setColor(state.isMyTurn ? 0xFF1B5E20 : 0x88102027);
        cv.drawRoundRect(r, r.height() * 0.5f, r.height() * 0.5f, p);

        p.setColor(state.isMyTurn ? 0xFFFFEB3B : 0xFFCFD8DC);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(W * 0.044f, dpi.sp(11f)));
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(state.statusIndicator, r.centerX(), r.centerY() - (fm.ascent + fm.descent) * 0.5f, p);
    }

    /**
     * Центральная зона: карты на столе (атака и защита) с крупными мастями и номиналами.
     */
    private void drawCenterTable(Canvas cv) {
        float tableCenterY = H * 0.42f;
        List<DurakBridge.TablePair> pairs = state.table;

        if (pairs.isEmpty()) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x66FFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(W * 0.046f, dpi.sp(11f)));
            cv.drawText("Стол пуст", W * 0.5f, tableCenterY + dpi.dp(4f), p);
            return;
        }

        int count = Math.min(6, pairs.size());
        float safeHalf = (W * 0.5f) - dpi.roundInsetX(tableCenterY, W, H);
        float availW = safeHalf * 2f;
        float cardW = Math.min(W * 0.155f, (availW - dpi.dp(6f) * (count - 1)) / Math.max(1, count));
        cardW = Math.max(cardW, dpi.dp(28f));
        float cardH = cardW * 1.35f;
        float gap = dpi.dp(5f);
        float totalW = count * cardW + (count - 1) * gap;
        float startX = (W - totalW) * 0.5f;
        float topY = tableCenterY - cardH * 0.5f;

        for (int i = 0; i < count; i++) {
            DurakBridge.TablePair pair = pairs.get(i);
            float x = startX + i * (cardW + gap);
            boolean highlightTarget = state.isMyTurn && state.isDefending && pair.defense == null && selectedHandIdx >= 0;
            drawLargeCard(cv, x, topY, cardW, cardH, pair.attack, highlightTarget);
            if (pair.defense != null) {
                drawLargeCard(cv, x + cardW * 0.16f, topY + cardH * 0.18f, cardW, cardH, pair.defense, false);
            }
        }
    }

    /**
     * Нижняя зона: лента карт в руке с прокруткой безелем.
     */
    private void drawBottomHand(Canvas cv) {
        int n = state.hand.size();
        float handBaseY = H * 0.57f;
        if (n == 0) {
            p.setStyle(Paint.Style.FILL);
            p.setColor(0x66FFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(W * 0.044f, dpi.sp(11f)));
            cv.drawText("Нет карт в руке", W * 0.5f, handBaseY + dpi.dp(20f), p);
            return;
        }

        float cw = handCardW();
        float ch = handCardH();
        float step = handStep();
        float startX = W * 0.5f - ((n - 1) * step) * 0.5f - handScrollX;

        for (int i = 0; i < n; i++) {
            float cx = startX + i * step;
            float left = cx - cw * 0.5f;
            if (left + cw < 0 || left > W) continue;
            boolean isSel = (i == selectedHandIdx);
            float top = isSel ? handBaseY - dpi.dp(8f) : handBaseY;
            drawLargeCard(cv, left, top, cw, ch, state.hand.get(i), isSel);
        }
    }

    /**
     * Крупная кнопка действия внизу («Бито», «Взять» или «Пас»).
     */
    private void drawActionButton(Canvas cv) {
        String label = state.actionButtonLabel;
        if (label == null || label.trim().isEmpty()) return;

        float rad = actionBtnRect.height() * 0.5f;
        p.setStyle(Paint.Style.FILL);
        int bg = "Взять".equalsIgnoreCase(label) ? 0xFFD84315 : 0xFFF9A825;
        p.setColor(bg);
        cv.drawRoundRect(actionBtnRect, rad, rad, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(1.5f, dpi.dp(1.2f)));
        p.setColor(0xFFFFFFFF);
        cv.drawRoundRect(actionBtnRect, rad, rad, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor("Взять".equalsIgnoreCase(label) ? 0xFFFFFFFF : 0xFF111111);
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(Math.min(actionBtnRect.height() * 0.48f, dpi.sp(16f)));
        Paint.FontMetrics fm = p.getFontMetrics();
        cv.drawText(label, actionBtnRect.centerX(),
                actionBtnRect.centerY() - (fm.ascent + fm.descent) * 0.5f, p);
    }

    private void drawLargeCard(Canvas cv, float x, float y, float w, float h, DurakBridge.CardItem c, boolean selected) {
        r.set(x, y, x + w, y + h);
        float corner = w * 0.13f;

        p.setStyle(Paint.Style.FILL);
        p.setColor(0xFFFFFFFF);
        cv.drawRoundRect(r, corner, corner, p);

        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(selected ? Math.max(dpi.dp(2.2f), w * 0.06f) : Math.max(dpi.dp(1f), w * 0.025f));
        p.setColor(selected ? 0xFFFFC107 : 0xFF333333);
        cv.drawRoundRect(r, corner, corner, p);

        p.setStyle(Paint.Style.FILL);
        p.setColor(c.isRed() ? 0xFFC62828 : 0xFF1A1A1A);

        // Крупный номинал сверху слева
        p.setTextAlign(Paint.Align.LEFT);
        p.setTextSize(w * 0.42f);
        cv.drawText(c.rankLabel(), x + w * 0.10f, y + w * 0.42f, p);

        // Крупная масть по центру снизу
        p.setTextAlign(Paint.Align.CENTER);
        p.setTextSize(w * 0.64f);
        cv.drawText(c.suitLabel(), x + w * 0.52f, y + h * 0.84f, p);
    }

    private void drawMiniCard(Canvas cv, float x, float y, float w, float h, DurakBridge.CardItem c, boolean selected) {
        drawLargeCard(cv, x, y, w, h, c, selected);
    }

    // ---------- Меню паузы (выход только через кнопку "Выход") ----------
    private static final String[] MENU_ITEMS = {"Продолжить", "Сменить аккаунт", "Выход"};

    private RectF menuItemRect(int idx) {
        float top = H * (0.26f + idx * 0.18f);
        float bot = top + H * 0.14f;
        float inset = Math.max(W * 0.18f, dpi.roundInsetX((top + bot) * 0.5f, W, H));
        return new RectF(inset, top, W - inset, bot);
    }

    private void drawPauseMenu(Canvas cv) {
        cv.drawColor(0xE0000000);
        for (int i = 0; i < MENU_ITEMS.length; i++) {
            RectF b = menuItemRect(i);
            p.setStyle(Paint.Style.FILL);
            p.setColor(i == 2 ? 0xFFB71C1C : 0xFF37474F);
            cv.drawRoundRect(b, b.height() * 0.5f, b.height() * 0.5f, p);

            p.setColor(0xFFFFFFFF);
            p.setTextAlign(Paint.Align.CENTER);
            p.setTextSize(Math.min(b.height() * 0.38f, dpi.sp(14f)));
            Paint.FontMetrics fm = p.getFontMetrics();
            cv.drawText(MENU_ITEMS[i], b.centerX(), b.centerY() - (fm.ascent + fm.descent) * 0.5f, p);
        }
    }

    // ---------- Обработка касаний ----------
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
                lastDragX = x;
                scrollingHand = (!showMenu && y >= H * 0.53f && y <= H * 0.78f);
                break;

            case MotionEvent.ACTION_MOVE:
                if (scrollingHand && Math.abs(x - downX) > slop) {
                    handScrollX -= (x - lastDragX);
                    lastDragX = x;
                    clampHandScroll();
                    autoSelectCenterCard();
                    invalidate();
                }
                break;

            case MotionEvent.ACTION_UP:
                if (Math.hypot(x - downX, y - downY) <= slop * 2f) {
                    handleTap(x, y);
                }
                scrollingHand = false;
                break;

            case MotionEvent.ACTION_CANCEL:
                scrollingHand = false;
                break;
        }
        return true; // Свайп-выход заблокирован
    }

    private void handleTap(float x, float y) {
        if (showMenu) {
            for (int i = 0; i < MENU_ITEMS.length; i++) {
                if (menuItemRect(i).contains(x, y)) {
                    if (i == 0) {
                        showMenu = false;
                        invalidate();
                    } else if (i == 1) {
                        callbacks.onLogoutAndExit();
                    } else if (i == 2) {
                        callbacks.onExitToMainMenu();
                    }
                    return;
                }
            }
            return;
        }

        // 1. Кнопка меню ☰
        if (Math.hypot(x - menuBtnRect.centerX(), y - menuBtnRect.centerY()) <= menuBtnRect.width() * 0.8f) {
            showMenu = true;
            invalidate();
            return;
        }

        // 2. Крупная кнопка действия («Бито», «Взять», «Пас»)
        if (state.actionButtonLabel != null && !state.actionButtonLabel.isEmpty()
                && actionBtnRect.contains(x, y)) {
            callbacks.onActionButtonClicked(state.actionButtonLabel);
            return;
        }

        // 3. Тап по карте в руке
        int n = state.hand.size();
        if (n > 0 && y >= H * 0.53f && y <= H * 0.78f) {
            float cw = handCardW();
            float step = handStep();
            float startX = W * 0.5f - ((n - 1) * step) * 0.5f - handScrollX;
            for (int i = n - 1; i >= 0; i--) {
                float cx = startX + i * step;
                if (x >= cx - cw * 0.5f && x <= cx + cw * 0.5f) {
                    if (selectedHandIdx == i && state.isMyTurn) {
                        // Повторный тап по выбранной карте — сразу ходим/бьём первую неотбитую карту
                        int target = firstOpenTableIndex();
                        callbacks.onPlayCard(state.hand.get(i), target);
                    } else {
                        selectedHandIdx = i;
                        invalidate();
                    }
                    return;
                }
            }
        }

        // 4. Тап по центральной зоне стола (отбить конкретную карту или походить выбранной)
        if (y >= H * 0.28f && y <= H * 0.53f && selectedHandIdx >= 0 && selectedHandIdx < n && state.isMyTurn) {
            int target = hitTablePairIndex(x);
            callbacks.onPlayCard(state.hand.get(selectedHandIdx), target);
        }
    }

    private int firstOpenTableIndex() {
        for (int i = 0; i < state.table.size(); i++) {
            if (state.table.get(i).defense == null) return i;
        }
        return -1;
    }

    private int hitTablePairIndex(float x) {
        int count = Math.min(6, state.table.size());
        if (count == 0) return -1;
        float slice = W / (float) count;
        int idx = (int) (x / slice);
        return Math.max(0, Math.min(count - 1, idx));
    }
}
