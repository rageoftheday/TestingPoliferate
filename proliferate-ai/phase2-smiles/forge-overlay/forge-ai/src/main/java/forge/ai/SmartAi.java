package forge.ai;

import java.util.function.BiPredicate;

import forge.game.player.Player;

/**
 * Proliferate (smarter AI): each improvement to the AI's play asks here whether it is on for this seat. In the app all of
 * them are on but those in {@link #OFF}. The test that plays the old AI against the new one (bridge/test AiDuel) sets
 * {@link #test}, so both can sit at one table; so do AiPlanTests (each board with the old and the new AI)
 * and the check of a piece that is off. Nothing else may set it. One game can have a piece of OFF turned on for its AI seats
 * ({@link #turnOn}): Play setup's "AI attacks: Spread around" does that with {@link #TARGET}.
 * Phase 3 comparisons should use {@link #setPhase3Enabled(Player, boolean)} instead of the
 * process-wide test hook, and explicitly configure every participating seat.
 */
public final class SmartAi {
    /** (seat, piece) -> on? null = every piece is on but those in OFF, for everybody. */
    public static volatile BiPredicate<Player, String> test;

    /** Whom to attack. Off: with it the AI won 46 % of 150 games against the old one, where 50 % is even (0.3.4). A choice in Play setup. */
    public static final String TARGET = "target";
    /** Blocking: search faults that left attackers out. */
    public static final String BLOCK_FIX = "blockfix";
    /** Blocking: worthwhile trades judged by the starting life. Off: with it the AI won 47 % of 195 games against the old one (0.3.4, fb-0155). */
    public static final String BLOCK_TRADE = "blocktrade";

    /** Exiling or bouncing everything: not while the AI has the best board and survives the next attacks (as for destroying). */
    public static final String WIPE = "wipe";


    /** Which spell is worth a counterspell; pickier on Hard and Hardest. */
    public static final String COUNTER = "counter";

    /** No Pact it can't pay for, and a creature that is only back for this turn comes in time to attack. */
    public static final String TIMING = "timing";

    /** Cards that exile a permanent and bring it back: played at all, and only for what gains something. */
    public static final String BLINK = "blink";

    /** Overload on removal spells (Cyclonic Rift): judged by what each side loses. */
    public static final String OVERLOAD = "overload";

    /** Which land to fetch: the colour the hand is short of. */
    public static final String FETCH = "fetch";
    /** A second steal takes something else than the first. */
    public static final String STEAL = "steal";
    /** "Creatures can't attack you unless their controller pays" comes before other spells when a big attack threatens. */
    public static final String TAX = "tax";

    /** Opening hands judged by the deck (already on by default: AiProps.FLAT_MC_MULLIGAN), and none kept whose spells the deck can never pay for. */
    public static final String HANDS = "hands";
    /** The combos of the list are put together in its own main phases, also without Strong AI. */
    public static final String COMBOS = "combos";

    /** What to tap in a rival's turn: that rival's best attacker against the AI. */
    public static final String TAP = "tap";
    /** Mana rocks first while they still lead to bigger spells. */
    public static final String RAMP = "ramp";

    /** A chosen group of the cards marked "not for the AI": searches, mana for a spell of this turn, and cards put into play. */
    public static final String PLAN = "plan";

    /** Phase 3 survival-aware ramp selection; enabled by default for integration testing, not gameplay-certified. */
    public static final String PHASE3 = "phase3";

    /** Built and tested, but not better in games of the new AI against the old one: off in the app. */
    private static final java.util.Set<String> OFF = java.util.Set.of(TARGET, BLOCK_TRADE);

    /**
     * Pieces of OFF that are on in one game, by its rules object: each match has its own, and the AI's look-ahead copies and
     * subgames of that game share it. Held weakly, so it goes with the game.
     */
    private static final java.util.Map<forge.game.GameRules, java.util.Set<String>> ON_IN_GAME = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Explicit Phase 3 assignments by match rules and stable player id. Forge's
     * look-ahead copies share the rules object and preserve ordinary seat ids.
     * Weak keys release the configuration when the match and its copies expire.
     * Independent matches must have distinct GameRules (as in Forge's normal
     * match setup); the assignment deliberately survives games in one match.
     */
    private static final java.util.Map<forge.game.GameRules, java.util.concurrent.ConcurrentMap<Integer, Boolean>>
            PHASE3_BY_SEAT = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private SmartAi() { }

    /** Assign Phase 2 or Phase 3 for this seat, before starting a comparison. */
    public static void setPhase3Enabled(final Player seat, final boolean enabled) {
        PHASE3_BY_SEAT.computeIfAbsent(seat.getGame().getRules(),
                rules -> new java.util.concurrent.ConcurrentHashMap<>()).put(seat.getId(), enabled);
    }

    /** Return this seat to default feature selection. No other seat is changed. */
    public static void clearPhase3Override(final Player seat) {
        final java.util.concurrent.ConcurrentMap<Integer, Boolean> seats =
                PHASE3_BY_SEAT.get(seat.getGame().getRules());
        if (seats != null) {
            seats.remove(seat.getId());
        }
    }

    /** Turns a piece on for the AI seats of this game only (before it starts). */
    public static void turnOn(final forge.game.Game game, final String piece) {
        ON_IN_GAME.computeIfAbsent(game.getRules(), r -> java.util.concurrent.ConcurrentHashMap.newKeySet()).add(piece);
    }

    /** One rival has four attackers or more, or half the AI's life in power (at least 6). */
    static boolean bigAttackThreatens(final Player ai) {
        if (ai == null || ai.getLife() <= 0) {
            return true;
        }
        if (on(ai, PHASE3) && Phase3Planner.commanderLethalThreat(ai)) {
            return true;
        }
        long combinedDamage = 0;
        int combinedAttackers = 0;
        for (final Player rival : ai.getOpponents()) {
            int attackers = 0;
            long damage = 0;
            for (final forge.game.card.Card c : rival.getCreaturesInPlay()) {
                if (c.getNetCombatDamage() > 0 && ComputerUtilCombat.canAttackNextTurn(c, ai)) {
                    attackers++;
                    // Huge power and multiple attackers must never wrap an int
                    // and make a lethal board look safe for mana development.
                    damage = Phase3Planner.saturatedAdd(damage, on(ai, PHASE3)
                            ? Phase3Planner.projectedUnblockedCombatDamage(c) : c.getNetCombatDamage());
                }
            }
            if (attackers >= 4 || damage >= Math.max(6, ai.getLife() / 2)) {
                return true;
            }
            // Phase 3 considers pressure from all opponents, not only the
            // largest single army. Keep Phase 2 behavior when disabled.
            if (on(ai, PHASE3)) {
                combinedDamage = Phase3Planner.saturatedAdd(combinedDamage, damage);
                combinedAttackers = Math.min(4, combinedAttackers + attackers);
            }
        }
        return on(ai, PHASE3) && (combinedAttackers >= 4
                || combinedDamage >= Math.max(6, ai.getLife() / 2));
    }

    /** "Creatures can't attack you unless their controller pays ..." */
    static boolean taxesAttacks(final forge.game.card.Card c) {
        for (final forge.game.staticability.StaticAbility s : c.getStaticAbilities()) {
            if (s.getMode().contains(forge.game.staticability.StaticAbilityMode.CantAttackUnless) && s.hasParam("Cost")
                    && s.getParamOrDefault("Target", "").startsWith("You")) {
                return true;
            }
        }
        return false;
    }

    /** A mana rock of three or less that leads to a card in hand or a commander it can't pay for yet; not under pressure. */
    static boolean rampsNow(final Player ai, final forge.game.card.Card c) {
        if (c.isLand() || c.isCreature() || c.getCMC() > 3 || !on(ai, RAMP)
                || c.getManaAbilities().stream().noneMatch(m -> m.getPayCosts().hasTapCost() && !m.getPayCosts().hasSpecificCostType(forge.game.cost.CostSacrifice.class))) {
            return false;
        }
        final int mana = (int) ai.getCardsIn(forge.game.zone.ZoneType.Battlefield).stream().filter(p -> !p.getManaAbilities().isEmpty()).count();
        return phase3RampAllowed(ai) && mana < 6 && !bigAttackThreatens(ai)
                && (ai.getCardsIn(forge.game.zone.ZoneType.Hand).anyMatch(h -> !h.isLand() && h.getCMC() > mana)
                || ai.getCardsIn(forge.game.zone.ZoneType.Command).anyMatch(h -> h.isCommander() && h.getCMC() > mana));
    }

    /** Phase 3 gate: the old ramp decision is unchanged while the flag is off. */
    static boolean phase3RampAllowed(final Player ai) {
        return !on(ai, PHASE3) || Phase3Planner.rampSafe(ai);
    }

    /** Whether the AI may play this card although its script says "not for the AI" (for the note about a deck's cards it never casts). */
    public static boolean playsAnyway(final forge.game.card.Card c) {
        return !OFF.contains(BLINK) && SmartBlink.blinks(c) || !OFF.contains(PLAN) && c.getSpellAbilities().stream().anyMatch(SmartPlan::inGroup);
    }

    /**
     * A full hand without one spell the deck's mana can pay for (big green creatures in a black reanimator deck): three lands alone
     * reach the score a hand is kept at. A card with another use from the hand (cycling) or another side doesn't count as dead.
     */
    static boolean deadHand(final Player ai, final forge.game.card.CardCollectionView hand) {
        byte colors = 0;
        for (final forge.game.card.Card c : ai.getCardsIn(java.util.List.of(forge.game.zone.ZoneType.Hand, forge.game.zone.ZoneType.Library))) {
            for (final forge.game.spellability.SpellAbility m : c.getManaAbilities()) {
                m.setActivatingPlayer(ai);
                for (final byte color : forge.card.MagicColor.WUBRG) {
                    if (m.canProduce(forge.card.MagicColor.toShortString(color))) {
                        colors |= color;
                    }
                }
            }
        }
        for (final forge.game.card.Card c : hand) {
            if (!c.isLand() && (c.hasAlternateState() || c.getManaCost().getColorProfile() == 0 || c.getManaCost().canBePaidWithAvailable(colors)
                    || c.getNonManaAbilities().anyMatch(a -> a.isAbility() && a.getRestrictions().getZone() == forge.game.zone.ZoneType.Hand))) {
                return false;
            }
        }
        return hand.size() >= 7;
    }

    public static boolean on(final Player ai, final String piece) {
        if (PHASE3.equals(piece) && ai != null) {
            final java.util.Map<Integer, Boolean> seats = PHASE3_BY_SEAT.get(ai.getGame().getRules());
            final Boolean assigned = seats == null ? null : seats.get(ai.getId());
            if (assigned != null) {
                return assigned;
            }
        }
        final BiPredicate<Player, String> t = test;
        if (t != null) {
            return t.test(ai, piece);
        }
        return !OFF.contains(piece) || ON_IN_GAME.getOrDefault(ai.getGame().getRules(), java.util.Set.of()).contains(piece);
    }
}
