package forge.ai;

import java.util.Comparator;
import java.util.List;

import com.google.common.collect.Lists;

import forge.card.mana.ManaCost;
import forge.game.ability.AbilityUtils;
import forge.game.ability.ApiType;
import forge.game.ability.effects.CharmEffect;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CardLists;
import forge.game.combat.Combat;
import forge.game.cost.CostDiscard;
import forge.game.cost.CostExile;
import forge.game.cost.CostPart;
import forge.game.cost.CostPartMana;
import forge.game.cost.CostPayLife;
import forge.game.cost.CostReveal;
import forge.game.cost.CostSacrifice;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseHandler;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerCollection;
import forge.game.spellability.AbilitySub;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Proliferate (0.3.6): the general rule for a marked spell ({@link SmartCasts}) that has no rule of its own and that Forge's AI for its
 * effect turns down. It walks through what the spell does, part by part, and adds up what each part is worth to the AI's side: cards,
 * creatures, removal, life, everything that also happens to the opponents the other way round. Targets are the best ones for that. The
 * spell is cast with mana to spare when the sum is clearly good; what the rule can't judge is worth nothing, so such a spell stays in hand.
 */
final class SmartAny {
    private static final int CARD = 60, LEAST = 55;

    private final Player ai;
    private final SpellAbility root;

    private SmartAny(final Player ai, final SpellAbility root) {
        this.ai = ai;
        this.root = root;
    }

    /** Whether to cast it now; targets, modes and X are chosen then. Asked only after everything else said no. */
    static boolean decide(final Player ai, final SpellAbility sa) {
        if (sa.getHostCard() == null || sa.getApi() == null || sa.isManaAbility() || !(sa.isSpell() ? !sa.getHostCard().isPermanent() : sa.isActivatedAbility())
                || !SmartCasts.ignoresMark(ai, sa)) {
            return false;
        }
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        if (!ai.getGame().getStack().isEmpty()) {
            return false;
        }
        final SmartAny rule = new SmartAny(ai, sa);
        final boolean attacked = ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS) && ph.getPlayerTurn().isOpponentOf(ai);
        if (attacked && rule.stopsAttack()) {
            return hurts(ai, ai.getGame().getCombat());
        }
        if (ph.is(PhaseType.COMBAT_DECLARE_BLOCKERS) && rule.shrinks()) {
            return true;
        }
        final boolean before = ph.is(PhaseType.END_OF_TURN) && ph.getNextTurn() == ai;
        final boolean early = rule.borrows();
        if (!before && !ph.is(early ? PhaseType.MAIN1 : PhaseType.MAIN2, ai)) {
            return false;
        }
        if (sa.costHasManaX()) {
            final int x = Math.min(ComputerUtilMana.determineLeftoverMana(sa, ai, false) / Math.max(1, countX(sa)), 12);
            if (x < 1) {
                return false;
            }
            sa.setXManaCostPaid(x);
        }
        final int cost = rule.costs();
        if (!sa.isSpell() && cost <= 0 && !sa.getPayCosts().hasTapCost() && !sa.isPwAbility() && sa.getPayCosts().getTotalMana().isZero()) {
            return false; // it would go on for ever
        }
        return cost < 1000 && rule.chain(sa) - cost >= (sa.isSpell() ? LEAST : 30);
    }

    /** For a spell it gets for nothing (Isochron Scepter): worth it by the same count, before its own turn or in its second main phase. */
    static boolean goodNow(final Player ai, final SpellAbility spell) {
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        return ai.getGame().getStack().isEmpty() && (ph.is(PhaseType.END_OF_TURN) && ph.getNextTurn() == ai || ph.is(PhaseType.MAIN2, ai))
                && new SmartAny(ai, spell).chain(spell) >= LEAST;
    }

    static boolean worthIt(final Player ai, final SpellAbility spell) {
        return new SmartAny(ai, spell).chain(spell) >= LEAST;
    }

    private static int countX(final SpellAbility sa) {
        final ManaCost mana = sa.getPayCosts().getTotalMana();
        return mana == null ? 1 : mana.countX();
    }

    // ------------------------------------------------------------------ in combat

    private boolean has(final ApiType api) {
        for (SpellAbility s = root; s != null; s = s.getSubAbility()) {
            if (s.getApi() == api) {
                return true;
            }
        }
        return false;
    }

    /** The attack takes a third of its life or more. */
    static boolean hurts(final Player ai, final Combat combat) {
        int damage = 0;
        for (final Card c : combat.getAttackersOf(ai)) {
            damage += combat.isUnblocked(c) ? c.getNetCombatDamage() : 0;
        }
        return damage >= Math.max(5, ai.getLife() / 3) || ComputerUtilCombat.lifeInDanger(ai, combat);
    }

    private boolean stopsAttack() {
        return !root.usesTargeting() && (has(ApiType.Fog) || has(ApiType.EndTurn) || has(ApiType.EndCombatPhase));
    }

    /** "Becomes a 1/1 Frog without abilities": the creature it fights dies to it, or it hits the AI for much less. */
    private boolean shrinks() {
        final boolean all = root.getApi() == ApiType.AnimateAll;
        if (!all && root.getApi() != ApiType.Animate || !root.usesTargeting() || !root.getParamOrDefault("Power", "").matches("[01]") || !root.hasParam("Toughness")) {
            return false;
        }
        final Combat combat = ai.getGame().getCombat();
        if (combat == null) {
            return false;
        }
        final int tough = AbilityUtils.calculateAmount(root.getHostCard(), root.getParam("Toughness"), root);
        final PhaseHandler ph = ai.getGame().getPhaseHandler();
        Card best = null;
        int most = 0, sum = 0;
        Player whose = null;
        for (final Card c : ai.getOpponents().getCreaturesInPlay()) {
            if (!combat.isAttacking(c) && !combat.isBlocking(c)) {
                continue;
            }
            int gain = 0;
            final CardCollectionView foes = combat.isAttacking(c) ? combat.getBlockers(c) : combat.getAttackersBlockedBy(c);
            int hit = 0;
            for (final Card f : foes) {
                hit += f.getController() == ai ? f.getNetCombatDamage() : 0;
            }
            if (hit >= tough && hit < c.getLethalDamage()) {
                gain = ComputerUtilCard.evaluateCreature(c);
            } else if (combat.isAttacking(c, ai) && combat.isUnblocked(c)) {
                gain = 15 * Math.max(0, c.getNetCombatDamage() - 1) + (ComputerUtilCombat.lifeInDanger(ai, combat) ? 200 : 0);
            }
            if (gain > most && (all ? root.canTarget(c.getController()) : root.canTarget(c))) {
                most = gain;
                best = c;
            }
            if (all && c.getController() == (ph.getPlayerTurn().isOpponentOf(ai) ? ph.getPlayerTurn() : c.getController())) {
                sum += gain;
                whose = c.getController();
            }
        }
        root.resetTargets();
        return all ? whose != null && sum >= 180 && root.canTarget(whose) && root.getTargets().add(whose) : best != null && most >= 150 && root.getTargets().add(best);
    }

    /** Creatures only until the end of the turn: before its own attack. */
    private boolean borrows() {
        for (SpellAbility s = root; s != null; s = s.getSubAbility()) {
            if (s.getApi() == ApiType.GainControl && s.getParamOrDefault("LoseControl", "").contains("EOT")) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------ what it costs besides mana

    private int costs() {
        int sum = 0;
        for (final CostPart part : root.getPayCosts().getCostParts()) {
            if (part instanceof CostPartMana || part instanceof CostReveal || part instanceof CostExile || part instanceof forge.game.cost.CostTap) {
                continue;
            }
            if (part instanceof CostSacrifice && part.payCostFromSource()) {
                sum += worth(root.getHostCard()) * 2 / 3;
                continue;
            }
            final int n = part.getAmount() != null && part.getAmount().matches("\\d+") ? Integer.parseInt(part.getAmount()) : -1;
            if (part instanceof CostDiscard && n >= 0) {
                sum += (CARD - 10) * n;
            } else if (part instanceof CostPayLife && n >= 0) {
                sum += life(ai, n);
            } else if (part instanceof CostSacrifice && n >= 0) {
                final CardCollection own = CardLists.getValidCards(ai.getCardsIn(ZoneType.Battlefield), part.getType().split(";"), ai, root.getHostCard(), root);
                if (own.size() < n) {
                    return 1000;
                }
                own.sort(Comparator.comparingInt(SmartAny::worth));
                for (int i = 0; i < n; i++) {
                    sum += worth(own.get(i));
                }
            } else if (part instanceof forge.game.cost.CostRemoveCounter && n >= 0 && part.payCostFromSource()) {
                sum += (root.isPwAbility() ? 20 : 30) * n;
            } else if (part instanceof forge.game.cost.CostPutCounter && n >= 0 && root.isPwAbility()) {
                sum -= 30 * n; // a planeswalker's plus: worth it for the loyalty alone
            } else {
                return 1000; // it doesn't know what that is worth
            }
        }
        return sum;
    }

    // ------------------------------------------------------------------ what it does

    static int worth(final Card c) {
        return c.isCreature() ? ComputerUtilCard.evaluateCreature(c) * (c.isToken() ? 2 : 3) / 4 : c.isLand() ? 90 : c.isToken() ? 30 : 60 + 25 * c.getCMC() + (c.isPlaneswalker() ? 50 : 0);
    }

    private int life(final Player p, final int n) {
        return n >= p.getLife() ? 1000 : n * (p.getLife() - n < 10 ? 15 : 5);
    }

    /** Good for this player: with its sign for the AI's side, less for one of several opponents. */
    private int by(final Player p, final int value) {
        return !p.isOpponentOf(ai) ? value : -value * 2 / (1 + ai.getOpponents().size());
    }

    private int amount(final SpellAbility s, final String param, final String otherwise) {
        final String text = s.getParamOrDefault(param, otherwise);
        if ("Count$Converge".equals(s.getSVar(text))) { // not paid yet: a colour for each kind of basic land it has, at most
            int colors = 0;
            for (final String land : forge.card.MagicColor.Constant.BASIC_LANDS) {
                colors += ai.getLandsInPlay().anyMatch(c -> c.getType().hasSubtype(land)) ? 1 : 0;
            }
            return Math.min(colors, s.getHostCard().getCMC());
        }
        try {
            return Math.max(0, AbilityUtils.calculateAmount(s.getHostCard(), text, s));
        } catch (final RuntimeException e) {
            return 0;
        }
    }

    private PlayerCollection players(final SpellAbility s, final String param, final String otherwise) {
        final PlayerCollection list = new PlayerCollection();
        if (s.usesTargeting() && !s.hasParam(param) && s.getTargets().getTargetPlayers() != null && s.getTargets().getTargetPlayers().iterator().hasNext()) {
            s.getTargets().getTargetPlayers().forEach(list::add);
            return list;
        }
        list.addAll(AbilityUtils.getDefinedPlayers(s.getHostCard(), s.getParamOrDefault(param, otherwise), s));
        return list;
    }

    private int chain(final SpellAbility first) {
        int sum = 0;
        for (SpellAbility s = first; s != null; s = s.getSubAbility()) {
            s.setActivatingPlayer(ai);
            if (s.usesTargeting()) {
                s.resetTargets();
            }
            if (s.usesTargeting() && s.getTargetRestrictions().canTgtPlayer() && !s.getTargetRestrictions().canTgtCreature()) {
                return sum + playerTarget(s);
            }
            final int value = part(s);
            if (value <= -5000) {
                return value;
            }
            sum += value;
        }
        return sum;
    }

    /** The player for whom this part and the rest come out best for the AI. */
    private int playerTarget(final SpellAbility s) {
        Player best = null;
        int most = Integer.MIN_VALUE;
        for (final Player p : ai.getGame().getPlayers()) {
            if (!s.canTarget(p)) {
                continue;
            }
            s.resetTargets();
            s.getTargets().add(p);
            final int value = part(s) + (s.getSubAbility() == null ? 0 : chain(s.getSubAbility()));
            if (value > most) {
                most = value;
                best = p;
            }
        }
        if (best == null) {
            return -9999;
        }
        s.resetTargets();
        s.getTargets().add(best);
        part(s);
        if (s.getSubAbility() != null) {
            chain(s.getSubAbility()); // its targets again, for this player
        }
        return s.isTargetNumberValid() ? most : -9999;
    }

    /** The best targets by this worth, as many as it may take. */
    private int pick(final SpellAbility s, final java.util.function.ToIntFunction<Card> value) {
        final List<Card> list = Lists.newArrayList(CardLists.getTargetableCards(ai.getGame().getCardsIn(s.getTargetRestrictions().getZone()), s));
        list.removeIf(c -> value.applyAsInt(c) <= 0);
        list.sort(Comparator.comparingInt(value).reversed());
        int sum = 0;
        for (final Card c : list) {
            if (!s.canAddMoreTarget()) {
                break;
            }
            if (s.canTarget(c)) {
                s.getTargets().add(c);
                sum += value.applyAsInt(c);
            }
        }
        return s.isTargetNumberValid() ? sum : -9999;
    }

    private int side(final Card c, final int value) {
        return c.getController().isOpponentOf(ai) ? value : -value;
    }

    /** Every such permanent goes: for each player what it loses. */
    private int all(final SpellAbility s, final String valid, final int percent, final java.util.function.Predicate<Card> goes) {
        final String cut = valid.replaceAll("[.+]!?(nonC|c|C)hosenCard|\\.!ChosenCard", "");
        final boolean keep = !cut.equals(valid); // each player keeps one of its choice
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            final CardCollection list = CardLists.filter(CardLists.getValidCards(p.getCardsIn(ZoneType.Battlefield), cut.split(","), ai, s.getHostCard(), s), goes);
            int lost = 0, best = 0;
            for (final Card c : list) {
                lost += worth(c);
                best = Math.max(best, worth(c));
            }
            sum -= by(p, (lost - (keep ? best : 0)) * percent / 100);
        }
        return sum;
    }

    private int graveyard(final SpellAbility s, final String valid, final int percent) {
        int sum = 0;
        for (final Player p : ai.getGame().getPlayers()) {
            for (final Card c : CardLists.getValidCards(p.getCardsIn(ZoneType.Graveyard), valid.split(","), ai, s.getHostCard(), s)) {
                sum += by(p, worth(c) * percent / 100);
            }
        }
        return sum;
    }

    /** One part of it, for the AI's side; -9999: it can't be cast like this. */
    private int part(final SpellAbility s) {
        if (s.getApi() == null) {
            return 0;
        }
        final boolean targets = s.usesTargeting() && s.getTargetRestrictions().canTgtCreature() | s.getTargetRestrictions().canTgtPermanent() | !s.getTargetRestrictions().canTgtPlayer();
        int sum = 0;
        switch (s.getApi()) {
            case Charm:
                return charm(s);
            case Draw: {
                final int n = amount(s, "NumCards", "1");
                for (final Player p : players(s, "Defined", "You")) {
                    if (p == ai && ai.getCardsIn(ZoneType.Library).size() < n + 8) {
                        return -9999;
                    }
                    sum += by(p, CARD * Math.min(n, 8));
                }
                return sum;
            }
            case Discard: {
                final int n = "Hand".equals(s.getParam("Mode")) ? 7 : amount(s, "NumCards", "1");
                for (final Player p : players(s, "Defined", "You")) {
                    sum -= by(p, (CARD - 15) * Math.min(n, p.getCardsIn(ZoneType.Hand).size()));
                }
                return sum;
            }
            case GainLife:
                for (final Player p : players(s, "Defined", "You")) {
                    sum += by(p, (p.getLife() < 12 ? 9 : 4) * amount(s, "LifeAmount", "0"));
                }
                return sum;
            case LoseLife:
                for (final Player p : players(s, "Defined", "You")) {
                    sum -= p == ai ? life(p, amount(s, "LifeAmount", "0")) * (life(p, amount(s, "LifeAmount", "0")) >= 1000 ? 9 : 1) : by(p, life(p, amount(s, "LifeAmount", "0")));
                }
                return sum;
            case Token: {
                final String script = s.getParamOrDefault("TokenScript", "");
                final java.util.regex.Matcher size = java.util.regex.Pattern.compile("_(\\d+|x)_(\\d+|x)").matcher(script);
                final int power = !size.find() ? 1 : "x".equals(size.group(1)) ? amount(s, "TokenPower", "1") : Integer.parseInt(size.group(1));
                for (final Player p : players(s, "TokenOwner", "You")) {
                    sum += by(p, amount(s, "TokenAmount", "1") * (45 + 20 * power));
                }
                return sum;
            }
            case Surveil: case Scry:
                return 8 * amount(s, "Amount", amountName(s));
            case Mill:
                for (final Player p : players(s, "Defined", "You")) {
                    if (p == ai && ai.getCardsIn(ZoneType.Library).size() < 20) {
                        return -9999;
                    }
                    sum -= p == ai ? 0 : by(p, 3 * amount(s, "NumCards", "1"));
                }
                return sum;
            case Dig: {
                final int dug = amount(s, "DigNum", "1"), n = "All".equals(s.getParam("ChangeNum")) ? dug : Math.min(dug, amount(s, "ChangeNum", "1"));
                final String to = s.getParamOrDefault("DestinationZone", "Hand");
                if (!"You".equals(s.getParamOrDefault("Defined", "You"))) {
                    return 0;
                }
                return n * ("Hand".equals(to) ? CARD + 2 * dug : "Battlefield".equals(to) ? 110 : "Exile".equals(to) && s.hasParam("RememberChanged") ? 35 : 0);
            }
            case RemoveCounterAll:
                return all(s, s.getParamOrDefault("ValidCards", "Permanent"), 100, Card::isPlaneswalker);
            case MultiplePiles: // each player loses one of its piles
                return "Battlefield".equals(s.getParam("Zone")) && s.hasParam("RandomChosen") ? all(s, "Permanent", 100 / Math.max(2, amount(s, "Piles", "2")), c -> true) : 0;
            case AddTurn:
                return s.hasParam("ExtraTurnDelayedTrigger") ? -9999 : 300;
            case CopyPermanent:
                return targets ? pick(s, SmartAny::worth) : 120;
            case Destroy:
                return !targets ? 0 : pick(s, c -> c.hasKeyword(Keyword.INDESTRUCTIBLE) || c.getShieldCount() > 0 ? 0 : side(c, worth(c)));
            case DealDamage: {
                final int n = amount(s, "NumDmg", "0");
                if (targets && !s.hasParam("DividedAsYouChoose")) {
                    return pick(s, c -> !c.isCreature() || ComputerUtilCombat.getEnoughDamageToKill(c, n, s.getHostCard(), false) > n ? 0 : side(c, worth(c)));
                }
                for (final Player p : targets ? new PlayerCollection() : players(s, "Defined", "")) {
                    sum -= p == ai ? life(p, n) : by(p, life(p, n));
                }
                return targets ? -9999 : sum;
            }
            case DestroyAll:
                return all(s, s.getParamOrDefault("ValidCards", ""), 100, c -> !c.hasKeyword(Keyword.INDESTRUCTIBLE));
            case SacrificeAll:
                return all(s, s.getParamOrDefault("ValidCards", ""), 100, c -> true);
            case DamageAll: {
                final int n = amount(s, "NumDmg", "0");
                return all(s, s.getParamOrDefault("ValidCards", ""), 100, c -> c.isCreature() && c.getLethalDamage() <= n && !c.hasKeyword(Keyword.INDESTRUCTIBLE));
            }
            case Sacrifice: {
                final int n = amount(s, "Amount", "1");
                for (final Player p : players(s, "Defined", "You")) {
                    final CardCollection list = CardLists.getValidCards(p.getCardsIn(ZoneType.Battlefield), s.getParamOrDefault("SacValid", "Card").split(","), ai, s.getHostCard(), s);
                    list.sort(Comparator.comparingInt(SmartAny::worth));
                    int lost = 0;
                    for (int i = 0; i < Math.min(n, list.size()); i++) {
                        lost += worth(list.get(i));
                    }
                    sum -= by(p, lost);
                }
                return sum;
            }
            case GainControl: {
                if (!targets) {
                    return 0;
                }
                final boolean back = s.getParamOrDefault("LoseControl", "").contains("EOT");
                return pick(s, c -> !c.getController().isOpponentOf(ai) ? 0 : back ? c.isCreature() ? 12 * c.getNetCombatDamage() : 0 : worth(c) * 3 / 2);
            }
            case PutCounter:
                return !targets || !"P1P1".equals(s.getParam("CounterType")) ? 0
                        : pick(s, c -> !c.isCreature() || c.getController() != ai ? 0 : 20 * Math.min(6, amount(s, "CounterNum", "1")) + worth(c) / 20);
            case Pump: {
                if (!targets || !s.hasParam("NumDef")) {
                    return targets ? -9999 : 0;
                }
                final int less = -AbilityUtils.calculateAmount(s.getHostCard(), s.getParam("NumDef").replace("+", ""), s);
                return less <= 0 ? -9999 : pick(s, c -> c.isCreature() && c.getNetToughness() <= less ? side(c, worth(c)) : 0);
            }
            case ChangeZone:
                return changeZone(s, targets);
            case ChangeZoneAll: {
                final List<ZoneType> from = ZoneType.listValueOf(s.getParamOrDefault("Origin", "Battlefield"));
                final String to = s.getParamOrDefault("Destination", "Exile"), what = s.getParamOrDefault("ChangeType", "Card");
                if (from.contains(ZoneType.Battlefield)) {
                    return all(s, what, "Hand".equals(to) ? 45 : 100, c -> true);
                }
                if (from.contains(ZoneType.Graveyard)) {
                    return graveyard(s, what.replace("ChosenType", "Creature"), "Battlefield".equals(to) ? 100 : "Hand".equals(to) ? 35 : 0);
                }
                return 0;
            }
            default:
                return targets ? -9999 : 0;
        }
    }

    /** A permanent whose effect as it enters Forge's AI doesn't like: with nothing else to do it comes down all the same, unless that costs more. */
    static boolean comesDown(final Player ai, final SpellAbility sa, final Card card) {
        if (!sa.isSpell() || !SmartCasts.ignoresMark(ai, sa) || !ai.getGame().getStack().isEmpty() || !ai.getGame().getPhaseHandler().is(PhaseType.MAIN2, ai)) {
            return false;
        }
        int sum = worth(card);
        for (final forge.game.trigger.Trigger t : card.getTriggers()) {
            if (t.getMode() != forge.game.trigger.TriggerType.ChangesZone || !"Battlefield".equals(t.getParam("Destination")) || !t.getParamOrDefault("ValidCard", "").contains("Self")) {
                continue;
            }
            final SpellAbility enters = t.ensureAbility() == null ? null : t.ensureAbility().copy(ai);
            if (enters == null) {
                continue;
            }
            final SmartAny rule = new SmartAny(ai, enters);
            if (rule.has(ApiType.LosesGame)) {
                return false;
            }
            final int value = rule.chain(enters);
            if (value > -5000) {
                sum += value;
            } else if (ai.getOpponents().getCreaturesInPlay().isEmpty()) {
                return false; // it has to aim at something: then at an opponent's, not at its own
            }
        }
        return sum > 0;
    }

    private static String amountName(final SpellAbility s) {
        return s.getParamOrDefault("ScryNum", "1");
    }

    private int changeZone(final SpellAbility s, final boolean targets) {
        final List<ZoneType> from = ZoneType.listValueOf(s.getParamOrDefault("Origin", "Battlefield"));
        final String to = s.getParamOrDefault("Destination", "Hand");
        if (from.contains(ZoneType.Library)) {
            if (targets || !"You".equals(s.getParamOrDefault("DefinedPlayer", "You")) || !"You".equals(s.getParamOrDefault("Defined", "You"))) {
                return 0;
            }
            final CardCollection found = CardLists.getValidCards(ai.getCardsIn(ZoneType.Library), s.getParamOrDefault("ChangeType", "Card").split(","), ai, s.getHostCard(), s);
            final int n = Math.min(found.size(), amount(s, "ChangeNum", "1"));
            return n * ("Battlefield".equals(to) ? found.anyMatch(c -> !c.isLand()) ? 130 : 70 : "Hand".equals(to) ? CARD + 25 : "Library".equals(to) ? CARD : 0);
        }
        if (!targets) {
            return !from.contains(ZoneType.Graveyard) || !"Hand".equals(to) && !"Battlefield".equals(to) || !s.hasParam("ChangeType") ? 0
                    : CardLists.getValidCards(ai.getCardsIn(ZoneType.Graveyard), s.getParam("ChangeType").split(","), ai, s.getHostCard(), s).isEmpty() ? 0 : CARD;
        }
        if (from.contains(ZoneType.Graveyard)) {
            return pick(s, c -> "Battlefield".equals(to) ? worth(c) : "Hand".equals(to) ? c.getOwner() == ai ? 30 + worth(c) / 5 : 0
                    : "Library".equals(to) ? c.getOwner() == ai ? 15 : 0 : c.getOwner().isOpponentOf(ai) ? 10 : s.hasParam("RememberChanged") && c.getOwner() == ai ? c.isCreature() ? 110 : 60 : 0);
        }
        if (from.contains(ZoneType.Battlefield)) {
            final boolean own = s.getParamOrDefault("ValidTgts", "").contains("YouCtrl");
            if (own) { // it has to give one of its own: the least
                return pick(s, c -> c.getController() == ai ? Math.max(1, 400 - worth(c)) : 0) <= 0 ? -9999
                        : -s.getTargets().getTargetCards().stream().mapToInt(c -> worth(c) / 3).sum();
            }
            return pick(s, c -> side(c, worth(c) * ("Exile".equals(to) || "Library".equals(to) ? 100 : 45) / 100));
        }
        return -9999;
    }

    private int charm(final SpellAbility s) {
        if (s.hasParam("Announce") || s.hasParam("Defined")) {
            return -9999;
        }
        s.setChosenList(null);
        s.setSubAbility(null);
        final List<AbilitySub> modes = Lists.newArrayList(CharmEffect.makePossibleOptions(s));
        final List<AbilitySub> printed = Lists.newArrayList(modes);
        final java.util.Map<AbilitySub, Integer> value = new java.util.HashMap<>();
        for (final AbilitySub mode : modes) {
            mode.setActivatingPlayer(ai);
            value.put(mode, chain(mode));
        }
        modes.sort(Comparator.comparingInt((AbilitySub m) -> value.get(m)).reversed());
        final int most = amount(s, "CharmNum", "1"), least = s.hasParam("MinCharmNum") ? amount(s, "MinCharmNum", "1") : most;
        final List<AbilitySub> chosen = Lists.newArrayList();
        int sum = 0;
        for (final AbilitySub mode : modes) {
            if (chosen.size() >= most || value.get(mode) <= -5000 || chosen.size() >= least && value.get(mode) <= 0) {
                break;
            }
            chosen.add(mode);
            sum += value.get(mode);
        }
        if (chosen.isEmpty() || chosen.size() < least) {
            return -9999;
        }
        chosen.sort(Comparator.comparingInt(printed::indexOf));
        s.setChosenList(chosen);
        CharmEffect.chainAbilities(s, chosen);
        return sum;
    }
}
