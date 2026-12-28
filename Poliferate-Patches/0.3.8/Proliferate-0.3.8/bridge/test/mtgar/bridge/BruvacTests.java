// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.Bot;
import static mtgar.bridge.BoardsQaTests.S;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.many;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** fb-0391 (issue 41): Bruvac the Grandiloquent doubles what each opponent mills with Riverchurn Monument, both abilities, never your own. */
final class BruvacTests {
    private BruvacTests() {}

    static final String[][] TESTS = { {"bruvacExhaust", "always"}, {"bruvacPlain", "always"}, {"bruvacNone", "always"}, {"bruvacHalf", "always"} };

    static void run(String name) throws Exception {
        switch (name) {
            case "bruvacExhaust" -> mills(true, true, new int[] { 5, 20, 8 });
            case "bruvacPlain" -> mills(true, false, new int[] { 2, 4, 4 });
            case "bruvacNone" -> mills(false, true, new int[] { 5, 10, 4 });
            case "bruvacHalf" -> half();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    /** You (5 cards in the graveyard), A (10) and B (4) are all targets. want: how many each of them mills. */
    private static void mills(boolean bruvac, boolean exhaust, int[] want) throws Exception {
        String[] names = { "You", "A", "B" };
        int[][] seen = { null, null };
        boolean[] did = { false };
        List<String> asked = new ArrayList<>();
        Bot you = new Bot(d -> {
            if (is(d, "priority") && !did[0]) {
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (o.get("label").getAsString().contains("Riverchurn") && o.has("ability") && o.get("ability").getAsString().contains("Exhaust") == exhaust) {
                        did[0] = true;
                        seen[0] = graveyards(d, names);
                        return pick(d, o.get("id").getAsInt());
                    }
                }
                asked.add(d.get("options").toString());
                return BoardsQaTests.concede();
            }
            if (is(d, "target")) {
                for (String n : names) { int o = LoopTests.playerOpt(d, n); if (o >= 0 && !asked.contains(n)) { asked.add(n); return pick(d, o); } }
                return null;
            }
            if (is(d, "priority") && did[0] && BoardsQaTests.stackEmpty(d)) { seen[1] = graveyards(d, names); return BoardsQaTests.concede(); }
            return null;
        });
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=40", "p2life=40", "p0hand=", "p1hand=", "p2hand=",
                "p0battlefield=Riverchurn Monument;" + (bruvac ? "Bruvac the Grandiloquent;" : "") + many("Island", 4), "p1battlefield=Mountain", "p2battlefield=Mountain",
                "p0graveyard=" + many("Island", 5), "p1graveyard=" + many("Mountain", 10), "p2graveyard=" + many("Mountain", 4),
                "p0library=" + many("Island", 60), "p1library=" + many("Mountain", 60), "p2library=" + many("Mountain", 60)));
        BoardsQaTests.play(b, 60, new S("You", you), new S("A", null), new S("B", null));
        System.out.println("  asked: " + asked.toString().replaceAll("(.{900}).*", "$1"));
        check(seen[0] != null && seen[1] != null, "the ability was activated and resolved");
        for (int i = 0; i < 3; i++) {
            int milled = seen[1][i] - seen[0][i];
            System.out.println("  " + names[i] + " mills " + milled);
            seen[0][i] = milled;
        }
        for (int i = 0; i < 3; i++) check(seen[0][i] == want[i], names[i] + " mills " + want[i] + ": " + seen[0][i]);
    }

    /** Half a library, doubled, is all of it: Maddening Cacophony with its kicker, libraries of 40. */
    private static void half() throws Exception {
        String[] names = { "You", "A", "B" };
        int[][] seen = { null, null };
        List<String> asked = new ArrayList<>();
        Bot you = new Bot(d -> {
            asked.add(d.get("kind") + " " + d.get("prompt") + " " + BoardsQaTests.stackEmpty(d));
            if (is(d, "priority") && seen[0] == null) {
                for (JsonElement e : d.getAsJsonArray("options")) {
                    String l = e.getAsJsonObject().get("label").getAsString();
                    if (l.startsWith("Cast Maddening Cacophony")) { seen[0] = graveyards(d, names); return pick(d, e.getAsJsonObject().get("id").getAsInt()); }
                }
                asked.add(d.get("options").toString());
                return BoardsQaTests.concede();
            }
            if (!is(d, "priority") && !is(d, "payMana") && seen[0] != null && d.toString().toLowerCase().contains("kick")) {
                for (JsonElement e : d.getAsJsonArray("options")) if (e.getAsJsonObject().get("label").getAsString().matches("(?i)(yes|kick).*")) return pick(d, e.getAsJsonObject().get("id").getAsInt());
            }
            if ((is(d, "priority") || is(d, "attack")) && BoardsQaTests.stackEmpty(d)) { seen[1] = graveyards(d, names); return BoardsQaTests.concede(); }
            return null;
        });
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=40", "p2life=40", "p0hand=Maddening Cacophony", "p1hand=", "p2hand=",
                "p0battlefield=Bruvac the Grandiloquent;" + many("Island", 8), "p1battlefield=Mountain", "p2battlefield=Mountain",
                "p0library=" + many("Island", 40), "p1library=" + many("Mountain", 40), "p2library=" + many("Mountain", 40)));
        BoardsQaTests.play(b, 60, new S("You", you), new S("A", null), new S("B", null));
        System.out.println("  asked: " + asked);
        check(seen[0] != null && seen[1] != null, "it was cast with its kicker and resolved");
        System.out.println("  A mills " + (seen[1][1] - seen[0][1]) + ", B mills " + (seen[1][2] - seen[0][2]));
        check(seen[1][1] - seen[0][1] == 40 && seen[1][2] - seen[0][2] == 40, "each opponent mills everything: " + seen[1][1] + " " + seen[1][2]);
    }

    private static int[] graveyards(JsonObject d, String[] names) {
        int[] n = new int[names.length];
        for (int i = 0; i < n.length; i++) n[i] = BoardsQaTests.player(d.getAsJsonObject("state"), names[i]).getAsJsonArray("graveyard").size();
        return n;
    }
}
