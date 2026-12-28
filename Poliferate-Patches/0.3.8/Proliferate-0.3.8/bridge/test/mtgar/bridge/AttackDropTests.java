// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

/** fb-0479: an AI with Kaalia of the Vast never put an Angel, Demon or Dragon into play with her attack trigger. */
final class AttackDropTests {
    private AttackDropTests() {}

    static final String[] TESTS = { "aiKaalia" };

    static void run(String name) throws Exception { kaalia(); }

    /** Three players; you and Third do nothing special, Opponent is the AI that is looked at. */
    private static AiChoiceTests.Seat board(boolean strong, int until, String... lines) throws Exception {
        AiChoiceTests.ask = g -> { if (strong) { g.AI_FLAT_MONTE_CARLO = true; g.AI_FLAT_MONTE_CARLO_MAX = true; } };
        try { return AiChoiceTests.board(3, until, d -> BoardsQaTests.is(d, "attack") ? BoardsQaTests.pick(d) : null, lines); } finally { AiChoiceTests.ask = null; }
    }

    private static void kaalia() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String kaalia = "Kaalia of the Vast", dragon = "Shivan Dragon", lands = "Mountain;Plains;Swamp;Swamp;", ai = "p1battlefield=" + lands + kaalia + "|IsCommander", hand = "p1hand=" + dragon;
        String bigYou = "p0battlefield=Serra Angel;Colossal Dreadmaw;Colossal Dreadmaw", smallThird = "p2battlefield=Grizzly Bears";
        for (boolean strong : new boolean[] { false, true }) {
            String who = strong ? "Strong: " : "Standard: ";
            AiChoiceTests.Seat open = board(strong, 4, hand, ai);
            f.check(open.has("ATTACK Opponent") && open.on("Opponent", dragon) == 1, who + "nobody has a creature: she brings the Dragon");
            AiChoiceTests.Seat mirror = board(strong, 4, hand, ai, "p0battlefield=" + kaalia, "p2battlefield=" + kaalia);
            f.check(mirror.has("ATTACK Opponent") && mirror.on("Opponent", dragon) == 1, who + "everybody has a Kaalia, as in the report: she brings the Dragon");
            AiChoiceTests.Seat other = board(strong, 4, hand, ai, bigYou, smallThird);
            f.check(other.has("ATTACK Opponent -> Third: [" + kaalia) && other.on("Opponent", dragon) == 1 && other.on("Opponent", kaalia) == 1, who + "you have a big flyer, Third can't block her: she goes at Third");
            // the Dragon would die to two Serra Angels as well: nothing is given away
            AiChoiceTests.Seat walls = board(strong, 4, hand, ai, "p0battlefield=Serra Angel;Serra Angel", "p2battlefield=Serra Angel;Serra Angel");
            f.check(!walls.has("ATTACK Opponent") && walls.on("Opponent", kaalia) == 1, who + "two Serra Angels each: she stays home");
            AiChoiceTests.Seat nothing = board(strong, 4, "p1hand=Colossal Dreadmaw", ai, "p0battlefield=" + kaalia, "p2battlefield=" + kaalia);
            f.check(!nothing.has("ATTACK Opponent") && nothing.on("Opponent", kaalia) == 1, who + "no Angel, Demon or Dragon in hand: she stays home");
            AiChoiceTests.Seat needed = board(strong, 4, hand, ai, "p1life=2", "p0battlefield=Wind Drake", smallThird);
            f.check(!needed.has("ATTACK Opponent"), who + "2 life and your flyer comes next: she stays home to block");
            AiChoiceTests.Seat captain = board(strong, 4, "p1hand=Captain of the Watch", "p1battlefield=Plains;Plains;Plains;Preeminent Captain", bigYou);
            f.check(captain.has("ATTACK Opponent -> Third: [Preeminent Captain") && captain.on("Opponent", "Captain of the Watch") == 1, who + "Preeminent Captain goes at the player without creatures and brings a Soldier");
        }
        f.done();
    }
}
