// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.util.FileSection;

/**
 * 0.3.8 play with friends: the host is gone and the game goes on, in a friend's own Proliferate (docs/MULTIPLAYER.md "Host switching").
 *
 * Sender, in the host's app: writes the game down (GameTape) and sends it to at most HEIRS friends' apps as it grows. Copy, in a friend's
 * app: plays the same game along, unseen, and says whether it is still the same one (the tape has a fingerprint of the board at every answer
 * and every turn). The host tells the relay who may take over (hashes of tickets); the relay decides who does.
 *
 * What a copy knows (every hand and library) stays in memory: nothing of it is shown, logged or saved.
 *
 * A copy never slows the game down: the sender has its own thread, and a copy that is too slow or not the same any more is dropped.
 */
final class HostSwitch {
    /** Off = no game is written down and none is played along. Also off: a relay that doesn't say ":w" (HOST_SWITCH=off there). */
    static boolean on() { return !"off".equals(System.getProperty("proliferate.hostSwitch", DEFAULT)); }
    static final String DEFAULT = "on";
    static final int HEIRS = 2, VERSION = 1;
    /** Without a word from the host for so long, a friend's app may ask the relay for the room (the relay counts too). */
    static long GONE_MS = Long.getLong("proliferate.hostSwitch.gone", 180_000);
    /** The next heir waits that much longer. */
    static long NEXT_MS = Long.getLong("proliferate.hostSwitch.next", 15_000);
    /** A copy needs memory: this much heap at most allowed and this much free on the PC. */
    static final long HEAP = Long.getLong("proliferate.hostSwitch.heapMb", 2_000) << 20;

    private HostSwitch() {}

    // ------------------------------------------------------------------ the same rules on both PCs

    private static volatile String build;

    /** Same version, same card files (their names and checksums), same Java: only then two PCs play the same game. Null = can't be said. */
    static String build() {
        String b = build;
        if (b != null) return b;
        try {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            d.update((VERSION + "|" + Release.current() + "|" + Runtime.version().feature() + "\n").getBytes(StandardCharsets.UTF_8));
            for (String what : List.of("cardsfolder", "tokenscripts", "editions", "blockdata", "ai", "lists", "languages/en-US.properties")) {
                Path p = Path.of(Platform.forgeRes(what));
                List<Path> files;
                try (var all = Files.walk(p)) { files = all.filter(Files::isRegularFile).sorted(java.util.Comparator.comparing(f -> p.relativize(f).toString().replace('\\', '/'))).collect(Collectors.toList()); }
                for (Path f : files) {
                    String name = what + "/" + p.relativize(f).toString().replace('\\', '/');
                    if (name.endsWith(".zip")) {
                        for (String s : packed(f)) d.update((name + " " + s + "\n").getBytes(StandardCharsets.UTF_8));
                    } else {
                        d.update((name + "\n").getBytes(StandardCharsets.UTF_8));
                        d.update(new String(Files.readAllBytes(f), StandardCharsets.ISO_8859_1).replace("\r\n", "\n").getBytes(StandardCharsets.ISO_8859_1));
                    }
                }
            }
            return build = hex(d.digest()).substring(0, 32);
        } catch (IOException | java.security.NoSuchAlgorithmException | RuntimeException e) {
            System.err.println("[copy] the card files can't be compared: " + e);
            return null;
        }
    }

    /** What a pack of card files holds: name and checksum of each. Line ends don't count: packed on Windows they are "\r\n", on a Mac "\n", and it is the same card. */
    static List<String> packed(Path zip) throws IOException {
        List<String> in = new ArrayList<>();
        try (var z = new java.util.zip.ZipFile(zip.toFile())) {
            for (var e : java.util.Collections.list(z.entries())) {
                if (e.isDirectory()) continue;
                byte[] b;
                try (var i = z.getInputStream(e)) { b = i.readAllBytes(); }
                int n = 0;
                for (int k = 0; k < b.length; k++) if (b[k] != '\r' || k + 1 == b.length || b[k + 1] != '\n') b[n++] = b[k];
                var c = new java.util.zip.CRC32();
                c.update(b, 0, n);
                in.add(e.getName() + " " + c.getValue());
            }
        }
        java.util.Collections.sort(in);
        return in;
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    static String sha(String text) {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    /** Why this PC can't hold a copy; null = it can. */
    static String cannot() {
        if (Platform.ANDROID) return "phone";
        if (Runtime.getRuntime().maxMemory() < HEAP) return "memory";
        // a game takes this program to about 1,400 MB at its largest; what it doesn't have yet must be there, and LOW must still be left then
        long mb = availableMb(), want = Long.getLong("proliferate.hostSwitch.freeMb", LOW + Math.max(300, 1_400 - (Runtime.getRuntime().totalMemory() >> 20)));
        if (mb >= want) return null;
        System.err.println("[copy] memory: " + mb + " MB available, " + want + " wanted");
        return "memory";
    }

    private static final long LOW = Long.getLong("proliferate.hostSwitch.lowMb", 700);

    /** While a copy plays along: the PC or this app runs out of memory. */
    private static boolean tight() {
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory() > r.maxMemory() / 100 * 88 || availableMb() < LOW;
    }

    private static volatile long available, readAt;

    /**
     * What a program can have right now. On a Mac and on Linux "free" is nearly nothing on a healthy computer too: they keep files in memory that they give
     * up at once. Not to be read there: half of what is built in.
     */
    static synchronized long availableMb() {
        long now = System.currentTimeMillis();
        if (readAt != 0 && now - readAt < 3_000) return available;
        long mb = -1, all = 0;
        try {
            if (java.lang.management.ManagementFactory.getOperatingSystemMXBean() instanceof com.sun.management.OperatingSystemMXBean os) {
                mb = os.getFreeMemorySize() >> 20;
                all = os.getTotalMemorySize() >> 20;
            }
        } catch (RuntimeException | LinkageError e) {
            // (stays unknown)
        }
        String on = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT);
        if (!on.startsWith("windows")) {
            long really = -1;
            try { really = on.startsWith("mac") ? macMb(run("/usr/bin/vm_stat")) : linuxMb(java.nio.file.Files.readString(java.nio.file.Path.of("/proc/meminfo"))); } catch (java.io.IOException | RuntimeException e) { /* unknown */ }
            mb = really >= 0 ? really : Math.max(mb, all / 2);
        }
        available = mb;
        readAt = now;
        return mb;
    }

    private static String run(String program) throws java.io.IOException {
        Process p = new ProcessBuilder(program).redirectErrorStream(true).start();
        try {
            if (!p.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) return "";   // (its few lines fit into the pipe)
            return new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return "";
        } finally {
            p.destroy();
        }
    }

    /** vm_stat's pages that are free or given up at once; -1 = not to be read. */
    static long macMb(String t) {
        java.util.regex.Matcher size = java.util.regex.Pattern.compile("page size of (\\d+) bytes").matcher(t);
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^Pages (free|inactive|speculative):\\s+(\\d+)\\.").matcher(t);
        long pages = 0;
        boolean any = false;
        while (m.find()) { any |= m.group(1).equals("free"); pages += Long.parseLong(m.group(2)); }
        return any && size.find() ? pages * Long.parseLong(size.group(1)) >> 20 : -1;
    }

    static long linuxMb(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?m)^MemAvailable:\\s+(\\d+) kB").matcher(t);
        return m.find() ? Long.parseLong(m.group(1)) >> 10 : -1;
    }

    // ------------------------------------------------------------------ the decks, as text and back

    static String text(Deck d) { return String.join("\n", DeckSerializer.serializeDeck(d)); }
    static Deck deck(String text) { return DeckSerializer.fromSections(FileSection.parseSections(java.util.Arrays.asList(text.split("\n")))); }

    private static String plain(Deck d) { return text(d).replaceAll("(?m)^Deck Type=.*\n?", ""); }

    /** The same decks read again from their text, as the copies get them (then all play with the very same ones); null = one doesn't come back whole. */
    static List<Deck> again(List<Deck> decks) {
        List<Deck> out = new ArrayList<>();
        for (Deck d : decks) {
            try {
                Deck once = deck(text(d));   // (gets "Deck Type=Constructed", which a pasted list doesn't have)
                if (once == null || !plain(once).equals(plain(d))) return null;
                Deck r = deck(text(once));   // from the very text the copies get
                if (r == null || !text(r).equals(text(once)) || r.getMain().countAll() != d.getMain().countAll()) return null;
                out.add(r);
            } catch (RuntimeException e) {
                return null;
            }
        }
        return out;
    }

    static JsonObject setup(AiStyles.Setup s) {
        JsonObject o = new JsonObject(), st = new JsonObject();
        s.styles().forEach(st::addProperty);
        o.add("styles", st);
        o.addProperty("life", s.startingLife());
        o.addProperty("aiMulligans", s.aiMulligans());
        o.addProperty("houseRules", s.houseRules());
        o.addProperty("spread", s.spreadAttacks());
        o.addProperty("freeMulligan", s.freeMulligan());
        return o;
    }

    static AiStyles.Setup setup(JsonObject o) {
        Map<String, String> st = new java.util.LinkedHashMap<>();
        for (var e : o.getAsJsonObject("styles").entrySet()) st.put(e.getKey(), e.getValue().getAsString());
        return new AiStyles.Setup(st, o.get("life").getAsInt(), o.get("aiMulligans").getAsBoolean(), o.get("houseRules").getAsBoolean(), o.get("spread").getAsBoolean(), o.get("freeMulligan").getAsBoolean());
    }

    private static void trace(String s) { if (TRACE) System.err.println("[copy " + java.time.LocalTime.now() + "] " + s); }
    private static final boolean TRACE = Boolean.getBoolean("proliferate.hostSwitch.trace");

    static String str(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
    static int num(JsonObject o, String k) { try { return o.has(k) ? o.get(k).getAsInt() : 0; } catch (RuntimeException e) { return 0; } }

    // ------------------------------------------------------------------ the host's side

    /** One room's. Lives as long as the room. */
    static final class Sender {
        final OnlineHost host;
        final OnlineHost.Room room;
        /** The game that is written down now (null = none), and what a copy needs to begin it. */
        private volatile GameTape tape;
        private volatile JsonObject game;
        private final List<Heir> heirs = new ArrayList<>();   // guarded by this
        private volatile boolean over;
        private String said = "";
        private volatile String told;
        private Thread thread;

        static final class Heir {
            final OnlineHost.Session s;
            final OnlineHost.Guest guest;
            final String ticket, why;
            boolean begun, bad, busy, old;   // old: it came with a copy that does not go on from there
            int sent, has, read, turn, tries;
            long horizon = -1, sentAt, heardAt = System.currentTimeMillis();
            String roster = "";
            Heir(OnlineHost.Session s, OnlineHost.Guest g, String ticket, String why) { this.s = s; guest = g; this.ticket = ticket; this.why = why; }
        }

        Sender(OnlineHost host, OnlineHost.Room room) { this.host = host; this.room = room; }

        /** A friend's own app offers to play along. */
        synchronized void offer(OnlineHost.Session s, OnlineHost.Guest g, JsonObject m) {
            String mine = build(), why = !on() ? "off" : num(m, "v") != VERSION || mine == null || !mine.equals(str(m, "build")) ? "version" : str(m, "cannot");
            heirs.removeIf(h -> { boolean same = h.guest == g; if (same && h.s != s) h.s.conn.close(4000, "replaced"); return same; });
            Heir h = new Heir(s, g, host.randomId(24), why);
            h.has = num(m, "n");
            JsonObject now = game;
            GameTape t = tape;
            // the copy it has is one of this very game, up to an entry both know: it goes on from there
            if (now != null && t != null && h.has > 0 && str(m, "g").equals(str(now, "g")) && t.hash(h.has).equals(str(m, "h"))) { h.begun = true; h.sent = h.read = h.has; }
            h.old = m.has("g") && !h.begun;
            heirs.add(h);
            count();
            System.err.println("[copy] " + g.name + "'s app " + (why.isEmpty() ? "can play along" + (h.begun ? " (goes on at " + h.sent + ")" : "") : "can't play along: " + why));
            if (!why.isEmpty()) { JsonObject o = new JsonObject(); o.addProperty("type", "copyNo"); o.addProperty("why", why); s.sendJson(o); }
            start();
        }

        synchronized void at(OnlineHost.Session s, JsonObject m) {
            for (Heir h : heirs) if (h.s == s && str(m, "g").equals(game == null ? "" : str(game, "g"))) {
                h.read = num(m, "n");
                h.turn = num(m, "turn");
                h.busy = m.has("busy");
                h.heardAt = System.currentTimeMillis();
                if (m.has("bad") && !h.bad && h.begun) {
                    boolean again = h.tries++ < 1 && !str(m, "bad").equals("memory");   // once more from the start, then this app is no heir in this game
                    System.err.println("[copy] " + h.guest.name + "'s copy " + (again ? "begins anew: " : "is dropped: ") + str(m, "bad"));
                    if (again) { h.begun = false; h.read = h.sent = 0; } else h.bad = true;
                }
            }
        }

        synchronized void left(OnlineHost.Session s) { heirs.removeIf(h -> h.s == s); count(); }

        /** A game begins: its tape, or null when nobody could play along. what: everything a copy needs besides the tape. */
        synchronized GameTape begin(JsonObject what) {
            end();
            GameTape t = GameTape.record();
            what.addProperty("type", "copyGame");
            what.addProperty("g", host.randomId(12));
            what.addProperty("secret", java.util.Base64.getEncoder().encodeToString(t.secret));
            game = what;
            tape = t;
            t.onEntry = this::ring;
            t.hold = this::holds; t.onShow = this::show;
            start();
            return t;
        }

        /** This app has taken the game over: it goes on writing the same tape. */
        synchronized void goOn(GameTape t, JsonObject what) { game = what; tape = t; t.onEntry = this::ring; t.hold = this::holds; t.onShow = this::show; start(); }

        synchronized void end() {
            if (tape != null) tape.close();
            tape = null;
            game = null;
            for (Heir h : heirs) { if (h.begun) tellOver(h); h.begun = h.bad = false; h.tries = 0; h.sent = h.read = h.has = 0; h.horizon = -1; h.roster = ""; }
        }

        private static void tellOver(Heir h) { h.s.sendJson(OnlineHost.simple("copyOver", "")); }

        synchronized void close() { over = true; end(); heirs.clear(); }

        private void start() {
            if (thread != null || over) return;
            thread = new Thread(this::run, "copy-sender");
            thread.setDaemon(true);
            thread.setPriority(Thread.MIN_PRIORITY + 1);
            thread.start();
        }

        private void run() {
            while (!over) {
                try {
                    // an answer goes out at once: if this PC dies now, nobody has to give it again
                    synchronized (bell) { if (!rang) bell.wait(1000); }
                    Thread.sleep(150);
                    synchronized (bell) { rang = false; }
                } catch (InterruptedException e) { return; }
                try { step(tape == null ? null : host.roster(room)); } catch (RuntimeException e) { System.err.println("[copy] sending failed: " + e); }
            }
        }

        /** Who may take over, as the relay knows it. */
        private volatile List<String> safe = List.of();
        private volatile boolean toldWait;

        /** This PC's line is down and one of them is on the other side: what is played here now would be thrown away. */
        private boolean holds() {
            if (safe.isEmpty() || !host.lineDown(room)) { toldWait = false; return false; }
            synchronized (this) { for (Heir h : active()) if (!host.overRelay(room, h.s)) return false; }   // (on the home network: still here)
            if (!toldWait) {   // once each time: the table says all the while that the line is down, and what comes after 3 minutes
                toldWait = true;
                System.err.println("[copy] this PC's line is down: the answer waits");
                host.tellHost(OnlineHost.simple("notice", "Your internet dropped. Your answer waits until it is back."));
            }
            return true;
        }

        private final Object bell = new Object();
        private boolean rang;
        private void ring() { synchronized (bell) { rang = true; bell.notifyAll(); } }

        private List<Heir> active() {
            List<Heir> l = heirs.stream().filter(h -> h.why.isEmpty() && !h.bad).collect(Collectors.toList());
            return l.size() > HEIRS ? l.subList(0, HEIRS) : l;
        }

        private List<String> order = List.of();   // who may take over first

        private static final int FAR = 150;   // so many answers behind = too far to take over soon
        private static final int PART = 200, AHEAD = 1500;

        /** people = who sits where (null: this table can't be handed over). Asked for before this lock is taken: the room has its own. */
        synchronized void step(JsonObject people) {
            if (over) return;   // (handed over in the meantime: "nobody" now would take the way back away again)
            GameTape t = tape;
            JsonObject g = game;
            boolean may = t != null && t.broken() == null && people != null;
            if (host.handsOff(room)) {   // the relay doesn't do it any more (switched off there): the game goes on as ever, nobody plays along
                for (Heir h : heirs) if (h.begun || h.old) { tellOver(h); h.begun = h.old = false; h.sent = h.read = h.has = 0; h.horizon = -1; h.roster = ""; }
                if (!said.isEmpty() || !safe.isEmpty()) { said = ""; safe = List.of(); host.keepReturn(room, false); }   // (safe: a new link has emptied "said" already; an answer would go on waiting for the line)
                order = List.of();
                tellTable(false, List.of(), List.of(), t != null);
                return;
            }
            List<Heir> good = new ArrayList<>(), known = new ArrayList<>();   // near enough to take over at once; and all who may ask the relay
            if (may) for (Heir h : active()) {
                if (!h.begun) {
                    JsonObject o = g.deepCopy();
                    h.s.sendJson(o);
                    h.begun = true;
                    h.sent = h.read = 0;
                    h.horizon = -1;
                }
                JsonObject r = people.deepCopy();
                r.addProperty("ticket", h.ticket);
                r.addProperty("rank", order.isEmpty() ? 0 : order.contains(h.guest.id) ? order.indexOf(h.guest.id) : order.size());
                r.addProperty("me", h.guest.id);
                String text = r.toString();
                if (!text.equals(h.roster)) { h.roster = text; h.s.sendJson(r); }
                send(h, t, false);
                if (h.busy || System.currentTimeMillis() - h.heardAt >= 60_000) continue;
                known.add(h);   // (still far behind, or not begun yet: it has what is written down, and asks when it has caught up. Unknown to the relay it would be refused for good)
                if (h.read > 0 && t.size() - h.read < FAR) good.add(h);
            }
            good.sort(java.util.Comparator.comparingInt(h -> t.size() - h.read < 60 ? 0 : 1));   // (who is slow comes second; else who offered first)
            order = good.stream().map(h -> h.guest.id).collect(Collectors.toList());
            known.sort(java.util.Comparator.comparingInt(h -> good.contains(h) ? order.indexOf(h.guest.id) : HEIRS));
            tellRelay(known);
            tellTable(t != null && may, good, known, t != null);
        }

        /** On the game's thread: only puts what there is into the line, waits for nobody. */
        private synchronized void show() {
            GameTape t = tape;
            if (t == null || over) return;
            for (Heir h : active()) if (h.begun) send(h, t, false);
        }
        volatile int packets;   // for the tests

        private void send(Heir h, GameTape t, boolean last) {
            for (int parts = 0; parts < 3 && (last || h.sent - h.read < AHEAD); parts++) {
                JsonObject p = t.since(h.sent, PART);
                int n = p.getAsJsonArray("e").size();
                long z = p.get("h").getAsLong(), now = System.currentTimeMillis();
                if (n == 0 && z == h.horizon) return;   // (how far the game has gone is said too, as soon as somebody is asked: what the AI did up to there was seen, a copy must not play it another way)
                p.addProperty("type", "tape");
                p.addProperty("g", str(game, "g"));
                h.s.sendJson(p);
                packets++;
                trace("sent " + h.guest.name + " " + h.sent + "+" + n + " up to " + z);
                h.sent += n;
                h.horizon = z;
                h.sentAt = now;
                if (n > 0 && !last) host.askRelay(room);
                if (n < PART) return;
            }
        }

        private void tellRelay(List<Heir> good) {
            String w = "W" + good.stream().map(h -> sha(h.ticket)).collect(Collectors.joining(","));
            if (w.equals(said) || said.isEmpty() && good.isEmpty()) return;
            if (host.relaySays(room, w)) { said = w; safe = good.stream().map(h -> h.guest.name).collect(Collectors.toList()); host.keepReturn(room, !good.isEmpty()); }
        }

        /** The relay's link is new: it may not know the list any more. */
        synchronized void again() {
            said = "";
            if (host.handsOff(room)) tellTable(false, List.of(), List.of(), told != null);   // (at once: who comes back now is greeted with it)
        }

        /** Everybody reads whose Proliferate could run the game on, or that nobody's can. */
        private void tellTable(boolean may, List<Heir> good, List<Heir> known, boolean game) {
            if (!game) { told = null; return; }
            JsonObject m = new JsonObject();
            m.addProperty("type", "heirs");
            JsonArray a = new JsonArray();
            if (may) for (Heir h : good) a.add(h.guest.name);
            m.add("names", a);
            JsonArray c = new JsonArray();   // whose app still catches up: it can go on too, only later
            if (may) for (Heir h : known) if (!good.contains(h)) c.add(h.guest.name);
            if (c.size() > 0) m.add("coming", c);
            if (told != null && told.equals(m.toString())) return;
            told = m.toString();
            host.tellAll(room, m);
        }

        /** For the host's room, before the game: whose app can play along. Null = nobody may at this table. (Waits for no lock: the room holds its own.) */
        JsonArray ready(OnlineHost.Room r) {
            if (!OnlineHost.goesOn(r)) return null;
            JsonArray a = new JsonArray();
            for (String n : able) a.add(n);
            return a;
        }
        private volatile List<String> able = List.of();
        private void count() { able = heirs.stream().filter(h -> h.why.isEmpty() && !h.bad).map(h -> h.guest.name).collect(Collectors.toList()); }

        /** What a table that is just opened is told. */
        JsonObject heirs() { String t = told; return t == null ? null : JsonParser.parseString(t).getAsJsonObject(); }

        /** The host leaves for good: everything goes out, the heirs know, the relay too. False = there is nobody. */
        synchronized boolean handOver() {
            GameTape t = tape;
            if (t == null || said.length() < 10) return false;
            t.close();
            JsonObject bye = OnlineHost.simple("copyBye", "");
            for (Heir h : active()) if (h.begun) { send(h, t, true); h.s.sendJson(bye); }
            over = true;
            tape = null;
            return host.relaySays(room, "V");
        }
    }

    // ------------------------------------------------------------------ the friend's side

    /** The app's one copy, of the table its owner sits at as a friend. */
    static final class Copy implements Net.WsListener {
        final AppServer app;
        final String base, code, key, url;
        private final Net.Client http = Net.client(Duration.ofSeconds(8), false);
        private volatile Net.WebSocket ws;
        private volatile boolean closed, bye, refused, claiming;
        private volatile long lostAt;   // since when the host's side is silent; 0 = it is there
        volatile AppServer.Heirloom game;   // the copy itself
        private volatile GameTape tape;
        private volatile JsonObject what, roster;
        private volatile String bad;
        private int tries, saidAt = -1;
        private long saidWhen;
        private boolean saidBusy, warmed;
        private int tight;
        final String newKey;

        Copy(AppServer app, String base, String code, String key) {
            this.app = app;
            this.base = base;
            this.code = code;
            this.key = key;
            url = base + "/g/" + code;
            newKey = app.online().randomId(18);
            Thread t = new Thread(this::run, "copy");
            t.setDaemon(true);
            t.start();
        }

        boolean serves(String base, String code, String key) { return !closed && this.base.equals(base) && this.code.equalsIgnoreCase(code) && this.key.equals(key); }

        /** For the tests and the log: how the copy is doing. */
        JsonObject state() {
            JsonObject o = new JsonObject();
            GameTape t = tape;
            o.addProperty("room", code);
            o.addProperty("linked", ws != null);
            o.addProperty("copy", t != null);
            if (t != null) { o.addProperty("entries", t.size()); o.addProperty("behind", t.behind()); o.addProperty("turn", t.turnReached); }
            if (bad != null) o.addProperty("bad", bad);
            if (lostAt != 0) o.addProperty("lostFor", (System.currentTimeMillis() - lostAt) / 1000);
            return o;
        }

        void stop() {
            closed = true;
            Net.WebSocket w = ws;
            ws = null;
            if (w != null) w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "left");
            drop();
        }

        private void drop() {
            GameTape t = tape;
            tape = null;
            what = null;
            if (t != null && !t.isLive()) t.close();
            AppServer.Heirloom g = game;
            game = null;
            if (g != null) g.drop();
        }

        private void run() {
            while (!closed) {
                try {
                    if (ws == null && !refused) connect();
                    report();
                    AppServer.Heirloom g = game;
                    if (g != null) g.hurry(lostAt != 0);   // (everybody waits for it)
                    if (lostAt != 0 && !claiming && (ws == null)) maybeClaim();
                    Thread.sleep(ws == null ? 2000 + (int) (Math.random() * 1000) : 1000);
                } catch (InterruptedException e) {
                    return;
                } catch (RuntimeException e) {
                    System.err.println("[copy] " + e);
                    try { Thread.sleep(2000); } catch (InterruptedException x) { return; }
                }
                if (lostAt != 0 && System.currentTimeMillis() - lostAt > 20 * 60_000L) stop();   // nobody came
            }
        }

        private void connect() throws InterruptedException {
            try {
                http.webSocket(URI.create(url), Duration.ofSeconds(8), this).get(12, java.util.concurrent.TimeUnit.SECONDS);
            } catch (java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) {
                if (lostAt == 0) lostAt = System.currentTimeMillis();
            }
        }

        @Override public void onOpen(Net.WebSocket w) {
            ws = w;
            JsonObject m = new JsonObject();
            m.addProperty("type", "copy");
            m.addProperty("room", code);
            m.addProperty("key", key);
            m.addProperty("v", VERSION);
            m.addProperty("build", String.valueOf(build()));
            String no = cannot();
            if (no != null) m.addProperty("cannot", no);
            else if (!warmed) {   // the cards are read before the game begins, not while it is already running
                warmed = true;
                Thread c = new Thread(() -> { try { LiveGame.initForge(); } catch (RuntimeException e) { System.err.println("[copy] the cards: " + e); } }, "copy-cards");
                c.setDaemon(true);
                c.start();
            }
            GameTape t = tape;
            JsonObject g = what;
            if (t != null && g != null && bad == null) {
                int n = t.read();
                m.addProperty("g", str(g, "g"));
                m.addProperty("n", n);
                m.addProperty("h", t.hash(n));
            }
            w.sendText(m.toString());
        }

        @Override public void onText(Net.WebSocket w, String text) {
            if (w != ws || closed) return;
            if (text.equals(FriendPulse.BEAT)) { w.sendText(FriendPulse.BEAT); return; }
            try {
                JsonObject m = JsonParser.parseString(text).getAsJsonObject();
                switch (str(m, "type")) {
                    case "copyGame" -> begin(m);
                    case "tape" -> {
                        lostAt = 0;
                        trace("got " + num(m, "n") + "+" + m.getAsJsonArray("e").size() + " up to " + m.get("h") + ", played " + (tape == null ? -1 : tape.read()));
                        GameTape t = tape;
                        if (t != null && what != null && str(m, "g").equals(str(what, "g")) && !t.add(m)) { w.abort(); gone(w); }
                    }
                    case "copyPeople" -> { lostAt = 0; roster = m; }
                    case "copyOver" -> { lostAt = 0; drop(); bad = null; }
                    case "copyBye" -> bye = true;
                    case "copyNo" -> { System.err.println("[copy] this app can't play along: " + str(m, "why")); if (!str(m, "why").equals("memory")) refused = true; else drop(); }
                    case "refused", "closed", "error" -> { refused = true; System.err.println("[copy] the host says no"); }
                    default -> { }
                }
            } catch (RuntimeException e) {
                System.err.println("[copy] a message from the host failed: " + e);
            }
        }

        @Override public void onClose(Net.WebSocket w, int c, String reason) {
            if (c == 4001 && w == ws) { ws = null; stop(); return; }   // the host closed the room
            gone(w);
        }
        @Override public void onError(Net.WebSocket w, Throwable e) { gone(w); }
        private void gone(Net.WebSocket w) {
            if (w != ws) return;
            ws = null;
            if (lostAt == 0) lostAt = System.currentTimeMillis();
        }

        private void begin(JsonObject m) {
            drop();
            bad = null;
            bye = false;
            saidAt = -1;
            lostAt = 0;
            if (tries++ > 30) return;
            try {
                what = m;
                tape = GameTape.copy(java.util.Base64.getDecoder().decode(str(m, "secret")));
                game = app.heirloom(m, tape);
            } catch (RuntimeException e) {
                bad = "it doesn't begin";
                System.err.println("[copy] doesn't begin: " + e);
            }
        }

        /** Every few seconds, when there is something new: how far the copy is, or that it isn't the same game any more. */
        private void report() {
            GameTape t = tape;
            JsonObject g = what;
            if (g == null) return;
            if (bad == null && t != null) {
                if (t.differs() != null) bad = "another board";
                else if (game != null && game.died()) bad = "it stopped";
                else if ((tight = tight() ? tight + 1 : 0) > 4) bad = "memory";   // (this PC needs it for other things: the copy goes)
            }
            if (bad != null && t != null) { t.close(); tape = null; AppServer.Heirloom x = game; game = null; if (x != null) x.drop(); t = null; }
            Net.WebSocket w = ws;
            int at = bad != null ? -2 : t == null ? -1 : t.read();
            long now = System.currentTimeMillis();
            boolean busy = app.busy();
            if (busy != saidBusy) saidAt = -1;
            if (w == null || at == -1 || at == saidAt && now - saidWhen < 20_000 || now - saidWhen < 3_000 && at != -2) return;
            JsonObject m = new JsonObject();
            m.addProperty("type", "copyAt");
            m.addProperty("g", str(g, "g"));
            m.addProperty("n", Math.max(0, at));
            if (t != null) m.addProperty("turn", t.turnReached);
            if (bad != null) m.addProperty("bad", bad);
            if (busy) m.addProperty("busy", true);   // (a game or a room of its own: it can't take this one over now)
            saidBusy = busy;
            w.sendText(m.toString());
            saidAt = at;
            saidWhen = now;
        }

        // ------------------------------------------------------------------ taking over

        private void maybeClaim() {
            GameTape t = tape;
            JsonObject r = roster;
            if (t == null || r == null || bad != null || t.behind() > 0 || app.busy()) return;
            long wait = (bye ? 0 : GONE_MS) + num(r, "rank") * NEXT_MS;
            if (System.currentTimeMillis() - lostAt < wait) return;
            claiming = true;
            trace("asks"); System.err.println("[copy] the host is gone: asking the relay for room " + code);
            app.online().takeOver(this, base, code, str(r, "ticket"), r, what, t);
        }

        /** The relay said no: another one runs it, the host is there again, or it is too early (seconds > 0). */
        void notYet(int seconds) {
            if (seconds > 0) lostAt = Math.max(lostAt, System.currentTimeMillis() - GONE_MS + seconds * 1000L);
            else lostAt = System.currentTimeMillis();
            bye = false;
            claiming = false;
        }

        /** This app is the host now: the copy belongs to the room. */
        void done() {
            closed = true;
            tape = null;
            game = null;
        }
    }
}
