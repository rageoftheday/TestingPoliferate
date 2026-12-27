package phase3;
import java.util.List;
import java.util.Map;
public final class MultiplayerThreatModelTest {
    public static void main(String[] args) {
        var combo = new MultiplayerThreatModel.Opponent("combo",0,0,0.95,5,6,0);
        var attacker = new MultiplayerThreatModel.Opponent("attacker",20,0,0,2,1,0);
        assert MultiplayerThreatModel.highestThreat(List.of(combo,attacker),20,0).id().equals("attacker")
                : "Immediate lethal must outrank speculative combo";
        var commander = new MultiplayerThreatModel.Opponent("commander",2,4,0,2,1,0);
        assert MultiplayerThreatModel.highestThreat(List.of(combo,commander),40,18).id().equals("commander")
                : "Lethal commander damage must outrank speculative combo";
        var harmless = new MultiplayerThreatModel.Opponent("harmless",1,0,0,0,0,0);
        assert MultiplayerThreatModel.highestThreat(List.of(combo,harmless),40,0).id().equals("combo")
                : "Imminent combo outranks minor attack";
        var rivalA = new MultiplayerThreatModel.Opponent("A",2,4,0,1,1,0);
        var rivalB = new MultiplayerThreatModel.Opponent("B",2,4,0.8,1,1,0);
        assert MultiplayerThreatModel.highestThreat(List.of(rivalA, rivalB), 40,
                Map.of("A",18.0,"B",0.0)).id().equals("A")
                : "Only the commander source with 18 prior damage is lethal";
        assert MultiplayerThreatModel.highestThreat(List.of(rivalA, rivalB), 40,
                Map.of("A",0.0,"B",18.0)).id().equals("B")
                : "Changing commander damage source must change the threat ranking";
        try {
            MultiplayerThreatModel.highestThreat(List.of(rivalA), 40,
                    Map.of("A",Double.NaN));
            throw new AssertionError("Invalid per-opponent damage accepted");
        } catch (IllegalArgumentException expected) { }
        var hugeMana = new MultiplayerThreatModel.Opponent("rich", 0, 0, 0, 1_000_000, 0, 0);
        assert MultiplayerThreatModel.highestThreat(List.of(hugeMana, attacker), 20, Map.of()).id().equals("attacker")
                : "No amount of nonlethal resource value may eclipse lethal";
        var resourceRich = new MultiplayerThreatModel.Opponent("resource-rich", 0, 0, 0, 1_000_000, 1_000_000, 0);
        assert MultiplayerThreatModel.highestThreat(List.of(combo, resourceRich), 40, Map.of()).id().equals("combo")
                : "Extreme resource estimates must not hide an imminent combo threat";
        var equalA = new MultiplayerThreatModel.Opponent("a", 20, 0, 0, 2, 1, 0);
        var equalB = new MultiplayerThreatModel.Opponent("b", 20, 0, 0, 2, 1, 0);
        assert MultiplayerThreatModel.highestThreat(List.of(equalB, equalA), 20, Map.of()).id().equals("a");
        assert MultiplayerThreatModel.highestThreat(List.of(equalA, equalB), 20, Map.of()).id().equals("a");
        try {
            MultiplayerThreatModel.highestThreat(List.of(equalA, equalA), 20, Map.of());
            throw new AssertionError("Duplicate opponent accepted");
        } catch (IllegalArgumentException expected) { }
        System.out.println("Phase 3 multiplayer threat model: individual and deterministic threat checks passed");
    }
}
