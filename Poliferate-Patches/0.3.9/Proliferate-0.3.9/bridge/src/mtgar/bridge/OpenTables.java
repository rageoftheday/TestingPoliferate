// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.net.URI;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Which open tables there are, for the small card in the menus (common/opentable.js; docs/MULTIPLAYER.md "Somebody needs players").
 *
 * Somebody whose friends line is there anyway hears it on that line (Friends.listen). Everybody else gets a line that only listens (the relay's
 * ears.js): it says no name, no key and no friend code. It is there while a page asks (a window is open in front, the switch in Settings is on),
 * opens a while after the first question and never in a hurry again: the relay's requests of the day belong to the games. Nothing is ever said
 * about a relay that is away, full or older.
 */
final class OpenTables {
    /** One card in half an hour, whatever window shows it. */
    static final long CARD_MS = 30 * 60_000;
    /** A page asks every 15 seconds; so long after the last question the line stays (a look at another window costs no new one). */
    static long LEASE_MS = 10 * 60_000, FIRST_MS = 10_000, SPREAD_MS = 30_000, AGAIN_MS = 5 * 60_000, STEP_MS = 5_000;
    private static final long MAX_AGAIN = 60 * 60_000, PING_MS = 60_000;

    private final Net.Client http;
    private final Friends friends;
    private final Random rnd = new Random();
    private final Map<String, Long> seen = new HashMap<>();               // table -> since when we know it
    private JsonArray tables = new JsonArray();
    private Net.WebSocket ws;
    private boolean on, connecting, running, own;                         // own = we need our own line (the friends line isn't there)
    private String relay = "";
    private long askedAt, openedAt, heardAt, pingAt, nextTry, again;

    OpenTables(Net.Client http, Friends friends) { this.http = http; this.friends = friends; }

    /** A page asks. The tables as they are now, each with its age here ("ms"). */
    JsonArray listen(boolean want, String to) {
        long now = System.currentTimeMillis();
        JsonArray known = to == null || !want ? null : friends.listen(true), out = new JsonArray();
        if (known == null && !want) friends.listen(false);
        synchronized (this) {
            if (to != null && !to.equals(relay)) { drop(); relay = to; again = 0; nextTry = 0; }
            on = want && to != null;
            own = on && known == null;
            askedAt = now;
            if (!own) drop();
            else if (nextTry == 0) nextTry = now + FIRST_MS + (long) (rnd.nextDouble() * SPREAD_MS);   // (not everybody at once)
            if (on && !running) {
                running = true;
                Thread t = new Thread(this::run, "open-tables");
                t.setDaemon(true);
                t.start();
            }
            JsonArray all = !on ? out : known != null ? known : tables;
            Map<String, Long> still = new HashMap<>();
            for (JsonElement e : all) {
                if (!e.isJsonObject()) continue;
                JsonObject t = e.getAsJsonObject().deepCopy();
                String id = str(t, "id");
                if (id.isEmpty() || id.length() > 40 || friends.not(id, str(t, "by"))) continue;
                long since = seen.getOrDefault(id, now);
                still.put(id, since);
                t.remove("by");
                t.addProperty("name", OnlineHost.cleanName(str(t, "name"), "Somebody"));
                t.addProperty("ms", now - since);
                out.add(t);
            }
            seen.clear();
            seen.putAll(still);
        }
        return out;
    }

    private void run() {
        while (true) {
            boolean go = false, over = false;
            synchronized (this) {
                long now = System.currentTimeMillis();
                if (!on || now - askedAt > LEASE_MS) { on = own = running = false; over = true; drop(); }
                else if (ws != null) {
                    if (now - heardAt > 2 * PING_MS + 30_000) lost(ws);
                    else if (now - pingAt > PING_MS) { pingAt = now; ws.sendText("P").exceptionally(x -> null); }
                } else if (own && !connecting && nextTry > 0 && now >= nextTry) connecting = go = true;
            }
            if (over) { friends.listen(false); return; }
            if (go) connect();
            try { Thread.sleep(STEP_MS); } catch (InterruptedException e) { return; }
        }
    }

    private void connect() {
        String base;
        synchronized (this) { base = relay; }
        try {
            http.webSocket(URI.create(base + "/opentables"), Duration.ofSeconds(10), new Net.WsListener() {
                @Override public void onOpen(Net.WebSocket w) {
                    synchronized (OpenTables.this) {
                        connecting = false;
                        if (!own || ws != null || !base.equals(relay)) { w.abort(); return; }
                        ws = w;
                        openedAt = heardAt = pingAt = System.currentTimeMillis();
                    }
                }
                @Override public void onText(Net.WebSocket w, String t) {
                    synchronized (OpenTables.this) {
                        if (ws != w) return;
                        heardAt = System.currentTimeMillis();
                        if (t.equals("P") || t.length() > 16_384) return;
                        try {
                            JsonObject m = JsonParser.parseString(t).getAsJsonObject();
                            if ("tables".equals(str(m, "t"))) tables = m.getAsJsonArray("list");
                        } catch (RuntimeException e) { /* a newer relay */ }
                    }
                }
                @Override public void onClose(Net.WebSocket w, int code, String reason) { lost(w); }
                @Override public void onError(Net.WebSocket w, Throwable e) { lost(w); }
            }).whenComplete((w, e) -> { if (e != null) synchronized (this) { connecting = false; later(); } });
        } catch (RuntimeException e) { synchronized (this) { connecting = false; later(); } }
    }

    private synchronized void lost(Net.WebSocket w) {
        if (ws != w) return;
        w.abort();
        ws = null;
        tables = new JsonArray();
        if (System.currentTimeMillis() - openedAt > 10 * 60_000) again = 0;
        later();
    }

    /** 5, 10, 20, 40, then every 60 minutes, and never everybody at once: no relay, an older one and a full one are all the same to us. Hold this. */
    private void later() {
        again = again == 0 ? AGAIN_MS : Math.min(MAX_AGAIN, again * 2);
        nextTry = System.currentTimeMillis() + again / 2 + (long) (rnd.nextDouble() * again);
    }

    /** Not needed any more. Hold this. */
    private void drop() {
        Net.WebSocket w = ws;
        ws = null;
        tables = new JsonArray();
        if (w == null) return;
        nextTry = 0;
        w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "closed").exceptionally(t -> { w.abort(); return null; });
    }

    /** Is our own line there? (Tests.) */
    synchronized boolean line() { return ws != null; }

    private static String str(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
}
