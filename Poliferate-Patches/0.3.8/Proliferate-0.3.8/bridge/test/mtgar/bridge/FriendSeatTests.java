// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.game.player.Player;

/**
 * 0.3.6 play with friends: a friend is slow, or gone.
 *   slowFriend     one reminder by itself, more from the others, the host's offer; nothing happens by itself, however long it takes
 *   hostPassesFor  the host passes at 24 questions of every kind: the friend stays in the game, the game moves on, the friend plays on
 *   aiTakesSeat    away for too long: the AI plays that seat with everything it has, the friend comes back and plays on
 *   roomAgain      after a game everybody goes back to the room, takes another deck and plays again, same code
 *   aiDecks        the AI seats play the decks the host chose, also one a friend offers
 *   aiAnyMoment    the host lets the AI play and gives the seat back, at 25 questions of every kind
 */
public class FriendSeatTests {
    static void check(boolean ok, String what) { LiveTests.check(ok, what); }

    static JsonObject host(FriendsLinkTests.Party p, String route, String body) throws Exception {
        HttpCall c = (HttpCall) java.lang.reflect.Proxy.newProxyInstance(HttpCall.class.getClassLoader(), new Class<?>[] {HttpCall.class},
                (x, m, a) -> m.getName().equals("getRequestBody") ? new java.io.ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8)) : null);
        JsonObject o = p.on.api(c, "/api/online/" + route, "POST");
        return o == null ? OnlineTests.obj("{'ok':false,'error':'no such route'}") : o;
    }

    static boolean ok(JsonObject o) { return o.has("ok") && o.get("ok").getAsBoolean(); }

    static List<JsonObject> of(FriendsLinkTests.Friend f, String type) {
        List<JsonObject> l = new ArrayList<>();
        synchronized (f.got) { for (JsonObject m : f.got) if (type.equals(ScriptPolicy.str(m, "type"))) l.add(m); }
        return l;
    }

    static JsonObject last(FriendsLinkTests.Friend f, String type, Predicate<JsonObject> which) {
        List<JsonObject> l = of(f, type);
        for (int i = l.size() - 1; i >= 0; i--) if (which.test(l.get(i))) return l.get(i);
        return null;
    }

    static Player player(FriendsLinkTests.Party p, String name) {
        try {
            Object s = FriendsLinkTests.field(p.app, "game").get(p.app);
            StringBuilder why = new StringBuilder();
            for (Object r : (List<?>) FriendsLinkTests.field(s, "remotes").get(s)) {
                Decider d = r == null ? null : Decider.forChannel((Channel) r);
                if (d != null && d.player() != null && d.player().getName().equals(name)) return d.player();
                why.append(d == null ? "-" : d.player()).append(' ');
            }
            throw new AssertionError("no seat of " + name + ": " + why);
        } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
    }

    static int turn(Player p) { return p.getGame().getPhaseHandler().getTurn(); }

    /** Shorter times for the test: {after how long they read the name, between two reminders, the host's offer, the next one}. */
    static void times(long name, long nudge, long offer, long again) throws Exception {
        long[] v = {name, nudge, offer, again};
        String[] f = {"NAME_AFTER_MS", "NUDGE_MS", "OFFER_MS", "OFFER_AGAIN_MS"};
        for (int i = 0; i < v.length; i++) try {
            var x = WebSocketServer.class.getDeclaredField(f[i]);
            x.setAccessible(true);
            x.setLong(null, v[i]);
        } catch (NoSuchFieldException e) { /* an older build */ }
    }

    static void slowFriend() throws Exception {
        times(5000, 3000, 9000, 4000);
        try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var gus = p.join("Gus", false);
            var olga = p.join("Olga", false);
            p.hostPasses = gus.passes = olga.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 2 && olga.asked.get() >= 2 || gus.over, 120000, "everybody plays");
            gus.quiet = true;
            int n = gus.asked.get();
            OnlineTests.waitFor(() -> gus.asked.get() > n || gus.over, 90000, "a question is open for Gus");
            long t0 = System.currentTimeMillis();
            JsonObject open = gus.open;
            OnlineTests.waitFor(() -> !of(gus, "nudge").isEmpty(), 9000, "Gus is reminded by himself");
            System.out.println("  reminded after " + (System.currentTimeMillis() - t0) + " ms: " + of(gus, "nudge").get(0));
            check(of(gus, "nudge").get(0).has("auto") && of(gus, "nudge").get(0).size() == 2, "it says nothing but that: " + of(gus, "nudge").get(0));
            check(olga.waiting != null && "Gus".equals(ScriptPolicy.str(olga.waiting, "name")) && olga.waiting.has("nudge"), "Olga may remind him: " + olga.waiting);
            check(!olga.waiting.has("kind"), "but doesn't read what he is asked");
            check(of(olga, "nudge").isEmpty(), "Olga isn't reminded of anything");
            for (int i = 0; i < 4; i++) olga.ws.send("{\"type\":\"nudge\"}");
            OnlineTests.waitFor(() -> last(gus, "nudge", m -> "Olga".equals(ScriptPolicy.str(m, "by"))) != null, 3000, "her reminder arrives");
            Thread.sleep(500);
            check(of(gus, "nudge").size() == 2, "four at once are one: " + of(gus, "nudge"));
            Thread.sleep(3000);
            olga.ws.send("{\"type\":\"nudge\"}");
            OnlineTests.waitFor(() -> of(gus, "nudge").size() == 3, 3000, "and later another one");
            Thread.sleep(12000);   // far over every time there is
            check(gus.open == open && gus.ws.closeCode < 0 && !player(p, "Gus").hasLost() && of(gus, "seatAi").isEmpty(), "nothing happens by itself: same question, same seat");
            check(p.hostSaw("\"offer\":9"), "the host's table knows from when on it may offer more");
            // the host passes once
            check(ok(host(p, "pass", "{\"seat\":2}")), "the host passes for him");
            OnlineTests.waitFor(() -> !of(gus, "passedFor").isEmpty(), 5000, "Gus reads it");
            gus.quiet = false;
            int at = gus.asked.get();
            OnlineTests.waitFor(() -> gus.asked.get() > at + 2 || gus.over, 90000, "Gus is asked again and plays on");
            check(!player(p, "Gus").hasLost() || gus.over, "he is in the game");
        } finally { times(30_000, 20_000, 120_000, 30_000); }
    }

    /** A game with Gus (who answers at random), one other friend; what: at each of n of his questions, after which he must be in the game and be asked again. */
    private interface At { void question(FriendsLinkTests.Party p, FriendsLinkTests.Friend gus, int i) throws Exception; }

    private static void everyKind(int n, String how, At what) throws Exception {
        Map<String, Integer> kinds = new TreeMap<>();
        int done = 0, turns = 0;
        for (int games = 0; done < n && games < 6; games++) try (var p = new FriendsLinkTests.Party(1, 1, false)) {
            var gus = p.join("Gus", false);
            p.hostPasses = true;
            java.util.Random rnd = new java.util.Random(games);
            gus.stopAt = m -> { String k = ScriptPolicy.str(m, "kind"); return kinds.getOrDefault(k, 0) < 3 && rnd.nextInt(k.equals("priority") ? 6 : 2) == 0; };
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() > 0, 60000, "the game has begun");
            while (done < n) {
                OnlineTests.waitFor(() -> gus.quiet || gus.over || player(p, "Gus").hasLost(), 240000, () -> how + ": Gus is asked something (turn " + turn(player(p, "Gus")) + ", kinds " + kinds + ")");
                if (!gus.quiet) break;   // (he lost, or won)
                kinds.merge(ScriptPolicy.str(gus.open, "kind"), 1, Integer::sum);
                int before = gus.asked.get();
                gus.quiet = false;   // (the next question may come at once)
                what.question(p, gus, done);
                done++;
                OnlineTests.waitFor(() -> gus.asked.get() > before || gus.over || player(p, "Gus").hasLost(), 240000, () -> how + ": the game goes on after " + gus.open);
                Player g = player(p, "Gus");
                check(!g.conceded(), "nobody conceded for him");
                turns = Math.max(turns, turn(g));
            }
        }
        System.out.println("  " + how + " at " + done + " questions: " + kinds + ", up to turn " + turns);
        check(done >= n * 2 / 3, how + ": enough questions: " + done);
    }

    static void hostPassesFor() throws Exception {
        everyKind(24, "passed for him", (p, gus, i) -> {
            JsonObject r = host(p, "pass", "{\"seat\":2}");
            check(ok(r), "the host passes: " + r);
        });
    }

    static void aiAnyMoment() throws Exception {
        everyKind(25, "the AI took over", (p, gus, i) -> {
            JsonObject r = host(p, "ai", "{\"seat\":2,\"on\":true}");
            check(ok(r), "the AI plays: " + r);
            Player g = player(p, "Gus");
            OnlineTests.waitFor(() -> g.getController().isAI() || g.hasLost() || gus.over, 120000, () -> "the AI has the seat (it was " + gus.open.get("kind") + ")");
            int t = turn(g), asked = gus.asked.get();
            OnlineTests.waitFor(() -> turn(g) >= t + i % 4 || g.hasLost() || gus.over, 180000, "the AI plays on");
            check(gus.asked.get() == asked, "Gus isn't asked anything meanwhile");
            check(last(gus, "seatAi", m -> m.get("ai").getAsBoolean()) != null, "his page knows it");
            gus.ws.send("{\"type\":\"takeBack\"}");
            Thread.sleep(1100);   // (one a second)
        });
    }

    /** 0.3.6 (FriendsSoak): the host's PC doesn't get the friend's line to the game: the line closes, no "error" (a reloaded page would drop its ticket). */
    static void gameUnreachableKeepsTicket() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var gus = p.join("Gus", false);
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 1, 60000, "Gus plays");
            var port = AppServer.class.getDeclaredField("wsPort");
            port.setAccessible(true);
            int real = port.getInt(p.app);
            gus.ws.abort();
            port.setInt(p.app, OnlineTests.freePort());
            gus.error = null;
            gus.sit();
            check(gus.ws.waitClosed(30000) && gus.ws.closeCode == 1011, "the line is closed: " + gus.ws.closeCode);
            check(gus.error == null, "and no error comes first: " + gus.error);
            port.setInt(p.app, real);
            gus.rejoined = false;
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined, 20000, () -> "the same ticket is still good: " + gus.error);
        }
    }

    /** 0.3.6 (FriendsSoak): "Opal Palace (277)'s Effect" had the engine's own number of the card in its name. */
    static void effectNamesPlain() {
        check("Opal Palace's Effect".equals(ViewJson.plain("Opal Palace (277)'s Effect")), "no number: " + ViewJson.plain("Opal Palace (277)'s Effect"));
        check("Ride the Avalanche's Effect (Ann's) targets your Insect Token".equals(ViewJson.plain("Ride the Avalanche (144)'s Effect (Ann's) targets your Insect Token")), "nor in a line of text");
        for (String n : List.of("Opal Palace", "B.F.M. (Big Furry Monster)", "Erase (Not the Urza's Legacy One)")) check(n.equals(ViewJson.plain(n)), n + " stays");
        check("Single Combat".equals(CastWhy.stopper("Single Combat (38)'s Effect")) && "Rule of Law".equals(CastWhy.stopper("Rule of Law")), "what stops a spell is called by its card: " + CastWhy.stopper("Single Combat (38)'s Effect"));
    }

    /** 0.3.6 (FriendsSoak): whenever somebody has to decide, the others' last board has the same stack, turn and step. */
    static void othersSeeTheStack() throws Exception {
        String[] who = {"Ann", "Ben", "Cora"};
        int[] looked = {0};
        List<String> old = new java.util.ArrayList<>();
        for (int seed = 7; seed < 11; seed++) {
        LeakTests.Truth t = new LeakTests.Truth();
        java.util.Map<String, JsonObject> last = new java.util.HashMap<>();
        List<LiveGame.Seat> seats = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            LeakTests.Wire w = new LeakTests.Wire(who[i], t, new LeakTests.Wild(seed * 10 + i));
            w.look = m -> {
                // (somebody thinks for a moment: the next event goes out at once, not with those after it)
                if ("priority".equals(ScriptPolicy.str(m, "kind"))) try { Thread.sleep(90); } catch (InterruptedException e) { return; }
                if (m.has("state")) last.put(w.name, m.getAsJsonObject("state"));
                if (!"priority".equals(ScriptPolicy.str(m, "kind")) || last.size() < 3) return;
                String mine = shows(last.get(w.name));
                for (var o : last.entrySet()) { looked[0]++; if (!mine.equals(shows(o.getValue()))) old.add(w.name + " is asked at " + mine + ", " + o.getKey() + " sees " + shows(o.getValue())); }
            };
            seats.add(new LiveGame.Seat(who[i], "leak" + i, w, LeakTests.deck(i, null)));
        }
        LiveGame.play(LiveTests.decksDir(), seats, seed, null, forge.game.GameType.Constructed, 20, 60);
        }
        System.out.println("  " + looked[0] + " boards looked at, " + old.size() + " old ones");
        check(looked[0] > 300, "BOARD NOT REACHED: enough questions (" + looked[0] + ")");
        check(old.isEmpty(), old.size() + " of " + looked[0] + " boards were old while somebody was asked, first: " + (old.isEmpty() ? "" : old.get(0)));
    }

    /** 0.3.6 (FriendsSoak seed 63004): Ann kept seeing Tarmogoyf as 0/1 while Hana saw 6/7: sizes must be the same for everybody, too. */
    static void othersSeeSizes() throws Exception {
        String[] who = {"Ann", "Ben", "Cora"};
        int[] looked = {0}, goyfs = {0};
        List<String> old = new java.util.ArrayList<>();
        String list = "4 Tarmogoyf\n4 Pyrogoyf\n4 Barrowgoyf\n4 Thought Scour\n4 Lightning Bolt\n4 Gitaxian Probe\n4 Mishra's Bauble\n4 Fatal Push\n4 Seal of Fire\n4 Disa the Restless\n14 Mana Confluence\n6 City of Brass\n";
        for (int seed = 21; seed < 25; seed++) {
            LeakTests.Truth t = new LeakTests.Truth();
            java.util.Map<String, JsonObject> last = new java.util.HashMap<>();
            List<LiveGame.Seat> seats = new java.util.ArrayList<>();
            for (int i = 0; i < 3; i++) {
                LeakTests.Wire w = new LeakTests.Wire(who[i], t, new LeakTests.Wild(seed * 10 + i));
                w.look = m -> {
                    if ("priority".equals(ScriptPolicy.str(m, "kind"))) try { Thread.sleep(90); } catch (InterruptedException e) { return; }
                    if (m.has("state")) last.put(w.name, m.getAsJsonObject("state"));
                    if (!"priority".equals(ScriptPolicy.str(m, "kind")) || last.size() < 3) return;
                    String mine = sizes(last.get(w.name));
                    if (mine.contains("goyf")) goyfs[0]++;
                    for (var o : last.entrySet()) { looked[0]++; if (!mine.equals(sizes(o.getValue()))) old.add(w.name + " sees " + mine + ", " + o.getKey() + " sees " + sizes(o.getValue())); }
                };
                DeckImport.Result r = DeckImport.parse("sizes " + i, list, false);
                seats.add(new LiveGame.Seat(who[i], "sizes" + i, w, r.deck() != null ? r.deck() : r.parsed()));
            }
            LiveGame.play(LiveTests.decksDir(), seats, seed, null, forge.game.GameType.Constructed, 20, 60);
        }
        System.out.println("  " + looked[0] + " boards looked at, " + goyfs[0] + " questions with a goyf on the table, " + old.size() + " with other sizes");
        check(looked[0] > 300 && goyfs[0] > 50, "BOARD NOT REACHED: enough questions (" + looked[0] + ", " + goyfs[0] + " with a goyf)");
        check(old.isEmpty(), old.size() + " of " + looked[0] + " boards showed other sizes, first: " + (old.isEmpty() ? "" : old.get(0)));
    }

    private static String sizes(JsonObject s) {
        List<String> l = new java.util.ArrayList<>();
        for (var p : s.getAsJsonArray("players")) for (var c : p.getAsJsonObject().getAsJsonArray("battlefield")) if (c.getAsJsonObject().has("power"))
            l.add(ScriptPolicy.str(c.getAsJsonObject(), "name") + " " + c.getAsJsonObject().get("power") + "/" + c.getAsJsonObject().get("toughness"));
        java.util.Collections.sort(l);
        return l.toString();
    }

    private static String shows(JsonObject s) { return "turn " + s.get("turn") + " " + s.get("phase") + ", stack " + s.getAsJsonArray("stack").size(); }

    /** The AI seats play the decks the host chose: a precon, one of the host's own, one a friend offers. Without a commander or gone: said, or a random precon. */
    static void aiDecks() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 2, false)) {
            StringBuilder list = new StringBuilder("Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain\n");
            java.nio.file.Files.writeString(p.tmp.resolve("my-decks").resolve("Goblins at home.txt"), list.toString());
            java.nio.file.Files.writeString(p.tmp.resolve("my-decks").resolve("Sixty.txt"), "Deck\n60 Mountain\n");
            var gus = p.join("Gus", false);
            String head = "{'name':'Hana','format':'commander','deck':{'random':true},'lan':true,'online':false,'seats':[{'kind':'friend'},";
            JsonObject no = p.on.host(OnlineTests.obj(head + "{'kind':'ai','deck':{'file':'Sixty.txt'}},{'kind':'ai'}]}"));
            check(!ok(no) && !no.has("code") && ScriptPolicy.str(no, "error").length() > 10, "a deck without a commander: said at once, the room stays: " + no);
            check(p.on.hostView().getAsJsonArray("seats").size() == 4, "the room is as it was");
            gus.lobby.send(OnlineTests.obj("{'type':'deck','forAi':true,'name':'Olivia for the AI','text':'Commander\\n1 Olivia Voldaren\\n\\nDeck\\n50 Swamp\\n49 Mountain'}"));
            JsonObject yes = gus.lobby.nextOfType("deckOffered", 30000);
            check(yes != null && yes.toString().contains("Olivia for the AI"), "Gus offers a deck: " + yes);
            JsonObject seat = p.on.hostView().getAsJsonArray("seats").get(1).getAsJsonObject();
            check("Olivia for the AI".equals(ScriptPolicy.str(seat, "offers")) && seat.get("ready").getAsBoolean() && !"Olivia for the AI".equals(ScriptPolicy.str(seat, "deck")), "his own deck and ready stay: " + seat);
            JsonObject v = p.on.host(OnlineTests.obj(head + "{'kind':'ai','deck':{'file':'Goblins at home.txt'}},{'kind':'ai','deck':{'offered':'" + ScriptPolicy.str(seat, "id") + "'}}]}"));
            var seats = v.getAsJsonArray("seats");
            check(seats.get(2).toString().contains("Krenko") && seats.get(3).toString().contains("Olivia Voldaren"), "everybody reads what the AIs play: " + seats);
            p.hostPasses = gus.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() > 1, 60000, "the game runs");
            java.util.function.Function<String, String> plays = who -> {
                for (Player x : player(p, "Gus").getGame().getRegisteredPlayers()) if (x.getName().equals(who)) return x.getRegisteredPlayer().getDeck().getName() + " / " + x.getCommanders();
                return "no " + who;
            };
            String a = plays.apply(ScriptPolicy.str(seats.get(2).getAsJsonObject(), "name")), b = plays.apply(ScriptPolicy.str(seats.get(3).getAsJsonObject(), "name"));
            check(a.contains("Krenko") && b.contains("Olivia"), "and that is what they play: " + a + ", " + b);
        }
        try (var p = new FriendsLinkTests.Party(1, 1, false)) {
            JsonObject v = p.on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'lan':true,'online':false,'seats':[{'kind':'friend'},{'kind':'ai','deck':{'offered':'nobody'}}]}"));
            check(v.getAsJsonArray("seats").get(2).toString().contains("Random precon"), "an offer of somebody who left: a random precon: " + v.getAsJsonArray("seats"));
        }
    }

    static void roomAgain() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, true)) {
            var gus = p.join("Gus", true);
            var olga = p.join("Olga", false);
            p.hostPasses = gus.passes = olga.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() > 1, 60000, "the game runs");
            check(!ok(host(p, "again", "{}")), "not in the middle of a game");
            player(p, "Gus").setLife(0, null);
            player(p, "Olga").setLife(0, null);
            OnlineTests.waitFor(() -> gus.over && olga.over, 60000, "the game is over");
            JsonObject r = null;
            for (int i = 0; i < 50 && (r == null || !r.has("code")); i++) { Thread.sleep(100); r = host(p, "again", "{}"); }   // (the result is saved first)
            check(p.code.equals(ScriptPolicy.str(r, "code")) && !r.get("started").getAsBoolean(), "back in the room, the same code: " + r);
            for (var f : List.of(gus, olga)) {
                f.over = false;
                JsonObject l;
                do { l = f.lobby.nextOfType("lobby", 10000); check(l != null, f.name + " reads that the room is open again"); } while (l.get("started").getAsBoolean());
                f.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
                check(f.lobby.nextOfType("deckOk", 30000) != null, f.name + " takes another deck");
                f.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            }
            int before = gus.asked.get();
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() > before + 1 && olga.asked.get() > 1, 60000, "and they play again");
        }
    }

    /** "Let the AI play for me" on the leave button: a friend and the host, at once and without a time limit; the game goes on, and both get their seat back. */
    static void aiWhenILeave() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, true)) {
            var gus = p.join("Gus", true);
            var olga = p.join("Olga", true);
            p.hostPasses = olga.passes = gus.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 2 && turn(player(p, "Gus")) >= 4, 180000, "a few turns are played");
            check(gus.welcome.has("aiPlay"), "the page reads that this table knows it: " + gus.welcome.keySet());
            Player g = player(p, "Gus"), h = g.getGame().getPlayers().stream().filter(x -> !List.of("Gus", "Olga").contains(x.getName())).findFirst().orElseThrow();
            FriendsLinkTests.grace(p, 5);
            // a friend, in the middle of his own question
            gus.quiet = true;
            int n = gus.asked.get();
            OnlineTests.waitFor(() -> gus.asked.get() > n, 120000, "Gus has a question open");
            for (int i = 0; i < 10; i++) gus.ws.send("{\"type\":\"chat\",\"text\":\"bye " + i + "\"}");   // (much talk right before is no reason to drop it)
            gus.ws.send("{\"type\":\"aiPlay\"}");
            OnlineTests.waitFor(() -> last(gus, "seatAi", m -> m.get("ai").getAsBoolean()) != null, 5000, "he reads that the AI plays, and may go");
            check("left".equals(ScriptPolicy.str(last(gus, "seatAi", m -> true), "why")), "because he said so");
            gus.ws.abort();
            OnlineTests.waitFor(() -> last(olga, "seatAi", m -> m.get("ai").getAsBoolean()) != null, 5000, "Olga reads it");
            int t = turn(g);
            // the host too: now only Olga is a person, and the game goes on longer than anybody's time to come back
            p.table.send(OnlineTests.obj("{'type':'aiPlay'}"));
            OnlineTests.waitFor(() -> of(olga, "seatAi").size() >= 2, 5000, "the host's seat is the AI's");
            String token;
            synchronized (p.hana.received()) { token = p.hana.received().stream().filter(m -> "welcome".equals(ScriptPolicy.str(m, "type"))).map(m -> ScriptPolicy.str(m, "token")).findFirst().orElseThrow(); }
            p.table.close();
            long t0 = System.currentTimeMillis();
            OnlineTests.waitFor(() -> olga.over || turn(g) >= t + 6 && System.currentTimeMillis() - t0 > 8000, 240000, "the game goes on without both");
            System.out.println("  turn " + t + " to " + turn(g) + " in " + (System.currentTimeMillis() - t0) + " ms, life " + g.getLife() + " and " + h.getLife());
            check(!g.conceded() && !h.conceded(), "nobody conceded");
            if (olga.over || g.hasLost() || h.hasLost()) return;
            check(!(h.getController() instanceof BridgeController), "the AI has the host's seat");
            // both come back
            gus.quiet = false;
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined, 20000, () -> "Gus is at the table again: " + gus.error);
            check("left".equals(ScriptPolicy.str(gus.welcome.getAsJsonArray("seatAi").get(0).getAsJsonObject(), "why")), "his page reads why the AI plays: " + gus.welcome.get("seatAi"));
            int a = gus.asked.get();
            gus.ws.send("{\"type\":\"takeBack\"}");
            OnlineTests.waitFor(() -> gus.asked.get() > a || gus.over || g.hasLost(), 120000, "Gus is asked again");
            OnlineTests.Ws host = OnlineTests.Ws.open(p.tableUrl);
            host.send("{\"type\":\"join\",\"asks\":1,\"token\":\"" + token + "\"}");
            JsonObject w = host.nextOfType("welcome", 10000);
            check(w != null && w.has("seatAi"), "the host is back and reads that the AI plays: " + w);
            host.send("{\"type\":\"takeBack\"}");
            OnlineTests.waitFor(() -> olga.over || h.hasLost() || h.getController() instanceof BridgeController, 60000, "the host has the seat again");
        }
    }

    /** The host's page is gone ("I'll be right back", a crash): the same as for a friend. Three minutes, then the AI, and the host can come back. */
    static void hostAway() throws Exception {
        for (int friends : new int[] {1, 3}) for (String when : new String[] {"turn", "hand"}) hostAway(friends, when);
        hostAway(1, "paused");
    }

    private static void hostAway(int friends, String when) throws Exception {
        try (var p = new FriendsLinkTests.Party(friends, 0, false)) {
            for (String n : List.of("Gus", "Olga", "Pia").subList(0, friends)) p.join(n, false).passes = true;
            var gus = p.friends.get(0);
            boolean hand = when.equals("hand");
            java.util.function.Predicate<JsonObject> open = m -> ScriptPolicy.str(m, "kind").startsWith("mulligan") == hand;
            p.hostPasses = true;
            if (hand) p.hostStopAt = open;
            p.start();
            if (!hand) {
                OnlineTests.waitFor(() -> gus.asked.get() >= 2 && turn(player(p, "Gus")) >= 3, 120000, "a few turns are played");
                p.hostStopAt = open;
            }
            OnlineTests.waitFor(() -> p.hostOpen != null, 120000, "the host is asked");
            Player g = player(p, "Gus"), h = g.getGame().getPlayers().stream().filter(x -> !List.of("Gus", "Olga", "Pia").contains(x.getName())).findFirst().orElseThrow();
            FriendsLinkTests.grace(p, 5);
            if (when.equals("paused")) {
                p.table.send(OnlineTests.obj("{'type':'settings','smartStops':{'pause':true}}"));
                OnlineTests.waitFor(() -> p.hostSaw("\"type\":\"pause\""), 5000, "the host paused");
                p.hostStopAt = null;
                p.table.send(OnlineTests.obj("{'seq':" + p.hostOpen.get("seq") + ",'choose':[0]}"));   // (answered: the game stands still, no question is open)
                OnlineTests.waitFor(() -> gus.board != null && gus.board.toString().contains("\"pause\":{\"paused\":true"), 20000, "the game stands still for everybody");
            }
            String token;
            synchronized (p.hana.received()) { token = p.hana.received().stream().filter(m -> "welcome".equals(ScriptPolicy.str(m, "type"))).map(m -> ScriptPolicy.str(m, "token")).findFirst().orElseThrow(); }
            int t = turn(g);
            p.table.close();
            long t0 = System.currentTimeMillis();
            for (var f : p.friends) OnlineTests.waitFor(() -> last(f, "seatAi", m -> m.get("ai").getAsBoolean()) != null, 15000, () -> f.name + " reads that the AI plays for the host (" + when + "), conceded: " + h.conceded());
            long took = System.currentTimeMillis() - t0;
            check(took >= 4500, "not before the time is up: " + took + " ms");
            JsonObject ai = last(gus, "seatAi", m -> true);
            check("away".equals(ScriptPolicy.str(ai, "why")) && h.getName().equals(ScriptPolicy.str(ai, "name")), "who and why: " + ai);
            if (!when.equals("paused")) check(of(gus, "waitingFor").stream().anyMatch(m -> m.has("disconnected") && m.has("ai")), "before that he read that the AI comes when the time is up");
            OnlineTests.waitFor(() -> gus.over || turn(g) >= t + 4, 120000, () -> "the game goes on without the host (" + when + ", turn " + turn(g) + ")");
            check(!h.conceded() && !g.conceded(), "nobody conceded");
            System.out.println("  " + friends + " friend(s), " + when + ": the AI after " + took + " ms, turn " + t + " to " + turn(g));
            if (gus.over || h.hasLost()) { check(!when.equals("turn"), "too short a game to come back to"); return; }
            check(!(h.getController() instanceof BridgeController), "the AI has the host's seat");
            OnlineTests.Ws host = OnlineTests.Ws.open(p.tableUrl);
            host.send("{\"type\":\"join\",\"asks\":1,\"token\":\"" + token + "\"}");
            JsonObject w = host.nextOfType("welcome", 10000);
            check(w != null && w.has("seatAi") && "away".equals(ScriptPolicy.str(w.getAsJsonArray("seatAi").get(0).getAsJsonObject(), "why")), "the host is back and reads that the AI plays: " + w);
            host.send("{\"type\":\"takeBack\"}");
            OnlineTests.waitFor(() -> gus.over || h.hasLost() || h.getController() instanceof BridgeController, 60000, "the host has the seat again");
            if (!gus.over && !h.hasLost()) check(host.nextOfType("decision", 60000) != null || gus.over || h.hasLost(), "and is asked");
        }
    }

    static void aiTakesSeat() throws Exception {
        for (boolean online : new boolean[] {false, true}) try (var p = new FriendsLinkTests.Party(2, 0, online)) {
            var gus = p.join("Gus", online);
            var olga = p.join("Olga", online);
            p.hostPasses = olga.passes = gus.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.over || gus.asked.get() >= 2 && turn(player(p, "Gus")) >= 4, 180000, "a few turns are played");
            Player g = player(p, "Gus");
            FriendsLinkTests.grace(p, 5);
            // (while mana is counted the game lends the player an AI controller for a moment: look until it is the seat's own)
            OnlineTests.waitFor(() -> g.getController() instanceof BridgeController, 5000, "Gus plays himself");
            var mine = g.getController();
            int life = g.getLife(), cards = g.getCardsIn(forge.game.zone.ZoneType.Battlefield).size(), t = turn(g);
            gus.ws.abort();
            long t0 = System.currentTimeMillis();
            OnlineTests.waitFor(() -> last(olga, "seatAi", m -> m.get("ai").getAsBoolean()) != null, 15000, "Olga reads that the AI plays for Gus");
            System.out.println("  " + (online ? "online" : "at home") + ": gone on turn " + t + ", the AI has the seat after " + (System.currentTimeMillis() - t0) + " ms (5 s to come back): " + last(olga, "seatAi", m -> true));
            check(p.hostSaw("\"type\":\"seatAi\""), "so does the host");
            OnlineTests.waitFor(() -> turn(g) >= t + 5 || g.hasLost() || olga.over, 240000, "the game goes on without him");
            check(!g.conceded() && g.getController() != mine, "with his cards, played by the AI");
            int now = g.getCardsIn(forge.game.zone.ZoneType.Battlefield).size();
            System.out.println("  life " + life + " to " + g.getLife() + ", permanents " + cards + " to " + now + ", turn " + t + " to " + turn(g));
            // (random decks, and in five turns he has one or two of his own: a hand without a land is no fault, a land that stays in it is)
            long lands = g.getCardsIn(forge.game.zone.ZoneType.Hand).stream().filter(c -> c.isLand()).count();
            if (now <= cards) System.out.println("  nothing new on the table; lands in his hand: " + lands + " of " + g.getCardsIn(forge.game.zone.ZoneType.Hand).size());
            check(now > cards || lands == 0 || g.hasLost(), "the AI put something on the table");
            // back with his own ticket
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined || gus.over, 20000, () -> "Gus is at the table again: " + gus.error);
            check(gus.welcome.has("seatAi"), "his page reads that the AI plays: " + gus.welcome.keySet());
            int asked = gus.asked.get();
            Thread.sleep(3000);
            check(gus.asked.get() == asked, "it isn't his turn to answer before he wants the seat");
            gus.ws.send("{\"type\":\"takeBack\"}");
            long t1 = System.currentTimeMillis();
            OnlineTests.waitFor(() -> gus.asked.get() > asked || gus.over || g.hasLost(), 120000, "Gus is asked again");
            System.out.println("  asked again " + (System.currentTimeMillis() - t1) + " ms after he took the seat back, on turn " + turn(g));
            OnlineTests.waitFor(() -> gus.over || g.hasLost() || g.getController() == mine, 5000, "his own controller has the seat");
            OnlineTests.waitFor(() -> gus.asked.get() > asked + 3 || gus.over || g.hasLost(), 120000, "and plays on");
            check(last(olga, "seatAi", m -> !m.get("ai").getAsBoolean()) != null || olga.over, "Olga reads that he is back");
            // an older page doesn't know how to ask: it has the seat as soon as it is here
            if (gus.over || g.hasLost()) continue;
            gus.ws.abort();
            OnlineTests.waitFor(() -> of(olga, "seatAi").size() >= 3 || olga.over, 15000, "gone again");
            gus.oldPage = true;
            int before = gus.asked.get();
            gus.sit();
            OnlineTests.waitFor(() -> gus.asked.get() > before || gus.over || g.hasLost(), 120000, "an older page plays on at once");
        }
    }
}
