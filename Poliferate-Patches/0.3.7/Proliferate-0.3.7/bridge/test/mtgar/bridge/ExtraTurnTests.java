// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonObject;

/** fb-0224: every player's view says that this turn is an extra one, and whose extra turn waits (PlayerStatus.addExtraTurns). */
final class ExtraTurnTests {
    private ExtraTurnTests() {}

    static void extraTurnShown() throws Exception {
        // the Shock can still be cast after Time Walk, so you are asked again in turn 1 (with nothing to do the turn just ends, within one view)
        List<String> sc = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "p0hand=Time Walk;Shock", "p0battlefield=Island;Island;Mountain"));
        for (int i = 0; i < 3; i++) { sc.add("p" + i + "life=20"); sc.add("p" + i + "library=" + "Plains;".repeat(29) + "Plains"); }
        Map<Integer, java.util.Set<String>> mine = new TreeMap<>(), bobs = new TreeMap<>();   // turn -> everything the view said in it
        Bot you = noting(mine, d -> {
            if (d.has("state") && turn(d) > 3) return concede();
            int walk = is(d, "priority") && phase(d).equals("MAIN1") ? opt(d, "Time Walk") : -1;
            JsonObject r = is(d, "priority") ? pick(d, walk >= 0 ? walk : 0) : null;
            if (r != null) r.add("smartStops", j("{'enabled':false}"));
            return r;
        });
        Bot bob = noting(bobs, d -> { JsonObject r = is(d, "priority") ? pick(d, 0) : null; if (r != null) r.add("smartStops", j("{'enabled':false}")); return r; });
        play(sc, 40, new S("You", you), new S("Bob", bob), new S("Cara", null));
        for (Map<Integer, java.util.Set<String>> seen : List.of(mine, bobs)) {
            check(seen.get(1).contains("You now=false next={\"player\":\"You\",\"count\":1}"), "Time Walk resolved: your extra turn waits: " + seen);
            check(seen.get(2).contains("You now=true next=null") && seen.get(2).stream().allMatch(x -> x.endsWith("next=null")), "turn 2 is the extra one, nothing waits: " + seen);
            check(seen.get(3) != null && seen.get(3).contains("Bob now=false next=null") && seen.get(3).stream().noneMatch(x -> x.contains("now=true")), "turn 3 is Bob's ordinary one: " + seen);
        }
        System.out.println("  rounds " + ROUNDS);
        check(java.util.Set.of(1).equals(ROUNDS.get(2)) && java.util.Set.of(1).equals(ROUNDS.get(3)) && java.util.Set.of(1).equals(ROUNDS.get(4)) && java.util.Set.of(2).equals(ROUNDS.get(5)), "an extra turn is no new round (fb-0339): " + ROUNDS);
    }

    /** fb-0339: turn -> the rounds told in it. */
    private static final Map<Integer, java.util.Set<Integer>> ROUNDS = new java.util.concurrent.ConcurrentSkipListMap<>();

    /** A player that notes what every message's view says. */
    private static Bot noting(Map<Integer, java.util.Set<String>> to, java.util.function.Function<JsonObject, JsonObject> brain) {
        return new Bot(brain) {
            @Override
            public synchronized JsonObject onMessage(JsonObject m) {
                if (m.has("state")) {
                    JsonObject s = m.getAsJsonObject("state");
                    if (s.has("round") && !"UNTAP".equals(ScriptPolicy.str(s, "phase"))) ROUNDS.computeIfAbsent(s.get("turn").getAsInt(), t -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(s.get("round").getAsInt());
                    to.computeIfAbsent(s.get("turn").getAsInt(), t -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(ScriptPolicy.str(s, "activePlayer") + " now=" + s.has("extraTurn") + " next=" + s.get("nextExtraTurn"));
                }
                return super.onMessage(m);
            }
        };
    }
}
