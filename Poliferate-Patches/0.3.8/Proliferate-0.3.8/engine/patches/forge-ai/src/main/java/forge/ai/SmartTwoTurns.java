package forge.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import forge.card.mana.ManaAtom;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardLists;
import forge.game.card.CardPredicates;
import forge.game.combat.CombatUtil;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.TargetRestrictions;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;
import forge.util.AITimeoutTracker;

/**
 * Proliferate (smarter AI, owner Dec 26, 2026: "I can play this card, but should I actually play this card right now?"). The AI takes the
 * first play it approves of; this looks at that play once more, together with its own next turn. All ways to spend this turn's mana and the
 * next one's (with the land in hand, or the chance to draw one) are compared on what they are worth, and the play waits when the best plan
 * without it now is clearly better ({@link #MARGIN}). Reasons to wait, all read from what the cards do, never from their names:
 * a protecting equipment first and the creature with it next turn; a spell and the card that copies it; a creature that a rival's open
 * board kills (a mass destruction or a killer that is ready); the AI's own mass destruction next turn; a counterspell for a rival's commander
 * that would end the game; removal for something better than a small creature; instant card draw while a counterspell can stay up. And
 * drawing before the other plays when no land has been played.
 *
 * Nothing waits while the AI's life is in danger, and no card longer than {@link #MAX_WAIT} of its turns. It only knows its own hand, how
 * many lands its library still has, and what is open to everybody (permanents, command zones, the number of cards in a hand).
 * On any error the AI's own choice stands. Switch: {@link SmartAi#TWO_TURNS}.
 */
public final class SmartTwoTurns {
    /** How much better the plan must be before a play waits, in points: about a one-mana card. */
    private static final double MARGIN = Double.parseDouble(System.getProperty("ai.twoturns.margin", "1.0"));
    private static final boolean DEBUG = Boolean.getBoolean("ai.twoturns.debug");
    private static final int MAX_WAIT = 2;
    private static final int MAX_CARDS = 8;
    /** What a card is worth played next turn, and still in the hand after it, against now. */
    private static final double NEXT = 0.8, SPELL_NEXT = 0.85, WITH_HASTE = 0.97, KEPT = 0.55;
    private static final byte ANY = (byte) ManaAtom.ALL_MANA_TYPES;

    private final Player ai;
    /** Card id -> the turns it was made to wait in. */
    private final Map<Integer, Set<Integer>> waited = new HashMap<>();

    /** For the tests: decisions looked at, plays that waited, and the time all of it took. */
    public static volatile long looked, held, nanos;

    SmartTwoTurns(final Player ai) {
        this.ai = ai;
    }

    // ------------------------------------------------------------------ the question itself

    /** Rests while the strong AI is on (its games aren't all played yet); -Dproliferate.twoturns.strong=true for the tests. */
    static boolean on(final Player ai) {
        return SmartAi.on(ai, SmartAi.TWO_TURNS) && (Boolean.getBoolean("proliferate.twoturns.strong")
                || !ai.getGame().isSimulationCopy() && !ai.getGame().getAIFlatMonteCarlo()   // its look-ahead copies don't carry the setting
                && (!(ai.getController() instanceof PlayerControllerAi pc) || !pc.getAi().flatMonteCarloActive()));
    }

    boolean active() {
        return on(ai) && ai.getGame().getStack().isEmpty();
    }

    private boolean ownMain() {
        return ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai) || ai.getGame().getPhaseHandler().is(PhaseType.MAIN2, ai);
    }

    /**
     * @param today the AI's own choice
     * @param all   what it chose from; a card that waits is taken out
     * @param again its next choice from that list
     * @param legal whether a play is legal and can be paid for
     * @return the play for now, null for none
     */
    SpellAbility choose(final SpellAbility today, final List<SpellAbility> all, final Function<List<SpellAbility>, SpellAbility> again,
            final Predicate<SpellAbility> legal) {
        if (today == null || !active()) {
            return today;
        }
        SpellAbility pick = today;
        for (int i = 0; i < 5 && pick != null; i++) {
            final Answer a = look(pick, legal);
            if (a == null) {
                return pick;
            }
            if (a.instead != null) {
                return a.instead;
            }
            if (a.first != null) {
                final List<SpellAbility> these = new ArrayList<>(all);
                these.removeIf(sa -> !a.first.contains(sa.getHostCard()));
                final SpellAbility pair = again.apply(these);
                return pair != null ? pair : pick; // the AI sees no use for them now: its own choice stands
            }
            final Card c = pick.getHostCard();
            all.removeIf(sa -> sa.getHostCard() == c);
            pick = again.apply(all);
        }
        return pick;
    }

    /** Whether this play waits (for the strong AI, which compares several). */
    Answer look(final SpellAbility pick, final Predicate<SpellAbility> legal) {
        final long t0 = System.nanoTime();
        try {
            looked++;
            final Answer a = look0(pick, legal);
            if (a != null && a.instead == null && a.first == null) {
                held++;
                waited.computeIfAbsent(pick.getHostCard().getId(), k -> new HashSet<>()).add(ai.getGame().getPhaseHandler().getTurn());
            }
            if (DEBUG && a != null) {
                System.err.println("[twoturns] " + ai + " " + pick.getHostCard() + (a.first != null ? " after " + a.first + ": " : a.instead == null ? " waits: " : " after " + a.instead.getHostCard() + ": ") + a.why);
            }
            return a;
        } catch (final AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
            return null; // the AI's own choice stands
        } finally {
            nanos += System.nanoTime() - t0;
        }
    }

    /** null = play it. Else it waits, or something else goes first. */
    record Answer(SpellAbility instead, String why, Set<Card> first) {
        Answer(final SpellAbility instead, final String why) {
            this(instead, why, null);
        }
    }

    private Answer look0(final SpellAbility pick, final Predicate<SpellAbility> legal) {
        final Card host = pick.getHostCard();
        if (host == null || !pick.isSpell() || !(host.isInZone(ZoneType.Hand) || host.isInZone(ZoneType.Command) && host.isCommander())
                || host.getOwner() != ai || pick.costHasManaX()) {
            return null;
        }
        final boolean main = ownMain();
        if (!main && aimedAt(pick) == null && !(host.isInstant() && ai.getGame().getPhaseHandler().isPlayerTurn(ai))) {
            return null; // in a rival's turn only removal is looked at
        }
        final Table table = new Table();
        final List<Item> items = items(host, pick);
        final Item now = items.stream().filter(i -> i.card == host).findFirst().orElse(null);
        if (now == null) {
            return null;
        }
        final List<LandPlanner.Src> thisTurn = new ArrayList<>(LandPlanner.battlefieldSources(ai));
        final List<LandPlanner.Src> nextTurn = new ArrayList<>();
        thisTurn.forEach(s -> nextTurn.add(new LandPlanner.Src(s.mask, 0)));
        thisTurn.removeIf(s -> s.from > 0);

        final Set<Integer> turns = waited.getOrDefault(host.getId(), Set.of());
        final boolean waitedEnough = turns.size() >= MAX_WAIT && !turns.contains(ai.getGame().getPhaseHandler().getTurn());
        if (!waitedEnough || now.removes != null) {
            final String why = main || now.removes != null || now.instantDraw ? reason(items, now, table, thisTurn) : null;
            if (why != null && (table.endsGame || !ComputerUtil.aiLifeInDanger(ai, true, 0)) && !winsNow(now)) {
                if (now.instantDraw && counterFits(items, now, thisTurn)) {
                    return new Answer(null, "drawn at the end of a rival's turn, the counterspell stays up");
                }
                final Plan best = best(items, thisTurn, nextTurn, table, null), with = best(items, thisTurn, nextTurn, table, now);
                if (DEBUG) {
                    System.err.println("[twoturns]   " + host + ": " + why + String.format(" %.1f, now %.1f", best.score, with.score) + " " + best.now);
                }
                if (best.score - with.score > MARGIN) {
                    // the equipment goes down first; the AI by itself often sees no use for it without a creature
                    for (final Item i : items) {
                        if (i.guards && best.now.contains(i)) {
                            for (final SpellAbility sa : ComputerUtilAbility.getSpellAbilities(new CardCollection(i.card), ai)) {
                                if (sa.isSpell() && legal.test(sa)) {
                                    return new Answer(sa, why + String.format(" %.1f > %.1f", best.score, with.score));
                                }
                            }
                        }
                    }
                    return new Answer(null, why + String.format(" %.1f > %.1f, now %s", best.score, with.score, best.now));
                }
            }
        }
        final Answer pair = main ? copyFirst(items, now, table, thisTurn) : null;
        return pair != null ? pair : main ? drawFirst(items, now, thisTurn, legal) : null;
    }

    /**
     * A spell that makes this turn's attack kill a rival: "can't be blocked", a pump, double strike (fb-0441: Pym Particles stayed in
     * the hand for turns with three life left on the other side). The target is set. Null: none, or the attack kills without it.
     */
    SpellAbility win(final Predicate<SpellAbility> legal) {
        if (!active() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1, ai)) {
            return null;
        }
        final long t0 = System.nanoTime();
        try {
            for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
                if (c.isPermanent()) {
                    continue;
                }
                for (final SpellAbility sa : ComputerUtilAbility.getSpellAbilities(new CardCollection(c), ai)) {
                    if (!sa.isSpell() || sa.getApi() != ApiType.Pump || !sa.usesTargeting() || sa.costHasManaX()) {
                        continue;
                    }
                    final Card on = winsWith(sa);
                    if (on == null) {
                        continue;
                    }
                    sa.resetTargets();
                    if (sa.canTarget(on)) {
                        sa.getTargets().add(on);
                        if (legal.test(sa)) {
                            if (DEBUG) {
                                System.err.println("[twoturns] " + ai + " " + c + " on " + on + " wins now");
                            }
                            return sa;
                        }
                    }
                    sa.resetTargets();
                }
            }
        } catch (final AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            if (DEBUG) {
                e.printStackTrace();
            }
        } finally {
            nanos += System.nanoTime() - t0;
        }
        return null;
    }

    private Card winsWith(final SpellAbility sa) {
        boolean past = false, twice = false, trample = false;
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part != sa && part.usesTargeting()) {
                return null;
            }
            final String kw = part.getApi() == ApiType.Pump ? part.getParamOrDefault("KW", "") : "";
            past |= kw.contains("Unblockable");
            twice |= kw.contains("Double Strike");
            trample |= kw.contains("Trample") && !part.hasParam("ConditionPresent");
            for (final String name : part.getApi() == ApiType.Effect ? part.getParamOrDefault("StaticAbilities", "").split(",") : new String[0]) {
                final String s = part.getSVar(name.trim());
                past |= s.contains("CantBlockBy") && s.contains("ValidAttacker$ Card.IsRemembered") && !s.contains("ValidBlocker$");
            }
        }
        final int plus = number(sa.getParam("NumAtt"));
        if (!past && (sa.getHostCard().isInstant() || !twice && plus == 0)) { // an instant pump comes after the blocks: the AI does that by itself
            return null;
        }
        for (final Player r : ai.getOpponents()) {
            final List<Card> attackers = CardLists.filter(ai.getCreaturesInPlay(), c -> CombatUtil.canAttack(c, r));
            attackers.sort((a, b) -> b.getNetCombatDamage() - a.getNetCombatDamage());
            int blockers = 0, wall = 0;
            for (final Card b : r.getCreaturesInPlay()) {
                if (!b.isTapped()) {
                    blockers++;
                    wall += Math.max(0, b.getNetToughness());
                }
            }
            if (through(attackers, null, blockers) >= r.getLife()) {
                continue; // it needs no spell for that
            }
            for (final Card c : attackers) {
                int hit = (Math.max(0, c.getNetCombatDamage()) + plus) * (twice || c.hasDoubleStrike() ? 2 : 1);
                if (!past && blockers > 0) {
                    hit = trample || c.hasKeyword(Keyword.TRAMPLE) ? Math.max(0, hit - wall) : 0;
                }
                if (hit + through(attackers, c, blockers) >= r.getLife() && sa.canTarget(c)) {
                    return c;
                }
            }
        }
        return null;
    }

    /** Damage of the others when each blocker stops one of them, the biggest first. */
    private static int through(final List<Card> attackers, final Card without, final int blockers) {
        int sum = 0, k = 0;
        for (final Card c : attackers) {
            if (c != without && k++ >= blockers) {
                sum += Math.max(0, c.getNetCombatDamage()) * (c.hasDoubleStrike() ? 2 : 1);
            }
        }
        return sum;
    }

    /** Enough mana for a spell and its copy: they go before a creature that would take the mana (one just drawn, say). */
    private Answer copyFirst(final List<Item> items, final Item now, final Table table, final List<LandPlanner.Src> sources) {
        if (!now.creature || now.card.hasKeyword(Keyword.FLASH) || ComputerUtil.aiLifeInDanger(ai, true, 0) || winsNow(now)) {
            return null;
        }
        final int turn = ai.getGame().getPhaseHandler().getTurn();
        final boolean engine = table.copyEngine && ai.getSpellsCastThisTurn() == 0;
        Item spell = null, copier = null;
        for (final Item p : items) {
            if (!p.payoff || !(p.draws || waited.getOrDefault(p.card.getId(), Set.of()).stream().anyMatch(t -> t < turn))) {
                continue;
            }
            if (engine && fits(sources, p) && !fits(sources, p, now) && (spell == null || p.worth > spell.worth)) {
                spell = p;
                copier = null;
            }
            for (final Item c : items) {
                if (c.copies && !engine && fits(sources, p, c) && !fits(sources, p, c, now) && (spell == null || p.worth > spell.worth)) {
                    spell = p;
                    copier = c;
                }
            }
        }
        if (spell == null || 1.95 * spell.worth <= now.worth) {
            return null;
        }
        return new Answer(null, "the spell and its copy come first", copier == null ? Set.of(spell.card) : Set.of(spell.card, copier.card));
    }

    private static boolean fits(final List<LandPlanner.Src> sources, final Item... items) {
        final List<byte[]> coloured = new ArrayList<>();
        int generic = 0;
        for (final Item i : items) {
            coloured.add(i.coloured);
            generic += i.generic;
        }
        return LandPlanner.canPay(coloured, generic, sources);
    }

    /** Whether there is any reason to think about it at all: without one the AI's own choice stands. */
    private String reason(final List<Item> items, final Item now, final Table table, final List<LandPlanner.Src> sources) {
        if (now.removes != null) {
            return "removal for something better";
        }
        if (table.endsGame && items.stream().anyMatch(i -> i.counters && LandPlanner.canPay(List.of(i.coloured), i.generic, sources))) {
            return "a counterspell for a commander that ends the game";
        }
        if (now.instantDraw && items.stream().anyMatch(i -> i.counters)) {
            return "instant card draw";
        }
        if (now.creature && now.worthGuarding && items.stream().anyMatch(i -> i.guards)) {
            return "protection first";
        }
        if (now.payoff && items.stream().anyMatch(i -> i.copies || i.copyEngine)) {
            return "together with its copy";
        }
        if (now.creature && (table.wipe > 0 || table.kill > 0 || table.edict > 0)) {
            return "a rival's board kills it";
        }
        if (now.creature && items.stream().anyMatch(i -> i.wipes)) {
            return "its own mass destruction comes next turn";
        }
        return null;
    }

    /** Cards before decisions: no land in hand and none played yet, or a search that would know better afterwards. */
    private Answer drawFirst(final List<Item> items, final Item now, final List<LandPlanner.Src> sources, final Predicate<SpellAbility> legal) {
        final boolean needsLand = ai.getLandsPlayedThisTurn() == 0 && ai.getCardsIn(ZoneType.Hand).stream().noneMatch(Card::isLand);
        if (now.draws || now.counters || now.discardsHand || !(needsLand || now.searches)) {
            return null;
        }
        for (final Item d : items) {
            if (d == now || !d.draws || d.discardsHand || !LandPlanner.canPay(List.of(d.coloured, now.coloured), d.generic + now.generic, sources)) {
                continue;
            }
            for (final SpellAbility sa : ComputerUtilAbility.getSpellAbilities(new CardCollection(d.card), ai)) {
                if (sa.isSpell() && sa.getApi() == ApiType.Draw && drawIsSafe(sa) && legal.test(sa)) {
                    return new Answer(sa, "cards first, then decide");
                }
            }
        }
        return null;
    }

    private boolean drawIsSafe(final SpellAbility sa) {
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.getApi() == ApiType.LoseLife && ai.getLife() < 10) {
                return false;
            }
        }
        return ai.getCardsIn(ZoneType.Library).size() > 8 && !sa.usesTargeting() && !ComputerUtil.aiLifeInDanger(ai, true, 0);
    }

    private static boolean counterFits(final List<Item> items, final Item now, final List<LandPlanner.Src> sources) {
        for (final Item i : items) {
            if (i.counters && LandPlanner.canPay(List.of(i.coloured), i.generic, sources)
                    && !LandPlanner.canPay(List.of(i.coloured, now.coloured), i.generic + now.generic, sources)) {
                return true;
            }
        }
        return false;
    }

    /** A creature with haste, or a removal spell, that lets this turn's attack kill somebody. */
    private boolean winsNow(final Item now) {
        final boolean haste = now.creature && now.card.hasKeyword(Keyword.HASTE);
        if (!haste && now.removes == null || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN1)) {
            return false;
        }
        int power = haste ? now.card.getNetPower() : 0;
        for (final Card c : ai.getCreaturesInPlay()) {
            if (!c.isTapped() && !c.isSick()) {
                power += Math.max(0, c.getNetCombatDamage());
            }
        }
        for (final Player r : ai.getOpponents()) {
            if (power >= r.getLife() && (haste || r == now.removes.getController())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ all plans for two turns

    private static final class Plan {
        double score = Double.NEGATIVE_INFINITY;
        final List<Item> now = new ArrayList<>();
    }

    /** The best plan, or the best one that plays this card now. */
    private Plan best(final List<Item> items, final List<LandPlanner.Src> thisTurn, final List<LandPlanner.Src> nextTurn, final Table table, final Item must) {
        final int n = items.size(), all = 1 << n;
        final List<LandPlanner.Src> withLand = new ArrayList<>(nextTurn);
        final double land = nextLand(withLand);
        final boolean[] payNow = new boolean[all], payNext = new boolean[all], payLand = new boolean[all];
        for (int s = 0; s < all; s++) {
            final List<byte[]> coloured = new ArrayList<>();
            int generic = 0;
            boolean castable = true;
            for (int i = 0; i < n; i++) {
                if ((s & 1 << i) != 0) {
                    coloured.add(items.get(i).coloured);
                    generic += items.get(i).generic;
                    castable &= !items.get(i).counters;
                }
            }
            payNow[s] = castable && LandPlanner.canPay(coloured, generic, thisTurn);
            payNext[s] = castable && LandPlanner.canPay(coloured, generic, nextTurn);
            payLand[s] = castable && (payNext[s] || land > 0 && LandPlanner.canPay(coloured, generic, withLand));
        }
        final int needed = must == null ? 0 : 1 << items.indexOf(must);
        final Plan best = new Plan();
        int chosen = 0;
        for (int s = 0; s < all; s++) {
            if ((s & needed) != needed || !payNow[s] && s != needed) {
                continue;
            }
            double without = Double.NEGATIVE_INFINITY, with = Double.NEGATIVE_INFINITY;
            final double first = turn(items, s, 0, false, thisTurn.size(), table);
            final int rest = all - 1 & ~s;
            for (int t = rest;; t = t - 1 & rest) {
                if (payNext[t] && land < 1) {
                    without = Math.max(without, turn(items, t, s, true, nextTurn.size(), table) + kept(items, rest & ~t));
                }
                if (payLand[t] && land > 0) {
                    with = Math.max(with, turn(items, t, s, true, withLand.size(), table) + kept(items, rest & ~t));
                }
                if (t == 0) {
                    break;
                }
            }
            final double score = first + (land < 1 ? (1 - land) * without : 0) + (land > 0 ? land * with : 0);
            if (score > best.score) {
                best.score = score;
                chosen = s;
            }
        }
        for (int i = 0; i < n; i++) {
            if ((chosen & 1 << i) != 0) {
                best.now.add(items.get(i));
            }
        }
        return best;
    }

    private static double kept(final List<Item> items, final int set) {
        double v = 0;
        for (int i = 0; i < items.size(); i++) {
            if ((set & 1 << i) != 0) {
                v += items.get(i).kept;
            }
        }
        return v;
    }

    /** What the plays of one turn are worth. later = next turn, with what was played this turn as before. */
    private double turn(final List<Item> items, final int set, final int before, final boolean later, final int mana, final Table table) {
        double v = 0, copied = 0, risk = 0;
        int spent = 0, copiers = 0;
        boolean engine = table.copyEngine;
        Item guard = null, guarded = null, wipe = null;
        for (int i = 0; i < items.size(); i++) {
            final Item c = items.get(i);
            final boolean here = (set & 1 << i) != 0;
            if (here) {
                spent += c.cost();
            }
            if ((here || (before & 1 << i) != 0) && c.guards && (guard == null || c.equip < guard.equip)) {
                guard = c;
            }
            if (here && c.creature && c.worthGuarding && (guarded == null || c.worth > guarded.worth)) {
                guarded = c;
            }
            if (here && c.wipes) {
                wipe = c;
            }
            engine |= (before & 1 << i) != 0 && c.copyEngine;
        }
        final int equip = guard != null ? Math.min(guard.equip, table.guard ? table.equip : 99) : table.guard ? table.equip : 99;
        final boolean safe = guarded != null && mana - spent >= equip;
        final boolean haste = safe && (guard != null && guard.hastes && guard.equip == equip || table.guard && table.hastes);
        for (int i = 0; i < items.size(); i++) {
            if ((set & 1 << i) == 0) {
                if ((before & 1 << i) != 0 && wipe != null && items.get(i).creature) {
                    v -= 0.9 * items.get(i).worth; // its own mass destruction kills what it played the turn before
                }
                continue;
            }
            final Item c = items.get(i);
            if (c.copies) {
                copiers++;
                continue;
            }
            double w = c.worth;
            if (c.creature) {
                final boolean g = safe && c == guarded;
                final double exposed = c.loss * table.risk(c, g, later);
                if (later) {
                    w *= g && haste && !c.enters ? WITH_HASTE : table.wipe > 0 && table.creatures >= 3 ? 1 : NEXT;
                } else if (c.card.hasKeyword(Keyword.HASTE)) {
                    w *= 1.15;
                }
                risk += later ? NEXT * exposed : exposed;
            } else if (later) {
                w *= c.payoff || c.wipes ? SPELL_NEXT : NEXT;
            }
            v += w;
            if (c.payoff) {
                copied = Math.max(copied, 0.95 * w);
            }
        }
        if (copied > 0) {
            v += copied * (copiers + (engine ? 1 : 0));
        }
        if (!later && table.endsGame) {
            for (int i = 0; i < items.size(); i++) {
                if ((set & 1 << i) == 0 && items.get(i).counters && mana - spent >= items.get(i).cost()) {
                    v += 12;
                    break;
                }
            }
        }
        return v - risk;
    }

    // ------------------------------------------------------------------ the mana of next turn

    /** Adds the land drop of next turn and says how sure it is. */
    private double nextLand(final List<LandPlanner.Src> sources) {
        final CardCollection lands = CardLists.filter(ai.getCardsIn(ZoneType.Hand), Card::isLand);
        if (!lands.isEmpty()) {
            byte mask = 0;
            for (final Card l : lands) {
                for (final SpellAbility m : l.getManaAbilities()) {
                    m.setActivatingPlayer(ai);
                    for (final byte color : forge.card.MagicColor.WUBRG) {
                        if (m.canProduce(forge.card.MagicColor.toShortString(color))) {
                            mask |= color;
                        }
                    }
                }
            }
            sources.add(new LandPlanner.Src(mask == 0 ? ANY : mask, 0));
            return 1;
        }
        final int library = ai.getCardsIn(ZoneType.Library).size();
        sources.add(new LandPlanner.Src(ANY, 0));
        return library == 0 ? 0 : (double) CardLists.count(ai.getCardsIn(ZoneType.Library), CardPredicates.LANDS) / library;
    }

    // ------------------------------------------------------------------ the cards

    /** A card in the hand (or the commander) and what it does, as far as the plan needs to know. */
    static final class Item {
        final Card card;
        byte[] coloured;
        int generic;
        double worth, kept, loss;
        boolean creature, commander, enters, worthGuarding, payoff, copies, copyEngine, counters, draws, instantDraw, discardsHand, searches, wipes, guards, hastes;
        int equip = 99;
        /** The creature this removal spell is aimed at now. */
        Card removes;

        Item(final Card card) {
            this.card = card;
        }

        int cost() {
            return coloured.length + generic;
        }

        /** Which cards are looked at when the hand holds more than the plan can: the ones that work together, then the biggest. */
        double rank() {
            return (guards || copies || copyEngine || counters || wipes ? 20 : 0) + worth;
        }

        @Override
        public String toString() {
            return card.getName();
        }
    }

    private List<Item> items(final Card host, final SpellAbility pick) {
        final List<Item> out = new ArrayList<>();
        for (final Card c : ai.getCardsIn(ZoneType.Hand)) {
            if (!c.isLand()) {
                add(out, c, 0, c == host ? pick : null);
            }
        }
        for (final Card c : ai.getCardsIn(ZoneType.Command)) {
            if (c.isCommander() && !c.isLand()) {
                add(out, c, 2 * ai.getCommanderCast(c), c == host ? pick : null);
            }
        }
        out.sort((a, b) -> a.card == host ? -1 : b.card == host ? 1 : Double.compare(b.rank(), a.rank()));
        while (out.size() > MAX_CARDS) {
            out.remove(out.size() - 1);
        }
        return out;
    }

    private void add(final List<Item> out, final Card c, final int tax, final SpellAbility pick) {
        final ManaCost cost = c.getManaCost();
        if (cost == null || cost.isNoCost() || cost.countX() > 0) {
            return;
        }
        final Item i = new Item(c);
        final List<Byte> coloured = new ArrayList<>();
        i.generic = Math.max(0, cost.getGenericCost()) + tax;
        for (final ManaCostShard shard : cost) {
            if (shard.isPhyrexian()) {
                continue;
            }
            if (shard.isOr2Generic()) {
                i.generic += 2;
                continue;
            }
            final byte mask = (byte) (shard.getShard() & ManaAtom.ALL_MANA_TYPES);
            if (mask == 0) {
                i.generic++;
            } else {
                coloured.add(mask);
            }
        }
        i.coloured = new byte[coloured.size()];
        for (int k = 0; k < i.coloured.length; k++) {
            i.coloured[k] = coloured.get(k);
        }
        i.commander = c.isCommander();
        i.creature = c.isCreature();
        i.worth = (1 + Math.min(8, cost.getCMC())) * (i.commander ? 1.2 : 1);
        i.kept = KEPT * i.worth;
        final SpellAbility spell = pick != null ? pick : c.getFirstSpellAbility();
        final ApiType api = spell == null ? null : spell.getApi();
        if (c.isPermanent()) {
            for (final Trigger t : c.getTriggers()) {
                i.enters |= t.getMode() == TriggerType.ChangesZone && "Battlefield".equals(t.getParam("Destination")) && t.getParamOrDefault("ValidCard", "").contains("Self")
                        || t.getMode() == TriggerType.SpellCast && "Card.Self".equals(t.getParam("ValidCard"));
            }
            i.copyEngine = isCopyEngine(c);
            i.worthGuarding = i.creature && !protectedByItself(c) && (i.commander || !c.getTriggers().isEmpty() && !i.enters
                    || c.getSpellAbilities().stream().anyMatch(SpellAbility::isActivatedAbility));
            final Guard g = guard(c);
            if (g != null) {
                i.guards = true;
                i.equip = g.equip;
                i.hastes = g.haste;
            }
            i.loss = i.worth * (i.enters ? 0.35 : 1) + (i.commander ? 1.5 : 0);
        } else {
            i.counters = c.getSpellAbilities().stream().anyMatch(sa -> sa.isSpell() && sa.getApi() == ApiType.Counter);
            i.copies = api == ApiType.CopySpellAbility || api == ApiType.DelayedTrigger && "SpellCopy".equals(spell.getParam("AILogic"));
            i.draws = api == ApiType.Draw && "You".equals(spell.getParamOrDefault("Defined", "You"));
            i.instantDraw = i.draws && c.isInstant();
            for (SpellAbility part = spell; part != null; part = part.getSubAbility()) {
                i.discardsHand |= part.getApi() == ApiType.Discard;
            }
            i.discardsHand |= spell != null && spell.getPayCosts() != null && spell.getPayCosts().hasSpecificCostType(forge.game.cost.CostDiscard.class);
            i.searches = api == ApiType.ChangeZone && "Library".equals(spell.getParam("Origin")) && "Hand".equals(spell.getParam("Destination"));
            i.wipes = isWipe(spell);
            i.payoff = !i.counters && !i.copies && !i.wipes && spell != null && (!spell.usesTargeting() || !spell.getTargetRestrictions().canTgtPermanent());
            if (i.copies) {
                i.kept = KEPT * 3;
            } else if (i.wipes) {
                double board = 0;
                for (final Card x : ai.getGame().getCardsIn(ZoneType.Battlefield)) {
                    if (x.isCreature() && !x.hasKeyword(Keyword.INDESTRUCTIBLE)) {
                        board += (x.getController() == ai ? -1 : 1) * creatureValue(x);
                    }
                }
                i.worth = Math.max(0, Math.min(10, 0.4 * board));
                i.kept = KEPT * i.worth;
            } else if (!i.draws && !i.searches && pick == null) {
                i.worth *= 0.5; // who knows whether there is a use for it
                i.kept = KEPT * i.worth;
            }
            if (pick != null) {
                final Card at = aimedAt(pick);
                if (at != null) {
                    i.removes = at;
                    i.payoff = false;
                    i.worth = targetValue(at);
                    i.kept = 3.2;
                    for (final Player r : ai.getOpponents()) {
                        for (final Card cmd : r.getCardsIn(ZoneType.Command)) {
                            if (castableNextTurn(r, cmd)) {
                                i.kept = Math.max(i.kept, 0.8 * (1 + Math.min(8, cmd.getCMC())));
                            }
                        }
                    }
                }
            }
        }
        out.add(i);
    }

    /** Equipment (or an aura) that keeps a creature from being killed: hexproof, shroud, indestructible. */
    private record Guard(int equip, boolean haste) { }

    private static Guard guard(final Card c) {
        if (!c.isEquipment()) {
            return null;
        }
        boolean guards = false, haste = false;
        for (final StaticAbility s : c.getStaticAbilities()) {
            final String kw = s.getParamOrDefault("AddKeyword", "");
            if ((s.getParamOrDefault("AffectedDefined", "") + s.getParamOrDefault("Affected", "")).contains("Equipped")) {
                guards |= kw.contains("Hexproof") || kw.contains("Shroud") || kw.contains("Indestructible");
                haste |= kw.contains("Haste");
            }
        }
        if (!guards) {
            return null;
        }
        int equip = 99;
        for (final SpellAbility sa : c.getSpellAbilities()) {
            if (sa.isEquip() && sa.getPayCosts() != null) {
                equip = Math.min(equip, sa.getPayCosts().hasManaCost() ? sa.getPayCosts().getTotalMana().getCMC() : 0);
            }
        }
        return equip == 99 ? null : new Guard(equip, haste);
    }

    private static boolean protectedByItself(final Card c) {
        return c.hasKeyword(Keyword.HEXPROOF) || c.hasKeyword(Keyword.SHROUD);
    }

    private static boolean isCopyEngine(final Card c) {
        for (final Trigger t : c.getTriggers()) {
            if (t.getMode() == TriggerType.SpellCast && "You".equals(t.getParam("ValidActivatingPlayer")) && !"Card.Self".equals(t.getParam("ValidCard"))) {
                for (SpellAbility part = t.ensureAbility(); part != null; part = part.getSubAbility()) {
                    if (part.getApi() == ApiType.CopySpellAbility) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isWipe(final SpellAbility sa) {
        if (sa == null) {
            return false;
        }
        final String valid = sa.getParamOrDefault("ValidCards", sa.getParamOrDefault("ChangeType", ""));
        return (sa.getApi() == ApiType.DestroyAll || sa.getApi() == ApiType.DamageAll || sa.getApi() == ApiType.ChangeZoneAll && "Battlefield".equals(sa.getParam("Origin")))
                && (valid.contains("Creature") || valid.startsWith("Permanent")) && !valid.contains("OppCtrl") && !valid.contains("YouDontCtrl");
    }

    // ------------------------------------------------------------------ what a creature is worth

    /** A 2/2 is about 1.6, a 3/3 about 3, a 6/6 with trample about 7. */
    private static double creatureValue(final Card c) {
        return Math.max(0, (ComputerUtilCard.evaluateCreature(c) - 100) / 20.0);
    }

    private static Card aimedAt(final SpellAbility sa) {
        final ApiType api = sa.getApi();
        if (!(api == ApiType.Destroy || api == ApiType.DealDamage || api == ApiType.ChangeZone && "Battlefield".equals(sa.getParam("Origin"))) || !sa.usesTargeting()
                || sa.getTargets() == null || sa.getTargets().size() != 1 || sa.getSubAbility() != null && sa.getSubAbility().usesTargeting()) {
            return null;
        }
        final Card c = sa.getTargets().getFirstTargetedCard();
        return c != null && c.isCreature() && c.getController().isOpponentOf(sa.getActivatingPlayer()) ? c : null;
    }

    /** What it is worth to be rid of this creature: less when the AI's own creatures stop it anyway, more the less life the AI has. */
    private double targetValue(final Card c) {
        double v = creatureValue(c);
        final boolean plain = c.getTriggers().isEmpty() && c.getStaticAbilities().isEmpty() && c.getSpellAbilities().stream().noneMatch(SpellAbility::isActivatedAbility)
                && c.getKeywords().isEmpty();
        if (!plain) {
            v += 2;
        } else if (ai.getCreaturesInPlay().stream().anyMatch(b -> b.getNetToughness() > c.getNetPower() && b.getNetPower() >= c.getNetToughness())) {
            v *= 0.5;
        }
        return v + c.getNetPower() * 10.0 / Math.max(1, ai.getLife());
    }

    // ------------------------------------------------------------------ the rivals' open cards

    private static int manaOf(final Player p) {
        return (int) p.getCardsIn(ZoneType.Battlefield).stream().filter(c -> !c.getManaAbilities().isEmpty()).count();
    }

    private static boolean castableNextTurn(final Player r, final Card cmd) {
        return cmd.isCommander() && !cmd.isLand() && cmd.getCMC() + 2 * r.getCommanderCast(cmd) <= manaOf(r) + 1;
    }

    /** What everybody can see on the other side. */
    private final class Table {
        /** The chance that a creature played now is gone before the AI's next turn: by a spell from a hand, a ready killer, a ready mass destruction, a forced sacrifice. */
        final double hands, kill, wipe, edict;
        final boolean endsGame, copyEngine, guard, hastes;
        final int equip, creatures;
        private final int bestOwn;

        Table() {
            double noHand = 1, k = 0, w = 0, e = 0;
            boolean ends = false;
            creatures = ai.getCreaturesInPlay().size();
            for (final Player r : ai.getOpponents()) {
                final int mana = manaOf(r);
                if (mana >= 2) {
                    noHand *= 1 - 0.03 * Math.min(4, r.getCardsIn(ZoneType.Hand).size());
                }
                boolean pact = false;
                for (final Card c : r.getCardsIn(ZoneType.Battlefield)) {
                    for (final SpellAbility sa : c.getSpellAbilities()) {
                        if (!sa.isActivatedAbility() || sa.isManaAbility() || sa.isPwAbility() || sa.getPayCosts() == null) {
                            continue;
                        }
                        final int cost = sa.getPayCosts().hasManaCost() ? sa.getPayCosts().getTotalMana().getCMC() : 0;
                        if (cost > mana - (c.getManaAbilities().isEmpty() ? 0 : 1) || sa.costHasManaX() && mana < 3) {
                            continue;
                        }
                        if (isWipe(sa)) {
                            w = Math.max(w, leads(r) ? 0.2 : 0.5);
                        } else if (kills(sa)) {
                            k = 0.75;
                        }
                    }
                    for (final Trigger t : c.getTriggers()) {
                        pact |= t.getMode() == TriggerType.ChangesZone && "Graveyard".equals(t.getParam("Destination")) && t.getParamOrDefault("ValidCard", "").contains("YouCtrl")
                                && t.ensureAbility() != null && t.ensureAbility().getApi() == ApiType.Sacrifice
                                && t.ensureAbility().getParamOrDefault("Defined", "").matches(".*(Other|Opponent).*");
                    }
                }
                if (pact && r.getCreaturesInPlay().size() >= 2) {
                    e = 0.7;
                }
                for (final Card cmd : r.getCardsIn(ZoneType.Command)) {
                    ends |= castableNextTurn(r, cmd) && endsTheGame(r, cmd);
                }
            }
            hands = 1 - noHand;
            kill = k;
            wipe = w;
            edict = e;
            endsGame = ends;
            boolean engine = false;
            Guard best = null;
            for (final Card c : ai.getCardsIn(ZoneType.Battlefield)) {
                engine |= isCopyEngine(c);
                final Guard g = guard(c);
                if (g != null && (best == null || g.equip < best.equip)) {
                    best = g;
                }
            }
            copyEngine = engine;
            guard = best != null;
            equip = best == null ? 99 : best.equip;
            hastes = best != null && best.haste;
            int own = 0;
            for (final Card c : ai.getCreaturesInPlay()) {
                own = Math.max(own, ComputerUtilCard.evaluateCreature(c));
            }
            bestOwn = own;
        }

        double risk(final Item c, final boolean guarded, final boolean later) {
            final boolean lasts = c.card.hasKeyword(Keyword.INDESTRUCTIBLE);
            double aimed = guarded || protectedByItself(c.card) ? 0 : 1 - (1 - hands) * (1 - kill * (ComputerUtilCard.evaluateCreature(c.card) >= bestOwn ? 1 : 0.3));
            if (lasts) {
                aimed *= 0.5;
            }
            return 1 - (1 - aimed) * (1 - (lasts ? 0 : wipe * (later ? 0.5 : 1))) * (1 - (creatures == 0 ? edict : 0));
        }

        /** Its owner has the best creatures on the table, so it will not destroy them. */
        private boolean leads(final Player r) {
            final double own = r.getCreaturesInPlay().stream().mapToDouble(SmartTwoTurns::creatureValue).sum();
            for (final Player p : ai.getGame().getPlayers()) {
                if (p != r && p.getCreaturesInPlay().stream().mapToDouble(SmartTwoTurns::creatureValue).sum() >= own) {
                    return false;
                }
            }
            return true;
        }
    }

    /** "Destroy target creature", every turn again. */
    private static boolean kills(final SpellAbility sa) {
        final TargetRestrictions t = sa.getTargetRestrictions();
        if (t == null || !(sa.getApi() == ApiType.Destroy || sa.getApi() == ApiType.GainControl
                || sa.getApi() == ApiType.ChangeZone && "Battlefield".equals(sa.getParam("Origin")) && !"Battlefield".equals(sa.getParam("Destination")))) {
            return false;
        }
        for (final String v : t.getValidTgts()) {
            if ((v.equals("Creature") || v.equals("Permanent") || v.equals("Permanent.nonLand") || v.startsWith("Creature.Opp") || v.startsWith("Creature.YouDont") || v.equals("Creature.nonBlack"))) {
                return true;
            }
        }
        return false;
    }

    /** Whether this rival's attack kills the AI with that commander in play, and doesn't without it. */
    private boolean endsTheGame(final Player r, final Card cmd) {
        final List<Card> attackers = new ArrayList<>();
        for (final Card c : r.getCreaturesInPlay()) {
            if (ComputerUtilCombat.canAttackNextTurn(c, ai)) {
                attackers.add(c);
            }
        }
        if (attackers.isEmpty()) {
            return false;
        }
        int each = 0, top = 0;
        boolean twice = false, doubled = false;
        for (final StaticAbility s : cmd.getStaticAbilities()) {
            if (s.checkMode(StaticAbilityMode.Continuous) && s.getParamOrDefault("Affected", "").startsWith("Creature") && s.getParamOrDefault("Affected", "").contains("YouCtrl")) {
                each += number(s.getParam("AddPower"));
                twice |= s.getParamOrDefault("AddKeyword", "").contains("Double Strike");
            }
        }
        for (final Trigger t : cmd.getTriggers()) {
            final SpellAbility sa = t.getMode() == TriggerType.Phase && "BeginCombat".equals(t.getParam("Phase")) || t.getMode() == TriggerType.AttackersDeclared ? t.ensureAbility() : null;
            if (sa != null && sa.getApi() == ApiType.PumpAll) {
                each += number(sa.getParam("NumAtt"));
            } else if (sa != null && sa.getApi() == ApiType.Pump) {
                final String by = sa.getParamOrDefault("NumAtt", "0");
                doubled |= by.matches("\\+[A-Z]") && sa.getSVar(by.substring(1)).contains("CardPower");
                top = Math.max(top, number(by));
            }
        }
        if (each == 0 && top == 0 && !doubled) {
            return false;
        }
        final int plain = damage(attackers, 0, 0, false, false);
        return plain < ai.getLife() && damage(attackers, each, top, twice, doubled) >= ai.getLife();
    }

    /** Combat damage of these attackers when each of the AI's creatures blocks one, the biggest first. */
    private int damage(final List<Card> attackers, final int each, final int top, final boolean twice, final boolean doubled) {
        final List<int[]> hits = new ArrayList<>();
        for (final Card c : attackers) {
            hits.add(new int[] { c.getNetCombatDamage() + each, c.hasKeyword(Keyword.TRAMPLE) ? 1 : 0 });
        }
        hits.sort((a, b) -> b[0] - a[0]);
        hits.get(0)[0] = hits.get(0)[0] * (doubled ? 2 : 1) + top;
        final List<Card> blockers = new ArrayList<>(ai.getCreaturesInPlay());
        int sum = 0, b = 0;
        for (final int[] h : hits) {
            final int stopped = b < blockers.size() ? h[1] == 1 ? blockers.get(b).getNetToughness() : h[0] : 0;
            b++;
            sum += Math.max(0, h[0] * (twice ? 2 : 1) - stopped);
        }
        return sum;
    }

    private static int number(final String s) {
        return s != null && s.matches("\\+?\\d{1,2}") ? Integer.parseInt(s.replace("+", "")) : 0;
    }
}
