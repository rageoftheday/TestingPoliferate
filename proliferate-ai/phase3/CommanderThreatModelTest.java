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
        System.out.println("Phase 3 commander model: 4 assertions passed");
    }
}
