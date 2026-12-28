// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import forge.ai.SmartAi;
import forge.game.GameType;

/**
 * 0.3.8, the owner's game of Dec 27, 2026: an AI ran into walls while another player was open, and took an artifact instead
 * of the sweep a turn before it died. Each board is played with the piece of
 * {@link SmartAi} off (the AI of 0.3.7) and on, and there are boards where the other choice is right.
 */
final class AiTargetsTests {
    private AiTargetsTests() {}

    private interface Work { void run() throws Exception; }

    private static void without(String piece, Work w) throws Exception {
        SmartAi.test = (p, x) -> !x.equals(piece) && !x.equals(SmartAi.TARGET) && !x.equals(SmartAi.BLOCK_TRADE);
        try { w.run(); } finally { SmartAi.test = null; }
    }

    private static String many(String n, int k) { return BoardsQaTests.many(n, k); }

    /** The AI's first attack: "Fourth: 4 creatures", or "nobody". */
    private static String attack(String... lines) throws Exception {
        AiChoiceTests.Seat s = AiChoiceTests.board(4, 3, null, lines);
        synchronized (s.log) {
            for (String l : s.log) if (l.startsWith("ATTACK Opponent -> ") && l.contains("@ turn 2 "))
                return l.substring(19, l.indexOf(':')) + ": " + l.substring(l.indexOf(": ") + 2, l.indexOf(" @ turn")).split("\\), |, (?=[A-Z])").length + " creatures";
        }
        return "nobody";
    }

    static void openPlayer() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String wall = "battlefield=" + many("Wall of Wood", 6), giants = "p1battlefield=" + many("Hill Giant", 4);
        String[] walls = { giants, "p0" + wall, "p2" + wall, "p3battlefield=" + many("Gilded Lotus", 2) };
        without(SmartAi.OPEN, () -> f.check(!attack(walls).startsWith("Fourth"), "0.3.7: four Hill Giants run into the walls"));
        String a = attack(walls);
        f.check(a.startsWith("Fourth: 4"), "You and Third have six walls each, Fourth has two Lotuses and no creature: Fourth is attacked by all four (" + a + ")");
        // somebody far behind with nothing on the table: no pokes, whoever it is
        long before = BoardsQaTests.seed;
        int hits = 0, home = 0;
        int[] pokes = new int[1];
        try {
            for (int seed = 1; seed <= 6; seed++) {
                BoardsQaTests.seed = seed;
                for (String[] b : new String[][] { { "p0battlefield=Wastes", "p2" + wall, "p3" + wall }, { "p0" + wall, "p2" + wall, "p3battlefield=Wastes" } }) {
                    without(SmartAi.OPEN_STRICT, () -> { if (!attack(giants, b[0], b[1], b[2]).equals("nobody")) pokes[0]++; });
                    a = attack(giants, b[0], b[1], b[2]);
                    if (a.equals("nobody")) home++; else hits++;
                }
            }
        } finally { BoardsQaTests.seed = before; }
        f.check(pokes[0] >= 3, "without the strict rule: about every second time (" + pokes[0] + " of 12)");
        f.check(home == 12, "far behind, thirty life: left alone and not into the walls instead, the same for You and Fourth (" + home + " of 12 at home, " + hits + " attacks)");
        a = attack(giants, "p0" + wall, "p2" + wall, "p3battlefield=Rhystic Study");
        f.check(a.startsWith("Fourth: 4"), "far behind, but with a Rhystic Study: attacked (" + a + ")");
        a = attack(giants, "p0" + wall, "p2" + wall, "p3battlefield=" + many("Wastes", 6), "p3hand=" + many("Wastes", 7));
        f.check(a.startsWith("Fourth: 4"), "far behind, but seven cards and the mana for them: attacked (" + a + ")");
        a = attack(giants + ";Scroll Thief", "p0" + wall, "p2" + wall, "p3battlefield=Wastes");
        f.check(a.equals("Fourth: 1 creatures"), "far behind: only the Scroll Thief goes, for its card (" + a + ")");
        a = attack(giants, "p0" + wall, "p2battlefield=" + many("Gilded Lotus", 2), "p3battlefield=Wastes");
        f.check(a.startsWith("Third: 4"), "two are open: not the one far behind (" + a + ")");
        a = attack(giants, "p0" + wall, "p2" + wall, "p3battlefield=Wastes", "p3life=20");
        f.check(a.startsWith("Fourth"), "far behind, but dead in two attacks: finished (" + a + ")");
        // Ghostly Prison: two mana for each attacker, and its only blocker stops the best one (owner's decks, game 37)
        String[] prison = { "p1battlefield=Craw Wurm;" + many("Memnite", 7) + ";" + many("Island", 10), "p0battlefield=Ghostly Prison;Wall of Wood;" + many("Gilded Lotus", 4), "p2battlefield=" + many("Gilded Lotus", 3), "p3" + wall, "p2life=38" };
        without(SmartAi.OPEN, () -> { String o = attack(prison); f.check(!o.startsWith("Third"), "0.3.7: pays for an attack that does little, or stays home, and Third is open: " + o); });
        a = attack(prison);
        f.check(a.startsWith("Third: 8"), "all eight at Third, for free (" + a + ")");
        prison[2] = "p2battlefield=Wastes";
        try {
            int third = 0;
            for (int seed = 1; seed <= 6; seed++) { BoardsQaTests.seed = seed; if (attack(prison).startsWith("Third: 8")) third++; }
            f.check(third == 6, "the same with nothing else on Third's side, every time: " + third + " of 6");
        } finally { BoardsQaTests.seed = before; }
        a = attack("p1battlefield=" + many("Colossal Dreadmaw", 4) + ";" + many("Island", 10), "p0battlefield=Ghostly Prison;" + many("Gilded Lotus", 5), "p2battlefield=" + many("Hill Giant", 5), "p3" + wall);
        f.check(a.startsWith("You: 4"), "the tax is paid when that attack does the most (" + a + ")");
        a = attack("p1battlefield=" + many("Hill Giant", 3), "p0battlefield=" + many("Colossal Dreadmaw", 3), "p2battlefield=" + many("Colossal Dreadmaw", 3), "p1life=60", "p3battlefield=" + many("Gilded Lotus", 3));
        f.check(a.equals("nobody") || a.startsWith("Fourth"), "never into the Dreadmaws (" + a + ")");
        a = attack("p1battlefield=" + many("Colossal Dreadmaw", 4), "p0battlefield=Wastes", "p2battlefield=Grizzly Bears", "p3battlefield=" + many("Hill Giant", 5));
        f.check(a.startsWith("Fourth"), "Dreadmaws get through the strongest player's blockers: he is attacked, not the open You (" + a + ")");
        a = attack("p1life=10", "p1battlefield=" + many("Hill Giant", 4), "p0battlefield=Wastes", "p2battlefield=" + many("Hill Giant", 6), "p3battlefield=Wastes");
        f.check(a.equals("nobody") || a.endsWith(": 1 creatures"), "ten life, and Third's six Giants would kill it: its blockers stay home, open players or not (" + a + ")");
        f.done();
    }

    /** What is left of Third's creatures after Megaton's Fate, and whether the AI took the Treasures. */
    private static String fate(String... lines) throws Exception {
        List<String> l = new ArrayList<>(List.of("p1hand=Megaton's Fate", "p0battlefield=Temple Bell;Grizzly Bears", "p0life=20"));
        l.addAll(List.of(lines));
        AiChoiceTests.Seat s = AiChoiceTests.board(4, 3, null, l.toArray(new String[0]));
        return s.cast("Opponent", "Megaton's Fate").isEmpty() ? "not cast" : s.on("You", "Temple Bell") == 0 ? "artifact" : "sweep";
    }

    /** Is Blasphemous Act cast on its first turn? */
    private static boolean act(String... lines) throws Exception { return onTurn2("Blasphemous Act", lines); }

    private static boolean onTurn2(String card, String... lines) throws Exception {
        for (String l : AiChoiceTests.board(4, 3, null, lines).cast("Opponent", card)) if (l.contains("@ turn 2 ")) return true;
        return false;
    }

    static void sweepFirst() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lands = many("Mountain", 6), own = ";" + many("Grizzly Bears", 3);
        String[] army = { "p1life=25", "p1battlefield=" + lands + own, "p2battlefield=" + many("Hill Giant", 14), "p3battlefield=Wastes" };
        String[] ahead = { "p1life=30", "p1battlefield=" + lands + ";" + many("Colossal Dreadmaw", 4), "p2battlefield=Hill Giant", "p3battlefield=Wastes" };
        long before = BoardsQaTests.seed;
        try {
            for (int seed = 1; seed <= 3; seed++) {
                BoardsQaTests.seed = seed;
                without(SmartAi.SWEEP, () -> { String o = fate(army); f.check(o.equals("artifact"), "0.3.7, fourteen Giants about to kill it: " + o); });
                String n = fate(army);
                f.check(n.equals("sweep"), "fourteen Giants about to kill it: the sweep (" + n + ")");
                n = fate(ahead);
                f.check(!n.equals("sweep"), "its own four Dreadmaws would die for a Giant and a Bear: no sweep (" + n + ")");
            }
        } finally { BoardsQaTests.seed = before; }
        // a sweep that is the whole card: what all rivals have counts, not only the one with the least life
        String[] act = { "p1hand=Blasphemous Act", "p1battlefield=" + many("Mountain", 9), "p0life=10", "p0battlefield=Forest", "p2battlefield=" + many("Colossal Dreadmaw", 3), "p3battlefield=" + many("Colossal Dreadmaw", 3) };
        without(SmartAi.SWEEP, () -> f.check(!act(act), "0.3.7: Blasphemous Act stays in hand because You have the least life and no creature"));
        f.check(act(act), "Blasphemous Act for six Dreadmaws of Third and Fourth");
        act[1] = "p1battlefield=" + many("Mountain", 9) + ";" + many("Colossal Dreadmaw", 4);
        act[4] = "p2battlefield=" + many("Hill Giant", 2);
        act[5] = "p3battlefield=" + many("Hill Giant", 2);
        f.check(!act(act), "kept while its own four Dreadmaws are the best on the table");
        // the same for -4/-4: Third has the creatures, You the most life
        for (String[] w : new String[][] { { "Languish", "Swamp;Swamp;Swamp;Swamp", "p0life=40" } }) {
            String[] b = { "p1hand=" + w[0], "p1battlefield=" + w[1], w[2], "p0battlefield=Forest", "p2battlefield=" + many("Hill Giant", 5), "p3battlefield=Forest" };
            without(SmartAi.SWEEP, () -> f.check(!onTurn2(w[0], b), "0.3.7: " + w[0] + " stays in hand, only You are looked at"));
            f.check(onTurn2(w[0], b), w[0] + " for Third's five Giants");
            b[1] += ";" + many("Vampire Nighthawk", 5);
            b[4] = "p2battlefield=Hill Giant;Hill Giant";
            f.check(!onTurn2(w[0], b), w[0] + " is kept when its own five Nighthawks would die for two Giants");
        }
        f.done();
    }

    /** What the AI's Lightning Bolt hits first, or "held". */
    private static String bolt(String... lines) throws Exception {
        List<String> l = new ArrayList<>(List.of("p1hand=Lightning Bolt", "p1battlefield=Mountain", "p0life=15", "p3battlefield=Wastes"));
        l.addAll(List.of(lines));
        List<String> c = AiChoiceTests.board(4, 6, null, l.toArray(new String[0])).cast("Opponent", "Lightning Bolt");
        return c.isEmpty() ? "held" : c.get(0).substring(c.get(0).indexOf("-> ") + 3, c.get(0).indexOf(" @ "));
    }

    static void burn() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String[] other = { "p0battlefield=Grizzly Bears", "p2battlefield=Vampire Nighthawk;Hill Giant" };
        without(SmartAi.BURN, () -> { String o = bolt(other); f.check(!o.contains("Nighthawk"), "0.3.7: only You, with the least life, are looked at: " + o); });
        String n = bolt(other);
        f.check(n.contains("Nighthawk"), "Third's Nighthawk, not the Bears of the one with the least life (" + n + ")");
        n = bolt("p0battlefield=Vampire Nighthawk", "p2battlefield=Grizzly Bears;Grizzly Bears");
        f.check(n.contains("Nighthawk"), "your Nighthawk when that is the best (" + n + ")");
        String[] small = { "p0battlefield=Jace Beleren|Counters:LOYALTY=3", "p2battlefield=Vampire Nighthawk;Hill Giant" };
        without(SmartAi.BURN, () -> { String o = bolt(small); f.check(o.contains("Jace"), "0.3.7: a planeswalker before everything else: " + o); });
        n = bolt(small);
        f.check(n.contains("Nighthawk"), "a small planeswalker against a Nighthawk: the Nighthawk (" + n + ")");
        n = bolt("p0battlefield=Liliana, Dreadhorde General|Counters:LOYALTY=3;Grizzly Bears", "p2battlefield=Hill Giant");
        f.check(n.contains("Liliana"), "a mighty planeswalker it can kill: that one (" + n + ")");
        String[] hurt = { "p0battlefield=Jace Beleren|Counters:LOYALTY=6;Colossal Dreadmaw", "p2battlefield=Colossal Dreadmaw" };
        without(SmartAi.BURN, () -> { String o = bolt(hurt); f.check(o.contains("Jace"), "0.3.7: the card is spent on a planeswalker that survives it: " + o); });
        n = bolt(hurt);
        f.check(!n.contains("Jace"), "a planeswalker that survives it isn't worth the card (" + n + ")");
        n = bolt("p0battlefield=Jace Beleren|Counters:LOYALTY=10;Colossal Dreadmaw", "p2battlefield=Colossal Dreadmaw");
        f.check(n.contains("Jace"), "unless it is about to use its last ability (" + n + ")");
        f.done();
    }

    /** How many creatures attack a planeswalker and how many its controller on the first turn: "4+0". */
    private static String split(String... lines) throws Exception {
        AiChoiceTests.Seat s = AiChoiceTests.board(4, 3, null, lines);
        int walker = 0, player = 0;
        synchronized (s.log) {
            for (String l : s.log) if (l.startsWith("ATTACK Opponent -> ") && l.contains("@ turn 2 ")) {
                int n = l.substring(l.indexOf(": ") + 2, l.indexOf(" @ turn")).split("\\), |, (?=[A-Z])").length;
                if (l.startsWith("Jace", 19)) walker += n; else player += n;
            }
        }
        return walker + "+" + player;
    }

    private static boolean steals(String card, String... lines) throws Exception {
        return AiChoiceTests.board(4, 3, null, lines).cast("Opponent", "Agent of Treachery").toString().contains("[" + card);
    }

    static void walker() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String giants = "p1battlefield=" + many("Hill Giant", 4), jace = "p3battlefield=Jace Beleren|Counters:LOYALTY=", rich = ";" + many("Gilded Lotus", 3);
        String[] dying = { giants, "p0battlefield=Wastes", "p2battlefield=Wastes", "p3life=20", jace + "3" + rich };
        without(SmartAi.WALKER, () -> { String o = split(dying); f.check(!o.startsWith("0"), "0.3.7: the planeswalker first, though its controller is nearly dead: " + o); });
        String a = split(dying);
        f.check(a.equals("0+4"), "twelve damage at twenty life: the player, dead in two attacks (" + a + ")");
        a = split(giants, "p0battlefield=Wastes", "p2battlefield=Wastes", "p3life=40", jace + "3" + rich);
        f.check(!a.startsWith("0"), "at 40 life the planeswalker it can kill is worth it (" + a + ")");
        a = split(giants, "p0battlefield=Wastes", "p2battlefield=Wastes", "p3life=20", jace + "10" + rich);
        f.check(!a.startsWith("0"), "about to use its last ability: the planeswalker, whatever else (" + a + ")");
        String[] survives = { "p1battlefield=Hill Giant", "p0battlefield=Wastes", "p2battlefield=Wastes", "p3life=40", jace + "6;" + many("Gilded Lotus", 9) };
        without(SmartAi.WALKER, () -> { String o = split(survives); f.check(o.equals("1+0"), "0.3.7: one Giant at a planeswalker with six loyalty: " + o); });
        a = split(survives);
        f.check(a.equals("0+1"), "a small part of a big board, and it would survive: the player (" + a + ")");
        String[] karn = { "p1battlefield=Memnite", "p0battlefield=Wastes", "p2battlefield=Wastes", "p3life=40", jace + "6" };
        without(SmartAi.WALKER, () -> { String o = split(karn); f.check(o.equals("1+0"), "0.3.7: a 1/1 at a planeswalker with six loyalty: " + o); });
        a = split(karn);
        f.check(a.startsWith("0"), "one damage at six loyalty does nothing, even when it is all he has (" + a + ")");
        karn[4] = jace + "8";
        karn[0] = "p1battlefield=Hill Giant;Hill Giant";
        a = split(karn);
        f.check(a.equals("2+0"), "six damage at eight loyalty, and it is most of what he has: the planeswalker (" + a + ")");
        String[] steal = { "p1hand=Agent of Treachery", "p1battlefield=" + many("Island", 7), "p0battlefield=Jace Beleren|Counters:LOYALTY=3", "p2battlefield=Colossal Dreadmaw", "p3battlefield=Wastes" };
        without(SmartAi.WALKER, () -> f.check(steals("Jace Beleren", steal), "0.3.7: steals a planeswalker with three loyalty, not the 6/6"));
        f.check(steals("Colossal Dreadmaw", steal), "steals the 6/6");
        steal[2] = "p0battlefield=Liliana, Dreadhorde General|Counters:LOYALTY=6";
        steal[3] = "p2battlefield=Grizzly Bears";
        f.check(steals("Liliana, Dreadhorde General", steal), "but Liliana before a Bear");
        f.done();
    }

    /** The first target of the card in the first round, or "held". */
    private static String aims(String card, String... lines) throws Exception {
        List<String> c = AiChoiceTests.board(4, 6, null, lines).cast("Opponent", card);
        return c.isEmpty() ? "held" : c.get(0).substring(c.get(0).indexOf("-> ") + 3, c.get(0).indexOf(" @ "));
    }

    static void value() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hand = "p1hand=Vindicate", lands = "p1battlefield=Plains;Swamp;Swamp";
        String[] study = { hand, lands, "p0battlefield=Hill Giant", "p2battlefield=Rhystic Study", "p3battlefield=Wastes" };
        without(SmartAi.VALUE, () -> { String o = aims("Vindicate", study); f.check(o.contains("Giant"), "0.3.7: a plain 3/3 before an engine that draws every turn: " + o); });
        String a = aims("Vindicate", study);
        f.check(a.contains("Rhystic"), "the engine that draws every turn before a plain 3/3 (" + a + ")");
        a = aims("Vindicate", hand, lands, "p0battlefield=Rhystic Study", "p2battlefield=Hill Giant", "p3battlefield=Wastes");
        f.check(a.contains("Rhystic"), "the same with the seats changed (" + a + ")");
        a = aims("Vindicate", hand, lands, "p0battlefield=Wavebreak Hippocamp", "p2battlefield=Panharmonicon", "p3battlefield=Wastes");
        f.check(a.contains("Panharmonicon"), "what doubles triggers before a creature that draws a card now and then (" + a + ")");
        a = aims("Vindicate", hand, lands, "p0battlefield=Colossal Dreadmaw", "p2battlefield=Rhystic Study", "p3battlefield=Wastes");
        f.check(a.contains("Dreadmaw"), "a 6/6 stays above it (" + a + ")");
        a = aims("Vindicate", hand, lands, "p0battlefield=Hill Giant", "p2battlefield=Bonesplitter", "p3battlefield=Howling Mine");
        f.check(a.contains("Giant"), "an Equipment changes one creature, Howling Mine helps everybody: the 3/3 (" + a + ")");
        a = aims("Vindicate", hand, lands, "p1life=5", "p0battlefield=Hill Giant;Hill Giant;Rhystic Study;Gilded Lotus", "p2battlefield=Rhystic Study", "p3battlefield=Wastes");
        f.check(a.contains("Giant"), "about to die to creatures: an attacker, not the engine or the rock beside it (" + a + ")");
        // duel table 1600: Utter End at Herald's Horn, though Kaalia was there (both seats, so that the board of the owner doesn't decide)
        for (String[] where : new String[][] { { "p0", "p2" }, { "p2", "p0" } }) for (String cheap : new String[] { "Herald's Horn", "Hazoret's Monument" }) {
            a = aims("Vindicate", hand, lands, where[0] + "battlefield=Kaalia of the Vast", where[1] + "battlefield=" + cheap, "p3battlefield=Wastes");
            f.check(a.contains("Kaalia"), "Kaalia, not " + cheap + ", which only makes spells cheaper (" + a + ")");
        }
        a = aims("Vindicate", hand, lands, "p0battlefield=Herald's Horn", "p2battlefield=Gilded Goose", "p3battlefield=Rhystic Study");
        f.check(a.contains("Rhystic"), "the real engine before both (" + a + ")");
        f.done();
    }

    static void who() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String[] edict = { "p1hand=Diabolic Edict", "p1battlefield=Swamp;Swamp", "p0life=90", "p0battlefield=Wastes", "p2battlefield=Colossal Dreadmaw", "p3battlefield=Wastes" };
        without(SmartAi.WHO, () -> { String o = AiChoiceTests.board(4, 6, null, edict).cast("Opponent", "Diabolic Edict").toString(); f.check(!o.contains("@ turn 1 ") && !o.contains("@ turn 2 "), "0.3.7: the one with the most life has no creature, so nobody is asked: " + o); });
        String a = aims("Diabolic Edict", edict);
        f.check(a.contains("Third"), "the one who has a creature to lose (" + a + ")");
        a = AiChoiceTests.board(4, 6, null, edict).cast("Opponent", "Diabolic Edict").toString();
        f.check(a.contains("@ turn 1 ") || a.contains("@ turn 2 "), "and at once: " + a);
        a = aims("Diabolic Edict", "p1hand=Diabolic Edict", "p1battlefield=Swamp;Swamp", "p0battlefield=Colossal Dreadmaw;" + many("Memnite", 3), "p2battlefield=Vampire Nighthawk", "p3battlefield=Wastes");
        f.check(a.contains("Third"), "a lone Nighthawk, not the player who gives up a Memnite (" + a + ")");
        int[] old = new int[4], now = new int[4], even = new int[4], hold = new int[4], cards = new int[4];
        long before = BoardsQaTests.seed;
        String[] names = { "You", "Opponent", "Third", "Fourth" };
        String lose = "Sovereign's Bite";
        String[] last = { "p1hand=" + lose, "p1battlefield=Swamp;Swamp", "p0battlefield=Wastes", "p2battlefield=Wastes", "p3battlefield=" + many("Colossal Dreadmaw", 4) };
        String[] same = { "p1hand=" + lose, "p1battlefield=Swamp;Swamp", "p0battlefield=Hill Giant", "p2battlefield=Hill Giant", "p3battlefield=Hill Giant" };
        String[] dead = { "p1hand=" + lose, "p1battlefield=Swamp;Swamp", "p0battlefield=Wastes", "p2battlefield=Wastes", "p2life=3", "p3battlefield=" + many("Hill Giant", 4) };
        String[] mind = { "p1hand=Mind Rot", "p1battlefield=Swamp;Swamp;Swamp", "p0battlefield=Wastes", "p2battlefield=Wastes", "p3battlefield=" + many("Colossal Dreadmaw", 4), "p0hand=Plains;Plains", "p2hand=Plains;Plains", "p3hand=Plains;Plains" };
        try {
            for (int seed = 1; seed <= 12; seed++) {
                BoardsQaTests.seed = seed;
                if (seed <= 3) {
                    without(SmartAi.WHO, () -> { String o = aims(lose, last); for (int j = 0; j < 4; j++) if (o.contains(names[j])) old[j]++; });
                    String l = aims(lose, last), d = aims(lose, dead), m = aims("Mind Rot", mind);
                    for (int j = 0; j < 4; j++) { if (l.contains(names[j])) now[j]++; if (d.contains(names[j])) hold[j]++; if (m.contains(names[j])) cards[j]++; }
                }
                String e = aims(lose, same);
                for (int j = 0; j < 4; j++) if (e.contains(names[j])) even[j]++;
            }
        } finally { BoardsQaTests.seed = before; }
        String show = "You/Third/Fourth: ";
        f.check(old[3] == 0, "0.3.7: life loss goes to the next in turn order, not to the leader; " + show + old[0] + "/" + old[2] + "/" + old[3]);
        f.check(now[3] == 3, "life loss at the leader, who sits last; " + show + now[0] + "/" + now[2] + "/" + now[3]);
        f.check(hold[2] == 3, "somebody it kills first; " + show + hold[0] + "/" + hold[2] + "/" + hold[3]);
        f.check(cards[3] == 3, "discard at the leader; " + show + cards[0] + "/" + cards[2] + "/" + cards[3]);
        f.check(even[0] <= 7 && even[2] <= 7 && even[3] <= 7 && even[0] + even[2] + even[3] == 12, "three equal boards: by chance; " + show + even[0] + "/" + even[2] + "/" + even[3]);
        f.done();
    }

    /** Is the card still on the AI's battlefield after its first upkeep? */
    private static boolean kept(String card, String... lines) throws Exception {
        return AiChoiceTests.board(4, 3, null, lines).on("Opponent", card) == 1;
    }

    static void upkeep() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String[] b = { "p1hand=Hill Giant;Divination;Grizzly Bears", "p1battlefield=Mystic Remora|Counters:AGE=2;" + many("Island", 4) + ";Mountain", "p0battlefield=Wastes", "p2battlefield=Wastes", "p3battlefield=Wastes" };
        without(SmartAi.UPKEEP, () -> f.check(kept("Mystic Remora", b), "0.3.7: three of five mana for Mystic Remora, whatever is in hand"));
        f.check(!kept("Mystic Remora", b), "three of five mana, and cards in hand to cast with it: it goes");
        b[0] = "p1hand=Island;Island";
        f.check(kept("Mystic Remora", b), "nothing else to do with the mana: paid");
        b[0] = "p1hand=Hill Giant;Divination;Grizzly Bears";
        b[1] = "p1battlefield=Mystic Remora;" + many("Island", 3) + ";Mountain";
        f.check(kept("Mystic Remora", b), "the first bill of one mana: paid");
        b[1] = "p1battlefield=Mystic Remora|Counters:AGE=1;" + many("Island", 4) + ";Mountain";
        f.check(kept("Mystic Remora", b), "two of five mana: paid");
        b[1] = "p1battlefield=Illusions of Grandeur|Counters:AGE=1;" + many("Island", 5) + ";Mountain";
        f.check(kept("Illusions of Grandeur", b), "losing it costs twenty life: paid");
        f.done();
    }

    static void rivalFirst() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        // Balefire Liege: "whenever you cast a red spell, 3 damage to target player or planeswalker"
        String[] b = { "p1hand=Hill Giant", "p1battlefield=Balefire Liege;Chandra, Torch of Defiance|Counters:LOYALTY=4;" + many("Mountain", 4), "p0battlefield=Wastes", "p2battlefield=Wastes", "p3battlefield=Wastes" };
        without(SmartAi.RIVAL_FIRST, () -> { String o = aims("Balefire Liege", b); f.check(o.contains("Chandra") || o.contains("Opponent"), "0.3.7: at its own Chandra: " + o); });
        String a = aims("Balefire Liege", b);
        f.check(a.contains("You") || a.contains("Third") || a.contains("Fourth"), "at a rival (" + a + ")");
        f.done();
    }

    /** Who attacked whom in each of the first rounds: "Opponent>You", in turn order; one round is the turns of the three AIs. */
    private static List<List<String>> rounds(int until, String... lines) throws Exception {
        AiChoiceTests.Seat s = AiChoiceTests.board(4, until, null, lines);
        List<List<String>> out = new ArrayList<>();
        synchronized (s.log) {
            for (String l : s.log) if (l.startsWith("ATTACK ")) {
                int round = (Integer.parseInt(l.replaceAll("(?s).*@ turn (\\d+) .*", "$1")) - 1) / 4;
                if (round * 4 + 1 >= until) continue;
                while (out.size() <= round) out.add(new ArrayList<>());
                String who = l.substring(7, l.indexOf(" -> ")), whom = l.substring(l.indexOf(" -> ") + 4, l.indexOf(':'));
                if (!out.get(round).contains(who + ">" + whom)) out.get(round).add(who + ">" + whom);
            }
        }
        return out;
    }

    private static int most(List<List<String>> rounds, String whom) {
        int most = 0;
        for (List<String> r : rounds) most = Math.max(most, (int) r.stream().filter(x -> x.endsWith(">" + whom)).count());
        return most;
    }

    static void calm() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String army = "battlefield=Hill Giant;Hill Giant;" + many("Wall of Wood", 5);
        String[] weak = { "p1" + army, "p2" + army, "p3" + army, "p0battlefield=Rhystic Study", "p0life=26" };   // far behind, but worth an attack
        String[] leader = { "p1" + army, "p2" + army, "p3" + army, "p0battlefield=" + many("Gilded Lotus", 9), "p0life=60" };
        String[] dying = { "p1" + army, "p2" + army, "p3" + army, "p0battlefield=Wastes", "p0life=9" };
        long before = BoardsQaTests.seed;
        int old = 0, now = 0, lead = 0, dead = 0, runs = 6;
        try {
            for (int seed = 1; seed <= runs; seed++) {
                BoardsQaTests.seed = seed;
                int[] o = new int[1];
                without(SmartAi.CALM, () -> o[0] = most(rounds(5, weak), "You"));
                old = Math.max(old, o[0]);
                now = Math.max(now, most(rounds(5, weak), "You"));
                if (most(rounds(5, leader), "You") == 3) lead++;
                if (most(rounds(5, dying), "You") == 2) dead++;
            }
        } finally { BoardsQaTests.seed = before; }
        f.check(old == 3, "without it: all three AIs attack the weak You in one round (at most " + old + ")");
        f.check(now >= 1 && now <= 2, "with it: at most two of them in a round (at most " + now + ")");
        f.check(lead == runs, "the player who is far ahead is attacked by all three (" + lead + " of " + runs + ")");
        f.check(dead == runs, "nine life: the second one finishes what the first began (" + dead + " of " + runs + ")");
        f.done();
    }

    static void sureKill() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String giants = "p1battlefield=" + many("Hill Giant", 4), wall = "battlefield=" + many("Wall of Wood", 6);
        String a = attack(giants, "p0" + wall, "p2battlefield=Hill Giant", "p2life=9", "p3battlefield=" + many("Gilded Lotus", 3));
        f.check(a.startsWith("Third"), "Third has a blocker and nine life, Fourth is open: Third, who surely dies (" + a + ")");
        a = attack(giants, "p1life=8", "p0battlefield=" + many("Colossal Dreadmaw", 3), "p2battlefield=Wastes", "p2life=12", "p3" + wall);
        f.check(a.equals("Third: 4 creatures"), "it takes all four, though the Dreadmaws could strike back (" + a + ")");
        a = attack(giants, "p0battlefield=Gilded Lotus", "p0life=9", "p2battlefield=" + many("Gilded Lotus", 4), "p2life=9", "p3battlefield=" + many("Gilded Lotus", 9));
        f.check(a.startsWith("You") || a.startsWith("Third"), "two could die, and Fourth leads: one of the two (" + a + ")");
        // You only die with the Lightning Bolt on top; Third dies from the attack alone
        String[] maybe = { giants + ";Mountain", "p1hand=Lightning Bolt", "p0battlefield=" + many("Gilded Lotus", 6), "p0life=15", "p2battlefield=Wastes", "p2life=12", "p3battlefield=Wastes" };
        without(SmartAi.SURE_KILL, () -> { String o = attack(maybe); f.check(o.startsWith("You"), "without it: at You, who only die with the Bolt as well: " + o); });
        a = attack(maybe);
        f.check(a.startsWith("Third: 4"), "Third dies from the attack alone (" + a + ")");
        a = attack(giants, "p0battlefield=" + many("Gilded Lotus", 6), "p2battlefield=Wastes", "p2life=13", "p3battlefield=Wastes");
        f.check(a.startsWith("You"), "one life too many: the leader, as before (" + a + ")");
        f.done();
    }

    /** Ghalta (12/12 trample, your commander) and a 9/3 without trample attack the AI: its commander damage and life afterwards, "20/21". */
    private static String ghalta(int before, int life, String blockers) throws Exception {
        java.util.function.Function<forge.game.Game, forge.game.player.Player> ai = g -> g.getRegisteredPlayers().stream().filter(p -> p.getName().equals("Opponent")).findFirst().get();
        AiChoiceTests.ask = g -> ai.apply(g).addCommanderDamage(g.getCardsIn(forge.game.zone.ZoneType.Battlefield).stream().filter(c -> c.getName().equals("Ghalta, Primal Hunger")).findFirst().get(), before);
        java.util.function.Function<com.google.gson.JsonObject, com.google.gson.JsonObject> cast = AiChoiceTests.castOnce("Grizzly Bears");
        try {
            AiChoiceTests.Seat s = AiChoiceTests.board(4, 2, d -> {
                if (!BoardsQaTests.is(d, "attack") || BoardsQaTests.turn(d) != 1) return cast.apply(d);
                List<Integer> ids = new ArrayList<>();
                for (int i = 0; i < d.getAsJsonArray("options").size(); i++) {
                    com.google.gson.JsonObject o = d.getAsJsonArray("options").get(i).getAsJsonObject();
                    if ((o.toString().contains("Ghalta") || o.toString().contains("Yargle")) && "Opponent".equals(ScriptPolicy.str(o, "defender"))) ids.add(i);
                }
                return BoardsQaTests.pick(d, ids.stream().mapToInt(x -> x).toArray());
            }, "p0hand=Grizzly Bears", "p0battlefield=Forest;Forest;Ghalta, Primal Hunger|IsCommander;Yargle, Glutton of Urborg", "p1life=" + life, "p1battlefield=" + blockers);
            int most = 0;
            for (var e : ai.apply(s.game).getCommanderDamage()) most = Math.max(most, e.getValue());
            return most + "/" + s.life("Opponent");
        } finally { AiChoiceTests.ask = null; }
    }

    static void trampler21() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        without(SmartAi.COMMANDER_21, () -> { String o = ghalta(9, 60, "Memnite"); f.check(o.startsWith("21/"), "without it: the Memnite goes to Yargle, and Ghalta deals its 21st: " + o); });
        String a = ghalta(9, 60, "Memnite");
        f.check(a.equals("20/40"), "nine from before: the Memnite stops one damage, 20 (" + a + ")");
        a = ghalta(9, 60, "Memnite;Wall of Wood");
        f.check(a.startsWith("18/") || a.startsWith("20/"), "two blockers: below 21 as well (" + a + ")");
        a = ghalta(5, 21, "Memnite");
        f.check(a.equals("17/9"), "only five from before, and 21 damage would kill: Yargle is blocked, as before (" + a + ")");
        a = ghalta(10, 60, "Memnite");
        f.check(a.startsWith("22/") || a.startsWith("21/"), "one Memnite isn't enough at ten from before: nothing changes (" + a + ")");
        f.done();
    }

    static void freesOwn() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hand = "p1hand=Invoke the Divine", lands = "p1battlefield=Plains;Plains;Plains;";
        String zedruu = "Zedruu the Greathearted|IsCommander|Id:801", bug = "Darksteel Mutation|AttachedTo:801", curse = "Curse of Inertia|EnchantingPlayer:P1";
        // the owner's game: the Aura on the AI's own commander, and a Curse on the AI
        String[] game = { hand, lands + zedruu + ";Rhox Faithmender", "p2battlefield=Island;" + bug + ";" + curse, "p0battlefield=Wastes", "p3battlefield=Wastes" };
        without(SmartAi.FREE_OWN, () -> { String o = aims("Invoke the Divine", game); f.check(o.contains("Curse"), "0.3.7: the Curse, and its commander stays an insect: " + o); });
        String a = aims("Invoke the Divine", game);
        f.check(a.contains("Darksteel Mutation"), "its commander gets its abilities back (" + a + ")");
        for (String aura : new String[] { "Pacifism", "Arrest", "Claustrophobia", "Kenrith's Transformation" }) {
            game[1] = lands + "Colossal Dreadmaw|Id:801";
            game[2] = "p2battlefield=Island;" + aura + "|AttachedTo:801;" + curse;
            a = aims("Invoke the Divine", game);
            f.check(a.contains(aura), aura + " on its Dreadmaw before the Curse (" + a + ")");
        }
        // the opposite: next to nothing is held, and there is a real threat
        game[1] = lands + "Memnite|Id:801";
        game[2] = "p2battlefield=Island;Pacifism|AttachedTo:801;Smothering Tithe";
        without(SmartAi.FREE_OWN, () -> { String o = aims("Invoke the Divine", game); f.check(o.contains("Pacifism"), "0.3.7: Pacifism on a 1/1 counted as a lock on the whole board: " + o); });
        a = aims("Invoke the Divine", game);
        f.check(a.contains("Tithe"), "Pacifism on a 1/1 is not worth it while a Smothering Tithe is there (" + a + ")");
        // what helps the AI's creature, or lies on somebody else's, is no reason
        game[1] = lands + "Memnite";
        game[2] = "p2battlefield=Island;Colossal Dreadmaw|Id:801;Smothering Tithe";
        game[3] = "p0battlefield=Pacifism|AttachedTo:801";
        a = aims("Invoke the Divine", game);
        f.check(a.contains("Tithe"), "Pacifism on a rival's Dreadmaw stays (" + a + ")");
        // exile that may hit it
        f.check(aims("Vindicate", "p1hand=Vindicate", "p1battlefield=Plains;Swamp;Swamp;" + zedruu, "p2battlefield=Island;" + bug + ";" + curse, "p0battlefield=Grizzly Bears", "p3battlefield=Wastes").contains("Mutation"),
                "Vindicate frees the commander before it kills a Bear");
        f.done();
    }

    /** You attack the AI with one creature: its commander damage afterwards; "no attack" when the board went wrong. */
    private static String hitBy(String attacker, String counters, int before, String seat, int life, String blockers) throws Exception {
        java.util.function.Function<forge.game.Game, forge.game.player.Player> ai = g -> g.getRegisteredPlayers().stream().filter(p -> p.getName().equals(seat)).findFirst().get();
        AiChoiceTests.ask = g -> { if (before > 0) ai.apply(g).addCommanderDamage(g.getCardsIn(forge.game.zone.ZoneType.Battlefield).stream().filter(c -> c.getName().equals(attacker)).findFirst().get(), before); };
        java.util.function.Function<com.google.gson.JsonObject, com.google.gson.JsonObject> cast = AiChoiceTests.castOnce("Grizzly Bears");
        String me = "p" + List.of("You", "Opponent", "Third", "Fourth").indexOf(seat);
        try {
            AiChoiceTests.Seat s = AiChoiceTests.board(4, 2, d -> {
                if (BoardsQaTests.is(d, "attack") && BoardsQaTests.turn(d) == 1) {
                    for (int i = 0; i < d.getAsJsonArray("options").size(); i++) {
                        com.google.gson.JsonObject o = d.getAsJsonArray("options").get(i).getAsJsonObject();
                        if (o.toString().contains(attacker) && seat.equals(ScriptPolicy.str(o, "defender"))) return BoardsQaTests.pick(d, i);
                    }
                    return null;
                }
                // its trigger doubles its own counters
                if (!BoardsQaTests.is(d, "priority") && d.toString().contains("double the number") && BoardsQaTests.opt(d, attacker) >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, attacker));
                return cast.apply(d);
            }, "p0hand=Grizzly Bears", "p0battlefield=Forest;Forest;" + attacker + "|IsCommander|Counters:P1P1=" + counters, me + "life=" + life, me + "battlefield=" + blockers);
            if (!s.has("ATTACK You -> " + seat)) return "no attack";
            int most = 0;
            for (var e : ai.apply(s.game).getCommanderDamage()) most = Math.max(most, e.getValue());
            return most + "";
        } finally { AiChoiceTests.ask = null; }
    }

    /** The owner's game of Dec 27, 2026, turns 25 and 28 (fixed with fb-0461): the board on which nobody blocked the commander. */
    static void brightPalm() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        // (whoever comes first after the attacker always blocked: the fault was with the others, so every seat is asked)
        for (String seat : new String[] { "Opponent", "Third", "Fourth" }) {
            String a = hitBy("Bright-Palm, Soul Awakener", "8", 12, seat, 48, "Elenda's Hierophant|Counters:P1P1=2;Rhox Faithmender");
            f.check(a.equals("12"), seat + ", turn 25, twelve from before, attacks for 20: the 3/3 blocks (" + a + ")");
            a = hitBy("Bright-Palm, Soul Awakener", "16", 0, seat, 39, "Managorger Hydra|Counters:P1P1=9");
            f.check(a.equals("0"), seat + ", turn 28, attacks for 36: the big Hydra blocks (" + a + ")");
            a = hitBy("Bright-Palm, Soul Awakener", "8", 0, seat, 48, "Elenda's Hierophant|Counters:P1P1=2");
            f.check(a.equals("20"), seat + ", 20 at 48 life and none from before: no creature is thrown away (" + a + ")");
        }
        f.done();
    }
}
