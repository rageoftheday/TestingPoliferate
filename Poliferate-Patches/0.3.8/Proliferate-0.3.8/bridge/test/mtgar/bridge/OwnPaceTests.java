// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.game.GameType;

/** 0.3.6 (owner: "I don't need a pause in between when I cast Swiftfoot Boots ... I know what I want to do"): your own plays never wait. */
final class OwnPaceTests {
    private OwnPaceTests() {}

    /** One thing you do: the option's words, and what the table shows once it is done. */
    record Play(String label, String target, Predicate<JsonObject> done) { }

    /** Every message of the last game with its time. */
    static final List<Object[]> seen = Collections.synchronizedList(new ArrayList<>());

    static JsonObject mine(JsonObject state) {
        for (JsonElement p : state.getAsJsonArray("players")) if ("You".equals(ScriptPolicy.str(p.getAsJsonObject(), "name"))) return p.getAsJsonObject();
        return new JsonObject();
    }

    static JsonObject card(JsonObject state, String name) {
        if (mine(state).has("battlefield")) for (JsonElement c : mine(state).getAsJsonArray("battlefield")) {
            if (name.equals(ScriptPolicy.str(c.getAsJsonObject(), "name"))) return c.getAsJsonObject();
            if (c.getAsJsonObject().has("attachments")) for (JsonElement a : c.getAsJsonObject().getAsJsonArray("attachments"))
                if (a.isJsonObject() && name.equals(ScriptPolicy.str(a.getAsJsonObject(), "name"))) return a.getAsJsonObject();
        }
        return null;
    }

    static boolean worn(JsonObject state, String creature) {
        JsonObject c = card(state, creature);
        return c != null && c.has("attachments") && !c.getAsJsonArray("attachments").isEmpty();
    }

    /** You against three AIs with cards in hand and mana open: how long each of these plays takes from the click to the table. */
    static Map<String, Long> plays(String pace, List<Play> plays, String... lines) throws Exception {
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true"));
        for (int i = 0; i < 4; i++) for (String l : List.of("life=40", "hand=", "library=" + PaceTests.many("Wastes", 12))) b.add("p" + i + l);
        for (String l : lines) { String k = l.substring(0, l.indexOf('=') + 1); b.removeIf(x -> x.startsWith(k)); b.add(l); }
        seen.clear();
        Map<String, Long> took = new LinkedHashMap<>();
        long[] at = { 0, 0 };   // the click, the answer to the last question it asked
        int[] n = { 0 };
        Map<String, Integer> where = new HashMap<>();
        Thread[] game = { null };
        boolean[] over = { false };
        ScriptPolicy you = new ScriptPolicy(List.of()) {
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                long now = System.currentTimeMillis();
                if (Boolean.getBoolean("own.log") && at[0] > 0) System.out.println("       +" + (now - at[0]) + " " + PauseTests.brief(m) + (m.has("reason") ? " " + ScriptPolicy.str(m, "reason") : "") + (m.has("state") ? " [state]" : ""));
                if (at[0] > 0 && m.has("state") && plays.get(n[0]).done().test(m.getAsJsonObject("state"))) {
                    took.put(plays.get(n[0]).label(), now - at[0]);
                    System.out.println("     " + pace + ": " + plays.get(n[0]).label() + ": " + (now - at[0]) + " ms from the click, " + (now - at[1]) + " ms from the last answer");
                    at[0] = 0; n[0]++;
                }
                seen.add(new Object[] { m, now });
                received().add(m);
                if (!"decision".equals(ScriptPolicy.str(m, "type"))) return null;
                JsonObject r = answer(m);
                JsonObject stops = new JsonObject();
                stops.addProperty("enabled", true); stops.addProperty("oppPace", pace); stops.addProperty("autoEndTurn", false);
                r.add("smartStops", stops);
                return r;
            }
            private JsonObject answer(JsonObject m) {
                String kind = ScriptPolicy.str(m, "kind");
                if (n[0] >= plays.size()) { over[0] = true; JsonObject r = new JsonObject(); r.addProperty("concede", true); return r; }
                Play p = plays.get(n[0]);
                String want = at[0] == 0 ? p.label() : p.target();
                if (want != null && (at[0] > 0 || kind.equals("priority"))) for (JsonElement o : m.getAsJsonArray("options")) {
                    if (!ScriptPolicy.str(o.getAsJsonObject(), "label").contains(want)) continue;
                    if (at[0] == 0) at[0] = System.currentTimeMillis();
                    at[1] = System.currentTimeMillis();
                    return choose(m, List.of(o.getAsJsonObject().get("id").getAsInt()));
                }
                if (at[0] == 0 && kind.equals("priority")) System.out.println("  no option \"" + want + "\" at: " + ScriptPolicy.str(m, "stop"));
                at[1] = System.currentTimeMillis();
                return decide(m);
            }
        };
        // where the game's own thread is while you wait (a sample every 5 ms)
        Thread watcher = new Thread(() -> {
            while (!over[0]) {
                try { Thread.sleep(5); } catch (InterruptedException e) { return; }
                if (at[0] == 0) continue;
                if (game[0] == null || !game[0].isAlive()) for (Thread t : Thread.getAllStackTraces().keySet()) for (StackTraceElement e : t.getStackTrace()) if (e.getMethodName().equals("mainGameLoop")) game[0] = t;
                if (game[0] == null) continue;
                String w = "other";
                StackTraceElement[] st = game[0].getStackTrace();
                for (int i = st.length - 1; i >= 0; i--) {
                    String c = st[i].getClassName().replaceAll(".*\\.", ""), f = st[i].getMethodName();
                    if (f.startsWith("payOwedPause")) { w = "PAUSE"; break; }
                    if (c.equals("PlayerControllerAi") || c.equals("SeatAi")) { w = "AI " + f; break; }
                    if (c.equals("BridgeController") && !f.startsWith("lambda")) { w = "you " + f + (i > 0 ? " > " + st[i - 1].getMethodName() : ""); break; }
                    if (f.equals("onGameEvent")) { w = "event" + (i > 0 ? " > " + st[i - 1].getMethodName() : ""); break; }
                }
                where.merge(w, 1, Integer::sum);
            }
        });
        watcher.setDaemon(true);
        watcher.start();
        List<LiveGame.Seat> seats = List.of(new LiveGame.Seat("You", LiveTests.FANTASTIC_FOUR, LiveTests.connect(you)), new LiveGame.Seat("Ashling", LiveTests.MUTANT_MENACE, null),
                new LiveGame.Seat("Brannoc", LiveTests.FANTASTIC_FOUR, null), new LiveGame.Seat("Corvina", LiveTests.MUTANT_MENACE, null));
        try { LiveGame.play(LiveTests.decksDir(), seats, 42, b, GameType.Commander, 2, 90, Shortcuts.Options.OFF); } finally { over[0] = true; }
        where.entrySet().stream().sorted((x, y) -> y.getValue() - x.getValue()).limit(8).forEach(e -> System.out.println("       " + e.getValue() + " samples  " + e.getKey()));
        return took;
    }

    static final String LANDS = PaceTests.many("Island", 5) + ";" + PaceTests.many("Mountain", 5) + ";" + PaceTests.many("Forest", 4) + ";" + PaceTests.many("Swamp", 4) + ";" + PaceTests.many("Plains", 4);
    static final String BOARD = "Serra Angel;Hill Giant;Sol Ring;Elvish Visionary;Prodigal Pyromancer;Rhystic Study;" + LANDS;
    static final String HAND = "Counterspell;Murder;Lightning Bolt;Swords to Plowshares;Giant Growth;Llanowar Elves";

    /** Named only: how long own plays take at each pace, and where the time goes. */
    static void paceOwnProbe() throws Exception {
        List<Play> l = List.of(
                new Play("Play Island", null, s -> card(s, "Island") != null && count(s, "Island") == 6),
                new Play("Cast Swiftfoot Boots", null, s -> card(s, "Swiftfoot Boots") != null),
                new Play("Activate Swiftfoot Boots", "Serra Angel", s -> worn(s, "Serra Angel")),
                new Play("Cast Elvish Visionary", null, s -> card(s, "Elvish Visionary") != null),
                new Play("Cast Divination", null, s -> s.getAsJsonArray("stack").isEmpty() && mine(s).toString().contains("\"Divination\"") && mine(s).getAsJsonArray("graveyard").toString().contains("Divination")));
        String o = System.getProperty("own.opp", "murder").equals("quiet") ? "" : HAND;
        for (String pace : System.getProperty("own.paces", "smart,relaxed,normal,fast,off").split(","))
            plays(pace, l, "p0hand=Island;Swiftfoot Boots;Elvish Visionary;Divination;Counterspell", "p0battlefield=Serra Angel;Hill Giant;" + LANDS,
                    "p1hand=" + o, "p2hand=" + o, "p3hand=" + o, "p1battlefield=" + BOARD.replace("Rhystic Study;", ""), "p2battlefield=" + BOARD.replace("Rhystic Study;", ""), "p3battlefield=" + BOARD.replace("Rhystic Study;", ""));
    }

    /**
     * Norin the Wary across the table triggers on every spell you cast, Soul Warden on every creature: Swiftfoot Boots took 2 s to reach
     * your side (the trigger shown, then its result), at every speed but Fast. Land, Boots, equip, a creature with a trigger of
     * its own, a sorcery, an ability: all on the table at once. An opponent's answer keeps its time.
     */
    static void ownPlaysNoWait() throws Exception {
        List<Play> l = List.of(
                new Play("Play Island", null, s -> count(s, "Island") == 6),
                new Play("Cast Swiftfoot Boots", null, s -> card(s, "Swiftfoot Boots") != null),
                new Play("Activate Swiftfoot Boots", "Serra Angel", s -> worn(s, "Serra Angel")),
                new Play("Cast Elvish Visionary", null, s -> card(s, "Elvish Visionary") != null),
                new Play("Cast Divination", null, s -> s.getAsJsonArray("stack").isEmpty() && mine(s).getAsJsonArray("graveyard").toString().contains("Divination")),
                new Play("Activate Prodigal Pyromancer", "Corvina", s -> { for (JsonElement p : s.getAsJsonArray("players")) if ("Corvina".equals(ScriptPolicy.str(p.getAsJsonObject(), "name"))) return p.getAsJsonObject().get("life").getAsInt() < 40; return false; }));
        String[] table = { "p0hand=Island;Swiftfoot Boots;Elvish Visionary;Divination;Counterspell", "p0battlefield=Serra Angel;Prodigal Pyromancer;" + LANDS, "p1battlefield=Soul Warden;" + LANDS, "p2battlefield=Hill Giant;" + LANDS, "p3battlefield=Norin the Wary;" + LANDS };
        plays("off", l, table);   // (the first game of all loads the classes)
        for (String pace : List.of("smart", "relaxed", "normal", "fast")) {
            Map<String, Long> t = plays(pace, l, table);
            LiveTests.check(t.size() == l.size(), pace + ": every play was made: " + t.keySet());
            for (var e : t.entrySet()) if (e.getValue() >= 700) System.out.println("  BAD  " + pace + " " + e.getKey() + " " + e.getValue() + " ms");
            LiveTests.check(t.values().stream().allMatch(ms -> ms < 700), pace + ": no play of yours waits " + t);
        }
        // Corvina counters it: that answer is for you to see
        plays("smart", List.of(new Play("Cast Colossal Dreadmaw", null, s -> mine(s).getAsJsonArray("graveyard").toString().contains("Dreadmaw"))), "p0hand=Colossal Dreadmaw", "p0battlefield=Serra Angel;" + LANDS,
                "p3hand=" + PaceTests.many("Counterspell", 4), "p3battlefield=" + LANDS);
        long shown = -1, cast = 0;
        for (Object[] o : seen) {
            JsonObject m = (JsonObject) o[0];
            String event = ScriptPolicy.str(m, "event");
            if ("SpellAbilityCast".equals(event) && m.has("log") && m.get("log").toString().contains("Counterspell")) cast = (Long) o[1];
            if ("SpellResolved".equals(event) && cast > 0 && shown < 0) shown = (Long) o[1] - cast;
        }
        System.out.println("  their Counterspell stays " + shown + " ms");
        LiveTests.check(shown >= 1500, "an opponent's answer keeps its time (" + shown + " ms)");
    }

    /** The table's block lines: who blocks whom is told from the blocks to the damage, and an attacker whose blocker is gone stays "blocked". */
    static void blocksThroughDamage() throws Exception {
        MechanicsQaTests.Recorder you = MechanicsQaTests.rec("{'kind':'block','pick':['Palace Guard blocks Grizzly Bears','Palace Guard blocks Hill Giant']}");
        MechanicsQaTests.Recorder opp = MechanicsQaTests.rec("{'kind':'attack','pick':['Grizzly Bears','Hill Giant']}");
        MechanicsQaTests.play("palace-guard-blocks.state", false, null, null, you, opp, 60);
        for (MechanicsQaTests.Recorder seat : List.of(you, opp)) {
            Map<String, List<String>> by = new LinkedHashMap<>();
            synchronized (seat.received()) { for (JsonObject m : seat.received()) {
                JsonObject s = m.has("state") ? m.getAsJsonObject("state") : null;
                if (s == null || !s.has("combat")) continue;
                StringBuilder w = new StringBuilder();
                for (JsonElement a : s.getAsJsonArray("combat")) w.append(a.getAsJsonObject().getAsJsonArray("blockedBy").size()).append(a.getAsJsonObject().has("blocked") ? "b " : "- ");
                List<String> l = by.computeIfAbsent(ScriptPolicy.str(s, "phase"), k -> new ArrayList<>());
                if (l.isEmpty() || !l.get(l.size() - 1).equals(w.toString())) l.add(w.toString());
            } }
            System.out.println("  " + (seat == you ? "defender" : "attacker") + ": " + by);
            List<String> damage = by.getOrDefault("COMBAT_DAMAGE", List.of());
            LiveTests.check(by.getOrDefault("COMBAT_DECLARE_BLOCKERS", List.of()).contains("1- 1- "), "the blocks are told when they are declared, not with the damage");
            LiveTests.check(!damage.isEmpty() && damage.get(0).equals("1b 1b "), "while the damage is dealt both attackers name their blocker: " + damage);
            LiveTests.check(damage.stream().allMatch(x -> x.matches("(\\db )+")), "and stay blocked when it is gone: " + damage);
        }
    }

    static int count(JsonObject state, String name) {
        int n = 0;
        for (JsonElement c : mine(state).getAsJsonArray("battlefield")) if (name.equals(ScriptPolicy.str(c.getAsJsonObject(), "name"))) n++;
        return n;
    }
}
