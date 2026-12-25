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
        System.out.println("Phase 3 damage budget: 8 deterministic checks passed");
    }
}
