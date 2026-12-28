// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

import forge.game.Game;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.mulligan.AbstractMulligan;
import forge.game.mulligan.LondonMulligan;
import forge.game.mulligan.MulliganService;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * Play with friends: everybody sees their hand and decides at the same time (owner, Dec 26, 2026). Forge asks one player after the other,
 * and whoever wasn't first looked at an empty table for as long as the others thought.
 *
 * The game's thread still does everything that happens in the game: shuffles, draws, cards to the bottom. Each open question has a thread
 * of its own, which only asks. One lock ("turn") lets a single one of all these threads touch the game at any moment; a question gives it
 * back while it waits for the person (Decider.receiveWaiting), and nowhere else. So nothing in Forge ever runs side by side.
 *
 * Only for a game with two people or more (LiveGame sets Game.handsTogether). What a later player no longer knows here is whether an
 * earlier one took a mulligan.
 */
final class OpeningHands implements MulliganService.Table {
    private final Game game;
    private final List<Decider> seats;
    private final ReentrantLock turn = new ReentrantLock(true);
    private final LinkedBlockingQueue<Next> answers = new LinkedBlockingQueue<>();
    private Player first;

    OpeningHands(Game game, List<Decider> seats) {
        this.game = game;
        this.seats = seats;
    }

    /** What comes of an answer, for the game's thread. */
    private record Next(Hand of, Runnable what) { }

    /** One person's opening hand. */
    private static final class Hand {
        final LondonMulligan of;
        final Decider seat;
        boolean woken;
        boolean holds;   // 0.3.8: the one hand something happens for (with a tape)
        boolean first;   // its first question is on the way (run() holds then)

        Hand(LondonMulligan of, Decider seat) { this.of = of; this.seat = seat; }
    }
    private final List<Hand> open = new ArrayList<>();

    /**
     * 0.3.8, host switching: a copy of this game must do everything here in the same order. So with a tape one answer is worked through to
     * its end (the next question of that person, or their hand is kept) before the next one counts. Held by a hand (holds) or by run().
     */
    private final java.util.concurrent.Semaphore one = new java.util.concurrent.Semaphore(1, true);
    private final java.util.Map<Decider, Hand> hands = new java.util.concurrent.ConcurrentHashMap<>();
    private GameTape tape;

    /** Holding the lock ("turn"), which is given back while it waits. */
    private void hold(Hand h) {
        if (tape == null || h != null && (h.holds || h.first)) return;
        turn.unlock();
        try { one.acquireUninterruptibly(); } finally { turn.lock(); }
        if (h != null) h.holds = true;
    }

    private void done(Hand h) {
        if (h != null) h.first = false;
        if (tape == null || h != null && !h.holds) return;
        if (h != null) h.holds = false;
        one.release();
    }

    /** With a tape, in place of receive() and goOn(): the lock was given back (pause), and is taken again with the answer. */
    com.google.gson.JsonObject answer(Decider d, GameTape.Seat seat) {
        Hand h = hands.get(d);
        if (!tape.reading()) {
            com.google.gson.JsonObject m = seat.waitFor();
            one.acquireUninterruptibly();
            turn.lock();
            h.holds = true;
            return seat.handAnswer(m);
        }
        while (true) {
            one.acquireUninterruptibly();
            turn.lock();
            com.google.gson.JsonObject[] m = null;
            boolean ok = false;
            try { m = seat.handAnswer(); ok = true; } finally { if (!ok) one.release(); }
            if (m != null) { h.holds = true; return m[0]; }
            turn.unlock();
            one.release();
            try { Thread.sleep(15); } catch (InterruptedException e) { turn.lock(); throw new GameTape.Stopped("stopped"); }
        }
    }

    @Override
    public boolean run(Player firstPlayer, List<AbstractMulligan> mulligans) {
        first = firstPlayer;
        List<AbstractMulligan> others = new ArrayList<>();
        open.clear();
        answers.clear();
        for (AbstractMulligan m : mulligans) {
            if (!(m instanceof LondonMulligan london)) return false;
            Decider d = seatOf(m.getPlayer());
            if (d == null) others.add(m); else open.add(new Hand(london, d));
        }
        if (open.size() < 2) return false;
        tape = open.get(0).seat.tape();
        hands.clear();
        for (Hand h : open) hands.put(h.seat, h);
        if (tape != null) tape.loose = true;
        List<Decider> done = new ArrayList<>();
        turn.lock();
        try {
            hold(null);
            for (Hand h : List.copyOf(open)) { h.seat.hands = this; h.first = tape != null; ask(h); if (!asked()) return true; }   // (nobody waits for anybody's ANSWER here: only until each question has gone out, a few thousandths of a second, so that the questions go out in the order of the seats on every PC. All think about their hands at the same time)
            for (AbstractMulligan m : others) {   // the AI players: nobody waits for them, and they wait for nobody
                while (!m.hasKept()) {
                    if (!m.canMulligan() || m.getPlayer().hasLost() || m.getPlayer().getController().mulliganKeepHand(first, m.cardsToBottomIfKept())) m.keep();
                    else m.mulligan();
                }
            }
            // Everybody is asked before the first answer counts. Who the AI plays for has answered by then without being asked: that comes first,
            // seat by seat, until they have kept. (Later such an answer would wait for "one", held by a person's answer that waits for this thread.)
            while (tape != null) {
                if (!asked()) return true;
                Next next = answers.stream().min(java.util.Comparator.comparingInt(x -> x.of().seat.seatNumber())).orElse(null);
                if (next == null) break;
                answers.remove(next);
                next.of().first = true;
                next.what().run();
            }
            done(null);
            long overSince = 0;
            while (!open.isEmpty()) {
                Next next = null;
                turn.unlock();
                try { next = answers.poll(tape != null && tape.reading() ? 20 : 200, TimeUnit.MILLISECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return true; } finally { turn.lock(); }
                if (next != null) next.what().run();
                // who has kept already and leaves: known at once, not only at the first turn (the last one left may still be choosing)
                done.clear();
                for (Decider d : seats) if (open.stream().noneMatch(h -> h.seat == d)) done.add(d);
                if (tape == null) Decider.takeOut(done);
                else if (one.tryAcquire()) { try { Decider.takeOut(done); } finally { one.release(); } }
                if (game.getAge() != forge.game.GameStage.GameOver) continue;
                // over: nobody needs to answer any more. The threads come back before the result goes out
                if (overSince == 0) overSince = System.currentTimeMillis();
                for (Hand h : open) if (!h.woken && h.seat.waitingSince != 0) { h.woken = true; h.seat.wake(); }
                if (System.currentTimeMillis() - overSince > 5000) break;
            }
        } finally {
            if (tape != null) tape.loose = false;
            turn.unlock();
        }
        return true;
    }

    /** Holding the lock: until every question that is on its way is out, or answered by the AI. False = the game is ended from outside. */
    private boolean asked() {
        while (open.stream().anyMatch(h -> h.first)) {
            turn.unlock();
            try { Thread.sleep(1); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; } finally { turn.lock(); }
        }
        return true;
    }

    private Decider seatOf(Player p) {
        for (Decider d : seats) if (d.player() == p && d.game() == game) return d;
        return null;
    }

    /** "Keep this hand?" The answer comes back to the game's thread. */
    private void ask(Hand h) {
        if (!h.of.canMulligan() || h.of.getPlayer().hasLost()) { kept(h); return; }
        beside(h, () -> {
            boolean keep = h.of.getPlayer().getController().mulliganKeepHand(first, h.of.cardsToBottomIfKept());
            return () -> { if (keep) kept(h); else another(h); };
        });
    }

    private void kept(Hand h) {
        h.of.keep();
        open.remove(h);
        done(h);
    }

    private void another(Hand h) {
        if (h.of.getPlayer().hasLost() || game.getAge() == forge.game.GameStage.GameOver) { kept(h); return; }
        if (!h.of.newHand()) { ask(h); return; }
        int n = h.of.tuckCardsDuringMulligan();
        if (n <= 0) { h.of.putBack(CardCollection.EMPTY); ask(h); return; }
        beside(h, () -> {
            CardCollectionView picked = h.of.getPlayer().getController().tuckCardsViaMulligan(new CardCollection(h.of.getPlayer().getCardsIn(ZoneType.Hand)), n);
            return () -> { h.of.putBack(picked); ask(h); };
        });
    }

    /** Asks on a thread of its own; what it returns runs on the game's thread. */
    private void beside(Hand h, Callable<Runnable> question) {
        hold(h);
        Thread t = new Thread(null, () -> {
            Runnable next;
            turn.lock();
            try {
                next = question.call();
            } catch (Throwable e) {   // as if the game's thread had met it
                next = () -> { if (e instanceof Error x) throw x; throw e instanceof RuntimeException x ? x : new IllegalStateException(e); };
            }
            answers.add(new Next(h, next));   // (before "first" goes: run() looks for it then)
            h.first = false;
            turn.unlock();
        }, "Game-hand-" + h.seat.seatNumber(), 16L << 20);   // ("Game-": Forge goes by the name)
        t.setDaemon(true);
        t.start();
    }

    /** Before waiting for the person: the others may go on. True = take it back afterwards (goOn). */
    boolean pause(Decider d) {
        if (!turn.isHeldByCurrentThread()) return false;
        if (tape != null && hands.get(d) != null) done(hands.get(d));
        turn.unlock();
        return true;
    }

    void goOn() { turn.lock(); }
}
