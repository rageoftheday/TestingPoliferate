package forge.ai.simulation;

import forge.ai.ComputerUtil;
import forge.ai.SmartAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import java.util.List;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/** Real card database and real player/controller, with paired Phase 2/3 decisions. */
public class Phase3CreatureTypeChoiceTest extends SimulationTest {
    @Test
    public void tokenProducerBreaksOtherwiseUnsupportedTribalChoice() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(0);
        final Card source = addCard("Plains", ai);
        addCardToZone("Midnight Haunting", ai, ZoneType.Hand);
        final SpellAbility choice = new SpellAbility.EmptySa(source, ai);
        final List<String> options = List.of("Elf", "Spirit");

        SmartAi.setPhase3Enabled(ai, false);
        AssertJUnit.assertEquals("", ComputerUtil.chooseSomeType(ai, "Creature", choice, options));
        SmartAi.setPhase3Enabled(ai, true);
        AssertJUnit.assertEquals("Spirit", ComputerUtil.chooseSomeType(ai, "Creature", choice, options));
        AssertJUnit.assertEquals("Spirit", ai.getController().chooseSomeType("Creature", choice, options, false));
        AssertJUnit.assertEquals("", ComputerUtil.chooseSomeType(ai, "Creature", choice, List.of("Elf", "Goblin")));
        AssertJUnit.assertEquals("Elf", ComputerUtil.chooseSomeType(ai, "Creature", choice, List.of("Elf")));

        addCardToZone("Llanowar Elves", ai, ZoneType.Hand);
        AssertJUnit.assertEquals("Elf", ComputerUtil.chooseSomeType(ai, "Creature", choice, options));
        SmartAi.setPhase3Enabled(ai, false);
        AssertJUnit.assertEquals("Elf", ComputerUtil.chooseSomeType(ai, "Creature", choice, options));
    }
}
