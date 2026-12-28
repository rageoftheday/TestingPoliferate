// Proliferate. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 0.3.6 "Your numbers" (views/numbers.js, Home, the Deck Lab, the result screen): what the finished games in records.json add up to.
 * Only games you played yourself are on file (no test games, no watched or practice games). Games with house rules are
 * left out of everything here, as they are in the win-loss tallies, and only counted ("houseRules").
 *
 * {"ok","ever" (finished games on file, any time),"games","wins","losses","draws","houseRules","since":ms,
 *  "fair":26 (percent: what an even share of the wins would be at your tables, 25 with four players),
 *  "streak":{"result":"win","n":3},"bestStreak":5,
 *  "minutes":{"usual":24,"total":1310},"ownTurns":9 (usual number of your own turns, when most games have it),
 *  "first":{"games","wins"} (games you began),
 *  "form":[{"result","deck","at","how"}] oldest first, the newest FORM games,
 *  "decks":[{"key","file"|"precon","name","games","wins","losses","draws","minutes","lastAt","streak"}] most played first,
 *  "won":[{"by","n"}],"lost":[{"by","n"}],
 *  "rivals":[{"name","friend","games","wins"}] who won the games you lost, most first}
 */
final class RecordNumbers {
    static final int FORM = 30;
    private RecordNumbers() {}

    static JsonObject of(JsonArray records, long from) {
        List<JsonObject> games = new ArrayList<>();
        int house = 0;
        for (JsonElement e : records) {
            if (!e.isJsonObject()) continue;
            JsonObject r = e.getAsJsonObject();
            if (time(r) < from) continue;
            if (RecordsStore.houseRules(r)) house++; else games.add(r);
        }
        games.sort(Comparator.comparingLong(RecordNumbers::time));
        JsonObject out = new JsonObject();
        out.addProperty("ok", true);
        out.addProperty("ever", records.size());
        int[] all = new int[3];
        double fair = 0;
        Map<String, Deck> decks = new LinkedHashMap<>();
        Map<String, int[]> won = new LinkedHashMap<>(), lost = new LinkedHashMap<>();
        Map<String, JsonObject> rivals = new LinkedHashMap<>();
        List<Long> length = new ArrayList<>(), own = new ArrayList<>();
        long total = 0;
        int run = 0, best = 0, firstGames = 0, firstWins = 0;
        for (JsonObject r : games) {
            int res = result(r);
            all[res]++;
            fair += share(r);
            run = res == 0 ? run + 1 : 0;
            best = Math.max(best, run);
            long ms = number(r, "durationMs");
            if (ms > 0) { length.add(ms); total += ms; }
            if (number(r, "yourTurns") > 0) own.add(number(r, "yourTurns"));
            if (r.has("wentFirst")) {
                boolean f = r.get("wentFirst").getAsBoolean();
                if (f) { firstGames++; if (res == 0) firstWins++; }
            }
            decks.computeIfAbsent(RecordsStore.keyOf(r), Deck::new).add(r, res, ms);
            if (res == 0) won.computeIfAbsent(wonBy(text(r, "how")), k -> new int[1])[0]++;
            if (res == 1) lost.computeIfAbsent(lostBy(text(r, "how")), k -> new int[1])[0]++;
            table(rivals, r, res);
        }
        out.addProperty("games", games.size());
        out.addProperty("wins", all[0]);
        out.addProperty("losses", all[1]);
        out.addProperty("draws", all[2]);
        out.addProperty("houseRules", house);
        if (games.isEmpty()) return out;
        out.addProperty("since", time(games.get(0)));
        out.addProperty("fair", Math.round(100 * fair / games.size()));
        out.add("streak", streak(games));
        out.addProperty("bestStreak", best);
        if (!length.isEmpty()) {
            JsonObject m = new JsonObject();
            m.addProperty("usual", Math.max(1, Math.round(middle(length) / 60000.0)));
            m.addProperty("total", Math.max(1, Math.round(total / 60000.0)));
            out.add("minutes", m);
        }
        if (own.size() * 2 > games.size()) out.addProperty("ownTurns", middle(own));
        JsonObject first = new JsonObject();
        first.addProperty("games", firstGames);
        first.addProperty("wins", firstWins);
        out.add("first", first);
        JsonArray form = new JsonArray();
        for (JsonObject r : games.subList(Math.max(0, games.size() - FORM), games.size())) {
            JsonObject f = new JsonObject();
            f.addProperty("result", NAMES[result(r)]);
            f.addProperty("deck", name(r));
            f.addProperty("at", time(r));
            f.addProperty("how", text(r, "how"));
            form.add(f);
        }
        out.add("form", form);
        JsonArray d = new JsonArray();
        decks.values().stream().sorted(Comparator.comparingInt((Deck x) -> -x.games.size()).thenComparingLong(x -> -x.lastAt)).forEach(x -> d.add(x.json()));
        out.add("decks", d);
        out.add("won", ways(won));
        out.add("lost", ways(lost));
        JsonArray rv = new JsonArray();
        rivals.values().stream().filter(x -> x.get("wins").getAsInt() > 0)
                .sorted(Comparator.comparingInt((JsonObject x) -> -x.get("wins").getAsInt()).thenComparingInt(x -> x.get("games").getAsInt())).limit(8).forEach(rv::add);
        out.add("rivals", rv);
        return out;
    }

    private static final String[] NAMES = {"win", "loss", "draw"};

    private static final class Deck {
        final String key;
        final List<JsonObject> games = new ArrayList<>();
        final List<Long> length = new ArrayList<>();
        final int[] n = new int[3];
        long lastAt;
        JsonObject deck;
        Deck(String key) { this.key = key; }
        void add(JsonObject r, int res, long ms) {
            games.add(r);
            n[res]++;
            if (ms > 0) length.add(ms);
            lastAt = time(r);
            if (r.has("deck") && r.get("deck").isJsonObject()) deck = r.getAsJsonObject("deck");
        }
        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("key", key);
            for (String k : List.of("file", "precon")) if (deck != null && deck.has(k) && !deck.get(k).isJsonNull()) o.add(k, deck.get(k));
            o.addProperty("name", name(games.get(games.size() - 1)));
            o.addProperty("games", games.size());
            o.addProperty("wins", n[0]);
            o.addProperty("losses", n[1]);
            o.addProperty("draws", n[2]);
            if (!length.isEmpty()) o.addProperty("minutes", Math.max(1, Math.round(middle(length) / 60000.0)));
            o.addProperty("lastAt", lastAt);
            o.add("streak", streak(games));
            return o;
        }
    }

    /** The newest result and how many games in a row had it. */
    private static JsonObject streak(List<JsonObject> games) {
        int last = result(games.get(games.size() - 1)), n = 0;
        for (int i = games.size() - 1; i >= 0 && result(games.get(i)) == last; i--) n++;
        JsonObject o = new JsonObject();
        o.addProperty("result", NAMES[last]);
        o.addProperty("n", n);
        return o;
    }

    /** What an even share of this game's win was: 1 of 4 players, 1 of 2 teams. */
    private static double share(JsonObject r) {
        int rivals = size(r, "opponents");
        return size(r, "allies") > 0 ? 0.5 : 1.0 / (Math.max(1, rivals) + 1);
    }

    /** Everybody you sat against, and how many of the games you lost they won. */
    private static void table(Map<String, JsonObject> rivals, JsonObject r, int res) {
        if (size(r, "opponents") == 0) return;
        String winner = res == 1 ? text(r, "winner") : "";
        for (JsonElement e : r.getAsJsonArray("opponents")) {
            if (!e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            String who = text(o, "name");
            if (who.isEmpty()) continue;
            boolean friend = o.has("friend") && o.get("friend").getAsBoolean();
            JsonObject t = rivals.computeIfAbsent((friend ? "+" : "-") + who, k -> {
                JsonObject n = new JsonObject();
                n.addProperty("name", who);
                n.addProperty("friend", friend);
                n.addProperty("games", 0);
                n.addProperty("wins", 0);
                return n;
            });
            t.addProperty("games", t.get("games").getAsInt() + 1);
            if (who.equals(winner)) t.addProperty("wins", t.get("wins").getAsInt() + 1);
        }
    }

    private static JsonArray ways(Map<String, int[]> m) {
        JsonArray a = new JsonArray();
        m.entrySet().stream().sorted(Comparator.comparingInt(e -> -e.getValue()[0])).forEach(e -> {
            JsonObject o = new JsonObject();
            o.addProperty("by", e.getKey());
            o.addProperty("n", e.getValue()[0]);
            a.add(o);
        });
        return a;
    }

    // ValuePack.buildRecord writes "how" as a sentence; these read it back
    private static final Pattern TO = Pattern.compile("(?:lost|Lost) to (.+?)(?: \\(turn \\d+\\))?$");

    static String wonBy(String how) {
        if (how.startsWith("Won with ")) return "A card that wins the game";
        if (how.contains("empty library")) return "Empty library";
        if (how.contains("conceded")) return "They conceded";
        return kind(how);
    }

    static String lostBy(String how) {
        if (how.contains("conceded") || how.startsWith("Conceded")) return "You conceded";
        if (how.contains("empty library")) return "Empty library";
        if (how.endsWith(" won")) return "A card that wins the game";
        return kind(how);
    }

    private static String kind(String how) {
        Matcher m = TO.matcher(how);
        String by = m.find() ? m.group(1) : "";
        if (by.startsWith("noncombat")) return "Other damage or life loss";
        return by.equals("combat damage") || by.equals("commander damage") || by.startsWith("poison") ? (by.startsWith("poison") ? "Poison" : by.substring(0, 1).toUpperCase() + by.substring(1)) : "Something else";
    }

    private static long middle(List<Long> v) {
        long[] a = v.stream().mapToLong(Long::longValue).toArray();
        Arrays.sort(a);
        return a.length % 2 == 1 ? a[a.length / 2] : Math.round((a[a.length / 2 - 1] + a[a.length / 2]) / 2.0);
    }

    private static int result(JsonObject r) {
        String s = text(r, "result");
        return s.equals("win") ? 0 : s.equals("loss") ? 1 : 2;
    }
    private static String name(JsonObject r) {
        String n = r.has("deck") && r.get("deck").isJsonObject() ? text(r.getAsJsonObject("deck"), "name") : "";
        return n.isEmpty() ? "Pasted list" : n;
    }
    private static long time(JsonObject r) { return number(r, "at"); }
    private static int size(JsonObject r, String k) { return r.has(k) && r.get(k).isJsonArray() ? r.getAsJsonArray(k).size() : 0; }
    private static long number(JsonObject r, String k) {
        try { return r.has(k) ? r.get(k).getAsLong() : 0; } catch (RuntimeException e) { return 0; }
    }
    private static String text(JsonObject r, String k) { return r.has(k) && r.get(k).isJsonPrimitive() ? r.get(k).getAsString() : ""; }
}
