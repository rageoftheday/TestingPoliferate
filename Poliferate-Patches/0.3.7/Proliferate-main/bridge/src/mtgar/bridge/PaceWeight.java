// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.HashMap;
import java.util.Map;

import forge.game.Game;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.EventValueChangeType;
import forge.game.event.GameEvent;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventBlockersDeclared;
import forge.game.event.GameEventCardDamaged;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventPlayerLivesChanged;
import forge.game.event.GameEventPlayerPriority;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventSpellResolved;
import forge.game.event.GameEventZone;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;

/**
 * 0.3.6 "Smart" speed (owner: "if an ai declares attackers on another ai it shouldn't sit there ... the player literally has
 * nothing to do with that ... but if they are casting a board wipe it could take just a little longer so you can see it
 * resolve"): how long an action stays on screen depends on how much it matters to this seat. The seat watched in Watch the AI
 * counts as "you". Slow weighs the same way, with longer times. Normal and Fast don't: every action has its own fixed time.
 *
 *   QUICK    what other players do to each other in combat while nobody dies, lands, mana, ramp, creatures for 2 mana or less,
 *            the same trigger again. A card from a hand has its own time (ms with a kind)
 *   NORMAL   everything else
 *   LONG     attacks on you, what targets you or yours, yours leaving the battlefield, damage to you, a commander cast, a
 *            counterspell on something big, an extra turn, a player out of the game
 *   LONGEST  a board wipe: when it is cast (by the kind of ability, if there are three permanents or more it could hit) and again
 *            when it has resolved, there by what really left the battlefield, whatever the card says
 *
 * Only what everybody at the table sees counts: the stack, its targets, permanents that leave (a face-down card says nothing).
 */
final class PaceWeight {

    enum W { QUICK, NORMAL, LONG, LONGEST }

    private static final double[] SMART = { 0.5, 0.85, 1.8, 2.5 }, SLOW = { 1, SmartStops.SLOW, 3.2, 4 };
    /** One action never holds the table longer than this. */
    static final int MOST_MS = 9000;
    /** What a wipe left behind stays this long (before the factor), a player who is out this long. */
    static final int WIPED = 1800, OUT = 1500;

    static double factor(boolean slow, W w) { return (slow ? SLOW : SMART)[w.ordinal()]; }

    static long ms(boolean slow, W w, int base) { return Math.min(MOST_MS, Math.round(base * factor(slow, w))); }

    /**
     * The same for an action of this kind. A quick card still comes from a hand (owner: "they're not going to slam a card down
     * and then slam a card down: they tap mana, they play a card, and then they move on"): a land, a mana rock, ramp or a small
     * creature lies there about a second before the next thing (with the beat between two things). A repeated one (its base is
     * cut already), triggers and combat keep the plain rule.
     */
    static long ms(boolean slow, W w, int base, String kind) {
        if (w == W.QUICK) switch (kind) {
            case "land": return slow ? 1500 : 900;
            case "cast", "ability": return slow ? 1800 : 500;
            case "resolve": if (base >= Decider.PACE_RESOLVE) return slow ? 1800 : 1000;
            default: break;
        }
        return ms(slow, w, base);
    }

    // ------------------------------------------------------------------ what happened since a player last had priority

    private final Map<Integer, W> cast = new HashMap<>();   // ability id -> its weight when it was cast
    private int left = 0, mine = 0;                          // permanents that left the battlefield (or their controller), yours of them
    private boolean hitMe = false, lifeLost = false, myFight = false;
    /** The action these belong to; null = over. */
    private String kind = "";
    private W castW = W.NORMAL;
    private boolean byMe = false, again = false;

    /** Every event, first: true when the action on screen may matter more now. */
    boolean note(GameEvent event, Player me) {
        if (event instanceof GameEventPlayerPriority) {
            left = mine = 0;
            hitMe = lifeLost = myFight = false;
            kind = "";
            return false;
        }
        if (event instanceof GameEventZone e && e.zoneType() == ZoneType.Battlefield && e.mode() == EventValueChangeType.Removed) {
            left++;
            if (me(e.player(), me)) mine++;
        } else if (event instanceof GameEventPlayerDamaged e) {
            if (me(e.target(), me) && e.amount() > 0) hitMe = true;
            if (e.source() != null && me(e.source().getController(), me)) myFight = true;
        } else if (event instanceof GameEventPlayerLivesChanged e) {
            if (me(e.player(), me) && e.newLives() < e.oldLives()) lifeLost = true;
            return false;
        } else if (event instanceof GameEventCardDamaged e) {
            if (me(e.card().getController(), me) || (e.source() != null && me(e.source().getController(), me))) myFight = true;
        } else {
            return false;
        }
        return kind.equals("resolve") || kind.equals("damage");
    }

    /** Since a player last had priority: you lost life or a permanent. */
    boolean touchedMe() { return hitMe || lifeLost || mine > 0; }

    /** The action on screen, judged by what it has done so far. */
    W now() {
        if (kind.equals("damage")) return damage(left, mine, hitMe, myFight);
        return resolve(again ? W.QUICK : castW, left, mine, byMe);
    }

    static W resolve(W cast, int left, int mine, boolean byMe) {
        if (left >= 4 || (mine >= 3 && !byMe)) return W.LONGEST;
        if (mine > 0 && !byMe) return W.LONG;
        if (cast == W.LONGEST) return W.NORMAL;   // a wipe that found nearly nothing
        return cast == W.QUICK && left > 0 ? W.NORMAL : cast;
    }

    static W damage(int left, int mine, boolean hitMe, boolean myFight) {
        if (hitMe || mine > 0 || left >= 4) return W.LONG;
        return left > 0 || myFight ? W.NORMAL : W.QUICK;
    }

    /** A new action (Decider.presentationMs' kind) is about to be shown; repeated = the same trigger or resolution again. */
    W of(GameEvent event, String kind, boolean repeated, Game game, Player me) {
        this.kind = kind;
        again = repeated;
        try {
            switch (kind) {
                case "land": return W.QUICK;
                case "damage": return now();
                case "cast": case "ability": case "trigger": {
                    if (cast.size() > 300) cast.clear();
                    SpellAbility sa = null;
                    if (event instanceof GameEventSpellAbilityCast e) {
                        for (SpellAbilityStackInstance s : game.getStack()) if (s.getId() == e.si().getId()) { sa = s.getSpellAbility(); break; }
                        W w = sa == null ? W.NORMAL : cast(sa, me);
                        cast.put(e.sa().getId(), w);
                        return repeated ? W.QUICK : w;
                    }
                    return W.NORMAL;
                }
                case "resolve": {
                    if (event instanceof GameEventSpellResolved e) {
                        castW = cast.getOrDefault(e.spell().getId(), W.NORMAL);
                        cast.remove(e.spell().getId());
                        CardView host = e.spell().getHostCard();
                        byMe = host != null && me(host.getController(), me);
                    }
                    return now();
                }
                case "attack": {
                    if (event instanceof GameEventAttackersDeclared e) {
                        for (var d : e.attackersMap().keySet()) {
                            if (d instanceof PlayerView p ? me(p, me) : d instanceof CardView c && me(c.getController(), me)) return W.LONG;
                        }
                        return me(e.player(), me) ? W.NORMAL : W.QUICK;
                    }
                    return W.NORMAL;
                }
                case "block": {
                    if (event instanceof GameEventBlockersDeclared e) {
                        if (me(e.defendingPlayer(), me)) return W.NORMAL;
                        for (var m : e.blockers().values()) for (CardView a : m.keySet()) if (me(a.getController(), me)) return W.NORMAL;
                        return W.QUICK;
                    }
                    return W.NORMAL;
                }
                default: return W.NORMAL;
            }
        } catch (RuntimeException e) {
            return W.NORMAL;   // only a pause
        }
    }

    private static boolean me(PlayerView p, Player me) { return p != null && me != null && p.getId() == me.getId(); }

    /** Something put on the stack. */
    static W cast(SpellAbility sa, Player me) {
        Card host = sa.getHostCard();
        if (host == null || host.isFaceDown()) return W.NORMAL;
        if (couldHit(sa) >= 3) return W.LONGEST;
        boolean others = sa.getActivatingPlayer() != me, quick = false;
        for (SpellAbility s = sa; s != null; s = s.getSubAbility()) {
            if (others && s.getTargets() != null) {
                for (Player p : s.getTargets().getTargetPlayers()) if (p == me) return W.LONG;
                for (Card c : s.getTargets().getTargetCards()) if (c.getController() == me) return W.LONG;
                for (SpellAbility t : s.getTargets().getTargetSpells()) if (t.getActivatingPlayer() == me) return W.LONG;
            }
            if (s.getApi() == ApiType.AddTurn) return W.LONG;
            if (s.getApi() == ApiType.Counter && s.getTargets() != null) {
                for (SpellAbility t : s.getTargets().getTargetSpells()) {
                    Card c = t.getHostCard();
                    if (c != null && t.isSpell() && !c.isFaceDown() && (c.isCommander() || c.getCMC() >= 4)) return W.LONG;
                }
            }
            if (s == sa) quick = ramp(s);
        }
        if (!sa.isSpell()) return quick ? W.QUICK : W.NORMAL;
        if (host.isCommander()) return W.LONG;
        if (host.isCreature()) return host.getCMC() <= 2 ? W.QUICK : W.NORMAL;
        return quick || (host.isArtifact() && !host.getManaAbilities().isEmpty()) ? W.QUICK : W.NORMAL;
    }

    private static boolean ramp(SpellAbility s) {
        if (s.getApi() == ApiType.Mana || s.getApi() == ApiType.ManaReflected) return true;
        return s.getApi() == ApiType.ChangeZone && s.getParamOrDefault("Origin", "").contains("Library") && s.getParamOrDefault("ChangeType", "").matches(".*(Land|Basic|Plains|Island|Swamp|Mountain|Forest).*");
    }

    /** How many permanents the parts of this that hit all of a kind could take (destroy, damage, sacrifice, move, shrink, steal). */
    static int couldHit(SpellAbility sa) {
        int most = 0;
        for (SpellAbility s = sa; s != null; s = s.getSubAbility()) {
            if (s.getApi() == null) continue;
            String filter = switch (s.getApi()) {
                case DestroyAll, DamageAll, SacrificeAll -> s.getParamOrDefault("ValidCards", "Creature");
                case ChangeZoneAll -> s.getParamOrDefault("Origin", "").contains("Battlefield") ? s.getParamOrDefault("ChangeType", "Permanent") : null;
                case PumpAll -> s.getParamOrDefault("NumDef", "").startsWith("-") ? s.getParamOrDefault("ValidCards", "Creature") : null;
                case GainControl -> s.getParam("AllValid");
                case Balance -> "Permanent";
                default -> null;
            };
            if (filter == null) continue;
            Card host = s.getHostCard();
            int n = AbilityUtils.filterListByType(host.getGame().getCardsIn(ZoneType.Battlefield), filter, s).size();
            most = Math.max(most, n);
        }
        return most;
    }
}
