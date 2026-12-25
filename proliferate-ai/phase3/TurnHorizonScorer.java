package phase3;

/**
 * Experimental deterministic multi-turn scoring kernel for Proliferate AI.
 * This class has no Forge dependencies: it can be benchmarked independently.
 * Forge's live FlatMonteCarloPicker uses the sampled-rollout blend after a
 * legal candidate is played on a copy. The generic Position/Candidate scoring
 * API remains available for experiments; inputs are not rules decisions.
 */
public final class TurnHorizonScorer {
    private TurnHorizonScorer() {}

    public record Position(double life, double expectedIncomingDamage, double boardValue,
                           double cards, double mana, double winProgress) {}
    public record Candidate(String name, Position immediate, Position nextTurn,
                            double probabilityNextTurn) {}
    public record Evaluation(String action, double immediateScore, double horizonScore) {}

    /** Outcomes reached in one sampled Forge copy, not predictions of certain future results. */
    public enum RolloutOutcome { CONTINUES, WON, LOST, DRAW }

    /**
     * Blend Forge's existing board evaluations from a successfully simulated
     * legal candidate. A sampled next-turn loss must carry real survival cost,
     * not merely a small deduction from an otherwise attractive board score.
     * An actual immediate terminal result is handled by Forge before this seam;
     * sampled future terminals are strictly inside its terminal sentinels.
     */
    public static long blendSimulatedRollout(final long immediateValue, final long nextValue,
                                             final int nextWeightPercent, final long lossSentinel,
                                             final long winSentinel, final RolloutOutcome outcome) {
        final long safeBound = Long.MAX_VALUE / 200;
        if (outcome == null || nextWeightPercent < 0 || nextWeightPercent > 100
                || lossSentinel >= -1 || winSentinel <= 1
                || lossSentinel < -safeBound || winSentinel > safeBound
                || immediateValue <= lossSentinel || immediateValue >= winSentinel
                || (outcome == RolloutOutcome.CONTINUES
                    && (nextValue <= lossSentinel || nextValue >= winSentinel))) {
            throw new IllegalArgumentException("Invalid sampled rollout");
        }
        final long future = switch (outcome) {
            case WON -> winSentinel - 1;
            case LOST -> lossSentinel + 1;
            case DRAW -> 0;
            case CONTINUES -> nextValue;
        };
        return immediateValue + (future - immediateValue) * nextWeightPercent / 100;
    }

    public static double score(final Position p) {
        if (p == null) throw new IllegalArgumentException("Position required");
        if (!Double.isFinite(p.life()) || !Double.isFinite(p.expectedIncomingDamage())
                || !Double.isFinite(p.boardValue()) || !Double.isFinite(p.cards())
                || !Double.isFinite(p.mana()) || !Double.isFinite(p.winProgress())) {
            throw new IllegalArgumentException("Non-finite position estimate");
        }
        // Survival dominates greed: a line that expects lethal damage is strongly penalized.
        final double margin = p.life() - Math.max(0, p.expectedIncomingDamage());
        if (!Double.isFinite(margin)) {
            throw new IllegalArgumentException("Survival margin overflow");
        }
        final double survival = margin <= 0 ? -10000 - 100 * Math.abs(margin)
                : 12 * Math.min(margin, 10) + 2 * Math.min(Math.max(0, margin - 10), 20);
        final double total = survival + 3 * p.boardValue() + 2.5 * p.cards()
                + 1.8 * p.mana() + 8 * p.winProgress();
        if (!Double.isFinite(total)) {
            throw new IllegalArgumentException("Position score overflow");
        }
        return total;
    }

    public static Evaluation evaluate(final Candidate c) {
        if (c == null || c.immediate() == null || c.nextTurn() == null
                || c.name() == null || c.name().isBlank() || !Double.isFinite(c.probabilityNextTurn())
                || c.probabilityNextTurn() < 0 || c.probabilityNextTurn() > 1) {
            throw new IllegalArgumentException("Invalid candidate");
        }
        // Reject invalid future estimates even when their probability is zero.
        // A malformed candidate must not silently enter the action ranking.
        final double now = score(c.immediate());
        // A likely future position contributes, but never erases a current lethal threat.
        final double later = score(c.nextTurn());
        final double horizon = now + 0.55 * c.probabilityNextTurn() * later;
        if (!Double.isFinite(horizon)) {
            throw new IllegalArgumentException("Horizon score overflow");
        }
        return new Evaluation(c.name(), now, horizon);
    }

    /**
     * Rank only actions the calling rules engine has already confirmed legal.
     * This kernel does not determine Magic legality: callers must pass the
     * current legal candidate set, not hypothetical or forbidden actions.
     */
    public static Evaluation chooseLegal(final java.util.List<Candidate> candidates,
                                         final java.util.Set<String> legalActionNames) {
        if (candidates == null || legalActionNames == null || legalActionNames.isEmpty()) {
            throw new IllegalArgumentException("Legal action candidates required");
        }
        final java.util.List<Candidate> legal = new java.util.ArrayList<>();
        for (final Candidate candidate : candidates) {
            if (candidate == null || candidate.name() == null || candidate.name().isBlank()) {
                throw new IllegalArgumentException("Invalid action candidate");
            }
            if (legalActionNames.contains(candidate.name())) {
                legal.add(candidate);
            }
        }
        if (legal.isEmpty()) {
            throw new IllegalArgumentException("No eligible legal actions");
        }
        return choose(legal);
    }

    public static Evaluation choose(final java.util.List<Candidate> candidates) {
        if (candidates == null || candidates.isEmpty()) throw new IllegalArgumentException("No candidates");
        Evaluation best = null;
        double bestMargin = Double.NEGATIVE_INFINITY;
        for (final Candidate candidate : candidates) {
            final Evaluation e = evaluate(candidate);
            // Lexicographic survival ordering: any surviving line outranks
            // lethal lines. If every line is lethal, prefer the line that
            // comes closest to surviving rather than speculative future value.
            final double margin = candidate.immediate().life()
                    - Math.max(0, candidate.immediate().expectedIncomingDamage());
            if (!Double.isFinite(margin)) {
                throw new IllegalArgumentException("Candidate survival margin overflow");
            }
            final boolean survives = margin > 0;
            final boolean bestSurvives = bestMargin > 0;
            if (best == null || (survives && !bestSurvives)
                    || (!survives && !bestSurvives && margin > bestMargin)
                    || (survives == bestSurvives
                        && (survives || margin == bestMargin)
                        && (e.horizonScore() > best.horizonScore()
                            || (e.horizonScore() == best.horizonScore()
                                && e.action().compareTo(best.action()) < 0)))) {
                best = e;
                bestMargin = margin;
            }
        }
        return best;
    }
}
