package forge.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Predicate;

import com.google.common.collect.Lists;

import forge.game.ability.effects.CharmEffect;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.card.CounterEnumType;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate: marked cards that the AI used against itself in whole games (it paid its life away, gave up its own lands, wiped its own
 * side of the table) until each got its rule here: when to cast it, and when to leave its ability alone. {@link SmartMoments} asks for
 * spells, {@link SmartAbilities} for abilities.
 */
final class SmartReturns {
    private SmartReturns() { }

    /** For a permanent: null = as usual. */
    private static Boolean unless(final boolean good) {
        return good ? null : Boolean.FALSE;
    }

    static Boolean decide(final Player ai, final SpellAbility sa) {
        return switch (sa.getHostCard().getName()) {
            // ---- permanents that ask a price of their own player
            case "Soulgorger Orgg" -> unless(ai.getLife() <= 6);
            case "Flesh Reaver" -> unless(ai.getLife() >= 20);
            case "Mistbreath Elder" -> unless(!ai.getCreaturesInPlay().isEmpty() && ai.getLandsInPlay().size() >= 4);
            case "Desecration Elemental" -> unless(ai.getCardsIn(ZoneType.Hand).size() <= 3 && CardLists.count(ai.getCreaturesInPlay(), c -> SmartMoments.value(c) < 160) >= 1 + ai.getOpponents().size());
            case "Phyrexian Soulgorger" -> unless(CardLists.count(ai.getCreaturesInPlay(), c -> SmartMoments.value(c) < 145) >= 2);
            case "Contamination" -> unless(CardLists.count(ai.getCreaturesInPlay(), c -> SmartMoments.value(c) < 160) >= 3 && 3 * CardLists.count(ai.getLandsInPlay(), l -> l.getType().hasSubtype("Swamp")) >= 2 * ai.getLandsInPlay().size());
            case "Jinxed Choker" -> unless(ai.getOpponents().stream().allMatch(p -> p.getLife() < ai.getLife()));
            case "Jinxed Ring" -> unless(cheap(ai) != null);
            case "Volcano Hellion" -> unless(SmartMoments.rivals(ai).anyMatch(c -> SmartMoments.value(c) >= 200 && c.getLethalDamage() + 10 <= ai.getLife()));
            // ---- everybody loses something: only when it loses clearly less
            case "Cataclysm" -> SmartMoments.main2(ai) && eachKind(ai) >= 200;
            case "Winnowing" -> SmartMoments.main2(ai) && SmartMoments.keeps(ai, 1, Card::isCreature) >= 120;
            case "Destined Confrontation" -> SmartMoments.main2(ai) && confrontation(ai) >= 120;
            case "Fade Away" -> SmartMoments.main2(ai) && ai.getCreaturesInPlay().size() <= SmartMoments.rest(ai, sa)
                    && ai.getOpponents().stream().mapToInt(p -> Math.max(0, p.getCreaturesInPlay().size() - CardLists.count(p.getLandsInPlay(), Card::isUntapped))).sum() >= 2;
            case "Crush of Tentacles" -> SmartMoments.main(ai) && (lost(ai, c -> !c.isLand()) >= 250 || sa.isKeyword(Keyword.SURGE) && lost(ai, c -> !c.isLand()) >= -100);
            case "Death Cloud" -> cloud(ai, sa);
            case "Killing Wave" -> wave(ai, sa);
            // ---- cards
            case "Skyscribing" -> SmartMore.everybodyDraws(ai) && x(sa, Math.min(4, SmartMoments.rest(ai, sa)));
            case "Breakthrough" -> SmartMoments.main2(ai) && ai.getCardsIn(ZoneType.Hand).size() <= 2 && x(sa, SmartMoments.rest(ai, sa));
            case "Cerebral Vortex" -> SmartMoments.before(ai) && ai.getLife() > 14 && ai.getNumDrawnThisTurn() == 0 && ai.getCardsIn(ZoneType.Library).size() > 10 && SmartMoments.aim(sa, ai);
            case "Edge of Autumn" -> SmartMoments.main(ai) && ai.getLandsInPlay().size() <= 4;
            case "Kamahl's Summons" -> SmartMoments.main2(ai) && CardLists.count(ai.getCardsIn(ZoneType.Hand), Card::isCreature) >= 3;
            // ---- what is on the other side
            case "Reality Spasm" -> spasm(ai, sa);
            case "Prismatic Ending" -> SmartMoments.main(ai) && x(sa, 1) && SmartMoments.aim(sa, SmartMoments.best(ai.getOpponents().getCardsIn(ZoneType.Battlefield),
                    c -> !c.isLand() && c.getCMC() <= 1 && SmartMoments.value(c) >= 85 ? SmartMoments.value(c) : 0));
            case "Empty City Ruse" -> ruse(ai, sa);
            case "Descent of the Dragons" -> dragons(ai, sa);
            case "Role Reversal" -> reversal(ai, sa);
            case "Goblin Game" -> SmartMoments.main2(ai) && ai.getOpponents().stream().allMatch(p -> p.getLife() + 10 <= ai.getLife());
            case "Dust of Moments" -> SmartMoments.main(ai) && !suspended(ai).isEmpty() && SmartMoments.mode(ai, sa, 0, null, null);
            case "Timecrafting" -> timecrafting(ai, sa);
            case "Outmaneuver" -> outmaneuver(ai, sa);
            case "Bioshift" -> bioshift(ai, sa) ? Boolean.TRUE : null;
            case "Cleansing Beam" -> beam(ai, sa);
            case "Alchemist's Gambit" -> "TrigEffect".equals(sa.getParam("ExtraTurnDelayedTriggerExecute")) ? SmartMore.lastTurnWins(ai) : SmartMoments.main2(ai);
            default -> null;
        };
    }

    /** The abilities of those cards; null = no rule here. */
    static Boolean ability(final Player ai, final SpellAbility sa) {
        final Card host = sa.getHostCard();
        final boolean first = sa.getActivationsThisTurn() == 0;
        return switch (host.getName()) {
            case "Claws of Gix", "Glissa Sunseeker", "Mirror of Fate", "Skyscribing", "Edge of Autumn", "Death Cloud" -> sa.isManaAbility() ? null : Boolean.FALSE;
            case "Glasses of Urza" -> SmartMoments.before(ai) && SmartMoments.aim(sa, SmartMoments.strongest(ai, sa));
            case "Unspeakable Symbol" -> ai.getLife() >= 16 && SmartMoments.boost(ai, sa, c -> 1, c -> 1);
            case "Unfulfilled Desires" -> first && SmartMoments.before(ai) && ai.getLife() >= 15 && !ai.getCardsIn(ZoneType.Hand).isEmpty() && ai.getCardsIn(ZoneType.Library).size() > 10;
            case "Haunted Crossroads" -> first && SmartMoments.before(ai) && ai.getCardsIn(ZoneType.Hand).size() <= 4 && SmartMoments.aim(sa, SmartMoments.best(ai.getCardsIn(ZoneType.Graveyard),
                    c -> c.isCreature() && SmartMoments.value(c) >= 200 && c.getCMC() <= ai.getLandsInPlay().size() + 1 ? SmartMoments.value(c) : 0));
            case "Magus of the Bazaar" -> ai.getCardsIn(ZoneType.Hand).isEmpty() && (SmartMoments.before(ai) || SmartMoments.main2(ai)) && ai.getCardsIn(ZoneType.Library).size() > 10;
            case "Quirion Ranger", "Scryb Ranger" -> first && landAgain(ai, 3) && SmartMoments.aim(sa, ai.getCreaturesInPlay().stream().filter(sa::canTarget)
                    .max(Comparator.comparingInt((Card c) -> (c.isTapped() ? 1000 : 0) + SmartMoments.value(c))).orElse(null));
            case "Soratami Cloudskater" -> first && landAgain(ai, 6) && !ai.getCardsIn(ZoneType.Hand).isEmpty();
            case "Jinxed Ring" -> SmartMoments.main2(ai) && cheap(ai) != null && SmartMoments.aim(sa, SmartMoments.strongest(ai, sa));
            default -> null;
        };
    }

    /** A creature it would give up for nothing much. */
    private static Card cheap(final Player ai) {
        return ai.getCreaturesInPlay().stream().filter(c -> SmartMoments.value(c) < 135 && !c.isCommander()).min(Comparator.comparingInt(SmartMoments::value)).orElse(null);
    }

    /** The land that goes back to its hand is the one it plays this turn: it has no other. */
    private static boolean landAgain(final Player ai, final int lands) {
        return ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai) && ai.getLandsPlayedThisTurn() == 0 && ai.getLandsInPlay().size() >= lands
                && ai.getCardsIn(ZoneType.Hand).stream().noneMatch(Card::isLand);
    }

    private static boolean x(final SpellAbility sa, final int x) {
        if (x < 1) {
            return false;
        }
        sa.setXManaCostPaid(x);
        return true;
    }

    /** The +1/+1 counters of a creature that is about to die go to its best other one. */
    private static boolean bioshift(final Player ai, final SpellAbility sa) {
        final CardCollection dying = SmartMoments.endangered(ai);
        final Card from = SmartMoments.best(dying, c -> sa.canTarget(c) ? c.getCounters(CounterEnumType.P1P1) : 0);
        final Card to = from == null ? null : SmartMoments.best(ai.getCreaturesInPlay(), c -> dying.contains(c) || !sa.canTarget(c) || !c.canReceiveCounters(CounterEnumType.P1P1) ? 0 : SmartMoments.value(c));
        return to != null && SmartMoments.aim(sa, from) && sa.getTargets().add(to);
    }

    /** Its own suspended cards. */
    private static CardCollection suspended(final Player ai) {
        return CardLists.filter(ai.getCardsIn(ZoneType.Exile), c -> c.hasSuspend() && c.getCounters(CounterEnumType.TIME) > 0);
    }

    /** The last time counters of a suspended card: it is cast at once. */
    private static boolean timecrafting(final Player ai, final SpellAbility sa) {
        final int most = SmartMoments.rest(ai, sa);
        final Card card = !SmartMoments.main(ai) ? null : suspended(ai).stream().filter(c -> c.getCounters(CounterEnumType.TIME) <= most)
                .max(Comparator.comparingInt(c -> c.getCounters(CounterEnumType.TIME))).orElse(null);
        return card != null && SmartMoments.mode(ai, sa, 0, new CardCollection(card), c -> 1) && x(sa, card.getCounters(CounterEnumType.TIME));
    }

    /** Its blocked attackers that hit the player all the same: when that wins, or for six damage or more. */
    private static boolean outmaneuver(final Player ai, final SpellAbility sa) {
        final int most = SmartMoments.rest(ai, sa);
        if (!SmartMoments.ownBlocks(ai) || most < 1) {
            return false;
        }
        final forge.game.combat.Combat combat = SmartMoments.combat(ai);
        for (final Player rival : ai.getOpponents()) {
            int damage = 0, more = 0;
            final CardCollection blocked = new CardCollection();
            for (final Card c : combat.getAttackersOf(rival)) {
                if (SmartMoments.through(ai, c)) {
                    damage += c.getNetCombatDamage();
                } else if (c.getController() == ai && c.getNetCombatDamage() > 0 && !combat.getBlockers(c).isEmpty() && sa.canTarget(c)) {
                    blocked.add(c);
                }
            }
            blocked.sort(Comparator.comparingInt(Card::getNetCombatDamage).reversed());
            final List<Card> best = Lists.newArrayList(blocked.subList(0, Math.min(most, blocked.size())));
            for (final Card c : best) {
                more += c.getNetCombatDamage();
            }
            if (best.isEmpty() || more < 6 && damage + more < rival.getLife() || damage >= rival.getLife()) {
                continue;
            }
            sa.setXManaCostPaid(best.size());
            sa.resetTargets();
            best.forEach(c -> sa.getTargets().add(c));
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ everybody loses something

    /** What of this kind the opponents have on average, less what the AI has. */
    static int lost(final Player ai, final Predicate<Card> kind) {
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            final int all = CardLists.filter(p.getCardsIn(ZoneType.Battlefield), kind).stream().mapToInt(SmartAny::worth).sum();
            sum += p.isOpponentOf(ai) ? all / ai.getOpponents().size() : -all;
        }
        return sum;
    }

    /** Cataclysm: everything but the best artifact, creature, enchantment and land. */
    private static int eachKind(final Player ai) {
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            int all = p.getCardsIn(ZoneType.Battlefield).stream().mapToInt(SmartAny::worth).sum();
            for (final Predicate<Card> kind : List.<Predicate<Card>>of(Card::isArtifact, Card::isCreature, Card::isEnchantment, Card::isLand)) {
                all -= CardLists.filter(p.getCardsIn(ZoneType.Battlefield), kind).stream().mapToInt(SmartAny::worth).max().orElse(0);
            }
            sum += p.isOpponentOf(ai) ? all / ai.getOpponents().size() : -all;
        }
        return sum;
    }

    /** Each player keeps creatures with four power together. */
    private static int confrontation(final Player ai) {
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            final List<Card> list = new ArrayList<>(p.getCreaturesInPlay());
            list.sort(Comparator.comparingInt(SmartMoments::value).reversed());
            int power = 0, lost = 0;
            for (final Card c : list) {
                if (power + Math.max(0, c.getNetPower()) <= 4) {
                    power += Math.max(0, c.getNetPower());
                } else {
                    lost += SmartMoments.value(c);
                }
            }
            sum += p.isOpponentOf(ai) ? lost / ai.getOpponents().size() : -lost;
        }
        return sum;
    }

    /** Death Cloud: X life, cards, creatures and lands from everybody. */
    private static boolean cloud(final Player ai, final SpellAbility sa) {
        if (!SmartMoments.main2(ai)) {
            return false;
        }
        int best = 0, gain = 150;
        for (int x = 1; x <= Math.min(SmartMoments.rest(ai, sa), ai.getLife() - 6); x++) {
            int sum = 0;
            for (final Player p : ai.getGame().getPlayers()) {
                int all = 5 * x + 45 * Math.min(x, p.getCardsIn(ZoneType.Hand).size() - (p == ai ? 1 : 0)) + 90 * Math.min(x, p.getLandsInPlay().size());
                all += p.getCreaturesInPlay().stream().map(SmartMoments::value).sorted().limit(x).mapToInt(Integer::intValue).sum() + (p.getLife() <= x ? 2000 : 0);
                sum += p.isOpponentOf(ai) ? all / ai.getOpponents().size() : -all;
            }
            if (sum > gain) {
                gain = sum;
                best = x;
            }
        }
        return x(sa, best);
    }

    /** Killing Wave: X life for each creature its player keeps. */
    private static boolean wave(final Player ai, final SpellAbility sa) {
        final int x = Math.min(SmartMoments.rest(ai, sa), 5), own = ai.getCreaturesInPlay().size();
        return SmartMoments.main2(ai) && x >= 2 && ai.getOpponents().stream().mapToInt(p -> p.getCreaturesInPlay().size()).average().orElse(0) >= own + 2 && x(sa, x);
    }

    // ------------------------------------------------------------------ what is on the other side

    /** Tap everything that could block, when the attack then wins. */
    private static boolean spasm(final Player ai, final SpellAbility sa) {
        if (!SmartMoments.main1(ai)) {
            return false;
        }
        for (final Player rival : ai.getOpponents()) {
            final CardCollection walls = CardLists.filter(rival.getCreaturesInPlay(), Card::isUntapped);
            final int damage = ai.getCreaturesInPlay().stream().filter(c -> CombatUtil.canAttack(c, rival)).mapToInt(Card::getNetCombatDamage).sum();
            if (walls.isEmpty() || walls.size() > SmartMoments.rest(ai, sa) || damage < rival.getLife()) {
                continue;
            }
            sa.setChosenList(null);
            sa.setSubAbility(null);
            final AbilitySub tap = CharmEffect.makePossibleOptions(sa).get(0);
            tap.setActivatingPlayer(ai);
            sa.setXManaCostPaid(walls.size());
            tap.setXManaCostPaid(walls.size());
            tap.resetTargets();
            for (final Card c : walls) {
                if (tap.canTarget(c)) {
                    tap.getTargets().add(c);
                }
            }
            if (tap.getTargets().size() == walls.size()) {
                final List<AbilitySub> chosen = Lists.newArrayList(tap);
                sa.setChosenList(chosen);
                CharmEffect.chainAbilities(sa, chosen);
                return true;
            }
        }
        return false;
    }

    /** No attack from the opponent with the biggest one. */
    private static boolean ruse(final Player ai, final SpellAbility sa) {
        final Player rival = ai.getOpponents().stream().filter(sa::canTarget).max(Comparator.comparingInt(SmartReturns::power)).orElse(null);
        return rival != null && SmartMoments.main2(ai) && power(rival) >= Math.max(6, ai.getLife() / 3) && SmartMoments.aim(sa, rival);
    }

    private static int power(final Player p) {
        return p.getCreaturesInPlay().stream().mapToInt(Card::getNetCombatDamage).sum();
    }

    /** Its small creatures become 4/4 Dragons that fly. */
    private static boolean dragons(final Player ai, final SpellAbility sa) {
        sa.resetTargets();
        for (final Card c : ai.getCreaturesInPlay()) {
            if (sa.canTarget(c) && SmartMoments.value(c) < 190 && !c.isCommander() && !c.hasKeyword(Keyword.INDESTRUCTIBLE)) {
                sa.getTargets().add(c);
            }
        }
        return SmartMoments.main2(ai) && sa.getTargets().size() >= 2;
    }

    /** Its worst for their best of the same kind. */
    private static boolean reversal(final Player ai, final SpellAbility sa) {
        if (!SmartMoments.main(ai)) {
            return false;
        }
        Card give = null, take = null;
        int gain = 120;
        for (final Predicate<Card> kind : List.<Predicate<Card>>of(Card::isCreature, Card::isArtifact, Card::isEnchantment)) {
            final Card own = CardLists.filter(ai.getCardsIn(ZoneType.Battlefield), kind).stream().filter(c -> sa.canTarget(c) && !c.isCommander()).min(Comparator.comparingInt(SmartMoments::value)).orElse(null);
            final Card theirs = SmartMoments.best(CardLists.filter(ai.getOpponents().getCardsIn(ZoneType.Battlefield), kind), c -> sa.canTarget(c) ? SmartMoments.value(c) : 0);
            if (own != null && theirs != null && SmartMoments.value(theirs) - SmartMoments.value(own) > gain) {
                gain = SmartMoments.value(theirs) - SmartMoments.value(own);
                give = own;
                take = theirs;
            }
        }
        if (give == null) {
            return false;
        }
        sa.resetTargets();
        sa.getTargets().add(give);
        return sa.canTarget(take) && sa.getTargets().add(take);
    }

    /** Two damage to a creature and to every other one that shares a color with it. */
    private static boolean beam(final Player ai, final SpellAbility sa) {
        final java.util.function.ToIntFunction<Card> value = c -> !sa.canTarget(c) ? 0 : SmartMoments.wipe(ai, x -> (x == c || x.sharesColorWith(c)) && x.getLethalDamage() <= 2 && !x.hasKeyword(Keyword.INDESTRUCTIBLE));
        final Card best = SmartMoments.main2(ai) || SmartMoments.before(ai) ? SmartMoments.best(SmartMoments.rivals(ai), value) : null;
        return best != null && value.applyAsInt(best) >= 120 && SmartMoments.aim(sa, best);
    }
}
