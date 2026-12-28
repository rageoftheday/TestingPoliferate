// Proliferate. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
package mtgar.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.keyword.KeywordInterface;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityBlockRestrict;
import forge.game.staticability.StaticAbilityCantAttackBlock;
import forge.game.staticability.StaticAbilityMode;
import forge.game.zone.ZoneType;

/**
 * fb-0324 ("won't let me declare blockers and forces me to pass"): you are attacked and have creatures, but none of them may block.
 * Forge asks nothing then and goes on to damage, so nobody learned why. Said once, as the declare blockers step begins.
 */
final class NoBlock {
    private NoBlock() { }

    /** Why nothing of yours can block this attack, or null: something can, you have no creatures, or you aren't attacked. */
    static String why(Game game, Player me) {
        boolean first = Game.beginThought();   // fb-0331: a thousand tokens on either side
        try { return ask(game, me); } finally { if (first) Game.endThought(); }
    }

    private static String ask(Game game, Player me) {
        Combat combat = game.getCombat();
        if (combat == null || me.hasLost()) return null;
        List<Card> attackers = new ArrayList<>(), ready = new ArrayList<>(), able = new ArrayList<>();
        attackers.addAll(attackers(me, combat));
        List<Card> mine = new ArrayList<>();
        for (Card c : me.getCreaturesInPlay()) mine.add(c);
        if (attackers.isEmpty() || mine.isEmpty()) return null;
        List<Card> all = new ArrayList<>(combat.getAttackers());
        BridgeController.PairAsk may = new BridgeController.PairAsk((long) all.size() * mine.size() >= 2000, combat);   // fb-0331
        for (Card c : mine) for (Card a : all) if (may.block(a, c)) return null;
        for (Card c : mine) if (!c.isTapped()) ready.add(c);
        if (ready.isEmpty() && mine.size() == 1) return creature(mine.get(0), combat);
        if (ready.isEmpty()) return mine.size() == 1 ? mine.get(0).getName() + " is tapped, so it can't block." : "Your creatures are all tapped, so none of them can block.";
        for (Card c : ready) if (CombatUtil.canBlock(c, combat)) able.add(c);
        if (able.isEmpty()) return ready.size() == 1 ? creature(ready.get(0), combat) : "None of your untapped creatures can block now.";
        Map<String, Card> kinds = new LinkedHashMap<>();
        for (Card c : able) kinds.putIfAbsent(c.getName() + c.getKeywords().size(), c);
        Set<String> why = new LinkedHashSet<>();
        Map<String, Card> foes = new LinkedHashMap<>();
        for (Card a : attackers) foes.putIfAbsent(name(a), a);
        for (Card a : foes.values()) {
            Set<String> each = new LinkedHashSet<>();
            for (Card c : kinds.values()) if (each.size() < 2) each.add(pair(a, c).replaceFirst("(?::.*)?\\.$", ""));
            why.add(each.size() == 1 ? each.iterator().next() : name(a) + " can't be blocked by them");
        }
        List<String> said = new ArrayList<>(why);
        return "None of your creatures can block: " + String.join(", ", said.subList(0, Math.min(3, said.size()))) + (said.size() > 3 ? " and " + (said.size() - 3) + " more" : "") + ".";
    }

    private static String name(Card c) { return c.isFaceDown() ? "a face-down creature" : c.getName(); }

    /** An effect of a spell is a card of its own to Forge ("Falter's Effect"). */
    private static String source(Card c) { return name(c).replaceFirst("(?:'s?)? Effect(?: \\(\\d+\\))?$", ""); }

    /** Why this creature can't block anything now, in one short line, or null: it can. */
    static String creature(Card b, Combat combat) {
        String n = b.isFaceDown() ? "That creature" : b.getName();
        if (CombatUtil.canBlock(b, combat)) return null;
        if (b.isTapped() && !StaticAbilityCantAttackBlock.canBlockTapped(b)) return n + " is tapped, so it can't block.";
        if (b.isDetained()) return n + " is detained: it can't block.";
        if (b.hasKeyword(Keyword.DECAYED)) return n + " has decayed: it can't block.";
        for (Card host : sources(b)) for (StaticAbility st : host.getStaticAbilities())
            if (st.checkConditions(StaticAbilityMode.CantBlock) && StaticAbilityCantAttackBlock.applyCantBlockAbility(st, b))
                return host == b || source(host).equals(b.getName()) ? n + " can't block (its own rules say so)." : n + " can't block because of " + source(host) + ".";
        if (b.hasKeyword("CARDNAME can't attack or block alone.") || b.hasKeyword("CARDNAME can't block alone.")) return n + " can't block alone.";
        for (Card host : sources(b)) for (StaticAbility st : host.getStaticAbilities())
            if (st.checkConditions(StaticAbilityMode.BlockRestrict) && StaticAbilityBlockRestrict.blockRestrict(st, b.getController())) return source(host) + " limits how many creatures can block.";
        return n + " can't block right now.";
    }

    /** Why this attacker can't be blocked by this creature, in one short line (asked only when Forge said no). */
    static String pair(Card a, Card b) {
        String n = name(a), by = b.isFaceDown() ? "that creature" : b.getName(), up = n.substring(0, 1).toUpperCase() + n.substring(1);
        List<Card> hosts = new ArrayList<>(List.of(a));
        for (Card c : sources(b)) hosts.add(c);
        for (Card host : hosts) for (StaticAbility st : host.getStaticAbilities()) {
            if (!st.checkConditions(StaticAbilityMode.CantBlockBy) || !StaticAbilityCantAttackBlock.applyCantBlockByAbility(st, a, b)) continue;
            KeywordInterface k = st.getKeyword();
            String title = k == null ? "" : k.getTitle().toLowerCase().replace("from from ", "from ");
            switch (k == null ? Keyword.UNDEFINED : k.getKeyword()) {
                case FLYING: return up + " has flying: only creatures with flying or reach can block it.";
                case FEAR: return up + " has fear: only artifact creatures and black creatures can block it.";
                case INTIMIDATE: return up + " has intimidate: only artifact creatures and creatures that share a color with it can block it.";
                case HORSEMANSHIP: return up + " has horsemanship: only creatures with horsemanship can block it.";
                case SKULK: return up + " has skulk: only creatures with power " + Math.max(0, a.getNetPower()) + " or less can block it.";
                case SHADOW: return host == a ? up + " has shadow: only creatures with shadow can block it." : (b.isFaceDown() ? "That creature" : by) + " has shadow: it can only block creatures with shadow.";
                case LANDWALK: return up + " has " + title + ": it can't be blocked while you control such a land.";
                case PROTECTION: return up + " has " + title + ".";
                default:
            }
            String who = source(host), from = host == a || host == b || who.equals(n) || who.equals(by) ? "" : " (" + who + ")";
            return up + " can't be blocked" + (st.hasParam("ValidBlocker") || st.hasParam("ValidBlockerRelative") ? " by " + by : "") + from + ".";
        }
        return up + " can't be blocked by " + by + ".";
    }

    private static Iterable<Card> sources(Card first) {
        CardCollection l = new CardCollection(first);
        l.addAll(first.getGame().getCardsIn(ZoneType.STATIC_ABILITIES_SOURCE_ZONES));
        return l;
    }

    /**
     * What the table says when you click a creature that isn't offered: [{"card":id,"why":...}] for one that can't block at all,
     * [{"attacker":id,"cards":[ids],"why":...}] for one that can't block this attacker. A huge board gets the first kind only.
     */
    static JsonArray reasons(Player me, Combat combat) {
        JsonArray out = new JsonArray();
        List<Card> attackers = attackers(me, combat), mine = new ArrayList<>();
        if (attackers.isEmpty()) return out;
        for (Card c : me.getCreaturesInPlay()) mine.add(c);
        boolean big = (long) attackers.size() * mine.size() >= 2000;
        List<Card> able = new ArrayList<>();
        for (Card b : mine) {
            if (big && !b.isTapped()) continue;
            String why = creature(b, combat);
            if (why == null) { able.add(b); continue; }
            JsonObject o = new JsonObject();
            o.addProperty("card", Ids.of(b, me.getView()));
            o.addProperty("why", why);
            out.add(o);
        }
        for (Card a : attackers) {
            Map<String, List<Card>> by = new LinkedHashMap<>();
            for (Card b : able) if (!BridgeController.mayBlock(a, b, combat)) by.computeIfAbsent(pair(a, b), k -> new ArrayList<>()).add(b);
            for (Map.Entry<String, List<Card>> e : by.entrySet()) {
                JsonObject o = new JsonObject();
                o.addProperty("attacker", Ids.of(a, me.getView()));
                o.add("cards", ChoiceWords.ids(e.getValue(), me.getView()));
                o.addProperty("why", e.getKey());
                out.add(o);
            }
        }
        return out;
    }

    private static List<Card> attackers(Player me, Combat combat) {
        List<Card> l = new ArrayList<>();
        for (GameEntity d : combat.getDefenders()) if (SmartStops.attackedPlayer(d) == me) for (Card a : combat.getAttackersOf(d)) l.add(a);
        return l;
    }

    /** Attackers that need two or more blockers (menace): [{"attacker":id,"need":2}]. */
    static JsonArray needs(Player me, Combat combat) {
        JsonArray out = new JsonArray();
        for (Card a : attackers(me, combat)) {
            int n = CombatUtil.getMinNumBlockersForAttacker(a, me);
            if (n < 2) continue;
            JsonObject o = new JsonObject();
            o.addProperty("attacker", Ids.of(a, me.getView()));
            o.addProperty("need", n);
            out.add(o);
        }
        return out;
    }

    /**
     * fb-0324: the stop as you are attacked comes before the block question. A click on your creature did nothing there and the only
     * button passed, which read like "it won't let me block". The table now knows: "canBlock" (blocks come next), or "noBlock" (why not).
     */
    static void atStop(JsonObject extra, Game game, Player me) {
        Combat combat = game.getCombat();
        if (combat == null || game.getPhaseHandler().getPhase() != PhaseType.COMBAT_DECLARE_ATTACKERS || attackers(me, combat).isEmpty()) return;
        String why = why(game, me);
        extra.addProperty("canBlock", why == null && !me.getCreaturesInPlay().isEmpty());
        if (why != null) extra.addProperty("noBlock", why);
        extra.add("cantBlock", reasons(me, combat));
    }
}
