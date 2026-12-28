// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

/**
 * Play with friends, over and over, without anybody watching: random tables of 2 to 5 (host, friends at home, friends over the relay, AI), random
 * Commander decks, random trouble (see TROUBLE), everything over the real connections on this computer. Every seat only uses what its own page was sent.
 *
 *   java ... mtgar.bridge.FriendsSoak BRIDGE_DIR OUT_DIR play FIRST_SEED MAX_GAMES MINUTES      plays; adds to OUT_DIR, writes OUT_DIR/SUMMARY.md
 *   java ... -Dsoak.break=NAME ...   proves a check: exception stuck board return leak wrong end threads memory (OUT_DIR should be another one)
 *
 * The seed fixes the seats, the decks, the shuffles, what everybody would pick and the trouble. Which message comes first is the PC's timing: a seed
 * plays nearly the same game again, not to the letter.
 */
final class FriendsSoak {
    private FriendsSoak() {}

    static final String[] TROUBLE = { "drop", "dropDeciding", "dropCombat", "dropTwice", "dropPlayOn", "twoDrop", "silentShort", "silentLong", "relayRestart",
            "aiTakesOver", "concede", "lobbyReload", "hostReload", "staleClicks", "badClicks" };
    static final String BREAK = System.getProperty("soak.break", "");
    static final boolean QUICK = Boolean.getBoolean("soak.quick");   // short games (to prove a check)
    static final String[] FRIENDS = { "Ann", "Ben", "Cid", "Dot" };

    static Path out;
    static long seed;            // the game being played
    static volatile String doing = "";
    static final Map<String, Integer> injected = new TreeMap<>();
    static final List<Object> hoard = new ArrayList<>();   // soak.break=memory

    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static JsonObject obj(String s) { return OnlineTests.obj(s); }
    private static String cut(String s, int n) { s = s.replace('\n', ' ').replace('\t', ' ').replace('\r', ' '); return s.length() > n ? s.substring(0, n) : s; }

    // ------------------------------------------------------------------ what went wrong

    /** The rest of this game makes no sense. */
    static final class Over extends RuntimeException { Over(String s) { super(s); } }

    static int failures = 0;
    static final Set<String> toldInGame = new HashSet<>();

    /** One fault: cause (the same for the same fault), and up to three lines. Once per game and cause. */
    static synchronized void fail(String cause, String... lines) {
        if (!toldInGame.add(cause)) return;
        if (!stalled()) failures++;
        StringBuilder b = new StringBuilder(seed + "\t" + cut(cause, 200));
        for (int i = 0; i < 3; i++) b.append('\t').append(i < lines.length ? cut(lines[i], 420) : "");
        add(stalled() ? "stalled.tsv" : "failures.tsv", b + "\n");
        add("details-" + seed + ".txt", "FAIL " + cause + "\n  doing: " + doing + "\n  " + String.join("\n  ", lines) + "\n");
        OUT.println((stalled() ? "(network stall) " : "") + "FAIL seed " + seed + ": " + cut(cause, 200));
    }

    static void add(String file, String text) {
        try { Files.writeString(out.resolve(file), text, StandardOpenOption.CREATE, StandardOpenOption.APPEND); } catch (java.io.IOException e) { OUT.println("can't write " + file + ": " + e); }
    }

    // ------------------------------------------------------------------ this PC's own network

    static volatile long stalledAt, stalls, openStalls;
    static volatile boolean netOk = true;

    /**
     * This PC now and then can't connect to itself for up to a minute (seen with a ten-line Python program too). A table played meanwhile says
     * nothing about the app: its faults go to stalled.tsv and the same seed is played again.
     */
    static void watchNetwork() throws java.io.IOException {
        java.net.ServerSocket s = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        Thread a = new Thread(() -> { while (true) try { s.accept().close(); } catch (java.io.IOException e) { /* next */ } }, "net-probe");
        Thread b = new Thread(() -> {
            while (true) {
                try (java.net.Socket c = new java.net.Socket()) { c.connect(s.getLocalSocketAddress(), 900); netOk = true; }
                catch (java.io.IOException e) { if (netOk) stalls++; netOk = false; stalledAt = System.currentTimeMillis(); }
                try { Thread.sleep(300); } catch (InterruptedException e) { return; }
            }
        }, "net-probe");
        a.setDaemon(true); b.setDaemon(true); a.start(); b.start();
        // three lines that stay open, one byte there and back: do those stand still or break too, with no Proliferate in them?
        java.net.ServerSocket e = new java.net.ServerSocket(0, 50, java.net.InetAddress.getLoopbackAddress());
        for (int i = 0; i < 3; i++) {
            Thread d = new Thread(() -> {
                while (true) try (java.net.Socket x = new java.net.Socket(e.getInetAddress(), e.getLocalPort()); java.net.Socket y = e.accept()) {
                    x.setSoTimeout(3000); y.setSoTimeout(3000);
                    while (true) { x.getOutputStream().write(1); y.getOutputStream().write(y.getInputStream().read()); x.getInputStream().read(); Thread.sleep(200); }
                } catch (java.io.IOException q) { openStalls++; stalledAt = System.currentTimeMillis(); try { Thread.sleep(500); } catch (InterruptedException z) { return; } }
                catch (InterruptedException q) { return; }
            }, "net-probe");
            d.setDaemon(true);
            d.start();
        }
    }
    static long tableAt;
    static boolean stalled() { return stalledAt >= tableAt - 1500; }

    // ------------------------------------------------------------------ the logs

    static PrintStream OUT;
    static final Pattern EXCEPTION = Pattern.compile("\\b(?:[a-z]\\w*\\.)*[A-Z]\\w*(?:Exception|Error)\\b"), AT = Pattern.compile("\\bat ((?:mtgar|forge)\\.[\\w.$]+)\\(");
    private static final List<String> trace = new ArrayList<>();
    static final java.util.ArrayDeque<String> lastLines = new java.util.ArrayDeque<>();
    static long logged = 0;

    /** Everything printed goes to a file (at most 6 MB a run); an exception in it is a fault. */
    static final class Log extends OutputStream {
        final OutputStream file;
        final ByteArrayOutputStream line = new ByteArrayOutputStream();
        Log(OutputStream file) { this.file = file; }
        @Override public synchronized void write(int b) { if (b == '\n') { line(line.toString(StandardCharsets.UTF_8)); line.reset(); } else if (b != '\r') line.write(b); }
        void line(String s) {
            try { if ((logged += s.length()) < 6_000_000) file.write((s + "\n").getBytes(StandardCharsets.UTF_8)); } catch (java.io.IOException e) { /* full */ }
            synchronized (lastLines) { lastLines.addLast(s); if (lastLines.size() > 40) lastLines.removeFirst(); }
            boolean frame = s.startsWith("\tat ") || s.startsWith("\t...") || s.startsWith("Caused by") || s.trim().startsWith("at ");
            if (!trace.isEmpty() && !frame) endTrace();
            if (frame && !trace.isEmpty()) { if (trace.size() < 60) trace.add(s.trim()); return; }
            if (s.contains("doesn't take ") || s.contains("unseated connection") || s.startsWith("Online: the line between") && s.contains("Connection reset")) return;   // counted when the page comes back
            if (s.contains("write FAILED") && (s.contains("Connection reset") || s.contains("ClosedChannel") || s.contains("Broken pipe"))) return;   // a line we cut
            if (EXCEPTION.matcher(s).find() || s.contains("write FAILED") || s.contains("[watchdog]") || s.contains("App game failed")) trace.add(s);
        }
        static void endTrace() {
            String first = trace.get(0), at = "", why = "";
            Matcher m = EXCEPTION.matcher(first);
            if (m.find()) why = m.group();
            for (String t : trace) { Matcher a = AT.matcher(t); if (a.find()) { at = a.group(1); break; } }
            String cause = at.isEmpty() ? "log: " + first.replaceAll("\\d+", "#") : "exception " + why + " in " + at;
            List<String> show = new ArrayList<>(List.of(first));
            for (String t : trace) if (show.size() < 3 && AT.matcher(t).find()) show.add(t);
            add("details-" + seed + ".txt", String.join("\n", trace) + "\n");
            trace.clear();
            fail(cause, show.toArray(new String[0]));
        }
    }

    // ------------------------------------------------------------------ one person's page

    /** Plays its cards most of the time, now and then anything the engine offers. */
    static final class Mind extends RandomPolicy {
        final Random r;
        Mind(long seed) { super(seed); r = new Random(seed ^ 0x5eed); }
        @Override protected JsonObject decide(JsonObject d) {
            // (a person who reads "Not enough mana" presses Cancel; the random player went Signet, back, Signet, back for the rest of the game)
            if ("payMana".equals(str(d, "kind")) && d.has("canPay") && !d.get("canPay").getAsBoolean() && r.nextInt(4) > 0) return choose(d, List.of(0));
            if (!"priority".equals(str(d, "kind"))) return super.decide(d);
            if (d.has("undo") && d.get("undo").isJsonObject() && d.getAsJsonObject("undo").has("can") && d.getAsJsonObject("undo").get("can").getAsBoolean() && r.nextInt(15) == 0) {
                JsonObject u = new JsonObject();
                u.add("seq", d.get("seq"));
                u.addProperty("undo", true);
                return u;
            }
            List<Integer> good = new ArrayList<>();
            JsonArray options = d.getAsJsonArray("options");
            for (int i = 0; i < options.size(); i++) {
                JsonObject o = options.get(i).getAsJsonObject();
                String l = str(o, "label");
                if (l == null || o.has("affordable") && !o.get("affordable").getAsBoolean()) continue;
                if (l.startsWith("Play ")) return choose(d, List.of(o.get("id").getAsInt()));
                if (l.startsWith("Cast ") || l.contains("face up") || l.startsWith("Activate ") && r.nextInt(6) == 0) good.add(o.get("id").getAsInt());
            }
            if (!good.isEmpty() && r.nextInt(4) > 0) return choose(d, List.of(good.get(r.nextInt(good.size()))));
            return r.nextInt(25) == 0 ? super.decide(d) : choose(d, List.of(0));   // 0 = pass
        }
    }

    static volatile boolean hold;                         // nobody answers: the table stands still
    static volatile long lastNews, lastAnswer;            // something happened in the game / somebody answered

    static final class Page {
        final String name;
        final boolean relay, host;
        final Mind mind;
        final Random r;
        String url = "", key = "", token = "";
        volatile OnlineTests.Ws lobby, ws;
        volatile boolean stop, dead, away, out;           // dead = nothing leaves this phone; away = no table on purpose
        volatile JsonObject open, state, welcome, over, ended, lastWaiting;
        volatile long openSince, answerAt, lastMessage;
        volatile String error = "";
        volatile int asked = 0, answered = 0, errors = 0;
        volatile boolean aiPlays, badNext, told;
        final Set<String> sent = ConcurrentHashMap.newKeySet();
        volatile JsonObject lastReply;
        final java.util.ArrayDeque<String> talk = new java.util.ArrayDeque<>();   // the last questions with their answers (shown when a game doesn't end)
        void talked(JsonObject q, JsonObject a) { synchronized (talk) { JsonObject o = q.deepCopy(); o.remove("state"); talk.add(cut(o.toString(), 900) + "  ->  " + a); if (talk.size() > 8) talk.poll(); } }
        LeakTests.Wire wire;
        volatile JsonObject sentState;                    // the newest board the game sent to this seat
        volatile String gameAsked = "", gameHeard = "";   // at the game's end of the line
        volatile JsonObject wasOpen;                      // the question that was open when the line went

        Page(String name, boolean relay, boolean host, long seed) { this.name = name; this.relay = relay; this.host = host; mind = new Mind(seed); r = new Random(seed + 9); }

        boolean here() { return ws != null && ws.closeCode < 0 && !away && !dead; }

        static String key(JsonObject m) {
            StringBuilder b = new StringBuilder();
            for (String k : List.of("seq", "choose", "number", "text", "undo", "concede")) if (m.has(k)) b.append(k).append(m.get(k)).append('|');
            return b.toString();
        }

        /** As the page: one number for this join until the key is here (lobby.js). */
        final String ask = java.util.UUID.randomUUID().toString();

        JsonObject hello() throws Exception {
            long t0 = System.currentTimeMillis();
            for (int i = 0; ; i++) try { lobby = OnlineTests.Ws.open(url); break; } catch (java.util.concurrent.CompletionException e) {
                if (i > 2) throw e;
                injected.merge("PC refused a line", 1, Integer::sum);   // (the page tries again)
                System.err.println("the room didn't answer: " + url + " after " + (System.currentTimeMillis() - t0) + " ms, " + String.valueOf(e.getCause()).replace("Exception", " exc."));
            }
            for (int i = 0; ; i++) {
            lobby.send(obj("{'type':'hello','room':'" + url.substring(url.length() - 6) + "','name':'" + name + "','v':1" + (key.isEmpty() ? ",'ask':'" + ask + "'" : ",'key':'" + key + "'") + "}"));
            String t = lobby.next(12000);
            if (t != null || i > 3) return t == null ? new JsonObject() : JsonParser.parseString(t).getAsJsonObject();
            injected.merge("room silent, page tried again", 1, Integer::sum);
            add("details-" + seed + ".txt", name + ": no answer to hello within 12 s, " + url + " closed " + lobby.closeCode + "\n" + stacks() + "\n");
            stalledAt = System.currentTimeMillis();   // this table is played again if anything comes of it
            lobby.abort();
            lobby = OnlineTests.Ws.open(url);
            }
        }

        /** Opens the table (again); keeps trying as the page does. */
        synchronized void sit() throws Exception {
            welcome = null;
            open = ended = null;
            error = "";
            long end = System.currentTimeMillis() + 40000;
            OnlineTests.Ws w = null;
            while (w == null) {
                w = OnlineTests.Ws.tryOpen(url);
                if (w == null && System.currentTimeMillis() > end) throw new Over(name + " can't open the table: " + url);
                if (w == null) Thread.sleep(500);
            }
            final OnlineTests.Ws mine = ws = w;
            away = dead = false;
            mine.send(host && token.isEmpty() ? "{\"type\":\"join\",\"seat\":1}" : "{\"type\":\"join\",\"token\":\"" + token + "\"" + (host ? "" : ",\"hb\":1") + "}");
            Thread t = new Thread(() -> listen(mine), "soak-page");
            t.setDaemon(true);
            t.start();
        }

        void listen(OnlineTests.Ws w) {
            while (!stop && ws == w) try {
                String s = w.next(25);
                if (s != null) read(w, s);
                else if (w.closeCode >= 0) return;
                if (ws == w && open != null && !hold && !dead && !away && System.currentTimeMillis() >= answerAt) answer(w);
            } catch (InterruptedException e) {
                return;
            } catch (RuntimeException e) {
                if (ws == w && w.closeCode < 0 && !stop) fail("test: a page broke: " + e, String.valueOf(e.getStackTrace()[0]), String.valueOf(e.getStackTrace()[Math.min(3, e.getStackTrace().length - 1)]));
                return;
            }
        }

        private void read(OnlineTests.Ws w, String s) {
            if (ws != w) return;
            JsonObject m = JsonParser.parseString(s).getAsJsonObject();
            String type = str(m, "type");
            if (type.equals("hb")) { if (!dead) w.send(s); return; }
            if (dead) return;
            lastMessage = System.currentTimeMillis();
            if (!Set.of("waitingFor", "nudge", "chat", "info", "pong").contains(type)) news();
            if (m.has("state") && m.get("state").isJsonObject()) {
                JsonObject st = m.getAsJsonObject("state");
                if (!name.equals(str(st, "you"))) fail("somebody else's board was sent to a player", name + " got the board of " + str(st, "you"), cut(s, 300));
                state = st;
            }
            if (wire != null && Set.of("waitingFor", "nudge", "seatAi", "info", "chat").contains(type)) for (String n : wire.truth.names)
                if (s.contains(n) && !wire.knows.contains(n)) fail("a \"" + type + "\" line names a hidden card", name + " reads " + n, cut(s, 300));
            switch (type) {
                case "welcome" -> { if (m.has("token")) token = str(m, "token"); aiPlays = m.has("seatAi"); welcome = m; }
                case "waitingFor" -> lastWaiting = m;
                case "seatAi" -> { }
                case "gameOver" -> { over = m; open = null; }
                case "ended" -> ended = m;
                case "decision" -> {
                    asked++;
                    aiPlays = false;
                    openSince = System.currentTimeMillis();
                    answerAt = openSince + (r.nextInt(150) == 0 ? 500 + r.nextInt(2500) : 0);
                    open = m;
                }
                case "error" -> {
                    error = s;
                    // "wrong, the game asks again": the same question stays open
                    JsonObject q = lastOpen;
                    if (m.has("seq") && q != null && m.get("seq").getAsInt() == q.get("seq").getAsInt()) { errors++; if (errors > 40) return; open = q; }
                }
                default -> { }
            }
        }

        private volatile JsonObject lastOpen;

        private synchronized void answer(OnlineTests.Ws w) {
            JsonObject q = open;
            if (q == null || ws != w) return;
            open = null;
            lastOpen = q;
            JsonObject a;
            try { a = mind.decide(q); } catch (RuntimeException e) { a = ScriptPolicy.choose(q, List.of(0)); }   // (a question the scripted player has no answer for)
            if (a == null || a.has("concede")) a = ScriptPolicy.choose(q, List.of(0));
            if (errors > 0 && errors % 5 == 4) { a = new JsonObject(); a.add("seq", q.get("seq")); a.add("choose", new com.google.gson.Gson().toJsonTree(first(q))); }
            if (badNext) { badNext = false; a = obj("{'choose':[987654]}"); a.add("seq", q.get("seq")); }
            if (!told) { told = true; a.add("smartStops", stops()); }
            JsonObject before = lastReply;
            send(w, a);
            lastReply = a;
            talked(q, a);
            answered++;
            lastAnswer = System.currentTimeMillis();
            int x = r.nextInt(120);
            if (x == 0) send(w, a);                                       // a double click
            else if (x == 1 && before != null) send(w, before);           // a click on the last question
        }

        private static int[] first(JsonObject q) { int n = q.has("min") ? q.get("min").getAsInt() : 1; int[] a = new int[n]; for (int i = 0; i < n; i++) a[i] = i; return a; }

        void send(OnlineTests.Ws w, JsonObject a) { sent.add(key(a)); try { w.send(a); } catch (RuntimeException e) { /* the question comes again with the next line */ } }

        /** The page's table settings: no waiting for animations; some people let the smart stops pass for them, some see every step. */
        JsonObject stops() {
            return r.nextInt(3) == 0 ? obj("{'enabled':false,'animSpeed':0,'aiPaceMs':0}")
                    : obj("{'enabled':true,'myStops':['MAIN1','MAIN2'],'theirStops':[],'stopWhenTargeted':true,'stopWhenAttacked':true,'stopOnMassEffects':true,"
                    + "'stopBeforeMyTurn':false,'stopOnEveryOpponentSpell':false,'endTurnInterrupts':true,'aiPaceMs':0,'animSpeed':0}");
        }

        void cutLine() { away = true; open = null; OnlineTests.Ws w = ws; if (w != null) w.abort(); }

        String says() {
            JsonObject q = open;
            return name + (relay ? "(relay" : host ? "(host" : "(home") + (away ? ", away" : dead ? ", silent" : ws == null || ws.closeCode >= 0 ? ", cut off " + (ws == null ? "" : ws.closeCode) : "") + (aiPlays ? ", AI plays" : "")
                    + (q != null ? ", asked " + str(q, "kind") + " #" + q.get("seq") : ", nothing open") + (out ? ", conceded" : "") + (over != null ? ", over" : "") + "; game asked " + gameAsked + ", heard " + gameHeard + ", sent " + (lastReply == null ? "-" : lastReply.get("seq")) + ")";
        }
    }

    /** What the network threads and pages are doing. */
    static String stacks() {
        StringBuilder b = new StringBuilder();
        for (var e : Thread.getAllStackTraces().entrySet()) {
            String n = e.getKey().getName();
            if (!n.startsWith("soak-page") && !n.startsWith("nioEvent") && !n.startsWith("HttpClient") && !n.startsWith("friend")) continue;
            b.append(n).append(' ').append(e.getKey().getState()).append(':');
            for (int i = 0; i < Math.min(12, e.getValue().length); i++) b.append(' ').append(e.getValue()[i].getClassName().replaceFirst(".*\\.", "")).append('.').append(e.getValue()[i].getMethodName()).append(':').append(e.getValue()[i].getLineNumber());
            b.append('\n');
        }
        return b.toString();
    }

    static void news() { lastNews = System.currentTimeMillis(); }

    // ------------------------------------------------------------------ boards

    /** What everybody at the table must agree on. */
    static List<String> board(JsonObject s) {
        List<String> b = new ArrayList<>();
        b.add("turn " + s.get("turn"));
        b.add("phase " + s.get("phase"));
        b.add("active player " + s.get("activePlayer"));
        b.add("stack " + (s.has("stack") && s.get("stack").isJsonArray() ? s.getAsJsonArray("stack").size() : 0));
        for (JsonElement e : s.getAsJsonArray("players")) {
            JsonObject p = e.getAsJsonObject();
            String n = str(p, "name") + "'s ";
            for (String k : List.of("life", "poison", "handSize", "librarySize", "eliminated")) b.add(n + k + " " + p.get(k));
            for (String z : List.of("battlefield", "graveyard", "exile", "command")) b.add(n + z + " " + cards(p, z, !z.equals("graveyard")));
        }
        return b;
    }

    private static List<String> cards(JsonObject p, String zone, boolean sort) {
        List<String> l = new ArrayList<>();
        if (p.has(zone) && p.get(zone).isJsonArray()) for (JsonElement e : p.getAsJsonArray(zone)) {
            JsonObject c = e.getAsJsonObject();
            boolean dark = c.has("faceDown") || "(hidden)".equals(str(c, "name"));
            l.add((dark ? "?" : str(c, "name")) + (c.has("tapped") && c.get("tapped").getAsBoolean() ? " T" : "") + (c.has("power") && !dark ? " " + c.get("power") + "/" + c.get("toughness") : "")
                    + (c.has("counters") ? " " + c.get("counters") : "") + (c.has("damage") ? " -" + c.get("damage") : ""));
        }
        if (sort) Collections.sort(l);
        return l;
    }

    private static String differ(List<String> a, List<String> b) {
        for (int i = 0; i < Math.max(a.size(), b.size()); i++) {
            String x = i < a.size() ? a.get(i) : "-", y = i < b.size() ? b.get(i) : "-";
            if (!x.equals(y) && !onlyDark(x, y)) return x + "\t" + y;
        }
        return null;
    }

    /** One of them may look at a card that is face down for the other. */
    private static boolean onlyDark(String x, String y) {
        return x.contains("exile [") && (x.contains("?") || y.contains("?")) && x.split(", ").length == y.split(", ").length;
    }

    private static String kind(String line) { return line.replaceFirst("^\\S+'s ", "").split(" ")[0]; }

    // ------------------------------------------------------------------ one table

    static Process relay;
    static int relayPort;
    private static int nextPort = 30000 + (int) (ProcessHandle.current().pid() % 1500) * 12;
    /** Not from the range Windows gives to outgoing connections: a line to a port nobody listens on yet could take that port. */
    static int port() { while (true) { nextPort = nextPort > 48900 ? 30000 : nextPort + 1; try (var x = new java.net.ServerSocket(nextPort)) { return nextPort; } catch (java.io.IOException e) { /* taken */ } } }
    /** -Dsoak.relay=wss://...: every friend comes through that relay (one that is really on the internet); it is never stopped. */
    static final String LIVE = System.getProperty("soak.relay", "");
    static String relayUrl() { return LIVE.isEmpty() ? "ws://127.0.0.1:" + relayPort : LIVE; }
    static void relayUp() throws Exception { if (!LIVE.isEmpty()) return; if (relayPort == 0) relayPort = port(); if (relay == null || !relay.isAlive()) relay = OnlineTests.startRelay(relayPort, "--rooms-per-ip", "400"); }

    static final class Room {
        final Random r;
        final Path tmp = Files.createTempDirectory("friends-soak");
        final int wsPort = port(), lan = port();
        final AppServer app;
        final OnlineHost on;
        final Page host;
        final List<Page> friends = new ArrayList<>(), all = new ArrayList<>();
        final List<String> precons, story = new ArrayList<>();
        LeakTests.Truth truth;
        final int ais;
        final boolean online;
        String code;
        int games = 0, checked = 0;
        long slowest = 0;
        String slowestWhat = "";

        Room(long seed, List<String> precons) throws Exception {
            r = new Random(seed);
            this.precons = precons;
            int n = 2 + r.nextInt(4), f = 1, a = 0;
            for (int i = 2; i < n; i++) if (r.nextInt(3) == 0) a++; else f++;
            ais = a;
            host = new Page("Hana", false, true, seed * 100);
            all.add(host);
            boolean any = false;
            for (int i = 0; i < f; i++) { boolean viaRelay = r.nextInt(2) == 0 || !LIVE.isEmpty(); any |= viaRelay; Page p = new Page(FRIENDS[i], viaRelay, false, seed * 100 + i + 1); friends.add(p); all.add(p); }
            online = any;
            if (online) relayUp();
            Files.createDirectories(tmp.resolve("my-decks"));
            app = new AppServer(tmp.resolve("my-decks").toFile(), LiveTests.bridge.resolve("web"), wsPort);
            app.prefs = null;
            app.value.setRecords(tmp.resolve("rec.json"));
            app.configureOnline(lan, "127.0.0.1", online ? relayUrl() : "");
            on = app.online();
            JsonObject h = obj("{'name':'Hana','format':'" + (r.nextInt(8) == 0 ? "constructed" : "commander") + "','lan':true,'online':" + online + "}");
            h.add("deck", deck());
            JsonArray seats = new JsonArray();
            for (int i = 0; i < f; i++) seats.add(obj("{'kind':'friend'}"));
            for (int i = 0; i < ais; i++) { JsonObject s = obj("{'kind':'ai'}"); s.add("deck", deck()); seats.add(s); }
            h.add("seats", seats);
            plan = h;
        }
        private final JsonObject plan;

        void open() throws Exception {
            JsonObject o = on.host(plan);
            for (int i = 0; i < 9 && o.toString().contains("banned"); i++) { plan.add("deck", deck()); o = on.host(plan); }
            if (!o.has("code")) throw new Over("test: no room: " + o);
            code = str(o, "code");
            if (online) relayReady();
            for (Page p : friends) {
                p.url = p.relay ? relayUrl() + "/g/" + code : "ws://127.0.0.1:" + lan + "/r/" + code;
                JsonObject l = p.hello();
                if ("lobby".equals(str(l, "type")) && r.nextInt(4) == 0) {   // the answer gets lost: the page never read it, and asks again
                    injected.merge("lost answer to a join", 1, Integer::sum);
                    String was = str(l, "you");
                    if (r.nextBoolean()) p.lobby.abort();   // (else the first line still hangs)
                    l = p.hello();
                    if (!was.equals(str(l, "you"))) fail("a lost answer to a join costs the seat", p.name + ": " + l);
                }
                if (!"lobby".equals(str(l, "type"))) throw new Over(p.name + " can't join the room: " + l);
                if (!p.name.equals(str(l, "name"))) fail("a friend got a second seat", p.name + " is " + str(l, "name"));
                p.key = str(l, "key");
                ready(p);
            }
            note("table: " + all.size() + " people (" + friends.stream().filter(p -> p.relay).count() + " over the relay), " + ais + " AI, " + str(plan, "format"));
        }

        JsonObject deck() { JsonObject d = new JsonObject(); d.addProperty("precon", precons.get(r.nextInt(precons.size()))); return d; }
        void note(String s) { story.add(s); doing = String.join("; ", story.subList(Math.max(0, story.size() - 4), story.size())); }

        void ready(Page p) throws Exception {
            for (int i = 0; ; i++) {
                JsonObject d = deck();
                d.addProperty("type", "deck");
                p.lobby.send(d);
                if (p.lobby.nextOfType("deckOk", 6000) != null) break;   // (a few precons hold a banned card: the next one)
                if (i > 5) throw new Over(p.name + " gets no deck: " + p.lobby.skipped);
                Thread.sleep(5000);
            }
            p.lobby.send(obj("{'type':'ready','ready':true}"));
        }

        void relayReady() throws Exception { await(() -> "ready".equals(str(on.hostView().getAsJsonObject("online"), "status")), 60000, "the room is not back at the relay"); }

        void await(java.util.function.BooleanSupplier ok, long ms, String cause) throws InterruptedException {
            long end = System.currentTimeMillis() + ms;
            while (!ok.getAsBoolean()) {
                if (System.currentTimeMillis() > end) { fail(cause, table(), thread()); throw new Over(cause); }
                heal();
                Thread.sleep(15);
            }
        }

        /** Nobody cut this line: the page connects again after a second, as the real one does. */
        void heal() throws InterruptedException {
            for (Page p : all) {
                OnlineTests.Ws w = p.ws;
                if (w == null || w.closeCode < 0 || p.away || p.dead || p.over != null || p.ended != null || p.stop) continue;
                // a full PC now and then refuses a connection to itself ("game unreachable"): counted, no fault as long as the friend gets back
                boolean blip = w.closeCode == 1012 && "host is back".equals(w.closeReason);   // (the host's line broke and is back: the page goes on at once)
                if (blip) { count("host's line blipped"); add("details-" + seed + ".txt", p.says() + " host is back | " + String.join(" | ", lastLines.stream().filter(l -> l.contains("lost its link")).toList()) + "\n"); }
                else if (w.closeCode == 1011 && "game unreachable".equals(w.closeReason)) count("PC refused a line");
                else if (w.closeCode == 1011 || w.closeCode == 1001 || w.closeCode == 1000) { count("line died, page came back"); add("details-" + seed + ".txt", p.says() + " " + w.closeCode + " " + w.closeReason + "\n"); }
                else fail("a player's line broke by itself (" + w.closeCode + ")", p.name + ": " + w.closeReason, table(), String.join(" | ", lastLines.stream().skip(Math.max(0, lastLines.size() - 5)).toList()));
                Thread.sleep(blip ? 150 : 1000);
                try { p.sit(); } catch (Over e) { throw e; } catch (Exception e) { throw new Over("test: " + e); }
            }
        }

        String table() { StringBuilder b = new StringBuilder(); for (Page p : all) b.append(p.says()).append(' '); return b + (host.state == null ? "" : "turn " + host.state.get("turn") + " " + host.state.get("phase")); }

        /** What the game's thread does. */
        String thread() {
            for (var e : Thread.getAllStackTraces().entrySet()) if (e.getKey().getName().startsWith("Game") || e.getKey().getName().equals("app-game")) {
                StringBuilder b = new StringBuilder(e.getKey().getName() + ":");
                int n = 0;
                for (StackTraceElement s : e.getValue()) if ((s.getClassName().startsWith("mtgar") || s.getClassName().startsWith("forge")) && n++ < 9) b.append(' ').append(s.getClassName().replaceFirst(".*\\.", "")).append('.').append(s.getMethodName()).append(':').append(s.getLineNumber());
                if (n > 0 && !b.toString().contains("app-game: LiveGame")) return b.toString();
            }
            return "no game thread";
        }

        // -------------------------------------------------------------- start

        private Object field(Object o, String name) throws Exception { var f = o.getClass().getDeclaredField(name); f.setAccessible(true); return f.get(o); }

        void start(boolean late) throws Exception {
            for (int i = 0; ; i++) {
                int n = 0;
                for (var s : on.hostView().getAsJsonArray("seats")) if (s.getAsJsonObject().has("id") && s.getAsJsonObject().get("ready").getAsBoolean()) n++;
                if (n == friends.size()) break;
                if (i > 600) throw new Over("not everybody is ready: " + on.hostView().getAsJsonArray("seats"));
                Thread.sleep(25);
            }
            host.token = "";
            fresh();
            JsonObject st = on.start(new JsonObject());
            if (!st.has("ws")) throw new Over("the game doesn't start: " + st);
            listenIn();
            host.url = str(st, "ws");
            host.sit();
            for (Page p : friends) {
                JsonObject s = p.lobby.nextOfType("start", 20000);
                if (s == null) { fail("a friend isn't told that the game starts", p.says()); throw new Over("no start"); }
                p.token = str(s, "token");
            }
            Page slow = late ? friends.get(r.nextInt(friends.size())) : null;
            for (Page p : friends) if (p != slow) p.sit();
            if (slow != null) { count("lateJoin"); note(slow.name + " joins late"); Thread.sleep(1500 + r.nextInt(6000)); slow.sit(); }
            await(() -> all.stream().allMatch(p -> p.state != null || p.over != null), 90000, "a table shows no board after the start");
            games++;
        }

        void fresh() { for (Page p : all) { p.state = p.over = p.welcome = p.open = null; p.told = p.out = false; p.errors = 0; } }

        /** Between the game and every person's connection: reads along, changes nothing (soak.break does). */
        void listenIn() throws Exception {
            var gf = AppServer.class.getDeclaredField("game");
            gf.setAccessible(true);
            Object session = gf.get(app);
            var sf = session.getClass().getDeclaredField("seed");
            sf.setAccessible(true);
            sf.setLong(session, r.nextLong());
            truth = new LeakTests.Truth();
            List<Object> chans = new ArrayList<>();
            chans.add(field(session, "human"));
            for (Object c : (List<?>) field(session, "remotes")) if (c != null) chans.add(c);
            @SuppressWarnings("unchecked") List<Deck> decks = (List<Deck>) field(session, "decks");
            names(decks);
            for (int i = 0; i < all.size(); i++) {
                Page p = all.get(i);
                p.wire = new LeakTests.Wire(p.name, truth);
                for (var c : decks.get(i).getAllCardsInASinglePool()) p.wire.knows.add(c.getKey().getName());
                var f = chans.get(i).getClass().getDeclaredField("inner");
                f.setAccessible(true);
                Channel inner = (Channel) f.get(chans.get(i));
                f.set(chans.get(i), Proxy.newProxyInstance(Channel.class.getClassLoader(), new Class<?>[] { Channel.class }, (x, m, a) -> {
                    if (m.getName().equals("send")) outgoing(p, (JsonObject) a[0]);
                    Object v;
                    try { v = m.invoke(inner, a); } catch (InvocationTargetException e) { throw e.getCause(); }
                    if (m.getName().equals("receive")) v = incoming(p, (JsonObject) v, inner);
                    return v;
                }));
            }
        }

        /** Names that can't be in a text by chance: two words or more, in no other card's name or text. */
        void names(List<Deck> decks) {
            Set<String> every = new HashSet<>();
            StringBuilder texts = new StringBuilder();
            for (Deck d : decks) {
                if (d.has(forge.deck.DeckSection.Commander)) for (var c : d.get(forge.deck.DeckSection.Commander)) commanders.add(c.getKey().getName());
                for (var c : d.getAllCardsInASinglePool()) if (every.add(c.getKey().getName())) {
                    for (var face : c.getKey().getRules().getAllFaces()) texts.append(face.getName().equals(c.getKey().getName()) ? "" : face.getName()).append('\n').append(face.getOracleText()).append('\n');
                    texts.append(d.getName()).append('\n');
                }
            }
            String t = texts.toString();
            for (String n : every) if (n.length() >= 9 && n.contains(" ") && !commanders.contains(n) && !t.contains(n) && every.stream().noneMatch(o -> !o.equals(n) && o.contains(n))) truth.names.add(n);
        }
        final Set<String> commanders = new HashSet<>();

        private void outgoing(Page p, JsonObject m) {
            if ("decision".equals(str(m, "type"))) p.gameAsked = str(m, "kind") + m.get("seq");
            if (m.has("state")) p.sentState = m.getAsJsonObject("state");
            boolean seat2 = p == friends.get(0) && m.has("state") && p.answered > 5;
            if (BREAK.equals("board") && seat2) m.getAsJsonObject("state").getAsJsonArray("players").get(0).getAsJsonObject().addProperty("life", 77);
            if (BREAK.equals("exception") && seat2 && !broke) { broke = true; new IllegalStateException("made up").printStackTrace(); System.err.println("next line"); }
            if (BREAK.equals("leak") && seat2 && !broke) for (String n : truth.names) if (!p.wire.knows.contains(n)) { broke = true; m.addProperty("oops", n); break; }
            if (BREAK.equals("end") && p == friends.get(0) && m.has("winner")) m.addProperty("turns", 999);
            try {
                synchronized (truth) {
                    if (m.has("state")) truth.begin(ViewJson.lastViewedGame());
                    if (truth.game != null && !truth.game.isGameOver() && !"gameOver".equals(str(m, "type"))) p.wire.read(m);
                }
                for (var l : p.wire.leaks.entrySet()) if (!toldInGame.contains("leak: " + l.getKey())) fail("leak: " + l.getKey(), p.name + ": " + p.wire.first.get(l.getKey()), "in a \"" + str(m, "type") + "\" " + str(m, "kind"), "after " + truth.last);
            } catch (RuntimeException e) {
                fail("test: reading along broke: " + e, String.valueOf(e.getStackTrace()[0]), String.valueOf(e.getStackTrace()[Math.min(2, e.getStackTrace().length - 1)]));
            }
        }
        private int silences;
        private boolean broke, looked;

        private JsonObject incoming(Page p, JsonObject m, Channel inner) {
            if (BREAK.equals("wrong") && p != host && host.lastReply != null && p.answered > 5 && m != null && m.has("choose")) { m = m.deepCopy(); m.add("choose", JsonParser.parseString("[4242]")); }
            while (BREAK.equals("stuck") && p != host && p.answered > 8 && m != null && m.has("choose")) m = inner.receive();
            p.gameHeard = m == null ? "gone" : m.has("seq") ? String.valueOf(m.get("seq")) : cut(m.toString(), 40);
            if (m != null && !m.has("standIn") && !m.has("gone") && !m.has("type") && !(m.has("concede") && p.out) && !p.sent.contains(Page.key(m)))
                fail("an answer counted that this player never gave", p.name + " got " + cut(m.toString(), 200), "its last own answer: " + p.lastReply);
            return m;
        }

        // -------------------------------------------------------------- standing still

        /** Nobody answers any more; waits until nothing moves. False = the game was busy (or over). */
        boolean freeze(long ms) throws InterruptedException {
            hold = true;
            long end = System.currentTimeMillis() + ms;
            while (System.currentTimeMillis() < end) {
                if (over()) return false;
                boolean asks = all.stream().anyMatch(p -> p.open != null && p.here());
                if (asks && System.currentTimeMillis() - Math.max(lastNews, lastAnswer) > 350) return true;
                Thread.sleep(20);
            }
            return false;
        }
        void go() { news(); hold = false; }

        boolean over() { return all.stream().anyMatch(p -> p.over != null || p.ended != null); }

        /** Every table shows the same game, and it is the real one. */
        void agree(String when) throws InterruptedException {
            // sent, but not here yet: this PC's network holds a line up (the page must catch up; if it never does the boards differ below)
            for (Page p : all) if (p.here() && p.sentState != null && p.state != null && p.over == null && differ(board(p.sentState), board(p.state)) != null) {
                count("line late");
                Page q = p;
                wait(() -> !q.here() || differ(board(q.sentState), board(q.state)) == null, 20000, q);
                if (p.here() && !over() && differ(board(p.sentState), board(p.state)) != null) { fail("a board that was sent never arrived", p.says(), stacks()); return; }
                heal();
            }
            // while somebody pays or picks targets the spell is only on its way: the others see it when it is cast
            for (Page p : all) if (p.open != null && !Set.of("priority", "attack", "block").contains(str(p.open, "kind"))) return;
            Page a = null;
            for (Page p : all) {
                if (!p.here() || p.state == null || p.over != null) continue;
                if (a == null) { a = p; continue; }
                String d = differ(board(a.state), board(p.state));
                if (d != null) { String[] x = d.split("\t"); fail("two tables show different boards (" + kind(x[0]) + ")", when + ": " + a.name + " sees " + cut(x[0], 330), p.name + " sees " + cut(x[1], 330), table()); return; }
            }
            Game g = truth.game;
            if (a == null || g == null) return;
            checked++;
            for (JsonElement e : a.state.getAsJsonArray("players")) for (Player q : g.getRegisteredPlayers()) {
                JsonObject p = e.getAsJsonObject();
                if (!q.getName().equals(str(p, "name")) || q.hasLost()) continue;
                String shown = p.get("life") + " life, " + p.get("handSize") + " in hand, " + p.get("librarySize") + " in the library, " + (p.has("battlefield") ? p.getAsJsonArray("battlefield").size() : 0) + " on the table, turn " + a.state.get("turn");
                String real = q.getLife() + " life, " + q.getCardsIn(ZoneType.Hand).size() + " in hand, " + q.getCardsIn(ZoneType.Library).size() + " in the library, " + q.getCardsIn(ZoneType.Battlefield).size() + " on the table, turn " + g.getPhaseHandler().getTurn();
                if (!shown.equals(real)) fail("every table shows an old board", when + ": shown for " + q.getName() + ": " + shown, "real: " + real, table());
            }
        }

        List<String> own(Page p) {
            List<String> b = board(p.state);
            for (JsonElement e : p.state.getAsJsonArray("players")) if (p.name.equals(str(e.getAsJsonObject(), "name"))) b.add("my hand " + cards(e.getAsJsonObject(), "hand", true));
            return b;
        }

        void back(Page p, List<String> before) throws Exception {
            boolean asked = p.wasOpen != null;
            p.sit();
            await(() -> p.welcome != null || !p.error.isEmpty(), 75000, "a friend can't come back to the table");
            if (p.welcome == null) { fail("a friend is refused on coming back", p.name + ": " + p.error, table()); throw new Over("refused"); }
            if (before == null) return;
            if (BREAK.equals("return")) p.state.addProperty("turn", 555);
            String d = differ(before, own(p));
            if (d != null) fail("a friend comes back to another board (" + kind(d.split("\t")[0]) + ")", p.name + " before: " + d.split("\t")[0], "after: " + d.split("\t")[1], doing);
            if (asked) {
                JsonObject q = p.wasOpen;
                await(() -> p.open != null || over(), 10000, "a friend who comes back isn't asked the open question again");
                if (p.open != null && !p.open.get("seq").equals(q.get("seq"))) fail("a friend who comes back is asked something else", "before " + cut(q.toString(), 200), "now " + cut(p.open.toString(), 200));
            }
        }

        // -------------------------------------------------------------- trouble

        void count(String what) { injected.merge(what, 1, Integer::sum); }
        Page someone(boolean friendOnly) { List<Page> l = new ArrayList<>(); for (Page p : friendOnly ? friends : all) if (!p.out && p.here()) l.add(p); return l.isEmpty() ? null : l.get(r.nextInt(l.size())); }

        void trouble(String what) throws Exception {
            Page p = someone(true);
            if (p == null) return;
            switch (what) {
                case "drop", "dropDeciding", "dropCombat", "dropTwice", "twoDrop", "hostReload" -> {
                    if (what.equals("hostReload")) p = host;
                    if (what.equals("dropDeciding")) { Page q = p; wait(() -> q.open != null, 8000, q); }
                    if (what.equals("dropCombat")) wait(() -> host.state != null && String.valueOf(host.state.get("phase")).contains("COMBAT") && !String.valueOf(host.state.get("phase")).contains("BEGIN"), 15000, null);
                    if (!freeze(12000)) { go(); return; }
                    count(what);
                    List<Page> gone = new ArrayList<>(List.of(p));
                    if (what.equals("twoDrop")) { Page q = someone(true); for (int i = 0; i < 8 && q == p; i++) q = someone(true); if (q != p) gone.add(q); else gone.add(host); }
                    for (int round = 0; round < (what.equals("dropTwice") ? 2 : 1); round++) {
                        Map<Page, List<String>> before = new LinkedHashMap<>();
                        for (Page q : gone) { note(q.name + " drops (" + what + ") at " + cut(table(), 160)); before.put(q, own(q)); q.wasOpen = q.open; }
                        for (Page q : gone) q.cutLine();
                        if (round == 0) Thread.sleep(r.nextInt(2500));
                        for (Page q : gone) back(q, before.get(q));
                    }
                    agree("after " + what);
                    go();
                }
                case "dropPlayOn" -> {   // the others play on meanwhile
                    count(what);
                    note(p.name + " drops while the others play on");
                    p.cutLine();
                    Thread.sleep(500 + r.nextInt(5000));
                    p.wasOpen = null;
                    back(p, null);
                }
                case "silentShort", "silentLong" -> {
                    count(what);
                    note(p.name + " goes silent (" + what + ")");
                    p.dead = true;
                    long t = System.currentTimeMillis(), len = what.equals("silentShort") ? 3000 + r.nextInt(5000) : silences++ == 0 ? 26000 : 60000;   // (back at once after a cut: the host waits longer the next time)
                    Page q = p;
                    while (System.currentTimeMillis() - t < len && q.ws.closeCode < 0) Thread.sleep(50);
                    if (what.equals("silentLong") && q.ws.closeCode < 0) fail("a dead line isn't noticed within " + len / 1000 + " s", table());
                    p.cutLine();
                    p.wasOpen = null;
                    back(p, null);   // the phone wakes up: the page connects anew
                }
                case "relayRestart" -> {
                    if (!online || !LIVE.isEmpty()) { trouble("drop"); return; }
                    if (!freeze(12000)) { go(); return; }
                    count(what);
                    note("the relay restarts");
                    Map<Page, List<String>> before = new LinkedHashMap<>();
                    for (Page q : friends) if (q.relay) { before.put(q, own(q)); q.wasOpen = q.open; q.away = true; q.open = null; }
                    relay.destroy();
                    relay.waitFor(5, TimeUnit.SECONDS);
                    Thread.sleep(r.nextInt(3000));
                    relayUp();
                    relayReady();
                    for (Page q : before.keySet()) { lobbyBack(q); back(q, before.get(q)); }
                    agree("after the relay's restart");
                    go();
                }
                case "aiTakesOver" -> {
                    count(what);
                    Page q = p;
                    note(p.name + " stays away, the AI takes the seat");
                    var gf = AppServer.class.getDeclaredField("game");
                    gf.setAccessible(true);
                    WebSocketServer s = (WebSocketServer) field(gf.get(app), "ws");
                    s.setGraceSeconds(3);
                    p.cutLine();
                    Thread.sleep(6000 + r.nextInt(5000));
                    s.setGraceSeconds(180);
                    p.wasOpen = null;
                    back(p, null);   // (also when the game ended meanwhile: the page shows the result)
                    if (p.aiPlays) { Thread.sleep(500); p.ws.send("{\"type\":\"takeBack\"}"); int n = q.asked; note(p.name + " takes the seat back"); long t = System.currentTimeMillis(); while (q.asked == n && !over() && System.currentTimeMillis() - t < 4000) Thread.sleep(50); q.aiPlays = false; }
                }
                case "concede" -> {
                    if (all.stream().filter(x -> !x.out).count() < 3) { trouble("dropPlayOn"); return; }
                    count(what);
                    concede(p);
                }
                case "lobbyReload" -> { count(what); note(p.name + " reloads the room page"); p.lobby.abort(); lobbyBack(p); }
                case "staleClicks" -> {
                    if (!freeze(12000)) { go(); return; }
                    count(what);
                    note("clicks on old questions, and on somebody else's");
                    Map<Page, List<String>> before = new LinkedHashMap<>();
                    Map<Page, JsonObject> q = new HashMap<>();
                    for (Page x : all) if (x.here()) { before.put(x, own(x)); if (x.open != null) q.put(x, x.open); }
                    for (Page x : before.keySet()) {
                        if (x.lastReply != null) for (int i = 0; i < 3; i++) x.send(x.ws, x.lastReply);
                        for (Page y : q.keySet()) if (y != x && (x.open == null || !x.open.get("seq").equals(y.open.get("seq")))) { JsonObject a = obj("{'choose':[0]}"); a.add("seq", y.open.get("seq")); x.send(x.ws, a); }
                        x.ws.send("{\"type\":\"nonsense\",\"seat\":1}");
                    }
                    Thread.sleep(600);
                    for (Page x : before.keySet()) {
                        String d = x.over != null ? null : differ(before.get(x), own(x));
                        if (d != null) fail("a stale click moved the game (" + kind(d.split("\t")[0]) + ")", x.name + " before: " + d.split("\t")[0], "after: " + d.split("\t")[1], table());
                        if (q.containsKey(x) && (x.open == null || !x.open.get("seq").equals(q.get(x).get("seq")))) fail("a stale click answered an open question", x.name + " was asked " + cut(q.get(x).toString(), 200), "now " + (x.open == null ? "nothing" : cut(x.open.toString(), 200)));
                    }
                    go();
                }
                case "badClicks" -> {   // an answer the game can't take, and the page reloads right after
                    count(what);
                    p.badNext = true;
                    Page q = p;
                    wait(() -> !q.badNext, 10000, q);
                    if (q.badNext || over()) { q.badNext = false; return; }
                    note(p.name + " sends a wrong answer and reloads");
                    q.wasOpen = null;
                    if (r.nextBoolean()) { q.cutLine(); back(q, null); }
                }
                default -> throw new IllegalArgumentException(what);
            }
        }

        void wait(java.util.function.BooleanSupplier ok, long ms, Page p) throws InterruptedException {
            long end = System.currentTimeMillis() + ms;
            while (!ok.getAsBoolean() && System.currentTimeMillis() < end && !over()) Thread.sleep(5);
        }

        void lobbyBack(Page p) throws Exception {
            for (int i = 0; ; i++) {
                JsonObject l;
                try { l = p.hello(); } catch (RuntimeException e) { l = null; }
                if (l != null && "lobby".equals(str(l, "type"))) break;
                if (i > 20) { fail("a friend can't come back into the room", p.name + ": " + l); throw new Over("no room"); }
                Thread.sleep(500);
            }
            JsonObject s = p.lobby.nextOfType("start", 5000);
            if (s == null) { if (!over()) fail("the room doesn't tell a returning friend the seat", p.name); return; }
            p.token = str(s, "token");
        }

        void concede(Page p) {
            note(p.name + " concedes");
            p.out = true;
            JsonObject a = new JsonObject(), q = p.open;
            if (q != null) a.add("seq", q.get("seq"));
            a.addProperty("concede", true);
            p.send(p.ws, a);
        }

        // -------------------------------------------------------------- a whole game

        void play(int decisions, long seconds) throws Exception {
            int at = answers();
            TreeMap<Integer, String> plan = new TreeMap<>();
            for (int i = 0, n = 2 + r.nextInt(4); i < n; i++) plan.put(at + 5 + r.nextInt(decisions), pick());
            long t0 = System.currentTimeMillis(), warned = 0;
            int nextLook = at + 40;
            news();
            while (!over()) {
                Thread.sleep(15);
                int n = answers();
                long now = System.currentTimeMillis();
                heal();
                if (!plan.isEmpty() && n >= plan.firstKey()) { trouble(plan.pollFirstEntry().getValue()); news(); continue; }
                if (n >= nextLook) { nextLook = n + 60; if (freeze(8000)) agree("in the middle"); go(); continue; }
                if (n - at > decisions && plan.isEmpty() || now - t0 > seconds * 1000) break;
                long quiet = now - Math.max(lastNews, lastAnswer);
                if (quiet > 7000 && !looked) { looked = true; add("details-" + seed + ".txt", "quiet for 7 s: " + table() + "\n" + stacks() + "\n"); }
                if (quiet > slowest) { slowest = quiet; if (quiet > 5000 && now - warned > 5000) { warned = now; slowestWhat = table() + " | " + thread(); } }
                boolean thinks = quiet > 45000 && thread().contains("Ai") && !thread().contains("BridgeController");
                if (quiet > (thinks ? 150000 : 45000)) { fail(thinks ? "the AI thinks for more than 150 s" : "nobody can go on: the game waits for ever", table(), thread(), "the others read: " + host.lastWaiting); throw new Over("stuck"); }
            }
        }

        String pick() { String t; do t = TROUBLE[r.nextInt(TROUBLE.length)]; while (t.equals("silentLong") && r.nextInt(3) > 0); return System.getProperty("soak.trouble", t); }
        /** Somebody who is still asked. */
        Page in() { for (Page p : all) if (!p.out && p.here()) return p; return host; }
        int answers() { int n = 0; for (Page p : all) n += p.answered; return n; }

        /** Everybody but one is out; every table must tell the same end. */
        void finish() throws Exception {
            hold = false;
            Game g = truth.game;
            if (!over()) {
                for (Player q : g.getRegisteredPlayers()) if (all.stream().noneMatch(p -> p.name.equals(q.getName()))) q.setLife(0, null);
                List<Page> in = new ArrayList<>();
                for (Page p : all) if (!p.out && p.here()) in.add(p);
                Collections.shuffle(in, r);
                for (int i = 1; i < in.size() && !over(); i++) { concede(in.get(i)); Thread.sleep(r.nextInt(700)); }
            }
            long end = System.currentTimeMillis() + 45000;
            int asked = answers();
            while (!g.isGameOver() && System.currentTimeMillis() < end) {
                for (Player q : g.getRegisteredPlayers()) if (!q.hasLost() && all.stream().noneMatch(p -> p.name.equals(q.getName())) && q.getLife() > 0) q.setLife(0, null);   // (an AI may gain life before it is out)
                heal();
                Thread.sleep(300);
            }
            if (!g.isGameOver()) {   // somebody can't be taken out (Platinum Angel)? Then that is no fault as long as the game goes on
                StringBuilder b = new StringBuilder();
                for (Player q : g.getRegisteredPlayers()) b.append(q.getName()).append(' ').append(q.getLife()).append(q.hasLost() ? " out" : q.cantLose() ? " can't lose" : " in").append(q.cantLoseForZeroOrLessLife() ? " (life doesn't matter)" : "").append(", ");
                String who = b + "turn " + g.getPhaseHandler().getTurn() + ", " + (answers() - asked) + " answers in 45 s";
                System.err.println("no end: " + who);
                if (who.contains("can't lose") || who.contains("doesn't matter")) { count("nobody could lose"); on.stopHosting("test over"); return; }
                fail("the game doesn't end", who, table(), thread(), String.join("\n  ", in().talk));
                throw new Over("no end");
            }
            await(() -> all.stream().allMatch(p -> p.over != null), 45000, "the end of the game doesn't reach everybody");
            Page a = host;
            for (Page p : friends) {
                for (String k : List.of("winner", "draw", "survivors", "turns", "eliminated"))
                    if (!String.valueOf(a.over.get(k)).equals(String.valueOf(p.over.get(k)))) fail("the game ends differently for two players (" + k + ")", a.name + ": " + a.over.get(k), p.name + ": " + p.over.get(k));
                if (a.over.has("state") && p.over.has("state")) { String d = differ(board(a.over.getAsJsonObject("state")), board(p.over.getAsJsonObject("state"))); if (d != null) fail("the last boards differ (" + kind(d.split("\t")[0]) + ")", a.name + ": " + d.split("\t")[0], p.name + ": " + d.split("\t")[1]); }
            }
            note("over on turn " + a.over.get("turns"));
        }

        void again() throws Exception {
            if (r.nextBoolean()) {
                count("playAgain");
                note("play again, same decks");
                truthReset();
                fresh();
                for (int i = 0; i < 100 && !"over".equals(str(app.status(), "status")); i++) Thread.sleep(50);
                host.ws.send("{\"type\":\"newGame\"}");
                await(() -> all.stream().allMatch(p -> p.state != null || p.over != null), 60000, "play again: a table shows no new board");
                games++;
            } else {
                count("backToTheRoom");
                note("back to the room, other decks");
                JsonObject o = null;
                HttpCall c = (HttpCall) Proxy.newProxyInstance(HttpCall.class.getClassLoader(), new Class<?>[] { HttpCall.class },
                        (x, m, a) -> m.getName().equals("getRequestBody") ? new java.io.ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8)) : null);
                for (int i = 0; i < 100 && (o == null || !o.has("code")); i++) { Thread.sleep(100); o = on.api(c, "/api/online/again", "POST"); }
                if (o == null || !o.has("code")) { fail("the room doesn't open again after the game", String.valueOf(o)); throw new Over("no room"); }
                for (Page p : friends) {
                    if (p.lobby.closeCode >= 0) lobbyBack(p);
                    JsonObject l;
                    do { l = p.lobby.nextOfType("lobby", 10000); if (l == null && p.lobby.closeCode >= 0) { lobbyBack(p); l = p.lobby.nextOfType("lobby", 10000); } if (l == null) { fail("a friend doesn't read that the room is open again", p.name); throw new Over("no lobby"); } } while (l.get("started").getAsBoolean());
                    ready(p);
                }
                start(false);
            }
        }
        /** The same connections, another shuffle: what was known of the last game stays allowed only by name. */
        void truthReset() { for (Page p : all) p.wire.leaks.clear(); }

        void hostCloses() throws Exception {
            count("hostCloses");
            note("the host closes the room in the middle");
            on.stopHosting("The host closed Proliferate.");
            await(() -> friends.stream().allMatch(p -> p.ended != null || !p.here()), 8000, "the host closed, a friend's table isn't told");
            for (Page p : friends) if (p.ended != null && !str(p.ended, "reason").contains("The host closed")) fail("a friend reads another reason for the end", p.name + ": " + p.ended);
        }

        void close() {
            hold = false;
            for (Page p : all) p.stop = true;
            try { on.stopHosting("test over"); app.stop("test over"); } catch (RuntimeException e) { fail("closing the room broke: " + e, String.valueOf(e.getStackTrace()[0])); }
            for (Page p : all) { if (p.lobby != null) p.lobby.abort(); if (p.ws != null) p.ws.abort(); }
            try (var f = Files.walk(tmp)) { f.sorted(java.util.Comparator.reverseOrder()).forEach(x -> x.toFile().delete()); } catch (java.io.IOException e) { /* temp */ }
        }
    }

    // ------------------------------------------------------------------ all of them

    static Map<String, Integer> threads() {
        Map<String, Integer> m = new TreeMap<>();
        for (Thread t : Thread.getAllStackTraces().keySet()) m.merge(t.getName().replaceAll("\\d+", "#"), 1, Integer::sum);
        return m;
    }

    static long memory() throws InterruptedException {
        for (int i = 0; i < 3; i++) { System.gc(); Thread.sleep(120); }
        return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20;
    }

    public static void main(String[] args) throws Exception {
        OUT = System.out;
        LiveTests.bridge = Path.of(args[0]);
        out = Path.of(args[1]);
        Files.createDirectories(out);
        Files.createDirectories(LiveTests.bridge.resolve("out"));
        if (args[2].equals("summary")) { SoakSummary.write(out); return; }
        System.setProperty("proliferate.online", "on");
        long first = Long.parseLong(args[3]), t0 = System.currentTimeMillis(), minutes = Long.parseLong(args[5]);
        int max = Integer.parseInt(args[4]);
        OutputStream log = new java.io.BufferedOutputStream(Files.newOutputStream(out.resolve("log-" + first + ".txt")));
        PrintStream p = new PrintStream(new Log(log), true, StandardCharsets.UTF_8);
        System.setOut(p);
        System.setErr(p);
        LiveGame.initForge();
        List<String> precons = new ArrayList<>();
        for (java.io.File f : new java.io.File(LiveGame.PRECONS).listFiles()) if (f.getName().endsWith(".dck")) precons.add(f.getName().replaceFirst("\\.dck$", ""));
        Collections.sort(precons);
        List<java.lang.ref.WeakReference<Game>> old = new ArrayList<>();
        Map<String, Integer> threads0 = null;
        long mem0 = 0, mem = 0;
        int n = 0;
        watchNetwork();
        int again = 0;
        for (; n < max && System.currentTimeMillis() - t0 < minutes * 60000; n++) {
            seed = first + n - again;
            for (int i = 0; !netOk || System.currentTimeMillis() - stalledAt < 3000; i++) { if (i > 400) break; Thread.sleep(500); }
            tableAt = System.currentTimeMillis();
            toldInGame.clear();
            injected.clear();
            hold = false;
            int f0 = failures;
            long g0 = System.currentTimeMillis();
            Room room = null;
            String end = "ok";
            try {
                room = new Room(seed, precons);
                room.open();
                room.start(room.r.nextInt(5) == 0);
                boolean closes = room.r.nextInt(8) == 0;
                int long_ = 120 + room.r.nextInt(400);
                room.play(QUICK ? 40 : long_, QUICK ? BREAK.equals("stuck") ? 90 : 25 : 75);
                if (closes && !room.over()) room.hostCloses();
                else {
                    room.finish();
                    if (room.r.nextInt(3) == 0 && !QUICK) { room.again(); room.play(60 + room.r.nextInt(60), 30); room.finish(); }
                }
            } catch (Over e) {
                end = "stopped: " + e.getMessage();
                if (toldInGame.isEmpty()) fail("test: " + e.getMessage(), room == null ? "" : room.table());
            } catch (Exception | AssertionError e) {
                for (Throwable t = e; t != null; t = t.getCause()) if (t instanceof java.io.IOException) stalledAt = System.currentTimeMillis();   // a line in the lobby broke: played again
                end = "broke: " + e;
                fail("test: the game broke off: " + e, String.valueOf(e.getStackTrace()[0]), List.of(e.getStackTrace()).stream().filter(x -> x.getClassName().contains("FriendsSoak")).findFirst().map(String::valueOf).orElse(""));
            } finally { if (room != null) room.close(); }
            if (room != null && room.truth != null && room.truth.game != null) old.add(new java.lang.ref.WeakReference<>(room.truth.game));
            if (BREAK.equals("threads")) for (int i = 0; i < 2; i++) { Thread t = new Thread(() -> { try { Thread.sleep(1_000_000); } catch (InterruptedException e) { /* end */ } }, "forgotten"); t.setDaemon(true); t.start(); }
            if (BREAK.equals("memory") && room != null) hoard.add(room.truth.game);
            StringBuilder inj = new StringBuilder();
            injected.forEach((k, v) -> inj.append(k).append('=').append(v).append(' '));
            String story = room == null ? "" : String.join("; ", room.story);
            int turns = room == null || room.host.state == null ? 0 : room.host.state.get("turn").getAsInt();
            Room rm = room;
            room = null;
            if (n % 4 == 3 || n == 1) {
                Thread.sleep(3000);   // (sockets and timers of the last game end by themselves)
            }
            boolean spoilt = stalled() && !toldInGame.isEmpty();
            if (spoilt) add("repeated.tsv", seed + "\t" + String.join("; ", toldInGame) + "\n");
            else add("games.tsv", seed + "\t" + (rm == null ? 0 : rm.games) + "\t" + (System.currentTimeMillis() - g0) / 1000 + "\t" + turns + "\t" + (rm == null ? 0 : rm.answers()) + "\t" + (rm == null ? 0 : rm.checked) + "\t" + (failures - f0) + "\t"
                    + (rm == null ? 0 : rm.slowest) + "\t" + inj + "\t" + cut(end, 150) + "\t" + (rm == null ? "" : cut(rm.slowestWhat, 500)) + "\t" + cut(story, 700) + "\n");
            OUT.println("seed " + seed + " " + (System.currentTimeMillis() - g0) / 1000 + " s, turn " + turns + ", faults " + (failures - f0) + ", " + cut(end, 100));
            rm = null;
            if (spoilt) again++;
            if (n == 1 || n % 4 == 3) {
                mem = memory();
                Map<String, Integer> now = threads();
                if (threads0 == null) { threads0 = now; mem0 = mem; }
                add("memory.tsv", seed + "\t" + (n + 1) + "\t" + mem + "\t" + now.values().stream().mapToInt(i -> i).sum() + "\t" + old.stream().filter(w -> w.get() != null).count() + "\n");
            }
        }
        Thread.sleep(4000);
        toldInGame.clear();
        mem = memory();
        long kept = old.stream().filter(w -> w.get() != null).count();
        add("memory.tsv", seed + "\t" + n + "\t" + mem + "\t" + threads().values().stream().mapToInt(i -> i).sum() + "\t" + kept + "\tend\n");
        if (threads0 != null && n >= 5) {
            for (var e : threads().entrySet()) { int more = e.getValue() - threads0.getOrDefault(e.getKey(), 0); if (more >= Math.max(3, n / 2)) fail("threads are left behind: " + e.getKey(), more + " more after " + n + " tables"); }
            if (kept > 2) fail("finished games stay in memory", kept + " of " + old.size() + " games, " + mem0 + " MB then, " + mem + " MB now");
        }
        System.out.println("end");
        log.flush();
        SoakSummary.write(out);
        add("network.tsv", first + "\t" + stalls + "\t" + openStalls + "\n");
        OUT.println("network stalls: connecting " + stalls + ", open lines " + openStalls);
        OUT.println("DONE " + n + " tables, " + failures + " faults");
        if (relay != null) { relay.destroy(); relay.waitFor(5, TimeUnit.SECONDS); }
        System.exit(0);   // (Forge's own threads never end)
    }
}
