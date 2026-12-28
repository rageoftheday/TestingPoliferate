// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** 0.3.6, player reports. Each entry of TESTS: name, "always" or "named" (runs only when named). */
final class Reports036Tests {
    private Reports036Tests() {}

    static final String[][] TESTS = { { "attackSaysWhyNot", "always" }, { "tappedAndColor", "always" }, { "evendoTwenty", "always" }, { "kiboBanana", "always" }, { "payNumberNotKnownYet", "always" }, { "sameCardTwoGraveyards", "always" }, { "deckForeignNames", "always" }, { "noIsNotCancel", "always" }, { "builderCommanderBan", "always" }, { "optimizeRoles", "always" }, { "grantedAbilityNamed", "always" }, { "allIsDust", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "attackSaysWhyNot" -> attackSaysWhyNot();
            case "payNumberNotKnownYet" -> payNumberNotKnownYet();
            case "sameCardTwoGraveyards" -> sameCardTwoGraveyards();
            case "deckForeignNames" -> deckForeignNames();
            case "noIsNotCancel" -> noIsNotCancel();
            case "builderCommanderBan" -> builderCommanderBan();
            case "optimizeRoles" -> optimizeRoles();
            case "grantedAbilityNamed" -> grantedAbilityNamed();
            case "allIsDust" -> allIsDust();
            case "tappedAndColor" -> tappedAndColor();
            case "evendoTwenty" -> evendoTwenty();
            case "kiboBanana" -> kiboBanana();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static JsonObject mine(JsonObject d, String name) {
        for (JsonElement p : d.getAsJsonObject("state").getAsJsonArray("players")) for (JsonElement c : p.getAsJsonObject().getAsJsonArray("battlefield"))
            if (ScriptPolicy.str(c.getAsJsonObject(), "name").contains(name)) return c.getAsJsonObject();
        return null;
    }

    /** fb-0382: Evendo with 20 charge counters: the game offers its second mana ability, and it gives {G} for each creature. */
    static void evendoTwenty() throws Exception {
        List<String> seen = new ArrayList<>();
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
            if (!ScriptPolicy.str(d, "kind").equals("priority")) return null;
            JsonObject me = d.getAsJsonObject("state").getAsJsonArray("players").get(0).getAsJsonObject();
            if (!seen.isEmpty()) { seen.add("pool " + me.get("manaPool")); return BoardsQaTests.concede(); }
            com.google.gson.JsonArray o = d.getAsJsonArray("options");
            for (int i = 0; i < o.size(); i++) {
                String label = ScriptPolicy.str(o.get(i).getAsJsonObject(), "label");
                if (label.contains("Evendo")) System.out.println("  offered: " + o.get(i).getAsJsonObject().get("mana") + " " + label);
                if (label.contains("Evendo") && label.contains("for each creature")) { seen.add("offered"); return BoardsQaTests.pick(d, i); }
            }
            return null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p0hand=Opt", "p0battlefield=Evendo, Waking Haven|Counters:CHARGE=20;Forest;Island;Grizzly Bears;Hill Giant;Ornithopter", "p1battlefield=Forest"), 40,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Bob", new BoardsQaTests.Bot(d -> null)));
        System.out.println("  " + seen);
        LiveTests.check(seen.size() == 2, "Evendo with 20 counters offers its mana ability: " + seen);
        LiveTests.check(seen.get(1).matches(".*\\D3\\D.*"), "three creatures: three green mana: " + seen);
    }

    /** fb-0384: Kibo makes Bananas, named and drawn as such. */
    static void kiboBanana() throws Exception {
        List<String> seen = new ArrayList<>();
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            JsonObject b = mine(d, "Banana") != null ? mine(d, "Banana") : mine(d, "Food");
            if (b != null) { seen.add(b.toString()); return BoardsQaTests.concede(); }
            if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
            int i = ScriptPolicy.str(d, "kind").equals("priority") ? BoardsQaTests.opt(d, "Activate Kibo") : -1;
            return i >= 0 ? BoardsQaTests.pick(d, i) : null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p0hand=Opt", "p0battlefield=Island;Kibo, Uktabi Prince", "p1battlefield=Forest"), 40,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Bob", new BoardsQaTests.Bot(d -> null)));
        System.out.println("  token: " + seen);
        LiveTests.check(seen.size() == 1 && seen.get(0).contains("\"name\":\"Banana"), "Kibo makes a Banana: " + seen);
    }

    /** What is asked while this land is played, and whether it is tapped then. */
    private static List<String> landAsks(String land, String... board) throws Exception {
        List<String> asked = new ArrayList<>();
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            String kind = ScriptPolicy.str(d, "kind");
            for (JsonElement p : d.getAsJsonObject("state").getAsJsonArray("players")) for (JsonElement c : p.getAsJsonObject().getAsJsonArray("battlefield")) {
                JsonObject o = c.getAsJsonObject();
                if (!ScriptPolicy.str(o, "name").equals(land)) continue;
                asked.add(o.has("tapped") && o.get("tapped").getAsBoolean() ? "tapped" : "untapped");
                return BoardsQaTests.concede();
            }
            if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
            if (kind.equals("priority")) { int i = BoardsQaTests.opt(d, "Play " + land); return i >= 0 ? BoardsQaTests.pick(d, i) : null; }
            System.out.println("  asked: " + kind + " " + ScriptPolicy.str(d, "prompt"));
            if (kind.equals("confirm") || kind.startsWith("mulligan")) return null;
            asked.add(kind.equals("order") || d.toString().contains("\"itemKind\":\"replacement\"") ? "order" : "choice");
            return null;
        });
        List<String> lines = new ArrayList<>(List.of("p0life=40", "p1life=40", "p0hand=" + land + ";Opt", "p1battlefield=Forest"));
        lines.add("p0battlefield=Island" + (board.length > 0 ? ";" + String.join(";", board) : ""));   // Opt can be cast: you are asked again right after the land
        BoardsQaTests.play(BigNumberTests.board(lines.toArray(new String[0])), 40, new BoardsQaTests.S("You", you), new BoardsQaTests.S("Bob", new BoardsQaTests.Bot(d -> null)));
        System.out.println("  " + land + " " + List.of(board) + ": " + asked);
        return asked;
    }

    /** "Order the replacement effects" for a single Thriving Isle: tapped and its color, in an order that changes nothing. With Spelunking beside it the order decides whether it is tapped. */
    static void tappedAndColor() throws Exception {
        LiveTests.check(landAsks("Thriving Isle").equals(List.of("choice", "tapped")), "Thriving Isle asks for its color only");
        LiveTests.check(landAsks("Thriving Isle", "Spelunking").contains("order"), "with Spelunking the order is still yours");
    }

    /** What the attack question says about creatures that can't attack somebody: "Hill Giant > Rival1: reason". */
    private static List<String> whyNot(JsonObject d) {
        List<String> out = new ArrayList<>();
        if (d != null && d.has("cantAttack")) for (JsonElement e : d.getAsJsonArray("cantAttack")) {
            JsonObject o = e.getAsJsonObject();
            out.add(ScriptPolicy.str(o, "name") + " > " + ScriptPolicy.str(o, "defender") + ": " + ScriptPolicy.str(o, "by"));
        }
        java.util.Collections.sort(out);
        return out;
    }

    private static JsonObject attack(String cast, String... lines) throws Exception {
        JsonObject[] asked = { null };
        HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
            if (BoardsQaTests.is(d, "attack") && asked[0] == null) { asked[0] = d.deepCopy(); asked[0].remove("state"); System.out.println("  attack: " + asked[0]); }
            return null;
        });
        HuntStopsTests.go(HuntStopsTests.board(4, lines), null, forge.game.GameType.Constructed, cast == null ? 1 : 2, you, HuntStopsTests.bot(), HuntStopsTests.bot(),
                cast == null ? HuntStopsTests.bot() : HuntStopsTests.bot(cast));
        return asked[0];
    }

    /** fb-0244: "my creatures were not allowed to attack a player but there was nowhere in the played cards anything that was blocking them". */
    static void attackSaysWhyNot() throws Exception {
        // a spell of the turn before, nothing of it in play
        List<String> spell = whyNot(attack("Chronomantic Escape", "activeplayer=p3", "p0battlefield=Island;Hill Giant", "p3battlefield=" + BoardsQaTests.many("Plains", 6), "p3hand=Chronomantic Escape"));
        LiveTests.check(spell.equals(List.of("Hill Giant > Rival2: Chronomantic Escape")), "a spell that has left the table is named: " + spell);
        List<String> card = whyNot(attack(null, "p0battlefield=Island;Hill Giant;Grizzly Bears|Tapped", "p2battlefield=Plains;Blazing Archon"));
        LiveTests.check(card.equals(List.of("Hill Giant > Rival1: Rival1's Blazing Archon")), "a card in play is named with its owner, a tapped creature isn't listed: " + card);
        JsonObject free = attack(null, "p0battlefield=Island;Hill Giant");
        LiveTests.check(free != null && !free.has("cantAttack"), "nothing in the way: nothing is said");
    }

    /** You cast the card at the opponent (or the first thing asked for); everything asked after it: "kind | question". Then the opponent's life. */
    private static List<String> cast(String card, String... lines) throws Exception {
        List<String> asked = new ArrayList<>();
        boolean[] cast = { false };
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
            if (BoardsQaTests.is(d, "priority")) {
                int c = cast[0] ? -1 : BoardsQaTests.opt(d, "Cast " + card);
                if (c < 0) return null;
                cast[0] = true;
                return BoardsQaTests.pick(d, c);
            }
            if (!cast[0]) return null;
            StringBuilder groups = new StringBuilder();
            for (JsonElement e : d.getAsJsonArray("options")) if (e.getAsJsonObject().has("group")) groups.append(ScriptPolicy.str(e.getAsJsonObject(), "group")).append("; ");
            asked.add(ScriptPolicy.str(d, "kind") + " | " + ScriptPolicy.str(d, "prompt").replaceAll("\\s+", " ") + (groups.length() == 0 ? "" : " | " + groups));
            if (BoardsQaTests.is(d, "number")) return BoardsQaTests.number(d, 2);
            int at = BoardsQaTests.opt(d, "Opponent");
            return BoardsQaTests.is(d, "target") && at >= 0 ? BoardsQaTests.pick(d, at) : null;
        });
        BoardsQaTests.play(BigNumberTests.board(lines), 30, new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        asked.add("life " + BoardsQaTests.player(you.lastState, "Opponent").get("life"));
        System.out.println("  " + card + ": " + asked);
        return asked;
    }

    private static String pay(List<String> asked) { for (String s : asked) if (s.startsWith("payMana")) return s; return ""; }

    private static String[] mine(String hand, String field) {
        return new String[] { "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=40", "p1life=40", "p0hand=" + hand, "p0battlefield=" + field,
                "p0library=" + BoardsQaTests.many("Mountain", 9), "p1library=" + BoardsQaTests.many("Forest", 9) };
    }

    /** fb-0368 (issue 33): Fling's payment said "Fling deals 0 damage", because the creature is sacrificed after the mana. */
    static void payNumberNotKnownYet() throws Exception {
        for (String c : new String[] { "Fling", "Kazuul's Fury" }) {
            List<String> a = cast(c, mine(c, "Craw Wurm;" + BoardsQaTests.many("Mountain", 4)));
            LiveTests.check(pay(a).contains(c + " deals damage equal to the sacrificed creature's power to any target. Target: Opponent. Pay Mana Cost: {"), c + ": the card's own words and the target: " + pay(a));
            LiveTests.check(a.contains("life 34"), c + ": 6 damage lands: " + a);
        }
        String colours = pay(cast("Radiant Flames", mine("Radiant Flames", "Mountain;Forest;Island;Swamp")));
        LiveTests.check(colours.contains("deals X damage to each creature, where X is the number of colors"), "a number from the mana spent: " + colours);
        // what is known stays: a plain number, X chosen before the payment
        String bolt = pay(cast("Lightning Bolt", mine("Lightning Bolt", BoardsQaTests.many("Mountain", 4))));
        LiveTests.check(bolt.contains("Lightning Bolt deals 3 damage to Opponent. Pay Mana Cost"), "a plain number stays: " + bolt);
        String x = pay(cast("Blaze", mine("Blaze", BoardsQaTests.many("Mountain", 4))));
        LiveTests.check(x.contains("deals 2 damage to Opponent"), "a chosen X stays: " + x);
    }

    /** fb-0380: what another card gives a creature names that card and its player: in the question, on the stack and in the trigger order; a copy's own abilities don't. */
    static void grantedAbilityNamed() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] boards = {   // yours, the opponents' creatures, the attacker(s), what the questions, the stack and the order say
            { "Feather, the Redeemed", "Grothama, All-Devouring", "Feather", "[confirm Feather, the Redeemed < Bob's Grothama, All-Devouring 1/2, confirm Feather, the Redeemed < Cas's Grothama, All-Devouring 2/2]", "[Bob's Grothama, All-Devouring, Cas's Grothama, All-Devouring]" },
            { "Predatory Sliver;Thorncaster Sliver", "Craw Wurm", "Sliver", "[order Predatory Sliver < You's Thorncaster Sliver, order Thorncaster Sliver < none]", null },
            { "Phyrexian Metamorph;Hero of Bladehold", "Craw Wurm", "Hero of Bladehold", "[order Hero of Bladehold < none]", "[none]" } };
        for (String[] b : boards) {
            java.util.Set<String> asked = new java.util.TreeSet<>(), stack = new java.util.TreeSet<>();
            java.util.Set<Integer> sent = new java.util.HashSet<>();
            BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
                if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
                for (JsonElement e : d.getAsJsonObject("state").getAsJsonArray("stack")) stack.add(from(e.getAsJsonObject()));
                String kind = ScriptPolicy.str(d, "kind");
                if (kind.equals("order")) for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (o.has("card")) asked.add("order " + ScriptPolicy.str(o.getAsJsonObject("card"), "name") + " < " + from(o));
                }
                if (kind.equals("confirm") && BoardsQaTests.sourceName(d).equals("Phyrexian Metamorph")) return BoardsQaTests.pick(d, 0);
                if (kind.equals("confirm")) { asked.add("confirm " + BoardsQaTests.sourceName(d) + " < " + from(d) + " " + d.get("grantN") + "/" + d.get("grantOf")); return BoardsQaTests.pick(d, 1); }
                if (kind.equals("select") && BoardsQaTests.opt(d, "Hero of Bladehold") >= 0 && !b[2].isEmpty() && !d.toString().contains("attack")) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Hero of Bladehold"));
                if (kind.equals("attack")) {
                    List<Integer> ids = new ArrayList<>();
                    for (JsonElement e : d.getAsJsonArray("options")) {
                        JsonObject o = e.getAsJsonObject();
                        if (o.has("card") && ScriptPolicy.str(o, "label").contains(b[2]) && sent.add(o.getAsJsonObject("card").get("id").getAsInt())) ids.add(o.get("id").getAsInt());
                    }
                    if (!ids.isEmpty()) return BoardsQaTests.pick(d, ids.stream().mapToInt(i -> i).toArray());
                }
                return null;
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p2life=40", "p0battlefield=" + b[0], "p1battlefield=" + b[1], "p2battlefield=" + b[1]), 40,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Bob", new BoardsQaTests.Bot(d -> null)), new BoardsQaTests.S("Cas", new BoardsQaTests.Bot(d -> null)));
            System.out.println("  GRANTED " + b[0] + ": " + asked + " | " + stack);
            if (!asked.toString().equals(b[3]) || b[4] != null && !stack.toString().equals(b[4])) bad.add(b[0] + ": " + asked + " | " + stack);
        }
        LiveTests.check(bad.isEmpty(), "the card an ability comes from: " + bad);
    }

    /** fb-0337 (All Is Dust with Zhulodok, Void Gorger): only what has a color goes; lands, artifacts and Eldrazi stay. */
    static void allIsDust() throws Exception {
        java.util.Set<String> after = new java.util.TreeSet<>();
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            JsonObject me = d.getAsJsonObject("state").getAsJsonArray("players").get(0).getAsJsonObject();
            if (d.getAsJsonObject("state").getAsJsonArray("stack").isEmpty() && me.has("graveyard") && me.get("graveyard").toString().contains("\"All Is Dust\"")) {
                for (JsonElement p : d.getAsJsonObject("state").getAsJsonArray("players")) for (JsonElement c : p.getAsJsonObject().getAsJsonArray("battlefield")) if (c.getAsJsonObject().has("name")) after.add(ScriptPolicy.str(c.getAsJsonObject(), "name"));
                return BoardsQaTests.concede();
            }
            if (BoardsQaTests.turn(d) >= 2) return BoardsQaTests.concede();
            int i = ScriptPolicy.str(d, "kind").equals("priority") ? BoardsQaTests.opt(d, "Cast All Is Dust") : -1;
            return i >= 0 ? BoardsQaTests.pick(d, i) : null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p0hand=All Is Dust", "p0battlefield=Zhulodok, Void Gorger;Ulamog, the Ceaseless Hunger;Grizzly Bears;Ornithopter;" + "Wastes;".repeat(7) + "Rhystic Study", "p1battlefield=Hill Giant;Sol Ring;Forest;Boros Reckoner"), 40,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Bob", new BoardsQaTests.Bot(d -> null)));
        LiveTests.check(after.toString().equals("[Forest, Ornithopter, Sol Ring, Ulamog, the Ceaseless Hunger, Wastes, Zhulodok, Void Gorger]"), "after All Is Dust: " + after);
    }

    private static String from(JsonObject o) {
        if (!o.has("grantedBy")) return "none";
        JsonObject g = o.getAsJsonObject("grantedBy");
        return ScriptPolicy.str(g, "controller") + "'s " + ScriptPolicy.str(g, "name");
    }

    /** fb-0372: a card that protects only itself, or only when something was exiled first, is no protection card; a land drop is no card draw. */
    static void optimizeRoles() {
        LiveGame.initForge();
        List<String> bad = new ArrayList<>();
        for (String[] w : new String[][] { { "Blink Dog", "proactive", "-protection" }, { "Eater of Virtue", "proactive", "-protection" }, { "Raiders' Karve", "proactive", "-draw", "+ramp" },
                { "Congregation at Dawn", "tutor" }, { "Boros Charm", "reactive", "+protection" }, { "Bilbo's Ring", "proactive", "+protection" }, { "Swiftfoot Boots", "proactive", "+protection" },
                { "Teferi's Protection", "reactive", "+protection" }, { "Selfless Spirit", "proactive", "+protection" }, { "Slip Out the Back", "reactive", "+protection" }, { "Smuggler's Copter", "draw" }, { "Coiling Oracle", "ramp" }, { "Thrasios, Triton Hero", "draw" } }) {
            RealCurve.Info i = RealCurve.of(forge.model.FModel.getMagicDb().getCommonCards().getCard(w[0]).getRules());
            boolean ok = i.role().equals(w[1]);
            for (int k = 2; k < w.length; k++) ok &= i.tags().contains(w[k].substring(1)) == (w[k].charAt(0) == '+');
            if (!ok) bad.add(w[0] + ": " + i.role() + " " + i.tags());
        }
        LiveTests.check(bad.isEmpty(), "roles: " + bad);
    }

    private static JsonObject built(JsonObject q) throws Exception {
        CurveStats.appDir = LiveTests.bridge.resolve("web").resolve("app");
        return BuilderApi.call("build", q, OptimizerTests.data());
    }

    /** The cards of a built deck that are no lands and pass this test. */
    private static List<String> spells(JsonObject deck, java.util.function.Predicate<BuilderPool.Card> which) {
        List<String> l = new ArrayList<>();
        for (JsonElement e : deck.getAsJsonArray("cards")) {
            BuilderPool.Card c = BuilderPool.find(e.getAsJsonObject().get("name").getAsString());
            if (!c.land() && which.test(c)) l.add(c.name);
        }
        return l;
    }

    /** fb-0378: no card the commander itself forbids to cast, and a deck weaker than asked says so first. */
    static void builderCommanderBan() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String c : List.of("Nikya of the Old Ways", "Codie, Vociferous Codex", "Gaddock Teeg", "Krenko, Mob Boss")) {
            JsonObject q = new JsonObject();
            q.addProperty("commander", c);
            q.addProperty("bracket", 3);
            JsonObject o = built(q);
            if (!o.get("ok").getAsBoolean() || o.get("total").getAsInt() != 100) { bad.add(c + ": " + o.get("error")); continue; }
            List<String> l = spells(o, x -> switch (c.substring(0, 5)) {
                case "Nikya" -> !x.rules.getType().isCreature();
                case "Codie" -> x.rules.getType().isPermanent();
                case "Gaddo" -> !x.rules.getType().isCreature() && (x.rules.getManaCost().getCMC() >= 4 || x.rules.getManaCost().countX() > 0);
                default -> !x.rules.getType().isCreature();
            });
            System.out.println("  " + c + ": " + spells(o, x -> true).size() + " spells, " + l.size() + " of the kind asked about " + l.stream().limit(6).toList() + " " + o.get("changed"));
            if (c.startsWith("Krenko") ? l.isEmpty() : !l.isEmpty()) bad.add(c + ": " + l);
        }
        // the player's own report: only own cards, Bracket 4, many of them nothing Nikya lets you cast; one of those is to stay
        JsonObject q = new JsonObject(), own = new JsonObject();
        own.addProperty("Nikya of the Old Ways", 1);
        int creatures = 0, others = 0;
        for (BuilderPool.Card c : BuilderPool.cards()) {
            if (c.land() || (c.mask & ~24) != 0) continue;
            if (c.rules.getType().isCreature() ? creatures++ < 150 : others++ < 90) own.addProperty(c.name, 1);
        }
        q.addProperty("commander", "Nikya of the Old Ways");
        q.addProperty("bracket", 4);
        q.addProperty("budget", 0);
        q.add("owned", own);
        q.add("keep", com.google.gson.JsonParser.parseString("[\"Cultivate\"]"));
        JsonObject o = built(q);
        String first = o.getAsJsonArray("changed").get(0).getAsString();
        System.out.println("  own cards: " + o.get("changed"));
        List<String> l = spells(o, x -> !x.rules.getType().isCreature());
        if (!l.equals(List.of("Cultivate"))) bad.add("own cards: " + l);
        if (!o.get("changed").toString().contains("Cultivate is in because you want to keep it, but you can't cast it")) bad.add("Cultivate without a word: " + o.get("changed"));
        if (o.getAsJsonObject("bracket").get("bracket").getAsInt() < 4 && !first.startsWith("You asked for Bracket 4, but this deck only reaches Bracket ")) bad.add("the lower bracket isn't said first: " + first);
        LiveTests.check(bad.isEmpty(), "the deck of a commander that forbids spells: " + bad);
    }

    /** fb-0370: a shock land asks Yes / No; Forge's "Cancel" at an offer is marked as a no, the one that takes a spell back is not. */
    static void noIsNotCancel() throws Exception {
        java.util.Map<String, String> seen = new java.util.LinkedHashMap<>();
        for (String c : List.of("Steam Vents", "Port Town", "Shock")) {
            boolean[] on = { false };
            BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
                if (BoardsQaTests.is(d, "priority") && !on[0]) {
                    int i = BoardsQaTests.opt(d, (c.equals("Shock") ? "Cast " : "Play ") + c);
                    if (i >= 0) { on[0] = true; return BoardsQaTests.pick(d, i); }
                    return null;
                }
                if (!on[0]) return null;
                StringBuilder b = new StringBuilder();
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (o.has("button")) b.append(ScriptPolicy.str(o, "label")).append(o.has("declines") ? "=no " : " ");
                }
                seen.putIfAbsent(c, b.toString().trim());
                return BoardsQaTests.concede();
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p0hand=" + c + ";Island", "p0battlefield=Mountain;Memnite", "p1battlefield=Grizzly Bears"), 30, new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        }
        LiveTests.check(seen.toString().equals("{Steam Vents=Yes No, Port Town=Cancel=no, Shock=Cancel}"), "the words of a no: " + seen);
    }

    /** fb-0374: a deck list in another language: the cards by their set and number, in every way a list writes them. */
    static void deckForeignNames() {
        JsonObject req = new JsonObject();
        req.addProperty("format", "commander");
        req.addProperty("text", "Commander\n1 Atraxa, Praetors' Voice\nDeck\n1 Fouille du Cellier (CLB) 47\n1 Fouille du Cellier (CLB) #47\n1 [M11:239] \u6CBC\u6CFD\n1 \u6CBC\u6CFD|M11|[239]\n1 Fouille du Cellier\n94 Plains\n");
        List<String> got = new ArrayList<>();
        for (JsonElement e : TesterServer.check(req).getAsJsonArray("lines")) {
            JsonObject o = e.getAsJsonObject();
            String n = o.has("name") ? o.get("name").getAsString() + " " + o.get("set").getAsString() + " " + o.get("number").getAsString() : "?";
            if (!n.startsWith("Atraxa") && !n.startsWith("Plains")) got.add(n);
        }
        LiveTests.check(got.equals(List.of("Undercellar Sweep CLB 47", "Undercellar Sweep CLB 47", "Swamp M11 239", "Swamp M11 239", "?")), "found by set and number: " + got);
    }

    /** fb-0356: the same card in two players' graveyards was one tile, "Grizzly Bears x2", and nobody could say whose was taken. */
    static void sameCardTwoGraveyards() throws Exception {
        String[] all = java.util.Arrays.copyOf(mine("Cemetery Gatekeeper", BoardsQaTests.many("Mountain", 2)), 11);
        all[9] = "p0graveyard=Grizzly Bears;Grizzly Bears";
        all[10] = "p1graveyard=Grizzly Bears;Grizzly Bears";
        String t = "";
        for (String s : cast("Cemetery Gatekeeper", all)) if (s.contains("g:Grizzly Bears")) t = s;
        LiveTests.check(t.endsWith("| g:Grizzly Bears; g:Grizzly Bears; g:Grizzly Bears (Opponent); g:Grizzly Bears (Opponent); "), "one tile for each player's: " + t);
    }
}
