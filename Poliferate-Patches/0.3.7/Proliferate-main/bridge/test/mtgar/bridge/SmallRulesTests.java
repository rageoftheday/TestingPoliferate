// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.Bot;
import static mtgar.bridge.BoardsQaTests.concede;
import static mtgar.bridge.BoardsQaTests.count;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.j;
import static mtgar.bridge.BoardsQaTests.many;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.phase;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.sourceName;
import static mtgar.bridge.BoardsQaTests.stackEmpty;
import static mtgar.bridge.BoardsQaTests.turn;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.google.gson.JsonObject;
import forge.game.GameType;
import mtgar.bridge.HuntStopsTests.Seat;

/**
 * 0.3.6, small open player reports of Dec 21-24, 2026, each looked at in every way a player can get there:
 *   flipEveryWay   fb-0286 Ajani, Nacatl Pariah and fb-0295 Sephiroth, Fabled SOLDIER: turned over with Smart stops, Resolve all, End turn,
 *                  "always let it resolve", several deaths on the stack, combat, an opponent's turn and a board wipe
 *   kaneAttacks    fb-0044 Magus Lucea Kane: tapped for her ability, untapped again before combat, can attack
 *   bootsHexproof  fb-0007 Path to Exile and Swiftfoot Boots: never aimed at the wearer, and it does nothing when the Boots come on in response
 *   whiteBlocks    fb-0288 Animar, Soul of Elements: no white or black creature is ever offered as his blocker, and the AI finds none
 *   alchemyNinjas  fb-0099 A-Satoru Umezawa, A-Thousand-Faced Shadow and the paper ones: ninjutsu after blocks, on default stops
 *   convokeCounter fb-0320 a counterspell with convoke or improvise on an opponent's turn, paid with creatures (new ones too) or artifacts
 *   atreusKratos   fb-0327 Atreus and Kratos as commanders of a four-player game, the fifth experience counter from this turn's attack: five cards
 */
final class SmallRulesTests {
    private SmallRulesTests() {}

    static final String[][] TESTS = { {"flipEveryWay", "always"}, {"flipTheirTurn", "always"}, {"kaneAttacks", "always"},
        {"bootsHexproof", "always"}, {"whiteBlocks", "always"}, {"alchemyNinjas", "always"}, {"convokeCounter", "always"}, {"atreusKratos", "always"} };

    static void run(String name) throws Exception {
        switch (name) {
            case "flipEveryWay" -> flipEveryWay();
            case "flipTheirTurn" -> flipTheirTurn();
            case "kaneAttacks" -> kaneAttacks();
            case "bootsHexproof" -> bootsHexproof();
            case "whiteBlocks" -> whiteBlocks();
            case "alchemyNinjas" -> alchemyNinjas();
            case "convokeCounter" -> convokeCounter();
            case "atreusKratos" -> atreusKratos();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static final String LANDS = ";" + many("Swamp", 3) + ";" + many("Mountain", 5);
    private static final String CAT = "T:w_2_1_cat_warrior", AJANI = "Ajani, Nacatl Pariah", SEPH = "Sephiroth, Fabled SOLDIER";

    private static JsonObject with(JsonObject answer, String settings) {
        JsonObject s = j("{'enabled':true,'oppPace':'off'}");
        for (var e : j(settings).entrySet()) s.add(e.getKey(), e.getValue());
        answer.add("smartStops", s);
        return answer;
    }

    /** Yes to Ajani's offer, the opponent for Sephiroth's life loss; anything of yours that is named for a sacrifice or a target. */
    private static JsonObject flips(JsonObject d, int[] asked, boolean[] turned, String fodder) {
        if (d.getAsJsonObject("state").toString().contains("Ajani, Nacatl Avenger\"") || d.getAsJsonObject("state").toString().contains("Sephiroth, One-Winged Angel\"")) turned[0] = true;
        if (is(d, "confirm") && (ScriptPolicy.str(d, "prompt") + sourceName(d)).contains("Ajani")) { asked[0]++; return pick(d, Math.max(0, opt(d, "Yes"))); }
        if (!is(d, "target") && !is(d, "select") && !is(d, "choose") || ScriptPolicy.str(d, "prompt").toLowerCase().contains("order")) return null;
        for (String n : new String[] { "Opponent", fodder }) if (opt(d, n) >= 0) return pick(d, opt(d, n));
        return null;
    }

    /** Your own turn: each way to lose the creatures, with each button and setting that lets things pass. */
    static void flipEveryWay() throws Exception {
        String[][] rows = {   // title, how (an ability used n times, or a card), settings sent before, sent with the last use
            { "Smart, one at a time", "one", "{}", "{}" }, { "all on the stack", "stack", "{}", "{}" },
            { "Resolve all", "stack", "{}", "{'resolveAll':true}" }, { "End turn", "stack", "{}", "{'endTurn':true}" },
            { "always resolve", "one", "{'yieldTo':['Ajani, Nacatl Pariah','Sephiroth, Fabled SOLDIER','Goblin Bombardment']}", "" },
            { "always resolve, all on the stack", "stack", "{'yieldTo':['Ajani, Nacatl Pariah','Sephiroth, Fabled SOLDIER','Goblin Bombardment']}", "" },
            { "a wipe", "Pyroclasm", "{}", "{}" }, { "a wipe, End turn", "Pyroclasm", "{}", "{'endTurn':true}" }, { "a wipe, Resolve all", "Pyroclasm", "{}", "{'resolveAll':true}" },
        };
        List<String> bad = new ArrayList<>();
        for (String hero : new String[] { AJANI, SEPH }) for (String extra : new String[] { "", ";Fervor;Glorious Anthem" }) for (String[] w : rows) {
            boolean ajani = hero.equals(AJANI), card = w[1].equals("Pyroclasm");
            if (card && !extra.isEmpty()) continue;   // with the Anthem nothing dies
            int[] asked = { 0 }, used = { 0 };
            int uses = card ? 1 : ajani ? 2 : 4;
            boolean[] turned = { false }, sent = { false };
            Seat[] me = { null };
            Seat you = me[0] = new Seat("{}", d -> {
                JsonObject a = flips(d, asked, turned, ajani ? "Cat Warrior" : "Raging Goblin");
                if (a != null || !is(d, "priority")) return a;
                if (turn(d) > 1) return concede();
                if (!w[2].equals("{}")) { me[0].extra.add("yieldTo", sent[0] ? j(w[2]).get("yieldTo") : new com.google.gson.JsonArray()); if (!sent[0]) { sent[0] = true; return with(pick(d, take(d, used)), "{'yieldTo':[],'hold':true}"); } }
                if (used[0] >= uses || !w[1].equals("stack") && !stackEmpty(d)) return null;
                int o = opt(d, card ? "Cast Pyroclasm" : "Goblin Bombardment");
                if (o < 0) return null;
                used[0]++;
                return with(pick(d, o), used[0] == uses && !w[3].isEmpty() ? w[3] : w[1].equals("stack") ? "{'hold':true" + (w[2].equals("{}") ? "}" : "," + w[2].substring(1)) : w[2]);
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0hand=Pyroclasm", "p0battlefield=" + hero + "|Counters:P1P1=4;Goblin Bombardment;" + (ajani ? many(CAT, 4) : many("Raging Goblin", 6)) + extra + LANDS), null, GameType.Constructed, 2, you, HuntStopsTests.bot());
            String line = hero + extra + ", " + w[0] + ": used " + used[0] + ", asked " + asked[0] + ", turned over " + turned[0];
            System.out.println("  FLIP " + line);
            if (used[0] < uses || !turned[0] || ajani && asked[0] == 0) bad.add(line);
        }
        check(bad.isEmpty(), "turned over: " + bad);
    }

    private static int take(JsonObject d, int[] used) { used[0]++; return Math.max(0, opt(d, "Goblin Bombardment")); }

    /** An opponent's turn: their removal, their wipe, and your block; and your own attack. */
    static void flipTheirTurn() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String hero : new String[] { AJANI, SEPH }) for (String how : new String[] { "Shock", "Pyroclasm", "your block", "your attack" }) for (String settings : new String[] { "{}", "{'resolveAll':true}", "{'autoEndTurn':false}", "{'enabled':false}" }) {
            boolean ajani = hero.equals(AJANI);
            if (!ajani && how.equals("Shock")) continue;   // one death only
            String mine = ajani ? "Cat Warrior" : "Raging Goblin";
            int[] asked = { 0 };
            boolean[] turned = { false };
            Seat you = new Seat(settings, d -> {
                JsonObject a = flips(d, asked, turned, mine);
                if (a != null) return a;
                if (turn(d) > 2) return concede();
                if (is(d, "attack") && how.equals("your attack")) return pick(d, all(d, mine, 9));
                if (is(d, "block") && how.equals("your block")) return pick(d, blocks(d, mine));
                return null;
            });
            Function<JsonObject, JsonObject> cast = HuntStopsTests.casts(how + ">" + mine);
            Bot foe = new Bot(d -> {
                if (is(d, "block")) return how.equals("your attack") ? pick(d, blocks(d, "Craw Wurm")) : null;
                if (is(d, "attack")) return how.equals("your block") ? pick(d, all(d, "Craw Wurm", 9)) : null;
                return turn(d) == 2 ? cast.apply(d) : null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=" + hero + "|Counters:P1P1=4;Island;Island;" + (ajani ? CAT + ";" + CAT : many("Raging Goblin", 4)),
                    "p1hand=" + (how.startsWith("your") ? "" : how), "p1battlefield=" + many("Craw Wurm", 4) + ";" + many("Mountain", 4)), null, GameType.Constructed, 3, you, foe);
            String line = hero + ", " + how + ", " + settings + ": asked " + asked[0] + ", turned over " + turned[0];
            System.out.println("  FLIP " + line);
            if (!turned[0] || ajani && asked[0] == 0) bad.add(line);
        }
        check(bad.isEmpty(), "turned over: " + bad);
    }

    /** Up to max options with this in their label. */
    private static int[] all(JsonObject d, String label, int max) {
        List<Integer> ids = new ArrayList<>();
        for (var e : d.getAsJsonArray("options")) if (ids.size() < max && ScriptPolicy.str(e.getAsJsonObject(), "label").startsWith(label)) ids.add(e.getAsJsonObject().get("id").getAsInt());
        return ids.stream().mapToInt(Integer::intValue).toArray();
    }

    /** Every creature with this name blocks another attacker. */
    private static int[] blocks(JsonObject d, String name) {
        List<Integer> ids = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (var e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            String[] both = ScriptPolicy.str(o, "label").split(" blocks ");
            if (both.length < 2 || !both[0].startsWith(name)) continue;
            String b = o.has("card") ? "b" + o.getAsJsonObject("card").get("id") : both[0], at = "a" + (o.has("attacker") ? o.get("attacker").toString() : both[1]);
            if (used.contains(b) || used.contains(at)) continue;
            used.add(b); used.add(at);
            ids.add(o.get("id").getAsInt());
        }
        return ids.stream().mapToInt(Integer::intValue).toArray();
    }

    /** fb-0044: tapped for mana (used for an X spell or not), untapped by hand before combat: she is asked for as an attacker and attacks. */
    static void kaneAttacks() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String zone : new String[] { "", "|IsCommander" }) for (String how : new String[] { "tapped only", "X spell", "copied untap", "auto end", "undone" }) {
            int[] step = { 0 };
            boolean[] undone = { false }, attacked = { false };
            List<String> log = new ArrayList<>();
            Seat you = new Seat(how.equals("auto end") ? "{'autoEndTurn':true}" : "{'autoEndTurn':false}", d -> {
                if (turn(d) > 1) return concede();
                if (is(d, "attack")) {
                    int o = opt(d, "Magus Lucea Kane");
                    log.add("attack asked, Kane " + (o >= 0));
                    if (o < 0) return null;
                    attacked[0] = true;
                    return pick(d, o);
                }
                if (is(d, "number")) return BoardsQaTests.number(d, 1);
                if (!is(d, "priority")) {
                    for (var e : d.getAsJsonArray("options")) if (ScriptPolicy.str(e.getAsJsonObject(), "label").equals("Opponent")) return pick(d, e.getAsJsonObject().get("id").getAsInt());
                    return opt(d, "Magus Lucea Kane") >= 0 ? pick(d, opt(d, "Magus Lucea Kane")) : null;
                }
                if (!stackEmpty(d) || !phase(d).equals("MAIN1")) return null;
                String[] plays = how.equals("X spell") ? new String[] { "Magus Lucea Kane", "Cast Blaze", "Kiora's Follower" } : how.equals("undone") ? new String[] { "Magus Lucea Kane" } : how.equals("copied untap") ? new String[] { "Magus Lucea Kane", "Cast Refocus" } : new String[] { "Magus Lucea Kane", "Kiora's Follower" };
                if (step[0] >= plays.length) {
                    if (!how.equals("undone") || undone[0]) return null;
                    undone[0] = true;
                    log.add("undo " + d.get("undo"));
                    return j("{'undo':true}");
                }
                int o = -1;
                for (var e : d.getAsJsonArray("options")) if (o < 0 && ScriptPolicy.str(e.getAsJsonObject(), "label").contains(plays[step[0]])) o = e.getAsJsonObject().get("id").getAsInt();
                log.add(plays[step[0]] + " " + (o >= 0));
                if (o < 0) return null;
                step[0]++;
                return pick(d, o);
            });
            String kane = "Magus Lucea Kane" + zone;
            HuntStopsTests.go(HuntStopsTests.board(2, "p0hand=Blaze;Refocus", "p0battlefield=" + kane + ";Kiora's Follower;" + many("Mountain", 3) + ";" + many("Island", 3)),
                    null, zone.isEmpty() ? GameType.Constructed : GameType.Commander, 2, you, HuntStopsTests.bot());
            System.out.println("  KANE " + zone + " " + how + ": " + log);
            if (!attacked[0]) bad.add(zone + " " + how + ": " + log);
        }
        check(bad.isEmpty(), "she attacks: " + bad);
    }

    /** fb-0007: the Boots on Mabel before Path to Exile: she can't be aimed at; put on her in response: Path does nothing. The Boots stay on the table. */
    static void bootsHexproof() throws Exception {
        List<String> bad = new ArrayList<>();
        for (boolean before : new boolean[] { true, false }) {
            boolean[] cast = { false }, offered = { false }, theft = { false };
            JsonObject[] end = { null };
            Seat you = new Seat("{}", d -> {
                if (turn(d) > 2) { end[0] = d.getAsJsonObject("state"); return concede(); }
                if (is(d, "priority") && !stackEmpty(d) && opt(d, "Cast Magnetic Theft") >= 0) { theft[0] = true; return pick(d, opt(d, "Cast Magnetic Theft")); }
                if (is(d, "target")) for (String n : new String[] { "Swiftfoot Boots", "Mabel" }) if (opt(d, n) >= 0) return pick(d, opt(d, n));
                return null;
            });
            Bot foe = new Bot(d -> {
                if (turn(d) == 2 && is(d, "priority") && !cast[0] && opt(d, "Cast Path to Exile") >= 0) { cast[0] = true; return pick(d, opt(d, "Cast Path to Exile")); }
                if (is(d, "target")) { offered[0] |= opt(d, "Mabel") >= 0; return pick(d, Math.max(0, opt(d, "Mabel"))); }
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0hand=" + (before ? "" : "Magnetic Theft"), "p0battlefield=Mabel, Heir to Cragflame|Id:801;Grizzly Bears|Id:802;Swiftfoot Boots|AttachedTo:" + (before ? 801 : 802) + ";Mountain;Mountain",
                    "p1hand=Path to Exile", "p1battlefield=Plains;Plains"), null, GameType.Constructed, 3, you, foe);
            boolean here = end[0] != null && count(end[0], "You", "battlefield", "Mabel, Heir to Cragflame") == 1 && count(end[0], "You", "battlefield", "Swiftfoot Boots") == 1;
            String line = "Boots " + (before ? "worn before" : "put on in response") + ": Path cast " + cast[0] + ", Mabel offered " + offered[0] + ", Theft " + theft[0] + ", both still here " + here;
            System.out.println("  BOOTS " + line);
            if (!cast[0] || offered[0] == before || !before && !theft[0] || !here) bad.add(line);
        }
        check(bad.isEmpty(), bad.toString());
    }

    /** fb-0288: your Animar attacks into white, black, two-coloured, token, and painted creatures, and a red and a colourless one. */
    static void whiteBlocks() throws Exception {
        List<String> bad = new ArrayList<>();
        String[] no = { "White Knight", "Black Knight", "Watchwolf", "Cat Warrior", "Vampire Nighthawk", "Serra Angel" }, yes = { "Hill Giant", "Ornithopter" };
        String theirs = "White Knight;Black Knight;Watchwolf;" + CAT + ";Vampire Nighthawk;Serra Angel;Plains";
        for (String more : new String[] { ";Hill Giant;Ornithopter", "", ";Painter's Servant|ChosenColor:white" }) for (boolean ai : new boolean[] { false, true }) {
            List<String> could = new ArrayList<>();
            boolean[] attacked = { false };
            Seat you = new Seat("{'autoEndTurn':false}", d -> {
                if (turn(d) > 1) return concede();
                if (is(d, "attack") && opt(d, "Animar") >= 0) { attacked[0] = true; return pick(d, opt(d, "Animar")); }
                return null;
            });
            Bot foe = new Bot(d -> {
                if (is(d, "block")) for (var e : d.getAsJsonArray("options")) could.add(ScriptPolicy.str(e.getAsJsonObject(), "label"));
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=Animar, Soul of Elements|Counters:P1P1=9;Island", "p1battlefield=" + theirs + more, "p1life=5"), null, GameType.Constructed, 2, you, ai ? null : foe);
            JsonObject end = you.gameOver == null ? you.lastState : you.gameOver.getAsJsonObject("state");
            Integer life = BoardsQaTests.lifeOf(end).get("Opponent");
            String line = "with" + more + ", AI " + ai + ": attacked " + attacked[0] + ", could block " + could + ", their life " + life;
            System.out.println("  ANIMAR " + line);
            if (!attacked[0]) bad.add(line);
            for (String n : no) if (could.stream().anyMatch(x -> x.contains(n))) bad.add(n + " " + line);
            if (more.contains("Giant")) { if (!ai) for (String n : yes) if (could.stream().noneMatch(x -> x.contains(n))) bad.add("no " + n + " " + line); }
            else if (life == null || life > 0) bad.add("the damage didn't get through: " + line);
        }
        check(bad.isEmpty(), bad.toString());
    }

    /** fb-0099, fb-0086: the Alchemy versions and the paper ones, in hand and in the command zone, on default stops. */
    static void alchemyNinjas() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] rows = {   // title, battlefield, hand, command zone, the ninja that comes in
            { "A-Satoru gives his to every creature card", "A-Satoru Umezawa", "Craw Wurm", "", "Craw Wurm" }, { "paper Satoru", "Satoru Umezawa", "Craw Wurm", "", "Craw Wurm" },
            { "A-Satoru as commander", "A-Satoru Umezawa|IsCommander", "Craw Wurm", "", "Craw Wurm" },
            { "A-Thousand-Faced Shadow", "", "A-Thousand-Faced Shadow", "", "Thousand-Faced Shadow" }, { "paper Shadow", "", "Thousand-Faced Shadow", "", "Thousand-Faced Shadow" },
            { "Yuriko in the command zone", "", "", "Yuriko, the Tiger's Shadow|IsCommander", "Yuriko" }, { "Yuriko in hand", "", "Yuriko, the Tiger's Shadow", "", "Yuriko" },
        };
        for (String[] w : rows) {
            List<String> seen = new ArrayList<>();
            boolean[] used = { false }, in = { false };
            Seat you = new Seat("{'autoEndTurn':true}", d -> {
                if (used[0] && turn(d) == 1) for (var c : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) in[0] |= ScriptPolicy.str(c.getAsJsonObject(), "name").contains(w[4]);
                if (turn(d) > 1) return concede();
                if (is(d, "attack")) return pick(d, java.util.stream.IntStream.concat(java.util.Arrays.stream(all(d, "Ornithopter", 1)), java.util.Arrays.stream(all(d, "Memnite", 1))).toArray());
                if (is(d, "priority") && phase(d).equals("COMBAT_DECLARE_BLOCKERS") && !used[0]) {
                    for (var e : d.getAsJsonArray("options")) {
                        JsonObject o = e.getAsJsonObject();
                        String l = ScriptPolicy.str(o, "label");
                        if (l.contains(w[4]) && !l.startsWith("Cast")) { seen.add(l); used[0] = true; return pick(d, o.get("id").getAsInt()); }
                    }
                    seen.add("asked without it");
                }
                if (!is(d, "priority") && !is(d, "attack")) for (String n : new String[] { "Memnite", "Ornithopter" }) if (d.has("options") && opt(d, n) >= 0) return pick(d, opt(d, n));
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=Ornithopter;Memnite;" + (w[1].isEmpty() ? "" : w[1] + ";") + many("Island", 3) + ";" + many("Swamp", 2), "p0hand=" + w[2], "p0command=" + w[3]),
                    null, w[1].contains("Commander") || !w[3].isEmpty() ? GameType.Commander : GameType.Constructed, 2, you, HuntStopsTests.bot());
            System.out.println("  NINJA " + w[0] + ": " + seen + ", on the table " + in[0]);
            if (!in[0]) bad.add(w[0] + ": " + seen);
        }
        check(bad.isEmpty(), bad.toString());
    }

    /** fb-0320: too few lands for the counterspell, creatures or artifacts enough: you're asked, and it counters their spell. */
    static void convokeCounter() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] rows = {   // title, your battlefield, the counterspell, what is tapped for it
            { "convoke, two blue creatures", many("Island", 2) + ";" + many("Storm Crow", 2) + ";" + many("Grizzly Bears", 2), "Artistic Refusal", "Storm Crow,Grizzly Bears" },
            { "convoke, creatures only", many("Storm Crow", 6), "Artistic Refusal", "Storm Crow" },
            { "convoke, summoning sick", many("Island", 2) + ";" + many("Storm Crow", 4), "Artistic Refusal", "Storm Crow" },
            { "improvise", "Island;" + many("Ornithopter", 2), "Metallic Rebuke", "Ornithopter" },
        };
        for (String[] w : rows) for (boolean first : new boolean[] { false, true }) {
            boolean[] cast = { false }, countered = { false };
            List<String> log = new ArrayList<>();
            Seat you = new Seat("{'autoEndTurn':true}", d -> {
                for (var c : BoardsQaTests.player(d.getAsJsonObject("state"), "Opponent").getAsJsonArray("graveyard")) countered[0] |= ScriptPolicy.str(c.getAsJsonObject(), "name").equals("Craw Wurm");
                if (turn(d) > 2) return concede();
                if (is(d, "target")) return pick(d, 0);
                if (is(d, "priority")) {
                    int o = stackEmpty(d) ? -1 : opt(d, "Cast " + w[2]);
                    if (o < 0 || cast[0]) return null;
                    cast[0] = true;
                    return pick(d, o);
                }
                log.add(ScriptPolicy.str(d, "kind") + " " + d.getAsJsonArray("options").size());
                if (is(d, "convoke") || is(d, "select") || is(d, "choose") || is(d, "payMana")) {
                    // by hand: the ones not picked yet; otherwise the answer the table suggests
                    if (first) for (String n : w[3].split(",")) for (var e : d.getAsJsonArray("options")) {
                        JsonObject o = e.getAsJsonObject();
                        if (ScriptPolicy.str(o, "label").contains(n) && !(o.has("selected") && o.get("selected").getAsBoolean())) return pick(d, o.get("id").getAsInt());
                    }
                }
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=" + w[1], "p0hand=" + w[2], "removesummoningsickness=" + !w[0].contains("sick"), "p1hand=Craw Wurm", "p1battlefield=" + many("Forest", 6)), null, GameType.Constructed, 3, you, HuntStopsTests.bot("Craw Wurm"));
            System.out.println("  CONVOKE " + w[0] + ", by hand " + first + ": asked " + you.asks + ", cast " + cast[0] + ", " + log + ", countered " + countered[0]);
            if (!cast[0] || first && !countered[0]) bad.add(w[0] + " by hand " + first);
        }
        check(bad.isEmpty(), bad.toString());
    }

    /** fb-0327: four counters, a fifth from Kratos attacking; Atreus is used in your second main phase or in the next player's turn. */
    static void atreusKratos() throws Exception {
        List<String> bad = new ArrayList<>();
        for (boolean theirs : new boolean[] { false, true }) {
            boolean[] used = { false };
            int[] library = { -1, -1 };
            Seat you = new Seat("{'autoEndTurn':false,'theirStops':['MAIN1']}", d -> {
                int left = BoardsQaTests.player(d.getAsJsonObject("state"), "You").get("librarySize").getAsInt();
                if (used[0] && library[1] < 0 && (turn(d) > 2 || is(d, "priority") && stackEmpty(d))) library[1] = left;
                if (turn(d) > 2) return concede();
                if (is(d, "attack")) return pick(d, all(d, "Kratos", 1));
                if (is(d, "priority") && !used[0] && stackEmpty(d) && (theirs ? turn(d) == 2 : phase(d).equals("MAIN2"))) {
                    int o = opt(d, "Activate Atreus");
                    if (o >= 0) { used[0] = true; library[0] = left; return pick(d, o); }
                }
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(4, "p0counters=EXPERIENCE=4", "p0battlefield=Atreus, Impulsive Son|IsCommander;Kratos, Stoic Father|IsCommander;" + many("Island", 3)), null, GameType.Commander, 3, you, HuntStopsTests.bot(), HuntStopsTests.bot(), HuntStopsTests.bot());
            if (library[1] < 0 && you.lastState != null) library[1] = BoardsQaTests.player(you.lastState, "You").get("librarySize").getAsInt();   // their turn: nothing left to ask you about
            String line = (theirs ? "their turn" : "second main phase") + ": used " + used[0] + ", library " + library[0] + " to " + library[1];
            System.out.println("  ATREUS " + line);
            if (!used[0] || library[0] - library[1] != 5) bad.add(line);
        }
        check(bad.isEmpty(), "five cards: " + bad);
    }
}
