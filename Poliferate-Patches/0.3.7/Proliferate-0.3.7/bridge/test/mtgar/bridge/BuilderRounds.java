// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.card.CardRules;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.game.GameType;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * Deck Builder: tests itself, offline, and writes one short SUMMARY.md (details in the files beside it). tools/builder-round.sh runs all of it.
 *   decks <bridge> <price folder or -> <out>   builds and judges: rules (HARD), good sense (SENSE), cards taken out of real precons (HOLD-OUT)
 *   play  <bridge> <price folder or -> <out> <minutes>   AI games against Forge's own automatic deck for the same commander; goes on where it stopped
 *   sum   <bridge> <price folder or -> <out>   writes SUMMARY.md
 * The commanders never change between rounds. Every fourth one (and precon) is kept aside: its numbers stand in their own column.
 */
public final class BuilderRounds {
    private BuilderRounds() {}

    private static BracketAnalyzer.Data data;
    private static Path out;

    // ------------------------------------------------------------------ numbers: measure -> {seen, aside} -> {sum, n}

    private static final Map<String, double[][]> M = new TreeMap<>();
    private static void put(String what, boolean aside, double sum, double n) { double[] x = M.computeIfAbsent(what, k -> new double[2][2])[aside ? 1 : 0]; x[0] += sum; x[1] += n; }
    private static void yes(String what, boolean aside, boolean ok) { put(what, aside, ok ? 1 : 0, 1); }
    private static final Map<String, List<String>> FAULTS = new TreeMap<>();
    private static void fault(String what, String where) { FAULTS.computeIfAbsent(what, k -> new ArrayList<>()).add(where); }
    private static final List<Long> MS = new ArrayList<>();

    private record Who(List<BuilderPool.Card> c, boolean aside, String kind) {
        String name() { return c.size() == 1 ? c.get(0).name : c.get(0).name + " + " + c.get(1).name; }
        int mask() { int m = 0; for (BuilderPool.Card x : c) m |= x.mask; return m; }
    }

    /** 80 commanders: every number of colours, well and little known, partners, very cheap, very expensive, without rules text. */
    private static List<Who> commanders() {
        Random r = new Random(41);
        List<BuilderPool.Card> all = new ArrayList<>();
        for (BuilderPool.Card c : BuilderPool.cards()) if (DeckFormat.Commander.isLegalCommander(c.rules) && !c.rules.canBeBackground()) all.add(c);
        all.sort(java.util.Comparator.comparing(c -> c.name));
        Collections.shuffle(all, r);
        List<Who> l = new ArrayList<>();
        Set<BuilderPool.Card> used = new HashSet<>();
        int[] want = { 6, 18, 20, 12, 4, 6 };
        for (int k = 0; k < 6; k++) for (int half = 0; half < 2; half++) {
            int n = half == 0 ? want[k] / 2 : want[k] - want[k] / 2;
            for (BuilderPool.Card c : all) if (n > 0 && Integer.bitCount(c.mask) == k && (c.rank < 7000) == (half == 0) && used.add(c)) { l.add(new Who(List.of(c), l.size() % 4 == 3, k + " colours")); n--; }
        }
        int n = 3;
        for (BuilderPool.Card c : all) if (n > 0 && c.info.printed() <= 1 && c.rules.getType().isCreature() && used.add(c)) { l.add(new Who(List.of(c), l.size() % 4 == 3, "cheap")); n--; }
        n = 3;
        for (BuilderPool.Card c : all) if (n > 0 && c.info.printed() >= 8 && used.add(c)) { l.add(new Who(List.of(c), l.size() % 4 == 3, "expensive")); n--; }
        n = 3;
        for (BuilderPool.Card c : all) if (n > 0 && c.rules.getOracleText().isBlank() && used.add(c)) { l.add(new Who(List.of(c), l.size() % 4 == 3, "no text")); n--; }
        List<BuilderPool.Card> partner = new ArrayList<>();
        for (BuilderPool.Card c : all) if (c.rules.canBePartnerCommander() && c.hay.matches("(?s).*(?:^|\\n)Partner(?: \\(.*|\\n.*|$)")) partner.add(c);
        for (int i = 0; i + 1 < partner.size() && l.size() < 80; i += 2) if (partner.get(i).rules.canBePartnerCommanders(partner.get(i + 1).rules)) l.add(new Who(List.of(partner.get(i), partner.get(i + 1)), l.size() % 4 == 3, "partners"));
        return l;
    }

    public static void main(String[] a) throws Exception {
        LiveGame.initForge();
        LiveTests.bridge = Path.of(a[1]);
        CurveStats.appDir = LiveTests.bridge.resolve("web").resolve("app");
        if (!a[2].equals("-")) ScryfallBulk.setDir(Path.of(a[2]));
        data = OptimizerTests.data();
        out = Path.of(a[3]);
        Files.createDirectories(out);
        BuilderPool.warm();
        lords();
        switch (a[0]) {
            case "decks" -> decks();
            case "play" -> play(Integer.parseInt(a[4]));
            case "sum" -> sum();
            case "list" -> list(a[4], a.length > 5 ? Integer.parseInt(a[5]) : 3);
            case "hold" -> { File[] pre = new File(LiveGame.PRECONS).listFiles((d, f) -> f.endsWith(".dck")); Arrays.sort(pre); holdout(pre); for (String k : M.keySet()) System.out.println(k + " " + pct(M.get(k)[0][0], M.get(k)[0][1])); }
            default -> throw new IllegalArgumentException(a[0]);
        }
        System.exit(0);
    }

    /** A text file with a commander on each line ("#" = skip, anything after " | " is ignored): its style, the runners-up, the deck with reasons. */
    private static void list(String file, int bracket) throws Exception {
        for (String l : Files.readAllLines(Path.of(file))) {
            String n = l.replaceFirst(" \\|.*", "").replaceFirst("^[-*\\d. ]+", "").trim();
            if (n.isEmpty() || l.startsWith("#") || n.equalsIgnoreCase("Commander")) continue;
            JsonObject q = new JsonObject();
            q.add("commanders", arr(List.of(n.split(" \\+ "))));
            q.addProperty("bracket", bracket);
            JsonObject o = BuilderApi.call("build", q, data);
            if (!o.get("ok").getAsBoolean()) { System.out.println("=== " + n + "\n  " + o.get("error").getAsString() + "\n"); continue; }
            List<BuilderPool.Card> c = new ArrayList<>();
            for (JsonElement e : o.getAsJsonArray("commanders")) c.add(BuilderPool.find(e.getAsJsonObject().get("name").getAsString()));
            StringBuilder next = new StringBuilder();
            for (DeckBuilder.Suits s : DeckBuilder.suits(c, BuilderPool.wants(DeckBuilder.rules(c)))) if (next.length() < 60) next.append(s.style().label()).append(String.format(" %.2f, ", s.fit()));
            JsonObject st = o.getAsJsonObject("style");
            System.out.println("=== " + n + "\nSTYLE: " + st.get("label").getAsString() + (st.has("why") ? " (" + st.get("why").getAsString() + ")" : "") + "\nALSO CONSIDERED: " + next + "\nCOMMANDER: " + o.getAsJsonArray("commanders").get(0).getAsJsonObject().get("why").getAsString() + "\nHOW IT WINS: " + o.getAsJsonObject("plan").get("wins").getAsString());
            String pile = "";
            for (JsonElement e : o.getAsJsonArray("cards")) {
                JsonObject x = e.getAsJsonObject();
                if (!x.get("pile").getAsString().equals(pile)) System.out.println(" " + (pile = x.get("pile").getAsString()).toUpperCase());
                System.out.println("   " + (x.get("count").getAsInt() > 1 ? x.get("count") + " " : "") + x.get("name").getAsString() + (pile.equals("lands") ? "" : " - " + x.get("why").getAsString()));
            }
            System.out.println();
        }
    }

    // ------------------------------------------------------------------ building

    private static JsonObject wish(Who w) { JsonObject q = new JsonObject(); JsonArray a = new JsonArray(); for (BuilderPool.Card c : w.c) a.add(c.name); q.add("commanders", a); return q; }
    private static JsonArray arr(Collection<String> l) { JsonArray a = new JsonArray(); l.forEach(a::add); return a; }

    private static JsonObject ask(String route, JsonObject q, String where) {
        long t = System.nanoTime();
        JsonObject o;
        try { o = BuilderApi.call(route, q, data); }
        catch (RuntimeException e) { fault("crash", where + ": " + e); e.printStackTrace(); return null; }
        long ms = (System.nanoTime() - t) / 1_000_000;
        MS.add(ms);
        if (ms > 5000) fault("slower than 5 seconds", where + " " + ms + " ms");
        return o;
    }

    private static final Set<String> CANT = new LinkedHashSet<>();
    private static final Map<String, Integer> CAN = new HashMap<>(), HAS = new HashMap<>();
    private static final List<JsonObject> ROWS = new ArrayList<>();

    private static void decks() throws Exception {
        Random r = new Random(7);
        List<Who> who = commanders();
        File[] pre = new File(LiveGame.PRECONS).listFiles((d, f) -> f.endsWith(".dck"));
        Arrays.sort(pre);
        try (PrintWriter w = new PrintWriter(out.resolve("decks.txt").toFile(), "UTF-8")) {
            for (Who x : who) for (String level : List.of("new", "regular", "veteran")) {
                JsonObject q = wish(x);
                switch (level) {
                    case "new" -> { q.addProperty("bracket", 2); q.addProperty("budget", 50); }
                    case "regular" -> { q.addProperty("bracket", 3); q.addProperty("budget", 100); q.add("owned", collection(pre, 1000, r)); }
                    default -> {
                        q.addProperty("bracket", 4);
                        List<DeckBuilder.Suits> s = DeckBuilder.suits(x.c, BuilderPool.wants(DeckBuilder.rules(x.c)));
                        q.addProperty("style", s.get(Math.min(s.size() - 1, 1)).style().id());
                        JsonObject slots = new JsonObject();
                        slots.addProperty("lands", 34); slots.addProperty("ramp", 12); slots.addProperty("draw", 11);
                        q.add("slots", slots);
                        q.add("never", arr(List.of("Sol Ring", "Arcane Signet")));
                        q.add("keep", arr(pets(x.mask(), 5, r)));
                    }
                }
                JsonObject o = ask("build", q, x.name() + " " + level);
                if (o == null) continue;
                if (!o.get("ok").getAsBoolean()) { CANT.add(level + " " + x.name() + ": " + o.get("error").getAsString()); yes("a deck comes out", x.aside, false); continue; }
                yes("a deck comes out", x.aside, true);
                judge(o, q, x, level, w);
                if (level.equals("regular")) { overfull(o, q, x, r); mind(o, q, x, r); }
            }
            // 30 collections, only my cards
            int[] size = { 150, 300, 500, 1000, 5000 };
            for (int i = 0; i < 30; i++) {
                JsonObject q = new JsonObject();
                q.add("owned", collection(pre, size[i % 5], r));
                q.addProperty("budget", 0);
                JsonObject s = ask("suggest", q, "suggest from " + size[i % 5]);
                if (s == null) continue;
                yes("only my cards: a deck comes out", i % 4 == 3, s.has("commanders"));
                if (!s.has("commanders")) { CANT.add("only my " + size[i % 5] + " cards: " + s.get("error").getAsString()); continue; }
                Who x = new Who(List.of(BuilderPool.find(s.getAsJsonArray("commanders").get(0).getAsJsonObject().get("name").getAsString())), i % 4 == 3, "own cards");
                q.add("commanders", arr(List.of(x.name())));
                JsonObject o = ask("build", q, "only my " + size[i % 5] + " cards, " + x.name());
                if (o != null && o.get("ok").getAsBoolean()) judge(o, q, x, "own", w); else if (o != null) CANT.add("only my " + size[i % 5] + " cards: " + o.get("error").getAsString());
            }
        }
        holdout(pre);
        // the same cards everywhere?
        int often = 0;
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Integer> e : new TreeMap<>(HAS).entrySet()) if (CAN.getOrDefault(e.getKey(), 0) >= 25 && e.getValue() > 0.5 * CAN.get(e.getKey())) { often++; b.append(e.getKey()).append(' ').append(100 * e.getValue() / CAN.get(e.getKey())).append("%, "); }
        JsonObject o = new JsonObject(), m = new JsonObject(), f = new JsonObject();
        for (Map.Entry<String, double[][]> e : M.entrySet()) { JsonArray x = new JsonArray(); for (double[] d : e.getValue()) { x.add(d[0]); x.add(d[1]); } m.add(e.getKey(), x); }
        o.add("measures", m);
        for (Map.Entry<String, List<String>> e : FAULTS.entrySet()) f.add(e.getKey(), arr(e.getValue()));
        o.add("faults", f);
        o.add("cant", arr(CANT));
        o.addProperty("staples", often + ": " + b);
        MS.sort(null);
        o.addProperty("ms", "median " + MS.get(MS.size() / 2) + ", 95% " + MS.get((int) (0.95 * (MS.size() - 1))) + ", worst " + MS.get(MS.size() - 1) + " (" + MS.size() + " calls)");
        ROWS.sort(java.util.Comparator.comparingInt(x -> -x.get("bad").getAsInt()));
        JsonArray rows = new JsonArray();
        ROWS.forEach(rows::add);
        o.add("rows", rows);
        Files.writeString(out.resolve("decks.json"), o.toString());
        sum();
    }

    /** Some precons bought over the years plus loose cards (common ones more often). */
    private static JsonObject collection(File[] pre, int want, Random r) {
        JsonObject o = new JsonObject();
        for (int p = 0; p < Math.max(1, want / 300) && o.size() < want; p++)
            for (Map.Entry<PaperCard, Integer> e : forge.deck.io.DeckSerializer.fromFile(pre[r.nextInt(pre.length)]).getAllCardsInASinglePool(true, false)) o.addProperty(e.getKey().getName(), 1);
        List<BuilderPool.Card> all = BuilderPool.cards();
        while (o.size() < want) { BuilderPool.Card c = all.get(r.nextInt(all.size())); if (r.nextDouble() < 0.08 + c.pop) o.addProperty(c.name, 1 + r.nextInt(3)); }
        return o;
    }

    /** Cards somebody simply likes: known ones in these colours, for no reason the builder could know. */
    private static List<String> pets(int mask, int n, Random r) {
        List<BuilderPool.Card> all = BuilderPool.cards();
        List<String> l = new ArrayList<>();
        while (l.size() < n) {
            BuilderPool.Card c = all.get(r.nextInt(all.size()));
            if (!c.land() && (c.mask & ~mask) == 0 && c.rank < 9000 && c.pile().equals("plan") && !data.isFastMana(c.name) && !DeckBuilder.named(data.gameChangers, c.name) && !DeckBuilder.named(data.massLandDenial, c.name) && !BracketAnalyzer.isExtraTurn(c.hay) && !l.contains(c.name)) l.add(c.name);
        }
        return l;
    }

    private static List<String> names(JsonObject o) { List<String> l = new ArrayList<>(); for (JsonElement e : o.getAsJsonArray("cards")) l.add(e.getAsJsonObject().get("name").getAsString()); return l; }

    // ------------------------------------------------------------------ HARD and SENSE

    private static void judge(JsonObject o, JsonObject q, Who x, String level, PrintWriter w) {
        String at = x.name() + " (" + level + ")";
        JsonObject paste = new JsonObject();
        paste.add("text", o.get("text"));
        DeckImport.Result back = TesterServer.parsePasted(paste, true);
        if (back.deck() == null) { fault("the list can't be read back", at); return; }
        Deck d = back.deck();
        String says = DeckFormat.Commander.getDeckConformanceProblem(d);
        if (says != null) fault("not legal", at + ": " + says);
        Set<String> banned = new HashSet<>(FModel.getFormats().get("Commander").getBannedCardNames()), never = new HashSet<>();
        if (q.has("never")) for (JsonElement e : q.getAsJsonArray("never")) never.add(e.getAsString());
        int n = d.get(DeckSection.Commander).countAll() + d.getMain().countAll(), mask = x.mask();
        if (n != 100) fault("not 100 cards", at + ": " + n);
        List<BuilderPool.Card> spells = new ArrayList<>(), lands = new ArrayList<>();
        double cost = 0;
        for (Map.Entry<PaperCard, Integer> e : d.getMain()) {
            CardRules c = e.getKey().getRules();
            String name = e.getKey().getName();
            if ((c.getColorIdentity().getColor() & 31 & ~mask) != 0) fault("wrong colour", at + ": " + name);
            if (banned.contains(name)) fault("banned", at + ": " + name);
            if (!c.getType().isBasicLand() && e.getValue() > 1) fault("two copies", at + ": " + name);
            if (never.contains(name)) fault("a refused card is in", at + ": " + name);
            boolean own = q.has("owned") && q.getAsJsonObject("owned").has(name);
            if (q.has("budget") && !own && !c.getType().isBasicLand()) { OptimizerPrices.Quote p = OptimizerPrices.quote(name); cost += p == null || p.usd() == null ? 0 : p.usd(); }
            if (level.equals("own") && !own && !c.getType().isBasicLand()) fault("not owned", at + ": " + name);
            BuilderPool.Card b = BuilderPool.find(name);
            for (int i = 0; i < e.getValue(); i++) (b.land() ? lands : spells).add(b);
        }
        // (the commander's own price counts too, but it was the player's choice)
        if (q.has("budget") && cost > q.get("budget").getAsDouble() + 0.01) fault("over the budget", at + ": " + cost);
        if (q.has("keep")) for (JsonElement e : q.getAsJsonArray("keep")) if (!names(o).contains(e.getAsString())) fault("a kept card is missing", at + ": " + e);
        List<BracketAnalyzer.Card> bc = new ArrayList<>();
        for (BuilderPool.Card c : x.c) bc.add(new BracketAnalyzer.Card(c.name, 1, Optimizer.oracle(c.rules), true, false));
        for (BuilderPool.Card c : spells) bc.add(new BracketAnalyzer.Card(c.name, 1, Optimizer.oracle(c.rules), false, false));
        for (BuilderPool.Card c : new HashSet<>(lands)) bc.add(new BracketAnalyzer.Card(c.name, 1, Optimizer.oracle(c.rules), false, true));
        int asked = q.has("bracket") ? q.get("bracket").getAsInt() : 2, is = BracketAnalyzer.analyze(bc, data).get("bracket").getAsInt();
        if (is > asked) fault("above the bracket", at);
        // replacements: never something that is in, refused, or named twice
        Set<String> in = new HashSet<>(names(o));
        for (JsonElement e : o.getAsJsonArray("cards")) {
            Set<String> two = new HashSet<>();
            for (JsonElement i : e.getAsJsonObject().getAsJsonArray("instead")) {
                String s = i.getAsJsonObject().get("name").getAsString();
                if (!two.add(s) || in.contains(s) || never.contains(s)) fault("a replacement is in the deck, refused or named twice", at + ": " + s);
            }
            if (!e.getAsJsonObject().get("why").getAsString().endsWith(".")) fault("no reason", at);
        }

        // SENSE
        List<String> weak = new ArrayList<>();
        Map<String, Integer> piles = new HashMap<>();
        for (BuilderPool.Card c : spells) piles.merge(c.pile(), 1, Integer::sum);
        double sum = 0;
        int early = 0, late = 0;
        for (BuilderPool.Card c : spells) { sum += c.info.printed(); if (c.cost() <= 2) early++; if (c.info.printed() >= 5) late++; }
        double avg = sum / spells.size();
        int answers = piles.getOrDefault("removal", 0) + piles.getOrDefault("wipes", 0);
        sense("lands 33-40 (Bracket 4: 30-40)", x, lands.size() >= (asked >= 4 ? 30 : 33) && lands.size() <= 40, weak, lands.size() + " lands");
        sense("8 or more ramp", x, piles.getOrDefault("ramp", 0) >= 8, weak, piles.get("ramp") + " ramp");
        sense("8 or more card draw", x, piles.getOrDefault("draw", 0) >= 8, weak, piles.get("draw") + " draw");
        sense("7 or more answers", x, answers >= 7, weak, answers + " answers");
        sense("a board wipe", x, piles.getOrDefault("wipes", 0) >= 1, weak, "no wipe");
        sense("curve (average 2.0-3.9, 10 cheap, 4 big)", x, avg >= 2.0 && avg <= 3.9 && early >= 10 && late >= 4, weak, String.format("average %.2f, %d cheap, %d big", avg, early, late));
        double[] pips = new double[5], src = new double[5];
        for (BuilderPool.Card c : spells) for (int i = 0; i < 5; i++) pips[i] += c.pips[i];
        for (BuilderPool.Card c : lands) { int m = OptimizerPlan.makes(c.rules, mask); for (int i = 0; i < 5; i++) if ((m & 1 << i) != 0) src[i]++; }
        int slow = 0, col = 0;
        for (BuilderPool.Card c : spells) for (int i = 0; i < 5; i++) if (c.pips[i] > 0) { col++; if (src[i] + 2 < LandBuilder.pass(c.pips[i], Math.max(1, Math.min(c.info.printed(), Math.max(1, c.cost()))))) slow++; }
        put("coloured costs the lands alone can pay in time", x.aside, col - slow, col);
        if (slow > 4) weak.add(slow + " cards the lands can't pay in time");
        List<String> dead = dead(x, spells, lands);
        put("cards per deck that do nothing there", x.aside, dead.size(), 1);
        if (!dead.isEmpty()) weak.add("does nothing there: " + String.join(", ", dead));
        // works with the commander: its own text, the style, its type, or decks of this commander that people play
        List<String> cmd = new ArrayList<>();
        for (BuilderPool.Card c : x.c) cmd.add(c.name);
        BuilderPool.Wants wants = BuilderPool.wants(DeckBuilder.rules(x.c));
        OptimizerStyles.Style st = BuilderStyles.byId(o.getAsJsonObject("style").get("id").getAsString());
        String tribe = o.getAsJsonObject("style").has("tribe") ? o.getAsJsonObject("style").get("tribe").getAsString() : null;
        java.util.BitSet on = BuilderPool.onPlan(st, tribe, OptimizerStyles.comboPieces(data));
        int works = 0, rest = 0;
        for (BuilderPool.Card c : spells) {
            if (!c.pile().equals("plan") && !c.pile().equals("win") && !c.pile().equals("draw")) continue;
            rest++;
            boolean ok = on.get(c.id) || OptimizerPool.with(cmd, c.name) >= 0.12;
            for (BuilderPool.Feature f : wants.features) ok |= f.hits().get(c.id);
            for (String t : wants.tribes) ok |= BuilderPool.tribe(t).get(c.id);
            if (ok) works++;
        }
        if (!st.id().equals(OptimizerStyles.GOOD)) put("cards beside ramp, answers and lands that work with the commander or style", x.aside, works, rest);
        if (works < 0.7 * rest && !st.id().equals(OptimizerStyles.GOOD)) weak.add("only " + works + " of " + rest + " cards work with it");
        int lie = 0, vague = 0, total = 0;
        for (JsonElement e : o.getAsJsonArray("cards")) {
            JsonObject c = e.getAsJsonObject();
            if (c.get("pile").getAsString().equals("lands")) continue;
            total++;
            String why = c.get("why").getAsString();
            if (why.startsWith("Supports the plan")) vague++;
            String no = untrue(BuilderPool.find(c.get("name").getAsString()), why, in);
            if (no != null) { lie++; fault("~ reason not backed by the card's text (" + no + ")", c.get("name").getAsString() + ": " + why); }
        }
        put("reasons backed by the card's own text", x.aside, total - lie, total);
        put("reasons that say something (not \"supports the plan\")", x.aside, total - vague, total);
        if (!level.equals("own")) for (BuilderPool.Card c : BuilderPool.cards()) if (!c.land() && c.rank < 1500 && (c.mask & ~mask) == 0 && !never.contains(c.name)) { CAN.merge(c.name, 1, Integer::sum); if (in.contains(c.name)) HAS.merge(c.name, 1, Integer::sum); }
        JsonObject row = new JsonObject();
        row.addProperty("deck", at + ", " + o.getAsJsonObject("style").get("label").getAsString() + ", " + x.kind);
        row.addProperty("aside", x.aside);
        row.addProperty("bad", 3 * weak.size() + 2 * dead.size());
        row.add("weak", arr(weak));
        ROWS.add(row);
        w.println("=== " + at + " | " + o.getAsJsonObject("style").get("label").getAsString() + " | Bracket " + is + " of " + asked + " | average " + String.format("%.2f", avg) + " | " + o.getAsJsonObject("money").get("text").getAsString() + (weak.isEmpty() ? "" : " | WEAK " + weak) + (x.aside ? " | ASIDE" : ""));
        String pile = "";
        for (JsonElement e : o.getAsJsonArray("cards")) {
            JsonObject c = e.getAsJsonObject();
            if (!c.get("pile").getAsString().equals(pile)) w.print("\n  " + (pile = c.get("pile").getAsString()) + ": ");
            w.print((c.get("count").getAsInt() > 1 ? c.get("count") + " " : "") + c.get("name").getAsString() + "; ");
        }
        w.println("\n");
    }

    private static void sense(String what, Who x, boolean ok, List<String> weak, String is) { yes(what, x.aside, ok); if (!ok) weak.add(is); }

    /** Cards that ask for something the deck hardly has. {what the text says, what counts as having it, how many it takes} */
    private record Asks(String id, Pattern says, java.util.function.Predicate<BuilderPool.Card> has, int least) {}
    private static Pattern p(String s) { return Pattern.compile(s, Pattern.CASE_INSENSITIVE); }
    private static boolean type(BuilderPool.Card c, String t) { return c.rules.getType().toString().contains(t); }
    private static final List<Asks> ASKS = List.of(
            new Asks("Equipment", p("(?:for each|number of|whenever an?) equipment|whenever [^.]*equipped creature you control|equipment you control|equip abilities|attach (?:target|an?) equipment|equipment (?:spells|card)"), c -> type(c, "Equipment"), 4),
            new Asks("Auras", p("aura spells|auras? you control|for each aura|aura card"), c -> type(c, "Aura"), 4),
            new Asks("artifacts", p("affinity for artifacts|metalcraft|artifacts you control|artifact spells? you cast|cast an artifact spell|for each artifact you|(?:an|another) artifact you control enters|improvise"), c -> type(c, "Artifact") || c.hay.matches("(?s).*(?:Treasure|Clue|Food|Thopter|artifact creature) .*token.*"), 9),
            new Asks("enchantments", p("constellation|enchantments you control|enchantment spells? you cast|cast an enchantment spell|for each enchantment you|enchantment you control enters"), c -> type(c, "Enchantment"), 8),
            new Asks("instants and sorceries", p("whenever you cast (?:or copy )?an instant or sorcery|magecraft|instant and sorcery (?:spells|cards) (?:you|in)|instant or sorcery spells? you cast"), c -> type(c, "Instant") || type(c, "Sorcery"), 12),
            new Asks("Vehicles", p("vehicles? you control|vehicle spell|crews? vehicles"), c -> type(c, "Vehicle"), 3),
            new Asks("planeswalkers", p("(?<!or )(?<!and )planeswalkers? you control (?:have|get|enter)|planeswalker spell"), c -> type(c, "Planeswalker"), 3),
            new Asks("tokens", p("if (?:one or more|an effect would create)[^.]*tokens? would be created|creature tokens you control (?:get|have)|tokens you control (?:get|have)|would create one or more tokens|populate"), c -> c.hay.matches("(?is).*create.{0,80}token.*"), 7),
            new Asks("+1/+1 counters", p("if one or more \\+1/\\+1 counters would be put|creatures? you control with (?:a )?\\+1/\\+1 counters?|\\bproliferate\\b"), c -> c.hay.matches("(?is).*(?:counters? on|proliferate|enters with|loyalty).*") || type(c, "Planeswalker"), 7),
            new Asks("creatures", p("whenever (?:a|another) (?:nontoken )?creature you control (?:enters|dies)|creatures you control get \\+|for each creature you control"), c -> type(c, "Creature") || c.hay.matches("(?is).*create.{0,80}creature token.*"), 14),
            new Asks("big creatures in the graveyard", p("return target creature card from your graveyard to the battlefield"), c -> type(c, "Creature"), 12),
            new Asks("Shrines", p("shrines? you control"), c -> type(c, "Shrine"), 3));

    private static List<String> dead(Who x, List<BuilderPool.Card> spells, List<BuilderPool.Card> lands) {
        List<BuilderPool.Card> all = new ArrayList<>(x.c);
        all.addAll(spells); all.addAll(lands);
        List<String> l = new ArrayList<>();
        for (BuilderPool.Card c : spells) {
            if (c.info.role().equals(RealCurve.LAND)) continue;
            boolean either = ASKS.get(0).says.matcher(c.hay).find() && c.hay.contains("Aura");   // "Aura or Equipment": one of them is enough
            for (Asks a : ASKS) if (a.says.matcher(c.hay).find()) {
                int n = 0;
                if (either && (a.id.equals("Equipment") || a.id.equals("Auras"))) { for (BuilderPool.Card y : all) if (y != c && (type(y, "Aura") || type(y, "Equipment"))) n++; if (n >= a.least) continue; n = 0; }
                for (BuilderPool.Card y : all) if (y != c && a.has.test(y)) n++;
                if (n < a.least) { l.add(c.name + " (" + a.id + ": " + n + ")"); break; }
            }
            // a creature type it helps, with hardly any of them here
            for (String t : LORDS.getOrDefault(c, Set.of())) { int n = 0; for (BuilderPool.Card y : all) if (y != c && BuilderPool.tribe(t).get(y.id)) n++; if (n < 5) { l.add(c.name + " (" + t + ": " + n + ")"); break; } }
        }
        return l;
    }

    /** Card -> the creature types its text rewards ("Other Goblins you control", "Elf spells", "for each Zombie"). */
    private static final Map<BuilderPool.Card, Set<String>> LORDS = new HashMap<>();
    private static void lords() {
        // only what a card says about creatures of a type you control or cast; making tokens of that type is no demand
        Pattern say = Pattern.compile("(?:[Oo]ther |[Ee]ach (?:other )?|for each (?:other )?|[Ww]henever (?:a|an|another) |[Tt]arget |[Ss]acrifice (?:a|an) |number of )?\\b([A-Z][a-z]+?)(?:s|es|ves)?(?: creatures?)?(?: you control| spells? you cast| spells cost| cards? from your)");
        Set<String> types = new HashSet<>();
        for (BuilderPool.Card c : BuilderPool.cards()) types.addAll(c.rules.getType().getCreatureTypes());
        for (BuilderPool.Card c : BuilderPool.cards()) {
            java.util.regex.Matcher m = say.matcher(c.hay);
            while (m.find()) { String t = m.group(1); if (t.endsWith("l") && types.contains(t + "f")) t = t + "f"; if (types.contains(t) && !c.hay.matches("(?s).*[Cc]reate[^.]*" + t + ".*")) LORDS.computeIfAbsent(c, k -> new LinkedHashSet<>()).add(t); }
        }
    }

    private static final String[][] CLAIMS = {
            { "\\bDraws|Refills your hand|draw with", "Clue|investigate|draw|into your hand|exile the top|exile cards? from the top|play .* top" }, { "Treasure", "Treasure" }, { "Clues", "Clue|investigate" }, { "\\+1/\\+1 counters", "\\+1/\\+1 counter|counters?" },
            { "^Finds (?:a|several) land", "land|Plains|Forest|Island" }, { "Stops a spell", "counter" }, { "graveyard", "graveyard|mill|encore|surveil|discard" }, { "Gains you life", "gain|lifelink" }, { "through the air|flyer", "flying" },
            { "Lets you sacrifice", "sacrifice" }, { "Attacks right away", "haste" }, { "^Equipment", "equip" }, { "^Untaps", "untap" }, { "Taps for mana", "\\{T\\}[^\\n]*add" }, { "extra turn", "extra turn" }, { "attack twice", "additional combat|double strike" }, { "extra lands", "land" } };

    private static String untrue(BuilderPool.Card c, String why, Set<String> in) {
        String first = why.replaceFirst("[.;].*", "");
        for (String[] x : CLAIMS) if (!first.contains("next draws") && p(x[0]).matcher(first).find() && !p(x[1]).matcher(c.hay).find()) return x[0];
        java.util.regex.Matcher m = Pattern.compile("Together with (.+?) it wins").matcher(why);
        if (m.find() && !in.contains(m.group(1))) return "partner card missing";
        return null;
    }

    // ------------------------------------------------------------------ half-finished, overfull, changing one's mind

    /** 15 cards for no plan at all go into the deck: does the app find those again, or does it cut the good ones? */
    private static void overfull(JsonObject o, JsonObject q, Who x, Random r) {
        JsonObject t = q.deepCopy(), deck = new JsonObject();
        for (JsonElement e : o.getAsJsonArray("cards")) deck.add(e.getAsJsonObject().get("name").getAsString(), e.getAsJsonObject().get("count"));
        List<String> odd = new ArrayList<>();
        for (String s : pets(x.mask(), 30, r)) if (!deck.has(s) && !x.name().equals(s) && odd.size() < 15) { odd.add(s); deck.addProperty(s, 1); }
        t.add("deck", deck);
        JsonObject a = ask("trim", t, x.name() + " overfull");
        if (a == null || !a.get("ok").getAsBoolean()) { fault("overfull deck not trimmed", x.name() + ": " + a); return; }
        int n = 0, right = 0;
        for (JsonElement e : a.getAsJsonArray("cut")) { n += e.getAsJsonObject().get("count").getAsInt(); if (odd.contains(e.getAsJsonObject().get("name").getAsString())) right++; }
        if (a.get("total").getAsInt() != 100 || n != odd.size()) fault("overfull deck: not 100 after the cuts", x.name() + ": " + a.get("total") + ", " + n + " cut");
        put("overfull deck: random extras among the cuts", x.aside, right, odd.size());
    }

    /** Six cards out, three others in, then build again: the rest has to stay, and new suggestions must respect both. */
    private static void mind(JsonObject o, JsonObject q, Who x, Random r) {
        List<String> keep = new ArrayList<>(), gone = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("cards")) if (!e.getAsJsonObject().get("pile").getAsString().equals("lands")) keep.add(e.getAsJsonObject().get("name").getAsString());
        for (int i = 0; i < 6; i++) gone.add(keep.remove(r.nextInt(keep.size())));
        List<String> add = pets(x.mask(), 9, r);
        add.removeIf(s -> x.c.stream().anyMatch(c -> c.name.equals(s)) || keep.contains(s) || gone.contains(s) || OptimizerPrices.quote(s) == null || OptimizerPrices.quote(s).usd() == null || OptimizerPrices.quote(s).usd() > 2);
        while (add.size() > 3) add.remove(3);
        keep.addAll(add);
        JsonObject t = q.deepCopy();
        t.remove("budget");
        t.add("keep", arr(keep)); t.add("never", arr(gone));
        JsonObject a = ask("build", t, x.name() + " changed");
        if (a == null) return;
        if (!a.get("ok").getAsBoolean()) { fault("no deck after a change of mind", x.name() + ": " + a.get("error")); return; }
        List<String> now = names(a);
        if (a.get("total").getAsInt() != 100 || keep.stream().anyMatch(k -> !now.contains(k) && !a.get("changed").toString().contains(k)) || now.stream().anyMatch(gone::contains)) fault("a change of mind was not respected", x.name() + ": " + a.get("total") + " cards, not in: " + keep.stream().filter(k -> !now.contains(k)).toList() + ", back: " + now.stream().filter(gone::contains).toList() + " " + a.get("changed"));
        JsonObject deck = new JsonObject();
        for (JsonElement e : a.getAsJsonArray("cards")) deck.add(e.getAsJsonObject().get("name").getAsString(), e.getAsJsonObject().get("count"));
        t.add("deck", deck);
        String old = now.get(r.nextInt(now.size() / 2));
        t.addProperty("out", old);
        JsonObject s = ask("swap", t, x.name() + " swap");
        if (s == null || !s.has("instead")) { fault("no replacement", x.name()); return; }
        for (JsonElement e : s.getAsJsonArray("instead")) { String c = e.getAsJsonObject().get("name").getAsString(); if (now.contains(c) || gone.contains(c)) fault("a swap offers a card that is in or refused", x.name() + ": " + c); }
        put("three replacements offered", x.aside, s.getAsJsonArray("instead").size() == 3 ? 1 : 0, 1);
    }

    // ------------------------------------------------------------------ HOLD-OUT

    /** 20 cards taken out of a real precon; the app fills the deck up again. Beside it: just the most played cards of these colours. */
    private static void holdout(File[] pre) throws Exception {
        try (PrintWriter w = new PrintWriter(out.resolve("holdout.txt").toFile(), "UTF-8")) {
            int i = 0;
            for (File f : pre) {
                boolean aside = i++ % 4 == 3;
                Deck d = forge.deck.io.DeckSerializer.fromFile(f);
                if (d == null || d.get(DeckSection.Commander) == null || d.get(DeckSection.Commander).isEmpty()) continue;
                List<BuilderPool.Card> cmd = new ArrayList<>(), spells = new ArrayList<>();
                boolean known = true;
                int lands = 0;
                for (PaperCard c : d.get(DeckSection.Commander).toFlatList()) { BuilderPool.Card b = BuilderPool.find(c.getName()); known &= b != null; cmd.add(b); }
                for (PaperCard c : d.getMain().toFlatList()) { BuilderPool.Card b = BuilderPool.find(c.getName()); if (b == null) continue; if (b.land()) lands++; else spells.add(b); }
                if (!known || spells.size() < 45) continue;
                Who x = new Who(cmd, aside, "precon");
                spells.sort(java.util.Comparator.comparing(c -> c.name));
                Collections.shuffle(spells, new Random(f.getName().hashCode()));
                List<BuilderPool.Card> goneC = new ArrayList<>(spells.subList(0, 20));
                List<String> gone = new ArrayList<>(), keep = new ArrayList<>();
                for (BuilderPool.Card c : goneC) gone.add(c.name);
                for (BuilderPool.Card c : spells.subList(20, spells.size())) keep.add(c.name);
                JsonObject q = wish(x), slots = new JsonObject();
                q.add("keep", arr(keep));
                slots.addProperty("lands", 100 - cmd.size() - spells.size());
                q.add("slots", slots);
                q.addProperty("bracket", 4);     // some precons hold a two-card combo or a Game Changer
                JsonObject o = ask("build", q, "half-finished " + f.getName());
                if (o == null) continue;
                if (!o.get("ok").getAsBoolean()) { fault("half-finished deck not finished", f.getName() + ": " + o.get("error").getAsString()); continue; }
                if (o.get("total").getAsInt() != 100 || !names(o).containsAll(keep)) fault("half-finished deck: not 100 or a card lost", f.getName());
                List<BuilderPool.Card> got = new ArrayList<>(), pop = new ArrayList<>();
                for (JsonElement e : o.getAsJsonArray("cards")) { BuilderPool.Card c = BuilderPool.find(e.getAsJsonObject().get("name").getAsString()); if (!c.land() && !keep.contains(c.name)) got.add(c); }
                List<BuilderPool.Card> all = new ArrayList<>(BuilderPool.cards());
                all.removeIf(c -> c.land() || (c.mask & ~x.mask()) != 0 || keep.contains(c.name) || cmd.contains(c));
                all.sort(java.util.Comparator.comparingInt((BuilderPool.Card c) -> c.rank <= 0 ? 99999 : c.rank));
                pop.addAll(all.subList(0, 20));
                put("hold-out: the very same card put back", aside, same(got, gone), 20);
                put("hold-out: a card for the same job", aside, jobs(got, goneC), 20);
                put("hold-out, only the most played cards: the very same card", aside, same(pop, gone), 20);
                put("hold-out, only the most played cards: same job", aside, jobs(pop, goneC), 20);
                w.println(f.getName() + (aside ? " ASIDE" : "") + " same " + same(got, gone) + " job " + jobs(got, goneC) + "\n  out: " + gone + "\n  in:  " + got.stream().map(c -> c.name).toList());
            }
        }
    }
    private static int same(List<BuilderPool.Card> l, List<String> gone) { int n = 0; for (BuilderPool.Card c : l) if (gone.contains(c.name)) n++; return n; }
    private static int jobs(List<BuilderPool.Card> l, List<BuilderPool.Card> gone) {
        Map<String, Integer> m = new HashMap<>();
        for (BuilderPool.Card c : gone) m.merge(job(c), 1, Integer::sum);
        int n = 0;
        for (BuilderPool.Card c : l) if (m.merge(job(c), -1, Integer::sum) >= 0) n++;
        return n;
    }
    private static String job(BuilderPool.Card c) { return c.pile().equals("win") ? "plan" : c.pile(); }

    // ------------------------------------------------------------------ PLAY

    /** Ten tables of two commanders; at each the built decks of both meet Forge's automatic decks of both, in all four seat orders. */
    private static void play(int minutes) throws Exception {
        long end = System.currentTimeMillis() + minutes * 60_000L;
        Path file = out.resolve("games.jsonl");
        Set<String> done = new HashSet<>();
        if (Files.exists(file)) for (String s : Files.readAllLines(file)) { JsonObject o = JsonParser.parseString(s).getAsJsonObject(); done.add(o.get("table").getAsInt() + "/" + o.get("order").getAsInt()); }
        List<Who> who = new ArrayList<>();
        for (Who x : commanders()) if (x.c.size() == 1 && !x.kind.equals("no text") && x.c.get(0).rules.getType().isCreature() && OptimizerPool.known(List.of(x.c.get(0).name)) && who.size() < 60) who.add(x);
        List<Who> twenty = new ArrayList<>();
        for (int i = 0; i < 20; i++) twenty.add(who.get(i * who.size() / 20));
        for (int order = 0; order < 4; order++) for (int t = 0; t < 10; t++) {
            if (done.contains(t + "/" + order)) continue;
            if (System.currentTimeMillis() > end - 150_000) { System.out.println("MORE"); return; }
            Who x = twenty.get(t), y = twenty.get(t + 10);
            Deck[] d = { built(x), forge(y), forge(x), built(y) };
            List<LiveGame.Seat> seats = new ArrayList<>();
            for (int i = 0; i < 4; i++) { int k = (i + order) % 4; seats.add(LiveGame.Seat.ai((k == 0 || k == 3 ? "built " : "forge ") + (k == 0 || k == 2 ? "x" : "y"), d[k])); }
            JsonObject row = new JsonObject();
            row.addProperty("table", t); row.addProperty("order", order); row.addProperty("x", x.name()); row.addProperty("y", y.name()); row.addProperty("aside", x.aside || y.aside);
            long t0 = System.currentTimeMillis();
            java.io.PrintStream real = System.out;
            try {
                System.setOut(new java.io.PrintStream(new java.io.OutputStream() { @Override public void write(int b) { } }));
                JsonObject r = LiveGame.play(null, seats, 9000 + 10 * t + order, null, GameType.Commander, 80, 140, new Shortcuts.Options(true, true, 1, false));
                String win = r.has("endedEarly") ? r.get("likelyWinner").getAsString() : r.get("winner").isJsonNull() ? "" : r.get("winner").getAsString();
                row.addProperty("winner", win);
                row.addProperty("early", r.has("endedEarly"));
                row.add("turns", r.get("turns"));
                JsonObject st = new JsonObject();
                for (LiveGame.Seat s : seats) {
                    JsonObject m = r.getAsJsonObject("stats").getAsJsonObject(s.name()), n = new JsonObject();
                    if (m == null) continue;
                    JsonArray turns = m.getAsJsonArray("turns");
                    if (turns != null && turns.size() >= 5) { JsonObject five = turns.get(4).getAsJsonObject(); for (String k : List.of("lands", "sources", "hand", "nonlandsInHand")) n.add(k, five.get(k)); }
                    n.addProperty("cast", m.has("castOwn") ? m.getAsJsonArray("castOwn").size() : 0);
                    n.addProperty("own", turns == null ? 0 : turns.size());
                    st.add(s.name(), n);
                }
                row.add("seats", st);
            } catch (Exception e) { row.addProperty("error", String.valueOf(e)); }
            finally { System.setOut(real); }
            row.addProperty("seconds", (System.currentTimeMillis() - t0) / 1000);
            Files.writeString(file, row + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        }
        System.out.println("ALL GAMES PLAYED");
    }

    private static Deck built(Who x) {
        JsonObject q = wish(x), p = new JsonObject();
        q.addProperty("bracket", 3);
        p.add("text", BuilderApi.call("build", q, data).get("text"));
        Deck d = TesterServer.parsePasted(p, true).deck();
        d.setName("built " + x.name());
        return d;
    }

    /** What the app's engine makes today for a commander: Forge's own generator. */
    private static Deck forge(Who x) {
        Deck d = forge.deck.DeckgenUtil.generateRandomCommanderDeck(x.c.get(0).paper, DeckFormat.Commander, true, true);
        Formats.paperOnly(d);
        d.setName("forge " + x.name());
        return d;
    }

    // ------------------------------------------------------------------ SUMMARY.md

    private static String pct(double a, double b) { return b == 0 ? "-" : String.format("%.1f%%", 100 * a / b); }

    private static void sum() throws Exception {
        StringBuilder b = new StringBuilder("# Deck Builder self-test\n\n");
        JsonObject o = JsonParser.parseString(Files.readString(out.resolve("decks.json"))).getAsJsonObject();
        int hard = 0;
        StringBuilder soft = new StringBuilder(), bad = new StringBuilder();
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("faults").entrySet()) {
            JsonArray l = e.getValue().getAsJsonArray();
            boolean s = e.getKey().startsWith("~");
            if (!s) hard += l.size();
            (s ? soft : bad).append("- ").append(l.size()).append("x ").append(e.getKey()).append(": ").append(cut(l.get(0).getAsString(), 150)).append('\n');
        }
        b.append("HARD faults: ").append(hard).append(". Speed in ms: ").append(o.get("ms").getAsString()).append(".\n").append(bad);
        JsonArray cant = o.getAsJsonArray("cant");
        b.append("Answered \"this can't work\": ").append(cant.size()).append('\n');
        for (int i = 0; i < Math.min(4, cant.size()); i++) b.append("- ").append(cut(cant.get(i).getAsString(), 200)).append('\n');
        b.append("\n| Measure | commanders I look at | kept aside |\n|---|---|---|\n");
        for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("measures").entrySet()) {
            JsonArray x = e.getValue().getAsJsonArray();
            boolean per = e.getKey().contains("per deck");
            String l = "| " + e.getKey() + " |";
            for (int i = 0; i < 4; i += 2) l += i == 2 && !Boolean.getBoolean("aside") ? " hidden |" : " " + (per ? String.format("%.2f", x.get(i).getAsDouble() / Math.max(1, x.get(i + 1).getAsDouble())) : pct(x.get(i).getAsDouble(), x.get(i + 1).getAsDouble())) + " |";
            b.append(l).append('\n');
        }
        b.append("\nIn more than half of the decks that may play them (").append(cut(o.get("staples").getAsString(), 500)).append(")\n");
        if (soft.length() > 0) b.append("\nReasons to check:\n").append(String.join("\n", Arrays.asList(soft.toString().split("\n")).subList(0, Math.min(6, soft.toString().split("\n").length)))).append('\n');
        b.append("\nWeakest decks (not the ones kept aside):\n");
        int n = 0;
        for (JsonElement e : o.getAsJsonArray("rows")) if (!e.getAsJsonObject().get("aside").getAsBoolean() && n++ < 8) b.append("- ").append(e.getAsJsonObject().get("deck").getAsString()).append(": ").append(cut(e.getAsJsonObject().get("weak").toString(), 260)).append('\n');
        Path g = out.resolve("games.jsonl");
        if (Files.exists(g)) games(b, Files.readAllLines(g));
        Files.writeString(out.resolve("SUMMARY.md"), b);
        System.out.println(b);
    }

    private static String cut(String s, int n) { return s.length() <= n ? s : s.substring(0, n) + " ..."; }

    private static void games(StringBuilder b, List<String> rows) {
        int won = 0, lost = 0, none = 0, err = 0;
        Map<String, double[]> s = new TreeMap<>();
        Map<String, int[]> each = new TreeMap<>();
        for (String r : rows) {
            JsonObject o = JsonParser.parseString(r).getAsJsonObject();
            if (o.has("error")) { err++; continue; }
            String w = o.get("winner").getAsString();
            if (w.startsWith("built")) won++; else if (w.startsWith("forge")) lost++; else none++;
            for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("seats").entrySet()) {
                JsonObject x = e.getValue().getAsJsonObject();
                double[] d = s.computeIfAbsent(e.getKey().substring(0, 5), k -> new double[6]);
                d[4] += x.get("cast").getAsInt(); d[5] += Math.max(1, x.get("own").getAsInt());
                if (!x.has("lands")) continue;
                d[0]++;
                boolean few = x.get("sources").getAsInt() < 4, full = x.get("nonlandsInHand").getAsInt() >= 5, dry = x.get("nonlandsInHand").getAsInt() == 0;
                if (few) d[1]++; if (full) d[2]++; if (dry) d[3]++;
                if (e.getKey().startsWith("built")) { int[] c = each.computeIfAbsent(o.get(e.getKey().endsWith("x") ? "x" : "y").getAsString(), k -> new int[2]); c[0]++; if (few || full) c[1]++; }
            }
        }
        int n = won + lost;
        double p = n == 0 ? 0 : (double) won / n, z = 1.96, mid = (p + z * z / (2 * Math.max(1, n))) / (1 + z * z / Math.max(1, n)), half = z * Math.sqrt(p * (1 - p) / Math.max(1, n) + z * z / (4.0 * Math.max(1, n) * Math.max(1, n))) / (1 + z * z / Math.max(1, n));
        b.append("\nAI games, two built decks against two of Forge's automatic decks for the same commanders (50% = equal): built won ").append(won).append(" of ").append(n).append(" = ").append(pct(won, n))
                .append(String.format(" (95%% sure: %.0f-%.0f%%)", 100 * (mid - half), 100 * (mid + half))).append(", ").append(none).append(" without a winner, ").append(err).append(" errors\n");
        for (Map.Entry<String, double[]> e : s.entrySet()) { double[] d = e.getValue(); b.append("- ").append(e.getKey()).append(": at own turn 5 under 4 mana ").append(pct(d[1], d[0])).append(", 5+ spells stuck in hand ").append(pct(d[2], d[0])).append(", nothing left to cast ").append(pct(d[3], d[0])).append(String.format(", %.2f spells cast a turn%n", d[4] / Math.max(1, d[5]))); }
        List<String> st = new ArrayList<>();
        for (Map.Entry<String, int[]> e : each.entrySet()) if (e.getValue()[1] >= 2) st.add(e.getKey() + " " + e.getValue()[1] + " of " + e.getValue()[0]);
        b.append("- built decks that stalled in two games or more: ").append(st.isEmpty() ? "none" : String.join(", ", st)).append('\n');
    }
}
