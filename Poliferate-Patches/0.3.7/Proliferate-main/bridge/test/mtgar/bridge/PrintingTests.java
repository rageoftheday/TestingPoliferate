// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.Bot;
import static mtgar.bridge.BoardsQaTests.concede;
import static mtgar.bridge.BoardsQaTests.is;
import static mtgar.bridge.BoardsQaTests.opt;
import static mtgar.bridge.BoardsQaTests.pick;
import static mtgar.bridge.BoardsQaTests.player;
import static mtgar.bridge.BoardsQaTests.stackEmpty;
import static mtgar.bridge.LiveTests.check;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * "Change printing" (Printings.java; the window's part is in web/printings.check.mjs). Registered in LiveTests.
 *   printingLists    pasted lists of Moxfield, Archidekt and ManaBox keep set and number; Scryfall's set codes; a number not listed
 *   printingLines    the choice written into a line leaves the rest of it alone; some copies only; .dck lines; undo
 *   printingFiles    a .dck and a precon opened as text keep their printings
 *   printingAll      "Use for all my decks" and its undo, over HTTP; a deck changed since is left alone
 *   printingGame     a real game: commander, hand, battlefield, graveyard and a token copy show the chosen printing
 */
final class PrintingTests {
    private PrintingTests() {}

    /** "SET number xN" of a card in a pasted list. */
    static String has(String list, String name) {
        DeckImport.Result r = DeckImport.parse("t", list, true);
        Map<String, Integer> m = new TreeMap<>();
        if (r.parsed() != null) for (Map.Entry<DeckSection, forge.deck.CardPool> s : r.parsed()) for (Map.Entry<PaperCard, Integer> e : s.getValue())
            if (e.getKey().getName().equals(name)) m.merge(e.getKey().getEdition() + " " + e.getKey().getCollectorNumber(), e.getValue(), Integer::sum);
        return m.toString();
    }

    static void eq(String what, Object got, Object want) { check(want.equals(got), what + ": got " + got + ", want " + want); }

    static void lists() {
        LiveGame.initForge();
        eq("Moxfield", has("1 Sol Ring (C21) 263", "Sol Ring"), "{C21 263=1}");
        eq("Moxfield, foil", has("1 Sol Ring (C21) 263 *F*", "Sol Ring"), "{C21 263=1}");
        eq("surge foil", has("1 Sol Ring (C21) 263 *SF*", "Sol Ring"), "{C21 263=1}");
        eq("surge foil is said as foil", Printings.finishOf("1 Sol Ring (C21) 263 *SF*") + "," + Printings.finishOf("1 Sol Ring (C21) 263 *E*") + "," + Printings.finishOf("1 Sol Ring (C21) 263 *CMDR*"), "foil,etched,");
        eq("Archidekt", has("1x Sol Ring (c21) 263 *F* [Ramp]", "Sol Ring"), "{C21 263=1}");
        eq("two printings of a basic", has("3 Forest (MH3) 319\n4 Forest (BLB) 278", "Forest"), "{BLB 278=4, MH3 319=3}");
        eq("Scryfall's code for a set Forge calls MPS_GRN", has("1 Garruk, Apex Predator (MED) WS5", "Garruk, Apex Predator"), "{MPS_WAR WS5=1}");
        // fb-0158: Secret Lair by number, as Moxfield and Archidekt write it
        eq("Secret Lair", has("1 Lightning Bolt (SLD) 83", "Lightning Bolt") + has("1x Lightning Bolt (sld) 675 *F*", "Lightning Bolt") + has("1 Command Tower [SLD] 710", "Command Tower"), "{SLD 83=1}{SLD 675=1}{SLD 710=1}");
        eq("Secret Lair with a star or a foil sign", has("1 Griselbrand (SLD) 160\u2605", "Griselbrand") + has("1 Propaganda (SLD) 381\u2607", "Propaganda"), "{SLD 160\u2605=1}{SLD 381\u2607=1}");
        eq("a number this version doesn't list", has("1 Sol Ring (SLD) 88889", "Sol Ring"), "{SLD 88889=1}");
        eq("that number is another card's: the set's own", has("1 Sol Ring (C21) 1", "Sol Ring"), "{C21 263=1}");
        var eds = forge.model.FModel.getMagicDb().getEditions();
        for (String n : new String[] {"Counterspell", "Mountain", "Lightning Bolt", "Sol Ring", "Llanowar Elves"}) {
            PaperCard pc = DeckImport.parse("t", "Deck\n1 " + n, true).parsed().getMain().get(0);
            var e = eds.get(pc.getEdition());
            check(!e.getDate().after(new java.util.Date()) && e.getType() != forge.card.CardEdition.Type.PROMO && e.getType() != forge.card.CardEdition.Type.COLLECTOR_EDITION
                    && e.getType() != forge.card.CardEdition.Type.FUNNY && e.getType() != forge.card.CardEdition.Type.ONLINE, "a plain name gets a normal printing that is out: " + n + " = " + pc.getEdition() + " " + e.getDate());
        }
        eq("a promo pack or prerelease copy: the card's own picture of that number", has("1 Tribute to Horobi (PNEO) 356p", "Tribute to Horobi") + has("1 Tribute to Horobi (PNEO) 356s", "Tribute to Horobi"), "{NEO 356=1}{NEO 356=1}");
        eq("an unknown set: the usual one", has("1 Sol Ring (QQQ) 5", "Sol Ring"), has("1 Sol Ring", "Sol Ring"));
        PaperCard far = Printings.resolve("Sol Ring", "SLD", "88889");
        eq("it goes out as it came in", Printings.suffix(far), " (SLD) 88889");
        check(far.getRules() == Printings.resolve("Sol Ring", "C21", "263").getRules(), "the rules are the card's own");
        JsonObject f = Printings.list("Forest"), d = Printings.list("Delver of Secrets");
        check(f.getAsJsonArray("prints").size() > 500, "all Forests: " + f.getAsJsonArray("prints").size());
        check(d.getAsJsonArray("prints").size() >= 5, "a card with two faces, asked by its front");
        for (JsonElement e : f.getAsJsonArray("prints")) {
            JsonObject p = e.getAsJsonObject();
            PaperCard pc = Printings.resolve("Forest", p.get("code").getAsString(), p.get("number").getAsString());
            check(pc != null && pc.getEdition().equals(p.get("set").getAsString()) && pc.getCollectorNumber().equals(p.get("number").getAsString()), "every one offered can be written: " + p);
        }
        check(Printings.list("No Such Card Xyz").has("error"), "no such card");
    }

    static void lines() {
        LiveGame.initForge();
        String[][] t = {
            {"1 Sol Ring", "Sol Ring", "1 Sol Ring (CMR) 472"},
            {"1 Sol Ring (C21) 263", "Sol Ring", "1 Sol Ring (CMR) 472"},
            {"1x Sol Ring (c21) 263 *F* [Ramp]", "Sol Ring", "1x Sol Ring (CMR) 472 *F* [Ramp]"},
            {"1 Sol Ring *CMDR*", "Sol Ring", "1 Sol Ring (CMR) 472 *CMDR*"},
            {"1 Sol Ring # mine", "Sol Ring", "1 Sol Ring (CMR) 472 # mine"},
            {"1 Sol Ring|C21|1", "Sol Ring", "1 Sol Ring|CMR|[472]"},
        };
        for (String[] x : t) eq(x[0], Printings.lineWith(x[0], x[1], "CMR", "472", null), x[2]);
        String[][] f = {{"1 Sol Ring", "1 Sol Ring (CMR) 472 *F*", "1 Sol Ring (CMR) 472"}, {"1 Sol Ring (C21) 263 *F* *CMDR*", "1 Sol Ring (CMR) 472 *F* *CMDR*", "1 Sol Ring (CMR) 472 *CMDR*"},
                {"1 Sol Ring (C21) 263 [Ramp]", "1 Sol Ring (CMR) 472 *F* [Ramp]", "1 Sol Ring (CMR) 472 [Ramp]"}, {"1 Sol Ring|C21|[263]", "1 Sol Ring+|CMR|[472]", "1 Sol Ring|CMR|[472]"}};
        eq("etched", Printings.lineWith("1 Sol Ring (C21) 263 *F*", "Sol Ring", "CMR", "472", "etched"), "1 Sol Ring (CMR) 472 *E*");
        for (String[] x : f) {
            eq(x[0] + ", foil", Printings.lineWith(x[0], "Sol Ring", "CMR", "472", "foil"), x[1]);
            eq(x[0] + ", foil twice", Printings.lineWith(x[1], "Sol Ring", "CMR", "472", "foil"), x[1]);
            eq(x[0] + ", not foil", Printings.lineWith(x[1], "Sol Ring", "CMR", "472", ""), x[2]);
            check(DeckImport.parse("list", x[1], true).lines().get(0).getAsJsonObject().has("finish") && !DeckImport.parse("list", x[2], true).lines().get(0).getAsJsonObject().has("finish"), "read back: " + x[1]);
        }
        JsonObject q = new JsonObject();
        q.addProperty("text", "Deck\r\n10 Forest\r\n1 Sol Ring\r\n");
        JsonArray l = new JsonArray(); l.add(2);
        q.add("lines", l); q.addProperty("code", "BLB"); q.addProperty("number", "278"); q.addProperty("copies", 3);
        eq("three of ten", Printings.set(q).get("text").getAsString(), "Deck\r\n7 Forest\r\n3 Forest (BLB) 278\r\n1 Sol Ring\r\n");
        q.addProperty("copies", 0);
        eq("all ten", Printings.set(q).get("text").getAsString(), "Deck\r\n10 Forest (BLB) 278\r\n1 Sol Ring\r\n");
        q.addProperty("code", "B) x\n1 Mox (");
        check(Printings.set(q).has("error"), "only a set code gets into a list");
    }

    static void files() throws Exception {
        LiveGame.initForge();
        Path dir = Files.createTempDirectory("printings");
        Path f = dir.resolve("a.dck");
        Files.writeString(f, "[metadata]\nName=a\n[Commander]\n1 Krenko, Mob Boss|DDT|[1]\n[Main]\n1 Sol Ring|C21|[263]\n98 Mountain|BLB|[277]\n");
        Deck d = DeckImport.read(f.toFile(), true).parsed();
        String text = DeckImport.toText(d, DeckImport.readText(f));
        eq("Sol Ring", has(text, "Sol Ring"), "{C21 263=1}");
        eq("Mountain", has(text, "Mountain"), "{BLB 277=98}");
    }

    private static JsonObject call(int port, String path, String body) throws Exception {
        var b = java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + path));
        if (body != null) b.POST(java.net.http.HttpRequest.BodyPublishers.ofString(body)).header("Content-Type", "application/json");
        return com.google.gson.JsonParser.parseString(java.net.http.HttpClient.newHttpClient().send(b.build(), java.net.http.HttpResponse.BodyHandlers.ofString()).body()).getAsJsonObject();
    }

    static void all() throws Exception {
        Path decks = Files.createTempDirectory("printings").resolve("my-decks");
        Files.createDirectories(decks);
        String a = "Commander\n1 Krenko, Mob Boss\n\nDeck\n1 Sol Ring (C21) 263 *F* [Ramp]\n98 Mountain\n", b = "Deck\n1 sol ring\n99 Island\n", c = "Deck\n100 Swamp\n", k = "[Main]\n1 Sol Ring|C21|[263]\n99 Plains\n";
        Files.writeString(decks.resolve("a.txt"), a); Files.writeString(decks.resolve("b.txt"), b); Files.writeString(decks.resolve("c.txt"), c); Files.writeString(decks.resolve("k.dck"), k);
        int port = OnlineTests.freePort();
        TesterServer.forHost(decks.toFile(), Files.createDirectories(decks.resolveSibling("results")).toFile(), LiveTests.bridge.resolve("web/tester.html").toFile(), OnlineTests.freePort(), null, null).start(port);
        {
            check(call(port, "/api/deck/printings?name=Sol%20Ring", null).getAsJsonArray("prints").size() > 100, "the list over HTTP");
            JsonObject r = call(port, "/api/deck/printings/all", "{\"name\":\"Sol Ring\",\"code\":\"CMR\",\"number\":\"472\"}");
            eq("the decks with it", r.getAsJsonArray("changed").toString(), "[\"a.txt\",\"b.txt\",\"k.dck\"]");
            eq("a.txt", Files.readString(decks.resolve("a.txt")), a.replace("(C21) 263", "(CMR) 472"));
            eq("b.txt", Files.readString(decks.resolve("b.txt")), b.replace("sol ring", "sol ring (CMR) 472"));
            eq("c.txt", Files.readString(decks.resolve("c.txt")), c);
            eq("k.dck", Files.readString(decks.resolve("k.dck")), k.replace("C21|[263]", "CMR|[472]"));
            Files.writeString(decks.resolve("b.txt"), "Deck\n1 Island\n");
            JsonObject u = call(port, "/api/deck/printings/undo", "{\"undo\":\"" + r.get("undo").getAsString() + "\"}");
            eq("undone", u.getAsJsonArray("restored").toString() + u.getAsJsonArray("kept"), "[\"a.txt\",\"k.dck\"][\"b.txt\"]");
            eq("a.txt again", Files.readString(decks.resolve("a.txt")), a);
            eq("b.txt keeps the newer list", Files.readString(decks.resolve("b.txt")), "Deck\n1 Island\n");
        }
    }

    static void game() throws Exception {
        LiveGame.initForge();
        Path dir = Files.createTempDirectory("printings");
        // Memnite with a number this version doesn't list; Mountains of two sets; the commander's printing
        Files.writeString(dir.resolve("you.txt"), "Commander\n1 Krenko, Mob Boss (FDN) 204\n\nDeck\n20 Mountain (BLB) 277\n20 Mountain (TRK) 315\n30 Memnite (SLD) 88888\n29 Molten Duplication (BIG) 44\n");
        Files.writeString(dir.resolve("rival.txt"), "Commander\n1 Zurgo Bellstriker\n\nDeck\n99 Mountain\n");
        Map<String, Set<String>> seen = new TreeMap<>();
        boolean[] token = { false };
        List<String> rounds = new ArrayList<>();
        Set<Integer> tried = new java.util.HashSet<>();   // the turns Krenko was cast in
        Bot you = new Bot(d -> {
            JsonObject p = player(d.getAsJsonObject("state"), "You"), st = d.getAsJsonObject("state");
            if (is(d, "priority") && (!st.has("round") || st.get("round").getAsInt() != (st.get("turn").getAsInt() + 1) / 2)) rounds.add(st.get("turn") + ": " + st.get("round"));   // fb-0339
            for (String zone : new String[] {"hand", "battlefield", "graveyard", "command"}) if (p != null && p.has(zone)) for (JsonElement e : p.getAsJsonArray(zone)) {
                JsonObject c = e.getAsJsonObject();
                boolean tok = c.has("token") && c.get("token").getAsBoolean();
                if (tok) token[0] = true;
                seen.computeIfAbsent(zone + (tok ? " token " : " ") + ScriptPolicy.str(c, "name"), x -> new TreeSet<>()).add(ScriptPolicy.str(c, "set") + " " + ScriptPolicy.str(c, "collectorNumber"));
            }
            if (seen.containsKey("battlefield token Memnite") && seen.containsKey("battlefield Krenko, Mob Boss") || BoardsQaTests.turn(d) > 14) return concede();
            if (is(d, "priority") && stackEmpty(d)) for (String s : new String[] {"Play Mountain", "Cast Krenko", "Cast Memnite", "Cast Molten"}) {
                if (s.equals("Cast Krenko") && (BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", "Mountain") < 4 || !tried.add(BoardsQaTests.turn(d)))) continue;
                if (opt(d, s) >= 0) return pick(d, opt(d, s));
            }
            if (is(d, "target") && opt(d, "Memnite") >= 0) return pick(d, opt(d, "Memnite"));
            return null;
        });
        // fb-0345, fb-0271: what the other player is shown of it (the stack uses the same picture, when somebody sees it there)
        Map<String, Set<String>> rivals = new TreeMap<>();
        Bot rival = new Bot(d -> null) {
            @Override public synchronized JsonObject onMessage(JsonObject m) {
                if (m.has("state")) {
                    JsonObject s = m.getAsJsonObject("state"), p = player(s, "You");
                    if (p != null) for (String zone : new String[] {"battlefield", "command"}) if (p.has(zone)) for (JsonElement e : p.getAsJsonArray(zone)) krenko(zone, e.getAsJsonObject());
                    if (s.has("stack")) for (JsonElement e : s.getAsJsonArray("stack")) if (e.getAsJsonObject().has("source")) krenko("stack", e.getAsJsonObject().getAsJsonObject("source"));
                }
                return super.onMessage(m);
            }
            void krenko(String zone, JsonObject c) {
                if ("Krenko, Mob Boss".equals(ScriptPolicy.str(c, "name"))) rivals.computeIfAbsent(zone, x -> new TreeSet<>()).add(ScriptPolicy.str(c, "set") + " " + ScriptPolicy.str(c, "collectorNumber"));
            }
        };
        QueueChannel[] pair = QueueChannel.pair(), other = QueueChannel.pair();
        LiveTests.runClient(pair[1], you);
        LiveTests.runClient(other[1], rival);
        LiveGame.play(dir.toString(), new ArrayList<>(List.of(new LiveGame.Seat("You", "you.txt", pair[0]), new LiveGame.Seat("Rival", "rival.txt", other[0]))), 7, null, forge.game.GameType.Commander, 0, 120);
        Thread.sleep(300);
        System.out.println("  " + seen);
        eq("the commander", String.valueOf(seen.get("command Krenko, Mob Boss")), "[FDN 204]");
        eq("on the battlefield", String.valueOf(seen.get("battlefield Krenko, Mob Boss")), "[FDN 204]");
        System.out.println("  the other player: " + rivals);
        for (String z : new String[] {"command", "battlefield"}) eq("the other player's view, " + z, String.valueOf(rivals.get(z)), "[FDN 204]");
        eq("two players: the round goes up every second turn", rounds.toString(), "[]");
        // picked in the Commander box, not marked in the list (fb-0271): the printing comes with it
        forge.deck.Deck picked = DeckImport.parse("picked", "1 Krenko, Mob Boss (FDN) 204\n99 Mountain\n", true, List.of("Krenko, Mob Boss")).deck();
        var led = picked.get(forge.deck.DeckSection.Commander).toFlatList().get(0);
        eq("picked in the box", led.getEdition() + " " + led.getCollectorNumber(), "FDN 204");
        for (String z : new String[] {"hand Memnite", "battlefield Memnite", "battlefield token Memnite"}) eq(z, String.valueOf(seen.get(z)), "[SLD 88888]");
        for (String z : new String[] {"hand Molten Duplication", "graveyard Molten Duplication"}) eq(z, String.valueOf(seen.get(z)), "[BIG 44]");
        Set<String> m = new TreeSet<>(seen.getOrDefault("hand Mountain", Set.of()));
        m.addAll(seen.getOrDefault("battlefield Mountain", Set.of()));
        check(!m.isEmpty() && Set.of("BLB 277", "TRK 315").containsAll(m), "Mountains of the two sets chosen: " + m);
    }
}
