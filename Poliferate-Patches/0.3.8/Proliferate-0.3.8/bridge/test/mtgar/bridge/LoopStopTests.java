// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.Bot;
import static mtgar.bridge.BoardsQaTests.S;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.play;
import static mtgar.bridge.BoardsQaTests.stackEmpty;
import static mtgar.bridge.BoardsQaTests.turn;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

/** fb-0390 (issue 40): a loop that nobody could stop. */
final class LoopStopTests {
    private LoopStopTests() {}

    static final String[][] TESTS = { {"loopStopSleeper", "always"}, {"loopStopGoOn", "always"}, {"loopStopConcede", "always"}, {"loopStopByHand", "always"}, {"loopStopFriends", "always"},
        {"loopStopMandatory", "always"}, {"loopStopAnswer", "always"}, {"loopStopWinByHand", "always"}, {"loopStopAi", "always"}, {"loopStopAiTriggers", "always"}, {"loopStopWin", "always"}, {"loopStopWinMandatory", "always"}, {"loopStopPile", "always"}, {"loopStopBadAuto", "always"} };

    /** The table says "auto":"kept" with an answer it gave by itself. A page that sends anything else there must not stop the host's game. */
    private static void badAuto() throws Exception {
        int[] n = { 0 };
        com.google.gson.JsonElement[] odd = { new com.google.gson.JsonArray(), new JsonObject(), com.google.gson.JsonNull.INSTANCE, new com.google.gson.JsonPrimitive(7) };
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (!BoardsQaTests.is(d, "priority")) return null;
            if (n[0] >= odd.length) return BoardsQaTests.concede();
            JsonObject r = BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Pass"));
            r.add("auto", odd[n[0]++]);
            return r;
        });
        JsonObject r = BoardsQaTests.play(BigNumberTests.board("p0life=20", "p1life=20", "p0battlefield=Forest", "p1battlefield=Island"), 60, new BoardsQaTests.S("You", you), new BoardsQaTests.S("Ann", null));
        LiveTests.check(n[0] == odd.length && !r.has("timedOut") && !r.has("error"), "all four are taken as a plain answer and the game goes on: " + n[0] + " " + r);
    }

    static void run(String name) throws Exception {
        switch (name) {
            case "loopStopSleeper" -> stopIt();
            case "loopStopBadAuto" -> badAuto();
            case "loopStopGoOn" -> goOn();
            case "loopStopConcede" -> concede();
            case "loopStopByHand" -> byHand();
            case "loopStopFriends" -> friends();
            case "loopStopMandatory" -> mandatory();
            case "loopStopAnswer" -> answer();
            case "loopStopWinByHand" -> winByHand();
            case "loopStopAi" -> ai();
            case "loopStopAiTriggers" -> aiTriggers();
            case "loopStopWin" -> win();
            case "loopStopWinMandatory" -> winMandatory();
            case "loopStopPile" -> pile();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    static List<String> table(String... lines) {
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=40", "p0hand=", "p1hand=", "p1battlefield=Island",
                "p0library=" + BoardsQaTests.many("Island", 60), "p1library=" + BoardsQaTests.many("Island", 60)));
        for (String l : lines) { String k = l.substring(0, l.indexOf('=') + 1); b.removeIf(x -> x.startsWith(k)); b.add(l); }
        return b;
    }

    /** The player's seat on issue 40's board: how often it was asked, and what the loop question said. */
    static final class Seat extends Bot {
        final List<JsonObject> windows = new ArrayList<>(), after = new ArrayList<>();
        int copies = 0;
        Seat(java.util.function.Function<JsonObject, JsonObject> brain) { super(brain); smartStops = true; }
        boolean out = false;
        boolean gone() { for (JsonObject m : kept) if (m.toString().contains("stop this loop")) return true; return false; }
    }

    static boolean window(JsonObject d) { return d.has("loopStop"); }
    static boolean copy(JsonObject d) { return is(d, "confirm") && ScriptPolicy.str(d, "prompt").contains("replacement effect of Activated Sleeper"); }
    static JsonObject kept(JsonObject r) { r.addProperty("auto", "kept"); return r; }
    static String prompts(List<JsonObject> l) { return l.stream().map(d -> ScriptPolicy.str(d, "prompt").replace("\n", " / ") + " " + d.get("options")).toList().toString(); }

    /** Turn 1: Cavalier goes to the Altar, Sleeper copies it. Turn 2: Generous Gift on Sleeper, which brings back itself, and copies itself. */
    static Seat sleeper(boolean always, java.util.function.BiFunction<Seat, JsonObject, JsonObject> onWindow, S other, int max) throws Exception {
        boolean[] did = new boolean[3];
        Seat[] me = { null };
        me[0] = new Seat(d -> {
            Seat s = me[0];
            if (window(d)) { s.windows.add(d); return onWindow.apply(s, d); }
            if (copy(d)) {
                if (turn(d) == 2) s.copies++;
                if (s.copies > max) return BoardsQaTests.concede();
                JsonObject r = pick(d, opt(d, "Yes"));
                return always ? kept(r) : r;
            }
            if (s.copies > 1 && s.after.size() < 5) s.after.add(d);
            if (turn(d) > 2) return BoardsQaTests.concede();
            if (is(d, "priority")) {
                if (!did[0] && opt(d, "Activate Altar") >= 0) { did[0] = true; return pick(d, opt(d, "Activate Altar")); }
                if (did[0] && !did[1] && stackEmpty(d) && opt(d, "Cast Activated Sleeper") >= 0) { did[1] = true; return pick(d, opt(d, "Cast Activated Sleeper")); }
                if (turn(d) == 2 && !did[2] && stackEmpty(d) && opt(d, "Cast Generous Gift") >= 0) { did[2] = true; return pick(d, opt(d, "Cast Generous Gift")); }
                return null;
            }
            if (is(d, "target") && BoardsQaTests.sourceName(d).contains("Altar")) return pick(d, LoopTests.playerOpt(d, "Opponent"));
            if (is(d, "target") && ScriptPolicy.str(d, "prompt").contains("Generous Gift")) return pick(d, opt(d, "Cavalier of Night"));
            if (is(d, "select") && opt(d, "Elephant") >= 0) return pick(d, opt(d, "Cancel"));
            if (opt(d, "Cavalier of Night") >= 0) return pick(d, opt(d, "Cavalier of Night"));
            return null;
        });
        JsonObject r = play(table("p0battlefield=Cavalier of Night;Altar of Dementia;Swamp;Swamp;Swamp;Plains;Plains;Plains", "p0hand=Activated Sleeper;Generous Gift"), 60, new S("You", me[0]), other);
        me[0].out = "You".equals(ScriptPolicy.str(r, "winner"));
        System.out.println("  copy questions in turn 2: " + me[0].copies + ", loop questions: " + me[0].windows.size() + " " + prompts(me[0].windows));
        System.out.println("  then: " + prompts(me[0].after).replaceAll("\\[\\{.*", ""));
        check(!r.has("timedOut"), "the game never locked up");
        return me[0];
    }

    static JsonObject press(JsonObject d, String button) { return pick(d, opt(d, button)); }

    private static void stopIt() throws Exception {
        Seat s = sleeper(true, (me, d) -> press(d, "Stop this loop"), new S("Opponent", null), 60);
        check(s.windows.size() == 1, "asked once how the loop goes on: " + s.windows.size());
        check(s.copies <= 13, "after about ten rounds: " + s.copies);
        check(ScriptPolicy.str(s.windows.get(0), "prompt").contains("Always give this answer"), "it says why no question came: " + prompts(s.windows));
        check(s.windows.get(0).has("important"), "never answered by a kept answer");
        check(!s.after.isEmpty() && turn(s.after.get(0)) >= 2, "the game goes on");
        check(BoardsQaTests.count(s.after.get(s.after.size() - 1).getAsJsonObject("state"), "You", "graveyard", "Activated Sleeper") == 1, "Sleeper lies in the graveyard");
        check(LoopTests.loops(s).stream().anyMatch(m -> m.has("chain") && m.get("running").getAsBoolean()), "the counter with Stop was shown");
    }

    private static void goOn() throws Exception {
        Seat s = sleeper(true, (me, d) -> {
            if (me.windows.size() > 1) return press(d, "Stop this loop");
            JsonObject r = press(d, "Let it go on 25");
            r.addProperty("rounds", 7);
            return r;
        }, new S("Opponent", null), 60);
        check(s.windows.size() == 2, "asked again after the rounds: " + s.windows.size());
        int first = s.windows.get(0).getAsJsonObject("loopStop").get("count").getAsInt(), then = s.windows.get(1).getAsJsonObject("loopStop").get("count").getAsInt();
        check(then - first == 7, "after exactly 7 more: " + first + " " + then);
    }

    private static void concede() throws Exception {
        Seat s = sleeper(true, (me, d) -> BoardsQaTests.concede(), new S("Opponent", null), 60);
        check(s.windows.size() == 1 && s.gameOver != null, "conceding at the question ends the game");
    }

    private static void byHand() throws Exception {
        Seat s = sleeper(false, (me, d) -> press(d, "Stop this loop"), new S("Opponent", null), 40);
        check(s.windows.isEmpty(), "Yes by hand, forty times: each question is the player's own: " + s.windows.size());
    }

    private static void friends() throws Exception {
        Bot friend = new Bot(d -> turn(d) > 2 ? BoardsQaTests.concede() : null);
        friend.smartStops = true;
        Seat s = sleeper(true, (me, d) -> press(d, "Let it go on 25"), new S("Opponent", friend), 400);
        check(s.windows.size() == LoopStop.LAST_WORD, "three times more, then the others are not kept waiting any longer: " + s.windows.size());
        check(friend.told("decides how the loop"), "the friend knows what the game waits for");
        check(friend.told("the loop was ended"), "and that it was ended");
        check(!s.after.isEmpty(), "the game goes on");
    }

    private static JsonObject dragon(List<JsonObject> windows, java.util.function.Function<JsonObject, JsonObject> onWindow) throws Exception {
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return onWindow.apply(d); }
            return turn(d) > 1 ? BoardsQaTests.concede() : null;
        });
        you.smartStops = true;
        JsonObject r = play(BoardsQaTests.scenarioFile("loop-worldgorger.state"), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  loop questions: " + windows.size() + " " + prompts(windows));
        return r;
    }

    private static void mandatory() throws Exception {
        List<JsonObject> w = new ArrayList<>();
        JsonObject r = dragon(w, d -> press(d, w.size() < 2 ? "Let it go on 25" : "End the game as a draw"));
        check(w.size() == 2 && ScriptPolicy.str(w.get(0), "prompt").contains("nobody can say No"), "asked, and again after 25 more: " + w.size());
        check(r.get("draw").getAsBoolean() && ScriptPolicy.str(r, "drawReason").contains("104.4b"), "a draw by the rules: " + r.get("drawReason"));
    }

    /** "I want to answer it": the next stop is the player's, with the loop still on the stack. */
    private static void answer() throws Exception {
        List<JsonObject> windows = new ArrayList<>(), stops = new ArrayList<>();
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "I want to answer it"); }
            if (!windows.isEmpty()) { stops.add(d); return BoardsQaTests.concede(); }
            return null;
        });
        you.smartStops = true;
        JsonObject r = play(BoardsQaTests.scenarioFile("loop-worldgorger.state"), 90, new S("You", you), new S("Opponent", null));
        check(windows.size() == 1 && stops.size() == 1 && is(stops.get(0), "priority") && !stackEmpty(stops.get(0)), "priority comes with the loop on the stack: " + prompts(stops));
        check("Conceded".equals(LiveGameReason.of(r)), "and leaving works right there");
    }

    /** The AI owns the Sleeper: it breaks its own loop, nobody is asked anything. */
    private static void ai() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        int[] murders = { 0 };
        List<String> log = new ArrayList<>();
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on"); }
            if (turn(d) > 5) return BoardsQaTests.concede();
            if (is(d, "target")) return pick(d, opt(d, "Cavalier of Night"));
            if (is(d, "priority") && stackEmpty(d) && murders[0] < 2 && turn(d) > murders[0] && opt(d, "Cast Murder") >= 0
                    && BoardsQaTests.count(d.getAsJsonObject("state"), "Opponent", "battlefield", "Cavalier of Night") > 0) { murders[0]++; return pick(d, opt(d, "Cast Murder")); }
            return null;
        }) {
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                if (m.has("log")) for (var e : m.getAsJsonArray("log")) log.add(e.toString());
                return super.onMessage(m);
            }
        };
        you.smartStops = true;
        JsonObject r = play(table("p0hand=Murder;Murder", "p0battlefield=" + BoardsQaTests.many("Swamp", 6), "p1battlefield=Cavalier of Night;Island", "p1graveyard=Activated Sleeper"), 90, new S("You", you), new S("Opponent", null));
        long came = log.stream().filter(l -> l.contains("dies, return") || l.contains("Cavalier of Night dies")).count();
        System.out.println("  murders " + murders[0] + ", loop questions " + windows.size() + ", log lines of the trigger: " + came);
        check(murders[0] == 2, "both copies were killed: " + murders[0]);
        check(windows.isEmpty(), "the AI broke it by itself: " + prompts(windows));
        check(!r.has("timedOut") && !r.has("stoppedBy"), "the game went on: " + r.get("stoppedBy"));
        check("Conceded".equals(LiveGameReason.of(r)), "until you left: " + r.get("eliminated"));
    }

    /** Two Enduring Scalelords of the AI: "you may put a +1/+1 counter", each because of the other. */
    private static void aiTriggers() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        int[] big = { 0 };
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on"); }
            if (is(d, "target")) return pick(d, opt(d, "Enduring Scalelord"));
            if (is(d, "priority") && stackEmpty(d) && opt(d, "Cast Battlegrowth") >= 0) return pick(d, opt(d, "Cast Battlegrowth"));
            return null;
        });
        you.smartStops = true;
        JsonObject r = play(table("p0hand=Battlegrowth", "p0battlefield=Forest", "p1battlefield=Enduring Scalelord;Enduring Scalelord"), 90, new S("You", you), new S("Opponent", null));
        for (var e : BoardsQaTests.player(you.lastState, "Opponent").getAsJsonArray("battlefield")) if (e.getAsJsonObject().has("power")) big[0] = Math.max(big[0], e.getAsJsonObject().get("power").getAsInt());
        System.out.println("  biggest " + big[0] + ", loop questions " + windows.size());
        check(big[0] > 8, "the loop began: " + big[0]);
        check(windows.isEmpty() && !r.has("stoppedBy") && !r.has("timedOut"), "and the AI ended it by itself: " + prompts(windows) + r.get("stoppedBy"));
    }

    private static final class LiveGameReason { static String of(JsonObject r) { return r.getAsJsonArray("eliminated").get(0).getAsJsonObject().get("reason").getAsString(); } }

    /** Curiosity on Niv-Mizzet with both answers kept: a combo the player wants. */
    private static void win() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        boolean[] cast = { false };
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on 200"); }
            if (turn(d) > 1) return BoardsQaTests.concede();
            if (is(d, "target")) { int o = LoopTests.playerOpt(d, "Opponent"); return o < 0 ? null : kept(pick(d, o)); }
            if (is(d, "confirm") && opt(d, "Yes") >= 0 && cast[0]) return kept(pick(d, opt(d, "Yes")));
            if (is(d, "priority") && !cast[0] && opt(d, "Cast Opt") >= 0) { cast[0] = true; return pick(d, opt(d, "Cast Opt")); }
            return null;
        });
        you.smartStops = true;
        JsonObject r = play(table("p0hand=Opt", "p0battlefield=Niv-Mizzet, Parun|Id:700;Curiosity|AttachedTo:700;Island", "p1life=45", "p0library=" + BoardsQaTests.many("Island", 90)), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  loop questions: " + windows.size() + " " + prompts(windows));
        check(windows.size() == 1, "asked once: " + windows.size());
        check("You".equals(ScriptPolicy.str(r, "winner")), "and it wins: " + r.get("winner") + " " + r.get("stoppedBy"));
    }

    /** The same combo with every answer given by hand, 230 rounds: somebody loses life each time, so it is never stopped or asked about. */
    private static void winByHand() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        boolean[] cast = { false };
        int[] yes = { 0 };
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on 200"); }
            if (turn(d) > 1) return BoardsQaTests.concede();
            if (is(d, "target")) { int o = LoopTests.playerOpt(d, "Opponent"); return o < 0 ? null : pick(d, o); }
            if (is(d, "confirm") && opt(d, "Yes") >= 0 && cast[0]) { yes[0]++; return pick(d, opt(d, "Yes")); }
            if (is(d, "priority") && !cast[0] && opt(d, "Cast Opt") >= 0) { cast[0] = true; return pick(d, opt(d, "Cast Opt")); }
            return null;
        });
        you.smartStops = true;
        JsonObject r = play(table("p0hand=Opt", "p0battlefield=Niv-Mizzet, Parun|Id:700;Curiosity|AttachedTo:700;Island", "p1life=230", "p0library=" + BoardsQaTests.many("Island", 300)), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  yes by hand: " + yes[0] + ", loop questions: " + windows.size() + " " + prompts(windows));
        check(yes[0] >= 210, "more answers than the limit for a loop by hand: " + yes[0]);
        check(windows.isEmpty() && "You".equals(ScriptPolicy.str(r, "winner")), "no question, and it wins: " + windows.size() + " " + r.get("winner"));
    }

    /** Bloodthirsty Conqueror + Marauding Blight-Priest: no choice in it, 1 life a round. Must stay a win, without a question. */
    private static void winMandatory() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        boolean[] cast = { false };
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on 200"); }
            if (turn(d) > 1) return BoardsQaTests.concede();
            if (LoopTests.castBlessing(d) != null && !cast[0]) { cast[0] = true; return LoopTests.castBlessing(d); }
            return null;
        });
        you.smartStops = true;
        JsonObject r = play(table("p0hand=Chaplain's Blessing", "p0battlefield=Bloodthirsty Conqueror;Marauding Blight-Priest;Plains", "p1life=120"), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  loop questions: " + windows.size() + " " + prompts(windows));
        check(windows.isEmpty(), "it ends by itself: no question: " + windows.size());
        check("You".equals(ScriptPolicy.str(r, "winner")), "120 rounds, and it wins: " + r.get("winner") + " draw=" + r.get("draw") + " " + r.get("stoppedBy"));
    }

    /** 60 Soul's Attendants see one creature: 60 optional triggers, kept Yes. No loop. */
    private static void pile() throws Exception {
        List<JsonObject> windows = new ArrayList<>();
        int[] yes = { 0 }, life = { 0 };
        boolean[] cast = { false };
        Bot you = new Bot(d -> {
            if (window(d)) { windows.add(d); return press(d, "Let it go on"); }
            life[0] = BoardsQaTests.player(d.getAsJsonObject("state"), "You").get("life").getAsInt();
            if (turn(d) > 1) return BoardsQaTests.concede();
            if (is(d, "confirm") && opt(d, "Yes") >= 0 && cast[0]) { yes[0]++; check(!d.has("askAgain"), "no loop, so the kept answer goes through"); return kept(pick(d, opt(d, "Yes"))); }
            if (is(d, "priority") && !cast[0] && opt(d, "Cast Memnite") >= 0) { cast[0] = true; return pick(d, opt(d, "Cast Memnite")); }
            return null;
        });
        you.smartStops = true;
        play(table("p0hand=Memnite", "p0battlefield=" + BoardsQaTests.many("Soul's Attendant", 60)), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  yes " + yes[0] + ", life " + life[0] + ", loop questions " + windows.size());
        check(windows.isEmpty(), "sixty at once are no loop: " + prompts(windows));
        check(life[0] == 100, "all sixty gave their life: " + life[0]);
    }
}
