package forge.ai.simulation;

import forge.ai.ComputerUtil;
import forge.ai.ComputerUtilMana;
import forge.game.Game;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Compare predicted and actually paid X mana, including reducers and taxes. */
public class Phase3XCostReducerTest extends SimulationTest {
    private static int predicted(SpellAbility sa, Player payer, int x) {
        return ComputerUtilMana.calculateManaCost(sa.getPayCosts(), sa, payer, true, x, false)
                .getConvertedManaCost();
    }

    @Test(timeOut = 60000)
    public void xSpellReducerAndTaxMatchActualPaidManaAndDraw() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        fillLibrary(ai, 12);
        fillLibrary(rival, 12);
        final Card first = addCard("Island", ai);
        final Card second = addCard("Island", ai);
        final Card third = addCard("Mountain", ai);
        final Card fourth = addCard("Mountain", ai);
        final Card pull = addCardToZone("Pull from Tomorrow", ai, ZoneType.Hand);
        final SpellAbility spell = pull.getAllPossibleAbilities(ai, true).stream()
                .filter(SpellAbility::isSpell).findFirst().orElseThrow();
        spell.setActivatingPlayer(ai);
        spell.setXManaCostPaid(3);
        addCard("Sapphire Medallion", rival);
        addCard("Training Grounds", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("Neither opponent's reducer nor ability-only reducer applies", 5, predicted(spell, ai, 3));
        AssertJUnit.assertFalse(ComputerUtilMana.canPayManaCost(spell, ai, 3, false));
        addCard("Sapphire Medallion", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(4, predicted(spell, ai, 3));
        AssertJUnit.assertTrue(ComputerUtilMana.canPayManaCost(spell, ai, 3, false));
        addCard("Sphere of Resistance", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals(5, predicted(spell, ai, 3));
        AssertJUnit.assertFalse(ComputerUtilMana.canPayManaCost(spell, ai, 3, false));
        final Card fifth = addCard("Mountain", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(ComputerUtilMana.canPayManaCost(spell, ai, 3, false));
        for (Card land : new Card[]{first, second, third, fourth, fifth}) {
            AssertJUnit.assertFalse("Prediction must not tap lands", land.isTapped());
        }
        AssertJUnit.assertTrue("Actually pay X=3 with two blue pips and adjusted generic cost",
                ComputerUtil.handlePlayingSpellAbility(ai, spell, null));
        for (Card land : new Card[]{first, second, third, fourth, fifth}) {
            AssertJUnit.assertTrue(land.isTapped());
        }
        AssertJUnit.assertEquals(Integer.valueOf(3), game.getStack().peekAbility().getXManaCostPaid());
        GameSimulator.resolveStack(game, rival);
        AssertJUnit.assertEquals("Draw exactly three cards", 9, ai.getCardsIn(ZoneType.Library).size());
        AssertJUnit.assertEquals("Discard one afterwards", 2, ai.getCardsIn(ZoneType.Hand).size());
    }

    @Test(timeOut = 60000)
    public void doubleXCreatureAbilityReducerPreservesColorAndMonstrosityValue() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        fillLibrary(ai, 12);
        fillLibrary(rival, 12);
        final Card first = addCard("Mountain", ai);
        final Card second = addCard("Mountain", ai);
        final Card hydra = addCard("Hydra Broodmaster", ai);
        final SpellAbility ability = hydra.getSpellAbilities().stream()
                .filter(sa -> sa.isActivatedAbility() && sa.getApi() == ApiType.PutCounter)
                .findFirst().orElseThrow();
        ability.setActivatingPlayer(ai);
        ability.setXManaCostPaid(2);
        addCard("Training Grounds", rival);
        addCard("Emerald Medallion", ai);
        addCard("Sphere of Resistance", rival);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("XXG at X=2 costs five without own ability reducer", 5, predicted(ability, ai, 2));
        addCard("Training Grounds", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertEquals("Generic reduction applies once, not once for each X", 3, predicted(ability, ai, 2));
        AssertJUnit.assertFalse("The green pip remains required", ComputerUtilMana.canPayManaCost(ability, ai, 2, false));
        final Card forest = addCard("Forest", ai);
        game.getAction().checkStateEffects(true);
        AssertJUnit.assertTrue(ComputerUtilMana.canPayManaCost(ability, ai, 2, false));
        AssertJUnit.assertFalse(first.isTapped());
        AssertJUnit.assertFalse(second.isTapped());
        AssertJUnit.assertFalse(forest.isTapped());
        AssertJUnit.assertTrue(ComputerUtil.handlePlayingSpellAbility(ai, ability, null));
        AssertJUnit.assertTrue(first.isTapped());
        AssertJUnit.assertTrue(second.isTapped());
        AssertJUnit.assertTrue(forest.isTapped());
        AssertJUnit.assertEquals(Integer.valueOf(2), game.getStack().peekAbility().getXManaCostPaid());
        GameSimulator.resolveStack(game, rival);
        AssertJUnit.assertEquals("Monstrosity X stays two after the discount",
                2, hydra.getCounters(CounterEnumType.P1P1));
        AssertJUnit.assertEquals("Two Hydra tokens", 2L, ai.getCreaturesInPlay().stream()
                .filter(card -> card.isToken() && card.getType().hasSubtype("Hydra")
                        && card.getNetPower() == 2 && card.getNetToughness() == 2).count());
    }
}
