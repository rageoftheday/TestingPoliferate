package forge.ai;

/** Standalone deterministic budget checks, compiled against the real Forge AI classes. */
public final class Phase3PlannerBudgetTest {
    private static void check(boolean expected, int life, long damage, String scenario) {
        boolean actual = Phase3Planner.damageBudgetSafe(life, damage);
        if (actual != expected) {
            throw new AssertionError(scenario + ": expected " + expected + ", got " + actual);
        }
    }
    public static void main(String[] args) {
        check(true, 40, 0, "no pressure");
        check(true, 40, 12, "below threshold");
        check(false, 40, 7 + 7, "two nonlethal opponents together exceed budget");
        check(false, 40, 13, "exact threshold");
        check(false, 10, 10, "lethal");
        check(false, 0, 0, "zero life");
        check(false, -1, 0, "negative life");
        check(false, 40, -1, "negative projected damage");
        check(true, 1, 0, "one life but no projected damage");
        check(false, 1, 1, "one life with projected damage");
        java.util.function.BiPredicate<forge.game.player.Player, String> prior = SmartAi.test;
        try {
            SmartAi.test = (seat, feature) -> !SmartAi.PHASE3.equals(feature);
            if (!SmartAi.phase3RampAllowed(null)) {
                throw new AssertionError("Phase 3 OFF must preserve old ramp decision");
            }
            SmartAi.test = (seat, feature) -> true;
            if (SmartAi.phase3RampAllowed(null)) {
                throw new AssertionError("Phase 3 ON must invoke survival guard");
            }
        } finally {
            SmartAi.test = prior;
        }
        if (Phase3Planner.saturatedAdd(Long.MAX_VALUE - 1, 10) != Long.MAX_VALUE) {
            throw new AssertionError("Overflow must saturate rather than wrap to negative");
        }
        if (Phase3Planner.saturatedAdd(7, 8) != 15) {
            throw new AssertionError("Normal damage aggregation must remain exact");
        }
        boolean rejectedNegative = false;
        try {
            Phase3Planner.saturatedAdd(1, -1);
        } catch (IllegalArgumentException expected) {
            rejectedNegative = true;
        }
        if (!rejectedNegative) {
            throw new AssertionError("Negative damage must be rejected");
        }
        System.out.println("Phase 3 budget, feature gate and overflow: 15 deterministic checks passed");
    }
}
