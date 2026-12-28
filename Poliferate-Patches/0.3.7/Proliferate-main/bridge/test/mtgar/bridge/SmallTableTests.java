// Proliferate bridge tests. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.concede;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.play;
import static mtgar.bridge.BoardsQaTests.player;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import mtgar.bridge.BoardsQaTests.Bot;
import mtgar.bridge.BoardsQaTests.S;

/**
 * 0.3.6: players' small wishes for the table.
 *   smallWard         fb-0296: ward for mana, life or a discard: the question names the card, and your spell on the stack that it would counter
 *   smallSearch       a search of a library ends early only after one question, and says "Find nothing" instead of "Cancel"
 *   smallListName     a list with a name keeps it in your record
 *   smallManaReady    fb-0214, fb-0218: how much mana your untapped permanents can make, in your own view only
 */
final class SmallTableTests {
    private SmallTableTests() {}

    static final String[][] TESTS = { { "smallManaReady", "always" }, { "smallWard", "always" }, { "smallListName", "always" }, { "smallSearch", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "smallManaReady" -> manaReady();
            case "smallSearch" -> search();
            case "smallListName" -> listName();
            case "smallWard" -> ward();
            default -> throw new IllegalArgumentException(name);
        }
    }

    static void ward() throws Exception {
        for (String[] w : new String[][] { { "Sedgemoor Witch", "life" }, { "Westgate Regent", "discard" }, { "Waterfall Aerialist", "{2}" } }) {
            List<String> asked = new ArrayList<>();
            int[] targets = { 0 };
            Bot you = new Bot(d -> {
                String p = ScriptPolicy.str(d, "prompt");
                if (is(d, "priority")) { int c = opt(d, "Arc Trail"); if (BoardsQaTests.turn(d) > 1) return concede(); return pick(d, c >= 0 ? c : 0); }
                if (is(d, "target")) return pick(d, Math.max(0, opt(d, targets[0]++ == 0 ? w[0] : targets[0] == 2 ? "Grizzly Bears" : "Bob")));
                if (p != null && !is(d, "mulligan") && !p.contains("coin toss")) {
                    // what the table needs to say "your Arc Trail is countered, also not to its other target": the card that asks, and your spell that targets it
                    JsonObject src = d.getAsJsonObject("source");
                    boolean aimed = false;
                    for (var e : d.getAsJsonObject("state").getAsJsonArray("stack")) {
                        JsonObject it = e.getAsJsonObject();
                        aimed |= src != null && it.has("targetCards") && it.getAsJsonArray("targetCards").contains(src.get("id")) && "Arc Trail".equals(ScriptPolicy.str(it.getAsJsonObject("source"), "name"));
                    }
                    asked.add(ScriptPolicy.str(d, "kind") + " " + p.replace("\n", " ") + (src == null ? "" : " / " + ScriptPolicy.str(src, "name")) + (aimed ? " / targeted" : ""));
                }
                return null;
            });
            Bot bob = new Bot(d -> null);
            play(new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p1life=20", "p0hand=Arc Trail;Forest", "p0battlefield=Mountain;Mountain;Mountain;Mountain", "p1battlefield=Grizzly Bears;" + w[0],
                    "p0library=" + BoardsQaTests.LIB, "p1library=" + BoardsQaTests.LIB)), 40, new S("You", you), new S("Bob", bob));
            System.out.println("  SHOW " + asked);
            check(asked.stream().anyMatch(a -> a.contains(w[1]) && a.endsWith("/ " + w[0] + " / targeted")), w[0] + " asks with everything the table needs: " + asked);
        }
    }

    /**
     * A search ended with nothing by "Cancel" and Forge's "Cancel Search?" (a player's Eldritch Evolution "ended up without anything").
     * Each time: the way out says what it does, one question comes, its safe answer goes back to the cards, the other one ends the search.
     */
    static void search() throws Exception {
        String[][] boards = {   // the card, how it starts, what the way out is called, the question, my cards, my library, cards taken first
            { "Eldritch Evolution", "Cast Eldritch", "Find nothing", "Find no card? Eldritch Evolution is used up and finds nothing.", "p0hand=Eldritch Evolution;p0battlefield=Forest;Forest;Forest;Oracle of Mul Daya", "Craw Wurm;Cloud of Faeries;Colossal Dreadmaw;Forest;Forest", "" },
            { "Eldritch Evolution", "Cast Eldritch", "Find nothing", "Find no card? Eldritch Evolution is used up and finds nothing.", "p0hand=Eldritch Evolution;p0battlefield=Forest;Forest;Forest;Oracle of Mul Daya", "Craw Wurm;Cloud of Faeries;Colossal Dreadmaw;Forest;Forest", "", "End turn is running" },
            { "Flooded Strand", "Flooded Strand", "Find nothing", "Find no card? The ability of Flooded Strand is used up and finds nothing.", "p0battlefield=Flooded Strand", "Island;Plains;Craw Wurm;Forest;Forest", "" },
            { "Signal the Clans", "Cast Signal", "Find nothing", "Find no card? Signal the Clans is used up and finds nothing.", "p0hand=Signal the Clans;p0battlefield=Forest;Mountain", "Craw Wurm;Grizzly Bears;Hill Giant;Serra Angel;Forest", "" },
            { "Burning-Rune Demon", "Cast Burning", "Take only this one", "Take only the card you have chosen? Burning-Rune Demon may still find 1 more.", "p0hand=Burning-Rune Demon;p0battlefield=Swamp;Swamp;Swamp;Swamp;Swamp;Swamp", "Craw Wurm;Grizzly Bears;Hill Giant;Forest;Forest", "Craw Wurm" },
        };
        for (String[] b : boards) {
            List<String> seen = new ArrayList<>(), other = new ArrayList<>();
            int[] stops = { 0 }, asked = { 0 };
            boolean[] took = { b[6].isEmpty() }, started = { false };
            Bot you = new Bot(d -> {
                String p = String.valueOf(ScriptPolicy.str(d, "prompt"));
                if (is(d, "priority")) {
                    if (!started[0]) {
                        started[0] = true;
                        JsonObject r = pick(d, opt(d, b[1]));
                        if (b.length > 7) r.add("smartStops", BoardsQaTests.j("{'enabled':true,'endTurn':true,'resolveAll':true}"));
                        return r;
                    }
                    return stops[0] > 0 && BoardsQaTests.stackEmpty(d) ? concede() : null;
                }
                if (d.has("searchStop")) {
                    asked[0]++;
                    seen.add(p + " " + labels(d) + (d.has("defaultNo") && d.has("important") && "cancel".equals(ScriptPolicy.str(d.getAsJsonArray("options").get(0).getAsJsonObject(), "button")) ? " safe" : ""));
                    return pick(d, asked[0] == 1 ? 0 : 1);
                }
                if (d.has("search")) {
                    if (!took[0]) { took[0] = true; return pick(d, opt(d, b[6])); }
                    stops[0]++;
                    seen.add("cards " + ScriptPolicy.str(d.getAsJsonArray("options").get(d.getAsJsonArray("options").size() - 1).getAsJsonObject(), "label"));
                    return pick(d, d.getAsJsonArray("options").size() - 1);
                }
                if (stops[0] > 0) seen.add("ALSO " + d.get("kind") + " " + p);
                int c = opt(d, "Oracle of Mul Daya");
                return is(d, "confirm") ? pick(d, opt(d, "Yes") >= 0 ? opt(d, "Yes") : 0) : c >= 0 ? pick(d, c) : null;
            });
            Bot bob = new Bot(d -> { other.add(String.valueOf(d)); return null; });   // a friend: hears nothing of the question
            List<String> sc = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=20", "p1life=20", "p1library=Island;Island;Island;Island", "p0library=" + b[5]));
            for (String part : b[4].split(";(?=p0)")) sc.add(part);
            play(sc, 25, new S("You", you), new S("Bob", bob));
            System.out.println("  SHOW " + b[0] + " " + seen);
            check(seen.equals(List.of("cards " + b[2], b[3] + " [Back to the cards, " + b[2] + "] safe", "cards " + b[2], b[3] + " [Back to the cards, " + b[2] + "] safe")), b[0] + ": one question each time: " + seen);
            check(other.stream().noneMatch(x -> x.contains("searchStop") || x.contains("Craw Wurm")), b[0] + ": the other player is told nothing of it");
        }
        // no card fits: nothing to answer, the library is shown and the table says so
        List<String> told = new ArrayList<>(), asked = new ArrayList<>();
        boolean[] cast = { false };
        Bot you = new Bot(d -> {
            if (is(d, "priority")) { if (!cast[0]) { cast[0] = true; return pick(d, opt(d, "Cast Eldritch")); } return BoardsQaTests.stackEmpty(d) ? concede() : null; }
            if (d.has("search") || d.has("searchStop")) asked.add(d.toString());
            int c = opt(d, "Oracle of Mul Daya");
            return c >= 0 ? pick(d, c) : null;
        }) {
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                if (List.of("message", "reveal").contains(ScriptPolicy.str(m, "type"))) told.add(ScriptPolicy.str(m, "type") + " " + ScriptPolicy.str(m, "text") + (m.has("cards") ? " " + m.getAsJsonArray("cards").size() + " cards" : ""));
                return super.onMessage(m);
            }
        };
        play(new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p1life=20", "p0hand=Eldritch Evolution", "p0battlefield=Forest;Forest;Forest;Oracle of Mul Daya", "p0library=Forest;Forest;Forest", "p1library=Island;Island;Island")), 25, new S("You", you), new S("Bob", new Bot(d -> null)));
        System.out.println("  SHOW nothing fits " + told + " " + asked);
        check(asked.isEmpty() && told.stream().filter(x -> x.contains("Eldritch Evolution finds nothing: no card there fits.")).count() == 1, "no card fits: it is said, not asked: " + told);
    }
    private static List<String> labels(JsonObject d) {
        List<String> l = new ArrayList<>();
        for (var o : d.getAsJsonArray("options")) l.add(ScriptPolicy.str(o.getAsJsonObject(), "label"));
        return l;
    }

    /** The end box said "Pasted list is 0-1 now" for a list that has a name: the game is filed under that name. */
    static void listName() throws Exception {
        String[][] lists = {   // how your deck was sent, what the end box calls it, the key of its record
            { "{'text':'1 Sol Ring','name':'Gary and friends','commanders':['Gary, the Snail']}", "Gary and friends", "list:Gary and friends" },
            { "{'text':'1 Sol Ring','commanders':['Tymna the Weaver','Thrasios, Triton Hero']}", "Tymna the Weaver + Thrasios, Triton Hero", "list:Tymna the Weaver + Thrasios, Triton Hero" },
            { "{'text':'1 Sol Ring'}", "Pasted list", "pasted" },
            { "{'file':'Gary.txt','name':'Other'}", "Gary", "file:Gary.txt" },
        };
        JsonObject won = OnlineTests.obj("{'winner':'You','turns':7,'eliminated':[]}");
        for (String[] l : lists) {
            JsonObject r = ValuePack.buildRecord(List.of("You", "Ashling"), List.of("a", "b"), OnlineTests.obj(l[0]), true, won, 1, AiStyles.Setup.NONE, false, 0);
            check(l[1].equals(r.getAsJsonObject("deck").get("name").getAsString()) && l[2].equals(RecordsStore.keyOf(r)), l[0] + " -> " + r.get("deck") + " " + RecordsStore.keyOf(r));
        }
    }

    private static int ready(JsonObject view) {
        JsonObject you = player(view, "You");
        return you.has("manaReady") ? you.get("manaReady").getAsInt() : 0;
    }

    static void manaReady() throws Exception {
        Object[][] boards = {   // the mana, what is on the battlefield
            { 3, "Forest;Forest;Command Tower" },
            { 2, "Forest;Forest;Forest|Tapped" },
            { 3, "Forest;Sol Ring" },                       // two from one card
            { 3, "Forest;Forest;Rakdos Signet" },           // a Signet adds one
            { 0, "Rakdos Signet" },                         // and has nothing to pay it with alone
            { 2, "Forest;Llanowar Elves" },
            { 1, "Forest;Ashnod's Altar;Grizzly Bears" },   // nothing is given up for it
            { 1, "Forest;Temple of the False God" },        // needs five lands
            { 6, "Forest;Forest;Forest;Forest;Temple of the False God" },
            { 0, "Grizzly Bears" },
        };
        RowsViewTests.Boards all = new RowsViewTests.Boards();
        for (Object[] b : boards) all.at((String) b[1], () -> RowsViewTests.board(false, (g, you, bob) -> {
            JsonObject v = ViewJson.view(g, you);
            check(ready(v) == (int) b[0], b[1] + ": " + b[0] + " mana, told " + ready(v));
            check(!player(v, "Bob").has("manaReady"), "nothing about Bob");
            for (forge.game.card.Card c : you.getCardsIn(forge.game.zone.ZoneType.Battlefield)) if (c.getName().equals("Llanowar Elves")) {
                c.setSickness(true);
                check(ready(ViewJson.view(g, you)) == 1, "an elf that came this turn makes nothing yet");
            }
        }, "p0battlefield=" + b[1]));
        all.end();
    }
}
