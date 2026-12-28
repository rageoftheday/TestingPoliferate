package forge.ai;

import java.util.EnumSet;
import java.util.Set;
import java.util.function.Predicate;

import forge.game.GameObject;
import forge.game.GameObjectPredicates;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.keyword.Keyword;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.TargetChoices;
import forge.game.zone.ZoneType;

/**
 * Proliferate (0.3.6): "Change the target of target spell" (Bolt Bend, Misdirection, Wild Ricochet) and "gain control of target spell"
 * (Commandeer) on cards whose mark the AI ignores. An opponent's spell with one target that hurts the AI goes to the best thing of its
 * opponents that it can hit. Forge's AI has no way to choose new targets, so {@link #choose} does that for these spells only.
 */
final class SmartRedirect {
    private static final Set<ApiType> HURTS = EnumSet.of(ApiType.Destroy, ApiType.DealDamage, ApiType.ChangeZone, ApiType.GainControl, ApiType.LoseLife,
            ApiType.Discard, ApiType.Pump, ApiType.Sacrifice);
    /** What has to be at stake: about a 2/2 creature or a three-mana permanent. */
    private static final int STAKE = 150;

    private SmartRedirect() { }

    /** null = not such a spell; else whether to cast it now at the spell on top of the stack. */
    static Boolean decide(final Player ai, final SpellAbility sa) {
        final boolean takes = sa.getApi() == ApiType.ControlSpell;
        if (!takes && (sa.getApi() != ApiType.ChangeTargets || sa.hasParam("DefinedMagnet")) || !sa.usesTargeting() || !SmartCasts.ignoresMark(ai, sa)) {
            return null;
        }
        final SpellAbility top = ai.getGame().getStack().isEmpty() ? null : ai.getGame().getStack().peekAbility();
        if (top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai) || top.isTrigger() || top.getHostCard() == null || !sa.canTarget(top)) {
            return false;
        }
        final int cost = top.getHostCard().getCMC();
        if ("Imp's Mischief".equals(sa.getHostCard().getName()) && ai.getLife() < cost + 5) {
            return false;
        }
        final boolean prize = takes && top.isSpell() && cost >= 5 && top.getHostCard().isPermanent() && !top.usesTargeting();
        if (!prize && better(ai, top, filter(sa, top)) == null) {
            return false;
        }
        sa.resetTargets();
        return sa.getTargets().add(top);
    }

    /** The new target, set on the spell; null = its targets stay as they are. */
    static TargetChoices choose(final Player ai, final SpellAbility spell, final Predicate<GameObject> filter) {
        final SpellAbility by = ai.getGame().getStack().isResolving() ? ai.getGame().getStack().getResolvingAbility() : null;
        if (by == null || by.getActivatingPlayer() != ai || !by.isSpell() && !by.isActivatedAbility() || !spell.usesTargeting()) {
            return null;
        }
        final GameObject to = better(ai, spell, filter);
        if (to == null) {
            return null;
        }
        final int divided = spell.getTotalDividedValue();
        spell.resetTargets();
        spell.getTargets().add(to);
        if (spell.isDividedAsYouChoose()) {
            spell.addDividedAllocation(to, divided);
        }
        return spell.getTargets();
    }

    private static Predicate<GameObject> filter(final SpellAbility sa, final SpellAbility top) {
        final Card source = top.getTargetCard() != null ? top.getTargetCard() : sa.getHostCard(); // as ChangeTargetsEffect does it
        return sa.hasParam("TargetRestriction") ? GameObjectPredicates.restriction(sa.getParam("TargetRestriction").split(","), sa.getActivatingPlayer(), source, sa) : null;
    }

    /** The best thing of its opponents for this spell that hurts the AI now; null when nothing is at stake or nothing else can be hit. */
    private static GameObject better(final Player ai, final SpellAbility spell, final Predicate<GameObject> filter) {
        if (!spell.usesTargeting() || spell.getTargets().size() != 1 || !HURTS.contains(spell.getApi()) || !hurts(spell)) {
            return null;
        }
        final GameObject now = spell.getTargets().get(0);
        if (now == ai ? !hitsHard(ai, spell) : !(now instanceof Card c && c.isInPlay() && c.getController() == ai && lost(spell, c) >= STAKE)) {
            return null;
        }
        GameObject best = null;
        int most = 0;
        for (final Player rival : ai.getOpponents()) {
            for (final Card c : rival.getCardsIn(ZoneType.Battlefield)) {
                final int value = fits(spell, c, filter) ? lost(spell, c) : 0;
                if (value > most) {
                    most = value;
                    best = c;
                }
            }
            final int face = fits(spell, rival, filter) ? damage(spell) >= rival.getLife() ? 1000 : 60 : 0;
            if (face > most) {
                most = face;
                best = rival;
            }
        }
        return best;
    }

    private static boolean fits(final SpellAbility spell, final GameObject o, final Predicate<GameObject> filter) {
        return spell.canTarget(o) && (filter == null || filter.test(o));
    }

    private static boolean hurts(final SpellAbility spell) {
        return switch (spell.getApi()) {
            case Pump -> spell.isCurse();
            case ChangeZone -> "Battlefield".equals(spell.getParam("Origin")) && !"Battlefield".equals(spell.getParam("Destination"));
            default -> true;
        };
    }

    private static int damage(final SpellAbility spell) {
        final String amount = spell.getApi() == ApiType.DealDamage ? spell.getParam("NumDmg") : spell.getApi() == ApiType.LoseLife ? spell.getParam("LifeAmount") : null;
        return amount == null ? 0 : AbilityUtils.calculateAmount(spell.getHostCard(), amount, spell);
    }

    private static boolean hitsHard(final Player ai, final SpellAbility spell) {
        return switch (spell.getApi()) {
            case DealDamage, LoseLife -> damage(spell) >= 5 || damage(spell) >= ai.getLife();
            case Discard -> ai.getCardsIn(ZoneType.Hand).size() >= 3;
            default -> !ai.getCreaturesInPlay().isEmpty();
        };
    }

    /** What the spell costs the controller of this permanent. */
    private static int lost(final SpellAbility spell, final Card c) {
        if (spell.getApi() == ApiType.Destroy && c.hasKeyword(Keyword.INDESTRUCTIBLE)) {
            return 0;
        }
        if (spell.getApi() == ApiType.DealDamage && (!c.isCreature() || ComputerUtilCombat.getEnoughDamageToKill(c, damage(spell), spell.getHostCard(), false) > damage(spell))) {
            return 0;
        }
        return c.isCreature() ? ComputerUtilCard.evaluateCreature(c) : c.isLand() || c.isToken() ? 60 : 80 + 35 * c.getCMC();
    }
}
