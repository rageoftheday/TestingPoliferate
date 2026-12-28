// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * fb-0438 (Uzamaki42): Otrimi on top of Chittering Harvester had the Harvester's picture. The printing a card is sent with (its
 * picture and set line) is the top card's of a mutated pile, in the art its player chose.
 *   mutatePicture        commander on top, a second and third mutation, a token copy, the pile dies: seen by both players
 *   mutatePictureUnder   the commander underneath: the picture of the creature on top stays
 *   mutatePictureKinds   onto a double-faced, melded, face-down or token creature, over and under; a token copy of a face-down creature
 *   mutatePictureLast    the pile turned face down, and the source of its "when this dies"
 */
final class MutateLooksTests {
    private MutateLooksTests() {}

    static final String[] TESTS = { "mutatePicture", "mutatePictureUnder", "mutatePictureKinds", "mutatePictureLast" };
    private static final String LANDS = many("Forest", 9) + ";" + many("Island", 9) + ";" + many("Swamp", 6);
    private static final String OTRIMI = "Otrimi, the Ever-Playful", HARVESTER = "Chittering Harvester|Set:IKO|Art:2", GEMRAZER = "Gemrazer|Set:IKO|Art:3", HERON = "Dreamtail Heron|Set:IKO|Art:2";
    private static final String GEM = "Gemrazer = IKO 376";

    static void run(String name) throws Exception {
        switch (name) {
            case "mutatePicture" -> top();
            case "mutatePictureUnder" -> under();
            case "mutatePictureKinds" -> kinds();
            case "mutatePictureLast" -> last();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    /** What a card is shown as: "Gemrazer = IKO 376", with token / melded / face down when it is. */
    private static String looks(JsonObject c) {
        String s = ScriptPolicy.str(c, "name") + " =";
        s += c.has("set") ? " " + ScriptPolicy.str(c, "set") + " " + ScriptPolicy.str(c, "collectorNumber") : " no printing";
        for (String k : new String[] { "melded", "token", "faceDown" }) if (c.has(k)) s += " " + k;
        if (c.has("tokenSet")) s += ", token art";
        return s;
    }

    private static List<String> zone(JsonObject state, String zone) {
        List<String> l = new ArrayList<>();
        for (JsonElement e : player(state, "You").getAsJsonArray(zone)) {
            JsonObject c = e.getAsJsonObject();
            if (!c.has("types") || !c.get("types").toString().contains("Land")) l.add(looks(c));
        }
        java.util.Collections.sort(l);
        return l;
    }

    /** What to do next: the option to take, the target it gets, and which card goes on top. */
    record Step(String option, Predicate<JsonObject> target, String top) {
        Step(String option, String target, String top) { this(option, c -> ScriptPolicy.str(c, "name").equals(target) && !c.has("token"), top); }
    }

    /** Your side after each step as you and as your opponent see it, and everything that was on the stack. */
    static final class Seen {
        final List<List<String>> you = new ArrayList<>(), opp = new ArrayList<>();
        final Map<String, String> stack = new TreeMap<>();   // text -> source
        final List<String> asked = new ArrayList<>();
        final List<String> box = new ArrayList<>();   // the commander's box, and the colours of its card in play
        List<String> graveyard = List.of(), command = List.of();
        int done;
    }

    /** The option with these words, or for "Mutate X" the one to mutate card X. */
    private static int option(JsonObject d, String what) {
        if (what.startsWith("Mutate ")) for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("card") && ScriptPolicy.str(o, "label").contains("Mutate") && ScriptPolicy.str(o.getAsJsonObject("card"), "name").equals(what.substring(7))) return o.get("id").getAsInt();
        }
        return opt(d, what);
    }

    private static Seen game(String board, String hand, String command, Step... steps) throws Exception {
        Seen s = new Seen();
        Bot opp = new Bot(d -> null);
        int[] at = { -1 };
        Bot you = new Bot(d -> {
            JsonObject st = d.getAsJsonObject("state");
            for (JsonElement e : st.getAsJsonArray("stack")) { JsonObject i = e.getAsJsonObject(); s.stack.put(ScriptPolicy.str(i, "text"), looks(i.getAsJsonObject("source"))); }
            if (is(d, "priority") && stackEmpty(d)) {
                s.you.add(zone(st, "battlefield"));
                if (command != null) {
                    String colours = "";
                    for (JsonElement e : player(st, "You").getAsJsonArray("battlefield")) if (e.getAsJsonObject().has("colorIdentity")) colours += " " + e.getAsJsonObject().get("colorIdentity");
                    s.box.add(looks(player(st, "You").getAsJsonArray("commanders").get(0).getAsJsonObject()) + colours);
                }
                s.graveyard = zone(st, "graveyard"); s.command = zone(st, "command");
                if (opp.lastState != null) s.opp.add(zone(opp.lastState, "battlefield"));
                if (++at[0] >= steps.length) return concede();
                int o = option(d, steps[at[0]].option);
                if (o < 0) { System.out.println("  no option " + steps[at[0]].option + ": " + d.get("options")); return concede(); }
                s.done++;
                return pick(d, o);
            }
            if (at[0] < 0 || at[0] >= steps.length) return null;
            for (String k : new String[] { "card", "source" }) if (d.has(k)) s.asked.add(ScriptPolicy.str(d, "prompt") + " -> " + looks(d.getAsJsonObject(k)));
            if (is(d, "target")) for (JsonElement e : d.getAsJsonArray("options")) {
                JsonObject o = e.getAsJsonObject();
                if (o.has("card") && steps[at[0]].target.test(o.getAsJsonObject("card"))) return pick(d, o.get("id").getAsInt());
            }
            if (steps[at[0]].top != null && is(d, "choose")) for (JsonElement e : d.getAsJsonArray("options")) {   // by the card: Gemrazer's art 3 is labelled "Anguirus, Armored Killer"
                JsonObject o = e.getAsJsonObject();
                if (o.has("card") && ScriptPolicy.str(o.getAsJsonObject("card"), "name").equals(steps[at[0]].top)) return pick(d, o.get("id").getAsInt());
            }
            return null;
        });
        List<String> b = new ArrayList<>(List.of("p0life=40", "p1life=40", "p0hand=" + hand, "p0battlefield=" + board + ";" + LANDS, "p1hand=", "p1battlefield=Island"));
        if (command != null) b.add("p0command=" + command);
        play(BigNumberTests.board(b.toArray(new String[0])), 60, new S("You", you), new S("Opponent", opp));
        for (int i = 0; i < s.you.size(); i++) System.out.println("  " + (i == 0 ? "before" : steps[i - 1].option + (steps[i - 1].top == null ? "" : ", on top " + steps[i - 1].top)) + ": " + s.you.get(i));
        System.out.println("  the opponent: " + s.opp);
        check(s.done == steps.length && s.you.size() == steps.length + 1, "every step was taken: " + s.done + " of " + steps.length);
        return s;
    }

    private static void eq(List<String> bad, String what, Object got, Object want) { if (!String.valueOf(got).equals(String.valueOf(want))) bad.add(what + ": " + got + ", not " + want); }

    private static void top() throws Exception {
        List<String> bad = new ArrayList<>();
        Seen s = game(HARVESTER, GEMRAZER + ";" + HERON + ";Quasiduplicate;Murder", OTRIMI + "|IsCommander",
                new Step("Mutate " + OTRIMI, "Chittering Harvester", OTRIMI), new Step("Mutate Gemrazer", OTRIMI, "Gemrazer"), new Step("Mutate Dreamtail Heron", "Gemrazer", "Gemrazer"),
                new Step("Cast Quasiduplicate", "Gemrazer", null), new Step("Cast Murder", "Gemrazer", null));
        eq(bad, "before", s.you.get(0), List.of("Chittering Harvester = IKO 288"));
        eq(bad, "the commander on top", s.you.get(1), List.of(OTRIMI + " = C20 12"));
        eq(bad, "a second one on top", s.you.get(2), List.of(GEM));
        eq(bad, "a third one underneath", s.you.get(3), List.of(GEM));
        eq(bad, "and a token that copies it", s.you.get(4), List.of(GEM, GEM + " token"));
        eq(bad, "the pile died, the token stays", s.you.get(5), List.of(GEM + " token"));
        List<String> after = new ArrayList<>(s.graveyard); after.addAll(s.command);
        eq(bad, "each card by itself again", after.stream().filter(x -> !x.matches("(Murder|Quasi).*")).sorted().toList(),
                List.of("Chittering Harvester = IKO 288", "Dreamtail Heron = IKO 284", GEM, OTRIMI + " = C20 12"));
        String own = OTRIMI + " = C20 12 [\"U\",\"B\",\"G\"]", none = OTRIMI + " = no printing";
        eq(bad, "the commander's box keeps its own picture in the pile", s.box, List.of(none, own, own, own, own, none));
        check(s.opp.size() > 3, "the opponent saw the pile");
        for (List<String> o : s.opp) if (!s.you.contains(o)) bad.add("the opponent saw " + o);
        System.out.println("  asked " + s.asked + "\n  stack " + s.stack);
        for (Map.Entry<String, String> e : s.stack.entrySet()) if (e.getValue().startsWith("Gemrazer") && !e.getValue().equals(GEM)) bad.add("on the stack: " + e);
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void under() throws Exception {
        List<String> bad = new ArrayList<>();
        Seen s = game(HARVESTER, GEMRAZER, OTRIMI + "|IsCommander", new Step("Mutate " + OTRIMI, "Chittering Harvester", "Chittering Harvester"), new Step("Mutate Gemrazer", "Chittering Harvester", "Gemrazer"));
        eq(bad, "the commander underneath", s.you.get(1), List.of("Chittering Harvester = IKO 288"));
        eq(bad, "another one on top", s.you.get(2), List.of(GEM));
        eq(bad, "the commander's box", s.box.get(1), OTRIMI + " = C20 12 [\"U\",\"B\",\"G\"]");
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void kinds() throws Exception {
        List<String> bad = new ArrayList<>();
        // {the creature, its name, Gemrazer goes over or under it, what you see, what your opponent sees}
        String[][] cases = {
            { "Thing in the Ice|Set:SOI|Transformed", "Awoken Horror", "over", GEM, GEM },
            { "Thing in the Ice|Set:SOI|Transformed", "Awoken Horror", "under", "Awoken Horror = SOI 92", "Awoken Horror = SOI 92" },
            { "Midnight Scavengers|Set:EMN|Meld:Graf Rats", "Chittering Host", "over", GEM, GEM },
            { "Midnight Scavengers|Set:EMN|Meld:Graf Rats", "Chittering Host", "under", "Chittering Host = EMN 96 melded", "Chittering Host = EMN 96 melded" },
            { "Exalted Angel|Set:ONS|FaceDown", "Exalted Angel", "over", GEM, GEM },
            { "Exalted Angel|Set:ONS|FaceDown", "Exalted Angel", "under", "Exalted Angel = ONS 28 faceDown", " = no printing faceDown" },
            { "T:g_3_3_beast|Set:M10", "Beast Token", "over", GEM, GEM },
            { "T:g_3_3_beast|Set:M10", "Beast Token", "under", "Beast Token = no printing token, token art", "Beast Token = no printing token, token art" },
        };
        for (String[] c : cases) {
            boolean over = c[2].equals("over");
            Seen s = game(c[0], GEMRAZER + ";Quasiduplicate", null, new Step("Mutate Gemrazer", x -> !ScriptPolicy.str(x, "name").equals("Gemrazer"), over ? "Gemrazer" : c[1]),
                    new Step("Cast Quasiduplicate", x -> true, null));
            eq(bad, c[0] + ", " + c[2], s.you.get(1), List.of(c[3]));
            if (s.opp.stream().noneMatch(x -> x.equals(List.of(c[4])))) bad.add(c[0] + ", " + c[2] + ", the opponent: " + s.opp);
            if (over) eq(bad, c[0] + ", a copy of it", s.you.get(2), List.of(GEM, GEM + " token"));
        }
        // a token that copies a face-down creature is a nameless 2/2 (CR 707.2): nobody learns the card from its picture
        Seen s = game("Exalted Angel|Set:ONS|FaceDown", "Quasiduplicate", null, new Step("Cast Quasiduplicate", x -> true, null));
        eq(bad, "a copy of a face-down creature", s.you.get(1), List.of(" = no printing token", "Exalted Angel = ONS 28 faceDown"));
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void last() throws Exception {
        List<String> bad = new ArrayList<>();
        // turned face down with its pile: you may look at it, your opponent learns nothing
        Seen s = game(HARVESTER, GEMRAZER + ";Ixidron", null, new Step("Mutate Gemrazer", "Chittering Harvester", "Gemrazer"), new Step("Cast Ixidron", "", null));
        eq(bad, "turned face down", s.you.get(2).stream().filter(x -> !x.startsWith("Ixidron")).toList(), List.of(GEM + " faceDown"));
        for (List<String> l : s.opp) for (String x : l) if (x.contains("faceDown") && !x.startsWith(" = no printing")) bad.add("the opponent learns the face-down card: " + x);
        // what "when this creature dies" shows as its source: the pile as it last was
        s = game("Solemn Simulacrum|Set:MRD", GEMRAZER + ";Murder", null, new Step("Mutate Gemrazer", "Solemn Simulacrum", "Gemrazer"), new Step("Cast Murder", "Gemrazer", null));
        System.out.println("  stack " + s.stack + "\n  asked " + s.asked);
        for (Map.Entry<String, String> e : s.stack.entrySet()) if (e.getValue().startsWith("Gemrazer") && !e.getValue().equals(GEM)) bad.add("on the stack: " + e);
        for (String a : s.asked) if (a.contains("-> Gemrazer") && !a.endsWith(GEM)) bad.add("asked with: " + a);
        check(bad.isEmpty(), String.valueOf(bad));
    }
}
