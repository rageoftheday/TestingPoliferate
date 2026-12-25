package forge.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Deterministic Phase 3 ramp budget tests; no mock combat state required. */
public class Phase3PlannerBudgetTest {
    @Test void noDamageAllowsRamp() {
        assertTrue(Phase3Planner.damageBudgetSafe(40, 0));
    }
    @Test void combinedNonlethalMultiplayerPressureBlocksRamp() {
        // Two opponents each threatening 7 damage: neither is lethal,
        // but 14 combined exceeds the one-third-life reserve at 40 life.
        assertFalse(Phase3Planner.damageBudgetSafe(40, 7 + 7));
    }
    @Test void belowBudgetAllowsRamp() {
        assertTrue(Phase3Planner.damageBudgetSafe(40, 12));
    }
    @Test void exactlyAtBudgetBlocksRamp() {
        assertFalse(Phase3Planner.damageBudgetSafe(40, 13));
    }
    @Test void lethalAndInvalidLifeBlockRamp() {
        assertFalse(Phase3Planner.damageBudgetSafe(10, 10));
        assertFalse(Phase3Planner.damageBudgetSafe(0, 0));
        assertFalse(Phase3Planner.damageBudgetSafe(-1, 0));
    }
    @Test void negativeDamageIsInvalid() {
        assertFalse(Phase3Planner.damageBudgetSafe(40, -1));
    }
}
