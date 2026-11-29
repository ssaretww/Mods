package com.example.durakklondike;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Дурак (подкидной, 36 карт) против бота. Чистая логика без Android-зависимостей.
 * Игроки: 0 — человек, 1 — бот. Сложность бота (0 лёгкий, 1 средний, 2 сложный) выбирается случайно.
 */
public final class DurakEngine {
    public static final int HUMAN = 0, BOT = 1;
    public static final String[] LEVELS = {"лёгкий", "средний", "сложный"};

    public static final class Card {
        public final int rank; // 6..14 (11=J, 12=Q, 13=K, 14=A)
        public final int suit; // 0=♠ 1=♥ 2=♦ 3=♣
        Card(int rank, int suit) { this.rank = rank; this.suit = suit; }
        public boolean red() { return suit == 1 || suit == 2; }
        public String rankLabel() {
            switch (rank) { case 11: return "J"; case 12: return "Q"; case 13: return "K"; case 14: return "A"; default: return String.valueOf(rank); }
        }
        public String suitLabel() { return new String[]{"♠", "♥", "♦", "♣"}[suit]; }
    }

    public static final class Pair {
        public final Card atk; public Card def;
        Pair(Card a) { atk = a; }
    }

    private final Random rnd;
    public final List<Card> deck = new ArrayList<>(); // последний элемент — верх колоды, первый — козырь
    public final List<List<Card>> hands = new ArrayList<>();
    public final List<Pair> table = new ArrayList<>();
    public int trump;
    public Card trumpCard;
    public int attacker, difficulty;
    public boolean taking;      // защитник берёт: атакующий может подкинуть
    public boolean over;
    public int winner = -2;     // HUMAN/BOT, -1 ничья, -2 игра идёт
    public String lastEvent = "";

    public DurakEngine(Random rnd) {
        this.rnd = rnd;
        hands.add(new ArrayList<Card>());
        hands.add(new ArrayList<Card>());
        newGame();
    }

    public void newGame() {
        deck.clear(); table.clear(); hands.get(0).clear(); hands.get(1).clear();
        taking = false; over = false; winner = -2;
        difficulty = rnd.nextInt(3);
        for (int s = 0; s < 4; s++) for (int r = 6; r <= 14; r++) deck.add(new Card(r, s));
        Collections.shuffle(deck, rnd);
        trumpCard = deck.get(0);
        trump = trumpCard.suit;
        for (int i = 0; i < 6; i++) { hands.get(0).add(draw()); hands.get(1).add(draw()); }
        int best0 = lowestTrump(0), best1 = lowestTrump(1);
        if (best0 == 99 && best1 == 99) attacker = rnd.nextInt(2);
        else attacker = best0 <= best1 ? 0 : 1;
        lastEvent = "Козырь " + trumpCard.suitLabel() + ". " + (attacker == HUMAN ? "Вы ходите первым" : "Первым ходит бот");
    }

    private int lowestTrump(int p) {
        int b = 99;
        for (Card c : hands.get(p)) if (c.suit == trump && c.rank < b) b = c.rank;
        return b;
    }

    private Card draw() { return deck.remove(deck.size() - 1); }

    public int defender() { return 1 - attacker; }

    public int unbeaten() {
        int n = 0;
        for (Pair p : table) if (p.def == null) n++;
        return n;
    }

    /** Кто должен действовать сейчас. */
    public int actor() {
        if (over) return -1;
        if (table.isEmpty()) return attacker;
        if (!taking && unbeaten() > 0) return defender();
        return attacker;
    }

    public boolean beats(Card atk, Card def) {
        if (def.suit == atk.suit) return def.rank > atk.rank;
        return def.suit == trump && atk.suit != trump;
    }

    public boolean canAttackWith(Card c) {
        if (over || actor() != attacker) return false;
        if (!hands.get(attacker).contains(c)) return false;
        if (table.isEmpty()) return true;
        if (table.size() >= 6) return false;
        if (unbeaten() >= hands.get(defender()).size()) return false;
        for (Pair p : table) {
            if (p.atk.rank == c.rank || (p.def != null && p.def.rank == c.rank)) return true;
        }
        return false;
    }

    public boolean canAttackAny() {
        for (Card c : hands.get(attacker)) if (canAttackWith(c)) return true;
        return false;
    }

    public boolean attack(Card c) {
        if (!canAttackWith(c)) return false;
        hands.get(attacker).remove(c);
        table.add(new Pair(c));
        return true;
    }

    public boolean defend(int pairIdx, Card c) {
        if (over || taking || actor() != defender()) return false;
        if (pairIdx < 0 || pairIdx >= table.size()) return false;
        Pair p = table.get(pairIdx);
        if (p.def != null || !hands.get(defender()).contains(c) || !beats(p.atk, c)) return false;
        hands.get(defender()).remove(c);
        p.def = c;
        return true;
    }

    /** Индекс первой неотбитой карты, которую можно побить картой c, или -1. */
    public int firstBeatable(Card c) {
        for (int i = 0; i < table.size(); i++) {
            Pair p = table.get(i);
            if (p.def == null && beats(p.atk, c)) return i;
        }
        return -1;
    }

    /** Перевод: защитник кладёт карту того же ранга, пока ни одна карта не отбита. */
    public boolean canTransfer(Card c) {
        if (over || taking || table.isEmpty() || actor() != defender()) return false;
        if (unbeaten() != table.size() || table.size() >= 6) return false;
        if (!hands.get(defender()).contains(c)) return false;
        for (Pair p : table) if (p.atk.rank != c.rank) return false;
        return hands.get(attacker).size() >= table.size() + 1;
    }

    public boolean canTransferAny() {
        for (Card c : hands.get(defender())) if (canTransfer(c)) return true;
        return false;
    }

    public boolean transfer(Card c) {
        if (!canTransfer(c)) return false;
        int d = defender();
        hands.get(d).remove(c);
        table.add(new Pair(c));
        attacker = d;
        lastEvent = d == HUMAN ? "Вы перевели" : "Бот перевёл";
        return true;
    }

    public boolean take() {
        if (over || taking || table.isEmpty() || actor() != defender()) return false;
        taking = true;
        return true;
    }

    /** Атакующий закончил: «Бито» (всё отбито) или «Готово» (защитник берёт). */
    public boolean done() {
        if (over || table.isEmpty() || actor() != attacker) return false;
        int d = defender();
        int first = attacker;
        if (taking) {
            for (Pair p : table) {
                hands.get(d).add(p.atk);
                if (p.def != null) hands.get(d).add(p.def);
            }
            lastEvent = (d == HUMAN ? "Вы взяли" : "Бот взял") + " карты";
            table.clear(); taking = false;
            refill(first);
        } else {
            if (unbeaten() > 0) return false;
            table.clear();
            lastEvent = "Бито";
            attacker = d;
            refill(first);
        }
        checkEnd();
        return true;
    }

    private void refill(int first) {
        int[] order = {first, 1 - first};
        for (int p : order) {
            while (hands.get(p).size() < 6 && !deck.isEmpty()) hands.get(p).add(draw());
        }
    }

    private void checkEnd() {
        if (!deck.isEmpty()) return;
        boolean h = hands.get(0).isEmpty(), b = hands.get(1).isEmpty();
        if (h && b) { over = true; winner = -1; }
        else if (h) { over = true; winner = HUMAN; }
        else if (b) { over = true; winner = BOT; }
        if (over) lastEvent = winner == -1 ? "Ничья" : (winner == HUMAN ? "Вы победили!" : "Вы — дурак");
    }

    /** Только для бота-атакующего: если нечего подкинуть — завершаем раунд. Человек нажимает «Бито»/«Пас» сам. */
    public boolean autoFinish() {
        if (over || table.isEmpty() || actor() != attacker || attacker == HUMAN) return false;
        if (!taking && unbeaten() > 0) return false;
        if (canAttackAny()) return false;
        return done();
    }

    /* ------------------------- Бот ------------------------- */

    private boolean isTrump(Card c) { return c.suit == trump; }

    private int power(Card c) { return c.rank + (isTrump(c) ? 20 : 0); }

    private Card lowest(List<Card> l) {
        Card b = null;
        for (Card c : l) if (b == null || power(c) < power(b)) b = c;
        return b;
    }

    /** Один шаг бота. @return true, если бот что-то сделал. */
    public boolean botStep() {
        if (over || actor() != BOT) return false;
        List<Card> hand = hands.get(BOT);
        if (BOT == attacker) return botAttackStep(hand);
        return botDefendStep(hand);
    }

    private boolean botAttackStep(List<Card> hand) {
        List<Card> legal = new ArrayList<>();
        for (Card c : hand) if (canAttackWith(c)) legal.add(c);
        if (table.isEmpty()) {
            Card pick;
            if (difficulty == 0) pick = legal.get(rnd.nextInt(legal.size()));
            else {
                List<Card> nt = new ArrayList<>();
                for (Card c : legal) if (!isTrump(c)) nt.add(c);
                List<Card> pool = nt.isEmpty() ? legal : nt;
                pick = lowest(pool);
                if (difficulty == 2) {
                    // сложный: предпочитает ранг, которого у него несколько (удобно подкидывать)
                    int bestCnt = 0;
                    for (Card c : pool) {
                        int cnt = 0;
                        for (Card o : hand) if (o.rank == c.rank) cnt++;
                        if (cnt > bestCnt || (cnt == bestCnt && power(c) < power(pick))) { bestCnt = cnt; pick = c; }
                    }
                }
            }
            attack(pick);
            lastEvent = "Бот ходит";
            return true;
        }
        // подкидывание
        List<Card> adds = new ArrayList<>();
        for (Card c : legal) {
            boolean ok;
            if (difficulty == 0) ok = rnd.nextInt(100) < 45;
            else if (taking) ok = !isTrump(c) || deck.isEmpty();
            else ok = !isTrump(c) && c.rank <= (difficulty == 2 ? 10 : 9);
            if (ok) adds.add(c);
        }
        if (!adds.isEmpty()) {
            attack(difficulty == 0 ? adds.get(rnd.nextInt(adds.size())) : lowest(adds));
            return true;
        }
        done();
        return true;
    }

    private boolean botDefendStep(List<Card> hand) {
        int idx = -1;
        for (int i = 0; i < table.size(); i++) if (table.get(i).def == null) { idx = i; break; }
        Pair p = table.get(idx);
        List<Card> opts = new ArrayList<>();
        for (Card c : hand) if (beats(p.atk, c)) opts.add(c);
        if (difficulty > 0) {
            List<Card> tr = new ArrayList<>();
            for (Card c : hand) if (c.suit != trump && canTransfer(c)) tr.add(c);
            if (!tr.isEmpty()) {
                boolean cheapBeat = false;
                for (Card c : opts) if (c.suit != trump) cheapBeat = true;
                boolean doIt = difficulty == 1 ? rnd.nextInt(100) < 50 : (!cheapBeat || rnd.nextInt(100) < 60);
                if (doIt) { transfer(lowest(tr)); return true; }
            }
        }
        boolean takeIt = opts.isEmpty();
        Card pick = null;
        if (!takeIt) {
            if (difficulty == 0) {
                pick = opts.get(rnd.nextInt(opts.size()));
                if (rnd.nextInt(100) < 12) takeIt = true;
            } else {
                pick = lowest(opts);
                if (difficulty == 2 && isTrump(pick) && !isTrump(p.atk) && p.atk.rank <= 9
                        && !deck.isEmpty() && table.size() <= 2 && hand.size() >= 6) takeIt = true;
                if (difficulty == 1 && isTrump(pick) && pick.rank >= 13 && !deck.isEmpty() && !isTrump(p.atk) && p.atk.rank <= 8) takeIt = true;
            }
        }
        if (takeIt) { take(); lastEvent = "Бот берёт"; }
        else { defend(idx, pick); lastEvent = "Бот отбивает"; }
        return true;
    }

    @Override public String toString() { return "Durak"; }
}
