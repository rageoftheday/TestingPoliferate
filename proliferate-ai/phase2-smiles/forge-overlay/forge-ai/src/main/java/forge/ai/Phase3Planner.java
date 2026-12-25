package forge.ai;

import forge.game.GameType;
import forge.game.card.Card;
import forge.game.player.Player;
import phase3.CommanderThreatModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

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
        if (commanderLethalThreat(ai)) {
            return false;
        }
        long combinedDamage = 0;
        for (final Player opponent : ai.getOpponents()) {
            long potentialDamage = 0;
            for (final Card creature : opponent.getCreaturesInPlay()) {
                if (creature.getNetCombatDamage() > 0
                        && ComputerUtilCombat.canAttackNextTurn(creature, ai)) {
                    potentialDamage = saturatedAdd(potentialDamage, creature.getNetCombatDamage());
                }
            }
            combinedDamage = saturatedAdd(combinedDamage, potentialDamage);
            if (!damageBudgetSafe(ai.getLife(), combinedDamage)) {
                return false;
            }
        }
        // Multiplayer: several individually nonlethal attacks can collectively
        // threaten survival. Reserve ramp for boards with a safer damage budget.
        return damageBudgetSafe(ai.getLife(), combinedDamage);
    }

    /**
     * Conservative Commander-only next-combat warning. Forge supplies the
     * actual damage ledger and real commander identity (including merged
     * permanents); each commander is compared separately with the 21 threshold.
     * This assumes an unblocked attack, not a guaranteed loss. It does not
     * predict blockers, removal, damage replacement effects, or extra combats.
     */
    public static boolean commanderLethalThreat(final Player ai) {
        if (ai == null || ai.getLife() <= 0) {
            return false;
        }
        final forge.game.GameRules rules = ai.getGame().getRules();
        // Match Forge's Commander loss rule and its non-Commander variants.
        if (!rules.hasAppliedVariant(GameType.Commander)
                || rules.hasAppliedVariant(GameType.Oathbreaker)
                || rules.hasAppliedVariant(GameType.TinyLeaders)
                || rules.hasAppliedVariant(GameType.Brawl)) {
            return false;
        }
        final Map<String, Integer> damage = new HashMap<>();
        final Map<String, CommanderThreatModel.Commander> projected = new HashMap<>();
        for (final Player opponent : ai.getOpponents()) {
            for (final Card creature : opponent.getCreaturesInPlay()) {
                if (!creature.isCommander() || creature.getNetCombatDamage() <= 0
                        || !ComputerUtilCombat.canAttackNextTurn(creature, ai)) {
                    continue;
                }
                final Card realCommander = creature.getRealCommander();
                if (realCommander == null) {
                    continue;
                }
                final String id = Integer.toString(realCommander.getId());
                final double unblockedDamage = (double) creature.getNetCombatDamage()
                        * (creature.hasDoubleStrike() ? 2 : 1);
                damage.put(id, Math.max(0, ai.getCommanderDamage(realCommander)));
                final CommanderThreatModel.Commander candidate = new CommanderThreatModel.Commander(
                        id, Integer.toString(opponent.getId()), unblockedDamage);
                // Identity is the original commander, not the current name or
                // controller. Avoid duplicate entries if a merged source is seen twice.
                projected.merge(id, candidate, (left, right) ->
                        left.projectedCombatDamage() >= right.projectedCombatDamage() ? left : right);
            }
        }
        final List<CommanderThreatModel.Commander> candidates = new ArrayList<>(projected.values());
        final CommanderThreatModel.Result worst = CommanderThreatModel.mostDangerous(
                new CommanderThreatModel.State(ai.getLife(), damage, candidates));
        return worst != null && worst.lethal();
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
