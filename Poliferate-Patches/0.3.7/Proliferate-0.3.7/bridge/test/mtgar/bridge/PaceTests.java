// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.StaticData;
import forge.game.GameType;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

import mtgar.bridge.PaceWeight.W;

/** 0.3.6: Smart and Slow, how long an action stays on screen by how much it matters to you (PaceWeight). Registered in LiveTests. */
final class PaceTests {
    private PaceTests() {}

    private static void check(boolean ok, String what) { if (!ok) System.out.println("  BAD  " + what); LiveTests.check(ok, what); System.out.println("  ok   " + what); }

    static String many(String name, int n) { return String.join(";", Collections.nCopies(n, name)); }

    /** What the actions of these turns weighed: "attack QUICK", with what they were. You (p0) are the watched seat; Rival (p1) begins. */
    static List<Decider.Paced> board(int turns, String... lines) throws Exception {
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p1", "activephase=MAIN1", "removesummoningsickness=true"));
        for (int i = 0; i < 4; i++) for (String l : List.of("life=30", "hand=", "library=" + many("Wastes", 12))) b.add("p" + i + l);
        for (String l : lines) { String k = l.substring(0, l.indexOf('=') + 1); b.removeIf(x -> x.startsWith(k)); b.add(l); }
        QueueChannel[] pair = QueueChannel.pair();
        WatchMode.register(pair[0]).apply(JsonParser.parseString("{\"watch\":{\"speed\":\"instant\"}}").getAsJsonObject());
        new WatchTests.Collector(pair[1]);
        List<Decider.Paced> got = Collections.synchronizedList(new ArrayList<>());
        Decider.paceSink = got::add;
        System.out.println("  -- " + String.join(" | ", lines));
        try {
            List<LiveGame.Seat> seats = List.of(new LiveGame.Seat("You", LiveTests.FANTASTIC_FOUR, pair[0]), new LiveGame.Seat("Rival", LiveTests.MUTANT_MENACE, null),
                    new LiveGame.Seat("Third", LiveTests.FANTASTIC_FOUR, null), new LiveGame.Seat("Fourth", LiveTests.MUTANT_MENACE, null));
            LiveGame.play(".", seats, 42, b, GameType.Commander, turns, 90, Shortcuts.Options.OFF);
        } finally {
            Decider.paceSink = null;
        }
        List<Decider.Paced> l = List.copyOf(got);
        for (Decider.Paced p : l) System.out.println("     t" + p.turn() + " " + p.kind() + " " + p.weight() + " " + p.base() + "  " + p.what().split("\n")[0]);
        return l;
    }

    static boolean has(List<Decider.Paced> l, String kind, W w) { return l.stream().anyMatch(p -> p.kind().equals(kind) && p.weight() == w); }

    static void paceSmart() throws Exception {
        // ---- the rule itself
        Object[][] resolved = {   // cast as, left the battlefield, yours of them, your own spell -> weight
            { W.NORMAL, 0, 0, false, W.NORMAL }, { W.QUICK, 0, 0, false, W.QUICK }, { W.NORMAL, 1, 0, false, W.NORMAL }, { W.NORMAL, 1, 1, false, W.LONG }, { W.NORMAL, 1, 1, true, W.NORMAL },
            { W.LONGEST, 0, 0, false, W.NORMAL }, { W.LONGEST, 10, 4, false, W.LONGEST }, { W.NORMAL, 10, 0, false, W.LONGEST }, { W.QUICK, 3, 3, false, W.LONGEST }, { W.LONG, 0, 0, false, W.LONG },
        };
        for (Object[] r : resolved) {
            W w = PaceWeight.resolve((W) r[0], (int) r[1], (int) r[2], (boolean) r[3]);
            check(w == r[4], "a " + r[0] + " spell" + ((boolean) r[3] ? " of yours" : "") + " has resolved, " + r[1] + " permanents left, " + r[2] + " of yours: " + w);
        }
        check(PaceWeight.damage(0, 0, false, false) == W.QUICK && PaceWeight.damage(1, 0, false, false) == W.NORMAL && PaceWeight.damage(0, 0, true, false) == W.LONG && PaceWeight.damage(1, 1, false, true) == W.LONG,
                "damage between others: quick; somebody's creature dies: normal; you or yours: long");
        check(PaceWeight.ms(false, W.QUICK, Decider.PACE_ATTACK) == 1500 && PaceWeight.ms(true, W.QUICK, Decider.PACE_ATTACK) == Decider.PACE_ATTACK, "an AI attacking another AI: 1.5 s on Smart, 3 s on Slow");
        check(PaceWeight.ms(false, W.LONG, Decider.PACE_ATTACK) == 5400 && PaceWeight.ms(true, W.LONGEST, 5000) == PaceWeight.MOST_MS, "an attack on you: 5.4 s on Smart; nothing holds longer than 9 s");
        // a hand puts down one card, then the next (with the beat of 200 ms between two things)
        check(PaceWeight.ms(false, W.QUICK, Decider.PACE_LAND, "land") == 900, "a land on Smart: 0.9 s and the beat");
        for (int cast : new int[] { Decider.PACE_CAST, Decider.PACE_CREATURE }) check(PaceWeight.ms(false, W.QUICK, cast, "cast") + PaceWeight.ms(false, W.QUICK, Decider.PACE_RESOLVE, "resolve") == 1500, "a mana rock, ramp, a small creature on Smart: 0.5 s cast, 1 s on the table");
        for (String k : List.of("land", "cast", "resolve")) check(PaceWeight.ms(true, W.QUICK, 1000, k) >= PaceWeight.ms(false, W.QUICK, 1000, k) * 1.6, k + ": Slow is slower than Smart");
        check(PaceWeight.ms(false, W.QUICK, 600, "resolve") == 300 && PaceWeight.ms(false, W.QUICK, Decider.PACE_REPEAT_MS, "trigger") == 175 && PaceWeight.ms(false, W.QUICK, Decider.PACE_ATTACK, "attack") == 1500, "the same trigger again, others' attacks: as before");
        SmartStops s = new SmartStops();
        for (Object[] p : new Object[][] { { "smart", 1.0, true }, { "relaxed", 2.5, true }, { "normal", 1.0, false }, { "fast", 0.5, false } }) {
            s.apply(JsonParser.parseString("{\"enabled\":true,\"oppPace\":\"" + p[0] + "\"}").getAsJsonObject(), null);
            check(s.paceFactor() == (double) p[1] && s.paceWeighted() == (boolean) p[2] && p[0].equals(ScriptPolicy.str(s.toJson(null), "oppPace")), p[0] + ": x" + p[1] + ((boolean) p[2] ? ", weighed" : ", every action its fixed time"));
        }
        // ---- the same in games
        List<Decider.Paced> l = board(2, "p1battlefield=" + many("Hill Giant", 4), "p0battlefield=" + many("Wall of Wood", 6), "p2life=20", "p2battlefield=Wastes", "p3battlefield=" + many("Wall of Wood", 6), "p1hand=Forest");
        check(has(l, "attack", W.QUICK) && has(l, "damage", W.QUICK), "an AI attacks another one, nobody dies: quick");
        check(has(l, "land", W.QUICK), "a land: quick");
        l = board(2, "p1battlefield=" + many("Hill Giant", 4), "p0life=11", "p0battlefield=Wastes", "p2battlefield=" + many("Wall of Wood", 6), "p3battlefield=" + many("Wall of Wood", 6));
        check(has(l, "attack", W.LONG) && has(l, "damage", W.LONG), "an attack on you and its damage: long");
        String lands = many("Swamp", 6) + ";" + many("Plains", 6);
        l = board(4, "p1hand=Wrath of God", "p1battlefield=" + lands, "p0battlefield=" + many("Colossal Dreadmaw", 4), "p2battlefield=" + many("Colossal Dreadmaw", 3), "p3battlefield=" + many("Colossal Dreadmaw", 3));
        check(has(l, "cast", W.LONGEST) && has(l, "resolve", W.LONGEST), "Wrath of God with ten creatures: longest, when it is cast and when it has resolved");
        // (all die a moment after it has resolved: toughness 0)
        l = board(4, "p1hand=Languish", "p1battlefield=" + lands, "p0battlefield=" + many("Serra Angel", 4), "p2battlefield=" + many("Hill Giant", 3), "p3battlefield=" + many("Hill Giant", 3));
        check(has(l, "cast", W.LONGEST) && has(l, "resolve", W.LONGEST), "Languish: creatures that die just after it has resolved count");
        l = board(4, "p1hand=Murder", "p1battlefield=" + lands, "p0battlefield=Colossal Dreadmaw");
        check(has(l, "cast", W.LONG) && has(l, "resolve", W.LONG), "Murder on your creature: long, twice");
        l = board(4, "p1hand=Murder", "p1battlefield=" + lands, "p2battlefield=Colossal Dreadmaw");
        check(has(l, "cast", W.NORMAL) && has(l, "resolve", W.NORMAL), "the same on another player's: normal");
        // ---- what a spell weighs on a given board
        W[] w = new W[8];
        AiChoiceTests.ask = g -> {
            Player you = g.getRegisteredPlayers().get(0), rival = g.getRegisteredPlayers().get(1);
            w[0] = PaceWeight.cast(spell("Wrath of God", rival), you);
            w[1] = PaceWeight.cast(spell("Hill Giant", rival), you);
            w[2] = PaceWeight.cast(spell("Grizzly Bears", rival), you);
            w[3] = PaceWeight.cast(spell("Sol Ring", rival), you);
            w[4] = PaceWeight.cast(spell("Rampant Growth", rival), you);
            w[5] = PaceWeight.cast(spell("Time Walk", rival), you);
            SpellAbility c = spell("Hill Giant", rival);
            c.getHostCard().setCommander(true);
            w[6] = PaceWeight.cast(c, you);
            w[7] = PaceWeight.cast(spell("Divination", rival), you);
        };
        AiChoiceTests.board(2, 1, null, "p0battlefield=Wastes");
        check(w[0] == W.NORMAL, "Wrath of God with nothing to destroy: normal (" + w[0] + ")");
        check(w[1] == W.NORMAL && w[7] == W.NORMAL, "Hill Giant, Divination: normal");
        check(w[2] == W.QUICK && w[3] == W.QUICK && w[4] == W.QUICK, "a two-mana creature, Sol Ring, Rampant Growth: quick " + List.of(w[2], w[3], w[4]));
        check(w[5] == W.LONG && w[6] == W.LONG, "an extra turn, a commander: long");
        // ---- a player is out: a moment for it, on Smart only
        for (String speed : List.of("smart", "normal")) {
            List<Object[]> seen = timed(speed, "p1battlefield=" + many("Hill Giant", 4), "p0battlefield=" + many("Wall of Wood", 6), "p2life=6", "p2battlefield=Wastes", "p3battlefield=" + many("Wall of Wood", 6));
            long gap = -1;
            for (int i = 0; i + 1 < seen.size() && gap < 0; i++) if ("PlayerEliminated".equals(ScriptPolicy.str((JsonObject) seen.get(i)[0], "event"))) gap = (Long) seen.get(i + 1)[1] - (Long) seen.get(i)[1];
            check(speed.equals("smart") ? gap >= 2000 && gap < 4500 : gap >= 0 && gap < 2500, "Third is out, " + speed + ": the next thing after " + gap + " ms");
        }
    }

    private static SpellAbility spell(String name, Player p) {
        Card c = Card.fromPaperCard(StaticData.instance().getCommonCards().getCard(name), p);
        SpellAbility sa = c.getFirstSpellAbility();
        for (SpellAbility s : c.getSpellAbilities()) if (s.isSpell() && s.getApi() != ApiType.Mana) { sa = s; break; }
        sa.setActivatingPlayer(p);
        return sa;
    }

    /** One turn at a real speed, every message with its time. */
    private static List<Object[]> timed(String speed, String... lines) throws Exception {
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p1", "activephase=MAIN1", "removesummoningsickness=true"));
        for (int i = 0; i < 4; i++) for (String l : List.of("life=30", "hand=", "library=" + many("Wastes", 12))) b.add("p" + i + l);
        for (String l : lines) { String k = l.substring(0, l.indexOf('=') + 1); b.removeIf(x -> x.startsWith(k)); b.add(l); }
        QueueChannel[] pair = QueueChannel.pair();
        WatchMode.register(pair[0]).apply(JsonParser.parseString("{\"watch\":{\"speed\":\"" + speed + "\"}}").getAsJsonObject());
        List<Object[]> got = Collections.synchronizedList(new ArrayList<>());
        Thread t = new Thread(() -> { JsonObject m; while ((m = pair[1].receive()) != null) { got.add(new Object[] { m, System.currentTimeMillis() }); if ("gameOver".equals(ScriptPolicy.str(m, "type"))) return; } });
        t.setDaemon(true);
        t.start();
        List<LiveGame.Seat> seats = List.of(new LiveGame.Seat("You", LiveTests.FANTASTIC_FOUR, pair[0]), new LiveGame.Seat("Rival", LiveTests.MUTANT_MENACE, null),
                new LiveGame.Seat("Third", LiveTests.FANTASTIC_FOUR, null), new LiveGame.Seat("Fourth", LiveTests.MUTANT_MENACE, null));
        LiveGame.play(".", seats, 42, b, GameType.Commander, 2, 90, Shortcuts.Options.OFF);
        t.join(3000);
        synchronized (got) { return new ArrayList<>(got); }
    }

    /**
     * Measuring only (named): the same seeded four-player games, every action's time at each speed (thinking and page left out).
     * probe.seeds games of probe.turns turns.
     */
    static void paceProbe() throws Exception {
        String[] speeds = { "Slow 0.3.5", "Fast", "Normal", "Smart", "Slow" };
        Map<String, double[]> by = new TreeMap<>();
        double[] total = new double[5];
        int turns = 0, wipes = 0;
        for (int g = 0; g < Integer.getInteger("probe.seeds", 4); g++) {
            QueueChannel[] pair = QueueChannel.pair();
            WatchMode.register(pair[0]).apply(JsonParser.parseString("{\"watch\":{\"speed\":\"instant\"}}").getAsJsonObject());
            new WatchTests.Collector(pair[1]);
            List<Decider.Paced> got = Collections.synchronizedList(new ArrayList<>());
            Decider.paceSink = got::add;
            JsonObject r;
            try {
                List<LiveGame.Seat> seats = new ArrayList<>(WatchTests.seats(pair[0]));
                seats.add(new LiveGame.Seat("Cara", "Mutant Menace", null));
                r = LiveGame.play(LiveTests.decksDir(), seats, 7 + g, null, GameType.Commander, Integer.getInteger("probe.turns", 40), 100);
            } finally { Decider.paceSink = null; }
            turns += r.get("turns").getAsInt();
            double[] game = new double[5];
            long[] used = new long[5];
            int turn = -1;
            String last = "", lastPlain = "";
            for (Decider.Paced p : got) {
                if (p.turn() != turn) { turn = p.turn(); used = new long[5]; last = lastPlain = ""; }
                boolean beat = !last.isEmpty() && !last.equals(p.kind()) && !p.kind().equals("resolve"), plainBeat = p.plain() > 0 && !lastPlain.isEmpty() && !lastPlain.equals(p.kind()) && !p.kind().equals("resolve");
                last = p.kind();
                if (p.plain() > 0) lastPlain = p.kind();
                if (p.weight() == W.LONGEST && p.kind().equals("resolve")) wipes++;
                double[] row = by.computeIfAbsent(p.kind() + " " + p.weight().ordinal() + p.weight(), k -> new double[6]);
                row[5]++;
                for (int i = 0; i < 5; i++) {
                    boolean slow = i == 4, weighed = i >= 3;
                    double f = new double[] { 1.6, 0.5, 1, 1, SmartStops.SLOW }[i];
                    long ms = weighed ? slow && p.kind().equals("turn") ? 0 : PaceWeight.ms(slow, p.weight(), p.base(), p.kind()) : Math.round(p.plain() * f);
                    if (weighed ? beat : plainBeat) ms += Math.round(Decider.PACE_BEAT * (weighed ? Math.min(f, PaceWeight.factor(slow, p.weight())) : f));
                    ms = Math.max(0, Math.min(ms, Decider.turnCapMs(f) * (weighed && p.weight().compareTo(W.LONG) >= 0 ? 2 : 1) - used[i]));
                    used[i] += ms;
                    row[i] += ms / 1000.0;
                    game[i] += ms / 1000.0;
                }
            }
            System.out.printf("  game %d: %s turns, %d actions; seconds shown: %s%n", g, r.get("turns"), got.size(), row(game, 1));
            for (int i = 0; i < 5; i++) total[i] += game[i];
        }
        System.out.println("  kind and weight | times | average seconds: " + String.join(", ", speeds));
        for (var e : by.entrySet()) System.out.printf("  %-18s %5.0f  %s%n", e.getKey(), e.getValue()[5], row(e.getValue(), e.getValue()[5]));
        System.out.printf("  a round of four turns: %s   (%d turns, %d wipes)%n", row(total, turns / 4.0), turns, wipes);
    }

    private static String row(double[] v, double by) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < 5; i++) s.append(String.format("%8.1f", v[i] / by));
        return s.toString();
    }
}
