package forge.ai;

import forge.card.MagicColor;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostParser;
import forge.card.mana.ManaCostShard;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;

/**
 * Proliferate (smarter AI): two ways the AI threw its own cards, or the whole game, away.
 * Pact of Negation and its kind: cast for nothing, and at the next upkeep it couldn't pay and lost the game.
 * Shallow Grave, Goryo's Vengeance, Through the Breach and their kind: the creature has haste and is gone at the end of the
 * turn, and the AI brought it back in somebody else's turn, where it can't attack.
 * Portal Mage and its kind (fb-0466): it sends an attacker to somebody else only when it enters while attackers are declared,
 * and the AI cast it in answer to a creature spell.
 * Cosmic Spider-Man and its kind (GitHub 51): gives haste at the beginning of combat, and the AI cast its creatures after combat.
 */
final class SmartTiming {
    private SmartTiming() { }

    static boolean mustWait(final Player ai, final SpellAbility sa) {
        return SmartAi.on(ai, SmartAi.TIMING) && (cantPayAtUpkeep(ai, sa) || borrowedTooEarly(ai, sa) || keptForAnAttack(ai, sa));
    }

    /**
     * Will one of the AI's permanents give this creature haste at the beginning of combat, by a trigger that costs nothing and
     * whose condition is met now? To all of a kind (Cosmic Spider-Man) or to a target (Duke Ulder Ravengard; Halana and Alena).
     * Not what only shares a haste somebody already has (Odric).
     */
    static boolean getsHasteAtCombat(final Player ai, final Card creature) {
        if (!SmartAi.on(ai, SmartAi.TIMING)) {
            return false;
        }
        for (final Card giver : ai.getCardsIn(ZoneType.Battlefield)) {
            for (final Trigger t : giver.getTriggers()) {
                if (t.getMode() != TriggerType.Phase || !"BeginCombat".equals(t.getParam("Phase"))
                        || !"You".equals(t.getParamOrDefault("ValidPlayer", "You")) || !t.requirementsCheck(ai.getGame())) {
                    continue;
                }
                final SpellAbility root = t.ensureAbility();
                if (root == null || root.getPayCosts() != null && !root.getPayCosts().isFree()) {
                    continue;
                }
                String target = null;
                for (SpellAbility part = root; part != null; part = part.getSubAbility()) {
                    target = part.getParamOrDefault("ValidTgts", target);
                    if (!part.getParamOrDefault("KW", "").contains("Haste") || part.hasParam("SharedKeywordsZone")) {
                        continue;
                    }
                    final String who = part.getApi() == ApiType.PumpAll ? part.getParam("ValidCards")
                            : part.getApi() == ApiType.Pump && (part.hasParam("ValidTgts") || "Targeted".equals(part.getParam("Defined"))) ? target : null;
                    if (who != null && creature.isValid(who.split(","), ai, giver, part)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean cantPayAtUpkeep(final Player ai, final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() != ApiType.DelayedTrigger || !part.hasParam("Execute")) {
                continue;
            }
            final SpellAbility later = part.getAdditionalAbility("Execute");
            if (later == null || later.getApi() != ApiType.LosesGame || !later.hasParam("UnlessCost")) {
                continue;
            }
            final ManaCost cost;
            try {
                cost = new ManaCost(new ManaCostParser(later.getParam("UnlessCost")));
            } catch (RuntimeException e) {
                return false; // not a plain mana cost
            }
            final CardCollection sources = CardLists.filter(ai.getCardsIn(ZoneType.Battlefield), c -> !c.getManaAbilities().isEmpty());
            if (sources.size() < cost.getCMC()) {
                return true;
            }
            for (final byte color : MagicColor.WUBRG) {
                int need = 0;
                for (final ManaCostShard shard : cost) {
                    need += shard.isColor(color) && shard.isMonoColor() ? 1 : 0;
                }
                if (need > 0 && need > CardLists.count(sources, c -> c.canProduceColorMana(java.util.Set.of(MagicColor.toLongString(color))))) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * With flash and an ability for entering in the declare attackers step: kept until somebody attacks this AI. With one opponent
     * there is nobody else to send the attacker to, so it is just a creature; with a full hand it is played before the AI's own turn.
     */
    private static boolean keptForAnAttack(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        if (!sa.isSpell() || host == null || !host.isPermanent() || !host.hasKeyword(Keyword.FLASH) || ai.getOpponents().size() < 2
                || host.getTriggers().stream().noneMatch(t -> t.getMode() == TriggerType.ChangesZone && "Declare Attackers".equals(t.getParam("Phase"))
                        && "Battlefield".equals(t.getParam("Destination")) && "Card.Self".equals(t.getParam("ValidCard")))) {
            return false;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (ph.is(PhaseType.COMBAT_DECLARE_ATTACKERS) && ph.getCombat() != null && !ph.getCombat().getAttackersOf(ai).isEmpty()) {
            return false;
        }
        return !(ph.is(PhaseType.END_OF_TURN) && ai.equals(ai.getGame().getNextPlayerAfter(ph.getPlayerTurn()))
                && ai.getCardsIn(ZoneType.Hand).size() >= ai.getMaxHandSize());
    }

    private static boolean borrowedTooEarly(final Player ai, final SpellAbility sa) {
        boolean comes = false, leaves = false;
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            comes |= part.getApi() == ApiType.ChangeZone && "Battlefield".equals(part.getParam("Destination"));
            leaves |= part.hasParam("AtEOT") && String.valueOf(part.getParam("Keywords")).contains("Haste");
        }
        if (!comes || !leaves) {
            return false;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        return !ph.isPlayerTurn(ai) || ph.getPhase().isBefore(PhaseType.MAIN1) || ph.getPhase().isAfter(PhaseType.COMBAT_BEGIN);
    }
}
