package forge.ai.ability;

import forge.ai.AiAbilityDecision;
import forge.ai.AiPlayDecision;
import forge.ai.SpellAbilityAi;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.player.PlayerActionConfirmMode;
import forge.game.player.PlayerCollection;
import forge.game.player.PlayerPredicates;
import forge.game.spellability.SpellAbility;

import java.util.Collection;
import java.util.Map;

public class ChangeCombatantsAi extends SpellAbilityAi {
    /* (non-Javadoc)
     * @see forge.card.abilityfactory.SpellAiLogic#canPlayAI(forge.game.player.Player, java.util.Map, forge.card.spellability.SpellAbility)
     */
    @Override
    protected AiAbilityDecision canPlay(Player aiPlayer, SpellAbility sa) {
        // TODO: Extend this if possible for cards that have this as an activated ability
        return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }

    @Override
    protected AiAbilityDecision doTriggerNoCost(Player aiPlayer, SpellAbility sa, boolean mandatory) {
        if (reselects(sa) && sa.usesTargeting()) {
            if (sendAway(aiPlayer, sa)) {
                return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
            }
            if (!mandatory || sa.getMinTargets() > 0) {
                return new AiAbilityDecision(0, AiPlayDecision.TargetingFailed);
            }
        }
        if (mandatory) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }
        return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }

    /** Proliferate (fb-0466): "you may reselect which player or permanent target attacking creature is attacking" (Portal Mage, Tuvok). */
    private static boolean reselects(final SpellAbility sa) {
        return "True".equals(sa.getParam("Attacking"));
    }

    /** Targets the biggest creatures that attack this AI, if there is another opponent they can be sent to. */
    private static boolean sendAway(final Player ai, final SpellAbility sa) {
        final Combat combat = ai.getGame().getCombat();
        sa.resetTargets();
        if (combat == null || combat.getDefenders().stream().noneMatch(d -> d instanceof Player && ((Player) d).isOpponentOf(ai))) {
            return false;
        }
        final CardCollection attackers = new CardCollection(combat.getAttackersOf(ai));
        CardLists.sortByPowerDesc(attackers);
        for (final Card c : attackers) {
            if (sa.getTargets().size() < sa.getMaxTargets() && sa.canTarget(c)) {
                sa.getTargets().add(c);
            }
        }
        return !sa.getTargets().isEmpty();
    }

    /* (non-Javadoc)
     * @see forge.card.abilityfactory.SpellAiLogic#chkAIDrawback(java.util.Map, forge.card.spellability.SpellAbility, forge.game.player.Player)
     */
    @Override
    public AiAbilityDecision chkDrawback(Player aiPlayer, SpellAbility sa) {
        final String logic = sa.getParamOrDefault("AILogic", "");

        if (logic.equals("WeakestOppExceptCtrl")) {
            PlayerCollection targetableOpps = aiPlayer.getOpponents();
            targetableOpps.remove(sa.getHostCard().getController());
            if (targetableOpps.isEmpty()) {
                return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
            }
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }

        return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }

    @Override
    public boolean confirmAction(Player player, SpellAbility sa, PlayerActionConfirmMode mode, String message, Map<String, Object> params) {
        return true; // to the weakest opponent, see chooseSingleEntity
    }

    @Override
    public <T extends GameEntity> T chooseSingleEntity(Player ai, SpellAbility sa, Collection<T> options, boolean isOptional, Player targetedPlayer, Map<String, Object> params) {
        PlayerCollection targetableOpps = new PlayerCollection();
        for (GameEntity p : options) {
            if (p instanceof Player && !p.equals(sa.getHostCard().getController())) {
                Player pp = (Player)p;
                if (pp.isOpponentOf(ai)) {
                    targetableOpps.add(pp);
                }
            }
        }

        // Proliferate (fb-0466): the player isn't a target here, so nobody is left out for not being one
        Player weakestTargetableOpp = (reselects(sa) ? targetableOpps : targetableOpps.filter(PlayerPredicates.isTargetableBy(sa)))
                .min(PlayerPredicates.compareByLife());

        return (T)weakestTargetableOpp;
    }
}
