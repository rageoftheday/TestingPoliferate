package phase3;
import java.util.List;
import java.util.Map;
public final class CommanderThreatModelTest {
    public static void main(String[] args) {
        var two = new CommanderThreatModel.State(40, Map.of("a", 11, "b", 10),
                List.of(new CommanderThreatModel.Commander("a","opponent-1",0),
                        new CommanderThreatModel.Commander("b","opponent-2",0)));
        assert !CommanderThreatModel.mostDangerous(two).lethal()
                : "Damage from different commanders must never combine";
        var lethal = new CommanderThreatModel.State(40, Map.of("a", 18, "b", 10),
                List.of(new CommanderThreatModel.Commander("a","opponent-1",3),
                        new CommanderThreatModel.Commander("b","opponent-2",9)));
        assert CommanderThreatModel.mostDangerous(lethal).lethal()
                : "21 from one commander is lethal";
        assert CommanderThreatModel.mostDangerous(lethal).commanderId().equals("a")
                : "Select the individual commander crossing lethal threshold";
        try {
            CommanderThreatModel.mostDangerous(new CommanderThreatModel.State(40, Map.of("a",-1),
                    List.of(new CommanderThreatModel.Commander("a","opponent",0))));
            throw new AssertionError("Negative damage accepted");
        } catch (IllegalArgumentException expected) {}
        // Partners must retain independent commander-damage ledgers even
        // when controlled by the same player.
        var partners = new CommanderThreatModel.State(40, Map.of("partner-a", 12, "partner-b", 9),
                List.of(new CommanderThreatModel.Commander("partner-a","opponent-1",8),
                        new CommanderThreatModel.Commander("partner-b","opponent-1",9)));
        assert !CommanderThreatModel.mostDangerous(partners).lethal()
                : "Partner commanders must not pool combat damage";
        try {
            CommanderThreatModel.mostDangerous(new CommanderThreatModel.State(40, Map.of(),
                    List.of(new CommanderThreatModel.Commander("duplicate","opponent-1",3),
                            new CommanderThreatModel.Commander("duplicate","opponent-1",5))));
            throw new AssertionError("Duplicate commander source accepted");
        } catch (IllegalArgumentException expected) {}
        try {
            CommanderThreatModel.mostDangerous(new CommanderThreatModel.State(40, Map.of(),
                    List.of(new CommanderThreatModel.Commander("huge","opponent-1",Double.MAX_VALUE))));
            // A single finite maximum damage estimate is representable.
        } catch (IllegalArgumentException unexpected) {
            throw new AssertionError("Finite commander damage incorrectly rejected", unexpected);
        }
        System.out.println("Phase 3 commander model: 7 assertions passed");
    }
}
