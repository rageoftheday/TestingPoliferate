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
        java.util.function.BiPredicate<Player, String> prior = SmartAi.test;
        try {
            SmartAi.test = (seat, piece) -> !SmartAi.PHASE3.equals(piece);
            AssertJUnit.assertTrue("Phase 2 comparison allows mana rock development",
                    ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        } finally {
            SmartAi.test = prior;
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
        // Temporarily disable Phase 3 for a Phase 2 baseline comparison, then
        // restore the shared test hook even when an assertion fails.
        java.util.function.BiPredicate<Player, String> prior = SmartAi.test;
        try {
            SmartAi.test = (seat, piece) -> !SmartAi.PHASE3.equals(piece);
            AssertJUnit.assertTrue("Phase 2 baseline allows ramp despite distributed pressure",
                    ((Boolean) ramp.invoke(null, ai, rock)).booleanValue());
        } finally {
            // Preserve the caller's existing test configuration, rather than
            // silently clearing a hook installed by another fixture.
            SmartAi.test = prior;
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
        java.util.function.BiPredicate<Player, String> prior = SmartAi.test;
        try {
            SmartAi.test = (seat, feature) -> !SmartAi.PHASE3.equals(feature);
            AssertJUnit.assertFalse("Legacy single-opponent attacker threshold remains unchanged",
                    ((Boolean) threat.invoke(null, ai)).booleanValue());
        } finally {
            SmartAi.test = prior;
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
        java.util.function.BiPredicate<Player, String> prior = SmartAi.test;
        try {
            SmartAi.test = (player, piece) -> !SmartAi.PHASE3.equals(piece);
            AssertJUnit.assertFalse("Phase 2 retains its single-opponent threshold",
                    ((Boolean) attackThreat.invoke(null, ai)).booleanValue());
        } finally {
            SmartAi.test = prior;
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
}
