package forge.ai;

import forge.game.card.Card;
import forge.game.player.Player;

/**
 * Experimental Phase 3 live Forge adapter. Evaluates a narrow survival-first
 * ramp decision, using actual players and creature combat damage estimates.
 *
 * This is a conservative screening heuristic, not a rules simulation. It is
 * called only when SmartAi.PHASE3 is enabled and never changes legality.
 */
public final class Phase3Planner {
    private Phase3Planner() {}

    /**
     * Avoid investing in mana acceleration if opponents collectively threaten
     * a third of life or one can deal lethal creature damage next turn.
     * Uses Forge's next-turn attack eligibility check, but deliberately does
     * not model blockers, combat tricks, noncombat damage or opponents choosing
     * to attack each other. This can overestimate danger in multiplayer games.
     * The existing Forge AI remains responsible for legality and combat.
     */
    public static boolean rampSafe(final Player ai) {
        if (ai == null || ai.getLife() <= 0) {
            return false;
        }
        long combinedDamage = 0;
        for (final Player opponent : ai.getOpponents()) {
            long potentialDamage = 0;
            for (final Card creature : opponent.getCreaturesInPlay()) {
                if (creature.getNetCombatDamage() > 0
                        && ComputerUtilCombat.canAttackNextTurn(creature, ai)) {
                    potentialDamage = saturatedAdd(potentialDamage, creature.getNetCombatDamage());
                    if (potentialDamage >= ai.getLife()) {
                        return false;
                    }
                }
            }
            combinedDamage = saturatedAdd(combinedDamage, potentialDamage);
        }
        // Multiplayer: several individually nonlethal attacks can collectively
        // threaten survival. Reserve ramp for boards with a safer damage budget.
        return damageBudgetSafe(ai.getLife(), combinedDamage);
    }

    /** Saturating arithmetic avoids overflow when copied or doubled combat damage is huge. */
    static long saturatedAdd(final long left, final long right) {
        if (left < 0 || right < 0) {
            throw new IllegalArgumentException("Damage estimates must be nonnegative");
        }
        return left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    /** Package-visible pure decision seam for deterministic regression tests. */
    static boolean damageBudgetSafe(final int life, final long projectedDamage) {
        // Preserve the AI's normal ramp opportunities when pressure is light.
        // The threshold is a screening heuristic, not an assertion of lethal.
        return life > 0 && projectedDamage >= 0
                && (projectedDamage == 0 || projectedDamage < Math.max(1L, (long) life / 3));
    }
}
