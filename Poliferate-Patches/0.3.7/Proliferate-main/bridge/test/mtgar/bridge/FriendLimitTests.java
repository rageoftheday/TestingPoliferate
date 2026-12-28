// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 0.3.3: the host drops a friend's game messages over its limit (300 at once, 60 a second). The answer to the open question was
 * dropped without a word too, and the game stood still until the friend's page asked again after 10 quiet seconds.
 *   friendOverLimit   four times in one game an answer comes over the limit: the question comes once more within three seconds and the
 *                     game goes on; that costs no strike. Many messages over the limit: the connection is closed, as before.
 *   friendConcedesOverLimit  a friend concedes over the limit: that is heard, and the game ends.
 */
public class FriendLimitTests {
    static void friendOverLimit() throws Exception { play(false); }
    static void friendConcedesOverLimit() throws Exception { play(true); }

    static void play(boolean concede) throws Exception {
        Path tmp = Files.createTempDirectory("friend-limit"); Files.createDirectories(tmp.resolve("my-decks"));
        int ws = OnlineTests.freePort(), lan = OnlineTests.freePort();
        AppServer app = new AppServer(tmp.resolve("my-decks").toFile(), LiveTests.bridge.resolve("web"), ws); app.prefs = null; app.value.setRecords(tmp.resolve("rec.json"));
        app.configureOnline(lan, "127.0.0.1", ""); OnlineHost on = app.online();
        WebSocketClientChannel host = null; Friend gus = null;
        try {
            String code = on.host(OnlineTests.obj("{'name':'Hana','format':'commander','deck':{'random':true},'seats':[{'kind':'friend'}],'lan':true,'online':false}")).get("code").getAsString();
            String url = "ws://127.0.0.1:" + lan + "/r/" + code;
            OnlineTests.Ws lobby = OnlineTests.Ws.open(url);
            lobby.send(OnlineTests.obj("{'type':'hello','room':'" + code + "','name':'Gus','v':1}")); check(lobby.nextOfType("lobby", 20000) != null, "Gus is in the lobby");
            lobby.send(OnlineTests.obj("{'type':'deck','random':true}")); check(lobby.nextOfType("deckOk", 30000) != null, "Gus has a deck");
            lobby.send(OnlineTests.obj("{'type':'ready','ready':true}")); Thread.sleep(500);
            JsonObject st = on.start(new JsonObject()), s1 = lobby.nextOfType("start", 20000); check(st.has("ws") && s1 != null, "the game started: " + st);
            WebSocketClientChannel ht = host = new WebSocketClientChannel(st.get("ws").getAsString(), 1); RandomPolicy hana = new RandomPolicy(7);
            Thread t = new Thread(() -> { JsonObject m; while ((m = ht.receive()) != null) { JsonObject r = hana.onMessage(m); if (r != null && !r.has("concede")) ht.send(r); } }, "host-table"); t.setDaemon(true); t.start();
            Friend g = gus = new Friend(url, s1.get("token").getAsString());
            check(until(() -> g.asked.get() >= 2, 60000), "Gus is asked");
            OnlineHost.Session at = session(on); check(at != null, "the host knows Gus's connection");
            if (concede) {
                g.quiet = true; int now = g.asked.get(); check(until(() -> g.open > 0, 60000), "a question is open for Gus: " + now);
                budget(at, -1e6); g.ws.send("{\"seq\":" + g.open + ",\"concede\":true}");
                check(until(() -> g.over, 20000), "Gus conceded over the limit, and the game is over");
                return;
            }
            for (int i = 1; i <= 4; i++) {
                if (g.over && i > 2) break;   // a short game
                check(!g.over, "the game still runs before answer " + i);
                int twice = g.again.get(); long from = g.answered.get();
                budget(at, -1e6);   // nothing gets through until Gus has answered once
                long[] seen = { -1, 0 };   // Gus's last answer is half a second old: it came while nothing got through
                check(until(() -> { long a = g.answered.get(), t1 = System.currentTimeMillis(); if (a != seen[0]) { seen[0] = a; seen[1] = t1; } return a > from && t1 - seen[1] > 500 || g.over; }, 60000), i + ": Gus answers");
                budget(at, 60);
                check(until(() -> g.again.get() > twice || g.over, 8000), i + ": the question whose answer was over the limit came once more");
                long ms = g.waited; check(ms < 3000, i + ": it came soon, after " + ms + " ms");
                int now = g.asked.get(); check(until(() -> g.asked.get() > now || g.over, 60000), i + ": and the game goes on");
                System.out.println("  answer " + i + " over the limit: asked once more after " + ms + " ms, " + (g.answered.get() - from) + " answers since");
            }
            check(at.strikes == 0, "an answer that is asked for once more costs no strike: " + at.strikes);
            check(g.ws.closeCode < 0, "Gus is still connected");
            g.stop = true; budget(at, -1e6);
            for (int i = 0; i < 60 && g.ws.closeCode < 0; i++) try { g.ws.send("{\"seq\":1,\"choose\":[0]}"); } catch (RuntimeException e) { break; }
            check(g.ws.waitClosed(10000) && (g.ws.closeCode == 1008 || g.ws.closeCode == 1006), "a flood is still cut: " + g.ws.closeCode);
        } finally {
            if (gus != null) { gus.stop = true; try { gus.ws.abort(); } catch (RuntimeException e) { } }
            on.stopHosting("test over"); app.stop("test over");
        }
    }

    /** A friend's table that answers at once and never asks again by itself. */
    static class Friend {
        final OnlineTests.Ws ws; final RandomPolicy policy = new RandomPolicy(11); final AtomicInteger asked = new AtomicInteger(), again = new AtomicInteger(), answered = new AtomicInteger();
        volatile boolean over, stop, quiet; volatile long waited; volatile int open;
        Friend(String url, String token) {
            ws = OnlineTests.Ws.open(url); ws.send("{\"type\":\"join\",\"token\":\"" + token + "\"}");
            Thread t = new Thread(() -> { int last = -1; long at = 0; while (true) try {
                String s = ws.next(200); if (stop) { if (ws.closeCode >= 0) return; continue; } if (s == null) { if (ws.closeCode >= 0) return; continue; }
                JsonObject m = JsonParser.parseString(s).getAsJsonObject(); String type = ScriptPolicy.str(m, "type"); if (type.equals("gameOver")) over = true;
                if (!type.equals("decision")) continue;
                int seq = m.get("seq").getAsInt(); if (quiet) { open = seq; continue; } if (m.has("lastError")) { /* asked again because the answer was not valid */ } else if (seq == last) { waited = (System.nanoTime() - at) / 1000000; again.incrementAndGet(); } else asked.incrementAndGet();
                last = seq; at = System.nanoTime(); JsonObject r = policy.onMessage(m); if (r != null && !r.has("concede")) { ws.send(r); answered.incrementAndGet(); }
            } catch (InterruptedException | RuntimeException e) { return; } }, "friend-table"); t.setDaemon(true); t.start();
        }
    }

    static OnlineHost.Session session(OnlineHost on) throws Exception {
        var f = OnlineHost.class.getDeclaredField("room"); f.setAccessible(true); OnlineHost.Session last = null; OnlineHost.Room r = (OnlineHost.Room) f.get(on);
        synchronized (r.sessions) { for (OnlineHost.Session x : r.sessions) if ("game".equals(x.kind)) last = x; } return last;
    }
    static void budget(OnlineHost.Session s, double left) { synchronized (s.gameMessages) { s.gameMessages.tokens = left; s.gameMessages.last = System.nanoTime(); } }
    static boolean until(java.util.function.BooleanSupplier b, long ms) throws InterruptedException { long e = System.currentTimeMillis() + ms; while (System.currentTimeMillis() < e) { if (b.getAsBoolean()) return true; Thread.sleep(10); } return b.getAsBoolean(); }
    static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); }
}
