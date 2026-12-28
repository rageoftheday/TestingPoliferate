// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/** Issue 39: Auto-pay taps first what untaps again before your next turn (Bender's Waterskin, Seedborn Muse, Unwinding Clock). */
final class BackSoonTests {
    private BackSoonTests() {}

    static final String[][] TESTS = { { "backSoonBoards", "always" }, { "backSoonKeeps", "always" }, { "backSoonOthers", "always" }, { "backSoonTheirTurn", "always" }, { "backSoonAsBefore", "always" }, { "backSoonOnlyAny", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "backSoonBoards" -> boards();
            case "backSoonKeeps" -> keeps();
            case "backSoonOthers" -> others();
            case "backSoonTheirTurn" -> theirTurn();
            case "backSoonAsBefore" -> asBefore();
            case "backSoonOnlyAny" -> onlyAny();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static final String W = "Bender's Waterskin";

    /** Casts the card with Auto; what the preview said and what is tapped with the spell on the stack must be this. No question in between. */
    private static void cast(List<String> bad, String title, String spell, String hand, String field, String want, String... more) throws Exception {
        cast(bad, title, spell, hand, field, want, "{}", 2, more);
    }
    private static void cast(List<String> bad, String title, String spell, String hand, String field, String want, String stops, int players, String... more) throws Exception {
        List<String> asked = new ArrayList<>();
        String[] plan = { "" }, tapped = { null };
        boolean[] done = { false };
        HuntStopsTests.Seat you = new HuntStopsTests.Seat(stops, d -> {
            if (is(d, "priority") && !done[0]) {
                int o = BoardsQaTests.opt(d, "Cast " + spell);
                if (o >= 0) { done[0] = true; return BoardsQaTests.pick(d, o); }
                return null;
            }
            if (is(d, "payMana") && plan[0].isEmpty()) plan[0] = String.join(", ", HoldUpTests.names(d));
            else if (done[0] && !is(d, "priority") && !is(d, "attack") && !is(d, "scry")) asked.add(ScriptPolicy.str(d, "kind") + " " + ScriptPolicy.str(d, "prompt"));
            if (done[0] && is(d, "priority")) { JsonObject r = new JsonObject(); r.addProperty("seq", d.get("seq").getAsInt()); r.addProperty("concede", true); return r; }
            return null;
        });
        List<String> lines = new ArrayList<>(List.of("p0hand=" + spell + ";Ornithopter" + (hand.isEmpty() ? "" : ";" + hand), "p0battlefield=Mogg Fanatic;" + field, "p0library=" + BoardsQaTests.many("Plains", 10)));
        lines.addAll(List.of(more));
        BoardsQaTests.Bot[] seats = new BoardsQaTests.Bot[players];
        seats[0] = new BoardsQaTests.Bot(d -> null) {   // looks at every message; the Fanatic and the Ornithopter are there so that the turn stops once more after the spell
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                if (m.has("state") && tapped[0] == null && resolved(m, spell)) tapped[0] = tapped(m);
                return you.onMessage(m);
            }
        };
        for (int i = 1; i < players; i++) seats[i] = HuntStopsTests.bot();
        HuntStopsTests.go(HuntStopsTests.board(players, lines.toArray(new String[0])), null, forge.game.GameType.Constructed, 3, seats);
        System.out.println("  " + title + ": plan [" + plan[0] + "] tapped [" + tapped[0] + "] asked " + asked);
        if (want.endsWith("?") && asked.isEmpty() && plan[0].contains(want.substring(0, want.length() - 1)) && plan[0].equals(tapped[0])) return;   // "X?": X is among them
        if (!want.equals(plan[0]) || !want.equals(tapped[0]) || !asked.isEmpty()) bad.add(title + ": want [" + want + "] plan [" + plan[0] + "] tapped [" + tapped[0] + "] asked " + asked);
    }
    /** The spell has left the stack: it is in play or in the graveyard. */
    private static boolean resolved(JsonObject m, String spell) {
        JsonObject me = LiveTests.playerIn(m, "You");
        for (String zone : List.of("battlefield", "graveyard")) for (JsonElement e : me.getAsJsonArray(zone)) if (spell.equals(ScriptPolicy.str(e.getAsJsonObject(), "name"))) return true;
        return false;
    }
    private static String tapped(JsonObject d) {
        List<String> out = new ArrayList<>();
        for (JsonElement e : LiveTests.playerIn(d, "You").getAsJsonArray("battlefield")) {
            JsonObject c = e.getAsJsonObject();
            if (c.has("tapped") && c.get("tapped").getAsBoolean()) for (int i = 0; i < (c.has("count") ? c.get("count").getAsInt() : 1); i++) out.add(ScriptPolicy.str(c, "name"));
        }
        java.util.Collections.sort(out);
        return String.join(", ", out);
    }

    /** The boards of the issue. */
    private static void boards() throws Exception {
        List<String> bad = new ArrayList<>();
        cast(bad, "one colour", "Savannah Lions", "", W + ";Plains", W);
        cast(bad, "colour and any", "Silvercoat Lion", "", W + ";Plains;Island", W + ", Island", "p0hand=Silvercoat Lion;Savannah Lions");
        cast(bad, "twice the colour", "Knight of Meadowgrain", "", W + ";Plains;Plains;Island", W + ", Plains");
        cast(bad, "two colours", "Hanna, Ship's Navigator", "", W + ";Plains;Island;Island", W + ", Island, Plains");
        cast(bad, "only any", "Ornithopter of Paradise", "", W + ";Plains;Plains", W + ", Plains");
        cast(bad, "two of them, two colours", "Hanna, Ship's Navigator", "", W + ";" + W + ";Forest;Forest", W + ", " + W + ", Forest");
        check(bad.isEmpty(), String.join(" | ", bad));
    }

    /** A colour only it makes stays open for what else you can cast now. */
    private static void keeps() throws Exception {
        List<String> bad = new ArrayList<>();
        cast(bad, "the only blue for an instant", "Savannah Lions", "Opt", W + ";Plains", "Plains");
        cast(bad, "the only blue for a sorcery this turn", "Savannah Lions", "Ponder", W + ";Plains", "Plains");
        cast(bad, "a card too dear anyway", "Savannah Lions", "Divination", W + ";Plains", W);
        cast(bad, "another land makes the blue", "Savannah Lions", "Opt", W + ";Plains;Island", W);
        check(bad.isEmpty(), String.join(" | ", bad));
    }

    /** What untaps because of another card; only while another player's untap step comes before yours. */
    private static void others() throws Exception {
        List<String> bad = new ArrayList<>();
        cast(bad, "Unwinding Clock and a rock", "Savannah Lions", "", "Unwinding Clock;Plains;Manalith", "Manalith");
        cast(bad, "Unwinding Clock, a rock for any", "Ornithopter of Paradise", "", "Unwinding Clock;Plains;Plains;Mind Stone", "Mind Stone, Plains");
        cast(bad, "Seedborn Muse: all come back, the Tower stays as before", "Savannah Lions", "", "Seedborn Muse;Command Tower;Plains", "Plains");
        cast(bad, "Prophet of Kruphix: the land before the artifact", "Savannah Lions", "", "Prophet of Kruphix;Manalith;Plains", "Plains");
        cast(bad, "Murkfiend Liege: a creature that can still attack is not tapped", "Llanowar Elves", "", "Murkfiend Liege;Fyndhorn Elves;Forest", "Forest");
        cast(bad, "four players", "Silvercoat Lion", "", W + ";Plains;Plains", W + ", Plains", "{}", 4);
        check(bad.isEmpty(), String.join(" | ", bad));
    }

    /** On another player's turn: with your own untap step next nothing comes back sooner than the lands. */
    private static void theirTurn() throws Exception {
        List<String> bad = new ArrayList<>();
        String stops = "{'myStops':['MAIN1'],'theirStops':['MAIN1','MAIN2','END_OF_TURN']}";
        cast(bad, "you are next", "Raise the Alarm", "", W + ";Plains;Plains", "Plains, Plains", stops, 2, "activeplayer=p1");
        cast(bad, "somebody else is next", "Raise the Alarm", "", W + ";Plains;Plains", W + ", Plains", stops, 4, "activeplayer=p1");
        check(bad.isEmpty(), String.join(" | ", bad));
    }

    /** Nothing changes without such a card, or for a player who chose Forge's plan. */
    private static void asBefore() throws Exception {
        List<String> bad = new ArrayList<>();
        cast(bad, "Manalith alone", "Silvercoat Lion", "", "Manalith;Plains;Island", "Island, Plains");
        cast(bad, "City of Brass alone", "Silvercoat Lion", "", "City of Brass;Plains;Island", "Island, Plains");
        cast(bad, "Forge's plan chosen", "Silvercoat Lion", "", W + ";Plains;Island", "Island, Plains", "{'payMode':'forge'}", 2);
        check(bad.isEmpty(), String.join(" | ", bad));
    }

    /** fb-0501 (Leyline of Resonance, the other four sources all for any colour): Forge's plan paid and left the Waterskin untapped. */
    private static void onlyAny() throws Exception {
        List<String> bad = new ArrayList<>();
        String leyline = "Leyline of Resonance", rocks = "Manalith, Manalith, Manalith";
        cast(bad, "four others for any colour", leyline, "", "Manalith;Manalith;Manalith;Manalith;" + W, W + ", " + rocks);
        cast(bad, "one land of the colour", leyline, "", "Mountain;Manalith;Manalith;Manalith;" + W, W + ", Manalith, Manalith, Mountain");
        cast(bad, "lands do for the rest", "Silvercoat Lion", "", "Manalith;Plains;" + W, W + ", Plains");
        cast(bad, "a colour only the two make", "Hanna, Ship's Navigator", "", "Manalith;Plains;Plains;" + W, W + ", Plains, Plains");
        cast(bad, "the only blue for an instant", "Silvercoat Lion", "Opt", "Unwinding Clock;Manalith;Plains;Plains", "Plains, Plains");
        cast(bad, "no such card: as before", leyline, "", "Manalith;Manalith;Manalith;Manalith;Mountain", rocks + ", Mountain");
        // the report's own board: which three of the four is Forge's business, the Waterskin is among them
        cast(bad, "the report's board", leyline, "", "Fellwar Stone;Path of Ancestry;Command Tower;Arcane Signet;" + W, W + "?", "p0command=Krenko, Mob Boss|IsCommander");
        check(bad.isEmpty(), String.join(" | ", bad));
    }
}
