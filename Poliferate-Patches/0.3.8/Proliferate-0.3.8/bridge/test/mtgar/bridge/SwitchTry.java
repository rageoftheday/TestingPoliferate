// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Host switching with real apps in their own programs and a real relay on this computer (docs/MULTIPLAYER.md "Host switching"). Run in a folder with res.
 *   table RELAY SEED PEOPLE AIS OUT halt|quit TURN1 TURN2 TURN3    Hana hosts; at TURN1 her program ends (halt = the PC is off, quit = Proliferate is closed);
 *         Ben's takes over; she comes back; at TURN2 Ben's program ends and hers takes over; played on to TURN3 (0 = that part is left out)
 *   app WSPORT RELAY DECKS                                 one app, told what to do on its standard input
 */
public final class SwitchTry {
    static final PrintStream OUT = System.out;
    static JsonObject obj(String s) { return JsonParser.parseString(s.replace('\'', '"')).getAsJsonObject(); }
    static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k) == null ? "" : ScriptPolicy.str(o, k); }

    // ------------------------------------------------------------------ one app

    static void app(String[] a) throws Exception {
        PrintStream say = System.out;
        System.setOut(System.err);
        LiveGame.initForge();
        AppServer app = new AppServer(new java.io.File(a[3]), Path.of(a[4]), Integer.parseInt(a[1]));
        app.prefs = null;
        app.value.setRecords(Path.of(a[3]).resolve("rec.json"));
        app.configureOnline(Integer.parseInt(a[1]) + 1, "127.0.0.1", a[2]);
        OnlineHost on = app.online();
        java.util.TreeMap<Long, String> boards = new java.util.TreeMap<>();   // everything the rules know, at each question and turn: tick -> board
        long slow = Long.getLong("try.slow", 0);   // a copy that needs so long for each step
        GameTape.PRINTED = (x, b) -> { if (slow > 0 && x.reading()) try { Thread.sleep(slow); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } lastTape = x; synchronized (boards) { int i = b.indexOf(' '); boards.put(Long.parseLong(b.substring(0, i)), b.substring(i + 1)); } };
        long t = System.nanoTime();
        String build = HostSwitch.build();
        System.err.println("build id " + build + " in " + (System.nanoTime() - t) / 1_000_000 + " ms");
        say.println("@@{\"ready\":true}");
        BufferedReader in = new BufferedReader(new InputStreamReader(System.in));
        for (String l; (l = in.readLine()) != null; ) {
            String what = l.split(" ", 2)[0];
            JsonObject b = l.contains(" ") ? JsonParser.parseString(l.split(" ", 2)[1]).getAsJsonObject() : new JsonObject();
            JsonObject r;
            try {
                r = switch (what) {
                    case "host" -> on.host(b);
                    case "start" -> on.start(b);
                    case "lobby" -> on.hostView();
                    case "info" -> on.info();
                    case "heir" -> app.heir(b);
                    case "status" -> app.status();
                    case "memory" -> { System.gc(); System.gc(); Runtime x = Runtime.getRuntime(); JsonObject o = new JsonObject(); o.addProperty("mb", (x.totalMemory() - x.freeMemory()) >> 20); yield o; }
                    case "board" -> { synchronized (boards) { var x = b.has("from") ? boards.ceilingEntry(b.get("from").getAsLong()) : boards.lastEntry(); JsonObject o = new JsonObject(); JsonObject every = new JsonObject(); boards.forEach((k, v) -> every.addProperty(String.valueOf(k), v)); o.add("all", every); GameTape gt = lastTape; if (gt != null) { o.addProperty("entries", gt.size()); o.addProperty("heldMs", gt.heldMs); o.addProperty("shown", gt.seen); o.addProperty("packets", app.online().copyPackets()); o.addProperty("asked", app.online().relayAsked()); o.addProperty("liveFrom", gt.liveFrom); o.addProperty("liveTick", gt.liveTick); } if (x != null) { o.addProperty("tick", x.getKey()); o.addProperty("board", x.getValue()); } yield o; } }
                    case "copy" -> app.copyState();
                    case "halt" -> { Runtime.getRuntime().halt(9); yield null; }
                    case "quit" -> { app.closeRoom("The host closed Proliferate."); app.stop("The app was closed."); Runtime.getRuntime().halt(0); yield null; }
                    default -> obj("{'error':'?'}");
                };
            } catch (Throwable e) {
                e.printStackTrace();
                r = new JsonObject();
                r.addProperty("error", e.toString());
            }
            say.println("@@" + r);
        }
        Runtime.getRuntime().halt(0);
    }

    /** A line to the relay that can be cut. */
    static final class Line {
        final java.util.Set<java.net.Socket> open = java.util.concurrent.ConcurrentHashMap.newKeySet();
        volatile boolean cut;
        Line(int from, int to) throws Exception {
            java.net.ServerSocket s = new java.net.ServerSocket(from, 50, java.net.InetAddress.getByName("127.0.0.1"));
            go(() -> { while (true) { java.net.Socket a = s.accept(); if (cut) { a.close(); continue; } java.net.Socket b; try { b = new java.net.Socket("127.0.0.1", to); } catch (java.io.IOException e) { a.close(); continue; }   /* (no relay right now: only this attempt fails) */ open.add(a); open.add(b); pipe(a, b); pipe(b, a); } });
        }
        void cut(boolean on) throws Exception { cut = on; if (on) { for (java.net.Socket x : open) x.close(); open.clear(); } }
        /** try.lag = milliseconds there and back; try.hiccup = every 12 seconds nothing comes through for so long. */
        final int lag = Integer.getInteger("try.lag", 0) / 2, hiccup = Integer.getInteger("try.hiccup", 0);
        final long born = System.currentTimeMillis();
        private void pipe(java.net.Socket a, java.net.Socket b) {
            java.util.concurrent.LinkedBlockingQueue<Object[]> q = new java.util.concurrent.LinkedBlockingQueue<>();
            go(() -> { byte[] x = new byte[65536]; try { for (int n; (n = a.getInputStream().read(x)) >= 0; ) q.add(new Object[] {System.currentTimeMillis() + lag, java.util.Arrays.copyOf(x, n)}); } finally { q.add(new Object[] {0L, null}); } return null; });
            go(() -> {
                try {
                    for (Object[] o; (o = q.take())[1] != null; ) {
                        long now = System.currentTimeMillis(), wait = (Long) o[0] - now;
                        if (wait > 0) Thread.sleep(wait);
                        long in = (System.currentTimeMillis() - born) % 12_000;
                        if (hiccup > 0 && in < hiccup) Thread.sleep(hiccup - in);
                        b.getOutputStream().write((byte[]) o[1]);
                    }
                    return null;
                } finally { a.close(); b.close(); }
            });
        }
        private static void go(java.util.concurrent.Callable<?> c) { Thread t = new Thread(() -> { try { c.call(); } catch (Exception e) { /* cut */ } }); t.setDaemon(true); t.start(); }
    }

    static final class App {
        final Process p;
        final int ws;
        final LinkedBlockingQueue<JsonObject> got = new LinkedBlockingQueue<>();
        App(String name, int ws, String relay, Path out) throws Exception {
            this.ws = ws;
            Path decks = Files.createDirectories(out.resolve(name).resolve("my-decks"));
            List<String> c = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(), "-Xmx" + System.getProperty("app.xmx", "1300m")));
            for (String k : List.of("proliferate.hostSwitch", "proliferate.hostSwitch.gone", "proliferate.hostSwitch.freeMb", "proliferate.hostSwitch.heapMb", "proliferate.hostSwitch.next", "proliferate.hostSwitch.trace", "proliferate.hostSwitch.lowMb", "try.slow")) if (System.getProperty(k) != null) c.add("-D" + k + "=" + System.getProperty(k));
            c.addAll(List.of("-Djava.awt.headless=true", "-Dproliferate.online=on", "-Dio.netty.tryReflectionSetAccessible=true", "-Dfile.encoding=UTF-8", "-Dproliferate.data=" + out.resolve(name).resolve("data"), "-cp", System.getProperty("java.class.path"),
                    "mtgar.bridge.SwitchTry", "app", String.valueOf(ws), relay, decks.toString(), System.getProperty("app.web")));
            ProcessBuilder b = new ProcessBuilder(c);
            b.redirectError(ProcessBuilder.Redirect.appendTo(out.resolve(name + ".log").toFile()));
            p = b.start();
            Thread t = new Thread(() -> {
                try (BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream()))) {
                    for (String l; (l = r.readLine()) != null; ) if (l.startsWith("@@")) got.add(JsonParser.parseString(l.substring(2)).getAsJsonObject());
                } catch (Exception e) { /* gone */ }
            });
            t.setDaemon(true);
            t.start();
        }
        synchronized JsonObject ask(String what, JsonObject b) throws Exception {
            got.clear();
            p.outputWriter().write(what + (b == null ? "" : " " + b) + "\n");
            p.outputWriter().flush();
            if (what.equals("halt")) { p.waitFor(20, TimeUnit.SECONDS); return null; }
            if (what.equals("quit")) { p.waitFor(20, TimeUnit.SECONDS); return null; }
            JsonObject r = got.poll(60, TimeUnit.SECONDS);
            return r == null ? obj("{'error':'no answer'}") : r;
        }
        void ready() throws Exception { if (got.poll(120, TimeUnit.SECONDS) == null) throw new IllegalStateException("the app didn't start"); }
    }

    // ------------------------------------------------------------------ one person's page

    static volatile boolean over;
    static volatile GameTape lastTape;
    static volatile int turnNow, hold = Integer.MAX_VALUE;   // from this turn on nobody answers

    static final class Page {
        final String name;
        final FriendsSoak.Mind mind;
        final Random r;
        volatile String url, key = "", ticket = "";
        volatile int seat1;   // the host's own table: this port, no lobby
        volatile JsonObject state, over;
        volatile String runs = "", heirs = "-", ended = "";
        volatile long at;     // the last board or question
        volatile int answers, joins, errors;
        volatile boolean stop, here;
        private volatile Thread table;
        final String ask = java.util.UUID.randomUUID().toString();

        Page(String name, long seed) { this.name = name; mind = new FriendsSoak.Mind(seed); r = new Random(seed); }

        private long rest, pause;
        void lobby() {
            Thread t = new Thread(() -> {
                while (!stop && !SwitchTry.over) try {
                    OnlineTests.Ws w = OnlineTests.Ws.tryOpen(url);
                    if (w == null) { Thread.sleep(rest = Math.min(8000, Math.max(1000, rest * 2))); continue; }
                    rest = 0;
                    w.send(obj("{'type':'hello','room':'" + url.substring(url.length() - 6) + "','name':'" + name + "','v':1,'app':'" + Release.current() + "'" + (key.isEmpty() ? ",'ask':'" + ask + "'" : ",'key':'" + key + "'") + "}"));
                    int quiet = 0;   // half seconds
                    while (w.closeCode < 0 && !stop) {
                        String s = w.next(500);
                        if (s == null) { if (++quiet > 90) { w.ws.abort(); break; } continue; }
                        quiet = 0;
                        JsonObject m = JsonParser.parseString(s).getAsJsonObject();
                        switch (str(m, "type")) {
                            case "lobby" -> { key = str(m, "key"); last = m; }
                            case "start" -> { ticket = str(m, "token"); table(); }
                            case "refused", "closed", "error" -> { ended = "lobby: " + s; }
                            default -> { }
                        }
                    }
                    lobbyWs = null;
                } catch (InterruptedException e) { return; } catch (RuntimeException e) { OUT.println(name + " lobby: " + e); }
            }, name + "-lobby");
            t.setDaemon(true);
            t.start();
        }
        volatile JsonObject last;
        volatile OnlineTests.Ws lobbyWs;

        void send(JsonObject o) {   // (a line of its own is not needed: the lobby reads what comes on any of theirs)
            OnlineTests.Ws w = OnlineTests.Ws.open(url);
            w.send(obj("{'type':'hello','room':'" + url.substring(url.length() - 6) + "','name':'" + name + "','v':1,'app':'" + Release.current() + "','key':'" + key + "'}"));
            w.send(o);
        }

        synchronized void table() {
            if (table != null) return;
            table = new Thread(() -> {
                while (!stop && !SwitchTry.over) try {
                    OnlineTests.Ws w = OnlineTests.Ws.tryOpen(seat1 > 0 ? "ws://127.0.0.1:" + seat1 + "/" : url);
                    if (w == null) { here = false; Thread.sleep(pause = Math.min(8000, Math.max(1000, pause * 2))); continue; }   // (as the real page: the relay counts tries)
                    pause = 0;
                    w.send(seat1 > 0 ? obj("{'type':'join','seat':1}") : obj("{'type':'join','token':'" + ticket + "'}"));
                    play(w);
                    here = false;
                    Thread.sleep(300);
                } catch (InterruptedException e) { return; } catch (RuntimeException e) { OUT.println(name + " table: " + e); }
            }, name + "-table");
            table.setDaemon(true);
            table.start();
        }

        private void play(OnlineTests.Ws w) throws InterruptedException {
            JsonObject lastQ = null;
            boolean told = false;
            int quiet = 0;   // half seconds
            while (w.closeCode < 0 && !stop && !SwitchTry.over) {
                String s = w.next(500);
                if (s == null) {   // as the real page: nothing at all for 45 seconds means that the line is dead
                    if (seat1 == 0 && ++quiet > 90) { OUT.println(java.time.LocalTime.now() + " " + name + "'s line to the table is silent: connects again"); w.ws.abort(); return; }
                    continue;
                }
                quiet = 0;
                JsonObject m = JsonParser.parseString(s).getAsJsonObject();
                String type = str(m, "type");
                if (type.equals("hb")) { w.send(s); continue; }
                if (m.has("state") && m.get("state").isJsonObject()) {
                    state = m.getAsJsonObject("state");
                    at = System.currentTimeMillis();
                    if (!name.equals(str(state, "you"))) OUT.println("WRONG: " + name + " got the board of " + str(state, "you"));
                    if (state.has("turn")) turnNow = Math.max(turnNow, state.get("turn").getAsInt());
                }
                switch (type) {
                    case "welcome" -> { here = true; joins++; if (m.has("talk")) { JsonObject t = m.getAsJsonObject("talk"); runs = str(t, "runs"); if (t.has("heirs")) heirs = t.get("heirs").toString(); } }
                    case "waiting" -> mayAgain = true;
                    case "notice" -> notice = str(m, "text");
                    case "heirs" -> heirs = m.get("names").toString();
                    case "gameOver" -> { over = m; }
                    case "ended", "moved" -> { ended = s; if (type.equals("moved")) { url = str(m, "url"); key = str(m, "key"); seat1 = 0; } }
                    case "decision" -> { lastQ = m; errors = 0; at = System.currentTimeMillis(); answer(w, m, told); told = true; }
                    case "error" -> { if (lastQ != null && m.has("seq") && m.get("seq").equals(lastQ.get("seq")) && ++errors < 40) answer(w, lastQ, true); }
                    default -> { }
                }
            }
        }

        volatile long handAt;
        volatile boolean givesUp, mayAgain;
        volatile OnlineTests.Ws gameWs;
        void sayGame(String s) { gameWs.send(obj(s)); }
        volatile String notice = "";
        volatile boolean holding;   // a question is open here
        private void answer(OnlineTests.Ws w, JsonObject q, boolean told) throws InterruptedException {
            if (str(q, "kind").equals("mulligan") && handAt == 0) { handAt = System.currentTimeMillis(); Thread.sleep(Integer.getInteger("try.hand", 0)); }   // (so long everybody looks at the opening hand)
            while (turnNow >= hold && !stop && !SwitchTry.over && w.closeCode < 0) { holding = true; Thread.sleep(50); }
            holding = false;
            if (w.closeCode >= 0) return;   // (that line is gone: the question comes again on the next; a word sent into a line that just closes may wait for ever)
            if (r.nextInt(40) == 0) Thread.sleep(r.nextInt(1500));
            JsonObject a;
            gameWs = w;
            if (givesUp) { w.send(obj("{'concede':true}")); return; }
            try { a = mind.decide(q); } catch (RuntimeException e) { a = ScriptPolicy.choose(q, List.of(0)); }
            if (a == null || a.has("concede")) a = ScriptPolicy.choose(q, List.of(0));
            if (errors > 4) { List<Integer> l = new ArrayList<>(); for (int i = 0; i < (q.has("min") ? q.get("min").getAsInt() : 1); i++) l.add(i); a = ScriptPolicy.choose(q, l); }
            if (!told) a.add("smartStops", obj("{'enabled':true,'myStops':['MAIN1','MAIN2'],'theirStops':[],'stopWhenTargeted':true,'stopWhenAttacked':true,'aiPaceMs':0,'animSpeed':0}"));
            try { w.send(a); answers++; } catch (RuntimeException e) { /* asked again */ }
        }
    }

    // ------------------------------------------------------------------ the table

    static JsonObject deck(Random r, List<String> precons) { JsonObject o = new JsonObject(); o.addProperty("precon", precons.get(r.nextInt(precons.size()))); return o; }

    static String board(JsonObject s) {
        if (s == null) return "?";
        StringBuilder b = new StringBuilder("turn " + s.get("turn"));
        for (JsonElement e : s.getAsJsonArray("players")) { JsonObject p = e.getAsJsonObject(); b.append(" | ").append(str(p, "name")).append(' ').append(p.get("life")).append(" h").append(p.get("handSize")).append(" l").append(p.get("librarySize")).append(" b").append(p.has("battlefield") ? p.getAsJsonArray("battlefield").size() : 0); }
        return b.toString();
    }

    static boolean until(long ms, java.util.concurrent.Callable<Boolean> c) throws Exception {
        long end = System.currentTimeMillis() + ms;
        while (System.currentTimeMillis() < end) { if (c.call()) return true; Thread.sleep(200); }
        return false;
    }

    static void end(String how) { over = true; OUT.println(how); Runtime.getRuntime().halt(how.startsWith("OK") ? 0 : 1); }

    static void table(String[] a) throws Exception {
        String relay = a[1];
        long seed = Long.parseLong(a[2]);
        int people = Integer.parseInt(a[3]), ais = Integer.parseInt(a[4]), t1 = Integer.parseInt(a[7]), t2 = Integer.parseInt(a[8]), t3 = Integer.parseInt(a[9]);
        Path out = Files.createDirectories(Path.of(a[5]));
        String how = a[6];
        Random r = new Random(seed);
        List<String> precons = new ArrayList<>();
        for (String n : Files.readAllLines(Path.of(System.getProperty("app.precons")))) if (!n.isBlank()) precons.add(n.trim());
        int port = Integer.getInteger("app.port", 7950);
        int cut = Integer.getInteger("try.cut", 0);
        Line line = cut > 0 || Boolean.getBoolean("try.line") ? new Line(port + 35, Integer.parseInt(relay.substring(relay.lastIndexOf(':') + 1))) : null;   // her line, which can be cut
        App hana = new App("hana", port, line == null ? relay : "ws://127.0.0.1:" + (port + 35), out);
        hana.ready();
        App ben = new App("ben", port + 10, relay, out);
        ben.ready();
        App ann = Boolean.getBoolean("try.ann") ? new App("ann", port + 20, relay, out) : null;   // a second heir
        if (ann != null) ann.ready();
        JsonObject h = obj("{'name':'Hana','format':'commander','lan':false,'online':true,'houseRules':true}");
        // her own deck, as the app saves one: a plain list with its commander
        Path own = out.resolve("hana").resolve("my-decks").resolve("Own.txt");
        String list = System.getProperty("app.own", "");
        if (!list.isEmpty()) { Files.copy(Path.of(list), own, java.nio.file.StandardCopyOption.REPLACE_EXISTING); JsonObject f = new JsonObject(); f.addProperty("file", "Own.txt"); h.add("deck", f); }
        else h.add("deck", deck(r, precons));
        JsonArray seats = new JsonArray();
        for (int i = 1; i < people; i++) seats.add(obj("{'kind':'friend'}"));
        for (int i = 0; i < ais; i++) { JsonObject s = obj("{'kind':'ai'}"); s.add("deck", deck(r, precons)); seats.add(s); }
        h.add("seats", seats);
        JsonObject o = hana.ask("host", h);
        if (!o.has("code")) end("FAILED: no room: " + o);
        String code = str(o, "code");
        if (!until(20_000, () -> "ready".equals(str(hana.ask("lobby", null).getAsJsonObject("online"), "status")))) end("FAILED: the relay is not there");
        List<Page> all = new ArrayList<>();
        Page me = new Page("Hana", seed * 100);
        all.add(me);
        for (int i = 1; i < people; i++) {
            Page p = new Page(FriendsSoak.FRIENDS[i == 1 ? 1 : i == 2 ? 0 : i], seed * 100 + i);
            p.url = relay + "/g/" + code;
            p.lobby();
            long asked = System.currentTimeMillis();
            all.add(p);
            if (!until(60_000, () -> !p.key.isEmpty())) end("FAILED: " + p.name + " got no seat");
            OUT.println(p.name + " had a seat after " + (System.currentTimeMillis() - asked) + " ms");
            JsonObject d = obj("{'type':'deck'}");
            d.add("precon", deck(r, precons).get("precon"));
            p.send(d);
            JsonObject ready = obj("{'type':'ready','ready':true}");
            until(15_000, () -> { JsonObject l = hana.ask("lobby", null); for (JsonElement e : l.getAsJsonArray("seats")) if (p.name.equals(str(e.getAsJsonObject(), "name")) && e.getAsJsonObject().has("deck")) return true; return false; });
            p.send(ready);
        }
        Page b = all.get(1);
        OUT.println("lobby says copies: " + (b.last == null ? null : b.last.get("copies")));
        until(4_000, () -> false);
        long go = System.currentTimeMillis();
        o = hana.ask("start", obj("{'force':true}"));
        if (!o.has("ws")) end("FAILED: no start: " + o);
        me.seat1 = port;
        me.table();
        ben.ask("heir", heir(b));
        if (Boolean.getBoolean("try.hands")) {   // only: when does everybody see their hand, and when does turn 1 begin?
            if (!until(120_000, () -> turnNow >= 1)) end("FAILED: no turn 1 " + where(all));
            StringBuilder seen = new StringBuilder();
            for (Page p : all) seen.append(' ').append(p.name).append(' ').append(p.handAt - go);
            end("OK: hands seen after (ms):" + seen + "; turn 1 after " + (System.currentTimeMillis() - go) + " ms");
        }
        if (ann != null) { Thread.sleep(1500); ann.ask("heir", heir(all.get(2))); }
        OUT.println("seed " + seed + ": " + people + " people, " + ais + " AIs, room " + code + ": started");
        long began = System.currentTimeMillis();
        if (!until(t1 * 30_000L, () -> turnNow >= t1 || finished(all))) end("FAILED: stands still at turn " + turnNow + " " + where(all));
        if (finished(all)) end("OK (over before the switch)");
        JsonObject c = ben.ask("copy", null);
        OUT.println("turn " + turnNow + " after " + (System.currentTimeMillis() - began) / 1000 + " s; Ben's copy: " + c + "; the table reads: " + all.get(all.size() - 1).heirs + "; memory: hana " + hana.ask("memory", null).get("mb") + " MB, ben " + ben.ask("memory", null).get("mb") + " MB");
        if (ann != null) OUT.println("Ann's copy: " + ann.ask("copy", null));
        if (cut > 0) {
            Thread.sleep(Integer.getInteger("try.cutWait", 0) * 1000L);   // (the relay is changed in the meantime)
            OUT.println("before the cut the table reads: " + all.stream().filter(p -> p != me).map(p -> p.name + " " + p.heirs).collect(java.util.stream.Collectors.joining(", ")));
            long held0 = hana.ask("board", null).get("heldMs").getAsLong();
            line.cut(true);
            int e0 = hana.ask("board", null).get("entries").getAsInt(), a0 = me.answers;
            for (int i = 0; i < cut; i++) Thread.sleep(1000);
            int e1 = hana.ask("board", null).get("entries").getAsInt();
            OUT.println("her line was down for " + cut + " s: " + (me.answers - a0) + " answers of Hana's page, " + (e1 - e0) + " written down, turn " + turnNow + "; the page read: " + me.notice);
            line.cut(false);
            int from = turnNow;
            if (!until(90_000, () -> turnNow >= from + 4 || finished(all))) end("FAILED: stands still after the cut " + where(all));
            OUT.println("answers held while it was down: " + (hana.ask("board", null).get("heldMs").getAsLong() - held0) + " ms");
            end((me.runs.isEmpty() && b.runs.isEmpty() ? "OK" : "FAILED: it moved") + ": goes on at Hana's to turn " + turnNow + where(all));
        }
        if (Boolean.getBoolean("try.watch")) {
            for (int i = 0; i < Integer.getInteger("try.looks", 12) && !finished(all); i++) { Thread.sleep(5000); OUT.println(java.time.LocalTime.now().toString().substring(0, 8) + " turn " + turnNow + (me.here ? "" : ", Hana away") + (b.here ? "" : ", Ben away") + (all.get(all.size() - 1).here ? "" : ", " + all.get(all.size() - 1).name + " away") + "; Ben's copy: " + ben.ask("copy", null) + "; the table reads: " + b.heirs); }
            { JsonObject x9 = hana.ask("board", null); end("OK: watched to turn " + turnNow + "; answers waited " + x9.get("heldMs") + " ms in all, " + x9.get("entries") + " entries, the relay was asked " + x9.get("asked") + " times, " + x9.get("packets") + " packets to the copies; her page read: " + me.notice); }
        }
        change(all, b, me, hana, ben, how, ann == null || !Boolean.getBoolean("try.either") ? "Ben" : "Ben or Ann");
        if (Boolean.getBoolean("try.rematch")) {   // that game is given up, and the one whose app runs it starts the next: same people, and copies again
            until(120_000, () -> turnNow >= t1 + 3 || finished(all));
            for (Page p : all) if (p != b) p.givesUp = true;
            if (!until(120_000, () -> b.over != null)) end("FAILED: the game doesn't end " + where(all));
            if (!until(20_000, () -> b.mayAgain)) end("FAILED: Ben isn't asked about a rematch");
            for (Page p : all) { p.givesUp = false; p.over = null; p.state = null; }
            for (Page p : all) if (p != b && p.mayAgain) end("FAILED: " + p.name + " is asked about a rematch too");
            turnNow = 0;
            b.sayGame("{'type':'newGame'}");
            if (!until(180_000, () -> turnNow >= 5)) end("FAILED: no second game: turn " + turnNow + where(all));
            OUT.println("the next game runs at turn " + turnNow + "; the table reads: " + b.heirs + where(all));
            finish(all, 8);
        }
        if (t2 <= 0) { finish(all, t3); }
        if (ann != null) {   // Hana stays away; the new host drops out too
            until(Math.max(90_000L, (t2 - turnNow + 4) * 30_000L), () -> turnNow >= t2 || finished(all));
            if (finished(all)) end("OK (over before the second switch)");
            boolean isAnn = "Ann".equals(all.get(all.size() - 1).runs);
            App now = isAnn ? ann : ben, next = isAnn ? ben : ann;
            OUT.println("turn " + turnNow + "; the other copy: " + next.ask("copy", null) + "; the table reads: " + all.get(all.size() - 1).heirs);
            all.remove(me);
            change(all, isAnn ? b : all.get(1), isAnn ? all.get(1) : b, now, next, how, isAnn ? "Ben" : "Ann");
            finish(all, t3);
        }

        // Hana starts Proliferate again: her page finds the way back
        App hana2 = new App("hana", port, relay, out);
        hana2.ready();
        JsonObject back = hana2.ask("info", null).has("back") ? hana2.ask("info", null).getAsJsonObject("back") : null;
        if (back == null) end("FAILED: Hana's app knows no way back");
        me.seat1 = 0;
        me.url = str(back, "url");
        me.key = str(back, "key");
        me.stop = false;
        me.table = null;
        me.lobby();
        if (!until(60_000, () -> me.here && me.state != null)) end("FAILED: Hana doesn't get back to the table: " + me.ended);
        OUT.println("Hana is back at the table (as a friend), reads: runs " + me.runs + ", heirs " + me.heirs);
        hana2.ask("heir", heir(me));
        int from = turnNow;
        hold = Math.max(t2, from + 1);   // (test players are quick: without a stop the game is over before the copy has read it)
        if (!until(Math.max(90_000L, (t2 - from + 4) * 30_000L), () -> turnNow >= t2 || finished(all))) end("FAILED: stands still at turn " + turnNow + " after the first switch " + where(all));
        if (finished(all)) end("OK (over before the second switch)");
        if (!until(120_000, () -> { JsonObject s = hana2.ask("copy", null); return s.has("behind") && s.get("behind").getAsInt() < 5 && s.get("entries").getAsInt() > 10 || s.has("bad"); })) end("FAILED: Hana's copy doesn't get there: " + hana2.ask("copy", null) + where(all));
        OUT.println("turn " + turnNow + "; Hana's copy: " + hana2.ask("copy", null) + "; the table reads: " + all.get(all.size() - 1).heirs);
        change(all, me, b, ben, hana2, how, "Hana");
        finish(all, t3);
    }

    static JsonObject heir(Page p) { JsonObject o = new JsonObject(); o.addProperty("url", p.url); o.addProperty("key", p.key); return o; }
    static boolean finished(List<Page> all) { for (Page p : all) if (p.over != null) return true; return false; }
    static String where(List<Page> all) { StringBuilder b = new StringBuilder(); for (Page p : all) b.append("\n  ").append(p.name).append(p.here ? " here" : " away").append(", ").append(p.answers).append(" answers, ").append(p.ended).append(' ').append(board(p.state)); return b.toString(); }

    static void finish(List<Page> all, int t) throws Exception {
        int turn = Math.max(t, turnNow + 4);   // (always some turns after the last switch)
        int from = turnNow;
        if (!until(Math.max(90_000L, (turn - from + 4) * 30_000L), () -> turnNow >= turn || finished(all))) end("FAILED: stands still at turn " + turnNow + " after the switch " + where(all));
        int answers = 0;
        for (Page p : all) answers += p.answers;
        end("OK: played on to turn " + turnNow + (finished(all) ? " (won)" : "") + ", " + answers + " answers " + where(all));
    }

    /** gone's program ends; heir's page and everybody else's must be at the same game again. */
    static void change(List<Page> all, Page heir, Page gone, App app, App next, String how, String name) throws Exception {
        // everybody stops at the next turn, so that the boards before and after can be compared
        hold = turnNow + 1;
        until(60_000, () -> turnNow >= hold);
        Thread.sleep(2500);
        Page other = all.get(all.size() - 1) == gone ? heir : all.get(all.size() - 1);
        String before = board(other.state);
        JsonObject whole = app.ask("board", null);   // the open question's board: every zone of every player, the dice too
        for (Page p : all) { p.state = null; p.here = p == gone ? false : p.here; }
        boolean theirs = gone.holding;
        gone.stop = true;
        long t = System.currentTimeMillis();
        OUT.println(java.time.LocalTime.now() + " " + how + " at tick " + whole.get("tick"));
        app.ask(how, null);
        OUT.println(gone.name + "'s program is gone (" + how + ") at: " + before);
        if (!until(90_000, () -> { for (Page p : all) if (p != gone && (p.state == null || !p.here)) return false; return true; })) { OUT.println("copy: " + next.ask("copy", null)); end("FAILED: not everybody is back" + where(all)); }
        String after = board(other.state);
        OUT.println(name + "'s Proliferate runs the game " + (System.currentTimeMillis() - t) / 1000.0 + " s later, everybody is there: " + after);
        // (what the pages read may be further on by now: the AI plays on for whoever is gone. The rules' own board below is the check)
        JsonObject asked = new JsonObject();
        asked.add("from", whole.get("tick"));
        if (name.contains(" or ") && !next.ask("info", null).toString().contains("\"runs\"") && !name.startsWith(other.runs)) { OUT.println(other.runs + " was first"); hold = Integer.MAX_VALUE; return; }
        // 1. nothing that was answered is lost; 2. at the last moment both of them looked at before the AI took over, every zone is the same
        JsonObject now = next.ask("board", asked);
        for (int i = 0; i < 60 && !theirs && !now.has("board"); i++) {   // (it may still be on its way there: the AI plays that turn again)
            Thread.sleep(500);
            now = next.ask("board", asked);
        }
        long live = now.get("liveTick").getAsLong(), at = -1;
        JsonObject w = whole.getAsJsonObject("all"), n = now.getAsJsonObject("all");
        int both = 0, wrong = 0;
        for (String k : w.keySet()) if (Long.parseLong(k) <= live && n.has(k)) { both++; at = Math.max(at, Long.parseLong(k)); if (!w.get(k).equals(n.get(k))) wrong++; }
        int had = whole.get("entries").getAsInt(), got = now.get("liveFrom").getAsInt();
        boolean question = n.has(whole.get("tick").getAsString());
        boolean same = wrong == 0 && both > 0 && got >= had && (theirs || question && n.get(whole.get("tick").getAsString()).equals(w.get(whole.get("tick").getAsString())));
        OUT.println("answers and turns written down: " + had + " at the old host, " + got + " here; stopped at tick " + whole.get("tick") + ", goes on from " + live + "; whole boards compared up to there: " + both + " (last at " + at + "), different: " + wrong
                + "; the open question itself: " + (question && !theirs ? "asked again, " + (n.get(whole.get("tick").getAsString()).equals(w.get(whole.get("tick").getAsString())) ? "SAME" : "DIFFERENT") + " board" : theirs ? "was the missing player's, the AI answers" : "NOT asked again"));
        OUT.println("whole board, hidden zones and dice too: " + (same ? "SAME" : "DIFFERENT"));
        if (!same) end("FAILED: not the same game");
        if (!name.contains(other.runs) || other.runs.isEmpty()) OUT.println("WRONG: the page reads that " + other.runs + " runs the game");
        hold = Integer.MAX_VALUE;
    }

    public static void main(String[] a) throws Exception {
        if (a[0].equals("app")) app(a); else table(a);
        Runtime.getRuntime().halt(0);
    }
}
