// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

/** 0.3.6: what stood in a friend's way when the ways into a room were played through (link in a chat app, full room, pasted lists). */
final class JoinJourneyTests {
    private JoinJourneyTests() {}

    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static boolean in(JsonObject o) { return "lobby".equals(str(o, "type")); }

    private static List<String> names(FriendsLinkTests.Party p) {
        List<String> n = new ArrayList<>();
        for (var s : p.on.hostView().getAsJsonArray("seats")) if ("friend".equals(str(s.getAsJsonObject(), "kind"))) n.add(str(s.getAsJsonObject(), "name"));
        return n;
    }

    /** The link opened in the chat app's own browser, closed, opened again in the real one; and people who left for good. */
    static void emptySeats() throws Exception {
        long same = OnlineHost.SAME_NAME_MS, gone = OnlineHost.GIVE_UP_SEAT_MS;
        try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            OnlineHost.SAME_NAME_MS = 500; OnlineHost.GIVE_UP_SEAT_MS = 3000;
            var first = new FriendsLinkTests.Friend("Pia", p.url(false));
            JsonObject a = first.hello("");
            check(in(a), "Pia joins: " + a);
            check(in(new FriendsLinkTests.Friend("Pia", p.url(false)).hello("")) && names(p).equals(List.of("Pia", "Pia (2)")), "somebody who is here keeps the seat: " + names(p));
            for (var s : p.on.hostView().getAsJsonArray("seats")) if ("Pia (2)".equals(str(s.getAsJsonObject(), "name"))) { JsonObject k = new JsonObject(); k.add("id", s.getAsJsonObject().get("id")); p.on.kick(k); break; }
            first.lobby.abort();
            Thread.sleep(900);
            var real = new FriendsLinkTests.Friend("pia", p.url(false));
            JsonObject b = real.hello("");
            check(in(b) && names(p).equals(List.of("pia")), "the other browser takes the empty seat over: " + names(p));
            first.key = str(a, "key");
            JsonObject back = first.hello("");
            check(in(back) && !str(back, "you").equals(str(b, "you")) && names(p).size() == 2, "the old page's key is worth no more than a new join: " + names(p));
            // full, and one of the two has left for good
            JsonObject no = new FriendsLinkTests.Friend("Xen", p.url(false)).hello("");
            check("refused".equals(str(no, "type")), "full: " + no);
            first.lobby.abort();
            Thread.sleep(700);
            check("refused".equals(str(new FriendsLinkTests.Friend("Xen", p.url(false)).hello(""), "type")), "away for a moment: the seat is kept");
            Thread.sleep(2800);
            JsonObject x = new FriendsLinkTests.Friend("Xen", p.url(false)).hello("");
            check(in(x) && names(p).equals(List.of("pia", "Xen")), "away for long and the room is full: somebody new gets the seat: " + names(p));
        } finally { OnlineHost.SAME_NAME_MS = same; OnlineHost.GIVE_UP_SEAT_MS = gone; }
    }

    /** The one who found it full is told to ask the host; the host reads who, and can add a seat without closing the room. */
    static void roomForOneMore() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var pia = p.join("Pia", false);
            check(!p.on.hostView().has("turnedAway"), "nobody was turned away yet");
            JsonObject no = new FriendsLinkTests.Friend("Xen", p.url(false)).hello("");
            check("refused".equals(str(no, "type")) && str(no, "text").contains("Ask your host"), "full: " + no);
            check("Xen".equals(str(p.on.hostView(), "turnedAway")), "the host reads who: " + p.on.hostView());
            JsonObject h = p.on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[{'kind':'friend'},{'kind':'friend'}],'lan':true,'online':false}"));
            check(p.code.equals(str(h, "code")) && !h.has("turnedAway"), "a seat more, the same code, nobody waits any more: " + h);
            check(in(new FriendsLinkTests.Friend("Xen", p.url(false)).hello("")) && names(p).equals(List.of("Pia", "Xen")), "and Xen is in: " + names(p));
            check(!p.on.hostView().has("turnedAway"), "full again, but Xen stands outside no more: " + p.on.hostView());
            check(pia.lobby.closeCode < 0, "Pia noticed nothing");
        }
    }

    /** Two at the door of an open table, one seat: the other one reads that it is gone, and that it is free again. */
    static void lastSeatGoneIsTold() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, true)) {
            p.on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[{'kind':'friend'}],'lan':true,'online':true,'open':true}"));
            var ann = new FriendsLinkTests.Friend("Ann", p.url(true));
            var ben = new FriendsLinkTests.Friend("Ben", p.url(true));
            JsonObject a = ann.hello(""), b = ben.hello("");
            check("waiting".equals(str(a, "type")) && str(b, "text").contains("host is asked"), "both wait at the door: " + a + " " + b);
            var door = p.on.hostView().getAsJsonArray("door");
            for (var d : door) if ("Ann".equals(str(d.getAsJsonObject(), "name"))) { JsonObject y = new JsonObject(); y.add("id", d.getAsJsonObject().get("id")); y.addProperty("ok", true); p.on.friendsApi("let", y); }
            check(ann.lobby.nextOfType("lobby", 10000) != null, "Ann is in");
            b = ben.lobby.nextOfType("waiting", 5000);
            check(b != null && str(b, "text").contains("Every seat is taken"), "Ben reads that the seat is gone: " + b);
            ann.lobby.send("{\"type\":\"leave\"}");
            b = ben.lobby.nextOfType("waiting", 5000);
            check(b != null && str(b, "text").contains("host is asked"), "and that one is free again: " + b);
        }
    }

    /** A list without the word "Commander": asked, not refused. The names of the ready-made decks. */
    static void deckWithoutHeadings() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var ben = new FriendsLinkTests.Friend("Ben", p.url(false));
            check(ben.hello("").has("precons"), "the page may ask for the ready-made decks");
            ben.lobby.send(OnlineTests.obj("{'type':'precons'}"));
            JsonObject l = ben.lobby.nextOfType("precons", 10000);
            check(l != null && l.getAsJsonArray("names").size() > 100, "their names: " + l);
            ben.lobby.send(OnlineTests.obj("{'type':'deck','name':'My deck','text':'1 Krenko, Mob Boss\\n1 Goblin Chieftain\\n98 Mountain'}"));
            JsonObject ask = ben.lobby.nextOfType("deckError", 30000);
            check(ask != null && ask.has("commanders") && ask.get("commanders").toString().equals("[\"Krenko, Mob Boss\"]"), "asks which card it is: " + ask);
            Thread.sleep(5200);   // (one deck check every 5 seconds)
            ben.lobby.send(OnlineTests.obj("{'type':'deck','name':'My deck','text':'1 Krenko, Mob Boss\\n1 Goblin Chieftain\\n98 Mountain','commanders':['Krenko, Mob Boss']}"));
            JsonObject ok = ben.lobby.nextOfType("deckOk", 30000);
            check(ok != null && "Krenko, Mob Boss".equals(str(ok, "commander")), "and takes the answer: " + ok);
            Thread.sleep(5200);
            ben.lobby.send(OnlineTests.obj("{'type':'deck','name':'My deck','text':'1 Krenko, Mob Bos\\n99 Mountain'}"));
            JsonObject bad = ben.lobby.nextOfType("deckError", 60000);
            check(bad != null && !bad.has("commanders") && str(bad, "text").contains("Krenko, Mob Boss"), "a typo is still said first: " + bad);
        }
    }

    /** A refused deck: the seat has none until the friend chooses, nobody plays the one from before, and the words are for a guest. */
    static void refusedDeckLeavesNone() throws Exception {
        try (var p = new FriendsLinkTests.Party(1, 0, false)) {
            var ben = new FriendsLinkTests.Friend("Ben", p.url(false));
            ben.hello("");
            ben.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
            check(ben.lobby.nextOfType("deckOk", 30000) != null, "a random deck first");
            ben.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            OnlineTests.waitFor(() -> friend(p).get("ready").getAsBoolean(), 10000, "ready with it");
            Thread.sleep(5200);   // (one deck check every 5 seconds)
            ben.lobby.send(OnlineTests.obj("{'type':'deck','name':'Golos','text':'Commander\\n1 Golos, Tireless Pilgrim\\nDeck\\n99 Wastes'}"));
            JsonObject no = ben.lobby.nextOfType("deckError", 30000);
            check(no != null && str(no, "text").contains("Golos") && str(no, "text").contains("ask your host") && !str(no, "text").contains("House rules"), "what a guest can do about it: " + no);
            check(!friend(p).get("ready").getAsBoolean() && str(friend(p), "deck").isEmpty(), "the host sees no deck, not ready: " + friend(p));
            ben.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            check(ben.lobby.nextOfType("deckError", 10000) != null && !friend(p).get("ready").getAsBoolean(), "ready needs a deck: " + friend(p));
            Thread.sleep(5200);
            ben.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
            check(ben.lobby.nextOfType("deckOk", 30000) != null, "a ready-made one instead");
            for (int i = 0; i < 4; i++) ben.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
            JsonObject soon = ben.lobby.nextOfType("deckError", 10000);
            check(soon != null && soon.has("keeps") && !str(friend(p), "deck").isEmpty(), "\"one at a time\" takes nothing away: " + soon);
        }
    }
    private static JsonObject friend(FriendsLinkTests.Party p) { for (var s : p.on.hostView().getAsJsonArray("seats")) if ("friend".equals(str(s.getAsJsonObject(), "kind"))) return s.getAsJsonObject(); return new JsonObject(); }

    /** The board is empty until somebody has chosen who begins: the others read what is going on, and with whom. */
    static void whoGoesFirstIsTold() throws Exception {
        for (int tries = 1; ; tries++) try (var p = new FriendsLinkTests.Party(2, 0, false)) {
            var ann = p.join("Ann", false);
            var ben = p.join("Ben", false);
            ann.stopAt = m -> WebSocketServer.firstTurn(m);
            p.start();
            OnlineTests.waitFor(() -> ann.quiet || ben.asked.get() > 1, 60000, "the coin toss");
            if (!ann.quiet) { if (tries < 25) continue; check(false, "Ann never won the coin toss"); }
            Thread.sleep(4500);
            JsonObject w = ben.waiting;
            check(w != null && w.has("first") && "Ann".equals(str(w, "name")), "Ben reads that Ann picks who goes first: " + w);
            ann.stopAt = null; ann.quiet = false; ann.answer(null);
            OnlineTests.waitFor(() -> ben.asked.get() > 0, 30000, "it goes on");
            for (JsonObject l : FriendsLinkTests.lines(ben)) if (l != w) check(!l.has("first") || l.get("first").equals(w.get("first")) && ben.asked.get() < 2, "said only then: " + l);
            return;
        }
    }
}
