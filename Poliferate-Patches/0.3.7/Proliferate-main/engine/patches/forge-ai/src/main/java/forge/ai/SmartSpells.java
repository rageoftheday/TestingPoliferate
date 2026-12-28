package forge.ai;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import forge.game.ability.ApiType;
import forge.game.ability.effects.CharmEffect;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.combat.Combat;
import forge.game.cost.CostPayLife;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate (0.3.6): the rules for spells whose mark the AI ignores ({@link SmartCasts}) and that Forge's AI would cast at the wrong
 * thing: removal that gives a creature back (Beast Within, Curse of the Swine), wipes with a free X (Toxic Deluge, Black Sun's Zenith),
 * Rakdos Charm, and the order of Goblin Recruiter's Goblins. It looks only at what lies open on the table and at its own cards.
 */
final class SmartSpells {
    /** Removal that leaves a creature behind -> that creature's worth (a 3/3 and a 2/2 token). */
    private static final int BEAST = 155, BOAR = 130;
    private static final Set<String> WIPES = Set.of("Toxic Deluge", "Black Sun's Zenith");

    private SmartSpells() { }

    /** null = no rule for it; else whether to cast it now, with X, modes and targets chosen. */
    static Boolean decide(final Player ai, final SpellAbility sa) {
        if (sa.getHostCard() == null || !sa.isSpell() && !sa.isActivatedAbility() || !SmartCasts.ignoresMark(ai, sa)) {
            return null;
        }
        final String name = sa.getHostCard().getName();
        if (!sa.isSpell()) {
            return switch (name) {
                case "Reconnaissance" -> saveAttacker(ai, sa);
                case "Strionic Resonator" -> copyTrigger(ai, sa);
                default -> SmartMore.decide(ai, sa);
            };
        }
        if (WIPES.contains(name)) {
            return wipe(ai, sa);
        }
        return switch (name) {
            case "Beast Within", "Wild Magic Surge" -> swap(ai, sa, BEAST);
            case "Curse of the Swine" -> swine(ai, sa);
            case "Rakdos Charm" -> rakdos(ai, sa);
            case "Call the Coppercoats" -> soldiers(ai, sa);
            case "Hunter's Insight" -> insight(ai, sa);
            case "Biomass Mutation" -> biomass(ai, sa);
            case "Illusionist's Gambit", "Reins of Power" -> turnTheAttack(ai, sa);
            case "Sylvan Offering" -> x(ai, sa, 4);
            case "Epic Experiment" -> 4 * CardLists.count(ai.getCardsIn(ZoneType.Library), c -> c.isInstant() || c.isSorcery()) >= ai.getCardsIn(ZoneType.Library).size()
                    && x(ai, sa, 5);
            case "Profane Command" -> profane(ai, sa);
            case "Patriarch's Bidding" -> bidding(ai);
            case "Throes of Chaos" -> sa.getHostCard().isInZone(ZoneType.Hand); // cascade; not again and again for a land each
            default -> SmartMore.decide(ai, sa);
        };
    }

    // ------------------------------------------------------------------ removal that gives something back

    /** Creatures on evaluateCreature's scale, the rest near it. */
    private static int worth(final Card c) {
        return c.isCreature() ? ComputerUtilCard.evaluateCreature(c) : c.isLand() || c.isToken() ? 60 : 80 + 35 * c.getCMC() + (c.isPlaneswalker() ? 50 : 0);
    }

    private static CardCollection worthMoreThan(final Player ai, final SpellAbility sa, final int least, final boolean destroys) {
        CardCollection list = CardLists.getTargetableCards(ai.getOpponents().getCardsIn(ZoneType.Battlefield), sa);
        list = CardLists.filter(list, c -> worth(c) >= least && !(destroys && (c.hasKeyword(Keyword.INDESTRUCTIBLE) || c.getShieldCount() > 0)));
        list = ComputerUtil.filterCreaturesThatWillDieThisTurn(ai, list);
        list.sort(Comparator.comparingInt((Card c) -> worth(c)).reversed());
        return list;
    }

    private static boolean swap(final Player ai, final SpellAbility sa, final int gift) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final Combat combat = ai.getGame().getCombat();
        if (!ai.getGame().getStack().isEmpty()) {
            return false;
        }
        sa.resetTargets();
        final CardCollection list = worthMoreThan(ai, sa, gift + 60, true);
        if (combat != null && ph.getPlayerTurn().isOpponentOf(ai) && ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS) && ComputerUtilCombat.lifeInDanger(ai, combat)) {
            for (final Card c : list) {
                if (combat.isAttacking(c, ai) && combat.isUnblocked(c)) {
                    return sa.getTargets().add(c);
                }
            }
        }
        if (list.isEmpty()) {
            return false;
        }
        final boolean before = ph.is(PhaseType.END_OF_TURN) && ph.getNextTurn() == ai; // the last moment before its own turn
        final boolean bomb = ph.is(PhaseType.MAIN1, ai) && worth(list.getFirst()) >= gift + 120;
        return (before || bomb) && sa.getTargets().add(list.getFirst());
    }

    private static boolean swine(final Player ai, final SpellAbility sa) {
        sa.resetTargets();
        final CardCollection list = CardLists.filter(worthMoreThan(ai, sa, BOAR + 60, false), CardPredicates.CREATURES);
        final int mana = ComputerUtilMana.determineLeftoverMana(sa, ai, false);
        final int x = Math.min(mana, list.size());
        if (x == 0 || x == 1 && worth(list.getFirst()) < BOAR + 120) {
            return false;
        }
        sa.setXManaCostPaid(x);
        for (int i = 0; i < x; i++) {
            sa.getTargets().add(list.get(i));
        }
        return sa.isTargetNumberValid();
    }

    // ------------------------------------------------------------------ everything gets -X/-X

    private static boolean wipe(final Player ai, final SpellAbility sa) {
        final boolean life = sa.getPayCosts().hasSpecificCostType(CostPayLife.class);
        final int most = life ? Math.min(ai.getLife() - 5, 13) : Math.min(ComputerUtilMana.determineLeftoverMana(sa, ai, false), 13);
        final CardCollection ours = new CardCollection(ai.getYourTeam().getCreaturesInPlay());
        final CardCollection theirs = new CardCollection(ai.getOpponents().getCreaturesInPlay());
        int best = 0, gain = 0;
        for (int x = 1; x <= most; x++) {
            final int size = x;
            final Predicate<Card> dies = c -> c.getNetToughness() <= size || !c.hasKeyword(Keyword.INDESTRUCTIBLE) && c.getLethalDamage() <= size;
            final CardCollection lose = CardLists.filter(ours, dies), kill = CardLists.filter(theirs, dies);
            final int value = sum(kill) - sum(lose) - (life ? 12 * x : 0);
            if (kill.size() >= 2 && value > gain) {
                gain = value;
                best = x;
            }
        }
        if (gain < 250) {
            return false; // about two creatures more than it loses itself
        }
        sa.setXManaCostPaid(best);
        return life ? ai.canPayLife(best, false, sa) : true;
    }

    private static int sum(final CardCollectionView list) {
        int sum = 0;
        for (final Card c : list) {
            sum += ComputerUtilCard.evaluateCreature(c);
        }
        return sum;
    }

    // ------------------------------------------------------------------ Rakdos Charm

    private static boolean rakdos(final Player ai, final SpellAbility sa) {
        sa.setChosenList(null);
        sa.setSubAbility(null);
        for (final AbilitySub mode : CharmEffect.makePossibleOptions(sa)) {
            mode.setActivatingPlayer(ai);
            if (mode.getApi() == ApiType.RepeatEach) { // each creature deals 1 damage to its controller
                final boolean wins = ai.getOpponents().anyMatch(p -> p.canLoseLife() && !p.cantLoseForZeroOrLessLife() && p.getCreaturesInPlay().size() >= p.getLife());
                if (wins && ai.getCreaturesInPlay().size() < ai.getLife()) {
                    return mode(sa, mode);
                }
            } else if (mode.getApi() == ApiType.Destroy) {
                mode.resetTargets();
                final CardCollection list = worthMoreThan(ai, mode, 80 + 35 * 3, true);
                if (!list.isEmpty() && ai.getGame().getStack().isEmpty()) {
                    mode.getTargets().add(list.getFirst());
                    return mode(sa, mode);
                }
            }
        }
        return false; // a graveyard alone isn't worth the card
    }

    private static boolean mode(final SpellAbility sa, final AbilitySub mode) {
        final List<AbilitySub> chosen = com.google.common.collect.Lists.newArrayList(mode);
        sa.setChosenList(chosen);
        CharmEffect.chainAbilities(sa, chosen);
        return true;
    }

    // ------------------------------------------------------------------ single cards

    /** All the mana it can spare goes into X, and that is at least this much. */
    private static boolean x(final Player ai, final SpellAbility sa, final int least) {
        final int x = ComputerUtilMana.determineLeftoverMana(sa, ai, false);
        if (x < least || !ai.getGame().getStack().isEmpty()) {
            return false;
        }
        sa.setXManaCostPaid(x);
        return true;
    }

    /** Call the Coppercoats: at the end of the turn before its own, or when attacked, for the opponents with the most creatures. */
    private static boolean soldiers(final Player ai, final SpellAbility sa) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final boolean attacked = ph.is(PhaseType.COMBAT_DECLARE_ATTACKERS) && ph.getPlayerTurn().isOpponentOf(ai) && ComputerUtilCombat.lifeInDanger(ai, ai.getGame().getCombat());
        if (!ai.getGame().getStack().isEmpty() || !attacked && !(ph.is(PhaseType.END_OF_TURN) && ph.getNextTurn() == ai)) {
            return false;
        }
        sa.resetTargets();
        final List<Player> rivals = com.google.common.collect.Lists.newArrayList(ai.getOpponents().filter(p -> sa.canTarget(p) && !p.getCreaturesInPlay().isEmpty()));
        rivals.sort(Comparator.comparingInt((Player p) -> p.getCreaturesInPlay().size()).reversed());
        int soldiers = 0;
        for (final Player p : rivals) { // strive: each one more costs {1}{W}
            sa.getTargets().add(p);
            if (!ComputerUtilMana.canPayManaCost(sa, ai, 0, false)) {
                sa.getTargets().remove(p);
                break;
            }
            soldiers += p.getCreaturesInPlay().size();
        }
        return soldiers >= 3;
    }

    private static boolean ownBlocksDeclared(final Player ai) {
        return ai.getGame().getCombat() != null && ai.getGame().getStack().isEmpty() && ai.getGame().getPhaseHandler().is(PhaseType.COMBAT_DECLARE_BLOCKERS, ai);
    }

    private static CardCollection unblocked(final Player ai) {
        final Combat combat = ai.getGame().getCombat();
        return CardLists.filter(combat.getAttackers(), c -> c.getController() == ai && combat.isUnblocked(c) && combat.getDefenderPlayerByAttacker(c) != null);
    }

    /** Hunter's Insight on the attacker that got through. */
    private static boolean insight(final Player ai, final SpellAbility sa) {
        if (!ownBlocksDeclared(ai)) {
            return false;
        }
        sa.resetTargets();
        final CardCollection through = CardLists.filter(unblocked(ai), c -> sa.canTarget(c) && c.getNetCombatDamage() >= 3);
        through.sort(Comparator.comparingInt(Card::getNetCombatDamage).reversed());
        return !through.isEmpty() && ai.getCardsIn(ZoneType.Library).size() > through.getFirst().getNetCombatDamage() + 3 && sa.getTargets().add(through.getFirst());
    }

    /** Biomass Mutation after the blocks: it wins, or the attackers that got through hit for much more. */
    private static boolean biomass(final Player ai, final SpellAbility sa) {
        if (!ownBlocksDeclared(ai)) {
            return false;
        }
        final int x = ComputerUtilMana.determineLeftoverMana(sa, ai, false);
        int more = 0;
        final java.util.Map<Player, Integer> hits = new java.util.HashMap<>();
        for (final Card c : unblocked(ai)) {
            more += x - c.getNetPower();
            hits.merge(ai.getGame().getCombat().getDefenderPlayerByAttacker(c), x, Integer::sum);
        }
        if (more < 8 && hits.entrySet().stream().noneMatch(h -> h.getKey().getLife() <= h.getValue() && h.getKey().canLoseLife())) {
            return false;
        }
        sa.setXManaCostPaid(x);
        return true;
    }

    /** Illusionist's Gambit and Reins of Power when an attack would hurt it badly. */
    private static boolean turnTheAttack(final Player ai, final SpellAbility sa) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        final Combat combat = ai.getGame().getCombat();
        if (combat == null || !ai.getGame().getStack().isEmpty() || !ph.getPlayerTurn().isOpponentOf(ai) || !ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS)
                || !ComputerUtilCombat.lifeInDanger(ai, combat)) {
            return false;
        }
        if (!sa.usesTargeting()) {
            return true;
        }
        sa.resetTargets();
        return sa.canTarget(ph.getPlayerTurn()) && sa.getTargets().add(ph.getPlayerTurn());
    }

    /** Reconnaissance: an attacker that would die for nothing comes home. */
    private static boolean saveAttacker(final Player ai, final SpellAbility sa) {
        if (!ownBlocksDeclared(ai)) {
            return false;
        }
        final Combat combat = ai.getGame().getCombat();
        sa.resetTargets();
        final Card dying = ComputerUtilCard.getBestCreatureAI(CardLists.filter(combat.getAttackers(), c -> c.getController() == ai && sa.canTarget(c)
                && ComputerUtilCombat.attackerWouldBeDestroyed(ai, c, combat) && !ComputerUtilCombat.willOpposingCreatureDieInCombat(ai, c, combat)));
        return dying != null && sa.getTargets().add(dying);
    }

    /** Strionic Resonator: twice what is good for it. */
    private static final Set<ApiType> GOOD_TWICE = java.util.EnumSet.of(ApiType.Draw, ApiType.Token, ApiType.PutCounter, ApiType.PutCounterAll, ApiType.DealDamage,
            ApiType.LoseLife, ApiType.Proliferate, ApiType.Destroy, ApiType.CopyPermanent);

    private static boolean copyTrigger(final Player ai, final SpellAbility sa) {
        final SpellAbility top = ai.getGame().getStack().isEmpty() ? null : ai.getGame().getStack().peekAbility();
        if (top == null || !top.isTrigger() || top.getActivatingPlayer() != ai || top.getHostCard() == null || top.isCopied()) {
            return false;
        }
        final SpellAbility does = top instanceof forge.game.trigger.WrappedAbility w ? w.getWrappedAbility() : top;
        if (!GOOD_TWICE.contains(does.getApi()) || !sa.canTarget(top)) {
            return false;
        }
        if (does.getApi() == ApiType.Draw && ai.getCardsIn(ZoneType.Library).size() < 10) {
            return false;
        }
        sa.resetTargets();
        return sa.getTargets().add(top);
    }

    /** Profane Command: a creature dies to -X/-X, and its best one comes back or the weakest opponent loses X. */
    private static Boolean profane(final Player ai, final SpellAbility sa) {
        sa.setChosenList(null);
        sa.setSubAbility(null);
        if (!x(ai, sa, 3)) {
            return false;
        }
        final int x = sa.getXManaCostPaid();
        AbilitySub lose = null, back = null, weak = null;
        for (final AbilitySub mode : CharmEffect.makePossibleOptions(sa)) {
            mode.setActivatingPlayer(ai);
            mode.resetTargets();
            if (mode.getApi() == ApiType.LoseLife) {
                lose = mode;
            } else if (mode.getApi() == ApiType.ChangeZone) {
                back = mode;
            } else if ("True".equals(mode.getParam("IsCurse"))) {
                weak = mode;
            }
        }
        if (lose == null) {
            return false;
        }
        final SpellAbility drain = lose;
        final Player weakest = ai.getOpponents().filter(p -> drain.canTarget(p) && p.canLoseLife()).stream().min(Comparator.comparingInt(Player::getLife)).orElse(null);
        final Card home = back == null ? null : ComputerUtilCard.getBestCreatureAI(CardLists.filter(CardLists.getTargetableCards(ai.getCardsIn(ZoneType.Graveyard), back), c -> c.isCreature() && c.getCMC() <= x));
        final Card dies = weak == null ? null : ComputerUtilCard.getBestCreatureAI(CardLists.filter(CardLists.getTargetableCards(ai.getOpponents().getCreaturesInPlay(), weak), c -> c.getNetToughness() <= x));
        final boolean wins = weakest != null && weakest.getLife() <= x;
        final List<AbilitySub> chosen = com.google.common.collect.Lists.newArrayList();
        int gain = 0;
        if (dies != null) {
            weak.getTargets().add(dies);
            gain += worth(dies);
        }
        if (home != null) {
            back.getTargets().add(home);
            gain += worth(home);
        }
        if (weakest != null) {
            lose.getTargets().add(weakest);
        }
        if (wins || weakest != null && (dies == null || home == null)) {
            chosen.add(lose);
        }
        if (home != null && chosen.size() < 2) {
            chosen.add(back);
        }
        if (dies != null && chosen.size() < 2) {
            chosen.add(weak);
        }
        if (chosen.size() < 2 || !wins && gain < 200) {
            return false;
        }
        sa.setChosenList(chosen);
        CharmEffect.chainAbilities(sa, chosen);
        return true;
    }

    /** Patriarch's Bidding: what its own best type brings back is worth clearly more than what the opponents get. */
    private static boolean bidding(final Player ai) {
        int own = 0, best = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            final java.util.Map<String, Integer> types = new java.util.HashMap<>();
            for (final Card c : CardLists.filter(p.getCardsIn(ZoneType.Graveyard), CardPredicates.CREATURES)) {
                c.getType().getCreatureTypes().forEach(t -> types.merge(t, ComputerUtilCard.evaluateCreature(c), Integer::sum));
            }
            final int value = types.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            if (p == ai) {
                own = value;
            } else if (p.isOpponentOf(ai)) {
                best += value;
            }
        }
        return own >= best + 250;
    }

    // ------------------------------------------------------------------ Goblin Recruiter

    /** The best Goblin it can cast next turn first, then the next best with one more land's worth of mana; null = not this card. */
    static CardCollectionView order(final Player ai, final CardCollectionView cards, final SpellAbility sa) {
        if (sa == null || sa.getHostCard() == null || !"Goblin Recruiter".equals(sa.getHostCard().getName())) {
            return null;
        }
        final int mana = ComputerUtilMana.getAvailableManaEstimate(ai, false) + 1;
        final CardCollection left = new CardCollection(cards), out = new CardCollection();
        while (!left.isEmpty()) {
            final CardCollection castable = CardLists.filter(left, c -> c.getCMC() <= mana);
            final Card next = ComputerUtilCard.getBestCreatureAI(castable.isEmpty() ? left : castable);
            final Card pick = next != null ? next : left.getFirst();
            left.remove(pick);
            out.add(pick);
        }
        return out;
    }
}
