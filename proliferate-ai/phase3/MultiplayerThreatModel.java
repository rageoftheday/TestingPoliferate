package phase3;

import java.util.List;
import java.util.Map;

/**
 * Pure-data multiplayer threat ranking. Estimates are supplied by Forge adapter;
 * this class never makes legality or targeting decisions.
 */
public final class MultiplayerThreatModel {
    private MultiplayerThreatModel() {}
    public record Opponent(String id, double incomingDamage, double commanderDamage,
                           double comboUrgency, double availableMana, double cardsInHand,
                           double vulnerability) {}
    public record Threat(String id, double score) {}

    /**
     * Legacy single-commander-damage context. Prefer the per-opponent overload
     * for multiplayer games; a pooled damage number can produce false lethals.
     */
    @Deprecated
    public static Threat highestThreat(final List<Opponent> opponents, final double ourLife,
                                       final double commanderDamageAlreadyTaken) {
        if (opponents == null || !Double.isFinite(commanderDamageAlreadyTaken)
                || commanderDamageAlreadyTaken < 0) {
            throw new IllegalArgumentException("Invalid threat context");
        }
        final java.util.Map<String, Double> perOpponent = new java.util.HashMap<>();
        for (Opponent opponent : opponents) {
            if (opponent == null || opponent.id() == null) {
                throw new IllegalArgumentException("Invalid opponent");
            }
            perOpponent.put(opponent.id(), commanderDamageAlreadyTaken);
        }
        return highestThreat(opponents, ourLife, perOpponent);
    }

    /**
     * Commander damage is tracked independently by opposing controller here.
     * For partners or multiple commanders under one controller, callers must
     * use CommanderThreatModel's per-commander-source accounting instead.
     */
    public static Threat highestThreat(final List<Opponent> opponents, final double ourLife,
                                       final Map<String, Double> commanderDamageByOpponent) {
        if (opponents == null || opponents.isEmpty() || !Double.isFinite(ourLife) || ourLife <= 0
                || commanderDamageByOpponent == null) {
            throw new IllegalArgumentException("Invalid threat context");
        }
        Threat highest = null;
        boolean highestLethal = false;
        final java.util.Set<String> ids = new java.util.HashSet<>();
        for (Opponent o : opponents) {
            if (o == null || o.id() == null || o.id().isBlank()
                    || !Double.isFinite(o.incomingDamage()) || !Double.isFinite(o.commanderDamage())
                    || !Double.isFinite(o.comboUrgency()) || !Double.isFinite(o.availableMana())
                    || !Double.isFinite(o.cardsInHand()) || !Double.isFinite(o.vulnerability())) {
                throw new IllegalArgumentException("Invalid opponent");
            }
            if (!ids.add(o.id())) {
                throw new IllegalArgumentException("Duplicate opponent identity: " + o.id());
            }
            final double already = commanderDamageByOpponent.getOrDefault(o.id(), 0.0);
            if (!Double.isFinite(already) || already < 0) {
                throw new IllegalArgumentException("Invalid commander damage for " + o.id());
            }
            final double damage = Math.max(0, o.incomingDamage());
            final double commander = Math.max(0, o.commanderDamage());
            final boolean lethal = damage >= ourLife || already + commander >= 21;
            final double score = (lethal ? 10000 : 0)
                    + 90 * Math.max(0, Math.min(1, o.comboUrgency()))
                    + 7 * damage / ourLife
                    + 5 * Math.min(1, (already + commander) / 21)
                    // Resource pressure is bounded: a very large mana pool or hand
                    // cannot drown out a near-certain publicly observed combo.
                    + 0.7 * Math.min(20, Math.max(0, o.availableMana()))
                    + 0.5 * Math.min(20, Math.max(0, o.cardsInHand()))
                    - 0.25 * Math.min(20, Math.max(0, o.vulnerability()));
            if (!Double.isFinite(score)) {
                throw new IllegalArgumentException("Non-finite threat score for " + o.id());
            }
            // Lethality is a priority category, not just an additive bonus.
            // A contrived huge nonlethal mana/hand score cannot eclipse it.
            if (highest == null || (lethal && !highestLethal)
                    || (lethal == highestLethal && (score > highest.score()
                        || (score == highest.score() && o.id().compareTo(highest.id()) < 0)))) {
                highest = new Threat(o.id(), score);
                highestLethal = lethal;
            }
        }
        return highest;
    }
}
