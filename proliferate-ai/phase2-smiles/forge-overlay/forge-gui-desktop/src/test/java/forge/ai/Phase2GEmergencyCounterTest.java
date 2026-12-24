package forge.ai;

import static org.testng.AssertJUnit.assertTrue;

import java.lang.reflect.Method;
import org.testng.annotations.Test;
import forge.ai.ability.CounterAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/** Characterization of existing counterspell threat valuation; no production changes. */
public class Phase2GEmergencyCounterTest extends AITest {
    private static int worth(Player ai, SpellAbility ability) throws Exception {
        Method m = CounterAi.class.getDeclaredMethod("worth", Player.class, SpellAbility.class);
        m.setAccessible(true);
        return ((Number) m.invoke(null, ai, ability)).intValue();
    }

    private static boolean emergency(Player ai, SpellAbility ability) throws Exception {
        Method m = CounterAi.class.getDeclaredMethod("emergencyCounterRequired", Player.class, SpellAbility.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, ai, ability);
    }

    @Test
    public void lightningBoltAimedAtAiIsMoreUrgentWhenLethal() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        Card bolt = createCard("Lightning Bolt", opponent);
        SpellAbility ability = bolt.getFirstSpellAbility();
        ability.setActivatingPlayer(opponent);
        assertTrue("Lightning Bolt must legally target AI player", ability.canTarget(ai));
        ability.getTargets().add(ai);
        int ordinary = worth(ai, ability);
        assertTrue("Nonlethal Bolt must not trigger emergency override", !emergency(ai, ability));
        // Use the game's ordinary life-change API, discovered by signature to tolerate Forge variants.
        boolean adjusted = false;
        for (Method m : ai.getClass().getMethods()) {
            if (!m.getName().equals("setLife")) continue;
            Class<?>[] t = m.getParameterTypes();
            if (t.length == 2 && t[0] == int.class && !t[1].isPrimitive()) {
                m.invoke(ai, 2, null);
                adjusted = true;
                break;
            }
            if (t.length == 1 && t[0] == int.class) {
                m.invoke(ai, 2);
                adjusted = true;
                break;
            }
        }
        assertTrue("Could not set AI life using Forge API", adjusted);
        assertTrue("Fixture must have lethal Bolt at two life", ai.getLife() <= 3);
        int lethal = worth(ai, ability);
        assertTrue("Lethal Bolt must trigger emergency override", emergency(ai, ability));
        assertTrue("Lethal player damage must be valued more highly than ordinary Bolt: ordinary="
                + ordinary + " lethal=" + lethal, lethal > ordinary);
        assertTrue("Lethal player damage should reach emergency priority: " + lethal, lethal >= 10);
    }

    @Test
    public void boltTargetingOpponentIsNotAnImmediateThreatToAi() throws Exception {
        Game game = initAndCreateGame();
        Player ai = game.getPlayers().get(1);
        Player opponent = game.getPlayers().get(0);
        Card bolt = createCard("Lightning Bolt", opponent);
        SpellAbility ability = bolt.getFirstSpellAbility();
        ability.setActivatingPlayer(opponent);
        ability.getTargets().add(opponent);
        assertTrue("Bolt targeting another player must not be emergency priority", worth(ai, ability) < 10);
        assertTrue("Bolt targeting another player must not trigger emergency override", !emergency(ai, ability));
    }
}
