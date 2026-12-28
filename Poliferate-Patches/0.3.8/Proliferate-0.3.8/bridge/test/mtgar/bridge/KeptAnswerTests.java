// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * fb-0442 (Ragenarok): "Always give this answer" for Suture Priest was forgotten with the next creature. The question says whether its
 * answer is good for every card that sets the ability off ("anyCard"); the page keeps it that way (keptanycard.check.mjs).
 */
final class KeptAnswerTests {
    private KeptAnswerTests() {}

    static final String[] TESTS = { "keptAnyCard" };

    static void run(String name) throws Exception { anyCard(); }

    /** Casts these in turn with this card in play; every yes / no question of it, as "<any or one>: <who set it off>". */
    private static List<String> asked(String card, String lands, String... casts) throws Exception {
        List<String> l = new ArrayList<>();
        int[] at = { 0 };
        Bot you = new Bot(d -> {
            if (is(d, "confirm") && ScriptPolicy.str(d, "prompt").contains("triggered ability of " + card)) {
                JsonObject q = d.deepCopy(); q.remove("state");
                System.out.println("  " + q);
                String p = ScriptPolicy.str(d, "prompt");
                int by = p.indexOf("Triggered by: ");
                l.add((d.has("anyCard") ? "any" : "one") + ": " + (by < 0 ? "?" : p.substring(by + 14).replaceAll(" \\(\\d+\\)", "").trim()));
                return pick(d, opt(d, "Yes"));
            }
            if (!is(d, "priority") || !stackEmpty(d)) return null;
            int o = at[0] < casts.length ? opt(d, "Cast " + casts[at[0]]) : -1;
            if (o < 0) return concede();
            at[0]++;
            return pick(d, o);
        });
        play(BigNumberTests.board("p0life=40", "p1life=40", "p0hand=" + String.join(";", casts), "p0battlefield=" + card + ";" + many(lands, 12), "p1battlefield=Island"), 60, new S("You", you), new S("Opponent", new Bot(d -> null)));
        System.out.println("  == " + card + ": " + l);
        check(at[0] == casts.length, card + ": every spell was cast: " + at[0]);
        return l;
    }

    private static void eq(List<String> bad, String what, Object got, String want) { if (!String.valueOf(got).equals(want)) bad.add(what + ": " + got + ", not " + want); }

    private static void anyCard() throws Exception {
        List<String> bad = new ArrayList<>();
        eq(bad, "you may gain 1 life / that player loses 1 life", asked("Suture Priest", "Forest", "Grizzly Bears", "Runeclaw Bear", "Hunted Troll"),
                "[any: Grizzly Bears, any: Runeclaw Bear, any: Hunted Troll, any: Faerie Token, any: Faerie Token, any: Faerie Token, any: Faerie Token]");
        eq(bad, "you may draw a card", asked("Garruk's Packleader", "Forest", "Colossal Dreadmaw", "Centaur Courser"), "[any: Colossal Dreadmaw, any: Centaur Courser]");
        eq(bad, "becomes a copy of that creature: it matters which", asked("Renegade Doppelganger", "Forest", "Grizzly Bears"), "[one: Grizzly Bears]");
        eq(bad, "attach it to that creature: it matters which", asked("Hero's Blade", "Forest", "Yeva, Nature's Herald"), "[one: Yeva, Nature's Herald]");
        eq(bad, "a creature card with the same total power and toughness: it matters which", asked("Wild Pair", "Forest", "Grizzly Bears"), "[one: Grizzly Bears]");
        check(bad.isEmpty(), String.join("\n    ", bad));
    }
}
