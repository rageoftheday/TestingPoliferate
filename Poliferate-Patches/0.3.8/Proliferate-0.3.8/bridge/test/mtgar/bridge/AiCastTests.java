// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.many;

import java.util.List;

import forge.ai.SmartAi;

/**
 * 0.3.6: cards marked "not for the AI" that it plays now (engine/patches SmartCasts, switch "casts").
 *   aiCastPrices    a card with a price is not paid with everything else the AI has
 *   aiCastOutlet    Goblin Bombardment: for a creature that is lost anyway, a win, a better creature; not for nothing
 *   aiCastWelder    Goblin Welder trades the small artifact for the big one
 *   aiCastGift      Beast Within, Curse of the Swine: for what is worth clearly more than the creature they give back
 *   aiCastWipe      Toxic Deluge, Black Sun's Zenith: the X that kills theirs and spares its own; never X = 0
 *   aiCastCharm     Rakdos Charm: a real artifact or the win, not a Sol Ring and not a graveyard alone
 *   aiCastRecruiter Goblin Recruiter: the best Goblin it can cast next turn comes first
 *   aiCastAttack    Hunter's Insight, Biomass Mutation after the blocks, Reconnaissance for an attacker that would die for nothing
 *   aiCastDefence   Illusionist's Gambit, Reins of Power against a deadly attack; Call the Coppercoats at the end of your turn
 *   aiCastX         Profane Command, Sylvan Offering with all the mana, Patriarch's Bidding only for the better graveyard
 *   aiCastRedirect  Bolt Bend, Misdirection, Wild Ricochet, Commandeer: your Murder hits your own best creature
 *   aiCastTwice     Strionic Resonator copies a good trigger; Throes of Chaos is cast
 *   aiCastMoments   Turnabout, Mandate of Peace, Reverse the Sands, Sacrifice, Summoner's Pact ...: each at its moment, not before
 *   aiCastChances   Desolation Giant, Moonmist, Storm King's Thunder ...: a board of their own each
 *   aiCastReturns   Unspeakable Symbol, Claws of Gix, Soulgorger Orgg, Cataclysm, Winnowing ...: no longer against their own player
 *   aiCastWaits     Alchemist's Gambit, Quiet Speculation, Peer Pressure, Early Harvest, Dust of Moments ...: cast when their moment is there
 *   aiCastFights    Outmaneuver, Dragonrage, Foul-Tongue Shriek, Bioshift, Reroute, Hallow ...: in a fight or on the stack
 *   aiCastSense     Glorious End, Magus of the Bazaar, Volcano Hellion, Firestorm, Covetous Elegy ...: not against their own player
 */
final class AiCastTests {
    private AiCastTests() {}

    static final String[][] TESTS = { { "aiCastPrices", "always" }, { "aiCastOutlet", "always" }, { "aiCastWelder", "always" },
            { "aiCastGift", "always" }, { "aiCastWipe", "always" }, { "aiCastCharm", "always" }, { "aiCastRecruiter", "always" },
            { "aiCastAttack", "always" }, { "aiCastDefence", "always" }, { "aiCastX", "always" }, { "aiCastTwice", "always" }, { "aiCastRedirect", "always" },
            { "aiCastMana", "always" }, { "aiCastRisk", "always" }, { "aiCastCreatures", "always" },
            { "aiCastAbilities", "always" }, { "aiCastPrecons", "always" },
            { "aiCastMoments", "always" }, { "aiCastChances", "always" }, { "aiCastReturns", "always" },
            { "aiCastWaits", "always" }, { "aiCastFights", "always" }, { "aiCastSense", "always" } };

    static void run(String name) throws Exception {
        try {
            switch (name) {
                case "aiCastPrices" -> prices();
                case "aiCastOutlet" -> outlet();
                case "aiCastWelder" -> welder();
                case "aiCastGift" -> gift();
                case "aiCastWipe" -> wipe();
                case "aiCastCharm" -> charm();
                case "aiCastRecruiter" -> recruiter();
                case "aiCastAttack" -> attack();
                case "aiCastDefence" -> defence();
                case "aiCastX" -> x();
                case "aiCastTwice" -> twice();
                case "aiCastRedirect" -> redirect();
                case "aiCastMana" -> mana();
                case "aiCastRisk" -> risk();
                case "aiCastCreatures" -> creatures();
                case "aiCastAbilities" -> abilities();
                case "aiCastPrecons" -> precons();
                case "aiCastMoments" -> moments();
                case "aiCastChances" -> chances();
                case "aiCastReturns" -> returns();
                case "aiCastWaits" -> waits();
                case "aiCastFights" -> fights();
                case "aiCastSense" -> sense();
                default -> throw new IllegalArgumentException("no such test " + name);
            }
        } finally { SmartAi.test = null; }
    }

    /** What you do: made anew for each game, "cast it once" remembers that it did. */
    private interface Brain { java.util.function.Function<com.google.gson.JsonObject, com.google.gson.JsonObject> make(); }

    /** The new AI's game, after the old AI's on the same board: that one must not have used the card. */
    private static AiChoiceTests.Seat play(AiChoiceTests.Findings f, String card, int until, Brain you, String... lines) throws Exception {
        SmartAi.test = (p, piece) -> !SmartAi.CASTS.equals(piece);
        List<String> old = AiChoiceTests.board(2, until, you == null ? null : you.make(), lines).cast("Opponent", card);
        f.check(old.isEmpty(), "before: " + card + " isn't used " + old);
        SmartAi.test = null;
        return AiChoiceTests.board(2, until, you == null ? null : you.make(), lines);
    }

    /** Standstill, Plague Reaver, Rain of Filth are off the list again (it paid for them with cards, creatures, lands). Contamination, Worst Fears stay. */
    private static void prices() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String st = "Standstill", pr = "Plague Reaver", rf = "Rain of Filth", co = "Contamination";
        AiChoiceTests.Seat a = AiChoiceTests.board(2, 7, null, "p1hand=" + st, "p1battlefield=" + many("Island", 6) + ";Serra Angel", "p1library=" + many("Coral Merfolk", 20), "p0battlefield=Forest");
        f.check(a.cast("Opponent", st).isEmpty() || a.cast("Opponent", "Coral Merfolk").isEmpty(), st + " and then its own spell: three cards for the others: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 5, null, "p1hand=" + pr, "p1battlefield=" + many("Badlands", 7), "p1library=" + many("Badlands", 20), "p0battlefield=" + many("Wall of Stone", 4));
        f.check(b.cast("Opponent", pr).isEmpty(), pr + " stays in hand: every creature the AI cast after it was gone at the end of the turn: " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 7, null, "p1hand=" + rf + ";Colossal Dreadmaw;Archfiend of Depravity;Gray Merchant of Asphodel;Hill Giant", "p1battlefield=" + many("Badlands", 6), "p1library=" + many("Archfiend of Depravity", 20), "p0battlefield=Forest");
        System.out.println("  lands left: " + c.on("Opponent", "Badlands") + " " + c.cast("Opponent", rf));
        f.check(c.on("Opponent", "Badlands") >= 4, rf + ": lands left " + c.on("Opponent", "Badlands") + ": " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 9, null, "p1hand=" + co, "p1battlefield=" + many("Swamp", 5) + ";Badlands;Goblin Piker;Goblin Piker;Goblin Piker;Serra Angel", "p1library=" + many("Swamp", 20), "p0battlefield=" + many("Wall of Stone", 4));
        System.out.println("  Contamination: " + d.cast("Opponent", co) + " Angel " + d.on("Opponent", "Serra Angel") + " Pikers " + d.on("Opponent", "Goblin Piker"));
        f.check(d.cast("Opponent", co).isEmpty() || d.on("Opponent", "Serra Angel") == 1, co + " gives up the small ones: " + d.log);
        AiChoiceTests.Seat e = AiChoiceTests.board(2, 6, null, "p1hand=Worst Fears", "p1battlefield=" + many("Swamp", 8), "p1library=" + many("Swamp", 20), "p0hand=Hill Giant;Shock", "p0battlefield=" + many("Mountain", 4) + ";Hill Giant");
        f.check(e.cast("Opponent", "Worst Fears").size() == 1 && e.has("CAST You Hill Giant") && BoardsQaTests.player(e.seen, "You") != null, "Worst Fears: the game goes on: " + e.log);
        f.done();
    }

    private static void outlet() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String gb = "Goblin Bombardment";
        AiChoiceTests.Seat a = play(f, gb, 2, () -> AiChoiceTests.castAt("Doom Blade", "Hill Giant"), "p0hand=Doom Blade", "p0battlefield=Swamp;Swamp;Llanowar Elves", "p1battlefield=" + gb + ";Hill Giant;Grizzly Bears");
        f.check(a.cast("Opponent", gb).size() == 1 && a.on("Opponent", "Hill Giant") == 0 && a.on("Opponent", "Grizzly Bears") == 1 && a.on("You", "Llanowar Elves") == 0,
                "Doom Blade on the Hill Giant: that one pays and kills the Llanowar Elves: " + a.log);
        AiChoiceTests.Seat b = play(f, gb, 3, null, "p0life=3", "p0battlefield=Forest;" + many("Wall of Wood", 3), "p1battlefield=" + gb + ";" + many("Grizzly Bears", 3));
        f.check(b.cast("Opponent", gb).size() == 3, "3 life and three Bears: it wins: " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 3, null, "p0life=20", "p0battlefield=Forest;" + many("Wall of Wood", 3), "p1battlefield=" + gb + ";" + many("Grizzly Bears", 3));
        f.check(c.cast("Opponent", gb).isEmpty(), "20 life and nothing worth it: no creature is thrown away: " + c.cast("Opponent", gb));
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1hand=" + gb, "p1battlefield=Mountain;Mountain;Grizzly Bears");
        f.check(d.on("Opponent", gb) == 1, "it is cast");
        f.done();
    }

    private static void gift() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String bw = "Beast Within", cs = "Curse of the Swine", forests = many("Forest", 3), islands = many("Island", 5);
        AiChoiceTests.Seat a = play(f, bw, 3, null, "p1hand=" + bw, "p1battlefield=" + forests, "p0battlefield=Forest;Wurmcoil Engine;Hill Giant");
        f.check(a.cast("Opponent", bw).size() == 1 && a.on("You", "Wurmcoil Engine") == 0 && a.on("You", "Hill Giant") == 1, bw + " on the Wurmcoil Engine: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p1hand=" + bw, "p1battlefield=" + forests, "p0battlefield=Forest;Hill Giant;Sol Ring");
        f.check(b.cast("Opponent", bw).isEmpty(), "not on a Hill Giant or a Sol Ring: " + b.cast("Opponent", bw));
        AiChoiceTests.Seat c = play(f, cs, 3, null, "p1hand=" + cs, "p1battlefield=" + islands, "p0battlefield=Forest;Wurmcoil Engine;Serra Angel;Llanowar Elves");
        f.check(c.cast("Opponent", cs).size() == 1 && c.on("You", "Wurmcoil Engine") + c.on("You", "Serra Angel") == 0 && c.on("You", "Llanowar Elves") == 1, cs + " on the two big ones only: " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1hand=" + cs, "p1battlefield=" + islands, "p0battlefield=Forest;Grizzly Bears;Llanowar Elves");
        f.check(d.cast("Opponent", cs).isEmpty(), "not on small creatures: " + d.cast("Opponent", cs));
        f.done();
    }

    private static void wipe() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String td = "Toxic Deluge", bz = "Black Sun's Zenith", lands = many("Swamp", 5);
        AiChoiceTests.Seat a = play(f, td, 3, null, "p1hand=" + td, "p1battlefield=" + lands + ";Wurmcoil Engine", "p0battlefield=Forest;" + many("Hill Giant", 4));
        f.check(a.cast("Opponent", td).size() == 1 && a.on("You", "Hill Giant") == 0 && a.on("Opponent", "Wurmcoil Engine") == 1 && a.has("X=3"), td + " with X = 3: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p1hand=" + td, "p1battlefield=" + lands + ";" + many("Hill Giant", 3), "p0battlefield=Forest;" + many("Hill Giant", 3));
        f.check(b.cast("Opponent", td).isEmpty(), "three against three: it keeps the card " + b.cast("Opponent", td));
        AiChoiceTests.Seat c = play(f, bz, 3, null, "p1hand=" + bz, "p1battlefield=" + lands + ";Hill Giant", "p0battlefield=Forest;" + many("Grizzly Bears", 4));
        f.check(c.cast("Opponent", bz).size() == 1 && c.on("You", "Grizzly Bears") == 0 && c.on("Opponent", "Hill Giant") == 1, bz + " with X = 2: " + c.log);
        f.done();
    }

    private static void charm() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String rc = "Rakdos Charm", lands = "Swamp;Mountain";
        AiChoiceTests.Seat a = play(f, rc, 3, null, "p1hand=" + rc, "p1battlefield=" + lands, "p0battlefield=Forest;Sol Ring;Wurmcoil Engine");
        f.check(a.cast("Opponent", rc).size() == 1 && a.on("You", "Wurmcoil Engine") == 0, rc + " on the Wurmcoil Engine: " + a.log);
        AiChoiceTests.Seat b = play(f, rc, 3, null, "p0life=4", "p1hand=" + rc, "p1battlefield=" + lands, "p0battlefield=Forest;" + many("Wall of Wood", 5));
        f.check(b.cast("Opponent", rc).size() == 1 && b.game.getPhaseHandler().getTurn() == 1, "5 creatures and 4 life: it wins: " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 3, null, "p1hand=" + rc, "p1battlefield=" + lands, "p0battlefield=Forest;Sol Ring;Grizzly Bears", "p0graveyard=Shock");
        f.check(c.cast("Opponent", rc).isEmpty(), "not for a Sol Ring or one card in a graveyard: " + c.cast("Opponent", rc));
        f.done();
    }

    private static void recruiter() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String gr = "Goblin Recruiter";
        AiChoiceTests.Seat a = play(f, gr, 5, null, "p1hand=" + gr, "p1battlefield=" + many("Mountain", 4), "p0battlefield=Forest;" + many("Wall of Wood", 3),
                "p1library=Mountain;Mountain;Raging Goblin;Mountain;Siege-Gang Commander;Mountain;Goblin Chieftain;Mountain");
        f.check(a.cast("Opponent", gr).size() >= 1 && !a.cast("Opponent", "Siege-Gang Commander").isEmpty(), gr + ", then a strong Goblin next turn: " + a.log);
        f.done();
    }

    private static void attack() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String hi = "Hunter's Insight", bm = "Biomass Mutation", re = "Reconnaissance";
        AiChoiceTests.Seat a = play(f, hi, 3, null, "p1hand=" + hi, "p1battlefield=" + many("Forest", 3) + ";Colossal Dreadmaw", "p0battlefield=Forest");
        f.check(a.has("CAST Opponent " + hi) && a.has("[Colossal Dreadmaw") && a.has("COMBAT_DECLARE_BLOCKERS of Opponent"), hi + " on the Dreadmaw that got through: " + a.log);
        AiChoiceTests.Seat b = play(f, bm, 3, null, "p0life=15", "p1hand=" + bm, "p1battlefield=" + many("Forest", 7) + ";" + many("Llanowar Elves", 3), "p0battlefield=Forest");
        f.check(!b.has("ATTACK Opponent") || b.cast("Opponent", bm).size() == 1, bm + " wins once the small ones got through: " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 3, null, "p1hand=" + bm, "p1battlefield=" + many("Forest", 4) + ";Colossal Dreadmaw", "p0battlefield=Forest");
        f.check(c.cast("Opponent", bm).isEmpty(), "not to make a Dreadmaw smaller: " + c.cast("Opponent", bm));
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1battlefield=Plains;" + re + ";Juggernaut", "p0battlefield=Forest;Wurmcoil Engine");
        f.check(!d.has("ATTACK Opponent") || d.on("Opponent", "Juggernaut") == 1, re + ": the Juggernaut that has to attack comes home when it is blocked: " + d.log);
        f.done();
    }

    private static void defence() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String ig = "Illusionist's Gambit", rp = "Reins of Power", cc = "Call the Coppercoats", maws = "p0battlefield=Forest;" + many("Colossal Dreadmaw", 3);
        AiChoiceTests.Seat a = AiChoiceTests.board(3, 4, AiChoiceTests.attackAll(), "p1life=16", "p2life=16", "p1hand=" + ig, "p1battlefield=" + many("Island", 4), "p2battlefield=Forest", maws);
        f.check(!a.has("-> Opponent") || a.cast("Opponent", ig).size() == 1, ig + " when attacked for 18: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 2, AiChoiceTests.attackAll(), "p1life=16", "p1hand=" + rp, "p1battlefield=" + many("Island", 4), maws);
        f.check(b.cast("Opponent", rp).size() == 1 && b.life("Opponent") == 16, rp + " takes the attackers: " + b.life("Opponent") + " " + b.log);
        AiChoiceTests.Seat c = play(f, cc, 2, null, "p1hand=" + cc, "p1battlefield=" + many("Plains", 3), "p0battlefield=Forest;" + many("Wall of Wood", 4));
        f.check(c.cast("Opponent", cc).size() == 1 && c.has("END_OF_TURN of You"), cc + " for four creatures at the end of your turn: " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 2, null, "p1hand=" + cc, "p1battlefield=" + many("Plains", 3), "p0battlefield=Forest;Wall of Wood");
        f.check(d.cast("Opponent", cc).isEmpty(), "not for one creature: " + d.cast("Opponent", cc));
        f.done();
    }

    private static void x() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String pc = "Profane Command", so = "Sylvan Offering", pb = "Patriarch's Bidding", swamps = "p1battlefield=" + many("Swamp", 7);
        AiChoiceTests.Seat a = play(f, pc, 3, null, "p1hand=" + pc, swamps, "p1graveyard=Juggernaut", "p0battlefield=Forest;Serra Angel");
        f.check(a.cast("Opponent", pc).size() == 1 && a.on("You", "Serra Angel") == 0 && a.on("Opponent", "Juggernaut") == 1, pc + " kills the Angel and brings the Juggernaut back: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p1hand=" + pc, "p1battlefield=" + many("Swamp", 3), "p0battlefield=Forest;Serra Angel");
        f.check(b.cast("Opponent", pc).isEmpty(), "not with X = 1: " + b.cast("Opponent", pc));
        AiChoiceTests.Seat c = play(f, so, 3, null, "p1hand=" + so, "p1battlefield=" + many("Forest", 6), "p0battlefield=Forest");
        f.check(c.cast("Opponent", so).size() == 1 && c.has("X=6"), so + " with X = 6: " + c.log);
        AiChoiceTests.Seat d = play(f, pb, 3, null, "p1hand=" + pb, swamps, "p1graveyard=Siege-Gang Commander;Goblin Chieftain;Raging Goblin", "p0battlefield=Forest", "p0graveyard=Llanowar Elves");
        f.check(d.cast("Opponent", pb).size() == 1 && d.on("Opponent", "Siege-Gang Commander") == 1, pb + " for three Goblins: " + d.log);
        AiChoiceTests.Seat e = AiChoiceTests.board(2, 3, null, "p1hand=" + pb, swamps, "p1graveyard=Raging Goblin", "p0battlefield=Forest", "p0graveyard=Colossal Dreadmaw");
        f.check(e.cast("Opponent", pb).isEmpty(), "not when yours is the better graveyard: " + e.cast("Opponent", pb));
        f.done();
    }

    private static void twice() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String sr = "Strionic Resonator", tc = "Throes of Chaos";
        AiChoiceTests.Seat a = AiChoiceTests.board(2, 3, null, "p1hand=Cloudkin Seer", "p1battlefield=" + many("Island", 6) + ";" + sr, "p0battlefield=Forest");
        f.check(!a.cast("Opponent", sr).isEmpty(), sr + " copies the Seer's card: " + a.log);
        AiChoiceTests.Seat b = play(f, tc, 3, null, "p1hand=" + tc, "p1battlefield=" + many("Mountain", 4), "p1library=Mountain;Hill Giant;Shock;Mountain", "p0battlefield=Forest");
        f.check(b.cast("Opponent", tc).size() == 2 && !b.cast("Opponent", "Shock").isEmpty(), tc + " is cast, and what it finds: " + b.log);
        f.done();
    }

    private static void mana() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String ht = "High Tide", pf = "Past in Flames", gi = "Grinning Ignus";
        AiChoiceTests.Seat a = play(f, ht, 3, null, "p1hand=" + ht + ";Air Elemental", "p1battlefield=" + many("Island", 4), "p1library=" + many("Shock", 9), "p0battlefield=Forest");
        f.check(a.cast("Opponent", ht).size() == 1 && a.on("Opponent", "Air Elemental") == 1, ht + " pays for the Air Elemental: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p1hand=" + ht, "p1battlefield=" + many("Island", 6), "p1library=" + many("Shock", 9), "p0battlefield=Forest");
        f.check(b.cast("Opponent", ht).isEmpty(), "not with nothing to pay for: " + b.log);
        AiChoiceTests.Seat c = play(f, pf, 3, null, "p1hand=" + pf, "p1battlefield=" + many("Mountain", 8), "p1graveyard=Lava Axe;Lava Spike;Lightning Strike", "p1library=" + many("Mountain", 9), "p0battlefield=Forest;Hill Giant");
        f.check(c.cast("Opponent", pf).size() == 1 && c.log.stream().filter(l -> l.startsWith("CAST Opponent")).count() >= 2, pf + " and then a spell from the graveyard: " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1hand=" + pf, "p1battlefield=" + many("Mountain", 4), "p1graveyard=Lava Axe", "p1library=" + many("Mountain", 9), "p0battlefield=Forest");
        f.check(d.cast("Opponent", pf).isEmpty(), "not without mana for what it gives back: " + d.log);
        AiChoiceTests.Seat e = play(f, gi, 3, null, "p1hand=" + gi, "p1battlefield=" + many("Mountain", 3), "p0battlefield=Forest");
        f.check(e.on("Opponent", gi) == 1, gi + " as the 2/2 it is: " + e.log);
        f.done();
    }

    private static void risk() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String an = "Ad Nauseam", ff = "Final Fortune", dc = "Demonic Consultation", ma = "Minds Aglow", mw = "Master Warcraft";
        String deck = "p1library=" + many("Hill Giant", 12) + ";" + many("Swamp", 14) + ";" + many("Raging Goblin", 24);
        AiChoiceTests.Seat a = play(f, an, 2, null, "p1life=40", "p1hand=" + an, "p1battlefield=" + many("Swamp", 5), deck, "p0battlefield=Forest");
        f.check(a.cast("Opponent", an).size() == 1 && a.life("Opponent") >= 12 && a.life("Opponent") < 40, an + " at the end of your turn, and it stops in time: life " + a.life("Opponent") + " " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 2, null, "p1life=15", "p1hand=" + an, "p1battlefield=" + many("Swamp", 5), deck, "p0battlefield=Forest");
        f.check(b.cast("Opponent", an).isEmpty(), "not at 15 life: " + b.log);
        AiChoiceTests.Seat c = play(f, ff, 4, null, "p0life=17", "p1hand=" + ff, "p1battlefield=" + many("Mountain", 2) + ";" + many("Hill Giant", 4), "p0battlefield=Forest;Wall of Wood");
        f.check(!c.cast("Opponent", ff).isEmpty() , ff + " when the extra turn wins: " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p0life=20", "p1hand=" + ff, "p1battlefield=" + many("Mountain", 2) + ";Hill Giant", "p0battlefield=Forest;Wall of Wood");
        f.check(d.cast("Opponent", ff).isEmpty(), "not when it only loses the game: " + d.log);
        AiChoiceTests.Seat e = play(f, dc, 3, null, "p1life=30", "p1hand=" + dc + ";Hill Giant;Colossal Dreadmaw", "p1battlefield=Swamp;Swamp", deck, "p0battlefield=Forest");
        f.check(e.cast("Opponent", dc).size() == 1 && e.on("Opponent", "Swamp") == 3, dc + " finds the third land: " + e.log);
        AiChoiceTests.Seat g = AiChoiceTests.board(2, 3, null, "p1life=30", "p1hand=" + dc + ";Swamp;Swamp", "p1battlefield=Swamp;Swamp", deck, "p0battlefield=Forest");
        f.check(g.cast("Opponent", dc).isEmpty(), "not with a land in hand: " + g.log);
        AiChoiceTests.Seat h = play(f, mw, 2, AiChoiceTests::attackAll, "p1life=14", "p1hand=" + mw, "p1battlefield=Plains;Plains;Mountain;Mountain", "p0battlefield=Forest;" + many("Colossal Dreadmaw", 2));
        f.check(h.cast("Opponent", mw).size() == 1 && h.life("Opponent") == 14, mw + ": nobody attacks this turn: life " + h.life("Opponent") + " " + h.log);
        AiChoiceTests.Seat i = play(f, ma, 3, null, "p1hand=" + ma, "p1battlefield=" + many("Island", 5), deck, "p0hand=" + many("Shock", 5), "p0battlefield=Forest");
        f.check(i.cast("Opponent", ma).size() == 1, ma + " with an empty hand: " + i.log);
        f.done();
    }

    private static void creatures() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String dr = "Disaster Radius", sd = "Synthetic Destiny", te = "Tortured Existence", wr = "Wave of Reckoning", ws = "Wild Magic Surge";
        AiChoiceTests.Seat a = play(f, dr, 3, null, "p1hand=" + dr + ";Colossal Dreadmaw;Raging Goblin", "p1battlefield=" + many("Mountain", 7), "p0battlefield=Forest;Serra Angel;Hill Giant;Hill Giant");
        f.check(a.cast("Opponent", dr).size() == 1 && a.on("You", "Serra Angel") + a.on("You", "Hill Giant") == 0, dr + " shows the Dreadmaw, not the Goblin: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p1hand=" + dr + ";Raging Goblin", "p1battlefield=" + many("Mountain", 7), "p0battlefield=Forest;Serra Angel;Hill Giant");
        f.check(b.cast("Opponent", dr).isEmpty(), "not for 1 damage: " + b.log);
        AiChoiceTests.Seat c = play(f, sd, 4, null, "p1hand=" + sd, "p1battlefield=" + many("Island", 6) + ";" + many("Raging Goblin", 3), "p1library=" + many("Island", 9) + ";" + many("Colossal Dreadmaw", 9), "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(!c.cast("Opponent", sd).isEmpty() && c.on("Opponent", "Colossal Dreadmaw") == 3, sd + " turns three Goblins into Dreadmaws: " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 4, null, "p1hand=" + sd, "p1battlefield=" + many("Island", 6) + ";" + many("Colossal Dreadmaw", 3), "p1library=" + many("Island", 9) + ";" + many("Raging Goblin", 9), "p0battlefield=Forest");
        f.check(d.cast("Opponent", sd).isEmpty(), "and not the other way round: " + d.log);
        AiChoiceTests.Seat e = play(f, te, 3, null, "p1battlefield=Swamp;Mountain;Swamp;Swamp;" + te, "p1hand=Raging Goblin", "p1graveyard=Juggernaut", "p1library=" + many("Swamp", 9), "p0battlefield=Forest");
        f.check(e.has(te) || e.on("Opponent", "Juggernaut") == 1, te + ": the Juggernaut back for a Goblin: " + e.log);
        AiChoiceTests.Seat g = play(f, wr, 3, null, "p1hand=" + wr, "p1battlefield=" + many("Plains", 5), "p0battlefield=Forest;Hill Giant;Hill Giant;Colossal Dreadmaw");
        f.check(g.cast("Opponent", wr).size() == 1 && g.on("You", "Hill Giant") == 0, wr + ": " + g.log);
        AiChoiceTests.Seat h = play(f, ws, 3, null, "p1hand=" + ws, "p1battlefield=Mountain;Mountain", "p0battlefield=Forest;Colossal Dreadmaw;Llanowar Elves", "p0library=" + many("Llanowar Elves", 12));
        f.check(h.cast("Opponent", ws).size() == 1 && h.on("You", "Colossal Dreadmaw") == 0, ws + " on the Dreadmaw: " + h.log);
        AiChoiceTests.Seat i = AiChoiceTests.board(2, 3, null, "p1hand=" + ws, "p1battlefield=Mountain;Mountain", "p0battlefield=Forest;Llanowar Elves", "p0library=" + many("Llanowar Elves", 12));
        f.check(i.cast("Opponent", ws).isEmpty(), "not on an Elf: " + i.log);
        f.done();
    }

    /** Cards that were cast and then only lay there. */
    private static void abilities() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String sr = "Scroll Rack", is = "Isochron Scepter", le = "Lady Evangela", va = "Vanishing", me = "Mirror Entity", gg = "Ghoulcaller Gisa", lib = "p1library=" + many("Hill Giant", 20);
        AiChoiceTests.Seat a = AiChoiceTests.board(2, 3, null, "p1hand=" + many("Forest", 4), "p1battlefield=" + many("Forest", 6) + ";" + sr, lib, "p0battlefield=Forest");
        f.check(a.cast("Opponent", sr).size() == 1 && !a.cast("Opponent", "Hill Giant").isEmpty() | a.has(sr), sr + " changes spare lands for new cards: " + a.log);
        AiChoiceTests.Seat b = play(f, is, 5, null, "p1hand=" + is + ";Terminate", "p1battlefield=" + many("Mountain", 4), "p1library=" + many("Mountain", 20), "p0battlefield=Forest;Serra Angel;Hill Giant");
        f.check(!b.cast("Opponent", "Terminate").isEmpty(), is + " casts the Terminate it has no black mana for: " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 2, AiChoiceTests.attackAll(), "p1life=20", "p1battlefield=Plains;Island;Swamp;" + le, lib, "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(c.cast("Opponent", le).size() == 1 && c.life("Opponent") == 20, le + " stops the Dreadmaw: " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = play(f, va, 4, null, "p1hand=" + va, "p1battlefield=" + many("Island", 5), "p1library=" + many("Island", 20), "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(d.cast("Opponent", va).size() >= 2, va + " sits on the Dreadmaw and takes it away before it attacks: " + d.log);
        AiChoiceTests.Seat e = AiChoiceTests.board(2, 3, null, "p0life=12", "p1battlefield=" + many("Plains", 6) + ";" + me + ";Raging Goblin;Raging Goblin", "p1library=" + many("Plains", 20), "p0battlefield=Forest");
        f.check(!e.has("ATTACK Opponent") || !e.cast("Opponent", me).isEmpty(), me + " makes what got through big: " + e.log);
        AiChoiceTests.Seat g = AiChoiceTests.board(2, 3, null, "p1battlefield=" + many("Swamp", 3) + ";" + gg + ";Ball Lightning;Colossal Dreadmaw", "p1library=" + many("Swamp", 20), "p0battlefield=Forest;Wall of Wood");
        f.check(!g.cast("Opponent", gg).isEmpty(), gg + " makes Zombies of a big one: " + g.log);
        f.done();
    }

    /** Cards that wait for something: it happens and they are used, it doesn't and they stay in hand. */
    private static void moments() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String tu = "Turnabout", te = "Mandate of Peace", rs = "Reverse the Sands", sa = "Sacrifice", sp = "Summoner's Pact", ue = "Undying Evil", lib = "p1library=" + many("Hill Giant", 25);
        AiChoiceTests.Seat a = play(f, tu, 3, null, "p0life=6", "p1hand=" + tu, "p1battlefield=" + many("Island", 4) + ";Hill Giant;Hill Giant", lib, "p0battlefield=Forest;Wall of Wood;Wall of Wood");
        f.check(a.cast("Opponent", tu).size() == 1 && a.game.getPhaseHandler().getTurn() == 2, tu + " taps both Walls and wins on turn 2: " + a.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 3, null, "p0life=40", "p1hand=" + tu, "p1battlefield=" + many("Island", 4) + ";Hill Giant", lib, "p0battlefield=Forest;Wall of Wood");
        f.check(b.cast("Opponent", tu).isEmpty(), "not for nothing: " + b.log);
        AiChoiceTests.Seat c = play(f, te, 2, AiChoiceTests::attackAll, "p1life=14", "p1hand=" + te, "p1battlefield=" + many("Plains", 3), lib, "p0battlefield=Forest;Colossal Dreadmaw;Colossal Dreadmaw");
        f.check(c.cast("Opponent", te).size() == 1 && c.life("Opponent") == 14, te + " when attacked for twelve: life " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 2, AiChoiceTests.attackAll(), "p1life=30", "p1hand=" + te, "p1battlefield=" + many("Plains", 3), lib, "p0battlefield=Forest;Llanowar Elves");
        f.check(d.cast("Opponent", te).isEmpty(), "not against a Llanowar Elves: " + d.log);
        AiChoiceTests.Seat e = play(f, rs, 3, null, "p0life=35", "p1life=6", "p1hand=" + rs, "p1battlefield=" + many("Plains", 8), lib, "p0battlefield=Forest");
        f.check(e.cast("Opponent", rs).size() == 1 && e.life("Opponent") == 35 && e.life("You") == 6, rs + " changes 6 life for 35: " + e.life("Opponent") + " and " + e.life("You") + " " + e.log);
        AiChoiceTests.Seat g = AiChoiceTests.board(2, 3, null, "p0life=12", "p1life=30", "p1hand=" + rs, "p1battlefield=" + many("Plains", 8), lib, "p0battlefield=Forest");
        f.check(g.cast("Opponent", rs).isEmpty(), "not when it has more itself: " + g.log);
        for (String ritual : List.of(sa, "Burnt Offering")) {
            AiChoiceTests.Seat h = play(f, ritual, 3, null, "p1hand=" + ritual + ";Platinum Angel", "p1battlefield=" + many("Swamp", 4) + ";Hill Giant", "p1library=" + many("Shock", 25), "p0battlefield=Forest;Serra Angel");
            f.check(h.cast("Opponent", ritual).size() == 1 && h.on("Opponent", "Platinum Angel") == 1, ritual + ": a Hill Giant for a Platinum Angel " + h.log);
        }
        AiChoiceTests.Seat h2 = AiChoiceTests.board(2, 3, null, "p1hand=" + sa, "p1battlefield=" + many("Swamp", 4) + ";Hill Giant", "p1library=" + many("Shock", 25), "p0battlefield=Forest;Serra Angel");
        f.check(h2.cast("Opponent", sa).isEmpty(), sa + " not with nothing to cast: " + h2.log);
        AiChoiceTests.Seat i = AiChoiceTests.board(2, 3, null, "p1hand=" + sp, "p1battlefield=Forest;Forest", "p1library=" + many("Colossal Dreadmaw", 25), "p0battlefield=Forest");
        f.check(i.cast("Opponent", sp).isEmpty() && i.life("Opponent") > 0, sp + " not without the lands to pay for it next turn: " + i.log);
        AiChoiceTests.Seat j = play(f, sp, 7, null, "p1hand=" + sp, "p1battlefield=" + many("Forest", 6), "p1library=" + many("Colossal Dreadmaw", 25), "p0life=60", "p0battlefield=Forest");
        f.check(j.cast("Opponent", sp).stream().filter(l -> !l.contains("UPKEEP")).count() == 1 && j.on("Opponent", "Colossal Dreadmaw") >= 1 && j.life("Opponent") > 0 && j.game.getPhaseHandler().getTurn() >= 7, sp + " gets the Dreadmaw, is paid for at the next upkeep and the game goes on: " + j.log);
        AiChoiceTests.Seat j2 = AiChoiceTests.board(2, 3, null, "p1hand=" + sp, "p1battlefield=" + many("Island", 6) + ";Forest;Forest", "p1library=" + many("Colossal Dreadmaw", 25), "p0battlefield=Forest");
        f.check(j2.cast("Opponent", sp).isEmpty(), sp + " not with only two green lands: " + j2.log);
        AiChoiceTests.Seat j3 = AiChoiceTests.board(2, 7, null, "p1hand=" + sp + ";" + sp, "p1battlefield=" + many("Forest", 7), "p1library=" + many("Colossal Dreadmaw", 25), "p0life=60", "p0battlefield=Forest");
        f.check(j3.game.getPhaseHandler().getTurn() >= 7 && j3.life("Opponent") > 0, "two Pacts with seven lands are not both cast in one turn: " + j3.log);
        AiChoiceTests.Seat k = play(f, ue, 2, () -> AiChoiceTests.castAt("Doom Blade", "Serra Angel"), "p0hand=Doom Blade", "p1hand=" + ue, "p1battlefield=Swamp;Serra Angel", lib, "p0battlefield=Swamp;Swamp");
        f.check(k.cast("Opponent", ue).size() == 1 && k.on("Opponent", "Serra Angel") == 1, ue + " brings the Serra Angel back: " + k.log);
        f.done();
    }

    /** Cards of the ready-made decks that need a board of their own. */
    private static void chances() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lib = "p1library=" + many("Hill Giant", 25);
        String dg = "Desolation Giant", mm = "Moonmist", st = "Storm King's Thunder", mt = "Magnetic Theft", eo = "Edge of Autumn", ss = "Sudden Substitution", as = "Aether Snap";
        AiChoiceTests.Seat m1 = play(f, dg, 3, null, "p1hand=" + dg, "p1battlefield=" + many("Plains", 3) + ";" + many("Mountain", 3), lib, "p0battlefield=Forest;Serra Angel;Hill Giant;Grizzly Bears");
        f.check(m1.on("Opponent", dg) == 1 && m1.on("You", "Serra Angel") == 0, dg + " kicked clears the table: " + m1.log);
        AiChoiceTests.Seat m3 = play(f, mm, 2, AiChoiceTests::attackAll, "p1life=14", "p1hand=" + mm, "p1battlefield=" + many("Forest", 3), lib, "p0battlefield=Forest;Colossal Dreadmaw;Colossal Dreadmaw");
        f.check(m3.cast("Opponent", mm).size() == 1 && m3.life("Opponent") == 14, mm + " as a fog: " + m3.life("Opponent") + " " + m3.log);
        AiChoiceTests.Seat m4 = play(f, st, 3, null, "p1hand=" + st + ";Divination", "p1battlefield=" + many("Mountain", 5) + ";" + many("Island", 4), lib, "p0battlefield=Forest");
        f.check(m4.cast("Opponent", st).stream().anyMatch(l -> l.contains("X=")) && m4.cast("Opponent", "Divination").size() >= 2, st + " copies the Divination: " + m4.log);
        AiChoiceTests.Seat m5 = play(f, mt, 3, null, "p1hand=" + mt, "p1battlefield=Mountain;Serra Angel", lib, "p0life=40", "p0battlefield=Forest;Loxodon Warhammer");
        f.check(m5.cast("Opponent", mt).size() == 1, mt + " takes the Warhammer: " + m5.log);
        AiChoiceTests.Seat m6 = play(f, eo, 3, null, "p1hand=" + eo, "p1battlefield=Forest;Forest;Forest", "p1library=" + many("Forest", 25), "p0battlefield=Forest");
        f.check(m6.cast("Opponent", eo).size() == 1, eo + " as a land: " + m6.log);
        AiChoiceTests.Seat m7 = play(f, ss, 2, () -> AiChoiceTests.castOnce("Tidings"), "p0hand=Tidings", "p1hand=" + ss, "p1battlefield=" + many("Island", 4) + ";Grizzly Bears", lib, "p0battlefield=" + many("Island", 5));
        f.check(m7.cast("Opponent", ss).size() == 1, ss + " gives a Bears for the Tidings: " + m7.log);
        AiChoiceTests.Seat m8 = play(f, as, 3, () -> AiChoiceTests.castOnce("Captain's Call"), "p0hand=Captain's Call", "p1hand=" + as, "p1battlefield=" + many("Swamp", 5), lib, "p0battlefield=" + many("Plains", 4));
        f.check(m8.cast("Opponent", as).size() == 1, as + " against three tokens: " + m8.log);
        AiChoiceTests.Seat bio = AiChoiceTests.board(2, 3, null, "p0life=8", "p1life=36", "p1hand=Biorhythm", "p1battlefield=" + many("Forest", 8) + ";" + many("Grizzly Bears", 4), lib, "p0battlefield=Forest;Hill Giant");
        f.check(bio.cast("Opponent", "Biorhythm").isEmpty(), "Biorhythm doesn't cost it 32 life for 7 of theirs: " + bio.log);
        // you cast this one: the creature dies of the damage and still deals it (the engine lost it, and the game broke off)
        var arcbond = AiChoiceTests.castAt("Arcbond", "Hill Giant");
        var bolt = AiChoiceTests.castAt("Lightning Bolt", "Hill Giant");
        AiChoiceTests.Seat arc = AiChoiceTests.board(2, 2, d -> { var first = arcbond.apply(d); return first != null ? first : bolt.apply(d); },
                "p0hand=Arcbond;Lightning Bolt", "p0battlefield=" + many("Mountain", 4) + ";Hill Giant", "p1battlefield=Forest;Grizzly Bears", lib);
        f.check(arc.life("You") == 27 && arc.life("Opponent") == 27 && arc.on("Opponent", "Grizzly Bears") == 0, "Arcbond on a creature that dies of it: " + arc.life("You") + " and " + arc.life("Opponent") + " " + arc.log);
        AiChoiceTests.Seat m9 = play(f, "Irencrag Feat", 3, null, "p1hand=Irencrag Feat;Inferno Titan", "p1battlefield=" + many("Mountain", 4), "p1library=" + many("Shock", 25), "p0battlefield=Forest;Serra Angel");
        f.check(m9.on("Opponent", "Inferno Titan") == 1, "Irencrag Feat casts the Titan: " + m9.log);
        AiChoiceTests.Seat n1 = play(f, "Metamorphosis", 3, null, "p1hand=Metamorphosis;Colossal Dreadmaw", "p1battlefield=" + many("Forest", 3) + ";Hill Giant", "p1library=" + many("Shock", 25), "p0battlefield=Forest;Serra Angel");
        f.check(n1.on("Opponent", "Colossal Dreadmaw") == 1, "Metamorphosis: a Hill Giant for a Dreadmaw " + n1.log);
        AiChoiceTests.Seat n2 = play(f, "Split Decision", 3, null, "p1hand=Split Decision;Divination", "p1battlefield=" + many("Island", 7), lib, "p0battlefield=Forest");
        f.check(n2.cast("Opponent", "Split Decision").size() == 1 && n2.cast("Opponent", "Divination").size() == 2, "Split Decision on its own Divination: " + n2.log);
        f.done();
    }

    /** Cards that did their own player harm in whole games. */
    private static void returns() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String us = "Unspeakable Symbol", cg = "Claws of Gix", so = "Soulgorger Orgg", ca = "Cataclysm", wi = "Winnowing", pe = "Prismatic Ending", qr = "Quirion Ranger", mb = "Magus of the Bazaar", lib = "p1library=" + many("Hill Giant", 25);
        AiChoiceTests.Seat a = play(f, us, 5, null, "p1life=38", "p1hand=" + us, "p1battlefield=" + many("Swamp", 3) + ";Hill Giant", "p1library=" + many("Swamp", 25), "p0battlefield=Forest;Wall of Wood");
        f.check(a.on("Opponent", us) == 1 && a.life("Opponent") >= 32, us + " doesn't eat its life: " + a.life("Opponent") + " " + a.log);
        AiChoiceTests.Seat b = play(f, cg, 5, null, "p1hand=" + cg, "p1battlefield=" + many("Swamp", 5), lib, "p0battlefield=Forest");
        f.check(b.on("Opponent", cg) == 1 && b.on("Opponent", "Swamp") == 5, cg + " and it keeps its lands: " + b.on("Opponent", "Swamp") + " " + b.log);
        AiChoiceTests.Seat c = AiChoiceTests.board(2, 3, null, "p1life=39", "p1hand=" + so, "p1battlefield=" + many("Mountain", 5), lib, "p0battlefield=Forest");
        f.check(c.on("Opponent", so) == 0 && c.life("Opponent") == 39, so + " not with 39 life: " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1hand=" + ca, "p1battlefield=" + many("Plains", 6) + ";Juggernaut;Serra Angel;Air Elemental", lib, "p0battlefield=Forest;Hill Giant");
        f.check(d.cast("Opponent", ca).isEmpty(), ca + " not on its own board: " + d.log);
        AiChoiceTests.Seat e = AiChoiceTests.board(2, 3, null, "p1hand=" + wi, "p1battlefield=" + many("Plains", 6) + ";Juggernaut;Serra Angel;Air Elemental", lib, "p0battlefield=Forest;Hill Giant");
        f.check(e.cast("Opponent", wi).isEmpty(), wi + " not on its own creatures: " + e.log);
        AiChoiceTests.Seat g = play(f, wi, 3, null, "p1hand=" + wi, "p1battlefield=" + many("Plains", 6), lib, "p0battlefield=Forest;Serra Angel;Air Elemental;Hill Giant");
        f.check(g.cast("Opponent", wi).size() == 1, wi + " on theirs: " + g.log);
        AiChoiceTests.Seat h = AiChoiceTests.board(2, 3, null, "p1hand=" + pe, "p1battlefield=" + many("Plains", 6), lib, "p0battlefield=Forest;Serra Angel");
        f.check(h.cast("Opponent", pe).isEmpty(), pe + " not where X can't be big enough: " + h.log);
        AiChoiceTests.Seat i = play(f, qr, 5, null, "p1hand=" + qr, "p1battlefield=" + many("Forest", 4), "p1library=" + many("Shock", 25), "p0battlefield=Forest");
        f.check(i.on("Opponent", qr) == 1 && i.on("Opponent", "Forest") == 4, qr + " and no land is lost: " + i.on("Opponent", "Forest") + " " + i.log);
        AiChoiceTests.Seat k = AiChoiceTests.board(2, 3, null, "p1hand=" + many("Colossal Dreadmaw", 4), "p1battlefield=Island;" + mb, lib, "p0battlefield=Forest");
        f.check(k.cast("Opponent", mb).isEmpty(), mb + " doesn't throw away a full hand: " + k.log);
        f.done();
    }

    private static void precons() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String ll = "Life's Legacy", fc = "Fire Covenant", ps = "Pact of the Serpent", so = "Selective Obliteration", tf = "Turn to Frog", br = "Barter in Blood", lib = "p1library=" + many("Hill Giant", 25);
        AiChoiceTests.Seat a = play(f, ll, 3, null, "p1hand=" + ll, "p1battlefield=" + many("Forest", 2) + ";Phyrexian Dreadnought;Llanowar Elves", lib, "p0battlefield=Forest;Wall of Wood");
        f.check(a.cast("Opponent", ll).size() == 1 && a.on("Opponent", "Phyrexian Dreadnought") == 0, ll + " with the 12/12: " + a.log);
        AiChoiceTests.Seat b = play(f, fc, 3, null, "p1life=30", "p1hand=" + fc, "p1battlefield=Swamp;Mountain;Swamp", lib, "p0battlefield=Forest;Serra Angel;Air Elemental;Hill Giant");
        f.check(b.cast("Opponent", fc).size() == 1 && b.on("You", "Serra Angel") + b.on("You", "Air Elemental") == 0 && b.life("Opponent") >= 12, fc + " kills the two best: life " + b.life("Opponent") + " " + b.log);
        AiChoiceTests.Seat c = play(f, ps, 3, null, "p1hand=" + ps, "p1battlefield=" + many("Swamp", 3) + ";" + many("Raging Goblin", 3), lib, "p0battlefield=Forest;Wall of Wood");
        f.check(c.cast("Opponent", ps).size() == 1 && c.life("Opponent") == 27, ps + " for three Goblins: life " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = play(f, tf, 2, AiChoiceTests::attackAll, "p1hand=" + tf, "p1battlefield=Island;Island", lib, "p0battlefield=Forest;" + many("Colossal Dreadmaw", 1));
        f.check(d.cast("Opponent", tf).size() <= 1, tf + ": " + d.life("Opponent") + " " + d.log);
        AiChoiceTests.Seat e = play(f, br, 3, null, "p1hand=" + br, "p1battlefield=" + many("Swamp", 4), lib, "p0battlefield=Forest;Serra Angel;Air Elemental");
        f.check(e.cast("Opponent", br).size() == 1 && e.on("You", "Serra Angel") == 0, br + " (the general rule): " + e.log);
        AiChoiceTests.Seat g = AiChoiceTests.board(2, 3, null, "p1hand=" + br, "p1battlefield=" + many("Swamp", 4) + ";Juggernaut;Juggernaut", lib, "p0battlefield=Forest;Llanowar Elves");
        f.check(g.cast("Opponent", br).isEmpty(), "not when it costs more itself: " + g.log);
        f.done();
    }

    private static void redirect() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String you = "p0battlefield=Swamp;Swamp;Swamp;Serra Angel;Llanowar Elves";
        for (String[] c : new String[][] { { "Bolt Bend", many("Mountain", 4) }, { "Misdirection", many("Island", 5) }, { "Imp's Mischief", "Swamp;Swamp" },
                { "Wild Ricochet", many("Mountain", 4) }, { "Commandeer", many("Island", 7) } }) {
            AiChoiceTests.Seat a = play(f, c[0], 2, () -> AiChoiceTests.castAt("Murder", "Colossal Dreadmaw"), "p0hand=Murder", you, "p1hand=" + c[0], "p1battlefield=" + c[1] + ";Colossal Dreadmaw");
            f.check(a.cast("Opponent", c[0]).size() == 1 && a.on("You", "Serra Angel") == 0 && a.on("Opponent", "Colossal Dreadmaw") == 1, c[0] + ": Murder goes to the Angel: " + a.log);
        }
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 2, AiChoiceTests.castAt("Murder", "Llanowar Elves"), "p0hand=Murder", "p0battlefield=Swamp;Swamp;Swamp", "p1hand=Misdirection", "p1battlefield=" + many("Island", 5) + ";Llanowar Elves");
        f.check(b.cast("Opponent", "Misdirection").isEmpty(), "not without another creature to hit: " + b.log);
        f.done();
    }

    private static void welder() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        AiChoiceTests.Seat a = play(f, "Goblin Welder", 5, null, "p1battlefield=Goblin Welder;Pilgrim's Eye;Mountain", "p1graveyard=Wurmcoil Engine", "p0battlefield=Forest;Wall of Wood");
        f.check(a.on("Opponent", "Wurmcoil Engine") == 1, "Goblin Welder: Pilgrim's Eye for the Wurmcoil Engine: " + a.log);
        f.done();
    }

    /** It is cast once or more on this board, and the AI without the rules leaves it in the hand. */
    private static AiChoiceTests.Seat used(AiChoiceTests.Findings f, String card, int until, Brain you, String... lines) throws Exception {
        AiChoiceTests.Seat s = play(f, card, until, you, lines);
        f.check(!s.cast("Opponent", card).isEmpty(), card + " is used: " + s.log);
        return s;
    }

    private static void waits() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lib = "p1library=" + many("Hill Giant", 25), bare = "p0battlefield=Forest", rich = "p0battlefield=Forest;Serra Angel;Colossal Dreadmaw;Wurmcoil Engine;Hill Giant;Sol Ring";
        used(f, "Alchemist's Gambit", 3, null, "p1hand=Alchemist's Gambit", "p1battlefield=" + many("Island", 4) + ";" + many("Mountain", 4), "p1library=" + many("Island", 25), bare);
        used(f, "Quiet Speculation", 3, null, "p1hand=Quiet Speculation", "p1battlefield=Island;Island", "p1library=" + many("Think Twice", 20), bare);
        used(f, "Insidious Dreams", 3, null, "p1hand=Insidious Dreams;Swamp;Swamp;Swamp", "p1battlefield=" + many("Swamp", 4), lib, bare);
        used(f, "Decree of Annihilation", 3, null, "p1hand=Decree of Annihilation", "p1battlefield=" + many("Mountain", 10), "p1library=" + many("Shock", 25), rich + ";" + many("Serra Angel", 6));
        used(f, "Sway of the Stars", 3, null, "p1hand=Sway of the Stars", "p1battlefield=" + many("Island", 10), "p1library=" + many("Shock", 25), rich + ";" + many("Serra Angel", 6));
        AiChoiceTests.Seat a = used(f, "Peer Pressure", 3, null, "p1hand=Peer Pressure", "p1battlefield=" + many("Island", 4) + ";Hill Giant;Hill Giant", lib, "p0battlefield=Forest;Inferno Titan");
        f.check(a.on("Opponent", "Inferno Titan") == 1, "Peer Pressure takes the Titan with two Giants: " + a.log);
        used(f, "Early Harvest", 3, null, "p1hand=Early Harvest;Colossal Dreadmaw;Colossal Dreadmaw", "p1battlefield=" + many("Forest", 9), "p1library=" + many("Shock", 25), bare);
        AiChoiceTests.Seat b = used(f, "Kamahl's Summons", 3, null, "p1hand=Kamahl's Summons;Air Elemental;Air Elemental;Air Elemental", "p1battlefield=" + many("Forest", 4), "p1library=" + many("Shock", 25), bare);
        f.check(b.on("Opponent", "Bear Token") + b.on("Opponent", "Bear") >= 3, "Kamahl's Summons makes three Bears: " + b.log);
        used(f, "Spellbinder", 3, null, "p1hand=Spellbinder;Lightning Bolt", "p1battlefield=" + many("Mountain", 7) + ";Wind Drake", "p1library=" + many("Mountain", 25), bare);
        AiChoiceTests.Seat c = used(f, "Dust of Moments", 3, null, "p1hand=Dust of Moments", "p1battlefield=" + many("Plains", 3), "p1exile=Ancestral Vision|Counters:TIME=3", lib, bare);
        f.check(!c.cast("Opponent", "Ancestral Vision").isEmpty(), "Dust of Moments brings the Vision: " + c.log);
        AiChoiceTests.Seat d = used(f, "Timecrafting", 3, null, "p1hand=Timecrafting", "p1battlefield=" + many("Mountain", 5), "p1exile=Ancestral Vision|Counters:TIME=4", lib, bare);
        f.check(!d.cast("Opponent", "Ancestral Vision").isEmpty(), "Timecrafting brings the Vision: " + d.log);
        used(f, "Sage of Ancient Lore", 3, null, "p1hand=Sage of Ancient Lore;Shock;Shock", "p1battlefield=" + many("Forest", 5), "p1library=" + many("Shock", 25), bare);
        f.done();
    }

    /** Blocks with everything it can. */
    private static com.google.gson.JsonObject blockAll(com.google.gson.JsonObject d) {
        if (!BoardsQaTests.is(d, "block")) return null;
        System.out.println("     block: " + d.get("options"));
        int[] all = new int[d.getAsJsonArray("options").size()];
        for (int i = 0; i < all.length; i++) all[i] = i;
        return BoardsQaTests.pick(d, all);
    }

    private static void fights() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lib = "p1library=" + many("Mountain", 25);
        AiChoiceTests.Seat a = used(f, "Outmaneuver", 3, () -> AiCastTests::blockAll, "p0life=6", "p1hand=Outmaneuver", "p1battlefield=" + many("Mountain", 3) + ";Craw Wurm", lib, "p0battlefield=Forest;Wall of Stone");
        f.check(a.life("You") <= 0 || a.game.getPhaseHandler().getTurn() == 2, "Outmaneuver wins: " + a.log);
        used(f, "Foul-Tongue Shriek", 3, null, "p1hand=Foul-Tongue Shriek", "p1battlefield=Swamp;Hill Giant;Hill Giant;Hill Giant", "p1library=" + many("Swamp", 25), "p0battlefield=Forest");
        used(f, "Dragonrage", 3, null, "p1hand=Dragonrage", "p1battlefield=" + many("Mountain", 4) + ";Hill Giant;Hill Giant;Hill Giant", lib, "p0battlefield=Forest");
        used(f, "Mercadia's Downfall", 3, null, "p1hand=Mercadia's Downfall", "p1battlefield=" + many("Mountain", 3) + ";Hill Giant", lib, "p0battlefield=" + many("Badlands", 6));
        AiChoiceTests.Seat b = used(f, "Bioshift", 2, () -> AiChoiceTests.castAt("Murder", "Grizzly Bears"), "p0hand=Murder", "p1hand=Bioshift", "p1battlefield=Island;Forest;Grizzly Bears|Counters:P1P1=4;Serra Angel", "p1library=" + many("Forest", 25), "p0battlefield=Swamp;Swamp;Swamp");
        System.out.println("  Bioshift " + b.cast("Opponent", "Bioshift"));
        used(f, "Reroute", 2, () -> { boolean[] done = { false }; return d -> {
            if (BoardsQaTests.is(d, "target") && BoardsQaTests.opt(d, "Llanowar Elves") >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Llanowar Elves"));
            if (!done[0] && BoardsQaTests.is(d, "priority") && BoardsQaTests.opt(d, "Prodigal Pyromancer") >= 0) { done[0] = true; return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Prodigal Pyromancer")); }
            return null; }; }, "p1hand=Reroute", "p1battlefield=Mountain;Mountain;Llanowar Elves", lib, "p0battlefield=Forest;Prodigal Pyromancer;Birds of Paradise");
        AiChoiceTests.Seat c = used(f, "Hallow", 2, () -> AiChoiceTests.castAt("Lava Axe", "Opponent"), "p0hand=Lava Axe", "p1hand=Hallow", "p1battlefield=Plains", "p1library=" + many("Plains", 25), "p0battlefield=" + many("Mountain", 5));
        f.check(c.life("Opponent") == 35, "Hallow turns the Lava Axe into life: " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = used(f, "Stunning Reversal", 2, () -> AiChoiceTests.attackAll(), "p1life=5", "p1hand=Stunning Reversal", "p1battlefield=" + many("Swamp", 4), "p1library=" + many("Swamp", 25), "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(d.life("Opponent") == 1, "Stunning Reversal instead of losing: " + d.life("Opponent") + " " + d.log);
        f.done();
    }

    private static void sense() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lib = "p1library=" + many("Mountain", 25), ge = "Glorious End", mb = "Magus of the Bazaar", vh = "Volcano Hellion", fs = "Firestorm", ce = "Covetous Elegy", gg = "Goblin Game";
        AiChoiceTests.Seat a = AiChoiceTests.board(2, 2, AiChoiceTests.attackAll(), "p1life=9", "p1hand=" + ge, "p1battlefield=" + many("Mountain", 3), lib, "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(a.cast("Opponent", ge).isEmpty(), ge + " loses the game: not while the attack leaves it three life: " + a.log);
        AiChoiceTests.Seat a2 = play(f, ge, 2, AiChoiceTests::attackAll, "p1life=6", "p1hand=" + ge, "p1battlefield=" + many("Mountain", 3), lib, "p0battlefield=Forest;Colossal Dreadmaw");
        f.check(a2.cast("Opponent", ge).stream().filter(l -> l.contains("BLOCKERS")).count() == 1 && a2.life("Opponent") == 6, ge + " when the attack kills it: " + a2.log);
        AiChoiceTests.Seat b = AiChoiceTests.board(2, 5, null, "p1hand=Colossal Dreadmaw;Colossal Dreadmaw", "p1battlefield=Island;" + mb, "p1library=" + many("Colossal Dreadmaw", 25), "p0battlefield=Forest");
        f.check(b.cast("Opponent", mb).isEmpty(), mb + " doesn't throw its hand away: " + b.log);
        AiChoiceTests.Seat c = play(f, vh, 3, null, "p1hand=" + vh, "p1battlefield=" + many("Mountain", 4), lib, "p0battlefield=Forest;Serra Angel");
        f.check(c.on("You", "Serra Angel") == 0 && c.on("Opponent", vh) == 1 && c.life("Opponent") == 26, vh + " kills the Angel for four life: " + c.life("Opponent") + " " + c.log);
        AiChoiceTests.Seat d = AiChoiceTests.board(2, 3, null, "p1hand=" + fs + ";Mountain;Mountain;Mountain", "p1battlefield=Mountain;Mountain", lib, "p0battlefield=Forest;Wind Drake");
        f.check(d.cast("Opponent", fs).isEmpty(), fs + " doesn't pay three cards for a Wind Drake: " + d.log);
        AiChoiceTests.Seat e = AiChoiceTests.board(2, 3, null, "p1hand=" + ce + ";Colossal Dreadmaw;Swamp", "p1battlefield=" + many("Scrubland", 6) + ";Serra Angel;Serra Angel;Air Elemental;Juggernaut", "p1library=" + many("Swamp", 25), "p0battlefield=Forest;Hill Giant");
        f.check(e.cast("Opponent", ce).isEmpty(), ce + " doesn't give up its own creatures for a Treasure: " + e.log);
        AiChoiceTests.Seat g = play(f, ce, 3, null, "p1hand=" + ce, "p1battlefield=" + many("Scrubland", 6), "p1library=" + many("Swamp", 25), "p0battlefield=Forest;Hill Giant;Hill Giant;Serra Angel;Air Elemental");
        f.check(g.cast("Opponent", ce).size() == 1, ce + " on their side: " + g.log);
        AiChoiceTests.Seat h = AiChoiceTests.board(2, 3, null, "p1life=12", "p1hand=" + gg, "p1battlefield=" + many("Mountain", 7), lib, "p0battlefield=Forest");
        f.check(h.cast("Opponent", gg).isEmpty(), gg + " not when it is behind: " + h.log);
        AiChoiceTests.Seat h2 = play(f, gg, 3, null, "p0life=15", "p1life=30", "p1hand=" + gg, "p1battlefield=" + many("Mountain", 7), lib, "p0battlefield=Forest");
        f.check(h2.cast("Opponent", gg).size() == 1 && h2.life("Opponent") > 0, gg + " when it is far ahead: " + h2.life("Opponent") + " " + h2.log);
        String de = "Desecration Elemental", swamps = many("Swamp", 4);
        AiChoiceTests.Seat i = AiChoiceTests.board(2, 3, null, "p1hand=" + de, "p1battlefield=" + swamps + ";Serra Angel;Air Elemental", "p1library=" + many("Swamp", 25), "p0battlefield=Forest");
        f.check(i.cast("Opponent", de).isEmpty(), de + " doesn't eat the Angel: " + i.log);
        AiChoiceTests.Seat i2 = play(f, de, 3, null, "p1hand=" + de, "p1battlefield=" + swamps + ";Llanowar Elves;Llanowar Elves;Grizzly Bears", "p1library=" + many("Swamp", 25), "p0battlefield=Forest");
        f.check(i2.on("Opponent", de) == 1, de + " with small ones to feed it: " + i2.log);
        f.done();
    }
}
