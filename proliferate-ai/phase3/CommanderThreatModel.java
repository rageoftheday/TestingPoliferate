package phase3;

import java.util.List;
import java.util.Map;

/**
 * Commander-specific lethal evaluation. Commander damage is tracked by individual
 * commander identity, never pooled across different commanders or opponents.
 * Pure data model for deterministic tests; Forge integration remains separate.
 */
public final class CommanderThreatModel {
    private CommanderThreatModel() {}

    public record Commander(String id, String controller, double projectedCombatDamage) {}
    public record State(double ourLife, Map<String, Integer> damageAlreadyTaken,
                        List<Commander> opposingCommanders) {}
    public record Result(String commanderId, String controller, int damageSoFar,
                         double projectedDamage, boolean lethal) {}

    public static Result mostDangerous(final State state) {
        if (state == null || !Double.isFinite(state.ourLife()) || state.ourLife() <= 0
                || state.damageAlreadyTaken() == null || state.opposingCommanders() == null) {
            throw new IllegalArgumentException("Invalid state");
        }
        Result best = null;
        double bestTotal = -1;
        final java.util.Set<String> seenCommanders = new java.util.HashSet<>();
        for (Commander c : state.opposingCommanders()) {
            if (c == null || c.id() == null || c.id().isBlank() || c.controller() == null
                    || c.controller().isBlank() || !Double.isFinite(c.projectedCombatDamage())
                    || c.projectedCombatDamage() < 0) {
                throw new IllegalArgumentException("Invalid commander");
            }
            if (!seenCommanders.add(c.id())) {
                throw new IllegalArgumentException("Duplicate commander identity: " + c.id());
            }
            final int already = state.damageAlreadyTaken().getOrDefault(c.id(), 0);
            if (already < 0) throw new IllegalArgumentException("Negative commander damage");
            final double total = already + c.projectedCombatDamage();
            if (!Double.isFinite(total)) {
                throw new IllegalArgumentException("Commander damage overflow");
            }
            if (best == null || total > bestTotal) {
                best = new Result(c.id(), c.controller(), already, c.projectedCombatDamage(), total >= 21);
                bestTotal = total;
            }
        }
        return best;
    }
}
