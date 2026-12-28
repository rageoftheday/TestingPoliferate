// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.game.zone.MassTriggers;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * 0.3.6, "2,762 Scute Swarm triggers, one by one": after ten of the same trigger that nobody answered the rest goes by at once
 * (engine: MassTriggers). Each board is played twice, once with every item on its own: the end must be the same.
 */
final class MassTriggerTests {
    private MassTriggerTests() {}

    static final String[][] TESTS = { { "massScute", "always" }, { "massScuteFewLands", "always" }, { "massScuteCrusade", "always" }, { "massScuteDoubling", "always" },
        { "massScuteAnthem", "always" }, { "massSoulWarden", "always" }, { "massTremors", "always" }, { "massTremorsKills", "always" }, { "massTremorsHarmonicon", "always" },
        { "massZulaport", "always" }, { "massBloodArtist", "always" }, { "massBloodArtistKills", "always" }, { "massTwoTargets", "always" }, { "massKonrad", "always" }, { "massReclamation", "always" }, { "massStop", "always" },
        { "massHold", "always" }, { "massPacked", "always" }, { "massThousand", "always" }, { "massTable", "always" },
        { "massSizeLife", "always" }, { "massSizeAsks", "always" }, { "massSizeSmall", "always" }, { "massMay", "always" }, { "massTwoKindsKill", "always" }, { "massCopies", "always" }, { "massPays", "always" }, { "massManySize", "named" } };

    static void run(String name) throws Exception {
        String scutes = "p0hand=Forest", seven = many("Forest", 7);
        switch (name) {
            case "massScute" -> same("Forest", 40, scutes, "p0battlefield=" + seven + ";" + many("Scute Swarm", 60));
            case "massScuteFewLands" -> same("Forest", 40, scutes, "p0battlefield=Forest;Forest;" + many("Scute Swarm", 60));
            case "massScuteCrusade" -> same("Forest", 0, scutes, "p0battlefield=" + seven + ";Cathars' Crusade;" + many("Scute Swarm", 14));
            case "massScuteDoubling" -> same("Forest", 15, scutes, "p0battlefield=" + seven + ";Doubling Season;" + many("Scute Swarm", 30));
            case "massScuteAnthem" -> same("Forest", 15, scutes, "p0battlefield=" + seven + ";Glorious Anthem;Intangible Virtue;" + many("Scute Swarm", 30));
            case "massSoulWarden" -> same("Grizzly Bears", 15, "p0hand=Grizzly Bears", "p0battlefield=Forest;Forest;" + many("Soul Warden", 30));
            case "massTremors" -> same("Grizzly Bears", 5, "p0hand=Grizzly Bears", "p1life=40", "p0battlefield=Forest;Forest;" + many("Impact Tremors", 25));
            case "massTremorsKills" -> same("Grizzly Bears", 1, "p0hand=Grizzly Bears", "p1life=17", "p2life=40", "p0battlefield=Forest;Forest;" + many("Impact Tremors", 25));
            case "massTremorsHarmonicon" -> same("Grizzly Bears", 5, "p0hand=Grizzly Bears", "p1life=40", "p0battlefield=Forest;Forest;Panharmonicon;" + many("Impact Tremors", 12));
            case "massZulaport" -> same("Damnation", 15, "p0hand=Damnation", "p1life=60", "p0battlefield=" + many("Swamp", 4) + ";Zulaport Cutthroat;" + many("Grizzly Bears", 33));
            case "massBloodArtist" -> same("Damnation", 5, "p0hand=Damnation", "p1life=60", "p0battlefield=" + many("Swamp", 4) + ";Blood Artist;" + many("Grizzly Bears", 20));
            case "massBloodArtistKills" -> same("Damnation", 1, "p0hand=Damnation", "p1life=17", "p2life=40", "p0battlefield=" + many("Swamp", 4) + ";Blood Artist;" + many("Grizzly Bears", 25));
            // a token is bigger than it looks (Glorious Anthem) for the trigger that asks about its size
            case "massSizeLife" -> same("Forest", 15, scutes, "p0battlefield=" + seven + ";Glorious Anthem;Trostani, Selesnya's Voice;" + many("Scute Swarm", 30));
            case "massSizeAsks" -> same("Forest", 15, scutes, "p0library=" + many("Island", 60), "p0battlefield=" + seven + ";Glorious Anthem;Glorious Anthem;Elemental Bond;" + many("Scute Swarm", 30));
            case "massSizeSmall" -> same("Forest", 15, scutes, "p0library=" + many("Island", 60), "p0battlefield=" + seven + ";Glorious Anthem;Glorious Anthem;Impact Tremors;Mentor of the Meek;" + many("Scute Swarm", 30), "p1life=90");
            case "massMay" -> same("Grizzly Bears", 0, "p0hand=Grizzly Bears", "p0battlefield=Forest;Forest;" + many("Soul's Attendant", 30));
            case "massTwoKindsKill" -> twoKindsKill();
            case "massManySize" -> {   // the slower way (nothing left out between two items): how slow
                Run r = go("Forest", 3, null, "p0hand=Forest", "p0battlefield=" + seven + ";Glorious Anthem;Trostani, Selesnya's Voice;" + many("Scute Swarm", 300));
                System.out.println("  asked at 300 with sizes: " + r.ms + " ms, " + r.messages + " messages, swept " + r.swept + "; " + r.board.substring(0, Math.min(120, r.board.length())));
                check(r.board.contains("You 620"), "2 life for each: " + r.board);
            }
            case "massCopies" -> same("Grizzly Bears", 0, "p0hand=Grizzly Bears", "p1life=90", "p0battlefield=Forest;Forest;Impact Tremors;Soul Warden;Panharmonicon;" + many("Impact Tremors", 14) + ";" + many("Soul Warden", 14) + ";Ajani's Welcome;Cathars' Crusade");
            case "massPays" -> same("Damnation", 0, "p0hand=Damnation", "p1life=60", "p2life=40", "p0battlefield=" + many("Swamp", 4) + ";Zulaport Cutthroat;Blood Artist;Glorious Anthem;Bastion of Remembrance;" + many("Grizzly Bears", 20));
            case "massTwoTargets" -> twoTargets();
            case "massKonrad" -> same("Damnation", 0, "p0hand=Damnation", "p1life=40", "p1library=" + many("Island", 60), "p0battlefield=" + many("Swamp", 4) + ";Mindcrank;Syr Konrad, the Grim;" + many("Grizzly Bears", 14));
            case "massReclamation" -> same("Splendid Reclamation", 15, "p0hand=Splendid Reclamation", "p0graveyard=" + many("Forest", 9), "p0battlefield=" + many("Forest", 5) + ";" + many("Scute Swarm", 4));
            case "massStop" -> stop(false, 1);
            case "massHold" -> stop(true, 1);
            case "massPacked" -> packed();
            case "massThousand" -> thousand(1);
            case "massTable" -> thousand(3);
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    /** One run of a board. */
    private static final class Run {
        String board = "";
        long swept, ms, began;
        int messages, stops, loops;
        final List<String> asked = new ArrayList<>();
        JsonObject loop, result;
    }

    private static String target = "Opp1";
    private static boolean smart = true;

    /** The token and Impact Tremors by turns: before the one that kills Opp1 everybody is asked, though the item before it cost nobody life. */
    private static void twoKindsKill() throws Exception {
        java.util.Set<Integer> askedAt = new java.util.TreeSet<>();
        smart = false;
        try {
            Run r = go("Forest", 1, (bot, m) -> {
                if (is(m, "priority") && !stackEmpty(m)) askedAt.add(m.getAsJsonObject("state").getAsJsonArray("players").get(1).getAsJsonObject().get("life").getAsInt());
            }, "p0hand=Forest;Fog", "p1life=25", "p2life=60", "p0battlefield=" + many("Forest", 7) + ";Impact Tremors;" + many("Scute Swarm", 40));
            System.out.println("  asked at " + askedAt + ", swept " + r.swept + ": " + r.board);
            check(r.swept > 20, "most went by at once: " + r.swept);
            check(askedAt.contains(1), "asked with Opp1 at 1 life: " + askedAt + " " + r.asked);
        } finally { smart = true; }
    }

    private static void same(String play, int sweptAtLeast, String... lines) throws Exception {
        Run fast = go(play, 1, null, lines), slow;
        MassTriggers.enabled = false;
        try { slow = go(play, 1, null, lines); } finally { MassTriggers.enabled = true; }
        System.out.println("  swept " + fast.swept + " in " + fast.ms + " ms (" + slow.ms + " ms one by one): " + fast.board);
        check(fast.board.length() > 0 && fast.board.equals(slow.board), "the same end as one by one:\n    " + fast.board + "\n    " + slow.board);
        check(slow.swept == 0, "one by one is one by one: " + slow.swept);
        check(fast.swept >= sweptAtLeast, "at least " + sweptAtLeast + " went by without a question: " + fast.swept);
    }

    /** Plays the card, lets everything resolve, looks at the table, concedes. during: sees each message while the pile resolves. */
    private static Run go(String play, int ais, java.util.function.BiConsumer<Bot, JsonObject> during, String... lines) throws Exception {
        Run r = new Run();
        boolean[] cast = { false }, done = { false };
        Bot[] me = { null };
        Bot you = new Bot(d -> {
            JsonObject st = d.getAsJsonObject("state");
            if (cast[0] && !done[0] && !stackEmpty(d)) r.asked.add(ScriptPolicy.str(d, "kind") + " " + ScriptPolicy.str(d, "smartReason") + " " + st.getAsJsonArray("stack").size());
            if (is(d, "target") && opt(d, target) >= 0) return pick(d, opt(d, target));
            if (!is(d, "priority")) return null;
            if (!cast[0] && opt(d, play) >= 0) { cast[0] = true; r.began = System.currentTimeMillis(); return pick(d, opt(d, play)); }
            if (cast[0] && stackEmpty(d)) {
                if (!done[0]) { done[0] = true; r.board = board(st); r.swept = swept(me[0]); if (r.ms == 0) r.ms = System.currentTimeMillis() - r.began; }
                return concede();
            }
            return null;
        }) {
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                if (cast[0] && !done[0]) {
                    r.messages++;
                    if (m.has("pile")) { r.loops++; r.loop = m; }
                    if (during != null) during.accept(this, m);
                }
                StackPack.unpackAny(m);
                if (m.has("state")) {
                    JsonObject st = m.getAsJsonObject("state");
                    // (somebody died, or the game is over: the last board counts)
                    if (cast[0] && !done[0]) { if (st.getAsJsonArray("stack").size() > 0) r.ms = 0; else if (r.ms == 0) r.ms = System.currentTimeMillis() - r.began; }
                    if (m.has("type") && "gameOver".equals(ScriptPolicy.str(m, "type")) && r.board.isEmpty()) { r.board = "over: " + board(st); r.swept = swept(me[0]); }
                }
                JsonObject a = super.onMessage(m);
                if (a != null) { a.addProperty("packStack", true); a.addProperty("packCards", true); }
                return a;
            }
        };
        me[0] = you;
        you.smartStops = smart;
        List<String> b = new ArrayList<>(List.of("p0life=20", "p1life=20", "p1hand=", "p1battlefield=Island"));
        for (int i = 2; i <= Math.max(ais, 1); i++) b.addAll(List.of("p" + i + "life=20", "p" + i + "hand=", "p" + i + "battlefield=Island", "p" + i + "library=" + many("Island", 20)));
        int players = ais;
        for (String l : lines) {
            String key = l.substring(0, l.indexOf('=') + 1);
            b.removeIf(x -> x.startsWith(key));
            b.add(l);
            if (key.equals("p2life=")) { players = Math.max(players, 2); b.addAll(List.of("p2hand=", "p2battlefield=Island", "p2library=" + many("Island", 20))); }
        }
        S[] seats = new S[players + 1];
        seats[0] = new S("You", you);
        for (int i = 1; i <= players; i++) seats[i] = new S("Opp" + i, null);
        r.result = play(BigNumberTests.board(b.toArray(new String[0])), 150, seats);
        return r;
    }

    private static long swept(Bot b) { return Decider.forChannel(b.server).game().getStack().getMassTriggers().getSweptEver(); }

    /** Life, the number of cards in the graveyard, and each kind of permanent with its size and counters. */
    private static String board(JsonObject st) {
        StringBuilder s = new StringBuilder();
        for (JsonElement e : st.getAsJsonArray("players")) {
            JsonObject p = e.getAsJsonObject();
            TreeMap<String, Integer> kinds = new TreeMap<>();
            if (p.has("battlefield")) for (JsonElement c : p.getAsJsonArray("battlefield")) {
                JsonObject o = c.getAsJsonObject();
                kinds.merge(ScriptPolicy.str(o, "name") + (o.has("power") ? " " + o.get("power") + "/" + o.get("toughness") : "") + (o.has("counters") ? " " + o.get("counters") : "")
                        + (o.has("summoningSick") ? " new" : ""), 1, Integer::sum);
            }
            s.append(ScriptPolicy.str(p, "name")).append(' ').append(p.get("life")).append(" hand ").append(p.get("handSize")).append(" graveyard ").append(p.has("graveyard") ? p.getAsJsonArray("graveyard").size() : 0).append(' ').append(kinds).append(" | ");
        }
        return s.toString();
    }

    /** Two players in turn: no trigger is the same as the one before it for long: each player's pile has to be let through ten times. */
    private static void twoTargets() throws Exception {
        String[] lines = { "p0hand=Damnation", "p1life=60", "p2life=60", "p0battlefield=" + many("Swamp", 4) + ";Blood Artist;" + many("Grizzly Bears", 17) };
        int[] n = { 0 };
        Run fast = go("Damnation", 2, (bot, m) -> { if (is(m, "target")) target = n[0]++ % 2 == 0 ? "Opp1" : "Opp2"; }, lines);
        target = "Opp1";
        System.out.println("  swept " + fast.swept + ", " + n[0] + " targets: " + fast.board);
        check(n[0] == 18, "a target for each: " + n[0]);
        check(fast.swept == 0, "nine at each player: nothing went by: " + fast.swept);
        check(fast.board.contains("Opp1 51") && fast.board.contains("Opp2 51"), "nine each: " + fast.board);
    }

    /** Stop pressed (or Hold switched on) while the counter runs: this player is asked, with much of the pile still there. */
    private static void stop(boolean hold, int tries) throws Exception {
        boolean[] pressed = { false };
        int[] left = { 0 };
        Run r = go("Forest", 1, (bot, m) -> {
            if (pressed[0] || !m.has("pile") || !m.get("running").getAsBoolean()) return;
            pressed[0] = true; left[0] = m.get("limit").getAsInt() - m.get("done").getAsInt();
            Decider.forChannel(bot.server).stops.apply(j(hold ? "{'hold':true}" : "{'loopStop':true}"), null);   // the table's Stop
        }, "p0hand=Forest", "p0battlefield=" + many("Forest", 7) + ";" + many("Scute Swarm", 900));
        System.out.println("  pressed " + pressed[0] + " with " + left[0] + " left, asked " + r.asked.stream().limit(4).toList() + ", last " + r.loop);
        check(pressed[0], "the counter showed while the pile ran");
        // the counter comes at most every 1.5 s (Decider.MAX_REST_MS): on a busy PC most of the pile had gone by before it could be pressed at all (once 13 of 891 were left)
        if (left[0] <= 30 && tries < 3) { stop(hold, tries + 1); return; }
        int then = r.asked.stream().filter(a -> a.startsWith("priority")).mapToInt(a -> Integer.parseInt(a.substring(a.lastIndexOf(' ') + 1))).findFirst().orElse(0);
        check(then > 0 && left[0] - then <= 30, "asked at once, with the pile still there: " + left[0] + " left when it was pressed, asked " + r.asked.stream().limit(6).toList());
    }

    /** The short form of a stack and a battlefield reads back to exactly what it was. */
    private static void packed() {
        JsonObject state = com.google.gson.JsonParser.parseString("{'stack':[{'id':9,'text':'a','source':{'id':3,'name':'Scute Swarm','tapped':false}},{'id':8,'text':'a','source':{'id':4,'name':'Scute Swarm','tapped':false}},"
                + "{'id':7,'text':'a','source':{'id':5,'name':'Scute Swarm','tapped':true}},{'id':6,'text':'b'}],'players':[{'name':'You','battlefield':[{'id':3,'name':'Scute Swarm'},{'id':4,'name':'Scute Swarm'},"
                + "{'id':5,'name':'Scute Swarm','tapped':true},{'id':10,'name':'Forest'}]}]}").getAsJsonObject();
        JsonObject full = state.deepCopy();
        StackPack.packCards(state);
        check(state.getAsJsonArray("stack").get(1).toString().equals("{\"id\":8,\"same\":9,\"src\":4}"), "the second trigger is short: " + state.getAsJsonArray("stack").get(1));
        check(state.getAsJsonArray("stack").get(2).getAsJsonObject().has("text"), "a tapped source is not the same");
        check(state.getAsJsonArray("players").get(0).getAsJsonObject().getAsJsonArray("battlefield").get(1).toString().equals("{\"id\":4,\"same\":3}"), "the second card is short");
        StackPack.unpackState(state);
        check(state.equals(full), "read back: " + state);
    }

    /** 1,000 triggers with one or three AIs: seconds, few messages. */
    private static void thousand(int ais) throws Exception {
        Run r = go("Forest", ais, null, "p0hand=Forest", "p0battlefield=" + many("Forest", 7) + ";" + many("Scute Swarm", 1000));
        System.out.println("  " + ais + " AIs: " + r.ms + " ms, " + r.messages + " messages, " + r.loops + " counters, swept " + r.swept + "; " + r.board.substring(0, Math.min(120, r.board.length())));
        check(r.board.contains("Scute Swarm 1/1=2000"), "2,000 on the board: " + r.board);
        check(r.swept >= 900, "nearly all went by at once: " + r.swept);
        check(r.ms < 25_000, "in seconds: " + r.ms + " ms");
        check(r.messages < 400, "few updates: " + r.messages);
        check(r.loops > 1 && !r.loop.get("running").getAsBoolean(), "the counter ran, and ended: " + r.loop);
    }
}
