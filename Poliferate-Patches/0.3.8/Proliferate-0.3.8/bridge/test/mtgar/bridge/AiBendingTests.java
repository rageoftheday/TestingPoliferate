// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.many;

import java.util.ArrayList;
import java.util.List;

/**
 * fb-0408 (a Zuko deck and a Toph deck): what the AI does with firebending and earthbend. The AI has its own first turn.
 *   aiFireMana     mana from firebending is spent before combat ends: a card, a token, damage, a counter, a Clue; its lands stay ready
 *   aiEarthLand    the land it makes a creature is not tapped for that very spell, so it attacks; a creature that earthbends comes before combat
 */
final class AiBendingTests {
    private AiBendingTests() {}

    static final String[][] TESTS = { { "aiFireMana", "always" }, { "aiEarthLand", "always" } };

    static void run(String name) throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        switch (name) {
            case "aiFireMana" -> fire(f);
            case "aiEarthLand" -> earth(f);
            default -> throw new IllegalArgumentException("no such test " + name);
        }
        f.done();
    }

    private static AiChoiceTests.Seat board(String... more) throws Exception {
        List<String> l = new ArrayList<>(List.of("activeplayer=p1", "p1library=" + many("Mountain", 20), "p0library=" + many("Wastes", 20)));
        l.addAll(List.of(more));
        return AiChoiceTests.board(2, 2, null, l.toArray(new String[0]));
    }

    /** Times the ability of this card (not its triggers, one for each attack trigger it has) was used in the AI's own combat. */
    private static long used(AiChoiceTests.Seat s, String card, int triggers) {
        synchronized (s.log) { return s.log.stream().filter(l -> l.startsWith("CAST Opponent " + card) && l.contains("COMBAT_") && !l.contains("COMBAT_BEGIN")).count() - triggers; }
    }

    /** The same board without the switch, and with it. */
    private static void fire(AiChoiceTests.Findings f, String card, int triggers, int before, int after, String what, String... board) throws Exception {
        try {
            forge.ai.SmartAi.test = (p, piece) -> !forge.ai.SmartAi.BENDING.equals(piece) && !forge.ai.SmartAi.TARGET.equals(piece);
            long old = used(board(board), card, triggers);
            f.check(before < 0 || old == before, "before: " + what + ": " + old);
        } finally { forge.ai.SmartAi.test = null; }
        long now = used(board(board), card, triggers);
        f.check(now == after, what + ": " + now);
    }

    private static void fire(AiChoiceTests.Findings f) throws Exception {
        fire(f, "Zuko, Exiled Prince", 1, -1, 1, "Zuko, Exiled Prince: three red mana for the top card", "p1battlefield=Zuko, Exiled Prince");
        fire(f, "Loyal Fire Sage", 1, 0, 1, "five mana from three attackers: an Ally", "p1battlefield=Rough Rhino Cavalry;Loyal Fire Sage;Zhao, Ruthless Admiral");
        fire(f, "Fire Sages", 1, 0, 1, "Fire Sages: a counter", "p1battlefield=Fire Sages;Zhao, Ruthless Admiral");
        fire(f, "Fire Nation Turret", 0, 0, 4, "Zhao's own two mana and two from the Turret: four charge counters", "p1battlefield=Zhao, Ruthless Admiral;Fire Nation Turret|Tapped");
        fire(f, "Vindictive Warden", 1, -1, 1, "one red mana and two lands nobody needs", "p1battlefield=Vindictive Warden;Mountain;Mountain", "p1hand=");
        fire(f, "Vindictive Warden", 1, 0, 0, "the lands stay for the card in hand", "p1battlefield=Vindictive Warden;Forest;Forest", "p1hand=Grizzly Bears");
    }

    /** The land that was earthbent attacks in the same turn. */
    private static void attacks(AiChoiceTests.Findings f, String card, String what, String... board) throws Exception {
        AiChoiceTests.Seat s = board(board);
        String land = null, attack = "";
        synchronized (s.log) {
            for (String l : s.log) {
                if (l.startsWith("CAST Opponent " + card) && l.contains("-> [")) land = l.substring(l.indexOf("-> [") + 4, l.indexOf(')', l.indexOf("-> [")) + 1);
                if (l.startsWith("ATTACK Opponent")) attack += l;
            }
        }
        f.check(land != null && attack.contains(land), what + ": " + land + ", " + attack);
    }

    private static void earth(AiChoiceTests.Findings f) throws Exception {
        attacks(f, "Badgermole", "a creature that earthbends comes before combat", "p1hand=Badgermole", "p1battlefield=Forest;Forest;Forest;Forest;Forest;Mountain;Command Tower");
        attacks(f, "Earthbending Lesson", "the land isn't tapped for its own spell", "p1hand=Earthbending Lesson", "p1battlefield=Forest;Forest;Forest;Forest;Mountain;Ba Sing Se");
        attacks(f, "Cracked Earth Technique", "earthbend twice is cast", "p1hand=Cracked Earth Technique", "p1battlefield=Forest;Forest;Forest;Forest;Forest;Forest");
        attacks(f, "Ba Sing Se", "an ability of a land", "p1battlefield=Ba Sing Se;Forest;Forest;Forest;Mountain");
        attacks(f, "Rockalanche", "Rockalanche", "p1hand=Rockalanche;Forest", "p1battlefield=Forest;Forest;Forest;Forest");
    }
}
