package forge.game.zone;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardCollection;
import forge.game.card.CardCollectionView;
import forge.game.card.CounterEnumType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.staticability.StaticAbility;
import forge.game.staticability.StaticAbilityMode;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;

/**
 * Proliferate (2,762 Scute Swarm triggers on one stack, fb-0162, fb-0206, fb-0263): once {@link #FIRST} triggers of the same kind
 * have resolved and nobody did anything about them, the rest of that kind resolves without giving everybody priority again before
 * each one. Every item still resolves on its own, with state-based actions, static abilities and new triggers in between, so the
 * game ends up exactly where it would have.
 *
 * A kind is: a trigger without targets, of the same player, from a card of the same name, with the same words. Everybody gets
 * priority again as soon as something else is on top (a spell, an activated ability, a trigger with targets or of a kind that hasn't
 * come by {@link #FIRST} times), somebody has left the game, the next one like it could finish a player off, or a player asked for
 * it ({@link Voice}). Whoever does something then starts the count again.
 * <p>
 * "Light": state-based actions, static abilities and the list of active triggers each look at every card in the game, several times
 * per item. Between two items that only make plain tokens, change life totals or put +1/+1 counters on creatures, on a board whose
 * static abilities can't care ({@link #canBeLight}), none of that finds anything: it is left out then, and done once every
 * {@link #LIGHT} items, at the end, and at once when anything else comes along. Triggers are never left out.
 */
public final class MassTriggers {
    public static final int FIRST = 10;

    /** A player's controller that can say: ask me (a person holding priority). The others always let a pile run. */
    public interface Voice {
        /** swept: how many of this run went by without a question. */
        boolean letsPileRun(int swept);
    }

    /** For tests: false = everybody is asked before every single item, as before. */
    public static volatile boolean enabled = true;

    private static final int LIGHT = 100;

    private final Game game;
    private final Map<String, Integer> passed = new HashMap<>();
    private final Map<SpellAbilityStackInstance, String> keys = new IdentityHashMap<>();
    private boolean running = false;
    private boolean quiet = false;
    private int swept = 0;
    private boolean light = false;
    private boolean mayBeLight = true;   // the last look at the board, good until the next full check
    private boolean lastQuiet = false;
    private boolean disturbed = false;
    private boolean asking = false;      // the top item waits for everybody's answer, however often goesOn is asked before that
    private int sinceCheck = 0;
    private CardCollection lands = null; // while light; plain tokens are never lands
    private final CardCollection sources = new CardCollection(), replacing = new CardCollection();
    private long sweptEver = 0;
    private int playersThen = 0;
    /** What the last item of each kind took from each player: another kind may have resolved since (a token, its Impact Tremors, a token ...). */
    private final Map<String, Map<Player, int[]>> took = new HashMap<>();
    /** Of each player: life, poison and library size before the item that resolves now. */
    private final Map<Player, int[]> before = new HashMap<>();
    private final Map<Player, String> warned = new HashMap<>();

    public MassTriggers(final Game game) {
        this.game = game;
    }

    /** Are items resolving without anybody being asked right now? */
    public boolean isRunning() {
        return running;
    }

    /** How many items in this run went by without a question; how many in this game. */
    public int getSwept() {
        return swept;
    }
    public long getSweptEver() {
        return sweptEver;
    }

    /** Is an item resolving that takes no card off the battlefield or out of a graveyard? See {@link Game#copyLastState}. */
    public boolean isQuiet() {
        return quiet;
    }

    public boolean freshen() {
        if (!quiet) {
            return false;
        }
        quiet = false;
        game.copyLastState();
        return true;
    }

    /** Everybody passed: the top item resolves. */
    public void resolving(final SpellAbilityStackInstance item) {
        asking = false;
        final String key = keyOf(item);
        // (from the second one on, when the last one was quiet too: the first copied the whole last known state)
        final boolean again = enabled && !key.isEmpty() && passed.merge(key, 1, Integer::sum) > 1 && lastQuiet;
        lastQuiet = isQuiet(item.getSpellAbility());
        for (final Player p : game.getPlayers()) {
            before.put(p, numbers(p));
        }
        quiet = (running || again) && lastQuiet;
        if (light && !isLight(item.getSpellAbility())) {
            endLight();
        } else if (!light && running && quiet && mayBeLight && isLight(item.getSpellAbility())) {
            light = mayBeLight = canBeLight();
            disturbed = false;
            lands = null;
            sinceCheck = 0;
        }
    }

    public void resolved(final SpellAbilityStackInstance item) {
        final String key = keys.remove(item);
        if (key == null || key.isEmpty()) {
            return;
        }
        final Map<Player, int[]> loss = took.computeIfAbsent(key, k -> new HashMap<>());
        for (final Map.Entry<Player, int[]> e : before.entrySet()) {
            final int[] now = numbers(e.getKey()), lost = new int[now.length];
            for (int i = 0; i < now.length; i++) {
                lost[i] = e.getValue()[i] - now[i];
            }
            loss.put(e.getKey(), lost);
        }
    }

    /** Somebody did something, or a new game: count again from here. */
    public void reset() {
        passed.clear();
        keys.clear();
        before.clear();
        took.clear();
        warned.clear();
        lastQuiet = false;
        asking = false;
        stop();
        freshen();
    }

    private void stop() {
        endLight();
        mayBeLight = true;
        swept = 0;
        if (running) {
            running = false;
            freshen();
        }
    }

    /** Is the top item of a kind that everybody has let through often enough? (Before state-based actions.) */
    public boolean mayGoOn() {
        final SpellAbilityStackInstance item = enabled && !passed.isEmpty() ? game.getStack().peek() : null;
        if (item == null || passed.getOrDefault(keyOf(item), 0) < FIRST) {
            stop();
            return false;
        }
        return true;
    }

    /** State-based actions are done and somebody is about to get priority: does the top item resolve without that? */
    public boolean goesOn() {
        final SpellAbilityStackInstance item = enabled ? game.getStack().peek() : null;
        if (item == null || passed.isEmpty() || game.getStack().hasSimultaneousStackEntries()) {
            stop();
            return false;
        }
        final int players = game.getPlayers().size();
        if (players != playersThen) {   // somebody left the game: news for everybody
            playersThen = players;
            if (running) {
                reset();
                return false;
            }
        }
        if (passed.getOrDefault(keyOf(item), 0) < FIRST || asking || couldFinish(keyOf(item))) {
            asking = true;
            stop();
            return false;
        }
        for (final Player p : game.getPlayers()) {
            if (p.getController() instanceof Voice v && !v.letsPileRun(swept)) {
                reset();
                return false;
            }
        }
        running = true;
        swept++;
        sweptEver++;
        return true;
    }

    /** Is everything left out between items that would look at all cards and find nothing? */
    public boolean isLight() {
        return light;
    }

    /** While light: the cards with static abilities or replacement effects, and those with replacement effects. */
    public CardCollectionView getSources() {
        return sources;
    }
    public CardCollectionView getReplacing() {
        return replacing;
    }

    private void endLight() {
        if (light) {
            light = false;
            mayBeLight = true;
            for (final Player p : game.getPlayers()) {
                p.updateZoneForView((PlayerZone) p.getZone(ZoneType.Battlefield));
            }
            game.updateStackForView();
            game.getAction().checkStaticAbilities();
            game.getTriggerHandler().resetActiveTriggers();
        }
    }

    /** After an item that resolved light: may the next one go on without the full check? Its triggers are on the stack then. */
    public boolean goesOnLight() {
        if (!light) {
            return false;
        }
        boolean fine = ++sinceCheck < LIGHT && !disturbed && game.getPlayers().size() == playersThen;
        for (final Player p : game.getPlayers()) {
            fine &= p.getLife() > 0 && p.getPoisonCounters() < 5;
        }
        if (fine) {
            game.getStack().addAllTriggeredAbilitiesToStack();
            final SpellAbilityStackInstance next = game.getStack().peek();
            fine = light && next != null && isLight(next.getSpellAbility()) && mayGoOn() && goesOn();
        }
        if (!fine) {
            endLight();
        }
        return fine;
    }

    /** A card came onto the battlefield: a plain token changes nothing for the others. */
    public void entered(final Card card) {
        if (light && !isPlain(card)) {
            endLight();
        }
    }

    private boolean someLeft = false;

    /** One left the battlefield (its player conceded, a price was paid): nothing in a light item does that. */
    void left() {
        disturbed = someLeft = true;
    }

    /** Since everything was copied: then the numbers of copies and cards say nothing about what is new. */
    public boolean haveSomeLeft() {
        return someLeft;
    }
    public void copiedAll() {
        someLeft = false;
    }

    private static final Set<String> TYPES = Set.of("Land", "Creature", "Artifact", "Enchantment", "Planeswalker", "Battle");

    /** Does this restriction ("Land.YouCtrl") ask for a card type that the card doesn't have? */
    public static boolean asksForAnotherType(final String valid, final Card card) {
        final int dot = valid.indexOf('.');
        final String type = dot < 0 ? valid : valid.substring(0, dot);
        return TYPES.contains(type) && valid.indexOf(',') < 0 && !card.getType().hasStringType(type);
    }

    /** "If you control six or more lands", asked by each of 2,762: the lands on the battlefield, looked for once; null: look yourself. */
    public CardCollectionView ofType(final List<ZoneType> zones, final String valid) {
        if (!light || zones.size() != 1 || zones.get(0) != ZoneType.Battlefield || !valid.startsWith("Land.") || valid.indexOf(',') >= 0) {
            return null;
        }
        if (lands == null) {
            lands = new CardCollection();
            for (final Card c : game.getCardsIn(ZoneType.Battlefield)) {
                if (c.isLand()) {
                    lands.add(c);
                }
            }
        }
        return lands;
    }

    private static boolean isPlain(final Card c) {
        return c.isToken() && c.getStaticAbilities().isEmpty() && c.getReplacementEffects().isEmpty() && c.getStaticCommandList().isEmpty()
                && !c.isLand() && c.getHiddenStaticAbilities().isEmpty() && c.getKeywords().isEmpty() && !c.isAttachment() && !c.getType().isLegendary()
                && (c.isCreature() ? c.getNetToughness() > 0 : c.isArtifact() || c.isEnchantment())
                && !c.isPlaneswalker() && !c.isBattle() && !c.getType().isSaga() && !c.getType().hasSupertype(forge.card.CardType.Supertype.World)
                && c.getDamage() == 0;
    }

    /**
     * Looks through the game once: no static ability in play may ask about the board or give anything a trigger could ask for, and no
     * state trigger ("when you control no Islands") may wait.
     */
    private boolean canBeLight() {
        sources.clear();
        replacing.clear();
        final boolean[] fine = { true }, forAll = { false }, asks = { false };
        game.forEachCardInGame(c -> {
            final Zone zone = game.getZoneOf(c);
            final boolean here = zone != null && ZoneType.STATIC_ABILITIES_SOURCE_ZONES.contains(zone.getZoneType());
            for (final StaticAbility st : c.getStaticAbilities()) {
                final boolean works = st.checkMode(StaticAbilityMode.Continuous) && st.zonesCheck();
                fine[0] &= !works || isHarmless(st, zone);
                forAll[0] |= works && !(st.isCharacteristicDefining() && !zoneIsBattlefield(zone)) && !OWN.contains(st.getParamOrDefault("Affected", ""));
            }
            for (final StaticAbility st : c.getHiddenStaticAbilities()) {
                fine[0] &= !st.checkMode(StaticAbilityMode.Continuous) || !st.zonesCheck();
            }
            for (final Trigger t : c.getTriggers()) {
                fine[0] &= t.getMode() != TriggerType.Always && t.getMode() != TriggerType.Immediate || !zoneIsBattlefield(zone);
            }
            asks[0] = asks[0] || zoneIsBattlefield(zone) && asksForSize(c);
            fine[0] &= c.getStaticCommandList().isEmpty();
            if (!c.getReplacementEffects().isEmpty()) {
                replacing.add(c);
            }
            if (here && (!c.getStaticAbilities().isEmpty() || !c.getReplacementEffects().isEmpty())) {
                sources.add(c);
            }
            return fine[0];
        });
        return fine[0] && !(forAll[0] && asks[0]);
    }

    private static final Set<String> OWN = Set.of("Card.Self", "Creature.EquippedBy", "Creature.EnchantedBy", "Card.EquippedBy", "Card.EnchantedBy", "Creature.AttachedBy");
    private static final java.util.regex.Pattern SIZE = java.util.regex.Pattern.compile("[pP]ower|[tT]oughness|\\.with|\\+with"), WORDS = java.util.regex.Pattern.compile("Description\\$[^|]*");

    /** Glorious Anthem gives a token its size only at the next full check: nobody may ask for it before (Trostani, Elemental Bond). */
    private static boolean asksForSize(final Card c) {
        if (c.getTriggers().isEmpty()) {
            return false;
        }
        for (final Trigger t : c.getTriggers()) {
            for (final Map.Entry<String, String> p : t.getMapParams().entrySet()) {
                if (!p.getKey().endsWith("Description") && SIZE.matcher(p.getValue()).find()) {
                    return true;
                }
            }
        }
        for (final String value : c.getSVars().values()) {
            if (SIZE.matcher(WORDS.matcher(value).replaceAll("")).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean zoneIsBattlefield(final Zone zone) {
        return zone != null && (zone.is(ZoneType.Battlefield) || zone.is(ZoneType.Command));
    }

    private static final Set<String> HARMLESS = Set.of("Mode", "Affected", "AddPower", "AddToughness", "AddKeyword", "Description", "Secondary",
            "EffectZone", "AffectedZone");
    private static final Set<String> KEYWORDS = Set.of("Flying", "Haste", "Trample", "Vigilance", "Lifelink", "Deathtouch", "First Strike",
            "Double Strike", "Indestructible", "Hexproof", "Shroud", "Reach", "Menace", "Defender", "Fear", "Intimidate");

    /** A plain "+1/+1" or "have flying": whoever enters gets it at the next full check. A card's own size in a library: its own matter. */
    private static boolean isHarmless(final StaticAbility st, final Zone zone) {
        if (st.isCharacteristicDefining() && !zoneIsBattlefield(zone)) {
            return true;
        }
        for (final Map.Entry<String, String> p : st.getMapParams().entrySet()) {
            if (!HARMLESS.contains(p.getKey()) || p.getKey().startsWith("AddP") | p.getKey().startsWith("AddT") && !p.getValue().matches("\\d+")
                    || p.getKey().equals("AddKeyword") && !KEYWORDS.containsAll(List.of(p.getValue().split(" & ")))) {
                return false;
            }
        }
        return true;
    }

    private static final Set<String> ASKS = Set.of("Optional", "UnlessCost", "AttachedTo", "AttachAfter", "TokenAttacking", "TokenBlocking", "AtEOT",
            "AtEOTTrig", "StaticEffect", "PumpKeywords", "Populate", "Choices", "Chooser", "WithCountersType", "AddTriggersFrom", "ForEach",
            "ValidSupportedCopy", "DefinedName", "ChooseOrder", "RepeatPlayers", "ValidTgts", "OptionalDecider", "Divided", "ETB", "Bolster",
            "Monstrosity", "Adapt", "Support", "Placer", "SharedKeywords", "Cost", "DamageMap");

    private static boolean isLight(SpellAbility sa) {
        for (; sa != null; sa = sa.getSubAbility()) {
            if (sa.getApi() == null || sa.isOptionalTrigger()) {
                return false;
            }
            for (final String key : sa.getMapParams().keySet()) {
                if (ASKS.contains(key)) {
                    return false;
                }
            }
            switch (sa.getApi()) {
            case Branch:
                for (final String part : new String[] { "TrueSubAbility", "FalseSubAbility" }) {
                    if (sa.getAdditionalAbility(part) != null && !isLight(sa.getAdditionalAbility(part))) {
                        return false;
                    }
                }
                break;
            case Token: case CopyPermanent: case GainLife: case LoseLife:
                break;
            case DealDamage:
                final String to = sa.getParamOrDefault("Defined", "");
                if (!to.equals("You") && !to.startsWith("Player") && !to.startsWith("Opponent") && !to.endsWith("Controller")) {
                    return false;
                }
                break;
            case PutCounter: case PutCounterAll:
                if (!"P1P1".equals(sa.getParam("CounterType"))) {
                    return false;
                }
                break;
            default:
                return false;
            }
        }
        return true;
    }

    /** Would the next item, doing what the last one of its kind did, bring a player to the end? Everybody gets to answer that once. */
    private boolean couldFinish(final String key) {
        boolean news = false;
        final Map<Player, int[]> loss = took.getOrDefault(key, Map.of());
        for (final Player p : game.getPlayers()) {
            final int[] lost = loss.get(p);
            if (lost == null) {
                continue;
            }
            final int[] now = numbers(p);
            final StringBuilder near = new StringBuilder();
            for (int i = 0; i < now.length; i++) {
                if (lost[i] > 0 && now[i] <= lost[i]) {
                    near.append(i);
                }
            }
            if (near.length() > 0 && !near.toString().equals(warned.put(p, near.toString()))) {
                news = true;
            }
        }
        return news;
    }

    private static int[] numbers(final Player p) {
        return new int[] { p.getLife(), 10 - p.getCounters(CounterEnumType.POISON), p.getCardsIn(ZoneType.Library).size() + 1 };
    }

    private String keyOf(final SpellAbilityStackInstance item) {
        return keys.computeIfAbsent(item, i -> {
            final String key = key(i);
            return key == null ? "" : key;
        });
    }

    private static String key(final SpellAbilityStackInstance item) {
        final SpellAbility sa = item.getSpellAbility();
        if (sa == null || !sa.isTrigger() || sa.getHostCard() == null || sa.getActivatingPlayer() == null) {
            return null;
        }
        // the same target counts as the same (Blood Artist's thirty at one player); another one doesn't
        final StringBuilder targets = new StringBuilder();
        for (SpellAbility part = sa; part != null; part = part.getSubAbility()) {
            if (part.usesTargeting()) {
                for (final Object target : part.getTargets()) {
                    targets.append(target instanceof Card c ? "c" + c.getId() : target instanceof Player p ? "p" + p.getId() : "?" + System.identityHashCode(target)).append(',');
                }
            }
        }
        // the number behind a card's name differs for each source: not part of what it does
        return sa.getActivatingPlayer().getId() + "|" + sa.getHostCard().getName() + "|"
                + String.valueOf(item.getStackDescription()).replaceAll(" \\(\\d+\\)", "") + "|" + targets;
    }

    private static boolean isQuiet(SpellAbility sa) {
        for (; sa != null; sa = sa.getSubAbility()) {
            if (sa.getApi() == null || sa.hasParam("UnlessCost")) { // (what somebody gives up for it leaves as it is now)
                return false;
            }
            switch (sa.getApi()) {
            case Branch:
                for (final String part : new String[] { "TrueSubAbility", "FalseSubAbility" }) {
                    if (sa.getAdditionalAbility(part) != null && !isQuiet(sa.getAdditionalAbility(part))) {
                        return false;
                    }
                }
                break;
            case Token: case CopyPermanent: case GainLife: case LoseLife: case DealDamage: case DamageAll:
            case PutCounter: case PutCounterAll: case Pump: case PumpAll: case StoreSVar: case Cleanup:
                break;
            default:
                return false;
            }
            for (final String value : sa.getMapParams().values()) {
                if (value.contains("LastState")) {
                    return false;
                }
            }
        }
        return true;
    }
}
