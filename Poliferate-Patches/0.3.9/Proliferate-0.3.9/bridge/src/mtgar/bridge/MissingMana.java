package mtgar.bridge;

import forge.card.MagicColor;
import forge.card.mana.ManaAtom;
import forge.game.card.Card;
import forge.game.mana.ManaCostBeingPaid;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Which color is missing when one mana more would pay (fb-0665: {C}{W}{U}{B}{R}{G} with Hidden Lair as the only source of {C} and of {U}: eleven lands,
 * and the page said only "Not enough mana"). Said only when ChainPay is sure: the cost can't be paid now, and one mana of exactly these colors more
 * would pay it. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
 */
final class MissingMana {
    private MissingMana() {}

    private static final int[] ATOMS = { ManaAtom.WHITE, ManaAtom.BLUE, ManaAtom.BLACK, ManaAtom.RED, ManaAtom.GREEN, ManaAtom.COLORLESS };
    private static final String[] NAMES = { MagicColor.Constant.WHITE, MagicColor.Constant.BLUE, MagicColor.Constant.BLACK, MagicColor.Constant.RED, MagicColor.Constant.GREEN, "colorless" };

    /** colors: "blue or colorless"; only = the one source that makes them all, one at a time (null: none, or more than one). */
    record Need(String colors, Card only) {
        /** "you are 1 blue or colorless mana short. Hidden Lair can only make one of them" */
        String words() { return "you are 1 " + colors + " mana short" + (only == null ? "" : ". " + only.getName() + " can only make one of them"); }
    }

    /** null = not sure, more than one mana is missing, or any mana would do. */
    static Need of(SpellAbility sa, Player player, ManaCostBeingPaid cost) {
        if (!ChainPay.ENABLED || cost == null) return null;
        try {
            ChainPay.Board b = ChainPay.board(player);
            if (ChainPay.check(b, sa, player, new ManaCostBeingPaid(cost)).verdict() != ChainPay.Verdict.NO) return null;
            int mask = 0;
            List<String> names = new ArrayList<>();
            for (int i = 0; i < ATOMS.length; i++) {
                ChainPay.Unit one = new ChainPay.Unit(ATOMS[i], false, null, null, null);
                b.pool.add(one);
                ChainPay.Verdict v = ChainPay.check(b, sa, player, new ManaCostBeingPaid(cost)).verdict();
                b.pool.remove(one);
                if (v == ChainPay.Verdict.UNKNOWN) return null;
                if (v == ChainPay.Verdict.YES) { mask |= ATOMS[i]; names.add(NAMES[i]); }
            }
            if (names.isEmpty() || names.size() > 3) return null;
            return new Need(BridgeController.andList(names).replace(" and ", " or "), names.size() < 2 ? null : only(b, mask));
        } catch (RuntimeException e) {
            return null;   // only words
        }
    }

    /** The one card that makes all of these, one mana at a time, when nothing else makes any of them. */
    private static Card only(ChainPay.Board b, int mask) {
        for (ChainPay.Unit u : b.pool) if ((u.mask & mask) != 0) return null;
        Card found = null;
        for (Map.Entry<Card, List<ChainPay.Opt>> e : b.byCard.entrySet()) {
            int makes = 0;
            for (ChainPay.Opt o : e.getValue()) {
                int of = 0;
                for (ChainPay.Unit u : o.out) of |= u.mask & mask;
                if (of != 0 && (o.out.size() > 1 || o.paid() || o.tapsAnother)) return null;
                makes |= of;
            }
            if (makes == 0) continue;
            if (found != null || makes != mask) return null;
            found = e.getKey();
        }
        return found;
    }

    /** The same for the rest of an open payment. */
    static Need of(forge.gamemodes.match.input.InputPayMana input) {
        try {
            if (!(AutoPay.field(input, "manaCost") instanceof ManaCostBeingPaid cost) || !(AutoPay.field(input, "saPaidFor") instanceof SpellAbility sa)
                    || !(AutoPay.field(input, "player") instanceof Player p) || AutoPlans.converts(input)) return null;
            return of(sa, p, cost);
        } catch (RuntimeException e) {
            return null;
        }
    }
}
