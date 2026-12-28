// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * fb-0459 (rodrigollopisg): an AI with Selvala, Heart of the Wilds ("you may draw a card") drew at every creature that came in until
 * its library was gone. Here it gets a bigger creature again and again, and may draw for each.
 */
final class OwnLibraryTests {
    private OwnLibraryTests() {}

    static final String[] TESTS = { "aiOwnLibrary" };

    static void run(String name) throws Exception { all(); }

    /** You turn the AI's creature into a 3/3 eight times; returns { how often it came, cards in the AI's library, in its hand } in its next turn. */
    private static int[] frogs(int library, int hand, String more) throws Exception {
        String spell = "Rapid Hybridization";
        int[] seen = { 0, -1, -1 };
        Bot you = new Bot(d -> {
            JsonObject opp = player(d.getAsJsonObject("state"), "Opponent");
            if (is(d, "target")) return pick(d, opt(d, count(d.getAsJsonObject("state"), "Opponent", "battlefield", "Frog Lizard") > 0 ? "Frog Lizard" : "Grizzly Bears"));
            if (!is(d, "priority") || !stackEmpty(d)) return null;
            seen[1] = opp.get("librarySize").getAsInt();
            seen[2] = opp.get("handSize").getAsInt();
            int o = opt(d, spell);
            if (o < 0) return concede();
            seen[0]++;
            return pick(d, o);
        });
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=40",
                "p0library=" + many("Island", 20), "p0battlefield=" + many("Island", 8), "p0hand=" + many(spell, 8),
                "p1library=" + many("Colossal Dreadmaw", library), "p1hand=" + (hand == 0 ? "" : many("Colossal Dreadmaw", hand)),
                "p1battlefield=Selvala, Heart of the Wilds;Grizzly Bears" + more));
        play(b, 60, new S("You", you), new S("Opponent", null));
        System.out.println("  library " + library + ", hand " + hand + (more.isEmpty() ? "" : " with" + more) + ": " + seen[0] + " came, library " + seen[1] + ", hand " + seen[2]);
        return seen;
    }

    /** library: what is left after the eight creatures; the last look is after the AI's draw for its next turn, one card less. */
    private static void eq(List<String> bad, String what, int[] got, int library) {
        if (got[0] != 8 || got[1] != library - 1) bad.add(what + ": " + got[0] + " creatures came, " + (got[1] + 1) + " cards left, not " + library);
    }

    private static void all() throws Exception {
        List<String> bad = new ArrayList<>();
        eq(bad, "plenty of cards: draws every time", frogs(40, 0, ""), 32);
        eq(bad, "plenty of cards, full hand: draws every time as before", frogs(40, 7, ""), 32);
        eq(bad, "a small library: stops in time", frogs(9, 0, ""), 4);
        eq(bad, "under 20 cards and a full hand: leaves them there", frogs(15, 7, ""), 15);
        eq(bad, "under 20 cards, room in the hand: fills it, then stops", frogs(15, 4, ""), 12);
        eq(bad, "Laboratory Maniac wins with it: draws every time", frogs(9, 0, ";Laboratory Maniac"), 1);
        check(bad.isEmpty(), String.join("\n    ", bad));
    }
}
