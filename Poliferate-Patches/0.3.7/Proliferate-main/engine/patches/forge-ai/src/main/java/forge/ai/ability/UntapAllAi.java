package forge.ai.ability;

import forge.ai.AiAbilityDecision;
import forge.ai.AiPlayDecision;
import forge.ai.SpellAbilityAi;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

public class UntapAllAi extends SpellAbilityAi {
    // Runs inside SpellAbilityAi.canPlay, so restrictions, phase/AILogic, runaway, cost (willPayCosts) and condition checks still apply
    @Override
    protected AiAbilityDecision checkApiLogic(Player aiPlayer, SpellAbility sa) {
        final Card source = sa.getHostCard();

        final AbilitySub abSub = sa.getSubAbility();
        if (abSub == null && !sa.isSpell()) {
            // activated abilities without a sub-ability (e.g. Beledros Witherbloom, Patron of the Orochi) keep the
            // previous behavior: they need a strategic evaluation, not just "at least one matching permanent is tapped"
            return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }
        if (abSub != null && ApiType.AddPhase == abSub.getApi()
                && source.getGame().getPhaseHandler().getPhase().isBefore(PhaseType.COMBAT_END)) {
            return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }
        if (abSub != null && ApiType.GainControl == abSub.getApi() && abSub.hasParam("AllValid") && "EOT".equals(abSub.getParam("LoseControl"))) {
            return borrowsEverything(aiPlayer);
        }
        // Also consider spells without a sub-ability (e.g. Dramatic Reversal): previously the AI never cast them
        CardCollectionView list = CardLists.filter(aiPlayer.getGame().getCardsIn(ZoneType.Battlefield), CardPredicates.TAPPED);
        final String valid = sa.getParamOrDefault("ValidCards", "");
        list = CardLists.getValidCards(list, valid, source.getController(), source, sa);
        // don't untap if only opponent benefits
        if (list.anyMatch(CardPredicates.isControlledByAnyOf(aiPlayer.getYourTeam()))) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }
        return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }

    /**
     * Proliferate (fb-0326): Insurrection untaps all creatures and takes them for the turn. Nobody has a blocker left, so it is cast before
     * combat when that attack kills an opponent, or when the others lose the use of a real army for it.
     */
    private static AiAbilityDecision borrowsEverything(final Player ai) {
        if (!ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai)) {
            return new AiAbilityDecision(0, AiPlayDecision.AnotherTime);
        }
        int theirs = 0;
        int own = 0;
        for (final Card c : ai.getGame().getCardsIn(ZoneType.Battlefield)) {
            if (!c.isCreature() || c.getNetCombatDamage() <= 0 || c.hasKeyword(Keyword.DEFENDER)) {
                continue;
            }
            if (c.getController().isOpponentOf(ai)) {
                theirs += c.getNetCombatDamage();
            } else if (c.getController().equals(ai)) {
                own += c.getNetCombatDamage();
            }
        }
        if (theirs > 0 && (theirs + own >= ai.getOpponentsSmallestLifeTotal() || theirs >= 12)) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }
        return new AiAbilityDecision(0, AiPlayDecision.AnotherTime);
    }

    @Override
    protected AiAbilityDecision doTriggerNoCost(Player aiPlayer, SpellAbility sa, boolean mandatory) {
        Card source = sa.getHostCard();

        if (sa.hasParam("ValidCards")) {
            String valid = sa.getParam("ValidCards");
            CardCollectionView list = CardLists.filter(aiPlayer.getGame().getCardsIn(ZoneType.Battlefield), CardPredicates.TAPPED);
            list = CardLists.getValidCards(list, valid, source.getController(), source, sa);
            return (mandatory || !list.isEmpty()) ? new AiAbilityDecision(100, AiPlayDecision.WillPlay) : new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }

        return mandatory ? new AiAbilityDecision(100, AiPlayDecision.WillPlay) : new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
    }
}
