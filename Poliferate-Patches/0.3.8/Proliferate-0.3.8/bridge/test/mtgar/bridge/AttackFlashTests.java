// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.google.gson.JsonObject;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * Two reports by Mcload. fb-0466: an AI cast Portal Mage in answer to a creature spell; it only does something when it enters while
 * attackers are declared. fb-0461: does an AI at 27 life block a commander that would bring it to 21 commander damage?
 */
final class AttackFlashTests {
    private AttackFlashTests() {}

    static final String[] TESTS = { "aiAttackFlash", "aiBlocksCommander" };

    static void run(String name) throws Exception { if (name.equals("aiAttackFlash")) flash(); else commander(); }

    /** Casts the card first, then the attacker goes at that player on turn 1. */
    private static Function<JsonObject, JsonObject> castThenAttack(String card, String attacker, String target) {
        Function<JsonObject, JsonObject> cast = AiChoiceTests.castOnce(card);
        return d -> {
            if (!is(d, "attack") || turn(d) != 1) return cast.apply(d);
            for (int i = 0; i < d.getAsJsonArray("options").size(); i++) {
                JsonObject o = d.getAsJsonArray("options").get(i).getAsJsonObject();
                if (o.toString().contains(attacker) && target.equals(ScriptPolicy.str(o, "defender"))) return pick(d, i);
            }
            return null;
        };
    }

    private static AiChoiceTests.Seat mage(int players, String card, String attackers, int until) throws Exception {
        List<String> b = new ArrayList<>(List.of("p0hand=Grizzly Bears", "p0battlefield=Forest;Forest" + attackers, "p1hand=" + card,
                "p1battlefield=" + many("Island", 4) + ";" + many("Plains", 2)));
        if (players > 2) b.add("p2life=20");
        return AiChoiceTests.board(players, until, castThenAttack("Grizzly Bears", "Colossal Dreadmaw", "Opponent"), b.toArray(new String[0]));
    }

    private static void flash() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String card : new String[] { "Portal Mage", "Misleading Signpost", "Tuvok, Chief Tactical Officer" }) {
            AiChoiceTests.Seat a = mage(3, card, ";Colossal Dreadmaw", 2);
            List<String> c = a.cast("Opponent", card);
            if (!a.has("ATTACK You -> Opponent")) bad.add(card + ": the test's attack didn't happen");
            if (c.isEmpty() || !c.get(0).contains("COMBAT_DECLARE_ATTACKERS")) bad.add(card + ", attacked: " + c);
            if (a.life("Opponent") != 30 || a.life("Third") != 14) bad.add(card + ": the Dreadmaw isn't sent on, Opponent " + a.life("Opponent") + ", Third " + a.life("Third"));
        }
        AiChoiceTests.Seat calm = mage(3, "Portal Mage", "", 2);
        // (you give up on turn 4; with one opponent left it is just a creature)
        List<String> early = calm.cast("Opponent", "Portal Mage").stream().filter(l -> l.matches(".*@ turn [123] .*")).toList();
        if (!early.isEmpty()) bad.add("nobody attacks: it is kept, " + early);
        // one opponent only: nobody to send the attacker to, so it is just a creature and is played as before
        AiChoiceTests.Seat duel = mage(2, "Portal Mage", "", 3);
        if (duel.cast("Opponent", "Portal Mage").size() != 1) bad.add("1 against 1: it is still played");
        // other creatures with flash don't wait for an attack
        AiChoiceTests.Seat other = mage(3, "Brineborn Cutthroat", "", 3);
        if (other.cast("Opponent", "Brineborn Cutthroat").size() != 1) bad.add("another creature with flash is still played");
        check(bad.isEmpty(), String.join("\n    ", bad));
    }

    private static void commander() throws Exception {
        List<String> bad = new ArrayList<>();
        String[] plain = { "Isamaru, Hound of Konda", "|Counters:P1P1=8" }, tramples = { "Ghalta, Primal Hunger", "" };   // 10/10 like the reported one, and 12/12 with trample
        for (String target : new String[] { "Opponent", "Third", "Fourth" }) for (int players : target.equals("Opponent") ? new int[] { 2, 4 } : new int[] { 4 }) for (String[] who : new String[][] { plain, tramples }) {
            // the damage from before is there at your first priority, so something to cast comes before the attack
            AiChoiceTests.ask = g -> named(g, target).addCommanderDamage(g.getCardsIn(forge.game.zone.ZoneType.Battlefield).stream().filter(c -> c.getName().equals(who[0])).findFirst().get(), 13);
            int me = List.of("You", "Opponent", "Third", "Fourth").indexOf(target);
            int[] most = { -1 };
            AiChoiceTests.Seat s = AiChoiceTests.board(players, 2, castThenAttack("Grizzly Bears", who[0], target), "p0hand=Grizzly Bears", "p0battlefield=Forest;Forest;" + who[0] + "|IsCommander" + who[1], "p" + me + "life=27",
                    "p" + me + "battlefield=" + many("Memnite", 3) + ";Hill Giant;Giant Spider;Colossal Dreadmaw");
            for (var e : named(s.game, target).getCommanderDamage()) most[0] = Math.max(most[0], e.getValue());
            System.out.println("  " + players + " players, " + who[0] + " at " + target + ": " + most[0] + " commander damage");
            if (!s.has("ATTACK You -> " + target) || most[0] < 13 || most[0] >= 21) bad.add(players + " players, " + who[0] + " at " + target + ": " + most[0] + " commander damage");
        }
        check(bad.isEmpty(), String.join("\n    ", bad));
    }

    private static forge.game.player.Player named(forge.game.Game g, String name) {
        return g.getRegisteredPlayers().stream().filter(p -> p.getName().equals(name)).findFirst().get();
    }
}
