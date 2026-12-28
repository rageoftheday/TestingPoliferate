// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** 0.3.6, player reports. Each entry of TESTS: name, "always" or "named" (runs only when named). */
final class Reports036Tests {
    private Reports036Tests() {}

    static final String[][] TESTS = { { "attackSaysWhyNot", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "attackSaysWhyNot" -> attackSaysWhyNot();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    /** What the attack question says about creatures that can't attack somebody: "Hill Giant > Rival1: reason". */
    private static List<String> whyNot(JsonObject d) {
        List<String> out = new ArrayList<>();
        if (d != null && d.has("cantAttack")) for (JsonElement e : d.getAsJsonArray("cantAttack")) {
            JsonObject o = e.getAsJsonObject();
            out.add(ScriptPolicy.str(o, "name") + " > " + ScriptPolicy.str(o, "defender") + ": " + ScriptPolicy.str(o, "by"));
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static JsonObject attack(String cast, String... lines) throws Exception {
        JsonObject[] asked = { null };
        HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
            if (BoardsQaTests.is(d, "attack") && asked[0] == null) { asked[0] = d.deepCopy(); asked[0].remove("state"); System.out.println("  attack: " + asked[0]); }
            return null;
        });
        HuntStopsTests.go(HuntStopsTests.board(4, lines), null, forge.game.GameType.Constructed, cast == null ? 1 : 2, you, HuntStopsTests.bot(), HuntStopsTests.bot(),
                cast == null ? HuntStopsTests.bot() : HuntStopsTests.bot(cast));
        return asked[0];
    }

    /** fb-0244: "my creatures were not allowed to attack a player but there was nowhere in the played cards anything that was blocking them". */
    static void attackSaysWhyNot() throws Exception {
        // a spell of the turn before, nothing of it in play
        List<String> spell = whyNot(attack("Chronomantic Escape", "activeplayer=p3", "p0battlefield=Island;Hill Giant", "p3battlefield=" + BoardsQaTests.many("Plains", 6), "p3hand=Chronomantic Escape"));
        LiveTests.check(spell.equals(List.of("Hill Giant > Rival2: Chronomantic Escape")), "a spell that has left the table is named: " + spell);
        List<String> card = whyNot(attack(null, "p0battlefield=Island;Hill Giant;Grizzly Bears|Tapped", "p2battlefield=Plains;Blazing Archon"));
        LiveTests.check(card.equals(List.of("Hill Giant > Rival1: Rival1's Blazing Archon")), "a card in play is named with its owner, a tapped creature isn't listed: " + card);
        JsonObject free = attack(null, "p0battlefield=Island;Hill Giant");
        LiveTests.check(free != null && !free.has("cantAttack"), "nothing in the way: nothing is said");
    }
}
