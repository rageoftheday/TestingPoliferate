// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.List;
import java.util.function.Function;

import com.google.gson.JsonObject;

/** 0.3.6: small AI mistakes players reported, each on Standard and on Strong, each with the case where the play is right. */
final class AiReports036Tests {
    private AiReports036Tests() {}

    private static AiChoiceTests.Seat board(boolean strong, int until, String... lines) throws Exception {
        AiChoiceTests.ask = g -> { if (strong) { g.AI_FLAT_MONTE_CARLO = true; g.AI_FLAT_MONTE_CARLO_MAX = true; } };
        Function<JsonObject, JsonObject> brain = d -> BoardsQaTests.is(d, "attack") ? BoardsQaTests.pick(d) : null;
        try { return AiChoiceTests.board(2, until, brain, lines); } finally { AiChoiceTests.ask = null; }
    }

    /** fb-0254: Final Showdown was cast on an empty board ("choose a creature you control"); against a big board it still wipes. */
    static void showdownWaits() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hand = "p1hand=Final Showdown", lands = BoardsQaTests.many("Plains", 7);
        for (boolean strong : new boolean[] { false, true }) {
            String who = strong ? "Strong: " : "Standard: ";
            AiChoiceTests.Seat empty = board(strong, 5, hand, "p1battlefield=" + lands, "p0battlefield=Island");
            f.check(empty.cast("Opponent", "Final Showdown").isEmpty(), who + "nobody has a creature: it is kept " + empty.cast("Opponent", "Final Showdown"));
            AiChoiceTests.Seat own = board(strong, 5, hand, "p1battlefield=" + lands + ";Colossal Dreadmaw", "p0battlefield=Island");
            f.check(own.cast("Opponent", "Final Showdown").isEmpty(), who + "only the AI has a creature and nothing threatens it: it is kept " + own.cast("Opponent", "Final Showdown"));
            AiChoiceTests.Seat big = board(strong, 5, hand, "p1battlefield=" + lands, "p0battlefield=Island;Colossal Dreadmaw;Serra Angel;Hill Giant");
            f.check(!big.cast("Opponent", "Final Showdown").isEmpty() && big.on("You", "Colossal Dreadmaw") == 0, who + "you have three creatures, the AI none: it destroys them");
        }
        f.done();
    }

    /** fb-0258: the AI's removal takes what keeps you from losing, before a creature with better numbers; at 0 life or less whatever else there is. */
    static void cantLoseFirst() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lands = BoardsQaTests.many("Plains", 3) + ";" + BoardsQaTests.many("Swamp", 3) + ";" + BoardsQaTests.many("Mountain", 2) + ";" + BoardsQaTests.many("Island", 2);
        for (boolean strong : new boolean[] { false, true }) for (int life : new int[] { 20, -3 }) for (String card : List.of("Murder", "Swords to Plowshares", "Vindicate", "Unsummon")) {
            String other = life > 0 ? "Colossal Dreadmaw" : "Blightsteel Colossus|Counters:P1P1=1".replace("Blightsteel Colossus", card.equals("Murder") ? "Ghalta, Primal Hunger" : "Blightsteel Colossus");
            AiChoiceTests.Seat s = board(strong, 4, "p1hand=" + card, "p1battlefield=" + lands, "p1life=30", "p0life=" + life, "p0battlefield=Forest;Platinum Angel;" + other);
            List<String> cast = s.cast("Opponent", card);
            f.check(!cast.isEmpty() && cast.get(0).contains("Platinum Angel"), (strong ? "Strong" : "Standard") + ", you have " + life + " life: " + card + " takes Platinum Angel first: " + cast);
        }
        for (boolean strong : new boolean[] { false, true }) {
            String who = strong ? "Strong: " : "Standard: ", board = "p0battlefield=Forest;Darksteel Angel;Colossal Dreadmaw";
            List<String> exile = board(strong, 4, "p1hand=Swords to Plowshares", "p1battlefield=" + lands, board).cast("Opponent", "Swords");
            f.check(!exile.isEmpty() && exile.get(0).contains("Darksteel Angel"), who + "exile takes Darksteel Angel: " + exile);
            List<String> destroy = board(strong, 4, "p1hand=Murder", "p1battlefield=" + lands, board).cast("Opponent", "Murder");
            f.check(destroy.isEmpty() || !destroy.get(0).contains("Darksteel Angel"), who + "destroying it does nothing: " + destroy);
            // only you could lose with Abyssal Persecutor away; its owner can't win with it: no reason to take it before a bigger creature
            List<String> demon = board(strong, 4, "p1hand=Murder", "p1battlefield=" + lands, "p0battlefield=Forest;Abyssal Persecutor;Ghalta, Primal Hunger").cast("Opponent", "Murder");
            f.check(!demon.isEmpty() && demon.get(0).contains("Ghalta"), who + "Abyssal Persecutor keeps nobody alive but the AI: " + demon);
        }
        f.done();
    }

    /** fb-0231: Underworld Breach was cast as soon as the mana was there, with nothing in the graveyard it could still cast. */
    static void breachWaits() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hand = "p1hand=Underworld Breach", name = "Underworld Breach", rest = ";Mountain;Mountain;Mountain";
        for (boolean strong : new boolean[] { false, true }) {
            String who = strong ? "Strong: " : "Standard: ", lands = "p1battlefield=" + BoardsQaTests.many("Mountain", 5);
            f.check(board(strong, 3, hand, lands).cast("Opponent", name).isEmpty(), who + "an empty graveyard: it is kept");
            f.check(board(strong, 3, hand, lands, "p1graveyard=Lightning Bolt;Mountain;Mountain").cast("Opponent", name).isEmpty(), who + "too few cards to exile: it is kept");
            f.check(board(strong, 3, hand, lands, "p1graveyard=Shivan Dragon" + rest).cast("Opponent", name).isEmpty(), who + "no mana left for the Dragon: it is kept");
            AiChoiceTests.Seat now = board(strong, 3, hand, lands, "p0life=6", "p1graveyard=Lightning Bolt" + rest + rest);
            f.check(!now.cast("Opponent", name).isEmpty(), who + "Lightning Bolt and enough cards to exile: it is cast " + now.cast("Opponent", ""));
        }
        f.done();
    }

    /** fb-0351: with ward {2} on the stack the AI cast its second removal at the same creature instead of paying: the first one was countered. */
    static void paysWardFirst() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hand = "p1hand=Swords to Plowshares;Path to Exile", felix = "p0battlefield=Island;Felix Five-Boots";
        for (boolean strong : new boolean[] { false, true }) {
            String who = strong ? "Strong: " : "Standard: ";
            AiChoiceTests.Seat s = board(strong, 2, hand, "p1battlefield=Plains;Plains;Sol Ring", felix);
            f.check(s.cast("Opponent", "").size() == 1 && s.on("You", "Felix Five-Boots") == 0, who + "one removal spell, its ward paid, and Felix is gone: " + s.cast("Opponent", ""));
            // no mana for the ward of either: both are kept
            AiChoiceTests.Seat poor = board(strong, 2, hand, "p1battlefield=Plains", felix);
            f.check(poor.cast("Opponent", "").isEmpty() && poor.on("You", "Felix Five-Boots") == 1, who + "the ward can't be paid: nothing is cast " + poor.cast("Opponent", ""));
            // two creatures: the second spell still comes once the first is through
            AiChoiceTests.Seat two = board(strong, 2, hand, "p1battlefield=Plains;Plains;Plains;Plains;Sol Ring", felix + ";Colossal Dreadmaw");
            f.check(two.on("You", "Felix Five-Boots") + two.on("You", "Colossal Dreadmaw") == 0, who + "with mana for both, both creatures go: " + two.cast("Opponent", ""));
        }
        f.done();
    }
}
