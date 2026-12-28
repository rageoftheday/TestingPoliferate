// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

import forge.card.CardRules;
import forge.deck.Deck;

/** 0.3.6 (fb-0269): a card that only works with a creature type, colour or kind of card the deck hardly has is no pick for it. */
final class LabTribalTests {
    private LabTribalTests() {}

    static final String[][] TESTS = { { "labTribalCards", "always" }, { "labTribalPlans", "always" } };

    static void run(String name) throws Exception {
        if (name.equals("labTribalCards")) cards(); else plans();
    }

    static final String[] DINOSAURS = { "Regisaur Alpha", "Ripjaw Raptor", "Marauding Raptor", "Raging Regisaur", "Ghalta, Primal Hunger", "Etali, Primal Storm", "Carnage Tyrant", "Wayward Swordtooth",
        "Drover of the Mighty", "Otepec Huntmaster", "Kinjalli's Caller", "Deathgorge Scavenger", "Ranging Raptors", "Polyraptor", "Trapjaw Tyrant", "Zetalpa, Primal Dawn", "Bellowing Aegisaur",
        "Snapping Sailback", "Thrashing Brontodon", "Silverclad Ferocidons", "Rampaging Ferocidon", "Charging Monstrosaur", "Goring Ceratops", "Wakening Sun's Avatar", "Burning Sun's Avatar",
        "Verdant Sun's Avatar", "Shifting Ceratops", "Thrasta, Tempest's Roar", "Quartzwood Crasher", "Zacama, Primal Calamity" };
    static final String[] NAYA = { "Sol Ring", "Arcane Signet", "Cultivate", "Kodama's Reach", "Farseek", "Rampant Growth", "Swords to Plowshares", "Path to Exile", "Beast Within", "Lightning Helix",
        "Heroic Intervention", "Chandra's Ignition", "Command Tower", "Path of Ancestry", "Jungle Shrine", "Exotic Orchard" };
    static final String[] GOBLINS = { "Goblin Chieftain", "Goblin King", "Goblin Warchief", "Goblin Matron", "Goblin Recruiter", "Goblin Piledriver", "Skirk Prospector", "Mogg War Marshal",
        "Siege-Gang Commander", "Beetleback Chief", "Goblin Instigator", "Legion Warboss", "Goblin Rabblemaster", "Pashalik Mons", "Mogg Raider", "Goblin Sharpshooter", "Hobgoblin Bandit Lord",
        "Battle Cry Goblin", "Goblin Trashmaster", "Conspicuous Snoop", "Impact Tremors", "Purphoros, God of the Forge", "Coat of Arms", "Goblin Bombardment", "Shared Animosity" };
    static final String[] RED = { "Sol Ring", "Arcane Signet", "Ruby Medallion", "Lightning Bolt", "Chaos Warp", "Blasphemous Act", "Abrade", "Faithless Looting", "Mind Stone" };
    static final String[] ELVES = { "Llanowar Elves", "Elvish Mystic", "Fyndhorn Elves", "Elvish Archdruid", "Priest of Titania", "Imperious Perfect", "Elvish Warmaster", "Dwynen's Elite", "Elvish Visionary",
        "Wood Elves", "Reclamation Sage", "Wellwisher", "Lys Alana Huntmaster", "Joraga Warcaller", "Marwyn, the Nurturer", "Heritage Druid", "Nettle Sentinel", "Elvish Champion", "Sylvan Messenger",
        "Copperhorn Scout", "Timberwatch Elf", "Immaculate Magistrate", "Essence Warden", "Shaman of the Pack", "Elderfang Venom" };
    static final String[] GOLGARI = { "Sol Ring", "Arcane Signet", "Assassin's Trophy", "Putrefy", "Heroic Intervention", "Overrun", "Toxic Deluge", "Command Tower", "Overgrown Tomb", "Beast Within" };
    /** No creature type stands out, few artifacts, enchantments, instants or sorceries of one kind. */
    static final String[] MIXED = { "Sakura-Tribe Elder", "Eternal Witness", "Fleshbag Marauder", "Merciless Executioner", "Ravenous Chupacabra", "Acidic Slime", "Mulldrifter", "Solemn Simulacrum",
        "Grave Titan", "Avenger of Zendikar", "Gray Merchant of Asphodel", "Viscera Seer", "Blood Artist", "Zulaport Cutthroat", "Reclamation Sage", "Shriekmaw", "Sepulchral Primordial",
        "Woodfall Primus", "Craterhoof Behemoth", "Spore Frog", "Caustic Caterpillar", "Pitiless Plunderer", "Terastodon", "Massacre Wurm", "Plaguecrafter" };

    /** Weak cards that fit no plan: what the Deck Lab swaps out. */
    static final String[] FILLER = { "Darksteel Ingot", "Manalith", "Meteor Golem", "Stone Golem", "Phyrexian Hulk", "Pilgrim's Eye", "Wayfarer's Bauble", "Hedron Archive", "Colossus of Sardia", "Bottle Gnomes" };

    static Deck dinosaurs() { return LabPicksTests.deck("Gishath, Sun's Avatar", new String[] { "Plains", "Mountain", "Forest" }, DINOSAURS, NAYA, FILLER); }

    static Map<String, Deck> decks() {
        Map<String, Deck> m = new LinkedHashMap<>();
        m.put("Dinosaurs", dinosaurs());
        m.put("Goblins", LabPicksTests.deck("Krenko, Mob Boss", new String[] { "Mountain" }, GOBLINS, RED, FILLER));
        m.put("Elves", LabPicksTests.deck("Lathril, Blade of the Elves", new String[] { "Forest", "Swamp" }, ELVES, GOLGARI, FILLER));
        m.put("No tribe", LabPicksTests.deck("Meren of Clan Nel Toth", new String[] { "Forest", "Swamp" }, java.util.Arrays.stream(MIXED).filter(n -> !n.equals("Mulldrifter")).toArray(String[]::new), GOLGARI, FILLER));
        return m;
    }

    /** What works in each deck, and what does nothing there. */
    private static final Map<String, String[][]> WORKS = Map.of(
            "Dinosaurs", new String[][] {
                { "Savage Order", "Commune with Dinosaurs", "Forerunner of the Empire", "Regal Behemoth", "Vanquisher's Banner", "Herald's Horn", "Urza's Incubator", "Kindred Summons", "Harmonize", "Beast Whisperer",
                  "Guardian Project", "Draconic Lore", "Elvish Visionary", "Krenko, Mob Boss", "Crux of Fate", "Swiftfoot Boots", "Eladamri's Call", "Rampant Growth", "Vandalblast", "Assemble the Legion", "Shalai, Voice of Plenty", "Divine Visitation",
                  "Umbral Mantle", "Darksteel Mutation", "Harmonic Sliver", "Season of Gathering", "Mox Amber", "Mangara, the Diplomat", "Kenrith's Transformation" },
                { "Tovolar, Dire Overlord", "Kolaghan Warmonger", "Sarkhan's Triumph", "Sarkhan, Dragon Ascendant", "Goblin Matron", "Goblin Chieftain", "Elvish Archdruid", "Leaf-Crowned Visionary", "Priest of Titania",
                  "Magda, Brazen Outlaw", "Enchantress's Presence", "Sram, Senior Edificer", "Puresteel Paladin", "Scion of Opulence" } },
            "Goblins", new String[][] {
                { "Goblin Ringleader", "Muxus, Goblin Grandee", "Skirk Commando", "Vanquisher's Banner", "Moggcatcher", "Battle Hymn", "Wheel of Fortune" },
                { "Sarkhan's Triumph", "Magda, Brazen Outlaw", "Scion of Opulence" } },
            "Elves", new String[][] {
                { "Leaf-Crowned Visionary", "Realmwalker", "Elvish Promenade", "Vanquisher's Banner", "Harmonize", "Ezuri, Renegade Leader", "Wirewood Symbiote", "Beast Whisperer" },
                { "Goblin Matron", "Tovolar, Dire Overlord", "Undead Augur", "Enchantress's Presence" } },
            "No tribe", new String[][] {
                { "Beast Whisperer", "Harmonize", "Grave Pact", "Skullclamp", "Tendershoot Dryad", "Demonic Tutor", "Moldervine Reclamation", "Fungal Plots", "Chatterfang, Squirrel General", "Black Market Connections", "Lignify" },
                { "Vanquisher's Banner", "Herald's Horn", "Elvish Archdruid", "Leaf-Crowned Visionary", "Undead Augur", "Priest of Titania", "Enchantress's Presence", "Savage Order", "Honor of the Pure" } });

    private static OptimizerNeeds needs(Deck d) {
        List<RealCurve.Line> lines = RealCurve.linesOf(d);
        return new OptimizerNeeds(lines, OptimizerStyles.tribe(lines));
    }

    private static List<OptimizerPool.Cand> works(OptimizerNeeds needs, String... names) {
        List<OptimizerPool.Cand> in = new ArrayList<>();
        for (String n : names) {
            CardRules r = LabPicksTests.card(n).getRules();
            in.add(new OptimizerPool.Cand(LabPicksTests.card(n), RealCurve.of(r), OptimizerStyles.hay(r), -1, 0, false, 0, 0, 0));
        }
        return needs.works(in, OptimizerPlan::fills);
    }

    static void cards() {
        for (Map.Entry<String, Deck> d : decks().entrySet()) {
            OptimizerNeeds needs = needs(d.getValue());
            for (String n : WORKS.get(d.getKey())[0]) LiveTests.check(works(needs, n).size() == 1, d.getKey() + ": " + n + " works here");
            for (String n : WORKS.get(d.getKey())[1]) LiveTests.check(works(needs, n).isEmpty(), d.getKey() + ": " + n + " does nothing here");
        }
        // only the abilities that work speak for the card
        OptimizerPool.Cand lore = works(needs(dinosaurs()), "Draconic Lore").get(0);
        LiveTests.check(lore.hay().contains("Draw three cards") && !lore.hay().contains("Dragon"), "Draconic Lore draws, for its full price: " + lore.hay());
    }

    /** fb-0269 the way the player saw it: no suggestion at Brackets 3, 4 and 5 that does nothing in the deck. */
    static void plans() throws Exception {
        Map<String, Deck> decks = decks();
        for (String n : new String[] { "Desert Bloom", "Built from Scratch [C14]", "Veloci-Ramp-Tor" }) decks.put(n, forge.deck.io.DeckSerializer.fromFile(LiveGame.precon(n)));
        for (Map.Entry<String, Deck> d : decks.entrySet()) for (int bracket = 3; bracket <= 5; bracket++) {
            JsonObject p = OptimizerPlan.plan(d.getValue(), OptimizerTests.data(), null, bracket, null);
            List<String> adds = LabPicksTests.names(p, "adds");
            System.out.println("  " + d.getKey() + ", Bracket " + bracket + ": " + adds);
            OptimizerNeeds needs = needs(d.getValue());
            for (String n : adds) if (!LabPicksTests.card(n).getRules().getType().isLand()) LiveTests.check(works(needs, n).size() == 1, d.getKey() + ", Bracket " + bracket + ": " + n + " does something here");
        }
    }
}
