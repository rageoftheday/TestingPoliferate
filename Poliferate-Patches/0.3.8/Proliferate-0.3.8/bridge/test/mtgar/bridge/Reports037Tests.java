// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * Player reports from Discord on December 26, 2026 (0.3.7).
 *   punchDrawsOnce     fb-0420 Dhalsim / Tadeas: one card for each player hit, however many creatures connect
 *   freeWithCommander  fb-0419 Fierce Guardianship and Deflecting Swat for {0} with the commander out and every land tapped
 *   keptOwnTurn        fb-0418 Vivi Ornitier beside Electro: your main phase waits for mana that stays
 *   modesOnAFullTable  fb-0421 the text of a modal card beside 1,000 tokens is read at once, with the same modes as before
 *   leftTheGraveyard   fb-0424 Athreos and the like leave a card alone that is no longer in the graveyard
 *   sylvanLibrary      fb-0423 Sylvan Library asks about each of the two cards, and shows it
 *   meldedLooks        fb-0428 a melded permanent is marked, so the page takes the melded card's picture
 *   xIsZero            fb-0426 no mana left: an X ability says "X can only be 0", and X = 0 works
 *   targetAndSacrifice fb-0425 the question for the target says so when a sacrifice follows, and the sacrifice names the target
 *   landfallPile       fb-0421 (named) thousands of landfall triggers: seconds, questions, messages
 */
final class Reports037Tests {
    private Reports037Tests() {}

    static void run(String name) throws Exception {
        switch (name) {
            case "punchDrawsOnce" -> punch();
            case "freeWithCommander" -> free();
            case "keptOwnTurn" -> kept();
            case "leftTheGraveyard" -> left();
            case "sylvanLibrary" -> sylvan();
            case "targetAndSacrifice" -> targetAndSacrifice();
            case "xIsZero" -> xIsZero();
            case "meldedLooks" -> melded();
            case "modesOnAFullTable" -> modes();
            case "landfallPile" -> pile();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static int hand(JsonObject state) { return player(state, "You").get("handSize").getAsInt(); }

    private static void punch() throws Exception {
        List<String> bad = new ArrayList<>();
        pod(bad);
        String tadeas = "Dhalsim, Pliable Pacifist";
        // {board, cards drawn}
        String[][] cases = {
            { tadeas + "|IsCommander;Giant Spider;Giant Spider;Giant Spider", "1" },
            { tadeas + ";Giant Spider;Silklash Spider;Grizzly Bears;Hill Giant", "1" },
            { tadeas + ";Giant Spider;Youthful Knight;Giant Spider", "2" },            // first strike damage, then the rest: twice
            { tadeas + ";Furnace of Rath;Gratuitous Violence;Giant Spider;Giant Spider;Giant Spider", "1" },   // damage changed on the way
            { tadeas + ";Archetype of Imagination;Beastmaster Ascension;Giant Spider;Giant Spider;Giant Spider", "1" },
            { tadeas + ";Toski, Bearer of Secrets;Giant Spider;Giant Spider", "5" },   // Toski's own words: one for each creature, and Tadeas' one
            { tadeas + ";Giant Spider;Vampire Nighthawk;Glistener Elf;Giant Spider", "1" },   // lifelink, deathtouch and poison among them
        };
        for (String[] c : cases) {
            int[] n = { -1, -1 };
            Bot you = new Bot(d -> {
                JsonObject st = d.getAsJsonObject("state");
                if (is(d, "attack")) {
                    n[0] = hand(st);
                    List<Integer> ids = new ArrayList<>();
                    for (JsonElement e : d.getAsJsonArray("options")) if (!e.getAsJsonObject().has("button")) ids.add(e.getAsJsonObject().get("id").getAsInt());
                    return pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
                }
                if (is(d, "priority") && phase(d).equals("MAIN2") && turn(d) == 1) { n[1] = hand(st); return concede(); }
                return turn(d) > 1 ? concede() : null;
            });
            play(BigNumberTests.board("p0life=20", "p0hand=", "p0battlefield=" + c[0], "p1life=60", "p1hand=", "p1battlefield=Island"), 60, new S("You", you), new S("Opponent", null));
            System.out.println("  " + c[0] + ": hand " + n[0] + " -> " + n[1]);
            if (n[0] < 0 || n[1] - n[0] != Integer.parseInt(c[1])) bad.add(c[0] + ": " + c[1] + " drawn, got " + (n[1] - n[0]));
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    /** Four players, your attackers divided: a card for each player hit, none for the one nobody attacked. */
    private static void pod(List<String> bad) throws Exception {
        for (int defenders = 1; defenders <= 3; defenders++) {
            int[] n = { -1, -1 };
            int hit = defenders;
            Bot you = new Bot(d -> {
                JsonObject st = d.getAsJsonObject("state");
                if (is(d, "attack")) {
                    n[0] = hand(st);
                    java.util.Map<Integer, Integer> of = new java.util.LinkedHashMap<>();   // each creature: the next player in turn
                    for (JsonElement e : d.getAsJsonArray("options")) {
                        JsonObject o = e.getAsJsonObject();
                        if (o.has("button") || !o.has("card")) continue;
                        int c = o.getAsJsonObject("card").get("id").getAsInt();
                        if (("Opp" + (c % hit + 1)).equals(ScriptPolicy.str(o, "defender"))) of.put(c, o.get("id").getAsInt());
                    }
                    List<Integer> ids = new ArrayList<>(of.values());
                    return pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
                }
                if (is(d, "priority") && phase(d).equals("MAIN2") && turn(d) == 1) { n[1] = hand(st); return concede(); }
                return turn(d) > 1 ? concede() : null;
            });
            List<String> b = new ArrayList<>(List.of("p0life=40", "p0hand=", "p0battlefield=Dhalsim, Pliable Pacifist|IsCommander;" + many("Giant Spider", 5)));
            for (int i = 1; i <= 3; i++) b.addAll(List.of("p" + i + "life=40", "p" + i + "hand=", "p" + i + "battlefield=Island", "p" + i + "library=" + many("Island", 20)));
            play(BigNumberTests.board(b.toArray(new String[0])), 60, new S("You", you), new S("Opp1", null), new S("Opp2", null), new S("Opp3", null));
            System.out.println("  Pod, " + hit + " attacked by six reach creatures: hand " + n[0] + " -> " + n[1]);
            if (n[1] - n[0] != hit) bad.add("pod: " + hit + " players hit, " + (n[1] - n[0]) + " drawn");
        }
    }

    private static void free() throws Exception {
        List<String> bad = new ArrayList<>();
        whyNot(bad);
        String tapped = "Island|Tapped;Mountain|Tapped;Island|Tapped";
        // {your free card, theirs, your commander on the battlefield, asked}
        String[][] cases = {
            { "Fierce Guardianship", "Divination", "Vivi Ornitier|IsCommander", "yes" },
            { "Fierce Guardianship", "Lightning Bolt", "Vivi Ornitier|IsCommander", "yes" },
            { "Fierce Guardianship", "Sol Ring", "Vivi Ornitier|IsCommander", "yes" },
            { "Deflecting Swat", "Lightning Bolt", "Vivi Ornitier|IsCommander", "yes" },
            { "Deflecting Swat", "Ancestral Recall", "Vivi Ornitier|IsCommander", "yes" },
            { "Fierce Guardianship", "Divination", "Vivi Ornitier", "no" },   // no commander: {2}{U}, and every land is tapped
            { "Fierce Guardianship", "Hill Giant", "Vivi Ornitier|IsCommander", "no" },   // a creature spell
        };
        for (String[] c : cases) {
            List<String> seen = new ArrayList<>();
            boolean[] cast = { false };
            JsonObject[] end = { null };
            Bot you = new Bot(d -> {
                if (turn(d) > 1) { if (end[0] == null) end[0] = d.getAsJsonObject("state").deepCopy(); return concede(); }
                if (is(d, "target") && cast[0]) { int o = opt(d, c[1]); return o >= 0 ? pick(d, o) : null; }
                if (!is(d, "priority") || stackEmpty(d)) return null;
                StringBuilder all = new StringBuilder();
                int o = -1;
                String cost = "";
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject x = e.getAsJsonObject();
                    if (!x.has("card") || !ScriptPolicy.str(x.getAsJsonObject("card"), "name").equals(c[0])) continue;
                    JsonObject y = x.deepCopy(); y.remove("card"); all.append(y);
                    if (!x.has("affordable") || x.get("affordable").getAsBoolean()) { o = x.get("id").getAsInt(); cost = ScriptPolicy.str(x, "cost"); }
                }
                if (System.getProperty("rep.all") != null) System.out.println("  Options " + all);
                if (!cast[0]) seen.add(ScriptPolicy.str(d, "stop") + (o < 0 ? " NOT OFFERED" : " " + cost));
                if (!cost.equals("{0}") || cast[0]) return null;
                cast[0] = true;
                return pick(d, o);
            });
            you.smartStops = true;
            play(BigNumberTests.board("activeplayer=p1", "p0life=20", "p0hand=" + c[0], "p0battlefield=" + c[2] + ";" + tapped, "p1life=20", "p1hand=" + c[1],
                    "p1battlefield=" + many("Island", 3) + ";" + many("Mountain", 4)), 60, new S("You", you), new S("Opponent", null));
            // cast for {0}, and it went to the graveyard; Fierce Guardianship: theirs did too, without its effect
            boolean asked = cast[0] && inGraveyard(end[0], "You", c[0]);
            System.out.println("  " + c[0] + " against " + c[1] + ", " + c[2] + ": " + seen + (asked ? ", cast and resolved" : ""));
            if (cast[0] && c[0].startsWith("Fierce") && !inGraveyard(end[0], "Opponent", c[1])) bad.add(c[1] + " was not countered");
            if (cast[0] && c[1].equals("Lightning Bolt") && c[0].startsWith("Fierce") && !end[0].toString().contains("Vivi Ornitier")) bad.add("the Bolt still hit");
            if (asked != c[3].equals("yes")) bad.add(c[0] + " against " + c[1] + " with " + c[2] + ": cast " + c[3] + ", got " + asked + " " + seen);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    /** What the card in hand says while there is nothing to counter, every land tapped. */
    private static void whyNot(List<String> bad) throws Exception {
        for (String c : new String[] { "Fierce Guardianship", "Deflecting Swat" }) {
            String[] why = { null };
            play(BigNumberTests.board("p0life=20", "p0hand=" + c, "p0battlefield=Vivi Ornitier|IsCommander;Island|Tapped;Mountain|Tapped", "p1life=20", "p1hand=", "p1battlefield=Island"), 60, new S("You", new Bot(d -> {
                if (!is(d, "priority")) return null;
                if (phase(d).equals("MAIN1")) why[0] = ScriptPolicy.str(player(d.getAsJsonObject("state"), "You").getAsJsonArray("hand").get(0).getAsJsonObject(), "cantCast");
                return concede();
            })), new S("Opponent", null));
            System.out.println("  " + c + ", nothing on the stack: " + why[0]);
            if (why[0] == null || why[0].contains("mana")) bad.add(c + " with nothing on the stack says: " + why[0]);
        }
    }

    private static boolean inGraveyard(JsonObject state, String who, String card) {
        if (state != null) for (JsonElement e : player(state, who).getAsJsonArray("graveyard")) if (card.equals(ScriptPolicy.str(e.getAsJsonObject(), "name"))) return true;
        return false;
    }

    private static void kept() throws Exception {
        List<String> bad = new ArrayList<>();
        String vivi = "Vivi Ornitier|Counters:P1P1=8", electro = "Electro, Assaulting Battery", hand = "Fierce Guardianship;Deflecting Swat";
        // {board, your settings, your hand, stops of your main phases when you use it, when you never do}
        String[][] cases = {
            { vivi + ";" + electro + ";Mountain", "", hand, "MAIN1 kept", "MAIN1 kept,MAIN2 kept" },
            { vivi + ";" + electro + ";Mountain", "'myStops':['MAIN2']", hand, "MAIN2 kept", "MAIN2 kept" },
            { "Vivi Ornitier;" + electro + ";Mountain", "", hand, "", "" },   // no power, no mana
            { vivi + ";" + electro + ";Mountain", "'myStops':[]", hand, "", "" },
            { vivi + ";" + electro + ";Mountain", "'myStops':['END_OF_TURN']", hand, "END_OF_TURN kept", "END_OF_TURN kept" },
            { vivi + ";Hill Giant;Mountain", "", hand, "", "" },       // nothing keeps the mana: it would be gone at once
            { electro + ";Mountain;Mountain", "", hand, "", "" },      // lands can wait for the end step before your turn (fb-0394)
            { vivi + ";" + electro + ";Mountain", "'endTurn':true", hand, "MAIN1 kept", "MAIN1 kept" },
        };
        for (String[] c : cases) for (boolean use : new boolean[] { true, false }) {
            List<String> stops = new ArrayList<>();
            int[] red = { 0 };   // on the opponent's turn
            boolean[] later = { false };
            Bot you = new Bot(d -> {
                JsonObject st = d.getAsJsonObject("state");
                if (turn(d) > 1) { if (!later[0]) red[0] = red(st); later[0] = true; return concede(); }
                if (ScriptPolicy.str(d, "kind").equals("divide")) {   // all of it red
                    JsonObject a = new JsonObject(), n = new JsonObject();
                    for (JsonElement e : d.getAsJsonArray("options")) if (ScriptPolicy.str(e.getAsJsonObject(), "label").toLowerCase().contains("red")) n.addProperty(e.getAsJsonObject().get("id").getAsString(), 8);
                    a.addProperty("seq", d.get("seq").getAsInt());
                    a.add("amounts", n);
                    return a;
                }
                if (!is(d, "priority") || !stackEmpty(d)) return null;
                String why = ScriptPolicy.str(d, "stop");
                if (turn(d) == 1 && red(st) == 0) stops.add(phase(d) + (why.contains("Vivi Ornitier") && why.contains("stays") ? " kept" : ""));
                if (!use) return null;
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (o.has("mana") && o.has("card") && ScriptPolicy.str(o.getAsJsonObject("card"), "name").equals("Vivi Ornitier")) return pick(d, o.get("id").getAsInt());
                }
                return null;
            }) {
                @Override public synchronized JsonObject onMessage(JsonObject m) {
                    if (m.has("state") && !later[0]) red[0] = red(m.getAsJsonObject("state"));
                    JsonObject r = super.onMessage(m);
                    if (r != null && r.has("smartStops") && !c[1].isEmpty()) for (var e : j("{" + c[1] + "}").entrySet()) if (!e.getKey().equals("endTurn") || turn(m) == 1) r.getAsJsonObject("smartStops").add(e.getKey(), e.getValue());
                    return r;
                }
            };
            you.smartStops = true;
            play(BigNumberTests.board("p0life=20", "p0hand=" + c[2], "p0battlefield=" + c[0], "p1life=20", "p1hand=", "p1battlefield=Island"), 60, new S("You", you), new S("Opponent", null));
            String got = String.join(",", stops), want = c[use ? 3 : 4];
            System.out.println("  " + c[0] + " " + c[1] + (use ? ", used" : ", never used") + ": [" + got + "], red mana " + red[0]);
            if (!got.equals(want)) bad.add(c[0] + " " + c[1] + (use ? ", used" : ", never used") + ": stops [" + want + "], got [" + got + "]");
            if (use && !want.isEmpty() && red[0] != 8) bad.add(c[0] + ": eight red mana stays, got " + red[0]);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static int red(JsonObject state) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\"R\":(\\d+)").matcher(player(state, "You").toString());
        int n = 0;
        while (m.find()) n = Math.max(n, Integer.parseInt(m.group(1)));
        return n;
    }

    private static int count(JsonObject state, String zone, String card) {
        int n = 0;
        if (state != null && player(state, "You").has(zone)) for (JsonElement e : player(state, "You").getAsJsonArray(zone)) if (card.equals(ScriptPolicy.str(e.getAsJsonObject(), "name"))) n++;
        return n;
    }

    private static void left() throws Exception {
        List<String> bad = new ArrayList<>();
        // {what returns it, what dies, how you answer, on the battlefield, in hand}
        String[][] cases = {
            { "Athreos, God of Passage", "Reassembling Skeleton", "", "0", "1" },
            { "Athreos, God of Passage", "Reassembling Skeleton", "Reassembling Skeleton", "1", "0" },
            { "Athreos, God of Passage", "Grizzly Bears", "Makeshift Mannequin", "1", "0" },
            { "Pia's Revolution", "Ornithopter", "", "0", "1" },
            { "Pia's Revolution", "Ornithopter", "Makeshift Mannequin", "1", "0" },
        };
        for (String[] c : cases) {
            JsonObject[] end = { null };
            int[] n = { 0, 0 };
            Bot you = new Bot(d -> {
                JsonObject st = d.getAsJsonObject("state");
                if (turn(d) > 1) return concede();
                if (is(d, "target")) { int o = opt(d, "Opponent"); if (o < 0) o = opt(d, c[1]); return o >= 0 ? pick(d, o) : null; }
                if (!is(d, "priority")) { int o = opt(d, c[1]); return o >= 0 && ScriptPolicy.str(d, "kind").equals("select") ? pick(d, o) : null; }
                if (stackEmpty(d)) {
                    if (n[0] == 0) { int o = opt(d, "Viscera Seer"); if (o >= 0) { n[0]++; return pick(d, o); } return null; }
                    end[0] = st.deepCopy();
                    return concede();
                }
                boolean trigger = st.getAsJsonArray("stack").toString().contains(c[0]);
                if (trigger && n[1] == 0 && !c[2].isEmpty()) { int o = opt(d, c[2]); if (o >= 0) { n[1]++; return pick(d, o); } }
                return null;
            });
            play(BigNumberTests.board("p0life=20", "p0hand=" + (c[2].startsWith("Make") ? c[2] : ""), "p0battlefield=" + c[0] + ";Viscera Seer;" + c[1] + ";" + many("Swamp", 5), "p1life=2", "p1hand=", "p1battlefield=Island"), 60,
                    new S("You", you), new S("Opponent", null));
            int b = count(end[0], "battlefield", c[1]), h = count(end[0], "hand", c[1]);
            System.out.println("  " + c[0] + ", " + c[1] + " dies" + (c[2].isEmpty() ? "" : ", answered with " + c[2] + " (" + n[1] + ")") + ": battlefield " + b + ", hand " + h);
            if (b != Integer.parseInt(c[3]) || h != Integer.parseInt(c[4]) || n[1] != (c[2].isEmpty() ? 0 : 1)) bad.add(String.join(" / ", c) + ": got " + b + " and " + h + ", answers " + n[1]);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void sylvan() throws Exception {
        List<String> bad = new ArrayList<>();
        // {your life, what you say about Island and about Mountain, the two that go back in this order, your hand, your life after, questions}
        String[][] cases = {
            { "20", "Yes", "Yes", "", "Island,Mountain,Shock", "12", "2" },
            { "20", "Yes", "No", "Mountain", "Island,Shock", "16", "2" },
            { "20", "No", "Yes", "Island", "Mountain,Shock", "16", "2" },
            { "20", "No", "No", "Island,Mountain", "Shock", "20", "2" },
            { "20", "No", "No", "Mountain,Island", "Shock", "20", "2" },
            { "7", "Yes", "Yes", "Mountain", "Island,Shock", "3", "1" },   // three life can't pay for the second one
        };
        for (String[] c : cases) {
            List<String> said = new ArrayList<>(), hand = new ArrayList<>(), top = new ArrayList<>();
            int[] life = { -1 };
            Bot[] me = { null };
            Bot you = me[0] = new Bot(d -> {
                if (turn(d) < 3) return null;
                String kind = ScriptPolicy.str(d, "kind"), ask = ScriptPolicy.str(d, "prompt");
                if (is(d, "priority")) {
                    if (!phase(d).startsWith("MAIN")) return null;
                    JsonObject p = player(d.getAsJsonObject("state"), "You");
                    for (JsonElement e : p.getAsJsonArray("hand")) hand.add(ScriptPolicy.str(e.getAsJsonObject(), "name"));
                    life[0] = p.get("life").getAsInt();
                    var lib = Decider.forChannel(me[0].server).game().getPlayers().get(0).getCardsIn(forge.game.zone.ZoneType.Library);
                    for (int i = 0; i < 2; i++) top.add(lib.get(i).getName());
                    return concede();
                }
                if (kind.equals("select")) return pick(d, opt(d, "Island"), opt(d, "Mountain"));
                if (kind.equals("confirm") && ask.startsWith("Sylvan Library: pay 4 life")) {
                    String card = d.has("card") ? ScriptPolicy.str(d.getAsJsonObject("card"), "name") : "no card";
                    said.add(card);
                    if (!ask.contains("keep " + card + "?") || !d.has("important")) bad.add("the question names and shows the card: " + ask);
                    return pick(d, opt(d, c[card.equals("Island") ? 1 : 2]));
                }
                if (kind.equals("confirm")) return pick(d, opt(d, "Yes"));
                String[] back = c[3].split(",");
                if (back.length == 2 && opt(d, back[0]) >= 0) { said.add(kind); return order(d, opt(d, back[0]), opt(d, back[1])); }
                return null;
            });
            play(BigNumberTests.board("p0life=" + c[0], "p0hand=", "p0battlefield=Sylvan Library;Badlands", "p0library=Island;Mountain;Shock;Opt;Forest;Forest;Forest", "p1life=20", "p1hand=", "p1battlefield=Island"), 60, new S("You", you), new S("Opponent", null));
            hand.sort(null);
            int back = c[3].isEmpty() ? 0 : c[3].split(",").length;
            String got = String.join(",", top.subList(0, Math.min(back, top.size())));
            long asked = said.stream().filter(x -> x.equals("Island") || x.equals("Mountain")).count();
            System.out.println("  Library, life " + c[0] + ", " + c[1] + " and " + c[2] + ": asked " + said + ", hand " + hand + ", on top " + top + ", life " + life[0]);
            if (!got.equals(c[3]) || !String.join(",", hand).equals(c[4]) || life[0] != Integer.parseInt(c[5]) || asked != Integer.parseInt(c[6]))
                bad.add(String.join(" / ", c) + ": got top " + got + ", hand " + hand + ", life " + life[0] + ", " + said);
        }
        // an AI with the Library: its turns go on, it puts the two worst cards back and keeps its life
        int[] ai = { -1, -1, -1 };
        Bot you = new Bot(d -> {
            if (turn(d) < 5) return null;
            JsonObject p = player(d.getAsJsonObject("state"), "Opponent");
            ai[0] = p.get("life").getAsInt();
            ai[1] = p.get("handSize").getAsInt();
            ai[2] = turn(d);
            return is(d, "priority") ? concede() : null;
        });
        play(BigNumberTests.board("p0life=20", "p0hand=", "p0battlefield=Island", "p1life=20", "p1hand=", "p1battlefield=Sylvan Library", "p1library=" + many("Shivan Dragon", 20)), 90, new S("You", you), new S("Opponent", null));
        System.out.println("  Library of the AI, turn " + ai[2] + ": life " + ai[0] + ", hand " + ai[1]);
        if (ai[2] < 5 || ai[0] != 20 || ai[1] != 2) bad.add("the AI's Library after two of its turns: life " + ai[0] + ", hand " + ai[1] + ", turn " + ai[2]);
        check(bad.isEmpty(), String.valueOf(bad));
    }

    /** The order of the cards that go back: the first one named ends on top. */
    private static JsonObject order(JsonObject d, int first, int second) { return pick(d, first, second); }

    /** fb-0428 (Ragnarok with Vanille's picture): the set and number of a melded permanent are one half's, and "melded" says so; the halves aren't marked. */
    private static void melded() throws Exception {
        JsonObject[] seen = { null, null };
        boolean[] used = { false };
        Bot you = new Bot(d -> {
            for (JsonElement e : player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) {
                String n = ScriptPolicy.str(e.getAsJsonObject(), "name");
                if (n.equals("Hanweir Battlements")) seen[0] = e.getAsJsonObject().deepCopy();
                if (n.startsWith("Hanweir, the")) seen[1] = e.getAsJsonObject().deepCopy();
            }
            if (!is(d, "priority")) return null;
            if (!used[0]) { used[0] = true; return pick(d, opt(d, "then meld them")); }
            return stackEmpty(d) ? concede() : null;
        });
        play(BigNumberTests.board("p0life=20", "p0hand=", "p0battlefield=Hanweir Battlements;Hanweir Garrison;" + many("Mountain", 5), "p1life=20", "p1hand=", "p1battlefield=Island"), 60, new S("You", you), new S("Opponent", null));
        check(seen[0] != null && !seen[0].has("melded"), "a half isn't marked: " + seen[0]);
        check(seen[1] != null, "they melded");
        check(seen[1].has("melded") && seen[1].has("set") && seen[1].has("collectorNumber"), "the melded land creature is marked and has its half's printing: " + seen[1]);
        System.out.println("  " + ScriptPolicy.str(seen[1], "name") + ": " + seen[1].get("set") + " " + seen[1].get("collectorNumber") + " melded " + seen[1].get("melded"));
    }

    /**
     * fb-0426 (Mirror Entity for X = 0 as a board wipe of your own: "Not enough mana"): with no mana left the button says that X can only
     * be 0 and is marked, the X question takes 0, and the ability resolves. A spell or ability that needs mana besides X isn't marked.
     */
    private static void xIsZero() throws Exception {
        // battlefield, hand, what is used, marked, the words on it (null: not looked at), what is gone from your battlefield afterwards
        Object[][] cases = {
            { "Mirror Entity;Grizzly Bears", "", "Mirror Entity", true, "X can only be 0 right now", "Mirror Entity;Grizzly Bears" },
            { "Mirror Entity;Grizzly Bears;Plains;Plains", "", "Mirror Entity", false, null, "Mirror Entity;Grizzly Bears" },
            { "Pernicious Deed;Grizzly Bears", "", "Pernicious Deed", true, "X can only be 0 right now", "Pernicious Deed" },
            { "Helix Pinnacle", "", "Helix Pinnacle", true, "X can only be 0 right now", "" },
            { "Steel Hellkite", "", "Destroy each nonland permanent", true, "X can only be 0 right now", "" },
            { "Steel Hellkite", "", "+1/+0", false, null, null },
            { "Grizzly Bears", "Hangarback Walker", "Hangarback Walker", true, null, "" },
            { "Grizzly Bears", "Chalice of the Void", "Chalice of the Void", false, null, "" },
            { "Grizzly Bears;Swamp;Swamp", "Black Sun's Zenith", "Black Sun's Zenith", true, null, "" },
            { "Grizzly Bears;Swamp", "Black Sun's Zenith", "Black Sun's Zenith", false, null, null },
        };
        StringBuilder bad = new StringBuilder();
        for (Object[] c : cases) {
            boolean[] used = { false };
            JsonObject[] offer = { null };
            String[] after = { null }, x = { null };
            Bot you = new Bot(d -> {
                if (is(d, "priority")) {
                    if (!used[0]) {
                        used[0] = true;
                        int i = opt(d, (String) c[2]);
                        if (i >= 0) offer[0] = d.getAsJsonArray("options").get(i).getAsJsonObject();
                        return i < 0 || c[5] == null ? concede() : pick(d, i);
                    }
                    if (!stackEmpty(d)) return null;
                    after[0] = String.valueOf(player(d.getAsJsonObject("state"), "You").get("battlefield"));
                    return concede();
                }
                if (is(d, "number")) {
                    x[0] = String.valueOf(d.get("min"));
                    return opt(d, "0") >= 0 ? pick(d, opt(d, "0")) : BoardsQaTests.number(d, 0);
                }
                return null;
            });
            play(BigNumberTests.board("p0life=20", "p0hand=" + c[1], "p0battlefield=" + c[0], "p1life=20", "p1hand=", "p1battlefield=Hill Giant;Island"), 60, new S("You", you), new S("Opponent", null));
            String why = "";
            if (offer[0] == null) why = "not offered";
            else {
                if (offer[0].has("zero") != (Boolean) c[3]) why += " marked " + offer[0].has("zero");
                if (c[4] != null && !c[4].equals(offer[0].has("reason") ? offer[0].get("reason").getAsString() : "")) why += " says " + offer[0].get("reason");
                if (c[5] != null && after[0] == null) why += " never resolved";
                else if (c[5] != null) for (String gone : ((String) c[5]).split(";")) if (!gone.isEmpty() && after[0].contains("\"" + gone + "\"")) why += " " + gone + " is still there";
                if (c[5] != null && x[0] == null) why += " X was never asked";
            }
            System.out.println("  " + c[2] + " with " + c[0] + ": " + (why.isEmpty() ? "good" : why));
            if (!why.isEmpty()) bad.append("\n    ").append(c[2]).append(" with ").append(c[0]).append(":").append(why);
        }
        LiveTests.check(bad.length() == 0, "X = 0 can be chosen with no mana left:" + bad);
    }

    /**
     * fb-0425 (Yawgmoth, Thran Physician: the creature aimed at was then sacrificed, so the ability did nothing): the first question
     * is marked when a sacrifice follows that could be one of its targets, and the second says which creature is already the target.
     */
    private static void targetAndSacrifice() throws Exception {
        // board, hand, what is used, what it is aimed at, a sacrifice is announced, the words at the sacrifice (null: none of them)
        Object[][] cases = {
            { "Yawgmoth, Thran Physician", "", "Yawgmoth", "Bloated Contaminator", true, "Bloated Contaminator is the target: if you sacrifice it, the ability does nothing." },
            { "Yawgmoth, Thran Physician", "", "Yawgmoth", "Hill Giant", true, null },
            { "Goblin Bombardment", "", "Goblin Bombardment", "Bloated Contaminator", true, "Bloated Contaminator is the target: if you sacrifice it, the ability does nothing." },
            { "Mountain;Mountain", "Fling", "Fling", "Bloated Contaminator", true, "Bloated Contaminator is the target: if you sacrifice it, the spell does nothing." },
            { "Prodigal Sorcerer", "", "Prodigal Sorcerer", "Bloated Contaminator", false, null },
            { "Mogg Fanatic", "", "Mogg Fanatic", "Bloated Contaminator", false, null },
            { "Sylvan Safekeeper;Forest", "", "Sylvan Safekeeper", "Bloated Contaminator", false, null },
        };
        StringBuilder bad = new StringBuilder();
        for (Object[] c : cases) {
            String use = (String) c[2], aim = (String) c[3];
            boolean[] used = { false }, seen = { false, false };
            String[] sacrifice = { null };
            Bot you = new Bot(d -> {
                if (is(d, "priority")) {
                    if (!used[0] && opt(d, use) >= 0) { used[0] = true; return pick(d, opt(d, use)); }
                    return used[0] && stackEmpty(d) ? concede() : null;
                }
                if (is(d, "target")) { seen[0] = true; seen[1] = d.has("sacrificeNext"); return pick(d, opt(d, aim)); }
                if (is(d, "select") && d.get("prompt").getAsString().contains("to sacrifice")) { sacrifice[0] = d.get("prompt").getAsString(); return pick(d, opt(d, use.contains("Safekeeper") ? "Forest" : "Grizzly Bears")); }
                return null;
            });
            play(BigNumberTests.board("p0life=20", "p0hand=" + c[1], "p0battlefield=" + c[0] + ";Bloated Contaminator;Grizzly Bears", "p1life=20", "p1hand=", "p1battlefield=Hill Giant;Island"), 60, new S("You", you), new S("Opponent", null));
            System.out.println("  " + use + " at " + aim + ": marked " + seen[1] + ", then: " + (sacrifice[0] == null ? "no question" : sacrifice[0].substring(sacrifice[0].lastIndexOf('\n') + 1)));
            String words = (String) c[5];
            boolean said = sacrifice[0] != null && sacrifice[0].contains("if you sacrifice");
            if (!seen[0] || seen[1] != (Boolean) c[4] || (words == null ? said : sacrifice[0] == null || !sacrifice[0].contains("\n" + words))) bad.append("\n    ").append(use).append(" at ").append(aim).append(": ").append(seen[1]).append(" / ").append(sacrifice[0]);
        }
        LiveTests.check(bad.length() == 0, "the target and the sacrifice are told apart:" + bad);
    }

    private static void modes() throws Exception {
        List<String> bad = new ArrayList<>();
        String cards = "Izzet Charm;Boros Charm;Dimir Charm;Retreat to Kazandu;Cryptic Command;Kolaghan's Command;Abzan Charm";
        // the opponent's board: nothing, one creature you can't target, creatures, a full table
        for (String theirs : new String[] { "Island", "Island;Gladecover Scout", "Island;Hill Giant;Grizzly Bears|Tapped;Sol Ring", "Island;" + many("Hill Giant", 1000) }) {
            StringBuilder said = new StringBuilder();
            long[] ms = { -1 };
            Bot[] me = { null };
            Bot you = me[0] = new Bot(d -> {
                if (!is(d, "priority") || ms[0] >= 0) return is(d, "priority") ? concede() : null;
                forge.game.Game game = Decider.forChannel(me[0].server).game();
                forge.game.player.Player p = game.getPlayers().get(0);
                List<forge.game.card.Card> all = new ArrayList<>(p.getCardsIn(forge.game.zone.ZoneType.Hand));
                p.getCardsIn(forge.game.zone.ZoneType.Battlefield).forEach(all::add);
                for (forge.game.card.Card c : all) {
                    List<forge.game.spellability.SpellAbility> charms = new ArrayList<>();
                    for (forge.game.spellability.SpellAbility sa : c.getSpellAbilities()) if (sa.getApi() == forge.game.ability.ApiType.Charm) charms.add(sa);
                    for (forge.game.trigger.Trigger t : c.getTriggers()) if (t.ensureAbility() != null && t.getOverridingAbility().getApi() == forge.game.ability.ApiType.Charm) charms.add(t.getOverridingAbility());
                    for (forge.game.spellability.SpellAbility sa : charms) {
                        sa.setActivatingPlayer(p);
                        List<String> want = new ArrayList<>(), got = new ArrayList<>();
                        for (forge.game.spellability.AbilitySub m : sa.getAdditionalAbilityList("Choices"))
                            if (!m.usesTargeting() || m.getMinTargets() == 0 || m.getTargetRestrictions().getNumCandidates(m) > 0) want.add(m.getDescription());
                        for (forge.game.spellability.AbilitySub m : forge.game.ability.effects.CharmEffect.makePossibleOptions(sa)) got.add(m.getDescription());
                        said.append(c.getName()).append(' ').append(got.size()).append(", ");
                        if (!got.equals(want)) bad.add(c.getName() + ": modes " + want + ", got " + got);
                    }
                    if (c.getName().equals("Retreat to Kazandu")) {
                        long t = System.currentTimeMillis();
                        for (int i = 0; i < 40; i++) c.getAbilityText();
                        ms[0] = System.currentTimeMillis() - t;
                    }
                }
                return concede();
            });
            play(BigNumberTests.board("p0life=99999", "p0hand=" + cards.replace("Retreat to Kazandu;", ""), "p0battlefield=Retreat to Kazandu", "p1life=20", "p1hand=", "p1battlefield=" + theirs), 60, new S("You", you), new S("Opponent", null));
            System.out.println("  Beside " + theirs.substring(0, Math.min(50, theirs.length())) + ": " + said + "the text 40 times in " + ms[0] + " ms");
            if (said.length() == 0) bad.add("no modal card looked at");
            if (ms[0] < 0 || ms[0] > 300) bad.add("the text 40 times took " + ms[0] + " ms");
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void pile() throws Exception {
        String lands = many("Forest", Integer.getInteger("pile.lands", 40));
        String[] boards = { many("Scute Swarm", 25), "Avenger of Zendikar;Rampaging Baloths;Tireless Tracker;Courser of Kruphix;Retreat to Kazandu;" + many("Scute Swarm", 20),
            many("Scute Swarm;Rampaging Baloths", 13) };
        if (Integer.getInteger("pile.only") != null) boards = new String[] { boards[Integer.getInteger("pile.only")] };
        for (String b : boards) {
            long[] t = { 0, 0, 0, 0, 0 };   // began, ended, questions, messages, most on the stack
            boolean[] cast = { false };
            TreeMap<String, Integer> asked = new TreeMap<>();
            Bot you = new Bot(d -> {
                if (cast[0] && !stackEmpty(d)) { t[2]++; asked.merge(ScriptPolicy.str(d, "kind") + " " + ScriptPolicy.str(d, "prompt").replaceAll("\\d+", "#"), 1, Integer::sum); }
                if (!is(d, "priority")) return null;
                if (!cast[0] && opt(d, "Cast Splendid Reclamation") >= 0) { cast[0] = true; t[0] = System.currentTimeMillis(); return pick(d, opt(d, "Cast Splendid Reclamation")); }
                if (cast[0] && stackEmpty(d)) { t[1] = System.currentTimeMillis(); return concede(); }
                return null;
            }) {
                @Override public synchronized JsonObject onMessage(JsonObject m) {
                    if (cast[0] && t[1] == 0) t[3]++;
                    StackPack.unpackAny(m);
                    if (m.has("state")) t[4] = Math.max(t[4], m.getAsJsonObject("state").getAsJsonArray("stack").size());
                    JsonObject a = super.onMessage(m);
                    if (a != null) { a.addProperty("packStack", true); a.addProperty("packCards", true); }
                    return a;
                }
            };
            you.smartStops = true;
            JsonObject r = play(BigNumberTests.board("p0life=20", "p0hand=Splendid Reclamation", "p0graveyard=" + lands, "p0battlefield=" + many("Forest", 7) + ";" + b, "p1life=20", "p1hand=", "p1battlefield=Island"),
                    400, new S("You", you), new S("Opponent", null));
            TreeMap<String, Integer> kinds = new TreeMap<>();
            for (JsonElement e : player(you.lastState, "You").getAsJsonArray("battlefield")) kinds.merge(ScriptPolicy.str(e.getAsJsonObject(), "name"), 1, Integer::sum);
            System.out.println("  " + b.substring(0, Math.min(90, b.length())) + ": " + (t[1] == 0 ? "NOT FINISHED" : (t[1] - t[0]) + " ms") + ", " + t[2] + " questions, " + t[3] + " messages, up to " + t[4] + " on the stack; "
                    + kinds + " " + r.get("stoppedBy") + " asked " + asked);
        }
    }
}
