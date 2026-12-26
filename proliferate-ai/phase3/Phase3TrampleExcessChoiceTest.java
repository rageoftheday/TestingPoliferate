package forge.ai.simulation;

import forge.ai.SmartAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import java.util.Map;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Compare two legal trample allocations in a real combat with actual excess trigger. */
public class Phase3TrampleExcessChoiceTest extends SimulationTest {
    private void runCombat(boolean phase3, boolean payoff, int defenderLife,
                           int blockerDamage, int faceDamage, boolean resolve) {
        runCombat(phase3, payoff, defenderLife, blockerDamage, faceDamage, resolve, false);
    }

    private void runCombat(boolean phase3, boolean payoff, int defenderLife,
                           int blockerDamage, int faceDamage, boolean resolve, boolean aggregateLethal) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        SmartAi.setPhase3Enabled(ai, phase3);
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_ATTACKERS, ai);
        fillLibrary(ai, 12);
        fillLibrary(rival, 12);
        rival.setLife(defenderLife, null);
        final Card titan = addCard("Primeval Titan", ai);
        titan.setSickness(false);
        addCard("Bow of Nylea", ai);
        if (payoff) {
            addCard("Aegar, the Freezing Flame", ai);
        }
        final Card secondAttacker = aggregateLethal ? addCard("Runeclaw Bear", ai) : null;
        if (secondAttacker != null) {
            secondAttacker.setSickness(false);
        }
        final Card bear = addCard("Runeclaw Bear", rival);
        game.getAction().checkStateEffects(true);
        final Combat combat = new Combat(ai);
        game.getPhaseHandler().setCombat(combat);
        combat.addAttacker(titan, rival);
        if (secondAttacker != null) {
            combat.addAttacker(secondAttacker, rival);
        }
        AssertJUnit.assertTrue(CombatUtil.validateAttackers(combat));
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DECLARE_BLOCKERS, ai, false, 1);
        combat.addBlocker(titan, bear);
        combat.orderBlockersForDamageAssignment();
        combat.orderAttackersForDamageAssignment();
        combat.fireTriggersForUnblockedAttackers(game);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(titan.hasKeyword(Keyword.DEATHTOUCH));
        AssertJUnit.assertTrue(titan.hasKeyword(Keyword.TRAMPLE));
        AssertJUnit.assertTrue(combat.isBlocked(titan));
        game.getPhaseHandler().devModeSet(PhaseType.COMBAT_DAMAGE, ai, false, 1);
        final Map<Card, Integer> chosen = ai.getController().assignCombatDamage(
                titan, new CardCollection(bear), new CardCollection(titan), 6, rival, true);
        AssertJUnit.assertEquals(Integer.valueOf(blockerDamage), chosen.get(bear));
        AssertJUnit.assertEquals(Integer.valueOf(faceDamage), chosen.get(null));
        AssertJUnit.assertEquals(6, chosen.values().stream().mapToInt(Integer::intValue).sum());
        if (resolve) {
            AssertJUnit.assertTrue(combat.assignCombatDamage(false));
            combat.dealAssignedDamage();
            GameSimulator.resolveStack(game, rival);
            AssertJUnit.assertEquals(defenderLife - faceDamage, rival.getLife());
            AssertJUnit.assertTrue("Bear dies under either legal allocation",
                    rival.getCardsIn(ZoneType.Graveyard).stream().anyMatch(card -> card.getId() == bear.getId()));
            AssertJUnit.assertEquals("Actual additional Aegar draw, only when excess damage is dealt",
                    blockerDamage == 2 && payoff ? 1 : 0, ai.getCardsIn(ZoneType.Hand).size());
        }
    }

    @Test(timeOut = 60000)
    public void optionalExcessDamageCanEarnCardWithoutGivingUpLethal() {
        runCombat(false, true, 20, 1, 5, true);
        runCombat(true, true, 20, 2, 4, true);
        runCombat(true, false, 20, 1, 5, true);
        // Verify assignment only, since this face damage ends the match.
        runCombat(true, true, 5, 1, 5, false);
        // Five trample plus two unblocked damage is lethal together; don't spend one on a draw.
        runCombat(true, true, 7, 1, 5, false, true);
    }
}
