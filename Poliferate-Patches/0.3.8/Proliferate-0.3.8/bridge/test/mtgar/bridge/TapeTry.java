// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameType;

/**
 * 0.3.8 host switching: does another Proliferate play the same game along (GameTape)?
 *   record FILE SEED PEOPLE TURNS [wild]   a game of scripted people and AIs; the tape goes to FILE. wild: settings, the AI taking seats, conceding, slow people
 *   replay FILE...                         the same games from their tapes, one after the other in this process
 *   live SEED PEOPLE TURNS SWITCH [wild]   a copy plays along while the game runs, takes over at turn SWITCH and plays on to turn TURNS
 */
public final class TapeTry {
    static final PrintStream OUT = System.out;

    static final class Person implements Channel {
        final int seat;
        final FriendsSoak.Mind mind;
        final Random mood;
        final boolean wild;
        final int turns;
        JsonObject asked;
        boolean told;
        int errors, answers;
        volatile boolean ai, concede, stop;
        java.util.function.Consumer<JsonObject> sink;
        volatile GameTape tape;

        Person(int seat, long seed, boolean wild, int turns) { this.seat = seat; this.wild = wild; this.turns = turns; mind = new FriendsSoak.Mind(seed); mood = new Random(); }

        @Override public boolean friend() { return true; }
        @Override public boolean aiPlays() { return ai; }
        @Override public void onSettings(java.util.function.Consumer<JsonObject> s) { sink = s; }
        @Override public void send(JsonObject m) {
            String t = ScriptPolicy.str(m, "type");
            if ("decision".equals(t)) { asked = m; errors = 0; }
            if ("error".equals(t)) errors++;
        }
        private JsonObject said() {
            if (concede) { concede = false; return JsonParser.parseString("{\"concede\":true}").getAsJsonObject(); }
            return null;
        }
        @Override public JsonObject takeSaid() { return said(); }
        @Override public JsonObject takeConcede() { return said(); }

        @Override public JsonObject receive() {
            JsonObject q = asked;
            Game g = tape.game;
            if (stop) throw new GameTape.Stopped("the host's PC is off");
            if (g.getPhaseHandler().getTurn() >= turns) { if (!g.isGameOver()) g.setGameOver(forge.game.GameEndReason.Draw); return JsonParser.parseString("{\"concede\":true}").getAsJsonObject(); }
            JsonObject c = said();
            if (c != null) return c;
            answers++;
            if (wild) {
                if (g.getPhaseHandler().getTurn() < 1 || mood.nextInt(60) == 0) sleep(mood.nextInt(120));
                int n = mood.nextInt(300);
                if (n == 0) { ai = true; Thread t = new Thread(() -> { sleep(200 + mood.nextInt(4000)); ai = false; }); t.setDaemon(true); t.start(); return Channel.standIn(-1); }
                if (n == 1) return Channel.standIn(-1);
                if (n < 6 && sink != null) { int k = n; Thread t = new Thread(() -> { sleep(mood.nextInt(300)); sink.accept(JsonParser.parseString(k == 2 ? "{\"endTurn\":false}" : k == 3 ? "{\"myStops\":[\"MAIN1\",\"MAIN2\",\"UPKEEP\"]}" : "{\"theirStops\":[\"END_OF_TURN\"]}").getAsJsonObject()); }); t.setDaemon(true); t.start(); }
            }
            JsonObject a;
            try { a = mind.decide(q); } catch (RuntimeException e) { a = ScriptPolicy.choose(q, List.of(0)); }
            if (a == null || a.has("concede")) a = ScriptPolicy.choose(q, List.of(0));
            if (errors > 4) { List<Integer> l = new ArrayList<>(); for (int i = 0; i < (q.has("min") ? q.get("min").getAsInt() : 1); i++) l.add(i); a = ScriptPolicy.choose(q, l); }
            if (!told) { told = true; a.add("smartStops", JsonParser.parseString("{\"enabled\":true,\"myStops\":[\"MAIN1\",\"MAIN2\"],\"theirStops\":[],\"stopWhenTargeted\":true,\"stopWhenAttacked\":true,\"aiPaceMs\":0,\"animSpeed\":0}")); }
            return a;
        }
    }
    static void sleep(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { /* on */ } }

    static final class Nobody implements Channel {
        @Override public void send(JsonObject m) { }
        @Override public JsonObject receive() { throw new IllegalStateException("a copy asked somebody"); }
        @Override public boolean friend() { return true; }
    }

    static List<LiveGame.Seat> seats(long seed, List<Channel> who) throws Exception {
        List<String> precons = new ArrayList<>(LiveGame.preconNames());
        java.util.Collections.sort(precons);
        Random r = new Random(seed);
        List<LiveGame.Seat> seats = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            Deck d = DeckImport.readDck(new java.io.File(LiveGame.PRECONS, precons.get(r.nextInt(precons.size())) + ".dck"));
            seats.add(new LiveGame.Seat(i < who.size() ? FriendsSoak.FRIENDS[i] : "Robot" + i, d.getName(), i < who.size() ? who.get(i) : null, d));
        }
        return seats;
    }

    static JsonObject play(GameTape t, List<LiveGame.Seat> seats) throws Exception {
        GameTape.next(t);
        return LiveGame.play(".", seats, 1, null, GameType.Commander, 0, 0, new Shortcuts.Options(false, false, Integer.getInteger("try.think", 2), false), AiStyles.Setup.NONE, null);
    }

    static byte[] secret(long seed) { byte[] b = new byte[32]; new Random(seed).nextBytes(b); return b; }

    static List<Channel> people(long seed, int n, boolean wild, int turns, GameTape tape) {
        List<Channel> l = new ArrayList<>();
        for (int i = 0; i < n; i++) { Person p = new Person(i, seed * 10 + i, wild, turns); p.tape = tape; l.add(p); }
        return l;
    }

    static void trouble(List<Channel> who, boolean wild) {
        if (!wild) return;
        Random r = new Random();
        Thread t = new Thread(() -> { sleep(20_000 + r.nextInt(60_000)); if (who.size() > 2) ((Person) who.get(r.nextInt(who.size()))).concede = true; });
        t.setDaemon(true);
        t.start();
    }

    /** Runs a copy; returns when it is where the tape ends, or somewhere else. */
    static String follow(GameTape copy, List<LiveGame.Seat> seats, java.util.function.BooleanSupplier over) throws Exception {
        Throwable[] died = {null};
        Thread t = new Thread(() -> { try { play(copy, seats); } catch (Throwable e) { died[0] = e; } }, "copy");
        t.setDaemon(true);
        t.start();
        while (t.isAlive() && copy.differs() == null && !(over.getAsBoolean() && copy.behind() == 0)) Thread.sleep(20);
        if (copy.differs() == null && died[0] != null && copy.behind() > 0) return "DIED " + died[0];
        String d = copy.differs();
        copy.close();
        t.join(20_000);
        return d == null ? "SAME" : "DIFFERS at " + d;
    }

    public static void main(String[] args) throws Exception {
        LiveGame.initForge();
        if (System.getProperty("try.print") != null) {
            PrintStream p = new PrintStream(System.getProperty("try.print"), "UTF-8");
            GameTape.PRINTED = (t, s) -> { synchronized (p) { p.println((t.reading() ? "C " : "H ") + s.replace("\n", "\nH ")); } };
        }
        boolean wild = args[args.length - 1].equals("wild");
        // -Dtry.before=N: this program has played N other games before (an evening's second game); the copy's hasn't, or not as many
        for (int i = 0; i < Integer.getInteger("try.before", 0); i++) {
            GameTape other = GameTape.record(secret(9000 + i));
            play(other, seats(9000 + i, people(9000 + i, 2, false, 12, other)));
            OUT.println("(another game before: turn " + other.turnReached + ")");
        }
        switch (args[0]) {
            case "record" -> {
                long seed = Long.parseLong(args[2]);
                int people = Integer.parseInt(args[3]), turns = Integer.parseInt(args[4]);
                GameTape t = GameTape.record(secret(seed));
                List<Channel> who = people(seed, people, wild, turns, t);
                trouble(who, wild);
                long at = System.nanoTime();
                JsonObject r = play(t, seats(seed, who));
                JsonObject h = new JsonObject();
                h.addProperty("seed", seed);
                h.addProperty("people", people);
                Files.writeString(Path.of(args[1]), h + "\n" + t.since(0, Integer.MAX_VALUE) + "\n");
                int c = 0;
                for (var e : t.since(0, Integer.MAX_VALUE).getAsJsonArray("e")) if (e.getAsJsonObject().get("k").getAsString().equals("c")) c++;
                OUT.println("RECORD seed " + seed + " people " + people + (wild ? " wild" : "") + ": turns " + r.get("turns") + ", entries " + t.size() + ", ticks " + t.tick() + ", time up " + c + "x, bytes " + Files.size(Path.of(args[1])) + ", " + (System.nanoTime() - at) / 1_000_000_000 + " s" + (t.broken() != null ? " BROKEN " + t.broken() : ""));
            }
            case "replay" -> {
                for (int i = 1; i < args.length; i++) {
                    List<String> l = Files.readAllLines(Path.of(args[i]));
                    JsonObject h = JsonParser.parseString(l.get(0)).getAsJsonObject();
                    long seed = h.get("seed").getAsLong();
                    GameTape c = GameTape.copy(secret(seed));
                    c.add(JsonParser.parseString(l.get(1)).getAsJsonObject());
                    List<Channel> who = new ArrayList<>();
                    for (int k = 0; k < h.get("people").getAsInt(); k++) who.add(new Nobody());
                    long at = System.nanoTime();
                    String s = follow(c, seats(seed, who), () -> true);
                    OUT.println("REPLAY seed " + seed + " people " + who.size() + ": " + s + ", " + (c.size() - c.behind()) + " of " + c.size() + " entries, turn " + c.turnReached + ", " + (System.nanoTime() - at) / 1_000_000 + " ms");
                }
            }
            case "live" -> {
                long seed = Long.parseLong(args[1]);
                int people = Integer.parseInt(args[2]), turns = Integer.parseInt(args[3]), change = Integer.parseInt(args[4]);
                GameTape t = GameTape.record(secret(seed)), c = GameTape.copy(secret(seed));
                List<Channel> who = people(seed, people, wild, turns, t), next = people(seed + 7, people, wild, turns, c);
                trouble(who, wild);
                Thread host = new Thread(() -> { try { play(t, seats(seed, who)); } catch (Throwable e) { OUT.println("(host: " + e + ")"); } });
                host.setDaemon(true);
                host.start();
                JsonObject[] end = {null};
                Throwable[] died = {null};
                Thread copy = new Thread(() -> { try { end[0] = play(c, seats(seed, next)); } catch (Throwable e) { died[0] = e; } });
                copy.setDaemon(true);
                copy.start();
                int most = 0, packets = 0;
                long bytes = 0, at = System.nanoTime();
                while (t.turnReached < change && host.isAlive() && copy.isAlive()) {
                    Thread.sleep(500);
                    JsonObject part = t.since(c.size(), 200);
                    c.add(part);
                    packets++;
                    bytes += part.toString().length();
                    most = Math.max(most, c.behind());
                }
                for (Channel p : who) ((Person) p).stop = true;
                int was = c.turnReached;
                c.live();
                t.close();
                long now = System.nanoTime();
                while (copy.isAlive() && !c.isLive()) Thread.sleep(5);
                long took = (System.nanoTime() - now) / 1_000_000;
                copy.join(600_000);
                int asked = 0;
                for (Channel p : next) asked += ((Person) p).answers;
                OUT.println("LIVE seed " + seed + " people " + people + (wild ? " wild" : "") + ": " + (c.differs() != null ? "DIFFERS " + c.differs() : died[0] != null ? "DIED " + died[0] : end[0] == null ? "HANGS" : "OK")
                        + ", switched at turn " + change + " (copy at " + was + ") in " + took + " ms, then " + asked + " answers to turn " + (end[0] == null ? "?" : end[0].get("turns")) + "; " + packets + " packets, " + bytes + " bytes in " + (now - at) / 1_000_000_000 + " s, at most " + most + " entries behind");
                if (c.differs() == null && end[0] != null) {   // the next heir plays the whole game from the second host's tape
                    GameTape c2 = GameTape.copy(secret(seed));
                    c2.add(c.since(0, Integer.MAX_VALUE));
                    List<Channel> nobody = new ArrayList<>();
                    for (int k = 0; k < people; k++) nobody.add(new Nobody());
                    OUT.println("CHAIN seed " + seed + ": " + follow(c2, seats(seed, nobody), () -> true) + ", " + (c2.size() - c2.behind()) + " of " + c2.size() + " entries, turn " + c2.turnReached);
                }
            }
        }
        System.exit(0);
    }
}
