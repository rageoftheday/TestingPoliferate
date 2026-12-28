// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.zone.ZoneType;

/** The player reports of Dec 28, 2026. */
final class ReportsDec28Tests {
    private ReportsDec28Tests() {}

    static final String[] TESTS = { "r28Inspirit", "r28Worldslayer", "r28Arachno", "r28FaceOfBoe" };

    static void run(String name) throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        switch (name) {
            case "r28Inspirit" -> inspirit(f);
            case "r28Worldslayer" -> worldslayer(f);
            case "r28Arachno" -> arachno(f);
            case "r28FaceOfBoe" -> faceOfBoe(f);
            default -> throw new IllegalArgumentException(name);
        }
        f.done();
    }

    /** fb-0506: the AI's Inspirit, Flagship Vessel puts its counters somewhere at the beginning of combat. */
    private static void inspirit(AiChoiceTests.Findings f) throws Exception {
        String ship = "p1battlefield=Inspirit, Flagship Vessel|Counters:CHARGE=1;";
        Card cannon = after(ship + "Lux Cannon", "Lux Cannon");
        f.check(cannon.getCounters(CounterEnumType.CHARGE) >= 2, "Lux Cannon gets two charge counters: " + cannon.getCounters());
        Card memnite = after(ship + "Memnite;Mind Stone", "Memnite");
        f.check(memnite.getCounters(CounterEnumType.P1P1) == 1 && memnite.getCounters(CounterEnumType.CHARGE) == 0, "only a creature can use one: Memnite gets the +1/+1 counter: " + memnite.getCounters());
        Card chalice = after(ship + "Chalice of the Void|Counters:CHARGE=1", "Chalice of the Void");
        f.check(chalice.getCounters(CounterEnumType.CHARGE) == 1, "Chalice of the Void keeps its number: " + chalice.getCounters());
        Card yours = after(ship + "Mind Stone", "Lux Cannon", "p0battlefield=Lux Cannon");
        f.check(yours.getCounters(CounterEnumType.CHARGE) == 0, "your Lux Cannon gets none: " + yours.getCounters());
    }

    private static Card after(String ai, String card, String... more) throws Exception {
        List<String> lines = new ArrayList<>(List.of(more));
        lines.add(ai);
        AiChoiceTests.Seat s = AiChoiceTests.board(2, 3, d -> null, lines.toArray(new String[0]));
        for (forge.game.player.Player p : s.game.getRegisteredPlayers()) for (Card c : p.getCardsIn(ZoneType.Battlefield)) if (c.getName().equals(card)) return c;
        throw new AssertionError(card + " is gone: " + s.log);
    }

    private static int count(AiChoiceTests.Seat s, int who, String card) {
        int n = 0;
        for (Card c : s.game.getRegisteredPlayers().get(who).getCardsIn(ZoneType.Battlefield)) if (c.getName().startsWith(card)) n++;
        return n;
    }

    /** fb-0510: Worldslayer on Zurgo destroys creatures as well as lands; Zurgo (your turn) and Worldslayer stay. */
    private static void worldslayer(AiChoiceTests.Findings f) throws Exception {
        JsonObject[] then = { null };   // your second main phase, right after the hit
        AiChoiceTests.board(3, 2, d -> {
            if (then[0] == null && BoardsQaTests.phase(d).equals("MAIN2")) then[0] = d.getAsJsonObject("state");
            return BoardsQaTests.is(d, "attack") ? choose(d, "Zurgo") : null;
        }, "p0hand=Darksteel Relic", "p0battlefield=Zurgo Helmsmasher|Id:11;Worldslayer|Id:12|AttachedTo:11;Mountain;Grizzly Bears",
                "p1battlefield=Forest;Grizzly Bears|Tapped;Darksteel Myr|Tapped", "p2battlefield=Island;Wind Drake|Tapped");
        f.check(then[0] != null, "looked at right after the hit");
        if (then[0] == null) return;
        f.check(on(then[0], "You", "Mountain") + on(then[0], "Opponent", "Forest") + on(then[0], "Third", "Island") == 0, "every land is gone");
        f.check(on(then[0], "You", "Grizzly Bears") + on(then[0], "Opponent", "Grizzly Bears") + on(then[0], "Third", "Wind Drake") == 0, "and every creature that can be destroyed");
        f.check(on(then[0], "You", "Zurgo Helmsmasher") == 1 && on(then[0], "You", "Worldslayer") == 1 && on(then[0], "Opponent", "Darksteel Myr") == 1, "Zurgo, Worldslayer and an indestructible creature stay");
    }

    private static int on(JsonObject state, String who, String card) { return BoardsQaTests.count(state, who, "battlefield", card); }

    /** fb-0513: two attackers, Arachnogenesis, with and without Spiders in front of them. */
    private static void arachno(AiChoiceTests.Findings f) throws Exception {
        for (boolean block : new boolean[] { false, true }) {
            boolean[] cast = { false }, blocked = { false };
            AiChoiceTests.Seat s = AiChoiceTests.board(2, 3, d -> {
                if (BoardsQaTests.is(d, "block")) {
                    if (!block || d.getAsJsonArray("options").isEmpty()) return null;
                    blocked[0] = true;
                    return BoardsQaTests.pick(d, d.getAsJsonArray("options").get(0).getAsJsonObject().get("id").getAsInt());
                }
                if (!BoardsQaTests.is(d, "priority") || BoardsQaTests.turn(d) != 2 || !BoardsQaTests.phase(d).contains("ATTACKERS")) return null;
                JsonObject r = choose(d, "Arachnogenesis");
                if (r != null) cast[0] = true;
                return r;
            }, "p0hand=Arachnogenesis", "p0battlefield=Forest;Forest;Forest", "p1battlefield=Brindle Boar;Axebane Beast");
            System.out.println("  Arachnogenesis, block " + block + ": cast " + cast[0] + ", blocked " + blocked[0] + ", " + s.log);
            f.check(cast[0] && (!block || blocked[0]), "two attackers, the spell is cast" + (block ? ", a Spider blocks" : ""));
            f.check(s.life("You") == 30, "no damage to you: " + s.life("You"));
            f.check(count(s, 0, "Spider") == 2, "both Spiders live: " + count(s, 0, "Spider"));
        }
    }

    /** Found by an automatic game (PreconSoak, Dec 28): The Face of Boe offered the suspend spells of every hand, and the AI that had it lost its turn to an error. */
    private static void faceOfBoe(AiChoiceTests.Findings f) throws Exception {
        StringBuilder asked = new StringBuilder();
        boolean[] used = { false };
        AiChoiceTests.board(2, 2, d -> {
            if (used[0] && !BoardsQaTests.is(d, "priority")) asked.append(d);
            if (used[0] || !BoardsQaTests.is(d, "priority")) return null;
            JsonObject r = choose(d, "The Face of Boe");
            used[0] = r != null;
            return r;
        }, "p0hand=Rift Bolt", "p0battlefield=The Face of Boe;Mountain", "p1hand=Search for Tomorrow", "p1battlefield=Forest");
        f.check(used[0] && asked.indexOf("Rift Bolt") >= 0, "you are asked about your Rift Bolt: " + used[0] + " " + asked);
        f.check(asked.indexOf("Search for Tomorrow") < 0, "and never see the opponent's card: " + asked);
        AiChoiceTests.Seat s = AiChoiceTests.board(2, 3, d -> null, "p1hand=Rift Bolt;Raging Goblin", "p1battlefield=The Face of Boe;Mountain;Mountain");
        f.check(count(s, 1, "Raging Goblin") == 1, "the AI with The Face of Boe still plays its cards: " + s.log);
        int left = 0;
        for (Card c : s.game.getRegisteredPlayers().get(1).getCardsIn(ZoneType.Hand)) if (c.getName().equals("Rift Bolt")) left++;
        f.check(left == 0, "and casts Rift Bolt with it: " + s.log);
    }

    private static JsonObject choose(JsonObject d, String label) {
        int id = BoardsQaTests.opt(d, label);
        return id < 0 ? null : BoardsQaTests.pick(d, id);
    }
}
