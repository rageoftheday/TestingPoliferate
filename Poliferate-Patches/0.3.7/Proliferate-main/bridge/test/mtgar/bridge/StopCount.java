// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;

/**
 * 0.3.3 measurement (channel review: "count the questions per round, 0.3.2 against now"): four-player Commander games,
 * fixed seeds, our seat on Mutant Menace with default smart stops playing a land each turn and otherwise passing (its
 * mana stays open), three AI precons (STOPCOUNT_DECK: another precon for us, by the start of its name; STOPCOUNT_CASTS=1: our seat
 * casts all it can in its own turns and attacks, so it has a board). Prints the
 * questions our seat got. Debug probe, only when named (stopCount).
 */
final class StopCount {
    private StopCount() {}

    /** Casts and attacks in its own turns, passes in the others', with the smart stops as they are on a fresh install. */
    private static ScriptPolicy caster() {
        return new GreedyPolicy("You") {
            @Override
            protected JsonObject decide(JsonObject d) {
                if ("priority".equals(str(d, "kind")) && !"You".equals(str(d.getAsJsonObject("state"), "activePlayer")))
                    for (com.google.gson.JsonElement o : d.getAsJsonArray("options")) if ("pass".equals(str(o.getAsJsonObject(), "button"))) return choose(d, List.of(o.getAsJsonObject().get("id").getAsInt()));
                return super.decide(d);
            }

            @Override
            public synchronized JsonObject onMessage(JsonObject msg) {
                JsonObject r = super.onMessage(msg);
                if (r != null && !r.has("concede") && "decision".equals(str(msg, "type"))) r.add("smartStops", BoardsQaTests.j("{'enabled':true,'oppPace':'off'}"));
                return r;
            }
        };
    }

    static void stopCount() throws Exception {
        int games = Integer.parseInt(System.getenv().getOrDefault("STOPCOUNT_GAMES", "4"));
        int maxTurns = Integer.parseInt(System.getenv().getOrDefault("STOPCOUNT_TURNS", "32"));
        List<String> precons = LiveGame.preconNames();
        String mm = null;
        for (String n : precons) if (n.startsWith(System.getenv().getOrDefault("STOPCOUNT_DECK", "Mutant Menace"))) mm = n;
        int totalPriority = 0, totalDecisions = 0, totalTurns = 0;
        for (int g = 0; g < games; g++) {
            java.util.Random rnd = new java.util.Random(9100 + g);
            List<String> decks = new ArrayList<>(List.of(mm));
            while (decks.size() < 4) { String d = precons.get(rnd.nextInt(precons.size())); if (!decks.contains(d)) decks.add(d); }
            // plays a land each turn and keeps its mana open (instants and abilities in hand count): the case where the
            // new stops (threats, after blocks, answers to the top item) can ask the most
            String[] lands = new String[40];
            java.util.Arrays.fill(lands, "{'kind':'priority','pick':'Play','if':{'phase':'MAIN1'}}");
            ScriptPolicy you = "1".equals(System.getenv("STOPCOUNT_CASTS")) ? caster() : CastableTests.smart(lands);
            List<LiveGame.Seat> seats = new ArrayList<>();
            String[] names = { "You", "P2", "P3", "P4" };
            for (int i = 0; i < 4; i++) seats.add(new LiveGame.Seat(names[i], decks.get(i), i == 0 ? LiveTests.connect(you) : null));
            JsonObject r = LiveGame.play(LiveTests.decksDir(), seats, 9100 + g, null, forge.game.GameType.Commander, maxTurns, 0);
            int prio = 0, dec = 0;
            java.util.Map<String, Integer> why = new java.util.TreeMap<>();   // the stops in the others' quiet upkeeps and end steps
            synchronized (you.received()) {
                for (JsonObject m : you.received()) {
                    if (!"decision".equals(ScriptPolicy.str(m, "type"))) continue;
                    dec++;
                    if ("priority".equals(ScriptPolicy.str(m, "kind"))) prio++;
                    else continue;
                    String stop = ScriptPolicy.str(m, "stop");
                    if (stop.startsWith("Upkeep") || stop.startsWith("End step") || stop.startsWith("Last chance before")) why.merge(stop.replaceAll("\\(.*\\)", "").trim(), 1, Integer::sum);
                }
            }
            int turns = r.has("turns") ? r.get("turns").getAsInt() : 0;
            totalPriority += prio; totalDecisions += dec; totalTurns += turns;
            System.out.println("  STOPCOUNT game " + g + " decks=" + decks + " turns=" + turns + " priorityQuestions=" + prio + " allQuestions=" + dec + " quiet steps: " + why);
        }
        double rounds = totalTurns / 4.0;
        System.out.printf("  STOPCOUNT TOTAL turns=%d rounds=%.1f priority=%d (%.2f per round) all=%d (%.2f per round)%n",
                totalTurns, rounds, totalPriority, totalPriority / rounds, totalDecisions, totalDecisions / rounds);
    }
}
