package mtgar.bridge;

import com.google.gson.JsonObject;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.keyword.KeywordInterface;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.trigger.Trigger;

/**
 * fb-0380 (issue 36: two opponents' Grothama, All-Devouring let your attacking Feather fight them; both questions said "Use Feather,
 * the Redeemed's ability?"): the card a triggered ability comes from when another card gave it to the one that has it (an Aura, an
 * Equipment, "Other creatures have ..."). Questions, the stack and the trigger order name it and its player.
 */
final class Granted {
    private Granted() {}

    /** The card that gives this triggered ability to its host, or null when it is the host's own. */
    static Card by(SpellAbility sa) {
        try {
            Trigger t = sa == null || !sa.isTrigger() ? null : sa.getTrigger();
            if (t == null || t.getHostCard() == null || t.isIntrinsic()) return null;
            KeywordInterface k = t.getKeyword();
            Card c = k != null && k.getStatic() != null ? k.getStatic().getHostCard() : t.getOriginalHost();
            if (c != null && c.getEffectSource() != null && c.isImmutable()) c = c.getEffectSource();   // an emblem's or a spell's effect: the card that made it
            return c == null || c.getId() == t.getHostCard().getId() ? null : c;
        } catch (RuntimeException e) {
            return null;   // only a hint
        }
    }

    /** {"id","name","controller"} of that card (whole: all of it, for its picture) as this player may see it, or null. */
    static JsonObject json(Game game, SpellAbility sa, PlayerView me, boolean whole) {
        Card c = by(sa);
        if (c == null) return null;
        Card now = game.findById(c.getId());
        if (now == null) now = c;
        if (!CardView.get(now).canBeShownTo(me) || now.isFaceDown()) return null;
        JsonObject all = ViewJson.card(now, me);
        if (!all.has("name")) return null;
        JsonObject o = whole ? all : new JsonObject();
        if (!whole) for (String k : new String[] { "id", "name" }) if (all.has(k)) o.add(k, all.get(k));
        if (now.isInPlay() && now.getController() != null) o.addProperty("controller", now.getController().getName());
        return o;
    }

    /** How many more of the same kind (this host, a card of that name behind it) wait on the stack under this one. */
    static int waiting(Game game, SpellAbility sa) {
        Card by = by(sa);
        int n = 0;
        if (by != null) for (SpellAbilityStackInstance si : game.getStack()) {
            SpellAbility o = si.getSpellAbility();
            if (o != null && o != sa && si.getActivatingPlayer() == sa.getActivatingPlayer() && o.getHostCard().getId() == sa.getHostCard().getId() && o.getId() != sa.getId()) {
                Card b = by(o);
                if (b != null && b.getName().equals(by.getName())) n++;
            }
        }
        return n;
    }

    /** The open question's place among equal ones ("1 of 2"), counted by the player's controller: {n, of}, or null. */
    static final class Count {
        private String key = "";
        private int n, left;
        int[] next(Game game, SpellAbility sa) {
            Card by = by(sa);
            if (by == null) return null;
            String k = game.getPhaseHandler().getTurn() + "|" + game.getPhaseHandler().getPhase() + "|" + sa.getHostCard().getId() + "|" + by.getName();
            n = k.equals(key) && left > 0 ? n + 1 : 1;
            key = k;
            left = waiting(game, sa);
            return n + left < 2 ? null : new int[] { n, n + left };
        }
    }
}
