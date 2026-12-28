// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CounterType;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import static mtgar.bridge.BoardsQaTests.many;
import static mtgar.bridge.LiveTests.check;

/**
 * Commanders whose mechanic hardly any other card has, in scripted games (December 26, 2026: "all those obscure triggers with
 * commanders actually work the way that they should").
 *   exiledTop       fb-0439 Narset under Rule of Law, Etali and the like: what is exiled from the top, and that it is said
 *   rareStarTrek    Star Trek: Sisko, Garak, Reno, Seven of Nine, Lorca, Kirk, McCoy, O'Brien, Scotty, Sulu, Jadzia, Georgiou, Dukat, Winn, ...
 *   rarePopular     mana burn, excess damage, mana that stays, speed, dungeons, Sagas, phasing, drawing from the bottom, ...
 *   rareMore        the others: connive, exile, monarch, primes, two end steps, clash, forage, plot, ...
 */
final class RareCommanderTests {
    private RareCommanderTests() {}

    static void run(String name) throws Exception {
        List<String> bad = new ArrayList<>();
        switch (name) {
            case "exiledTop" -> exiledTop(bad);
            case "rareStarTrek" -> starTrek(bad);
            case "rarePopular" -> popular(bad);
            case "rareMore" -> more(bad);
            default -> throw new IllegalArgumentException("no such test " + name);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    // ------------------------------------------------------------------ questions about the game

    static Player p(Game g, int i) { return g.getRegisteredPlayers().get(i); }
    static int life(Game g, int i) { return p(g, i).getLife(); }
    static int hand(Game g, int i) { return p(g, i).getCardsIn(ZoneType.Hand).size(); }
    static int in(Game g, int i, ZoneType z, String name) { int n = 0; for (Card c : p(g, i).getCardsIn(z)) if (c.getName().contains(name)) n++; return n; }
    static int has(Game g, int i, String name) { return in(g, i, ZoneType.Battlefield, name); }
    static Card card(Game g, String name) { for (Player x : g.getRegisteredPlayers()) for (Card c : x.getCardsIn(ZoneType.Battlefield)) if (c.getName().startsWith(name)) return c; return null; }
    static String pt(Game g, String name) { Card c = card(g, name); return c == null ? "gone" : c.getNetPower() + "/" + c.getNetToughness(); }
    static int plus(Game g, String name) { Card c = card(g, name); return c == null ? -1 : c.getCounters(CounterEnumType.P1P1); }

    /** One scripted game; the answer to the question at the end must be the one given. */
    static DilemmaTests.Seen one(List<String> bad, String what, int last, String script, String answers, Function<Game, String> ask, String want, String... board) throws Exception {
        DilemmaTests.probe = ask;
        DilemmaTests.Seen s;
        try { s = DilemmaTests.game(last, script, answers, board); } finally { DilemmaTests.probe = null; }
        boolean not = want.startsWith("NOT "), undone = s.did.toString().contains("NOT DONE");   // "NOT 40": it can't be done, and then 40
        boolean ok = want.equals((not ? "NOT " : "") + s.end) && undone == not;
        System.out.println("  " + (ok ? "ok " : "BAD") + " " + what + ": " + s.end + (ok ? "" : ", wanted " + want + ", did " + s.did));
        if (!ok) { if (undone && !not) System.out.println("       could: " + s.could); for (String a : s.asked) System.out.println("       " + a.replace("\r", "").replace("\n", " / ")); bad.add(what + ": wanted " + want + ", got " + s.end + " " + s.did); }
        return s;
    }

    private static final String LANDS = many("Command Tower", 12);

    private static void exiledTop(List<String> bad) throws Exception {
        String rest = ";" + many("Forest", 20);
        // {card, more of your battlefield, top of your library (the first card is drawn by Opt), top of theirs, what you do, what must be named in one line, your answers}
        // the cards of one instruction leave the library together, so any order of the names is right, but each once and no others
        String[][] cases = {
            { "Narset, Enlightened Master", "Rule of Law", "Swamp;Grizzly Bears;Mountain;Runeclaw Bear", "Island", "1:Cast Opt", "Swamp, Grizzly Bears, Mountain and Runeclaw Bear", "" },
            { "Narset, Enlightened Master", "Rule of Law", "Lightning Bolt;Divination;Grizzly Bears;Swamp", "Island", "1:Cast Opt", "Lightning Bolt, Divination, Grizzly Bears and Swamp", "" },
            { "Narset, Enlightened Master", "", "Swamp;Grizzly Bears;Mountain;Runeclaw Bear", "Island", "1:Cast Opt", "Swamp, Grizzly Bears, Mountain and Runeclaw Bear", "" },
            { "Etali, Primal Storm", "Rule of Law", "Swamp", "Mountain", "1:Cast Opt", "Swamp", "" },
            { "Etali, Primal Storm", "", "Swamp", "Mountain", "1:Cast Opt", "Mountain", "" },
            { "Ragavan, Nimble Pilferer", "", "Swamp", "Mountain", "1:Cast Opt", "Mountain", "" },
            { "The Caretaker", "", "Swamp", "Mountain;Plains;Colossal Dreadmaw", "1:Cast Opt;1:Cast You See a Guard Approach", "Mountain, Plains and Colossal Dreadmaw", "Hide;The Caretaker;No" },
            { "Necropotence", "", "Swamp", "Mountain", "1:Cast Opt;1:Necropotence", "", "" },   // face down: nobody is told
        };
        for (String[] c : cases) {
            String shown = c[0].split(",")[0];
            DilemmaTests.Seen s = one(bad, shown + (c[1].isEmpty() ? "" : " + " + c[1]) + ": " + c[2] + " / " + c[3], 1, c[4], "@1:" + shown + ";" + c[6], g -> "", "",
                    "p0hand=Opt;You See a Guard Approach", "p0library=Forest;" + c[2] + rest, "p1library=" + c[3] + rest, "p0battlefield=" + c[0] + ";" + many("Island", 8) + (c[1].isEmpty() ? "" : ";" + c[1]), "p1hand=", "p1battlefield=Island");
            boolean log = false, told = false, leak = false;
            for (String l : s.log) {
                if (l.contains("exiled")) { System.out.println("       told: " + l.replaceAll("\\s+", " ")); leak |= l.contains("Swamp"); }
                boolean line = !c[5].isEmpty() && names(l).equals(names("exiled " + c[5] + " from the top of "));
                log |= line && !l.contains("\"type\":\"message\"");
                told |= line && l.contains("\"type\":\"message\"");
            }
            if (c[5].isEmpty() ? leak : !log || !told) bad.add(shown + ": " + (c[5].isEmpty() ? "a card exiled face down was named" : c[5] + ": in the log " + log + ", told " + told));
        }
    }

    /** The cards named in "X exiled A, B and C from the top of ...", sorted; empty: not such a line. */
    private static List<String> names(String line) {
        int a = line.indexOf(" from the top of "), b = a < 0 ? -1 : line.lastIndexOf("exiled ", a);
        if (b < 0) return List.of();
        List<String> n = new ArrayList<>(List.of(line.substring(b + 7, a).split(", | and ")));
        n.sort(null);
        return n;
    }

    private static void starTrek(List<String> bad) throws Exception {
        String test = "Test of Priorities", guard = "You See a Guard Approach", engines = "Power to Engines";
        String mana = many("Underground Sea", 6) + ";" + many("Plateau", 4) + ";" + many("Savannah", 4);
        one(bad, "Sisko: one Officer for each dilemma", 1, "1:Cast " + test + ";1:Cast " + guard, engines + ";Hide;Sisko", g -> "" + has(g, 0, "Officer"), "2",
                "p0hand=" + test + ";" + guard, "p0battlefield=Captain Benjamin Sisko;" + mana, "p1hand=");
        one(bad, "Sisko: not on their turn", 2, "2:Cast " + guard, "Hide;Sisko", g -> "" + has(g, 0, "Officer"), "0",
                "p0hand=" + guard, "p0battlefield=Captain Benjamin Sisko;" + mana, "p1hand=");
        one(bad, "Garak: 2 life each time", 1, "1:Cast " + test + ";1:Cast " + guard, engines + ";Hide;Garak", g -> life(g, 0) + " " + life(g, 1), "44 36",
                "p0hand=" + test + ";" + guard, "p0battlefield=Elim Garak, Simple Tailor;" + mana, "p1hand=");
        one(bad, "Garak: a cast taken back", 1, "1:Cast " + guard, "Hide;Cancel", g -> life(g, 0) + " " + life(g, 1), "40 40",
                "p0hand=" + guard, "p0battlefield=Elim Garak, Simple Tailor;" + mana, "p1hand=");
        one(bad, "Garak: entwine", 1, "1:Cast Dream's Grip", "Entwine;Garak;Garak", g -> life(g, 0) + " " + life(g, 1), "42 38",
                "p0hand=Dream's Grip", "p0battlefield=Elim Garak, Simple Tailor;" + mana, "p1hand=");
        one(bad, "Jett Reno", 1, "1:Cast " + guard, "Hide;Reno", g -> "" + plus(g, "Jett Reno"), "1",
                "p0hand=" + guard, "p0battlefield=Jett Reno, Problem Solver;" + mana, "p1hand=");
        one(bad, "Seven of Nine draws", 1, "1:Cast " + guard, "Hide;Seven", g -> "" + hand(g, 0), "1",
                "p0hand=" + guard, "p0battlefield=Seven of Nine;" + mana, "p1hand=");
        one(bad, "Lorca comes back for {B}", 1, "1:Cast " + guard, "Hide;Bear;Yes", g -> in(g, 0, ZoneType.Hand, "Lorca") + "", "1",
                "p0hand=" + guard, "p0graveyard=Gabriel Lorca, Mirror Menace", "p0battlefield=Runeclaw Bear;" + mana, "p1hand=");
        one(bad, "Kirk with an empty hand: all three", 1, "1:Cast Captain James T. Kirk", "discard;Officer;+1/+0", g -> has(g, 0, "Officer") + " " + hand(g, 0) + " " + pt(g, "Captain James"), "1 1 3/2",
                "p0hand=Captain James T. Kirk", "p0battlefield=" + mana, "p1hand=");
        one(bad, "McCoy saves a creature with a +1/+1 counter", 1, "1:Cast Murder", "Runeclaw Bear", g -> has(g, 0, "Runeclaw Bear") + " " + plus(g, "Runeclaw Bear"), "1 0",
                "p0hand=Murder", "p0battlefield=Dr. McCoy, Surly Surgeon;Runeclaw Bear|Counters:P1P1=1;" + mana, "p1hand=");
        one(bad, "McCoy: damage is healed", 1, "1:Cast Shock", "Runeclaw Bear", g -> has(g, 0, "Runeclaw Bear") + " " + plus(g, "Runeclaw Bear"), "1 0",
                "p0hand=Shock", "p0battlefield=Dr. McCoy, Surly Surgeon;Runeclaw Bear|Counters:P1P1=1|Damage:1;" + mana, "p1hand=");
        one(bad, "O'Brien bounces and draws", 1, "1:Cast Miles O'Brien", "Runeclaw Bear", g -> hand(g, 0) + " " + in(g, 0, ZoneType.Hand, "Runeclaw"), "2 1",
                "p0hand=Miles O'Brien, Transporter Ops", "p0battlefield=Runeclaw Bear;" + mana, "p1hand=");
        one(bad, "Scotty beams up", 1, "1:Divination", "", g -> "" + hand(g, 0), "3",
                "p0hand=", "p0graveyard=Divination", "p0battlefield=Scotty, Miracle Worker;Runeclaw Bear;" + mana, "p1hand=");
        one(bad, "Sulu draws after an Equipment came", 1, "1:Cast Bone Saw", "@1:Sulu", g -> "" + hand(g, 0), "1",
                "p0hand=Bone Saw", "p0battlefield=Sulu, Space Swashbuckler;" + mana, "p1hand=");
        one(bad, "Georgiou: below 0 and still here, ten Officers", 1, "1:Cast Shock", "Opponent", g -> life(g, 0) + " " + has(g, 0, "Officer") + " " + hand(g, 0), "-1 10 1",
                "p0life=2", "p0hand=Shock", "p0battlefield=Georgiou, Terran Emperor;" + mana, "p1hand=");
        one(bad, "Dukat: each end step the life lost again", 1, "1:Cast Shock", "Opponent", g -> life(g, 0) + " " + life(g, 1), "42 36",
                "p0hand=Shock", "p0battlefield=Gul Dukat, Colonial Prefect;" + mana, "p1hand=");
        one(bad, "Janeway: two lands, and every creature explores", 1, "1:Cast Runeclaw Bear;1:Play Forest;1:Play Forest", "", g -> has(g, 0, "Forest") + "", "2",
                "p0hand=Runeclaw Bear;Forest", "p0library=" + many("Forest", 10), "p0battlefield=Captain Kathryn Janeway;" + mana, "p1hand=");
        one(bad, "Crusher: life gained triggers twice for her", 1, "1:Cast Healing Salve", "gains 3 life;You", g -> plus(g, "Dr. Beverly") + " " + life(g, 0), "2 43",
                "p0hand=Healing Salve", "p0battlefield=Dr. Beverly Crusher;" + mana, "p1hand=");
        one(bad, "La Forge doubles charge counters", 1, "1:Coretapper", "Darksteel Reactor", g -> { Card c = card(g, "Darksteel Reactor"); return "" + c.getCounters(CounterEnumType.CHARGE); }, "2",
                "p0hand=", "p0battlefield=Lt. Cmdr. Geordi La Forge;Coretapper;Darksteel Reactor;" + mana, "p1hand=");
        one(bad, "Pike: as big as your lands' names, a land from the top", 1, "1:Play Forest", "", g -> pt(g, "Captain Pike") + " " + has(g, 0, "Forest"), "4/4 1",
                "p0hand=", "p0library=" + many("Forest", 10), "p0battlefield=Captain Pike, Fullness of Time;" + mana, "p1hand=");
    }

    private static final String RAINBOW = many("Underground Sea", 5) + ";" + many("Plateau", 5) + ";" + many("Savannah", 5);

    /** The same as one(), with fifteen lands of every colour and an opponent without cards. */
    private static DilemmaTests.Seen r(List<String> bad, String what, int last, String hand, String field, String script, String answers, Function<Game, String> ask, String want, String... more) throws Exception {
        List<String> b = new ArrayList<>(List.of("p0hand=" + hand, "p0battlefield=" + (field.isEmpty() ? "" : field + ";") + RAINBOW, "p1hand="));
        b.addAll(List.of(more));
        return one(bad, what, last, script, answers, ask, want, b.toArray(new String[0]));
    }

    private static String lives(Game g) { return life(g, 0) + " " + life(g, 1); }
    private static String mana(Game g, byte colour) { return "" + p(g, 0).getManaPool().getAmountOfColor(colour); }

    private static void popular(List<String> bad) throws Exception {
        String bear = "Runeclaw Bear", bears = DilemmaTests.BEARS;
        byte C = (byte) forge.card.mana.ManaAtom.COLORLESS, B = forge.card.MagicColor.BLACK, R = forge.card.MagicColor.RED;
        r(bad, "Yurlok: unspent mana burns everybody", 1, "Shock", "Yurlok of Scorch Thrash", "1:Yurlok", "", g -> lives(g), "37 37");
        r(bad, "Toralf: excess damage", 1, "Lightning Bolt", "Toralf, God of Fury", "1:Cast Lightning Bolt", bears + ";Opponent", g -> lives(g), "40 39", "p1battlefield=" + bears);
        r(bad, "Ojer Axonil: at least his power", 1, "Shock", "Ojer Axonil, Deepest Might", "1:Cast Shock", "Opponent", g -> lives(g), "40 36");
        r(bad, "Kruphix keeps mana as colorless", 1, "Dark Ritual", "Kruphix, God of Horizons", "1:Cast Dark Ritual", "", g -> mana(g, C), "3");
        r(bad, "Omnath, Locus of All keeps it as black", 1, "Seething Song", "Omnath, Locus of All", "1:Cast Seething Song", "", g -> mana(g, B), "5");
        r(bad, "Ozai keeps it as red, flies with six", 1, "Dark Ritual;Dark Ritual;Dark Ritual", "Ozai, the Phoenix King", "1:Cast Dark Ritual;1:Cast Dark Ritual;1:Cast Dark Ritual", "", g -> mana(g, R) + " " + card(g, "Ozai").hasKeyword("Flying"), "7 true");   // the pool pays for the second and third
        one(bad, "Birgi pays the next spell", 1, "1:Cast Shock;1:Cast Shock", "Opponent;Opponent", g -> lives(g), "40 36", "p0hand=Shock;Shock", "p0battlefield=Birgi, God of Storytelling;Mountain", "p1hand=");
        r(bad, "Tekuthal proliferates twice", 1, "Contentious Plan", "Tekuthal, Inquiry Dominus;" + bear + "|Counters:P1P1=1", "1:Cast Contentious Plan", bear + ";" + bear, g -> "" + plus(g, bear), "3");
        r(bad, "Skullbriar keeps its counters in the graveyard", 1, "Murder", "Skullbriar, the Walking Grave|Counters:P1P1=2", "1:Cast Murder", "Skullbriar", g -> { for (Card c : p(g, 0).getCardsIn(ZoneType.Graveyard)) if (c.getName().startsWith("Skullbriar")) return "" + c.getCounters(CounterEnumType.P1P1); return "not there"; }, "2");
        r(bad, "Samut: speed 2 after an opponent lost life", 1, "Shock", "Samut, the Driving Force;" + bear, "1:Cast Shock", "Opponent", g -> pt(g, bear), "4/2");
        r(bad, "The Speed Demon: draws and loses as much as the speed", 1, "Shock", "The Speed Demon", "1:Cast Shock", "Opponent", g -> life(g, 0) + " " + hand(g, 0), "38 2");
        r(bad, "Sefris: a whole dungeon brings a creature back", 1, many("Veteran Dungeoneer", 3) + ";Murder", "Sefris of the Hidden Ways;" + bear + ";" + many("Command Tower", 8), "1:Cast Murder;1:Cast Veteran;1:Cast Veteran;1:Cast Veteran",
                bear + ";Lost Mine;Goblin Lair;Storeroom;Temple;Serra Angel", g -> has(g, 0, "Serra Angel") + "", "1", "p0graveyard=Serra Angel");
        r(bad, "Tom Bombadil: a finished Saga brings the next", 3, "", "Tom Bombadil;History of Benalia|Counters:LORE=2", "", "", g -> has(g, 0, "Binding the Old Gods") + "", "1", "p0library=Forest;Forest;Forest;Binding the Old Gods;" + many("Forest", 9));
        r(bad, "Narci: a finished Saga drains its mana value", 3, "", "Narci, Fable Singer;History of Benalia|Counters:LORE=2", "", "", g -> lives(g), "43 37");
        r(bad, "Me, the Immortal comes back with the counters", 1, "Murder;Island;Island", "Me, the Immortal|Counters:P1P1=2", "1:Cast Murder;1:Cast Me", "Me, the;Island;Island;+1/+1", g -> "" + plus(g, "Me, the"), "3");
        r(bad, "Vishgraz: Mites, and bigger with poison", 1, "Vishgraz, the Doomhive;Prologue to Phyresis", bear, "1:Cast Vishgraz;1:Cast Prologue", "", g -> has(g, 0, "Mite") + " " + pt(g, "Vishgraz"), "3 4/4");
        r(bad, "The Mycotyrant counts what descended", 1, "Murder", "The Mycotyrant;" + bear, "1:Cast Murder", bear, g -> has(g, 0, "Fungus") + " " + pt(g, "The Mycotyrant"), "1 2/2");
        r(bad, "Vren exiles and makes Rats", 1, "Murder", "Vren, the Relentless", "1:Cast Murder", bears, g -> has(g, 0, "Rat") + " " + in(g, 1, ZoneType.Exile, bears), "1 1", "p1battlefield=" + bears);
        r(bad, "River Song draws from the bottom", 1, "Divination", "River Song", "1:Cast Divination", "", g -> in(g, 0, ZoneType.Hand, "Swamp") + " " + in(g, 0, ZoneType.Hand, "Island"), "1 1", "p0library=" + many("Forest", 10) + ";Island;Swamp");
        r(bad, "River Song: an opponent searches", 1, "Path to Exile", "River Song", "1:Cast Path to Exile", bears, g -> plus(g, "River Song") + " " + life(g, 1), "1 37", "p1battlefield=" + bears);
        r(bad, "Wan Shi Tong: an opponent searches", 1, "Path to Exile", "Wan Shi Tong, Librarian", "1:Cast Path to Exile", bears, g -> plus(g, "Wan Shi Tong") + " " + hand(g, 0), "1 1", "p1battlefield=" + bears);
        r(bad, "King of the Oathbreakers phases and comes back with a Spirit", 3, "Giant Growth", "King of the Oathbreakers", "1:Cast Giant Growth", "King of", g -> has(g, 0, "Spirit") + " " + has(g, 0, "King of"), "1 1");
        r(bad, "Rosie Cotton: a counter for each token", 1, "Raise the Alarm", "Rosie Cotton of South Lane;" + bear, "1:Cast Raise the Alarm", bear + ";" + bear, g -> "" + plus(g, bear), "2");
        r(bad, "Akim: the first tokens of the turn", 1, "Raise the Alarm;Raise the Alarm", "Akim, the Soaring Wind", "1:Cast Raise the Alarm;1:Cast Raise the Alarm", "", g -> has(g, 0, "Bird") + " " + has(g, 0, "Soldier"), "1 4");
        r(bad, "Avatar Aang draws for firebending", 1, "", "Avatar Aang", "", "@1:Aang", g -> "" + hand(g, 0), "1");
        r(bad, "Minsc & Boo", 1, "Minsc & Boo, Timeless Heroes", bear, "1:Cast Minsc;1:Minsc", "Yes;three +1/+1;Boo", g -> pt(g, "Boo"), "4/4");
        one(bad, "Elminster: the next spell costs what was scried less", 1, "1:Elminster;1:Cast Divination", "scry 2", g -> "" + hand(g, 0), "3", "p0hand=Divination", "p0battlefield=Elminster|Counters:LOYALTY=5;Island", "p1hand=");
        r(bad, "Eligeth draws instead of scrying", 1, "Opt", "Eligeth, Crossroads Augur", "1:Cast Opt", "", g -> "" + hand(g, 0), "2");
        r(bad, "Averna: a land from the cascade", 1, "Bloodbraid Elf", "Averna, the Chaos Bloom", "1:Cast Bloodbraid Elf", "Yes;Forest", g -> has(g, 0, "Forest") + "", "1", "p0library=Forest;Shock;" + many("Swamp", 9));
        r(bad, "Yasharn: nobody pays life for a fetch land", 1, "", "Yasharn, Implacable Earth;Polluted Delta", "1:Polluted Delta", "", g -> "" + life(g, 0), "NOT 40");
    }

    private static void more(List<String> bad) throws Exception {
        String bear = "Runeclaw Bear", bears = DilemmaTests.BEARS;
        r(bad, "Leader: a card before the connive", 1, "", "Leader, Super-Genius", "", "Leader;Forest", g -> "" + hand(g, 0), "1");
        r(bad, "Iron Monger: a counter on each Villain", 1, "", "Leader, Super-Genius;Iron Monger, Sadistic Tycoon", "", "Leader;Forest", g -> plus(g, "Iron Monger") + " " + plus(g, "Leader"), "1 1");
        r(bad, "Ultron: a Robot for each connive", 1, "", "Ultron, Unlimited", "", "@1:Ultron;Yes", g -> has(g, 0, "Robot") + "", "1");
        r(bad, "Captain Marvel: life for the exiled creature", 1, "Captain Marvel, Shooting Star", "", "1:Cast Captain Marvel", bears, g -> lives(g), "42 42", "p1battlefield=" + bears);
        r(bad, "Invisible Woman: a Wall for a counter on another Hero", 1, "Battlegrowth", "Invisible Woman, Sue Storm;Captain Marvel, Shooting Star", "1:Cast Battlegrowth", "Captain Marvel;Yes", g -> has(g, 0, "Wall") + "", "1");
        r(bad, "Wonder Man: power-up twice", 1, "", "Wonder Man, Hollywood Hero", "1:Wonder Man;1:Wonder Man", "", g -> "" + plus(g, "Wonder Man"), "4");
        r(bad, "Garland takes the monarch's creature", 1, "Garland, Royal Kidnapper", bear, "1:Cast Garland", bears, g -> has(g, 0, bears) + " " + pt(g, bears), "1 4/4", "p1battlefield=" + bears);
        r(bad, "Starscream: a card as the monarch", 1, "Palace Sentinels", "Starscream, Power Hungry", "1:Cast Palace Sentinels", "", g -> lives(g), "40 38");
        r(bad, "Zimone: thirteen... sixteen lands is no prime, seventeen is", 1, "Forest", "Zimone, All-Questioning;Swamp", "1:Play Forest", "", g -> pt(g, "Primo"), "17/17");
        r(bad, "Zimone: no prime, no Primo", 1, "Forest", "Zimone, All-Questioning", "1:Play Forest", "", g -> pt(g, "Primo"), "gone");
        r(bad, "Rith: a Dragon after excess damage", 1, "Lightning Bolt", "Rith, Liberated Primeval", "1:Cast Lightning Bolt", bears, g -> has(g, 0, "Dragon") + "", "1", "p1battlefield=" + bears);
        r(bad, "Aegar draws for excess damage", 1, "Lightning Bolt", "Aegar, the Freezing Flame", "1:Cast Lightning Bolt", bears, g -> "" + hand(g, 0), "1", "p1battlefield=" + bears);
        r(bad, "Raphael: a Devil", 1, "Murder", "Raphael, Fiendish Savior;" + bear, "1:Cast Murder", bear, g -> has(g, 0, "Devil") + " " + pt(g, "Devil"), "1 2/2");
        r(bad, "Evra: life for power", 1, "", "Evra, Halcyon Witness", "1:Evra", "", g -> life(g, 0) + " " + card(g, "Evra").getNetPower(), "4 40");
        r(bad, "Nicanzil: a land with the explored one", 1, "Merfolk Branchwalker;Swamp", "Nicanzil, Current Conductor", "1:Cast Merfolk Branchwalker", "Swamp;Yes", g -> has(g, 0, "Swamp") + "", "1");
        r(bad, "Neyith draws for a fight", 1, "Prey Upon", "Neyith of the Dire Hunt", "1:Cast Prey Upon", "Neyith;" + bears, g -> "" + hand(g, 0), "1", "p1battlefield=" + bears);
        r(bad, "Lo and Li: Advisors grow with the mill", 1, "", "Lo and Li, Royal Advisors", "1:Lo and Li", "Opponent", g -> "" + plus(g, "Lo and Li"), "1");
        r(bad, "Marina Vendrell: enchantments to the hand", 1, "Marina Vendrell", bear, "1:Cast Marina Vendrell", "", g -> "" + hand(g, 0), "2", "p0library=Pacifism;Forest;Forest;Forest;Rhystic Study;Forest;Forest;Pacifism;" + many("Forest", 9));
        r(bad, "Marvo wins a clash", 1, "", "Marvo, Deep Operative", "", "@1:Marvo;No", g -> "" + hand(g, 0), "1", "p0library=Colossal Dreadmaw;" + many("Colossal Dreadmaw", 9), "p1library=" + many("Island", 20));
        r(bad, "Camellia: a Food given up", 1, "", "Camellia, the Seedmiser;Golden Egg", "1:Activate Golden Egg", "", g -> has(g, 0, "Squirrel") + "", "1");
        r(bad, "Brimaz incubates the mana value", 1, "Bronze Sable", "Brimaz, Blight of Oreskos", "1:Cast Bronze Sable", "", g -> has(g, 0, "Incubator") + " " + plus(g, "Incubator"), "1 2");
        r(bad, "Barrin: bounce and a card", 1, "Barrin, Tolarian Archmage", bear, "1:Cast Barrin", bear, g -> "" + hand(g, 0), "2");
        r(bad, "Ephara: a card the turn after", 2, bear, "Ephara, God of the Polis", "1:Cast " + bear, "", g -> "" + hand(g, 0), "1");
        r(bad, "Edgar: a card for each artifact", 1, "Edgar, King of Figaro", "Sol Ring;Mind Stone", "1:Cast Edgar", "", g -> "" + hand(g, 0), "2");
        r(bad, "Chira: a discard at random", 1, "Goblin Lore", "Chira, All In", "1:Cast Goblin Lore", "", g -> plus(g, "Chira") + " " + has(g, 0, "Treasure"), "1 1");
        r(bad, "Wyll and the Goblinson family: the ignored die never happened (CR 706.6)", 1, "Contact Other Plane", "Wyll, Blade of Frontiers;The Space Family Goblinson", "1:Cast Contact Other Plane", "", g -> plus(g, "Wyll") + " " + plus(g, "The Space Family"), "1 1");
        r(bad, "Perrie: as many as there are kinds of counters", 1, "", "Perrie, the Pulverizer;" + bear + "|Counters:P1P1=1", "", "@1:Perrie;Perrie", g -> "" + life(g, 1), "36");
        r(bad, "The War Doctor counts what is exiled", 1, "Swords to Plowshares", "The War Doctor", "1:Cast Swords", bears, g -> "" + card(g, "The War Doctor").getCounters(CounterEnumType.TIME), "1", "p1battlefield=" + bears);
        r(bad, "Y'shtola: two end steps, two blinks", 1, "", "Y'shtola Rhul;Elvish Visionary", "", "Elvish Visionary;Elvish Visionary", g -> "" + hand(g, 0), "2");
        r(bad, "Zenos: -2/-2 but for the chosen one", 1, "Zenos yae Galvus", bear, "1:Cast Zenos", "Serra Angel", g -> has(g, 1, bears) + " " + has(g, 1, "Serra Angel") + " " + has(g, 0, bear), "0 1 0", "p1battlefield=" + bears + ";Serra Angel");
        r(bad, "Emet-Selch casts from the graveyard when they lose life", 1, "Shock", "Emet-Selch of the Third Seat", "1:Cast Shock", "Opponent;Lightning Bolt;Yes;Opponent", g -> lives(g) + " " + in(g, 0, ZoneType.Exile, "Lightning Bolt"), "40 35 1", "p0graveyard=Lightning Bolt");
        r(bad, "Feather copies for the others", 1, "Battlegrowth", "Feather, Radiant Arbiter;" + bear, "1:Cast Battlegrowth", "Feather;" + bear + ";Yes", g -> plus(g, "Feather") + " " + plus(g, bear), "1 1");
        r(bad, "Danny Pink: the first counters of the turn", 1, "Battlegrowth", "Danny Pink;" + bear, "1:Cast Battlegrowth", bear, g -> "" + hand(g, 0), "1");
        r(bad, "Pippa: a die is a creature", 1, "", "Pippa, Duchess of Dice", "1:Pippa", "", g -> has(g, 0, "Die") + "", "1");
        r(bad, "Fblthp plots from the top", 1, "", "Fblthp, Lost on the Range", "1:Colossal Dreadmaw", "", g -> in(g, 0, ZoneType.Exile, "Colossal Dreadmaw") + "", "1", "p0library=Colossal Dreadmaw;" + many("Forest", 9));
        r(bad, "Wolverine doubles his damage", 1, "", "Wolverine, Best There Is", "", "@1:Wolverine", g -> "" + (40 - life(g, 1)) + " " + 2 * card(g, "Wolverine").getNetPower(), "4 4");
    }
}
