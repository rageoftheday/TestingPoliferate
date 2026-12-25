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
        try {
            TurnHorizonScorer.evaluate(new TurnHorizonScorer.Candidate("invalid",p(1,0,0,0,0,0),p(1,0,0,0,0,0),1.5));
            throw new AssertionError("Invalid probability accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Phase 3 horizon scorer: 3 assertions passed");
    }
}
