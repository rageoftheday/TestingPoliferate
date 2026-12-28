// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import com.google.gson.JsonObject;

import forge.game.card.Card;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostSacrifice;
import forge.game.cost.CostTap;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * fb-0214, fb-0218 ("it's hard to determine how many lands I have untapped, and how much mana I could produce"): the most mana
 * the untapped permanents of a player can make now, one ability each: lands, artifacts, creatures without summoning sickness.
 * Only what costs nothing but a tap (or giving up the permanent itself, as a Treasure): a Signet counts what it adds, a card
 * that wants another creature or a discard counts nothing. Reads only; nothing is activated or changed.
 */
final class ReadyMana {
    private ReadyMana() {}

    /** "manaReady": only in a player's own view. */
    static void addTo(Player p, JsonObject pj) {
        try {
            int n = of(p);
            if (n > 0) pj.addProperty("manaReady", n);
        } catch (RuntimeException e) {
            // only a hint
        }
    }

    static int of(Player p) {
        long plain = 0, extra = 0;
        for (Card c : p.getCardsIn(ZoneType.Battlefield)) {
            if (c.isTapped()) continue;
            int best = 0, bestPaid = 0;
            for (SpellAbility ma : c.getManaAbilities()) {
                if (!simple(ma) || !ma.canPlay()) continue;
                int made = 0;
                for (SpellAbility part = ma; part != null; part = part.getSubAbility()) made += part.amountOfManaGenerated(true);
                int cost = ma.getPayCosts().hasManaCost() ? ma.getPayCosts().getTotalMana().getCMC() : 0;
                if (cost == 0) best = Math.max(best, made);
                else bestPaid = Math.max(bestPaid, made - cost);
            }
            if (best >= bestPaid) plain += best;
            else { plain += best; extra += bestPaid - best; }
        }
        return (int) Math.min(999_999, plain == 0 ? 0 : plain + extra);   // a Signet alone has nothing to pay it with
    }

    private static boolean simple(SpellAbility ma) {
        if (ma.getPayCosts() == null) return false;
        boolean once = false;
        for (CostPart part : ma.getPayCosts().getCostParts()) {
            if (part instanceof CostTap || part instanceof CostSacrifice && part.payCostFromSource()) once = true;
            else if (!(part instanceof CostPartMana) && !(part instanceof forge.game.cost.CostPayLife) && !(part instanceof forge.game.cost.CostDamage)) return false;
        }
        return once;
    }
}
