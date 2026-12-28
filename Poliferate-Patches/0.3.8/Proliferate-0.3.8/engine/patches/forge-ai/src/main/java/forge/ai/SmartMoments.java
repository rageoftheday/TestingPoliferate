package forge.ai;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

import com.google.common.collect.Lists;

import forge.card.MagicColor;
import forge.card.mana.ManaCostShard;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.ability.effects.CharmEffect;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.card.CounterEnumType;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate: marked spells ({@link SmartCasts}) that need a certain moment. {@link SmartMore} asks here for a card it has no rule for
 * itself. An attack that hurts, a fight that a pump turns round, a spell on the stack, a big card in hand that waits for a little more
 * mana, a graveyard worth something. Whoever puts a deck on an AI seat to try it out wants to see its cards work.
 */
final class SmartMoments {
    private SmartMoments() { }

    /** They help a card that is still in hand: asked before that one takes the mana. */
    private static final java.util.Set<String> FIRST = java.util.Set.of("Ride the Avalanche", "Savage Summoning", "Mystic Reflection", "Storm King's Thunder",
            "Sacrifice", "Burnt Offering", "Metamorphosis", "Irencrag Feat", "Energy Tap", "Summoner's Pact", "Desolation Giant");

    static boolean first(final SpellAbility sa) {
        final Player ai = sa.getActivatingPlayer() != null ? sa.getActivatingPlayer() : sa.getHostCard() == null ? null : sa.getHostCard().getController();
        return ai != null && sa.getHostCard() != null && FIRST.contains(sa.getHostCard().getName()) && SmartCasts.ignoresMark(ai, sa);
    }

    /** "The spell whose token pays for the next one goes first" (RampPlan) knows no marks: Covetous Elegy cost the AI its creatures for a Treasure. */
    static boolean tokenFirst(final Player ai, final SpellAbility sa) {
        return !ComputerUtilCard.isCardRemAIDeck(sa.getHostCard()) || SmartCasts.ignoresMark(ai, sa) && !Boolean.FALSE.equals(SmartSpells.decide(ai, sa));
    }

    /** null = no rule for it here. */
    static Boolean decide(final Player ai, final SpellAbility sa) {
        return switch (sa.getHostCard().getName()) {
            // ---- it is attacked
            case "Thwart the Enemy", "Moonmist", "Repel the Abominable", "Batwing Brume" -> attacked(ai);
            case "Blinding Fog" -> fight(ai) && worth(dying(ai)) >= 150;
            case "Terrifying Presence" -> attacked(ai) && (aim(sa, best(ai.getCreaturesInPlay(), c -> combat(ai).isBlocking(c) ? value(c) : 0)) || aim(sa, best(combat(ai).getAttackers(), c -> 100 - c.getNetCombatDamage())));
            case "Boros Fury-Shield" -> attacked(ai) && aim(sa, biggest(ai));
            case "Reality Ripple" -> attacked(ai) ? aim(sa, biggest(ai)) : aim(sa, doomed(ai, sa));
            case "Whirlpool Whelm" -> attacked(ai) ? aim(sa, biggest(ai)) : before(ai) && aim(sa, best(rivals(ai), c -> value(c) >= 180 || c.isToken() ? value(c) : 0));
            case "Vanish into Memory" -> attacked(ai) && biggest(ai) != null && biggest(ai).getNetPower() >= 4 ? aim(sa, biggest(ai))
                    : before(ai) && aim(sa, best(rivals(ai), c -> c.getNetPower() >= 3 ? 10 * c.getNetPower() - (c.isToken() ? 0 : 5 * c.getNetToughness()) : 0));
            case "Stunning Reversal", "Glorious End" -> attacked(ai) && ComputerUtilCombat.lifeThatWouldRemain(ai, combat(ai)) < 1;
            case "Simulacrum" -> simulacrum(ai, sa);
            // ---- a fight
            case "Righteousness" -> boost(ai, sa, c -> 7, c -> 7);
            case "Might of the Nephilim" -> boost(ai, sa, c -> 2 * c.getColor().countColors(), c -> 2 * c.getColor().countColors());
            case "Wings of Velis Vel" -> boost(ai, sa, c -> 4 - c.getNetPower(), c -> 4 - c.getNetToughness());
            case "Undying Evil" -> aim(sa, doomed(ai, sa));
            case "Overblaze" -> ownBlocks(ai) && aim(sa, best(combat(ai).getAttackers(), c -> through(ai, c) && (c.getNetCombatDamage() >= 5 || wins(ai, c, c.getNetCombatDamage())) ? c.getNetCombatDamage() : 0));
            case "Hatred" -> hatred(ai, sa);
            case "Exponential Growth" -> growth(ai, sa);
            case "Arcbond" -> arcbond(ai, sa);
            case "Dragonrage" -> ownBlocks(ai) && combat(ai).getAttackers().size() >= 3 && combat(ai).getAttackers().stream().anyMatch(c -> through(ai, c));
            case "Mercadia's Downfall" -> ownBlocks(ai) && combat(ai).getAttackers().stream().filter(c -> through(ai, c)).mapToInt(c ->
                    CardLists.count(combat(ai).getDefenderPlayerByAttacker(c).getLandsInPlay(), l -> !l.isBasicLand())).sum() >= 5;
            case "Foul-Tongue Shriek" -> ownBlocks(ai) && (combat(ai).getAttackers().size() >= 3 || ai.getOpponents().anyMatch(p -> p.getLife() <= combat(ai).getAttackers().size()))
                    && aim(sa, leastLife(ai, sa));
            case "Roar of Challenge" -> roar(ai, sa);
            case "Warriors' Lesson" -> lesson(ai, sa);
            case "Carrion" -> SmartMore.sacrifices(ai, sa) != null && ai.getGame().getStack().isEmpty() && (fight(ai) || before(ai) || main2(ai));
            // ---- a card for a card
            case "Twisted Image" -> main2(ai) && aim(sa, best(rivals(ai), c -> c.isCreature() && c.getNetPower() == 0 ? value(c) : 0)) || cantrip(ai, sa, false);
            case "Cerulean Wisps" -> cantrip(ai, sa, true);
            case "Niveous Wisps", "Provoke", "Irresistible Prey" -> cantrip(ai, sa, false);
            case "Verdant Rebirth" -> aim(sa, doomed(ai, sa)) || cantrip(ai, sa, true);
            case "Shimmering Mirage" -> (before(ai) || main2(ai)) && aimSub(ai, sa, best(ai.getOpponents().getCardsIn(ZoneType.Battlefield), c -> c.isLand() ? c.isBasicLand() ? 1 : 2 : 0));
            case "Thermal Flux" -> (before(ai) || main2(ai)) && mode(ai, sa, 0, ai.getOpponents().getCardsIn(ZoneType.Battlefield), c -> c.isLand() ? 1 : 0);
            case "Sapphire Charm" -> attacked(ai) && biggest(ai) != null ? mode(ai, sa, 2, new CardCollection(biggest(ai)), c -> 1) : before(ai) && mode(ai, sa, 0, null, null);
            case "Abundant Harvest" -> main(ai);
            // ---- creatures that leave and come back
            case "Displace", "Siren's Ruse", "Flicker of Fate" -> flicker(ai, sa, 25);
            case "Illusionist's Stratagem" -> flicker(ai, sa, 0);
            case "Ghostway" -> ghostway(ai);
            // ---- more mana for a card that waits
            case "Irencrag Feat" -> main(ai) && waiting(ai, rest(ai, sa) + 4, 7, MagicColor.RED, rest(ai, sa), c -> true);
            case "Energy Tap" -> main(ai) && aim(sa, CardLists.filter(ai.getCreaturesInPlay(), c -> c.isUntapped() && sa.canTarget(c) && waiting(ai, rest(ai, sa), rest(ai, sa) + c.getCMC(), (byte) 0, rest(ai, sa), x -> true))
                    .stream().min(Comparator.comparingInt(Card::getCMC)).orElse(null));
            case "Early Harvest" -> main2(ai) && waiting(ai, rest(ai, sa) + 3, CardLists.count(ai.getLandsInPlay(), Card::isBasicLand), (byte) 0, 99, x -> true) && aim(sa, ai);
            case "Turnabout" -> turnabout(ai, sa);
            case "Sacrifice", "Burnt Offering", "Metamorphosis" -> main(ai) && offered(ai, sa) != null ? Boolean.TRUE : null; // SmartPlan: with a token or a small one
            case "Storm King's Thunder" -> thunder(ai, sa);
            case "Savage Summoning" -> main(ai) && next(ai, rest(ai, sa), Card::isCreature) != null;
            case "Ride the Avalanche" -> main(ai) && next(ai, rest(ai, sa), c -> c.isCreature() && c.getCMC() >= 2) != null;
            case "Mystic Reflection" -> reflection(ai, sa);
            // ---- a card from the library or a graveyard
            case "Summoner's Pact" -> main(ai) && paysNextUpkeep(ai) && ai.getCardsIn(ZoneType.Library).anyMatch(c -> c.isCreature() && c.isGreen() && c.getCMC() >= 3 && c.getCMC() <= ComputerUtilMana.getAvailableManaEstimate(ai, false));
            case "Bring to Light" -> main(ai) && ai.getCardsIn(ZoneType.Library).anyMatch(c -> c.isCreature() && c.getCMC() >= 2 && c.getCMC() <= colors(ai)) && colors(ai) >= 3;
            case "Praetor's Grasp", "Knowledge Exploitation", "Worst Fears", "Choice of Damnations" -> main2(ai) && aim(sa, strongest(ai, sa));
            case "Quiet Speculation" -> main(ai) && CardLists.count(ai.getCardsIn(ZoneType.Library), c -> c.hasKeyword(Keyword.FLASHBACK)) >= 2 && aim(sa, ai);
            case "Insidious Dreams" -> insidious(ai, sa);
            case "Mana Severance" -> main2(ai) && ai.getLandsInPlay().size() >= 7 && ai.getCardsIn(ZoneType.Library).size() >= 30;
            case "Surreal Memoir" -> main(ai) && ai.getCardsIn(ZoneType.Graveyard).anyMatch(Card::isInstant);
            case "Rescue from the Underworld" -> (before(ai) || main2(ai)) && ai.getCreaturesInPlay().anyMatch(c -> !c.isToken() && !c.isCommander())
                    && aim(sa, best(ai.getCardsIn(ZoneType.Graveyard), c -> c.isCreature() && value(c) >= 160 ? value(c) : 0));
            case "Hour of Eternity" -> eternity(ai, sa);
            case "Command the Dreadhorde" -> dreadhorde(ai, sa);
            case "Day's Undoing", "Wheel of Potential" -> main2(ai) && ai.getCardsIn(ZoneType.Hand).size() <= 2 && ai.getCardsIn(ZoneType.Library).size() > 20;
            // ---- lands that fight, permanents that shoot
            case "Sylvan Awakening" -> landAttack(ai, sa, true);
            case "Natural Affinity" -> landAttack(ai, sa, false);
            case "Rude Awakening" -> landAttack(ai, sa, false) && mode(ai, sa, 1, null, null);
            case "Retraction Helix", "Banishing Knack" -> main(ai) && ai.getOpponents().getCardsIn(ZoneType.Battlefield).anyMatch(c -> !c.isLand() && SmartAny.worth(c) >= 130)
                    && aim(sa, CardLists.filter(ai.getCreaturesInPlay(), c -> c.isUntapped() && !c.isSick() && sa.canTarget(c)).stream().min(Comparator.comparingInt(Card::getNetCombatDamage)).orElse(null));
            case "Flame Fusillade" -> main2(ai) && CardLists.count(ai.getCardsIn(ZoneType.Battlefield), c -> c.isUntapped() && !(c.isCreature() && c.isSick())) - sa.getHostCard().getCMC() >= 4;
            case "Magnetic Theft" -> theft(ai, sa);
            // ---- a spell on the stack
            case "Refuse", "Refuse // Cooperate" -> top(ai, 4) != null && !top(ai, 4).isTrigger() && aim(sa, top(ai, 4));
            case "Hallow" -> top(ai, 1) != null && ComputerUtil.predictDamageFromSpell(top(ai, 1), ai) >= 4 && aim(sa, top(ai, 1));
            case "Autumn's Veil" -> top(ai, 1) != null && (top(ai, 1).getHostCard().isBlue() || top(ai, 1).getHostCard().isBlack())
                    && (top(ai, 1).getApi() == ApiType.Counter || top(ai, 1).getTargets().getTargetCards().stream().anyMatch(c -> c.isCreature() && c.getController() == ai));
            case "Gather Specimens" -> top(ai, 4) != null && top(ai, 4).isSpell() && top(ai, 4).getHostCard().isCreature();
            case "Split Decision" -> split(ai, sa);
            case "Sudden Substitution" -> top(ai, 5) != null && top(ai, 5).isSpell() && !top(ai, 5).getHostCard().isCreature() && aim(sa, top(ai, 5)) && sub(ai, sa)
                    && aim(sa.getSubAbility(), CardLists.filter(ai.getCreaturesInPlay(), c -> !c.isCommander() && value(c) < 200).stream().min(Comparator.comparingInt(SmartMoments::value)).orElse(null));
            case "Spy Network" -> before(ai) && aim(sa, strongest(ai, sa));
            // ---- removal
            case "Repentance" -> main(ai) && aim(sa, best(rivals(ai), c -> c.getNetPower() >= c.getLethalDamage() && !c.hasKeyword(Keyword.INDESTRUCTIBLE) ? value(c) : 0));
            case "Monstrous Emergence" -> emergence(ai, sa);
            case "Echoing Ruin" -> main(ai) && aim(sa, best(ai.getOpponents().getCardsIn(ZoneType.Battlefield), c -> c.isArtifact() ? SmartAny.worth(c) : 0));
            case "Wake of Destruction" -> wake(ai, sa);
            case "Drown in Filth" -> main2(ai) && aimSub(ai, sa, best(rivals(ai), c -> c.getNetToughness() <= CardLists.count(ai.getCardsIn(ZoneType.Graveyard), Card::isLand) + 1 ? value(c) : 0));
            case "Reweave" -> main2(ai) && aim(sa, best(rivals(ai), c -> value(c) >= 240 ? value(c) : 0));
            case "Firestorm" -> firestorm(ai, sa);
            case "Sickening Dreams" -> dreams(ai, sa);
            case "Solar Blaze" -> main(ai) && wipe(ai, c -> c.getNetPower() >= c.getLethalDamage() && !c.hasKeyword(Keyword.INDESTRUCTIBLE)) >= 150;
            case "Wrath of the Skies" -> skies(ai, sa);
            case "Desolation Giant" -> ai.getGame().getStack().isEmpty() && (sa.isKicked() ? main(ai) && wipe(ai, Card::isCreature) >= 150 : main2(ai) && ai.getCreaturesInPlay().isEmpty());
            case "Reverse the Sands" -> main(ai) && richest(ai) != null && richest(ai).getLife() >= ai.getLife() + 10;
            case "Aether Snap" -> main2(ai) && wipe(ai, Card::isToken) >= 250;
            case "Covetous Elegy" -> main2(ai) && keeps(ai, 2, Card::isCreature) >= 100;
            case "Bite of the Black Rose" -> main2(ai) && (wipe(ai, c -> c.getController().isOpponentOf(ai) && c.getNetToughness() <= 2) >= 150 || ai.getOpponents().stream().filter(p -> p.getCardsIn(ZoneType.Hand).size() >= 2).count() * 2 > ai.getOpponents().size());
            case "Peer Pressure" -> main(ai) && peers(ai) != null;
            case "Order of Succession" -> main2(ai) && ai.getOpponents().stream().allMatch(p -> top(p.getCreaturesInPlay()) >= top(ai.getCreaturesInPlay()) + 40);
            // ---- everything changes hands or goes: only from behind
            case "Sway of the Stars", "Scrambleverse", "Decree of Annihilation" -> main2(ai) && 2 * all(ai) < ai.getOpponents().stream().mapToInt(SmartMoments::all).max().orElse(0);
            case "Biorhythm" -> main(ai) && biorhythm(ai);
            case "Firecat Blitz" -> blitz(ai, sa);
            case "Give", "Give // Take" -> main1(ai) && aim(sa, best(ai.getCreaturesInPlay(), c -> CombatUtil.canAttack(c) ? value(c) : 0));
            default -> SmartReturns.decide(ai, sa);
        };
    }

    // ------------------------------------------------------------------ moments

    static boolean main1(final Player ai) {
        return ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai);
    }

    static boolean main2(final Player ai) {
        return ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.MAIN2, ai);
    }

    static boolean main(final Player ai) {
        return main1(ai) || main2(ai);
    }

    /** The end of the turn before its own. */
    static boolean before(final Player ai) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        return ai.getGame().getStack().isEmpty() && ph.is(PhaseType.END_OF_TURN) && ph.getNextTurn() == ai;
    }

    static Combat combat(final Player ai) {
        return ai.getGame().getCombat();
    }

    /** Blockers are there, nothing on the stack. */
    static boolean fight(final Player ai) {
        return combat(ai) != null && ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.COMBAT_DECLARE_BLOCKERS);
    }

    static boolean ownBlocks(final Player ai) {
        return fight(ai) && ai.getGame().getPhaseHandler().isPlayerTurn(ai);
    }

    static boolean attacked(final Player ai) {
        return fight(ai) && ai.getGame().getPhaseHandler().getPlayerTurn().isOpponentOf(ai) && SmartAny.hurts(ai, combat(ai));
    }

    /** An opponent's spell or ability on top of the stack whose card costs at least this much. */
    private static SpellAbility top(final Player ai, final int cost) {
        final SpellAbility top = ai.getGame().getStack().isEmpty() ? null : ai.getGame().getStack().peekAbility();
        return top == null || top.getActivatingPlayer() == null || !top.getActivatingPlayer().isOpponentOf(ai) || top.getHostCard() == null || top.getHostCard().getCMC() < cost ? null : top;
    }

    // ------------------------------------------------------------------ what things are worth, targets

    static int value(final Card c) {
        return c.isCreature() ? ComputerUtilCard.evaluateCreature(c) : SmartAny.worth(c);
    }

    static int worth(final CardCollectionView list) {
        return list.stream().mapToInt(SmartMoments::value).sum();
    }

    private static int top(final CardCollectionView list) {
        return list.stream().mapToInt(SmartMoments::value).max().orElse(0);
    }

    private static int all(final Player p) {
        return p.getCardsIn(ZoneType.Battlefield).stream().mapToInt(SmartAny::worth).sum();
    }

    static CardCollectionView rivals(final Player ai) {
        return ai.getOpponents().getCreaturesInPlay();
    }

    static Card best(final Iterable<Card> list, final ToIntFunction<Card> value) {
        Card best = null;
        int most = 0;
        for (final Card c : list) {
            final int v = value.applyAsInt(c);
            if (v > most) {
                most = v;
                best = c;
            }
        }
        return best;
    }

    static boolean aim(final SpellAbility sa, final forge.game.GameObject at) {
        if (at == null) {
            return false;
        }
        sa.resetTargets();
        return (at instanceof SpellAbility s ? sa.canTargetSpellAbility(s) : sa.canTarget(at)) && sa.getTargets().add(at);
    }

    private static boolean sub(final Player ai, final SpellAbility sa) {
        if (sa.getSubAbility() == null) {
            return false;
        }
        sa.getSubAbility().setActivatingPlayer(ai);
        return true;
    }

    private static boolean aimSub(final Player ai, final SpellAbility sa, final Card at) {
        SpellAbility s = sa.getSubAbility();
        while (s != null && !s.usesTargeting()) {
            s = s.getSubAbility();
        }
        if (s == null) {
            return false;
        }
        s.setActivatingPlayer(ai);
        return aim(s, at);
    }

    private static Player leastLife(final Player ai, final SpellAbility sa) {
        return ai.getOpponents().stream().filter(sa::canTarget).min(Comparator.comparingInt(Player::getLife)).orElse(null);
    }

    static Player strongest(final Player ai, final SpellAbility sa) {
        return ai.getOpponents().stream().filter(sa::canTarget).max(Comparator.comparingInt(SmartMoments::all)).orElse(null);
    }

    /** One mode of a "choose one" spell, with the best target of this list (null: the mode needs none, or a player: itself). */
    static boolean mode(final Player ai, final SpellAbility sa, final int which, final CardCollectionView list, final ToIntFunction<Card> value) {
        sa.setChosenList(null);
        sa.setSubAbility(null);
        final List<AbilitySub> modes = Lists.newArrayList(CharmEffect.makePossibleOptions(sa));
        if (which >= modes.size()) {
            return false;
        }
        final AbilitySub mode = modes.get(which);
        mode.setActivatingPlayer(ai);
        if (mode.usesTargeting() && !(list == null ? aim(mode, ai) : aim(mode, best(CardLists.filter(list, mode::canTarget), value)))) {
            return false;
        }
        final List<AbilitySub> chosen = Lists.newArrayList(mode);
        sa.setChosenList(chosen);
        CharmEffect.chainAbilities(sa, chosen);
        return true;
    }

    // ------------------------------------------------------------------ combat

    /** The attacker that gets through to the AI and hits the hardest. */
    private static Card biggest(final Player ai) {
        return best(combat(ai).getAttackersOf(ai), c -> combat(ai).isUnblocked(c) ? c.getNetCombatDamage() : 0);
    }

    static boolean through(final Player ai, final Card c) {
        return c.getController() == ai && combat(ai).isAttacking(c) && combat(ai).isUnblocked(c);
    }

    /** With this much more damage from an unblocked attacker the player it attacks is dead. */
    private static boolean wins(final Player ai, final Card c, final int more) {
        final Player rival = combat(ai).getDefenderPlayerByAttacker(c);
        int damage = more;
        for (final Card a : combat(ai).getAttackersOf(rival)) {
            damage += through(ai, a) ? a.getNetCombatDamage() : 0;
        }
        return rival != null && damage >= rival.getLife() && damage - more < rival.getLife();
    }

    /** Its creatures that this combat kills. */
    private static CardCollection dying(final Player ai) {
        return CardLists.filter(ai.getCreaturesInPlay(), c -> (combat(ai).isAttacking(c) || combat(ai).isBlocking(c)) && ComputerUtilCombat.combatantWouldBeDestroyed(ai, c, combat(ai)));
    }

    /** The best of its creatures (no token) that is about to die: in this combat or by what is on top of the stack. */
    static Card doomed(final Player ai, final SpellAbility sa) {
        return best(endangered(ai), c -> c.isToken() || c.getCounters(CounterEnumType.P1P1) > 0 || !sa.canTarget(c) ? 0 : value(c));
    }

    /** All of them. */
    static CardCollection endangered(final Player ai) {
        final CardCollection list = new CardCollection();
        if (fight(ai)) {
            list.addAll(dying(ai));
        } else if (top(ai, 0) != null) {
            for (final forge.game.GameObject o : ComputerUtil.predictThreatenedObjects(ai, null)) {
                if (o instanceof Card c && c.isCreature() && c.getController() == ai) {
                    list.add(c);
                }
            }
        }
        return list;
    }

    /** +X/+Y for the creature of its own that then survives, kills or wins. */
    static boolean boost(final Player ai, final SpellAbility sa, final ToIntFunction<Card> power, final ToIntFunction<Card> toughness) {
        if (!fight(ai)) {
            return false;
        }
        final Combat combat = combat(ai);
        final Card best = best(ai.getCreaturesInPlay(), c -> {
            final int up = power.applyAsInt(c), wide = toughness.applyAsInt(c);
            if (!sa.canTarget(c) || up <= 0 && wide <= 0) {
                return 0;
            }
            if (through(ai, c)) {
                return wins(ai, c, up) ? 900 : 15 * up;
            }
            if (!combat.isAttacking(c) && !combat.isBlocking(c)) {
                return 0;
            }
            int gain = 0, hit = 0, strength = c.getNetCombatDamage();
            for (final Card f : combat.isAttacking(c) ? combat.getBlockers(c) : combat.getAttackersBlockedBy(c)) {
                hit += f.getNetCombatDamage();
                gain += strength < f.getLethalDamage() && strength + up >= f.getLethalDamage() && !f.hasKeyword(Keyword.INDESTRUCTIBLE) ? value(f) : 0;
            }
            return gain + (hit >= c.getLethalDamage() && hit < c.getLethalDamage() + wide ? value(c) : 0);
        });
        if (best == null) {
            return false;
        }
        final int up = power.applyAsInt(best);
        return (!through(ai, best) || up >= 7 || wins(ai, best, up)) && aim(sa, best);
    }

    private static boolean hatred(final Player ai, final SpellAbility sa) {
        if (!ownBlocks(ai)) {
            return false;
        }
        for (final Card c : combat(ai).getAttackers()) {
            if (!through(ai, c) || !sa.canTarget(c)) {
                continue;
            }
            for (int x = 1; x < ai.getLife(); x++) {
                if (wins(ai, c, x) && (ai.getOpponents().size() == 1 || ai.getLife() - x >= 10) && ai.canPayLife(x, false, sa)) {
                    sa.setXManaCostPaid(x);
                    return aim(sa, c);
                }
            }
        }
        return false;
    }

    /** Doubles a creature's power X times before an attack nobody can block. */
    private static boolean growth(final Player ai, final SpellAbility sa) {
        final int x = Math.min(rest(ai, sa) / 2, 6);
        if (!main1(ai) || x < 1) {
            return false;
        }
        final Card best = best(ai.getCreaturesInPlay(), c -> sa.canTarget(c) && c.getNetPower() > 0 && ai.getOpponents().anyMatch(p -> CombatUtil.canAttack(c, p)
                && (c.hasKeyword(Keyword.TRAMPLE) || p.getCreaturesInPlay().stream().noneMatch(b -> CombatUtil.canBlock(c, b)))) ? c.getNetPower() : 0);
        if (best == null || best.getNetPower() << x < 8) {
            return false;
        }
        sa.setXManaCostPaid(x);
        return aim(sa, best);
    }

    /** What the marked creature is dealt it deals to every other creature and every player. */
    private static boolean arcbond(final Player ai, final SpellAbility sa) {
        if (!fight(ai)) {
            return false;
        }
        final Combat combat = combat(ai);
        final Card best = best(ai.getGame().getCardsIn(ZoneType.Battlefield), c -> {
            if (!c.isCreature() || !combat.isAttacking(c) && !combat.isBlocking(c) || !sa.canTarget(c)) {
                return 0;
            }
            int hit = 0;
            for (final Card f : combat.isAttacking(c) ? combat.getBlockers(c) : combat.getAttackersBlockedBy(c)) {
                hit += f.getNetCombatDamage();
            }
            final int n = hit;
            if (n < 2 || ai.getLife() <= n + 3) {
                return 0;
            }
            return wipe(ai, x -> x != c && x.getLethalDamage() <= n && !x.hasKeyword(Keyword.INDESTRUCTIBLE)) + (ai.getOpponents().anyMatch(p -> p.getLife() <= n) ? 500 : 0) + 10 * n;
        });
        return best != null && best(new CardCollection(best), c -> 1) != null && arcValue(ai, best, sa) && aim(sa, best);
    }

    private static boolean arcValue(final Player ai, final Card c, final SpellAbility sa) {
        int n = 0;
        for (final Card f : combat(ai).isAttacking(c) ? combat(ai).getBlockers(c) : combat(ai).getAttackersBlockedBy(c)) {
            n += f.getNetCombatDamage();
        }
        final int hit = n;
        return ai.getOpponents().anyMatch(p -> p.getLife() <= hit) || wipe(ai, x -> x != c && x.getLethalDamage() <= hit && !x.hasKeyword(Keyword.INDESTRUCTIBLE)) >= 100;
    }

    /** Everything blocks this one: a creature big enough to live through it, or all the others get through and win. */
    private static boolean roar(final Player ai, final SpellAbility sa) {
        if (!main1(ai)) {
            return false;
        }
        for (final Player rival : ai.getOpponents()) {
            final CardCollection walls = CardLists.filter(rival.getCreaturesInPlay(), Card::isUntapped);
            final CardCollection attackers = CardLists.filter(ai.getCreaturesInPlay(), c -> CombatUtil.canAttack(c, rival) && c.getNetCombatDamage() > 0);
            final Card bait = attackers.stream().filter(sa::canTarget).max(Comparator.comparingInt(Card::getNetPower)).orElse(null);
            if (bait == null || walls.isEmpty()) {
                continue;
            }
            final Card least = attackers.stream().filter(sa::canTarget).min(Comparator.comparingInt(Card::getNetCombatDamage)).orElse(bait);
            if (attackers.stream().mapToInt(Card::getNetCombatDamage).sum() - least.getNetCombatDamage() >= rival.getLife()) {
                return aim(sa, least);
            }
            if (bait.getNetPower() >= 4 && walls.stream().anyMatch(w -> w.getLethalDamage() <= bait.getNetPower() && value(w) >= 120)) {
                return aim(sa, bait);
            }
        }
        return false;
    }

    /** Up to two of its attackers that get through draw a card each. */
    private static boolean lesson(final Player ai, final SpellAbility sa) {
        if (!ownBlocks(ai)) {
            return false;
        }
        sa.resetTargets();
        for (final Card c : combat(ai).getAttackers()) {
            if (through(ai, c) && c.getNetCombatDamage() > 0 && sa.canTarget(c) && sa.canAddMoreTarget()) {
                sa.getTargets().add(c);
            }
        }
        return sa.getTargets().size() >= 1;
    }

    private static boolean simulacrum(final Player ai, final SpellAbility sa) {
        if (!before(ai) && !main2(ai) && !(ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.END_OF_TURN)) || !sub(ai, sa)) {
            return false;
        }
        final int x = AbilityUtils.calculateAmount(sa.getHostCard(), sa.getParam("LifeAmount"), sa);
        final Card holds = ai.getCreaturesInPlay().stream().filter(c -> c.getLethalDamage() > x).findFirst().orElse(null);
        return x >= (holds != null ? 4 : 7) && aimSub(ai, sa, holds != null ? holds : ai.getCreaturesInPlay().stream().filter(c -> !c.isCommander()).min(Comparator.comparingInt(SmartMoments::value)).orElse(null));
    }

    // ------------------------------------------------------------------ cards that replace themselves, blinking

    private static boolean cantrip(final Player ai, final SpellAbility sa, final boolean own) {
        if (!before(ai) && !main2(ai)) {
            return false;
        }
        final Card first = best(own ? ai.getCreaturesInPlay() : rivals(ai), c -> sa.canTarget(c) ? 1 + (own && c.isTapped() ? 5 : 0) + value(c) / 100 : 0);
        return aim(sa, first != null ? first : best(own ? rivals(ai) : ai.getCreaturesInPlay(), c -> sa.canTarget(c) ? 1 : 0));
    }

    /** For nothing threatened: what enters again gives something, or an opponent's big token is gone for good. */
    private static Boolean flicker(final Player ai, final SpellAbility sa, final int least) {
        if (!ai.getGame().getStack().isEmpty() || fight(ai)) {
            return null; // SmartBlink saves creatures
        }
        if (!before(ai) && !main2(ai)) {
            return false;
        }
        final Card token = best(rivals(ai), c -> c.isToken() && value(c) >= 140 && sa.canTarget(c) ? value(c) : 0);
        if (token != null) {
            return aim(sa, token);
        }
        final List<Card> own = new ArrayList<>(CardLists.filter(ai.getCreaturesInPlay(), c -> sa.canTarget(c) && !c.isToken() && SmartBlink.gain(ai, c) >= Math.max(0, least)));
        own.sort(Comparator.comparingInt((Card c) -> SmartBlink.gain(ai, c)).reversed());
        sa.resetTargets();
        for (final Card c : own) {
            if (sa.canAddMoreTarget() && sa.canTarget(c)) {
                sa.getTargets().add(c);
            }
        }
        return !sa.getTargets().isEmpty() && sa.isTargetNumberValid();
    }

    private static boolean ghostway(final Player ai) {
        final SpellAbility top = top(ai, 1);
        if (top != null) {
            return (top.getApi() == ApiType.DestroyAll || top.getApi() == ApiType.DamageAll || top.getApi() == ApiType.PumpAll)
                    && CardLists.count(ai.getCreaturesInPlay(), c -> !c.isToken() && ComputerUtil.predictCreatureWillDieThisTurn(ai, c, null)) >= 2;
        }
        return main2(ai) && ai.getCreaturesInPlay().stream().noneMatch(c -> c.isToken() && value(c) > 120)
                && ai.getCreaturesInPlay().stream().mapToInt(c -> Math.max(0, SmartBlink.gain(ai, c))).sum() >= 70;
    }

    // ------------------------------------------------------------------ mana

    /** Mana left after this spell. */
    static int rest(final Player ai, final SpellAbility sa) {
        return ComputerUtilMana.determineLeftoverMana(sa, ai, false);
    }

    /** The best other card in its hand that it can cast with this much. */
    static Card next(final Player ai, final int mana, final Predicate<Card> kind) {
        return best(ai.getCardsIn(ZoneType.Hand), c -> !c.isLand() && c.getCMC() > 0 && c.getCMC() <= mana && kind.test(c) && SmartMore.usable(ai, c) && ComputerUtilMana.hasEnoughManaSourcesToCast(c.getFirstSpellAbility(), ai)
                ? 10 * c.getCMC() + 1 : 0);
    }

    /** A card in its hand that costs more than it has now and no more than it will have; what isn't of this color must come from the rest. */
    private static boolean waiting(final Player ai, final int now, final int then, final byte color, final int others, final Predicate<Card> kind) {
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (c.isLand() || c.getManaCost() == null || c.getCMC() <= now || c.getCMC() > then || !(c.isPermanent() || c.isSorcery()) || !SmartMore.usable(ai, c) || !kind.test(c)) {
                continue;
            }
            int colored = 0;
            for (final ManaCostShard s : c.getManaCost()) {
                colored += s.getColorMask() == 0 || s.isColor(color) ? 0 : 1;
            }
            if (colored <= others) {
                return true;
            }
        }
        return false;
    }

    /** The creature it gives up for as much mana as it cost: with that it casts something worth clearly more; null = none. */
    static Card offered(final Player ai, final SpellAbility sa) {
        final boolean creature = "Metamorphosis".equals(sa.getHostCard().getName());
        final byte color = (byte) (creature ? MagicColor.ALL_COLORS : "Sacrifice".equals(sa.getHostCard().getName()) ? MagicColor.BLACK : MagicColor.BLACK | MagicColor.RED);
        final int rest = rest(ai, sa);
        return ai.getCreaturesInPlay().stream().filter(c -> c.getCMC() >= 2 && !c.isCommander() && c.canBeSacrificedBy(sa, false) && value(c) <= 250
                && waiting(ai, rest + 1, rest + c.getCMC() + (creature ? 1 : 0), color, rest, n -> (n.isCreature() || !creature && n.isPermanent()) && value(n) >= value(c) + 60))
                .min(Comparator.comparingInt(SmartMoments::value)).orElse(null);
    }

    /** {2}{G}{G} at its next upkeep, or the game is lost: from lands alone, with one to spare, and for every Pact it cast this turn. */
    private static boolean paysNextUpkeep(final Player ai) {
        int pacts = 1;
        for (final SpellAbility cast : ai.getGame().getStack().getSpellsCastThisTurn()) {
            final Card c = cast.getHostCard();
            if (cast.getActivatingPlayer() == ai && c != null && c.getName().contains("Pact")) {
                if (!"Summoner's Pact".equals(c.getName())) {
                    return false; // another colour to pay as well
                }
                pacts++;
            }
        }
        final CardCollection lands = CardLists.filter(ai.getLandsInPlay(), c -> !c.getManaAbilities().isEmpty() && c.canUntap(ai, true));
        final int green = CardLists.count(lands, c -> c.getManaAbilities().stream().anyMatch(m -> m.canProduce("G")));
        return lands.size() > 4 * pacts && green > 2 * pacts;
    }

    /** How many colors its lands and rocks give: converge counts them. */
    private static int colors(final Player ai) {
        int n = 0;
        for (final String one : List.of("W", "U", "B", "R", "G")) {
            n += ai.getCardsIn(ZoneType.Battlefield).anyMatch(c -> c.getManaAbilities().stream().anyMatch(m -> m.canProduce(one))) ? 1 : 0;
        }
        return n;
    }

    /** Life becomes the number of creatures: when every opponent is out, or when they lose clearly more than it does and it keeps enough. */
    private static boolean biorhythm(final Player ai) {
        final int own = ai.getCreaturesInPlay().size();
        if (own > 0 && ai.getOpponents().stream().allMatch(p -> p.getCreaturesInPlay().isEmpty())) {
            return true;
        }
        final int least = ai.getOpponents().stream().mapToInt(p -> p.getLife() - p.getCreaturesInPlay().size()).min().orElse(0);
        return own >= 5 && least >= ai.getLife() - own + 5 && ai.getOpponents().stream().allMatch(p -> p.getCreaturesInPlay().size() + 2 <= own);
    }

    /** Turnabout: its own lands again for a big card, the way free for an attack that wins, or an attack that never comes. */
    private static boolean turnabout(final Player ai, final SpellAbility sa) {
        if (!sub(ai, sa)) {
            return false;
        }
        if (main2(ai) && waiting(ai, rest(ai, sa) + 4, ai.getLandsInPlay().size(), (byte) 0, 99, c -> true)) {
            return aim(sa.getSubAbility(), ai);
        }
        if (main1(ai)) {
            for (final Player rival : ai.getOpponents()) {
                if (rival.getCreaturesInPlay().anyMatch(Card::isUntapped)
                        && ai.getCreaturesInPlay().stream().filter(c -> CombatUtil.canAttack(c, rival)).mapToInt(Card::getNetCombatDamage).sum() >= rival.getLife()) {
                    return aim(sa.getSubAbility(), rival);
                }
            }
        }
        return SmartMore.noAttack(ai) && aim(sa.getSubAbility(), ai.getGame().getPhaseHandler().getPlayerTurn());
    }

    private static boolean is(final Player ai, final SpellAbility sa, final String name) {
        return sa != null && sa.getHostCard() != null && name.equals(sa.getHostCard().getName()) && SmartCasts.ignoresMark(ai, sa);
    }

    /** The type for Turnabout; null = as usual. */
    static String kind(final Player ai, final SpellAbility sa) {
        return !is(ai, sa, "Turnabout") || sa.getSubAbility() == null ? null : sa.getSubAbility().getTargets().contains(ai) ? "Land" : "Creature";
    }

    private static Player richest(final Player ai) {
        return ai.getOpponents().stream().max(Comparator.comparingInt(Player::getLife)).orElse(null);
    }

    /** Reverse the Sands: itself and the opponent with the most life change places; null = another card. */
    static List<Player> redistributed(final Player ai, final SpellAbility sa) {
        return !is(ai, sa, "Reverse the Sands") || richest(ai) == null ? null : richest(ai).getLife() <= ai.getLife() ? List.of() : List.of(ai, richest(ai));
    }

    /** "Of your choice": Volcano Hellion deals its target what kills it, not as much as there is mana left. */
    static Integer number(final Player ai, final SpellAbility sa, final int min, final int max) {
        final SpellAbility damage = is(ai, sa, "Volcano Hellion") ? sa.getSubAbility() : null;
        final Card at = damage == null ? null : damage.getTargetCard();
        final int kills = at == null || !at.getController().isOpponentOf(ai) ? 0 : at.getLethalDamage();
        return damage == null ? null : kills < min || kills > max || kills + 5 > ai.getLife() ? min : kills;
    }

    /** The life total this player gets of them. */
    static Integer newLife(final Player ai, final SpellAbility sa, final List<Integer> totals, final Player who) {
        return !is(ai, sa, "Reverse the Sands") || totals.isEmpty() ? null : who.isOpponentOf(ai) ? java.util.Collections.min(totals) : java.util.Collections.max(totals);
    }

    private static boolean thunder(final Player ai, final SpellAbility sa) {
        if (!main(ai)) {
            return false;
        }
        final int left = rest(ai, sa);
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            final SpellAbility spell = c == sa.getHostCard() || !c.isInstant() && !c.isSorcery() || c.getCMC() >= left || !SmartMore.usable(ai, c) ? null : c.getFirstSpellAbility();
            if (spell == null || spell.getApi() == ApiType.Counter || spell.costHasManaX()) {
                continue;
            }
            spell.setActivatingPlayer(ai);
            if (((PlayerControllerAi) ai.getController()).getAi().canPlaySa(spell) == AiPlayDecision.WillPlay) {
                sa.setXManaCostPaid(left - c.getCMC());
                return true;
            }
        }
        return false;
    }

    private static boolean reflection(final Player ai, final SpellAbility sa) {
        final Card next = main(ai) ? next(ai, rest(ai, sa), Card::isCreature) : null;
        return next != null && aim(sa, best(ai.getGame().getCardsIn(ZoneType.Battlefield), c -> c.isCreature() && sa.canTarget(c) && value(c) >= value(next) + 60 ? value(c) : 0));
    }

    // ------------------------------------------------------------------ library and graveyard

    /** One card it doesn't need for the best one on top. */
    private static boolean insidious(final Player ai, final SpellAbility sa) {
        if (!before(ai) || CardLists.count(ai.getCardsIn(ZoneType.Hand), Card::isLand) < 2 && ai.getCardsIn(ZoneType.Hand).size() < 4) {
            return false;
        }
        sa.setXManaCostPaid(1);
        return true;
    }

    private static boolean eternity(final Player ai, final SpellAbility sa) {
        if (!main2(ai)) {
            return false;
        }
        final List<Card> dead = new ArrayList<>(CardLists.filter(ai.getCardsIn(ZoneType.Graveyard), Card::isCreature));
        dead.sort(Comparator.comparingInt(SmartMoments::value).reversed());
        final int x = Math.min(dead.size(), rest(ai, sa) / 2);
        if (x < 1) {
            return false;
        }
        sa.setXManaCostPaid(x);
        sa.resetTargets();
        for (final Card c : dead) {
            if (sa.getTargets().size() < x && sa.canTarget(c)) {
                sa.getTargets().add(c);
            }
        }
        return sa.getTargets().size() == x;
    }

    /** The best creatures of every graveyard, as many as its life can stand. */
    private static boolean dreadhorde(final Player ai, final SpellAbility sa) {
        if (!main2(ai)) {
            return false;
        }
        final List<Card> dead = new ArrayList<>(CardLists.filter(ai.getGame().getCardsIn(ZoneType.Graveyard), c -> c.isCreature() || c.isPlaneswalker()));
        dead.sort(Comparator.comparingInt((Card c) -> value(c) - 6 * c.getCMC()).reversed());
        int life = ai.getLife() - 12, sum = 0;
        sa.resetTargets();
        for (final Card c : dead) {
            if (c.getCMC() <= life && sa.canTarget(c) && value(c) >= 130) {
                sa.getTargets().add(c);
                life -= c.getCMC();
                sum += value(c);
            }
        }
        return sum >= 200;
    }

    // ------------------------------------------------------------------ lands, equipment

    private static boolean landAttack(final Player ai, final SpellAbility sa, final boolean indestructible) {
        if (!main1(ai)) {
            return false;
        }
        final int lands = Math.min(rest(ai, sa), CardLists.count(ai.getLandsInPlay(), l -> l.isUntapped() && !l.isSick()));
        for (final Player rival : ai.getOpponents()) {
            final int walls = CardLists.count(rival.getCreaturesInPlay(), Card::isUntapped);
            final CardCollection others = CardLists.filter(ai.getCreaturesInPlay(), c -> CombatUtil.canAttack(c, rival));
            final int free = Math.max(0, lands + others.size() - walls);
            final int damage = 2 * Math.min(free, lands) + (free > lands ? others.stream().mapToInt(Card::getNetCombatDamage).sorted().limit(free - lands).sum() : 0);
            if (damage >= rival.getLife() || indestructible && lands - walls >= 3 || walls == 0 && lands >= 4) {
                return true;
            }
        }
        return false;
    }

    /** An Equipment nobody of its own carries, on its best attacker. */
    private static boolean theft(final Player ai, final SpellAbility sa) {
        if (!main1(ai) || !sub(ai, sa)) {
            return false;
        }
        final Card gear = best(ai.getGame().getCardsIn(ZoneType.Battlefield), c -> c.isEquipment() && sa.canTarget(c) && (c.getEquipping() == null || c.getEquipping().getController().isOpponentOf(ai)) ? 1 + c.getCMC() : 0);
        return gear != null && aim(sa, gear) && aim(sa.getSubAbility(), best(ai.getCreaturesInPlay(), c -> CombatUtil.canAttack(c) && c.canBeAttached(gear, sa) ? value(c) : 0));
    }

    /** In a duel the other vote only makes a tie, and a tie copies: its own spell twice. */
    private static boolean split(final Player ai, final SpellAbility sa) {
        final SpellAbility top = ai.getGame().getStack().isEmpty() ? null : ai.getGame().getStack().peekAbility();
        return top != null && top.getActivatingPlayer() == ai && top.isSpell() && ai.getOpponents().size() == 1 && top.getHostCard().getCMC() >= 2 && aim(sa, top);
    }

    // ------------------------------------------------------------------ removal

    /** What goes on the other side less what goes on its own. */
    static int wipe(final Player ai, final Predicate<Card> goes) {
        return worth(CardLists.filter(rivals(ai), goes)) - worth(CardLists.filter(ai.getYourTeam().getCreaturesInPlay(), goes));
    }

    /** Wrath of the Skies: the X at which the others lose the most more than it does. */
    private static boolean skies(final Player ai, final SpellAbility sa) {
        int best = 0, gain = 180;
        for (int x = 1; main2(ai) && x <= Math.min(rest(ai, sa), 8); x++) {
            final int most = x;
            final int value = SmartReturns.lost(ai, c -> (c.isArtifact() || c.isCreature() || c.isEnchantment()) && c.getCMC() <= most);
            if (value > gain) {
                gain = value;
                best = x;
            }
        }
        if (best > 0) {
            sa.setXManaCostPaid(best);
        }
        return best > 0;
    }

    /** Each player keeps its best ones of this kind: what the opponents lose more than the AI, for the average of them. */
    static int keeps(final Player ai, final int n, final Predicate<Card> kind) {
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            final List<Card> list = new ArrayList<>(CardLists.filter(p.getCardsIn(ZoneType.Battlefield), kind));
            list.sort(Comparator.comparingInt(SmartMoments::value).reversed());
            final int lost = list.stream().skip(n).mapToInt(SmartMoments::value).sum();
            sum += p.isOpponentOf(ai) ? lost / ai.getOpponents().size() : -lost;
        }
        return sum;
    }

    /** Its biggest creature in play or in hand hits for its power. */
    private static boolean emergence(final Player ai, final SpellAbility sa) {
        int power = 0;
        for (final Card c : ai.getCardsIn(Lists.newArrayList(ZoneType.Hand, ZoneType.Battlefield))) {
            power = Math.max(power, c.isCreature() ? c.getNetPower() : 0);
        }
        final int n = power;
        return main(ai) && aim(sa, best(rivals(ai), c -> sa.canTarget(c) && ComputerUtilCombat.getEnoughDamageToKill(c, n, sa.getHostCard(), false) <= n ? value(c) : 0));
    }

    private static boolean wake(final Player ai, final SpellAbility sa) {
        final ToIntFunction<Card> same = l -> !l.isLand() ? 0 : CardLists.count(ai.getOpponents().getCardsIn(ZoneType.Battlefield), CardPredicates.nameEquals(l.getName()))
                - 2 * CardLists.count(ai.getLandsInPlay(), CardPredicates.nameEquals(l.getName()));
        final Card best = main2(ai) ? best(ai.getOpponents().getCardsIn(ZoneType.Battlefield), same) : null;
        return best != null && same.applyAsInt(best) >= 2 && aim(sa, best);
    }

    /** X cards for X damage to each of X targets. */
    private static boolean firestorm(final Player ai, final SpellAbility sa) {
        if (!main2(ai) && !before(ai) && !attacked(ai)) {
            return false;
        }
        int gain = 60, x = 0;
        List<forge.game.GameObject> at = List.of();
        for (int n = 1; n <= Math.min(5, ai.getCardsIn(ZoneType.Hand).size() - 1); n++) {
            final int size = n;
            final List<Card> die = new ArrayList<>(CardLists.filter(rivals(ai), c -> sa.canTarget(c) && c.getLethalDamage() <= size && !c.hasKeyword(Keyword.INDESTRUCTIBLE)));
            die.sort(Comparator.comparingInt(SmartMoments::value).reversed());
            final List<forge.game.GameObject> list = new ArrayList<>(die.subList(0, Math.min(n, die.size())));
            final int value = die.stream().limit(n).mapToInt(SmartMoments::value).sum() - 80 * n;
            for (final Player p : ai.getOpponents()) {
                if (list.size() < n && sa.canTarget(p)) {
                    list.add(p);
                }
            }
            if (value > gain && list.size() == n) {
                gain = value;
                x = n;
                at = list;
            }
        }
        if (x == 0) {
            return false;
        }
        sa.setXManaCostPaid(x);
        sa.resetTargets();
        at.forEach(sa.getTargets()::add);
        return sa.getTargets().size() == x;
    }

    /** X cards for X damage to every creature and player. */
    private static boolean dreams(final Player ai, final SpellAbility sa) {
        int gain = 80, x = 0;
        for (int n = 1; main(ai) && n <= Math.min(7, ai.getCardsIn(ZoneType.Hand).size() - 1); n++) {
            final int size = n;
            final int value = wipe(ai, c -> c.getLethalDamage() <= size && !c.hasKeyword(Keyword.INDESTRUCTIBLE)) - 45 * n + (ai.getOpponents().stream().allMatch(p -> p.getLife() <= size) ? 2000 : 0);
            if (value > gain && ai.getLife() > n + 5) {
                gain = value;
                x = n;
            }
        }
        if (x > 0) {
            sa.setXManaCostPaid(x);
        }
        return x > 0;
    }

    /** Peer Pressure: the creature type it has more of than anybody else, with the most to win by it; null = none. */
    static String peers(final Player ai) {
        final Map<String, Integer> gain = new HashMap<>();
        for (final Card c : rivals(ai)) {
            c.getType().getCreatureTypes().forEach(t -> gain.merge(t, value(c), Integer::sum));
        }
        return gain.entrySet().stream().filter(e -> e.getValue() >= 150 && ai.getOpponents().stream().allMatch(p -> count(p, e.getKey()) < count(ai, e.getKey())))
                .max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry.comparingByKey())).map(Map.Entry::getKey).orElse(null);
    }

    private static int count(final Player p, final String type) {
        return CardLists.count(p.getCreaturesInPlay(), c -> c.getType().hasCreatureType(type));
    }

    /** X cats with haste: they win, or nobody is there to block them. */
    private static boolean blitz(final Player ai, final SpellAbility sa) {
        if (!main1(ai) || !sa.costHasManaX()) {
            return false; // its flashback would cost the Mountains
        }
        final int x = rest(ai, sa);
        for (final Player rival : ai.getOpponents()) {
            final int walls = CardLists.count(rival.getCreaturesInPlay(), Card::isUntapped);
            if (x >= 3 && (x - walls >= rival.getLife() || walls == 0 && x >= 5)) {
                sa.setXManaCostPaid(x);
                return true;
            }
        }
        return false;
    }
}
