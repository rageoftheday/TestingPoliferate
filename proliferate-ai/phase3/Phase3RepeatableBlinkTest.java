package forge.ai.simulation;

import forge.ai.AiPlayDecision;
import forge.ai.ComputerUtil;
import forge.ai.PlayerControllerAi;
import forge.ai.SmartAi;
import forge.ai.SmartBlink;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Actual repeated-blink trigger and activated ability decisions, not just the scoring helper. */
public class Phase3RepeatableBlinkTest extends SimulationTest {
    private void enterEndStep(Game game, Player rival) {
        AssertJUnit.assertTrue(game.getPhaseHandler().devAdvanceToPhase(
                PhaseType.END_OF_TURN, () -> GameSimulator.resolveStack(game, rival)));
        game.getStack().addAllTriggeredAbilitiesToStack();
    }

    @Test(timeOut = 60000)
    public void closetChoosesUsefulEtbAndResolvesEndStepBlink() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, true);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
            fillLibrary(ai, 12);
            fillLibrary(rival, 12);
            final Card closet = addCard("Conjurer's Closet", ai);
            final Card wall = addCard("Wall of Omens", ai);
            final Card bear = addCard("Runeclaw Bear", ai);
            game.getAction().checkStateEffects(true);
            final int before = ai.getCardsIn(ZoneType.Library).size();
            final int handBefore = ai.getCardsIn(ZoneType.Hand).size();
            enterEndStep(game, rival);
            AssertJUnit.assertFalse("Actual end-step trigger must be placed on the stack", game.getStack().isEmpty());
            final SpellAbility pending = game.getStack().peekAbility();
            AssertJUnit.assertEquals(closet.getId(), pending.getHostCard().getId());
            AssertJUnit.assertTrue("Useful actual ETB must be chosen", pending.getTargets().contains(wall));
            AssertJUnit.assertFalse(pending.getTargets().contains(bear));
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertTrue(game.findById(wall.getId()).isInZone(ZoneType.Battlefield));
            AssertJUnit.assertTrue(game.findById(bear.getId()).isInZone(ZoneType.Battlefield));
            AssertJUnit.assertEquals(before - 1, ai.getCardsIn(ZoneType.Library).size());
            AssertJUnit.assertEquals(handBefore + 1, ai.getCardsIn(ZoneType.Hand).size());
            AssertJUnit.assertTrue(game.getStack().isEmpty());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }

    @Test(timeOut = 60000)
    public void roonChoosesUsefulEtbPaysActivationAndReturnsAtEndStep() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, true);
        try {
            game.getPhaseHandler().devModeSet(PhaseType.MAIN2, ai);
            fillLibrary(ai, 12);
            fillLibrary(rival, 12);
            final Card roon = addCard("Roon of the Hidden Realm", ai);
            roon.setSickness(false);
            final Card wall = addCard("Wall of Omens", ai);
            final Card bear = addCard("Runeclaw Bear", ai);
            final Card firstMana = addCard("Forest", ai);
            final Card secondMana = addCard("Plains", ai);
            game.getAction().checkStateEffects(true);
            final int before = ai.getCardsIn(ZoneType.Library).size();
            final int handBefore = ai.getCardsIn(ZoneType.Hand).size();
            final SpellAbility blink = roon.getAllPossibleAbilities(ai, true).stream()
                    .filter(SpellAbility::isActivatedAbility).filter(SmartBlink::isBlink)
                    .findFirst().orElseThrow();
            blink.setActivatingPlayer(ai);
            final var brain = ((PlayerControllerAi) ai.getController()).getAi();
            brain.setUseSimulation(null);
            AssertJUnit.assertEquals("Real AI judges the paid activation worthwhile",
                    AiPlayDecision.WillPlay, brain.canPlaySa(blink));
            AssertJUnit.assertTrue(blink.getTargets().contains(wall));
            AssertJUnit.assertFalse(blink.getTargets().contains(bear));
            AssertJUnit.assertTrue(ComputerUtil.handlePlayingSpellAbility(ai, blink, null));
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertTrue("Roon must actually pay both mana and tap", roon.isTapped());
            AssertJUnit.assertTrue(firstMana.isTapped());
            AssertJUnit.assertTrue(secondMana.isTapped());
            AssertJUnit.assertTrue("Delayed blink initially exiles the creature", game.findById(wall.getId()).isInZone(ZoneType.Exile));
            AssertJUnit.assertEquals(before, ai.getCardsIn(ZoneType.Library).size());

            enterEndStep(game, rival);
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertTrue(game.findById(wall.getId()).isInZone(ZoneType.Battlefield));
            AssertJUnit.assertTrue(game.findById(bear.getId()).isInZone(ZoneType.Battlefield));
            AssertJUnit.assertEquals(before - 1, ai.getCardsIn(ZoneType.Library).size());
            AssertJUnit.assertEquals(handBefore + 1, ai.getCardsIn(ZoneType.Hand).size());
            AssertJUnit.assertTrue(game.getStack().isEmpty());
        } finally {
            SmartAi.clearPhase3Override(ai);
        }
    }
}
