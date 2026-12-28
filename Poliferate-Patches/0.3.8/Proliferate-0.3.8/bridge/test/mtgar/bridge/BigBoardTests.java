// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

/**
 * fb-0331, big token boards: how long the AI's turns take. The numbers a player feels: from the moment they have answered to
 * the next thing they are asked, by turn and step. Environment: BB_MINE / BB_AI tokens on your / the AI's side, BB_TOKEN the
 * token's script, BB_MYCARDS / BB_AICARDS other cards, BB_HAND the AI's hand, BB_PLAYERS 2 to 4, BB_ATTACK=1 you attack with
 * everything, BB_TURNS when to stop, BB_PROF=1 shows where the game thread spent its time.
 */
final class BigBoardTests {
    private BigBoardTests() {}

    static final String[][] TESTS = { { "bigBoardTurns", "named" }, { "bigBoardQuick", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "bigBoardTurns" -> turns();
            case "bigBoardQuick" -> quick();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    static String env(String k, String def) { return System.getenv().getOrDefault(k, def); }
    static int num(String k, int def) { return Integer.parseInt(env(k, "" + def)); }

    private static final String LIFE = env("BB_LIFE", "5000");

    /** What was measured: the AI's thinking in ms by "turn step", and the longest single wait. */
    static final class Times {
        final Map<String, Long> by = new java.util.LinkedHashMap<>();
        long longest, total;
        String where = "";
        int attackers;
        final Map<String, Integer> sent = new java.util.LinkedHashMap<>();   // by turn: the most creatures seen attacking
        String lives = "";
        boolean over;
    }

    static Times measure(int mine, int ai, String token, String myCards, String aiCards, String hand, int players, boolean attack, int untilTurn, int maxSeconds) throws Exception {
        Times t = new Times();
        long[] since = { 0 };
        String[] at = { "start" };
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            JsonObject s = d.getAsJsonObject("state");
            if (BoardsQaTests.turn(d) > untilTurn) return BoardsQaTests.concede();
            if (BoardsQaTests.is(d, "block")) { t.attackers = Math.max(t.attackers, d.has("attackers") ? d.getAsJsonArray("attackers").size() : 0); }
            if (attack && BoardsQaTests.is(d, "attack")) return all(d);
            return null;
        }) {
            @Override public synchronized JsonObject onMessage(JsonObject msg) {
                long now = System.currentTimeMillis();
                JsonObject s = msg.has("state") ? msg.getAsJsonObject("state") : null;
                String step = s == null || !s.has("phase") || s.get("phase").isJsonNull() ? at[0] : "T" + s.get("turn").getAsInt() + " " + ScriptPolicy.str(s, "activePlayer") + " " + ScriptPolicy.str(s, "phase");
                if (since[0] != 0) {
                    long ms = now - since[0];
                    t.by.merge(at[0], ms, Long::sum);
                    t.total += ms;
                    if (ms > t.longest) { t.longest = ms; t.where = at[0] + " -> " + step + " " + ScriptPolicy.str(msg, "type") + "/" + ScriptPolicy.str(msg, "kind"); }
                }
                at[0] = step;
                if (s != null) {
                    if (s.has("combat")) t.sent.merge(step.replaceAll(" [A-Z_0-9]+$", ""), s.getAsJsonArray("combat").size(), Math::max);
                    StringBuilder b = new StringBuilder();
                    for (var e : s.getAsJsonArray("players")) b.append(e.getAsJsonObject().get("life").getAsInt()).append(' ');
                    t.lives = b.toString().trim();
                }
                JsonObject r = super.onMessage(msg);
                since[0] = System.currentTimeMillis();
                return r;
            }
        };
        you.smartStops = true;
        you.measureEvery = 1_000_000;
        List<String> sc = new ArrayList<>(List.of("p2library=" + BoardsQaTests.many("Mountain", 20), "p3library=" + BoardsQaTests.many("Swamp", 20), "p0life=" + LIFE, "p1life=" + LIFE, "p2life=" + LIFE, "p3life=" + LIFE, "activeplayer=p1",
                "p0battlefield=" + join(myCards, mine, token), "p1battlefield=" + join(aiCards, ai, token), "p2battlefield=Mountain", "p3battlefield=Swamp"));
        if (!hand.isEmpty()) sc.add("p1hand=" + hand);
        sc.removeIf(l -> Integer.parseInt(l.replaceAll("^(?:activeplayer=)?p(\\d).*", "$1")) >= players);
        Prof prof = env("BB_PROF", "").isEmpty() ? null : new Prof();
        if (prof != null) prof.start();
        BoardsQaTests.S[] seats = new BoardsQaTests.S[players];
        String[] names = { "You", "Ann", "Ben", "Cat" };
        for (int i = 0; i < players; i++) seats[i] = new BoardsQaTests.S(names[i], i == 0 ? you : null);
        JsonObject r = BoardsQaTests.play(BigNumberTests.board(sc.toArray(new String[0])), maxSeconds, seats);
        t.over = r.has("timedOut") && r.get("timedOut").getAsBoolean();
        if (prof != null) prof.done();
        return t;
    }

    static JsonObject all(JsonObject d) {
        List<Integer> ids = new ArrayList<>();
        for (var e : d.getAsJsonArray("options")) if (!e.getAsJsonObject().has("button")) ids.add(e.getAsJsonObject().get("id").getAsInt());
        return BoardsQaTests.pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
    }

    private static String join(String cards, int n, String token) {
        return n == 0 ? cards : cards + ";" + BoardsQaTests.many("T:" + token, n);
    }

    static void turns() throws Exception {
        Times t = measure(num("BB_MINE", 100), num("BB_AI", 0), env("BB_TOKEN", "g_1_1_squirrel"), env("BB_MYCARDS", "Forest"), env("BB_AICARDS", "Island;Island;Island;Island"),
                env("BB_HAND", ""), num("BB_PLAYERS", 2), !env("BB_ATTACK", "").isEmpty(), num("BB_TURNS", 2), num("BB_MAX", 80));
        StringBuilder b = new StringBuilder();
        t.by.forEach((k, v) -> { if (v >= 100) b.append(k).append('=').append(v).append("  "); });
        System.out.println("  TIMES total " + t.total + " longest " + t.longest + " (" + t.where + ") attackers " + t.attackers + (t.over ? " TIMED OUT" : "") + " | " + b);
        System.out.println("  SENT " + t.sent + ", life at the end " + t.lives);
        LiveTests.check(!t.over, "not over time");
    }

    /** fb-0331: 300 tokens on your side, then on the AI's: two AI turns and yours. It took 47 s and more than 100 s; about 5 s each now. */
    static void quick() throws Exception {
        String ai = "Swamp;Swamp;Mountain;Mountain;Plains;Plains;Forest;Forest;Serra Angel;Grizzly Bears;Hill Giant;Giant Spider;Craw Wurm", hand = "Murder;Lightning Bolt;Giant Growth;Grizzly Bears;Pacifism";
        // a decision that fails inside the AI is only written to the error stream, and looks fast
        java.io.PrintStream real = System.err;
        java.io.ByteArrayOutputStream said = new java.io.ByteArrayOutputStream();
        System.setErr(new java.io.PrintStream(said, true));
        try { quickBoards(ai, hand); } finally { System.setErr(real); }
        List<String> failed = said.toString().lines().filter(l -> l.contains("Exception")).limit(3).toList();
        LiveTests.check(failed.isEmpty(), "no AI decision failed: " + failed);
    }

    private static void quickBoards(String ai, String hand) throws Exception {
        for (int side = 0; side < 2; side++) {
            Times t = measure(side == 0 ? 300 : 0, side == 0 ? 0 : 300, "g_1_1_squirrel", side == 0 ? "Forest" : "Forest;Serra Angel;Hill Giant;Giant Spider", ai, hand, 2, false, 2, 60);
            System.out.println("  300 tokens, " + (side == 0 ? "yours" : "the AI's") + ": " + t.total + " ms, longest step " + t.longest + " ms");
            LiveTests.check(!t.over && t.total < 25_000, "played in time: " + t.total + " ms");
        }
    }

    /** A sampler: which engine methods the game thread is in, every 5 ms. */
    static final class Prof extends Thread {
        volatile boolean on = true;
        int n;
        final Map<String, Integer> self = new HashMap<>(), path = new HashMap<>(), incl = new HashMap<>();

        Prof() { super("prof"); setDaemon(true); }

        @Override public void run() {
            while (on) {
                try { Thread.sleep(5); } catch (InterruptedException e) { return; }
                for (Thread th : threads()) {
                    if (th == null || !th.getName().startsWith("Game") || th.getState() != State.RUNNABLE) continue;
                    StackTraceElement[] st = th.getStackTrace();
                    if (st.length == 0) continue;
                    n++;
                    java.util.Set<String> seen = new java.util.HashSet<>();
                    boolean first = true;
                    StringBuilder way = new StringBuilder();
                    int steps = 0;
                    for (StackTraceElement e : st) {
                        if (steps < 9 && (e.getClassName().startsWith("forge.") || e.getClassName().startsWith("mtgar.")) && !e.getClassName().contains("FCollection") && !e.getMethodName().contains("lambda") && !e.getMethodName().equals("getCardsIn")) {
                            way.append(' ').append(e.getClassName().replaceAll("^.*\\.", "")).append('.').append(e.getMethodName());
                            steps++;
                        }
                        String m = e.getClassName().replaceAll("^.*\\.", "") + "." + e.getMethodName();
                        boolean ours = e.getClassName().startsWith("forge.") || e.getClassName().startsWith("mtgar.");
                        if (first && ours) { self.merge(m + ":" + e.getLineNumber(), 1, Integer::sum); first = false; }
                        if (ours && !m.contains("$$") && seen.add(m)) incl.merge(m, 1, Integer::sum);
                    }
                    path.merge(way.toString(), 1, Integer::sum);
                }
            }
        }

        private static Thread[] threads() { Thread[] a = new Thread[200]; Thread.enumerate(a); return a; }

        void done() {
            on = false;
            System.out.println("  PROF " + n + " samples");
            show("in", incl, num("BB_ROWS", 45));
            show("self", self, 8);
            show("path", path, 14);
        }

        private void show(String w, Map<String, Integer> m, int rows) {
            m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(rows)
                    .forEach(e -> System.out.println("  " + w + " " + (100 * e.getValue() / Math.max(1, n)) + "% " + e.getKey()));
        }
    }
}
