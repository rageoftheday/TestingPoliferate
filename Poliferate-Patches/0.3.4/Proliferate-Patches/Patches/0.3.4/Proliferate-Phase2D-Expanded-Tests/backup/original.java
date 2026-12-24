package forge.ai;

import static org.testng.AssertJUnit.assertFalse;
import org.testng.annotations.Test;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

public class Phase2DThreatClassifierTest extends AITest {
    @Test
    public void harmlessPumpDoesNotThreatenCreature() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        final Card creature = addCard("Grizzly Bears", ai);
        final Card pump = createCard("Giant Growth", ai);
        final SpellAbility ability = pump.getFirstSpellAbility();
        ability.setActivatingPlayer(ai);
        ability.getTargets().add(creature);
        game.getStack().add(ability);
        assertFalse(ComputerUtil.predictThreatenedObjects(ai, null).contains(creature));
    }
}
