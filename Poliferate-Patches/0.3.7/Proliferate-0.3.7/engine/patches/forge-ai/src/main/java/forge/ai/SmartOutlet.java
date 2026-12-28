package forge.ai;

import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostSacrifice;
import forge.game.cost.CostTap;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate (0.3.6): "Sacrifice a creature: do something" on a card whose mark the AI ignores (Goblin Bombardment, Altar of Dementia,
 * Viscera Seer). A creature that is lost anyway pays for it at any time; a healthy one only for a win or for a clearly better creature.
 */
final class SmartOutlet {
    /** How much more the creature it kills must be worth than the one it gives up (evaluateCreature: a plain 2/2 is about 150). */
    private static final int GAIN = 40;

    private SmartOutlet() { }

    /** null = not such an ability; else whether to use it now, with its target chosen. */
    static Boolean decide(final Player ai, final SpellAbility sa) {
        if (!sa.isActivatedAbility() || sa.isManaAbility() || "Ghoulcaller Gisa".equals(sa.getHostCard().getName()) || !SmartCasts.ignoresMark(ai, sa)) {
            return null;
        }
        final CostSacrifice cost = creatureCost(sa);
        if (cost == null) {
            return null;
        }
        final Card host = sa.getHostCard();
        CardCollection own = CardLists.getValidCards(ai.getCreaturesInPlay(), cost.getType().split(";"), ai, host, sa);
        own = CardLists.filter(own, CardPredicates.canBeSacrificedBy(sa, false));
        if (own.isEmpty()) {
            return false;
        }
        final boolean lost = lost(ai, sa, own) != null;
        if (sa.getApi() == ApiType.DealDamage) {
            return damage(ai, sa, own, lost);
        }
        if (sa.getApi() == ApiType.Mill && sa.usesTargeting()) {
            return mill(ai, sa, own, lost);
        }
        if (!lost) {
            return false;
        }
        return sa.getApi() == ApiType.Scry ? Boolean.TRUE : null; // the rest is judged as any other ability, now that the cost is nothing
    }

    /** Of these, the creature to give up first because the AI loses it anyway: it would die now, or a stolen one goes back this turn. */
    static Card lost(final Player ai, final SpellAbility sa, final CardCollection own) {
        final forge.game.phase.PhaseHandler ph = ai.getGame().getPhaseHandler();
        final boolean goesBack = ph.isPlayerTurn(ai) && ph.getPhase().isAfter(forge.game.phase.PhaseType.COMBAT_DAMAGE);
        final boolean danger = ph.inCombat() || !ai.getGame().getStack().isEmpty(); // else nothing threatens it: no need to ask for each
        if (!goesBack && !danger) {
            return null;
        }
        return ComputerUtilCard.getWorstCreatureAI(CardLists.filter(own, c -> goesBack && c.getOwner() != ai && "6".equals(c.getSVar("SacMe"))
                || danger && dies(ai, c)));
    }

    /** Asked without the ability: named, only what could save the creature counts as a threat. A blocker that kills its attacker stays. */
    private static boolean dies(final Player ai, final Card c) {
        final forge.game.combat.Combat combat = ai.getGame().getCombat();
        return ComputerUtil.predictCreatureWillDieThisTurn(ai, c, null) && !ComputerUtilCombat.willOpposingCreatureDieInCombat(ai, c, combat)
                && !ComputerUtilCombat.isDangerousToSacInCombat(ai, c, combat);
    }

    /** For the payment: the creature {@link #decide} had in mind, or null = as usual. */
    static Card pays(final Player ai, final SpellAbility sa, final CardCollection choices) {
        final Card given = SmartMore.sacrifices(ai, sa);
        if (given != null && choices.contains(given)) {
            return given;
        }
        final Card food = SmartAbilities.zombieFood(ai, sa);
        if (food != null && choices.contains(food)) {
            return food;
        }
        return sa == null || !sa.isActivatedAbility() || sa.isManaAbility() || choices.isEmpty() || !SmartCasts.ignoresMark(ai, sa) || creatureCost(sa) == null
                ? null : lost(ai, sa, CardLists.filter(choices, CardPredicates.CREATURES));
    }

    /** Exactly one creature (of a type perhaps) as the cost, besides mana and tapping. */
    private static CostSacrifice creatureCost(final SpellAbility sa) {
        CostSacrifice found = null;
        for (final CostPart part : sa.getPayCosts().getCostParts()) {
            if (part instanceof CostSacrifice sac && !sac.payCostFromSource() && "1".equals(sac.getAmount()) && sac.getType().startsWith("Creature")) {
                found = sac;
            } else if (!(part instanceof CostPartMana || part instanceof CostTap)) {
                return null;
            }
        }
        return found;
    }

    private static Boolean damage(final Player ai, final SpellAbility sa, final CardCollection own, final boolean lost) {
        final String amount = sa.getParamOrDefault("NumDmg", "");
        if (!sa.usesTargeting() || !amount.matches("\\d{1,2}")) {
            return lost ? null : false;
        }
        final int damage = Integer.parseInt(amount);
        final boolean quiet = ai.getGame().getStack().isEmpty(); // one at a time: what is on the stack isn't counted yet
        final boolean again = !sa.getPayCosts().hasTapCost() && sa.getPayCosts().getTotalMana().isZero();
        sa.resetTargets();
        Player weakest = null;
        for (final Player rival : ai.getOpponents()) {
            if (sa.canTarget(rival) && rival.canLoseLife() && !rival.cantLoseForZeroOrLessLife()) {
                if (quiet && rival.getLife() <= damage * (again ? own.size() : 1)) {
                    return sa.getTargets().add(rival);
                }
                if (weakest == null || rival.getLife() < weakest.getLife()) {
                    weakest = rival;
                }
            }
        }
        final Card kill = ComputerUtilCard.getBestCreatureAI(CardLists.filter(CardLists.getTargetableCards(ai.getOpponents().getCreaturesInPlay(), sa),
                c -> ComputerUtilCombat.getEnoughDamageToKill(c, damage, sa.getHostCard(), false) <= damage && !ComputerUtil.predictCreatureWillDieThisTurn(ai, c, sa)));
        if (kill != null && (lost || quiet && better(ai, sa, kill))) {
            return sa.getTargets().add(kill);
        }
        return lost && weakest != null && sa.getTargets().add(weakest);
    }

    /** What it kills is worth clearly more than what the AI would give up for it. */
    private static boolean better(final Player ai, final SpellAbility sa, final Card kill) {
        final CardCollection given = ComputerUtil.chooseSacrificeType(ai, creatureCost(sa).getType(), sa, null, false, 1, null); // as the payment itself chooses
        return given != null && !given.isEmpty() && !given.getFirst().isCommander()
                && ComputerUtilCard.evaluateCreature(kill) >= ComputerUtilCard.evaluateCreature(given.getFirst()) + GAIN;
    }

    private static Boolean mill(final Player ai, final SpellAbility sa, final CardCollection own, final boolean lost) {
        sa.resetTargets();
        Player smallest = null;
        for (final Player rival : ai.getOpponents()) {
            if (sa.canTarget(rival) && (smallest == null || rival.getCardsIn(ZoneType.Library).size() < smallest.getCardsIn(ZoneType.Library).size())) {
                smallest = rival;
            }
        }
        if (smallest == null) {
            return false;
        }
        final int library = smallest.getCardsIn(ZoneType.Library).size();
        int all = 0;
        for (final Card c : own) {
            all += "Sacrificed$CardPower".equals(sa.getSVar("X")) ? Math.max(0, c.getNetPower())
                    : AbilityUtils.calculateAmount(sa.getHostCard(), sa.getParamOrDefault("NumCards", "0"), sa);
        }
        final boolean decks = ai.getGame().getStack().isEmpty() && library > 0 && all >= library && !sa.getPayCosts().hasTapCost();
        return (lost || decks) && library > 0 && sa.getTargets().add(smallest);
    }
}
