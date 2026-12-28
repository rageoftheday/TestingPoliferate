// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.File;
import java.io.PrintWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.card.CardRules;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * Deck Builder: MEASURES the decks (no game is played, no network). 120 decks over styles, colours and brackets, then 30 from
 * made-up collections with "only my cards". Every deck is checked again here from its card list alone, not with the builder's own counts.
 *   BuilderBench <bridge folder> <folder with scryfall-*.json.gz, or -> <output file>
 */
public final class BuilderBench {
    private BuilderBench() {}

    private static final Map<String, Integer> BAD = new TreeMap<>();
    private static final Map<String, Integer> USED = new HashMap<>(), COULD = new HashMap<>();
    private static final List<Long> MS = new ArrayList<>();
    private static int decks, cants, cardsSeen, late, sharp, slots, slotsOk, full, wins, reached, reach;

    public static void main(String[] a) throws Exception {
        LiveGame.initForge();
        LiveTests.bridge = Path.of(a[0]);
        CurveStats.appDir = LiveTests.bridge.resolve("web").resolve("app");
        if (!a[1].equals("-")) ScryfallBulk.setDir(Path.of(a[1]));
        BracketAnalyzer.Data data = OptimizerTests.data();
        BuilderPool.warm();
        Random rnd = new Random(20261224);
        List<BuilderPool.Card> cmds = new ArrayList<>();
        for (BuilderPool.Card c : BuilderPool.cards()) if (forge.deck.DeckFormat.Commander.isLegalCommander(c.rules) && !c.rules.canBeBackground()) cmds.add(c);
        try (PrintWriter w = new PrintWriter(a[2], "UTF-8")) {
            List<JsonObject> plan = new ArrayList<>();
            // 19 styles x 5 numbers of colours: the commander is one the app itself suggests
            int[] br = { 2, 3, 2, 3, 4, 2, 3 };
            String[][] colours = { { "W", "U", "B", "R", "G" }, { "WU", "BR", "GW", "UR", "BG", "UB", "RG", "WB", "GU", "RW" }, { "WUB", "BRG", "GWU", "URW", "WBG" }, { "WUBR", "UBRG", "WUBG" }, { "WUBRG" } };
            for (OptimizerStyles.Style st : OptimizerStyles.STYLES) for (int k = 0; k < 5; k++) {
                JsonObject q = new JsonObject();
                q.addProperty("style", st.id());
                q.addProperty("bracket", br[(plan.size() * 3 + k) % br.length]);
                for (int t = 0; t < 12 && !q.has("commander"); t++) {
                    q.addProperty("colours", colours[k][rnd.nextInt(colours[k].length)]);
                    JsonObject s = BuilderApi.call("suggest", q, data);
                    if (s.has("commanders") && s.getAsJsonArray("commanders").size() > 0) {
                        JsonObject c = s.getAsJsonArray("commanders").get(rnd.nextInt(s.getAsJsonArray("commanders").size())).getAsJsonObject();
                        q.add("commander", c.get("name"));
                        if (c.has("tribe")) q.add("tribe", c.get("tribe"));
                    }
                }
                if (q.has("commander")) plan.add(q);
            }
            // hard cases: any commander at all, with wishes
            for (int i = 0; plan.size() < 120; i++) {
                JsonObject q = new JsonObject();
                q.addProperty("commander", cmds.get(rnd.nextInt(cmds.size())).name);
                q.addProperty("bracket", 2 + i % 3);
                if (i % 5 == 1) q.addProperty("style", OptimizerStyles.STYLES.get(rnd.nextInt(17)).id());
                if (i % 5 == 2) q.addProperty("budget", List.of(30, 60, 150).get(rnd.nextInt(3)));
                if (i % 5 == 3) { JsonObject s = new JsonObject(); s.addProperty("lands", 34 + rnd.nextInt(6)); s.addProperty("ramp", 6 + rnd.nextInt(8)); s.addProperty("draw", 6 + rnd.nextInt(8)); s.addProperty("removal", 6 + rnd.nextInt(8)); s.addProperty("wipes", rnd.nextInt(5)); s.addProperty("protection", rnd.nextInt(6)); q.add("slots", s); }
                if (i % 5 == 4) { q.addProperty("style", "tokens"); q.addProperty("style2", "aristocrats"); }
                plan.add(q);
            }
            for (JsonObject q : plan) run(q, data, w, true);
            System.out.println("ALL CARDS " + summary());
            Map<String, Integer> often = new TreeMap<>();
            for (Map.Entry<String, Integer> e : USED.entrySet()) if (COULD.get(e.getKey()) >= 20 && e.getValue() > 0.6 * COULD.get(e.getKey())) often.put(e.getKey(), 100 * e.getValue() / COULD.get(e.getKey()));
            System.out.println("in over 60% of the decks that may play it: " + often);
            BAD.clear(); MS.clear(); decks = cants = cardsSeen = late = sharp = slots = slotsOk = full = wins = reached = reach = 0;

            // 30 collections: some precons bought over the years plus loose cards (common ones more often)
            File[] fs = new File(LiveGame.PRECONS).listFiles((d, f) -> f.endsWith(".dck"));
            Arrays.sort(fs);
            List<BuilderPool.Card> loose = new ArrayList<>(BuilderPool.cards());
            int[] size = { 150, 300, 500, 1000, 5000 };
            for (int i = 0; i < 30; i++) {
                JsonObject owned = new JsonObject();
                int want = size[i % 5];
                for (int p = 0; p < Math.max(1, want / 300) && owned.size() < want; p++) {
                    forge.deck.Deck d = forge.deck.io.DeckSerializer.fromFile(fs[rnd.nextInt(fs.length)]);
                    for (Map.Entry<PaperCard, Integer> e : d.getAllCardsInASinglePool(true, false)) owned.addProperty(e.getKey().getName(), 1);
                }
                while (owned.size() < want) {
                    BuilderPool.Card c = loose.get(rnd.nextInt(loose.size()));
                    if (rnd.nextDouble() < 0.08 + c.pop) owned.addProperty(c.name, 1 + rnd.nextInt(3));
                }
                JsonObject q = new JsonObject();
                q.add("owned", owned);
                q.addProperty("budget", 0);
                q.addProperty("bracket", 2 + i % 2);
                JsonObject s = BuilderApi.call("suggest", q, data);
                if (!s.has("commanders")) { cants++; decks++; w.println("{\"collection\":" + want + ",\"suggest\":" + s + "}"); System.out.println("  " + want + " cards: " + s.get("error").getAsString()); continue; }
                q.add("commander", s.getAsJsonArray("commanders").get(0).getAsJsonObject().get("name"));
                run(q, data, w, false);
            }
            System.out.println("ONLY MY CARDS " + summary());
        }
        System.exit(BAD.isEmpty() ? 0 : 1);
    }

    private static String summary() {
        MS.sort(null);
        return decks + " wishes, " + (decks - cants) + " decks, " + cants + " \"can't work\"; failures " + BAD + "; ms median " + MS.get(MS.size() / 2) + ", 95% " + MS.get((int) (0.95 * (MS.size() - 1))) + ", worst " + MS.get(MS.size() - 1)
                + "; cards payable in time " + pct(cardsSeen - late, cardsSeen) + " (on their own turn " + pct(cardsSeen - sharp, cardsSeen) + "); slots within 2 of the target " + pct(slotsOk, slots)
                + "; 3+ finishers " + pct(wins, decks - cants) + "; Bracket 3+ reached when asked " + pct(reached, reach);
    }
    private static String pct(int a, int b) { return b == 0 ? "-" : String.format("%.1f%%", 100.0 * a / b); }
    private static void bad(String what, JsonObject q) { BAD.merge(what, 1, Integer::sum); System.out.println("  BAD " + what + ": " + (q.has("owned") ? "collection, " + q.get("commander") : q)); }

    private static void run(JsonObject q, BracketAnalyzer.Data data, PrintWriter w, boolean all) {
        decks++;
        long t = System.nanoTime();
        JsonObject o;
        try { o = BuilderApi.call("build", q, data); }
        catch (RuntimeException e) { bad("crash " + e, q); e.printStackTrace(); return; }
        MS.add((System.nanoTime() - t) / 1_000_000);
        if (!o.get("ok").getAsBoolean()) { cants++; System.out.println("  can't: " + q.get("commander") + " " + (q.has("owned") ? q.getAsJsonObject("owned").size() + " cards owned" : "") + ": " + o.get("error").getAsString()); return; }
        // the deck as the player gets it: the text, read back by the app's own list reader
        JsonObject paste = new JsonObject();
        paste.addProperty("text", o.get("text").getAsString());
        DeckImport.Result r = TesterServer.parsePasted(paste, true);
        if (r.deck() == null) { bad("list can't be read back " + r.problems(), q); return; }
        String says = forge.deck.DeckFormat.Commander.getDeckConformanceProblem(r.deck());
        if (says != null) bad("not legal: " + says, q);
        int mask = 0, n = 0;
        List<CardRules> cmd = new ArrayList<>();
        for (PaperCard c : r.deck().get(forge.deck.DeckSection.Commander).toFlatList()) { cmd.add(c.getRules()); mask |= c.getRules().getColorIdentity().getColor(); n++; }
        Set<String> seen = new HashSet<>();
        List<BracketAnalyzer.Card> bc = new ArrayList<>();
        for (CardRules c : cmd) bc.add(new BracketAnalyzer.Card(c.getName(), 1, Optimizer.oracle(c), true, false));
        Set<String> banned = new HashSet<>(FModel.getFormats().get("Commander").getBannedCardNames());
        Map<String, Integer> piles = new HashMap<>();
        for (Map.Entry<PaperCard, Integer> e : r.deck().getMain()) {
            CardRules c = e.getKey().getRules();
            n += e.getValue();
            if ((c.getColorIdentity().getColor() & 31 & ~mask) != 0) bad("wrong colour", q);
            if (banned.contains(e.getKey().getName())) bad("banned card", q);
            if (!c.getType().isBasicLand() && (e.getValue() > 1 || !seen.add(e.getKey().getName()))) bad("double card", q);
            bc.add(new BracketAnalyzer.Card(c.getName(), 1, Optimizer.oracle(c), false, c.getType().isLand()));
            piles.merge(new BuilderPool.Card(0, e.getKey(), RealCurve.of(c)).pile(), e.getValue(), Integer::sum);
            if (q.has("owned") && !c.getType().isBasicLand() && !q.getAsJsonObject("owned").has(e.getKey().getName())) bad("card not owned", q);
        }
        if (n != 100) bad("not 100 cards but " + n, q);
        JsonObject b = BracketAnalyzer.analyze(bc, data);
        int asked = q.get("bracket").getAsInt(), is = b.get("bracket").getAsInt();
        if (is > asked) bad("above the bracket", q);
        if (asked >= 3 && !q.has("budget")) { reach++; if (is == asked) reached++; }
        if (q.has("budget") && q.get("budget").getAsDouble() > 0) {
            double sum = 0;
            for (PaperCard c : r.deck().getAllCardsInASinglePool(true, false).toFlatList()) if (!c.getRules().getType().isBasicLand()) sum += OptimizerPrices.quote(c.getName()).usd();
            if (sum > q.get("budget").getAsDouble() + 0.01) bad("over the budget", q);
        }
        if (q.has("slots")) for (Map.Entry<String, JsonElement> e : q.getAsJsonObject("slots").entrySet()) {
            int have = piles.getOrDefault(e.getKey(), 0) + (e.getKey().equals("removal") ? piles.getOrDefault("wipes", 0) : 0);
            if (have != e.getValue().getAsInt()) bad("slot " + e.getKey() + " is " + have + " not " + e.getValue(), q);
        }
        JsonObject m = o.getAsJsonObject("mana");
        cardsSeen += 63; late += m.get("hardToCast").getAsInt(); sharp += m.get("notOnTime").getAsInt();
        for (JsonElement e : o.getAsJsonArray("slots")) { slots++; if (Math.abs(e.getAsJsonObject().get("have").getAsInt() - e.getAsJsonObject().get("target").getAsInt()) <= 2) slotsOk++; }
        if (o.getAsJsonObject("plan").get("finisherCount").getAsInt() >= 3) wins++;
        for (JsonElement e : o.getAsJsonArray("cards")) if (e.getAsJsonObject().get("why").getAsString().length() < 8) bad("no reason", q);
        if (decks % 10 == 0 && !BuilderApi.call("build", q, data).get("text").equals(o.get("text"))) bad("same wishes, another deck", q);
        if (all) for (BuilderPool.Card c : BuilderPool.cards()) if (!c.land() && c.rank < 1500 && (c.mask & ~mask) == 0) { COULD.merge(c.name, 1, Integer::sum); if (seen.contains(c.name)) USED.merge(c.name, 1, Integer::sum); }
        JsonObject line = new JsonObject();
        for (String k : List.of("commander", "style", "bracket", "budget", "slots")) if (q.has(k)) line.add(k, q.get(k));
        if (q.has("owned")) line.addProperty("collection", q.getAsJsonObject("owned").size());
        line.addProperty("got", is); line.add("name", o.get("name")); line.add("notes", o.get("notes")); line.add("average", m.get("average"));
        JsonArray names = new JsonArray();
        for (JsonElement e : o.getAsJsonArray("cards")) { JsonObject c = e.getAsJsonObject(); names.add(c.get("pile").getAsString().charAt(0) + ":" + c.get("name").getAsString()); }
        line.add("cards", names);
        w.println(line);
        w.flush();
    }
}
