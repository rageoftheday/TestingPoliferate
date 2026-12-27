package forge.ai.simulation;

import com.google.common.eventbus.Subscribe;
import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.ai.SmartAi;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.Game;
import forge.game.GameEndReason;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.Match;
import forge.game.event.GameEvent;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;
import org.testng.Assert;
import org.testng.annotations.Test;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Dedicated paired AI match runner, not part of the ordinary regression suite.
 * Each pair reuses the same deck files, seat order and seed; only the Phase 3
 * assignment is swapped. Neither game mutates SmartAi.test.
 * Capped/time-limited results are never represented as natural draws or wins.
 */
public class Phase3PairedDuelTest extends AITest {
    private static final String[] COMMANDER = {
        "Draconic Destruction [SCD] [2022].dck", "First Flight [SCD] [2022].dck",
        "Grave Danger [SCD] [2022].dck", "Chaos Incarnate [SCD] [2022].dck"
    };
    private static final String[] CONSTRUCTED = {"Abzan Siege.dck", "Arcane Tempo.dck"};

    // Private trace keeps synthetic controls out of measured games.
    private static final class AttackControls extends SimulationTest {
        private Game initMultiplayerGame(final int playerCount) {
            java.util.List<forge.game.player.RegisteredPlayer> players = new java.util.ArrayList<>();
            for (int i = 0; i < playerCount; i++) {
                players.add(new forge.game.player.RegisteredPlayer(new forge.deck.Deck())
                        .setPlayer(new forge.ai.LobbyPlayerAi("phase3-player-" + i, null)));
            }
            forge.game.GameRules rules = new forge.game.GameRules(forge.game.GameType.Constructed);
            forge.game.Match match = new forge.game.Match(rules, players, "Phase 3 multiplayer fixture");
            Game game = new Game(players, rules, match);
            game.setAge(forge.game.GameStage.Play);
            game.EXPERIMENTAL_RESTORE_SNAPSHOT = false;
            return game;
        }

        void verify(boolean commander) {
            final Game game = initMultiplayerGame(2);
            if (commander) game.getRules().addAppliedVariant(GameType.Commander);
            final Player attacker = game.getPlayers().get(0);
            final Player defender = game.getPlayers().get(1);
            game.getPhaseHandler().devModeSet(forge.game.phase.PhaseType.MAIN1, attacker);
            final forge.game.card.Card held = addCard("Isamaru, Hound of Konda", attacker);
            held.setSickness(false);
            final forge.game.card.Card bear = addCard("Runeclaw Bear", attacker);
            bear.setSickness(false);
            if (commander) {
                attacker.addCommander(held);
                defender.addCommanderDamage(held, 18);
            }
            defender.setLife(commander ? 101 : 5, null);
            game.getAction().checkStateEffects(true);
            game.getPhaseHandler().devModeSet(forge.game.phase.PhaseType.COMBAT_DECLARE_ATTACKERS, attacker);
            final forge.game.combat.Combat combat = new forge.game.combat.Combat(attacker);
            game.getPhaseHandler().setCombat(combat);
            if (!commander) combat.addAttacker(bear, defender);
            final java.io.StringWriter buffer = new java.io.StringWriter();
            final Recorder recorder = new Recorder(game, commander ? GameType.Commander : GameType.Constructed,
                    0, 0, 0L, 100, new PrintWriter(buffer));
            recorder.recordHeldAttack(attacker);
            Assert.assertEquals(buffer.toString(), "", "One damage short must not flag");
            if (commander) defender.addCommanderDamage(held, 1);
            else defender.setLife(4, null);
            recorder.recordHeldAttack(attacker);
            final String expected = commander ? "route=commander;threshold=21;committed=19;held=2"
                    : "route=life;threshold=4;committed=2;held=2";
            Assert.assertTrue(buffer.toString().contains(expected + ";source=" + held.getId()), buffer.toString());
            Assert.assertEquals(buffer.toString().lines().count(), 1L);
            Assert.assertEquals(combat.getAttackers().size(), commander ? 0 : 1);
            Assert.assertFalse(combat.getAttackers().contains(held));
        }
    }

    @Test
    public void heldAttackThresholds() {
        new AttackControls().verify(false);
        new AttackControls().verify(true);
        System.out.println("HELD_ATTACK_CONTROLS passed life 4/5 vs 4/4 and commander 20/21 vs 21/21");
    }

    @Test
    public void seededSeatSwappedMatches() throws Exception {
        final Path quest = Path.of(System.getProperty("phase3.quest", "../forge-gui/res/quest"));
        final Path results = Path.of(System.getProperty("phase3.results", "phase3-paired-results.csv"));
        final Path events = Path.of(System.getProperty("phase3.events", "phase3-paired-events.csv"));
        final int pairs = Integer.getInteger("phase3.pairs", 1);
        final long seedBase = Long.getLong("phase3.seedBase", 50_000L);
        Assert.assertTrue(seedBase >= 0 && seedBase <= Long.MAX_VALUE - Math.max(1, pairs), "Invalid seed range");
        final int timeoutSeconds = Integer.getInteger("phase3.gameTimeout", 300);
        final int commanderCap = Integer.getInteger("phase3.commanderTurnCap", 60);
        final int constructedCap = Integer.getInteger("phase3.constructedTurnCap", 40);
        final int aiTimeout = Integer.getInteger("phase3.aiTimeout", 2);
        Assert.assertTrue(pairs > 0 && pairs <= 4 && timeoutSeconds > 0
                && commanderCap > 0 && constructedCap > 0 && aiTimeout > 0, "Invalid benchmark limits");
        Assert.assertNull(SmartAi.test, "A paired run must not inherit a global feature override");
        int timeouts = 0;
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(results));
             PrintWriter trace = new PrintWriter(Files.newBufferedWriter(events))) {
            out.println("format,pair,game,seed,seat,phase3,deck,deck_sha256,termination,result,game_turns,own_turns,last_surviving_turn,final_life,max_mana_sources,combat_damage_taken,spells_cast,elapsed_ms");
            trace.println("format,pair,game,seed,turn,seat,event,detail");
            for (GameType format : new GameType[]{GameType.Commander, GameType.Constructed}) {
                final boolean commander = format == GameType.Commander;
                final String[] names = commander ? COMMANDER : CONSTRUCTED;
                final Path folder = quest.resolve(commander ? "commanderprecons" : "precons");
                for (int pair = 0; pair < pairs; pair++) {
                    final long seed = seedBase + pair;
                    for (int game = 0; game < 2; game++) {
                        if (runOne(format, folder, names, pair, game, seed, timeoutSeconds,
                                commander ? commanderCap : constructedCap, aiTimeout, out, trace)) {
                            timeouts++;
                        }
                    }
                }
            }
        }
        Assert.assertEquals(timeouts, 0, "Wall-clock timeouts are failures, not gameplay draws");
    }

    private static boolean runOne(final GameType format, final Path folder, final String[] names,
                                  final int pair, final int gameIndex, final long seed, final int seconds,
                                  final int turnCap, final int aiTimeout, final PrintWriter out,
                                  final PrintWriter trace) throws Exception {
        final boolean commander = format == GameType.Commander;
        final Random prior = MyRandom.getRandom();
        MyRandom.setRandom(new Random(seed));
        try {
            final List<RegisteredPlayer> seats = new ArrayList<>();
            final List<String> hashes = new ArrayList<>();
            for (int i = 0; i < names.length; i++) {
                final Path path = folder.resolve(names[i]);
                Assert.assertTrue(Files.isRegularFile(path), "Missing pinned precon: " + path);
                final Deck deck = DeckSerializer.fromFile(path.toFile());
                Assert.assertNotNull(deck, "Deck could not be parsed: " + path);
                Assert.assertTrue(deck.getMain().countAll() >= (commander ? 98 : 60),
                        "Incomplete precon: " + path);
                if (commander) {
                    Assert.assertFalse(deck.getCommanders().isEmpty(), "Missing commander: " + path);
                }
                hashes.add(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path))));
                final RegisteredPlayer rp = commander ? RegisteredPlayer.forCommander(deck) : new RegisteredPlayer(deck);
                seats.add(rp.setPlayer(new LobbyPlayerAi("P" + i, null)));
            }
            final GameRules rules = new GameRules(format);
            rules.setAppliedVariants(EnumSet.of(format));
            rules.setGamesPerMatch(1);
            final Match match = new Match(rules, seats, "Phase 3 paired " + format + " " + pair + "-" + gameIndex);
            final Game game = match.createGame();
            game.setNoGUIUser();
            game.EXPERIMENTAL_RESTORE_SNAPSHOT = false;
            game.AI_FLAT_MONTE_CARLO = true;
            game.AI_FLAT_MONTE_CARLO_MAX = true;
            game.AI_TIMEOUT = aiTimeout;
            for (int i = 0; i < names.length; i++) {
                final boolean phase3 = ((i + pair) % 2 == gameIndex);
                final Player player = game.getPlayers().get(i);
                SmartAi.setPhase3Enabled(player, phase3);
                Assert.assertEquals(SmartAi.on(player, SmartAi.PHASE3), phase3);
            }
            final Recorder recorder = new Recorder(game, format, pair, gameIndex, seed, turnCap, trace);
            game.subscribeToEvents(recorder);

            final long start = System.nanoTime();
            final CompletableFuture<Void> done = new CompletableFuture<>();
            final Thread worker = new Thread(null, () -> {
                try {
                    MyRandom.setRandom(new Random(seed));
                    forge.ai.AiController.setFlatMcDecisionObserver(game, recorder::recordFlatMcDecision);
                    match.startGame(game);
                    done.complete(null);
                } catch (Throwable problem) {
                    done.completeExceptionally(problem);
                } finally {
                    forge.ai.AiController.setFlatMcDecisionObserver(game, null);
                }
            }, "Game-phase3-paired-" + format + "-" + pair + "-" + gameIndex, 32L << 20);
            worker.setDaemon(true);
            worker.start();

            boolean timedOut = false;
            try {
                done.get(seconds, TimeUnit.SECONDS);
            } catch (TimeoutException limit) {
                timedOut = true;
                game.setGameOver(GameEndReason.Draw);
                // Do not continue with a stuck game thread: its output is not trustworthy.
                done.get(30, TimeUnit.SECONDS);
            }
            final long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            Assert.assertTrue(game.isGameOver(), "Game thread ended without an engine outcome");
            Assert.assertNotNull(game.getOutcome());
            final String termination = timedOut ? "TIMEOUT" : recorder.capped ? "TURN_CAP" : "NATURAL";
            final boolean naturalDraw = !timedOut && !recorder.capped && game.getOutcome().isDraw();
            final String winner = game.getOutcome().getWinningLobbyPlayer() == null ? ""
                    : game.getOutcome().getWinningLobbyPlayer().getName();
            if ("NATURAL".equals(termination)) {
                Assert.assertTrue(naturalDraw || !winner.isEmpty(), "Natural result lacks winner or draw");
            }
            for (int i = 0; i < names.length; i++) {
                final Player player = game.getRegisteredPlayers().get(i);
                final Metrics m = recorder.metrics.get(player.getId());
                final String result = !"NATURAL".equals(termination) ? "CENSORED"
                        : naturalDraw ? "DRAW" : winner.equals(player.getName()) ? "WIN" : "LOSS";
                if ("LOSS".equals(result)) {
                    System.out.println("PHASE3_LOSS " + format + " seed=" + seed + " game=" + gameIndex
                            + " seat=" + i + " life=" + player.getLife() + " outcome=" + player.getOutcome());
                }
                row(out, format, pair, gameIndex, seed, i, ((i + pair) % 2 == gameIndex),
                        names[i], hashes.get(i), termination, result, game.getPhaseHandler().getTurn(),
                        m.ownTurns, m.lastSurvivingTurn, player.getLife(), m.maxManaSources,
                        m.combatDamageTaken, m.spellsCast, elapsed);
            }
            System.out.println("PHASE3_PAIRED " + format + " pair=" + pair + " game=" + gameIndex
                    + " seed=" + seed + " termination=" + termination + " winner=" + winner
                    + " turns=" + game.getPhaseHandler().getTurn());
            return timedOut;
        } finally {
            MyRandom.setRandom(prior);
        }
    }

    private static final class Metrics {
        int ownTurns, lastSurvivingTurn, maxManaSources, combatDamageTaken, spellsCast;
    }

    public static final class Recorder {
        private final Game game;
        private final GameType format;
        private final int pair, gameIndex, cap;
        private final long seed;
        private final PrintWriter trace;
        private final Map<Integer, Metrics> metrics = new LinkedHashMap<>();
        private boolean capped;

        Recorder(Game game, GameType format, int pair, int gameIndex, long seed, int cap, PrintWriter trace) {
            this.game = game;
            this.format = format;
            this.pair = pair;
            this.gameIndex = gameIndex;
            this.seed = seed;
            this.cap = cap;
            this.trace = trace;
            for (Player player : game.getRegisteredPlayers()) {
                metrics.put(player.getId(), new Metrics());
            }
        }

        // Ignore any decision not belonging to this actual benchmark game.
        // Deliberately omit candidate names, hidden information and simulation
        // state. This is the picker result, not proof that a spell was cast.
        void recordFlatMcDecision(final Player player, final String context,
                                  final FlatMonteCarloPicker.Result result) {
            if (player.getGame() != game || !metrics.containsKey(player.getId())) {
                return;
            }
            row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                    player.getId(), "FLAT_MC_DECISION",
                    "context=" + context + ";reason=" + result.reason
                            + ";candidates=" + result.candidatesEvaluated + ";rollouts=" + result.rollouts
                            + ";pruned=" + result.pruned + ";decided=" + result.decidedByRollouts
                            + ";hold=" + result.hold);
        }

        @Subscribe
        public void event(final GameEvent event) {
            if (event instanceof GameEventTurnBegan turn) {
                if (turn.turnNumber() > cap && !game.isGameOver()) {
                    capped = true;
                    game.setGameOver(GameEndReason.Draw);
                    return;
                }
                for (Player player : game.getPlayers()) {
                    final Metrics m = metrics.get(player.getId());
                    m.lastSurvivingTurn = turn.turnNumber();
                    final int count = (int) player.getCardsIn(ZoneType.Battlefield).stream()
                            .filter(c -> !c.getManaAbilities().isEmpty()).count();
                    m.maxManaSources = Math.max(m.maxManaSources, count);
                }
                final int id = turn.turnOwner().getId();
                metrics.get(id).ownTurns++;
                row(trace, format, pair, gameIndex, seed, turn.turnNumber(), id, "TURN", "");
            } else if (event instanceof forge.game.event.GameEventAttackersDeclared declaration) {
                final int id = declaration.player().getId();
                row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                        id, "ATTACK_DECLARATION", declaration.attackersMap().toString());
                recordHeldAttack(game.getPlayer(id));
                if (declaration.attackersMap().isEmpty()) {
                    recordDeclinedOpenBoardLethal(game.getPlayer(id));
                }
            } else if (event instanceof forge.game.event.GameEventBlockersDeclared declaration) {
                row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                        declaration.defendingPlayer().getId(), "BLOCK_DECLARATION", declaration.blockers().toString());
                // Snapshot after declaration. Pairwise eligibility alone cannot prove a legal
                // alternative assignment (menace, costs and global requirements still apply).
                final Player defender = game.getPlayer(declaration.defendingPlayer().getId());
                final forge.game.combat.Combat combat = game.getCombat();
                if (combat != null && defender != null) {
                    for (final forge.game.card.Card attacker : combat.getAttackers()) {
                        if (combat.getDefenderByAttacker(attacker) != defender) {
                            continue;
                        }
                        if (attacker.isCommander()) {
                            System.out.println("PHASE3_COMMANDER_ATTACK " + format + " seed=" + seed
                                    + " game=" + gameIndex + " turn=" + game.getPhaseHandler().getTurn()
                                    + " defender=" + defender.getId() + " attacker=" + attacker
                                    + " priorDamage=" + defender.getCommanderDamage(attacker)
                                    + " assigned=" + combat.getBlockers(attacker));
                        }
                        final StringBuilder detail = new StringBuilder("life=").append(defender.getLife())
                                .append(";attacker=").append(attacker.getId())
                                .append(";power=").append(attacker.getNetCombatDamage())
                                .append(";assigned=").append(combat.getBlockers(attacker))
                                .append(";creatures=id:tapped:pairwise:power:toughness");
                        for (final forge.game.card.Card creature : defender.getCreaturesInPlay()) {
                            detail.append('|').append(creature.getId()).append(':').append(creature.isTapped())
                                    .append(':').append(forge.game.combat.CombatUtil.canBlock(attacker, creature))
                                    .append(':').append(creature.getNetCombatDamage())
                                    .append(':').append(creature.getNetToughness());
                        }
                        row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                                defender.getId(), "BLOCK_OPTIONS_SNAPSHOT", detail.toString());
                    }
                }
            } else if (event instanceof GameEventSpellAbilityCast cast && cast.sa().isSpell()
                    && cast.si() != null && cast.si().getActivatingPlayer() != null
                    && cast.sa().getHostCard() != null) {
                final int id = cast.si().getActivatingPlayer().getId();
                if (metrics.containsKey(id)) {
                    metrics.get(id).spellsCast++;
                    row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                            id, "SPELL", cast.sa().getHostCard().getName());
                }
            } else if (event instanceof GameEventPlayerDamaged damage && damage.combat()
                    && damage.target() != null && metrics.containsKey(damage.target().getId())) {
                final int id = damage.target().getId();
                metrics.get(id).combatDamageTaken += damage.amount();
                row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                        id, "COMBAT_DAMAGE_TAKEN", damage.amount());
            }
        }

        /**
         * Narrow review signal, not a guaranteed missed win: an empty declared
         * attack, an opponent with no creatures, and a legal, tax-free alternative
         * whose current unblocked non-infect damage reaches that opponent's life.
         * Never change the actual declaration or look at hidden information.
         */
        // Preserve every actual attack. Test adding one untaxed attacker only.
        // Ignore blockable damage and do not simulate spells or triggered effects.
        private void recordHeldAttack(final Player attacker) {
            final forge.game.combat.Combat combat = game.getCombat();
            if (attacker == null || combat == null) return;
            final Map<forge.game.card.Card, forge.game.GameEntity> chosen = new LinkedHashMap<>();
            for (final forge.game.card.Card c : combat.getAttackers()) {
                chosen.put(c, combat.getDefenderByAttacker(c));
            }
            for (final Player defender : attacker.getOpponents()) {
                if (!defender.isInGame() || defender.cantLose() || defender.getLife() <= 0) continue;
                long committed = 0;
                for (final forge.game.card.Card c : chosen.keySet()) {
                    if (chosen.get(c) == defender && !c.isInfectDamage(defender)) {
                        committed += clearDamage(c, defender);
                    }
                }
                for (final forge.game.card.Card c : attacker.getCreaturesInPlay()) {
                    if (chosen.containsKey(c) || !forge.game.combat.CombatUtil.canAttack(c, defender)) continue;
                    final long held = clearDamage(c, defender);
                    if (held <= 0) continue;
                    final boolean life = !chosen.isEmpty() && !c.isInfectDamage(defender)
                            && defender.canLoseLife() && !defender.cantLoseForZeroOrLessLife()
                            && committed < defender.getLife() && committed + held >= defender.getLife();
                    final forge.game.card.Card source = format == GameType.Commander && c.isCommander()
                            ? c.getRealCommander() : null;
                    final int prior = source == null ? 0 : defender.getCommanderDamage(source);
                    final boolean commander = source != null && prior < 21 && prior + held >= 21;
                    if ((!life && !commander) || forge.game.combat.CombatUtil.getAttackCost(game, c, defender) != null) continue;
                    final Map<forge.game.card.Card, forge.game.GameEntity> alternative = new LinkedHashMap<>(chosen);
                    alternative.put(c, defender);
                    final forge.game.combat.AttackConstraints constraints = combat.getAttackConstraints();
                    final int violations = constraints.countViolations(alternative);
                    if (violations < 0 || violations > constraints.getLegalAttackers().getRight()) continue;
                    row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                            attacker.getId(), "HELD_ATTACK_LETHAL_ESTIMATE",
                            "defender=" + defender.getId() + ";route=" + (commander ? "commander" : "life")
                            + ";threshold=" + (commander ? 21 : defender.getLife())
                            + ";committed=" + (commander ? prior : committed) + ";held=" + held
                            + ";source=" + (commander ? source.getId() : c.getId()));
                }
            }
        }

        private long clearDamage(final forge.game.card.Card card, final Player defender) {
            final int power = card.getNetCombatDamage();
            if (power <= 0 || forge.ai.ComputerUtilCombat.isCombatDamagePrevented(card, defender, power)) return 0;
            for (final forge.game.card.Card blocker : defender.getCreaturesInPlay()) {
                if (forge.game.combat.CombatUtil.canBlock(card, blocker)) return 0;
            }
            return (long) power * (card.hasDoubleStrike() ? 2L : 1L);
        }

        private void recordDeclinedOpenBoardLethal(final Player attacker) {
            final forge.game.combat.Combat combat = game.getCombat();
            if (attacker == null || combat == null || !combat.getAttackers().isEmpty()) {
                return;
            }
            for (final Player defender : attacker.getOpponents()) {
                if (!defender.isInGame() || defender.getLife() <= 0 || defender.cantLose()
                        || defender.cantLoseForZeroOrLessLife() || !defender.canLoseLife()
                        || !defender.getCreaturesInPlay().isEmpty()) {
                    continue;
                }
                final Map<forge.game.card.Card, forge.game.GameEntity> alternative = new LinkedHashMap<>();
                long damage = 0;
                for (final forge.game.card.Card card : attacker.getCreaturesInPlay()) {
                    final int power = card.getNetCombatDamage();
                    if (power <= 0 || card.isInfectDamage(defender)
                            || !forge.game.combat.CombatUtil.canAttack(card, defender)
                            || forge.game.combat.CombatUtil.getAttackCost(game, card, defender) != null
                            || forge.ai.ComputerUtilCombat.isCombatDamagePrevented(card, defender, power)) {
                        continue;
                    }
                    alternative.put(card, defender);
                    damage += (long) power * (card.hasDoubleStrike() ? 2L : 1L);
                }
                if (damage < defender.getLife()) {
                    continue;
                }
                final forge.game.combat.AttackConstraints constraints = combat.getAttackConstraints();
                final int violations = constraints.countViolations(alternative);
                if (violations < 0 || violations > constraints.getLegalAttackers().getRight()) {
                    continue;
                }
                row(trace, format, pair, gameIndex, seed, game.getPhaseHandler().getTurn(),
                        attacker.getId(), "DECLINED_OPEN_BOARD_LETHAL_ESTIMATE",
                        "defender=" + defender.getId() + ";life=" + defender.getLife()
                                + ";unblocked_damage=" + damage + ";attackers=" + alternative.keySet());
            }
        }
    }

    private static synchronized void row(final PrintWriter out, final Object... values) {
        for (int i = 0; i < values.length; i++) {
            if (i > 0) out.print(',');
            final String value = String.valueOf(values[i]);
            out.print('"');
            out.print(value.replace("\"", "\"\""));
            out.print('"');
        }
        out.println();
        out.flush();
    }
}
