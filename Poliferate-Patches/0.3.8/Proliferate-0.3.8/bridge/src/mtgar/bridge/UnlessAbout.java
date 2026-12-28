// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;

/**
 * fb-0490 (Athreos, God of Passage: "Pay 3 life?" never said which creature had died, so with two of them nobody could choose):
 * the card that set off a trigger with an "unless you pay", when that card is what the trigger moves or changes.
 */
final class UnlessAbout {
    private UnlessAbout() {}

    /** That card as it is now, or null: not such a question, more than one card, the trigger's own card, or one this player may not see. */
    static Card of(Game game, SpellAbility sa, PlayerView viewer) {
        try {
            if (sa == null || !sa.hasParam("UnlessCost") || sa.getHostCard() == null) return null;
            String def = sa.getParamOrDefault("Defined", "");
            if (!def.startsWith("Triggered") && !def.startsWith("DelayTriggerRemembered")) return null;
            var cards = AbilityUtils.getDefinedCards(sa.getHostCard(), def, sa);
            if (cards.size() != 1 || cards.get(0).getId() == sa.getHostCard().getId()) return null;
            Card now = game.findById(cards.get(0).getId()), c = now != null ? now : cards.get(0);
            return CardView.get(c).canBeShownTo(viewer) ? c : null;
        } catch (RuntimeException e) {
            return null;   // the question as it was
        }
    }
}
