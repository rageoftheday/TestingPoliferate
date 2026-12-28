// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 0.3.6 play with friends, the connection on the host's side. Everything over the wire, as a friend's page does it.
 *   friendSettings   what a friend sets at the table counts at once and with an answer; the host's Pause and things of the wrong kind don't
 *   relayKeepsClicks 1,000 messages at once from one friend: all arrive, in order, and the friend stays connected
 *   friendCutSeatWaits  the host cuts a friend's connection over the relay: the seat is "away" at once and its time runs
 *   friendDeckTypos  a deck list full of typos keeps nobody else waiting
 *   fourFriendsHome, fourFriendsOnline  a host and four friends, all behind one address, each in the lobby and at the table, one reloading
 *   friendComesBack  a friend is back in the seat with the browser's key, and on another device with the host's code; nobody else is
 *   relayRestart     the relay is gone for longer than a friend has to come back: same code, same seat, nobody conceded
 *   relayAfterRestart  friends who keep trying after a restart are not blocked; a link that died in silence is replaced
 *   hostCloses       friends read why the game ended, at home and online; the PC stays awake while they play, and not longer
 *   waitingHidesAnswers  "Waiting for ..." never says who could answer the spell on the stack
 *   friendGoesSilent a friend's phone dies without a goodbye, at home and online: the others know within 20 s, the seat waits; a gap of 9 s costs nothing
 *   hostPcSlept      a friend who was away when the host's PC fell asleep is not out the moment it wakes
 */
public class FriendsLinkTests {
    static void check(boolean ok, String what) { LiveTests.check(ok, what); }

    /** A host with a room (home network, and through a relay if asked) and friends in it. */
    static final class Party implements AutoCloseable {
        final Path tmp = Files.createTempDirectory("friends-link");
        final int ws = OnlineTests.freePort(), lan = OnlineTests.freePort(), relayPort = OnlineTests.freePort();
        final AppServer app;
        final OnlineHost on;
        Process relay;
        String code;
        final List<Friend> friends = new ArrayList<>();
        WebSocketClientChannel table;
        String tableUrl;
        final RandomPolicy hana = new RandomPolicy(7);

        Party(int friendSeats, int aiSeats, boolean online) throws Exception {
            Files.createDirectories(tmp.resolve("my-decks"));
            if (online) relay = OnlineTests.startRelay(relayPort);
            app = new AppServer(tmp.resolve("my-decks").toFile(), LiveTests.bridge.resolve("web"), ws);
            app.prefs = null;
            app.value.setRecords(tmp.resolve("rec.json"));
            app.configureOnline(lan, "127.0.0.1", online ? "ws://127.0.0.1:" + relayPort : "");
            on = app.online();
            StringBuilder seats = new StringBuilder();
            for (int i = 0; i < friendSeats; i++) seats.append(i > 0 ? "," : "").append("{'kind':'friend'}");
            for (int i = 0; i < aiSeats; i++) seats.append(",{'kind':'ai'}");
            JsonObject h = on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[" + seats + "],'lan':true,'online':" + online + "}"));
            check(h.has("code"), "hosting: " + h);
            code = h.get("code").getAsString();
            if (online) relayReady();
        }

        void relayReady() throws Exception {
            OnlineTests.waitFor(() -> "ready".equals(on.hostView().getAsJsonObject("online").get("status").getAsString()), 60000,
                    () -> "relay ready: " + on.hostView().getAsJsonObject("online"));
        }

        String url(boolean online) { return online ? "ws://127.0.0.1:" + relayPort + "/g/" + code : "ws://127.0.0.1:" + lan + "/r/" + code; }

        /** A friend says hello, picks a random precon and is ready. */
        Friend join(String name, boolean online) throws Exception {
            Friend f = new Friend(name, url(online));
            JsonObject lobby = f.hello("");
            check("lobby".equals(ScriptPolicy.str(lobby, "type")), name + " is in the lobby: " + lobby);
            f.key = ScriptPolicy.str(lobby, "key");
            f.lobby.send(OnlineTests.obj("{'type':'deck','random':true}"));
            check(f.lobby.nextOfType("deckOk", 30000) != null, name + " has a deck");
            f.lobby.send(OnlineTests.obj("{'type':'ready','ready':true}"));
            friends.add(f);
            return f;
        }

        volatile boolean hostPasses;
        volatile java.util.function.Predicate<JsonObject> hostStopAt;   // the host's table doesn't answer this question ...
        volatile JsonObject hostOpen;   // ... it is here

        /** The game starts: the host's table and every friend's, all answering by themselves. */
        void start() throws Exception {
            OnlineTests.waitFor(() -> { int n = 0; for (var s : on.hostView().getAsJsonArray("seats")) if (s.getAsJsonObject().has("id") && s.getAsJsonObject().get("ready").getAsBoolean()) n++; return n == friends.size(); },
                    15000, () -> "all friends are ready: " + on.hostView().getAsJsonArray("seats"));
            JsonObject st = on.start(new JsonObject());
            check(st.has("ws"), "the game started: " + st);
            tableUrl = st.get("ws").getAsString();
            WebSocketClientChannel ht = table = new WebSocketClientChannel(st.get("ws").getAsString(), 1);
            Thread t = new Thread(() -> { JsonObject m; while ((m = ht.receive()) != null) { if (hostStopAt != null && "decision".equals(ScriptPolicy.str(m, "type")) && hostStopAt.test(m)) { hostOpen = m; continue; } JsonObject r = hana.onMessage(m); if (hostPasses && r != null && "priority".equals(ScriptPolicy.str(m, "kind"))) onlyLands(m, r); if (r != null && !r.has("concede")) ht.send(r); } }, "host-table");
            t.setDaemon(true);
            t.start();
            for (Friend f : friends) {
                JsonObject s = f.lobby.nextOfType("start", 20000);
                check(s != null, f.name + " is told that the game starts");
                f.token = ScriptPolicy.str(s, "token");
                f.sit();
            }
        }

        long hostSawTimes(String what) { synchronized (hana.received()) { return hana.received().stream().filter(m -> m.toString().contains(what)).count(); } }
        boolean hostSaw(String what) {
            synchronized (hana.received()) { for (JsonObject m : hana.received()) if (m.toString().contains(what)) return true; }
            return false;
        }

        @Override
        public void close() throws Exception {
            for (Friend f : friends) f.stop = true;
            on.stopHosting("test over");
            app.stop("test over");
            if (relay != null) { relay.destroy(); relay.waitFor(5, TimeUnit.SECONDS); }
        }
    }

    /** One friend: a lobby connection and a table that answers by itself (not while "quiet"). */
    static final class Friend {
        final String name, url;
        final RandomPolicy policy;
        volatile OnlineTests.Ws lobby, ws;
        volatile String key = "", token = "";
        volatile boolean stop, quiet, over, rejoined;
        volatile boolean dead, oldPage;   // the phone is off but nobody was told: nothing is answered; oldPage = doesn't know "hb"
        volatile int beats;
        volatile boolean packs;   // this page reads packed messages
        volatile FriendPackTests.Unpack unpack;
        volatile boolean passes;   // plays only lands (random players tap and untap for minutes)
        volatile java.util.function.Predicate<JsonObject> stopAt;   // stops answering at this question
        volatile boolean smart;   // turns the smart stops on with every answer, as the page does (only then the game tells them)
        volatile JsonObject open, welcome, waiting, ended, board;   // board: the newest one
        volatile String error;
        final AtomicInteger asked = new AtomicInteger();
        final List<JsonObject> got = java.util.Collections.synchronizedList(new ArrayList<>());

        Friend(String name, String url) { this.name = name; this.url = url; this.policy = new RandomPolicy(name.hashCode()); }

        JsonObject hello(String more) throws Exception {
            lobby = OnlineTests.Ws.open(url);
            lobby.send(OnlineTests.obj("{'type':'hello','room':'" + url.substring(url.length() - 6) + "','name':'" + name + "','v':1" + (key.isEmpty() ? "" : ",'key':'" + key + "'") + more + "}"));
            String t = lobby.next(20000);
            return t == null ? new JsonObject() : JsonParser.parseString(t).getAsJsonObject();
        }

        void sit() throws Exception {
            OnlineTests.Ws w = ws = OnlineTests.Ws.open(url);
            if (packs) { var u = unpack = new FriendPackTests.Unpack(); w.unpack = b -> { try { return u.read(b); } catch (Exception | AssertionError e) { error = "unpack: " + e; return "{\"type\":\"broken\"}"; } }; }
            w.send("{\"type\":\"join\",\"token\":\"" + token + "\"" + (packs ? ",\"pack\":1" : "") + (oldPage ? "" : ",\"hb\":1") + "}");
            Thread t = new Thread(() -> {
                while (!stop && ws == w) try {
                    String s = w.next(200);
                    if (s == null) { if (w.closeCode >= 0) return; continue; }
                    JsonObject m = JsonParser.parseString(s).getAsJsonObject();
                    String type = ScriptPolicy.str(m, "type");
                    if (type.equals("hb")) { beats++; if (!dead) w.send(s); continue; }
                    if (dead) continue;
                    if (!type.equals("update")) got.add(m);
                    if (m.has("state") && m.get("state").isJsonObject()) board = m.getAsJsonObject("state");
                    switch (type) {
                        case "welcome" -> { welcome = m; rejoined = m.has("rejoined"); }
                        case "waitingFor" -> waiting = m;
                        case "gameOver" -> over = true;
                        case "ended" -> ended = m;
                        case "error" -> error = s;
                        default -> { }
                    }
                    if (!type.equals("decision")) continue;
                    asked.incrementAndGet();
                    open = m;
                    if (stopAt != null && stopAt.test(m)) quiet = true;
                    if (!quiet) answer(null);
                } catch (InterruptedException | RuntimeException e) { return; }
            }, "table-" + name);
            t.setDaemon(true);
            t.start();
        }

        /** Answers the open question, with these extra fields. */
        void answer(JsonObject extra) {
            JsonObject r = policy.onMessage(open);
            if (r == null) return;
            r.remove("concede");
            if (passes && "priority".equals(ScriptPolicy.str(open, "kind"))) onlyLands(open, r);
            if (smart) r.add("smartStops", OnlineTests.obj("{'enabled':true}"));
            if (extra != null) for (var e : extra.entrySet()) r.add(e.getKey(), e.getValue());
            ws.send(r);
        }

        /** The settings the game told this friend about last. */
        JsonObject stops() {
            JsonObject last = new JsonObject();
            synchronized (got) { for (JsonObject m : got) if (m.has("smartStops")) last = m.getAsJsonObject("smartStops"); }
            return last;
        }
    }

    /** Turns an answer to a priority question into "play a land", else "pass". */
    static void onlyLands(JsonObject question, JsonObject answer) {
        int pick = 0;
        var options = question.getAsJsonArray("options");
        for (int i = 0; i < options.size(); i++) if (ScriptPolicy.str(options.get(i).getAsJsonObject(), "label").startsWith("Play ")) pick = i;
        answer.add("choose", new com.google.gson.Gson().toJsonTree(new int[] {pick}));
    }

    static boolean on(JsonObject o, String k) { return o.has(k) && o.get(k).getAsBoolean(); }

    /** Fix 1: a friend's "settings" went nowhere, and what came inside an answer reached the game as it was. */
    static void friendSettings() throws Exception {
        try (Party p = new Party(1, 0, false)) {
            Friend g = p.join("Gus", false);
            g.smart = true;
            p.start();
            OnlineTests.waitFor(() -> g.stops().has("stopOnEveryOpponentSpell") || g.over, 90000, "Gus gets a question with his settings");
            check(!on(g.stops(), "stopOnEveryOpponentSpell"), "that stop is off at first");
            g.ws.send("{\"type\":\"settings\",\"smartStops\":{\"stopOnEveryOpponentSpell\":true}}");
            OnlineTests.waitFor(() -> on(g.stops(), "stopOnEveryOpponentSpell") || g.over, 60000, () -> "a friend's setting counts: " + g.stops());
            check(!g.over, "the game still runs");
            // many at once: none is lost, the newest counts
            for (int i = 0; i < 60; i++) g.ws.send("{\"type\":\"settings\",\"smartStops\":{\"stopBeforeMyTurn\":" + (i % 2 == 0) + ",\"stopWhenTargeted\":" + (i % 2 == 1) + "}}");
            g.ws.send("{\"type\":\"settings\",\"smartStops\":{\"stopWhenTargeted\":false}}");
            OnlineTests.waitFor(() -> !on(g.stops(), "stopBeforeMyTurn") && !on(g.stops(), "stopWhenTargeted") || g.over, 60000, () -> "61 settings at once, the last ones count: " + g.stops());
            // not a friend's: the host's Pause, Watch the AI; and things that would throw in the middle of the game
            g.quiet = true;
            int before = g.asked.get();
            g.answer(null);   // (the one that may be open)
            OnlineTests.waitFor(() -> g.asked.get() > before || g.over, 60000, "Gus is asked again");
            g.ws.send("{\"type\":\"settings\",\"smartStops\":{\"pause\":true,\"watch\":{\"paused\":true},\"myStops\":5,\"holdUp\":{\"a\":1},\"hold\":\"x\"}}");
            int now = g.asked.get();
            g.quiet = false;
            g.answer(OnlineTests.obj("{'type':null,'concede':[1,2],'autoPass':[{}],'gone':true,'smartStops':{'pause':true,'watch':{},'myStops':5,'theirStops':[[1]],'enabled':[1,2]}}"));
            OnlineTests.waitFor(() -> g.asked.get() > now + 3 || g.over, 60000, () -> "the game goes on after an answer with wrong parts: " + g.error);
            check(!p.hostSaw("\"paused\":true"), "a friend can't pause the host's game");
            check(p.app.status().get("running").getAsBoolean(), "the host's game is alive");
            check(g.ws.closeCode < 0, "Gus is still connected");
        }
    }

    /** Fix 2: the relay cut a friend off at the 121st quick message (over 40 a second), with the clicks that were on their way. */
    static void relayKeepsClicks() throws Exception {
        int port = OnlineTests.freePort(), n = 1000;
        Process relay = OnlineTests.startRelay(port);
        try {
            OnlineTests.Ws host = OnlineTests.Ws.open("ws://127.0.0.1:" + port + "/host");
            host.send("HCLK234:" + "k".repeat(24));
            check("KCLK234".equals(host.next(5000)), "the room is open");
            OnlineTests.Ws gus = OnlineTests.Ws.open("ws://127.0.0.1:" + port + "/g/CLK234");
            String id = host.next(5000).substring(1);
            long t0 = System.currentTimeMillis();
            Thread sends = new Thread(() -> { try { for (int i = 0; i < n; i++) gus.send("click" + i); } catch (RuntimeException e) { /* cut: seen below */ } }, "clicks");
            sends.start();
            for (int i = 0; i < n; i++) {
                String t = host.next(5000);
                check(("M" + id + ":click" + i).equals(t), "message " + i + " of " + n + " arrives, in order: " + t + " (closed: " + gus.closeCode + " " + gus.closeReason + ")");
            }
            check(gus.closeCode < 0, "the friend is still connected");
            System.out.println("  " + n + " messages at once: all there after " + (System.currentTimeMillis() - t0) + " ms");
        } finally {
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
    }

    static void friendCutSeatWaits() throws Exception {
        try (Party p = new Party(1, 0, true)) {
            Friend g = p.join("Gus", true);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            int before = g.asked.get();
            g.quiet = true;
            OnlineTests.waitFor(() -> g.asked.get() > before || g.over, 60000, "a question is open for Gus");
            check(!p.hostSaw("\"disconnected\":true"), "Gus is there");
            OnlineHost.Session at = FriendLimitTests.session(p.on);
            FriendLimitTests.budget(at, -1e6);
            for (int i = 0; i < 40 && g.ws.closeCode < 0; i++) try { g.ws.send("{\"type\":\"junk\"}"); } catch (RuntimeException e) { break; }
            check(g.ws.waitClosed(10000), "the host cut the connection");
            OnlineTests.waitFor(() -> p.hostSaw("\"disconnected\":true"), 5000, "the host's table hears that Gus is away");
            g.quiet = false;
            g.sit();
            OnlineTests.waitFor(() -> g.rejoined, 20000, () -> "Gus is back in his seat: " + g.error);
        }
    }

    static void friendGoesSilent() throws Exception { for (boolean online : new boolean[] {false, true}) goesSilent(online); }

    private static void goesSilent(boolean online) throws Exception {
        String how = online ? "online" : "at home";
        try (Party p = new Party(2, 0, online)) {
            Friend g = p.join("Gus", online), old = p.join("Olga", online);
            old.oldPage = true;
            p.hostPasses = g.passes = old.passes = true;
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2 && old.asked.get() >= 1 || g.over, 120000, "everybody plays");
            g.dead = true;   // no network for nine seconds
            Thread.sleep(9000);
            g.dead = false;
            Thread.sleep(3000);
            check(g.ws.closeCode < 0 && !p.hostSaw("\"disconnected\":true"), "a short gap costs nothing, " + how + " (" + g.ws.closeCode + ")");
            g.sit();   // (what came in the gap)
            OnlineTests.waitFor(() -> g.rejoined, 20000, () -> "Gus plays on: " + g.error);
            Thread.sleep(3000);
            old.waiting = null;
            long t0 = System.currentTimeMillis();
            g.dead = true;
            OnlineTests.waitFor(() -> old.waiting != null && on(old.waiting, "disconnected"), 40000, "the others hear within 40 s that Gus is gone, " + how);
            long ms = System.currentTimeMillis() - t0;
            System.out.println("  " + how + ": gone without a word, the others read it after " + ms / 1000.0 + " s: " + old.waiting);
            check(ms < 21000, "within about 20 s: " + ms);
            check(old.waiting.get("graceLeft").getAsInt() > 170, "his seat is kept, with the whole time: " + old.waiting);
            check(old.ws.closeCode < 0 && old.beats == 0, "an older page is not asked and not cut");
            g.dead = false;
            g.rejoined = false;
            g.sit();
            OnlineTests.waitFor(() -> g.rejoined, 20000, () -> "Gus is back in his seat: " + g.error);
        }
    }

    static void friendDeckTypos() throws Exception {
        try (Party p = new Party(2, 0, true)) {
            Friend a = new Friend("Ann", p.url(true)), b = new Friend("Ben", p.url(true));
            a.hello("");
            b.hello("");
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < 20; i++) list.append("1 Qwzx Vrlk ").append((char) ('a' + i)).append("jk Ptho\n");
            JsonObject d = new JsonObject();
            d.addProperty("type", "deck");
            d.addProperty("text", list.toString());
            long t0 = System.currentTimeMillis();
            a.lobby.send(d);
            Thread.sleep(200);
            b.lobby.send("{\"type\":\"chat\",\"text\":\"still there?\"}");
            check(b.lobby.nextOfType("chat", 120000) != null, "Ben's chat goes through");
            long chat = System.currentTimeMillis() - t0;
            check(a.lobby.nextOfType("deckError", 120000) != null, "Ann hears what is wrong with her list");
            long deck = System.currentTimeMillis() - t0;
            System.out.println("  Ben's message took " + chat + " ms, Ann's list " + deck + " ms");
            check(chat < deck / 2, "Ben does not wait for Ann's list: " + chat + " of " + deck + " ms");
        }
    }

    /** Fix 3: 12 connections per address: two friends in one house, each with a browser loading files, were the most. */
    static void fourFriendsHome() throws Exception {
        List<java.net.Socket> files = new ArrayList<>();
        try (Party p = new Party(4, 0, false)) {
            for (int i = 0; i < 24; i++) files.add(new java.net.Socket("127.0.0.1", p.lan));   // four browsers, six files each on their way
            List<OnlineTests.Ws> all = new ArrayList<>();
            for (int i = 0; i < 16; i++) {   // lobby and table of each, and all four reload at once
                OnlineTests.Ws w = OnlineTests.Ws.tryOpen(p.url(false));
                check(w != null, "connection " + (i + 1) + " of 16 opens");
                all.add(w);
            }
            for (int i = 16; i < 60; i++) { OnlineTests.Ws w = OnlineTests.Ws.tryOpen(p.url(false)); if (w == null) break; all.add(w); }
            check(all.size() <= 32, "one address still can't take them all: " + all.size());
            check(OnlineTests.httpStatus("http://127.0.0.1:" + p.lan + "/app/table/table.js", "GET") == 200, "files are still served");
            for (OnlineTests.Ws w : all) w.abort();
        } finally {
            for (java.net.Socket s : files) try { s.close(); } catch (java.io.IOException e) { /* closed */ }
        }
    }

    static void fourFriendsOnline() throws Exception {
        try (Party p = new Party(4, 0, true)) {
            for (String n : List.of("Ann", "Ben", "Cid", "Dot")) p.join(n, true);
            p.start();
            for (Friend f : p.friends) OnlineTests.waitFor(() -> f.welcome != null && f.asked.get() >= 1, 120000, () -> f.name + " is at the table and asked: " + f.error);
            Friend d = p.friends.get(3);   // a reload: lobby and table again, before the old ones are gone
            OnlineTests.Ws oldLobby = d.lobby, oldTable = d.ws;
            check("lobby".equals(ScriptPolicy.str(d.hello(""), "type")), "Dot's page is back in the room");
            d.sit();
            OnlineTests.waitFor(() -> d.rejoined, 20000, () -> "Dot has her seat back: " + d.error);
            check(oldLobby.waitClosed(5000) && oldTable.waitClosed(5000), "the old page's connections are closed");
            for (Friend f : p.friends) check(f.ws.closeCode < 0 && f.lobby.closeCode < 0, f.name + " is connected");
        }
    }

    /** What the host's own page asks (no Java call: an older build answers "no such route"). */
    static JsonObject host(Party p, String route, String key, String value) throws Exception {
        JsonObject b = new JsonObject();
        b.addProperty(key, value);
        HttpCall c = (HttpCall) java.lang.reflect.Proxy.newProxyInstance(HttpCall.class.getClassLoader(), new Class<?>[] {HttpCall.class},
                (x, m, a) -> m.getName().equals("getRequestBody") ? new java.io.ByteArrayInputStream(b.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)) : null);
        JsonObject o = p.on.api(c, "/api/online/" + route, "POST");
        return o == null ? new JsonObject() : o;
    }

    /** Fix 4. */
    static void friendComesBack() throws Exception {
        try (Party p = new Party(1, 0, false)) {
            Friend g = p.join("Gus", false);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            String oldKey = g.key, oldTicket = g.token;
            // the same browser: closed, opened again
            g.lobby.abort();
            g.ws.abort();
            check("lobby".equals(ScriptPolicy.str(g.hello(""), "type")), "the browser's key: back in the room");
            JsonObject s = g.lobby.nextOfType("start", 5000);
            check(s != null && s.get("token").getAsString().equals(g.token), "and told the seat again");
            g.sit();
            OnlineTests.waitFor(() -> g.rejoined && !g.over || g.over, 20000, "Gus is back");
            check(ScriptPolicy.str(g.welcome, "token").equals(g.token), "the table keeps the friend's own ticket");
            // another device: no key
            Friend phone = new Friend("Gus", p.url(false)), thief = new Friend("Gus", p.url(false));
            JsonObject no = phone.hello("");
            check("refused".equals(ScriptPolicy.str(no, "type")), "without the key nobody gets into a running game: " + no);
            String id = ScriptPolicy.str(OnlineTests.hostSeat(p.on, "Gus"), "id");
            JsonObject code = host(p, "back", "id", id);
            check(ScriptPolicy.str(code, "code").matches("[A-Z2-9]{6}"), "the host gets a code for that seat: " + code);
            JsonObject bad = thief.hello(",'back':'AAAAAA'");
            check("refused".equals(ScriptPolicy.str(bad, "type")) && on(bad, "back"), "a wrong code is refused: " + bad);
            JsonObject in = phone.hello(",'back':'" + ScriptPolicy.str(code, "code").toLowerCase() + "'");
            check("lobby".equals(ScriptPolicy.str(in, "type")) && ScriptPolicy.str(in, "name").equals("Gus"), "the code: Gus is in the room on his phone: " + in);
            phone.token = phone.lobby.nextOfType("start", 5000).get("token").getAsString();
            phone.sit();
            p.friends.add(phone);
            OnlineTests.waitFor(() -> phone.welcome != null, 20000, () -> "and has his seat: " + phone.error);
            check(phone.welcome.get("seat").getAsInt() == 2, "seat 2");
            OnlineTests.waitFor(() -> g.ws.closeCode == 4000 && g.lobby.closeCode == 4000, 5000, () -> "the old device is told: " + g.ws.closeCode + " " + g.lobby.closeCode);
            // the old device's key and ticket are worth nothing now; the code works once
            check(!phone.token.equals(oldTicket), "a new ticket");
            JsonObject again = thief.hello(",'key':'" + oldKey + "'"), twice = thief.hello(",'back':'" + ScriptPolicy.str(code, "code") + "'");
            check("refused".equals(ScriptPolicy.str(again, "type")) && "refused".equals(ScriptPolicy.str(twice, "type")), "the old key, the same code again: refused: " + again + twice);
            thief.token = oldTicket;
            thief.sit();
            OnlineTests.waitFor(() -> thief.error != null, 5000, "the old ticket joins nothing");
            check(phone.ws.closeCode < 0 && thief.welcome == null, "Gus keeps his seat");
            // guessing: ten wrong ones, then the right one is void too (the address waits as well: asked from the relay's side)
            String right = ScriptPolicy.str(host(p, "back", "id", id), "code");
            OnlineHost.Room r = room(p.on);
            for (int i = 0; i < 10; i++) guess(p.on, r, "QQQQQ" + (char) ('A' + i));
            check("refused".equals(guess(p.on, r, right)), "after ten wrong codes the right one is void");
            check("lobby".equals(guess(p.on, r, ScriptPolicy.str(host(p, "back", "id", id), "code"))), "a new one works");
        }
    }

    /** 0.3.8: a player who is away opens the link on another device: the host reads it at the table (the button for the code was gone once the AI had the seat). */
    static void friendWantsBack() throws Exception {
        try (Party p = new Party(1, 0, false)) {
            Friend g = p.join("Gus", false);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            check("refused".equals(ScriptPolicy.str(new Friend("Gus", p.url(false)).hello(""), "type")), "somebody with Gus' name while he is here: refused");
            Thread.sleep(500);
            check(!p.hostSaw("\"type\":\"wantsBack\""), "and the host is not bothered");
            g.lobby.abort();
            g.ws.abort();
            OnlineTests.waitFor(() -> { try { return room(p.on).guests.values().stream().allMatch(x -> x.lobby == null); } catch (Exception e) { return false; } }, 10000, "Gus is gone");
            check(on(new Friend("Zed", p.url(false)).hello(""), "back"), "somebody else: refused");
            check(!p.hostSaw("\"type\":\"wantsBack\""), "nobody of that name is missing: nothing is said");
            check(on(new Friend("gus", p.url(false)).hello(""), "back"), "Gus from his phone: a return code would help");
            OnlineTests.waitFor(() -> p.hostSaw("\"type\":\"wantsBack\",\"name\":\"Gus\",\"seat\":2"), 5000, "the host's table says so");
            long told = p.hostSawTimes("\"type\":\"wantsBack\"");
            for (int i = 0; i < 3; i++) check(on(new Friend("Gus", p.url(false)).hello(""), "back"), "again and again");
            Thread.sleep(700);
            check(told == 1 && p.hostSawTimes("\"type\":\"wantsBack\"") == 1, "said once in a minute");
        }
    }

    static OnlineHost.Room room(OnlineHost on) throws Exception {
        var f = OnlineHost.class.getDeclaredField("room");
        f.setAccessible(true);
        return (OnlineHost.Room) f.get(on);
    }

    /** A return code from a new connection "over the relay"; the type of the first answer. */
    static String guess(OnlineHost on, OnlineHost.Room r, String code) {
        String[] first = {null};
        OnlineHost.Session s = on.new Session(new OnlineHost.Conn() {
            @Override public void send(String t) { if (first[0] == null) first[0] = ScriptPolicy.str(JsonParser.parseString(t).getAsJsonObject(), "type"); }
            @Override public void close(int c, String why) { }
            @Override public String via() { return "online"; }
            @Override public String address() { return "relay"; }
        }, r);
        s.onText("{\"type\":\"hello\",\"room\":\"" + r.code + "\",\"name\":\"x\",\"v\":1,\"back\":\"" + code + "\"}");
        return first[0];
    }

    /** The running game's server, with less time to come back (3 minutes is long for a test). */
    static void grace(Party p, long seconds) throws Exception {
        ((WebSocketServer) server(p)).setGraceSeconds(seconds);
    }

    /** Fix 5. */
    static void relayRestart() throws Exception {
        try (Party p = new Party(1, 0, true)) {
            Friend g = p.join("Gus", true);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            g.quiet = true;
            int n = g.asked.get();
            OnlineTests.waitFor(() -> g.asked.get() > n || g.over, 60000, "a question is open for Gus");
            check(!g.over, "the game still runs");
            grace(p, 4);
            String code = p.code;
            p.relay.destroy();
            p.relay.waitFor(5, TimeUnit.SECONDS);
            check(g.ws.waitClosed(10000), "the relay is gone, and Gus with it");
            Thread.sleep(9000);
            check(p.app.status().get("running").getAsBoolean() && !p.hostSaw("\"type\":\"gameOver\""), "nobody conceded while the relay was away for twice the time a friend has");
            long t0 = System.currentTimeMillis();
            p.relay = OnlineTests.startRelay(p.relayPort);
            p.relayReady();
            System.out.println("  the room was open again " + (System.currentTimeMillis() - t0) + " ms after the relay's start");
            grace(p, 60);
            check(code.equals(p.on.hostView().get("code").getAsString()), "the same code");
            check("lobby".equals(ScriptPolicy.str(g.hello(""), "type")), "Gus is back in the room");
            g.quiet = false;
            int now = g.asked.get();
            g.sit();
            OnlineTests.waitFor(() -> g.rejoined, 20000, () -> "and in his seat: " + g.error);
            OnlineTests.waitFor(() -> g.asked.get() > now + 1 || g.over, 60000, "and plays on");
        }
    }

    /** 0.3.6: the host's line to the relay breaks for a moment, as it does now and then on the internet: the friend plays on within a second or so. */
    static void hostBlip() throws Exception {
        try (Party p = new Party(1, 0, true)) {
            Friend g = p.join("Gus", true);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            Thread.sleep(5500);   // (a line that breaks right after it opened is no blip)
            for (int i = 0; i < 2 && !g.over; i++) {
                g.quiet = true;
                int n = g.asked.get();
                OnlineTests.waitFor(() -> g.asked.get() > n || g.over, 60000, "a question is open for Gus");
                if (g.over) break;
                var rf = OnlineHost.class.getDeclaredField("room"); rf.setAccessible(true);
                OnlineHost.RelayLink link = ((OnlineHost.Room) rf.get(p.on)).relay;
                var wf = OnlineHost.RelayLink.class.getDeclaredField("ws"); wf.setAccessible(true);
                Net.WebSocket line = (Net.WebSocket) wf.get(link);
                long t0 = System.currentTimeMillis();
                line.abort();
                link.onError(line, new java.io.IOException("Received fatal alert: bad_record_mac"));
                check(g.ws.waitClosed(4000), "Gus hears of it");
                long gone = System.currentTimeMillis() - t0;
                check(g.ws.closeCode == 1012 && "host is back".equals(g.ws.closeReason), "only once the host is there again: " + g.ws.closeCode + " " + g.ws.closeReason);
                g.rejoined = false;
                g.quiet = false;
                int now = g.asked.get();
                g.sit();   // (the page: at once)
                OnlineTests.waitFor(() -> g.rejoined, 5000, () -> "back in his seat at the first try: " + g.error);
                System.out.println("  the host's line broke: back at the relay after " + gone + " ms, Gus in his seat after " + (System.currentTimeMillis() - t0) + " ms");
                check(gone < 2500, "back at once: " + gone + " ms");
                OnlineTests.waitFor(() -> g.asked.get() > now || g.over, 60000, "his question is asked again");
                Thread.sleep(5500);
            }
        }
    }

    static void relayAfterRestart() throws Exception {
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port);
        String base = "ws://127.0.0.1:" + port;
        try {
            for (int i = 0; i < 25; i++) check(OnlineTests.Ws.tryOpen(base + "/g/RST234") == null, "no such room yet");
            OnlineTests.Ws host = OnlineTests.Ws.tryOpen(base + "/host");
            check(host != null, "25 early tries later the same address is not blocked");
            host.send("HRST234:" + "k".repeat(24));
            check("KRST234".equals(host.next(5000)), "the host is back with its code");
            OnlineTests.Ws gus = OnlineTests.Ws.tryOpen(base + "/g/RST234");
            check(gus != null, "and the friend gets in");
            check(host.next(5000).startsWith("O"), "the host hears it");
            host.send("P");
            check("P".equals(host.next(5000)), "the relay says that it is there");
            OnlineTests.Ws again = OnlineTests.Ws.open(base + "/host");   // the host's old link died without a word
            again.send("HRST234:" + "k".repeat(24));
            check("KRST234".equals(again.next(5000)), "the host's new link takes the room over");
            check(gus.waitClosed(5000) && gus.closeCode == 1012 && "host is back".equals(gus.closeReason), "the friend connects again: the new link doesn't know him: " + gus.closeCode + " " + gus.closeReason);
        } finally {
            relay.destroy();
            relay.waitFor(5, TimeUnit.SECONDS);
        }
        // the host's end: a relay that takes the link and then says nothing any more
        java.util.concurrent.atomic.AtomicInteger links = new AtomicInteger();
        var pf = OnlineHost.class.getDeclaredField("PING_MS");   // (an older build has none)
        pf.setAccessible(true);
        long was = pf.getLong(null);
        pf.setLong(null, 300);
        int real = OnlineTests.freePort(), front = OnlineTests.freePort();
        Process r2 = OnlineTests.startRelay(real);
        boolean[] dead = {false};
        try (java.net.ServerSocket ss = new java.net.ServerSocket(front)) {
            Thread t = new Thread(() -> {
                while (true) try {
                    java.net.Socket a = ss.accept(), b = new java.net.Socket("127.0.0.1", real);
                    int nr = links.incrementAndGet();
                    for (java.net.Socket[] d : new java.net.Socket[][] {{a, b}, {b, a}}) {
                        Thread c = new Thread(() -> {
                            byte[] buf = new byte[65536];
                            try {
                                for (int k; (k = d[0].getInputStream().read(buf)) > 0; ) { if (dead[0] && nr == 1) continue; d[1].getOutputStream().write(buf, 0, k); d[1].getOutputStream().flush(); }
                            } catch (java.io.IOException e) { /* closed */ }
                        }, "wire");
                        c.setDaemon(true);
                        c.start();
                    }
                } catch (java.io.IOException e) { return; }
            }, "wires");
            t.setDaemon(true);
            t.start();
            Path tmp = Files.createTempDirectory("friends-dead");
            Files.createDirectories(tmp.resolve("my-decks"));
            AppServer app = new AppServer(tmp.resolve("my-decks").toFile(), LiveTests.bridge.resolve("web"), OnlineTests.freePort());
            app.prefs = null;
            app.configureOnline(OnlineTests.freePort(), "127.0.0.1", "ws://127.0.0.1:" + front);
            try {
                String code = app.online().host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[{'kind':'friend'}],'lan':false,'online':true}")).get("code").getAsString();
                OnlineTests.waitFor(() -> "ready".equals(app.online().hostView().getAsJsonObject("online").get("status").getAsString()), 20000, "the room is open");
                Thread.sleep(1000);
                check(links.get() == 1, "one link");
                dead[0] = true;
                OnlineTests.waitFor(() -> links.get() >= 2 && "ready".equals(app.online().hostView().getAsJsonObject("online").get("status").getAsString()), 20000, "a new link after the old one went silent");
                OnlineTests.waitFor(() -> OnlineTests.Ws.tryOpen("ws://127.0.0.1:" + real + "/g/" + code) != null, 5000, "friends get in with the same code");
            } finally {
                app.online().stopHosting("test over");
                app.stop("test over");
            }
        } finally {
            pf.setLong(null, was);
            r2.destroy();
            r2.waitFor(5, TimeUnit.SECONDS);
        }
    }

    /** Fix 6. */
    static void hostCloses() throws Exception {
        for (boolean online : new boolean[] {false, true}) try (Party p = new Party(1, 0, online)) {
            Friend g = p.join("Gus", online);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 1, 90000, "Gus plays");
            p.on.stopHosting("The host closed Proliferate.");
            JsonObject bye = g.lobby.nextOfType("closed", 5000);
            check(bye != null && bye.toString().contains("The host closed Proliferate."), "the room page says why: " + bye);
            OnlineTests.waitFor(() -> g.ended != null, 5000, () -> "the table is told that the game ended (close code " + g.ws.closeCode + ")");
            check("The host closed Proliferate.".equals(ScriptPolicy.str(g.ended, "reason")), "and why: " + g.ended);
        }
        var state = Class.forName("mtgar.bridge.KeepAwake").getDeclaredField("state");   // (an older build has none)
        state.setAccessible(true);
        try (Party p = new Party(1, 0, false)) {
            Friend g = p.join("Gus", false);
            check(p.app.status().has("friends"), "the host's page knows that a friend is here");
            p.start();
            g.quiet = true;
            OnlineTests.waitFor(() -> { try { return !Platform.WINDOWS || "awake".equals(state.get(null)); } catch (IllegalAccessException e) { return false; } }, 30000, "Windows took the request to stay awake");
        }
        OnlineTests.waitFor(() -> { try { return "off".equals(state.get(null)); } catch (IllegalAccessException e) { return false; } }, 15000, "the request ends with the game");
    }

    /** Fix 7: somebody else's turn, and Ann is asked whether she does something (who can't is never asked). What does Ben read? */
    static void waitingHidesAnswers() throws Exception {
        for (int tries = 1; ; tries++) try (Party p = new Party(2, 0, false)) {
            Friend ann = p.join("Ann", false), ben = p.join("Ben", false);
            p.hostPasses = ann.passes = ben.passes = true;
            ann.stopAt = m -> "priority".equals(ScriptPolicy.str(m, "kind")) && m.has("state") && m.getAsJsonObject("state").has("activePlayer")
                    && !"Ann".equals(ScriptPolicy.str(m.getAsJsonObject("state"), "activePlayer")) && ann.asked.get() > 5;
            p.start();
            OnlineTests.waitFor(() -> ann.quiet || ann.over || ben.over, 90000, "Ann can act in somebody else's turn");
            if (!ann.quiet && tries < 5) continue;   // (random players: the game was over first)
            check(ann.quiet, "Ann was asked in somebody else's turn");
            Thread.sleep(500);
            List<JsonObject> before = lines(ben);
            Thread.sleep(4000);
            List<JsonObject> after = lines(ben);
            System.out.println("  Ann answered " + (ann.asked.get() - 1) + " questions at once, Ben read " + before.size() + " lines; then: " + after.subList(before.size(), after.size()));
            for (JsonObject w : after) check(!w.has("kind"), "never what kind of question: " + w);
            check(before.stream().noneMatch(w -> "Ann".equals(ScriptPolicy.str(w, "name")) && !w.has("disconnected") && !w.has("first") /* (who starts: Ann won the toss) */ && w.has("for") && w.get("for").getAsInt() < 3), "quick answers show nothing: " + before);
            check(after.size() > before.size(), "a longer wait is told");
            JsonObject last = after.get(after.size() - 1);
            check("another player".equals(ScriptPolicy.str(last, "name")) && !last.has("seat"), "but not who holds an answer: " + last);
            // gone or not says nothing about it either: Ann's connection is told as such
            ann.ws.abort();
            OnlineTests.waitFor(() -> { List<JsonObject> l = lines(ben); JsonObject w = l.get(l.size() - 1); return w.has("disconnected") && "Ann".equals(ScriptPolicy.str(w, "name")); }, 5000, "Ben reads that Ann lost the connection");
            ann.stopAt = null;
            ann.quiet = false;
            ann.sit();
            OnlineTests.waitFor(() -> { List<JsonObject> l = lines(ben); return !l.get(l.size() - 1).has("disconnected"); }, 10000, "and that she is back");
            return;
        }
    }

    static List<JsonObject> lines(Friend f) {
        List<JsonObject> l = new ArrayList<>();
        synchronized (f.got) { for (JsonObject m : f.got) if ("waitingFor".equals(ScriptPolicy.str(m, "type"))) l.add(m); }
        return l;
    }

    /** Fix 6: ten minutes of sleep: the clock jumps, nothing ran. (Made by moving the server's times back.) */
    static void hostPcSlept() throws Exception {
        try (Party p = new Party(1, 0, false)) {
            Friend g = p.join("Gus", false);
            p.start();
            OnlineTests.waitFor(() -> g.asked.get() >= 2, 90000, "Gus plays");
            int n = g.asked.get();
            g.quiet = true;
            OnlineTests.waitFor(() -> g.asked.get() > n || g.over, 60000, "a question is open for Gus");
            g.ws.abort();
            Object server = server(p), seat = ((java.util.Map<?, ?>) field(server, "seats").get(server)).get(2);
            var away = field(seat, "disconnectedAt");
            OnlineTests.waitFor(() -> { try { return away.getLong(seat) > 0; } catch (IllegalAccessException e) { return false; } }, 5000, "Gus is away");
            try { var alive = field(server, "aliveAt"); synchronized (server) { alive.setLong(server, System.currentTimeMillis() - 600_000); away.setLong(seat, System.currentTimeMillis() - 600_000); } }
            catch (NoSuchFieldException e) { away.setLong(seat, System.currentTimeMillis() - 600_000); }   // (an older build)
            Thread.sleep(3000);
            check(p.app.status().get("running").getAsBoolean() && !p.hostSaw("\"type\":\"gameOver\""), "Gus is not out after the PC woke");
            g.quiet = false;
            g.sit();
            OnlineTests.waitFor(() -> g.rejoined, 20000, () -> "and takes his seat: " + g.error);
        }
    }

    static java.lang.reflect.Field field(Object o, String name) throws NoSuchFieldException {
        var f = o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    static Object server(Party p) throws Exception {
        Object g = field(p.app, "game").get(p.app);
        return field(g, "ws").get(g);
    }
}
