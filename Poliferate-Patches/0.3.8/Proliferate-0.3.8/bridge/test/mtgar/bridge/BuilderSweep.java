// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.deck.DeckFormat;

/**
 * Deck Builder: never an empty answer. Random legal commanders (partners, Backgrounds, colourless, five colours too) with hard wishes:
 * every bracket, budgets 0 / 5 / 25 / 100 / none, collections of 0 to 40,000 cards, odd sliders, forced cards. No game, no network.
 *   BuilderSweep <bridge> <price folder or -> <how many commanders> [seed]
 */
public final class BuilderSweep {
    private BuilderSweep() {}
    private static final Map<String, List<String>> BAD = new TreeMap<>();
    private static final Map<String, Integer> SAID = new TreeMap<>();
    private static final Map<String, String> SAMPLE = new HashMap<>();
    private static void bad(String what, String where) { BAD.computeIfAbsent(what, k -> new ArrayList<>()).add(where); }

    static List<List<BuilderPool.Card>> commanders(int n, Random r) throws Exception {
        List<BuilderPool.Card> all = new ArrayList<>(), partner = new ArrayList<>(), back = new ArrayList<>();
        for (BuilderPool.Card c : BuilderPool.cards()) if (!c.land() && DeckFormat.Commander.isLegalCommander(c.rules)) {
            if (c.rules.canBeBackground()) back.add(c); else { all.add(c); if (c.rules.canBePartnerCommander()) partner.add(c); }
        }
        System.out.println(all.size() + " commanders, " + partner.size() + " that can have a second one, " + back.size() + " Backgrounds");
        List<List<BuilderPool.Card>> out = new ArrayList<>();
        for (BuilderPool.Card c : all) if (c.mask == 0 && r.nextInt(3) == 0 && out.size() < n / 10) out.add(List.of(c));
        for (BuilderPool.Card c : all) if (c.mask == 31 && r.nextInt(4) == 0 && out.size() < n / 5) out.add(List.of(c));
        for (BuilderPool.Card c : all) if (DeckBuilder.named(OptimizerTests.data().gameChangers, c.name)) out.add(List.of(c));
        partner.addAll(back);
        for (int i = 0; i < 40000 && out.size() < n / 2; i++) {
            BuilderPool.Card a = partner.get(r.nextInt(partner.size())), b = partner.get(r.nextInt(partner.size()));
            if (a != b && (a.rules.canBePartnerCommanders(b.rules) || b.rules.canBePartnerCommanders(a.rules))) out.add(List.of(a, b));
        }
        while (out.size() < n) out.add(List.of(all.get(r.nextInt(all.size()))));
        return out;
    }

    static JsonObject owned(int n, Random r) {
        JsonObject o = new JsonObject();
        List<BuilderPool.Card> all = BuilderPool.cards();
        while (o.size() < n) o.addProperty(all.get(r.nextInt(all.size())).name, 1 + r.nextInt(3));
        return o;
    }

    public static void main(String[] a) throws Exception {
        LiveGame.initForge();
        LiveTests.bridge = Path.of(a[0]);
        CurveStats.appDir = LiveTests.bridge.resolve("web").resolve("app");
        if (!a[1].equals("-")) ScryfallBulk.setDir(Path.of(a[1]));
        BracketAnalyzer.Data data = OptimizerTests.data();
        BuilderPool.warm();
        Random r = new Random(a.length > 3 ? Long.parseLong(a[3]) : 11);
        List<Long> ms = new ArrayList<>();
        String slowest = "";
        Double[] budgets = { null, 0.0, 5.0, 25.0, 100.0 };
        int[] sizes = { 0, 1, 40, 300, 3000, 12000 };
        String[] styles = { "auto", "auto", "auto", "tribal", "combo", "voltron", "stax", "enchantress", "mill", "walls" };
        int decks = 0, shown = 0;
        for (List<BuilderPool.Card> c : commanders(Integer.parseInt(a[2]), r)) for (int turn = 0; turn < 3; turn++) {
            JsonObject q = new JsonObject();
            JsonArray cmd = new JsonArray();
            c.forEach(x -> cmd.add(x.name));
            q.add("commanders", cmd);
            q.addProperty("bracket", 1 + r.nextInt(5));
            Double b = budgets[r.nextInt(5)];
            if (b != null) q.addProperty("budget", b);
            if (b != null && b == 0 || r.nextInt(3) == 0) q.add("owned", owned(sizes[r.nextInt(6)], r));
            if (turn > 0) q.addProperty("style", styles[r.nextInt(styles.length)]);
            if (turn == 2) {
                JsonObject s = new JsonObject();
                for (String p : List.of("lands", "ramp", "draw", "removal", "wipes", "protection")) if (r.nextInt(3) == 0) s.addProperty(p, r.nextInt(p.equals("lands") ? 70 : 30));
                q.add("slots", s);
                JsonArray keep = new JsonArray();
                for (int i = r.nextInt(6) * r.nextInt(12); i > 0; i--) keep.add(BuilderPool.cards().get(r.nextInt(BuilderPool.cards().size())).name);
                q.add("keep", keep);
            }
            String where = q.has("owned") ? q.get("commanders") + " bracket " + q.get("bracket") + " budget " + q.get("budget") + " own " + q.getAsJsonObject("owned").size() + " " + q.get("style") + " " + q.get("slots") : q.toString();
            long t = System.nanoTime();
            JsonObject o;
            try { o = BuilderApi.call("build", q, data); } catch (RuntimeException e) { bad("crash " + e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : ""), where); continue; }
            long took = (System.nanoTime() - t) / 1_000_000;
            if (ms.stream().allMatch(x -> x < took)) slowest = took + " ms " + where;
            ms.add(took);
            if (!o.get("ok").getAsBoolean()) { bad("no deck: " + o.get("error").getAsString(), where); continue; }
            decks++;
            if (o.get("total").getAsInt() != 100) bad("not 100 cards", o.get("total") + " " + where);
            String changed = o.get("changed").toString();
            int is = o.getAsJsonObject("bracket").get("bracket").getAsInt(), want = Math.max(2, q.get("bracket").getAsInt());
            if (is > want && !changed.contains("Bracket " + is)) bad("over the bracket and not said", is + " " + where);
            if (is > want && changed.contains("This deck is Bracket")) bad("over the bracket not because of the commander", is + " " + changed + where);
            double cost = o.getAsJsonObject("money").get("cost").getAsDouble();
            if (b != null && b > 0 && cost > b + 0.01 && !changed.contains("$")) bad("over the budget and not said", cost + " " + where);
            if (b != null && b == 0 && o.getAsJsonObject("money").get("missing").getAsInt() > 0 && !changed.contains(" to get")) bad("cards to buy and not said", o.getAsJsonObject("money") + where);
            for (JsonElement s : o.getAsJsonArray("slots")) { JsonObject x = s.getAsJsonObject(); String id = x.get("id").getAsString();
                if (q.has("slots") && q.getAsJsonObject("slots").has(id) && x.get("have").getAsInt() != q.getAsJsonObject("slots").get(id).getAsInt() && o.getAsJsonArray("changed").isEmpty()) bad("slider not met and not said", x + where); }
            for (JsonElement s : o.getAsJsonArray("changed")) { String k = s.getAsString().replaceAll("\".*?\"", "~").replaceAll("[\\d.,$]+", "#"); int cut = k.indexOf("stayed out"); if (cut < 0) cut = Math.max(0, k.indexOf(" ")); k = k.substring(cut, Math.min(k.length(), cut + 45)); SAID.merge(k, 1, Integer::sum); SAMPLE.putIfAbsent(k, s.getAsString()); }
        }
        ms.sort(null);
        System.out.println(decks + " decks of " + ms.size() + "; median " + ms.get(ms.size() / 2) + " ms, 95% " + ms.get(ms.size() * 95 / 100) + ", slowest " + slowest.substring(0, Math.min(300, slowest.length())));
        Map<String, Integer> kinds = new TreeMap<>();
        for (String k : SAID.keySet()) if (kinds.merge(k.substring(0, Math.min(k.length(), 22)), 1, Integer::sum) <= 2 && shown++ < 30) System.out.println("  said " + SAID.get(k) + "x: " + SAMPLE.get(k));
        BAD.forEach((k, v) -> System.out.println("BAD " + v.size() + "x " + k + "\n     " + String.join("\n     ", v.subList(0, Math.min(2, v.size())))));
        System.out.println(BAD.isEmpty() ? "NEVER EMPTY: OK" : "BAD");
        System.exit(BAD.isEmpty() ? 0 : 1);
    }
}
