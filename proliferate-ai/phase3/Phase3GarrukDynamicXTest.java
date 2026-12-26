package forge.ai.simulation;

import forge.ai.ComputerUtil;
import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CounterEnumType;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Characterize actual dynamic-X resolution before changing AI preview behavior. */
public class Phase3GarrukDynamicXTest extends SimulationTest {
    private static SpellAbility discardAbility(Card garruk, Player player) {
        final SpellAbility ability = garruk.getSpellAbilities().stream()
                .filter(sa -> sa.getApi() == ApiType.Discard)
                .findFirst().orElseThrow();
        ability.setActivatingPlayer(player);
        return ability;
    }

    @Test(timeOut = 60000)
    public void garrukDrawsForMixedDiscardAndResetsXAcrossCopiedResolution() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Player rival = game.getPlayers().get(1);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        fillLibrary(ai, 12);
        fillLibrary(rival, 12);
        final Card garruk = addCard("Garruk, Veiled Butcher", ai);
        garruk.setCounters(CounterEnumType.LOYALTY, 5);
        addCardToZone("Forest", rival, ZoneType.Hand);
        addCardToZone("Runeclaw Bear", rival, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final SpellAbility activation = discardAbility(garruk, ai);
        AssertJUnit.assertTrue("Pay the actual loyalty cost and put -3 on the stack",
                ComputerUtil.handlePlayingSpellAbility(ai, activation, null));
        GameSimulator.resolveStack(game, rival);
        AssertJUnit.assertEquals("One land and one nonland: opponent failed the two-nonland condition",
                1, ai.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals(0, rival.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals(11, ai.getCardsIn(ZoneType.Library).size());

        addCardToZone("Runeclaw Bear", rival, ZoneType.Hand);
        addCardToZone("Llanowar Elves", rival, ZoneType.Hand);
        final Game copy = new GameCopier(game).makeCopy();
        final Player copiedAi = copy.getPlayer(ai.getId());
        final Player copiedRival = copy.getPlayer(rival.getId());
        final Card copiedGarruk = copy.findById(garruk.getId());
        AssertJUnit.assertNotNull(copiedGarruk);
        // Exercise only the resolution chain a second time; do not claim a
        // second same-turn loyalty activation is legal or pay another cost.
        AbilityUtils.resolve(discardAbility(copiedGarruk, copiedAi));
        AssertJUnit.assertEquals("Two nonlands: reset dynamic X to zero, no additional draw",
                1, copiedAi.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals(0, copiedRival.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals("Copied resolution leaves original opponent hand alone",
                2, rival.getCardsIn(ZoneType.Hand).size());
        AssertJUnit.assertEquals(1, ai.getCardsIn(ZoneType.Hand).size());
    }
}
