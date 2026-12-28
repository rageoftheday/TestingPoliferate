package mtgar.bridge;

import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import mtgar.bridge.RowsCastTests.Game;

/**
 * 0.3.6: card and interaction reports. Each entry of TESTS: name, "always" or "named" (runs only when named).
 *   cardsFaceDownExile   fb-0226: Scarlet Witch, Chaotic Avenger: two cards exiled face down are two choices with their own names, the
 *                        second can be cast, two copies of one card are one tile, and the opponent never sees a name. Foretold
 *                        cards, and Gonti's, are offered by name and stay secret too
 *   cardsConvokeLife     fb-0217: with K'rrik out you choose whether a convoking black creature pays {B} or the generic part; without
 *                        him nothing is asked
 *   cardsFreeCastHalves  known no. 50: cascade into a card with two halves, Cancel at "Which ability?" offers it again
 *   cardsFreeCastCopy    known no. 6: Mizzix's Mastery, Cancel at the copy's target offers it again
 *   cardsSacrificeMana   known no. 19: the creature chosen for Emerge / Offering is tapped for mana first, then sacrificed
 *   cardsFoundry         known no. 20: Fabrication Foundry's second ability is offered when some X works, and only then
 */
final class Cards036Tests {
    private Cards036Tests() {}

    static final String[][] TESTS = {
        {"cardsFaceDownExile", "always"}, {"cardsConvokeLife", "always"}, {"cardsFreeCastHalves", "always"},
        {"cardsFreeCastCopy", "always"}, {"cardsSacrificeMana", "always"}, {"cardsFoundry", "always"},
    };

    static void run(String name) throws Exception {
        RowsCastTests.red = 0;
        switch (name) {
            case "cardsFaceDownExile" -> faceDownExile();
            case "cardsConvokeLife" -> convokeLife();
            case "cardsFreeCastHalves" -> freeCastHalves();
            case "cardsFreeCastCopy" -> freeCastCopy();
            case "cardsSacrificeMana" -> sacrificeMana();
            case "cardsFoundry" -> foundry();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
        LiveTests.check(RowsCastTests.red == 0, RowsCastTests.red + " check(s) marked WRONG above");
    }

    private static Game play(String name, String board, List<String> you, String... opp) throws Exception { return RowsCastTests.play(name, board, you, opp); }

    /** The tiles a question shows: cards with the same "group" are one. */
    private static int tiles(JsonObject d) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("card")) out.add(o.has("group") ? o.get("group").getAsString() : "#" + o.get("id"));
        }
        return out.size();
    }

    /** Was the opponent sent this while the game went on? (When a player leaves, the rules turn all their face-down cards up.) */
    private static boolean saw(Game g, String text) {
        synchronized (g.opp().received()) { for (JsonObject m : g.opp().received()) if (m.toString().contains(text) && !m.toString().contains("\"eliminated\":true") && !m.toString().contains("\"gameOver\"")) {
            String s = m.toString();
            System.out.println("  the opponent was sent (" + s.substring(0, Math.min(160, s.length())) + "): ..." + s.substring(Math.max(0, s.indexOf(text) - 300), Math.min(s.length(), s.indexOf(text) + 200)));
            return true;
        } }
        return false;
    }

    // ------------------------------------------------------------------ fb-0226

    private static void faceDownExile() throws Exception {
        String witch = "bf=Scarlet Witch, Chaotic Avenger;Island\nobf=Mountain\nlib=";
        Game g = play("Scarlet Witch, two cards", witch + "Divination;Hulk, Strongest There Is;6 Island", List.of("attack|Scarlet Witch", "select|Divination", "priority|PASS"));
        JsonObject d = g.q("select", "Scarlet Witch");
        g.ok(tiles(d) == 2 && RowsCastTests.offered(d, "Divination (face down)", "Hulk, Strongest There Is (face down)"), "each card is a tile with its own name: " + RowsCastTests.labelsOf(d));
        g.ok(g.zone("You", "graveyard").contains("Divination"), "Divination was cast: " + g.zone("You", "graveyard"));
        g.ok(!saw(g, "Hulk, Strongest"), "the opponent never sees the other card's name");
        g = play("Scarlet Witch, two of one card", witch + "Divination;Divination;6 Island", List.of("attack|Scarlet Witch", "select|Divination", "priority|PASS"));
        d = g.q("select", "Scarlet Witch");
        g.ok(tiles(d) == 1, "two Divinations are one tile: " + RowsCastTests.labelsOf(d));
        g.ok(g.zone("You", "graveyard").contains("Divination"), "and one was cast: " + g.zone("You", "graveyard"));
        g = play("two foretold cards", "hand=Behold the Multiverse;Saw It Coming\nbf=6 Island\nobf=Mountain", List.of("priority|Foretell", "priority|Foretell", "T3:priority|Cast Behold the Multiverse", "priority|PASS"));
        g.used();
        g.ok(g.zone("You", "graveyard").contains("Behold the Multiverse") && !saw(g, "Saw It Coming"), "each is cast by its own name, the other stays secret: " + g.zone("You", "graveyard"));
        g = play("Gonti", "hand=Gonti, Lord of Luxury\nbf=6 Swamp\nolib=Shock;Hill Giant;8 Plains", List.of("priority|Cast Gonti", "select|Shock", "priority|Cast Shock", "target|Opponent", "priority|PASS"));
        g.used();
        g.ok(LiveTests.life(last(g), "Opponent") == 18, "the card Gonti exiled is cast: " + LiveTests.life(last(g), "Opponent"));
    }

    // ------------------------------------------------------------------ fb-0217

    private static void convokeLife() throws Exception {
        // Hoarding Broodlord: {5}{B}{B}{B}, convoke
        String board = "hand=Hoarding Broodlord\nbf=K'rrik, Son of Yawgmoth;Walking Corpse;Scathe Zombies;4 Swamp";
        Game g = play("K'rrik, both for the generic part", board, List.of("priority|Cast Hoarding Broodlord", "convoke|Walking Corpse", "confirm|{1}", "convoke|Scathe Zombies", "confirm|{1}"));
        g.ok(g.qs("confirm", "Tap Walking Corpse for {B}, or for {1}").size() == 1, "asked which part Walking Corpse pays: " + g.qs("confirm", "").size());
        List<JsonObject> pay = g.qs("payMana", "");
        g.ok(!pay.isEmpty() && RowsCastTests.s(pay.get(0), "prompt").contains("{3}{B}{B}{B}"), "all three {B} are left for life: " + (pay.isEmpty() ? "" : RowsCastTests.s(pay.get(0), "prompt")));
        g = play("K'rrik, for {B}", board, List.of("priority|Cast Hoarding Broodlord", "convoke|Walking Corpse", "confirm|{B}"));
        pay = g.qs("payMana", "");
        g.ok(!pay.isEmpty() && RowsCastTests.s(pay.get(0), "prompt").contains("{5}{B}{B}"), "or it pays a {B}: " + (pay.isEmpty() ? "" : RowsCastTests.s(pay.get(0), "prompt")));
        g = play("without K'rrik", board.replace("K'rrik, Son of Yawgmoth", "Swamp"), List.of("priority|Cast Hoarding Broodlord", "convoke|Walking Corpse"));
        g.never("confirm", "Tap Walking Corpse");
        pay = g.qs("payMana", "");
        g.ok(!pay.isEmpty() && RowsCastTests.s(pay.get(0), "prompt").contains("{5}{B}{B}"), "it pays a {B} as before: " + (pay.isEmpty() ? "" : RowsCastTests.s(pay.get(0), "prompt")));
    }

    // ------------------------------------------------------------------ free casts, Cancel

    private static void again(Game g, String card, String where) {
        List<JsonObject> l = g.qs("confirm", card + " isn't cast yet. Cast it after all?");
        g.ok(l.size() == 1 && RowsCastTests.s(l.get(0), "prompt").contains(where), "offered again once, and says what happens else: " + (l.isEmpty() ? "" : RowsCastTests.s(l.get(0), "prompt")));
    }

    private static void freeCastHalves() throws Exception {
        String board = "hand=Bloodbraid Elf\nbf=2 Mountain;2 Forest\nlib=Forest;Bonecrusher Giant;6 Mountain";
        Game g = play("cascade, Cancel, then the giant", board, List.of("priority|Cast Bloodbraid Elf", "confirm|Yes", "chooseAbility|Cancel", "confirm|Yes", "chooseAbility|Bonecrusher Giant", "priority|PASS"));
        again(g, "Bonecrusher Giant", "bottom of your library");
        g.ok(g.zone("You", "battlefield").contains("Bonecrusher Giant"), "and it is cast: " + g.zone("You", "battlefield"));
        g = play("cascade, Cancel, No", board, List.of("priority|Cast Bloodbraid Elf", "confirm|Yes", "chooseAbility|Cancel", "confirm|No", "priority|PASS"));
        again(g, "Bonecrusher Giant", "bottom of your library");
        g.ok(!g.zone("You", "battlefield").contains("Bonecrusher Giant") && !g.zone("You", "exile").contains("Bonecrusher Giant"), "No: it is gone");
        g = play("cascade, one half at once", board, List.of("priority|Cast Bloodbraid Elf", "confirm|Yes", "chooseAbility|Stomp", "target|Opponent", "priority|PASS"));
        g.never("confirm", "isn't cast yet");
    }

    private static void freeCastCopy() throws Exception {
        String board = "hand=Mizzix's Mastery\nbf=4 Mountain\ngy=Lightning Bolt";
        Game g = play("Mizzix's Mastery, Cancel, then cast", board, List.of("priority|Cast Mizzix's Mastery", "target|Lightning Bolt", "confirm|Yes", "target|Cancel", "confirm|Yes", "target|Opponent", "priority|PASS"));
        again(g, "Lightning Bolt", "");
        g.ok(LiveTests.life(last(g), "Opponent") == 17, "the copy deals 3: " + LiveTests.life(last(g), "Opponent"));
        g = play("Mizzix's Mastery, Cancel, No", board, List.of("priority|Cast Mizzix's Mastery", "target|Lightning Bolt", "confirm|Yes", "target|Cancel", "confirm|No"));
        again(g, "Lightning Bolt", "");
        g.ok(LiveTests.life(last(g), "Opponent") == 20 && g.zone("You", "exile").stream().filter("Lightning Bolt"::equals).count() == 1, "no copy is left behind: " + g.zone("You", "exile"));
        g = play("Mizzix's Mastery overloaded, two spells", "hand=Mizzix's Mastery\nbf=8 Mountain\ngy=Lightning Bolt;Shock", List.of("priority|Overload", "select|Lightning Bolt", "target|Cancel", "confirm|Yes", "target|Opponent", "target|Opponent", "priority|PASS"));
        again(g, "Lightning Bolt", "");
        g.ok(LiveTests.life(last(g), "Opponent") == 15, "after Cancel both copies are still cast, 5 damage: " + LiveTests.life(last(g), "Opponent"));
    }

    private static JsonObject last(Game g) {
        JsonObject last = null;
        for (JsonObject m : g.msgs()) if (m.has("state") && !"gameOver".equals(RowsCastTests.s(m, "type")) && LiveTests.playerIn(m, "Opponent") != null) last = m;
        return last;
    }

    // ------------------------------------------------------------------ known no. 19

    private static void sacrificeMana() throws Exception {
        // Leyline Prowler ({T}: one mana of any colour, mana value 3): {5}{U}{U} becomes {2}{U}{U}, three Islands and the Prowler itself
        Game g = play("emerge from a creature that makes mana", "hand=Elder Deep-Fiend\nbf=3 Island;Leyline Prowler", List.of("priority|Emerge", "select|Leyline Prowler", "payMana|Leyline Prowler", "priority|PASS"));
        g.used();
        g.ok(g.zone("You", "battlefield").contains("Elder Deep-Fiend") && g.zone("You", "graveyard").contains("Leyline Prowler"), "tapped, then sacrificed: " + g.zone("You", "battlefield") + " / " + g.zone("You", "graveyard"));
        g = play("the same with Auto", "hand=Elder Deep-Fiend\nbf=3 Island;Leyline Prowler", List.of("priority|Emerge", "select|Leyline Prowler", "payMana|Auto", "priority|PASS"));
        g.ok(g.zone("You", "battlefield").contains("Elder Deep-Fiend"), "Auto taps it too: " + g.zone("You", "battlefield"));
        // Blood Pet makes mana by sacrificing itself: never both
        g = play("Blood Pet", "hand=Elder Deep-Fiend\nbf=6 Island;Blood Pet", List.of("priority|Emerge", "select|Blood Pet"));
        List<JsonObject> pay = g.qs("payMana", "");
        g.ok(!pay.isEmpty() && RowsCastTests.option(pay.get(0), "Blood Pet") == null, "it isn't offered for mana: " + (pay.isEmpty() ? "" : RowsCastTests.labelsOf(pay.get(0))));

        g = play("cancelled", "hand=Elder Deep-Fiend\nbf=3 Island;Leyline Prowler", List.of("priority|Emerge", "select|Leyline Prowler", "payMana|Leyline Prowler", "payMana|Cancel"));
        g.ok(g.zone("You", "battlefield").contains("Leyline Prowler") && g.zone("You", "hand").contains("Elder Deep-Fiend"), "Cancel gives it back untapped: " + g.zone("You", "battlefield"));
        // Offering: {6}{G}{G} minus the Snake's {1}{G} is {5}{G}, five Forests and the Snake itself
        g = play("offering", "hand=Patron of the Orochi\nbf=5 Forest;Orochi Sustainer", List.of("priority|Cast Patron of the Orochi", "choose|Offering", "select|Orochi Sustainer", "payMana|Auto", "priority|PASS"));
        g.ok(g.zone("You", "battlefield").contains("Patron of the Orochi") && g.zone("You", "graveyard").contains("Orochi Sustainer"), "the Snake is tapped, then sacrificed: " + g.zone("You", "battlefield") + " / " + g.zone("You", "graveyard"));
    }

    // ------------------------------------------------------------------ known no. 20

    private static void foundry() throws Exception {
        Game g = play("Fabrication Foundry", "bf=Fabrication Foundry;3 Plains;Darksteel Ingot\ngy=Mind Stone", List.of("priority|{2}{W}", "number|3", "target|Mind Stone", "select|Darksteel Ingot", "priority|PASS"));
        g.used();
        g.ok(g.zone("You", "battlefield").contains("Mind Stone"), "the Ingot (3) brings back Mind Stone (2): " + g.zone("You", "battlefield"));
        g = play("too small", "bf=Fabrication Foundry;3 Plains;Sol Ring\ngy=Mind Stone", List.of("priority|{2}{W}"));
        g.ok(!g.you().acts.isEmpty(), "Sol Ring (1) can't bring back Mind Stone (2): not offered");
    }
}
