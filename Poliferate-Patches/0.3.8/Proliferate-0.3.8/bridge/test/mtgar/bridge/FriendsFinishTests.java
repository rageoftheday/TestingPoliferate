// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

/**
 * 0.3.6 play with friends, the last things:
 *   joinTwice     the host's answer to a joining friend gets lost: the next try gets the same seat, and nobody else gets it that way
 *   newRoomCode   the host makes a new code: whoever has a seat keeps it (table, reload, another drop), the old link lets nobody else in
 *   tableWords    quick phrases reach the host's table too, everybody knows who sits there, the host removes somebody from the table
 *   undoSeen      undo at a friends' table: only what nobody could answer; the others read what it was, never a card they had not seen
 */
public class FriendsFinishTests {
    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static boolean in(JsonObject o) { return "lobby".equals(str(o, "type")); }

    private static int friends(FriendsLinkTests.Party p) {
        int n = 0;
        for (var s : p.on.hostView().getAsJsonArray("seats")) if ("friend".equals(str(s.getAsJsonObject(), "kind"))) n++;
        return n;
    }

    static void joinTwice() throws Exception {
        String number = "0123456789abcdef0123456789abcdef", other = "fedcba9876543210fedcba9876543210";
        for (boolean online : new boolean[] {false, true}) try (var p = new FriendsLinkTests.Party(1, 0, online)) {
            var ben = new FriendsLinkTests.Friend("Ben", p.url(online));
            JsonObject lost = ben.hello(",'ask':'" + number + "'");
            check(in(lost), "Ben joins: " + lost);
            ben.lobby.abort();   // (his page never read it: it has no key)
            JsonObject again = ben.hello(",'ask':'" + number + "'");
            check(in(again) && "Ben".equals(str(again, "name")) && str(again, "you").equals(str(lost, "you")), (online ? "online" : "at home") + ": the same seat, the same name: " + again);
            check(friends(p) == 1, "one seat, not two");
            // with the first line still open for the host (a dead Wi-Fi says no goodbye)
            var page = new FriendsLinkTests.Friend("Ben", p.url(online));
            JsonObject third = page.hello(",'ask':'" + number + "'");
            check(in(third) && str(third, "you").equals(str(lost, "you")), "also while the lost line still hangs: " + third);
            // nobody else
            for (String x : new String[] {"", ",'ask':'" + other + "'", ",'ask':'" + number.substring(0, 31) + "'", ",'ask':''", ",'ask':'" + str(lost, "you") + "'"}) {
                JsonObject no = new FriendsLinkTests.Friend("Ben", p.url(online)).hello(x);
                check("refused".equals(str(no, "type")) && no.get("text").getAsString().contains("Ask your host"), "somebody else gets no seat with " + x + ", and reads what to do: " + no);
            }
            // the page has shown the key: the number is worth nothing any more
            page.key = str(third, "key");
            check(in(page.hello("")), "back with the key");
            JsonObject late = new FriendsLinkTests.Friend("Eve", p.url(online)).hello(",'ask':'" + number + "'");
            check("refused".equals(str(late, "type")), "the number is used up: " + late);
            check(friends(p) == 1 && page.lobby.closeCode < 0, "Ben sits where he sat");
        }
        // a return code works once; its answer can get lost too
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var gus = p.join("Gus", false);
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 1, 90000, "Gus plays");
            String code = str(FriendsLinkTests.host(p, "back", "id", str(OnlineTests.hostSeat(p.on, "Gus"), "id")), "code"), more = ",'back':'" + code + "','ask':'" + number + "'";
            var phone = new FriendsLinkTests.Friend("Gus", p.url(false));
            check(in(phone.hello(more)), "the return code");
            phone.lobby.abort();
            JsonObject again = phone.hello(more);
            check(in(again) && phone.lobby.nextOfType("start", 5000) != null, "asked again after a lost answer: his seat and his table: " + again);
            check("refused".equals(str(new FriendsLinkTests.Friend("Gus", p.url(false)).hello(",'back':'" + code + "','ask':'" + other + "'"), "type")), "for anybody else the code is used up");
        }
    }

    private static HttpResponse<String> page(FriendsLinkTests.Party p, String code) throws Exception {
        return OnlineTests.Ws.HTTP.send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + p.lan + "/r/" + code)).build(), HttpResponse.BodyHandlers.ofString());
    }

    static void newRoomCode() throws Exception {
        for (boolean online : new boolean[] {false, true}) try (var p = new FriendsLinkTests.Party(2, 0, online)) {
            var gus = p.join("Gus", online);
            String old = p.code, oldUrl = p.url(online);
            JsonObject r = FriendSeatTests.host(p, "code", "{}");
            check(FriendSeatTests.ok(r) && !old.equals(str(r, "code")) && str(r, "code").matches("[A-Z2-9]{6}"), "a new code: " + r);
            p.code = str(r, "code");
            if (online) p.relayReady();
            JsonObject l;
            do { l = gus.lobby.nextOfType("lobby", 5000); check(l != null, "Gus's page is told the new code"); } while (!p.code.equals(str(l, "room")));
            check(gus.lobby.closeCode < 0, "his line was not touched");
            JsonObject no = new FriendsLinkTests.Friend("Eve", oldUrl).hello("");
            check("refused".equals(str(no, "type")) && no.get("text").getAsString().contains("new link"), "the old link lets nobody else in, and says why: " + no);
            var olga = p.join("Olga", online);
            check(friends(p) == 2, "Olga came with the new one");
            check(in(gus.hello("")), "Gus reloads his page, with the address he has");
            gus.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            p.hostPasses = gus.passes = olga.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 2 && olga.asked.get() >= 1, 90000, "both play");
            gus.ws.abort();
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined || gus.over, 20000, () -> "his table comes back by the old address: " + gus.error);
            if (!online) check(page(p, old).statusCode() == 200, "his page can still be loaded");
            check(FriendSeatTests.ok(FriendSeatTests.host(p, "kick", "{\"seat\":2}")), "the host removes him at the table");
            if (online) {
                OnlineTests.waitFor(() -> OnlineTests.Ws.tryOpen(oldUrl) == null, 10000, "nobody uses the old code any more: gone at the relay");
            } else {
                var gone = page(p, old);
                check(gone.statusCode() == 404 && gone.body().contains("Ask them for the link again"), "nobody uses the old code any more: a page that says so: " + gone.body());
            }
            int n = olga.asked.get();
            OnlineTests.waitFor(() -> olga.asked.get() > n || olga.over, 60000, "Olga plays on");
        }
    }

    static void tableWords() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var gus = p.join("Gus", false);
            var olga = p.join("Olga", false);
            p.hostPasses = gus.passes = olga.passes = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 1 && olga.asked.get() >= 1, 90000, "everybody plays");
            check(gus.welcome.has("people") && gus.welcome.getAsJsonArray("people").toString().equals("[{\"seat\":1,\"name\":\"Hana\"},{\"seat\":2,\"name\":\"Gus\"},{\"seat\":3,\"name\":\"Olga\"}]"),
                    "who sits here, and nothing else about them: " + gus.welcome.get("people"));
            check(p.hostSaw("\"people\":"), "the host's table knows too");
            gus.ws.send("{\"type\":\"chat\",\"text\":\"Good game\"}");
            OnlineTests.waitFor(() -> FriendSeatTests.last(olga, "chat", m -> "Good game".equals(str(m, "text")) && "Gus".equals(str(m, "from"))) != null, 5000, "Olga reads it");
            OnlineTests.waitFor(() -> p.hostSaw("\"text\":\"Good game\""), 5000, "and so does the host at the table");
            check(FriendSeatTests.ok(FriendSeatTests.host(p, "chat", "{\"text\":\"One sec\"}")), "the host answers");
            OnlineTests.waitFor(() -> FriendSeatTests.last(gus, "chat", m -> "Hana".equals(str(m, "from"))) != null, 5000, "Gus reads it");
            // who came with the code may write during the game, as in the room before it
            check(gus.welcome.has("talk") && gus.welcome.getAsJsonObject("talk").get("free").getAsBoolean(), "the table says that people may type: " + gus.welcome.get("talk"));
            gus.ws.send("{\"type\":\"chat\",\"text\":\"" + "x".repeat(300) + "\"}");
            OnlineTests.waitFor(() -> FriendSeatTests.last(olga, "chat", m -> str(m, "text").equals("x".repeat(200))) != null, 5000, "typed at the table, cut at 200 letters");
            check(p.on.tableTalk().getAsJsonArray("said").toString().contains("Good game"), "who comes back reads what was said");
            gus.stop = true;
            check(FriendSeatTests.ok(FriendSeatTests.host(p, "kick", "{\"seat\":2}")), "removed by the seat");
            check(OnlineTests.hostSeat(p.on, "Gus") == null && OnlineTests.hostSeat(p.on, "Olga") != null, "Gus is out, Olga is not");
        }
    }

    /** 0.3.8: somebody closes the page while the result is on the screen, and the host presses Rematch: the others read who is missing, and what comes. */
    static void rematchWithoutOne() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var gus = p.join("Gus", false);
            var pia = p.join("Pia", false);
            p.hostPasses = true;
            for (var f : List.of(gus, pia)) f.stopAt = m -> "priority".equals(str(m, "kind"));
            p.start();
            var left = new ArrayList<>(List.of(gus, pia));
            while (!left.isEmpty()) {   // (whoever is asked first: the coin toss says who that is)
                OnlineTests.waitFor(() -> left.stream().anyMatch(f -> f.quiet), 90000, () -> left.get(0).name + " is asked");
                var f = left.stream().filter(x -> x.quiet).findFirst().get();
                left.remove(f);
                f.answer(OnlineTests.obj("{'concede':true}"));
            }
            OnlineTests.waitFor(() -> gus.over && pia.over && p.hostSaw("\"type\":\"waiting\""), 90000, "the game is over");
            pia.stop = true;
            pia.lobby.abort();
            pia.ws.abort();
            Thread.sleep(2500);
            check(!p.hostSaw("\"disconnected\":true"), "nothing is said about it while the result is on the screen");
            gus.waiting = null;
            p.table.send(OnlineTests.obj("{'type':'newGame'}"));
            OnlineTests.waitFor(() -> p.hostSaw("\"name\":\"Pia\",\"seat\":3,\"disconnected\":true"), 20000, "the host reads who is missing in the rematch");
            OnlineTests.waitFor(() -> FriendSeatTests.last(gus, "waitingFor", m -> "Pia".equals(str(m, "name")) && m.has("disconnected")) != null, 5000, "and Gus too");
        }
    }

    /** 0.3.8: two people are gone at the same time: the line names both, and only the one still missing once the other is back. */
    static void twoAway() throws Exception {
        try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var gus = p.join("Gus", false);
            var pia = p.join("Pia", false);
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() >= 1 && pia.asked.get() >= 1, 90000, "everybody plays");
            String both = "\"all\":[{\"name\":\"Gus\",\"seat\":2},{\"name\":\"Pia\",\"seat\":3}]";
            gus.ws.abort();
            OnlineTests.waitFor(() -> p.hostSaw("\"name\":\"Gus\",\"seat\":2,\"disconnected\":true"), 10000, "Gus is missing");
            check(!p.hostSaw("\"all\":"), "one is gone: as before");
            pia.ws.abort();
            OnlineTests.waitFor(() -> p.hostSaw(both), 10000, "both are named");
            long before = p.hostSawTimes("\"name\":\"Pia\",\"seat\":3,\"disconnected\":true"), two = p.hostSawTimes(both);
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined && p.hostSawTimes("\"name\":\"Pia\",\"seat\":3,\"disconnected\":true") > before, 20000, "Gus is back: Pia is still missing");
            check(p.hostSawTimes(both) == two, "and only she is named");
            pia.sit();
            OnlineTests.waitFor(() -> pia.rejoined, 20000, "Pia is back");
            // both in the same moment, again and again: what the host reads last names both (the messages came in the wrong order)
            for (int i = 0; i < 10; i++) {
                Thread.sleep(300);
                gus.ws.abort();
                pia.ws.abort();
                Thread.sleep(2100);
                String last = "";
                synchronized (p.hana.received()) { for (JsonObject m : p.hana.received()) if ("waitingFor".equals(str(m, "type"))) last = m.toString(); }
                check(last.contains(both), "round " + i + ", the last line: " + last);
                gus.rejoined = pia.rejoined = false;
                gus.sit();
                pia.sit();
                OnlineTests.waitFor(() -> gus.rejoined && pia.rejoined, 20000, "both are back");
            }
        }
    }

    static void undoSeen() throws Exception {
        String[] who = {"Ann", "Ben", "Cora"};
        int undos = 0, named = 0, offered = 0;
        List<String> wrong = new ArrayList<>(), quiet = new ArrayList<>();
        for (int seed = 40; seed < 46; seed++) {
            LeakTests.Truth t = new LeakTests.Truth();
            List<LiveGame.Seat> seats = new ArrayList<>();
            List<String[]> said = java.util.Collections.synchronizedList(new ArrayList<>());   // {who reads it, event, player, what it was}
            String[] lastAsked = {""};
            int[] can = {0};
            for (int i = 0; i < 3; i++) {
                LeakTests.Wire w = new LeakTests.Wire(who[i], t, new LeakTests.Wild(seed * 10 + i));
                w.look = m -> {
                    String type = str(m, "type"), event = str(m, "event");
                    if ("decision".equals(type)) {
                        if (m.has("undo") && m.getAsJsonObject("undo").get("can").getAsBoolean()) {
                            can[0]++;
                            if (!w.name.equals(lastAsked[0])) wrong.add(w.name + " may undo although " + lastAsked[0] + " was asked in between: " + m.get("undo"));
                        }
                        lastAsked[0] = w.name;
                    }
                    if ("Undo".equals(event)) said.add(new String[] {w.name, event, w.name, str(m, "undone")});
                    if ("TakenBack".equals(event)) said.add(new String[] {w.name, event, str(m, "player"), m.has("what") ? str(m, "what") : ""});
                };
                seats.add(new LiveGame.Seat(who[i], "leak" + i, w, LeakTests.deck(i, null)));
            }
            LiveGame.play(LiveTests.decksDir(), seats, seed, null, forge.game.GameType.Constructed, 20, 60);
            offered += can[0];
            for (LeakTests.Wire w : t.seats) if (!w.leaks.isEmpty()) wrong.add(w.name + ": " + w.leaks + " " + w.first);
            for (int i = 0; i < said.size(); i++) {
                String[] u = said.get(i);
                if (!"Undo".equals(u[1])) continue;
                undos++;
                int heard = 0;
                for (int j = i + 1; j < said.size() && "TakenBack".equals(said.get(j)[1]); j++) {
                    String[] b = said.get(j);
                    heard++;
                    if (!b[2].equals(u[0])) wrong.add("the wrong name: " + String.join("|", b) + " after " + String.join("|", u));
                    if (b[3].isEmpty()) quiet.add(u[3]); else { named++; if (!b[3].equals(u[3]) && !b[3].contains(" ")) wrong.add("something else: " + b[3] + " for " + u[3]); }
                }
                if (heard > 2) wrong.add("said " + heard + " times");
            }
        }
        System.out.println("  " + undos + " undos (" + offered + " offered), the others read what it was " + named + " times, " + quiet.size() + " times only that it happened: " + new java.util.TreeSet<>(quiet));
        check(wrong.isEmpty(), wrong.size() + " wrong, the first: " + (wrong.isEmpty() ? "" : wrong.get(0)));
        check(undos >= 20 && named >= 20, "enough undos, and most are named");
    }
}
