// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.LiveTests.check;
import static mtgar.bridge.OnlineTests.freePort;
import static mtgar.bridge.OnlineTests.hostSeat;
import static mtgar.bridge.OnlineTests.obj;
import static mtgar.bridge.OnlineTests.waitFor;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Random;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

/**
 * Play with friends when one friend's page sends nonsense (a broken page, an odd browser, somebody trying things): the room and the game go on for
 * everybody else. Registered in LiveTests: onlineJunk. -Djunk.seed=N for another run.
 */
final class OnlineJunkTests {
    private OnlineJunkTests() {}

    private static final String[] TYPES = { "", "deck", "ready", "chat", "ping", "settings", "resend", "nudge", "takeBack", "lookup", "join", "hello", "newGame", "xyz", "decision", "gone", "kick", "start" };
    private static final String[] FIELDS = { "seq", "type", "choice", "chosen", "ids", "index", "indices", "value", "number", "amount", "attackers", "blockers", "order", "pass", "yes", "ok", "text", "name",
            "commanders", "precon", "random", "ready", "ref", "token", "smartStops", "autoPass", "packStack", "concede", "standIn", "watch", "pause", "mode", "targets", "x", "undo", "keep" };

    private static JsonElement odd(Random r, int deep) {
        switch (r.nextInt(16)) {
            case 0: return JsonNull.INSTANCE;
            case 1: return new JsonPrimitive(-1);
            case 2: return new JsonPrimitive(Integer.MAX_VALUE);
            case 3: return new JsonPrimitive(1e300);
            case 4: return new JsonPrimitive("");
            case 5: return new JsonPrimitive("\u0000\ud83d\ude00 <b>'\"");
            case 6: return new JsonPrimitive("A".repeat(5000));
            case 7: return new JsonPrimitive(true);
            case 8: return new JsonPrimitive("99999999999999999999");
            case 9: return new JsonPrimitive(r.nextInt(400));
            case 10: { JsonArray a = new JsonArray(); for (int i = r.nextInt(5); i > 0; i--) a.add(new JsonPrimitive(r.nextInt(300) - 5)); return a; }
            case 11: { JsonArray a = new JsonArray(); if (deep > 0) for (int i = r.nextInt(4); i > 0; i--) a.add(odd(r, deep - 1)); return a; }
            case 12: { JsonObject o = new JsonObject(); if (deep > 0) for (int i = r.nextInt(4); i > 0; i--) o.add(FIELDS[r.nextInt(FIELDS.length)], odd(r, deep - 1)); return o; }
            case 13: return new JsonPrimitive(0.5);
            case 14: return new JsonPrimitive("NaN");
            default: return new JsonPrimitive(false);
        }
    }

    /** One nonsense message; real = a proper answer to spoil, or null. Never a true concede, leave or join. */
    private static String junk(Random r, JsonObject real) {
        int k = r.nextInt(12);
        if (k == 0) return List.of("", "{", "[]", "null", "\"x\"", "5", "{}", "{\"type\":5}", "{\"type\":null}", "{\"type\":[]}", "{\"type\":{}}", "\u0000", "[".repeat(9000), "{\"a\":".repeat(3000)).get(r.nextInt(14));
        JsonObject o = real != null && k < 9 ? real.deepCopy() : new JsonObject();
        if (k >= 9 || real == null) o.addProperty("type", TYPES[r.nextInt(TYPES.length)]);
        for (Map.Entry<String, JsonElement> e : List.copyOf(o.entrySet())) if (!e.getKey().equals("type") && r.nextInt(3) == 0 && !(e.getKey().equals("seq") && r.nextInt(3) > 0)) o.add(e.getKey(), odd(r, 2));
        for (int i = r.nextInt(3); i > 0; i--) o.add(FIELDS[r.nextInt(FIELDS.length)], odd(r, 2));
        if (o.has("concede")) o.add("concede", new JsonPrimitive("yes"));
        if (o.has("type") && o.get("type").isJsonPrimitive() && o.get("type").getAsString().equals("leave")) o.remove("type");
        return o.toString();
    }

    static void junk() throws Exception {
        long seed = Long.getLong("junk.seed", 5);
        Random r = new Random(seed);
        Path decks = Files.createDirectories(Files.createTempDirectory("proliferate-junk").resolve("my-decks"));
        int lan = freePort();
        AppServer app = new AppServer(decks.toFile(), LiveTests.bridge.resolve("web"), freePort());
        app.prefs = null;
        app.configureOnline(lan, "127.0.0.1", "");
        OnlineHost on = app.online();
        PrintStream was = System.err;
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        System.setErr(new PrintStream(said, true, StandardCharsets.UTF_8));
        try {
            JsonObject h = on.host(obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[{'kind':'friend'},{'kind':'friend'}],'lan':true,'online':false}"));
            String code = h.get("code").getAsString(), url = "ws://127.0.0.1:" + lan + "/r/" + code;

            // before anybody said hello
            for (int i = 0; i < 6; i++) { OnlineTests.Ws w = OnlineTests.Ws.tryOpen(url); if (w == null) break; for (int k = 0; k < 4 && w.closeCode < 0; k++) try { w.send(junk(r, null)); } catch (RuntimeException e) { break; } w.abort(); }

            OnlineTests.Ws nia = OnlineTests.Ws.open(url), gus = OnlineTests.Ws.open(url);
            nia.send(obj("{'type':'hello','room':'" + code + "','name':'Nia','v':1}"));
            gus.send(obj("{'type':'hello','room':'" + code + "','name':'Gus','v':1}"));
            check(nia.nextOfType("lobby", 5000) != null && gus.nextOfType("lobby", 5000) != null, "both friends are in the room");

            // the room: Nia's page sends nonsense, one of it a deck that is a web page on one line; Gus's deck must not wait for it
            for (String bad : List.of("1 " + "A".repeat(30000), "z y ".repeat(7500))) { JsonObject d = obj("{'type':'deck','name':'x'}"); d.addProperty("text", bad); nia.send(d); }
            check(nia.closeCode < 0, "a long line of junk is within the limits: " + nia.closeCode + " " + nia.closeReason);
            long t0 = System.nanoTime();
            gus.send(obj("{'type':'deck','random':true}"));
            check(gus.nextOfType("deckOk", 20000) != null, "Gus's deck is taken while Nia's page sends junk");
            long ms = (System.nanoTime() - t0) / 1000000;
            check(ms < 10000, "and he did not wait for it: " + ms + " ms");
            int sent = 0;
            for (int i = 0; i < 60 && nia.closeCode < 0; i++) { try { nia.send(junk(r, null)); sent++; } catch (RuntimeException e) { break; } Thread.sleep(25); }
            System.out.println("  lobby: " + sent + " odd messages; Nia's line " + (nia.closeCode < 0 ? "still open" : "closed with " + nia.closeCode + " " + nia.closeReason));
            gus.send(obj("{'type':'ping'}"));
            check(gus.nextOfType("pong", 5000) != null, "the room still answers Gus");
            if (hostSeat(on, "Nia") == null || nia.closeCode >= 0) {
                nia = OnlineTests.Ws.open(url);
                nia.send(obj("{'type':'hello','room':'" + code + "','name':'Nia','v':1}"));
                check(nia.nextOfType("lobby", 5000) != null, "and Nia gets back in with a good page");
            }
            Thread.sleep(3500);   // (decks: a few in a row, then one every few seconds)
            OnlineTests.Ws n = nia;
            String niaName = null;
            for (JsonElement s : on.hostView().getAsJsonArray("seats")) if ("friend".equals(ScriptPolicy.str(s.getAsJsonObject(), "kind")) && !"Gus".equals(ScriptPolicy.str(s.getAsJsonObject(), "name")) && s.getAsJsonObject().has("id")) niaName = ScriptPolicy.str(s.getAsJsonObject(), "name");
            check(niaName != null, "the host still sees both friends: " + on.hostView().get("seats"));
            for (int i = 0; i < 8; i++) { n.send(obj("{'type':'deck','random':true}")); if (n.nextOfType("deckOk", 4000) != null) break; }
            n.send(obj("{'type':'ready','ready':true}"));
            gus.send(obj("{'type':'ready','ready':true}"));
            waitFor(() -> { int k = 0; for (JsonElement s : on.hostView().getAsJsonArray("seats")) if ("friend".equals(ScriptPolicy.str(s.getAsJsonObject(), "kind")) && s.getAsJsonObject().has("ready") && s.getAsJsonObject().get("ready").getAsBoolean()) k++; return k == 2; }, 10000, "both friends ready");

            // the game: Nia's page sends nonsense before each of her answers
            JsonObject st = on.start(new JsonObject());
            check(st.has("ws"), "the game started: " + st);
            JsonObject s1 = n.nextOfType("start", 8000), s2 = gus.nextOfType("start", 8000);
            check(s1 != null && s2 != null, "both friends got their seats");
            RandomPolicy hostPolicy = new RandomPolicy(seed + 1);
            WebSocketClientChannel ht = new WebSocketClientChannel(st.get("ws").getAsString(), 1);
            Thread host = new Thread(() -> { JsonObject m; while ((m = ht.receive()) != null) { JsonObject a = hostPolicy.onMessage(m); if (a != null && !a.has("concede")) ht.send(a); } }, "junk-host");
            host.setDaemon(true);
            host.start();
            OnlineTests.Table tGus = new OnlineTests.Table("Gus", seed + 2);
            tGus.ws = OnlineTests.Ws.open(url);
            tGus.run();
            tGus.ws.send("{\"type\":\"join\",\"token\":\"" + s2.get("token").getAsString() + "\"}");
            String token = s1.get("token").getAsString();
            RandomPolicy hers = new RandomPolicy(seed + 3);
            OnlineTests.Ws w = OnlineTests.Ws.open(url);
            w.send("{\"type\":\"join\",\"token\":\"" + token + "\"}");
            int odd = 0, answers = 0, back = 0;
            long end = System.currentTimeMillis() + Long.getLong("junk.seconds", 40) * 1000, lastHeard = System.currentTimeMillis(), slowest = 0;
            JsonObject open = null;
            long since = 0;
            while (System.currentTimeMillis() < end && !tGus.gameOver && !tGus.ended) {
                if (w.closeCode >= 0) {
                    back++;
                    w = OnlineTests.Ws.open(url);
                    w.send("{\"type\":\"join\",\"token\":\"" + token + "\"}");
                    open = null;
                }
                String t = w.next(200);
                if (t == null) {
                    if (System.currentTimeMillis() - lastHeard > 8000 && open != null) { w.send("{\"type\":\"resend\"}"); lastHeard = System.currentTimeMillis(); }
                    continue;
                }
                lastHeard = System.currentTimeMillis();
                JsonObject m = JsonParser.parseString(t).getAsJsonObject();
                boolean question = "decision".equals(ScriptPolicy.str(m, "type"));
                JsonObject a = hers.onMessage(m);
                if (a == null || a.has("concede")) continue;
                if (question) { if (since > 0) slowest = Math.max(slowest, System.currentTimeMillis() - since); since = 0; open = m; }
                try {
                    if (r.nextInt(3) == 0) { w.send(junk(r, a)); odd++; }
                    w.send(a);
                    answers++;
                } catch (RuntimeException e) { /* the line was cut; opened again above */ }
            }
            int seen = hostPolicy.received().size(), mine = tGus.decisions, hersThen = answers;
            System.out.println("  game: " + odd + " odd messages between " + answers + " answers, line opened again " + back + " times, Gus decided " + mine + " times, over: " + tGus.gameOver);
            check(odd > 10 && answers > 20 && mine > 10, "the game went on for everybody (seed " + seed + "): " + odd + ", " + hersThen + ", " + mine);
            check(tGus.gameOver || app.status().toString().contains("Gus"), "the game is still there: " + app.status());
            if (!tGus.gameOver) { int b = tGus.decisions; OnlineTests.Ws x = w; Thread go = new Thread(() -> { try { while (true) { String t = x.next(300); if (t == null) { if (x.closeCode >= 0) return; continue; } JsonObject a = hers.onMessage(JsonParser.parseString(t).getAsJsonObject()); if (a != null && !a.has("concede")) x.send(a); } } catch (Exception e) { /* over */ } }, "junk-after"); go.setDaemon(true); go.start();
                x.send("{\"type\":\"resend\"}");
                waitFor(() -> tGus.decisions > b + 3 || tGus.gameOver, 30000, "and it plays on afterwards"); }
            check(tGus.leak == null, "nothing leaked: " + tGus.leak);
            check(seen > 0, "the host's table is alive");
        } finally {
            System.setErr(was);
            on.stopHosting("test over");
            app.stop("test over");
            String err = said.toString(StandardCharsets.UTF_8);
            java.util.TreeMap<String, Integer> kinds = new java.util.TreeMap<>();
            for (String l : err.split("\\R")) if (l.contains("Exception") || l.contains("Error")) kinds.merge(l.replaceAll("\\d+", "#").substring(0, Math.min(170, l.replaceAll("\\d+", "#").length())), 1, Integer::sum);
            kinds.forEach((k, v) -> System.out.println("  log " + v + " x " + k));
            Files.writeString(decks.resolveSibling("err.txt"), err);
            System.out.println("  " + decks.resolveSibling("err.txt"));
        }
    }
}
