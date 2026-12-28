package forge.ai;

import java.util.Comparator;

import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate (0.3.6): when to use the abilities of marked permanents the AI may play ({@link SmartCasts}), by what they do. Who puts
 * a deck on an AI seat to try it out wants to see its cards work, not only lie there.
 */
final class SmartAbilities {
    private SmartAbilities() { }

    /** null = no rule for it here. */
    static Boolean decide(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        switch (host.getName()) {
            case "Scroll Rack":
                return ai.getGame().getStack().isEmpty() && ph.is(PhaseType.MAIN1, ai) && surplus(ai).size() >= 2 && ai.getCardsIn(ZoneType.Library).size() > 10;
            case "Isochron Scepter":
                return imprinted(ai, sa);
            case "Lady Evangela": case "Labyrinth of Skophos":
                return stopOne(ai, sa);
            case "Vanishing":
                return ai.getGame().getStack().isEmpty() && host.getEnchantingCard() != null && host.getEnchantingCard().getController().isOpponentOf(ai)
                        && ph.is(PhaseType.COMBAT_BEGIN, host.getEnchantingCard().getController()) && CombatUtil.canAttack(host.getEnchantingCard(), ai);
            case "Mirror Entity":
                return bigTeam(ai, sa, ComputerUtilMana.determineLeftoverMana(sa, ai, false), true, false);
            case "Jolrael, Mwonvuli Recluse":
                return bigTeam(ai, sa, ai.getCardsIn(ZoneType.Hand).size(), false, false);
            case "Inkfathom Witch":
                return bigTeam(ai, sa, 4, false, true);
            case "Mirage Mirror": case "Mirror of the Forebears":
                return becomes(ai, sa);
            case "Dauntless Escort": case "Cauldron of Souls":
                return savesTeam(ai, sa);
            case "Command Beacon": case "Netherborn Altar":
                return taxFree(ai, sa);
            case "Brass Squire":
                return attach(ai, sa);
            case "Immovable Rod":
                return holds(ai, sa);
            case "Ghoulcaller Gisa":
                return zombies(ai, sa);
            default:
                return SmartReturns.ability(ai, sa);
        }
    }

    // ------------------------------------------------------------------ cards in hand

    /** What Scroll Rack puts back: lands it has enough of, and what it can't cast for a long time. */
    static CardCollection surplus(final Player ai) {
        final int lands = ai.getLandsInPlay().size();
        final CardCollection out = new CardCollection();
        int keep = lands >= 7 ? 0 : 1;
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (c.isLand() ? keep-- <= 0 : c.getCMC() > lands + 3) {
                out.add(c);
            }
        }
        return out;
    }

    /** For the choice while Scroll Rack resolves; null = not this card. */
    static CardCollection puts(final Player ai, final SpellAbility sa, final CardCollectionView from) {
        return sa == null || sa.getHostCard() == null || !"Scroll Rack".equals(sa.getHostCard().getName()) || !SmartCasts.ignoresMark(ai, sa) || sa.getApi() != ApiType.ChangeZone
                ? null : CardLists.filter(surplus(ai), from::contains);
    }

    /** Isochron Scepter: when the AI would cast the imprinted instant now if it were in its hand. */
    private static boolean imprinted(final Player ai, final SpellAbility sa) {
        for (final Card c : sa.getHostCard().getImprintedCards()) {
            final SpellAbility spell = c.getFirstSpellAbility() == null ? null : c.getFirstSpellAbility().copy(ai);
            if (spell == null || spell.getApi() == ApiType.Counter) {
                continue;
            }
            spell.setActivatingPlayer(ai);
            if (((PlayerControllerAi) ai.getController()).getAi().canPlaySa(spell) == AiPlayDecision.WillPlay || SmartAny.goodNow(ai, spell)) {
                return true;
            }
        }
        return false;
    }

    /** The spell from its own Isochron Scepter, with targets chosen by {@link SmartAny}. */
    static boolean fromScepter(final Player ai, final SpellAbility spell) {
        return ai.getCardsIn(ZoneType.Battlefield).anyMatch(c -> "Isochron Scepter".equals(c.getName()) && SmartCasts.PLAYS.contains(c.getName()) && SmartAi.on(ai, SmartAi.CASTS)
                && c.getImprintedCards().anyMatch(i -> i.getName().equals(spell.getHostCard().getName()))) && SmartAny.worthIt(ai, spell);
    }

    // ------------------------------------------------------------------ combat

    /** The attacker that would hurt it the most deals no damage, or the creature that would kill one of its own. */
    private static boolean stopOne(final Player ai, final SpellAbility sa) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final Combat combat = ai.getGame().getCombat();
        if (combat == null || !ai.getGame().getStack().isEmpty() || !ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS)) {
            return false;
        }
        sa.resetTargets();
        Card best = null;
        int most = 0;
        for (final Card c : ai.getOpponents().getCreaturesInPlay()) {
            if (!sa.canTarget(c)) {
                continue;
            }
            int gain = combat.isAttacking(c, ai) && combat.isUnblocked(c) ? 20 * c.getNetCombatDamage() : 0;
            if (combat.isAttacking(c) || combat.isBlocking(c)) {
                for (final Card own : combat.isAttacking(c) ? combat.getBlockers(c) : combat.getAttackersBlockedBy(c)) {
                    gain += own.getController() == ai && c.getNetCombatDamage() >= own.getLethalDamage() ? ComputerUtilCard.evaluateCreature(own) / 2 : 0;
                }
            }
            if (gain > most) {
                most = gain;
                best = c;
            }
        }
        return best != null && most >= 60 && sa.getTargets().add(best);
    }

    /** All its creatures become X/X, after the blocks: it wins, or what got through hits for much more. */
    private static boolean bigTeam(final Player ai, final SpellAbility sa, final int x, final boolean setsX, final boolean everybodys) {
        final Combat combat = ai.getGame().getCombat();
        if (combat == null || x < 1 || !ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.COMBAT_DECLARE_BLOCKERS, ai)) {
            return false;
        }
        int more = 0;
        boolean wins = false;
        for (final Player rival : ai.getOpponents()) {
            int hits = 0;
            for (final Card c : combat.getAttackersOf(rival)) {
                if (combat.isUnblocked(c)) {
                    hits += x;
                    more += x - c.getNetCombatDamage();
                }
            }
            wins |= hits >= rival.getLife() && more > 0;
        }
        if (!everybodys) { // its blocked ones: bigger or smaller too
            for (final Card c : CardLists.filter(combat.getAttackers(), a -> a.getController() == ai && !combat.isUnblocked(a))) {
                more += x > c.getNetPower() && x > c.getNetToughness() ? 2 : x < c.getNetToughness() ? -3 : 0;
            }
        }
        if (!wins && more < 5) {
            return false;
        }
        if (setsX) {
            sa.setXManaCostPaid(x);
        }
        return true;
    }

    /** A mirror that isn't new this turn becomes the biggest creature before its attack. */
    private static boolean becomes(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (!ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai) || host.isTapped() || host.isCreature() || host.isSick() || host.isFirstTurnControlled()) {
            return false;
        }
        sa.resetTargets();
        final Card best = ComputerUtilCard.getBestCreatureAI(CardLists.filter(CardLists.getTargetableCards(ai.getGame().getCardsIn(ZoneType.Battlefield), sa),
                c -> c.isCreature() && c.getNetCombatDamage() >= 3 && !(c.getType().isLegendary() && c.getController() == ai)));
        return best != null && sa.getTargets().add(best);
    }

    /** Indestructible or persist when a wipe is on the stack, or when its creatures die in this combat. */
    private static boolean savesTeam(final Player ai, final SpellAbility sa) {
        final SpellAbility top = ai.getGame().getStack().isEmpty() ? null : ai.getGame().getStack().peekAbility();
        final boolean wipe = top != null && top.getActivatingPlayer() != null && top.getActivatingPlayer().isOpponentOf(ai) && (top.getApi() == ApiType.DestroyAll || top.getApi() == ApiType.DamageAll);
        final boolean fight = top == null && ai.getGame().getCombat() != null && ai.getGame().getPhaseHandler().is(PhaseType.COMBAT_DECLARE_BLOCKERS);
        if (!wipe && !fight) {
            return false;
        }
        final CardCollection doomed = CardLists.filter(ai.getCreaturesInPlay(), c -> c != sa.getHostCard() && !c.isToken() && ComputerUtil.predictCreatureWillDieThisTurn(ai, c, null));
        if (!sa.usesTargeting()) {
            return doomed.size() >= 2;
        }
        sa.resetTargets();
        for (final Card c : doomed) {
            if (sa.canTarget(c) && sa.canAddMoreTarget()) {
                sa.getTargets().add(c);
            }
        }
        return !doomed.isEmpty() && !sa.getTargets().isEmpty() && sa.isTargetNumberValid();
    }

    // ------------------------------------------------------------------ the rest

    /** The commander costs four more by now, and from its hand it could be cast with the mana it has. */
    private static boolean taxFree(final Player ai, final SpellAbility sa) {
        if (!ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai) || "Netherborn Altar".equals(sa.getHostCard().getName()) && ai.getLife() < 16) {
            return false;
        }
        final int mana = ComputerUtilMana.getAvailableManaEstimate(ai, false) - (sa.getHostCard().isLand() ? 1 : 0);
        return ai.getCardsIn(ZoneType.Command).anyMatch(c -> c.isCommander() && ai.getCommanderCast(c) >= 2 && c.getCMC() <= mana && c.getCMC() + 2 * ai.getCommanderCast(c) > mana);
    }

    private static boolean attach(final Player ai, final SpellAbility sa) {
        final SpellAbility to = sa.getSubAbility();
        if (to == null || !to.usesTargeting() || !ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai)) {
            return false;
        }
        sa.resetTargets();
        to.setActivatingPlayer(ai);
        to.resetTargets();
        final Card gear = CardLists.filter(CardLists.getTargetableCards(ai.getCardsIn(ZoneType.Battlefield), sa), c -> c.isEquipment() && !c.isEquipping()).stream()
                .max(Comparator.comparingInt(Card::getCMC)).orElse(null);
        final Card on = gear == null || !sa.getTargets().add(gear) ? null : ComputerUtilCard.getBestCreatureAI(CardLists.filter(CardLists.getTargetableCards(ai.getCreaturesInPlay(), to),
                c -> c != sa.getHostCard() && CombatUtil.canAttack(c)));
        return on != null && to.getTargets().add(on);
    }

    private static boolean holds(final Player ai, final SpellAbility sa) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (!ai.getGame().getStack().isEmpty() || !ph.is(PhaseType.MAIN2, ai)) {
            return false;
        }
        sa.resetTargets();
        final Card best = ComputerUtilCard.getBestCreatureAI(CardLists.getTargetableCards(ai.getOpponents().getCreaturesInPlay(), sa));
        return best != null && ComputerUtilCard.evaluateCreature(best) >= 180 && sa.getTargets().add(best);
    }

    /** Ghoulcaller Gisa: a creature with three or more power for as many Zombies. */
    private static boolean zombies(final Player ai, final SpellAbility sa) {
        return ai.getGame().getStack().isEmpty() && (ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai) || ai.getGame().getPhaseHandler().is(PhaseType.MAIN2, ai)) && zombieFood(ai, sa) != null;
    }

    static Card zombieFood(final Player ai, final SpellAbility sa) {
        return sa == null || sa.getHostCard() == null || !"Ghoulcaller Gisa".equals(sa.getHostCard().getName()) || sa.isSpell() || !SmartCasts.ignoresMark(ai, sa) ? null
                : CardLists.filter(ai.getCreaturesInPlay(), c -> c != sa.getHostCard() && c.getNetPower() >= 3 && !c.isCommander() && c.canBeSacrificedBy(sa, false)
                && 130 * Math.min(c.getNetPower(), 10) > ComputerUtilCard.evaluateCreature(c) + 60).stream()
                .max(Comparator.comparingInt((Card c) -> 130 * c.getNetPower() - ComputerUtilCard.evaluateCreature(c))).orElse(null);
    }
}
