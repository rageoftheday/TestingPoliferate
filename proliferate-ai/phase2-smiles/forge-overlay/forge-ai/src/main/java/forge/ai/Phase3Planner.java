package forge.ai;

import forge.game.GameType;
import forge.game.card.Card;
import forge.game.player.Player;
import phase3.CommanderThreatModel;
import phase3.MultiplayerThreatModel;
import forge.game.zone.ZoneType;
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
                    potentialDamage = saturatedAdd(potentialDamage, projectedUnblockedCombatDamage(creature));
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
                final double unblockedDamage = projectedUnblockedCombatDamage(creature);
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

    /**
     * Rank eligible opposing seats with a credible, individually lethal next
     * combat. This is a public-information warning, not guaranteed combat:
     * blockers, new effects and the enemy's choice to attack someone else
     * remain uncertain. The caller supplies the eligible preference set and
     * Forge remains responsible for actual target / attack legality.
     *
     * Return null for ordinary pressure so the established Phase 2 board and
     * low-life target heuristic still decides. Never combine distinct partners'
     * or opponents' commander-damage histories.
     */
    public static Player urgentThreatOpponent(final Player ai, final Iterable<Player> eligible) {
        if (ai == null || eligible == null || ai.getLife() <= 0 || ai.cantLose()) {
            return null;
        }
        final forge.game.GameRules rules = ai.getGame().getRules();
        final boolean commanderRules = rules.hasAppliedVariant(GameType.Commander)
                && !rules.hasAppliedVariant(GameType.Oathbreaker)
                && !rules.hasAppliedVariant(GameType.TinyLeaders)
                && !rules.hasAppliedVariant(GameType.Brawl);
        final boolean lifeDamageMatters = ai.canLoseLife() && !ai.cantLoseForZeroOrLessLife();
        final List<MultiplayerThreatModel.Opponent> threats = new ArrayList<>();
        final Map<String, Double> priorCommanderDamage = new HashMap<>();
        final Map<String, Player> players = new HashMap<>();
        for (final Player opponent : eligible) {
            if (opponent == null || !opponent.isInGame() || !opponent.isOpponentOf(ai)) {
                continue;
            }
            final String id = Integer.toString(opponent.getId());
            if (players.containsKey(id)) {
                continue;
            }
            long incoming = 0;
            double worstCommander = 0;
            int worstPrior = 0;
            for (final Card creature : opponent.getCreaturesInPlay()) {
                final int damage = creature.getNetCombatDamage();
                if (damage <= 0 || !ComputerUtilCombat.canAttackNextTurn(creature, ai)
                        || ComputerUtilCombat.isCombatDamagePrevented(creature, ai, damage)) {
                    continue;
                }
                final long projected = projectedUnblockedCombatDamage(creature);
                if (lifeDamageMatters && !creature.isInfectDamage(ai)) {
                    incoming = saturatedAdd(incoming, projected);
                }
                if (commanderRules && creature.isCommander()) {
                    final Card real = creature.getRealCommander();
                    if (real != null) {
                        final int prior = Math.max(0, ai.getCommanderDamage(real));
                        if ((double) prior + projected > worstPrior + worstCommander) {
                            worstPrior = prior;
                            worstCommander = projected;
                        }
                    }
                }
            }
            if (incoming < ai.getLife() && worstPrior + worstCommander < 21) {
                continue; // nonlethal pressure does not override the legacy preference
            }
            final int manaSources = (int) opponent.getCardsIn(ZoneType.Battlefield).stream()
                    .filter(c -> !c.getManaAbilities().isEmpty()).count();
            // Unknown combo probability and vulnerability stay neutral rather
            // than inferring hidden cards. Hand size is public, not card identity.
            threats.add(new MultiplayerThreatModel.Opponent(id, incoming, worstCommander, 0,
                    manaSources, opponent.getCardsIn(ZoneType.Hand).size(), 0));
            priorCommanderDamage.put(id, (double) worstPrior);
            players.put(id, opponent);
        }
        if (threats.isEmpty()) {
            return null;
        }
        final MultiplayerThreatModel.Threat best = MultiplayerThreatModel.highestThreat(
                threats, ai.getLife(), priorCommanderDamage);
        return best == null ? null : players.get(best.id());
    }

    /** Conservative unblocked damage across both combat damage steps. */
    static long projectedUnblockedCombatDamage(final Card creature) {
        return Math.max(0L, (long) creature.getNetCombatDamage())
                * (creature.hasDoubleStrike() ? 2L : 1L);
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
