package phase3;
import java.util.List;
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
        System.out.println("Phase 3 multiplayer threat model: 3 assertions passed");
    }
}
