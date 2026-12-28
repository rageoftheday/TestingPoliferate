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

/**
 * fb-0392: Redoubled Stormsinger attacks with several tokens of himself. Each of his triggers doubles the creature tokens that
 * entered this turn, and the copies enter attacking, so they don't trigger: n tokens attack, n x 2^n tokens in the end, with
 * Harmonic Prodigy (each trigger twice) n x 4^n. A big number, but it ends.
 *   stormsinger1 ... stormsinger6      without the Prodigy: 2, 8, 64, 384
 *   stormsingerProdigy1 / 2 / 4        with it: 4, 32, 1024
 *   stormsingerPodNo4         ... and No to "the rest of these too?" twice: not offered a third time in that combat (it came seven times)
 *   stormsingerPod2 / 4, PodProdigy2   three opponents: before, every single token asked whom it attacks (60 questions for 4); now five times
 */
final class StormsingerTests {
    private StormsingerTests() {}

    static final String[][] TESTS = { {"stormsinger1", "always"}, {"stormsinger2", "always"}, {"stormsinger4", "always"}, {"stormsinger6", "always"},
        {"stormsingerProdigy1", "always"}, {"stormsingerProdigy2", "always"}, {"stormsingerProdigy4", "always"}, {"stormsingerPod2", "always"}, {"stormsingerPod4", "always"}, {"stormsingerPodProdigy2", "always"}, {"stormsingerPodNo4", "always"}, {"stormsingerMixed", "always"}, {"stormsingerAi", "always"}, {"stormsingerPodProdigy4", "named"}, {"stormsingerLeave5", "named"}, {"stormsingerAi4", "named"}, {"stormsingerPrecon", "named"}, {"stormsingerProdigy5", "named"}, {"stormsingerProdigy6", "named"}, {"stormsinger8", "named"}, {"stormsinger10", "named"} };

    static void run(String name) throws Exception {
        if (name.equals("stormsingerMixed")) { mixed(); return; }
        if (name.startsWith("stormsingerAi")) { ai(name.endsWith("4") ? 4 : 3); return; }
        if (name.equals("stormsingerPrecon")) { precon(); return; }
        int n = Integer.parseInt(name.replaceAll("\\D", ""));
        attack(n, name.contains("Prodigy") || name.contains("Leave"), name.contains("Pod"), name.contains("Leave"), name.contains("No"));
    }

    private static int tokens(JsonObject d) {
        int n = 0;
        for (JsonElement e : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) {
            JsonObject c = e.getAsJsonObject();
            if (ScriptPolicy.str(c, "name").equals("Redoubled Stormsinger") && c.has("token") && c.get("token").getAsBoolean()) n += c.has("count") ? c.get("count").getAsInt() : 1;
        }
        return n;
    }

    private static void attack(int n, boolean prodigy, boolean pod, boolean leave, boolean no) throws Exception {
        int[] cast = { 0 }, had = { 0 }, got = { -1 };
        long[] at = { 0, 0 };
        List<JsonObject> windows = new ArrayList<>(), whom = new ArrayList<>();
        Bot you = new Bot(d -> {
            if (d.has("loopStop")) { windows.add(d); return pick(d, opt(d, "Let it go on 200")); }
            if (at[0] > 0 && !is(d, "priority") && !is(d, "order") && !is(d, "attack")) {
                whom.add(d);
                return pick(d, opt(d, "Yes") < 0 ? 0 : opt(d, no ? "No" : "Yes"));
            }
            if (at[0] > 0 && is(d, "priority") && !BoardsQaTests.stackEmpty(d)) return pick(d, opt(d, "Pass"));
            if (at[0] > 0 && is(d, "priority")) {   // (Shock in hand: a stop as soon as the last trigger is done)
                if (got[0] < 0) { got[0] = tokens(d); at[1] = System.currentTimeMillis(); }
                return BoardsQaTests.concede();
            }
            if (is(d, "priority") && opt(d, "Cast Heat Shimmer") >= 0 && BoardsQaTests.stackEmpty(d)) { cast[0]++; return pick(d, opt(d, "Cast Heat Shimmer")); }
            if (is(d, "target") && opt(d, "Redoubled Stormsinger") >= 0) return pick(d, opt(d, "Redoubled Stormsinger"));
            if (is(d, "attack") && at[0] == 0) {
                had[0] = tokens(d);
                List<Integer> ids = new ArrayList<>();
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject(), c = o.has("card") ? o.getAsJsonObject("card") : null;
                    if (c != null && c.has("token") && c.get("token").getAsBoolean() && (!pod || "Opponent".equals(ScriptPolicy.str(o, "defender")))) ids.add(o.get("id").getAsInt());
                }
                at[0] = System.currentTimeMillis();
                return pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
            }
            return null;
        }) {
            private boolean left;
            @Override public JsonObject onMessage(JsonObject m) {   // Leave, without a question, three seconds into the copying
                if (leave && !left && at[0] > 0 && System.currentTimeMillis() - at[0] > 3000) { left = true; at[1] = System.currentTimeMillis(); return BoardsQaTests.concede(); }
                return super.onMessage(m);
            }
        };
        you.smartStops = true;
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=1000000", "p1hand=", "p1battlefield=Island",
                "p0hand=Shock;" + many("Heat Shimmer", n), "p0battlefield=Redoubled Stormsinger;" + (prodigy ? "Harmonic Prodigy;" : "") + many("Mountain", 3 * n + 1),
                "p2life=1000000", "p2hand=", "p2battlefield=Island", "p2library=" + many("Island", 60), "p3life=1000000", "p3hand=", "p3battlefield=Island", "p3library=" + many("Island", 60),
                "p0library=" + many("Mountain", 60), "p1library=" + many("Island", 60)));
        if (!pod) b.removeIf(x -> x.startsWith("p2") || x.startsWith("p3"));
        JsonObject r = pod ? BoardsQaTests.play(b, 150, new S("You", you), new S("Opponent", null), new S("B", null), new S("C", null)) : BoardsQaTests.play(b, 150, new S("You", you), new S("Opponent", null));
        if (leave) {
            System.out.println("  attacked with left after " + (at[1] - at[0]) + " ms, over " + (System.currentTimeMillis() - at[1]) + " ms later: " + r.get("eliminated"));
            check(at[1] > 0 && !r.has("timedOut"), "leaving ends it");
            return;
        }
        int want = n << (prodigy ? 2 * n : n);
        Runtime rt = Runtime.getRuntime();
        System.out.println("  " + n + (prodigy ? " + Prodigy" : "") + ": attacked with " + had[0] + ", then " + got[0] + " tokens (by the cards " + want + "), " + (at[1] - at[0]) + " ms, windows " + windows.size() + ", whom to attack " + whom.size() + (whom.isEmpty() ? "" : " " + ScriptPolicy.str(whom.get(0), "prompt") + whom.get(0).get("options").toString().replaceAll("\"card\".*?\\}", ""))
                + ", heap " + (rt.totalMemory() - rt.freeMemory()) / 1048576 + " MB, " + you.stats + " draw=" + r.get("draw") + " " + r.get("drawReason"));
        check(cast[0] == n && had[0] == n, "the tokens were made: " + cast[0] + " " + had[0]);
        check(!r.has("timedOut") && !r.get("draw").getAsBoolean() && windows.isEmpty(), "it ends by itself, no question, no draw");
        if (no) {
            long offered = whom.stream().filter(d -> is(d, "confirm")).count();
            check(offered == 2 && whom.size() == want - n + 2, "two times No to one answer for the rest: each token is asked for, but that is not offered again: " + offered + " of " + whom.size());
            check(got[0] == want, "all are there: " + got[0]);
            return;
        }
        check(whom.size() == (pod && want > n + 1 ? 5 : 0), "whom the tokens attack: four times, and once for all the others: " + whom.size());
        check(got[0] == want, "the copies don't trigger again: " + got[0] + ", not " + want);
    }

    /** The AI with the same cards: whatever it does with them, its turn ends. */
    private static void ai(int shimmers) throws Exception {
        int[] most = { 0 };
        Bot you = new Bot(d -> {
            for (JsonElement e : BoardsQaTests.player(d.getAsJsonObject("state"), "Opponent").getAsJsonArray("battlefield")) {
                JsonObject c = e.getAsJsonObject();
                if (c.has("token")) most[0]++;
            }
            return BoardsQaTests.turn(d) >= 2 && is(d, "priority") ? BoardsQaTests.concede() : null;
        });
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p1", "activephase=MAIN1", "removesummoningsickness=true", "p0life=1000000", "p1life=40", "p0hand=", "p0battlefield=Island",
                "p1hand=" + many("Heat Shimmer", shimmers), "p1battlefield=Redoubled Stormsinger;Harmonic Prodigy;" + many("Mountain", 12), "p0library=" + many("Island", 60), "p1library=" + many("Mountain", 60)));
        long t0 = System.currentTimeMillis();
        JsonObject r = BoardsQaTests.play(b, 150, new S("You", you), new S("Opponent", null));
        System.out.println("  AI: " + (System.currentTimeMillis() - t0) + " ms, tokens seen " + most[0] + ", cast " + r.get("cast") + " life " + BoardsQaTests.player(you.gameOver.getAsJsonObject("state"), "You").get("life") + " turns " + r.get("turns"));
        check(!r.has("timedOut") && !r.has("stoppedBy") && !r.get("draw").getAsBoolean() && r.get("turns").getAsInt() >= 2, "its turn ends: " + r);
    }

    /** Four AIs with the precon it was reported with. A measurement: how long, how it ended. */
    private static void precon() throws Exception {
        for (int seed = 1; seed <= Integer.getInteger("storm.games", 2); seed++) {
            List<LiveGame.Seat> seats = new ArrayList<>();
            for (String n : List.of("A", "B", "C", "D")) seats.add(new LiveGame.Seat(n, "Prismari Artistry", null));
            long t0 = System.currentTimeMillis();
            JsonObject r = LiveGame.play(LiveTests.decksDir(), seats, seed, null, forge.game.GameType.Commander, 0, 80);
            System.out.println("  precon seed " + seed + ": " + (System.currentTimeMillis() - t0) / 1000 + " s, turns " + r.get("turns") + ", winner " + r.get("winner") + ", draw " + r.get("draw") + " " + r.get("drawReason") + ", timedOut " + r.get("timedOut")
                    + ", Stormsinger cast " + r.get("cast").toString().split("Redoubled Stormsinger", -1).length + "-1");
        }
    }

    /** Different tokens copied together stay different, each with everything that applies to it; at the end step the copies go. */
    private static void mixed() throws Exception {
        java.util.Map<String, Integer> then = new java.util.TreeMap<>(), later = new java.util.TreeMap<>();
        boolean[] did = { false };
        Bot you = new Bot(d -> {
            if (did[0] && is(d, "priority") && BoardsQaTests.stackEmpty(d)) {
                if (BoardsQaTests.turn(d) == 1 && then.isEmpty()) { kinds(d, then); return pick(d, opt(d, "Pass")); }
                if (BoardsQaTests.turn(d) > 1) { kinds(d, later); return BoardsQaTests.concede(); }
            }
            if (is(d, "priority") && !did[0] && BoardsQaTests.stackEmpty(d)) for (String c : List.of("Cast Goblin Rally", "Cast Heat Shimmer")) if (opt(d, c) >= 0) return pick(d, opt(d, c));
            if (is(d, "target") && opt(d, "Redoubled Stormsinger") >= 0) return pick(d, opt(d, "Redoubled Stormsinger"));
            if (is(d, "attack") && !did[0]) {
                did[0] = true;
                List<Integer> ids = new ArrayList<>();
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject(), c = o.has("card") ? o.getAsJsonObject("card") : null;
                    if (c != null && c.has("token") && ScriptPolicy.str(c, "name").equals("Redoubled Stormsinger")) ids.add(o.get("id").getAsInt());
                }
                return pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
            }
            return null;
        });
        you.smartStops = true;
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=1000000", "p1hand=", "p1battlefield=Island",
                "p0hand=Shock;Goblin Rally;Goblin Rally;Heat Shimmer;Heat Shimmer", "p0battlefield=Redoubled Stormsinger;Glorious Anthem;Goblin King;" + many("Mountain", 17),
                "p0library=" + many("Mountain", 60), "p1library=" + many("Island", 60)));
        JsonObject r = BoardsQaTests.play(b, 100, new S("You", you), new S("Opponent", null));
        System.out.println("  after the triggers " + then + ", next turn " + later);
        check(!r.has("timedOut"), "it ends");
        check(then.toString().equals("{Goblin Token 3/3=32, Redoubled Stormsinger 4/4=8}"), "each kind twice doubled, with Goblin King and the Anthem: " + then);
        check(later.toString().equals("{Goblin Token 3/3=8}"), "the copies are sacrificed, the first eight Goblins stay: " + later);
    }

    private static void kinds(JsonObject d, java.util.Map<String, Integer> into) {
        for (JsonElement e : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) {
            JsonObject c = e.getAsJsonObject();
            if (c.has("token") && c.get("token").getAsBoolean()) into.merge(ScriptPolicy.str(c, "name") + " " + c.get("power") + "/" + c.get("toughness"), 1, Integer::sum);
        }
    }
}
