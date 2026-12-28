package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.GameType;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * aiCommanderHome: an AI's exiled commander goes back to the command zone, unless it comes back to the battlefield by itself.
 * (oBambino on Discord, Dec 23, 2026: "Swords to Plowshares vs Valgavoth", the commander stayed in exile.) From the graveyard the same (fb-0253).
 */
final class AiCommanderHomeTests {
    private AiCommanderHomeTests() {}

    private static final String LANDS = "Plains;Plains;Plains;Plains;Swamp;Swamp;Swamp;Swamp;Plains;Plains";

    /** what, the AI's commander, the card you cast, your other permanents, the AI's other permanents, where the commander must be */
    private static final String[][] BOARDS = {
        { "Swords", "Valgavoth, Harrower of Souls", "Swords to Plowshares", "", "", "Command" },
        { "Swords, the big one", "Valgavoth, Terror Eater", "Swords to Plowshares", ";Ornithopter;Memnite;Grizzly Bears", "", "Command" },
        { "exiled for good by a creature in play", "Isamaru, Hound of Konda", "Ashen Rider", "", "", "Command" },
        { "died while your Valgavoth exiles the dead", "Isamaru, Hound of Konda", "Murder", ";Valgavoth, Terror Eater", "", "Command" },
        { "exiled until the Priest leaves", "Isamaru, Hound of Konda", "Banisher Priest", "", "", "Exile" },
        { "exiled until the Ring leaves", "Isamaru, Hound of Konda", "Oblivion Ring", "", "", "Exile" },
        { "back at the end step", "Isamaru, Hound of Konda", "Flickerwisp", "", "", "Battlefield" },
        // fb-0253: from the graveyard its own ability brings it back, the command zone would only cost the commander tax
        { "died with a +1/+1 counter, back at the end step", "Marchesa, the Black Rose", "Murder", "", "|Counters:P1P1=1", "Battlefield" },
        { "toughness 0, back at the end step", "Marchesa, the Black Rose", "Dismember", "", "|Counters:P1P1=1", "Battlefield" },
        { "died without a counter", "Marchesa, the Black Rose", "Murder", "", "", "Command" },
        { "another permanent of the AI's gives it back", "Isamaru, Hound of Konda", "Murder", "", ";Mikaeus, the Unhallowed", "Battlefield" },
        { "you would get it", "Isamaru, Hound of Konda", "Murder", ";Grave Betrayal", "", "Command" },
    };

    static void aiCommanderHome() throws Exception {
        List<String> bad = new ArrayList<>();
        for (boolean strong : new boolean[] { false, true }) for (String[] b : BOARDS) {
            String[] where = { "never looked" };
            boolean[] cast = { false };
            AiChoiceTests.Seat[] me = { null };
            Function<JsonObject, JsonObject> brain = d -> {
                Game g = me[0].game;
                if (strong && g != null) { g.AI_FLAT_MONTE_CARLO = true; g.AI_FLAT_MONTE_CARLO_MAX = true; }
                String kind = ScriptPolicy.str(d, "kind");
                if (cast[0] && g != null && g.getStack().isEmpty()) where[0] = zone(g, b[1]);   // the last look is at the start of the AI's turn
                if (BoardsQaTests.turn(d) > 1) return BoardsQaTests.concede();
                if (kind.equals("target") && BoardsQaTests.opt(d, b[1]) >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, b[1]));
                if (kind.equals("confirm") && BoardsQaTests.opt(d, "Yes") >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Yes"));
                if (kind.equals("select") && ScriptPolicy.str(d, "prompt").contains("to sacrifice"))   // the big one's ward: the three small creatures
                    return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Ornithopter"), BoardsQaTests.opt(d, "Memnite"), BoardsQaTests.opt(d, "Grizzly Bears"));
                if (!kind.equals("priority")) return null;
                if (!cast[0] && BoardsQaTests.opt(d, "Cast " + b[2]) >= 0) { cast[0] = true; return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Cast " + b[2])); }
                return null;
            };
            AiChoiceTests.Seat you = new AiChoiceTests.Seat(99, brain);
            me[0] = you;
            List<String> board = List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true", "p0life=40", "p1life=40",
                    "p0hand=" + b[2], "p1hand=", "p0battlefield=" + LANDS + b[3], "p1battlefield=" + b[1] + "|IsCommander" + b[4], "p0command=", "p1command=",
                    "p0library=" + BoardsQaTests.many("Wastes", 12), "p1library=" + BoardsQaTests.many("Wastes", 12));
            QueueChannel[] pair = QueueChannel.pair();
            LiveTests.runClient(pair[1], you);
            you.server = pair[0];
            LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("You", LiveTests.MUTANT_MENACE, pair[0]), new LiveGame.Seat("Opponent", LiveTests.FANTASTIC_FOUR, null)),
                    42, board, GameType.Commander, 0, 90);
            System.out.println("  " + (strong ? "Strong, " : "Standard, ") + b[0] + ": " + b[2] + " on " + b[1] + " -> " + where[0] + " (should be " + b[5] + ")");
            if (!where[0].equals(b[5])) { bad.add((strong ? "Strong, " : "Standard, ") + b[0] + ": " + where[0] + ", not " + b[5]); synchronized (you.log) { you.log.forEach(l -> System.out.println("     " + l)); } }
        }
        LiveTests.check(bad.isEmpty(), "the AI's commander goes home unless it comes back by itself: " + bad);
    }

    private static String zone(Game g, String name) {
        for (Player p : g.getPlayers()) if (p.getName().equals("Opponent"))
            for (ZoneType z : new ZoneType[] { ZoneType.Command, ZoneType.Exile, ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Hand, ZoneType.Library })
                for (Card c : p.getCardsIn(z)) if (c.isRealCommander() && c.getName().equals(name)) return z.name();
        return "nowhere";
    }
}
