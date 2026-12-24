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
        assertTrue("selected target must be legal for spell: " + name,
                target.canBeTargetedBy(ability));
        final int before = game.getStack().size();
        game.getStack().add(ability);
        assertTrue("targeted spell must actually be on the stack: " + name,
                game.getStack().size() > before);
        boolean foundTarget = false;
        for (final forge.game.GameEntity entity : ability.getTargets().getTargetEntities()) {
            if (entity.equals(target)) {
                foundTarget = true;
                break;
            }
        }
        assertTrue("target must remain selected: " + name, foundTarget);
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
    private void putUntargetedSpellOnStack(final Game game, final String name,
            final Player caster) {
        final Card spell = createCard(name, caster);
        final SpellAbility ability = spell.getFirstSpellAbility();
        ability.setActivatingPlayer(caster);
        assertFalse("board wipe should not target: " + name, ability.usesTargeting());
        final int before = game.getStack().size();
        game.getStack().add(ability);
        assertTrue("board wipe must actually be on the stack: " + name,
                game.getStack().size() > before);
    }

    @Test
    public void opposingWrathThreatensOrdinaryCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", ai);
        putUntargetedSpellOnStack(game, "Wrath of God", opponent);
        assertTrue("destroy-all threatens a normal creature",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opposingWrathDoesNotThreatenIndestructibleCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card myr = addCard("Darksteel Myr", ai);
        assertTrue("test fixture must actually be indestructible",
                myr.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE));
        putUntargetedSpellOnStack(game, "Wrath of God", opponent);
        assertFalse("destroy-all does not kill indestructible creature",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(myr));
    }


    @Test
    public void opposingDismemberThreatensIndestructibleMyr() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card myr = addCard("Darksteel Myr", ai);
        assertTrue("fixture must be indestructible",
                myr.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE));
        putTargetedSpellOnStack(game, "Dismember", opponent, myr);
        assertTrue("zero toughness kills even an indestructible creature",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(myr));
    }

    @Test
    public void opposingDismemberThreatensFourToughnessAngel() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card angel = addCard("Serra Angel", ai);
        putTargetedSpellOnStack(game, "Dismember", opponent, angel);
        assertTrue("minus five toughness threatens a four-toughness creature",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(angel));
    }

    @Test
    public void opposingPathToExileThreatensIndestructibleMyr() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card myr = addCard("Darksteel Myr", ai);
        assertTrue("fixture must be indestructible",
                myr.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE));
        putTargetedSpellOnStack(game, "Path to Exile", opponent, myr);
        assertTrue("indestructible does not prevent targeted exile",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(myr));
    }

    @Test
    public void opposingFinalJudgmentThreatensIndestructibleMyr() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card myr = addCard("Darksteel Myr", ai);
        assertTrue("fixture must be indestructible",
                myr.hasKeyword(forge.game.keyword.Keyword.INDESTRUCTIBLE));
        putUntargetedSpellOnStack(game, "Final Judgment", opponent);
        assertTrue("indestructible does not prevent non-targeting exile",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(myr));
    }

    @Test
    public void opposingFinalJudgmentThreatensOrdinaryCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", ai);
        putUntargetedSpellOnStack(game, "Final Judgment", opponent);
        assertTrue("non-targeting exile threatens an ordinary creature",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(bear));
    }

    @Test
    public void opposingFinalJudgmentDoesNotThreatenNonCreatureArtifact() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card ring = addCard("Sol Ring", ai);
        putUntargetedSpellOnStack(game, "Final Judgment", opponent);
        assertFalse("creature-only mass exile must not threaten Sol Ring",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(ring));
    }

    @Test
    public void opposingWrathDoesNotThreatenNonCreatureArtifact() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Player opponent = game.getPlayers().get(0);
        final Card ring = addCard("Sol Ring", ai);
        putUntargetedSpellOnStack(game, "Wrath of God", opponent);
        assertFalse("creature-only destruction must not threaten Sol Ring",
                ComputerUtil.predictThreatenedObjects(ai, null).contains(ring));
    }
}
