// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.concede;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.many;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.player;
import static mtgar.bridge.BoardsQaTests.turn;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 0.3.8: player reports that had no confirmed answer.
 *   massHitSaid        fb-0472: a spell without targets that kills your creature stops you, and the log never says it doesn't involve you
 *   topCardSeen        fb-0359, fb-0218: Mystic Forge and Sigarda show your top card also when it can't be cast (and never to the others)
 *   geordiBlocked      fb-0376: Geordi La Forge attacks you at a table of four: you may block him unless his controller has a Spacecraft
 *   commanderBounced   fb-0471: your commander is bounced: you are asked, and only casts from the command zone make it dearer
 *   aiLeavesCashedIn   fb-0460: the AI's removal takes your vehicle, not the Commander's Sphere you would sacrifice in response
 */
final class Leftovers038Tests {
    private Leftovers038Tests() {}

    static final String[][] TESTS = { { "massHitSaid", "always" }, { "topCardSeen", "always" }, { "geordiBlocked", "always" }, { "commanderBounced", "always" }, { "aiLeavesCashedIn", "always" } };

    static void run(String name) throws Exception {
        List<String> bad = new ArrayList<>();
        switch (name) {
            case "massHitSaid" -> massHit(bad);
            case "topCardSeen" -> topCard(bad);
            case "geordiBlocked" -> geordi(bad);
            case "commanderBounced" -> bounced(bad);
            case "aiLeavesCashedIn" -> cashedIn(bad);
            default -> throw new IllegalArgumentException("no such test " + name);
        }
        LiveTests.check(bad.isEmpty(), String.join(" | ", bad));
    }

    private static void massHit(List<String> bad) throws Exception {
        String quiet = "Nothing that involves you";
        String[][] rows = {   // your creature, their spell, your settings, are you asked at it?, what the log may not say that turn, what it says
            { "Skrelv, Defector Mite", "Essence Pulse", "{}", "yes", "involve", SmartStops.NOTHING_MORE }, { "Skrelv, Defector Mite", "Pyroclasm", "{}", "yes", "involve", SmartStops.NOTHING_MORE },
            { "Skrelv, Defector Mite", "Essence Pulse", "{'stopOnMassEffects':false}", "no", "involve", SmartStops.STOP_OFF },
            { "", "Essence Pulse", "{}", "no", "", quiet }, { "Skrelv, Defector Mite", "Divination", "{}", "no", "", quiet } };
        for (String[] w : rows) {
            HuntStopsTests.Seat you = new HuntStopsTests.Seat(w[2], d -> turn(d) > 1 ? concede() : null);
            HuntStopsTests.go(HuntStopsTests.board(2, "activeplayer=p1", "p0hand=Lightning Bolt", "p0battlefield=Plains;Mountain" + (w[0].isEmpty() ? "" : ";" + w[0]),
                    "p1hand=" + w[1], "p1battlefield=Swamp;Swamp;Mountain;Mountain;Island;Island"), null, forge.game.GameType.Constructed, 2, you, HuntStopsTests.bot(w[1]));
            List<String> said = new ArrayList<>();
            for (String l : you.log.toString().split("\n")) if (l.contains("\"type\":\"autoPassed\"")) said.add(com.google.gson.JsonParser.parseString(l).getAsJsonObject().get("reason").getAsString());
            boolean asked = you.asked(w[1]);
            System.out.println("  " + String.join(" / ", w) + ": asked " + asked + ", auto-passed " + new java.util.LinkedHashSet<>(said));
            String title = w[1] + " against " + (w[0].isEmpty() ? "no creature" : w[0]) + " " + w[2];
            if (asked != w[3].equals("yes")) bad.add(title + ": asked " + you.asks);
            // (with nothing of yours left to protect the Bolt still is something to play: every step is passed with a reason)
            if (!w[4].isEmpty() && said.stream().anyMatch(s -> s.contains(w[4]))) bad.add(title + ": the log says " + said);
            if (!said.contains(w[5])) bad.add(title + ": not said \"" + w[5] + "\": " + said);
        }
    }

    private static void topCard(List<String> bad) throws Exception {
        String[][] rows = { { "Mystic Forge", "Forest" }, { "Mystic Forge", "Craw Wurm" }, { "Mystic Forge", "Sol Ring" }, { "Sigarda, Font of Blessings", "Forest" },
                { "Sigarda, Font of Blessings", "Craw Wurm" }, { "Sigarda, Font of Blessings", "Serra Angel" }, { "Sol Ring", "" } };
        for (String[] w : rows) {
            String[] saw = { null, null };
            boolean[] theirs = { false };
            BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
                if (!is(d, "priority")) return null;
                JsonObject me = player(d.getAsJsonObject("state"), "You");
                String next = me.has("nextDraw") ? ScriptPolicy.str(me.getAsJsonObject("nextDraw"), "name") : "";
                if (saw[0] == null) saw[0] = next;
                if (turn(d) >= 2) { saw[1] = next; return concede(); }   // (on the other's turn too)
                return null;
            });
            BoardsQaTests.Bot opp = new BoardsQaTests.Bot(d -> null) {
                @Override public synchronized JsonObject onMessage(JsonObject m) { theirs[0] |= m.toString().contains("nextDraw"); return super.onMessage(m); }
            };
            String top = w[1].isEmpty() ? "Forest" : w[1];
            HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=Forest;Plains;" + w[0] + ";Mogg Fanatic", "p0hand=Lightning Bolt", "p0library=" + top + ";" + many(top, 9)), null,
                    forge.game.GameType.Constructed, 2, you, opp);
            System.out.println("  " + w[0] + ", " + top + " on top: next draw \"" + saw[0] + "\", on their turn \"" + saw[1] + "\", seen by them " + theirs[0]);
            if (!w[1].equals(saw[0]) || saw[1] != null && !w[1].equals(saw[1])) bad.add(w[0] + " with " + top + " on top: " + saw[0] + ", " + saw[1]);
            if (theirs[0]) bad.add(w[0] + ": the opponent is told your top card");
        }
    }

    private static void geordi(List<String> bad) throws Exception {
        String geordi = "Geordi La Forge, Innovator", ship = "Atmospheric Greenhouse";
        String[][] rows = {   // who has a Spacecraft, may you block?
            { "nobody", "yes" }, { "p0", "yes" }, { "p2", "yes" }, { "p1", "no" } };
        for (boolean ai : new boolean[] { false, true }) for (String[] w : rows) {
            boolean[] asked = { false };
            java.util.function.Function<JsonObject, JsonObject> brain = d -> {
                if (is(d, "block")) { asked[0] = d.get("options").toString().contains(geordi) && d.get("options").toString().contains("Elvish Mystic"); return concede(); }
                return turn(d) > 1 ? concede() : null;
            };
            List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p1", "activephase=MAIN1", "removesummoningsickness=true"));
            for (int i = 0; i < 4; i++) {
                b.add("p" + i + "life=" + (i == 0 ? 3 : 40));
                b.add("p" + i + "hand=");
                b.add("p" + i + "library=" + many("Wastes", 20));
                b.add("p" + i + "battlefield=" + (i == 0 ? "Wastes;Elvish Mystic" : i == 1 ? "Island;" + geordi : "Wastes;Wall of Stone;Wall of Stone") + (w[0].equals("p" + i) ? ";" + ship : ""));
            }
            HuntStopsTests.Seat you = new HuntStopsTests.Seat("{}", brain);
            BoardsQaTests.Bot them = ai ? null : new BoardsQaTests.Bot(d -> is(d, "attack") ? atYou(d) : null);
            HuntStopsTests.go(b, null, forge.game.GameType.Constructed, 2, you, them, ai ? null : HuntStopsTests.bot(), ai ? null : HuntStopsTests.bot());
            boolean hit = asked[0] || player(you.lastState, "You").get("life").getAsInt() == 1;   // blocked, or 2 damage
            System.out.println("  " + (ai ? "AI" : "a person") + " attacks, Spacecraft: " + w[0] + ": attacked " + hit + ", block question for Geordi " + asked[0]);
            if (!hit) bad.add((ai ? "AI" : "a person") + ", Spacecraft " + w[0] + ": you weren't attacked");
            if (asked[0] != w[1].equals("yes")) bad.add((ai ? "AI" : "a person") + ", Spacecraft " + w[0] + ": may block " + asked[0]);
        }
    }

    private static int tapped(JsonObject d) {
        int n = 0;
        for (JsonElement e : player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) {
            JsonObject c = e.getAsJsonObject();
            if (c.has("tapped") && c.get("tapped").getAsBoolean()) n += c.has("count") ? c.get("count").getAsInt() : 1;
        }
        return n;
    }

    private static JsonObject atYou(JsonObject d) {
        for (JsonElement e : d.getAsJsonArray("options")) if ("You".equals(ScriptPolicy.str(e.getAsJsonObject(), "defender"))) return pick(d, e.getAsJsonObject().get("id").getAsInt());
        return null;
    }

    private static void bounced(List<String> bad) throws Exception {
        String kilo = "Kilo, Apogee Mind";
        for (String spell : new String[] { "Unsummon", "Cyclonic Rift", "Evacuation" }) for (boolean home : new boolean[] { false, true }) {
            int[] casts = { 0 }, asks = { 0 };
            List<String> taxes = new ArrayList<>();
            java.util.function.Function<JsonObject, String> box = d -> {
                JsonObject k = player(d.getAsJsonObject("state"), "You").getAsJsonArray("commanders").get(0).getAsJsonObject();
                return ScriptPolicy.str(k, "zone") + " cast " + k.get("timesCast") + " tax " + k.get("tax") + (ScriptPolicy.str(k, "zone").equals("Battlefield") ? " paid " + tapped(d) : "");
            };
            boolean[] theirs = { false };
            HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':false}", d -> {
                if (d.has("commanderMove")) {
                    asks[0]++;
                    if (!"Hand".equals(ScriptPolicy.str(d, "from"))) bad.add(spell + ": asked for " + d.get("from"));
                    return pick(d, opt(d, home ? "Yes" : "No"));
                }
                if (turn(d) > 4) return concede();
                if (!is(d, "priority") || !BoardsQaTests.stackEmpty(d)) return null;
                if (asks[0] > 0 && taxes.size() == 1) taxes.add(box.apply(d));
                if (casts[0] == 2 && taxes.size() == 2) { taxes.add(box.apply(d)); return concede(); }
                if (casts[0] < 2 && casts[0] == asks[0] && opt(d, "Cast Kilo") >= 0) {
                    if (casts[0] == 0) taxes.add(box.apply(d));
                    casts[0]++;
                    return pick(d, opt(d, "Cast Kilo"));
                }
                return null;
            });
            BoardsQaTests.Bot opp = new BoardsQaTests.Bot(d -> {
                if (is(d, "target")) return opt(d, "Kilo") >= 0 ? pick(d, opt(d, "Kilo")) : null;
                if (is(d, "priority") && !theirs[0] && BoardsQaTests.stackEmpty(d) && BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", kilo) == 1 && opt(d, "Cast " + spell) >= 0) {
                    theirs[0] = true;
                    return pick(d, opt(d, "Cast " + spell));
                }
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0command=" + kilo + "|IsCommander", "p1command=Mister Fantastic|IsCommander", "p0battlefield=" + many("Island;Mountain;Plains", 5), "p0hand=Lightning Bolt",
                    "p1hand=" + spell, "p1battlefield=" + many("Island", 6)), null, forge.game.GameType.Commander, 5, you, opp);
            // (both casts in one turn: 3 and 3 from the hand, 3 and 5 from the command zone)
            String want = home ? "[Command cast 0 tax 0, Command cast 1 tax 2, Battlefield cast 2 tax 4 paid 8]" : "[Command cast 0 tax 0, Hand cast 1 tax 2, Battlefield cast 1 tax 2 paid 6]";
            System.out.println("  " + spell + ", " + (home ? "command zone" : "hand") + ": asked " + asks[0] + " " + taxes);
            if (asks[0] != 1 || !taxes.toString().equals(want)) bad.add(spell + ", " + (home ? "command zone" : "hand") + ": asked " + asks[0] + " times, " + taxes + ", not " + want);
        }
    }

    private static void cashedIn(List<String> bad) throws Exception {
        String ship = "Smuggler's Copter", sphere = "Commander's Sphere";
        String[][] rows = {   // the AI's spell, yours, what it takes ("": nothing said, only shown)
            { "Return to Dust", sphere + ";" + ship, ship }, { "Return to Dust", "Hedron Archive;Wastes;Wastes;" + ship, ship },
            { "Return to Dust", "Hedron Archive|Tapped;" + ship, "Hedron Archive" },   // it can't be sacrificed now: the dearer one, as before
            { "Return to Dust", sphere, sphere },   // the only target: as before
            { "Disenchant", sphere + ";" + ship, "" } };
        for (String[] w : rows) {
            AiChoiceTests.Seat a = AiChoiceTests.board(2, 4, d -> is(d, "attack") ? pick(d) : null, "p1hand=" + w[0], "p1battlefield=" + many("Plains", 6) + ";Hill Giant", "p0battlefield=" + w[1]);
            List<String> c = a.cast("Opponent", w[0]);
            String first = c.isEmpty() ? "nothing" : c.get(0);
            System.out.println("  " + w[0] + " against " + w[1] + ": " + first);
            if (!w[2].isEmpty() && !first.matches(".*-> \\[?" + java.util.regex.Pattern.quote(w[2]) + ".*")) bad.add(w[0] + " against " + w[1] + ": " + first + ", not " + w[2]);
        }
    }
}
