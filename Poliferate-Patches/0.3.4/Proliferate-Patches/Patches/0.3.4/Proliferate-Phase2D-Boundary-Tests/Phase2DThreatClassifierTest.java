package forge.ai;

import static org.testng.AssertJUnit.assertFalse;
import static org.testng.AssertJUnit.assertTrue;

import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/** Regression tests for stack threat classification. */
public class Phase2DThreatClassifierTest extends AITest {
    private SpellAbility putTargetedSpellOnStack(final Game game, final String name,
            final Player caster, final Card target) {
        final Card spell = createCard(name, caster);
        final SpellAbility ability = spell.getFirstSpellAbility();
        ability.setActivatingPlayer(caster);
        ability.getTargets().add(target);
        game.getStack().add(ability);
        return ability;
    }

    @Test
    public void ownGiantGrowthIsNotLethal() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Card bear = addCard("Grizzly Bears", ai);
        putTargetedSpellOnStack(game, "Giant Growth", ai, bear);
        assertFalse("own beneficial pump must not be lethal",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opponentGiantGrowthIsNotLethal() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", opponent);
        putTargetedSpellOnStack(game, "Giant Growth", opponent, bear);
        assertFalse("opponent's beneficial pump must not be lethal",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opposingLightningBoltThreatensTwoToughnessCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", ai);
        putTargetedSpellOnStack(game, "Lightning Bolt", opponent, bear);
        assertTrue("three damage threatens a 2/2",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opposingDismemberThreatensTwoToughnessCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", ai);
        putTargetedSpellOnStack(game, "Dismember", opponent, bear);
        assertTrue("minus five toughness threatens a 2/2",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opposingLightningBoltDoesNotThreatenFourToughnessCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card angel = addCard("Serra Angel", ai);
        putTargetedSpellOnStack(game, "Lightning Bolt", opponent, angel);
        assertFalse("three damage alone does not kill a 4/4",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(angel));
    }

    @Test
    public void opposingDismemberDoesNotThreatenSixToughnessCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card dreadmaw = addCard("Colossal Dreadmaw", ai);
        putTargetedSpellOnStack(game, "Dismember", opponent, dreadmaw);
        assertFalse("minus five toughness alone does not kill a 6/6",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(dreadmaw));
    }

    @Test
    public void opponentBuffingOurCreatureIsNotLethal() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", ai);
        putTargetedSpellOnStack(game, "Giant Growth", opponent, bear);
        assertFalse("a beneficial pump is not lethal even if cast by an opponent",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }
}
