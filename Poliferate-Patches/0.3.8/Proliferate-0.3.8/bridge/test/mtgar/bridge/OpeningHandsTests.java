// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * Play with friends: everybody sees their opening hand and decides at the same time (OpeningHands).
 *   handsTogether  three people and an AI: everybody is asked at once, each goes on alone (none, one, three mulligans), who is done reads who isn't
 *   handsBoard     while the winner of the coin toss picks, the others see the table and read who picks
 *   handsLeave     conceding, a lost connection, the host passing and the AI taking the seat, while the others are still choosing
 *   handsDuel      two people: who has kept, or is still choosing, leaves: the game is over at once
 *   handsAnyOrder  many starts, everybody answers at random moments with up to five mulligans: hands and decks add up, nobody sees another's cards
 */
public class OpeningHandsTests {
    static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static boolean hand(JsonObject m) { return ScriptPolicy.str(m, "kind").startsWith("mulligan"); }
    private static String kind(JsonObject m) { return m == null ? "" : ScriptPolicy.str(m, "kind"); }

    /** The names of the cards in this player's own hand, as their page has them. */
    static List<String> cards(JsonObject m) {
        List<String> l = new ArrayList<>();
        JsonObject st = m.getAsJsonObject("state");
        for (var e : st.getAsJsonArray("players")) {
            JsonObject p = e.getAsJsonObject();
            if (!p.get("name").equals(st.get("you"))) { check(!p.has("hand") || !p.get("hand").toString().contains("\"name\""), "nobody else's hand is in it: " + p.get("name")); continue; }
            for (var c : p.getAsJsonArray("hand")) l.add(ScriptPolicy.str(c.getAsJsonObject(), "name"));
        }
        return l;
    }

    /** The answer to an opening-hand question: keep, another hand, or the next card for the bottom. */
    static JsonObject reply(JsonObject q, boolean keep) {
        int pick = -1, card = -1;
        var m = java.util.regex.Pattern.compile("(\\d+) card").matcher(ScriptPolicy.str(q, "prompt"));
        int nth = m.find() ? Integer.parseInt(m.group(1)) : 1;   // ("Put 2 cards...": the second; the next question asks for one, that is the first)
        for (var e : q.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            String l = ScriptPolicy.str(o, "label");
            if (l.equalsIgnoreCase(kind(q).equals("mulligan") ? keep ? "Keep" : "Mulligan" : "OK")) pick = o.get("id").getAsInt();
            if (o.has("card") && nth > 0 && --nth == 0) card = o.get("id").getAsInt();
        }
        JsonObject r = new JsonObject();
        r.add("seq", q.get("seq"));
        r.add("choose", new com.google.gson.Gson().toJsonTree(new int[] {pick >= 0 ? pick : card}));
        return r;
    }

    /** This friend answers the opening hand that is open now, and the next question about it is here (or they are done). */
    private static void say(FriendsLinkTests.Friend f, boolean keep) throws Exception {
        int n = f.asked.get();
        f.ws.send(reply(f.open, keep));
        if (keep) return;
        OnlineTests.waitFor(() -> f.asked.get() > n, 8000, () -> f.name + " is asked again at once, whatever the others do: " + f.open);
        while (kind(f.open).equals("mulliganBottom")) {
            int k = f.asked.get();
            f.ws.send(reply(f.open, true));
            OnlineTests.waitFor(() -> f.asked.get() > k, 8000, () -> f.name + " puts cards on the bottom: " + f.open);
        }
        check(kind(f.open).equals("mulligan"), f.name + " has the next hand: " + kind(f.open));
    }

    private static void counts(Player p, int inHand) {
        int h = p.getCardsIn(ZoneType.Hand).size(), l = p.getCardsIn(ZoneType.Library).size();
        check(h == inHand, p.getName() + " keeps " + inHand + ": " + h);
        check(h + l + p.getCardsIn(ZoneType.Command).size() >= 100 - 1, p.getName() + "'s deck is whole: " + h + " + " + l);
    }

    static void handsTogether() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 1, false)) {
            var gus = p.join("Gus", false);
            var olga = p.join("Olga", false);
            p.hostStopAt = m -> true;   // (not even the toss)
            gus.stopAt = olga.stopAt = OpeningHandsTests::hand;
            p.start();
            OnlineTests.waitFor(() -> p.hostOpen != null && !hand(p.hostOpen) || hand2(gus) && hand2(olga), 60000, "the toss, or the hands");
            if (p.hostOpen != null && !hand(p.hostOpen)) p.table.send(p.hana.onMessage(p.hostOpen));
            OnlineTests.waitFor(() -> hand2(gus) && hand2(olga) && p.hostOpen != null && hand(p.hostOpen), 15000, "all three are asked at the same time");
            check(cards(gus.open).size() == 7 && cards(olga.open).size() == 7 && cards(p.hostOpen).size() == 7, "seven cards each");
            check(gus.waiting == null || !gus.waiting.has("name") || gus.waiting.get("name").isJsonNull(), "who is choosing waits for nobody: " + gus.waiting);
            List<String> gusFirst = cards(gus.open);
            // Olga goes through three hands while nobody else has said anything
            say(olga, false);
            check(cards(olga.open).size() == 7, "the first mulligan is free: " + cards(olga.open).size());
            say(olga, false);
            check(cards(olga.open).size() == 6, "then one card less: " + cards(olga.open).size());
            say(olga, false);
            check(cards(olga.open).size() == 5, "and another: " + cards(olga.open).size());
            check(kind(gus.open).equals("mulligan") && cards(gus.open).equals(gusFirst), "Gus still looks at his first hand");
            say(olga, true);
            OnlineTests.waitFor(() -> olga.waiting != null && olga.waiting.has("choosing") && olga.waiting.getAsJsonArray("choosing").size() == 2, 5000, () -> "Olga reads who is still choosing: " + olga.waiting);
            check(olga.waiting.toString().contains("Hana") && olga.waiting.toString().contains("Gus"), "both names: " + olga.waiting);
            p.table.send(reply(p.hostOpen, true));
            OnlineTests.waitFor(() -> olga.waiting.has("choosing") && olga.waiting.getAsJsonArray("choosing").size() == 1 && "Gus".equals(ScriptPolicy.str(olga.waiting, "name")), 5000, () -> "then only Gus: " + olga.waiting);
            say(gus, false);
            say(gus, false);
            check(cards(gus.open).size() == 6, "Gus took two: " + cards(gus.open).size());
            Player g = FriendSeatTests.player(p, "Gus"), o = FriendSeatTests.player(p, "Olga");
            check(g.getGame().getPhaseHandler().getTurn() == 0, "the game waits for the last one");
            counts(o, 5);
            counts(g, 6);
            p.hostStopAt = null; gus.stopAt = olga.stopAt = null; gus.quiet = olga.quiet = false;
            p.hostPasses = gus.passes = olga.passes = true;
            say(gus, true);
            OnlineTests.waitFor(() -> g.getGame().getPhaseHandler().getTurn() >= 1, 15000, "the game begins");
            OnlineTests.waitFor(() -> olga.waiting != null && !olga.waiting.has("choosing"), 5000, () -> "nobody is waited for any more: " + olga.waiting);
            OnlineTests.waitFor(() -> g.getGame().getPhaseHandler().getTurn() >= 5, 60000, "and goes on");
            check(g.getGame().getRegisteredPlayers().stream().noneMatch(x -> x.conceded()), "everybody plays");
        }
    }

    private static boolean hand2(FriendsLinkTests.Friend f) { return f.open != null && hand(f.open); }

    static void handsBoard() throws Exception {
        for (int i = 0; i < 12; i++) try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var gus = p.join("Gus", false);
            boolean[] board = {false};
            p.hostStopAt = m -> true;
            gus.stopAt = m -> true;
            p.start();
            OnlineTests.waitFor(() -> p.hostOpen != null || gus.open != null, 60000, "somebody won the toss");
            if (p.hostOpen == null || hand(p.hostOpen)) continue;   // (Gus won it)
            long t0 = System.currentTimeMillis();
            OnlineTests.waitFor(() -> gus.waiting != null && gus.waiting.has("first"), 1500, () -> "Gus reads at once who picks: " + gus.waiting);
            OnlineTests.waitFor(() -> gus.board != null, 1500, "and has the table in front of him");
            check("Hana".equals(ScriptPolicy.str(gus.waiting, "name")), "the name: " + gus.waiting);
            System.out.println("  after " + (System.currentTimeMillis() - t0) + " ms");
            check(gus.board.getAsJsonArray("players").size() == 2 && gus.board.get("turn").getAsInt() == 0, "both players on it");
            check(gus.open == null, "no hand before the toss is decided");
            return;
        }
        throw new AssertionError("the host never won the toss");
    }

    static void handsLeave() throws Exception {
        for (String how : new String[] {"concede", "keptThenConcede", "lost", "pass", "ai", "aiBottom"}) try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var gus = p.join("Gus", false);
            var olga = p.join("Olga", false);
            p.hostStopAt = m -> hand(m);
            gus.stopAt = olga.stopAt = OpeningHandsTests::hand;
            p.start();
            OnlineTests.waitFor(() -> hand2(gus) && hand2(olga) && p.hostOpen != null, 60000, how + ": all three are asked");
            Player g = FriendSeatTests.player(p, "Gus"), o = FriendSeatTests.player(p, "Olga");
            Game game = g.getGame();
            switch (how) {
                case "concede" -> { gus.ws.send("{\"concede\":true}"); OnlineTests.waitFor(g::hasLost, 5000, "Gus is out while the others choose"); }
                case "keptThenConcede" -> {
                    say(gus, true);
                    Thread.sleep(600);
                    gus.ws.send("{\"concede\":true}");
                    OnlineTests.waitFor(g::hasLost, 5000, "Gus kept, then left: known at once");
                }
                case "lost" -> {
                    int n = gus.asked.get();
                    JsonObject before = gus.open;
                    gus.ws.abort();
                    say(olga, false);
                    OnlineTests.waitFor(() -> olga.waiting != null && olga.waiting.has("disconnected"), 5000, () -> "the others read that he is away: " + olga.waiting);
                    gus.sit();
                    OnlineTests.waitFor(() -> gus.asked.get() > n, 10000, "Gus is back and has the question again");
                    check(cards(gus.open).equals(cards(before)), "with the same hand");
                    say(gus, true);
                }
                case "pass" -> { check(FriendSeatTests.ok(FriendSeatTests.host(p, "pass", "{\"seat\":2}")), "the host passes for Gus"); }
                case "ai" -> { check(FriendSeatTests.ok(FriendSeatTests.host(p, "ai", "{\"seat\":2,\"on\":true}")), "the AI plays for Gus"); }
                case "aiBottom" -> {
                    say(gus, false);
                    int n = gus.asked.get();
                    gus.ws.send(reply(gus.open, false));
                    OnlineTests.waitFor(() -> gus.asked.get() > n && kind(gus.open).equals("mulliganBottom"), 8000, () -> "Gus puts a card on the bottom: " + gus.open);
                    check(FriendSeatTests.ok(FriendSeatTests.host(p, "ai", "{\"seat\":2,\"on\":true}")), "the AI plays for Gus");
                }
                default -> throw new AssertionError();
            }
            if (!how.equals("lost")) say(olga, false);
            check(game.getPhaseHandler().getTurn() == 0, how + ": the others still choose");
            p.hostStopAt = null; p.hostPasses = gus.passes = olga.passes = true; gus.stopAt = olga.stopAt = null; gus.quiet = olga.quiet = false;
            say(olga, true);
            p.table.send(reply(p.hostOpen, true));
            OnlineTests.waitFor(() -> game.getPhaseHandler().getTurn() >= 3, 60000, () -> how + ": the game goes on (turn " + game.getPhaseHandler().getTurn() + ")");
            check(!o.hasLost() && g.hasLost() == how.toLowerCase().contains("concede"), how + ": who is in and who is out");
            if (how.startsWith("ai")) check(FriendSeatTests.last(gus, "seatAi", m -> m.get("ai").getAsBoolean()) != null, "Gus reads that the AI plays");
            System.out.println("  " + how + ": ok");
        }
    }

    static void handsDuel() throws Exception {
        for (boolean kept : new boolean[] {false, true}) for (boolean host : new boolean[] {false, true}) try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var gus = p.join("Gus", false);
            p.hostStopAt = m -> hand(m);
            gus.stopAt = OpeningHandsTests::hand;
            p.start();
            OnlineTests.waitFor(() -> hand2(gus) && p.hostOpen != null, 60000, "both are asked");
            Player g = FriendSeatTests.player(p, "Gus");
            if (kept) { if (host) p.table.send(reply(p.hostOpen, true)); else say(gus, true); Thread.sleep(500); }
            JsonObject c = OnlineTests.obj("{'concede':true}");
            if (host) p.table.send(c); else gus.ws.send(c.toString());
            long t0 = System.currentTimeMillis();
            OnlineTests.waitFor(() -> gus.over && p.hostSaw("\"type\":\"gameOver\""), 6000, "the result is there, though the other one was still choosing (kept " + kept + ", host " + host + ")");
            check(g.hasLost() != host, "the right one won");
            check(p.app.status().get("status").getAsString().equals("over") || p.app.status().toString().contains("over"), "the host can start the next one: " + p.app.status());
            System.out.println("  " + (host ? "host" : "friend") + (kept ? " after keeping" : " while choosing") + ": over after " + (System.currentTimeMillis() - t0) + " ms");
        }
    }

    static void handsAnyOrder() throws Exception {
        long until = System.currentTimeMillis() + 75_000;
        int games = 0, most = 0, took = 0;
        for (int seed = 0; seed < 25 && System.currentTimeMillis() < until; seed++) try (var p = new FriendsLinkTests.Party(1 + seed % 3, seed % 2, false)) {
            Random r = new Random(seed);
            List<FriendsLinkTests.Friend> all = new ArrayList<>();
            for (int i = 0; i < 1 + seed % 3; i++) all.add(p.join(List.of("Gus", "Olga", "Pia").get(i), false));
            int[] left = new int[all.size() + 1];
            for (int i = 0; i < left.length; i++) { left[i] = r.nextInt(6); most = Math.max(most, left[i]); took += left[i]; }
            int[] want = left.clone();
            p.hostStopAt = m -> hand(m);
            for (var f : all) f.stopAt = OpeningHandsTests::hand;
            p.start();
            Set<JsonObject> said = new HashSet<>();
            boolean free = 1 + all.size() + seed % 2 > 2;
            OnlineTests.waitFor(() -> p.hostOpen != null && all.stream().allMatch(OpeningHandsTests::hand2), 60000, "everybody is asked");
            Game game = FriendSeatTests.player(p, "Gus").getGame();
            long t0 = System.currentTimeMillis();
            boolean[] kept = new boolean[left.length];
            int[] seen = new int[left.length];
            while (game.getPhaseHandler().getTurn() == 0) {
                check(System.currentTimeMillis() - t0 < 40000, "game " + seed + " gets going: " + java.util.Arrays.toString(left) + java.util.Arrays.toString(kept));
                Thread.sleep(r.nextInt(30));
                int i = r.nextInt(left.length);
                JsonObject q = i == 0 ? p.hostOpen : all.get(i - 1).open;
                if (kept[i] || q == null || !hand(q) || !said.add(q)) continue;
                boolean keep = left[i] == 0;
                if (kind(q).equals("mulligan")) { seen[i] = cards(q).size(); if (keep) kept[i] = true; else left[i]--; }
                JsonObject a = reply(q, keep);
                if (i == 0) p.table.send(a); else all.get(i - 1).ws.send(a);
            }
            for (int i = 0; i < left.length; i++) {
                int down = Math.max(0, want[i] - (free ? 1 : 0));
                check(kept[i] && seen[i] == 7 - down, "game " + seed + ", player " + i + " kept " + (7 - down) + " after " + want[i] + " mulligans: " + seen[i]);
            }
            for (Player x : game.getRegisteredPlayers()) {
                int n = 0;
                for (ZoneType z : ZoneType.values()) if (z != ZoneType.Stack && z != ZoneType.None) try { n += x.getCardsIn(z).stream().filter(c -> !c.isToken() && !c.isImmutable()).count(); } catch (RuntimeException e) { /* not a zone of a player */ }
                check(n >= 100, x.getName() + "'s 100 cards are all there: " + n);
            }
            games++;
        }
        System.out.println("  " + games + " starts, " + took + " mulligans, up to " + most + " by one player");
        check(games >= 6, "enough of them: " + games);
    }
}
