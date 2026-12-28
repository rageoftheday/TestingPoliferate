// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.util.GameClock;
import forge.util.MyRandom;

/**
 * 0.3.8 play with friends, host switching: everything a game takes in from outside, written down in the order the game took it.
 *
 * A game follows from its decks, its dice and what the people answered, plus a little that depends on how fast the PC is (the AI's time
 * limits, undo resting on a big board). The host's game writes all of that here. Another player's Proliferate plays the same game from it, a
 * second or so behind, with nobody looking on; when the host is gone that copy stops reading and goes on by itself, as the game.
 *
 * Every time the game looks outside it counts ("tick"). Most looks bring nothing and only count; what brings something is an entry with its
 * tick. So a copy knows at each look whether something comes there. It never runs past what the host has said it reached (horizon).
 *   {"k":"r","n":tick,"s":seat,"m":answer}   "f": the board's fingerprint when it was asked, "ai": seats the AI plays from here
 *   {"k":"t","n":tick,"s":seat,"m":..}       conceded or gone, read while somebody else was asked ("g": also gone was asked for)
 *   {"k":"p","n":tick}                       "set": [[seat, settings]], "ai": as above, "f": fingerprint (each new turn)
 *   {"k":"c","n":tick}                       time was up at this look
 * One thread at a time: the game's, or one that works while it waits (the AI's, an opening hand's under OpeningHands' lock).
 *
 * It holds everybody's cards. It is only in memory, is never logged and never shown.
 */
final class GameTape implements GameClock.Tape {
    /** What a copy answers itself when it stops reading in the middle of a question: ask again, with the board. */
    static final String LIVE = "tapeLive";

    private static final ThreadLocal<GameTape> NEXT = new ThreadLocal<>();
    /** For the thread that calls LiveGame.play: this tape is for that game. */
    static void next(GameTape t) { if (t == null) NEXT.remove(); else NEXT.set(t); }
    static GameTape take() { GameTape t = NEXT.get(); NEXT.remove(); return t; }

    final byte[] secret;
    /** Called for each new entry (any thread, quickly). */
    volatile Runnable onEntry = () -> {};
    /** Somebody is about to see something new: how far the game is goes to the copies first, on the same line. So nothing anybody has seen is ever undone. */
    volatile Runnable onShow = () -> {};
    private volatile long shown = -1;
    volatile long seen = -1;   // the last position any friend was sent something at (for the tests)
    private void show() {
        long n = tick;
        if (reading || n == shown) return;
        shown = n;
        onShow.run();
    }

    /** Do answers wait for now? (HostSwitch.Sender) */
    volatile java.util.function.BooleanSupplier hold = () -> false;
    volatile long heldMs;   // so long answers waited in this game (for the tests)
    /** The copy went live: every seat is told (LiveGame). */
    volatile Runnable onLive = () -> {};
    volatile Game game;

    private final List<JsonObject> log = new ArrayList<>();   // guarded by this
    private int read = 0;
    private volatile boolean reading;
    private volatile long tick = 0, horizon = 0, safe = 0;
    private volatile boolean goLive, announce, closed;
    private volatile String broken, differs;
    private final Map<Integer, Seat> seats = new java.util.concurrent.ConcurrentSkipListMap<>();
    private final List<Object[]> settings = new ArrayList<>();   // {seat, settings}, guarded by itself
    private int turn = -1;
    volatile int turnReached = 0;
    /** Where a copy went on by itself: after so many entries, at that tick. */
    volatile int liveFrom = -1;
    volatile long liveTick = -1;

    private GameTape(byte[] secret, boolean reading) { this.secret = secret.clone(); this.reading = reading; }

    /** The host's. */
    static GameTape record() {
        byte[] b = new byte[32];
        new java.security.SecureRandom().nextBytes(b);
        return new GameTape(b, false);
    }
    static GameTape record(byte[] secret) { return new GameTape(secret, false); }
    /** A copy's. */
    static GameTape copy(byte[] secret) { return new GameTape(secret, true); }

    // ------------------------------------------------------------------ dice

    /** Nobody can work out the next number from those before (java.util.Random can be), but who has the secret gets the same ones. */
    static final class Dice extends Random {
        private final byte[] block = new byte[40];
        private final MessageDigest sha;
        private byte[] have = new byte[0];
        private int at = 0;
        private long number = 0;

        Dice(byte[] secret, String what) {
            super(0);
            try {
                sha = MessageDigest.getInstance("SHA-256");
                sha.update(what.getBytes(StandardCharsets.UTF_8));
                System.arraycopy(sha.digest(secret), 0, block, 0, 32);
            } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
        }

        @Override protected int next(int bits) {
            if (at + 4 > have.length) {
                ByteBuffer.wrap(block).putLong(32, number++);
                have = sha.digest(block);
                at = 0;
            }
            int n = ByteBuffer.wrap(have).getInt(at);
            at += 4;
            return n >>> (32 - bits);
        }

        @Override public void setSeed(long seed) { }
    }

    Random dice() { return new Dice(secret, "dice"); }
    Random cardNumbers() { return new Dice(secret, "card numbers"); }

    /** The order of things a player must not learn anything from (Ids.fair), the same on every PC and another one each step. */
    long mixed(int viewer, int card) {
        Game g = game;
        var ph = g == null ? null : g.getPhaseHandler();
        return new Dice(secret, "order " + viewer + " " + card + " " + (ph == null ? "" : ph.getTurn() + " " + ph.getPhase())).nextLong();
    }

    // ------------------------------------------------------------------ the log

    boolean reading() { return reading; }
    @Override public boolean copies() { return reading; }
    /** Why nobody can play along any more; null = all is well. */
    String broken() { return broken; }
    /** A copy: where it is not the host's game any more; null = it is. */
    String differs() { return differs; }
    long tick() { return tick; }
    synchronized int size() { return log.size(); }
    /** How many entries a copy has played. */
    synchronized int read() { return read; }
    /** Says whether two tapes are the same up to entry number n (the entry itself: it has the board's fingerprint, or the tick). */
    synchronized String hash(int n) { return n < 1 || n > log.size() ? "" : HostSwitch.sha(n + " " + log.get(n - 1)); }
    /** Does the AI play this seat (0 = the first) at this moment of the tape? */
    boolean aiPlays(int seat) { Seat s = seats.get(seat); return s != null && s.ai; }
    /** How far a copy is behind, in entries. */
    synchronized int behind() { return log.size() - read; }

    @Override public void broken(String why) {
        if (broken == null) { broken = why; System.err.println("[copy] no copy can follow this game any more: " + why); }
        onEntry.run();
    }

    private void differ(String why) {
        if (differs == null) { differs = why; System.err.println("[copy] not the host's game any more: " + why); }
        onEntry.run();
        throw new Stopped(why);
    }

    /** Ends a copy's game thread. */
    static final class Stopped extends Error {
        Stopped(String why) { super(why, null, false, false); }
    }

    /** Entries from number `from` on, and the horizon to go with them: {"n":from,"h":horizon,"e":[...]}. */
    JsonObject since(int from, int most) {
        long h = tick;   // (first: an entry is there before its tick is counted)
        JsonObject o = new JsonObject();
        JsonArray a = new JsonArray();
        synchronized (this) {
            int to = Math.min(log.size(), from + most);
            for (int i = from; i < to; i++) a.add(log.get(i));
            if (to < log.size()) h = Math.min(h, log.get(to).get("n").getAsLong());
        }
        o.addProperty("n", from);
        o.addProperty("h", h);
        o.add("e", a);
        return o;
    }

    /** A copy gets what the host wrote (since). False = something is missing before it: ask again from size(). */
    synchronized boolean add(JsonObject part) {
        int from = part.get("n").getAsInt();
        JsonArray a = part.getAsJsonArray("e");
        if (from > log.size()) return false;
        for (int i = log.size() - from; i < a.size(); i++) log.add(a.get(i).getAsJsonObject());
        horizon = Math.max(horizon, part.get("h").getAsLong());
        notifyAll();
        return true;
    }

    /** The copy is the game from here on: what is written is played to its end first. */
    synchronized void live() { goLive = true; notifyAll(); }
    /** Has it read everything and gone on by itself? */
    boolean isLive() { return goLive && !reading; }

    /** Nothing more is written (the host's game goes to somebody else), or the copy is not needed any more. */
    synchronized void close() { closed = true; notifyAll(); }

    private void write(JsonObject e) {
        if (closed) return;
        synchronized (this) { log.add(e); if (!reading) read = log.size(); }
        onEntry.run();
    }

    /** A copy's look at tick n: the entry for it (taken), or null. Null and !reading afterwards = it went live. */
    private synchronized JsonObject look(long n) {
        while (true) {
            if (closed) throw new Stopped("closed");
            if (read < log.size()) {
                JsonObject e = log.get(read);
                long at = e.get("n").getAsLong();
                if (at > n) { safe = at; return null; }
                if (at < n) differ("tick " + n + ", the host was at " + at);
                read++;
                return e;
            }
            if (horizon > n) { safe = horizon; return null; }
            if (goLive) { nowLive(); return null; }
            try { wait(); } catch (InterruptedException x) { throw new Stopped("stopped"); }
        }
    }

    private void nowLive() {
        reading = false;
        announce = true;
        liveFrom = read;
        liveTick = tick;
        System.err.println("[copy] this is the game now (turn " + turnReached + ", after " + read + " entries, at " + tick + ")");
    }

    private static JsonObject entry(String kind, long n) {
        JsonObject o = new JsonObject();
        o.addProperty("k", kind);
        o.addProperty("n", n);
        return o;
    }

    private void expect(JsonObject e, String kind, int seat) {
        if (!kind.equals(e.get("k").getAsString()) || seat >= 0 && e.get("s").getAsInt() != seat)
            differ("tick " + e.get("n") + ": " + kind + seat + " here, " + e.get("k").getAsString() + (e.has("s") ? e.get("s") : "") + " at the host");
    }

    // ------------------------------------------------------------------ what the game asks

    @Override public boolean passed(boolean really) {
        long n = tick;
        if (reading) {
            if (n >= safe) {
                JsonObject e = look(n);
                if (e != null) { expect(e, "c", -1); tick = n + 1; return true; }
                if (!reading) return passed(really);
            }
            tick = n + 1;
            return false;
        }
        if (really) write(entry("c", n));
        tick = n + 1;
        return really;
    }

    /**
     * On the game's thread before every priority and every question: settings that came in the meantime apply now, and a seat changes hands
     * between its player and the AI. (Not when they arrive: a copy could not do it at the same moment.)
     */
    void poll() {
        if (announce && !reading) { announce = false; onLive.run(); }
        long n = tick;
        Game g = game;
        int t = g == null || g.getPhaseHandler() == null ? 0 : g.getPhaseHandler().getTurn();
        turnReached = t;
        boolean mark = t != turn;
        if (reading) {
            JsonObject e = n < safe ? null : look(n);
            if (!reading) { poll(); return; }
            turn = t;
            if (e != null) {
                expect(e, "p", -1);
                check(e, g);
                ai(e);
                if (e.has("set")) for (var x : e.getAsJsonArray("set")) apply(seats.get(x.getAsJsonArray().get(0).getAsInt()), x.getAsJsonArray().get(1).getAsJsonObject());
            } else if (mark && g != null) differ("tick " + n + ": turn " + t + " begins only here");
            tick = n + 1;
            return;
        }
        turn = t;
        JsonObject e = null;
        if (mark && g != null) { e = entry("p", n); e.addProperty("f", print(g)); }
        List<Object[]> set = List.of();
        synchronized (settings) { if (!settings.isEmpty()) { set = new ArrayList<>(settings); settings.clear(); } }
        if (!set.isEmpty()) {
            JsonArray a = new JsonArray();
            for (Object[] x : set) {
                JsonArray one = new JsonArray();
                one.add(((Seat) x[0]).number);
                one.add(((JsonObject) x[1]).deepCopy());
                a.add(one);
            }
            if (e == null) e = entry("p", n);
            e.add("set", a);
        }
        JsonArray ai = changed();
        if (ai != null) { if (e == null) e = entry("p", n); e.add("ai", ai); }
        if (e != null) write(e);
        for (Object[] x : set) apply((Seat) x[0], (JsonObject) x[1]);
        tick = n + 1;
    }

    private static void apply(Seat s, JsonObject what) {
        try { if (s != null && s.apply != null) s.apply.accept(what); } catch (RuntimeException e) { System.err.println("[game] settings ignored: " + e); }
    }

    /** The seats the AI plays now, when that is not what it was at the last look. */
    private JsonArray changed() {
        boolean any = false;
        JsonArray a = new JsonArray();
        for (Seat s : seats.values()) {
            boolean now = s.inner.aiPlays();
            any |= now != s.ai;
            s.ai = now;
            if (now) a.add(s.number);
        }
        return any ? a : null;
    }

    private void ai(JsonObject e) {
        if (!e.has("ai")) return;
        java.util.Set<Integer> on = new java.util.HashSet<>();
        for (var x : e.getAsJsonArray("ai")) on.add(x.getAsInt());
        for (Seat s : seats.values()) s.ai = on.contains(s.number);
    }

    private void check(JsonObject e, Game g) {
        if (!e.has("f") || g == null) return;
        if (!print(g).equals(e.get("f").getAsString())) differ("turn " + g.getPhaseHandler().getTurn() + ", the board (tick " + e.get("n") + ")");
    }

    // ------------------------------------------------------------------ the fingerprint

    /** Tests: each board a fingerprint was made of. */
    static java.util.function.BiConsumer<GameTape, String> PRINTED = null;

    /** Everything the rules know about the table that is quickly said, and how often the dice were asked so far. */
    static String board(Game g) {
        StringBuilder b = new StringBuilder(8192);
        b.append(g.getPhaseHandler().getTurn()).append(' ').append(g.getPhaseHandler().getPhase()).append(" dice ").append(MyRandom.callCount()).append(" stack ").append(g.getStack().size());
        for (Player p : g.getRegisteredPlayers()) {
            b.append('\n').append(p.getName()).append(' ').append(p.getLife()).append(' ').append(p.getPoisonCounters()).append(p.hasLost() ? " out" : "");
            for (ZoneType z : List.of(ZoneType.Hand, ZoneType.Library, ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Exile, ZoneType.Command)) {
                b.append("\n ").append(z).append(':');
                for (Card c : p.getCardsIn(z)) {
                    b.append(' ').append(c.getId()).append('=').append(c.getName());
                    if (z == ZoneType.Battlefield) b.append(c.isTapped() ? " T" : "").append(' ').append(c.getNetPower()).append('/').append(c.getNetToughness()).append(" d").append(c.getDamage()).append(c.getCounters());
                    b.append(';');
                }
            }
            for (Card c : p.getCommanders()) for (Player q : g.getRegisteredPlayers()) { int d = q.getCommanderDamage(c); if (d > 0) b.append("\n cmd ").append(q.getName()).append(' ').append(d); }
        }
        return b.toString();
    }

    private String print(Game g) {
        String b = board(g);
        if (PRINTED != null) PRINTED.accept(this, tick + " " + b);
        long h = 0xcbf29ce484222325L;
        for (int i = 0; i < b.length(); i++) { h ^= b.charAt(i); h *= 0x100000001b3L; }
        return Long.toHexString(h);
    }

    // ------------------------------------------------------------------ the seats

    /** The seat of the first host: it was the only one of nobody's friend, and stays that in every copy. */
    volatile int localSeat = -1;

    /** Puts itself between a person's seat (0 = the first) and the game. */
    Seat seat(int number, Channel inner) {
        Seat s = new Seat(number, inner);
        seats.put(number, s);
        if (number == localSeat) s.friend = false;
        return s;
    }

    static Seat of(Channel c) { return c instanceof Seat s ? s : null; }

    /** OpeningHands, with its lock: takeConcede and takeSaid are asked over and over by the clock. */
    volatile boolean loose = false;

    /**
     * Added to the number of every question on its way to a page, once the game has moved: the open question comes again with the same number, but
     * its cards have new ones on this PC. A page would keep what it has. Never on the tape: there the numbers stay the game's own.
     */
    volatile int seqPlus = 0;

    private static JsonObject turned(JsonObject m, int by) {
        if (by == 0 || m == null || !m.has("seq")) return m;
        JsonObject o = new JsonObject();
        for (var e : m.entrySet()) o.add(e.getKey(), e.getValue());
        try { o.addProperty("seq", m.get("seq").getAsInt() + by); } catch (RuntimeException e) { return m; }
        return o;
    }

    /** One person's channel as the game sees it. */
    final class Seat implements Channel {
        final int number;
        final Channel inner;
        private volatile boolean ai;
        /** friend() as it was at the first host (the copy's seats are all friends'). */
        volatile Boolean friend;
        private Consumer<JsonObject> apply;
        volatile Decider decider;

        Seat(int number, Channel inner) { this.number = number; this.inner = inner; }

        GameTape tape() { return GameTape.this; }

        @Override public void send(JsonObject m) { show(); if (!reading && friend()) seen = tick; inner.send(turned(m, seqPlus)); }
        @Override public boolean aiPlays() { return ai; }
        @Override public boolean friend() { return friend != null ? friend : inner.friend(); }
        @Override public void wake() { if (!reading) inner.wake(); }
        @Override public void onSettings(Consumer<JsonObject> sink) { inner.onSettings(sink); }

        /** What the game's thread does with settings (LiveGame); they come in through settings(). */
        void applies(Consumer<JsonObject> sink) { apply = sink; }

        void settings(JsonObject s) {
            if (reading || s.size() == 0) return;
            JsonObject r = known(s);
            synchronized (settings) { settings.add(new Object[] {this, r}); }
        }

        /** The engine's own numbers in place of this page's (Decider.realIds leaves them alone then). */
        private JsonObject known(JsonObject s) {
            Decider d = decider;
            if (d == null || !s.has("holdUp")) return s;
            JsonObject r = d.realIds(s);
            if (r == s) r = s.deepCopy();
            r.addProperty("realIds", true);
            return r;
        }

        private JsonObject written(JsonObject m) {
            if (m != null && m.has("smartStops") && m.get("smartStops").isJsonObject()) m.add("smartStops", known(m.getAsJsonObject("smartStops")));
            return m;
        }

        @Override public JsonObject receive() {
            if (announce && !reading) return again();
            Game g = game;
            long n = tick;
            if (reading) {
                JsonObject e = look(n);
                if (e == null) { if (reading) differ("tick " + n + ": seat " + number + " is asked only here"); return again(); }
                expect(e, "r", number);
                check(e, g);
                ai(e);
                tick = n + 1;
                return e.has("m") ? e.getAsJsonObject("m").deepCopy() : null;
            }
            JsonObject e = entry("r", n);
            e.addProperty("s", number);
            if (g != null) e.addProperty("f", print(g));
            onEntry.run();   // (the copies may come up to here while the person thinks)
            return got(e, held(turned(inner.receive(), -seqPlus)), n);
        }

        /** The host's line is down and a friend's app may go on with the game: an answer counts when the line is back, else it would be for nothing. */
        private JsonObject held(JsonObject m) {
            long since = System.currentTimeMillis();
            try { while (!closed && hold.getAsBoolean()) Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            heldMs += System.currentTimeMillis() - since;
            return m;
        }

        private JsonObject got(JsonObject e, JsonObject m, long n) {
            m = written(m);
            if (m != null) e.add("m", m.deepCopy());
            JsonArray a = changed();
            if (a != null) e.add("ai", a);
            write(e);
            tick = n + 1;
            return m;
        }

        private JsonObject again() {
            if (announce) { announce = false; onLive.run(); }
            JsonObject m = new JsonObject();
            m.addProperty(LIVE, true);
            return m;
        }

        // ... while everybody chooses their opening hand at the same time: the person's answer is waited for outside the lock (OpeningHands)

        /** The host's: just waits for the person. */
        JsonObject waitFor() { return held(turned(inner.receive(), -seqPlus)); }

        /** The host's, with the lock: this answer counts now. */
        JsonObject handAnswer(JsonObject m) {
            long n = tick;
            JsonObject e = entry("r", n);
            e.addProperty("s", number);
            if (game != null) e.addProperty("f", print(game));
            return got(e, m, n);
        }

        /** A copy's, with the lock: is the next thing that happens this seat's answer? {answer}; null = not yet, look again soon. */
        JsonObject[] handAnswer() {
            if (!reading) return new JsonObject[] {again()};
            synchronized (GameTape.this) {
                if (closed) throw new Stopped("closed");
                if (read >= log.size()) {
                    if (!goLive) return null;
                    nowLive();
                    return new JsonObject[] {again()};
                }
                JsonObject e = log.get(read);
                if (e.get("n").getAsLong() != tick || !"r".equals(e.get("k").getAsString()) || e.get("s").getAsInt() != number) return null;
                read++;
                check(e, game);
                ai(e);
                tick++;
                return new JsonObject[] {e.has("m") ? e.getAsJsonObject("m").deepCopy() : null};
            }
        }

        @Override public JsonObject takeConcede() { return take(true); }
        @Override public JsonObject takeSaid() { return take(false); }

        private JsonObject take(boolean goneToo) {
            long n = tick;
            if (reading && loose) {   // (asked a few times a second, so only what comes counts)
                synchronized (GameTape.this) {
                    if (read >= log.size()) return null;
                    JsonObject e = log.get(read);
                    if (e.get("n").getAsLong() != n || !"t".equals(e.get("k").getAsString()) || e.get("s").getAsInt() != number || e.has("g") != goneToo) return null;
                    read++;
                    tick = n + 1;
                    return e.getAsJsonObject("m").deepCopy();
                }
            }
            if (reading) {
                JsonObject e = n < safe ? null : look(n);
                if (!reading) return take(goneToo);
                tick = n + 1;
                if (e == null) return null;
                expect(e, "t", number);
                return e.getAsJsonObject("m").deepCopy();
            }
            JsonObject m = goneToo ? inner.takeConcede() : inner.takeSaid();
            if (m != null) {
                JsonObject e = entry("t", n);
                e.addProperty("s", number);
                if (goneToo) e.addProperty("g", true);
                e.add("m", m.deepCopy());
                write(e);
            }
            if (m != null || !loose) tick = n + 1;
            return m;
        }
    }
}
