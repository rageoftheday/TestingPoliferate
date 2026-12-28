// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.google.gson.JsonObject;

import forge.game.card.Card;
import forge.game.zone.ZoneType;

/** The player reports of Dec 27, 2026: what was wrong is fixed, what worked stays that way. */
final class ReportsDec27Tests {
    private ReportsDec27Tests() {}

    static final String[] TESTS = { "r27Athreos", "r27Nix", "r27Tax", "r27Bane", "r27Words", "r27Works", "r27Teferi", "r27Home", "r27Planar", "r27Maneuver", "r27Remora" };

    static void run(String name) throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        switch (name) {
            case "r27Athreos" -> athreos(f);
            case "r27Nix" -> nix(f);
            case "r27Tax" -> tax(f);
            case "r27Bane" -> bane(f);
            case "r27Words" -> words(f);
            case "r27Works" -> works(f);
            case "r27Teferi" -> teferi(f);
            case "r27Home" -> home(f);
            case "r27Planar" -> planar(f);
            case "r27Maneuver" -> maneuver(f);
            case "r27Remora" -> remora(f);
            default -> throw new IllegalArgumentException(name);
        }
        f.done();
    }

    /** Every question but the plain "you have priority", as the table got it. */
    private static final List<JsonObject> asked = java.util.Collections.synchronizedList(new ArrayList<>());

    /** Plays these in order, each as soon as it is offered: with an empty stack, or ("!") with something on it. The other questions: more, or as usual. */
    private static Function<JsonObject, JsonObject> plays(List<String> plays, Function<JsonObject, JsonObject> more) {
        asked.clear();
        List<String> left = new ArrayList<>(plays);
        return d -> {
            if (!BoardsQaTests.is(d, "priority")) asked.add(d);
            else if (!left.isEmpty()) {
                boolean stacked = left.get(0).startsWith("!");
                JsonObject r = stacked == BoardsQaTests.stackEmpty(d) ? null : choose(d, stacked ? left.get(0).substring(1) : left.get(0));
                if (r != null) { left.remove(0); return r; }
            }
            return more == null ? null : more.apply(d);
        };
    }

    private static JsonObject choose(JsonObject d, String label) {
        int id = BoardsQaTests.opt(d, label);
        return id < 0 ? null : BoardsQaTests.pick(d, id);
    }

    /** The cards the questions with these words were about, in order ("-" = it didn't say). */
    private static List<String> about(String words) {
        List<String> out = new ArrayList<>();
        synchronized (asked) {
            for (JsonObject d : asked) if (ScriptPolicy.str(d, "prompt").contains(words)) out.add(d.has("card") ? ScriptPolicy.str(d.getAsJsonObject("card"), "name") : "-");
        }
        return out;
    }

    private static Card find(AiChoiceTests.Seat s, String card) {
        for (forge.game.player.Player p : s.game.getRegisteredPlayers()) for (ZoneType z : List.of(ZoneType.Battlefield, ZoneType.Hand, ZoneType.Command, ZoneType.Graveyard, ZoneType.Exile))
            for (Card c : p.getCardsIn(z)) if (c.getName().equals(card)) return c;
        return null;
    }

    private static int count(AiChoiceTests.Seat s, int who, String card) {
        int n = 0;
        for (Card c : s.game.getRegisteredPlayers().get(who).getCardsIn(ZoneType.Battlefield)) if (c.getName().startsWith(card)) n++;
        return n;
    }

    /** fb-0490: "Pay 3 life?" twice, and nothing said which creature had died. */
    private static void athreos(AiChoiceTests.Findings f) throws Exception {
        String[] mine = { "p0hand=Pyroclasm", "p0battlefield=Mountain;Mountain" };
        AiChoiceTests.board(2, 2, plays(List.of("Pyroclasm"), null), mine[0], mine[1], "p1battlefield=Athreos, God of Passage;Grizzly Bears;Goblin Piker");
        List<String> both = about("pay 3 life");
        f.check(both.size() == 2 && both.contains("Grizzly Bears") && both.contains("Goblin Piker"), "Athreos: each question shows the creature that died: " + both);
        AiChoiceTests.board(2, 2, plays(List.of("Mind Stone"), null), "p0hand=Mind Stone", "p0battlefield=Island;Island;Island", "p1battlefield=Rhystic Study");
        List<String> study = about("Pay {1}");
        f.check(study.equals(List.of("-")), "Rhystic Study isn't about a card: asked as before: " + study);
    }

    /** Stops as the table has them (on from the first answer): the reasons you were asked while something was on the stack. */
    private static String stops(String mine, String theirs, String lands) throws Exception {
        List<String> out = new ArrayList<>();
        AiChoiceTests.board(2, 3, d -> {
            boolean priority = BoardsQaTests.is(d, "priority");
            if (priority && !BoardsQaTests.stackEmpty(d)) out.add(ScriptPolicy.str(d, "stop"));
            JsonObject r = choose(d, priority ? "Pass" : BoardsQaTests.is(d, "mulligan") ? "Keep" : "Play");
            if (r == null) return null;
            r.add("smartStops", BoardsQaTests.j("{'enabled':true,'oppPace':'off'}"));
            return r;
        }, "p0hand=" + mine, "p0battlefield=Island;Island", "p1hand=" + theirs, "p1battlefield=" + lands);
        return String.join(" / ", out);
    }

    /** fb-0487: asked about Nix at every spell, also at those that were paid for. */
    private static void nix(AiChoiceTests.Findings f) throws Exception {
        String lands = "Forest;Forest;Forest", paid = stops("Nix", "Grizzly Bears", lands), free = stops("Nix", "Ornithopter", ""), other = stops("Counterspell", "Grizzly Bears", lands);
        f.check(paid.isEmpty(), "Nix does nothing to a spell that was paid for: not asked: " + paid);
        f.check(free.contains("your Nix can respond"), "a free spell: asked: " + free);
        f.check(other.contains("your Counterspell can respond"), "Counterspell: asked as before: " + other);
    }

    /** fb-0486: X took all its mana, and the 1 for Chancellor of the Annex was missing. */
    private static void tax(AiChoiceTests.Findings f) throws Exception {
        String targets = "Sol Ring;Arcane Signet;Mind Stone;Rest in Peace", hand = "p1hand=Pest Infestation", library = "p1library=" + BoardsQaTests.many("Colossal Dreadmaw", 8), lands = "p1battlefield=" + BoardsQaTests.many("Forest", 5);
        AiChoiceTests.Seat taxed = AiChoiceTests.board(2, 3, null, "p0battlefield=Chancellor of the Annex;" + targets, hand, library, lands);
        f.check(taxed.has("X=1 paid with 3") && count(taxed, 1, "Pest") == 2, "a Chancellor: X is 1, the tax is paid, two Pests: " + taxed.log);
        AiChoiceTests.Seat free = AiChoiceTests.board(2, 3, null, "p0battlefield=" + targets, hand, library, lands);
        f.check(free.has("X=2 paid with 5") && count(free, 1, "Pest") == 4, "no Chancellor: X is 2 as before: " + free.log);
        // the same rule at other amounts of mana, and the other two cards that ask for more: {name, lands, X, Pests}
        for (String[] t : new String[][] { { "Chancellor of the Annex", "3", "", "0" }, { "Chancellor of the Annex", "4", "X=1 paid with 3", "2" }, { "Nether Void", "7", "X=1 paid with 3", "2" },
                { "Nether Void", "8", "X=2 paid with 5", "4" }, { "Spelltithe Enforcer", "5", "X=1 paid with 3", "2" }, { "Spelltithe Enforcer", "6", "X=2 paid with 5", "4" } }) {
            AiChoiceTests.Seat s = AiChoiceTests.board(2, 3, null, "p0battlefield=" + t[0] + ";" + targets, hand, library, "p1battlefield=" + BoardsQaTests.many("Forest", Integer.parseInt(t[1])));
            f.check((t[2].isEmpty() ? s.cast("Opponent", "Pest Infestation").isEmpty() : s.has(t[2])) && count(s, 1, "Pest") == Integer.parseInt(t[3]), t[0] + ", " + t[1] + " lands: " + (t[2].isEmpty() ? "waits" : t[2]) + ": " + s.log);
        }
    }

    /** fb-0491: at 2 life the AI let its own Enchanter's Bane kill it instead of sacrificing it. */
    private static void bane(AiChoiceTests.Findings f) throws Exception {
        String bane = "Enchanter's Bane", board = "p1battlefield=" + bane + ";Mountain";
        AiChoiceTests.Seat low = AiChoiceTests.board(2, 4, null, "p1life=2", board);
        f.check(low.game.getRegisteredPlayers().get(1).getLife() == 2 && count(low, 1, bane) == 0, "2 life: the AI sacrifices it and lives: " + low.log);
        AiChoiceTests.Seat two = AiChoiceTests.board(2, 4, null, "p1life=2", board + ";Rest in Peace");
        f.check(two.game.getRegisteredPlayers().get(1).getLife() == 2, "2 life and another enchantment: it lives too: " + two.log);
        AiChoiceTests.Seat yours = AiChoiceTests.board(2, 3, null, "p1life=2", "p0battlefield=Rest in Peace", board);
        f.check(yours.has("[Rest in Peace") && count(yours, 1, bane) == 1, "you have an enchantment: it goes at yours: " + yours.log);
        AiChoiceTests.Seat fine = AiChoiceTests.board(2, 3, null, board);
        f.check(count(fine, 1, bane) == 1, "30 life: 2 damage is no reason to give it up: " + fine.log);
    }

    /** fb-0484: "!" vanished from a deck's name. fb-0489: "contains a banned card" didn't say in which format. */
    private static void words(AiChoiceTests.Findings f) throws Exception {
        f.check(AppServer.cleanDeckName("Go Wide!").equals("Go Wide!") && AppServer.cleanDeckName("Why?! <Now>").equals("Why ! Now"), "an exclamation point stays: " + AppServer.cleanDeckName("Why?! <Now>"));
        List<String> one = List.of("Deadly Rollick");
        String brawl = HouseRules.refusal("Your deck", one, "brawl"), commander = HouseRules.refusal("Your deck", one, "commander");
        f.check(brawl.startsWith("Your deck contains 1 card banned in Brawl: Deadly Rollick. This game is set to Brawl"), "Brawl is named: " + brawl);
        f.check(commander.equals(HouseRules.refusal("Your deck", one)), "Commander: as before: " + commander);
    }

    /** Reports that could not be repeated: fb-0470, fb-0473, fb-0485 and fb-0492 work, and keep working. */
    private static void works(AiChoiceTests.Findings f) throws Exception {
        String mage = "Dualcaster Mage";
        List<String> offered = new ArrayList<>();
        AiChoiceTests.Seat copy = AiChoiceTests.board(2, 2, plays(List.of("Molten Duplication", "!" + mage), d -> {
            if (!BoardsQaTests.is(d, "target")) return null;
            boolean again = ScriptPolicy.str(d, "prompt").contains("new targets for the copy");
            if (again) d.getAsJsonArray("options").forEach(o -> offered.add(ScriptPolicy.str(o.getAsJsonObject(), "label")));
            return choose(d, "Grizzly");
        }), "p0hand=Molten Duplication;" + mage, "p0battlefield=" + BoardsQaTests.many("Mountain", 5) + ";Grizzly Bears");
        f.check(offered.toString().contains(mage) && count(copy, 0, "Grizzly Bears") == 1, "Dualcaster Mage copies Molten Duplication, and the copy may be aimed at the Mage: " + offered);
        AiChoiceTests.Seat pair = AiChoiceTests.board(3, 2, plays(List.of("Tandem Lookout", "Mind Stone"), null), "p0hand=Tandem Lookout;Mind Stone", "p0battlefield=" + BoardsQaTests.many("Island", 5) + ";Vivi Ornitier");
        f.check(pair.cast("You", "Vivi Ornitier").size() == 3, "Tandem Lookout and Vivi, two rivals: her own trigger and two draws: " + pair.log);
        AiChoiceTests.Seat blink = AiChoiceTests.board(2, 2, plays(List.of("Eldrazi Displacer"), d -> choose(d, "Ulamog")), "p0battlefield=Wastes;Wastes;Wastes;Eldrazi Displacer;Ulamog, the Defiler");
        f.check(find(blink, "Ulamog, the Defiler").getNetPower() == 17, "Ulamog straight from exile counts itself: " + find(blink, "Ulamog, the Defiler").getNetPower());
        AiChoiceTests.Seat cube = AiChoiceTests.board(2, 2, plays(List.of(), d -> BoardsQaTests.is(d, "attack") ? choose(d, "Class-4") : null), "p0battlefield=Jurati, Cordial Queen;Class-4 Tactical Cube|Counters:CHARGE=7;T:c_a_treasure_sac");
        f.check(count(cube, 0, "Treasure") == 2, "Jurati sees the Cube's damage and copies the Treasure");
    }

    /** fb-0493: back from Teferi's Protection you are a target again at once. */
    private static void teferi(AiChoiceTests.Findings f) throws Exception {
        AiChoiceTests.Seat s = AiChoiceTests.board(3, 7, plays(List.of("Teferi's Protection"), null), "p0hand=Teferi's Protection", "p0battlefield=Plains;Plains;Plains", "p1battlefield=Serra Angel;Serra Angel");
        List<String> on = new ArrayList<>();
        synchronized (s.log) { for (String l : s.log) if (l.startsWith("ATTACK Opponent")) on.add(l); }
        f.check(on.size() >= 2 && on.get(0).contains("-> Third") && on.get(0).contains("turn 2 ") && on.get(1).contains("-> You") && on.get(1).contains("turn 5 "), "protected: Third is attacked; the next turn: you: " + on);
    }

    /** fb-0471: your commander returned to your hand: you are asked, and it stays there when you say so. */
    private static void home(AiChoiceTests.Findings f) throws Exception {
        String azusa = "Azusa, Lost but Seeking";
        AiChoiceTests.Seat s = AiChoiceTests.board(2, 2, plays(List.of("Unsummon"), d -> BoardsQaTests.is(d, "target") ? choose(d, "Azusa") : BoardsQaTests.is(d, "confirm") && ScriptPolicy.str(d, "prompt").contains("command zone") ? choose(d, "No") : null),
                "p0hand=Unsummon", "p0battlefield=Island;" + azusa + "|IsCommander");
        List<String> said = new ArrayList<>();
        synchronized (asked) { for (JsonObject d : asked) if (BoardsQaTests.is(d, "confirm")) said.add(ScriptPolicy.str(d, "prompt")); }
        f.check(find(s, azusa).isInZone(ZoneType.Hand) && said.toString().contains("command zone"), "asked first, and No leaves it in your hand: " + find(s, azusa).getZone() + " " + said);
    }

    /**
     * fb-0500: with "End my turn automatically" off, both main phases were passed over once the planar die had been rolled, although the next roll
     * could be paid. Lands only: each turn a land and the free roll (all: every roll that can be paid), then what else is asked in the main phases.
     */
    private static List<String> planes(boolean auto, boolean all) throws Exception {
        java.nio.file.Path decks = java.nio.file.Files.createTempDirectory("r27-decks");
        for (String deck : new String[] { "a.dck", "b.dck" }) java.nio.file.Files.writeString(decks.resolve(deck), "[metadata]\nName=Lands\n[Main]\n60 Mountain\n");
        List<String> after = new ArrayList<>();
        int[] turn = { 0 }, rolls = { 0 };
        HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':" + auto + "}", d -> {
            if (!BoardsQaTests.is(d, "priority") || !BoardsQaTests.stackEmpty(d) || !BoardsQaTests.phase(d).startsWith("MAIN")) return null;
            if (turn[0] != BoardsQaTests.turn(d)) { turn[0] = BoardsQaTests.turn(d); rolls[0] = 0; }
            JsonObject land = choose(d, "Play Mountain");
            if (land != null) return land;
            int die = BoardsQaTests.planarDie(d);
            boolean pays = false;
            for (com.google.gson.JsonElement e : d.getAsJsonArray("options")) {
                JsonObject o = e.getAsJsonObject();
                if (o.get("id").getAsInt() == die) pays = !o.has("affordable") || o.get("affordable").getAsBoolean();
            }
            if (rolls[0] > 0) after.add("T" + turn[0] + " " + BoardsQaTests.phase(d) + " roll " + (rolls[0] + 1) + (pays ? " can" : " can't") + " be paid");
            if (die >= 0 && (rolls[0] == 0 || all && pays)) { rolls[0]++; return BoardsQaTests.pick(d, die); }
            return null;
        });
        Formats.Spec spec = new Formats.Spec("constructed", "planechase", 0, "random", "random");
        LiveGame.play(decks.toString(), List.of(new LiveGame.Seat("You", "a.dck", LiveTests.connect(you)), new LiveGame.Seat("Opponent", "b.dck", LiveTests.connect(HuntStopsTests.bot()))), 7, null, spec.baseType(), 8, 60,
                Shortcuts.Options.OFF, AiStyles.Setup.NONE, spec);
        System.out.println("  Planechase, auto " + auto + ", every roll " + all + ": " + after);
        return after;
    }

    private static void planar(AiChoiceTests.Findings f) throws Exception {
        List<String> once = planes(false, false);
        java.util.Set<String> main1 = new java.util.TreeSet<>(), main2 = new java.util.TreeSet<>();
        for (String a : once) (a.contains(" MAIN1 ") ? main1 : main2).add(a.split(" ")[0]);
        f.check(main1.size() >= 3 && main1.equals(main2), "after the free roll you are still asked in both main phases of each turn: " + once);
        f.check(once.stream().noneMatch(a -> a.contains("can't")), "only while the next roll can be paid: " + once);
        List<String> all = planes(false, true);
        f.check(all.stream().anyMatch(a -> a.contains("roll 3 can be")) && all.stream().noneMatch(a -> a.contains("can't")), "a third roll too, and tapped out no question: " + all);
        List<String> auto = planes(true, false);
        f.check(auto.isEmpty(), "\"End my turn automatically\" on: a turn with only another roll left ends as before: " + auto);
    }

    /**
     * fb-0503: Flawless Maneuver holds until end of turn; what is used in response to it comes first. (The AI uses the Adjudicator in your turn, untaps it,
     * and uses it again in its own: by then the turn has ended.) Your Bears after the second use.
     */
    private static int adjudicator(boolean inResponse) throws Exception {
        int[] step = { 0 }, bears = { -1 };
        List<String> said = new ArrayList<>();
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (BoardsQaTests.turn(d) >= 2) bears[0] = BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", "Grizzly Bears");
            if (BoardsQaTests.turn(d) > 2) return BoardsQaTests.concede();
            return BoardsQaTests.is(d, "priority") && !BoardsQaTests.stackEmpty(d) ? choose(d, "Cast Flawless Maneuver") : null;
        });
        BoardsQaTests.Bot rival = new BoardsQaTests.Bot(d -> {
            if (BoardsQaTests.turn(d) >= 2) bears[0] = BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", "Grizzly Bears");
            if (BoardsQaTests.is(d, "target")) return choose(d, "Grizzly Bears");
            if (!BoardsQaTests.is(d, "priority") || BoardsQaTests.turn(d) != 2 || !BoardsQaTests.phase(d).startsWith("MAIN")) return null;
            com.google.gson.JsonArray stack = d.getAsJsonObject("state").getAsJsonArray("stack");
            boolean now = inResponse ? stack.size() == 2 && stack.toString().contains("Creatures you control gain indestructible") : stack.isEmpty();
            JsonObject untap = choose(d, "Untap Ethersworn"), destroy = choose(d, "Destroy target");
            if (step[0] == 0 && BoardsQaTests.stackEmpty(d) && destroy != null) { step[0] = 1; said.add("destroy"); return destroy; }
            if (step[0] == 1 && now && untap != null) { step[0] = 2; said.add("untap"); return untap; }
            if (step[0] == 2 && now && destroy != null) { step[0] = 3; said.add("destroy again"); return destroy; }
            return null;
        });
        HuntStopsTests.go(HuntStopsTests.board(2, "turn=2", "activeplayer=p1", "p0hand=Flawless Maneuver", "p0battlefield=Grizzly Bears;Plains;Plains;Plains", RIVAL), null, forge.game.GameType.Constructed, 4, you, rival);
        System.out.println("  Ethersworn Adjudicator, in response " + inResponse + ": " + said + ", Bears " + bears[0]);
        return step[0] == 3 ? bears[0] : -1;
    }

    private static final String RIVAL = "p1battlefield=Ethersworn Adjudicator;Plains;Swamp;Island;Plains;Swamp;Island;Plains;Swamp;Island";

    private static void maneuver(AiChoiceTests.Findings f) throws Exception {
        int later = adjudicator(false), response = adjudicator(true);
        f.check(later == 1, "used again after Flawless Maneuver resolved: the Bears live: " + later);
        f.check(response == 0, "used again in response to Flawless Maneuver: that comes first (last in, first out), the Bears die: " + response);
    }

    /** fb-0502: the draw of an AI's Mystic Remora (yours: QaCardsTests.taxers): its cards in hand after you cast this with these lands. */
    private static int remora(String spell, String lands, String pay) throws Exception {
        int[] hand = { -1 };
        AiChoiceTests.board(2, 2, plays(List.of(spell), d -> {
            if (BoardsQaTests.turn(d) == 1) hand[0] = QaCardsTests.handSize(d, "Opponent");
            if (!ScriptPolicy.str(d, "prompt").contains("{4}")) return null;
            return choose(d, pay);
        }), "p0hand=" + spell, "p0battlefield=Mogg Fanatic;" + lands, "p1battlefield=Mystic Remora");
        System.out.println("  " + spell + " with " + lands + ": the AI holds " + hand[0] + "; asked " + about("{4}").size());
        return hand[0];
    }

    private static void remora(AiChoiceTests.Findings f) throws Exception {
        String three = "Island;Island;Island", seven = three + ";Island;" + three;
        f.check(remora("Divination", three, "") == 1, "you can't pay {4}: the AI draws");
        f.check(remora("Divination", seven, "Don't pay") == 1, "you don't pay: the AI draws");
        f.check(remora("Divination", seven, "Auto") == 0, "you pay: it doesn't");
        f.check(remora("Coral Merfolk", three, "") == 0, "a creature spell: nothing");
    }
}
