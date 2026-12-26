package forge.ai.simulation;

import forge.ai.SmartAi;
import forge.ai.SpellApiToAi;
import forge.ai.ComputerUtilMana;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Resolve actual Demonic Tutor searches in copied games through the AI selection controller. */
public class Phase3TutorDevelopmentTest extends SimulationTest {
    private void runTutor(boolean tax, boolean rock, boolean dork, boolean moreOpponentLands,
                          boolean greenMana, String expected) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, true);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
            addCard("Swamp", ai);
            addCard("Plains", ai);
            addCard(greenMana ? "Forest" : "Swamp", ai);
            for (int i = 0; i < (moreOpponentLands ? 4 : 3); i++) {
                addCard("Island", rival);
            }
            fillLibrary(ai, 12);
            // The Phase 3 Land Tax preference requires a basic land in the legal tutor pool.
            // Explicitly supply one so this fixture tests an eligible Tax, not a dry library.
            addCardToZone("Plains", ai, ZoneType.Library);
            fillLibrary(rival, 12);
            if (tax) addCardToZone("Land Tax", ai, ZoneType.Library);
            if (rock) addCardToZone("Sol Ring", ai, ZoneType.Library);
            if (dork) addCardToZone("Llanowar Elves", ai, ZoneType.Library);
            final Card tutor = addCardToZone("Demonic Tutor", ai, ZoneType.Hand);
            game.getAction().checkStateEffects(true);
            final SpellAbility spell = tutor.getAllPossibleAbilities(ai, true).stream()
                    .filter(SpellAbility::isSpell).findFirst().orElseThrow();
            spell.setActivatingPlayer(ai);
            final int libraryBefore = ai.getCardsIn(ZoneType.Library).size();
            final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
            AssertJUnit.assertTrue("Actual tutor must be paid for and resolve", rollout.applySpellAbility(spell));
            final Player copiedAi = rollout.getSimulatedAiPlayer();
            AssertJUnit.assertEquals(1, copiedAi.getCardsIn(ZoneType.Hand).size());
            final Card selected = copiedAi.getCardsIn(ZoneType.Hand).getFirst();
            if (expected == null) {
                AssertJUnit.assertTrue("No affordable development card; recover the land drop", selected.isLand());
            } else {
                AssertJUnit.assertEquals(expected, selected.getName());
            }
            AssertJUnit.assertEquals(libraryBefore - 1, copiedAi.getCardsIn(ZoneType.Library).size());
            AssertJUnit.assertEquals(libraryBefore, ai.getCardsIn(ZoneType.Library).size());
            AssertJUnit.assertTrue(tutor.isInZone(ZoneType.Hand));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test(timeOut = 60000)
    public void liveTutorDevelopmentPreferenceRespectsAvailabilityAndColor() {
        runTutor(true, true, true, true, true, "Land Tax");
        runTutor(true, true, true, false, true, "Sol Ring");
        runTutor(false, true, true, true, true, "Sol Ring");
        runTutor(false, false, true, true, true, "Llanowar Elves");
        runTutor(false, false, true, true, false, null);
    }

    private void runFetchManaChoice(String fetchName, boolean phase3, boolean grantGreen,
                                    boolean landfall, boolean fourLands, boolean expectFetch) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, phase3);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
            final Card fetch = addCard(fetchName, ai);
            if (grantGreen) addCard("Yavimaya, Cradle of Growth", ai).setTapped(true);
            if (fourLands) {
                addCard("Island", ai).setTapped(true);
                addCard("Island", ai).setTapped(true);
            }
            if (landfall) addCard("Lotus Cobra", ai);
            final Card elf = addCardToZone("Llanowar Elves", ai, ZoneType.Hand);
            fillLibrary(ai, 12);
            fillLibrary(rival, 12);
            addCardToZone("Forest", ai, ZoneType.Library);
            game.getAction().checkStateEffects(true);
            final SpellAbility search = fetch.getAllPossibleAbilities(ai, true).stream()
                    .filter(sa -> sa.getApi() == forge.game.ability.ApiType.ChangeZone).findFirst().orElseThrow();
            search.setActivatingPlayer(ai);
            AssertJUnit.assertEquals(fetchName + " fetch decision with current legal mana and triggers",
                    expectFetch, SpellApiToAi.Converter.get(search).canPlayWithSubs(ai, search).willingToPlay());
            AssertJUnit.assertFalse("Decision evaluation must not pay costs", fetch.isTapped());
            AssertJUnit.assertTrue(fetch.isInZone(ZoneType.Battlefield));
            if (!expectFetch) {
                final SpellAbility spell = elf.getFirstSpellAbility();
                spell.setActivatingPlayer(ai);
                final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
                AssertJUnit.assertTrue("Saved fetch-land mana must actually cast the creature",
                        rollout.applySpellAbility(spell));
                AssertJUnit.assertTrue(rollout.getSimulatedAiPlayer().getCardsIn(ZoneType.Battlefield).stream()
                        .anyMatch(c -> c.getId() == fetch.getId() && c.isTapped()));
                AssertJUnit.assertTrue(elf.isInZone(ZoneType.Hand));
                AssertJUnit.assertFalse(fetch.isTapped());
            }
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test(timeOut = 60000)
    public void fetchLandDefersSacrificeForImmediateManaButKeepsOtherFetchLines() {
        runFetchManaChoice("Evolving Wilds", true, true, false, false, false);
        runFetchManaChoice("Fabled Passage", true, true, false, false, false);
        runFetchManaChoice("Evolving Wilds", false, true, false, false, true);
        runFetchManaChoice("Fabled Passage", false, true, false, false, true);
        runFetchManaChoice("Evolving Wilds", true, false, false, false, true);
        runFetchManaChoice("Evolving Wilds", true, true, true, false, true);
        runFetchManaChoice("Fabled Passage", true, true, false, true, true);
    }

    private void runLandTaxUpkeep(int basics, boolean opponentAhead, int expected) {
        runLandTaxUpkeep(basics, opponentAhead, expected, 0, false, null, true);
    }

    private void runLandTaxUpkeep(int basics, boolean opponentAhead, int expected,
                                  int initialHand, boolean handHasLand, String effect, boolean phase3) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, phase3);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.UNTAP, ai);
            addCard("Plains", ai);
            addCard("Island", rival);
            if (opponentAhead) addCard("Island", rival);
            if (effect != null) addCard(effect, ai);
            final Card tax = addCard("Land Tax", ai);
            for (int i = 0; i < initialHand; i++) {
                addCardToZone(i == 0 && handHasLand ? "Plains" : "Runeclaw Bear", ai, ZoneType.Hand);
            }
            for (int i = 0; i < basics; i++) {
                addCardToZone(i % 2 == 0 ? "Plains" : "Swamp", ai, ZoneType.Library);
            }
            for (int i = 0; i < 6; i++) {
                addCardToZone("Runeclaw Bear", ai, ZoneType.Library);
            }
            fillLibrary(rival, 12);
            game.getAction().checkStateEffects(true);
            final int libraryBefore = ai.getCardsIn(ZoneType.Library).size();
            AssertJUnit.assertTrue(game.getPhaseHandler().devAdvanceToPhase(
                    PhaseType.UPKEEP, () -> GameSimulator.resolveStack(game, rival)));
            game.getStack().addAllTriggeredAbilitiesToStack();
            if (opponentAhead) {
                AssertJUnit.assertFalse("Land Tax must really trigger", game.getStack().isEmpty());
                AssertJUnit.assertEquals(tax.getId(), game.getStack().peekAbility().getHostCard().getId());
            }
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertEquals("Actual optional search quantity", initialHand + expected,
                    ai.getCardsIn(ZoneType.Hand).size());
            AssertJUnit.assertEquals("Search must only add legal basic lands", expected + (handHasLand ? 1L : 0L),
                    ai.getCardsIn(ZoneType.Hand).stream().filter(Card::isBasicLand).count());
            AssertJUnit.assertEquals(libraryBefore - expected, ai.getCardsIn(ZoneType.Library).size());
            AssertJUnit.assertTrue(game.getStack().isEmpty());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    private static boolean produces(Card land, String color) {
        return land.getManaAbilities().stream().anyMatch(ability -> ability.canProduce(color));
    }

    @Test(timeOut = 60000)
    public void landTypeEffectsDoNotMakeLibraryNonbasicLandsBasic() {
        for (String landTypeEffect : new String[] {
                "Prismatic Omen", "Dryad of the Ilysian Grove",
                "Yavimaya, Cradle of Growth", "Urborg, Tomb of Yawgmoth"}) {
            final Game game = initAndCreateGame();
            final Player ai = game.getPlayers().get(0);
            final Player rival = game.getPlayers().get(1);
            SmartAi.setPhase3Enabled(ai, true);
            try {
                game.getPhaseHandler().devModeSet(PhaseType.UNTAP, ai);
                addCard("Plains", ai);
                final Card opposingIsland = addCard("Island", rival);
                addCard("Island", rival);
                final Card passage = addCard("Fabled Passage", ai);
                final Card wilds = addCard("Evolving Wilds", ai);
                final Card field = addCard("Field of the Dead", ai);
                game.getAction().checkStateEffects(true);
                for (Card land : new Card[] {passage, wilds, field}) {
                    AssertJUnit.assertFalse(land.getName() + " cannot produce green without a land-type effect",
                            produces(land, "G"));
                    AssertJUnit.assertFalse(land.getName() + " cannot produce black without a land-type effect",
                            produces(land, "B"));
                }
                addCard(landTypeEffect, ai);
                addCard("Land Tax", ai);
                // A real basic ensures a useful optional trigger; nonbasics must remain ineligible.
                addCardToZone("Plains", ai, ZoneType.Library);
                addCardToZone("Fabled Passage", ai, ZoneType.Library);
                addCardToZone("Evolving Wilds", ai, ZoneType.Library);
                addCardToZone("Field of the Dead", ai, ZoneType.Library);
                for (int i = 0; i < 6; i++) {
                    addCardToZone("Runeclaw Bear", ai, ZoneType.Library);
                }
                // This negative fixture verifies the live library-zone type state directly.
                // The separate positive upkeep fixture proves Land Tax searches and resolves.
                // An optional upkeep trigger is not guaranteed to be put on the stack by AI.
                game.getAction().checkStateEffects(true);
                AssertJUnit.assertEquals(1, ai.getCardsIn(ZoneType.Library).stream()
                        .filter(Card::isBasicLand).count());
                // The same continuous effect grants battlefield mana abilities without
                // turning these lands into basic lands or touching library cards.
                final boolean globalForest = "Yavimaya, Cradle of Growth".equals(landTypeEffect);
                final boolean globalSwamp = "Urborg, Tomb of Yawgmoth".equals(landTypeEffect);
                final boolean allTypes = !globalForest && !globalSwamp;
                for (Card land : new Card[] {passage, wilds, field}) {
                    AssertJUnit.assertFalse(landTypeEffect + " must not grant basic supertype to " + land.getName(),
                            land.isBasicLand());
                    AssertJUnit.assertEquals(landTypeEffect + " green mana for " + land.getName(),
                            allTypes || globalForest, produces(land, "G"));
                    AssertJUnit.assertEquals(landTypeEffect + " black mana for " + land.getName(),
                            allTypes || globalSwamp, produces(land, "B"));
                    if (allTypes) {
                        for (String color : new String[] {"W", "U", "R"}) {
                            AssertJUnit.assertTrue(landTypeEffect + " must grant " + color + " to " + land.getName(),
                                    produces(land, color));
                        }
                    }
                }
                AssertJUnit.assertEquals(landTypeEffect + " green mana for opponent",
                        globalForest, produces(opposingIsland, "G"));
                AssertJUnit.assertEquals(landTypeEffect + " black mana for opponent",
                        globalSwamp, produces(opposingIsland, "B"));
                AssertJUnit.assertTrue("Field of the Dead retains its original colorless mana ability",
                        produces(field, "C"));
                AssertJUnit.assertTrue(landTypeEffect + " must not make Fabled Passage basic",
                        ai.getCardsIn(ZoneType.Library).stream()
                                .filter(c -> "Fabled Passage".equals(c.getName()))
                                .noneMatch(Card::isBasicLand));
                AssertJUnit.assertTrue(landTypeEffect + " must not make Evolving Wilds basic",
                        ai.getCardsIn(ZoneType.Library).stream()
                                .filter(c -> "Evolving Wilds".equals(c.getName()))
                                .noneMatch(Card::isBasicLand));
                AssertJUnit.assertTrue(landTypeEffect + " must not make Field of the Dead basic",
                        ai.getCardsIn(ZoneType.Library).stream()
                                .filter(c -> "Field of the Dead".equals(c.getName()))
                                .noneMatch(Card::isBasicLand));
            } finally {
                SmartAi.clearPhase3Override(ai);
            }
        }
        for (boolean phase3 : new boolean[] {false, true}) {
            verifyManaProductionAndSpending("Chromatic Lantern", phase3);
            verifyManaProductionAndSpending("Chromatic Orrery", phase3);
        }
    }

    // Called by the mandatory continuous-mana-effects regression. Tapping the artifact
    // forces payment to come from the Islands, not the artifact's own mana activation.
    private void verifyManaProductionAndSpending(final String effect, final boolean phase3) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, phase3);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
            final Card first = addCard("Island", ai);
            final Card second = addCard("Island", ai);
            fillLibrary(ai, 12);
            fillLibrary(rival, 12);
            final Card bear = addCardToZone("Runeclaw Bear", ai, ZoneType.Hand);
            game.getAction().checkStateEffects(true);
            final SpellAbility spell = bear.getAllPossibleAbilities(ai, true).stream()
                    .filter(SpellAbility::isSpell).findFirst().orElseThrow();
            spell.setActivatingPlayer(ai);
            AssertJUnit.assertFalse("Two Islands cannot pay a green cost without a relevant effect",
                    ComputerUtilMana.canPayManaCost(spell, ai, 0, false));
            final Card artifact = addCard(effect, ai);
            artifact.setTapped(true);
            game.getAction().checkStateEffects(true);
            final boolean lantern = "Chromatic Lantern".equals(effect);
            for (Card land : new Card[] {first, second}) {
                AssertJUnit.assertTrue("Island retains blue production", produces(land, "U"));
                AssertJUnit.assertEquals(effect + " actual green production", lantern, produces(land, "G"));
                AssertJUnit.assertFalse(effect + " does not add Forest subtype", land.getType().hasSubtype("Forest"));
            }
            AssertJUnit.assertTrue(effect + " enables green spell payment using Islands",
                    ComputerUtilMana.canPayManaCost(spell, ai, 0, false));
            final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
            AssertJUnit.assertTrue(effect + " enables actual spell resolution in the copied game",
                    rollout.applySpellAbility(spell));
            final Player copiedAi = rollout.getSimulatedAiPlayer();
            AssertJUnit.assertTrue("Creature must reach the copied battlefield",
                    copiedAi.getCardsIn(ZoneType.Battlefield).stream().anyMatch(c -> c.getId() == bear.getId()));
            AssertJUnit.assertEquals("Both Islands must be tapped to pay the two-mana spell", 2L,
                    copiedAi.getCardsIn(ZoneType.Battlefield).stream()
                            .filter(c -> "Island".equals(c.getName()) && c.isTapped()).count());
            AssertJUnit.assertTrue("Original state remains isolated", bear.isInZone(ZoneType.Hand));
            AssertJUnit.assertFalse(first.isTapped());
            AssertJUnit.assertFalse(second.isTapped());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test(timeOut = 60000)
    public void rootpathPurifierMakesLibraryNonbasicLandsEligibleForLandTax() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, true);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.UNTAP, ai);
            addCard("Plains", ai);
            addCard("Island", rival);
            addCard("Island", rival);
            addCard("Rootpath Purifier", ai);
            final Card tax = addCard("Land Tax", ai);
            addCardToZone("Fabled Passage", ai, ZoneType.Library);
            addCardToZone("Evolving Wilds", ai, ZoneType.Library);
            addCardToZone("Field of the Dead", ai, ZoneType.Library);
            for (int i = 0; i < 6; i++) {
                addCardToZone("Runeclaw Bear", ai, ZoneType.Library);
            }
            fillLibrary(rival, 12);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertTrue(game.getPhaseHandler().devAdvanceToPhase(
                    PhaseType.UPKEEP, () -> GameSimulator.resolveStack(game, rival)));
            game.getStack().addAllTriggeredAbilitiesToStack();
            AssertJUnit.assertFalse("Land Tax should trigger with opponent ahead", game.getStack().isEmpty());
            AssertJUnit.assertEquals(tax.getId(), game.getStack().peekAbility().getHostCard().getId());
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertEquals("Rootpath Purifier should make three nonbasic land cards searchable",
                    3, ai.getCardsIn(ZoneType.Hand).size());
            AssertJUnit.assertTrue("Only land cards should be found",
                    ai.getCardsIn(ZoneType.Hand).stream().allMatch(Card::isLand));
            AssertJUnit.assertTrue(game.getStack().isEmpty());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test(timeOut = 60000)
    public void landTaxResolvesLegalBasicLandQuantityAtUpkeep() {
        runLandTaxUpkeep(4, true, 3);
        runLandTaxUpkeep(2, true, 2);
        runLandTaxUpkeep(1, true, 1);
        runLandTaxUpkeep(0, true, 0);
        runLandTaxUpkeep(4, false, 0);
        // Six nonland cards, normal draw, one land play: only one additional land fits.
        runLandTaxUpkeep(4, true, 1, 6, false, null, true);
        // Dryad allows two land plays, both of which should be stocked.
        runLandTaxUpkeep(4, true, 2, 6, false, "Dryad of the Ilysian Grove", true);
        // Spellbook removes the hand limit; the AI can freely search for three.
        runLandTaxUpkeep(4, true, 3, 6, false, "Spellbook", true);
        // The Phase 2 policy remains unchanged.
        runLandTaxUpkeep(4, true, 3, 6, false, null, false);
    }
}
