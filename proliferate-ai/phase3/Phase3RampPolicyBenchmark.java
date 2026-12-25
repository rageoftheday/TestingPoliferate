package forge.ai;

/**
 * Reproducible policy-level scenario benchmark. Runs against compiled Forge
 * Phase3Planner and compares its budget gate with the Phase 2 always-allow
 * baseline. This is NOT an AI match or evidence of win-rate improvement.
 */
public final class Phase3RampPolicyBenchmark {
    private record Scenario(String id, int life, long[] opponentDamage, boolean expectedAllow) {}
    private static final Scenario[] CASES = {
        new Scenario("no_attackers", 40, new long[]{0, 0, 0}, true),
        new Scenario("light_pressure", 40, new long[]{2, 3, 4}, true),
        new Scenario("budget_edge", 40, new long[]{6, 7, 0}, false),
        new Scenario("combined_pressure", 40, new long[]{7, 7, 0}, false),
        new Scenario("single_lethal", 40, new long[]{40, 0, 0}, false),
        new Scenario("low_life_pressure", 6, new long[]{1, 1, 0}, false),
        new Scenario("low_life_safe", 6, new long[]{1, 0, 0}, true),
        new Scenario("large_damage", 40, new long[]{Long.MAX_VALUE, 5}, false),
        new Scenario("critical_one_life", 1, new long[]{0, 0}, true),
        new Scenario("one_life_no_damage", 1, new long[]{0, 0}, true),
        new Scenario("threshold_below", 40, new long[]{6, 6}, true),
        new Scenario("three_rivals", 40, new long[]{4, 4, 5}, false),
        new Scenario("single_life_damage", 1, new long[]{1}, false),
        new Scenario("two_life_zero_damage", 2, new long[]{0}, true),
        new Scenario("two_life_one_damage", 2, new long[]{1}, false),
        new Scenario("one_third_boundary_30", 30, new long[]{9, 0}, true),
        new Scenario("one_third_exact_30", 30, new long[]{9, 1}, false)
    };
    public static void main(String[] args) {
        System.out.println("scenario,life,projected_damage,phase2_allows,phase3_allows,expected");
        int changed = 0;
        for (Scenario c : CASES) {
            long total = 0;
            for (long damage : c.opponentDamage) {
                total = Phase3Planner.saturatedAdd(total, damage);
            }
            boolean phase3 = Phase3Planner.damageBudgetSafe(c.life, total);
            if (phase3 != c.expectedAllow) {
                throw new AssertionError("Unexpected Phase 3 ramp gate for " + c.id);
            }
            if (!phase3) changed++;
            System.out.println(c.id + "," + c.life + "," + total + ",true,"
                    + phase3 + "," + c.expectedAllow);
        }
        System.err.println(CASES.length + " policy scenarios verified; "
                + changed + " differ from the permissive Phase 2 budget baseline.");
    }
}
