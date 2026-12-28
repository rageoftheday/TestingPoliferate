package forge.ai;

import java.util.List;

import forge.card.MagicColor;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardLists;
import forge.game.card.CounterEnumType;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostSacrifice;
import forge.game.mana.Mana;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;

/**
 * Proliferate (fb-0408, a Zuko deck): the red mana of firebending is gone when combat ends, and the AI let nearly all of it go, because
 * its abilities wait for the second main phase or the end of the turn. In the end of combat step what is left pays for an ability that
 * only helps: a card, a token, damage to every opponent, a counter. A land helps to pay only when everything in hand can still be cast without it.
 */
final class SmartBending {
    private SmartBending() { }

    /** The land this spell or ability makes a creature with haste: tapped for that very spell, it couldn't attack. */
    static boolean isEarthbent(final SpellAbility sa, final Card land) {
        return sa != null && sa.getApi() == ApiType.Earthbend && land.equals(sa.getTargetCard());
    }

    /** A creature that earthbends as it enters, with a land left to attack with: before combat. */
    static boolean earthbendsForAttack(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (!host.isCreature() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai)
                || CardLists.count(ai.getLandsInPlay(), l -> l.isUntapped() && !l.isCreature()) <= sa.getPayCosts().getTotalMana().getCMC()) {
            return false;
        }
        for (final Trigger t : host.getTriggers()) {
            if (t.getMode() == TriggerType.ChangesZone && "Card.Self".equals(t.getParam("ValidCard")) && "Battlefield".equals(t.getParam("Destination"))
                    && t.ensureAbility() != null && t.ensureAbility().getApi() == ApiType.Earthbend) {
                return true;
            }
        }
        return false;
    }

    /** Mana that lasts until end of combat, in the AI's own combat. */
    static int combatMana(final Player ai) {
        int n = 0;
        if (ai.getGame().getPhaseHandler().isPlayerTurn(ai) && ai.getGame().getPhaseHandler().inCombat()) {
            for (final Mana m : ai.getManaPool()) {
                n += m.isCombatMana() && m.getColor() == MagicColor.RED ? 1 : 0;
            }
        }
        return n;
    }

    /** The best use of the mana that is about to be lost, or null. Only asked when the AI has nothing else to do. */
    static SpellAbility spend(final Player ai, final List<SpellAbility> all) {
        if (!ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.COMBAT_END, ai) || !SmartAi.on(ai, SmartAi.BENDING)) {
            return null;
        }
        final int fire = combatMana(ai), mana = fire == 0 ? 0 : fire + spareLands(ai);
        SpellAbility best = null;
        int most = 0;
        for (final SpellAbility sa : mana == 0 ? List.<SpellAbility>of() : all) {
            if (!sa.isActivatedAbility() || sa.isManaAbility() || sa.usesTargeting() || !freeWith(sa, mana)) {
                continue;
            }
            sa.setActivatingPlayer(ai);
            final int worth = worth(ai, sa);
            if (worth > most && sa.canPlay() && ComputerUtilCost.canPayCost(sa, ai, false)) {
                best = sa;
                most = worth;
            }
        }
        return best;
    }

    /** Untapped lands that no card in hand needs in the second main phase. */
    private static int spareLands(final Player ai) {
        final int lands = CardLists.count(ai.getLandsInPlay(), l -> l.isUntapped() && !l.getManaAbilities().isEmpty());
        int dearest = 0;
        for (final Card c : ai.getCardsIn(ZoneType.Hand, ZoneType.Command)) {
            if (!c.isLand() && c.getCMC() <= lands && (c.isInZone(ZoneType.Hand) || c.isCommander())) {
                dearest = Math.max(dearest, c.getCMC());
            }
        }
        return lands - dearest;
    }

    /** Red or generic mana, not more than there is, and nothing else but tapping something that isn't a creature, or a Clue. */
    private static boolean freeWith(final SpellAbility sa, final int mana) {
        final ManaCost cost = sa.getPayCosts() == null || !sa.getPayCosts().hasManaCost() ? null : sa.getPayCosts().getTotalMana();
        if (cost == null || cost.countX() > 0 || cost.getCMC() == 0 || cost.getCMC() > mana) {
            return false;
        }
        for (final ManaCostShard shard : cost) {
            if (!shard.isRed() && shard != ManaCostShard.GENERIC) {
                return false;
            }
        }
        final Card host = sa.getHostCard();
        for (final CostPart part : sa.getPayCosts().getCostParts()) {
            final boolean clue = part instanceof CostSacrifice && part.payCostFromSource() && host.isToken() && host.getType().hasSubtype("Clue");
            if (!(part instanceof CostPartMana) && !clue && !(part.getClass() == forge.game.cost.CostTap.class && !host.isCreature())) {
                return false;
            }
        }
        return true;
    }

    private static int worth(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        final String who = sa.getParamOrDefault("Defined", "");
        final ApiType api = sa.getApi();
        if (api == ApiType.Draw) {
            return (who.isEmpty() || who.equals("You")) && ai.getCardsIn(ZoneType.Library).size() > 3 ? 50 : 0;
        }
        if (api == ApiType.Dig) {   // Zuko, Exiled Prince: the second main phase can still play it
            return "Exile".equals(sa.getParam("DestinationZone")) && who.equals("You") && sa.getSubAbility() != null && sa.getSubAbility().getApi() == ApiType.Effect
                    && ai.getCardsIn(ZoneType.Library).size() > 10 ? 45 : 0;
        }
        if (api == ApiType.Token) {
            return sa.getParamOrDefault("TokenOwner", "You").equals("You") ? 40 : 0;
        }
        if (api == ApiType.DealDamage || api == ApiType.LoseLife) {
            return who.equals("Player.Opponent") || who.equals("Opponent") ? 30 : 0;
        }
        if (api == ApiType.PutCounter && (who.isEmpty() || who.equals("Self"))) {
            final String kind = sa.getParamOrDefault("CounterType", "");
            if (kind.equals("CHARGE")) {
                return 35;
            }
            return kind.equals("P1P1") && host.isCreature() && host.canReceiveCounters(CounterEnumType.P1P1)
                    && AbilityUtils.calculateAmount(host, sa.getParamOrDefault("CounterNum", "1"), sa) > 0 ? 25 : 0;
        }
        return 0;
    }
}
