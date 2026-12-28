// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonObject;

/**
 * Friends list and open tables (Friends.java, OnlineHost, tools/relay-cloudflare/src/friends.js), whole apps on one relay:
 *   friendsList     two apps: request by code, yes, who is there, invite and join, no thanks, remove, block, the line breaks, the app starts again
 *   openTables      four apps: find a game, knock, let in, only ready words, full, remove, block, started, the host leaves
 *   openBrackets    a table with a bracket: who asks is shown with commander and bracket, ready sentences, another deck, and what the deck at the table really is
 *   friendsKept     an invited friend at an open table: a seat is kept, no stranger takes it, the invite says the bracket; no, taken back, too late, gone: free again
 *   friendsAtTable  what must not happen at a table: a claimed friend code, a blocked one who stays or comes back, old talk shown to strangers, free words in deck
 *                   names, a seat promised for ever or taken by another, two tables at once; who has only the link of an open table is asked about too
 *   friendsKey      the key and the list outlive a busy file; requests taken back, refused, asked again; another relay; the names of names.json
 *   friendsOldRelay a relay without this part: the app says so, and rooms work as before
 *   oneAgainstOne   two people and no AI, through the relay, in Commander and in Constructed: whole games, then back to the room
 * friendsList, openTables, friendsKept, friendsAtTable and friendsKey need the Cloudflare relay: RELAY=cloudflare (and RELAY_NODE = node 22 or newer).
 */
public class FriendsListTests {
    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static boolean cloudflare() { return "cloudflare".equals(System.getenv("RELAY")); }

    /** One installed Proliferate with its own data folder. */
    static final class App implements AutoCloseable {
        final String name;
        final Path tmp;
        final int relay, lan = OnlineTests.freePort();
        AppServer app;
        OnlineHost on;

        App(String name, int relay) throws Exception {
            this.name = name;
            this.relay = relay;
            tmp = Files.createTempDirectory("friends-" + name);
            start();
        }

        void start() throws Exception {
            Files.createDirectories(tmp.resolve("my-decks"));
            app = new AppServer(tmp.resolve("my-decks").toFile(), LiveTests.bridge.resolve("web"), OnlineTests.freePort());
            app.prefs = null;
            app.value.setRecords(tmp.resolve("rec.json"));
            app.configureOnline(lan, "127.0.0.1", "ws://127.0.0.1:" + relay);
            on = app.online();
            on.friendsDir = tmp.resolve("friends");
        }

        JsonObject open() throws Exception {
            does("open", "{'name':'" + name + "'}");
            OnlineTests.waitFor(() -> "ready".equals(str(view(), "status")), 20000, () -> name + "'s line: " + view());
            return view();
        }

        JsonObject view() { try { return on.friends().api("", new JsonObject(), ""); } catch (RuntimeException e) { throw e; } }
        JsonObject ask(String what, String body) { return on.friendsApi(what, OnlineTests.obj(body)); }
        void does(String what, String body) { JsonObject r = ask(what, body); check(FriendSeatTests.ok(r), name + " " + what + ": " + r.get("error")); }
        String no(String what, String body) { JsonObject r = ask(what, body); check(!FriendSeatTests.ok(r), name + " " + what + " is refused: " + r); return str(r, "error"); }

        /** The entry of this name in one of the lists, or null. */
        JsonObject in(String list, String who) {
            for (var e : view().getAsJsonArray(list)) if (who.equals(str(e.getAsJsonObject(), "name"))) return e.getAsJsonObject();
            return null;
        }

        String state(String who) { JsonObject f = in("friends", who); return f == null ? "no friend" : str(f, "state"); }
        void sees(String who, String state) throws Exception { OnlineTests.waitFor(() -> state(who).equals(state), 15000, () -> name + " sees " + who + " " + state + ": " + view()); }
        JsonObject gets(String list, String who) throws Exception { OnlineTests.waitFor(() -> in(list, who) != null, 15000, () -> name + " has " + who + " in " + list + ": " + view()); return in(list, who); }
        void loses(String list, String who) throws Exception { OnlineTests.waitFor(() -> in(list, who) == null, 15000, () -> name + " has " + who + " no more in " + list + ": " + view()); }

        JsonObject host(String more) throws Exception {
            JsonObject h = on.host(OnlineTests.obj("{'name':'" + name + "','format':'commander','deck':{'random':true},'lan':false,'online':true," + more + "}"));
            check(FriendSeatTests.ok(h), name + " hosts: " + h);
            OnlineTests.waitFor(() -> "ready".equals(str(on.hostView().getAsJsonObject("online"), "status")), 30000, "the room is online");
            return on.hostView();
        }

        String url(String code) { return "ws://127.0.0.1:" + relay + "/g/" + code; }

        /** As the page does it: with the proof who I am, and with the pass if I was let in. */
        FriendsLinkTests.Friend join(String code, String pass) throws Exception {
            var f = new FriendsLinkTests.Friend(name, url(code));
            JsonObject l = f.hello(proof(code) + ",'pass':'" + pass + "'");
            check("lobby".equals(str(l, "type")), name + " is in the room: " + l);
            f.key = str(l, "key");
            return f;
        }

        /** The part of a hello that says who I am: signed for this room and this one join. */
        String proof(String code) {
            String ask = on.randomId(18), p = str(ask("proof", "{'room':'" + code + "','ask':'" + ask + "'}"), "proof");
            check(p.length() > 100, "a proof: " + p.length());
            return ",'ask':'" + ask + "','friend':'" + p + "'";
        }

        void quit() { if (on.hosting()) on.stopHosting("The host closed Proliferate."); on.friends().end(); app.stop("over"); }
        @Override public void close() { quit(); }
    }

    /** Two apps become friends. */
    private static void friends(App a, App b) throws Exception {
        a.does("add", "{'code':'" + Friends.show(str(b.view(), "code")).toLowerCase() + "'}");
        b.does("accept", "{'id':'" + str(b.gets("asks", a.name), "id") + "'}");
        a.sees(b.name, "online");
        b.sees(a.name, "online");
    }

    static void friendsList() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        try (App ann = new App("Ann", port); App ben = new App("Ben", port)) {
            JsonObject v = ann.open();
            String mine = str(v, "code");
            check(mine.matches("[A-HJ-NP-Z2-9]{12}"), "a friend code: " + mine);
            check(ann.no("add", "{'code':'" + mine + "'}").contains("your own"), "my own code");
            check(ann.no("add", "{'code':'K7QP'}").contains("12 letters"), "half a code: what one looks like");
            String key = Files.readString(ann.tmp.resolve("friends/key"));
            check(!v.toString().contains(key.substring(0, 40)) && !Files.readString(ann.tmp.resolve("friends/friends.json")).contains(key.substring(0, 40)), "the key stays in its own file");
            ben.open();
            friends(ann, ben);
            check(ann.view().getAsJsonArray("wants").isEmpty() && ben.view().getAsJsonArray("asks").isEmpty(), "nothing is open any more");
            check(ann.no("add", "{'code':'" + str(ben.view(), "code") + "'}").contains("already"), "already friends");
            ann.does("state", "{'playing':true}");
            ben.sees("Ann", "game");
            ann.does("state", "{'playing':false}");
            ben.sees("Ann", "online");

            // an invite into a room for friends only
            String annsBen = str(ann.in("friends", "Ben"), "id"), bensAnn = str(ben.in("friends", "Ann"), "id");
            check(ann.no("invite", "{'id':'" + annsBen + "'}").contains("Open a table"), "no room, no invite");
            JsonObject room = ann.host("'seats':[{'kind':'friend'},{'kind':'ai'}]");
            check(ben.view().getAsJsonArray("tables").isEmpty() && !ann.on.hostView().get("open").getAsBoolean(), "friends only is what a room is by itself");
            ann.does("invite", "{'id':'" + annsBen + "'}");
            JsonObject inv = ben.gets("invites", "Ann");
            check(str(inv, "code").equals(str(room, "code")) && inv.get("free").getAsInt() == 1 && "commander".equals(str(inv, "format")), "Ann invites Ben, one seat free: " + inv);
            check("sent".equals(str(ann.in("friends", "Ben"), "invited")), "Ann sees that it is on its way");
            check(ben.app.friendsNews().getAsJsonArray("invites").size() == 1, "every page of Ben's window hears of it (/api/status)");
            ben.does("answer", "{'id':'" + bensAnn + "','ok':false}");
            OnlineTests.waitFor(() -> "no".equals(str(ann.in("friends", "Ben"), "invited")), 5000, "Ben says no thanks");
            ann.does("invite", "{'id':'" + annsBen + "'}");
            String code = str(ben.gets("invites", "Ann"), "code");
            var seat = ben.join(code, "");
            check(str(OnlineTests.hostSeat(ann.on, "Ben"), "friend").equals(str(ben.view(), "code")), "Ann's room knows Ben's friend code");
            check(ann.no("invite", "{'id':'" + annsBen + "'}").contains("taken"), "the seat is taken");
            seat.lobby.send(OnlineTests.obj("{'type':'chat','text':'We talk as before'}"));
            OnlineTests.waitFor(() -> ann.on.hostView().getAsJsonArray("chat").toString().contains("We talk as before"), 5000, "free words among friends");
            ann.on.stopHosting("closed");
            ben.loses("invites", "Ann");

            // the line breaks; the app starts again; the list is kept, without anybody opening the page
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
            ann.sees("Ben", "offline");
            relay = OnlineTests.startRelay(port);
            ann.sees("Ben", "online");
            ben.sees("Ann", "online");
            String id = str(ann.view(), "code");
            ann.quit();
            ben.sees("Ann", "offline");
            check(ben.no("invite", "{'id':'" + bensAnn + "'}").contains("Open a table"), "no room there either");
            ben.host("'seats':[{'kind':'friend'}]");
            check(ben.no("invite", "{'id':'" + bensAnn + "'}").contains("Copy the link"), "not there: send the link");
            ben.on.stopHosting("closed");
            ann.start();
            check(ann.app.friendsNews() != null || Friends.used(ann.on.friendsDir), "the list is there");
            ann.on.friendsNews();
            ann.sees("Ben", "online");
            check(id.equals(str(ann.view(), "code")), "still the same person");

            // remove, no thanks, block
            ann.does("remove", "{'id':'" + annsBen + "'}");
            ben.loses("friends", "Ann");
            check(ann.in("friends", "Ben") == null, "gone on both sides");
            ann.does("add", "{'code':'" + str(ben.view(), "code") + "','name':'Ben'}");
            ben.does("refuse", "{'id':'" + str(ben.gets("asks", "Ann"), "id") + "'}");
            ann.loses("wants", "Ben");
            check(str(ann.view(), "note").contains("Ben did not take"), "Ann reads it: " + ann.view().get("note"));
            ann.does("add", "{'code':'" + str(ben.view(), "code") + "','name':'Ben'}");
            Thread.sleep(800);
            check(ben.view().getAsJsonArray("asks").isEmpty() && ann.in("wants", "Ben") != null, "Ben is not asked twice; and Ann can't tell from it whether he is there");
            ben.does("add", "{'code':'" + str(ann.view(), "code") + "'}");   // (her request is still open: friends at once, whatever he said before)
            ben.sees("Ann", "online");
            ann.sees("Ben", "online");
            ben.does("block", "{'id':'" + bensAnn + "'}");
            ann.sees("Ben", "offline");
            check(ben.in("friends", "Ann") == null && ben.in("blocked", "Ann") != null, "blocked: out of the list");
            ann.does("remove", "{'id':'" + annsBen + "'}");
            ann.does("add", "{'code':'" + str(ben.view(), "code") + "','name':'Ben'}");
            Thread.sleep(800);
            check(ben.view().getAsJsonArray("asks").isEmpty() && ann.in("wants", "Ben") != null, "a blocked one can't ask, and isn't told");
            JsonObject bens = ben.host("'seats':[{'kind':'friend'}]");
            JsonObject no = new FriendsLinkTests.Friend("Ann", ann.url(str(bens, "code"))).hello(ann.proof(str(bens, "code")));
            check("refused".equals(str(no, "type")), "nor come in with the code: " + no);
            ben.does("unblock", "{'code':'" + str(ann.view(), "code") + "'}");
            ben.gets("asks", "Ann");
            // and away while nobody needs the line (nobody in the list, page closed) is Friends.wanted(): see friendslist.check.mjs for the page
        } finally {
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    static void lookingForPlayers() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        java.util.List<String> wrote = new java.util.concurrent.CopyOnWriteArrayList<>();   // "POST text", "PATCH text", "DELETE"
        com.sun.net.httpserver.HttpServer discord = com.sun.net.httpserver.HttpServer.create(new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        discord.createContext("/", x -> {
            String b = new String(x.getRequestBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            wrote.add(x.getRequestMethod() + (b.isEmpty() ? "" : " " + com.google.gson.JsonParser.parseString(b).getAsJsonObject().getAsJsonArray("embeds").get(0).getAsJsonObject().get("description").getAsString()));
            byte[] a = "{\"id\":\"77\"}".getBytes();
            boolean del = x.getRequestMethod().equals("DELETE");
            x.sendResponseHeaders(del ? 204 : 200, del ? -1 : a.length);
            if (!del) x.getResponseBody().write(a);
            x.close();
        });
        discord.start();
        System.setProperty("relay.discord", "http://127.0.0.1:" + discord.getAddress().getPort() + "/api/webhooks/1/x");
        Process relay = null;
        try {
            relay = OnlineTests.startRelay(port);
            try (App hana = new App("Hana", port); App ben = new App("Ben", port)) {
                hana.open(); ben.open();
                OnlineTests.waitFor(() -> hana.view().has("seek"), 8000, "the relay offers it");
                // asked for with the table: it goes out as soon as the table is on the list
                String code = str(hana.host("'open':true,'bracket':2,'seats':[{'kind':'friend'},{'kind':'friend'}],'seek':{'on':true,'minutes':20,'talk':true}"), "code");
                OnlineTests.waitFor(() -> wrote.size() == 1 && "true".equals(str(hana.view().getAsJsonObject("seek"), "up")), 8000, () -> "the message: " + wrote + hana.view());
                check(wrote.get(0).contains("Hana is hosting a Bracket 2 game") && wrote.get(0).contains("2 of 3 seats open") && wrote.get(0).contains("voice room") && !wrote.get(0).contains(code), wrote.get(0));
                check(str(hana.on.hostView(), "talk").endsWith("/talk/" + code), "this table has a voice room");
                java.util.regex.Matcher m = java.util.regex.Pattern.compile("/t/([A-Z2-9]{16})\\)").matcher(wrote.get(0));
                check(m.find(), "the link");
                ben.does("peek", "{'table':'" + m.group(1) + "'}");
                OnlineTests.waitFor(() -> "Hana".equals(str(ben.view().getAsJsonObject("link"), "name")), 5000, () -> "what Ben sees: " + ben.view());
                ben.does("knock", "{'table':'" + m.group(1) + "'}");
                hana.does("let", "{'id':'" + str(hana.gets("knocks", "Ben"), "id") + "','ok':true}");
                OnlineTests.waitFor(() -> "in".equals(str(ben.view().getAsJsonObject("knock"), "state")), 5000, "Ben is let in");
                var b = ben.join(code, str(ben.view().getAsJsonObject("knock"), "pass"));
                OnlineTests.waitFor(() -> wrote.get(wrote.size() - 1).contains("1 of 3 seats open"), 8000, () -> "the seats follow: " + wrote);
                hana.does("seek", "{'on':false}");
                OnlineTests.waitFor(() -> wrote.get(wrote.size() - 1).equals("DELETE") && "stopped".equals(str(hana.view().getAsJsonObject("seek"), "why")), 8000, () -> "stopped: " + wrote + hana.view());
                Thread.sleep(400);
                hana.does("seek", "{'on':true,'minutes':20}");
                OnlineTests.waitFor(() -> "true".equals(str(hana.view().getAsJsonObject("seek"), "up")), 8000, "again");
                check(!hana.on.hostView().has("talk"), "without voice this time");
                hana.on.stopHosting("over");
                OnlineTests.waitFor(() -> wrote.get(wrote.size() - 1).equals("DELETE"), 8000, () -> "closed: " + wrote);
                // friends among themselves: nothing is ever written
                int n = wrote.size();
                hana.host("'seats':[{'kind':'friend'}],'seek':{'on':true,'minutes':5}");
                check(!FriendSeatTests.ok(hana.on.friendsApi("seek", OnlineTests.obj("{'on':true,'minutes':5}"))), "a table for friends can't look for strangers");
                Thread.sleep(1500);
                check(wrote.size() == n, "nothing written for friends: " + wrote);
                b.stop = true;
            }
        } finally { System.clearProperty("relay.discord"); if (relay != null) relay.destroy(); discord.stop(0); }
    }

    static void openTables() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        try (App hana = new App("Hana", port); App ben = new App("Ben", port); App cat = new App("Cat", port); App dan = new App("Dan", port)) {
            for (App a : new App[] {hana, ben, cat, dan}) a.open();
            for (App a : new App[] {ben, cat, dan}) { a.does("look", "{'on':true}"); check(a.view().getAsJsonArray("tables").isEmpty(), "nobody plays yet"); }
            check(!FriendSeatTests.ok(hana.on.host(OnlineTests.obj("{'name':'Hana','deck':{'random':true},'open':true,'online':true,'lan':false,'seats':[{'kind':'friend'},{'kind':'friend'},{'kind':'friend'},{'kind':'friend'}]}"))), "four people at most");
            JsonObject room = hana.host("'open':true,'bracket':3,'seats':[{'kind':'friend'},{'kind':'friend'}]");
            String code = str(room, "code");
            JsonObject t = ben.gets("tables", "Hana");
            check(t.get("people").getAsInt() == 3 && t.get("free").getAsInt() == 2 && t.get("bracket").getAsInt() == 3 && t.get("power").getAsInt() == 2 && "commander".equals(str(t, "format")), "the table on the list: " + t);
            check(!ben.view().toString().contains(code), "its code is not");
            check("true".equals(str(ben.view(), "looked")) && !hana.view().has("looked"), "who looks knows when the list has come: before that the page says that it looks");
            check(t.get("v").getAsInt() == OnlineHost.PROTOCOL, "the rules of its app: " + t);
            check(!hana.on.hostView().has("talk"), "no voice room with strangers");
            // Ben knocks and is let in; he gets no code before
            ben.does("knock", "{'table':'" + str(t, "id") + "'}");
            JsonObject at = hana.gets("knocks", "Ben");
            check("waiting".equals(str(ben.view().getAsJsonObject("knock"), "state")) && !ben.view().toString().contains(code), "Ben waits");
            hana.does("let", "{'id':'" + str(at, "id") + "','ok':true}");
            OnlineTests.waitFor(() -> "in".equals(str(ben.view().getAsJsonObject("knock"), "state")), 5000, "Ben is let in");
            JsonObject in = ben.view().getAsJsonObject("knock");
            check(code.equals(str(in, "code")), "with the code");
            var b = ben.join(code, str(in, "pass"));
            OnlineTests.waitFor(() -> cat.in("tables", "Hana") != null && cat.in("tables", "Hana").get("free").getAsInt() == 1, 5000, "one seat less on the list");
            JsonObject seat = OnlineTests.hostSeat(hana.on, "Ben");
            check(str(seat, "friend").equals(str(ben.view(), "code")) && seat.has("stranger"), "who he is, from the relay: " + seat);
            // only the ready words, no names of own decks
            b.lobby.send(OnlineTests.obj("{'type':'chat','text':'my address is ...'}"));
            check(b.lobby.nextOfType("notice", 5000) != null, "free words: told that there are only the ready ones");
            b.lobby.send(OnlineTests.obj("{'type':'chat','text':'Good game'}"));
            OnlineTests.waitFor(() -> hana.on.hostView().getAsJsonArray("chat").toString().contains("Good game"), 5000, "a ready one goes through");
            check(!hana.on.hostView().getAsJsonArray("chat").toString().contains("address") && !FriendSeatTests.ok(hana.on.hostChat("hello stranger")), "nothing free in either direction");
            JsonObject deck = new JsonObject();
            deck.addProperty("type", "deck");
            deck.addProperty("name", "call 555 1234");
            deck.addProperty("text", "Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain");
            b.lobby.send(deck);
            check(b.lobby.nextOfType("deckOk", 30000) != null, "Ben's own deck");
            check("Own deck".equals(str(OnlineTests.hostSeat(hana.on, "Ben"), "deck")) && str(OnlineTests.hostSeat(hana.on, "Ben"), "commander").contains("Krenko"), "its name is his own words: not shown; the commander is");
            // no to Cat; Dan takes the last seat; full = off the list
            cat.does("knock", "{'table':'" + str(t, "id") + "'}");
            hana.does("let", "{'id':'" + str(hana.gets("knocks", "Cat"), "id") + "','ok':false}");
            OnlineTests.waitFor(() -> "no".equals(str(cat.view().getAsJsonObject("knock"), "state")), 5000, "Cat hears no");
            dan.does("knock", "{'table':'" + str(t, "id") + "'}");
            hana.does("let", "{'id':'" + str(hana.gets("knocks", "Dan"), "id") + "','ok':true}");
            cat.loses("tables", "Hana");   // (promised: nobody else is let in meanwhile)
            var d = dan.join(code, str(dan.view().getAsJsonObject("knock"), "pass"));
            cat.loses("tables", "Hana");
            // removed: the seat is free again, on a new code
            check(FriendSeatTests.ok(hana.on.kick(str(OnlineTests.hostSeat(hana.on, "Dan"), "id"))), "Dan is removed");
            check(d.lobby.nextOfType("kicked", 5000) != null, "he is told");
            check(!code.equals(str(hana.on.hostView(), "code")), "the code he knows is worth nothing any more");
            check("refused".equals(str(new FriendsLinkTests.Friend("Dan", dan.url(code)).hello(""), "type")), "he can't come back with it");
            JsonObject again = cat.gets("tables", "Hana");
            check(b.lobby.closeCode < 0, "Ben noticed nothing");
            hana.does("block", "{'code':'" + str(dan.view(), "code") + "','name':'Dan'}");
            dan.loses("tables", "Hana");
            check(cat.in("tables", "Hana") != null, "for the others it is there");
            // the game starts: off the list
            b.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            OnlineTests.waitFor(() -> OnlineTests.hostSeat(hana.on, "Ben").get("ready").getAsBoolean(), 5000, "Ben is ready");
            cat.does("knock", "{'table':'" + str(again, "id") + "'}");
            hana.gets("knocks", "Cat");
            JsonObject st = hana.on.start(new JsonObject());
            check(st.has("ws"), "the game starts: " + st);
            cat.loses("tables", "Hana");
            OnlineTests.waitFor(() -> java.util.List.of("gone", "no").contains(str(cat.view().getAsJsonObject("knock"), "state")), 5000, () -> "Cat, who waited, hears it: " + cat.view().get("knock"));
            hana.app.stop("over");
            check(FriendSeatTests.ok(hana.on.again()), "back in the room");
            cat.gets("tables", "Hana");
            // the host closes the app: gone at once
            long now = System.currentTimeMillis();
            hana.quit();
            cat.loses("tables", "Hana");
            check(System.currentTimeMillis() - now < 4000, "at once");
        } finally {
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    static void friendsOldRelay() throws Exception {
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(false, port);
        try (App ann = new App("Ann", port)) {
            ann.does("open", "{'name':'Ann'}");
            OnlineTests.waitFor(() -> "old".equals(str(ann.view(), "status")), 20000, () -> "an older relay: the page can say so: " + ann.view());
            JsonObject r = ann.host("'open':true,'seats':[{'kind':'friend'}]");
            var g = new FriendsLinkTests.Friend("Gus", ann.url(str(r, "code")));
            check("waiting".equals(str(g.hello(""), "type")), "a table for anyone: with the link too the host is asked");
            ann.does("let", "{'id':'" + str(ann.on.hostView().getAsJsonArray("door").get(0).getAsJsonObject(), "id") + "','ok':true}");
            check(g.lobby.nextOfType("lobby", 5000) != null, "and lets them in, without any help from the relay");
            JsonObject r2 = ann.host("'open':false,'seats':[{'kind':'friend'},{'kind':'friend'}]");
            check("lobby".equals(str(new FriendsLinkTests.Friend("Ida", ann.url(str(r2, "code"))).hello(""), "type")), "for friends only: the room works as before, with the code");
        } finally {
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    private static JsonObject open(App h, int seats) throws Exception {
        return h.host("'open':true,'bracket':2,'seats':[" + String.join(",", java.util.Collections.nCopies(seats, "{'kind':'friend'}")) + "]");
    }

    /** Two decks in Ben's folder: 99 Mountains, and seven of the strongest cards there are. */
    private static final String LOW = "Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain", HIGH = "Commander\n1 Krenko, Mob Boss\n\nDeck\n1 The One Ring\n1 Chrome Mox\n1 Mana Vault\n1 Grim Monolith\n1 Jeska's Will\n1 Gamble\n1 Ancient Tomb\n92 Mountain";

    static void friendsKept() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        try (App ann = new App("Ann", port); App ben = new App("Ben", port); App kim = new App("Kim", port)) {
            ann.open(); kim.open();
            ben.does("open", "{'name':'Ben'}");
            OnlineTests.waitFor(() -> "ready".equals(str(ben.view(), "status")), 20000, "Ben's line");
            ann.does("add", "{'code':'" + str(ben.view(), "code") + "'}");
            ben.does("accept", "{'id':'" + str(ben.gets("asks", "Ann"), "id") + "'}");
            ann.sees("Ben", "online");
            String who = "{'id':'" + str(ann.in("friends", "Ben"), "id") + "'}";
            kim.does("look", "{'on':true}");
            String code = str(ann.host("'open':true,'bracket':2,'seats':[{'kind':'friend'},{'kind':'ai'}]"), "code");
            JsonObject t = kim.gets("tables", "Ann");
            check(!ann.on.hostView().has("kept") && ann.on.hostView().get("free").getAsInt() == 1, "one seat, free for anybody");
            // the last seat is Ben's while the invite is open
            ann.does("invite", who);
            JsonObject inv = ben.gets("invites", "Ann");
            check(inv.get("bracket").getAsInt() == 2 && inv.get("free").getAsInt() == 1 && inv.get("people").getAsInt() == 2, "the invite says what for: " + inv);
            JsonObject v = ann.on.hostView();
            check(v.get("free").getAsInt() == 0 && "[\"Ben\"]".equals(v.get("kept").toString()), "the seat is kept: " + v.get("free") + " " + v.get("kept"));
            kim.loses("tables", "Ann");
            var g = new FriendsLinkTests.Friend("Kim", ann.url(code));
            JsonObject no = g.hello("");
            check(!"lobby".equals(str(no, "type")), "a stranger with the link does not get it: " + no);
            ann.does("invite", who);                                      // (again: his own seat is no hindrance)
            ben.gets("invites", "Ann");
            // no thanks, taken back, the line is gone: free again, and the list hears it each time
            ben.does("answer", "{'id':'" + str(ben.in("invites", "Ann"), "id") + "','ok':false}");
            kim.gets("tables", "Ann");
            check("no".equals(str(ann.in("friends", "Ben"), "invited")) && ann.on.hostView().get("free").getAsInt() == 1, "no thanks: free again");
            ann.does("invite", who); kim.loses("tables", "Ann");
            ann.does("uninvite", who); kim.gets("tables", "Ann"); ben.loses("invites", "Ann");
            check(ann.in("friends", "Ben").get("invited") == null, "taken back");
            // the host's own line breaks: Ben's invite is gone, so no seat is kept for it
            ann.does("invite", who); kim.loses("tables", "Ann"); ben.gets("invites", "Ann");
            var line = Friends.class.getDeclaredField("ws"); line.setAccessible(true);
            var lost = Friends.class.getDeclaredMethod("lost", Net.WebSocket.class, int.class, String.class); lost.setAccessible(true);
            var ws = (Net.WebSocket) line.get(ann.on.friends());
            lost.invoke(ann.on.friends(), ws, 1006, "test"); ws.abort();
            ben.loses("invites", "Ann");
            OnlineTests.waitFor(() -> "ready".equals(str(ann.view(), "status")), 30000, "Ann's line is back");
            check(ann.on.hostView().get("free").getAsInt() == 1 && !ann.on.hostView().has("kept"), "free again after the line broke: " + ann.on.hostView().get("kept"));
            kim.gets("tables", "Ann"); ann.sees("Ben", "online");
            // yes: kept while he is on the way, and he comes in without asking
            ann.does("invite", who); ben.gets("invites", "Ann");
            ben.does("answer", "{'id':'" + str(ben.in("invites", "Ann"), "id") + "','ok':true}");
            OnlineTests.waitFor(() -> "coming".equals(str(ann.in("friends", "Ben"), "invited")), 5000, "he said yes");
            check(ann.on.hostView().get("free").getAsInt() == 0 && ann.on.hostView().has("kept"), "still his");
            var b = ben.join(code, "");
            v = ann.on.hostView();
            check(!v.has("kept") && v.get("free").getAsInt() == 0 && ann.in("friends", "Ben").get("invited") == null, "he sits there: " + v.get("seats"));
            JsonObject deck = OnlineTests.obj("{'type':'deck','name':'x'}");
            deck.addProperty("text", HIGH);
            b.lobby.send(deck);
            check(b.lobby.nextOfType("deckOk", 30000) != null, "his deck");
            check(OnlineTests.hostSeat(ann.on, "Ben").has("over"), "above the table: the same word as for everybody: " + OnlineTests.hostSeat(ann.on, "Ben"));
        } finally { relay.destroy(); }
    }

    static void openBrackets() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        try (App hana = new App("Hana", port); App ben = new App("Ben", port)) {
            Files.writeString(ben.tmp.resolve("my-decks/low.txt"), LOW);
            Files.writeString(ben.tmp.resolve("my-decks/high.txt"), HIGH);
            hana.open(); ben.open();
            ben.does("look", "{'on':true}");
            String code = str(hana.host("'open':true,'bracket':2,'seats':[{'kind':'friend'},{'kind':'friend'}]"), "code");
            JsonObject t = ben.gets("tables", "Hana");
            check(t.get("bracket").getAsInt() == 2 && t.get("power").getAsInt() == 1, "Bracket 2; an older app reads 'casual decks': " + t);
            ben.does("knock", "{'table':'" + str(t, "id") + "','deck':{'file':'high.txt'}}");
            JsonObject at = hana.gets("knocks", "Ben"), d = at.getAsJsonObject("deck"), mine = ben.view().getAsJsonObject("knock");
            int high = d.get("bracket").getAsInt();
            check(high >= 4 && d.toString().contains("Krenko, Mob Boss") && d.size() == 2 && at.has("words"), "the host sees bracket and commander: " + at);
            check(!hana.view().toString().contains("Mountain") && !hana.view().toString().contains("One Ring"), "and nothing of the list");
            check("Hana".equals(str(mine, "name")) && mine.get("bracket").getAsInt() == 2 && mine.get("people").getAsInt() == 3 && mine.getAsJsonObject("deck").equals(d), "Ben sees where he asks, and with what: " + mine);
            // the host's sentence, his answer, another deck
            ben.does("say", "{'n':1}");
            hana.does("say", "{'id':'" + str(at, "id") + "','n':9}");
            hana.does("say", "{'id':'" + str(at, "id") + "','n':1,'text':'free words'}");
            OnlineTests.waitFor(() -> ben.view().getAsJsonObject("knock").has("said"), 5000, "Ben reads it");
            JsonObject said = ben.view().getAsJsonObject("knock").getAsJsonObject("said");
            check(said.equals(OnlineTests.obj("{'n':1,'t':2,'d':" + high + "}")) && said.equals(hana.in("knocks", "Ben").getAsJsonObject("said")), "the same sentence on both sides: " + said);
            check(ben.on.friends().news().getAsJsonObject("hostSays").get("n").getAsInt() == 1, "also on the other pages");
            ben.does("say", "{'n':1}");
            OnlineTests.waitFor(() -> hana.in("knocks", "Ben").has("answer"), 5000, "his answer");
            ben.does("deck", "{'deck':{'file':'low.txt'}}");
            OnlineTests.waitFor(() -> hana.in("knocks", "Ben").has("changed"), 5000, "the other deck is there at once");
            int low = hana.in("knocks", "Ben").getAsJsonObject("deck").get("bracket").getAsInt();
            check(low <= 2 && !ben.view().toString().contains(code), "a deck that fits: " + low);
            // let in; then he brings the strong one: the host's app reckons it itself
            hana.does("let", "{'id':'" + str(at, "id") + "','ok':true}");
            OnlineTests.waitFor(() -> "in".equals(str(ben.view().getAsJsonObject("knock"), "state")), 5000, "Ben is let in");
            check(ben.no("deck", "{'deck':{'file':'low.txt'}}").contains("already"), "too late for another deck there");
            var b = ben.join(code, str(ben.view().getAsJsonObject("knock"), "pass"));
            for (String list : new String[] {LOW, HIGH}) {
                JsonObject deck = OnlineTests.obj("{'type':'deck','name':'x'}");
                deck.addProperty("text", list);
                b.lobby.send(deck);
                check(b.lobby.nextOfType("deckOk", 30000) != null, "the deck");
                JsonObject seat = OnlineTests.hostSeat(hana.on, "Ben");
                boolean strong = list.equals(HIGH);
                check(seat.get("bracket").getAsInt() == (strong ? high : low) && seat.has("over") == strong && seat.get("said").getAsInt() == low, "at the table: " + seat);
                if (strong) check(str(seat, "why").contains("Game Changer"), "and why: " + str(seat, "why"));
            }
            check(!b.lobby.nextOfType("lobby", 5000).toString().contains("\"why\""), "only the host is told");
        } finally {
            relay.destroy();
        }
    }

    private static JsonObject knock(App v, App h) throws Exception {
        v.does("look", "{'on':true}");
        v.does("knock", "{'table':'" + str(v.gets("tables", h.name), "id") + "'}");
        return h.gets("knocks", v.name);
    }

    /** v asks at h's table and is let in: {code, pass}. */
    private static JsonObject letIn(App v, App h) throws Exception {
        h.does("let", "{'id':'" + str(knock(v, h), "id") + "','ok':true}");
        OnlineTests.waitFor(() -> "in".equals(str(v.view().getAsJsonObject("knock"), "state")), 5000, "let in");
        return v.view().getAsJsonObject("knock");
    }

    private static FriendsLinkTests.Friend sit(App v, App h) throws Exception { JsonObject in = letIn(v, h); return v.join(str(in, "code"), str(in, "pass")); }

    /** The last lobby message somebody got. */
    private static String lastLobby(FriendsLinkTests.Friend f) throws Exception {
        String last = "";
        for (String t; (t = f.lobby.next(400)) != null; ) if (t.contains("\"lobby\"")) last = t;
        return last;
    }

    static void friendsAtTable() throws Exception {
        if (!cloudflare()) { System.out.println("  (needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        long was = OnlineHost.PASS_MS;
        try (App hana = new App("Hana", port); App ben = new App("Ben", port); App cat = new App("Cat", port); App kim = new App("Kim", port)) {
            for (App a : new App[] {hana, ben, cat, kim}) a.open();
            // somebody says he is Ben, with Ben's friend code, or with what Ben signed for another room
            friends(hana, ben);
            String bens = str(ben.view(), "code"), code = str(hana.host("'seats':[{'kind':'friend'},{'kind':'friend'}]"), "code");
            String other = ben.proof("ABC234"), ask = "a".repeat(20);
            for (String claim : new String[] {",'friend':'" + bens + "'", other, ",'ask':'" + ask + "','friend':'" + other.replaceAll(".*'friend':'|'$", "") + "'"}) {
                var liar = new FriendsLinkTests.Friend("Ben", cat.url(code));
                liar.hello(claim);
                JsonObject seat = OnlineTests.hostSeat(hana.on, "Ben");
                check(seat != null && !seat.has("friend"), "a claimed friend code counts for nothing: " + seat);
                check(!FriendSeatTests.ok(hana.ask("block", "{'guest':'" + str(seat, "id") + "'}")) && hana.in("friends", "Ben") != null, "blocking the liar doesn't hit the real Ben");
                liar.lobby.send(OnlineTests.obj("{'type':'leave'}"));
                OnlineTests.waitFor(() -> OnlineTests.hostSeat(hana.on, "Ben") == null, 5000, "the liar is gone");
            }
            var real = ben.join(code, "");
            check(bens.equals(str(OnlineTests.hostSeat(hana.on, "Ben"), "friend")), "the real one has proven it");

            // what friends said is not for strangers
            real.lobby.send(OnlineTests.obj("{'type':'chat','text':'my phone is 555 123 4567'}"));
            OnlineTests.waitFor(() -> hana.on.hostView().get("chat").toString().contains("555"), 5000, "friends talk");
            check(hana.on.tableTalk().get("free").getAsBoolean(), "at the table they may type as well");
            open(hana, 2);
            check(hana.on.tableTalk().toString().equals("{\"free\":false,\"said\":[]}"), "open to anyone: only the ready phrases at the table, and nothing of before: " + hana.on.tableTalk());
            check(lastLobby(real).contains("\"chat\":[]"), "the table is open to anyone: the talk is gone");
            // the page of an older app changes something without a word about open: the table stays as it is
            hana.host("'seats':[{'kind':'friend'},{'kind':'friend'}]");
            check(hana.on.hostView().get("open").getAsBoolean() && hana.on.hostView().get("bracket").getAsInt() == 2, "still open to anyone: " + hana.on.hostView());
            JsonObject in = letIn(cat, hana);
            var c = new FriendsLinkTests.Friend("Cat", cat.url(str(in, "code")));
            check(!c.hello(",'pass':'" + str(in, "pass") + "'").toString().contains("555"), "a stranger's first screen has nothing of it");

            // free words as the name of the AI's deck
            JsonObject d = OnlineTests.obj("{'type':'deck','forAi':true,'name':'WRITE ME 555','text':'Commander\\n1 Krenko, Mob Boss\\n\\nDeck\\n99 Mountain'}");
            c.lobby.send(d);
            check(c.lobby.nextOfType("deckOffered", 30000) != null, "Cat offers a deck");
            String cats = str(OnlineTests.hostSeat(hana.on, "Cat"), "id");
            Files.writeString(hana.tmp.resolve("my-decks/HANAS OWN WORDS.txt"), "Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain");
            hana.host("'open':true,'seats':[{'kind':'friend'},{'kind':'friend'},{'kind':'ai','deck':{'offered':'" + cats + "'}},{'kind':'ai','deck':{'file':'HANAS OWN WORDS.txt'}}]");
            String sees = lastLobby(real);
            check(sees.contains("A player's deck") && sees.contains("Krenko") && !sees.contains("WRITE ME") && !sees.contains("OWN WORDS"), "nobody reads the words, the commander is there: " + sees);
            check(!hana.on.hostView().toString().contains("WRITE ME") && hana.on.hostView().toString().contains("HANAS OWN WORDS"), "the host reads his own only");

            // blocked: out at once, and not back under another name with the code he knows
            String knows = str(hana.on.hostView(), "code");
            hana.does("block", "{'guest':'" + cats + "'}");
            check(c.lobby.nextOfType("kicked", 5000) != null && OnlineTests.hostSeat(hana.on, "Cat") == null && hana.in("blocked", "Cat") != null, "blocked: out of the room");
            check(!knows.equals(str(hana.on.hostView(), "code")), "on a new code");
            JsonObject back = new FriendsLinkTests.Friend("Nice Guy", cat.url(knows)).hello("");
            check("refused".equals(str(back, "type")), "the old one is worth nothing: " + back);
            OnlineTests.waitFor(() -> "ready".equals(str(hana.on.hostView().getAsJsonObject("online"), "status")), 15000, "online again");
            check(OnlineTests.hostSeat(hana.on, "Ben").get("connected").getAsBoolean(), "Ben noticed nothing");

            // with the link of an open table: the host is asked, a friend comes in at once
            String now = str(hana.on.hostView(), "code");
            var guy = new FriendsLinkTests.Friend("Nice Guy", kim.url(now));
            check("waiting".equals(str(guy.hello(""), "type")), "somebody with the link waits");
            JsonObject at = hana.on.hostView().getAsJsonArray("door").get(0).getAsJsonObject();
            check("Nice Guy".equals(str(at, "name")) && OnlineTests.hostSeat(hana.on, "Nice Guy") == null, "the host is asked: " + at);
            hana.does("let", "{'id':'" + str(at, "id") + "','ok':false}");
            check("refused".equals(str(guy.lobby.nextOfType("refused", 5000), "type")), "no");
            var guy2 = new FriendsLinkTests.Friend("Nice Guy", kim.url(now));
            guy2.hello("");
            guy2.lobby.ws.abort();
            OnlineTests.waitFor(() -> !hana.on.hostView().has("door"), 10000, "who goes away is not at the door any more");
            real.lobby.send(OnlineTests.obj("{'type':'leave'}"));
            OnlineTests.waitFor(() -> OnlineTests.hostSeat(hana.on, "Ben") == null, 5000, "Ben left");
            check(ben.join(now, "") != null, "a friend of the host needs no yes");
            hana.on.stopHosting("closed");

            // let in, never came: the seat and the place on the list are there again
            OnlineHost.PASS_MS = 1500;
            open(hana, 1);
            letIn(kim, hana);
            hana.does("unblock", "{'code':'" + str(cat.view(), "code") + "'}");
            cat.does("look", "{'on':true}");
            cat.loses("tables", "Hana");
            check(hana.on.hostView().get("free").getAsInt() == 0, "promised");
            cat.gets("tables", "Hana");
            OnlineHost.PASS_MS = was;
            // the promised seat is his: nobody with only the code takes it
            JsonObject kims = letIn(kim, hana);
            check("refused".equals(str(new FriendsLinkTests.Friend("Xeno", cat.url(str(kims, "code"))).hello(""), "type")), "the seat is promised");
            var k = kim.join(str(kims, "code"), str(kims, "pass"));
            // who waits while somebody is removed goes on waiting
            open(hana, 2);
            JsonObject cw = knock(cat, hana);
            check(FriendSeatTests.ok(hana.on.kick(str(OnlineTests.hostSeat(hana.on, "Kim"), "id"))), "Kim is removed");
            Thread.sleep(3000);
            check("waiting".equals(str(cat.view().getAsJsonObject("knock"), "state")) && hana.in("knocks", "Cat") != null, "Cat still waits: " + cat.view().get("knock"));
            // two tables: a host asks nowhere; who was let in and asks elsewhere gives the first seat back, sitting or not
            open(ben, 1);
            check(ben.no("knock", "{'table':'x'}").contains("your own"), "a host closes his own table first");
            hana.does("let", "{'id':'" + str(cw, "id") + "','ok':true}");
            OnlineTests.waitFor(() -> "in".equals(str(cat.view().getAsJsonObject("knock"), "state")), 5000, "Cat is in");
            var cs = cat.join(str(cat.view().getAsJsonObject("knock"), "code"), str(cat.view().getAsJsonObject("knock"), "pass"));
            knock(cat, ben);
            check(cs.lobby.nextOfType("closed", 5000) != null && OnlineTests.hostSeat(hana.on, "Cat") == null, "her seat at Hana's is free again");
        } finally {
            OnlineHost.PASS_MS = was;
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    /** What every page of the window asks for (GET /api/status) says the request; until Dec 25 it was only in /api/game/status, which no page reads for it. */
    static void pageHears(App a, String who) throws Exception {
        TesterServer s = new TesterServer(a.tmp.resolve("my-decks").toFile(), a.tmp.resolve("results").toFile(), LiveTests.bridge.resolve("web/tester.html").toFile());
        var f = TesterServer.class.getDeclaredField("app");
        f.setAccessible(true);
        f.set(s, a.app);
        int port = OnlineTests.freePort();
        s.start(port);
        String said = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://127.0.0.1:" + port + "/api/status")).build(),
                java.net.http.HttpResponse.BodyHandlers.ofString()).body();
        JsonObject people = com.google.gson.JsonParser.parseString(said).getAsJsonObject().getAsJsonObject("people");
        check(people != null && people.getAsJsonArray("asks").toString().contains(who), "every page hears that " + who + " asks: " + people);
    }

    static void friendsKey() throws Exception {
        JsonObject names = com.google.gson.JsonParser.parseString(Files.readString(LiveTests.bridge.resolveSibling("tools").resolve("relay-cloudflare/test/names.json"))).getAsJsonObject();
        for (var e : names.entrySet()) check(CleanNames.clean(e.getKey()).equals(e.getValue().getAsString()), "the name " + e.getKey() + " -> " + CleanNames.clean(e.getKey()));
        if (!cloudflare()) { System.out.println("  (the rest needs RELAY=cloudflare; not run)"); return; }
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        long knock = Friends.KNOCK_MS;
        try (App ann = new App("Ann", port); App ben = new App("Ben", port)) {
            ann.open();
            ben.open();
            String anns = str(ann.view(), "code"), bens = str(ben.view(), "code");
            // taken back: gone at the other one
            ann.does("add", "{'code':'" + bens + "'}");
            ben.gets("asks", "Ann");
            pageHears(ben, "Ann");
            ann.does("forget", "{'code':'" + bens + "'}");
            ben.loses("asks", "Ann");
            friends(ann, ben);
            // taken out of the list while away: he can be asked again
            String id = str(ann.in("friends", "Ben"), "id");
            ben.on.friends().end();
            ann.sees("Ben", "offline");
            ann.does("remove", "{'id':'" + id + "'}");
            ben.quit();
            ben.start();
            ben.open();
            check("offline".equals(ben.state("Ann")), "Ben doesn't know it");
            ben.does("add", "{'code':'" + anns + "'}");
            ann.does("accept", "{'id':'" + str(ann.gets("asks", "Ben"), "id") + "'}");
            ben.sees("Ann", "online");
            ann.sees("Ben", "online");
            check(ben.view().getAsJsonArray("friends").size() == 1 && ben.view().getAsJsonArray("wants").isEmpty(), "once in the list, nothing open");

            // the key's file and the list's are busy at the start: we stay who we are
            ann.quit();
            Path k = ann.tmp.resolve("friends/key"), l = ann.tmp.resolve("friends/friends.json");
            try (var ch = java.nio.channels.FileChannel.open(k, java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE); var lock = ch.lock();
                 var ch2 = java.nio.channels.FileChannel.open(l, java.nio.file.StandardOpenOption.READ, java.nio.file.StandardOpenOption.WRITE); var lock2 = ch2.lock()) {
                ann.start();
                check(ann.no("open", "{'name':'Ann'}").contains("tried again"), "says so");
            }
            ann.open();
            check(anns.equals(str(ann.view(), "code")), "the same friend code as before");
            ann.sees("Ben", "online");
            check(!Files.exists(ann.tmp.resolve("friends/key.bad")), "nothing was put aside");
            // a broken one is kept
            ann.quit();
            Files.writeString(k, "nonsense");
            ann.start();
            ann.open();
            check(!anns.equals(str(ann.view(), "code")) && Files.readString(ann.tmp.resolve("friends/key.bad")).equals("nonsense"), "a broken key: a new one, the old file is kept");

            // nobody answers at the door
            Friends.KNOCK_MS = 1500;
            open(ben, 1);
            knock(ann, ben);
            OnlineTests.waitFor(() -> "late".equals(str(ann.view().getAsJsonObject("knock"), "state")), 12000, () -> "no answer: " + ann.view().get("knock"));
            ben.loses("knocks", "Ann");

            // another relay is set while the first one still takes its time
            try (var slow = new java.net.ServerSocket(0)) {
                ann.does("open", "{'name':'Ann','relay':'ws://127.0.0.1:" + slow.getLocalPort() + "'}");
                Thread.sleep(500);
                ann.does("open", "{'name':'Ann','relay':'ws://127.0.0.1:" + port + "'}");
            }
            OnlineTests.waitFor(() -> { ann.on.friends().tick(); return "ready".equals(str(ann.view(), "status")); }, 20000, () -> "the line is there: " + ann.view().get("status"));
        } finally {
            Friends.KNOCK_MS = knock;
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    /** 1 against 1, no AI, through the relay: a whole game, back to the room, and a second one. */
    static void oneAgainstOne() throws Exception {
        for (boolean commander : new boolean[] {true, false}) {
            int port = OnlineTests.freePort();
            Process relay = OnlineTests.startRelay(port);
            try (App hana = new App("Hana", port)) {
                String[] list = commander ? new String[] {"Commander\n1 Krenko, Mob Boss\n\nDeck\n40 Mountain\n59 Mountain", "Commander\n1 Krenko, Mob Boss\n\nDeck\n99 Mountain"}
                        : new String[] {"Deck\n24 Mountain\n4 Raging Goblin\n4 Goblin Piker\n4 Shock\n4 Lightning Strike\n4 Hill Giant\n4 Fire Elemental\n4 Goblin Chieftain\n4 Lava Axe\n4 Volcanic Hammer",
                                "Deck\n24 Forest\n4 Grizzly Bears\n4 Llanowar Elves\n4 Centaur Courser\n4 Giant Growth\n4 Elvish Mystic\n4 Trained Armodon\n4 Spined Wurm\n4 Runeclaw Bear\n4 Garruk's Companion"};
                Files.writeString(hana.tmp.resolve("my-decks/Mine.txt"), list[0]);
                JsonObject h = hana.on.host(OnlineTests.obj("{'name':'Hana','format':'" + (commander ? "commander" : "constructed") + "','deck':{'file':'Mine.txt'},'lan':false,'online':true,'seats':[{'kind':'friend'}]}"));
                check(FriendSeatTests.ok(h), "the room: " + h);
                OnlineTests.waitFor(() -> "ready".equals(str(hana.on.hostView().getAsJsonObject("online"), "status")), 30000, "online");
                var gus = new FriendsLinkTests.Friend("Gus", hana.url(str(h, "code")));
                JsonObject l = gus.hello("");
                check(l.getAsJsonArray("seats").size() == 2 && !l.toString().contains("\"ai\""), "two seats, no AI: " + l);
                for (int game = 1; game <= 2; game++) {
                    boolean whole1 = game > 1;   // (the first Constructed game goes to its own end)
                    JsonObject deck = new JsonObject();
                    deck.addProperty("type", "deck");
                    deck.addProperty("name", "Gus's deck");
                    deck.addProperty("text", list[1]);
                    gus.lobby.in.clear();
                    gus.lobby.send(deck);
                    check(gus.lobby.nextOfType("deckOk", 30000) != null, "his deck");
                    gus.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
                    OnlineTests.waitFor(() -> OnlineTests.hostSeat(hana.on, "Gus").get("ready").getAsBoolean(), 5000, "ready");
                    JsonObject st = hana.on.start(new JsonObject());
                    check(st.has("ws") && st.getAsJsonArray("players").size() == 2, "a game of two: " + st);
                    RandomPolicy mine = new RandomPolicy(5 + game);
                    WebSocketClientChannel table = new WebSocketClientChannel(st.get("ws").getAsString(), 1);
                    Thread t = new Thread(() -> { JsonObject m; while ((m = table.receive()) != null) { JsonObject r = mine.onMessage(m); if (r != null && !r.has("concede")) table.send(r); } }, "hana");
                    t.setDaemon(true);
                    t.start();
                    gus.over = false;
                    gus.token = str(gus.lobby.nextOfType("start", 20000), "token");
                    int before = gus.asked.get();
                    gus.sit();
                    OnlineTests.waitFor(() -> gus.over || gus.asked.get() - before > (commander || whole1 ? 40 : 5000), 200000, () -> "the game goes on: " + gus.asked.get() + " " + gus.error);
                    int asked = gus.asked.get() - before;
                    boolean whole = gus.over;
                    if (!whole) {   // (long: one of them gives up, as people do)
                        gus.quiet = true;
                        Thread.sleep(300);
                        gus.ws.send("{\"concede\":true}");
                        OnlineTests.waitFor(() -> gus.over, 30000, "Gus gives up: the game is over for both");
                        gus.quiet = false;
                    }
                    OnlineTests.waitFor(() -> "over".equals(str(hana.app.status(), "status")), 10000, "over for the host");
                    System.out.println("  " + (commander ? "Commander" : "Constructed") + " game " + game + ": Gus was asked " + asked + " times" + (whole ? ", played to the end" : ", then gave up") + "; winners " + hana.app.status().get("winners"));
                    gus.stop = true;
                    check(FriendSeatTests.ok(hana.on.again()), "back in the room");
                    Thread.sleep(300);
                    gus.stop = false;
                }
            } finally {
                relay.destroy();
                relay.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }
}
