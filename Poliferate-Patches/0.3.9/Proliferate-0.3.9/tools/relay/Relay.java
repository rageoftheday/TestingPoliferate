// Proliferate relay. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE). Single file, JDK 17+ only, no other dependencies.
//
//   java Relay.java [--port 7874] [--bind 0.0.0.0] [--trust-proxy false] [--client-ip-header Fly-Client-IP]
//                   [--room-mb 3072] [--ip-mb-day 6144] [--rooms-per-ip 3] [--tls-keystore relay.p12 --tls-password-env RELAY_TLS_PASS]
//   java Relay.java --self-test      (checks this Java can run the relay and its address/budget rules; exit code 0 = fine)
//
// "Play with friends" without port forwarding (docs/MULTIPLAYER.md). The host's Proliferate connects OUT to this relay and
// registers its room code; friends connect to the relay with that code; the relay passes WebSocket messages both ways, text or packed (binary).
// The game itself (Forge) runs on the host's computer; the relay only forwards, keeps nothing on disk and never reads
// the game messages.
//
//   GET /host        WebSocket for a host. Frames (first letter = kind):
//                      host -> relay  "H<room>:<key>"  register room (6 letters/digits); the key (random, from the host)
//                                                      lets the same host take its room back after a dropped link
//                                     "M<id>:<text>"   text for guest id      "C<id>:<code>:<reason>"  close guest id
//                                     "P"              are you there? (answered with "P")
//                                     a binary message is "M<id>:" and then the bytes for that guest (and the same back)
//                                     ":b" after the key asks whether binary messages pass here (0.3.6); a yes is "K<room>:b"
//                      relay -> host  "K<room>" registered   "E<reason>" refused (Etaken, Efull, Ebad)
//                                     "O<id>" guest connected   "M<id>:<text>" from guest id   "C<id>" guest left
//   GET /g/<room>    WebSocket for a guest: plain text frames, passed to/from the host unchanged.
//   GET /health      "ok" (for the hosting platform's health check)
//
// Limits: rooms expire (12 h, or 30 min without traffic, or 2 min after the host's link dropped), guest frames 64 KB,
// host frames 2 MB, 24 guest connections per room, 500 rooms, 32 connections and 120 new connections a minute per address,
// 20 unknown room codes per address per 10 minutes, then that address waits 10 minutes (a code whose room was open in the last
// 30 minutes, and every code in the first 5 minutes after a start, is not counted: those are friends coming back).
// R15 live-friends (traffic budget, so nobody can use a public relay as a free pipe on its host's bill): at most
// --rooms-per-ip rooms per host address; each room may pass --room-mb MB in its life (then it closes with "Elimit" and
// its code stays refused for 12 h); each address may pass --ip-mb-day MB a day; each guest at most 60 messages a second
// (bursts of 300), then it is read more slowly, and cut only when it keeps flooding; a room over 20,000 messages a minute
// is slowed down too. Old per-address entries are forgotten by the sweeper.
// Behind a proxy (--trust-proxy true) the client address is --client-ip-header if given (e.g. Fly-Client-IP), else the
// LAST X-Forwarded-For entry (the one the proxy itself added; earlier entries can be written by the client), else X-Real-IP.
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;

public class Relay {
    static final int GUEST_FRAME = 64 * 1024, HOST_FRAME = 2 * 1024 * 1024, MAX_GUESTS = 24, MAX_ROOMS = 500;
    // 0.3.6: a friend holds two connections (room and table), a reload two more for a moment: a host and five friends in one house fit
    static final int MAX_CONNS_PER_IP = 32, MAX_NEW_PER_MIN = 120, MAX_UNKNOWN_CODES = 20, MAX_CONNS = 2000;
    static final long ROOM_LIFE_MS = 12 * 3600_000L, IDLE_MS = 30 * 60_000L, HOST_GONE_MS = 2 * 60_000L, HOLD_MS = 6_000L, PING_MS = 30_000L;
    // a connection that has this much not yet taken is closed; so is the one that is furthest behind when all together have too much
    // (40 friends who stopped reading filled the memory at 8 MB each, and every room was lost)
    static final long QUEUE_BYTES = 1024 * 1024, QUEUE_BYTES_ALL = 32L * 1024 * 1024;
    static final AtomicLong queuedAll = new AtomicLong();
    static final String GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    // R15 live-friends: traffic budgets (see the header)
    static final long DAY_MS = 24 * 3600_000L, SPENT_CODE_MS = ROOM_LIFE_MS;
    static final int ROOM_MSGS_PER_MIN = 20_000;
    // 0.3.6: over this a guest is read more slowly (nothing is lost); only who keeps flooding (SLOWED_MAX in a row) is cut
    static final double GUEST_MSGS_PER_SEC = 60, GUEST_MSGS_BURST = 300;
    static final int SLOWED_MAX = 900;
    static long roomBytes = 3072L * 1024 * 1024, ipBytesDay = 6144L * 1024 * 1024;
    static int roomsPerIp = 3;
    static String clientIpHeader = null;
    static long sweepMs = 15_000;
    /** Per address: bytes passed in the current day window. */
    static final Map<String, Usage> ipUsage = new ConcurrentHashMap<>();
    /** Room codes closed for going over their traffic budget: refused until the time given. */
    static final Map<String, Long> spentCodes = new ConcurrentHashMap<>();

    static final class Usage {
        volatile long windowStart = System.currentTimeMillis();
        final AtomicLong bytes = new AtomicLong();
    }

    static boolean trustProxy = false;
    static final Map<String, Room> rooms = new ConcurrentHashMap<>();
    static final Map<String, AtomicInteger> perIp = new ConcurrentHashMap<>();
    static final Map<String, Deque<Long>> newConns = new ConcurrentHashMap<>();
    static final Map<String, Deque<Long>> unknownCodes = new ConcurrentHashMap<>();
    static final Map<String, Long> blocked = new ConcurrentHashMap<>();
    /**
     * 0.3.6: codes of rooms that were open a while ago, until when: friends who keep trying while their host is away are not guessing,
     * so they are not blocked. After a restart the relay knows none: then nobody is blocked for START_MS.
     */
    static final Map<String, Long> known = new ConcurrentHashMap<>();
    static final long KNOWN_MS = 30 * 60_000L, START_MS = 5 * 60_000L, startedAt = System.currentTimeMillis();
    /** The same unknown code again from the same address is no other guess: a table left open after its game kept the whole home out. */
    static final Map<String, Long> tried = new ConcurrentHashMap<>();
    static void guess(String code, String ip) {
        if (!guessing(code)) return;
        long now = System.currentTimeMillis();
        tried.values().removeIf(at -> now - at > 10 * 60_000);
        if (tried.put(ip + " " + code, now) == null && !rate(unknownCodes, ip, MAX_UNKNOWN_CODES, 10 * 60_000)) blocked.put(ip, now + 10 * 60_000);
    }

    static boolean guessing(String code) {
        long now = System.currentTimeMillis();
        return now - startedAt > START_MS && known.getOrDefault(code, 0L) < now;
    }

    static final AtomicInteger conns = new AtomicInteger();
    static final AtomicLong framesForwarded = new AtomicLong();

    public static void main(String[] args) throws Exception {
        Map<String, String> opt = new HashMap<>();
        for (int i = 0; i + 1 < args.length; i += 2) opt.put(args[i].replaceFirst("^--", ""), args[i + 1]);
        if (args.length > 0 && args[0].equals("--self-test")) System.exit(selfTest() ? 0 : 1);
        int port = Integer.parseInt(opt.getOrDefault("port", System.getenv().getOrDefault("PORT", "7874")));
        String bind = opt.getOrDefault("bind", "0.0.0.0");
        trustProxy = Boolean.parseBoolean(opt.getOrDefault("trust-proxy", "false"));
        String hdr = opt.get("client-ip-header");
        clientIpHeader = hdr == null || hdr.isBlank() ? null : hdr.trim().toLowerCase(Locale.ROOT);
        roomBytes = Long.parseLong(opt.getOrDefault("room-mb", "3072")) * 1024 * 1024;
        ipBytesDay = Long.parseLong(opt.getOrDefault("ip-mb-day", "6144")) * 1024 * 1024;
        roomsPerIp = Integer.parseInt(opt.getOrDefault("rooms-per-ip", "3"));
        sweepMs = Long.parseLong(opt.getOrDefault("sweep-seconds", "15")) * 1000;
        ServerSocket server;
        if (opt.containsKey("tls-keystore")) {   // optional: wss:// directly (else put it behind a TLS proxy, see docs)
            char[] pass = System.getenv().getOrDefault(opt.getOrDefault("tls-password-env", "RELAY_TLS_PASS"), "").toCharArray();
            KeyStore ks = KeyStore.getInstance("PKCS12");
            try (FileInputStream in = new FileInputStream(opt.get("tls-keystore"))) { ks.load(in, pass); }
            KeyManagerFactory kmf = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
            kmf.init(ks, pass);
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(kmf.getKeyManagers(), null, null);
            server = ctx.getServerSocketFactory().createServerSocket();
        } else {
            server = new ServerSocket();
        }
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress(InetAddress.getByName(bind), port), 200);
        log("Proliferate relay listening on " + bind + ":" + port + (opt.containsKey("tls-keystore") ? " (TLS)" : "")
                + "; budgets: " + roomBytes / (1024 * 1024) + " MB per room, " + ipBytesDay / (1024 * 1024) + " MB per address a day, "
                + roomsPerIp + " rooms per address" + (trustProxy ? "; client address from " + (clientIpHeader != null ? clientIpHeader : "the last X-Forwarded-For entry") : ""));
        Thread sweeper = new Thread(Relay::sweep, "sweeper");
        sweeper.setDaemon(true);
        sweeper.start();
        while (true) {
            Socket s = server.accept();
            Thread t = new Thread(() -> handle(s), "conn");
            t.setDaemon(true);
            t.start();
        }
    }

    static void log(String s) { System.out.println(java.time.LocalDateTime.now().withNano(0) + " " + s); }

    /**
     * R15 live-friends: "java Relay.java --self-test" (or "java -cp out Relay --self-test" after javac). Proves this Java
     * can run the relay and checks the client-address and traffic-budget rules without opening a port. Exit code 0 = fine.
     */
    static boolean selfTest() {
        int fails = 0;
        Map<String, String> h = new HashMap<>();
        h.put("x-forwarded-for", "6.6.6.6, 203.0.113.7");
        trustProxy = false;
        fails += expect(proxiedIp(h) == null, "without --trust-proxy, forwarded headers are ignored");
        trustProxy = true;
        fails += expect("203.0.113.7".equals(proxiedIp(h)), "the LAST X-Forwarded-For entry is the client (the first can be forged)");
        h.put("x-forwarded-for", "203.0.113.8");
        fails += expect("203.0.113.8".equals(proxiedIp(h)), "a single X-Forwarded-For entry");
        h.remove("x-forwarded-for");
        h.put("x-real-ip", "203.0.113.9");
        fails += expect("203.0.113.9".equals(proxiedIp(h)), "X-Real-IP when there is no X-Forwarded-For");
        h.put("fly-client-ip", "198.51.100.4");
        clientIpHeader = "fly-client-ip";
        fails += expect("198.51.100.4".equals(proxiedIp(h)), "--client-ip-header wins");
        clientIpHeader = null;
        trustProxy = false;
        long rb = roomBytes, ib = ipBytesDay;
        roomBytes = 1000;
        ipBytesDay = 1_000_000;
        Room r = new Room("SELF01", "k".repeat(16));
        fails += expect(spend(r, "192.0.2.1", 600), "a room within its budget");
        fails += expect(!spend(r, "192.0.2.1", 600), "a room over its byte budget is refused");
        roomBytes = 1_000_000;
        ipBytesDay = 1000;
        fails += expect(spendIp("192.0.2.2", 900, System.currentTimeMillis()), "an address within its daily budget");
        fails += expect(!spendIp("192.0.2.2", 200, System.currentTimeMillis()), "an address over its daily budget is refused");
        roomBytes = rb;
        ipBytesDay = ib;
        long now = System.currentTimeMillis();
        Deque<Long> old = new ArrayDeque<>();
        old.add(now - 11 * 60_000L);
        unknownCodes.put("192.0.2.3", old);
        Deque<Long> fresh = new ArrayDeque<>();
        fresh.add(now);
        newConns.put("192.0.2.4", fresh);
        blocked.put("192.0.2.5", now - 1);
        blocked.put("192.0.2.6", now + 60_000);
        ipUsage.get("192.0.2.2").windowStart = now - DAY_MS - 1;
        spentCodes.put("SELF02", now - 1);
        int forgot = forgetOld(now);
        fails += expect(!unknownCodes.containsKey("192.0.2.3") && newConns.containsKey("192.0.2.4"), "old rate entries are forgotten, fresh ones kept");
        fails += expect(!blocked.containsKey("192.0.2.5") && blocked.containsKey("192.0.2.6"), "expired blocks are forgotten, current ones kept");
        fails += expect(!ipUsage.containsKey("192.0.2.2") && !spentCodes.containsKey("SELF02"), "old day budgets and spent codes are forgotten");
        fails += expect(forgot >= 4, "forgetOld counted what it dropped (" + forgot + ")");
        System.out.println(fails == 0 ? "relay self-test OK (Java " + System.getProperty("java.version") + ")" : "relay self-test FAILED: " + fails + " check(s)");
        return fails == 0;
    }

    private static int expect(boolean ok, String what) {
        System.out.println((ok ? "  ok   " : "  FAIL ") + what);
        return ok ? 0 : 1;
    }

    // ------------------------------------------------------------------ rooms

    static final class Room {
        final String code, key;
        volatile Conn host;
        volatile String hostIp = "";
        final Map<Integer, Conn> guests = new ConcurrentHashMap<>();
        final AtomicInteger nextId = new AtomicInteger(1);
        final long created = System.currentTimeMillis();
        volatile long lastActivity = created, hostGoneAt = 0;
        // R15 live-friends: traffic budget of this room
        final AtomicLong bytes = new AtomicLong(), minuteMsgs = new AtomicLong();
        volatile long minuteStart = created;
        Room(String code, String key) { this.code = code; this.key = key; }
    }

    /** R15 live-friends: count n bytes (one message) for this room and both addresses. False = over a budget. */
    static boolean spend(Room room, String ip, long n) {
        long now = System.currentTimeMillis();
        if (now - room.minuteStart > 60_000) { room.minuteStart = now; room.minuteMsgs.set(0); }
        boolean ok = room.bytes.addAndGet(n) <= roomBytes;
        room.minuteMsgs.incrementAndGet();
        return spendIp(ip, n, now) && ok;
    }

    /** 0.3.6: a room with very many messages this minute (a board of thousands of tokens, five players) goes on, only slower. It was closed for good. */
    static void slowDown(Room room) {
        if (room.minuteMsgs.get() > ROOM_MSGS_PER_MIN) pause(5);
    }

    static void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    static boolean spendIp(String ip, long n, long now) {
        Usage u = ipUsage.computeIfAbsent(ip, k -> new Usage());
        if (now - u.windowStart > DAY_MS) synchronized (u) { if (now - u.windowStart > DAY_MS) { u.windowStart = now; u.bytes.set(0); } }
        return u.bytes.addAndGet(n) <= ipBytesDay;
    }

    /** R15 live-friends: a room went over its traffic budget: tell the host, close it, keep its code refused for a while. */
    static void overBudget(Room room, String who) {
        spentCodes.put(room.code, System.currentTimeMillis() + SPENT_CODE_MS);
        Conn h = room.host;
        if (h != null) h.sendText("Elimit");
        closeRoom(room, "traffic limit (" + who + ")");
    }

    /**
     * R15 live-friends: forget per-address entries nobody needs any more (before, these maps only ever grew, so a public
     * relay scanned by bots slowly ran out of memory). Returns how many entries were dropped.
     */
    static int forgetOld(long now) {
        int n = 0;
        n += prune(newConns, now, 60_000);
        n += prune(unknownCodes, now, 10 * 60_000);
        for (var e : blocked.entrySet()) if (e.getValue() <= now && blocked.remove(e.getKey(), e.getValue())) n++;
        for (var e : spentCodes.entrySet()) if (e.getValue() <= now && spentCodes.remove(e.getKey(), e.getValue())) n++;
        for (var e : known.entrySet()) if (e.getValue() <= now && known.remove(e.getKey(), e.getValue())) n++;
        for (var e : ipUsage.entrySet()) if (now - e.getValue().windowStart > DAY_MS && ipUsage.remove(e.getKey(), e.getValue())) n++;
        return n;
    }

    private static int prune(Map<String, Deque<Long>> map, long now, long windowMs) {
        int n = 0;
        for (var e : map.entrySet()) {
            Deque<Long> d = e.getValue();
            synchronized (d) {
                while (!d.isEmpty() && now - d.peekFirst() > windowMs) d.removeFirst();
                if (d.isEmpty() && map.remove(e.getKey(), d)) n++;
            }
        }
        return n;
    }

    /** Every 15 s: expire rooms, ping connections (a ping keeps proxies from closing quiet links). */
    static void sweep() {
        while (true) {
            try { Thread.sleep(sweepMs); } catch (InterruptedException e) { return; }
            long now = System.currentTimeMillis();
            int forgot = forgetOld(now);   // R15 live-friends (S4)
            if (forgot > 0) log("forgot " + forgot + " old address entries; tracking " + (newConns.size() + unknownCodes.size() + blocked.size() + ipUsage.size()));
            for (Room r : rooms.values()) {
                String why = now - r.created > ROOM_LIFE_MS ? "expired" : now - r.lastActivity > IDLE_MS ? "idle"
                        : r.host == null && r.hostGoneAt > 0 && now - r.hostGoneAt > HOST_GONE_MS ? "host gone" : null;
                if (why != null) closeRoom(r, why);
            }
            for (Room r : rooms.values()) {
                Conn h = r.host;
                if (h != null) h.ping();
                for (Conn g : r.guests.values()) g.ping();
            }
        }
    }

    static void closeRoom(Room r, String why) {
        if (!rooms.remove(r.code, r)) return;
        known.put(r.code, System.currentTimeMillis() + KNOWN_MS);
        Conn h = r.host;
        if (h != null) h.close(1000, "room " + why);
        for (Conn g : r.guests.values()) g.close(1001, "room " + why);
        log("room closed (" + why + "), " + rooms.size() + " open");
    }

    // ------------------------------------------------------------------ connections

    static String clientIp(Socket s, Map<String, String> headers) {
        String ip = proxiedIp(headers);
        return ip != null ? ip : s.getInetAddress().getHostAddress();
    }

    /**
     * R15 live-friends (S5): the client's address as the proxy in front reports it, or null. The FIRST X-Forwarded-For
     * entry can be written by the client itself (proxies that append rather than replace), which let one address dodge
     * every per-address limit; the LAST entry is the one the proxy added. --client-ip-header (e.g. Fly-Client-IP) wins.
     */
    static String proxiedIp(Map<String, String> headers) {
        if (!trustProxy) return null;
        if (clientIpHeader != null) {
            String v = headers.get(clientIpHeader);
            if (v != null && !v.isBlank()) return v.split(",")[0].trim();
        }
        String f = headers.get("x-forwarded-for");
        if (f != null && !f.isBlank()) {
            String[] parts = f.split(",");
            for (int i = parts.length - 1; i >= 0; i--) if (!parts[i].isBlank()) return parts[i].trim();
        }
        String real = headers.get("x-real-ip");
        if (real != null && !real.isBlank()) return real.trim();
        return null;
    }

    static boolean rate(Map<String, Deque<Long>> map, String ip, int max, long windowMs) {
        Deque<Long> d = map.computeIfAbsent(ip, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        synchronized (d) {
            while (!d.isEmpty() && now - d.peekFirst() > windowMs) d.removeFirst();
            if (d.size() >= max) return false;   // (a refused one is not counted: who keeps trying gets in again)
            d.addLast(now);
            return true;
        }
    }

    static void handle(Socket s) {
        String ip = s.getInetAddress().getHostAddress();
        boolean counted = false;
        try {
            s.setSoTimeout(10_000);   // the HTTP request must arrive quickly
            s.setTcpNoDelay(true);
            InputStream in = s.getInputStream();
            OutputStream out = s.getOutputStream();
            String request = readHead(in);
            if (request == null) { s.close(); return; }
            String[] lines = request.split("\r\n");
            String[] first = lines[0].split(" ");
            if (first.length < 3 || !first[0].equals("GET")) { http(out, 405, "method not allowed"); s.close(); return; }
            Map<String, String> h = new HashMap<>();
            for (int i = 1; i < lines.length; i++) {
                int c = lines[i].indexOf(':');
                if (c > 0) h.put(lines[i].substring(0, c).trim().toLowerCase(Locale.ROOT), lines[i].substring(c + 1).trim());
            }
            ip = clientIp(s, h);
            String path = first[1].replaceAll("[?#].*", "");
            if (path.equals("/health") || path.equals("/")) { http(out, 200, path.equals("/") ? "Proliferate relay" : "ok"); s.close(); return; }
            Long until = blocked.get(ip);
            if (until != null && until > System.currentTimeMillis()) { http(out, 429, "slow down"); s.close(); return; }
            if (!rate(newConns, ip, MAX_NEW_PER_MIN, 60_000)) { http(out, 429, "slow down"); s.close(); return; }
            AtomicInteger n = perIp.computeIfAbsent(ip, k -> new AtomicInteger());
            int mine = n.incrementAndGet(), all = conns.incrementAndGet();   // (both counted before either is asked: the total drifted down)
            if (mine > MAX_CONNS_PER_IP || all > MAX_CONNS) {
                if (n.decrementAndGet() <= 0) perIp.remove(ip, n);
                conns.decrementAndGet();
                http(out, 429, "too many connections");
                s.close();
                return;
            }
            counted = true;
            boolean isHost = path.equals("/host");
            String code = path.matches("/g/[A-Za-z0-9]{6}") ? path.substring(3).toUpperCase(Locale.ROOT) : null;
            if (!isHost && code == null) { http(out, 404, "not found"); s.close(); return; }
            Room room = null;
            if (code != null) {
                room = rooms.get(code);
                if (room == null || room.host == null) {
                    if (room == null) guess(code, ip);
                    http(out, 404, room == null ? "no such room" : "the host is reconnecting");
                    s.close();
                    return;
                }
                if (room.guests.size() >= MAX_GUESTS) { http(out, 503, "room full"); s.close(); return; }
            }
            String key = h.get("sec-websocket-key");
            if (key == null || !"websocket".equalsIgnoreCase(h.getOrDefault("upgrade", "")) || !"13".equals(h.get("sec-websocket-version"))) {
                http(out, 400, "WebSocket only");
                s.close();
                return;
            }
            String accept = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-1")
                    .digest((key + GUID).getBytes(StandardCharsets.ISO_8859_1)));
            out.write(("HTTP/1.1 101 Switching Protocols\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Accept: "
                    + accept + "\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
            out.flush();
            s.setSoTimeout((int) (PING_MS * 4));   // pings every 30 s; nothing at all for 2 minutes = gone
            Conn c = new Conn(s, in, out, isHost ? HOST_FRAME : GUEST_FRAME);
            try {
                if (isHost) hostLoop(c, ip); else guestLoop(c, room, ip);
            } finally {
                c.finish();   // let the writer send what is queued (e.g. "Etaken", the close frame) before the socket closes
            }
        } catch (IOException | RuntimeException | java.security.NoSuchAlgorithmException e) {
            // connection broken: cleaned up below
        } finally {
            if (counted) {
                AtomicInteger n = perIp.get(ip);
                if (n != null && n.decrementAndGet() <= 0) perIp.remove(ip, n);
                conns.decrementAndGet();
            }
            try { s.close(); } catch (IOException e) { /* closed */ }
        }
    }

    static void hostLoop(Conn c, String ip) throws IOException {
        String hello = c.readText();
        if (hello == null || !hello.startsWith("H") || hello.indexOf(':') < 0) { c.close(1002, "expected H<room>:<key>"); return; }
        String code = hello.substring(1, hello.indexOf(':')).toUpperCase(Locale.ROOT), key = hello.substring(hello.indexOf(':') + 1);
        boolean asksBinary = key.endsWith(":b");   // 0.3.6: may this host send packed (binary) messages? A relay that says ":b" back passes them on
        if (asksBinary) key = key.substring(0, key.length() - 2);
        if (!code.matches("[A-Z0-9]{6}") || key.length() < 16 || key.length() > 64) { c.sendText("Ebad"); c.close(1002, "bad room"); return; }
        Room room;
        synchronized (rooms) {
            Long spent = spentCodes.get(code);   // R15 live-friends: a room closed for its traffic budget stays closed
            if (spent != null && spent > System.currentTimeMillis()) { c.sendText("Elimit"); c.close(1013, "traffic limit"); return; }
            room = rooms.get(code);
            if (room != null && !MessageDigest.isEqual(room.key.getBytes(StandardCharsets.UTF_8), key.getBytes(StandardCharsets.UTF_8))) {
                c.sendText("Etaken");
                // the host may try another code on the same link
                c.close(1000, "taken");
                return;
            }
            if (room == null) {
                if (rooms.size() >= MAX_ROOMS) { c.sendText("Efull"); c.close(1013, "relay full"); return; }
                int mine = 0;   // R15 live-friends: at most roomsPerIp rooms per host address
                for (Room r : rooms.values()) if (ip.equals(r.hostIp)) mine++;
                if (mine >= roomsPerIp) { c.sendText("Etoomany"); c.close(1013, "too many rooms from this address"); return; }
                room = new Room(code, key);
                rooms.put(code, room);
            }
            Conn old = room.host;
            room.host = c;
            room.hostIp = ip;
            room.hostGoneAt = 0;
            if (old != null) old.close(4000, "replaced");
            sendAway(room, "host is back");   // its friends were known to the old link only: they connect again, to this one, at once
        }
        room.lastActivity = System.currentTimeMillis();
        c.sendText("K" + code + (asksBinary ? ":b" : ""));
        log("room registered, " + rooms.size() + " open");
        try {
            Msg m;
            while ((m = c.read()) != null) {
                room.lastActivity = System.currentTimeMillis();
                if (m.data.length == 0) continue;
                if (!spend(room, ip, m.data.length)) { overBudget(room, "host"); break; }   // R15 live-friends (M5)
                slowDown(room);
                if (!m.text) {   // 0.3.6: a packed message: "M<id>:" + bytes
                    int at = colon(m.data);
                    if (at < 2 || m.data[0] != 'M') { c.close(1002, "unknown frame"); break; }
                    Conn g = room.guests.get(parseId(new String(m.data, 1, at - 1, StandardCharsets.US_ASCII)));
                    if (g != null) { g.enqueue(Conn.frame(2, java.util.Arrays.copyOfRange(m.data, at + 1, m.data.length))); framesForwarded.incrementAndGet(); }
                    continue;
                }
                String t = m.string();
                char k = t.charAt(0);
                int colon = t.indexOf(':');
                if (k == 'M' && colon > 1) {
                    Conn g = room.guests.get(parseId(t.substring(1, colon)));
                    if (g != null) { g.sendText(t.substring(colon + 1)); framesForwarded.incrementAndGet(); }
                } else if (k == 'C' && colon > 1) {
                    Conn g = room.guests.remove(parseId(t.substring(1, colon)));
                    if (g != null) {
                        String[] p = t.substring(colon + 1).split(":", 2);
                        int code2 = 1000;
                        try { code2 = Integer.parseInt(p[0]); } catch (NumberFormatException e) { /* 1000 */ }
                        g.close(code2, p.length > 1 ? p[1] : "");
                    }
                } else if (k == 'H') {
                    // another register on the same link (after "Etaken" the host closes and reconnects instead)
                } else if (k == 'P') {   // is this link still alive?
                    c.sendText("P");
                } else {
                    c.close(1002, "unknown frame");
                    break;
                }
            }
        } finally {
            if (room.host == c && c.hostClosed) {
                room.host = null;
                closeRoom(room, "closed by its host");   // (doesn't count for its address any more; a lost link waits)
            } else if (room.host == c) {
                room.host = null;
                long gone = room.hostGoneAt = System.currentTimeMillis();
                // the room waits HOST_GONE_MS for its host, its friends HOLD_MS (mostly it is back within a second); then they are told, and try again by themselves
                if (!room.guests.isEmpty()) {
                    Room left = room;
                    Thread t = new Thread(() -> {
                        pause(HOLD_MS);
                        synchronized (rooms) { if (left.host == null && left.hostGoneAt == gone) sendAway(left, "host reconnecting"); }
                    }, "hold");
                    t.setDaemon(true);
                    t.start();
                }
            }
        }
    }

    static void sendAway(Room room, String why) {
        for (Conn g : room.guests.values()) g.close(1012, why);
        room.guests.clear();
    }

    /** Where the "M<id>:" in front of a packed message ends (-1 = there is none). */
    static int colon(byte[] b) {
        for (int i = 0; i < b.length && i < 12; i++) if (b[i] == ':') return i;
        return -1;
    }

    /** One whole message, text or binary. */
    static final class Msg {
        final byte[] data;
        final boolean text;
        Msg(byte[] data, boolean text) { this.data = data; this.text = text; }
        String string() { return new String(data, StandardCharsets.UTF_8); }
    }

    static int parseId(String s) {
        try { return Integer.parseInt(s); } catch (NumberFormatException e) { return -1; }
    }

    static void guestLoop(Conn c, Room room, String ip) throws IOException {
        int id = room.nextId.getAndIncrement();
        Conn host = room.host;
        if (host == null) { c.close(1012, "host reconnecting"); return; }
        room.guests.put(id, c);
        host.sendText("O" + id);
        double tokens = GUEST_MSGS_BURST;   // R15 live-friends: a token bucket per guest connection
        long last = System.nanoTime();
        int slowed = 0;
        try {
            Msg m;
            while ((m = c.read()) != null) {
                room.lastActivity = System.currentTimeMillis();
                long now = System.nanoTime();
                tokens = Math.min(GUEST_MSGS_BURST, tokens + (now - last) / 1e9 * GUEST_MSGS_PER_SEC);
                last = now;
                if (tokens < 1) {
                    if (++slowed > SLOWED_MAX) { c.close(1008, "too many messages"); break; }
                    pause((long) Math.ceil(1000 / GUEST_MSGS_PER_SEC));
                } else if (tokens > GUEST_MSGS_BURST / 2) slowed = 0;
                tokens -= 1;
                Conn h = room.host;
                if (room.guests.get(id) != c) break;
                if (h == null) continue;   // (its host is on the way back; the friend connects again then, and is asked again)
                if (!spendIp(ip, m.data.length, System.currentTimeMillis())) { c.close(1008, "traffic limit"); break; }
                if (!spend(room, room.hostIp, m.data.length)) { overBudget(room, "guest"); break; }
                byte[] head = ("M" + id + ":").getBytes(StandardCharsets.US_ASCII), all = java.util.Arrays.copyOf(head, head.length + m.data.length);
                System.arraycopy(m.data, 0, all, head.length, m.data.length);
                h.enqueue(Conn.frame(m.text ? 1 : 2, all));
                framesForwarded.incrementAndGet();
            }
        } finally {
            if (room.guests.remove(id, c)) {
                Conn h = room.host;
                if (h != null) h.sendText("C" + id);
            }
        }
    }

    // ------------------------------------------------------------------ HTTP and WebSocket framing

    static String readHead(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int state = 0;
        while (b.size() < 8192) {
            int ch = in.read();
            if (ch < 0) return null;
            b.write(ch);
            state = (ch == '\r' && (state == 0 || state == 2)) ? state + 1 : (ch == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
            if (state == 4) return b.toString(StandardCharsets.ISO_8859_1);
        }
        return null;
    }

    static void http(OutputStream out, int status, String text) throws IOException {
        byte[] body = (text + "\n").getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 " + status + " " + text + "\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: " + body.length
                + "\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        out.write(body);
        out.flush();
    }

    /** One WebSocket connection: a reader (the calling thread) and a writer thread with a bounded queue. */
    static final class Conn {
        final Socket socket;
        final InputStream in;
        final OutputStream out;
        final int maxFrame;
        final LinkedBlockingQueue<byte[]> queue = new LinkedBlockingQueue<>();
        final AtomicLong queued = new AtomicLong();
        final Thread writer;
        volatile boolean closed, over, hostClosed;

        Conn(Socket socket, InputStream in, OutputStream out, int maxFrame) {
            this.socket = socket;
            this.in = in;
            this.out = out;
            this.maxFrame = maxFrame;
            writer = new Thread(this::writeLoop, "writer");
            writer.setDaemon(true);
            writer.start();
        }

        private void writeLoop() {
            try {
                while (true) {
                    byte[] f = queue.poll(60, TimeUnit.SECONDS);
                    if (f == null) { if (closed) break; continue; }
                    if (f.length == 0) break;   // poison: closed
                    out.write(f);
                    out.flush();
                    taken(f.length);
                }
            } catch (IOException | InterruptedException e) {
                // broken: the reader notices
            } finally {
                over = true;
                drain();
                try { socket.close(); } catch (IOException e) { /* closed */ }
            }
        }

        private void taken(int n) { queued.addAndGet(-n); queuedAll.addAndGet(-n); }

        /** Nobody writes these any more. */
        private void drain() { for (byte[] f; (f = queue.poll()) != null; ) taken(f.length); }

        void enqueue(byte[] frame) {
            if (closed) return;
            if (queued.get() > QUEUE_BYTES) { cut(); return; }   // this side can't keep up (one big message to somebody quick is no reason)
            queued.addAndGet(frame.length);
            queue.add(frame);
            if (over) drain();
            if (queuedAll.addAndGet(frame.length) > QUEUE_BYTES_ALL) cutWorst();
        }

        /** Out at once: the writer hangs in a socket nobody reads, and the reader would wait two minutes. A friend cut like this comes back by itself. */
        void cut() {
            closed = true;
            drain();
            queue.add(new byte[0]);
            Thread t = new Thread(() -> { try { socket.close(); } catch (IOException e) { /* closed */ } }, "cut");   // (TLS may wait here)
            t.setDaemon(true);
            t.start();
        }

        static void cutWorst() {
            Conn worst = null;
            for (Room r : rooms.values()) {
                Conn h = r.host;
                if (h != null && !h.closed && (worst == null || h.queued.get() > worst.queued.get())) worst = h;
                for (Conn g : r.guests.values()) if (!g.closed && (worst == null || g.queued.get() > worst.queued.get())) worst = g;
            }
            if (worst != null) worst.cut();
        }

        void sendText(String text) { enqueue(frame(1, text.getBytes(StandardCharsets.UTF_8))); }

        /** The reader is done: stop the writer after the queued frames (at most 2 s). */
        void finish() {
            closed = true;
            queue.add(new byte[0]);
            try { writer.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }

        void ping() { enqueue(frame(9, new byte[0])); }

        void close(int code, String reason) {
            if (closed) return;
            byte[] r = reason == null ? new byte[0] : reason.getBytes(StandardCharsets.UTF_8);
            if (r.length > 120) r = java.util.Arrays.copyOf(r, 120);
            byte[] p = new byte[2 + r.length];
            p[0] = (byte) (code >> 8);
            p[1] = (byte) code;
            System.arraycopy(r, 0, p, 2, r.length);
            enqueue(frame(8, p));
            closed = true;
            queue.add(new byte[0]);
        }

        static byte[] frame(int opcode, byte[] payload) {
            int n = payload.length;
            int head = n < 126 ? 2 : n < 65536 ? 4 : 10;
            byte[] f = new byte[head + n];
            f[0] = (byte) (0x80 | opcode);
            if (n < 126) f[1] = (byte) n;
            else if (n < 65536) { f[1] = 126; f[2] = (byte) (n >> 8); f[3] = (byte) n; }
            else { f[1] = 127; for (int i = 0; i < 8; i++) f[2 + i] = (byte) ((long) n >> (56 - 8 * i)); }
            System.arraycopy(payload, 0, f, head, n);
            return f;
        }

        private int read1() throws IOException {
            int b = in.read();
            if (b < 0) throw new EOFException();
            return b;
        }

        /** The next message, which has to be text. */
        String readText() throws IOException {
            Msg m = read();
            if (m != null && !m.text) { close(1003, "text first"); return null; }
            return m == null ? null : m.string();
        }

        /** The next complete message (fragments joined), or null when the connection closed. */
        Msg read() throws IOException {
            ByteArrayOutputStream msg = new ByteArrayOutputStream();
            boolean inMsg = false, text = true;
            try {
                while (true) {
                    int b0 = read1(), b1 = read1();
                    boolean fin = (b0 & 0x80) != 0;
                    int op = b0 & 0x0f;
                    if ((b1 & 0x80) == 0) { close(1002, "unmasked frame"); return null; }   // clients must mask
                    long len = b1 & 0x7f;
                    if (len == 126) len = (read1() << 8) | read1();
                    else if (len == 127) { len = 0; for (int i = 0; i < 8; i++) len = (len << 8) | read1(); }
                    if (len < 0 || len > maxFrame || msg.size() + len > maxFrame) { close(1009, "message too big"); return null; }
                    byte[] mask = {(byte) read1(), (byte) read1(), (byte) read1(), (byte) read1()};
                    byte[] p = in.readNBytes((int) len);
                    if (p.length < len) return null;
                    for (int i = 0; i < p.length; i++) p[i] ^= mask[i & 3];
                    switch (op) {
                        case 8 -> { hostClosed = p.length == 8 && (p[0] & 255) == 3 && (p[1] & 255) == 232 && new String(p, 2, 6, StandardCharsets.UTF_8).equals("closed"); close(1000, ""); return null; }   // hostClosed: a host that closes its room on purpose (1000 "closed")
                        case 9 -> enqueue(frame(10, p));   // ping -> pong
                        case 10 -> { /* pong */ }
                        case 1, 2, 0 -> {
                            if (op != 0) { if (inMsg) { close(1002, "bad fragments"); return null; } inMsg = true; text = op == 1; msg.reset(); }
                            else if (!inMsg) { close(1002, "bad fragments"); return null; }
                            msg.write(p);
                            if (fin) return new Msg(msg.toByteArray(), text);
                        }
                        default -> { close(1002, "unknown frame"); return null; }
                    }
                }
            } catch (SocketTimeoutException | EOFException e) {
                return null;
            }
        }
    }
}
