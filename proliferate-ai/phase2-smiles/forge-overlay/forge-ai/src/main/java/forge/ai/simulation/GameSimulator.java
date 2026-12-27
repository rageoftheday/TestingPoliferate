package forge.ai.simulation;


import forge.ai.AIOption;
import forge.ai.ComputerUtil;
import forge.ai.PlayerControllerAi;
import forge.ai.simulation.GameStateEvaluator.Score;
import forge.game.Game;
import forge.util.AITimeoutTracker;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.TargetChoices;

import java.util.*;

public class GameSimulator {
    public static boolean COPY_STACK = false;
    final private SimulationController controller;
    private GameCopier copier;
    private Game simGame;
    private Player aiPlayer;
    private GameStateEvaluator eval;
    private List<String> origLines;
    private Score origScore;
    private SpellAbilityChoicesIterator interceptor;

    // Verifying that the copied game scores identically to the original costs a second full
    // evaluation (with debug string building enabled) for every simulator that gets constructed.
    // That's worth paying for in development and in the test suite, where a game copy bug should
    // fail loudly, but not in a shipped game where it only slows the AI down. Assertions are
    // enabled by Maven Surefire, so the check still runs for every test.
    private static final boolean CHECK_GAME_COPY_SCORE = areAssertionsEnabled();

    @SuppressWarnings("AssertWithSideEffects")
    private static boolean areAssertionsEnabled() {
        boolean enabled = false;
        assert enabled = true;
        return enabled;
    }

    public GameSimulator(SimulationController controller, Game origGame, Player origAiPlayer, PhaseType advanceToPhase) {
        this.controller = controller;
        copier = new GameCopier(origGame);
        simGame = copier.makeCopy(advanceToPhase, origAiPlayer);

        aiPlayer = copier.find(origAiPlayer);
        eval = new GameStateEvaluator();

        origLines = new ArrayList<>();
        debugLines = origLines;

        debugPrint = false;
        origScore = eval.getScoreForGameState(origGame, origAiPlayer);

        if (advanceToPhase == null && CHECK_GAME_COPY_SCORE) {
            ensureGameCopyScoreMatches(origGame, origAiPlayer);
        }

        // If the stack on the original game is not empty, resolve it
        // first and get the updated eval score, since this is what we'll
        // want to compare to the eval score after simulating.
        if (COPY_STACK && !origGame.getStackZone().isEmpty()) {
            origLines = new ArrayList<>();
            debugLines = origLines;
            Game copyOrigGame = copier.makeCopy();
            Player copyOrigAiPlayer = copyOrigGame.getPlayers().get(1);
            resolveStack(copyOrigGame, copyOrigGame.getPlayers().get(0));
            origScore = eval.getScoreForGameState(copyOrigGame, copyOrigAiPlayer);
        }

        debugPrint = false;
        debugLines = null;
    }

    /**
     * Lightweight constructor for Monte Carlo rollouts. It only copies the game: unlike the full constructor it
     * neither scores the original game (which can cost a second game copy to simulate the upcoming combat) nor
     * verifies that the copy scores identically. {@link #getScoreForOrigGame()} is therefore null for such a
     * simulator, and it is meant to be used with {@link #applySpellAbility(SpellAbility)} and
     * {@link #getSimulatedGameState()} only.
     */
    public GameSimulator(Game origGame, Player origAiPlayer) {
        this.controller = new SimulationController(new Score(0), 0);
        copier = new GameCopier(origGame);
        simGame = copier.makeCopy(null, origAiPlayer);

        aiPlayer = copier.find(origAiPlayer);
        eval = new GameStateEvaluator();
        origLines = new ArrayList<>();
    }

    /** As the lightweight constructor, optionally copying the spells on the stack (for decisions made in response to one). */
    public GameSimulator(Game origGame, Player origAiPlayer, boolean copyStack) {
        this.controller = new SimulationController(new Score(0), 0);
        copier = new GameCopier(origGame).withStack(copyStack);
        simGame = copier.makeCopy(null, origAiPlayer);

        aiPlayer = copier.find(origAiPlayer);
        eval = new GameStateEvaluator();
        origLines = new ArrayList<>();
    }

    /**
     * The simulator of a Monte Carlo rollout: the copy as the lightweight constructor makes it, with every player
     * playing by the heuristics. {@link GameCopier} gives the stand-in of a human player (any player that is not a
     * {@link forge.ai.LobbyPlayerAi}) the full simulation AI, which searches in copies of its own, many times the
     * cost of a heuristic decision and outside of the deadline of the decision that is being made: against a human
     * one decision was seen to run for 50 s and then end with the AI passing. A rollout plays the opponent's turn by
     * the same rules whether the real opponent is a human or an AI, which is what its budgets are tuned for.
     */
    public static GameSimulator forRollout(final Game origGame, final Player origAiPlayer, final boolean copyStack) {
        final GameSimulator sim = new GameSimulator(origGame, origAiPlayer, copyStack);
        playByHeuristics(sim.getSimulatedGameState());
        return sim;
    }

    /** Takes the simulation search away from every AI in this game; returns how many were using it. */
    public static int playByHeuristics(final Game game) {
        int changed = 0;
        for (final Player p : game.getPlayers()) {
            if (p.getController() instanceof PlayerControllerAi pc && pc.getAi().usesSimulation()) {
                pc.getAi().setUseSimulation(null);
                changed++;
            }
        }
        return changed;
    }

    private void ensureGameCopyScoreMatches(Game origGame, Player origAiPlayer) {
        eval.setDebugging(true);
        List<String> simLines = new ArrayList<>();
        debugLines = simLines;
        Score simScore = eval.getScoreForGameState(simGame, aiPlayer);
        if (!simScore.equals(origScore)) {
            // Re-eval orig with debug printing.
            origLines = new ArrayList<>();
            debugLines = origLines;
            eval.getScoreForGameState(origGame, origAiPlayer);
            // Print debug info.
            printDiff(origLines, simLines);
            // make sure it gets printed
            System.out.flush();
            throw new RuntimeException("Game copy error. See diff output above for details.");
        }
        eval.setDebugging(false);
    }

    public void setInterceptor(SpellAbilityChoicesIterator interceptor) {
        this.interceptor = interceptor;
        ((PlayerControllerAi) aiPlayer.getController()).getAi().getSimulationPicker().setInterceptor(interceptor);
    }

    private void printDiff(List<String> lines1, List<String> lines2) {
        int i = 0;
        int j = 0;
        Collections.sort(lines1);
        Collections.sort(lines2);
        while (i < lines1.size() && j < lines2.size()) {
            String left = lines1.get(i);
            String right = lines2.get(j);
            int cmp = left.compareTo(right);
            if (cmp == 0) {
                i++; j++;
            } else if (cmp < 0) {
                System.out.println("-" + left);
                i++;
            } else { 
                System.out.println("+"  + right);
                j++;
            }
        }
        while (i < lines1.size()) {
            System.out.println("-" + lines1.get(i++));
        }
        while (j < lines2.size()) {
            System.out.println("+" + lines2.get(j++));
        }
    }

    public static boolean debugPrint;
    public static List<String> debugLines;
    public static void debugPrint(String str) {
        if (debugPrint) {
            System.out.println(str);
        }
        if (debugLines != null) {
            debugLines.add(str);
        }
    }

    private SpellAbility findSaInSimGame(final SpellAbility sa) {
        // is already an ability from sim game
        if (sa.getHostCard().getGame().equals(this.simGame)) {
            return sa;
        }
        Card origHostCard = sa.getHostCard();
        // Some legal free-cast offers are represented by a transient Card view
        // rather than the exact object registered when this game was copied.
        // Resolve by stable id only when both games still contain that card.
        // Never manufacture a new card or silently map to a different id.
        Card hostCard;
        final Card currentOriginal = origHostCard.getGame().findById(origHostCard.getId());
        if (currentOriginal != null && currentOriginal.getId() == origHostCard.getId()) {
            hostCard = simGame.findById(origHostCard.getId());
        } else {
            hostCard = null;
        }
        if (hostCard == null) {
            // A vanished or uncopyable offer is not a legal simulation
            // candidate. The caller already handles a null ability.
            return null;
        }
        String desc = sa.getDescription();

        SpellAbility result = saMatcher(hostCard.getAllPossibleAbilities(aiPlayer, true), sa);

        if (result == null && Boolean.getBoolean("flatmc.trace")) {
            System.err.println("[sim] no match for: " + desc + " in " + hostCard.getAllPossibleAbilities(aiPlayer, true) + " / unfiltered "
                    + hostCard.getAllPossibleAbilities(aiPlayer, false));
        }
        if (result != null) {
            result = SpellAbilityChoiceCopier.copyCastChoices(sa, result, aiPlayer);
        }

        return result;
    }

    private SpellAbility saMatcher(Iterable<SpellAbility> candidates, SpellAbility original) {
        final String desc = original.getDescription();
        final boolean faceSensitive = original.isLandAbility()
                || (original.isSpell() && original.getHostCard().isModal());
        // A modal face is a distinct choice even if two abilities share
        // a description. Never match a different face or spell/land mode.
        for (SpellAbility cSa : candidates) {
            if (sameModeAndFace(original, cSa, faceSensitive) && desc.equals(cSa.getDescription())) {
                return cSa;
            }
        }
        // fall back for safety, but not to another face or another mode
        for (SpellAbility cSa : candidates) {
            if (sameModeAndFace(original, cSa, faceSensitive) && desc.startsWith(cSa.getDescription())) {
                return cSa;
            }
        }
        return null;
    }

    private static boolean sameModeAndFace(SpellAbility original, SpellAbility candidate, boolean faceSensitive) {
        return !faceSensitive || (candidate.isLandAbility() == original.isLandAbility()
                && candidate.isSpell() == original.isSpell()
                && candidate.getCardStateName() == original.getCardStateName());
    }

    /**
     * Use the copied legal LandAbility itself. Its resolution selects the
     * specified modal face, updates land-play permissions and resets a
     * failed/replaced move just like real play. Passing the original game's
     * cause to Player.playLand bypasses those steps and can play a spell
     * face as a land in the simulation.
     */
    private SpellAbility playLandInSimGame(final SpellAbility original) {
        final SpellAbility copied = findSaInSimGame(original);
        if (copied == null || !copied.isLandAbility()) {
            return null;
        }
        copied.setActivatingPlayer(aiPlayer);
        if (!copied.canPlay()) {
            return null;
        }
        copied.resolve();
        return copied;
    }

    public Score simulateSpellAbility(SpellAbility origSa) {
        return simulateSpellAbility(origSa, this.eval, true);
    }
    public Score simulateSpellAbility(SpellAbility origSa, boolean resolve) {
        return simulateSpellAbility(origSa, this.eval, resolve);
    }
    public Score simulateSpellAbility(SpellAbility origSa, GameStateEvaluator eval, boolean resolve) {
        SpellAbility sa;
        if (origSa.isLandAbility()) {
            sa = playLandInSimGame(origSa);
            if (sa == null) {
                return new Score(Integer.MIN_VALUE);
            }
        } else {
            // TODO: optimize: prune identical SA (e.g. two of the same card in hand)
            sa = findSaInSimGame(origSa);
            if (sa == null) {
                System.err.println("Simulation: SA not found! " + origSa + " / " + origSa.getClass());
                return new Score(Integer.MIN_VALUE);
            }

            debugPrint("Found SA " + sa + " on host card " + sa.getHostCard() + " with owner:"+ sa.getHostCard().getOwner());
            sa.setActivatingPlayer(aiPlayer);

            simGame.copyLastState();
            boolean success = ComputerUtil.handlePlayingSpellAbility(aiPlayer, sa, playingSa -> {
                if (interceptor != null) {
                    interceptor.announceX(playingSa);
                    interceptor.chooseTargets(playingSa, GameSimulator.this);
                } else {
                    SpellAbilityChoiceCopier.copyTargets(origSa, playingSa, copier::find);
                }
                if (debugPrint && !playingSa.getAllTargetChoices().isEmpty()) {
                    debugPrint("Targets: ");
                    for (TargetChoices target : playingSa.getAllTargetChoices()) {
                        System.out.print(target);
                    }
                    System.out.println();
                }
            });
            if (!success) {
                return new Score(Integer.MIN_VALUE);
            }
        }

        if (resolve) {
            // TODO: Support multiple opponents.
            Player opponent = aiPlayer.getWeakestOpponent();
            resolveStack(simGame, opponent);
        }

        // TODO: If this is during combat, before blockers are declared,
        // we should simulate how combat will resolve and evaluate that
        // state instead!
        List<String> simLines = null;
        if (debugPrint) {
            debugPrint("SimGame:");
            simLines = new ArrayList<>();
            debugLines = simLines;
            debugPrint = false;
        }
        Score score = eval.getScoreForGameState(simGame, aiPlayer);
        if (simLines != null) {
            debugLines = null;
            debugPrint = true;
            printDiff(origLines, simLines);
        }
        controller.possiblyCacheResult(score, origSa);
        if (controller.shouldRecurse() && !simGame.isGameOver()) {
            controller.push(sa, score, this);
            SpellAbilityPicker sim = new SpellAbilityPicker(aiPlayer);
            SpellAbility nextSa = sim.chooseSpellAbilityToPlay(controller);
            if (nextSa != null) {
                score = sim.getScoreForChosenAbility();
            }
            controller.pop(score, nextSa);
        }

        return score;
    }

    /**
     * Plays the given ability (an ability of the original game) in the simulated game and resolves the stack,
     * like {@link #simulateSpellAbility(SpellAbility)} does, but without scoring or recursing. The caller scores
     * the resulting {@link #getSimulatedGameState()} itself, possibly after more plays.
     *
     * @return false if the ability could not be found or played in the simulated game
     */
    public boolean applySpellAbility(SpellAbility origSa) {
        return applySpellAbility(origSa, true);
    }

    // A candidate can retain a target reference from an earlier probe. Resolve
    // only the exact still-present rules object (stable ID + game timestamp),
    // not a new incarnation of that card after a zone change.
    private Card currentRolloutTarget(final Card target) {
        final Game original = copier.getOriginalGame();
        if (original == null || target.getGame() != original) {
            return null;
        }
        final Card current = original.findById(target.getId());
        return current != null && current.equalsWithGameTimestamp(target)
                && current.getOwner() == target.getOwner() ? current : null;
    }

    private boolean hasCurrentRolloutTargets(final SpellAbility ability) {
        for (SpellAbility part = ability; part != null; part = part.getSubAbility()) {
            if (!part.usesTargeting()) {
                continue;
            }
            for (forge.game.GameObject target : part.getTargets()) {
                if (target instanceof Card) {
                    final Card current = currentRolloutTarget((Card) target);
                    // A card can remain findable by ID while it is phased out
                    // or awaiting entry into a zone. Neither is a legal target.
                    // Revalidate the actual zone and card-specific restrictions,
                    // without re-adding the already selected target (which can
                    // wrongly fail unique-target and aggregate constraints).
                    if (current == null || current.getZone() == null
                            || !part.getTargetRestrictions().getZone().contains(current.getZone().getZoneType())
                            || !current.canBeTargetedBy(part)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private forge.game.GameObject mapRolloutTarget(final forge.game.GameObject target) {
        if (target instanceof Card) {
            final Card current = currentRolloutTarget((Card) target);
            if (current == null) {
                throw new IllegalStateException("Rollout target changed after preflight: " + target);
            }
            return copier.find(current);
        }
        return copier.find(target);
    }

    /**
     * @param resolveStack false to leave the play on the stack: used when responding to a spell, where only what the AI
     *                     put there should resolve before it gets priority again (see {@link #resolveOwnTop})
     */
    public boolean applySpellAbility(SpellAbility origSa, boolean resolveStack) {
        // All targeting groups must be complete before a rollout copies them.
        // The payment callback in ComputerUtil checks only the root count;
        // an empty required sub-ability would otherwise reach stack insertion.
        if (!origSa.getHostCard().getGame().getStack().hasLegalTargeting(origSa)) {
            return false;
        }
        if (!hasCurrentRolloutTargets(origSa)) {
            if (Boolean.getBoolean("flatmc.trace")) {
                System.err.println("[sim] rejected stale card target before payment: " + origSa);
            }
            return false;
        }
        if (origSa.isLandAbility()) {
            if (playLandInSimGame(origSa) == null) {
                return false;
            }
        } else {
            SpellAbility sa = findSaInSimGame(origSa);
            if (sa == null) {
                if (Boolean.getBoolean("flatmc.trace")) {
                    System.err.println("[sim] applySpellAbility: not found " + origSa);
                }
                return false;
            }
            sa.setActivatingPlayer(aiPlayer);

            simGame.copyLastState();
            boolean success = ComputerUtil.handlePlayingSpellAbility(aiPlayer, sa,
                    playingSa -> SpellAbilityChoiceCopier.copyTargets(origSa, playingSa, this::mapRolloutTarget));
            if (!success) {
                if (Boolean.getBoolean("flatmc.trace")) {
                    System.err.println("[sim] applySpellAbility: could not pay/play " + sa + " cost=" + sa.getPayCosts());
                }
                return false;
            }
        }
        if (resolveStack) {
            resolveStack(simGame, aiPlayer.getWeakestOpponent());
        }
        return true;
    }

    /**
     * Resolves the top of the stack for as long as it belongs to {@code owner}, then stops: the rest (what the
     * opponent put there earlier) stays for the owner to respond to or let resolve.
     */
    public static void resolveOwnTop(final Game game, final Player owner, final Player opponent) {
        AITimeoutTracker.check(); // a phase advance of a rollout comes through here: it must not outlive its decision
        PlayerControllerAi sim = new PlayerControllerAi(game, opponent, opponent.getLobbyPlayer());
        sim.getAi().setUseSimulation(AIOption.USE_FULL_SIMULATION);
        opponent.runWithController(() -> {
            final Set<Card> allAffectedCards = new HashSet<>();
            game.getAction().checkStateEffects(false, allAffectedCards);
            game.getStack().addAllTriggeredAbilitiesToStack();
            while (!game.getStack().isEmpty() && !game.isGameOver()
                    && owner.equals(game.getStack().peekAbility().getActivatingPlayer())) {
                AITimeoutTracker.check();
                game.getStack().resolveStack();
                game.getAction().checkStateEffects(false, allAffectedCards);
                game.getStack().addAllTriggeredAbilitiesToStack();
            }
        }, sim);
    }

    /** The copy of the AI player (given to the constructor) living in the simulated game. */
    public Player getSimulatedAiPlayer() {
        return aiPlayer;
    }

    public static void resolveStack(final Game game, final Player opponent) {
        AITimeoutTracker.check(); // a phase advance of a rollout comes through here: it must not outlive its decision
        // TODO: This needs to set an AI controller for all opponents, in case of multiplayer.
        PlayerControllerAi sim = new PlayerControllerAi(game, opponent, opponent.getLobbyPlayer());
        sim.getAi().setUseSimulation(AIOption.USE_FULL_SIMULATION);
        opponent.runWithController(() -> {
            final Set<Card> allAffectedCards = new HashSet<>();
            game.getAction().checkStateEffects(false, allAffectedCards);
            game.getStack().addAllTriggeredAbilitiesToStack();
            while (!game.getStack().isEmpty() && !game.isGameOver()) {
                AITimeoutTracker.check();
                debugPrint("Resolving:" + game.getStack().peekAbility());

                // Resolve the top effect on the stack.
                game.getStack().resolveStack();

                // Evaluate state based effects as a result of resolving stack.
                // Note: Needs to happen after resolve stack rather than at the
                // top of the loop to ensure state effects are evaluated after the
                // last resolved effect
                game.getAction().checkStateEffects(false, allAffectedCards);

                // Add any triggers additional triggers as a result of the above.
                // Must be below state effects, since legendary rule is evaluated
                // as part of state effects and trigger come afterward. (e.g. to
                // correctly handle two Dark Depths - one having no counters).
                game.getStack().addAllTriggeredAbilitiesToStack();

                // Continue until stack is empty.
            }
        }, sim);
    }

    public Game getSimulatedGameState() {
        return simGame;
    }

    public Score getScoreForOrigGame() {
        return origScore;
    }

    public GameCopier getGameCopier() {
        return copier;
    }

    /**
     * For search nodes: once the plays that need {@link #getGameCopier()} are applied, drops the link to the game this
     * one was copied from, so a long-lived node keeps one game alive instead of its whole chain of ancestors.
     */
    public void releaseCopier() {
        copier.release();
    }
}
