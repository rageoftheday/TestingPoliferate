// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.GameType;
import forge.game.mulligan.MulliganService;

/** fb-0242: Play setup's "Free first mulligan", for two players. Off = the rules (CR 103.5c): it costs a card with two, none with more. */
final class FreeMulliganTests {
    private FreeMulliganTests() {}

    private static final String[] NAMES = { "You", "Bob", "Cara", "Dan" };

    /** Every seat is a person who takes two mulligans and leaves at the first priority. Per seat: cards in hand at each question, and "free" if it says so. */
    private static List<String> play(int players, boolean on, Formats.Spec spec) throws Exception {
        List<List<String>> hands = new ArrayList<>();
        List<LiveGame.Seat> seats = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            List<String> mine = new ArrayList<>();
            hands.add(mine);
            String name = NAMES[i];
            BoardsQaTests.Bot bot = new BoardsQaTests.Bot(d -> {
                if (BoardsQaTests.is(d, "priority")) return BoardsQaTests.concede();
                if (!BoardsQaTests.is(d, "mulligan") || !d.has("state")) return null;
                mine.add(BoardsQaTests.player(d.getAsJsonObject("state"), name).getAsJsonArray("hand").size() + (d.has("freeFirst") ? " free" : ""));
                return BoardsQaTests.pick(d, BoardsQaTests.opt(d, mine.size() < 3 ? "Mulligan" : "Keep"));
            });
            QueueChannel[] pair = QueueChannel.pair();
            bot.server = pair[0];
            LiveTests.runClient(pair[1], bot);
            seats.add(new LiveGame.Seat(name, LiveTests.MUTANT_MENACE, pair[0]));
        }
        AiStyles.Setup setup = new AiStyles.Setup(Map.of(), 0, true, false, false, on);
        if (spec == null) LiveGame.play(LiveTests.decksDir(), seats, 42, null, GameType.Commander, 2, 60, Shortcuts.Options.OFF, setup);
        else LiveGame.play(LiveTests.decksDir(), seats, 42, null, spec.baseType(), 2, 60, Shortcuts.Options.OFF, setup, spec);
        List<String> out = new ArrayList<>();
        for (List<String> h : hands) out.add(String.join(", ", h));
        System.out.println("  " + players + " players" + (spec == null ? "" : ", " + spec.id()) + ", " + (on ? "on" : "off") + ": " + out);
        return out;
    }

    static void freeFirst() throws Exception {
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String paid = "7, 6, 5", free = "7 free, 7 free, 6 free";
        f.check(play(2, false, null).equals(List.of(paid, paid)), "two players, off: the first mulligan costs a card, as the rules say");
        f.check(play(2, true, null).equals(List.of(free, free)), "two players, on: the first is free for both, the second costs a card");
        f.check(play(4, false, null).equals(List.of(free, free, free, free)), "four players: free, as before");
        f.check(play(4, true, null).equals(List.of(free, free, free, free)), "four players with the switch: no second free one");
        f.check(play(2, false, new Formats.Spec("brawl", "", 0, "random", "random")).equals(List.of(free, free)), "two-player Brawl: free by the rules, and it says so");

        // the app's own start message, and the rematch
        Path decks = Files.createTempDirectory("free-mull").resolve("my-decks");
        Files.createDirectories(decks);
        Files.copy(LiveTests.bridge.resolve("../my-decks/example-mutant-menace.txt"), decks.resolve("example.txt"));
        try (AiChoiceTests.Table on = new AiChoiceTests.Table(decks.toFile(), 1, ",'freeMulligan':true"); AiChoiceTests.Table off = new AiChoiceTests.Table(decks.toFile(), 1, "")) {
            Game a = on.game(), b = off.game();
            f.check(MulliganService.isFirstMulliganFree(a), "started with it: free");
            f.check(!MulliganService.isFirstMulliganFree(b), "started without it, at the same time: not free");
            Game again = on.rematch();
            f.check(again != a && MulliganService.isFirstMulliganFree(again), "the rematch keeps it");
        }
        f.done();
    }
}
