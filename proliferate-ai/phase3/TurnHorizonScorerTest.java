package phase3;
import java.util.List;

/** Run with java -ea phase3.TurnHorizonScorerTest; standalone JDK 17. */
public final class TurnHorizonScorerTest {
    private static TurnHorizonScorer.Position p(double life, double incoming, double board, double cards, double mana, double win) {
        return new TurnHorizonScorer.Position(life,incoming,board,cards,mana,win);
    }
    public static void main(String[] args) {
        var greedy = new TurnHorizonScorer.Candidate("draw cards",p(5,7,8,10,5,4),p(5,7,9,11,5,5),1);
        var block = new TurnHorizonScorer.Candidate("block with Solemn",p(5,2,6,9,5,4),p(5,2,6,10,6,4),1);
        assert TurnHorizonScorer.choose(List.of(greedy,block)).action().equals("block with Solemn") : "Survival must win";
        var ramp = new TurnHorizonScorer.Candidate("ramp",p(20,1,3,3,5,1),p(20,1,7,4,8,3),1);
        var small = new TurnHorizonScorer.Candidate("small threat",p(20,1,5,3,5,1),p(20,1,5,3,5,1),1);
        assert TurnHorizonScorer.choose(List.of(small,ramp)).action().equals("ramp") : "Future payoff must count";
        // Large speculative future rewards must never justify dying immediately.
        var doomedJackpot = new TurnHorizonScorer.Candidate("doomed jackpot",
                p(5, 6, 0, 0, 0, 0), p(100, 0, 100000, 100000, 100000, 100000), 1);
        var survive = new TurnHorizonScorer.Candidate("survive",
                p(5, 4, 0, 0, 0, 0), p(5, 4, 0, 0, 0, 0), 1);
        assert TurnHorizonScorer.choose(List.of(doomedJackpot, survive)).action().equals("survive")
                : "Immediate survival must take priority over unlimited future payoff";
        assert TurnHorizonScorer.choose(List.of(survive, doomedJackpot)).action().equals("survive")
                : "Survival priority must not depend on candidate order";
        try {
            TurnHorizonScorer.evaluate(new TurnHorizonScorer.Candidate("invalid",p(1,0,0,0,0,0),p(1,0,0,0,0,0),1.5));
            throw new AssertionError("Invalid probability accepted");
        } catch (IllegalArgumentException expected) { }
        var almostSurvive = new TurnHorizonScorer.Candidate("least damage",
                p(5, 6, 0, 0, 0, 0), p(5, 6, 0, 0, 0, 0), 1);
        var overkillJackpot = new TurnHorizonScorer.Candidate("overkill jackpot",
                p(5, 20, 0, 0, 0, 0), p(100, 0, 10000, 10000, 10000, 10000), 1);
        assert TurnHorizonScorer.choose(List.of(overkillJackpot, almostSurvive)).action().equals("least damage")
                : "When all lines are lethal, minimize immediate lethal deficit";
        assert TurnHorizonScorer.choose(List.of(almostSurvive, overkillJackpot)).action().equals("least damage")
                : "Lethal-deficit priority must not depend on candidate order";
        try {
            TurnHorizonScorer.score(p(20, 0, Double.MAX_VALUE, 0, 0, 0));
            throw new AssertionError("Overflowed immediate score accepted");
        } catch (IllegalArgumentException expected) { }
        try {
            TurnHorizonScorer.evaluate(new TurnHorizonScorer.Candidate("overflowed horizon",
                    p(20, 0, Double.MAX_VALUE / 3.1, 0, 0, 0),
                    p(20, 0, Double.MAX_VALUE / 3.1, 0, 0, 0), 1));
            throw new AssertionError("Overflowed horizon score accepted");
        } catch (IllegalArgumentException expected) { }
        for (String invalidName : new String[]{null, "", "   "}) {
            try {
                TurnHorizonScorer.evaluate(new TurnHorizonScorer.Candidate(invalidName,
                        p(20, 0, 1, 1, 1, 0), p(20, 0, 1, 1, 1, 0), 1));
                throw new AssertionError("Unnamed action accepted");
            } catch (IllegalArgumentException expected) { }
        }
        try {
            TurnHorizonScorer.score(p(-Double.MAX_VALUE, Double.MAX_VALUE, 0, 0, 0, 0));
            throw new AssertionError("Overflowed survival margin accepted");
        } catch (IllegalArgumentException expected) { }
        try {
            TurnHorizonScorer.choose(List.of(new TurnHorizonScorer.Candidate(
                    "overflowed survival", p(-Double.MAX_VALUE, Double.MAX_VALUE, 0, 0, 0, 0),
                    p(20, 0, 0, 0, 0, 0), 1)));
            throw new AssertionError("Overflowed candidate survival margin accepted");
        } catch (IllegalArgumentException expected) { }
        var tieA = new TurnHorizonScorer.Candidate("alpha", p(20, 2, 3, 2, 3, 0),
                p(20, 2, 3, 2, 3, 0), 1);
        var tieZ = new TurnHorizonScorer.Candidate("zeta", p(20, 2, 3, 2, 3, 0),
                p(20, 2, 3, 2, 3, 0), 1);
        assert TurnHorizonScorer.choose(List.of(tieA, tieZ)).action().equals("alpha")
                : "Equal-scoring choices should use stable action-name ordering";
        assert TurnHorizonScorer.choose(List.of(tieZ, tieA)).action().equals("alpha")
                : "Tie-break must be independent of input order";
        var illegalJackpot = new TurnHorizonScorer.Candidate("illegal jackpot",
                p(100, 0, 100, 100, 100, 100), p(100, 0, 100, 100, 100, 100), 1);
        assert TurnHorizonScorer.chooseLegal(List.of(illegalJackpot, tieA),
                java.util.Set.of("alpha")).action().equals("alpha")
                : "An illegal high-scoring action must never be chosen";
        assert TurnHorizonScorer.chooseLegal(List.of(tieA, illegalJackpot),
                java.util.Set.of("alpha")).action().equals("alpha")
                : "Legal filtering must be independent of candidate order";
        try {
            TurnHorizonScorer.chooseLegal(List.of(illegalJackpot), java.util.Set.of("alpha"));
            throw new AssertionError("No legal candidates should fail closed");
        } catch (IllegalArgumentException expected) { }
        final long loss = -20_000, win = 20_000;
        var continues = TurnHorizonScorer.RolloutOutcome.CONTINUES;
        var lost = TurnHorizonScorer.RolloutOutcome.LOST;
        var won = TurnHorizonScorer.RolloutOutcome.WON;
        var draw = TurnHorizonScorer.RolloutOutcome.DRAW;
        assert TurnHorizonScorer.blendSimulatedRollout(100, 300, 50, loss, win, continues) == 200;
        assert TurnHorizonScorer.blendSimulatedRollout(100, 300, 0, loss, win, continues) == 100;
        assert TurnHorizonScorer.blendSimulatedRollout(100, 0, 100, loss, win, lost) == loss + 1;
        assert TurnHorizonScorer.blendSimulatedRollout(100, 0, 100, loss, win, won) == win - 1;
        assert TurnHorizonScorer.blendSimulatedRollout(100, 0, 50, loss, win, draw) == 50;
        assert TurnHorizonScorer.blendSimulatedRollout(5000, 0, 50, loss, win, lost)
                < TurnHorizonScorer.blendSimulatedRollout(100, 100, 50, loss, win, continues)
                : "A rich board that loses the sampled next turn must not outrank survival";
        try {
            TurnHorizonScorer.blendSimulatedRollout(100, 0, 101, loss, win, lost);
            throw new AssertionError("Invalid rollout weight accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Phase 3 horizon scorer: legal-action and sampled survival checks passed");
    }
}
