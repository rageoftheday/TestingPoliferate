package forge.ai.simulation;

import forge.ai.Phase3Planner;
import forge.ai.SmartAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.phase.PhaseType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * Real Forge Game/Player/Card integration fixture, using Forge's existing
 * SimulationTest initialization and actual card database. No mock players.
 * This verifies a safe no-threat decision and the Phase 3 game-local flag.
 * Further combat-pressure scenarios must be added before gameplay certification.
 */
public class Phase3LiveGameFixtureTest extends SimulationTest {
    @Test
    public void spellReducersAndTaxAgreeWithActualAiPayment() throws Exception {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        final Card first = addCard("Swamp", ai);
        final Card second = addCard("Swamp", ai);
        final Card sangromancer = addCardToZone("Sangromancer", ai, forge.game.zone.ZoneType.Hand);
        final forge.game.spellability.SpellAbility spell = sangromancer.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        addCard("Jet Medallion", rival);
        addCard("Training Grounds", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("Opponent discounts and ability discounts never reduce this spell",
                4, forge.ai.ComputerUtilMana.calculateManaCost(spell.getPayCosts(), spell, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertFalse(forge.ai.ComputerUtilMana.canPayManaCost(spell, ai, 0, false));

        addCard("Jet Medallion", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(3, forge.ai.ComputerUtilMana.calculateManaCost(spell.getPayCosts(), spell, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertFalse(forge.ai.ComputerUtilMana.canPayManaCost(spell, ai, 0, false));

        addCard("Bontu's Monument", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(2, forge.ai.ComputerUtilMana.calculateManaCost(spell.getPayCosts(), spell, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertTrue("Both generic discounts stack; BB is payable",
                forge.ai.ComputerUtilMana.canPayManaCost(spell, ai, 0, false));

        addCard("Sphere of Resistance", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(3, forge.ai.ComputerUtilMana.calculateManaCost(spell.getPayCosts(), spell, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertFalse("A tax restores the missing generic mana requirement",
                forge.ai.ComputerUtilMana.canPayManaCost(spell, ai, 0, false));
        final Card third = addCard("Swamp", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(forge.ai.ComputerUtilMana.canPayManaCost(spell, ai, 0, false));
        AssertJUnit.assertFalse(first.isTapped());
        AssertJUnit.assertFalse(second.isTapped());
        AssertJUnit.assertFalse(third.isTapped());
        AssertJUnit.assertTrue("The actual AI payment must agree with the final prediction",
                forge.ai.ComputerUtil.handlePlayingSpellAbility(ai, spell, null));
        AssertJUnit.assertTrue(first.isTapped());
        AssertJUnit.assertTrue(second.isTapped());
        AssertJUnit.assertTrue(third.isTapped());
        AssertJUnit.assertTrue(game.getStack().peekAbility().getHostCard().getId() == sangromancer.getId()
                || sangromancer.isInZone(forge.game.zone.ZoneType.Stack));
    }

    @Test
    public void creatureAbilityReducersRespectColorAndOneManaFloor() throws Exception {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        fillLibrary(ai, 12);
        final Card mage = addCard("Azure Mage", ai);
        final Card gingerbrute = addCard("Gingerbrute", ai);
        final forge.game.spellability.SpellAbility draw = mage.getSpellAbilities().stream()
                .filter(sa -> sa.isActivatedAbility() && sa.getApi() == forge.game.ability.ApiType.Draw)
                .findFirst().orElseThrow();
        final forge.game.spellability.SpellAbility evade = gingerbrute.getSpellAbilities().stream()
                .filter(sa -> sa.isActivatedAbility() && sa.getApi() == forge.game.ability.ApiType.Effect)
                .findFirst().orElseThrow();
        draw.setActivatingPlayer(ai);
        evade.setActivatingPlayer(ai);
        addCard("Training Grounds", rival);
        addCard("Sapphire Medallion", ai);
        addCard("Sphere of Resistance", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("Spell-only discount and tax do not alter activated abilities",
                4, forge.ai.ComputerUtilMana.calculateManaCost(draw.getPayCosts(), draw, ai, true, 0, false).getConvertedManaCost());

        addCard("Training Grounds", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(2, forge.ai.ComputerUtilMana.calculateManaCost(draw.getPayCosts(), draw, ai, true, 0, false).getConvertedManaCost());
        addCard("Biomancer's Familiar", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(1, forge.ai.ComputerUtilMana.calculateManaCost(draw.getPayCosts(), draw, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertEquals("A generic-only ability cannot become free",
                1, forge.ai.ComputerUtilMana.calculateManaCost(evade.getPayCosts(), evade, ai, true, 0, false).getConvertedManaCost());
        AssertJUnit.assertFalse(forge.ai.ComputerUtilMana.canPayManaCost(evade, ai, 0, false));

        final Card swamp = addCard("Swamp", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Discounts cannot remove Azure Mage's blue pip",
                forge.ai.ComputerUtilMana.canPayManaCost(draw, ai, 0, false));
        AssertJUnit.assertTrue(forge.ai.ComputerUtilMana.canPayManaCost(evade, ai, 0, false));
        final Card island = addCard("Island", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(forge.ai.ComputerUtilMana.canPayManaCost(draw, ai, 0, false));
        AssertJUnit.assertFalse(island.isTapped());
        AssertJUnit.assertFalse(swamp.isTapped());
        AssertJUnit.assertTrue("Actually activate the reduced-cost draw ability",
                forge.ai.ComputerUtil.handlePlayingSpellAbility(ai, draw, null));
        AssertJUnit.assertTrue(island.isTapped());
        AssertJUnit.assertFalse("No extra generic mana should be paid", swamp.isTapped());
        AssertJUnit.assertEquals(mage.getId(), game.getStack().peekAbility().getHostCard().getId());
    }

    @Test
    public void phase3SeatAssignmentsAreIsolatedAcrossMatchesAndCopies() throws Exception {
        Game first = initAndCreateGame();
        Game second = initAndCreateGame();
        Player firstA = first.getPlayers().get(0);
        Player firstB = first.getPlayers().get(1);
        Player secondA = second.getPlayers().get(0);
        Player secondB = second.getPlayers().get(1);
        first.getPhaseHandler().devModeSet(PhaseType.MAIN1, firstA);
        AssertJUnit.assertEquals(firstA.getId(), secondA.getId());
        AssertJUnit.assertEquals(firstB.getId(), secondB.getId());
        SmartAi.setPhase3Enabled(firstA, false);
        SmartAi.setPhase3Enabled(firstB, true);
        SmartAi.setPhase3Enabled(secondA, true);
        SmartAi.setPhase3Enabled(secondB, false);
        java.util.concurrent.CompletableFuture<Void> one =
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    for (int i = 0; i < 100; i++) {
                        AssertJUnit.assertFalse(SmartAi.on(firstA, SmartAi.PHASE3));
                        AssertJUnit.assertTrue(SmartAi.on(firstB, SmartAi.PHASE3));
                    }
                });
        java.util.concurrent.CompletableFuture<Void> two =
                java.util.concurrent.CompletableFuture.runAsync(() -> {
                    for (int i = 0; i < 100; i++) {
                        AssertJUnit.assertTrue(SmartAi.on(secondA, SmartAi.PHASE3));
                        AssertJUnit.assertFalse(SmartAi.on(secondB, SmartAi.PHASE3));
                    }
                });
        java.util.concurrent.CompletableFuture.allOf(one, two).get();
        Game copy = new GameCopier(first).makeCopy();
        AssertJUnit.assertFalse("Simulation copy retains Phase 2 seat assignment",
                SmartAi.on(copy.getPlayer(firstA.getId()), SmartAi.PHASE3));
        AssertJUnit.assertTrue("Simulation copy retains Phase 3 seat assignment",
                SmartAi.on(copy.getPlayer(firstB.getId()), SmartAi.PHASE3));
        SmartAi.clearPhase3Override(firstA);
        AssertJUnit.assertTrue("Clearing one seat restores its default-on policy",
                SmartAi.on(firstA, SmartAi.PHASE3));
        AssertJUnit.assertFalse("Independent match retains its own Phase 2 seat",
                SmartAi.on(secondB, SmartAi.PHASE3));
    }

    @Test
    public void phase2AndPhase3MakeDifferentLiveDecisionsAtSameTable() throws Exception {
        Game game = initAndCreateGame();
        Player a = game.getPlayers().get(0);
        Player b = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, a);
        Card rockA = addCard("Sol Ring", a);
        Card rockB = addCard("Sol Ring", b);
        for (Player seat : new Player[]{a, b}) {
            addCardToZone("Colossal Dreadmaw", seat, forge.game.zone.ZoneType.Hand);
            for (int i = 0; i < 3; i++) {
                addCard("Runeclaw Bear", seat).setSickness(false);
            }
        }
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.setPhase3Enabled(a, false);
        SmartAi.setPhase3Enabled(b, true);
        AssertJUnit.assertTrue("Phase 2 seat accepts ramp under six damage",
                ((Boolean) ramp.invoke(null, a, rockA)).booleanValue());
        AssertJUnit.assertFalse("Phase 3 seat rejects ramp under equal pressure",
                ((Boolean) ramp.invoke(null, b, rockB)).booleanValue());
        SmartAi.setPhase3Enabled(a, true);
        SmartAi.setPhase3Enabled(b, false);
        AssertJUnit.assertFalse("Switching seats switches the Phase 3 choice",
                ((Boolean) ramp.invoke(null, a, rockA)).booleanValue());
        AssertJUnit.assertTrue("Switching seats switches the Phase 2 choice",
                ((Boolean) ramp.invoke(null, b, rockB)).booleanValue());
    }

    @Test
    public void realCommanderLedgerChangesLiveRampAndTaxUrgency() throws Exception {
        // Seed 50022: untapped ground creatures do not stop a flying commander.
        // Use printed power and test both sides of the source-specific threshold.
        {
            final Game pod = initMultiplayerGame(4);
            pod.getRules().addAppliedVariant(forge.game.GameType.Commander);
            final Player defender = pod.getPlayers().get(0);
            final Player opponent = pod.getPlayers().get(1);
            defender.setLife(101, null);
            pod.getPhaseHandler().devModeSet(PhaseType.MAIN1, defender);
            final Card flyer = addCard("Isperia, Supreme Judge", opponent);
            opponent.addCommander(flyer);
            flyer.setSickness(false);
            for (int i = 0; i < 4; i++) {
                addCard("Runeclaw Bear", defender);
            }
            pod.getAction().checkStateEffects(true);
            defender.addCommanderDamage(flyer, 14);
            AssertJUnit.assertFalse(Phase3Planner.commanderLethalThreat(defender));
            defender.addCommanderDamage(flyer, 1);
            AssertJUnit.assertTrue("Six flying damage reaches 21 despite high life",
                    Phase3Planner.commanderLethalThreat(defender));
            AssertJUnit.assertFalse("Do not ramp into lethal commander damage",
                    Phase3Planner.rampSafe(defender));
        }
        Game game = initMultiplayerGame(4);
        game.getRules().addAppliedVariant(forge.game.GameType.Commander);
        Player ai = game.getPlayers().get(0);
        Player rival = game.getPlayers().get(1);
        Player other = game.getPlayers().get(2);
        for (Player seat : game.getPlayers()) {
            seat.setLife(40, null);
        }
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        Card tymna = addCard("Tymna the Weaver", rival);
        Card thrasios = addCard("Thrasios, Triton Hero", rival);
        Card isamaru = addCard("Isamaru, Hound of Konda", other);
        rival.addCommander(tymna);
        rival.addCommander(thrasios);
        other.addCommander(isamaru);
        for (Card commander : new Card[]{tymna, thrasios, isamaru}) {
            commander.setSickness(false);
        }
        ai.addCommanderDamage(tymna, 12);
        ai.addCommanderDamage(thrasios, 9);
        ai.addCommanderDamage(isamaru, 10);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        java.lang.reflect.Method threat = SmartAi.class.getDeclaredMethod("bigAttackThreatens", Player.class);
        threat.setAccessible(true);
        AssertJUnit.assertFalse("Partner or opponent commander damage must not pool",
                Phase3Planner.commanderLethalThreat(ai));
        AssertJUnit.assertTrue("Small nonlethal commander attacks permit ramp at 40 life",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        ai.addCommanderDamage(tymna, 7);
        AssertJUnit.assertEquals(19, ai.getCommanderDamage(tymna));
        AssertJUnit.assertTrue("Nineteen prior damage plus two from the same commander is lethal",
                Phase3Planner.commanderLethalThreat(ai));
        AssertJUnit.assertSame("Multiplayer targeting must preserve the lethal individual commander source",
                rival, Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        AssertJUnit.assertSame(rival, forge.ai.AiAttackController.choosePreferredDefenderPlayer(ai, false));
        AssertJUnit.assertFalse("Live Phase 3 ramp must respect individual commander lethality",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        AssertJUnit.assertTrue("Live attack-tax urgency must respect commander lethality",
                ((Boolean) threat.invoke(null, ai)).booleanValue());
        SmartAi.setPhase3Enabled(ai, false);
        AssertJUnit.assertTrue("Phase 2 comparison remains unchanged",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        AssertJUnit.assertFalse("Phase 2 attack-tax threshold remains unchanged",
                ((Boolean) threat.invoke(null, ai)).booleanValue());
        SmartAi.clearPhase3Override(ai);
        rival.getZone(forge.game.zone.ZoneType.Battlefield).remove(tymna);
        AssertJUnit.assertFalse("Commander damage history alone is not an incoming attack",
                Phase3Planner.commanderLethalThreat(ai));
        AssertJUnit.assertTrue("Removing the lethal attacker restores ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }

    @Test
    public void commanderWarningDoesNotChangeConstructedRules() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        ai.setLife(40, null);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card isamaru = addCard("Isamaru, Hound of Konda", rival);
        rival.addCommander(isamaru);
        isamaru.setSickness(false);
        ai.addCommanderDamage(isamaru, 20);
        AssertJUnit.assertFalse("Non-Commander variants must ignore commander damage",
                Phase3Planner.commanderLethalThreat(ai));
    }

    @Test
    public void livePhase3LookaheadSimulatesActualNextOpponentNotWeakest() throws Exception {
        final Game original = initMultiplayerGame(3);
        final Player ai = original.getPlayers().get(0);
        final Player next = original.getPlayers().get(1);
        final Player weakest = original.getPlayers().get(2);
        ai.setLife(40, null);
        next.setLife(40, null);
        weakest.setLife(1, null);
        original.setStartingPlayer(ai);
        original.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        for (Player seat : original.getPlayers()) {
            fillLibrary(seat, 10);
        }
        AssertJUnit.assertSame(weakest, ai.getWeakestOpponent());
        AssertJUnit.assertSame(next, original.getPhaseHandler().getNextTurn());
        final FlatMonteCarloPicker.Config config = new FlatMonteCarloPicker.Config();
        config.opponentLookaheadPercent = 50;
        final java.lang.reflect.Method lookahead = java.util.Arrays.stream(
                FlatMonteCarloPicker.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("withOpponentTurn"))
                .findFirst().orElseThrow();
        lookahead.setAccessible(true);

        SmartAi.setPhase3Enabled(ai, false);
        final Game baseline = new GameCopier(original).makeCopy();
        final Player baselineAi = baseline.getPlayer(ai.getId());
        AssertJUnit.assertNotNull(lookahead.invoke(null, baseline, baselineAi, null, config, 0, 100L));
        AssertJUnit.assertEquals("Legacy rollout stops at MAIN1 when the weakest opponent is not active",
                PhaseType.MAIN1, baseline.getPhaseHandler().getPhase());

        SmartAi.setPhase3Enabled(ai, true);
        final Game candidate = new GameCopier(original).makeCopy();
        final Player candidateAi = candidate.getPlayer(ai.getId());
        AssertJUnit.assertNotNull(lookahead.invoke(null, candidate, candidateAi, null, config, 0, 100L));
        AssertJUnit.assertEquals("Phase 3 must play the actual next opponent's combat",
                PhaseType.MAIN2, candidate.getPhaseHandler().getPhase());
        AssertJUnit.assertEquals(next.getId(), candidate.getPhaseHandler().getPlayerTurn().getId());
        AssertJUnit.assertSame("State-copy lookahead must not advance the real game",
                ai, original.getPhaseHandler().getPlayerTurn());
        AssertJUnit.assertEquals(PhaseType.MAIN2, original.getPhaseHandler().getPhase());
        SmartAi.clearPhase3Override(ai);
    }

    @Test
    public void temporaryPhase2AiCastingRestrictionsSurvivePhase3Overlay() {
        Game game = initMultiplayerGame(2);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        forge.ai.AiController brain = ((forge.ai.PlayerControllerAi) ai.getController()).getAi();
        for (String name : new String[]{"Nature's Revolt", "Phantom Steed"}) {
            Card card = addCardToZone(name, ai, forge.game.zone.ZoneType.Hand);
            forge.game.spellability.SpellAbility spell = card.getAllPossibleAbilities(ai, true)
                    .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
            for (boolean phase3 : new boolean[]{false, true}) {
                SmartAi.setPhase3Enabled(ai, phase3);
                AssertJUnit.assertEquals("Temporary AI guard applies to both seat policies: " + name,
                        forge.ai.AiPlayDecision.NeedsToPlayCriteriaNotMet, brain.canPlaySa(spell));
            }
        }
        SmartAi.clearPhase3Override(ai);
    }

    @Test
    public void blinkChoosesUsefulEtbAndResolvesInCopiedGame() {
        final Game game = initMultiplayerGame(2);
        final Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        addCard("Plains", ai);
        final Card wall = addCard("Wall of Omens", ai);
        final Card bear = addCard("Runeclaw Bear", ai);
        final Card blink = addCardToZone("Ephemerate", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = blink.getAllPossibleAbilities(ai, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        AssertJUnit.assertTrue(forge.ai.SmartBlink.isBlink(spell));
        final forge.game.card.CardCollection legal = new forge.game.card.CardCollection();
        legal.add(bear);
        legal.add(wall);
        AssertJUnit.assertTrue("The useful ETB gives the blink a reason to be played",
                forge.ai.SmartBlink.choose(ai, spell, legal));
        AssertJUnit.assertSame(wall, spell.getTargets().getFirstTargetedCard());
        AssertJUnit.assertTrue(spell.canTarget(wall));
        final int libraryBefore = ai.getCardsIn(forge.game.zone.ZoneType.Library).size();
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(rollout.applySpellAbility(spell));
        final Player copiedAi = rollout.getSimulatedAiPlayer();
        AssertJUnit.assertEquals("Blink resolves the Wall's actual ETB draw",
                libraryBefore - 1, copiedAi.getCardsIn(forge.game.zone.ZoneType.Library).size());
        AssertJUnit.assertEquals("Both creatures still exist after blink", 2, copiedAi.getCreaturesInPlay().size());
        AssertJUnit.assertEquals("No copied draw affects the live library",
                libraryBefore, ai.getCardsIn(forge.game.zone.ZoneType.Library).size());
        AssertJUnit.assertTrue(blink.isInZone(forge.game.zone.ZoneType.Hand));
    }

    @Test
    public void modalLandFacesAreDistinctAndPlayCorrectlyInRollout() {
        Game game = initMultiplayerGame(2);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        Card pathway = addCardToZone("Barkchannel Pathway", ai, forge.game.zone.ZoneType.Hand);
        addCardToZone("Opt", ai, forge.game.zone.ZoneType.Hand);
        // No artificial empty-library loss during an optional rollout.
        for (Player p : game.getPlayers()) {
            for (int i = 0; i < 5; i++) {
                addCardToZone("Island", p, forge.game.zone.ZoneType.Library);
            }
        }
        java.util.List<forge.game.spellability.SpellAbility> faces = pathway.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isLandAbility).toList();
        AssertJUnit.assertEquals("Both Pathway faces are legally available", 2, faces.size());
        AssertJUnit.assertEquals("Rollout candidate deduplication must retain both modes",
                2, FlatMonteCarloPicker.dedupePlays(faces).size());
        forge.game.spellability.SpellAbility blue = faces.stream()
                .filter(sa -> sa.getCardStateName() == forge.card.CardStateName.Backside).findFirst().orElseThrow();
        AssertJUnit.assertEquals("Tidechannel Pathway", blue.getCardState().getName());
        AssertJUnit.assertSame("An otherwise unusable blue spell needs the blue face",
                blue, forge.ai.AiController.preferredSimpleModalLandFace(ai, faces));
        forge.ai.SmartAi.setPhase3Enabled(ai, true);
        forge.ai.AiController brain = ((forge.ai.PlayerControllerAi) ai.getController()).getAi();
        brain.setUseSimulation(null);
        java.util.List<forge.game.spellability.SpellAbility> choice = brain.chooseSpellAbilityToPlay();
        AssertJUnit.assertNotNull("A legal land play should be offered", choice);
        AssertJUnit.assertTrue(choice.get(0).isLandAbility());
        AssertJUnit.assertEquals("Tidechannel Pathway", choice.get(0).getCardState().getName());
        GameSimulator roll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(roll.applySpellAbility(blue));
        Card landed = roll.getSimulatedGameState().findById(pathway.getId());
        AssertJUnit.assertNotNull(landed);
        AssertJUnit.assertTrue(landed.isInPlay());
        AssertJUnit.assertEquals("Tidechannel Pathway", landed.getName());
        AssertJUnit.assertEquals(forge.card.CardStateName.Backside, landed.getCurrentStateName());
        AssertJUnit.assertTrue("Source is still in hand, unchanged", pathway.isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertEquals(forge.card.CardStateName.Original, pathway.getCurrentStateName());
        AssertJUnit.assertFalse("Cannot play the same physical land a second time", roll.applySpellAbility(blue));
        forge.ai.SmartAi.clearPhase3Override(ai);
    }

    @Test
    public void spellLandMdfcRolloutUsesLandFaceNotOriginalSpell() {
        Game game = initMultiplayerGame(2);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card card = addCardToZone("Bala Ged Recovery", ai, forge.game.zone.ZoneType.Hand);
        forge.game.spellability.SpellAbility land = card.getAllPossibleAbilities(ai, true).stream()
                .filter(forge.game.spellability.SpellAbility::isLandAbility).findFirst().orElseThrow();
        AssertJUnit.assertEquals("Bala Ged Sanctuary", land.getCardState().getName());
        GameSimulator roll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(roll.applySpellAbility(land));
        Card played = roll.getSimulatedGameState().findById(card.getId());
        AssertJUnit.assertTrue(played.isInPlay());
        AssertJUnit.assertTrue("The sorcery face must not enter as a permanent", played.isLand());
        AssertJUnit.assertEquals("Bala Ged Sanctuary", played.getName());
        AssertJUnit.assertTrue("The real source is unaffected", card.isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertEquals("Bala Ged Recovery", card.getName());
    }

    @Test
    public void landAdventureModesStayDistinctInSimulation() {
        Game game = initMultiplayerGame(2);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int i = 0; i < 3; i++) {
            addCard("Swamp", ai);
        }
        addCardToZone("Swamp", ai, forge.game.zone.ZoneType.Library);
        addCardToZone("Swamp", ai, forge.game.zone.ZoneType.Library);
        Card midgar = addCardToZone("Midgar, City of Mako", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        java.util.List<forge.game.spellability.SpellAbility> candidates = midgar.getAllPossibleAbilities(ai, true);
        forge.game.spellability.SpellAbility land = candidates.stream()
                .filter(forge.game.spellability.SpellAbility::isLandAbility).findFirst().orElseThrow();
        forge.game.spellability.SpellAbility raid = candidates.stream()
                .filter(sa -> sa.isSpell() && sa.isAdventure()).findFirst().orElseThrow();
        AssertJUnit.assertEquals("Reactor Raid", raid.getCardState().getName());

        GameSimulator landRoll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(landRoll.applySpellAbility(land));
        Card playedLand = landRoll.getSimulatedGameState().findById(midgar.getId());
        AssertJUnit.assertTrue(playedLand.isInPlay() && playedLand.isLand());
        AssertJUnit.assertEquals("Midgar, City of Mako", playedLand.getName());

        GameSimulator spellRoll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(spellRoll.applySpellAbility(raid, false));
        forge.game.spellability.SpellAbility stacked = spellRoll.getSimulatedGameState().getStack().peekAbility();
        AssertJUnit.assertNotNull(stacked);
        AssertJUnit.assertTrue("The adventure is a spell, never a land play", stacked.isSpell() && stacked.isAdventure());
        AssertJUnit.assertEquals("Reactor Raid", stacked.getCardState().getName());
        AssertJUnit.assertTrue(midgar.isInZone(forge.game.zone.ZoneType.Hand));
    }

    @Test
    public void esikaAndBridgeRemainSeparateLegalSpellCandidates() {
        Game game = initMultiplayerGame(2);
        Player ai = game.getPlayers().get(0);
        game.getRules().addAppliedVariant(forge.game.GameType.Commander);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (String name : new String[]{"Plains", "Island", "Swamp", "Mountain", "Forest", "Forest"}) {
            addCard(name, ai);
        }
        Card esika = addCardToZone("Esika, God of the Tree", ai, forge.game.zone.ZoneType.Command);
        ai.addCommander(esika);
        // The fixture adds cards directly, so refresh the real command-zone
        // MayPlay static effect before enumerating legal cast options.
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Commander effect grants actual command-zone play permission",
                esika.mayPlay(ai).isEmpty());
        java.util.List<forge.game.spellability.SpellAbility> spells = esika.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).toList();
        forge.game.spellability.SpellAbility front = spells.stream()
                .filter(sa -> sa.getCardStateName() == forge.card.CardStateName.Original).findFirst().orElseThrow();
        forge.game.spellability.SpellAbility bridge = spells.stream()
                .filter(sa -> sa.getCardStateName() == forge.card.CardStateName.Backside).findFirst().orElseThrow();
        AssertJUnit.assertEquals("The Prismatic Bridge", bridge.getCardState().getName());
        AssertJUnit.assertEquals("Distinct legal spell faces remain candidates",
                2, FlatMonteCarloPicker.dedupePlays(java.util.List.of(front, bridge)).size());
        GameSimulator roll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue("Five colors can pay the Bridge from command",
                roll.applySpellAbility(bridge));
        Card played = roll.getSimulatedGameState().findById(esika.getId());
        AssertJUnit.assertNotNull(played);
        AssertJUnit.assertEquals("The Prismatic Bridge", played.getName());
        AssertJUnit.assertTrue(played.isInPlay());
        AssertJUnit.assertTrue("Original command-zone card stays on its front face",
                esika.isInZone(forge.game.zone.ZoneType.Command));
        AssertJUnit.assertEquals(forge.card.CardStateName.Original, esika.getCurrentStateName());
    }

    @Test
    public void terminalRolloutWithPendingStackDoesNotAdvancePhase() {
        final Game game = initMultiplayerGame(2);
        final Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        addCard("Island", ai);
        final Card opt = addCardToZone("Opt", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = opt.getAllPossibleAbilities(ai, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(rollout.applySpellAbility(spell, false));
        final Game copy = rollout.getSimulatedGameState();
        final forge.game.phase.PhaseHandler phase = copy.getPhaseHandler();
        final int turn = phase.getTurn();
        final PhaseType originalPhase = phase.getPhase();
        AssertJUnit.assertFalse(copy.getStack().isEmpty());
        // Model the resolver's terminal outcome while other objects remain on the
        // stack. There is no subsequent priority or phase after game over.
        AssertJUnit.assertFalse(phase.devAdvanceThroughTurnEnd(PhaseType.MAIN1,
                () -> copy.setGameOver(forge.game.GameEndReason.Draw)));
        AssertJUnit.assertTrue(copy.isGameOver());
        AssertJUnit.assertFalse("Terminal effects need not resolve remaining stack objects", copy.getStack().isEmpty());
        AssertJUnit.assertEquals(turn, phase.getTurn());
        AssertJUnit.assertEquals(originalPhase, phase.getPhase());
        AssertJUnit.assertFalse("A simulation termination cannot end the live game", game.isGameOver());
    }

    @Test
    public void transformPermissionIsNotAnAlternativeCastAndRequiresLegalActivation() {
        final Game game = initMultiplayerGame(2);
        final Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        for (int i = 0; i < 5; i++) {
            addCard("Swamp", ai);
        }
        final Card inHand = addCardToZone("Bloodline Keeper", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final java.util.List<forge.game.spellability.SpellAbility> spells =
                inHand.getAllPossibleAbilities(ai, true).stream()
                        .filter(forge.game.spellability.SpellAbility::isSpell).toList();
        AssertJUnit.assertFalse("The front face is legally castable", spells.isEmpty());
        AssertJUnit.assertTrue("A transform-only back face is not another cast mode",
                spells.stream().allMatch(sa -> sa.getCardStateName() == forge.card.CardStateName.Original));

        final Card keeper = addCard("Bloodline Keeper", ai);
        keeper.setSickness(false);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility transform = keeper.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == forge.game.ability.ApiType.SetState)
                .findFirst().orElseThrow();
        transform.setActivatingPlayer(ai);
        AssertJUnit.assertFalse("Without five Vampires, transformation is not legal", transform.canPlay());
        AssertJUnit.assertTrue("Illegal transformation is absent from legal candidates",
                keeper.getAllPossibleAbilities(ai, true).stream()
                        .noneMatch(sa -> sa.getApi() == forge.game.ability.ApiType.SetState));
        GameSimulator earlyRoll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertFalse("Rollout may not bypass the activation restriction",
                earlyRoll.applySpellAbility(transform));
        AssertJUnit.assertEquals("Bloodline Keeper",
                earlyRoll.getSimulatedGameState().findById(keeper.getId()).getName());

        for (int i = 0; i < 4; i++) {
            addCard("Child of Night", ai);
        }
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility legalTransform =
                keeper.getAllPossibleAbilities(ai, true).stream()
                        .filter(sa -> sa.getApi() == forge.game.ability.ApiType.SetState)
                        .findFirst().orElseThrow();
        AssertJUnit.assertTrue("Five Vampires permit the real activated ability", legalTransform.canPlay());
        GameSimulator legalRoll = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue("Legal transformation resolves through the copied rules engine",
                legalRoll.applySpellAbility(legalTransform));
        final Card transformed = legalRoll.getSimulatedGameState().findById(keeper.getId());
        AssertJUnit.assertEquals("Lord of Lineage", transformed.getName());
        AssertJUnit.assertTrue(transformed.isInPlay());
        AssertJUnit.assertEquals("Rollout leaves the live permanent on its front face",
                "Bloodline Keeper", keeper.getName());
        AssertJUnit.assertFalse("The stale front-face transform ability is no longer legal in the copy",
                legalRoll.applySpellAbility(legalTransform));
    }

    @Test
    public void commanderCopyAfterEliminationRetainsActiveSeatsAndDamage() {
        Game game = initMultiplayerGame(4);
        game.getRules().addAppliedVariant(forge.game.GameType.Commander);
        Player ai = game.getPlayers().get(0);
        Player departed = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(2);
        Player other = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.setStartingPlayer(departed);
        for (Player seat : game.getPlayers()) {
            seat.setStartingLife(40);
            seat.setLife(40, null);
        }
        Card gone = addCard("Isamaru, Hound of Konda", departed);
        Card live = addCard("Isamaru, Hound of Konda", rival);
        departed.addCommander(gone);
        rival.addCommander(live);
        ai.addCommanderDamage(gone, 15);
        ai.addCommanderDamage(live, 9);
        // The active seat can leave during its own turn. Preserve its
        // identity through that transitional state instead of passing null.
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, departed);
        departed.concede();
        game.onPlayerLost(departed);
        AssertJUnit.assertEquals(3, game.getPlayers().size());
        AssertJUnit.assertNull("Departed player's commander actually left the game", game.findById(gone.getId()));
        AssertJUnit.assertEquals("Original historical damage is not mutated", 15, ai.getCommanderDamage(gone));
        SmartAi.setPhase3Enabled(ai, false);
        SmartAi.setPhase3Enabled(rival, true);
        Game copy = new GameCopier(game).makeCopy();
        Player copiedAi = copy.getPlayer(ai.getId());
        Player copiedRival = copy.getPlayer(rival.getId());
        Player copiedDeparted = copy.getPlayer(departed.getId());
        AssertJUnit.assertEquals(4, copy.getRegisteredPlayers().size());
        AssertJUnit.assertEquals(3, copy.getPlayers().size());
        AssertJUnit.assertFalse("Eliminated seat stays eliminated", copiedDeparted.isInGame());
        AssertJUnit.assertTrue(copy.getLostPlayers().contains(copiedDeparted));
        AssertJUnit.assertFalse(copiedAi.getOpponents().contains(copiedDeparted));
        AssertJUnit.assertSame("Retain registered-seat turn order", copiedRival, copy.getNextPlayerAfter(copiedAi));
        AssertJUnit.assertSame("Retain starting seat even though it lost", copiedDeparted, copy.getStartingPlayer());
        AssertJUnit.assertSame("The current turn seat must be mapped even if it just lost",
                copy.getPlayer(game.getPhaseHandler().getPlayerTurn().getId()),
                copy.getPhaseHandler().getPlayerTurn());
        AssertJUnit.assertNull("Do not resurrect eliminated commander", copy.findById(gone.getId()));
        Card copiedLive = copy.findById(live.getId());
        AssertJUnit.assertNotNull(copiedLive);
        AssertJUnit.assertSame(copiedRival, copiedLive.getOwner());
        AssertJUnit.assertEquals("Live commander damage remains source-specific",
                9, copiedAi.getCommanderDamage(copiedLive));
        AssertJUnit.assertEquals(40, copiedAi.getStartingLife());
        AssertJUnit.assertFalse(SmartAi.on(copiedAi, SmartAi.PHASE3));
        AssertJUnit.assertTrue(SmartAi.on(copiedRival, SmartAi.PHASE3));
        AssertJUnit.assertEquals(15, ai.getCommanderDamage(gone));
        AssertJUnit.assertSame(other, game.getPlayer(other.getId()));
        SmartAi.clearPhase3Override(ai);
        SmartAi.clearPhase3Override(rival);
    }

    @Test
    public void liveOpponentPreferenceIdentifiesIndividualLethalThreat() {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        Player dangerous = game.getPlayers().get(1);
        Player weak = game.getPlayers().get(2);
        Player rival = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        ai.setLife(10, null);
        weak.setLife(1, null);
        for (Player p : new Player[]{dangerous, rival}) {
            for (int i = 0; i < 3; i++) {
                addCard("Runeclaw Bear", p).setSickness(false);
            }
        }
        AssertJUnit.assertNull("Six damage each is not individual lethal, even when combined pressure is unsafe",
                Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        for (int i = 0; i < 2; i++) {
            addCard("Runeclaw Bear", dangerous).setSickness(false);
        }
        AssertJUnit.assertSame("Ten eligible damage is an individual lethal warning",
                dangerous, Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        AssertJUnit.assertSame("Actual hostile opponent preference prioritizes the lethal seat",
                dangerous, forge.ai.AiAttackController.choosePreferredDefenderPlayer(ai, false));
        AssertJUnit.assertNull("Excluded seats must not leak into the eligible preference set",
                Phase3Planner.urgentThreatOpponent(ai, java.util.List.of(weak, rival)));

        // Removing the lethal attackers restores legacy behavior; a defender
        // without attack permission does not take their place.
        for (Card creature : new java.util.ArrayList<Card>(dangerous.getCreaturesInPlay())) {
            dangerous.getZone(forge.game.zone.ZoneType.Battlefield).remove(creature);
        }
        for (int i = 0; i < 6; i++) {
            addCard("Wall of Omens", dangerous).setSickness(false);
        }
        AssertJUnit.assertNull(Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
    }

    @Test
    public void lethalMultiplayerThreatGetsLegalRemovalTargetPriority() {
        // A dangerous seat can control a more valuable but nonlethal decoy.
        {
            final Game pod = initMultiplayerGame(3);
            pod.getRules().addAppliedVariant(forge.game.GameType.Commander);
            final Player defender = pod.getPlayers().get(0);
            final Player rival = pod.getPlayers().get(1);
            pod.getPhaseHandler().devModeSet(PhaseType.MAIN1, defender);
            defender.setLife(101, null);
            final Card commander = addCard("Isamaru, Hound of Konda", rival);
            rival.addCommander(commander);
            commander.setSickness(false);
            final Card decoy = addCard("Colossal Dreadmaw", rival);
            decoy.setSickness(false);
            addCard("Swamp", defender);
            addCard("Swamp", defender);
            final Card blade = addCardToZone("Doom Blade", defender, forge.game.zone.ZoneType.Hand);
            pod.getAction().checkStateEffects(true);
            final forge.game.spellability.SpellAbility destroy = blade.getAllPossibleAbilities(defender, true).stream()
                    .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                    .findFirst().orElseThrow();
            try {
                SmartAi.setPhase3Enabled(defender, true);
                defender.addCommanderDamage(commander, 18);
                AssertJUnit.assertSame(decoy, FlatMonteCarloPicker.hostileTarget(defender, destroy));
                defender.addCommanderDamage(commander, 1);
                AssertJUnit.assertSame(commander, FlatMonteCarloPicker.alternativeTargets(defender, destroy, 1).get(0));
                destroy.resetTargets();
                AssertJUnit.assertSame(commander, FlatMonteCarloPicker.hostileTarget(defender, destroy));
            } finally {
                SmartAi.setPhase3Enabled(defender, false);
            }
        }
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player lethal = game.getPlayers().get(1);
        final Player other = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        ai.setLife(10, null);
        for (int i = 0; i < 5; i++) {
            addCard("Runeclaw Bear", lethal).setSickness(false);
        }
        final Card bigNonlethal = addCard("Colossal Dreadmaw", other);
        bigNonlethal.setSickness(false);
        addCard("Swamp", ai);
        addCard("Swamp", ai);
        final Card removal = addCardToZone("Doom Blade", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        AssertJUnit.assertSame(lethal, Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        try {
            SmartAi.setPhase3Enabled(ai, false);
            AssertJUnit.assertSame("Phase 2 uses the prior permanent-value ranking", bigNonlethal,
                    FlatMonteCarloPicker.hostileTarget(ai, spell));
            SmartAi.setPhase3Enabled(ai, true);
            final java.util.List<forge.game.GameObject> variants =
                    FlatMonteCarloPicker.alternativeTargets(ai, spell, 1);
            AssertJUnit.assertEquals(1, variants.size());
            AssertJUnit.assertSame(lethal, ((Card) variants.get(0)).getController());
            final forge.game.GameObject chosen = FlatMonteCarloPicker.hostileTarget(ai, spell);
            AssertJUnit.assertTrue(chosen instanceof Card);
            AssertJUnit.assertSame("Discovered removal considers the individually lethal seat",
                    lethal, ((Card) chosen).getController());
            AssertJUnit.assertTrue("Actual target is legal", spell.canTarget((Card) chosen));
            AssertJUnit.assertTrue("No new targets are invented", spell.isTargetNumberValid());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void sameSeatPublicComboGetsLegalRemovalPriorityWithoutPoolingOpponents() {
        final Game game = initMultiplayerGame(4);
        final Player ai = game.getPlayers().get(0);
        final Player combo = game.getPlayers().get(1);
        final Player other = game.getPlayers().get(2);
        final Player lethal = game.getPlayers().get(3);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        ai.setLife(20, null);
        other.setLife(1, null);
        final Card blood = addCard("Exquisite Blood", combo);
        final Card splitPiece = addCard("Sanguine Bond", other);
        addCardToZone("Sanguine Bond", combo, forge.game.zone.ZoneType.Hand);
        addCard("Colossal Dreadmaw", other).setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(0.0, Phase3Planner.visibleSeatComboUrgency(ai, combo), 0.0);
        AssertJUnit.assertNull("Split opponent pieces and hidden hand cannot establish a public combo threat",
                Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        AssertJUnit.assertFalse(Phase3Planner.isVisibleComboBreakingTarget(ai, blood));
        other.getZone(forge.game.zone.ZoneType.Battlefield).remove(splitPiece);
        final Card bond = addCard("Sanguine Bond", combo);
        addCard("Forest", ai);
        addCard("Forest", ai);
        final Card decoy = addCard("Mirari's Wake", other);
        final Card removal = addCardToZone("Naturalize", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("Complete same-seat public winning combo", 1.0,
                Phase3Planner.visibleSeatComboUrgency(ai, combo), 0.0);
        AssertJUnit.assertTrue(Phase3Planner.isVisibleComboBreakingTarget(ai, bond));
        AssertJUnit.assertTrue(Phase3Planner.isVisibleComboBreakingTarget(ai, blood));
        AssertJUnit.assertSame(combo, Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
        AssertJUnit.assertNull(Phase3Planner.urgentThreatOpponent(ai, java.util.List.of(other, lethal)));
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        AssertJUnit.assertTrue("Competing legal target exists", spell.canTarget(decoy));
        AssertJUnit.assertFalse(Phase3Planner.isVisibleComboBreakingTarget(ai, decoy));
        try {
            SmartAi.setPhase3Enabled(ai, true);
            final forge.game.GameObject chosen = FlatMonteCarloPicker.hostileTarget(ai, spell);
            AssertJUnit.assertTrue(chosen instanceof Card);
            AssertJUnit.assertTrue("Legal target must break the urgent seat's completed public combo",
                    Phase3Planner.isVisibleComboBreakingTarget(ai, (Card) chosen));
            AssertJUnit.assertTrue(spell.canTarget((Card) chosen));
            AssertJUnit.assertTrue(spell.isTargetNumberValid());
            final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
            AssertJUnit.assertTrue("Actual legal disruption must pay for and resolve removal",
                    rollout.applySpellAbility(spell));
            final Player copiedOpponent = rollout.getSimulatedGameState().getPlayer(combo.getId());
            AssertJUnit.assertEquals("Public combination is broken in the copied game", 0.0,
                    Phase3Planner.visibleSeatComboUrgency(rollout.getSimulatedAiPlayer(), copiedOpponent), 0.0);
            AssertJUnit.assertEquals("Original combo remains intact after copied resolution", 1.0,
                    Phase3Planner.visibleSeatComboUrgency(ai, combo), 0.0);
            for (int i = 0; i < 10; i++) {
                addCard("Runeclaw Bear", lethal).setSickness(false);
            }
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertSame("Individually lethal combat keeps its existing priority category",
                    lethal, Phase3Planner.urgentThreatOpponent(ai, ai.getOpponents()));
            spell.resetTargets();
            AssertJUnit.assertSame("Naturalize cannot hit the lethal creatures; choose the actionable combo seat",
                    combo, FlatMonteCarloPicker.urgentDestroyOpponent(ai, spell,
                            spell.getTargetRestrictions().getAllCandidates(spell)));
            final forge.game.GameObject second = FlatMonteCarloPicker.hostileTarget(ai, spell);
            AssertJUnit.assertTrue(second instanceof Card);
            AssertJUnit.assertTrue(Phase3Planner.isVisibleComboBreakingTarget(ai, (Card) second));
            addCard("Swamp", ai);
            addCard("Swamp", ai);
            addCard("Swamp", ai);
            final Card murder = addCardToZone("Murder", ai, forge.game.zone.ZoneType.Hand);
            final forge.game.spellability.SpellAbility kill = murder.getAllPossibleAbilities(ai, true).stream()
                    .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                    .findFirst().orElseThrow();
            kill.setActivatingPlayer(ai);
            AssertJUnit.assertSame("Creature removal should instead prioritize the lethal seat",
                    lethal, FlatMonteCarloPicker.urgentDestroyOpponent(ai, kill,
                            kill.getTargetRestrictions().getAllCandidates(kill)));
            final forge.game.GameObject selectedCreature = FlatMonteCarloPicker.hostileTarget(ai, kill);
            AssertJUnit.assertTrue(selectedCreature instanceof Card);
            AssertJUnit.assertSame(lethal, ((Card) selectedCreature).getController());
            AssertJUnit.assertTrue(kill.canTarget((Card) selectedCreature));
            kill.resetTargets();
            final Card avacyn = addCard("Avacyn, Angel of Hope", lethal);
            avacyn.setSickness(false);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertTrue(avacyn.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE));
            AssertJUnit.assertNull("Indestructible lethal seat provides no actionable destroy target",
                    FlatMonteCarloPicker.urgentDestroyOpponent(ai, kill,
                            kill.getTargetRestrictions().getAllCandidates(kill)));
            SmartAi.setPhase3Enabled(ai, false);
            AssertJUnit.assertNull("Phase 2 must not use the new urgent target preference",
                    FlatMonteCarloPicker.urgentDestroyOpponent(ai, spell,
                            spell.getTargetRestrictions().getAllCandidates(spell)));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void noOpposingAttackersPermitRamp() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        AssertJUnit.assertNotNull(rock);
        AssertJUnit.assertTrue("No opposing creatures should permit ramp",
                Phase3Planner.rampSafe(ai));
        AssertJUnit.assertTrue("Phase 3 policy must be on by default",
                SmartAi.on(ai, SmartAi.PHASE3));
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Explicit opt-in must enable Phase 3",
                SmartAi.on(ai, SmartAi.PHASE3));
        AssertJUnit.assertTrue("Phase 3 remains safe on empty opponent battlefield",
                Phase3Planner.rampSafe(ai));
        AssertJUnit.assertEquals(0, rival.getCreaturesInPlay().size());
    }

    @Test
    public void lowPressureCreatureStillPermitsRamp() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card bear = addCard("Runeclaw Bear", rival);
        bear.setSickness(false);
        AssertJUnit.assertNotNull(bear);
        AssertJUnit.assertTrue("One small attacker at 20 life should not veto ramp",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void lethalUnblockedCreaturePressureVetoesRamp() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        // Ten 2-power creatures threaten the default 20-life player.
        // They are real Forge cards and next-turn attack eligibility is
        // evaluated by Phase3Planner, not a mocked damage number.
        for (int i = 0; i < 10; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
        }
        AssertJUnit.assertEquals(10, rival.getCreaturesInPlay().size());
        AssertJUnit.assertFalse("Lethal opposing combat pressure must veto ramp",
                Phase3Planner.rampSafe(ai));
    }

    @Test
    public void duelRampCreditsDistinctStableNonManaBlockersOnly() throws Exception {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        final Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 3; i++) {
            addCard("Runeclaw Bear", rival).setSickness(false);
        }
        final java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow", Player.class, Card.class);
        ramp.setAccessible(true);
        AssertJUnit.assertFalse(Phase3Planner.rampSafe(ai));
        final Card wall = addCard("Wall of Omens", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("One stable blocker absorbs one two-power attack, not all three", Phase3Planner.rampSafe(ai));
        AssertJUnit.assertTrue("Actual Phase 3 development no longer rejects this safe board", (Boolean) ramp.invoke(null, ai, rock));
        final Card fourth = addCard("Runeclaw Bear", rival);
        fourth.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("A blocker cannot be reused against additional attackers", Phase3Planner.rampSafe(ai));
        rival.getZone(forge.game.zone.ZoneType.Battlefield).remove(fourth);
        wall.setTapped(true);
        addCard("Sylvan Caryatid", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Tapped blockers and mana sources cannot be assumed available after ramp", Phase3Planner.rampSafe(ai));
        SmartAi.setPhase3Enabled(ai, false);
        try {
            AssertJUnit.assertTrue("Phase 2 development remains unchanged", (Boolean) ramp.invoke(null, ai, rock));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }

        final Game special = initAndCreateGame();
        final Player defending = special.getPlayers().get(1);
        final Player attacking = special.getPlayers().get(0);
        special.getPhaseHandler().devModeSet(PhaseType.MAIN1, defending);
        addCard("Garruk's Companion", attacking).setSickness(false);
        addCard("Boggart Brute", attacking).setSickness(false);
        addCard("Wall of Omens", defending);
        special.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Single ordinary blocker cannot fully discount trample or menace",
                Phase3Planner.rampSafe(defending));

        final Game pod = initMultiplayerGame(3);
        final Player seat = pod.getPlayers().get(0);
        pod.getPhaseHandler().devModeSet(PhaseType.MAIN1, seat);
        addCard("Wall of Omens", seat);
        addCard("Runeclaw Bear", pod.getPlayers().get(1)).setSickness(false);
        addCard("Runeclaw Bear", pod.getPlayers().get(1)).setSickness(false);
        addCard("Runeclaw Bear", pod.getPlayers().get(2)).setSickness(false);
        pod.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("One stable blocker can absorb one attack across the pod", Phase3Planner.rampSafe(seat));
        addCard("Runeclaw Bear", pod.getPlayers().get(2)).setSickness(false);
        pod.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("The same blocker cannot be credited twice across opponents", Phase3Planner.rampSafe(seat));
    }

    @Test
    public void thresholdPressureVetoesRampBeforeLethal() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        // Four 2-power creatures exceed the 20-life / 3 safety budget.
        for (int i = 0; i < 4; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
        }
        AssertJUnit.assertFalse("Eight projected damage must veto ramp at 20 life",
                Phase3Planner.rampSafe(ai));
    }

    @Test
    public void boundaryCombatPressureChangesDecisionOnRealBoard() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        // At 20 life, four damage remains below the 1/3-life budget.
        for (int i = 0; i < 2; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
        }
        AssertJUnit.assertTrue("Four projected damage should permit ramp",
                Phase3Planner.rampSafe(ai));
        // A third attacker increases projected damage to six: veto.
        Card thirdBear = addCard("Runeclaw Bear", rival);
        thirdBear.setSickness(false);
        AssertJUnit.assertFalse("Six projected damage should veto ramp",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void phase3ToggleChangesActualSmartAiRampDecision() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 3; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
        }
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        AssertJUnit.assertTrue("Phase 3 must be enabled by default",
                SmartAi.on(ai, SmartAi.PHASE3));
        AssertJUnit.assertFalse("Default Phase 3 rejects ramp at six incoming damage",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        SmartAi.setPhase3Enabled(ai, false);
        try {
            AssertJUnit.assertTrue("Phase 2 comparison allows mana rock development",
                    ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }
    @Test
    public void phase3DoesNotVetoRampWithoutCombatPressure() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        boolean before = (Boolean) ramp.invoke(null, ai, rock);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        boolean after = (Boolean) ramp.invoke(null, ai, rock);
        AssertJUnit.assertTrue("Baseline should favor useful mana acceleration", before);
        AssertJUnit.assertEquals("No combat pressure: Phase 3 must preserve ramp", before, after);
    }
    @Test
    public void tappedOpposingCreaturesDoNotCreateFalseRampThreat() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 3; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
            bear.setTapped(true);
        }
        // A tapped creature may untap on its controller's next turn, so
        // Phase3Planner must use Forge's next-turn attack eligibility rather
        // than treating current tapped state as guaranteed protection.
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Tapped creature threat must agree with live ramp decision",
                Phase3Planner.rampSafe(ai) == ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    private Game initMultiplayerGame(final int playerCount) {
        java.util.List<forge.game.player.RegisteredPlayer> players = new java.util.ArrayList<>();
        for (int i = 0; i < playerCount; i++) {
            players.add(new forge.game.player.RegisteredPlayer(new forge.deck.Deck())
                    .setPlayer(new forge.ai.LobbyPlayerAi("phase3-player-" + i, null)));
        }
        forge.game.GameRules rules = new forge.game.GameRules(forge.game.GameType.Constructed);
        forge.game.Match match = new forge.game.Match(rules, players, "Phase 3 multiplayer fixture");
        Game game = new Game(players, rules, match);
        game.setAge(forge.game.GameStage.Play);
        game.EXPERIMENTAL_RESTORE_SNAPSHOT = false;
        return game;
    }

    @Test
    public void twoRivalsCombineIntoUnsafeCombatPressure() {
        Game game = initMultiplayerGame(3);
        Player ai = game.getPlayers().get(0);
        Player rivalA = game.getPlayers().get(1);
        Player rivalB = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        // Each rival contributes four damage, below the six-damage
        // budget. Both together threaten eight, so ramp must be vetoed.
        for (Player rival : new Player[]{rivalA, rivalB}) {
            for (int i = 0; i < 2; i++) {
                Card bear = addCard("Runeclaw Bear", rival);
                bear.setSickness(false);
            }
        }
        AssertJUnit.assertEquals(2, ai.getOpponents().size());
        AssertJUnit.assertFalse("Two modest rivals must combine into unsafe pressure",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void fourPlayerCommanderScalePressureChangesLiveRampChoice() throws Exception {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        AssertJUnit.assertEquals(3, ai.getOpponents().size());
        AssertJUnit.assertTrue("No pressure: baseline should ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        // Each rival supplies only four damage, insufficient to veto
        // development individually at 20 life; all three total twelve.
        for (Player rival : ai.getOpponents()) {
            for (int i = 0; i < 2; i++) {
                Card bear = addCard("Runeclaw Bear", rival);
                bear.setSickness(false);
            }
        }
        AssertJUnit.assertFalse("Default-on Phase 3 rejects combined multiplayer pressure",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        // Compare the Phase 2 policy for this seat without changing other seats.
        SmartAi.setPhase3Enabled(ai, false);
        try {
            AssertJUnit.assertTrue("Phase 2 baseline allows ramp despite distributed pressure",
                    ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
        AssertJUnit.assertFalse("Restored default-on Phase 3 rejects ramp across three opponents",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void multiplayerRampPressureIsIndependentOfOpponentSeatOrder() throws Exception {
        // A distributed threat must not depend on which opponent is
        // enumerated first. Test actual Forge player/card instances.
        for (int pressuredSeat = 1; pressuredSeat <= 3; pressuredSeat++) {
            Game game = initMultiplayerGame(4);
            Player ai = game.getPlayers().get(0);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
            Card rock = addCard("Sol Ring", ai);
            addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
            java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                    Player.class, Card.class);
            ramp.setAccessible(true);
            for (int i = 1; i <= 3; i++) {
                Player rival = game.getPlayers().get(i);
                // Six damage at one seat is unsafe at 20 life;
                // the other two seats have no attackers.
                if (i == pressuredSeat) {
                    for (int j = 0; j < 3; j++) {
                        Card bear = addCard("Runeclaw Bear", rival);
                        bear.setSickness(false);
                    }
                }
            }
            AssertJUnit.assertFalse("Six damage must veto ramp regardless of rival seat " + pressuredSeat,
                    Phase3Planner.rampSafe(ai));
            AssertJUnit.assertFalse("Live SmartAi must respect threat at rival seat " + pressuredSeat,
                    ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        }
    }

    @Test
    public void rampDecisionReevaluatesLifeTotalWithoutChangingBoard() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        Card bear = addCard("Runeclaw Bear", rival);
        bear.setSickness(false);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        AssertJUnit.assertTrue("At 20 life, two potential damage permits ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        // Same legal card options, but the immediate survival budget shrinks.
        ai.setLife(6, null);
        AssertJUnit.assertFalse("At six life, two damage exhausts the ramp safety budget",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        ai.setLife(20, null);
        AssertJUnit.assertTrue("Recovering life should restore the same legal ramp option",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }

    @Test
    public void rampDecisionTracksNewAttackerAndRemovalAtSameLife() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        AssertJUnit.assertTrue("No attackers: live AI should develop mana",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        java.util.List<Card> attackers = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            Card bear = addCard("Runeclaw Bear", rival);
            bear.setSickness(false);
            attackers.add(bear);
        }
        AssertJUnit.assertFalse("Three attackers: live AI must reconsider ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        for (Card bear : attackers) {
            rival.getZone(forge.game.zone.ZoneType.Battlefield).remove(bear);
        }
        AssertJUnit.assertTrue("After removal, the same live mana option should be reconsidered",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }

    @Test
    public void eliminatedSeatCannotBeConsideredSafeForManaDevelopment() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        java.lang.reflect.Method attackThreat = SmartAi.class.getDeclaredMethod(
                "bigAttackThreatens", Player.class);
        attackThreat.setAccessible(true);
        AssertJUnit.assertFalse("Healthy empty battlefield should not imply attack pressure",
                ((Boolean) attackThreat.invoke(null, ai)).booleanValue());
        ai.setLife(0, null);
        AssertJUnit.assertTrue("Eliminated seat must never be treated as safe",
                ((Boolean) attackThreat.invoke(null, ai)).booleanValue());
        AssertJUnit.assertFalse("Eliminated seat must not ramp",
                Phase3Planner.rampSafe(ai));
    }

    @Test
    public void distributedAttackersTriggerUrgencyBelowDamageThreshold() throws Exception {
        Game game = initMultiplayerGame(3);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int seat = 1; seat < 3; seat++) {
            Player rival = game.getPlayers().get(seat);
            for (int i = 0; i < 2; i++) {
                Card bear = addCard("Runeclaw Bear", rival);
                bear.setSickness(false);
            }
        }
        java.lang.reflect.Method threat = SmartAi.class.getDeclaredMethod(
                "bigAttackThreatens", Player.class);
        threat.setAccessible(true);
        // Eight combined power is below the ten-damage threshold at 20 life,
        // but four attackers spread over two opponents should trigger urgency.
        AssertJUnit.assertTrue("Phase 3 counts attackers across opponents",
                ((Boolean) threat.invoke(null, ai)).booleanValue());
        SmartAi.setPhase3Enabled(ai, false);
        try {
            AssertJUnit.assertFalse("Legacy single-opponent attacker threshold remains unchanged",
                    ((Boolean) threat.invoke(null, ai)).booleanValue());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void liveAttackTaxUrgencyAggregatesMultiplayerPressureOnlyInPhase3() throws Exception {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int seat = 1; seat < 4; seat++) {
            Player rival = game.getPlayers().get(seat);
            for (int i = 0; i < 2; i++) {
                Card bear = addCard("Runeclaw Bear", rival);
                bear.setSickness(false);
            }
        }
        java.lang.reflect.Method attackThreat = SmartAi.class.getDeclaredMethod(
                "bigAttackThreatens", Player.class);
        attackThreat.setAccessible(true);
        // Each opponent has only four damage, but combined damage is twelve.
        AssertJUnit.assertTrue("Phase 3 sees combined multiplayer attack pressure",
                ((Boolean) attackThreat.invoke(null, ai)).booleanValue());
        SmartAi.setPhase3Enabled(ai, false);
        try {
            AssertJUnit.assertFalse("Phase 2 retains its single-opponent threshold",
                    ((Boolean) attackThreat.invoke(null, ai)).booleanValue());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void doubleStrikePressureCountsBothDamageStepsWithoutChangingPhase2() throws Exception {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        ai.setLife(12, null);
        final Card ace = addCard("Fencing Ace", rival);
        ace.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(ace.hasDoubleStrike());
        AssertJUnit.assertEquals(1, ace.getNetCombatDamage());
        AssertJUnit.assertTrue("Two potential damage is below the four-damage budget",
                Phase3Planner.rampSafe(ai));
        addCard("Fencing Ace", rival).setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Two 1-power double strikers threaten four damage, not two",
                Phase3Planner.rampSafe(ai));
        addCard("Fencing Ace", rival).setSickness(false);
        game.getAction().checkStateEffects(true);
        final java.lang.reflect.Method urgency = SmartAi.class.getDeclaredMethod("bigAttackThreatens", Player.class);
        urgency.setAccessible(true);
        try {
            SmartAi.setPhase3Enabled(ai, false);
            AssertJUnit.assertFalse("Phase 2 retains its existing three-power threshold behavior",
                    ((Boolean) urgency.invoke(null, ai)).booleanValue());
            SmartAi.setPhase3Enabled(ai, true);
            AssertJUnit.assertTrue("Phase 3 recognizes six potential damage and prioritizes attack taxes",
                    ((Boolean) urgency.invoke(null, ai)).booleanValue());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void fourPlayerSingleSmallRivalStillAllowsDevelopment() throws Exception {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        Player rival = game.getPlayers().get(1);
        Card bear = addCard("Runeclaw Bear", rival);
        bear.setSickness(false);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("One small attacker among three rivals should not freeze ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void fourPlayerRampGateRespondsToChangingBoard() throws Exception {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Safe opening board should allow development",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        Player rivalA = game.getPlayers().get(1);
        Player rivalB = game.getPlayers().get(2);
        for (Player rival : new Player[]{rivalA, rivalB}) {
            for (int i = 0; i < 2; i++) {
                Card bear = addCard("Runeclaw Bear", rival);
                bear.setSickness(false);
            }
        }
        AssertJUnit.assertFalse("Combined opponent pressure should stop development",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        // Removing one rival's attackers must make the same board safe again.
        for (Card bear : new java.util.ArrayList<Card>(rivalB.getCreaturesInPlay())) {
            rivalB.getZone(forge.game.zone.ZoneType.Battlefield).remove(bear);
        }
        AssertJUnit.assertTrue("Removing the extra attackers should restore ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void defenderCreaturesDoNotCountAsIncomingCombatPressure() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 4; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        AssertJUnit.assertTrue("Defenders without attack permission should not veto ramp",
                Phase3Planner.rampSafe(ai));
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Live ramp choice should ignore nonattacking defenders",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void arcadesAllowsDefendersToThreatenUsingToughness() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int i = 0; i < 3; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        AssertJUnit.assertTrue("Unassisted defenders should not threaten combat damage",
                Phase3Planner.rampSafe(ai));
        Card arcades = addCard("Arcades, the Strategist", rival);
        arcades.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Arcades grants defenders attack permission and toughness damage",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void survivalBlocksLethalTrampleAndMenaceInBothPolicies() {
        for (boolean phase3 : new boolean[]{false, true}) {
            verifyDragonDefense(phase3);
        }
        verifyOriginalSurvivalCases();
    }

    // Seed 50072, reverse seat order. Supply the resolved double strike
    // directly so the test does not depend on ordering attack triggers.
    private void verifyDragonDefense(boolean phase3) {
        final Game game = initMultiplayerGame(4);
        game.getRules().addAppliedVariant(forge.game.GameType.Commander);
        final Player attacker = game.getPlayers().get(0);
        final Player defender = game.getPlayers().get(2);
        for (Player p : game.getPlayers()) fillLibrary(p, 16);
        defender.setLife(34, null);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        final Card leader = addCard("Atarka, World Render", attacker);
        attacker.addCommander(leader);
        final Card wing = addCard("Verix Bladewing", attacker);
        final Card other = addCard("Dragon Whelp", attacker);
        final Card isperia = addCard("Isperia, Supreme Judge", defender);
        defender.addCommander(isperia);
        addCard("Sphinx of Enlightenment", defender);
        final long stamp = game.getNextTimestamp();
        leader.addPTBoost(6, 6, stamp, 0);
        other.addPTBoost(2, 1, stamp, 0);
        final Card[] dragons = {leader, wing, other};
        for (Card c : dragons) {
            c.setSickness(false);
            c.addChangedCardKeywords(java.util.Arrays.asList("Double strike"), null, false,
                    game.getNextTimestamp(), null);
        }
        game.getAction().checkStateEffects(true);
        final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
        game.getPhaseHandler().setCombat(combat);
        int incoming = 0;
        for (Card c : dragons) {
            AssertJUnit.assertTrue(c.hasDoubleStrike());
            incoming += c.getNetCombatDamage() * 2;
            combat.addAttacker(c, defender);
        }
        AssertJUnit.assertEquals(40, incoming);
        AssertJUnit.assertTrue(forge.game.combat.CombatUtil.validateAttackers(combat));
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker, false, 1);
        try {
            SmartAi.setPhase3Enabled(defender, phase3);
            ((forge.ai.PlayerControllerAi) defender.getController()).getAi().declareBlockersFor(defender, combat);
            AssertJUnit.assertNull(forge.game.combat.CombatUtil.validateBlocks(combat, defender));
            AssertJUnit.assertFalse("Lethal double strike went unblocked: " + phase3,
                    combat.getBlockers(leader).isEmpty() && combat.getBlockers(wing).isEmpty()
                    && combat.getBlockers(other).isEmpty());
            combat.orderBlockersForDamageAssignment();
            combat.orderAttackersForDamageAssignment();
            combat.fireTriggersForUnblockedAttackers(game);
            for (boolean first : new boolean[]{true, false}) {
                AssertJUnit.assertTrue(combat.assignCombatDamage(first));
                combat.dealAssignedDamage();
                game.getAction().checkStateEffects(true);
            }
            AssertJUnit.assertTrue("Survive both damage steps: " + phase3, defender.getLife() > 0
                    && defender.getCommanderDamage(leader) < 21);
        } finally {
            SmartAi.setPhase3Enabled(defender, false);
        }
    }

    private void verifyOriginalSurvivalCases() {
        for (boolean phase3 : new boolean[]{false, true}) {
            for (boolean menace : new boolean[]{false, true}) {
                final Game game = initMultiplayerGame(3);
                final Player attacker = game.getPlayers().get(0);
                final Player defender = game.getPlayers().get(1);
                game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
                for (Player seat : game.getPlayers()) {
                    fillLibrary(seat, 12);
                }
                final int startingLife = menace ? 3 : 5;
                defender.setLife(startingLife, null);
                final Card threat = addCard(menace ? "Boggart Brute" : "Colossal Dreadmaw", attacker);
                threat.setSickness(false);
                final Card blocker1 = addCard(menace ? "Llanowar Elves" : "Runeclaw Bear", defender);
                final Card blocker2 = menace ? addCard("Elvish Mystic", defender) : null;
                game.getAction().checkStateEffects(true);
                AssertJUnit.assertTrue(forge.game.combat.CombatUtil.canAttack(threat, defender));
                AssertJUnit.assertTrue(threat.getNetCombatDamage() >= startingLife);
                final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
                game.getPhaseHandler().setCombat(combat);
                combat.addAttacker(threat, defender);
                AssertJUnit.assertTrue(forge.game.combat.CombatUtil.validateAttackers(combat));
                game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker, false, 1);
                final forge.ai.AiController brain = ((forge.ai.PlayerControllerAi) defender.getController()).getAi();
                try {
                    SmartAi.setPhase3Enabled(defender, phase3);
                    brain.declareBlockersFor(defender, combat);
                    AssertJUnit.assertNull("Blocks must be legal in Forge", forge.game.combat.CombatUtil.validateBlocks(combat, defender));
                    AssertJUnit.assertTrue("Survival requires the available blocker in mode " + phase3,
                            combat.getBlockers(threat).contains(blocker1));
                    if (menace) {
                        AssertJUnit.assertEquals("Menace requires both mana dorks, not one illegal blocker", 2,
                                combat.getBlockers(threat).size());
                        AssertJUnit.assertTrue(combat.getBlockers(threat).contains(blocker2));
                    }
                    combat.orderBlockersForDamageAssignment();
                    combat.orderAttackersForDamageAssignment();
                    combat.fireTriggersForUnblockedAttackers(game);
                    game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DAMAGE, attacker, false, 1);
                    AssertJUnit.assertTrue(combat.assignCombatDamage(false));
                    combat.dealAssignedDamage();
                    AssertJUnit.assertTrue("The defending player must actually survive damage, mode " + phase3,
                            defender.getLife() > 0);
                    if (menace) {
                        AssertJUnit.assertEquals(startingLife, defender.getLife());
                    } else {
                        // The attacker may legally assign more than lethal to the blocker.
                        AssertJUnit.assertTrue(defender.getLife() <= startingLife);
                    }
                } finally {
                    SmartAi.clearPhase3Override(defender);
                }
            }
        }
    }

    @Test
    public void arcadesDefenderDealsToughnessCombatDamage() {
        assertDefenderCombatDamage("Arcades, the Strategist");
    }

    @Test
    public void highAlertDefenderDealsToughnessCombatDamage() {
        assertDefenderCombatDamage("High Alert");
    }

    @Test
    public void defenderPermissionAndToughnessEffectsAreIndependent() {
        final Game game = initMultiplayerGame(3);
        final Player attacker = game.getPlayers().get(0);
        final Player defender = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card wall = addCard("Wall of Omens", attacker);
        wall.setSickness(false);
        final Card doran = addCard("Doran, the Siege Tower", attacker);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(4, wall.getNetCombatDamage());
        AssertJUnit.assertFalse("Toughness damage alone is not permission to attack",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        final Card stones = addCard("Rolling Stones", attacker);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("Rolling Stones grants walls attack permission",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        attacker.getZone(forge.game.zone.ZoneType.Battlefield).remove(doran);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("Permission persists independently from toughness damage",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        AssertJUnit.assertEquals("Rolling Stones alone does not change damage assignment",
                0, wall.getNetCombatDamage());
        final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
        game.getPhaseHandler().setCombat(combat);
        combat.addAttacker(wall, defender);
        AssertJUnit.assertTrue(forge.game.combat.CombatUtil.validateAttackers(combat));
        final int lifeBefore = defender.getLife();
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker, false, 1);
        combat.fireTriggersForUnblockedAttackers(game);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DAMAGE, attacker, false, 1);
        AssertJUnit.assertFalse("Zero power means no combat damage is assigned",
                combat.assignCombatDamage(false));
        // PhaseHandler skips damage dealing when no damage was assigned.
        AssertJUnit.assertEquals(lifeBefore, defender.getLife());
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        wall.setTapped(false);
        attacker.getZone(forge.game.zone.ZoneType.Battlefield).remove(stones);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse(forge.game.combat.CombatUtil.canAttack(wall, defender));
    }

    private void assertDefenderCombatDamage(String permissionCard) {
        final Game game = initMultiplayerGame(3);
        final Player attacker = game.getPlayers().get(0);
        final Player defender = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card wall = addCard("Wall of Omens", attacker);
        wall.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Defender alone cannot attack",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        AssertJUnit.assertEquals("Wall normally assigns zero combat damage",
                0, wall.getNetCombatDamage());

        final Card permission = addCard(permissionCard, attacker);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("The continuous effect permits a defender to attack",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        AssertJUnit.assertEquals("The continuous effect uses toughness for damage",
                4, wall.getNetCombatDamage());

        final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
        game.getPhaseHandler().setCombat(combat);
        combat.addAttacker(wall, defender);
        AssertJUnit.assertTrue("The declared attack is legal under Forge constraints",
                forge.game.combat.CombatUtil.validateAttackers(combat));
        final int lifeBefore = defender.getLife();
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker, false, 1);
        combat.fireTriggersForUnblockedAttackers(game);
        AssertJUnit.assertTrue("The wall is unblocked", combat.isUnblocked(wall));
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DAMAGE, attacker, false, 1);
        AssertJUnit.assertTrue("Forge assigned regular combat damage", combat.assignCombatDamage(false));
        combat.dealAssignedDamage();
        AssertJUnit.assertEquals("Actual combat reduces defending player's life by toughness",
                lifeBefore - 4, defender.getLife());

        // Re-establish a declaration context so the result cannot be explained
        // by the ordinary restriction on attacking after declare attackers.
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
        wall.setTapped(false);
        attacker.getZone(forge.game.zone.ZoneType.Battlefield).remove(permission);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Removing permission restores defender restriction",
                forge.game.combat.CombatUtil.canAttack(wall, defender));
        AssertJUnit.assertEquals("Removing permission restores power-based damage",
                0, wall.getNetCombatDamage());
    }

    @Test
    public void multiplayerDefendersDoNotInflateOtherRivalsThreat() {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Player attacker = game.getPlayers().get(1);
        Player wallPlayer = game.getPlayers().get(2);
        for (int i = 0; i < 2; i++) {
            Card bear = addCard("Runeclaw Bear", attacker);
            bear.setSickness(false);
        }
        AssertJUnit.assertTrue("Four incoming damage is within the ramp budget",
                Phase3Planner.rampSafe(ai));
        for (int i = 0; i < 4; i++) {
            Card wall = addCard("Wall of Omens", wallPlayer);
            wall.setSickness(false);
        }
        AssertJUnit.assertTrue("A second rival's defenders must not inflate attack pressure",
                Phase3Planner.rampSafe(ai));
        Player secondAttacker = game.getPlayers().get(3);
        for (int i = 0; i < 2; i++) {
            Card bear = addCard("Runeclaw Bear", secondAttacker);
            bear.setSickness(false);
        }
        AssertJUnit.assertFalse("Additional eligible attackers must push combined damage over budget",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void arcadesDefenderThreatChangesLiveRampDecision() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 3; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Defenders without attack permission allow ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        Card arcades = addCard("Arcades, the Strategist", rival);
        arcades.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Arcades-enabled defenders should veto risky ramp",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void removingArcadesRestoresDefenderAttackRestriction() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        Card rock = addCard("Sol Ring", ai);
        addCardToZone("Colossal Dreadmaw", ai, forge.game.zone.ZoneType.Hand);
        for (int i = 0; i < 3; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        java.lang.reflect.Method ramp = SmartAi.class.getDeclaredMethod("rampsNow",
                Player.class, Card.class);
        ramp.setAccessible(true);
        SmartAi.turnOn(game, SmartAi.PHASE3);
        AssertJUnit.assertTrue("Walls alone cannot attack",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        Card arcades = addCard("Arcades, the Strategist", rival);
        arcades.setSickness(false);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Arcades makes the same walls dangerous",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        rival.getZone(forge.game.zone.ZoneType.Battlefield).remove(arcades);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("Removing Arcades must restore normal defender restrictions",
                ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
    }
    @Test
    public void highAlertEnablesDefendersToThreatenCombat() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int i = 0; i < 3; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        AssertJUnit.assertTrue("Defenders alone should not count as incoming attacks",
                Phase3Planner.rampSafe(ai));
        addCard("High Alert", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("High Alert permits defender attacks using toughness",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void removingHighAlertRestoresDefenderAttackRestriction() {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player rival = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (int i = 0; i < 3; i++) {
            Card wall = addCard("Wall of Omens", rival);
            wall.setSickness(false);
        }
        Card highAlert = addCard("High Alert", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("High Alert makes defenders a threat",
                Phase3Planner.rampSafe(ai));
        rival.getZone(forge.game.zone.ZoneType.Battlefield).remove(highAlert);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("Defenders should stop threatening when High Alert leaves",
                Phase3Planner.rampSafe(ai));
    }
    @Test
    public void highAlertOnlyEnablesItsControllersDefendersInMultiplayer() {
        Game game = initMultiplayerGame(4);
        Player ai = game.getPlayers().get(0);
        Player highAlertPlayer = game.getPlayers().get(1);
        Player otherWallPlayer = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player rival : new Player[]{highAlertPlayer, otherWallPlayer}) {
            for (int i = 0; i < 3; i++) {
                Card wall = addCard("Wall of Omens", rival);
                wall.setSickness(false);
            }
        }
        AssertJUnit.assertTrue("Neither set of walls attacks without permission",
                Phase3Planner.rampSafe(ai));
        Card alert = addCard("High Alert", highAlertPlayer);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Only the enchantment controller's walls are enabled, but still dangerous",
                Phase3Planner.rampSafe(ai));
        highAlertPlayer.getZone(forge.game.zone.ZoneType.Battlefield).remove(alert);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue("Other opponent's walls remain unable to attack",
                Phase3Planner.rampSafe(ai));
    }
    @Test(timeOut = 60000)
    public void encoreSpecificDefenderOutranksGenericAttackHint() throws Exception {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        game.AI_TIMEOUT = 20;
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 10);
        }
        addCards("Plains", 6, ai);
        final Card lieutenant = addCardToZone("Kangee's Lieutenant", ai,
                forge.game.zone.ZoneType.Graveyard);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility encore = lieutenant.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == forge.game.ability.ApiType.CopyPermanent && sa.hasParam("ForEach"))
                .findFirst().orElseThrow();
        encore.setActivatingPlayer(ai);
        AssertJUnit.assertTrue("Pay the actual Encore cost and put the ability on the stack",
                forge.ai.ComputerUtil.handlePlayingSpellAbility(ai, encore, null));
        GameSimulator.resolveStack(game, game.getPlayers().get(1));
        AssertJUnit.assertTrue("Encore exiles the original card as a cost",
                ai.getCardsIn(forge.game.zone.ZoneType.Exile).stream()
                        .anyMatch(card -> card.getId() == lieutenant.getId()));

        final java.util.Map<Card, forge.game.GameEntity> expected = new java.util.LinkedHashMap<>();
        for (Card token : ai.getCreaturesInPlay()) {
            if (!token.isToken() || !token.getName().equals("Kangee's Lieutenant")) {
                continue;
            }
            final java.util.List<forge.game.GameEntity> required =
                    forge.game.staticability.StaticAbilityMustAttack.entitiesMustAttack(token);
            AssertJUnit.assertEquals("Each real Encore token is assigned one specific opponent", 1, required.size());
            expected.put(token, required.get(0));
            // A generic AI-only attack hint must never override the real token's
            // rule-generated, specific defender. No card rule is being changed.
            token.setSVar("MustAttack", "True");
        }
        AssertJUnit.assertEquals("Three-player game creates two Encore tokens", 2, expected.size());
        AssertJUnit.assertEquals("The tokens have distinct assigned opponents", 2,
                new java.util.HashSet<>(expected.values()).size());

        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
        final forge.game.combat.Combat combat = new forge.game.combat.Combat(ai);
        game.getPhaseHandler().setCombat(combat);
        // Test the primary AI declaration, before AiController's emergency legal fallback.
        new forge.ai.AiAttackController(ai).declareAttackers(combat);
        for (java.util.Map.Entry<Card, forge.game.GameEntity> e : expected.entrySet()) {
            AssertJUnit.assertEquals("Encore token " + e.getKey() + " must attack its assigned opponent",
                    e.getValue(), combat.getDefenderByAttacker(e.getKey()));
        }
        AssertJUnit.assertTrue("Primary declaration must satisfy Forge combat constraints",
                forge.game.combat.CombatUtil.validateAttackers(combat));

        // Real Monte Carlo candidate generation must not offer an illegal pass,
        // one-token attack, or a reassignment of the opponent-specific token.
        final java.util.List<java.util.Map<?, ?>> candidates = attackCandidateMaps(ai, combat);
        AssertJUnit.assertFalse("Preserve the legal heuristic candidate", candidates.isEmpty());
        for (java.util.Map<?, ?> candidate : candidates) {
            AssertJUnit.assertEquals("All offered attack sets must preserve the two required attacks",
                    expected, candidate);
        }
        combat.clearAttackers();
        AssertJUnit.assertTrue("Do not roll out an illegal heuristic that declines both attackers",
                attackCandidateMaps(ai, combat).isEmpty());
    }

    @Test
    public void monteCarloRetainsLegalVoluntaryNoAttackOption() throws Exception {
        Game game = initMultiplayerGame(3);
        Player ai = game.getPlayers().get(0);
        Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
        Card bear = addCard("Runeclaw Bear", ai);
        bear.setSickness(false);
        game.getAction().checkStateEffects(true);
        forge.game.combat.Combat combat = new forge.game.combat.Combat(ai);
        game.getPhaseHandler().setCombat(combat);
        combat.addAttacker(bear, rival);
        AssertJUnit.assertTrue(forge.game.combat.CombatUtil.validateAttackers(combat));
        java.util.List<java.util.Map<?, ?>> candidates = attackCandidateMaps(ai, combat);
        AssertJUnit.assertTrue("Voluntary no-attack remains available without a mandatory requirement",
                candidates.stream().anyMatch(java.util.Map::isEmpty));
        AssertJUnit.assertTrue("The original legal attack is retained",
                candidates.stream().anyMatch(candidate -> rival.equals(candidate.get(bear))));
    }

    private static java.util.List<java.util.Map<?, ?>> attackCandidateMaps(Player ai,
            forge.game.combat.Combat combat) throws Exception {
        java.lang.reflect.Method build = FlatMonteCarloPicker.class.getDeclaredMethod(
                "buildAttackCandidates", Player.class, forge.game.combat.Combat.class);
        build.setAccessible(true);
        java.util.List<?> candidates = (java.util.List<?>) build.invoke(null, ai, combat);
        java.util.List<java.util.Map<?, ?>> maps = new java.util.ArrayList<>();
        for (Object candidate : candidates) {
            java.lang.reflect.Field attackers = candidate.getClass().getDeclaredField("attackers");
            attackers.setAccessible(true);
            maps.add((java.util.Map<?, ?>) attackers.get(candidate));
        }
        return maps;
    }

    @Test
    public void covetedJewelTransfersOncePerAttackAndCopiesAreIsolated() throws Exception {
        final Game game = initMultiplayerGame(3);
        final Player owner = game.getPlayers().get(0);
        final Player attacker = game.getPlayers().get(1);
        final Player third = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, attacker);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card jewel = addCard("Coveted Jewel", owner);
        jewel.setTapped(true);
        addCards("Runeclaw Bear", 2, attacker).forEach(card -> card.setSickness(false));
        addCard("Runeclaw Bear", third).setSickness(false);
        game.getAction().checkStateEffects(true);
        final int id = jewel.getId();
        final int ownerId = owner.getId();
        final int attackerId = attacker.getId();
        final int thirdId = third.getId();

        assertJewelPlacement(game, id, ownerId, ownerId, true);
        final Game simulation = new GameCopier(game).makeCopy();
        assertJewelPlacement(simulation, id, ownerId, ownerId, true);
        attackJewelControllerUnblocked(simulation, attackerId, ownerId, 2);
        assertJewelPlacement(simulation, id, ownerId, attackerId, false);
        // A rollout can transfer the Jewel but must not affect the live game's
        // controller, tapped state, hand count, or zone membership.
        assertJewelPlacement(game, id, ownerId, ownerId, true);
        AssertJUnit.assertEquals("The simulated three-card draw must not leak to the live game",
                0, attacker.getCardsIn(forge.game.zone.ZoneType.Hand).size());

        attackJewelControllerUnblocked(game, attackerId, ownerId, 2);
        assertJewelPlacement(game, id, ownerId, attackerId, false);
        // Copy a permanent already controlled by a non-owner. Ownership and
        // controller battlefield placement must survive the copy.
        final Game transferred = new GameCopier(game).makeCopy();
        assertJewelPlacement(transferred, id, ownerId, attackerId, false);
        transferred.findById(id).setTapped(true);
        attackJewelControllerUnblocked(transferred, thirdId, attackerId, 1);
        assertJewelPlacement(transferred, id, ownerId, thirdId, false);
        assertJewelPlacement(game, id, ownerId, attackerId, false);
        AssertJUnit.assertEquals("The second simulated transfer cannot draw in the live game",
                0, third.getCardsIn(forge.game.zone.ZoneType.Hand).size());
    }

    private static void attackJewelControllerUnblocked(Game game, int attackerId, int defenderId,
            int attackerCount) {
        final Player attacker = game.getPlayer(attackerId);
        final Player defender = game.getPlayer(defenderId);
        final int cardsBefore = attacker.getCardsIn(forge.game.zone.ZoneType.Hand).size();
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, attacker);
        final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
        game.getPhaseHandler().setCombat(combat);
        for (Card creature : attacker.getCreaturesInPlay()) {
            combat.addAttacker(creature, defender);
        }
        AssertJUnit.assertEquals(attackerCount, combat.getAttackers().size());
        game.getAction().checkStateEffects(true);
        // Use the actual rules engine's unblocked-attacker trigger aggregation.
        combat.fireTriggersForUnblockedAttackers(game);
        GameSimulator.resolveStack(game, defender);
        AssertJUnit.assertEquals("One or more unblocked attackers yield exactly three cards, once",
                cardsBefore + 3, attacker.getCardsIn(forge.game.zone.ZoneType.Hand).size());
        // Repeated state checks may not draw again or duplicate the permanent.
        for (int i = 0; i < 3; i++) {
            game.getAction().checkStateEffects(true);
        }
        AssertJUnit.assertEquals(cardsBefore + 3,
                attacker.getCardsIn(forge.game.zone.ZoneType.Hand).size());
    }

    private static void assertJewelPlacement(Game game, int id, int ownerId, int controllerId,
            boolean tapped) {
        final Card jewel = game.findById(id);
        AssertJUnit.assertNotNull(jewel);
        AssertJUnit.assertEquals("Ownership never changes", ownerId, jewel.getOwner().getId());
        AssertJUnit.assertEquals("Controller", controllerId, jewel.getController().getId());
        AssertJUnit.assertEquals("Tapped state", tapped, jewel.isTapped());
        AssertJUnit.assertTrue(jewel.isInZone(forge.game.zone.ZoneType.Battlefield));
        int occurrences = 0;
        for (Player seat : game.getPlayers()) {
            final long here = seat.getCardsIn(forge.game.zone.ZoneType.Battlefield).stream()
                    .filter(card -> card.getId() == id).count();
            AssertJUnit.assertEquals("Only the current controller's battlefield contains the Jewel",
                    seat.getId() == controllerId ? 1L : 0L, here);
            occurrences += (int) here;
        }
        AssertJUnit.assertEquals("Exactly one physical Jewel", 1, occurrences);
    }


    @Test
    public void ghostlyPrisonAttackTaxPaidOnlyWhenAffordable() {
        verifyActualAttackTaxPayment("Ghostly Prison");
    }

    @Test
    public void propagandaAttackTaxPaidOnlyWhenAffordable() {
        verifyActualAttackTaxPayment("Propaganda");
    }

    @Test
    public void windbornMuseAttackTaxPaidOnlyWhenAffordable() {
        verifyActualAttackTaxPayment("Windborn Muse");
    }

    @Test
    public void collectiveRestraintDomainAttackTaxPaidOnlyWhenAffordable() {
        verifyActualAttackTaxPayment("Collective Restraint");
    }

    private void verifyActualAttackTaxPayment(String taxCard) {
        for (boolean phase3 : new boolean[]{false, true}) {
            final Game game = initAndCreateGame();
            final Player ai = game.getPlayers().get(1);
            final Player rival = game.getPlayers().get(0);
            SmartAi.setPhase3Enabled(ai, phase3);
            fillLibrary(ai, 12);
            fillLibrary(rival, 12);
            addCard(taxCard, rival);
            // Two basic land types on the defender make Collective Restraint cost two.
            addCard("Plains", rival);
            addCard("Island", rival);
            final Card first = addCard("Runeclaw Bear", ai);
            final Card second = addCard("Runeclaw Bear", ai);
            first.setSickness(false);
            second.setSickness(false);
            final Card manaOne = addCard("Forest", ai);
            final Card manaTwo = addCard("Forest", ai);
            game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
            game.getAction().checkStateEffects(true);
            final forge.game.combat.Combat combat = new forge.game.combat.Combat(ai);
            game.getPhaseHandler().setCombat(combat);
            combat.addAttacker(first, rival);
            combat.addAttacker(second, rival);
            final forge.game.cost.Cost cost = forge.game.combat.CombatUtil.getAttackCost(game, first, rival);
            AssertJUnit.assertNotNull(taxCard + " must impose an actual attack tax", cost);
            AssertJUnit.assertEquals(taxCard + " must charge two mana", 2, cost.getCostMana().getMana().getCMC());
            AssertJUnit.assertTrue(taxCard + " AI must be able to pay for the first attacker",
                    forge.game.combat.CombatUtil.checkPropagandaEffects(game, first, combat, java.util.List.of()));
            AssertJUnit.assertTrue("Real payment must tap the first mana source", manaOne.isTapped());
            AssertJUnit.assertTrue("Real payment must tap the second mana source", manaTwo.isTapped());
            AssertJUnit.assertFalse(taxCard + " AI cannot pay the second tax using the exhausted lands",
                    forge.game.combat.CombatUtil.checkPropagandaEffects(game, second, combat, java.util.List.of()));
        }
    }

    @Test
    public void liveLkiTargetMapsToExactCopiedPermanent() {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        addCards("Swamp", 2, ai);
        final Card bear = addCard("Runeclaw Bear", rival);
        final Card removal = addCardToZone("Doom Blade", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        final Card lki = forge.game.card.CardCopyService.getLKICopy(bear);
        AssertJUnit.assertNotSame(bear, lki);
        AssertJUnit.assertTrue(bear.equalsWithGameTimestamp(lki));
        lki.setLastKnownZone(bear.getZone());
        lki.setZone(null);
        spell.resetTargets();
        spell.getTargets().add(lki);
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue("A current LKI target resolves to the exact copied permanent",
                rollout.applySpellAbility(spell));
        AssertJUnit.assertTrue(rollout.getSimulatedGameState().findById(bear.getId())
                .isInZone(forge.game.zone.ZoneType.Graveyard));
        AssertJUnit.assertTrue(bear.isInPlay());
        AssertJUnit.assertTrue(removal.isInZone(forge.game.zone.ZoneType.Hand));
    }

    @Test
    public void staleTargetRejectedBeforeRolloutPayment() {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card swampOne = addCard("Swamp", ai);
        final Card swampTwo = addCard("Swamp", ai);
        final Card bear = addCard("Runeclaw Bear", rival);
        final Card removal = addCardToZone("Doom Blade", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        final Card lki = forge.game.card.CardCopyService.getLKICopy(bear);
        spell.resetTargets();
        spell.getTargets().add(lki);
        game.getAction().moveToGraveyard(bear, null);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertFalse("Zone change creates a distinct rules object",
                game.findById(bear.getId()).equalsWithGameTimestamp(lki));
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertFalse("Stale target must not cast or spend mana", rollout.applySpellAbility(spell));
        final Game copy = rollout.getSimulatedGameState();
        AssertJUnit.assertFalse(copy.findById(swampOne.getId()).isTapped());
        AssertJUnit.assertFalse(copy.findById(swampTwo.getId()).isTapped());
        AssertJUnit.assertTrue(copy.findById(removal.getId()).isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertTrue(copy.getStack().isEmpty());
    }

    @Test
    public void copiedPendingSpellHasCastMetadataDuringPlayerElimination() {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        addCard("Island", ai);
        final Card opt = addCardToZone("Opt", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = opt.getAllPossibleAbilities(ai, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertTrue(rollout.applySpellAbility(spell, false));
        final Game first = rollout.getSimulatedGameState();
        final Game copy = new GameCopier(first).withStack(true).makeCopy();
        final forge.game.spellability.SpellAbility stacked = copy.getStack().peekAbility();
        AssertJUnit.assertNotNull(stacked);
        AssertJUnit.assertNotNull("Copied spell retains its own cast ability", stacked.getHostCard().getCastSA());
        AssertJUnit.assertNotNull("Cast ability ID identifies the copied stack instance",
                copy.getStack().getInstanceMatchingSpellAbilityID(stacked.getHostCard().getCastSA()));
        AssertJUnit.assertNull("Absent cast ID has no matching stack instance",
                copy.getStack().getInstanceMatchingSpellAbilityID(null));
        copy.onPlayerLost(copy.getPlayers().get(2));
        AssertJUnit.assertNotNull("Another player's pending spell survives elimination", copy.getStack().peekAbility());
        AssertJUnit.assertEquals(3, first.getPlayers().size());
    }

    @Test
    public void phasedOutCurrentTargetRejectedBeforeRolloutPayment() {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card swampOne = addCard("Swamp", ai);
        final Card swampTwo = addCard("Swamp", ai);
        final Card bear = addCard("Runeclaw Bear", rival);
        final Card removal = addCardToZone("Doom Blade", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        AssertJUnit.assertTrue(spell.canTarget(bear));
        spell.resetTargets();
        spell.getTargets().add(bear);
        final long timestamp = bear.getGameTimestamp();
        bear.phase(false);
        AssertJUnit.assertTrue(bear.isPhasedOut());
        AssertJUnit.assertEquals(timestamp, bear.getGameTimestamp());
        AssertJUnit.assertNotNull("Phased-out object still exists by ID", game.findById(bear.getId()));
        AssertJUnit.assertFalse("Phased-out object cannot be targeted", bear.canBeTargetedBy(spell));
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertFalse("The previously selected target is no longer legal",
                rollout.applySpellAbility(spell));
        final Game copy = rollout.getSimulatedGameState();
        AssertJUnit.assertFalse(copy.findById(swampOne.getId()).isTapped());
        AssertJUnit.assertFalse(copy.findById(swampTwo.getId()).isTapped());
        AssertJUnit.assertTrue(copy.findById(removal.getId()).isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertTrue(copy.getStack().isEmpty());
    }

    @Test
    public void wrongZoneTargetRejectedBeforeRolloutPayment() {
        final Game game = initMultiplayerGame(3);
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        final Card swampOne = addCard("Swamp", ai);
        final Card swampTwo = addCard("Swamp", ai);
        final Card bear = addCardToZone("Runeclaw Bear", rival, forge.game.zone.ZoneType.Hand);
        final Card removal = addCardToZone("Doom Blade", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = removal.getAllPossibleAbilities(ai, true).stream()
                .filter(sa -> sa.isSpell() && sa.getApi() == forge.game.ability.ApiType.Destroy)
                .findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        AssertJUnit.assertFalse(spell.canTarget(bear));
        spell.resetTargets();
        spell.getTargets().add(bear);
        final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertFalse("Matching ID is not sufficient for a legal target",
                rollout.applySpellAbility(spell));
        final Game copy = rollout.getSimulatedGameState();
        AssertJUnit.assertFalse(copy.findById(swampOne.getId()).isTapped());
        AssertJUnit.assertFalse(copy.findById(swampTwo.getId()).isTapped());
        AssertJUnit.assertTrue(copy.findById(removal.getId()).isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertTrue(copy.getStack().isEmpty());
    }

    @Test
    public void freeCastWithoutPermissionRemainsCounterableInRollout() {
        for (String name : java.util.List.of("Breath of Malfegor", "Unlicensed Disintegration", "Scythe Specter")) {
            final Game game = initMultiplayerGame(3);
            final Player caster = game.getPlayers().get(0);
            final Player responder = game.getPlayers().get(1);
            final Player other = game.getPlayers().get(2);
            game.getPhaseHandler().devModeSet(PhaseType.MAIN1, caster);
            for (Player seat : game.getPlayers()) {
                fillLibrary(seat, 12);
            }
            addCards("Island", 2, responder);
            final Card victim = addCard("Runeclaw Bear", other);
            final Card freeCard = addCardToZone(name, caster, forge.game.zone.ZoneType.Hand);
            final Card counter = addCardToZone("Counterspell", responder, forge.game.zone.ZoneType.Hand);
            game.getAction().checkStateEffects(true);
            final forge.game.spellability.SpellAbility printed = freeCard.getAllSpellAbilities().stream()
                    .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
            final forge.game.spellability.SpellAbility free = printed.copyWithNoManaCost(caster);
            AssertJUnit.assertNotNull(free);
            free.setActivatingPlayer(caster);
            free.setCastFromPlayEffect(true);
            if (free.usesTargeting()) {
                AssertJUnit.assertTrue(free.canTarget(victim));
                free.getTargets().add(victim);
            }
            AssertJUnit.assertTrue("Actual free cast without mana sources: " + name,
                    forge.ai.ComputerUtil.handlePlayingSpellAbility(caster, free, null));
            final forge.game.spellability.SpellAbility pending = game.getStack().peekAbility();
            AssertJUnit.assertNotNull(pending);
            AssertJUnit.assertEquals(freeCard.getId(), pending.getHostCard().getId());
            AssertJUnit.assertTrue(pending.hasParam("WithoutManaCost"));
            AssertJUnit.assertNull("No MayPlay permission on this free cast", pending.getMayPlayOption());

            final forge.game.spellability.SpellAbility response = counter.getAllPossibleAbilities(responder, true)
                    .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
            response.setActivatingPlayer(responder);
            AssertJUnit.assertTrue(response.canTarget(pending));
            response.getTargets().add(pending);
            final GameSimulator rollout = GameSimulator.forRollout(game, responder, true);
            final Game copy = rollout.getSimulatedGameState();
            final forge.game.spellability.SpellAbility copied = copy.getStack().peekAbility();
            AssertJUnit.assertNotNull("Free stack spell is preserved: " + name, copied);
            AssertJUnit.assertNotSame(pending, copied);
            AssertJUnit.assertSame(copy, copied.getHostCard().getGame());
            AssertJUnit.assertSame(copy.getPlayer(caster.getId()), copied.getActivatingPlayer());
            AssertJUnit.assertEquals(pending.getDescription(), copied.getDescription());
            AssertJUnit.assertTrue(copied.hasParam("WithoutManaCost"));
            AssertJUnit.assertTrue(copied.isCastFromPlayEffect());
            AssertJUnit.assertNull(copied.getMayPlayOption());
            AssertJUnit.assertSame(copied, rollout.getGameCopier().find(pending));
            if (pending.usesTargeting()) {
                AssertJUnit.assertTrue(copied.getTargets().contains(copy.findById(victim.getId())));
            }
            AssertJUnit.assertTrue("Counterspell pays and resolves: " + name, rollout.applySpellAbility(response));
            AssertJUnit.assertTrue(copy.findById(freeCard.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertTrue(copy.findById(counter.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertTrue(copy.findById(victim.getId()).isInZone(forge.game.zone.ZoneType.Battlefield));
            AssertJUnit.assertTrue(copy.getStack().isEmpty());
            AssertJUnit.assertSame(pending, game.getStack().peekAbility());
            AssertJUnit.assertTrue(counter.isInZone(forge.game.zone.ZoneType.Hand));
        }
    }

    @Test
    public void permissionCastZombieSpellRemainsCounterableInRollout() {
        final Game game = initMultiplayerGame(3);
        final Player caster = game.getPlayers().get(0);
        final Player responder = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, caster);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        addCard("Gisa and Geralf", caster);
        addCards("Swamp", 3, caster);
        addCards("Island", 2, responder);
        final Card zombie = addCardToZone("Loyal Subordinate", caster, forge.game.zone.ZoneType.Graveyard);
        final Card counter = addCardToZone("Counterspell", responder, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility permitted = zombie.getAllPossibleAbilities(caster, true)
                .stream().filter(sa -> sa.isSpell() && sa.getMayPlayOption() != null
                        && sa.getDescription().contains("by Gisa and Geralf"))
                .findFirst().orElseThrow();
        permitted.setActivatingPlayer(caster);
        AssertJUnit.assertTrue("Cast the real Zombie using Gisa and Geralf's graveyard permission",
                forge.ai.ComputerUtil.handlePlayingSpellAbility(caster, permitted, null));
        final forge.game.spellability.SpellAbility pending = game.getStack().peekAbility();
        AssertJUnit.assertNotNull(pending);
        AssertJUnit.assertEquals(zombie.getId(), pending.getHostCard().getId());
        AssertJUnit.assertTrue(pending.getDescription().contains("by Gisa and Geralf"));
        AssertJUnit.assertNotNull(pending.getMayPlayOption());
        final forge.game.spellability.SpellAbility response = counter.getAllPossibleAbilities(responder, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        response.setActivatingPlayer(responder);
        AssertJUnit.assertTrue(response.canTarget(pending));
        response.resetTargets();
        response.getTargets().add(pending);

        final GameSimulator rollout = GameSimulator.forRollout(game, responder, true);
        final Game copy = rollout.getSimulatedGameState();
        final forge.game.spellability.SpellAbility copied = copy.getStack().peekAbility();
        AssertJUnit.assertNotNull("The permitted cast must not vanish in the stack snapshot", copied);
        AssertJUnit.assertNotSame(pending, copied);
        AssertJUnit.assertEquals(pending.getDescription(), copied.getDescription());
        AssertJUnit.assertEquals(zombie.getId(), copied.getHostCard().getId());
        AssertJUnit.assertSame(copy, copied.getHostCard().getGame());
        AssertJUnit.assertSame(copy.getPlayer(caster.getId()), copied.getActivatingPlayer());
        AssertJUnit.assertNull("Do not retain the original game's permission object", copied.getMayPlayOption());
        AssertJUnit.assertSame(copy.getPlayer(caster.getId()).getZone(forge.game.zone.ZoneType.Graveyard),
                copied.getHostCard().getCastFrom());
        AssertJUnit.assertSame(copied, rollout.getGameCopier().find(pending));

        AssertJUnit.assertTrue("Counterspell pays and resolves in the actual rollout", rollout.applySpellAbility(response));
        AssertJUnit.assertTrue(copy.findById(zombie.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
        AssertJUnit.assertTrue(copy.findById(counter.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
        AssertJUnit.assertTrue(copy.getStack().isEmpty());
        AssertJUnit.assertSame("Original pending cast is unaffected", pending, game.getStack().peekAbility());
        AssertJUnit.assertTrue(counter.isInZone(forge.game.zone.ZoneType.Hand));
    }

    @Test
    public void phase3CounterPrioritizesLegalLethalSpellBelowHarmlessTop() throws Exception {
        final Game game = initMultiplayerGame(3);
        final Player caster = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        final Player other = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, caster);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        ai.setLife(3, null);
        addCard("Mountain", caster);
        addCards("Island", 2, ai);
        addCard("Island", other);
        final Card bolt = addCardToZone("Lightning Bolt", caster, forge.game.zone.ZoneType.Hand);
        final Card opt = addCardToZone("Opt", other, forge.game.zone.ZoneType.Hand);
        final Card counter = addCardToZone("Counterspell", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility threat = bolt.getAllPossibleAbilities(caster, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        threat.setActivatingPlayer(caster);
        AssertJUnit.assertTrue(threat.canTarget(ai));
        threat.getTargets().add(ai);
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(caster, threat, null));
        final forge.game.spellability.SpellAbility pendingBolt = game.getStack().peekAbility();

        final forge.game.spellability.SpellAbility harmless = opt.getAllPossibleAbilities(other, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        harmless.setActivatingPlayer(other);
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(other, harmless, null));
        AssertJUnit.assertEquals(opt.getId(), game.getStack().peekAbility().getHostCard().getId());
        final forge.game.spellability.SpellAbility defense = counter.getAllPossibleAbilities(ai, true).stream()
                .filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        defense.setActivatingPlayer(ai);
        final forge.ai.ability.CounterAi policy = new forge.ai.ability.CounterAi();
        final java.lang.reflect.Method choose = forge.ai.ability.CounterAi.class.getDeclaredMethod(
                "checkApiLogic", Player.class, forge.game.spellability.SpellAbility.class);
        choose.setAccessible(true);

        try {
            SmartAi.setPhase3Enabled(ai, false);
            choose.invoke(policy, ai, defense);
            AssertJUnit.assertFalse("Phase 2 retains its top-of-stack selection",
                    defense.getTargets().contains(pendingBolt));
            SmartAi.setPhase3Enabled(ai, true);
            ai.setLife(4, null);
            choose.invoke(policy, ai, defense);
            AssertJUnit.assertFalse("Nonlethal damage is not a forced emergency target",
                    defense.getTargets().contains(pendingBolt));
            ai.setLife(3, null);
            final forge.ai.AiAbilityDecision decision = (forge.ai.AiAbilityDecision) choose.invoke(policy, ai, defense);
            AssertJUnit.assertTrue("Phase 3 elects to counter the lethal spell", decision.willingToPlay());
            AssertJUnit.assertTrue("The legal lower spell, not Opt, must be chosen",
                    defense.getTargets().contains(pendingBolt));

            final GameSimulator rollout = GameSimulator.forRollout(game, ai, true);
            AssertJUnit.assertTrue("Pay for and resolve the actual chosen Counterspell", rollout.applySpellAbility(defense));
            final Game copy = rollout.getSimulatedGameState();
            AssertJUnit.assertEquals("The AI survives at its original life", 3, copy.getPlayer(ai.getId()).getLife());
            AssertJUnit.assertTrue(copy.findById(bolt.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertTrue(copy.findById(opt.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertTrue(copy.getStack().isEmpty());
            AssertJUnit.assertEquals(2, game.getStack().size());
            AssertJUnit.assertTrue(counter.isInZone(forge.game.zone.ZoneType.Hand));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }


    @Test
    public void phase3HardCounterStopsNewSameSeatWinningComboBelowHarmlessTop() throws Exception {
        final Game game = initMultiplayerGame(3);
        final Player caster = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        final Player other = game.getPlayers().get(2);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, caster);
        for (Player seat : game.getPlayers()) {
            fillLibrary(seat, 12);
        }
        ai.setLife(20, null);
        addCards("Swamp", 5, caster);
        // Grant actual flash permission: the normal enchantment must legally
        // be cast in response to the lower Bolt, not bypass sorcery timing.
        addCard("Vedalken Orrery", caster);
        addCards("Island", 2, ai);
        addCard("Island", other);
        addCard("Mountain", other);
        addCard("Exquisite Blood", other);
        addCardToZone("Exquisite Blood", caster, forge.game.zone.ZoneType.Hand);
        final Card bolt = addCardToZone("Lightning Bolt", other, forge.game.zone.ZoneType.Hand);
        final Card bond = addCardToZone("Sanguine Bond", caster, forge.game.zone.ZoneType.Hand);
        final Card opt = addCardToZone("Opt", other, forge.game.zone.ZoneType.Hand);
        final Card counter = addCardToZone("Counterspell", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final forge.game.spellability.SpellAbility burn = bolt.getAllPossibleAbilities(other, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        burn.setActivatingPlayer(other);
        AssertJUnit.assertTrue(burn.canTarget(ai));
        burn.getTargets().add(ai);
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(other, burn, null));
        final forge.game.spellability.SpellAbility pendingBolt = game.getStack().peekAbility();

        final forge.game.spellability.SpellAbility completion = bond.getAllPossibleAbilities(caster, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        completion.setActivatingPlayer(caster);
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(caster, completion, null));
        final forge.game.spellability.SpellAbility pendingBond = game.getStack().peekAbility();
        AssertJUnit.assertEquals(bond.getId(), pendingBond.getHostCard().getId());

        final forge.game.spellability.SpellAbility harmless = opt.getAllPossibleAbilities(other, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        harmless.setActivatingPlayer(other);
        AssertJUnit.assertTrue(forge.ai.ComputerUtil.handlePlayingSpellAbility(other, harmless, null));
        AssertJUnit.assertEquals(opt.getId(), game.getStack().peekAbility().getHostCard().getId());

        final forge.game.spellability.SpellAbility defense = counter.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        defense.setActivatingPlayer(ai);
        final forge.ai.ability.CounterAi policy = new forge.ai.ability.CounterAi();
        final java.lang.reflect.Method choose = forge.ai.ability.CounterAi.class.getDeclaredMethod(
                "checkApiLogic", Player.class, forge.game.spellability.SpellAbility.class);
        choose.setAccessible(true);
        try {
            SmartAi.setPhase3Enabled(ai, true);
            AssertJUnit.assertFalse("Neither split opponent pieces nor a hidden hand card complete a public combo",
                    Phase3Planner.wouldCompleteVisibleWinningCombo(ai, pendingBond));
            choose.invoke(policy, ai, defense);
            AssertJUnit.assertFalse("Do not override for split/hidden pieces", defense.getTargets().contains(pendingBond));

            addCard("Exquisite Blood", caster);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertTrue("Only now is the winning pair publicly one spell from completion",
                    Phase3Planner.wouldCompleteVisibleWinningCombo(ai, pendingBond));
            final Card already = addCard("Sanguine Bond", caster);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertFalse("A redundant copy does not newly complete an already visible pair",
                    Phase3Planner.wouldCompleteVisibleWinningCombo(ai, pendingBond));
            caster.getZone(forge.game.zone.ZoneType.Battlefield).remove(already);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertTrue(Phase3Planner.wouldCompleteVisibleWinningCombo(ai, pendingBond));

            SmartAi.setPhase3Enabled(ai, false);
            choose.invoke(policy, ai, defense);
            AssertJUnit.assertFalse("Phase 2 retains the original top-of-stack preference",
                    defense.getTargets().contains(pendingBond));
            SmartAi.setPhase3Enabled(ai, true);
            final forge.ai.AiAbilityDecision decision = (forge.ai.AiAbilityDecision) choose.invoke(policy, ai, defense);
            AssertJUnit.assertTrue("Phase 3 will pay to counter a newly completing public WIN entry",
                    decision.willingToPlay());
            AssertJUnit.assertTrue("Choose the actual opposing combo spell, not Opt or nonlethal Bolt",
                    defense.getTargets().contains(pendingBond));
            AssertJUnit.assertTrue(defense.canTargetSpellAbility(pendingBond));

            final GameSimulator rollout = GameSimulator.forRollout(game, ai, true);
            AssertJUnit.assertTrue("Pay for and resolve the actual chosen Counterspell",
                    rollout.applySpellAbility(defense));
            final Game copy = rollout.getSimulatedGameState();
            AssertJUnit.assertTrue(copy.findById(bond.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertEquals(0.0, Phase3Planner.visibleSeatComboUrgency(
                    rollout.getSimulatedAiPlayer(), copy.getPlayer(caster.getId())), 0.0);
            AssertJUnit.assertEquals("Nonlethal lower Bolt still resolves normally", 17,
                    copy.getPlayer(ai.getId()).getLife());
            AssertJUnit.assertEquals("Original stack remains intact", 3, game.getStack().size());
            AssertJUnit.assertTrue(counter.isInZone(forge.game.zone.ZoneType.Hand));

            final Card dispel = addCardToZone("Dispel", ai, forge.game.zone.ZoneType.Hand);
            final forge.game.spellability.SpellAbility restricted = dispel.getAllPossibleAbilities(ai, true)
                    .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
            restricted.setActivatingPlayer(ai);
            AssertJUnit.assertFalse("Instant-only counter cannot target the enchantment",
                    restricted.canTargetSpellAbility(pendingBond));
            choose.invoke(policy, ai, restricted);
            AssertJUnit.assertFalse("Never invent an illegal combo counter target",
                    restricted.getTargets().contains(pendingBond));

            // Bolt lies below the combo spell. Even after seeing the combo
            // candidate first, the hard counter must prioritize immediate death.
            ai.setLife(3, null);
            final forge.ai.AiAbilityDecision lethalDecision =
                    (forge.ai.AiAbilityDecision) choose.invoke(policy, ai, defense);
            AssertJUnit.assertTrue(lethalDecision.willingToPlay());
            AssertJUnit.assertTrue("Immediate lethal outranks public catalog completion",
                    defense.getTargets().contains(pendingBolt));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test
    public void enterTheGodEternalsRequiresBothCreatureAndPlayerTargets() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player opponent = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        fillLibrary(ai, 12);
        fillLibrary(opponent, 12);
        final Card first = addCard("Island", ai);
        addCards("Island", 3, ai);
        addCard("Swamp", ai);
        final Card atarka = addCard("Atarka, World Render", opponent);
        final Card card = addCardToZone("Enter the God-Eternals", ai, forge.game.zone.ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final forge.game.spellability.SpellAbility spell = card.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        AssertJUnit.assertTrue("Creature target must be legal", spell.canTarget(atarka));
        // The first sub-ability gains life; the targeted mill is deeper.
        forge.game.spellability.SpellAbility mill = spell.getSubAbility();
        while (mill != null && mill.getApi() != forge.game.ability.ApiType.Mill) {
            mill = mill.getSubAbility();
        }
        AssertJUnit.assertNotNull("The mill effect requires its own target player", mill);
        AssertJUnit.assertTrue(mill.usesTargeting());
        AssertJUnit.assertTrue("Player target must be legal", mill.canTarget(opponent));
        spell.resetTargets();
        mill.resetTargets();
        spell.getTargets().add(atarka);
        AssertJUnit.assertFalse("Creature-only selection is incomplete", mill.isTargetNumberValid());
        AssertJUnit.assertFalse(game.getStack().hasLegalTargeting(spell));
        final GameSimulator incomplete = GameSimulator.forRollout(game, ai, false);
        AssertJUnit.assertFalse("Do not pay or stack a partially targeted spell", incomplete.applySpellAbility(spell));
        final Game rejected = incomplete.getSimulatedGameState();
        AssertJUnit.assertTrue(rejected.getStack().isEmpty());
        AssertJUnit.assertTrue(rejected.findById(card.getId()).isInZone(forge.game.zone.ZoneType.Hand));
        AssertJUnit.assertFalse(rejected.findById(first.getId()).isTapped());

        // Real AI selection, not manually supplying the missing mill target.
        spell.resetTargets();
        mill.resetTargets();
        final forge.ai.AiController brain = ((forge.ai.PlayerControllerAi) ai.getController()).getAi();
        SmartAi.setPhase3Enabled(ai, true);
        try {
            AssertJUnit.assertEquals("AI must approve the useful removal and complete both target groups",
                    forge.ai.AiPlayDecision.WillPlay, brain.canPlaySa(spell));
            AssertJUnit.assertTrue(spell.getTargets().contains(atarka));
            AssertJUnit.assertTrue(mill.getTargets().contains(opponent));
            AssertJUnit.assertTrue(game.getStack().hasLegalTargeting(spell));
            final GameSimulator complete = GameSimulator.forRollout(game, ai, false);
            AssertJUnit.assertTrue("Pay for and resolve both targeted effects", complete.applySpellAbility(spell));
            final Game copied = complete.getSimulatedGameState();
            AssertJUnit.assertTrue(copied.findById(atarka.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertEquals(8, copied.getPlayer(opponent.getId()).getCardsIn(forge.game.zone.ZoneType.Library).size());
            AssertJUnit.assertTrue(copied.findById(card.getId()).isInZone(forge.game.zone.ZoneType.Graveyard));
            AssertJUnit.assertTrue(atarka.isInPlay());
            AssertJUnit.assertEquals(12, opponent.getCardsIn(forge.game.zone.ZoneType.Library).size());
            AssertJUnit.assertFalse(first.isTapped());

            // No legal player target: neither player may be targeted through shroud.
            addCard("Ivory Mask", ai);
            addCard("Ivory Mask", opponent);
            game.getAction().checkStateEffects(true);
            spell.resetTargets();
            mill.resetTargets();
            AssertJUnit.assertFalse(mill.canTarget(ai));
            AssertJUnit.assertFalse(mill.canTarget(opponent));
            AssertJUnit.assertFalse("The AI cannot approve this spell without a legal player target",
                    brain.canPlaySa(spell) == forge.ai.AiPlayDecision.WillPlay);
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }


    @Test
    public void landlessVintageBaubleReceivesNormalHeuristicDevelopment() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
        fillLibrary(ai, 12);
        fillLibrary(opponent, 12);
        // Exact seven-card Red Prison hand recorded in failed historical run 51742383075.
        final Card bauble = addCardToZone("Urza's Bauble", ai, forge.game.zone.ZoneType.Hand);
        for (String name : java.util.List.of("Unholy Heat", "Sunset Saboteur", "Price of Progress",
                "Orcish Bowmasters", "Unearth", "Moonshadow")) {
            addCardToZone(name, ai, forge.game.zone.ZoneType.Hand);
        }
        game.AI_FLAT_MONTE_CARLO = true;
        game.AI_TIMEOUT = 10;
        game.getAction().checkStateEffects(true);
        final forge.ai.AiController brain = ((forge.ai.PlayerControllerAi) ai.getController()).getAi();
        brain.setUseSimulation(null);
        final forge.game.spellability.SpellAbility free = bauble.getAllPossibleAbilities(ai, true)
                .stream().filter(forge.game.spellability.SpellAbility::isSpell).findFirst().orElseThrow();
        free.setActivatingPlayer(ai);
        AssertJUnit.assertTrue("Exercise the actual Flat Monte Carlo decision path", brain.flatMonteCarloActive());
        try {
            SmartAi.setPhase3Enabled(ai, false);
            AssertJUnit.assertTrue("Phase 2 keeps its discovery-only policy", brain.isFlatMcOnlyPlay(free));
            SmartAi.setPhase3Enabled(ai, true);
            AssertJUnit.assertFalse("Phase 3 can approve obvious zero-mana development without discovery",
                    brain.isFlatMcOnlyPlay(free));
            final java.util.List<forge.game.spellability.SpellAbility> choice = brain.chooseSpellAbilityToPlay();
            AssertJUnit.assertNotNull("Do not pass a landless turn with the legal free artifact", choice);
            AssertJUnit.assertFalse(choice.isEmpty());
            AssertJUnit.assertEquals(bauble.getId(), choice.get(0).getHostCard().getId());
            final GameSimulator rollout = GameSimulator.forRollout(game, ai, false);
            AssertJUnit.assertTrue("Actually play the chosen free spell", rollout.applySpellAbility(choice.get(0)));
            AssertJUnit.assertTrue(rollout.getSimulatedGameState().findById(bauble.getId()).isInPlay());
            AssertJUnit.assertTrue(bauble.isInZone(forge.game.zone.ZoneType.Hand));

            // A real tax must still prevent the zero-mana player from casting.
            addCard("Sphere of Resistance", opponent);
            game.getAction().checkStateEffects(true);
            AssertJUnit.assertFalse(forge.ai.ComputerUtilMana.canPayManaCost(free, ai, 0, false));
            final java.util.List<forge.game.spellability.SpellAbility> taxed = brain.chooseSpellAbilityToPlay();
            AssertJUnit.assertTrue("No free cast through an unaffordable tax",
                    taxed == null || taxed.stream().noneMatch(sa -> sa.getHostCard().getId() == bauble.getId()));
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

}
