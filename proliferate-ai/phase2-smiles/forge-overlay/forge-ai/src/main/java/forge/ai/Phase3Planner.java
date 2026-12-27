package forge.ai;

import forge.game.GameType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.ai.simulation.ComboCatalog;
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
     * Uses Forge's next-turn attack eligibility check. In a duel only, credit
     * distinct, untapped, non-mana blockers that can safely absorb a simple
     * nontrampling attack. Multiplayer retains the conservative unblocked
     * budget; combat tricks, noncombat damage and attack choices remain uncertain.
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
        final boolean duel = ai.getOpponents().size() == 1 && ai.getGame().getRegisteredPlayers().size() == 2;
        for (final Player opponent : ai.getOpponents()) {
            final List<Card> attackers = new ArrayList<>();
            for (final Card creature : opponent.getCreaturesInPlay()) {
                if (creature.getNetCombatDamage() > 0
                        && ComputerUtilCombat.canAttackNextTurn(creature, ai)) {
                    attackers.add(creature);
                }
            }
            final long potentialDamage = duel ? duelPressureWithStableBlockers(ai, attackers)
                    : attackers.stream().mapToLong(Phase3Planner::projectedUnblockedCombatDamage)
                        .reduce(0L, Phase3Planner::saturatedAdd);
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
     * Limited duel-only survival estimate. Each existing blocker is credited at
     * most once. Do not assume a mana creature stays untapped after paying for
     * development, or that a trade, chump, menace block or trample is harmless.
     * This screens ramp only; actual blocking/assignment stays with Forge.
     */
    private static long duelPressureWithStableBlockers(final Player ai, final List<Card> attackers) {
        final List<Card> blockers = new ArrayList<>();
        for (final Card card : ai.getCreaturesInPlay()) {
            if (!card.isTapped() && !card.isPhasedOut() && card.getManaAbilities().isEmpty()
                    && card.getMustBlockCards().isEmpty()
                    && forge.game.combat.CombatUtil.canBlock(card)) {
                blockers.add(card);
            }
        }
        attackers.sort(java.util.Comparator.comparingLong(Phase3Planner::projectedUnblockedCombatDamage)
                .reversed().thenComparingInt(Card::getId));
        blockers.sort(java.util.Comparator.comparingInt(Card::getNetToughness).thenComparingInt(Card::getId));
        long damage = 0;
        for (final Card attacker : attackers) {
            final long projected = projectedUnblockedCombatDamage(attacker);
            Card shield = null;
            if (!attacker.hasKeyword(forge.game.keyword.Keyword.TRAMPLE)
                    && !attacker.hasKeyword(forge.game.keyword.Keyword.DEATHTOUCH)
                    && !attacker.hasKeyword(forge.game.keyword.Keyword.INFECT)
                    && !attacker.hasKeyword(forge.game.keyword.Keyword.WITHER)
                    && !forge.game.staticability.StaticAbilityAssignCombatDamageAsUnblocked.assignCombatDamageAsUnblocked(attacker)
                    && !forge.game.staticability.StaticAbilityAssignCombatDamageAsUnblocked.assignCombatDamageAsUnblocked(attacker, false)
                    && forge.game.combat.CombatUtil.canAttackerBeBlockedWithAmount(attacker, 1, ai)) {
                for (final Card blocker : blockers) {
                    if ((long) blocker.getNetToughness() - blocker.getDamage() > projected
                            && forge.game.combat.CombatUtil.canBlock(attacker, blocker)
                            && forge.game.combat.CombatUtil.getBlockCost(ai.getGame(), blocker, attacker) == null) {
                        shield = blocker;
                        break;
                    }
                }
            }
            if (shield == null) {
                damage = saturatedAdd(damage, projected);
            } else {
                blockers.remove(shield);
            }
        }
        return damage;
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
     * combat or a complete catalogued public battlefield combo. This is a public-information warning, not guaranteed combat:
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
            final double comboUrgency = visibleSeatComboUrgency(ai, opponent);
            if (incoming < ai.getLife() && worstPrior + worstCommander < 21 && comboUrgency == 0) {
                continue; // ordinary pressure does not override the legacy preference
            }
            final int manaSources = (int) opponent.getCardsIn(ZoneType.Battlefield).stream()
                    .filter(c -> !c.getManaAbilities().isEmpty()).count();
            // The combo signal comes only from complete, same-seat public battlefield
            // catalog entries. It is a threat warning, not proof of a winning line.
            threats.add(new MultiplayerThreatModel.Opponent(id, incoming, worstCommander, comboUrgency,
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

    /** Visible cards controlled by one opposing seat; no hand, library or cross-seat pooling. */
    private static List<Card> visibleSeatBattlefield(final Player ai, final Player opponent) {
        final List<Card> cards = new ArrayList<>();
        if (ai == null || opponent == null || !opponent.isInGame() || !opponent.isOpponentOf(ai)) {
            return cards;
        }
        for (Card card : opponent.getCardsIn(ZoneType.Battlefield)) {
            if (card.getController() == opponent && !card.isFaceDown() && !card.isPhasedOut()) {
                cards.add(card);
            }
        }
        return cards;
    }

    /** Catalog membership is only a conservative public threat signal, not an executable combo proof. */
    public static double visibleSeatComboUrgency(final Player ai, final Player opponent) {
        final List<Card> cards = visibleSeatBattlefield(ai, opponent);
        if (cards.size() < 2) {
            return 0;
        }
        double urgency = 0;
        for (ComboCatalog.Entry entry : ComboCatalog.assembledBy(cards)) {
            urgency = Math.max(urgency, entry.type == ComboCatalog.Type.WIN ? 1.0 : 0.65);
        }
        return urgency;
    }

    /**
     * A face-up normal permanent spell would add the last missing slot of a
     * catalogued WIN entry to its caster's own already-visible battlefield.
     * Do not combine hands, graveyards, other stack objects, opposing seats,
     * or even an already assembled combo. This is not proof of execution.
     * The caller separately verifies legal counter targeting and payment.
     */
    public static boolean wouldCompleteVisibleWinningCombo(
            final Player ai, final forge.game.spellability.SpellAbility spell) {
        if (ai == null || spell == null || !spell.isSpell() || spell.isCopied()
                || spell.isCastFaceDown() || spell.usesTargeting()
                || (spell.getApi() != forge.game.ability.ApiType.PermanentCreature
                    && spell.getApi() != forge.game.ability.ApiType.PermanentNoncreature)) {
            return false;
        }
        final Player caster = spell.getActivatingPlayer();
        final Card card = spell.getHostCard();
        if (caster == null || !caster.isInGame() || !caster.isOpponentOf(ai)
                || card == null || card.isFaceDown() || !ComboCatalog.isWinComboPiece(card)) {
            return false;
        }
        final List<Card> board = visibleSeatBattlefield(ai, caster);
        if (board.isEmpty() || board.contains(card)) {
            return false;
        }
        final List<ComboCatalog.Entry> before = ComboCatalog.assembledBy(board);
        board.add(card);
        return ComboCatalog.assembledBy(board).stream().anyMatch(entry ->
                entry.type == ComboCatalog.Type.WIN && !before.contains(entry));
    }

    /** True only if removing this visible card would break a complete same-seat catalog entry. */
    public static boolean isVisibleComboBreakingTarget(final Player ai, final Card card) {
        if (card == null || card.getController() == null) {
            return false;
        }
        final List<Card> cards = visibleSeatBattlefield(ai, card.getController());
        if (!cards.contains(card)) {
            return false;
        }
        final List<ComboCatalog.Entry> before = ComboCatalog.assembledBy(cards);
        if (before.isEmpty()) {
            return false;
        }
        cards.remove(card);
        final List<ComboCatalog.Entry> after = ComboCatalog.assembledBy(cards);
        return before.stream().anyMatch(entry -> !after.contains(entry));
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
