// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * fb-0453 (AtlaPalates): the land Arena could not be clicked. "Target creature of an opponent's choice they control": the five cards
 * that say so are offered when an opponent has a creature, twice in a row, and not when none has; what they do then happens.
 */
final class TheirChoiceTests {
    private TheirChoiceTests() {}

    static final String[] TESTS = { "theirChoice" };

    static void run(String name) throws Exception { all(); }

    /** The option of this card, or -1. */
    private static int of(JsonObject d, String card) {
        for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("card") && ScriptPolicy.str(o.getAsJsonObject("card"), "name").equals(card)) return o.get("id").getAsInt();
        }
        return -1;
    }

    private static List<String> names(JsonObject state, String who, String zone) {
        List<String> l = new ArrayList<>();
        for (JsonElement e : player(state, who).getAsJsonArray(zone)) {
            JsonObject c = e.getAsJsonObject();
            if (!ScriptPolicy.str(c, "name").matches("Mountain|Island|Plains")) l.add(ScriptPolicy.str(c, "name"));
        }
        java.util.Collections.sort(l);
        return l;
    }

    /** Uses the card as often as it is offered (at most times), then: how often, and every board of that turn: your side, their side, their graveyard. */
    private static String use(String card, int times, String... lines) throws Exception {
        int[] used = { 0 };
        java.util.Set<String> boards = new java.util.LinkedHashSet<>();
        Bot you = new Bot(d -> {
            if (is(d, "target") && opt(d, "Colossal Dreadmaw") >= 0) return pick(d, opt(d, "Colossal Dreadmaw"));
            if (!is(d, "priority") || !stackEmpty(d)) return null;
            int o = used[0] < times ? of(d, card) : -1;
            if (o < 0) return concede();
            used[0]++;
            return pick(d, o);
        }) {
            @Override
            public synchronized JsonObject onMessage(JsonObject msg) {
                // Preacher untaps and Echo Chamber's copy goes away later: every board on the way is kept
                if (msg.has("state")) {
                    JsonObject st = msg.getAsJsonObject("state");
                    boards.add(names(st, "You", "battlefield") + " " + names(st, "Opponent", "battlefield") + " " + names(st, "Opponent", "graveyard"));
                }
                return super.onMessage(msg);
            }
        };
        List<String> b = new ArrayList<>(List.of("p0life=40", "p1life=40"));
        b.addAll(List.of(lines));
        play(BigNumberTests.board(b.toArray(new String[0])), 60, new S("You", you), new S("Opponent", new Bot(d -> null)));
        String r = used[0] + " " + String.join(" / ", boards);
        System.out.println("  " + card + ": " + r);
        return r;
    }

    private static void eq(List<String> bad, String what, String got, String want) {
        String n = want.substring(0, 2);   // so often it was used, and then this board was there
        if (!got.startsWith(n) || !List.of(got.substring(2).split(" / ")).contains(want.substring(2))) bad.add(what + ": " + got + ", not " + want);
    }

    private static void all() throws Exception {
        List<String> bad = new ArrayList<>();
        String lands = ";" + many("Mountain", 8) + ";" + many("Island", 4) + ";" + many("Plains", 5), dread = "Colossal Dreadmaw", bear = "Grizzly Bears";
        eq(bad, "Arena", use("Arena", 1, "p0battlefield=Arena;" + dread + lands, "p1battlefield=" + bear), "1 [Arena, Colossal Dreadmaw] [] [Grizzly Bears]");
        eq(bad, "two Arenas", use("Arena", 2, "p0battlefield=Arena;Arena;" + dread + lands, "p1battlefield=" + bear + ";" + bear), "2 [Arena, Arena, Colossal Dreadmaw] [] [Grizzly Bears, Grizzly Bears]");
        eq(bad, "Arena, they have no creature", use("Arena", 1, "p0battlefield=Arena;" + dread + lands, "p1battlefield=Sol Ring"), "0 [Arena, Colossal Dreadmaw] [Sol Ring] []");
        eq(bad, "Arena, you have no creature", use("Arena", 1, "p0battlefield=Arena" + lands, "p1battlefield=" + bear), "0 [Arena] [Grizzly Bears] []");
        eq(bad, "Arena, their creature has hexproof", use("Arena", 1, "p0battlefield=Arena;" + dread + lands, "p1battlefield=Gladecover Scout"), "0 [Arena, Colossal Dreadmaw] [Gladecover Scout] []");
        eq(bad, "Magus of the Arena", use("Magus of the Arena", 1, "p0battlefield=Magus of the Arena;" + dread + lands, "p1battlefield=" + bear), "1 [Colossal Dreadmaw, Magus of the Arena] [] [Grizzly Bears]");
        eq(bad, "Echo Chamber", use("Echo Chamber", 1, "p0battlefield=Echo Chamber" + lands, "p1battlefield=" + bear), "1 [Echo Chamber, Grizzly Bears] [Grizzly Bears] []");
        eq(bad, "Preacher", use("Preacher", 1, "p0battlefield=Preacher" + lands, "p1battlefield=" + bear), "1 [Grizzly Bears, Preacher] [] []");
        eq(bad, "Evangelize", use("Evangelize", 1, "p0hand=Evangelize", "p0battlefield=Sol Ring" + lands, "p1battlefield=" + bear), "1 [Grizzly Bears, Sol Ring] [] []");
        check(bad.isEmpty(), String.join("\n    ", bad));
    }
}
