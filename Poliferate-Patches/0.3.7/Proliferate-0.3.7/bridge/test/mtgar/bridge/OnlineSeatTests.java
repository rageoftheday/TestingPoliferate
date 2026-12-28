// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import com.google.gson.JsonObject;

/**
 * 0.3.6: the seats of an open room (POST /api/online/seat, docs/MULTIPLAYER.md "The seats of the open room").
 *   seatRules     add, remove, AI or friend, deck and style, what is refused and in which words; the deck of a friend who leaves
 *   seatComeback  somebody leaves, an AI has the seat, he is back: asked, given back or not; at an open table a name alone proves nothing
 *   seatRaces     a change in the same moment as a join, a ready and a start
 */
final class OnlineSeatTests {
    private OnlineSeatTests() {}

    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static JsonObject seat(FriendsLinkTests.Party p, int i) { return p.on.hostView().getAsJsonArray("seats").get(i).getAsJsonObject(); }
    private static int seats(FriendsLinkTests.Party p) { return p.on.hostView().getAsJsonArray("seats").size(); }
    private static JsonObject post(FriendsLinkTests.Party p, String body) { return p.on.seat(OnlineTests.obj(body)); }
    /** A change of seat i; more = the rest of the message. */
    private static JsonObject change(FriendsLinkTests.Party p, int i, String more) { return post(p, "{'sid':'" + str(seat(p, i), "sid") + "'," + more + "}"); }
    private static void yes(JsonObject r, String what) { check(FriendSeatTests.ok(r) && !r.has("error"), what + ": " + r.get("error")); }
    private static void no(JsonObject r, String words) { check(str(r, "error").contains(words), "refused with \"" + words + "\": " + r.get("error")); }
    private static void kind(FriendsLinkTests.Party p, int i, String kind) { check(kind.equals(str(seat(p, i), "kind")), "seat " + i + " is " + kind + ": " + seat(p, i)); }
    private static JsonObject door(FriendsLinkTests.Party p) { var d = p.on.hostView().getAsJsonArray("door"); return d == null || d.size() == 0 ? null : d.get(0).getAsJsonObject(); }
    private static void let(FriendsLinkTests.Party p, boolean ok) { p.on.friendsApi("let", OnlineTests.obj("{'id':'" + str(door(p), "id") + "','ok':" + ok + "}")); }
    private static void gone(FriendsLinkTests.Party p, FriendsLinkTests.Friend f, int i) throws Exception {
        f.lobby.abort();
        OnlineTests.waitFor(() -> seat(p, i).has("connected") && !seat(p, i).get("connected").getAsBoolean(), 10000, () -> f.name + " is away: " + seat(p, i));
    }
    private static void ready(FriendsLinkTests.Party p, int i) throws Exception { OnlineTests.waitFor(() -> seat(p, i).has("ready") && seat(p, i).get("ready").getAsBoolean(), 15000, () -> "ready: " + seat(p, i)); }

    static void seatRules() throws Exception {
        try (var p = new FriendsLinkTests.Party(3, 0, false)) {
            var sam = p.join("Sam", false);
            ready(p, 1);
            // a slip of the hand never puts somebody out
            no(change(p, 1, "'kind':'ai'"), "Sam has just taken that seat");
            no(change(p, 1, "'remove':true"), "Sam has just taken that seat");
            no(change(p, 1, "'kind':'ai','instead':'" + str(seat(p, 1), "id") + "','gone':true"), "Sam is back already");
            no(post(p, "{'sid':'nobody','remove':true}"), "gone already");
            // an AI, its deck and how it plays; the friend beside it stays ready
            yes(change(p, 2, "'kind':'ai'"), "an AI for the open seat");
            yes(change(p, 2, "'style':'Cautious'"), "careful");
            no(change(p, 2, "'deck':{'precon':'No such deck'}"), "");
            JsonObject ai = seat(p, 2);
            check("ai".equals(str(ai, "kind")) && "Cautious".equals(str(ai, "style")) && ai.toString().contains("Random precon"), "a deck that can't be played changes nothing: " + ai);
            check(seat(p, 1).get("ready").getAsBoolean() && sam.lobby.closeCode < 0, "Sam is still ready");
            yes(change(p, 2, "'kind':'friend'"), "a friend's again");
            check("open".equals(str(seat(p, 2), "kind")) && !seat(p, 2).has("style"), "free, and nothing of the AI is left: " + seat(p, 2));
            // six at most, two at least
            yes(post(p, "{'add':true,'kind':'friend'}"), "five");
            yes(post(p, "{'add':true,'kind':'ai'}"), "six");
            no(post(p, "{'add':true,'kind':'ai'}"), "At most 6 players");
            for (int i = 5; i > 1; i--) yes(change(p, i, "'remove':true"), "one less");
            check(seats(p) == 2 && seat(p, 1).get("ready").getAsBoolean(), "Sam's seat is the one that stays");
            yes(post(p, "{'add':true,'kind':'ai'}"), "an AI beside him");
            // the AI plays what Sam offers, also when he has gone
            sam.lobby.send(OnlineTests.obj("{'type':'deck','forAi':true,'name':'Olivia for the AI','text':'Commander\\n1 Olivia Voldaren\\n\\nDeck\\n50 Swamp\\n49 Mountain'}"));
            check(sam.lobby.nextOfType("deckOffered", 30000) != null, "Sam offers a deck");
            yes(change(p, 2, "'deck':{'offered':'" + str(seat(p, 1), "id") + "'}"), "the AI takes it");
            check(seat(p, 2).toString().contains("Olivia"), "it plays Olivia: " + seat(p, 2));
            sam.lobby.send("{\"type\":\"leave\"}");
            OnlineTests.waitFor(() -> "open".equals(str(seat(p, 1), "kind")), 5000, () -> "Sam left: " + seat(p, 1));
            check("Sam".equals(str(seat(p, 1), "left")) && "left".equals(str(seat(p, 1), "how")), "the seat says who left: " + seat(p, 1));
            check(seat(p, 2).toString().contains("Olivia"), "the AI keeps his deck: " + seat(p, 2));
            yes(change(p, 2, "'style':'Reckless'"), "another style");
            check(seat(p, 2).toString().contains("Olivia"), "and keeps it when something else changes: " + seat(p, 2));
            yes(change(p, 1, "'keep':true"), "keep the seat open");
            check(!seat(p, 1).has("left"), "nobody is named any more: " + seat(p, 1));
            p.friends.clear();
            // everything but the seats: a host message without "seats" leaves them alone
            JsonObject v = p.on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'strongAi':true,'lan':true,'online':false}"));
            check(FriendSeatTests.ok(v) && seats(p) == 3 && seat(p, 2).toString().contains("Olivia") && "Reckless".equals(str(seat(p, 2), "style")), "the seats are as they were: " + v.getAsJsonArray("seats"));
            var pia = p.join("Pia", false);
            p.hostPasses = pia.passes = true;
            p.start();
            OnlineTests.waitFor(() -> pia.asked.get() > 0, 60000, "the game runs");
            no(change(p, 2, "'kind':'friend'"), "The game is on");
            String played = "";
            for (var x : FriendSeatTests.player(p, "Pia").getGame().getRegisteredPlayers()) played += x.getName() + ": " + x.getCommanders() + "; ";
            check(played.contains("Olivia"), "and Sam's deck is what the AI plays: " + played);
        }
    }

    static void seatComeback() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, true)) {
            var sam = p.join("Sam", false);
            ready(p, 1);
            gone(p, sam, 1);
            check(!seat(p, 1).has("phone"), "no word of a phone");
            // his seat waits: he is back with one step, deck and all
            JsonObject l = sam.hello(",'phone':true");
            check(seat(p, 1).has("phone") && !l.toString().contains("\"phone\""), "the host reads that he is on a phone now, the others don't");
            check("lobby".equals(str(l, "type")) && !str(seat(p, 1), "deck").isEmpty(), "back in his seat: " + seat(p, 1));
            gone(p, sam, 1);
            yes(change(p, 1, "'kind':'ai','instead':'" + str(seat(p, 1), "id") + "','gone':true"), "an AI for him");
            // there is another free seat: no question, he sits there
            l = sam.hello("");
            check("lobby".equals(str(l, "type")) && "Sam".equals(str(seat(p, 2), "name")), "the free seat is his: " + p.on.hostView().getAsJsonArray("seats"));
            sam.key = str(l, "key");
            gone(p, sam, 2);
            yes(change(p, 2, "'kind':'ai','instead':'" + str(seat(p, 2), "id") + "','gone':true"), "an AI for that one too");
            // no free seat: the host is asked
            l = sam.hello("");
            check("waiting".equals(str(l, "type")) && str(l, "text").contains("AI plays your seat"), "he reads why he waits: " + l);
            check(door(p) != null && str(seat(p, 2), "sid").equals(str(door(p), "seat")), "the host reads which seat: " + door(p));
            check("refused".equals(str(new FriendsLinkTests.Friend("Xen", p.url(false)).hello(""), "type")), "somebody else finds it full");
            let(p, true);
            check(sam.lobby.nextOfType("lobby", 10000) != null && "Sam".equals(str(seat(p, 2), "name")), "given back: " + seat(p, 2));
            gone(p, sam, 2);
            yes(change(p, 2, "'kind':'ai','instead':'" + str(seat(p, 2), "id") + "','gone':true"), "once more");
            sam.hello("");
            let(p, false);
            check(sam.lobby.nextOfType("refused", 10000) != null && door(p) == null, "or not: the AI plays on");
            kind(p, 2, "ai");
        }
        // a table anyone may join: who comes back has a key; somebody with the same name has not
        try (var p = new FriendsLinkTests.Party(1, 0, true)) {
            JsonObject h = p.on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'lan':true,'online':true,'open':true}"));
            check(FriendSeatTests.ok(h), "open to anyone: " + h.get("error"));
            var sam = new FriendsLinkTests.Friend("Sam", p.url(true));
            check("waiting".equals(str(sam.hello(""), "type")), "Sam waits at the door");
            check(!door(p).has("seat"), "a stranger has no seat here: " + door(p));
            let(p, true);
            JsonObject l = sam.lobby.nextOfType("lobby", 10000);
            check(l != null, "Sam is in");
            sam.key = str(l, "key");
            gone(p, sam, 1);
            yes(change(p, 1, "'kind':'ai','instead':'" + str(seat(p, 1), "id") + "','gone':true"), "an AI for him");
            var liar = new FriendsLinkTests.Friend("Sam", p.url(true));
            liar.hello("");
            check(door(p) == null || !door(p).has("seat"), "the name alone gives no right to the seat: " + door(p));
            liar.lobby.abort();
            OnlineTests.waitFor(() -> door(p) == null, 10000, () -> "he went: " + door(p));
            l = sam.hello("");
            check("waiting".equals(str(l, "type")) && door(p) != null && str(seat(p, 1), "sid").equals(str(door(p), "seat")), "with his key the host is asked for his seat: " + l + " " + door(p));
            let(p, true);
            check(sam.lobby.nextOfType("lobby", 10000) != null && "Sam".equals(str(seat(p, 1), "name")), "and gives it back: " + seat(p, 1));
            for (int i = 0; i < 2; i++) yes(post(p, "{'add':true,'kind':'friend'}"), "a seat more");
            no(post(p, "{'add':true,'kind':'friend'}"), "at most 4 people");
            yes(post(p, "{'add':true,'kind':'ai'}"), "but an AI");
            no(change(p, 4, "'kind':'friend'"), "at most 4 people");
        }
    }

    private interface Act { void run() throws Exception; }

    /** Both at once, the second one a little later each time. */
    private static void both(int late, Act a, Act b) throws Exception {
        CountDownLatch go = new CountDownLatch(1);
        AtomicReference<Throwable> bad = new AtomicReference<>();
        List<Thread> all = new ArrayList<>();
        for (Act x : List.of(a, b)) {
            Thread t = new Thread(() -> { try { go.await(); if (x == b) Thread.sleep(late); x.run(); } catch (Throwable e) { bad.set(e); } }, "seat-race");
            all.add(t);
            t.start();
        }
        go.countDown();
        for (Thread t : all) t.join(60000);
        if (bad.get() != null) throw new AssertionError("in a race: " + bad.get(), bad.get());
    }

    static void seatRaces() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            int joined = 0, ai = 0;
            for (int i = 0; i < 24; i++) {   // a join and "let an AI play"
                var f = new FriendsLinkTests.Friend("Pia" + i, p.url(false));
                AtomicReference<JsonObject> hello = new AtomicReference<>(), did = new AtomicReference<>();
                String sid = str(seat(p, 1), "sid");
                both(i, () -> hello.set(f.hello("")), () -> did.set(post(p, "{'sid':'" + sid + "','kind':'ai'}")));
                JsonObject s = seat(p, 1);
                boolean in = "lobby".equals(str(hello.get(), "type"));
                check(seats(p) == 2 && in == "friend".equals(str(s, "kind")) && in == did.get().has("error"), "one of the two has the seat, and the other one is told: " + hello.get() + " / " + did.get().get("error") + " / " + s);
                if (in) { joined++; check(str(did.get(), "error").contains("just taken"), "in words: " + did.get()); f.lobby.send("{\"type\":\"leave\"}"); OnlineTests.waitFor(() -> "open".equals(str(seat(p, 1), "kind")), 5000, "left"); }
                else { ai++; f.lobby.abort(); yes(post(p, "{'sid':'" + sid + "','kind':'friend'}"), "free again"); }
            }
            System.out.println("  join against AI: " + joined + " joined, " + ai + " AI");
            // ready, and the seat goes to an AI in that moment
            for (int i = 0; i < 4; i++) {
                var f = new FriendsLinkTests.Friend("Ben" + i, p.url(false));
                f.hello("");
                f.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
                check(f.lobby.nextOfType("deckOk", 30000) != null, "a deck");
                String id = str(seat(p, 1), "id"), sid = str(seat(p, 1), "sid");
                both(i, () -> f.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}")), () -> yes(post(p, "{'sid':'" + sid + "','kind':'ai','instead':'" + id + "'}"), "an AI instead"));
                Thread.sleep(100);
                kind(p, 1, "ai");
                check(!seat(p, 1).has("id"), "nothing of Ben is left there: " + seat(p, 1));
                yes(post(p, "{'sid':'" + sid + "','kind':'friend'}"), "free again");
            }
        }
        for (int late : new int[] {0, 40, 400}) try (var p = new FriendsLinkTests.Party(1, 1, false)) {   // "Start", and a seat changes
            var sam = p.join("Sam", false);
            ready(p, 1);
            AtomicReference<JsonObject> st = new AtomicReference<>(), did = new AtomicReference<>();
            String sid = str(seat(p, 2), "sid");
            both(late, () -> st.set(p.on.start(new JsonObject())), () -> did.set(post(p, "{'sid':'" + sid + "','remove':true}")));
            check(st.get().has("ws"), "it starts: " + st.get());
            boolean on = did.get().has("error");
            if (on) check(str(did.get(), "error").contains("game is on"), "too late, and it says so: " + did.get());
            sam.token = str(sam.lobby.nextOfType("start", 20000), "token");
            sam.sit();
            var t = p.table = new WebSocketClientChannel(str(st.get(), "ws"), 1);
            OnlineTests.waitFor(() -> { try { return FriendSeatTests.player(p, "Sam") != null; } catch (AssertionError notYet) { return false; } }, 60000, "Sam is in the game");
            int n = FriendSeatTests.player(p, "Sam").getGame().getRegisteredPlayers().size();
            check(n == (on ? 3 : 2) && seats(p) == n, "as many players as seats: " + n + ", " + p.on.hostView().getAsJsonArray("seats"));
        }
    }
}
