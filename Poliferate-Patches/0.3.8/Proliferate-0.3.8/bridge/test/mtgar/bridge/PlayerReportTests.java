// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.Bot;
import static mtgar.bridge.BoardsQaTests.concede;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.many;
import static mtgar.bridge.BoardsQaTests.number;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.turn;
import static mtgar.bridge.LiveTests.check;

import com.google.gson.JsonObject;
import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRules;
import forge.item.PaperCard;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Bugs players reported after 0.3.3, one test per report. Registered in LiveTests.
 *   missingSetFile     fb-0098: "The card update failed. java.util.NoSuchElementException" and no cards at all. A card's second
 *                      name is printed only in one set; without that set's file every other card must still load
 *   sacOutletOffered   fb-0151: Krark-Clan Ironworks could not be used by hand with automatic mana payment on (the table hides
 *                      mana abilities then): the server marks the ones that sacrifice another permanent ("outlet")
 *   discardBelowZero   fb-0168: the scheme Your Nightmares Are Delicious with two cards in hand asked to discard -3 cards, and no
 *                      answer was accepted. Also Breakthrough with an X bigger than the hand
 *   sameTriggers       fb-0162: 390 Scute Swarm triggers took minutes, because every AI thought through its whole hand and board
 *                      again for each of them
 *   holdFloatsMana     fb-0163 / GitHub 12, fb-0105: Hold with only lands to tap was used up without a stop, so a Mountain gave no
 *                      mana before Rakdos Carnarium's trigger returned it
 *   handTap            fb-0394: a land tapped from its menu with automatic payment on: the game waits, the mana can be used
 *   keptMana           fb-0394: Leyline Tyrant, only lands to tap: no stop came before your turn, with Hold neither
 *   turnWithoutStops   fb-0401: stops ticked on opponents' turns only: your own turn went by with a land and a payable card in hand
 *   costlyMana         fb-0412: Squandered Resources, Skirge Familiar (Gitrog): a mana ability that costs a sacrifice, a discard or life is a
 *                      move of its own: marked for the table's menu, and the game doesn't run on between two uses
 *   holdWhileCasting   fb-0173 / GitHub 13: Molten Duplication, Dualcaster Mage in answer, Mages without end, with Hold pressed while
 *                      casting. (The server did this before too; the grey button is checked in web/stopshint.check.mjs)
 *   privateDeckMissing fb-0317: somebody who builds from the source got errors, because some tests need a deck that is not in the
 *                      repository: those tests are left out with a clear line now
 *   firebendNotice     fb-0184 / GitHub 15: firebending mana with nothing to spend it on is said once; with a use, the game stops
 *   stackKeywords      fb-0170: with a card that gives spells cascade or replicate (Slivers), the whole table was worked out again
 *                      twice for every card an AI could cast; blitz from Henzie is still found
 *   goneTarget         fb-0276: a creature sacrificed in response: the arrow of the spell that targets it followed it into the
 *                      graveyard; the spell says that no target is left, and a target that is still there keeps its arrow
 */
final class PlayerReportTests {
    private PlayerReportTests() {}

    /** A card database of these cards, with only these set files, loaded the way the app's own is. */
    private static CardDb load(Path sets, String... cards) throws Exception {
        TreeMap<String, CardRules> rules = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String c : cards) {
            CardRules r = CardRules.fromScript(java.util.List.of(c.split("\n")));
            rules.put(r.getName(), r);
        }
        CardDb db = new CardDb(rules, new CardEdition.Collection(new CardEdition.Reader(sets.toFile())));
        db.setCardArtPreference(true, false);
        db.initialize(false, false, false);
        return db;
    }

    static void missingSetFile() throws Exception {
        String venom = "Name:Agent Venom\nVariant:UniversesWithin:FlavorName:Rhilex the Accursed\nManaCost:2 B\n"
                + "Types:Legendary Creature Symbiote Soldier Hero\nPT:2/3\nK:Flash\nK:Menace\nOracle:Flash\\nMenace";
        String shock = "Name:Shock\nManaCost:R\nTypes:Instant\nA:SP$ DealDamage | ValidTgts$ Any | NumDmg$ 2\nOracle:Shock deals 2 damage to any target.";
        Path sets = Files.createTempDirectory("fb0098-sets");
        Path spider = sets.resolve("Spider.txt"), omen = sets.resolve("Omenpaths.txt");
        try {
            Files.writeString(spider, "[metadata]\nCode=SPM\nDate=2025-09-26\nName=Marvel's Spider-Man\nType=Expansion\n\n[cards]\n49 R Agent Venom @A\n50 C Shock @B\n");
            Files.writeString(omen, "[metadata]\nCode=OM1\nDate=2025-09-23\nName=Through the Omenpaths\nType=Expansion\n\n[cards]\n66 R Rhilex the Accursed @C\n");
            PaperCard second = load(sets, venom, shock).getUniqueByName("Rhilex the Accursed");
            check(second != null && "OM1".equals(second.getEdition()), "with every set file the second name is its own printing, got " + second);

            Files.delete(omen);   // the set file that never arrived
            CardDb db = load(sets, venom, shock);
            check(db.getCard("Shock") != null, "the other cards still load");
            PaperCard main = db.getCard("Agent Venom");
            check(main != null && "SPM".equals(main.getEdition()), "the card itself still loads under its own name, got " + main);
            db.getUniqueByName("Rhilex the Accursed");   // asking for the missing name is no error either
            db.getCard("Rhilex the Accursed");
        } finally {
            Files.deleteIfExists(omen);
            Files.deleteIfExists(spider);
            Files.deleteIfExists(sets);
        }
    }

    static void discardBelowZero() throws Exception {
        for (int hand : new int[] { 2, 7 }) {   // two cards: nothing to discard; seven: two
            List<String> asked = new ArrayList<>();
            boolean[] set = { false };
            Bot[] me = { null };
            me[0] = new Bot(d -> {
                if (!set[0] && is(d, "priority")) {   // the game thread waits for this answer: the scheme goes on top of the AI's scheme deck
                    set[0] = true;
                    forge.game.player.Player ai = Decider.forChannel(me[0].server).game().getPlayers().get(1);
                    forge.game.card.Card scheme = forge.game.card.Card.fromPaperCard(forge.StaticData.instance().getVariantCards().getCard("Your Nightmares Are Delicious"), ai);
                    ai.getZone(forge.game.zone.ZoneType.SchemeDeck).add(scheme, 0);
                }
                if (is(d, "select") && ScriptPolicy.str(d, "prompt").toLowerCase().contains("discard")) {
                    asked.add(d.get("min").getAsInt() + "-" + d.get("max").getAsInt());
                    return d.get("max").getAsInt() < 0 ? concede() : pick(d, 0, 1);
                }
                return turn(d) >= 3 && is(d, "priority") ? concede() : null;
            });
            QueueChannel[] pair = QueueChannel.pair();
            LiveTests.runClient(pair[1], me[0]);
            me[0].server = pair[0];
            JsonObject r = LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("You", "mono-green.dck", pair[0]), new LiveGame.Seat("Archenemy", "mono-red.dck", null)), 42,
                    BigNumberTests.board("p0life=40", "p0hand=" + many("Giant Growth", hand), "p0battlefield=Forest;Grizzly Bears", "p1life=40", "p1hand=", "p1battlefield="),
                    forge.game.GameType.Constructed, 0, 60, Shortcuts.Options.OFF, AiStyles.Setup.NONE, new Formats.Spec("constructed", "archenemy", 1, "random", "random"));
            JsonObject end = me[0].gameOver == null ? me[0].lastState : me[0].gameOver.getAsJsonObject("state");
            System.out.println("  " + hand + " in hand: asked " + asked + ", last turn " + end.get("turn"));
            check(set[0] && !r.has("timedOut"), hand + " cards: the game goes on: " + r);
            check(asked.equals(hand == 2 ? List.of() : List.of("2-2")), hand + " cards in hand: asked " + asked);
            check(end.get("turn").getAsInt() >= 3, hand + " cards: past the archenemy's turn, turn " + end.get("turn"));
        }
        // Breakthrough for X = 6: four cards drawn, six to keep: nothing to discard
        List<String> asked = new ArrayList<>();
        boolean[] cast = { false };
        Bot you = new Bot(d -> {
            if (is(d, "number")) return number(d, 6);
            if (is(d, "select") && ScriptPolicy.str(d, "prompt").toLowerCase().contains("discard")) { asked.add(d.get("min").getAsInt() + "-" + d.get("max").getAsInt()); return concede(); }
            if (!is(d, "priority")) return null;
            if (!cast[0] && opt(d, "Cast Breakthrough") >= 0) { cast[0] = true; return pick(d, opt(d, "Cast Breakthrough")); }
            return turn(d) >= 2 ? concede() : null;
        });
        JsonObject r = BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Breakthrough", "p0battlefield=" + many("Island", 7), "p1life=20", "p1battlefield="), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        check(cast[0] && asked.isEmpty() && !r.has("timedOut"), "Breakthrough for six: cast " + cast[0] + ", asked " + asked + ", " + r);
    }

    /** Decisions the AIs did not have to think through (forge.ai.RepeatedTriggers, not public). */
    static long saved() { return counter("SAVED"); }

    static long counter(String name) {
        try {
            var f = Class.forName("forge.ai.RepeatedTriggers").getDeclaredField(name);
            f.setAccessible(true);
            return ((java.util.concurrent.atomic.AtomicLong) f.get(null)).get();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    /** One land with n of these landfall creatures and three AIs that have cards and mana: how long the stack takes, and in which code (sampled). */
    private static java.util.Map<String, Integer> pile(String card, int n, long[] ms) throws Exception {
        java.util.Map<String, Integer> where = new java.util.TreeMap<>();
        long[] t = { 0, 0 };
        boolean[] done = { false };
        int[] after = { 0 };
        Bot[] me = { null };
        long before = saved(), thought = counter("THOUGHT");
        Bot you = new Bot(d -> {
            if (!is(d, "priority")) return null;
            int land = opt(d, "Play Forest");
            if (land >= 0 && t[0] == 0) { t[0] = System.nanoTime(); return pick(d, land); }
            if (t[0] != 0 && BoardsQaTests.stackEmpty(d)) { if (t[1] == 0) t[1] = System.nanoTime();
                done[0] = true;
                for (var c : Decider.forChannel(me[0].server).game().getPlayers().get(0).getCardsIn(forge.game.zone.ZoneType.Battlefield)) if (c.getName().equals(card)) after[0]++;
                 return concede(); }
            return null;
        });
        me[0] = you;
        you.smartStops = true;
        Thread sampler = new Thread(() -> {
            while (!done[0]) {
                try { Thread.sleep(20); } catch (InterruptedException e) { return; }
                if (t[0] == 0) continue;
                for (var e : Thread.getAllStackTraces().entrySet()) {
                    boolean loop = false;
                    String at = null;
                    for (StackTraceElement f : e.getValue()) {
                        String m = f.getClassName().replaceAll(".*\\.", "") + "." + f.getMethodName();
                        if (m.equals("PhaseHandler.mainLoopStep")) loop = true;
                        else if (m.equals("AiController.chooseSpellAbilityToPlay") || m.equals("MagicStack.resolveStack") || m.equals("PhaseHandler.checkStateBasedEffects")
                                || m.equals("Game.stashGameState") || m.equals("Game.copyLastState") || m.equals("Game.fireEvent") && at == null || m.equals("BridgeController.chooseSpellAbilityToPlay")) at = m;
                    }
                    if (loop) where.merge(at == null ? "other" : at, 1, Integer::sum);
                }
            }
        });
        sampler.setDaemon(true);
        sampler.start();
        String foe = "Hill Giant;Grizzly Bears;Serra Angel;Mind Stone;Llanowar Elves;" + many("Plains", 3) + ";" + many("Swamp", 3) + ";" + many("Island", 2);
        String hand = "Murder;Swords to Plowshares;Counterspell;Serra Angel;Divination";
        BoardsQaTests.play(BigNumberTests.board("p0life=40", "p0hand=Forest;Giant Growth", "p0battlefield=" + many("Forest", 6) + ";" + many(card, n),
                "p1life=40", "p2life=40", "p3life=40", "p1hand=" + hand, "p2hand=" + hand, "p3hand=" + hand, "p1battlefield=" + foe, "p2battlefield=" + foe, "p3battlefield=" + foe,
                "p2library=" + many("Island", 20), "p3library=" + many("Island", 20)), 600,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Ann", null), new BoardsQaTests.S("Ben", null), new BoardsQaTests.S("Cat", null));
        done[0] = true;
        ms[0] = (t[1] - t[0]) / 1_000_000;
        ms[1] = after[0];
        System.out.println("  " + n + " " + card + " triggers: " + ms[0] + " ms, " + where + ", on the board after: " + after[0] + ", decisions saved: " + (saved() - before));
        ms[2] = saved() - before;
        ms[3] = counter("THOUGHT") - thought;
        check(t[1] != 0, n + " triggers resolve");
        return where;
    }

    static void sameTriggersBig() throws Exception { pile("Scute Swarm", 390, new long[4]); }

    static void sameTriggers() throws Exception {
        long[] r = { 0, 0, 0, 0 };   // milliseconds, copies on the board after, decisions saved, decisions thought through in full
        pile("Scute Swarm", 40, r);
        check(r[1] >= 77 && r[1] <= 80, "every trigger still makes its token (each AI has one Murder it may use on a Swarm): " + r[1]);
        // each of the three AIs thinks for number 1 and the last, a few more when one of them acts; after ten triggers they aren't even asked (MassTriggers)
        check(r[3] >= 3 && r[3] <= 120 - 85, "the AIs don't think everything through again for each trigger: " + r[3] + " of 120 decisions thought through");
        pile("Tunneling Geopede", 10, r);   // each one costs them a life: they think every time
        check(r[2] == 0, "when life changes, no decision is skipped: " + r[2]);
    }

    /** A Bot with smart stops whose answer may press Hold (Bot writes its own settings into every answer). */
    private static Bot holder(java.util.function.Function<JsonObject, JsonObject> brain) {
        boolean[] hold = { false };
        Bot b = new Bot(d -> {
            JsonObject r = brain.apply(d);
            hold[0] = r != null && r.has("smartStops");
            return r;
        }) {
            @Override
            public synchronized JsonObject onMessage(JsonObject msg) {
                hold[0] = false;
                JsonObject r = super.onMessage(msg);
                if (r != null && hold[0]) held(r);
                return r;
            }
        };
        b.smartStops = true;
        return b;
    }

    private static JsonObject held(JsonObject r) {
        JsonObject s = new JsonObject();
        s.addProperty("enabled", true);
        s.addProperty("oppPace", "off");
        s.addProperty("autoEndTurn", false);
        s.addProperty("hold", true);
        r.add("smartStops", s);
        return r;
    }

    static void firebendNotice() throws Exception {
        for (String name : new String[] { "Fire Lord Azula", "Azula, Cunning Usurper", "Azula, On the Hunt", "Azula, Ruthless Firebender", "Fire Lord Zuko" }) for (String hand : new String[] { "Lightning Bolt;Lightning Bolt", "Divination" }) {
            List<String> stops = new ArrayList<>(), told = new ArrayList<>();
            Bot you = new Bot(d -> {
                if (turn(d) >= 2) return is(d, "priority") ? concede() : null;
                if (is(d, "attack") && opt(d, name) >= 0) return pick(d, opt(d, name));
                if (is(d, "priority") && ScriptPolicy.str(d, "stop").contains("mana floating")) stops.add(ScriptPolicy.str(d, "stop"));
                return opt(d, "Cancel") >= 0 && is(d, "select") ? pick(d, opt(d, "Cancel")) : null;   // (Ruthless Firebender may discard one card: two Bolts, so one is left)
            }) {
                @Override
                public synchronized JsonObject onMessage(JsonObject msg) {
                    if (ScriptPolicy.str(msg, "text").startsWith("Firebending gave you")) told.add(ScriptPolicy.str(msg, "text"));
                    return super.onMessage(msg);
                }
            };
            you.smartStops = true;
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + hand, "p0battlefield=" + name, "p1life=40", "p1battlefield="), 40, new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  " + name + ", " + hand + ": stops " + stops + ", told " + told);
            // her Clue is something to spend it on: a stop either way
            boolean use = hand.startsWith("Lightning Bolt") || name.equals("Azula, On the Hunt");
            check(stops.size() == (use ? 1 : 0) && told.size() == (use ? 0 : 1), name + " with " + hand + ": a stop when the mana is useful, else one notice: " + stops + " " + told);
        }
    }

    /** Is the full look for other ways to cast a spell needed on this board? And which ways Lightning Bolt / Hill Giant then has. */
    private static String castWays(String permanent, String inHand) throws Exception {
        String[] got = { null };
        Bot[] me = { null };
        me[0] = new Bot(d -> {
            if (!is(d, "priority")) return null;
            if (got[0] == null) {   // the game thread waits for this answer
                forge.game.Game g = Decider.forChannel(me[0].server).game();
                forge.game.player.Player p = g.getPlayers().get(0);
                List<String> ways = new ArrayList<>();
                for (forge.game.card.Card c : p.getCardsIn(forge.game.zone.ZoneType.Hand)) if (c.getName().equals(inHand))
                    for (forge.game.spellability.SpellAbility sa : c.getAllPossibleAbilities(p, false)) if (sa.isSpell()) ways.add(sa.getPayCosts().toSimpleString() + (sa.getAlternativeCost() == null ? "" : " " + sa.getAlternativeCost()));
                got[0] = g.getAction().hasStaticAbilityAffectingZone(forge.game.zone.ZoneType.Stack, forge.game.staticability.StaticAbilityLayer.ABILITIES) + " " + ways;
            }
            return concede();
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + inHand, "p0battlefield=" + permanent + ";" + many("Mountain", 8), "p1life=20", "p1battlefield="), 40,
                new BoardsQaTests.S("You", me[0]), new BoardsQaTests.S("Opponent", null));
        System.out.println("  " + permanent + ", " + inHand + " in hand: full look " + got[0]);
        return got[0];
    }

    static void stackKeywords() throws Exception {
        // none of the listed keywords makes another way to cast the card it is on
        Bot[] me = { null };
        List<String> bad = new ArrayList<>(), seen = new ArrayList<>();
        me[0] = new Bot(d -> {
            if (!is(d, "priority")) return null;
            if (seen.isEmpty()) {
                forge.game.player.Player p = Decider.forChannel(me[0].server).game().getPlayers().get(0);
                forge.game.card.Card c = p.getCardsIn(forge.game.zone.ZoneType.Hand).get(0);
                List<String> all = new ArrayList<>(forge.game.GameAction.NO_NEW_CAST);
                all.add("Blitz");   // the control: this one does
                for (String k : all) {
                    String full = switch (k) { case "Affinity" -> "Affinity:Artifact"; case "Replicate" -> "Replicate:1"; case "Casualty" -> "Casualty:1"; case "Ripple" -> "Ripple:4"; case "Blitz" -> "Blitz:1 R"; default -> k; };
                    try {
                        forge.game.keyword.KeywordInterface inst = forge.game.keyword.Keyword.getInstance(full);
                        inst.createTraits(c, false);
                        seen.add(k);
                        for (forge.game.spellability.SpellAbility sa : inst.getAbilities()) if (sa.isSpell()) bad.add(k);
                    } catch (RuntimeException e) { bad.add(k + " " + e); }
                }
            }
            return concede();
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Hill Giant", "p0battlefield=Mountain;Mountain;Mountain;Mountain", "p1life=20", "p1battlefield="), 40,
                new BoardsQaTests.S("You", me[0]), new BoardsQaTests.S("Opponent", null));
        System.out.println("  " + seen.size() + " keywords, another way to cast: " + bad);
        check(seen.size() == forge.game.GameAction.NO_NEW_CAST.size() + 1 && bad.equals(List.of("Blitz")), "only the control makes another way: " + bad);

        check(castWays("The First Sliver", "Metallic Sliver").startsWith("false ["), "The First Sliver's cascade: no full look");
        check(castWays("Hatchery Sliver", "Metallic Sliver").startsWith("false ["), "Hatchery Sliver's replicate: no full look");
        String henzie = castWays("Henzie \"Toolbox\" Torre", "Craw Wurm");
        check(henzie.startsWith("true [") && henzie.contains("Blitz"), "Henzie gives blitz: still looked at, and found: " + henzie);
    }

    /** fb-0170, a measurement: four normal AIs with the Sliver precon; every choice of an AI that takes over a second, and the code it was in. */
    static void aiSlowProbe() throws Exception {
        boolean[] done = { false };
        List<String> slow = java.util.Collections.synchronizedList(new ArrayList<>());
        long[] sums = { 0, 0, 0 };   // choices seen, their milliseconds, the longest
        Thread sampler = new Thread(() -> {
            java.util.Map<String, Integer> in = new java.util.HashMap<>();
            long began = 0;
            while (!done[0]) {
                try { Thread.sleep(25); } catch (InterruptedException e) { return; }
                StackTraceElement[] game = null, eval = null;
                for (var e : Thread.getAllStackTraces().entrySet()) {
                    boolean choosing = false;
                    for (StackTraceElement f : e.getValue()) if (f.getMethodName().equals("chooseSpellAbilityToPlay") && f.getClassName().endsWith("AiController")) choosing = true;
                    if (choosing) game = e.getValue();
                    if (e.getKey().getName().equals("Game AI Eval") && e.getValue().length > 3) eval = e.getValue();
                }
                if (game == null) {
                    if (began != 0) {
                        long ms = (System.nanoTime() - began) / 1_000_000;
                        sums[0]++; sums[1] += ms; sums[2] = Math.max(sums[2], ms);
                        if (ms > 1000) {
                            int all = in.values().stream().mapToInt(Integer::intValue).max().orElse(1);
                            slow.add(ms + " ms: " + in.entrySet().stream().filter(x -> x.getValue() * 4 >= all).sorted((x, y) -> y.getValue() - x.getValue()).limit(26).map(x -> x.getKey() + " " + 100 * x.getValue() / all + "%").toList());
                        }
                    }
                    began = 0;
                    in.clear();
                    continue;
                }
                if (began == 0) began = System.nanoTime();
                java.util.Set<String> once = new java.util.HashSet<>();
                for (StackTraceElement f : eval != null ? eval : game) if (f.getClassName().startsWith("forge.") && once.add(f.getClassName().replaceAll(".*\\.", "") + "." + f.getMethodName())) in.merge(f.getClassName().replaceAll(".*\\.", "") + "." + f.getMethodName(), 1, Integer::sum);
            }
        });
        sampler.setDaemon(true);
        sampler.start();
        List<LiveGame.Seat> seats = new ArrayList<>();
        for (String n : new String[] { "Ann", "Ben", "Cat", "Dan" }) seats.add(new LiveGame.Seat(n, "Sliver Swarm [CMM] [2023].dck", null));
        long t0 = System.currentTimeMillis();
        JsonObject r = LiveGame.play(LiveTests.decksDir(), seats, 11, null, forge.game.GameType.Commander, 32, 240);
        done[0] = true;
        System.out.println("  SLIVERS " + (System.currentTimeMillis() - t0) + " ms, turns " + r.get("turns") + ", stopped by " + r.get("stoppedBy") + "; choices " + sums[0] + ", together " + sums[1] + " ms, longest " + sums[2] + " ms; over a second: " + slow.size());
        for (String s : slow.stream().sorted((a, b) -> Integer.parseInt(b.split(" ")[0]) - Integer.parseInt(a.split(" ")[0])).limit(12).toList()) System.out.println("  SLOW " + s);
    }

    static void holdFloatsMana() throws Exception {
        List<String> seen = new ArrayList<>();
        Bot you = holder(d -> {
            if (turn(d) >= 2) return is(d, "priority") ? concede() : null;
            if (!is(d, "priority")) return null;
            int land = opt(d, "Play Rakdos Carnarium"), tap = opt(d, "Tap for mana: Mountain"), loot = opt(d, "Cast Faithless Looting");
            boolean trigger = !BoardsQaTests.stackEmpty(d);
            if (land >= 0) { seen.add("play"); return held(pick(d, land)); }   // Hold, then the land
            if (trigger && !seen.contains("tap")) { seen.add("stop " + d.has("held")); if (tap >= 0) { seen.add("tap"); return pick(d, tap); } }
            else if (trigger) seen.add("again " + d.has("held"));   // (the second Mountain: one mana ability is not the end of the hold)
            else if (loot >= 0 && !seen.contains("loot")) { seen.add("loot"); return pick(d, loot); }
            return null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Rakdos Carnarium;Faithless Looting", "p0battlefield=Mountain;Mountain", "p1life=20", "p1battlefield="), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        System.out.println("  " + seen);
        check(seen.equals(List.of("play", "stop true", "tap", "again true", "loot")), "Hold, the bounce land, the Mountain's mana, Faithless Looting: " + seen);
    }

    /** fb-0394: what the table sends for "Tap for mana" on a land: the tap, with Hold. The game waits with the mana there, for each further land too. */
    static void handTap() throws Exception {
        List<String> seen = new ArrayList<>();
        Bot you = holder(d -> {
            if (turn(d) >= 2) return is(d, "priority") ? concede() : null;
            if (!is(d, "priority")) return null;
            seen.add(ScriptPolicy.str(d.getAsJsonObject("state"), "phase") + " " + d.has("held") + " " + BoardsQaTests.player(d.getAsJsonObject("state"), "You").get("manaPool"));
            int tap = opt(d, "Tap for mana: Mountain");
            return seen.size() == 1 && tap >= 0 ? held(pick(d, tap)) : seen.size() == 2 && tap >= 0 ? pick(d, tap) : null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Shock", "p0battlefield=Mountain;Mountain;Mountain", "p1life=20", "p1battlefield=Island"), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        System.out.println("  " + seen);
        check(seen.size() >= 3 && seen.get(0).equals("MAIN1 false {}") && seen.get(1).equals("MAIN1 true {\"R\":1}") && seen.get(2).equals("MAIN1 true {\"R\":2}"), "the game waits after each land: " + seen);
    }

    /** fb-0394: Leyline Tyrant keeps red mana: your Mountains can be tapped before your turn, and the mana is there on it. */
    static void keptMana() throws Exception {
        for (String keeper : new String[] { "Leyline Tyrant", "Hill Giant" }) for (String hold : new String[] { "", "end turn" }) {
            List<String> seen = new ArrayList<>();
            int[] red = { 0 };
            Bot you = new Bot(d -> {
                if (turn(d) >= 3) {   // your next turn: what is left in the pool pays for this, with every land tapped again
                    if (!is(d, "priority")) return null;
                    red[0] = BoardsQaTests.player(d.getAsJsonObject("state"), "You").toString().contains("\"R\":2") ? 2 : 0;
                    if (red[0] == 0) System.out.println("  your turn: " + BoardsQaTests.player(d.getAsJsonObject("state"), "You").toString().replaceAll("\"(battlefield|hand|graveyard|exile|command)\":\\[.*?\\](?=,\"[a-z])", ""));
                    return concede();
                }
                if (!is(d, "priority")) return null;
                boolean mine = turn(d) == 1;
                if (mine) return null;
                seen.add(ScriptPolicy.str(d.getAsJsonObject("state"), "phase") + ": " + ScriptPolicy.str(d, "stop"));
                int tap = opt(d, "Tap for mana: Mountain");
                return tap >= 0 ? pick(d, tap) : null;
            }) {
                @Override
                public synchronized JsonObject onMessage(JsonObject m) {
                    JsonObject r = super.onMessage(m);
                    if (r != null && r.has("smartStops") && is(m, "priority") && turn(m) == 1 && hold.equals("end turn")) r.getAsJsonObject("smartStops").addProperty("endTurn", true);
                    return r;
                }
            };
            you.smartStops = true;
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + (hold.isEmpty() ? "" : "Raging Goblin"), "p0battlefield=" + keeper + ";Mountain;Mountain;Forest", "p1life=20", "p1hand=", "p1battlefield=Island"), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  " + keeper + (hold.isEmpty() ? "" : ", " + hold) + ": " + seen + ", red on your turn " + red[0]);
            boolean keeps = keeper.equals("Leyline Tyrant");
            long stops = seen.stream().filter(x -> x.contains("Last chance before your turn: red mana you make now stays until you use it")).count();
            check(stops == (keeps ? 2 : 0) && (keeps ? red[0] == 2 : seen.isEmpty()), keeper + ": a stop for each Mountain (none for the Forest), and the mana stays: " + seen + " " + red[0]);
        }
    }

    /** {name, settings, your hand, the stops in your turn 3 ("new" = the one of fb-0401)} */
    static void turnWithoutStops() throws Exception {
        String land = "Plains", none = "'myStops':[],'theirStops':['UPKEEP','MAIN1','END_OF_TURN']";
        String[][] cases = {
            { "land in hand", none, land, "MAIN1 new" },
            { "a card you can pay for", none, "Raging Goblin", "MAIN1 new" },
            { "land, then a card", none, land + ";Raging Goblin", "MAIN1 new,MAIN1 new" },
            { "nothing to play", none, "Shivan Dragon", "" },
            { "an ability is no card", none, "Shivan Dragon", "" },
            { "only main phase 2", "'myStops':['MAIN2']", land, "MAIN2" },
            { "only main phase 1", "'myStops':['MAIN1']", land, "MAIN1" },
            { "both", "'myStops':['MAIN1','MAIN2']", "Raging Goblin", "MAIN1" },
            { "not automatic end", none + ",'autoEndTurn':false", land, "MAIN1 new" },
            { "switched off", none + ",'stopToPlay':false", land, "" },
            { "end turn", none, land + ";Raging Goblin", "MAIN1 new" },
            { "smart stops off", "'enabled':false,'myStops':[]", land, "MAIN1" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] c : cases) {
            List<String> seen = new ArrayList<>();
            boolean end = c[0].equals("end turn"), pump = c[0].startsWith("an ability");
            Bot you = new Bot(d -> {
                if (turn(d) >= 4) return concede();
                if (!is(d, "priority") || turn(d) != 3 || !BoardsQaTests.stackEmpty(d)) return null;
                String stop = ScriptPolicy.str(d, "stop");
                seen.add(ScriptPolicy.str(d.getAsJsonObject("state"), "phase") + (stop != null && stop.startsWith("You can still play a card") ? " new" : ""));
                int play = end ? -1 : Math.max(opt(d, "Play Plains"), opt(d, "Cast Raging Goblin"));
                return play >= 0 ? pick(d, play) : null;
            }) {
                @Override
                public synchronized JsonObject onMessage(JsonObject m) {
                    JsonObject r = super.onMessage(m);
                    if (r != null && !r.has("concede")) {
                        JsonObject s = BoardsQaTests.j("{'enabled':true,'oppPace':'off'," + c[1] + "}");
                        if (end && is(m, "priority") && turn(m) == 3) s.addProperty("endTurn", true);
                        r.add("smartStops", s);
                    }
                    return r;
                }
            };
            you.smartStops = true;
            // turn 1 is only there to bring the settings; the one looked at is turn 3
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + c[2], "p0battlefield=Mountain" + (pump ? ";Shivan Dragon" : ""), "p0library=" + BoardsQaTests.many("Shivan Dragon", 8),
                    "p1life=20", "p1hand=", "p1battlefield=Island", "p1library=" + BoardsQaTests.many("Island", 8)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  " + c[0] + ": " + seen);
            if (!String.join(",", seen).equals(c[3])) bad.add(c[0] + ": expected [" + c[3] + "], got " + seen);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    static void costlyMana() throws Exception {
        // {card, the rest of your board, your hand, the mark, uses in one main phase, questions at priority on your turn when you never use it}
        String[][] cases = {
            { "Squandered Resources", "The Gitrog Monster;Mountain;Mountain;Mountain", "Raging Goblin;Shivan Dragon", "outlet", "3" },
            { "Skirge Familiar", "Mountain", "Raging Goblin;Shivan Dragon;Shivan Dragon;Shivan Dragon", "outlet", "4" },
            { "Skirge Familiar;Squandered Resources", "Mountain;Mountain;Mountain", "Raging Goblin", "outlet", "4" },   // nothing but mana to make after the first
            { "Phyrexian Altar", "Mountain;Grizzly Bears;Grizzly Bears", "Raging Goblin", "outlet", "2" },
            { "Ashnod's Altar", "Mountain;Grizzly Bears;Grizzly Bears", "Raging Goblin", "outlet", "2" },
            { "Lion's Eye Diamond", "Mountain", "Raging Goblin", "outlet", "1" },
            { "Mana Confluence", "Mountain", "Raging Goblin", "byHand", "1" },
            { "Forest", "Mountain", "Raging Goblin", "", "1" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] c : cases) for (boolean use : new boolean[] { true, false }) for (String plan : use ? new String[] { "smart", "forge" } : new String[] { "smart" }) {
            List<String> marks = new ArrayList<>(), stops = new ArrayList<>();
            int[] n = { 0, 0 };
            Bot you = new Bot(d -> {
                if (turn(d) > 1) return concede();
                if (ScriptPolicy.str(d, "kind").equals("select") || is(d, "choose")) { int o = opt(d, "Raging Goblin"); return o >= 0 ? pick(d, o) : null; }   // the discard: what could be cast goes first
                if (!is(d, "priority")) return null;
                stops.add(ScriptPolicy.str(d, "stop"));
                for (com.google.gson.JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    if (!o.has("card") || !o.has("mana") || !List.of(c[0].split(";")).contains(ScriptPolicy.str(o.getAsJsonObject("card"), "name"))) continue;
                    String m = o.has("outlet") ? "outlet" : o.has("byHand") ? "byHand" : "";
                    if (!marks.contains(m)) marks.add(m);
                    if (use) { n[0]++; return pick(d, o.get("id").getAsInt()); }
                }
                return null;
            }) {
                @Override
                public synchronized JsonObject onMessage(JsonObject m) {
                    JsonObject r = super.onMessage(m);
                    if (r != null && r.has("smartStops")) r.getAsJsonObject("smartStops").addProperty("payMode", plan);
                    return r;
                }
            };
            you.smartStops = true;
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + c[2], "p0battlefield=" + c[0] + ";" + c[1], "p1life=20", "p1hand=", "p1battlefield=Island"), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  " + c[0] + (use ? ", used, " + plan : ", never used") + ": marks " + marks + ", uses " + n[0] + ", stops " + stops);
            if (!marks.equals(List.of(c[3]))) bad.add(c[0] + ": mark [" + c[3] + "], got " + marks);
            if (use && n[0] != Integer.parseInt(c[4])) bad.add(c[0] + ": " + c[4] + " uses, got " + n[0]);
            if (!use && stops.size() > 2) bad.add(c[0] + ": not used, no more stops than your two main phases: " + stops);
        }
        // Hold, hand empty, only an Altar to use: the game waits
        List<String> held = new ArrayList<>();
        Bot holds = holder(d -> {
            if (turn(d) > 1) return concede();
            if (!is(d, "priority")) return null;
            int goblin = opt(d, "Cast Raging Goblin");
            if (goblin < 0 && BoardsQaTests.stackEmpty(d)) held.add(ScriptPolicy.str(d.getAsJsonObject("state"), "phase") + " " + ScriptPolicy.str(d, "stop"));
            return held(goblin >= 0 ? pick(d, goblin) : pick(d, 0));
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Raging Goblin", "p0battlefield=Ashnod's Altar;Mountain;Mountain", "p1life=20", "p1hand=", "p1battlefield=Island"), 60,
                new BoardsQaTests.S("You", holds), new BoardsQaTests.S("Opponent", null));
        System.out.println("  Hold, only the Altar to use: marks " + held);
        if (held.isEmpty() || !held.get(0).equals("MAIN1 " + SmartStops.HOLDING)) bad.add("Hold with only the Altar to use: " + held);
        check(bad.isEmpty(), String.valueOf(bad));
    }

    static void holdWhileCasting() throws Exception {
        List<String> seen = new ArrayList<>();
        int[] copies = { 0 };
        Bot you = holder(d -> {
            if (turn(d) >= 2) return is(d, "priority") ? concede() : null;
            if (is(d, "target")) {
                boolean first = !seen.contains("target");
                if (first) seen.add("target");
                JsonObject r = pick(d, first || copies[0] >= 10 && opt(d, "Grizzly Bears") >= 0 ? opt(d, "Grizzly Bears") : opt(d, "Dualcaster Mage") >= 0 ? opt(d, "Dualcaster Mage") : opt(d, "Molten Duplication"));
                if (!first && opt(d, "Dualcaster Mage") >= 0) copies[0]++;
                return first ? held(r) : r;
            }
            if (!is(d, "priority")) return null;
            int cast = opt(d, "Cast Molten Duplication"), mage = opt(d, "Cast Dualcaster Mage");
            if (cast >= 0 && !seen.contains("cast")) { seen.add("cast"); return pick(d, cast); }
            if (!BoardsQaTests.stackEmpty(d) && mage >= 0) { seen.add(ScriptPolicy.str(d, "stop")); return pick(d, mage); }
            return null;
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Molten Duplication;Dualcaster Mage", "p0battlefield=Grizzly Bears;" + many("Mountain", 5), "p1life=20", "p1battlefield="), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        long mages = 0;
        for (var c : BoardsQaTests.player(you.lastState, "You").getAsJsonArray("battlefield")) if ("Dualcaster Mage".equals(ScriptPolicy.str(c.getAsJsonObject(), "name"))) mages++;
        System.out.println("  " + seen + ", Dualcaster Mages: " + mages);
        check(seen.size() == 3 && seen.get(2).equals("You're holding priority") && seen.get(1).equals("target") && copies[0] >= 10, "a stop with Molten Duplication on the stack, then the combo: " + seen + ", " + copies[0] + " copies");
    }

    static void sacOutletOffered() throws Exception {
        for (boolean smart : new boolean[] { true, false }) {   // smart stops on, and the plain priority list
            JsonObject extra = new JsonObject();
            extra.addProperty("enabled", smart);
            MechanicsQaTests.Recorder you = Reliability033Tests.seat(extra, "{'kind':'priority','if':{'phase':'MAIN1'},'pick':'Tap for mana: Krark-Clan Ironworks'}",
                    "{'kind':'select','pick':'Ornithopter'}");
            MechanicsQaTests.play("kci-outlet.state", false, null, null, you, MechanicsQaTests.rec(), 30);
            JsonObject outlet = null, rock = null;
            boolean gone = false;
            synchronized (you.received()) {
                for (JsonObject m : you.received()) {
                    if ("priority".equals(ScriptPolicy.str(m, "kind"))) {
                        if (outlet == null) outlet = Reliability033Tests.option(m, "Tap for mana: Krark-Clan Ironworks");
                        if (rock == null) rock = Reliability033Tests.option(m, "Tap for mana: Sol Ring");
                    }
                    if (LiveTests.graveyard(m, "You").contains("Ornithopter")) gone = true;
                }
            }
            check(outlet != null && outlet.has("outlet") && outlet.get("outlet").getAsBoolean(), "smart stops " + smart + ": Ironworks is marked as a sacrifice outlet: " + outlet);
            check(rock != null && !rock.has("outlet"), "smart stops " + smart + ": Sol Ring is plain mana: " + rock);
            check(gone, "smart stops " + smart + ": the Ornithopter was sacrificed");
        }
    }

    /** Everything on your side with this name, as "name/types". */
    private static List<String> names(JsonObject state, String zone) {
        List<String> out = new ArrayList<>();
        for (var c : BoardsQaTests.player(state, "You").getAsJsonArray(zone)) out.add(ScriptPolicy.str(c.getAsJsonObject(), "name"));
        return out;
    }

    /** fb-0295: four Goblins to Goblin Bombardment in one turn, one by one or all on the stack together: Sephiroth, Fabled SOLDIER turns over. */
    static void sephirothFourDeaths() throws Exception {
        for (String goblin : new String[] { "Raging Goblin", "T:r_1_1_goblin" }) for (boolean together : new boolean[] { false, true }) for (int first : new int[] { 0, 2 }) {
            int[] sacs = { 0 };
            boolean[] flipped = { false }, extra = { false };
            List<String> log = new ArrayList<>();
            Bot you = new Bot(d -> {
                if (d.toString().contains("Sephiroth, One-Winged Angel")) flipped[0] = true;
                if (is(d, "target") || is(d, "choose")) { int o = opt(d, "Opponent"); if (o >= 0) return pick(d, o); }
                if (is(d, "select") || is(d, "choose")) { int g = opt(d, "Raging Goblin") >= 0 ? opt(d, "Raging Goblin") : opt(d, "Goblin"); if (g >= 0) return pick(d, g); }
                if (!is(d, "priority")) return null;
                if (turn(d) >= 2) return concede();
                int o = opt(d, "Goblin Bombardment");
                if (o >= 0 && sacs[0] < 4 && (together || sacs[0] < first || BoardsQaTests.stackEmpty(d))) { sacs[0]++; log.add(BoardsQaTests.phase(d)); return pick(d, o); }
                return null;
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=", "p0battlefield=Sephiroth, Fabled SOLDIER;Goblin Bombardment;" + many(goblin, 6), "p1life=40", "p1hand=", "p1battlefield="), 40,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  SEPHIROTH " + goblin + " together " + together + " first " + first + ": " + sacs[0] + " sacrificed " + log + ", flipped " + flipped[0] + ", " + names(you.lastState, "battlefield"));
            check(sacs[0] == 4 && flipped[0], "four Goblins sacrificed in one turn turn Sephiroth over");
        }
    }

    /** fb-0310: Enduring Tenacity dies as a creature: straight back as an enchantment that is no creature. */
    static void enduringComesBack() throws Exception {
        for (String how : new String[] { "Cast Murder", "Viscera Seer" }) for (String card : new String[] { "Enduring Tenacity", "Enduring Vitality" }) {
            boolean[] used = { false };
            List<String> log = new ArrayList<>();
            Bot you = new Bot(d -> {
                if (is(d, "target") || is(d, "select") || is(d, "choose")) { int o = opt(d, card); if (o >= 0) return pick(d, o); }
                if (!is(d, "priority")) return null;
                if (used[0] && opt(d, "Cast " + card) >= 0) log.add("CASTABLE in " + BoardsQaTests.phase(d));
                if (turn(d) >= 4) return concede();
                int o = opt(d, how);
                if (o >= 0 && !used[0]) { used[0] = true; return pick(d, o); }
                return null;
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Murder", "p0battlefield=" + card + ";Viscera Seer;" + many("Swamp", 7) + ";" + many("Forest", 4), "p1life=40", "p1hand=", "p1battlefield="), 40,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            String c = "";
            for (var x : BoardsQaTests.player(you.lastState, "You").getAsJsonArray("battlefield")) if (card.equals(ScriptPolicy.str(x.getAsJsonObject(), "name"))) c = x.toString();
            System.out.println("  ENDURING " + card + " by " + how + ": used " + used[0] + ", " + log + ", graveyard " + names(you.lastState, "graveyard") + ", now " + c.substring(0, Math.min(90, c.length())));
            check(used[0] && log.isEmpty() && c.contains("\"types\":[\"Enchantment\"]"), card + " is back as an enchantment that is no creature: " + c);
        }
    }

    /** fb-0286, the player's own words: first a Cat is sacrificed (answer no), a later Cat dies in combat or by a spell. */
    static void ajaniLaterDeath() throws Exception {
        for (int first : new int[] { 0, 1, 3 }) for (String later : new String[] { "combat", "shock" }) {
            int[] sacs = { 0 };
            List<String> log = new ArrayList<>();
            Bot you = new Bot(d -> {
                String prompt = ScriptPolicy.str(d, "prompt").replace('\n', ' ');
                if (is(d, "confirm") && (prompt.contains("Ajani") || BoardsQaTests.sourceName(d).contains("Ajani"))) { log.add("T" + turn(d) + " ASKED"); return pick(d, opt(d, "No") >= 0 ? opt(d, "No") : 1); }
                if (is(d, "attack") && turn(d) == 3 && later.equals("combat") && opt(d, "Savannah Lions") >= 0) { log.add("T3 cat attacks"); return pick(d, opt(d, "Savannah Lions")); }
                if (is(d, "select") || is(d, "choose") || is(d, "target")) { int cat = opt(d, "Savannah Lions"); if (cat >= 0) return pick(d, cat); }
                if (!is(d, "priority")) return null;
                if (turn(d) >= 5) return concede();
                if (BoardsQaTests.stackEmpty(d) && turn(d) == 1 && sacs[0] < first && opt(d, "Viscera Seer") >= 0) { sacs[0]++; log.add("T1 sac"); return pick(d, opt(d, "Viscera Seer")); }
                if (BoardsQaTests.stackEmpty(d) && turn(d) == 3 && later.equals("shock") && opt(d, "Cast Shock") >= 0) { log.add("T3 shock"); return pick(d, opt(d, "Cast Shock")); }
                return null;
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=Shock", "p0battlefield=Ajani, Nacatl Pariah;Viscera Seer;Mountain;" + many("Savannah Lions", 5), "p1life=5", "p1hand=", "p1battlefield=" + many("Wall of Stone", 3) + ";" + many("Craw Wurm", 3)), 40,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  AJANI " + first + " sacrificed first, later " + later + ": " + log + ", graveyard " + names(you.lastState, "graveyard"));
            check(log.stream().filter(x -> x.endsWith("ASKED")).count() == first + 1, "asked for each Cat that died: " + log);
        }
    }

    /** A four-player Commander game from this board, seat 1 played by the bot. */
    private static JsonObject pod(Bot you, String... lines) throws Exception {
        QueueChannel[] pair = QueueChannel.pair();
        LiveTests.runClient(pair[1], you);
        you.server = pair[0];
        List<LiveGame.Seat> seats = new ArrayList<>();
        for (String n : new String[] { "You", "Ben", "Cat", "Dan" }) seats.add(new LiveGame.Seat(n, "Sliver Swarm [CMM] [2023].dck", n.equals("You") ? pair[0] : null));
        List<String> b = new ArrayList<>(BigNumberTests.board(lines));
        b.add("p2library=" + many("Island", 20));
        b.add("p3library=" + many("Island", 20));
        return LiveGame.play(LiveTests.decksDir(), seats, 42, b, forge.game.GameType.Commander, 0, 60);
    }

    /** fb-0295 in a four-player game: the triggers may go to different opponents; also with the plain priority list. */
    static void sephirothPod() throws Exception {
        for (boolean smart : new boolean[] { true, false }) for (boolean together : new boolean[] { false, true }) for (boolean spread : new boolean[] { false, true }) {
            int[] sacs = { 0 }, aims = { 0 };
            boolean[] flipped = { false };
            java.util.Set<String> kinds = new java.util.TreeSet<>();
            Bot you = new Bot(d -> {
                if (d.toString().contains("Sephiroth, One-Winged Angel")) flipped[0] = true;
                kinds.add(ScriptPolicy.str(d, "kind"));
                for (String n : spread ? new String[][] { { "Ben" }, { "Cat" }, { "Dan" } }[aims[0] % 3] : new String[] { "Ben" }) if (!is(d, "priority") && !is(d, "attack") && opt(d, n) >= 0) { aims[0]++; return pick(d, opt(d, n)); }
                if (is(d, "select") || is(d, "choose")) { int g = opt(d, "Raging Goblin"); if (g >= 0) return pick(d, g); }
                if (!is(d, "priority")) return null;
                if (turn(d) >= 2) return concede();
                int o = opt(d, "Goblin Bombardment");
                if (o >= 0 && sacs[0] < 4 && (together || BoardsQaTests.stackEmpty(d))) { sacs[0]++; return pick(d, o); }
                return null;
            });
            you.smartStops = smart;
            pod(you, "p0life=40", "p0hand=", "p0battlefield=Sephiroth, Fabled SOLDIER|IsCommander;Goblin Bombardment;" + many("Raging Goblin", 6), "p1life=40", "p1hand=", "p1battlefield=", "p2life=40", "p3life=40");
            System.out.println("  SEPHIROTH pod smart " + smart + " together " + together + " spread " + spread + ": " + sacs[0] + " sacrificed, " + aims[0] + " aimed, kinds " + kinds + ", flipped " + flipped[0]);
            check(sacs[0] == 4 && flipped[0], "four Goblins sacrificed in one turn turn Sephiroth over");
        }
    }

    /** fb-0157: a commander played by the AI is destroyed by Withering Torment: command zone or graveyard, never the hand. */
    static void aiCommanderDestroyed() throws Exception {
        boolean[] cast = { false };
        String[] where = { "" };
        Bot you = new Bot(d -> {
            if (is(d, "target") && opt(d, "Sek'Kuar") >= 0) return pick(d, opt(d, "Sek'Kuar"));
            if (!is(d, "priority")) return null;
            if (cast[0] && BoardsQaTests.stackEmpty(d)) {
                for (String z : new String[] { "battlefield", "graveyard", "command", "hand", "exile" }) {
                    var p = BoardsQaTests.player(d.getAsJsonObject("state"), "Ben");
                    if (p.has(z) && p.get(z).toString().contains("Sek'Kuar")) where[0] += z + " ";
                }
                where[0] += "hand size " + BoardsQaTests.player(d.getAsJsonObject("state"), "Ben").get("handCount");
                return concede();
            }
            int o = opt(d, "Cast Withering Torment");
            if (o >= 0 && !cast[0]) { cast[0] = true; return pick(d, o); }
            return turn(d) >= 3 ? concede() : null;
        });
        pod(you, "p0life=40", "p0hand=Withering Torment", "p0battlefield=" + many("Swamp", 3), "p1life=40", "p1hand=", "p1battlefield=Sek'Kuar, Deathkeeper|IsCommander", "p2life=40", "p3life=40");
        System.out.println("  SEK'KUAR " + cast[0] + ", now in: " + where[0]);
        check(cast[0] && (where[0].startsWith("command ") || where[0].startsWith("graveyard ")), "the destroyed commander is in the command zone or the graveyard: " + where[0]);
    }

    /** What the page is told about the spell on the stack: "aims/left", aims = the cards it points at, left = "gone" when it has no target left. */
    private static List<String> aims(String spell, int targets, boolean sacrifice) throws Exception {
        List<String> seen = java.util.Collections.synchronizedList(new ArrayList<>());
        boolean[] did = { false, false };
        Bot you = new Bot(d -> {
            if (turn(d) >= 2 && is(d, "priority")) return concede();
            if (is(d, "target")) return pick(d, opt(d, "Savannah Lions") >= 0 ? opt(d, "Savannah Lions") : Math.max(0, BoardsQaTests.okButton(d)));
            if (is(d, "select")) return pick(d, opt(d, "Savannah Lions"));
            if (!is(d, "priority")) return null;
            if (!did[0] && opt(d, "Cast " + spell) >= 0) { did[0] = true; return pick(d, opt(d, "Bestow") >= 0 ? opt(d, "Bestow") : opt(d, "Cast " + spell)); }
            if (sacrifice && did[0] && !did[1] && !BoardsQaTests.stackEmpty(d) && opt(d, "Viscera Seer") >= 0) { did[1] = true; return pick(d, opt(d, "Viscera Seer")); }
            return null;
        }) {
            @Override
            public synchronized JsonObject onMessage(JsonObject m) {
                if (m.has("state") && m.getAsJsonObject("state").has("stack")) for (var e : m.getAsJsonObject("state").getAsJsonArray("stack")) {
                    JsonObject it = e.getAsJsonObject();
                    if (!spell.equals(ScriptPolicy.str(it.getAsJsonObject("source"), "name"))) continue;
                    String now = (it.has("targetCards") ? it.getAsJsonArray("targetCards").size() : 0) + (it.has("noTargetLeft") ? " gone" : "");
                    if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(now)) seen.add(now);
                }
                return super.onMessage(m);
            }
        };
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p0hand=" + spell, "p0battlefield=Viscera Seer;" + many("Savannah Lions", targets) + ";" + many("Mountain", 5) + ";" + many("Plains", 5), "p1life=20", "p1battlefield="), 40,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        check(did[0] && did[1] == sacrifice, spell + ": cast " + did[0] + ", sacrificed " + did[1]);
        return new ArrayList<>(seen);
    }

    static void goneTarget() throws Exception {
        List<String> one = aims("Shock", 1, true), two = aims("Jagged Lightning", 2, true), plain = aims("Shock", 1, false);
        List<String> bestow = aims("Hopeful Eidolon", 1, true);
        System.out.println("  bestowed on the sacrificed one " + bestow + "; its only target sacrificed " + one + ", one of two " + two + ", nothing sacrificed " + plain);
        check(one.size() >= 2 && one.get(0).equals("1") && one.get(1).equals("0 gone") && one.lastIndexOf("1") == 0, "the only target is gone: no arrow, and the spell says so: " + one);
        check(two.contains("2") && two.get(two.size() - 1).startsWith("1") && two.stream().noneMatch(x -> x.contains("gone")), "one of two targets is gone: one arrow left: " + two);
        check(bestow.contains("1") && bestow.contains("0") && bestow.stream().noneMatch(x -> x.contains("gone")), "a bestowed creature still resolves: no arrow, no such words: " + bestow);
        check(plain.equals(List.of("1")), "nobody answers: the arrow stays, also while the spell kills its target: " + plain);
    }

    /** fb-0320: a counterspell paid by creatures that tap for mana, paid automatically or tapped by hand; Inga and Esika's mana is for creature spells only. */
    static void creaturesPayCounter() throws Exception {
        for (String mine : new String[] { "Birds of Paradise;Birds of Paradise", "Island;Birds of Paradise", "Inga and Esika;Grizzly Bears;Grizzly Bears" }) for (boolean byHand : new boolean[] { false, true }) {
            boolean no = mine.startsWith("Inga");
            boolean[] cast = { false }, tapped = { false };
            List<String> log = new ArrayList<>();
            Bot you = new Bot(d -> {
                if (turn(d) >= 4) return concede();
                if (is(d, "target")) return pick(d, 0);
                if (opt(d, "BLUE") >= 0) return pick(d, opt(d, "BLUE"));
                if (!is(d, "priority") || BoardsQaTests.stackEmpty(d)) return null;
                int tap = byHand ? opt(d, "Tap for mana") : -1, c = opt(d, "Cast Counterspell");
                log.add(ScriptPolicy.str(d, "stop") + (c >= 0 ? " castable" : " no"));
                if (tap >= 0) { tapped[0] = true; return pick(d, tap); }
                if (c >= 0 && !cast[0]) { cast[0] = true; return pick(d, c); }
                return null;
            });
            you.smartStops = true;
            BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=Counterspell", "p0battlefield=" + mine, "p1life=40", "p1hand=Craw Wurm", "p1battlefield=" + many("Forest", 7), "p0library=" + many("Plains", 9), "p1library=" + many("Plains", 9)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            List<String> grave = names(you.lastState, "graveyard");
            System.out.println("  COUNTER " + mine + " by hand " + byHand + ": " + log + ", tapped " + tapped[0] + ", cast " + cast[0] + ", your graveyard " + grave);
            check(grave.contains("Counterspell") != no, (no ? "that mana can't pay for it: " : "the Counterspell is cast: ") + grave + log);
        }
    }

    /** fb-0310: Enduring Tenacity dies blocking: back as an enchantment that is no creature, and never castable. */
    static void enduringInCombat() throws Exception {
        boolean[] castable = { false }, blocked = { false };
        Bot you = new Bot(d -> {
            if (is(d, "block") && !blocked[0]) { blocked[0] = true; return pick(d, 0); }
            if (is(d, "priority") && opt(d, "Cast Enduring Tenacity") >= 0) castable[0] = true;
            return turn(d) >= 4 ? concede() : null;
        });
        BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=", "p0battlefield=Enduring Tenacity;" + many("Swamp", 7), "p1life=40", "p1hand=", "p1battlefield=Juggernaut", "p0library=" + many("Swamp", 9), "p1library=" + many("Plains", 9)), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
        String c = "";
        for (var x : BoardsQaTests.player(you.lastState, "You").getAsJsonArray("battlefield")) if ("Enduring Tenacity".equals(ScriptPolicy.str(x.getAsJsonObject(), "name"))) c = x.toString();
        System.out.println("  ENDURING in combat: castable " + castable[0] + ", graveyard " + names(you.lastState, "graveyard") + ", now " + c.substring(0, Math.min(120, c.length())));
        check(blocked[0] && !castable[0] && c.contains("\"types\":[\"Enchantment\"]"), "back as an enchantment that is no creature: " + c);
    }

    /** fb-0324: attacked, and nothing of yours may block: the reason is said; with a creature that can, the question comes and nothing is said. */
    static void noBlockSaid() throws Exception {
        String[][] boards = { { "Serra Angel", "Grizzly Bears;Hill Giant", "Serra Angel has flying" }, { "Phantom Warrior", "Grizzly Bears", "Phantom Warrior can't be blocked" },
            { "Craw Wurm", "Grizzly Bears|Tapped", "Grizzly Bears is tapped" }, { "Craw Wurm", "", null }, { "Craw Wurm", "Grizzly Bears", null }, { "Serra Angel", "Giant Spider", null } };
        for (String[] b : boards) {
            int[] blocks = { 0 };
            Bot you = new Bot(d -> { if (is(d, "block")) blocks[0]++; return turn(d) >= 3 ? concede() : null; });
            BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=", "p0battlefield=" + b[1], "p1life=40", "p1hand=", "p1battlefield=" + b[0], "p0library=" + many("Plains", 9), "p1library=" + many("Plains", 9)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            List<String> said = new ArrayList<>();
            for (JsonObject n : you.kept) if (ScriptPolicy.str(n, "text").contains("block")) said.add(ScriptPolicy.str(n, "text"));
            int life = BoardsQaTests.player(you.lastState, "You").get("life").getAsInt();
            System.out.println("  " + b[0] + " attacks " + (b[1].isEmpty() ? "nobody" : b[1]) + ": asked " + blocks[0] + ", said " + said + ", life " + life);
            if (b[2] == null) check(said.isEmpty(), "nothing to explain: " + said);
            else check((blocks[0] == 0 || b[1].endsWith("Tapped")) && !said.isEmpty() && said.get(0).contains(b[2]), "why nothing can block: " + said);
        }
    }

    /** fb-0324: at the stop as you are attacked the table knows whether blocks come next, and every creature that isn't offered has its reason. */
    static void noBlockReasons() throws Exception {
        String[][] boards = {   // theirs, yours, canBlock at the stop, reasons that must be among those sent
            { "Serra Angel;Craw Wurm", "Grizzly Bears;Hill Giant|Tapped;Giant Spider", "true", "Hill Giant is tapped, so it can't block.", "Serra Angel has flying: only creatures with flying or reach can block it." },
            { "Serra Angel", "Grizzly Bears;Hill Giant", "false", "Serra Angel has flying: only creatures with flying or reach can block it." },
            { "Phantom Warrior", "Grizzly Bears", "false", "Phantom Warrior can't be blocked." },
            { "Severed Legion", "Grizzly Bears;Ornithopter", "true", "Severed Legion has fear: only artifact creatures and black creatures can block it." },
            { "Dauthi Horror;Craw Wurm", "Grizzly Bears;Dauthi Slayer", "true", "Dauthi Horror has shadow: only creatures with shadow can block it.", "Dauthi Slayer has shadow: it can only block creatures with shadow." },
            { "Bog Wraith", "Grizzly Bears;Swamp", "false", "Bog Wraith has swampwalk: it can't be blocked while you control such a land." },
            { "Black Knight", "White Knight;Grizzly Bears", "true", "Black Knight has protection from white." },
            { "Craw Wurm", "Grizzly Bears;Jungle Lion", "true", "Jungle Lion can't block (its own rules say so)." } };
        for (String[] b : boards) {
            List<JsonObject> stops = new ArrayList<>(), asked = new ArrayList<>();
            Bot you = new Bot(d -> {
                if (is(d, "block")) asked.add(d); else if (is(d, "priority") && d.has("canBlock")) stops.add(d);
                return turn(d) >= 2 ? concede() : null;
            });
            you.smartStops = true;   // as the table asks for
            BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=Shock", "p0battlefield=Mountain;" + b[1], "p1life=40", "p1hand=", "p1battlefield=" + b[0], "p0library=" + many("Plains", 9), "p1library=" + many("Plains", 9)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            if (stops.isEmpty()) { check(false, "no attack by " + b[0]); continue; }
            JsonObject s = stops.get(0);
            check(s.get("canBlock").getAsBoolean() == b[2].equals("true"), b[0] + " against " + b[1] + ": canBlock " + s.get("canBlock"));
            check(s.has("noBlock") == b[2].equals("false") && asked.isEmpty() == b[2].equals("false"), "said before the pass when no question comes: " + s.get("noBlock") + ", asked " + asked.size());
            for (JsonObject d : asked.isEmpty() ? List.of(s) : List.of(s, asked.get(0))) {
                List<String> why = new ArrayList<>();
                for (var e : d.getAsJsonArray("cantBlock")) why.add(ScriptPolicy.str(e.getAsJsonObject(), "why"));
                System.out.println("  " + b[0] + " > " + b[1] + " (" + ScriptPolicy.str(d, "kind") + "): " + why);
                for (int i = 3; i < b.length; i++) check(why.contains(b[i]) || attacks(d) < b[0].split(";").length, "the reason \"" + b[i] + "\": " + why);
            }
        }
    }

    private static int attacks(JsonObject d) { return d.getAsJsonObject("state").has("combat") ? d.getAsJsonObject("state").getAsJsonArray("combat").size() : 0; }

    /** fb-0260: seven fliers against a pile of seven: every pair is offered, all seven block and nothing comes through; menace says it needs two. */
    static void blockPiles() throws Exception {
        for (boolean menace : new boolean[] { false, true }) {
            String foe = "Berserkers of Blood Ridge";   // attacks each combat
            int[] seen = { 0, 0, 0, 0 };   // attackers, pairs, needs, asked
            Bot you = new Bot(d -> {
                if (!is(d, "block")) return turn(d) >= 2 ? concede() : null;
                seen[3]++;
                Map<Integer, List<Integer>> by = new java.util.LinkedHashMap<>();   // attacker -> options
                Map<Integer, Integer> who = new java.util.HashMap<>();
                for (var e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    who.put(o.get("id").getAsInt(), o.getAsJsonObject("card").get("id").getAsInt());
                    by.computeIfAbsent(o.getAsJsonObject("attacker").get("id").getAsInt(), k -> new ArrayList<>()).add(o.get("id").getAsInt());
                }
                seen[0] = by.size(); seen[1] = who.size(); seen[2] = d.getAsJsonArray("needs").size();
                java.util.Set<Integer> used = new java.util.HashSet<>();
                com.google.gson.JsonArray ids = new com.google.gson.JsonArray();
                for (List<Integer> l : by.values()) {
                    int n = menace ? 2 : 1;
                    List<Integer> free = l.stream().filter(i -> !used.contains(who.get(i))).limit(n).toList();
                    if (free.size() == n) for (int i : free) { used.add(who.get(i)); ids.add(i); }
                }
                JsonObject r = new JsonObject();
                r.add("choose", ids);
                return r;
            });
            BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=", "p0battlefield=" + many("Wind Drake", 7), "p1life=40", "p1hand=", "p1battlefield=" + many(foe, menace ? 3 : 7) + (menace ? ";Goblin War Drums" : ""), "p0library=" + many("Plains", 9), "p1library=" + many("Plains", 9)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            System.out.println("  7 Wind Drakes against " + foe + (menace ? " with menace" : "") + ": attackers " + seen[0] + ", pairs " + seen[1] + ", need two " + seen[2] + ", asked " + seen[3]);
            if (menace) { check(seen[0] == 3 && seen[2] == 3 && seen[3] == 1, "each says it needs two blockers, and two are accepted"); continue; }
            check(seen[0] == 7 && seen[1] == 49 && seen[2] == 0 && seen[3] == 1, "all seven can block all seven, accepted at once");
            check(BoardsQaTests.player(you.lastState, "You").get("life").getAsInt() == 40, "nothing came through");
        }
    }

    /** fb-0317: without the private deck its tests say so and are left out; they are neither failed nor counted as passed. */
    static void privateDeckMissing() throws Exception {
        if (CurveStats.appDir == null) CurveStats.appDir = LiveTests.bridge.resolve("web").resolve("app");
        Path was = LiveTests.bridge;
        LiveTests.bridge = Files.createTempDirectory("no-private-deck").resolve("bridge");   // a source copy as strangers get it
        try {
            for (LiveTests.Test t : List.<LiveTests.Test>of(() -> OptimizerTests.firesongDeck(), () -> OptimizerTests.firesong())) {
                Throwable said = null;
                try { t.run(); } catch (Throwable e) { said = e; }
                check(said != null && said.getClass().getSimpleName().equals("NeedsPrivateDeck"), "without the deck the test is left out, not failed: " + said);
                check(said.getMessage().contains("my-decks/firesong-v6b.txt") && said.getMessage().contains("not in the repository"), "it names the file and why it isn't there: " + said.getMessage());
            }
        } finally {
            LiveTests.bridge = was;
        }
    }
}
