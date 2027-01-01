// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.NetworkInterface;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.deck.Deck;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.buffer.Unpooled;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.SimpleChannelInboundHandler;
import io.netty.channel.nio.NioEventLoopGroup;
import io.netty.channel.socket.SocketChannel;
import io.netty.channel.socket.nio.NioServerSocketChannel;
import io.netty.handler.codec.http.DefaultFullHttpResponse;
import io.netty.handler.codec.http.FullHttpRequest;
import io.netty.handler.codec.http.FullHttpResponse;
import io.netty.handler.codec.http.HttpObjectAggregator;
import io.netty.handler.codec.http.HttpResponseStatus;
import io.netty.handler.codec.http.HttpServerCodec;
import io.netty.handler.codec.http.HttpVersion;
import io.netty.handler.codec.http.websocketx.CloseWebSocketFrame;
import io.netty.handler.codec.http.websocketx.TextWebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrame;
import io.netty.handler.codec.http.websocketx.WebSocketFrameAggregator;
import io.netty.handler.codec.http.websocketx.WebSocketServerProtocolHandler;

/**
 * R10 "Play with friends" (docs/MULTIPLAYER.md): the host side. One player's Proliferate hosts a room; friends join it
 * from their own Proliferate (or, on a home network, from a plain browser) with a short room code, pick their own deck,
 * and play in the host's game. Forge runs on the host's computer only; friends' seats are ordinary bridge seats of the
 * game's WebSocketServer, reached through this class.
 *
 * Security (the threat model is in docs/MULTIPLAYER.md):
 *  - The app's HTTP server (decks, settings, quit...) stays on 127.0.0.1 and never sees a friend. Friends only ever talk
 *    to this class's guest endpoint, which exists only while hosting is on: the home-network listener (bind:port,
 *    default 0.0.0.0:7780) and/or the outgoing relay link (tools/relay/Relay.java, no port forwarding).
 *  - The guest endpoint speaks only the lobby protocol and, once the game started, the game protocol for the friend's
 *    OWN seat: a WebSocket path /r/<room code> (the relay checks the code itself), then {"type":"join","token":...} with
 *    the per-seat token handed out in the lobby. Plain joins, other seats' tokens, "newGame", files, /api/* and /pic
 *    are refused. Each message is re-serialised from parsed JSON and forwarded to the game's own local socket; the settings in it
 *    only as far as they are about the friend's own seat (FRIEND_STOPS): never the host's Pause.
 *  - Limits: 64 KB per message, deck text 32 KB / 300 lines / 250 cards, decks checked by Forge (unknown cards refused;
 *    format legality shown, or required with "strict"), message and join rate limits per connection and per address,
 *    at most MAX_GUEST_CONNS guest connections.
 *  - A plain browser on the home network may load the static table files (bridge/web/app/table, common, assets, join.html)
 *    from the listener; nothing else.
 *
 * Host API (127.0.0.1 only, through AppServer): GET /api/online/info, POST /api/online/host, GET /api/online/lobby,
 * POST /api/online/start | stop | kick | chat. Guest protocol: docs/MULTIPLAYER.md.
 */
final class OnlineHost {
    /** A friend whose connection drops may come back within this many seconds; after that the seat concedes. */
    static final long GRACE_SECONDS = 180;
    /** After the host's own table joined, how long the game waits for the friends' tables before it starts anyway. */
    static final long JOIN_WAIT_MS = 60_000;
    static final int MAX_FRAME = 64 * 1024, MAX_DECK_TEXT = 32 * 1024, MAX_DECK_LINES = 300, MAX_DECK_CARDS = 250;
    // 0.3.6: five friends in one house fit: each holds the lobby and table sockets, twice that for a moment at a reload (32
    // WebSockets per address), and a plain browser up to 6 parallel file requests besides (64 connections of any kind)
    static final int MAX_GUEST_CONNS = 128, MAX_CONNS_PER_IP = 64, MAX_SOCKETS_PER_IP = 32, MAX_SEATS = 6, MAX_CHAT = 200;
    static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final String[] AI_NAMES = {"Aria", "Bram", "Cyra", "Dorn", "Esme"};
    /**
     * R15 live-friends (M3): the lobby/guest protocol version. The friend's hello carries it as "v" (and its app version as
     * "app"); the lobby message carries the host's ("protocol", "app"). Different protocols can't play together: the friend
     * is refused with a clear "update" message (and lobby.js refuses a host with another protocol itself). Raise it
     * whenever a lobby or guest message changes in a way an older side would misread.
     */
    static final int PROTOCOL = 1;
    /** R15 live-friends (M4): a friend deciding for longer than this is shown as idle (host lobby, tables). */
    static final long IDLE_WARN_SECONDS = 120;

    private final AppServer app;
    private final int lanPort;
    private final String bind, relayFlag;
    private final SecureRandom rnd = new SecureRandom();
    private final Net.Client http = Net.client(Duration.ofSeconds(8), false);   // R21 android: Net (was java.net.http; JDK or Netty WebSockets)
    private volatile Room room;   // null = not hosting
    /** R16 upnp: asks the home router to forward the friends' port ("Let friends join over the internet"). */
    final Upnp upnp = new Upnp();
    /** The words strangers may always say to each other at an open table; what they type goes through TableChat (common/lobby.js QUICK_CHAT). */
    static final java.util.Set<String> READY_WORDS = java.util.Set.of("Good game", "One sec", "Your turn", "Good luck, have fun", "Nice play!", "Be right back");
    /** Friends list and open tables: made at the first use. (Tests give each app its own folder.) */
    private volatile Friends friends;
    java.nio.file.Path friendsDir = Friends.folder();

    Friends friends() {
        Friends f = friends;
        if (f == null) synchronized (this) { f = friends; if (f == null) friends = f = new Friends(friendsDir, http, this::syncTable, this::leftUs); }
        return f;
    }

    /** For /api/status: invites and requests, shown on every page. Null = none of it is in use. */
    JsonObject friendsNews() {
        if (friends == null && !Friends.used(friendsDir)) return null;
        Friends f = friends();
        f.tick();
        return f.news();
    }

    OnlineHost(AppServer app, int lanPort, String bind, String relayFlag) {
        this.app = app;
        this.lanPort = lanPort;
        this.bind = bind;
        this.relayFlag = relayFlag;
    }

    // ------------------------------------------------------------------ configuration

    /** The relay's address: --relay, else release.properties "relay=" (empty = online rooms are off). */
    String defaultRelay() {
        if (relayFlag != null) return relayFlag.trim();
        try {
            java.util.Properties p = new java.util.Properties();
            String text = null;
            try (var in = Release.class.getResourceAsStream("release.properties")) {
                if (in != null) text = new String(IoCompat.readAll(in), StandardCharsets.UTF_8);   // R21 android: IoCompat (Android 8-12)
            }
            if (text == null) {
                Path f = Release.findUp("release.properties");
                if (f != null) text = Files.readString(f);
            }
            if (text != null) p.load(new java.io.StringReader(text));
            return p.getProperty("relay", "").trim();
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** ws:// or wss:// address without a trailing slash, or null if it is not one. */
    static String cleanRelay(String url) {
        if (url == null) return null;
        String u = url.trim().replaceAll("/+$", "");
        if (u.isEmpty() || u.length() > 200 || !u.matches("(?i)wss?://[A-Za-z0-9.\\-\\[\\]:]+(/[A-Za-z0-9._~\\-/]*)?")) return null;
        return u;
    }

    /**
     * R15 live-friends (S8): this computer's Tailscale addresses (100.64.0.0/10, the range Tailscale gives out). Java does
     * not count them as private, so lanAddresses() leaves them out; friends on the host's Tailscale network join with them.
     */
    static List<String> tailscaleAddresses() {
        List<String> out = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback()) continue;
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (a instanceof Inet4Address && isTailscale(a.getHostAddress()) && !out.contains(a.getHostAddress())) out.add(a.getHostAddress());
                }
            }
        } catch (IOException | RuntimeException e) {
            // none shown
        }
        return out;
    }

    /** 100.64.0.0 - 100.127.255.255 (shared address space, used by Tailscale for its devices). */
    static boolean isTailscale(String ip) {
        String[] p = ip == null ? new String[0] : ip.split("\\.");
        if (p.length != 4) return false;
        try {
            int a = Integer.parseInt(p[0]), b = Integer.parseInt(p[1]);
            return a == 100 && b >= 64 && b <= 127;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    /** This computer's home-network (private) IPv4 addresses, best first. */
    static List<String> lanAddresses() {
        List<String> out = new ArrayList<>(), other = new ArrayList<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!ni.isUp() || ni.isLoopback() || ni.isVirtual()) continue;
                String n = (ni.getName() + " " + ni.getDisplayName()).toLowerCase();
                if (isCellular(ni.getName())) continue;   // R21 connect: a phone's mobile-data address (carriers hand out 10.x) is unreachable for friends
                boolean virtualish = n.contains("vmware") || n.contains("virtualbox") || n.contains("hyper-v") || n.contains("vethernet")
                        || n.contains("docker") || n.contains("wsl") || n.contains("tailscale") || n.contains("zerotier");
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    (virtualish ? other : out).add(a.getHostAddress());
                }
            }
        } catch (IOException | RuntimeException e) {
            // no list: the page says so
        }
        out.addAll(other);
        return out;
    }

    /** R21 connect: Android's mobile-data interfaces (rmnet*, ccmni* on MediaTek, pdp*, wwan*, clat v4-*, seth_* on Spreadtrum). */
    static boolean isCellular(String name) {
        String n = name == null ? "" : name.toLowerCase();
        return n.startsWith("rmnet") || n.startsWith("ccmni") || n.startsWith("pdp") || n.startsWith("wwan") || n.startsWith("v4-")
                || n.startsWith("seth_") || n.startsWith("rev_rmnet");
    }

    // ------------------------------------------------------------------ room state

    private final class SeatPlan {
        /** The host's page names a seat by this: its number changes when a seat before it is taken away. */
        final String sid = randomId(6);
        String kind;        // "friend" or "ai"
        JsonElement deck;   // AI: deck spec ({"random":true}, {"precon":..}); friend: null
        /** Who sits here (null = nobody, or an AI). */
        Guest guest;
        /** The AI's name stays while the seats around it change; its play style is one of AiStyles ("" = the usual one). */
        String aiName, style = "";
        /** Who had this seat last and went ("left") or was taken out ("removed"): they get it back while it is free. told = the host has decided about it. */
        Guest left;
        String how = "";
        boolean told;
        /** 0.3.6: the deck the host chose for this AI (one of theirs, a precon, or one a friend offered); null = a random precon, drawn at the start. */
        Deck chosen;
        /** That deck's name is somebody's own words (not a precon's). */
        boolean own;
        SeatPlan(String kind, JsonElement deck) { this.kind = kind; this.deck = deck; }
    }

    final class Guest {
        String id = randomId(6), token = randomId(24);   // token: this seat's in the game itself; it never leaves this PC
        /** 0.3.6: what the friend's own browser holds: the lobby key and the seat's ticket. Both are new when the seat moves to another device. */
        String key = randomId(18), ticket = randomId(24);
        /**
         * 0.3.6: the number the friend's page made up for this join (null = none, or no longer needed). The host's answer can get lost: the page asks
         * again with the same number and gets the same seat. It counts like the key until the page has shown that it has the key.
         */
        String ask;
        /** 0.3.6: the room code this friend's page knows (its address): it stays good for them after the host made a new code. */
        String code = "";
        /** 0.3.6: the host's code for this seat on another device (null = none), and until when it counts. Works once. */
        String backCode;
        long backUntil;
        String name, deckName, commander, legality, via;
        boolean phone;   // 0.3.6: their page says it is on a phone; only the host reads it
        /** 2026-12-17: "Contains 2 banned cards (allowed by house rules): X, Y" (null = none). */
        String bannedNote;
        Deck deck;
        /** How strong that deck is by its list (BracketAnalyzer; 0 = no Commander deck, or not known), why, and what they said when they asked (0 = nothing). Only the host hears it. */
        int bracket, saidBracket;
        String why = "";
        /** 0.3.6: a deck of theirs that an AI may play, if the host picks it (null = none). */
        Deck offer;
        boolean ready, inGame;
        int seat;   // seat number in the game (2...), 0 = not in a game
        Session lobby;
        final long joinedAt = System.currentTimeMillis();
        /** Since when nobody is at this seat's page in the room (0 = somebody is). */
        long awaySince;
        /** 0.3.8: when the host was last told that they want their seat back from another device. */
        long askedBackAt;
        /** R15 live-friends: the friend's app version (from its hello; "" = unknown, e.g. a plain browser). */
        String app = "";
        /** Their friend code, if they play from their own app ("" = a browser, or an older app): signed with their key (Friends.proven), or known from the relay. proven = a stranger, let in at an open table. */
        String friend = "";
        boolean proven;
        /** Who that is (Friends: the key's fingerprint; "" = not known). */
        String friendId = "";
        /** The deck's name is their own words (not a precon's). */
        boolean ownDeck;
        /** R15 live-friends (M4): since when the game waits for this friend's answer (0 = it doesn't). */
        volatile long decisionSince;
        /** 0.3.6: cut for being silent (FriendPulse) and back at once: a slow line, not a dead one. It gets this many times the time. */
        volatile int patience = 1;
        volatile long cutAt;
    }

    /** A seat promised to somebody who was let in and is on the way. */
    private record Pass(String id, String code, long until, int bracket) {}
    /** Before the game: an empty seat is given to somebody new when the room is full and its owner has been away this long, or to the same name after the shorter time. */
    static long GIVE_UP_SEAT_MS = 60_000, SAME_NAME_MS = 4_000, ASK_BACK_MS = 60_000;
    /** So long a promised seat is kept. */
    static long PASS_MS = 60_000;

    /**
     * Somebody with the link of an open table, but nobody we know: he waits here until the host says yes or no. Or somebody whose seat an AI
     * has got meanwhile (seat = which one): the host is asked to give it back.
     */
    private record Visitor(String id, String name, String code, Session session, JsonObject hello, String seat) {}

    final class Room {
        String code, key = randomId(18);
        boolean commander = true, strict = false, strongAi = false, lan = true, online = false;
        /** 2026-12-17: the host's "Allow banned cards" house rule (only the host sets it; every friend sees it in the lobby). */
        boolean houseRules = false;
        /** "Anyone can join": the table is on the relay's open list, for this bracket (0 = any). power = the same for apps before 0.3.8, which know no brackets (1 = precon level, 2 = upgraded, 3 = strong). */
        boolean open, hostOwnDeck;
        /** The host looks for players on Discord and said that this table talks there: then it has its voice room, also among strangers. */
        boolean voice;
        int bracket, power;
        /** 0.3.8 host switching: writes the game down for friends' apps. me = the host as a friend, for the seat they come back to when somebody else is the host. */
        final HostSwitch.Sender sender = new HostSwitch.Sender(OnlineHost.this, this);
        Guest me;
        /** This room was another host's: everybody is a friend here, also whoever sits at this PC. overAt = since when its game is over. */
        boolean moved;
        volatile long overAt;
        volatile boolean movedOn;   // the relay says a friend's app has it now
        /** What the relay knows this room by (one from before 0.3.8 takes ":w" for a part of the key). */
        volatile String relayKey = key;
        /** Who was let in from the open list and is on the way: the number they show -> who they are. */
        final Map<String, Pass> passes = new HashMap<>();
        final Map<String, Visitor> door = new LinkedHashMap<>();
        String hostName = "Host", hostDeckName, hostCommander, relayUrl, hostBannedNote;
        Deck hostDeck;
        List<SeatPlan> plan = new ArrayList<>();
        final Map<String, Guest> guests = new LinkedHashMap<>();
        final Deque<JsonObject> chat = new ArrayDeque<>();
        /** Strangers sit here, or may: as everybody was told last (strangers(), kept for the game's threads: they may not wait for this object). */
        volatile boolean readyOnly = true;
        /** Typed chat among strangers (TableChat): the host's "Only ready phrases"; whose lines were not sent, and how often ("" = the host; else friend id or seat); who has only the ready phrases since then. */
        volatile boolean phrases;
        final Map<String, Integer> notSent = new HashMap<>();
        final java.util.Set<String> enough = new java.util.HashSet<>();
        /** The seats of those in the game now (also for the game's threads), and what the tables were told last. */
        final java.util.Set<Integer> enoughSeats = java.util.concurrent.ConcurrentHashMap.newKeySet();
        String toldTyping = "true false []";
        /** The last one who found every seat taken, and when: the host is told, and can make room. */
        String turnedAway;
        long turnedAwayAt;
        boolean started;
        /** When everybody was asked back into the room after a game (their pages take a moment). */
        long againAt;
        int wrongBack;   // wrong return codes since the last good one or new one
        long createdAt = System.currentTimeMillis();
        LanListener listener;
        String lanError;
        LanDiscovery.Responder discovery;   // R22 p2p: answers "Games on your Wi-Fi" (null = not answering)
        String discoveryError;
        RelayLink relay;
        /** 0.3.6: the relay links of earlier codes, while friends still come in by them ("New code"). */
        final List<RelayLink> oldRelays = new java.util.concurrent.CopyOnWriteArrayList<>();
        volatile String relayStatus = "off", relayError;
        // R16 upnp: "Let friends join over the internet" (Upnp). netStatus: off | opening | ready | refused | shared |
        // noRouter | error (the friends' port itself could not open). netGen: a newer request makes an older answer stale.
        boolean internet = false;
        volatile String netStatus = "off", netIp;
        volatile int netPort;
        volatile Upnp.Mapping netMapping;
        int netGen;
        final List<Session> sessions = Collections.synchronizedList(new ArrayList<>());

        SeatPlan seatOf(Guest g) { for (SeatPlan p : plan) if (p.guest == g) return p; return null; }
        SeatPlan seat(String sid) { for (SeatPlan p : plan) if (p.sid.equals(sid)) return p; return null; }

        int friendSlots() { int n = 0; for (SeatPlan p : plan) if (p.kind.equals("friend")) n++; return n; }

        /** 0.3.6: this room's code, or an earlier one that somebody who has a seat still uses. */
        boolean knows(String c) {
            if (code.equalsIgnoreCase(c)) return true;
            synchronized (OnlineHost.this) { for (Guest g : guests.values()) if (g.code.equalsIgnoreCase(c)) return true; }
            return false;
        }

        /** 0.3.6: are all links to the relay up? (Else the friends' silence is the link's.) */
        boolean linkAlive(long now) {
            RelayLink l = relay;
            if (l != null && !l.alive(now)) return false;
            for (RelayLink o : oldRelays) if (!o.alive(now)) return false;
            return true;
        }

        void closeOldRelays() { for (RelayLink o : oldRelays) o.close(); oldRelays.clear(); }
    }

    /** Codes nobody at the table uses any more are gone, with their links. Hold this. */
    private void forgetOldCodes(Room r) {
        for (RelayLink o : r.oldRelays) if (r.guests.values().stream().noneMatch(g -> g.code.equalsIgnoreCase(o.code))) { r.oldRelays.remove(o); o.close(); }
    }

    /** At most this many earlier codes in use at once (the relay takes three rooms from one address). */
    static final int MAX_OLD_CODES = 2;

    /**
     * 0.3.6: POST /api/online/code: a new room code. Whoever has a seat keeps it and notices nothing (their page goes on with the code it knows);
     * the old code and link let nobody else in.
     */
    synchronized JsonObject changeCode() {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        java.util.Set<String> used = new java.util.HashSet<>();
        for (Guest g : r.guests.values()) used.add(g.code.toUpperCase(java.util.Locale.ROOT));
        if (used.size() > MAX_OLD_CODES) return error("Friends at this table still use the last codes. Close the room and open a new one.");
        r.code = newCode();
        if (r.relay != null) {
            r.oldRelays.add(r.relay);
            r.relay = new RelayLink(r, r.relayUrl, r.code);
            r.relay.connect();
        }
        forgetOldCodes(r);
        System.err.println("Online: the room has a new code: " + r.code);
        broadcastLobby();
        return hostView();
    }

    String randomId(int bytes) {
        byte[] b = new byte[bytes];
        rnd.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    String newCode() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(CODE_CHARS.charAt(rnd.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    static String cleanName(String raw, String fallback) {
        String n = raw == null ? "" : raw.replaceAll("[\\p{Cntrl}<>\"`\\\\]", "").replaceAll("\\s+", " ").trim();
        if (n.length() > 24) n = n.substring(0, 24).trim();
        // 0.3.3 (CO-12: a seat named "You" was mixed up with yourself in the log and notices, "You's Sol Ring"): not a name
        return n.isEmpty() || n.equalsIgnoreCase("You") ? fallback : n;
    }

    private static String str(JsonObject o, String k) {
        return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : "";
    }

    private static boolean bool(JsonObject o, String k, boolean def) {
        try { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsBoolean() : def; } catch (RuntimeException e) { return def; }
    }

    private static JsonObject error(String text) {
        JsonObject o = new JsonObject();
        o.addProperty("ok", false);
        o.addProperty("error", text);
        return o;
    }

    private static JsonObject body(HttpCall ex) throws IOException {
        byte[] b = IoCompat.readUpTo(ex.getRequestBody(), 256 * 1024);   // R21 android: IoCompat (Android 8-12)
        String s = new String(b, StandardCharsets.UTF_8);
        if (s.isBlank()) return new JsonObject();
        JsonElement e = JsonParser.parseString(s);
        return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    // ------------------------------------------------------------------ host API (127.0.0.1 only, via AppServer)

    JsonObject api(HttpCall ex, String path, String method) throws Exception {
        boolean post = method.equals("POST");
        if (path.equals("/api/online/friends")) return friends().api("", new JsonObject(), defaultRelay());
        if (path.startsWith("/api/online/friends/")) return post ? friendsApi(path.substring(20), body(ex)) : null;
        switch (path) {
            case "/api/online/info": return info();
            case "/api/online/lobby": return hostView();
            case "/api/online/host": return post ? host(body(ex)) : null;
            case "/api/online/start": return post ? start(body(ex)) : null;
            case "/api/online/stop": return post ? stopHosting("The host closed the room.") : null;
            case "/api/online/kick": return post ? kick(body(ex)) : null;
            case "/api/online/code": return post ? changeCode() : null;   // 0.3.6
            case "/api/online/seat": return post ? seat(body(ex)) : null;   // 0.3.6
            case "/api/online/heir": return post ? app.heir(body(ex)) : app.copyState();   // 0.3.8
            case "/api/online/again": return post ? again() : null;   // 0.3.6
            case "/api/online/back": return post ? backCode(str(body(ex), "id")) : null;
            case "/api/online/pass": case "/api/online/ai": return post ? friendSeat(path.substring(12), body(ex)) : null;   // 0.3.6
            case "/api/online/chat": return post ? hostChat(str(body(ex), "text")) : null;
            case "/api/online/phrases": return post ? onlyPhrases(bool(body(ex), "on", false)) : null;   // the host's switch for typed chat among strangers
            case "/api/online/internet": return post ? internet(bool(body(ex), "on", false)) : null;   // R16 upnp
            case "/api/online/discover": return discover();   // R22 p2p: games on this Wi-Fi (LanDiscovery)
            default: return null;
        }
    }

    /** POST /api/online/friends/<what>. Inviting, letting in and blocking need the room, everything else is the list's own (Friends.api). */
    JsonObject friendsApi(String what, JsonObject b) {
        String no = null;
        switch (what) {
            case "invite" -> {
                synchronized (this) {
                    Room r = room;
                    if (r == null || r.started && anyInGame(r)) no = "Open a table first, then invite.";
                    else if (!r.online || !"ready".equals(r.relayStatus)) no = "Your table is not online yet. Friends can be invited as soon as its link is there.";
                    else if (seatsFree(r, str(b, "id")) < 1) no = kept(r, "").isEmpty() ? "Every seat for a friend is taken. Add one first." : seatKept(r);
                    else { no = friends().invite(str(b, "id"), r.code, r.relayKey, seatsFree(r, str(b, "id")), r.commander ? "commander" : "constructed", r.commander && r.open ? r.bracket : 0, r.friendSlots() + 1); syncTable(); }
                }
            }
            case "listen" -> { return listen(b); }
            case "uninvite" -> { friends().uninvite(str(b, "id")); syncTable(); }
            case "seek" -> {
                synchronized (this) {
                    Room r = room;
                    boolean on = bool(b, "on", false);
                    if (on && (r == null || !r.open || r.started && anyInGame(r))) no = "Open your table to anyone first.";
                    else if (on && seatsFree(r) < 1) no = "Every seat is taken.";
                    else seek(r, b);
                }
            }
            case "let" -> no = letIn(str(b, "id"), bool(b, "ok", false));
            case "knock" -> {
                if (room != null) no = "You have a table of your own. Close it first, then ask at another one.";
                else { announced(b); return friends().api(what, b, defaultRelay()); }
            }
            case "deck" -> { announced(b); return friends().api(what, b, defaultRelay()); }
            case "block" -> { return block(b); }
            case "proof" -> {
                JsonObject o = new JsonObject();
                o.addProperty("ok", true);
                o.addProperty("proof", friends().proof(str(b, "room"), str(b, "ask")));
                return o;
            }
            default -> { return friends().api(what, b, defaultRelay()); }
        }
        JsonObject o = friends().view();
        if (no != null) { o.addProperty("ok", false); o.addProperty("error", no); }
        return o;
    }

    private volatile OpenTables open;
    boolean listens() { OpenTables t = open; return t != null && t.line(); }   // (tests)
    private long carded;              // when a window showed the last card

    /**
     * POST /api/online/friends/listen {on, relay, show}: the open tables for the card in the menus (common/opentable.js). show = "I want to show one now":
     * only one window gets card:true, and only once in half an hour. busy = never now: a game runs, our own table is open, or we asked at one.
     */
    private JsonObject listen(JsonObject b) {
        OpenTables t;
        synchronized (this) { t = open; if (t == null) open = t = new OpenTables(http, friends()); }
        boolean on = bool(b, "on", false);
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.addProperty("v", PROTOCOL);
        o.add("tables", t.listen(on, cleanRelay(str(b, "relay").isBlank() ? defaultRelay() : str(b, "relay"))));
        boolean busy = room != null || friends().asks() || app.status().get("running").getAsBoolean();
        o.addProperty("busy", busy);
        if (bool(b, "show", false)) synchronized (this) {
            long now = System.currentTimeMillis();
            boolean mine = on && !busy && now - carded >= OpenTables.CARD_MS;
            if (mine) carded = now;
            o.addProperty("card", mine);
        }
        return o;
    }

    /** "deck" of a request, a deck spec -> what the host is told of it: {bracket, commander: [names]}, never the list. Away when nothing can be said. Without our lock: a big list takes a moment. */
    private void announced(JsonObject b) {
        JsonElement spec = b.remove("deck");
        if (spec == null || !spec.isJsonObject() || spec.getAsJsonObject().has("random") || !LiveGame.forgeReady()) return;
        try {
            Deck d = app.resolveDeck(spec, true, new Random(), "You");
            JsonObject o = new JsonObject(), a = strength(d);
            if (a != null) o.add("bracket", a.get("bracket"));
            JsonArray names = new JsonArray();
            if (d.getCommanders() != null) d.getCommanders().stream().limit(2).forEach(c -> names.add(c.getName()));
            o.add("commander", names);
            b.add("deck", o);
        } catch (Exception e) { /* the table says what is wrong with the deck when it is there */ }
    }

    /** The full answer about a Commander deck's bracket (BracketAnalyzer), or null. */
    private JsonObject strength(Deck d) {
        try {
            JsonObject a = BracketAnalyzer.analyze(BracketAnalyzer.cardsOf(d), app.value.data());
            return bool(a, "applies", false) && a.has("bracket") ? a : null;
        } catch (Exception e) { return null; }
    }

    /** The host's yes or no to somebody at the door: from the open list (Friends), or with the link of an open table (Room.door). Null = done. */
    private synchronized String letIn(String who, boolean ok) {
        Room r = room;
        if (r == null) return "Your table is closed.";
        SeatPlan was = r.door.get(who) == null || r.door.get(who).seat == null ? null : r.seat(r.door.get(who).seat);
        if (ok && seatsFree(r) < 1) {
            if (was == null || !was.kind.equals("ai")) return kept(r, "").isEmpty() ? "Every seat is taken." : seatKept(r);
            if (r.open && r.friendSlots() >= 3) return FULL_OPEN;
            toFriend(was);   // (the AI gives the seat back)
        }
        String pass = ok ? randomId(18) : null;
        Visitor v = r.door.remove(who);
        if (v != null) {
            if (!ok && was != null) { was.left = null; v.session.refuse("The host lets the AI play on in your seat. Ask them for another one, then press Join again."); broadcastLobby(); return null; }
            if (!ok) { v.session.refuse("The host said no this time. Ask at another table, or open one of your own."); return null; }
            r.passes.put(pass, new Pass("", v.code, System.currentTimeMillis() + PASS_MS, 0));
            v.hello.addProperty("pass", pass);
            v.session.kind = null;
            v.session.hello(v.hello);
            return null;
        }
        if (ok && !"ready".equals(r.relayStatus)) return "Your table is just coming back online. Try again in a moment.";
        String[] p = friends().letIn(who, ok, pass);
        if (p == null) return "They are gone already.";
        if (ok) {
            r.passes.put(pass, new Pass(p[0], p[1], System.currentTimeMillis() + PASS_MS, p[3].isEmpty() ? 0 : Integer.parseInt(p[3])));
            syncTable();
            later(PASS_MS + 100, "seat-promised", this::syncTable);   // (they never came: the seat is free again, and the open list has to hear it)
        }
        return null;
    }

    /** This person (from the open list) left our door, or asked at another table: a seat promised to them is free, and one they hold before the game too. */
    private void leftUs(String who) {
        synchronized (this) {
            Room r = room;
            if (r == null) return;
            boolean any = r.passes.values().removeIf(p -> p.id.equals(who));
            for (Guest g : new ArrayList<>(r.guests.values())) {
                if (!g.proven || !g.friendId.equals(who) || g.inGame) continue;
                putOut(r, g, "closed", "You went to another table, so your seat here is free again.", "left");
                any = true;
            }
            if (any) broadcastLobby();
        }
    }

    /** Block: out of the friends list, and out of the room if they are here ({"guest"}: this one), on a new code. By their friend code, which they proved. */
    private JsonObject block(JsonObject b) {
        synchronized (this) {
            Guest g = room == null ? null : room.guests.get(str(b, "guest"));
            if (g != null) {
                if (g.friend.isEmpty()) return error(g.name + " plays from a web browser, so there is nobody to block. Remove them: the link they know stops working.");
                b.addProperty("code", g.friend);
                b.addProperty("name", g.name);
            }
        }
        Friends f = friends();
        JsonObject o = f.api("block", b, defaultRelay());
        if (o.has("error")) return o;
        synchronized (this) {
            Room r = room;
            if (r == null) return o;
            r.passes.values().removeIf(p -> f.blocks(p.code));
            for (Visitor v : new ArrayList<>(r.door.values())) if (f.blocks(v.code)) { r.door.remove(v.id); v.session.refuse(NOT_HERE); }
            boolean out = false;
            for (Guest g : new ArrayList<>(r.guests.values())) {
                if (g.friend.isEmpty() || !f.blocks(g.friend)) continue;
                JsonObject k = new JsonObject();
                k.addProperty("id", g.id);
                JsonObject done = kick(k);
                if (done.has("error")) { o.addProperty("ok", false); o.add("error", done.get("error")); return o; }
                out = true;
            }
            if (room == r && r.open != out && !(r.started && anyInGame(r))) changeCode();   // (nobody comes back with the old code under another name, also who was here before; at an open table kick has done it)
            syncTable();
        }
        return o;
    }

    private static final String NOT_HERE = "You can't join this table. Ask for another one, or look under Join a game.";

    /** Seats a friend can still take; somebody who was let in a moment ago has one. Hold this. */
    private int seatsFree(Room r) { return seatsFree(r, ""); }
    /** The same for this friend: the seat kept for them is theirs. */
    private int seatsFree(Room r, String who) {
        r.passes.values().removeIf(p -> p.until < System.currentTimeMillis());
        return Math.max(0, r.friendSlots() - r.guests.size() - r.passes.size() - kept(r, who).size());
    }

    /** At a table anyone may ask at, an invited friend has a seat kept until they answer, for ten minutes at most: no stranger takes the last one meanwhile. Their names. */
    private List<String> kept(Room r, String but) {
        List<String> l = new ArrayList<>();
        if (!r.open || friends == null || r.started && anyInGame(r)) return l;
        for (String[] p : friends.invited()) {
            if (p[0].equals(but) || r.passes.values().stream().anyMatch(x -> x.id.equals(p[0])) || r.guests.values().stream().anyMatch(g -> p[0].equals(g.friendId))) continue;
            l.add(p[1]);
        }
        return l;
    }
    private String seatKept(Room r) { return "The free seat is kept for " + String.join(" and ", kept(r, "")) + ". Take the invite back first, or add a seat."; }

    /** "Look for players on Discord": {on, minutes, talk}. Hold this. */
    private void seek(Room r, JsonObject b) {
        boolean on = bool(b, "on", false), talk = bool(b, "talk", false);
        int minutes = 10;
        try { minutes = b.get("minutes").getAsInt(); } catch (RuntimeException e) { /* ten */ }
        friends().seek(on, minutes, talk);
        if (on && r != null && r.voice != talk) { r.voice = talk; broadcastLobby(); }
    }

    /** The relay's open list says what is true now: on it while anybody may join, the room is online and no game runs. */
    void syncTable() {
        synchronized (this) {
            if (friends == null) return;
            Room r = room;
            JsonObject t = null;
            if (r != null && r.open && r.online && !(r.started && anyInGame(r))) {
                // (its link is being made again, for a new code or after a break: the relay keeps the table's place and who waits at the door meanwhile)
                if (!"ready".equals(r.relayStatus)) return;
                t = new JsonObject();
                t.addProperty("code", r.code);
                t.addProperty("key", r.relayKey);
                t.addProperty("format", r.commander ? "commander" : "constructed");
                t.addProperty("power", r.power);
                if (r.commander && r.bracket > 0) t.addProperty("bracket", r.bracket);
                t.addProperty("people", r.friendSlots() + 1);
                t.addProperty("free", seatsFree(r));
                t.addProperty("v", PROTOCOL);
                int hold = r.passes.size() + kept(r, "").size();
                if (hold > 0) t.addProperty("hold", Math.min(5, hold));   // (promised: somebody is on the way)
                JsonArray played = new JsonArray();
                if (r.commander) { names(played, r.hostDeck); for (Guest g : r.guests.values()) names(played, g.deck); }
                if (played.size() > 0) t.add("commander", played);        // (what whoever asks will sit down with; an AI's deck is not said)
            }
            friends.table(t);
        }
    }

    /** Is there anybody at this table who came from the open list (or may)? Then only the ready words and what TableChat lets through, no own deck names, no voice room (but Room.voice). */
    private static boolean strangers(Room r) {
        if (r.open) return true;
        for (Guest g : r.guests.values()) if (g.proven) return true;
        return false;
    }

    JsonObject info() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        String relay = defaultRelay();
        o.addProperty("relayDefault", relay);
        o.addProperty("relayConfigured", cleanRelay(relay) != null);
        o.addProperty("lanPort", lanPort);
        o.addProperty("bind", bind);
        JsonArray a = new JsonArray();
        lanAddresses().forEach(a::add);
        o.add("addresses", a);
        o.addProperty("ready", LiveGame.forgeReady());
        o.addProperty("hosting", room != null && !room.moved);
        JsonObject back = wayBack();
        if (HostSwitch.on()) o.addProperty("copies", true);
        if (back != null) o.add("back", back);   // 0.3.8: a table of yours that may go on at a friend's
        o.addProperty("graceSeconds", GRACE_SECONDS);
        // R15 live-friends: version check (M3), idle warning (M4), Tailscale addresses (S8)
        o.addProperty("appVersion", Release.current());
        o.addProperty("protocol", PROTOCOL);
        if (TableChat.on()) o.addProperty("typing", true);   // people may type at open tables (the page's own words about them)
        o.addProperty("idleWarnSeconds", IDLE_WARN_SECONDS);
        JsonArray ts = new JsonArray();
        tailscaleAddresses().forEach(ts::add);
        o.add("tailscale", ts);
        return o;
    }

    /**
     * POST /api/online/host {"name","format":"commander|constructed","deck":<spec as for /api/game/start>,
     * "seats":[{"kind":"friend"},{"kind":"ai","deck":{"random":true}},...] (the other seats, max 5; an AI's deck is a deck spec too,
     * or {"offered":"<friend's id>"}: the deck that friend offered),
     * "lan":true,"online":true,"relay":"wss://...","strict":false,"strongAi":false,
     * "open":true (anyone may ask to join: the table is on the open list), "bracket":0..5 (0 = any), "seek":{"on":true,"minutes":5|10|20,"talk":true} (and
     * look for players on Discord as soon as it is on the list); without these a room stays as it is}
     * Starts hosting (or, before the game started, changes the room: same code, friends keep their seats).
     */
    synchronized JsonObject host(JsonObject req) {
        if (room != null && room.moved) {
            if (!app.gameFinished()) return error("Your Proliferate runs your friends' game right now, because their host is gone. You can open a room of your own when it is over.");
            stopHosting("The game is over.");
        }
        keepReturn(null, false);
        if (!LiveGame.forgeReady()) return error("The card database is still loading; try again in a few seconds.");
        boolean commander = !"constructed".equalsIgnoreCase(str(req, "format"));
        JsonArray seats = req.has("seats") && req.get("seats").isJsonArray() ? req.getAsJsonArray("seats") : new JsonArray();
        boolean sameSeats = seats.isEmpty() && room != null && !room.started;   // (the open room keeps the seats it has: they are changed one by one, see seat())
        if (seats.isEmpty() && !sameSeats) return error("Add at least one player or AI seat.");
        if (seats.size() + 1 > MAX_SEATS) return error("At most " + MAX_SEATS + " players in a game.");
        List<SeatPlan> plan = new ArrayList<>();
        int friends = 0;
        for (JsonElement e : seats) {
            JsonObject s = e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
            boolean friend = !"ai".equals(str(s, "kind"));
            if (friend) friends++;
            SeatPlan p = new SeatPlan(friend ? "friend" : "ai", friend ? null : s.has("deck") ? s.get("deck") : RANDOM_DECK.deepCopy());
            if (!friend) p.style = AiStyles.clean(str(s, "style"));
            plan.add(p);
        }
        if (sameSeats) { plan = room.plan; friends = room.friendSlots(); }
        else if (friends == 0) return error("Add at least one seat for a " + (bool(req, "open", false) ? "player." : "friend."));
        String name = cleanName(str(req, "name"), "Host");
        boolean open = bool(req, "open", room != null && !room.started && room.open);
        if (open && friends > 3) return error("A table anyone can join has at most 4 people.");
        if (open) name = CleanNames.clean(name);
        boolean houseRules = bool(req, "houseRules", false);   // 2026-12-17: only the host's own API can set it
        Deck hostDeck;
        List<String> hostBanned;
        try {
            Random hr = new Random();
            hostDeck = app.resolveDeck(req.get("deck"), commander, hr, name);
            hostBanned = HouseRules.banned(commander ? "commander" : "constructed", hostDeck);
            // 0.3.3: the host's own "random precon" is drawn again when it holds a banned card, as a friend's is (0.3.2):
            // the suite's upnpListenerLimits hit Trade Secrets
            boolean randomDeck = req.has("deck") && req.get("deck").isJsonObject() && req.getAsJsonObject("deck").has("random");
            for (int tries = 0; tries < 12 && randomDeck && !houseRules && !hostBanned.isEmpty(); tries++) {
                hostDeck = app.resolveDeck(req.get("deck"), commander, hr, name);
                hostBanned = HouseRules.banned(commander ? "commander" : "constructed", hostDeck);
            }
        } catch (Exception e) {
            return error(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        if (!hostBanned.isEmpty() && !houseRules) return error(HouseRules.refusal("Your deck", hostBanned));
        // 0.3.6: read now, so a problem is said here
        for (SeatPlan p : plan) {
            String no = aiDeck(room, p, commander, houseRules);
            if (no != null) return error(no);
        }
        Room r = room;
        boolean fresh = r == null || r.started;
        if (r != null && r.started) stopHosting("The host opened a new room.");
        if (fresh) {
            r = new Room();
            r.code = newCode();
        }
        r.commander = commander;
        // 2026-12-17: a change of the house rule asks every friend to ready up again (they see it before they do); turned
        // off, a friend's deck with banned cards must be picked again
        if (r.houseRules != houseRules) {
            for (Guest g : r.guests.values()) {
                g.ready = false;
                if (!houseRules && g.deck != null && !HouseRules.banned(commander ? "commander" : "constructed", g.deck).isEmpty()) {
                    g.deck = null; g.deckName = null; g.commander = null; g.legality = null; g.bannedNote = null;
                    if (g.lobby != null) g.lobby.sendJson(simple("deckError", "The host turned house rules off: your deck has banned cards, so pick a deck again."));
                } else if (g.lobby != null) {
                    g.lobby.sendJson(simple("notice", houseRules ? "The host turned on house rules: banned cards are allowed in this game. Ready up again if that is fine with you."
                            : "The host turned house rules off: banned cards are not allowed. Ready up again."));
                }
            }
        }
        r.houseRules = houseRules;
        r.hostBannedNote = hostBanned.isEmpty() ? null : HouseRules.warning(hostBanned);
        r.strict = bool(req, "strict", false);
        r.strongAi = bool(req, "strongAi", false);
        r.hostName = name;
        r.hostDeck = hostDeck;
        r.hostDeckName = hostDeck.getName();
        r.hostCommander = commanderNames(hostDeck);
        List<SeatPlan> before = r.plan;
        r.plan = plan;
        // friends beyond the new number of friend seats lose their place (latest first)
        List<Guest> gs = new ArrayList<>(r.guests.values());
        for (int i = gs.size() - 1; i >= 0 && r.guests.size() > friends; i--) {
            Guest g = gs.get(i);
            r.guests.remove(g.id);
            if (g.lobby != null) { g.lobby.sendJson(simple("closed", "The host changed the table: there is no seat for you any more. Ask them to add one, then press Join again.")); g.lobby.conn.close(1000, "no seat"); }
        }
        if (before != plan) for (int i = 0; i < Math.min(plan.size(), before.size()); i++) {   // (whoever stays keeps the seat)
            Guest g = before.get(i).guest;
            if (g != null && r.guests.containsKey(g.id) && plan.get(i).kind.equals("friend")) plan.get(i).guest = g;
        }
        // a format change makes every friend's deck check stale
        for (Guest g : r.guests.values()) {
            if (g.deck != null && (commander != (g.deck.getCommanders() != null && !g.deck.getCommanders().isEmpty()))) {
                g.deck = null; g.deckName = null; g.commander = null; g.ready = false;
                if (g.lobby != null) g.lobby.sendJson(simple("deckError", "The host changed the format: pick your deck again."));
            }
        }
        boolean wantLan = bool(req, "lan", true);
        boolean wantNet = bool(req, "internet", false);   // R16 upnp: internet friends come in through the same listener
        String relayUrl = cleanRelay(req.has("relay") && !str(req, "relay").isBlank() ? str(req, "relay") : defaultRelay());
        boolean wantOnline = bool(req, "online", relayUrl != null) && relayUrl != null;
        if (open && !wantOnline) return error("Anyone can join needs online rooms, and they are off.");
        if (open && !r.open) {   // from now on strangers come in: what friends said here is not for them, and names are clean
            synchronized (r.chat) { r.chat.clear(); }
            for (Guest g : r.guests.values()) {
                List<String> taken = new ArrayList<>(List.of(AI_NAMES));
                taken.add(r.hostName);
                for (Guest x : r.guests.values()) if (x != g) taken.add(x.name);
                g.name = unique(CleanNames.clean(g.name), taken);
            }
        }
        r.open = open;
        if (!open) emptyDoor(r, "The host changed the table. Press Join again.", false);
        if (req.has("bracket") && req.get("bracket").isJsonPrimitive()) try { r.bracket = Math.max(0, Math.min(5, (int) Double.parseDouble(str(req, "bracket")))); } catch (NumberFormatException e) { /* stays */ }
        if (!commander) r.bracket = 0;
        r.power = new int[] {0, 1, 1, 2, 2, 3}[r.bracket];
        r.hostOwnDeck = req.has("deck") && req.get("deck").isJsonObject() && !req.getAsJsonObject("deck").has("precon") && !req.getAsJsonObject("deck").has("random");
        if (open) friends();
        room = r;
        if (!open) r.voice = false;
        else if (req.has("seek") && req.get("seek").isJsonObject()) seek(r, req.getAsJsonObject("seek"));
        if (fresh) {
            Room mine = r;
            FriendPulse.watch(mine, () -> room == mine);
        }
        // home-network listener (R16 upnp: also for internet friends: the router forwards them to it)
        if ((wantLan || wantNet) && r.listener == null) {
            try {
                r.listener = new LanListener(r);
                r.listener.start();
                r.lanError = null;
            } catch (Exception e) {
                r.listener = null;
                r.lanError = "Could not open port " + lanPort + " for your home network (" + (e.getMessage() == null ? e : e.getMessage())
                        + "). Is another Proliferate hosting?";
            }
        } else if (!wantLan && !wantNet && r.listener != null) {
            r.listener.stop();
            r.listener = null;
        }
        r.lan = wantLan;
        updateDiscovery(r);   // R22 p2p: answer "Games on your Wi-Fi" while the room is open for the home network
        setInternet(r, wantNet);
        // relay
        if (wantOnline && (r.relay == null || !relayUrl.equals(r.relayUrl))) {
            if (r.relay != null) r.relay.close();
            r.closeOldRelays();
            r.relayUrl = relayUrl;
            r.relay = new RelayLink(r, relayUrl, r.code);
            r.relay.connect();
        } else if (!wantOnline && r.relay != null) {
            r.relay.close();
            r.closeOldRelays();
            r.relay = null;
            r.relayStatus = "off";
        }
        r.online = wantOnline;
        if (fresh) System.err.println("Online: hosting room " + r.code + (wantLan ? " (home network port " + lanPort + ")" : "") + (wantOnline ? " (online via relay)" : "")
                + (wantNet ? " (internet through the router)" : ""));
        broadcastLobby();
        return hostView();
    }

    private static final JsonObject RANDOM_DECK = JsonParser.parseString("{\"random\":true}").getAsJsonObject();

    /** Reads the deck chosen for this AI seat (again only if it is a new one). Null = fine, else what is wrong. Hold this. */
    private String aiDeck(Room r, SeatPlan p, boolean commander, boolean houseRules) {
        if (p.deck == null || !p.deck.isJsonObject() || p.deck.getAsJsonObject().has("random")) return null;
        JsonObject spec = p.deck.getAsJsonObject();
        if (p.chosen == null) try {
            if (spec.has("offered")) {
                Guest g = r == null ? null : r.guests.get(spec.get("offered").getAsString());
                p.chosen = g == null ? null : g.offer;   // (they left, or took it back: a random precon)
            } else p.chosen = app.resolveDeck(spec, commander, new Random(), "The AI");
            p.own = !spec.has("precon");
        } catch (Exception e) {
            return e.getMessage() == null ? e.toString() : e.getMessage();
        }
        if (p.chosen == null) return null;
        if (commander && (p.chosen.getCommanders() == null || p.chosen.getCommanders().isEmpty())) return "\"" + p.chosen.getName() + "\" has no commander, so the AI can't play it in this game.";
        List<String> ab = HouseRules.banned(commander ? "commander" : "constructed", p.chosen);
        return ab.isEmpty() || houseRules ? null : HouseRules.refusal("The AI's deck \"" + p.chosen.getName() + "\"", ab);
    }

    // ------------------------------------------------------------------ 0.3.6: the seats of the open room

    /** Everybody in the room has a seat and keeps it, whatever changes around it; whoever is new takes the first free one. Hold this. */
    private void settle(Room r) {
        for (SeatPlan p : r.plan) if (p.guest != null && (r.guests.get(p.guest.id) != p.guest || !p.kind.equals("friend"))) p.guest = null;
        for (Guest g : r.guests.values()) {
            if (r.seatOf(g) != null) continue;
            SeatPlan to = null;
            for (SeatPlan p : r.plan) if (p.kind.equals("friend") && p.guest == null && (to == null || to.left != null && p.left == null)) to = p;
            if (to != null) sit(to, g);
        }
        for (SeatPlan p : r.plan) if (p.kind.equals("ai") && p.aiName == null) p.aiName = freeAi(r);
    }

    private static boolean same(String a, String b) { return !b.isEmpty() && java.security.MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8)); }

    private static void sit(SeatPlan p, Guest g) { p.guest = g; p.left = null; p.how = ""; p.told = false; }

    /** The first AI name nobody has at this table. */
    private static String freeAi(Room r) {
        for (String n : AI_NAMES) if (r.plan.stream().noneMatch(p -> n.equals(p.aiName))) return n;
        return AI_NAMES[0];
    }

    /** Out of the room; the seat remembers who it was. Hold this. */
    private void vacate(Room r, Guest g, String how) {
        SeatPlan p = r.seatOf(g);
        r.guests.remove(g.id);
        g.ready = false;
        if (p != null) { p.guest = null; p.left = g; p.how = how; p.told = false; }
    }

    /**
     * POST /api/online/seat: one change to the seats of the open room, for everybody at once. Nobody else's seat, deck or "I'm ready" is touched,
     * and a person never goes by accident: a seat somebody sits in is only changed when the request says who ("instead").
     * {"add":true,"kind":"friend"|"ai"}, or {"sid":...} with one of: "remove":true (a free or AI seat) | "keep":true (stays free for anybody) |
     * "kind":"ai"[,"deck"][,"style"][,"instead":id][,"gone":true] | "kind":"friend" | "deck" and/or "style" (of an AI seat).
     */
    synchronized JsonObject seat(JsonObject q) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        if (r.started) {
            if (anyInGame(r)) return error("The game is on. You can change the seats when it is over.");
            r.started = false;
            for (Guest g : r.guests.values()) { g.inGame = false; g.seat = 0; }
        }
        settle(r);
        String kind = str(q, "kind");
        if (bool(q, "add", false)) {
            boolean ai = kind.equals("ai");
            if (r.plan.size() + 1 >= MAX_SEATS) return error("At most " + MAX_SEATS + " players in a game.");
            if (!ai && r.open && r.friendSlots() >= 3) return error(FULL_OPEN);
            r.plan.add(new SeatPlan(ai ? "ai" : "friend", ai ? RANDOM_DECK.deepCopy() : null));
        } else {
            SeatPlan p = r.seat(str(q, "sid"));
            if (p == null) return error("That seat is gone already.");
            Guest g = p.guest;
            boolean ai = p.kind.equals("ai");
            if (g != null && bool(q, "gone", false) && g.lobby != null) return error(g.name + " is back already.");
            if (bool(q, "remove", false)) {
                if (g != null) return error(g.name + " has just taken that seat.");
                if (r.plan.size() < 2) return error("A game needs two players.");
                if (!ai && seatsFree(r) < 1) return error(kept(r, "").isEmpty() ? ON_THE_WAY : seatKept(r));
                r.plan.remove(p);
                for (Visitor v : new ArrayList<>(r.door.values())) if (p.sid.equals(v.seat)) { r.door.remove(v.id); v.session.refuse("Your host has taken that seat away. Ask them for one, then press Join again."); }
            } else if (bool(q, "keep", false)) {
                if (g != null && g.lobby == null) putOut(r, g, "closed", "", "left");
                p.told = true;
            } else if (kind.equals("friend")) {
                if (ai) {
                    if (r.open && r.friendSlots() >= 3) return error(FULL_OPEN);
                    toFriend(p);
                }
            } else if (ai || kind.equals("ai")) {
                if (g != null && !g.id.equals(str(q, "instead"))) return error(g.name + " has just taken that seat.");
                if (!ai && g == null && seatsFree(r) < 1) return error(kept(r, "").isEmpty() ? ON_THE_WAY : seatKept(r));
                SeatPlan want = new SeatPlan("ai", q.has("deck") ? q.get("deck") : ai ? p.deck : RANDOM_DECK.deepCopy());   // (read first: a deck that can't be played changes nothing)
                if (ai && !q.has("deck")) { want.chosen = p.chosen; want.own = p.own; }
                String no = aiDeck(r, want, r.commander, r.houseRules);
                if (no != null) return error(no);
                if (g != null && g.lobby == null) putOut(r, g, "closed", "", "left");
                else if (g != null) {
                    JsonObject k = new JsonObject();
                    k.addProperty("id", g.id);
                    k.addProperty("forAi", true);
                    JsonObject done = kick(k);
                    if (done.has("error")) return done;
                }
                p.kind = "ai"; p.deck = want.deck; p.chosen = want.chosen; p.own = want.own; p.told = true;
                if (q.has("style") || !ai) p.style = AiStyles.clean(str(q, "style"));
            }
        }
        settle(r);
        // whoever stands outside because an AI had the seat comes in now
        for (Visitor v : new ArrayList<>(r.door.values())) {
            SeatPlan p = v.seat == null ? null : r.seat(v.seat);
            if (seatsFree(r) > 0 && (!r.open || p != null && p.kind.equals("friend"))) if (v.seat != null) letIn(v.id, true);
        }
        broadcastLobby();
        return hostView();
    }

    private static final String FULL_OPEN = "A table anyone can join has at most 4 people. More players can be AIs.", ON_THE_WAY = "Somebody you let in is on the way to that seat.";

    private static void toFriend(SeatPlan p) { p.kind = "friend"; p.deck = null; p.chosen = null; p.own = false; p.aiName = null; p.style = ""; p.told = true; }

    private void emptyDoor(Room r, String why) { emptyDoor(r, why, true); }

    private void emptyDoor(Room r, String why, boolean everybody) {
        List<Visitor> all = new ArrayList<>(r.door.values());
        if (!everybody) all.removeIf(v -> v.seat != null);
        for (Visitor v : all) r.door.remove(v.id);
        for (Visitor v : all) v.session.refuse(why);
    }

    private static void names(JsonArray to, Deck d) {
        if (d != null && d.getCommanders() != null) d.getCommanders().stream().limit(2).forEach(c -> to.add(c.getName()));
    }

    static String commanderNames(Deck d) {
        if (d == null || d.getCommanders() == null || d.getCommanders().isEmpty()) return null;
        List<String> n = new ArrayList<>();
        d.getCommanders().forEach(c -> n.add(c.getName()));
        return String.join(" & ", n);
    }

    synchronized JsonObject stopHosting(String reason) {
        Room r = room;
        if (r == null) {
            JsonObject o = new JsonObject();
            o.addProperty("ok", true);
            o.addProperty("hosting", false);
            return o;
        }
        room = null;
        r.sender.close();
        keepReturn(r, false);
        if (this.friends != null) { this.friends.roomOver(); syncTable(); }
        List<Session> all;
        synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
        r.door.clear();
        for (Session s : all) {
            if ("lobby".equals(s.kind) || "door".equals(s.kind)) s.sendJson(simple("closed", reason));
            else if ("game".equals(s.kind)) {   // 0.3.6: said here: the game's own word came after this connection was gone
                JsonObject e = new JsonObject();
                e.addProperty("type", "ended");
                e.addProperty("reason", reason);
                s.sendJson(e);
            }
            s.conn.close(4001, "ended");
            s.onClose();
        }
        stopInternet(r);   // R16 upnp: the router stops forwarding the friends' port
        updateDiscovery(r);   // R22 p2p: (room is null now) no more answers to "Games on your Wi-Fi"
        if (r.listener != null) r.listener.stop();
        if (r.relay != null) r.relay.close();
        r.closeOldRelays();
        // a running game with these friends ends too (their seats would only wait and then concede)
        for (Guest g : r.guests.values()) {
            if (g.inGame && app.gameHasToken(g.token)) { app.stop(reason); break; }
        }
        System.err.println("Online: room " + r.code + " closed");
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.addProperty("hosting", false);
        return o;
    }

    JsonObject kick(String id) {
        JsonObject o = new JsonObject();
        o.addProperty("id", id);
        return kick(o);
    }

    /** The friend a request of the host means: {"id"} (the room), or {"seat"} (the host's table, 0.3.6). */
    private Guest meant(Room r, JsonObject req) {
        Guest g = r.guests.get(str(req, "id"));
        if (g == null && !str(req, "seat").isEmpty()) for (Guest x : r.guests.values()) if (x.inGame && String.valueOf(x.seat).equals(str(req, "seat"))) g = x;
        return g;
    }

    synchronized JsonObject kick(JsonObject req) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        Guest g = meant(r, req);
        if (g == null) return error("No such player in the room.");
        boolean playing = g.inGame && app.gameHasToken(g.token);
        // R15 live-friends (M4): a friend who stays connected but stops answering used to stall the game for good (the
        // 3-minute concede covers dropped connections only). The host may now remove a player mid-game: their seat
        // concedes, their table is told why, and their seat token never joins again.
        if (playing && !app.forfeitSeat(g.token, "The host removed you from the game.")) return error("Could not remove that player from the game; try again.");
        putOut(r, g, "kicked", playing ? "The host removed you from the game; your seat conceded." : bool(req, "forAi", false) ? "The host lets an AI play your seat this time. Ask them if you still want to play." : "The host removed you from the room.", "removed");
        if (playing) {
            List<Session> all;
            synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
            for (Session s : all) if (s.guest == g && "game".equals(s.kind)) s.conn.close(4001, "The host removed you from the game.");
            System.err.println("Online: the host removed " + g.name + " from the game in room " + r.code + " (the seat concedes)");
        }
        forgetOldCodes(r);
        if (r.open && room == r) changeCode();   // (at an open table "Remove" means it: the code they know is worth nothing any more)
        broadcastLobby();
        return hostView();
    }

    /** Out of the room, with these words. Hold this. */
    private void putOut(Room r, Guest g, String type, String text, String how) {
        vacate(r, g, how);
        g.inGame = false;
        g.decisionSince = 0;
        if (g.lobby == null) return;
        g.lobby.sendJson(simple(type, text));
        g.lobby.conn.close(1000, "removed");
    }

    /**
     * 0.3.6: POST /api/online/pass {"id" or "seat"}: the host passes for this friend, this once. POST /api/online/ai {"id" or "seat","on":true}:
     * the AI plays for them, or (false) they play themselves again. Nothing of this ever happens by itself, except the AI after GRACE_SECONDS away.
     */
    synchronized JsonObject friendSeat(String what, JsonObject req) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        Guest g = meant(r, req);
        if (g == null) return error("No such player in the room.");
        String no = app.friendSeat(g.token, what.equals("ai") && !bool(req, "on", true) ? "back" : what);
        if (no != null) return error(no);
        g.decisionSince = 0;
        return hostView();
    }

    /** A return code counts this long; after this many wrong ones every code of the room is void. */
    static final long BACK_MS = 10 * 60_000L;
    static final int MAX_WRONG_BACK = 10;

    /**
     * POST /api/online/back {"id"}: a code with which this friend takes their own seat back on another device (their browser there has
     * no key for it). Only the host can ask for it; the host tells the friend. It works once, and the old device is out from then on.
     */
    synchronized JsonObject backCode(String id) {
        Room r = room;
        Guest g = r == null ? null : r.guests.get(id);
        if (g == null) return error("No such player in the room.");
        if (g.backCode == null || g.backUntil - System.currentTimeMillis() < BACK_MS / 2) {   // (asked twice: the same one, a friend may be typing it)
            g.backCode = newCode();
            r.wrongBack = 0;
        }
        g.backUntil = System.currentTimeMillis() + BACK_MS;
        app.moreTime(g.token);   // (reading it out and typing it takes a while)
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.addProperty("name", g.name);
        o.addProperty("room", r.code);
        o.addProperty("code", g.backCode);
        o.addProperty("minutes", BACK_MS / 60_000);
        return o;
    }

    /** The friend whose return code this is, moved to the device that sent it; null = no such code. Hold this. */
    private Guest comeBack(Room r, String code) {
        Guest g = null;
        long now = System.currentTimeMillis();
        String typed = code.replaceAll("[\\s-]", "").toUpperCase(java.util.Locale.ROOT);
        for (Guest x : r.guests.values()) {
            if (x.backCode != null && x.backUntil > now && java.security.MessageDigest.isEqual(x.backCode.getBytes(StandardCharsets.UTF_8), typed.getBytes(StandardCharsets.UTF_8))) g = x;
        }
        if (g == null) {
            if (++r.wrongBack >= MAX_WRONG_BACK) for (Guest x : r.guests.values()) x.backCode = null;
            return null;
        }
        g.backCode = null;
        g.key = randomId(18);
        g.ticket = randomId(24);
        List<Session> all;
        synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
        for (Session s : all) {   // the old device's table (its lobby: hello)
            if (s.guest != g || !"game".equals(s.kind)) continue;
            s.sendJson(simple("replaced", "Your seat moved to your other device."));
            s.conn.close(4000, "replaced");
        }
        System.err.println("Online: " + g.name + " took the seat back on another device (room " + r.code + ")");
        return g;
    }

    // ------------------------------------------------------------------ R16 upnp: internet friends through the router

    /** POST /api/online/internet {"on":true|false}: switch "Let friends join over the internet" while the room is open. */
    synchronized JsonObject internet(boolean on) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        if (on && r.listener == null) {
            try {
                r.listener = new LanListener(r);
                r.listener.start();
                r.lanError = null;
            } catch (Exception e) {
                r.listener = null;
                r.lanError = "Could not open port " + lanPort + " for your friends (" + (e.getMessage() == null ? e : e.getMessage()) + "). Is another Proliferate hosting?";
            }
        }
        // switching it off keeps the listener: friends who already joined stay connected (it still needs the room code)
        setInternet(r, on);
        updateDiscovery(r);   // R22 p2p
        return hostView();
    }

    // ------------------------------------------------------------------ R22 p2p: games on your Wi-Fi (LanDiscovery)

    /** Answers LAN discovery while this room is open and "Home network" is on (its listener is up); else stops answering. */
    private void updateDiscovery(Room r) {
        boolean want = room == r && r.lan && r.listener != null;
        if (want && r.discovery == null) {
            try {
                r.discovery = new LanDiscovery.Responder(() -> announce(r));
                r.discoveryError = null;
            } catch (IOException | RuntimeException e) {
                r.discoveryError = String.valueOf(e.getMessage() == null ? e : e.getMessage());
                System.err.println("Online: Wi-Fi discovery is off (UDP port " + LanDiscovery.port + ": " + r.discoveryError + "); friends type the invite instead");
            }
        } else if (!want && r.discovery != null) {
            r.discovery.close();
            r.discovery = null;
        }
    }

    /** The discovery answer for room r: its host's display name, the code, the friends' port, seats free. null = not open. */
    JsonObject announce(Room r) {
        synchronized (this) {
            if (room != r || !r.lan || r.listener == null) return null;
            JsonObject o = new JsonObject();
            o.addProperty("name", r.hostName);
            o.addProperty("code", r.code);
            o.addProperty("port", lanPort);
            if (!"0.0.0.0".equals(bind) && !"::".equals(bind)) o.addProperty("address", bind);
            o.addProperty("app", Release.current());
            o.addProperty("protocol", PROTOCOL);
            o.addProperty("format", r.commander ? "commander" : "constructed");
            o.addProperty("open", Math.max(0, r.friendSlots() - r.guests.size()));
            o.addProperty("started", r.started && anyInGame(r));
            return o;
        }
    }

    /** GET /api/online/discover: rooms answering on this network (not our own), {ok, games:[{name, code, invite...}]}. */
    JsonObject discover() {
        Room own = room;
        com.google.gson.JsonArray games = new com.google.gson.JsonArray();
        for (JsonObject g : LanDiscovery.browse(1200)) {
            if (own != null && own.code.equals(g.get("code").getAsString())) continue;
            JsonObject c = g.deepCopy();
            c.addProperty("compatible", c.get("protocol").getAsInt() == PROTOCOL);
            games.add(c);
        }
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.add("games", games);
        return o;
    }

    /** On: ask the router (again, unless it is ready or asking now). Off: the router stops forwarding the port. */
    private void setInternet(Room r, boolean want) {
        if (want && (!r.internet || !("ready".equals(r.netStatus) || "opening".equals(r.netStatus)))) {
            stopInternet(r);
            r.internet = true;
            startInternet(r);
        } else if (!want && r.internet) {
            stopInternet(r);
            r.internet = false;
        }
    }

    private void startInternet(Room r) {
        int gen = ++r.netGen;
        r.netIp = null;
        r.netPort = 0;
        if (r.listener == null) { r.netStatus = "error"; return; }
        r.netStatus = "opening";
        Thread t = new Thread(() -> {
            Upnp.Result res;
            try {
                res = upnp.open(lanPort);
            } catch (RuntimeException e) {
                res = Upnp.Result.of("refused", e.toString());
            }
            Upnp.Mapping stale = null;
            synchronized (OnlineHost.this) {
                if (room == r && r.internet && r.netGen == gen) {
                    r.netStatus = res.outcome;
                    r.netIp = "ready".equals(res.outcome) ? res.externalIp : null;
                    r.netPort = res.externalPort;
                    r.netMapping = res.mapping;
                } else {
                    stale = res.mapping;   // the room closed or the switch went off meanwhile
                }
            }
            if (stale != null) upnp.close(stale);
            // the public address is not logged (logs go into bug reports); the host's screen shows it
            System.err.println("Internet: " + res.outcome + ("ready".equals(res.outcome) ? " (external port " + res.externalPort + ")" : "") + ": " + res.detail);
        }, "internet-port");
        t.setDaemon(true);
        t.start();
    }

    private void stopInternet(Room r) {
        r.netGen++;
        Upnp.Mapping m = r.netMapping;
        r.netMapping = null;
        r.netStatus = "off";
        r.netIp = null;
        r.netPort = 0;
        if (m != null) {
            Thread t = new Thread(() -> upnp.close(m), "internet-port-close");
            t.setDaemon(true);
            t.start();
        }
    }

    /** "home" for this house (private, loopback, link-local, Tailscale), else "internet" (a friend through the router). */
    static String viaFor(String ip) {
        if (ip == null || !Upnp.ipv4(ip)) return "home";
        return Upnp.shared(ip) || ip.startsWith("169.254.") ? "home" : "internet";
    }

    synchronized JsonObject hostChat(String text) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        TableChat.Line l = goesOut(r, null, text);
        if (l.text() == null) return error(l.why());
        addChat(r, r.hostName, l.text());
        return hostView();
    }

    /** What the others get of a line written at this table; text null = nothing, why = what the writer reads. g = who (null: the host). Hold this. */
    private TableChat.Line goesOut(Room r, Guest g, String text) {
        if (!strangers(r) || READY_WORDS.contains(text)) return new TableChat.Line(text, null);
        if (!TableChat.on()) return new TableChat.Line(null, "At a table anyone can join there are only the ready phrases.");
        if (!mayType(r, g)) return new TableChat.Line(null, TableChat.ONLY_READY);
        TableChat.Line l = TableChat.check(text != null && text.length() > MAX_CHAT ? text.substring(0, MAX_CHAT) : text);
        if (l.text() != null || r.notSent.merge(whose(g), 1, Integer::sum) < TableChat.ENOUGH) return l;
        r.enough.add(whose(g));
        broadcastLobby();
        return new TableChat.Line(null, TableChat.ENOUGH_NOW);
    }

    /** Whose lines are counted: a friend code stays the same when they leave and come back. */
    private static String whose(Guest g) { return g == null ? "" : g.friendId.isEmpty() ? "seat " + g.id : g.friendId; }

    /** May this person (null: the host) write what they like here? Among strangers it is read by TableChat first. Hold this. */
    private static boolean mayType(Room r, Guest g) { return !strangers(r) || TableChat.on() && !r.phrases && !r.enough.contains(whose(g)); }

    /** POST /api/online/phrases {"on":true}: the host wants only the ready phrases at this table. */
    synchronized JsonObject onlyPhrases(boolean on) {
        Room r = room;
        if (r == null || r.moved) return error("You are not hosting a room.");
        r.phrases = on;
        broadcastLobby();
        return hostView();
    }

    /** Among strangers: may this person type, and did the host switch it off? For the room's pages; an older page reads "quick" and shows the phrases. */
    private static void typing(JsonObject o, Room r, Guest g) {
        if (!strangers(r)) return;
        o.addProperty("quick", true);
        if (!TableChat.on()) return;
        o.addProperty("typing", mayType(r, g));
        if (r.phrases) o.addProperty("phrases", true);
    }

    /** POST /api/online/again: the game is over, everybody goes back to the room: same people, same code, time for another deck (0.3.6). */
    // ------------------------------------------------------------------ 0.3.8 host switching (HostSwitch)

    /** For the game that begins now: writes it down, if anybody could play it along. */
    HostSwitch.Sender sender() {
        Room r = room;
        RelayLink l = r == null ? null : r.relay;
        return HostSwitch.on() && l != null && l.hands && !r.open && !r.readyOnly ? r.sender : null;
    }

    /** Everybody at this table, for the app that may be its host next. Null = this table stays here: strangers sit at it, or its relay can't do it. */
    synchronized JsonObject roster(Room r) {
        if (room != r || r.open || strangers(r) || r.relay == null || !r.relay.hands || r.me == null) return null;
        JsonObject o = new JsonObject();
        o.addProperty("type", "copyPeople");
        o.addProperty("hostId", r.me.id);   // (whose seat nobody sits at when this PC is gone)
        o.addProperty("commander", r.commander);
        o.addProperty("houseRules", r.houseRules);
        o.addProperty("strict", r.strict);
        JsonArray a = new JsonArray();
        if (!r.moved) {
            r.me.deckName = r.hostDeckName;
            r.me.commander = r.hostCommander;
            r.me.app = Release.current();
            if (friends != null) r.me.friend = friends.code();
            a.add(person(r.me, 1));
        }
        int n = r.moved ? 1 : 2;
        for (SeatPlan p : r.plan) {
            if (p.guest != null) a.add(person(p.guest, n));
            else {
                JsonObject x = new JsonObject();
                x.addProperty("seat", n);
                x.addProperty("ai", p.aiName == null ? "" : p.aiName);
                x.addProperty("style", p.style);
                a.add(x);
            }
            n++;
        }
        o.add("people", a);
        return o;
    }

    private static JsonObject person(Guest g, int seat) {
        JsonObject x = new JsonObject();
        x.addProperty("seat", g.seat > 0 ? g.seat : seat);
        x.addProperty("in", g.inGame || seat == 1);
        x.addProperty("id", g.id);
        x.addProperty("key", g.key);
        x.addProperty("ticket", g.ticket);
        x.addProperty("code", g.code);
        x.addProperty("name", g.name);
        if (g.deckName != null) x.addProperty("deck", g.deckName);
        if (g.commander != null) x.addProperty("commander", g.commander);
        x.addProperty("friend", g.friend);
        x.addProperty("friendId", g.friendId);
        x.addProperty("app", g.app);
        x.addProperty("phone", g.phone);
        x.addProperty("own", g.ownDeck);
        return x;
    }

    /** The relay can't be reached, or has given this room away. */
    boolean lineDown(Room r) { RelayLink l = r.relay; return r.movedOn || l != null && (l.down || l.silent()); }
    int copyPackets() { Room r = room; return r == null ? 0 : r.sender.packets; }
    int relayAsked() { Room r = room; return r == null || r.relay == null ? 0 : r.relay.asked; }
    void askRelay(Room r) { RelayLink l = r.relay; if (l != null) l.ask(); }
    boolean overRelay(Room r, Session s) { RelayLink l = r.relay; if (l != null && l.has(s)) return true; for (RelayLink o : r.oldRelays) if (o.has(s)) return true; return false; }
    void tellHost(JsonObject m) { app.tellHost(m); }

    boolean runs(String code) { Room r = room; return r != null && r.code.equalsIgnoreCase(code); }

    /** Only for a room that could be handed over. */
    static boolean goesOn(Room r) { return HostSwitch.on() && r.relay != null && r.relay.hands && !r.open && !r.strongAi && !strangers(r); }

    /** The relay is there and says that it hands no room over. (Not while the link is only down.) */
    boolean handsOff(Room r) { RelayLink l = r.relay; return l == null || l.registered && !l.hands; }
    boolean relaySays(Room r, String word) { RelayLink l = r.relay; return l != null && l.say(word); }

    void tellAll(Room r, JsonObject m) {
        List<Session> all;
        synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
        for (Session s : all) if ("game".equals(s.kind)) s.sendJson(m);
        app.tellHost(m);
    }

    /** The way back to this table for whoever hosts it now, when it has gone on elsewhere: kept in a file while somebody could take it over (the PC may be off by then). */
    static Path returnFile() { return Release.dataDir().resolve("table-return.json"); }

    void keepReturn(Room r, boolean on) {
        try {
            if (!on || r == null || r.moved || r.me == null) { if (r == null || !r.moved) Files.deleteIfExists(returnFile()); return; }
            Files.createDirectories(returnFile().getParent());
            Files.writeString(returnFile(), wayBack(r).toString());
        } catch (IOException | RuntimeException e) {
            System.err.println("[copy] the way back can't be kept: " + e);
        }
    }

    private static JsonObject wayBack(Room r) {
        JsonObject o = new JsonObject();
        o.addProperty("url", r.relayUrl + "/g/" + r.code);
        o.addProperty("code", r.code);
        o.addProperty("name", r.me.name);
        o.addProperty("key", r.me.key);
        o.addProperty("at", System.currentTimeMillis());
        return o;
    }

    /** For the page: a table that was hosted here and may go on elsewhere. Null = none. */
    private JsonObject wayBack() { return room != null ? null : lastTable(); }

    static JsonObject lastTable() {
        try {
            if (!HostSwitch.on() || !Files.isRegularFile(returnFile())) return null;
            JsonObject o = JsonParser.parseString(Files.readString(returnFile())).getAsJsonObject();
            return System.currentTimeMillis() - o.get("at").getAsLong() < 6 * 3600_000L ? o : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** The host closes Proliferate in the middle of a game: a friend's app goes on with it at once. False = nobody's can. */
    boolean handOver() {
        Room r = room;
        if (r == null || !r.sender.handOver()) return false;
        System.err.println("Online: room " + r.code + " goes on at a friend's");
        try { Thread.sleep(800); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }   // (the last words are on their way)
        letGo(r);
        return true;
    }

    /** The relay has given this room to a friend's app: this PC was gone for too long. Its own page goes there as a friend. */
    private void movedAway(Room r) {
        System.err.println("Online: room " + r.code + " runs at a friend's by now");
        JsonObject m = wayBack(r);
        m.addProperty("type", "moved");
        app.tellHost(m);
        letGo(r);
        app.stop("The game went on at a friend's Proliferate while this PC was away.");
    }

    /** This room is somebody else's: nobody is sent away. */
    private synchronized void letGo(Room r) {
        if (room == r) room = null;
        r.sender.close();
        if (friends != null) friends.roomOver();
        stopInternet(r);
        updateDiscovery(r);
        if (r.relay != null) r.relay.close();
        r.closeOldRelays();
        List<Session> rest;
        synchronized (r.sessions) { rest = new ArrayList<>(r.sessions); }
        for (Session s : rest) { s.sendJson(simple("ended", "")); s.conn.close(4001, "The host is gone, and the game went on online."); s.onClose(); }   // (the home network's: they came straight to this PC)
        if (r.listener != null) r.listener.stop();
    }

    /** This app was only playing along; the host is gone: asks the relay for the room, and is the host as soon as it says yes. */
    void takeOver(HostSwitch.Copy copy, String base, String code, String ticket, JsonObject roster, JsonObject what, GameTape tape) {
        Room r = new Room();
        r.code = code;
        r.key = r.relayKey = copy.newKey;
        r.relayUrl = base;
        r.lan = false;
        r.online = r.moved = r.started = true;
        r.readyOnly = false;
        r.commander = bool(roster, "commander", true);
        r.houseRules = bool(roster, "houseRules", false);
        r.strict = bool(roster, "strict", false);
        AppServer.Heirloom game = copy.game;
        java.util.Set<Integer> away = new java.util.HashSet<>();
        List<JsonObject> people = new ArrayList<>();
        for (JsonElement e : roster.getAsJsonArray("people")) people.add(e.getAsJsonObject());
        people.sort(java.util.Comparator.comparingInt(x -> x.get("seat").getAsInt()));
        String gone = str(roster, "hostId");
        for (JsonObject x : people) {
            if (x.has("ai")) {
                SeatPlan p = new SeatPlan("ai", RANDOM_DECK.deepCopy());
                p.aiName = str(x, "ai");
                p.style = str(x, "style");
                p.told = true;
                r.plan.add(p);
                continue;
            }
            Guest g = new Guest();
            int seat = x.get("seat").getAsInt();
            g.id = str(x, "id");
            g.key = str(x, "key");
            g.ticket = str(x, "ticket");
            g.code = str(x, "code");
            g.name = str(x, "name");
            g.deckName = x.has("deck") ? str(x, "deck") : null;
            g.commander = x.has("commander") ? str(x, "commander") : null;
            g.friend = str(x, "friend");
            g.friendId = str(x, "friendId");
            g.app = str(x, "app");
            g.phone = bool(x, "phone", false);
            g.ownDeck = bool(x, "own", false);
            g.via = "online";
            g.seat = seat;
            String token = game == null || seat > game.tokens().size() ? null : game.tokens().get(seat - 1);
            g.inGame = bool(x, "in", false) && token != null;
            if (token != null) g.token = token;
            r.guests.put(g.id, g);
            SeatPlan p = new SeatPlan("friend", null);
            p.told = true;
            sit(p, g);
            r.plan.add(p);
            if (g.id.equals(str(roster, "me"))) { r.hostName = g.name; r.me = g; }
            if (g.id.equals(gone)) away.add(seat - 1);
        }
        RelayLink l = new RelayLink(r, base, code);
        r.relay = l;
        l.ticket = ticket;
        l.refusedFor = copy::notYet;
        l.taken = () -> {
            synchronized (this) { room = r; }
            try {
                game.takeOver(away);
            } catch (Exception e) {
                System.err.println("[copy] the game doesn't start here: " + e);
                stopHosting("The game could not go on.");
                return;
            }
            copy.done();
            FriendPulse.watch(r, () -> room == r);
            int hops = HostSwitch.num(what, "hops") + 1;
            what.addProperty("hops", hops);
            tape.seqPlus = hops * 1_000_000;
            r.sender.goOn(tape, what);
            tape.live();
            System.err.println("Online: " + r.hostName + "'s Proliferate runs room " + code + " now");
            KeepAwake.during(() -> room == r && !app.gameFinished());
            Thread t = new Thread(() -> closeWhenOver(r), "moved-room");
            t.setDaemon(true);
            t.start();
        };
        l.connect();
    }

    /** The seat (0 = the first) of whoever's app this is: they may start the next one. */
    int movedGameOver() {
        Room r = room;
        if (r == null || !r.moved) return -1;
        r.overAt = System.currentTimeMillis();
        r.sender.end();
        return r.me.seat - 1;
    }
    void movedGameBegins() { Room r = room; if (r != null && r.moved) r.overAt = 0; }

    /** A room that moved here is for that game and its rematches: it closes when one is over (the result stays a while), or when nobody has been here for a long time. */
    private void closeWhenOver(Room r) {
        long seen = System.currentTimeMillis();
        while (room == r) {
            try { Thread.sleep(2000); } catch (InterruptedException e) { return; }
            long now = System.currentTimeMillis();
            boolean here = friendsHere() > 0;
            if (here) seen = now;
            if (r.overAt != 0 && (!here || now - r.overAt > 10 * 60_000L) || now - seen > 15 * 60_000L) stopHosting("The game is over.");
        }
    }

    synchronized JsonObject again() {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        if (r.started) {
            if (anyInGame(r) && !app.gameFinished()) return error("The game is still running.");
            if (anyInGame(r)) app.stop("The host went back to the room.");
            r.started = false;
            r.againAt = System.currentTimeMillis();
            for (Guest g : r.guests.values()) { g.inGame = false; g.seat = 0; g.ready = false; }
            broadcastLobby();
        }
        syncTable();
        return hostView();
    }

    /** POST /api/online/start {"force":false}: start the game. Friends not ready (or seats nobody took) get an AI. */
    synchronized JsonObject start(JsonObject req) {
        Room r = room;
        if (r == null) return error("You are not hosting a room.");
        if (r.started) {
            for (Guest g : r.guests.values()) if (g.inGame && app.gameHasToken(g.token)) return error("The game is already running.");
            r.started = false;   // the last game ended: a new one from the same room
            for (Guest g : r.guests.values()) { g.inGame = false; g.seat = 0; }
        }
        boolean force = bool(req, "force", false);
        List<Guest> ready = new ArrayList<>(), waiting = new ArrayList<>();
        for (Guest g : r.guests.values()) (g.ready && g.deck != null && g.lobby != null ? ready : waiting).add(g);
        if (!waiting.isEmpty() && !force) {
            List<String> n = new ArrayList<>();
            waiting.forEach(g -> n.add(g.name));
            JsonObject o = error(String.join(", ", n) + (n.size() == 1 ? " is" : " are") + " not ready yet.");
            o.addProperty("notReady", true);
            return o;
        }
        List<String> names = new ArrayList<>(), tokens = new ArrayList<>();
        List<Deck> decks = new ArrayList<>();
        names.add(r.hostName);
        decks.add(r.hostDeck);
        tokens.add(null);
        settle(r);
        Map<String, String> styles = new HashMap<>();
        java.util.Set<String> aiNames = new java.util.HashSet<>();
        for (SeatPlan p : r.plan) if (p.aiName != null) aiNames.add(p.aiName);
        Random random = new Random();
        List<Guest> playing = new ArrayList<>();
        try {
            for (SeatPlan p : r.plan) {
                if (p.guest != null && ready.contains(p.guest)) {
                    Guest g = p.guest;
                    names.add(unique(g.name, names));
                    decks.add(g.deck);
                    tokens.add(g.token);
                    g.seat = names.size();
                    playing.add(g);
                } else {
                    String n = p.aiName;
                    for (int i = 0; n == null && i < AI_NAMES.length; i++) if (aiNames.add(AI_NAMES[i])) n = AI_NAMES[i];
                    n = unique(n == null ? AI_NAMES[0] : n, names);
                    names.add(n);
                    if (!p.style.isEmpty()) styles.put(n, p.style);
                    decks.add(p.chosen != null ? new Deck(p.chosen) : app.resolveDeck(p.deck == null || p.deck.isJsonObject() && p.deck.getAsJsonObject().has("offered") ? JsonParser.parseString("{\"random\":true}") : p.deck, r.commander, random, n));
                    tokens.add(null);
                }
            }
        } catch (Exception e) {
            return error(e.getMessage() == null ? e.toString() : e.getMessage());
        }
        // 2026-12-17: the banned list once more for every person's deck (the flag may have changed since a deck was sent)
        if (!r.houseRules) {
            String fmt = r.commander ? "commander" : "constructed";
            List<String> hb = HouseRules.banned(fmt, r.hostDeck);
            if (!hb.isEmpty()) return error(HouseRules.refusal("Your deck", hb));
            for (Guest g : playing) {
                List<String> gb = HouseRules.banned(fmt, g.deck);
                if (!gb.isEmpty()) return error(HouseRules.refusal(g.name + "'s deck", gb));
            }
        }
        int aiThink = r.strongAi ? 3 : 2;
        JsonObject out = app.startOnline(names, decks, tokens, r.commander, r.strongAi, aiThink, r.houseRules, styles);
        if (!out.has("ok") || !out.get("ok").getAsBoolean()) return out;
        r.started = true;
        r.me = new Guest();
        r.me.name = names.get(0);
        for (SeatPlan p : r.plan) p.told = true;
        emptyDoor(r, "The game has begun without you. Press Join again when it is over, or ask at another table.");
        if (friends != null) friends.roomOver();
        r.notSent.keySet().retainAll(r.enough);   // (a new game: counted from the start)
        for (Guest g : playing) {
            g.inGame = true;
            sendStart(g);
        }
        for (Guest g : waiting) {
            if (g.lobby != null) g.lobby.sendJson(simple("notice", "The game started without you (you were not ready). You can stay for the next one."));
        }
        System.err.println("Online: room " + r.code + " started a game: " + names);
        long[] seen = {System.currentTimeMillis()};   // (a friend who dropped may come back; nobody for 15 minutes: the PC may sleep)
        KeepAwake.during(() -> {
            if (friendsHere() > 0) seen[0] = System.currentTimeMillis();
            return friendsPlay() && System.currentTimeMillis() - seen[0] < 15 * 60_000L;
        });
        broadcastLobby();
        JsonObject view = hostView();
        view.addProperty("ws", out.get("ws").getAsString());
        view.add("players", out.get("players"));
        return view;
    }

    private void sendStart(Guest g) {
        if (g.lobby == null) return;
        JsonObject s = new JsonObject();
        s.addProperty("type", "start");
        s.addProperty("seat", g.seat);
        s.addProperty("name", g.name);
        s.addProperty("token", g.ticket);
        g.lobby.sendJson(s);
    }

    private static String unique(String name, List<String> taken) {
        String n = name;
        for (int i = 2; taken.contains(n); i++) n = name + " (" + i + ")";
        return n;
    }

    // ------------------------------------------------------------------ lobby views

    /** What the host's own screen shows (GET /api/online/lobby): everything but the friends' secrets. */
    synchronized JsonObject hostView() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        Room r = room;
        o.addProperty("hosting", r != null);
        if (r != null && r.moved) { o.addProperty("hosting", false); o.addProperty("runs", !app.gameFinished());
            JsonObject heirs = r.sender.heirs();
            JsonArray safe = new JsonArray();
            if (heirs != null) for (JsonElement e : heirs.getAsJsonArray("names")) if (!e.getAsString().equals(r.me.name)) safe.add(e);
            o.add("safe", safe);
            return o;
        }   // (their page is a friend's)
        if (r == null) return o;
        o.addProperty("code", r.code);
        o.addProperty("format", r.commander ? "commander" : "constructed");
        o.addProperty("strict", r.strict);
        o.addProperty("houseRules", r.houseRules);   // 2026-12-17
        o.addProperty("open", r.open);
        if (r.bracket > 0) o.addProperty("bracket", r.bracket);
        o.addProperty("free", seatsFree(r));
        List<String> kept = kept(r, "");
        if (!kept.isEmpty()) { JsonArray k = new JsonArray(); kept.forEach(k::add); o.add("kept", k); }
        if (r.turnedAway != null && seatsFree(r) < 1 && System.currentTimeMillis() - r.turnedAwayAt < 120_000) o.addProperty("turnedAway", r.turnedAway);
        typing(o, r, null);
        JsonArray safe = r.sender.ready(r);
        if (safe != null) o.add("safe", safe);
        o.addProperty("started", r.started && anyInGame(r));
        if (talk(r) != null) o.addProperty("talk", talk(r));
        JsonObject lan = new JsonObject();
        lan.addProperty("enabled", r.lan);
        lan.addProperty("listening", r.listener != null);
        lan.addProperty("port", lanPort);
        if (r.lanError != null) lan.addProperty("error", r.lanError);
        lan.addProperty("discovery", r.discovery != null ? "on" : r.discoveryError != null ? "error" : "off");   // R22 p2p
        JsonArray addrs = new JsonArray();
        List<String> list = "0.0.0.0".equals(bind) || "::".equals(bind) ? lanAddresses() : List.of(bind);
        for (String a : list) addrs.add(a + ":" + lanPort);
        lan.add("addresses", addrs);
        if (!list.isEmpty()) {
            lan.addProperty("invite", list.get(0) + ":" + lanPort + "/" + r.code);
            lan.addProperty("link", "http://" + list.get(0) + ":" + lanPort + "/r/" + r.code);
        }
        o.add("lan", lan);
        JsonObject on = new JsonObject();
        on.addProperty("enabled", r.online);
        on.addProperty("status", r.online ? r.relayStatus : "off");
        if (r.relayUrl != null) on.addProperty("relay", r.relayUrl);
        if (r.relayError != null) on.addProperty("error", r.relayError);
        if (r.online && "ready".equals(r.relayStatus)) on.addProperty("code", r.code);
        o.add("online", on);
        // R16 upnp: the internet invite (address:port/CODE), or why there is none
        JsonObject net = new JsonObject();
        net.addProperty("enabled", r.internet);
        net.addProperty("status", r.internet ? r.netStatus : "off");
        net.addProperty("port", lanPort);
        if (r.internet && "ready".equals(r.netStatus) && r.netIp != null) {
            String a = r.netIp + ":" + r.netPort;
            net.addProperty("address", a);
            net.addProperty("invite", a + "/" + r.code);
            net.addProperty("link", "http://" + a + "/r/" + r.code);
        }
        if (r.internet && "error".equals(r.netStatus)) net.addProperty("error", r.lanError != null ? r.lanError : "The friends' port is not open.");
        o.add("internet", net);
        o.add("seats", seatsJson(r, null, true));
        if (!r.door.isEmpty()) {
            JsonArray d = new JsonArray();
            for (Visitor v : r.door.values()) { JsonObject x = new JsonObject(); x.addProperty("id", v.id); x.addProperty("name", v.name); if (v.seat != null) x.addProperty("seat", v.seat); if (!v.code.isEmpty()) x.addProperty("code", v.code); d.add(x); }
            o.add("door", d);
        }
        o.add("chat", chatJson(r));
        return o;
    }

    boolean hosting() { return room != null; }

    /** 0.3.6: friends who are in the room or at its table now (the host is asked before the window closes on them). */
    int friendsHere() { return here(false); }
    /** ... without whoever sits at this very PC (a table that moved here: they are one of the friends). */
    int othersHere() { return here(true); }

    private int here(boolean others) {
        Room r = room;
        if (r == null) return 0;
        java.util.Set<Guest> here = new java.util.HashSet<>();
        synchronized (r.sessions) { for (Session s : r.sessions) if (s.guest != null) here.add(s.guest); }
        if (others && r.moved) here.remove(r.me);
        return here.size();
    }

    /** 0.3.6: a game with friends runs (or has just ended and they are still at the table). */
    boolean friendsPlay() {
        Room r = room;
        return r != null && r.started && anyInGame(r);
    }

    private boolean anyInGame(Room r) {
        for (Guest g : r.guests.values()) if (g.inGame && app.gameHasToken(g.token)) return true;
        return false;
    }

    /** The table of seats: host, friends (joined or open), AI. hostView adds deck problems for the host. */
    private JsonArray seatsJson(Room r, Guest viewer, boolean forHost) {
        JsonArray a = new JsonArray();
        boolean strangers = strangers(r);
        JsonObject h = new JsonObject();
        h.addProperty("seat", 1);
        h.addProperty("kind", "host");
        h.addProperty("name", r.hostName);
        h.addProperty("deck", strangers && r.hostOwnDeck && !forHost ? "Own deck" : r.hostDeckName);
        if (friends != null && !friends.code().isEmpty()) h.addProperty("friend", friends.code());
        if (r.hostCommander != null) h.addProperty("commander", r.hostCommander);
        if (r.hostBannedNote != null) h.addProperty("banned", r.hostBannedNote);   // 2026-12-17
        h.addProperty("ready", true);
        if (!r.moved) a.add(h);
        settle(r);
        int n = r.moved ? 1 : 2;
        for (SeatPlan p : r.plan) {
            JsonObject s = new JsonObject();
            s.addProperty("seat", n++);
            if (forHost) s.addProperty("sid", p.sid);
            if (p.left != null && !p.told) { s.addProperty("left", p.left.name); if (forHost) s.addProperty("how", p.how); }
            if (p.kind.equals("friend")) {
                if (p.guest != null) {
                    Guest g = p.guest;
                    if (forHost && g.lobby == null && !g.inGame && !connected(r, g)) s.addProperty("away", (System.currentTimeMillis() - Math.max(g.awaySince, r.againAt)) / 1000);
                    s.addProperty("kind", "friend");
                    s.addProperty("name", g.name);
                    if (g.deckName != null) s.addProperty("deck", strangers && g.ownDeck && viewer != g ? "Own deck" : g.deckName);
                    if (!g.friend.isEmpty()) s.addProperty("friend", g.friend);
                    if (forHost && g.proven) s.addProperty("stranger", true);
                    if (forHost && r.open && r.commander && g.deck != null && g.bracket > 0) {   // (worked out here, from the list they brought: views/online.js friendChips)
                        s.addProperty("bracket", g.bracket);
                        if (r.bracket > 0 && g.bracket > r.bracket) s.addProperty("over", true);
                        if (g.saidBracket > 0) s.addProperty("said", g.saidBracket);
                        s.addProperty("why", g.why);
                    }
                    if (forHost && g.phone) s.addProperty("phone", true);
                    if (g.commander != null) s.addProperty("commander", g.commander);
                    s.addProperty("ready", g.ready);
                    s.addProperty("connected", g.lobby != null);
                    s.addProperty("via", g.via);
                    if (g.legality != null) s.addProperty("legality", g.legality);
                    if (g.bannedNote != null) s.addProperty("banned", g.bannedNote);   // 2026-12-17
                    if (g.offer != null) s.addProperty("offers", strangers && viewer != g ? "A deck" : g.offer.getName());   // 0.3.6
                    if (viewer == g) s.addProperty("you", true);
                    if (forHost) s.addProperty("id", g.id);
                    if (g.inGame) s.addProperty("inGame", true);
                    if (g.inGame && app.aiPlays(g.token)) s.addProperty("ai", true);   // 0.3.6
                    // R15 live-friends: how long the game has waited for this friend (M4), and their app version (M3)
                    long since = g.decisionSince;
                    if (forHost && g.inGame && since > 0 && !s.has("ai")) s.addProperty("deciding", Math.max(0, (System.currentTimeMillis() - since) / 1000));
                    if (forHost && !g.app.isEmpty()) s.addProperty("app", g.app);
                    if (forHost && g.backCode != null && g.backUntil > System.currentTimeMillis()) s.addProperty("back", g.backCode);
                } else {
                    s.addProperty("kind", "open");
                }
            } else {
                s.addProperty("kind", "ai");
                s.addProperty("name", p.aiName);
                if (!p.style.isEmpty()) s.addProperty("style", p.style);
                if (forHost) s.add("spec", p.deck);
                boolean offered = p.own && p.deck != null && p.deck.isJsonObject() && p.deck.getAsJsonObject().has("offered");
                s.addProperty("deck", p.chosen == null ? "Random precon" : strangers && p.own && (offered || !forHost) ? offered ? "A player's deck" : "Own deck" : p.chosen.getName());
                if (p.chosen != null && commanderNames(p.chosen) != null) s.addProperty("commander", commanderNames(p.chosen));
            }
            a.add(s);
        }
        return a;
    }

    /** Any page of theirs, also the table of the game that has just ended. */
    private static boolean connected(Room r, Guest g) {
        synchronized (r.sessions) { for (Session s : r.sessions) if (s.guest == g) return true; }
        return false;
    }

    private JsonArray chatJson(Room r) {
        JsonArray a = new JsonArray();
        synchronized (r.chat) { r.chat.forEach(a::add); }
        return a;
    }

    /** 0.3.6 "Talk on Discord": our relay sends whoever opens this to the voice room this table has. Null: a home game, or somebody's own relay. */
    private String talk(Room r) {
        if (strangers(r) && !r.voice || !r.online || !"ready".equals(r.relayStatus) || r.relayUrl == null || !r.relayUrl.equals(cleanRelay(defaultRelay()))) return null;
        return r.relayUrl.replaceFirst("^ws", "http") + "/talk/" + r.code;
    }

    private JsonObject lobbyFor(Room r, Guest g) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "lobby");
        o.addProperty("room", r.code);
        o.addProperty("format", r.commander ? "commander" : "constructed");
        o.addProperty("strict", r.strict);
        o.addProperty("houseRules", r.houseRules);   // 2026-12-17: every friend sees it before they ready up
        o.addProperty("host", r.hostName);
        o.addProperty("you", g.id);
        o.addProperty("name", g.name);
        o.addProperty("key", g.key);
        o.addProperty("started", r.started && g.inGame);
        if (talk(r) != null) o.addProperty("talk", talk(r));
        typing(o, r, g);
        o.addProperty("offers", true);                // 0.3.6: takes a deck for an AI seat too ("forAi")
        if (r.commander) o.addProperty("precons", true);   // 0.3.6: answers {"type":"precons"} with the names of the ready-made decks
        if (HostSwitch.on() && r.relay != null && r.relay.hands) o.addProperty("copies", HostSwitch.VERSION);   // 0.3.8: a friend's own app may play the game along
        o.addProperty("protocol", PROTOCOL);          // R15 live-friends (M3)
        o.addProperty("app", Release.current());
        o.add("seats", seatsJson(r, g, false));
        o.add("chat", chatJson(r));
        return o;
    }

    /** For the welcome of a friends' table: may the one at this seat type here (1 = the host), and what was said so far. No lock of ours: a game's thread asks, and holds its own. */
    JsonObject tableTalk(int seat) {
        Room r = room;
        if (r == null) return null;
        JsonObject o = new JsonObject();
        tableTyping(o, r, seat);
        o.add("said", chatJson(r));
        JsonObject heirs = r.sender.heirs();   // 0.3.8
        if (heirs != null) o.add("heirs", heirs.get("names"));
        if (heirs != null && heirs.has("coming")) o.add("coming", heirs.get("coming"));
        if (r.moved) o.addProperty("runs", r.hostName);
        return o;
    }

    /** "free": may they type; "open": strangers sit here and every line is read by TableChat first; "phrases": the host switched typing off. */
    private static void tableTyping(JsonObject o, Room r, int seat) {
        boolean chat = r.readyOnly && TableChat.on();
        o.addProperty("free", !r.readyOnly || chat && !r.phrases && !r.enoughSeats.contains(seat));
        if (chat) o.addProperty("open", true);
        if (chat && r.phrases) o.addProperty("phrases", true);
    }

    /** Somebody from the open list sat down, the last one is gone, the host's switch, or somebody has only the phrases now: the tables show the text field or take it away. Hold this. */
    private void tellTyping(Room r) {
        boolean now = strangers(r);
        java.util.Set<Integer> seats = new java.util.TreeSet<>();
        if (r.enough.contains("")) seats.add(1);
        for (Guest g : r.guests.values()) if (g.inGame && g.seat > 0 && r.enough.contains(whose(g))) seats.add(g.seat);
        String tells = now + " " + r.phrases + " " + seats;
        if (tells.equals(r.toldTyping)) return;
        r.toldTyping = tells;
        if (now && !r.readyOnly && TableChat.on()) synchronized (r.chat) { r.chat.clear(); }   // (let in just before the host closed the table: what friends said is not for them)
        r.readyOnly = now;
        r.enoughSeats.addAll(seats);
        r.enoughSeats.retainAll(seats);
        List<Session> all;
        synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
        for (Session s : all) if ("game".equals(s.kind) && s.guest != null) s.sendJson(typingNow(r, s.guest.seat));
        app.tellHost(typingNow(r, 1));
    }

    private static JsonObject typingNow(Room r, int seat) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "talk");
        tableTyping(m, r, seat);
        return m;
    }

    private void broadcastLobby() {
        Room r = room;
        if (r == null) return;
        tellTyping(r);
        for (Guest g : r.guests.values()) if (g.lobby != null) g.lobby.sendJson(lobbyFor(r, g));
        for (Visitor v : r.door.values()) v.session.doorWords(false);
        syncTable();
    }

    private void addChat(Room r, String from, String text) {
        String t = text == null ? "" : text.replaceAll("\\p{Cntrl}", " ").trim();
        if (t.isEmpty()) return;
        if (t.length() > MAX_CHAT) t = t.substring(0, MAX_CHAT);
        JsonObject c = new JsonObject();
        c.addProperty("type", "chat");
        c.addProperty("from", from);
        c.addProperty("text", t);
        c.addProperty("at", System.currentTimeMillis());
        synchronized (r.chat) {
            r.chat.addLast(c);
            while (r.chat.size() > 40) r.chat.removeFirst();
        }
        List<Session> all;
        synchronized (r.sessions) { all = new ArrayList<>(r.sessions); }
        for (Session s : all) if (s.kind != null && !s.kind.equals("copy")) s.sendJson(c);   // lobby pages and friends' tables
        app.tellHost(c);   // 0.3.6: the host at the table read nothing of it
    }

    static JsonObject simple(String type, String text) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        o.addProperty("text", text);
        if (type.equals("error") || type.equals("deckError") || type.equals("refused")) o.addProperty("error", text);
        return o;
    }

    // ------------------------------------------------------------------ guest connections (any transport)

    /** One guest connection, home network or relay. */
    interface Conn {
        void send(String text);
        void close(int code, String reason);
        String via();      // "home" or "online"
        String address();  // for per-address limits (the relay hides it: "relay")
        /** 0.3.6: this page can unpack (FriendPack): from now on it gets everything packed, if the way there lets binary messages through. */
        default void pack() {}
        /** The connection is over. */
        default void over() {}
        /** 0.3.6: nobody is there any more: don't wait for a goodbye to get through. */
        default void cut() { close(1001, "no answer"); }
    }

    /** Token bucket: rate per second, burst. */
    static final class Bucket {
        final double rate, burst;
        double tokens;
        long last = System.nanoTime();
        Bucket(double rate, double burst) { this.rate = rate; this.burst = burst; this.tokens = burst; }
        synchronized boolean take() {
            long now = System.nanoTime();
            tokens = Math.min(burst, tokens + (now - last) / 1e9 * rate);
            last = now;
            if (tokens < 1) return false;
            tokens -= 1;
            return true;
        }
    }

    /** The state of one guest connection: unknown, then "lobby" (a hello) or "game" (a join with a seat token). */
    final class Session {
        final Conn conn;
        final Room r;
        final FriendPulse pulse = new FriendPulse();   // 0.3.6
        volatile String kind;
        volatile Guest guest;
        Upstream up;
        final Bucket messages = new Bucket(20, 60), lookups = new Bucket(3, 10), chats = new Bucket(1, 8), seatWords = new Bucket(1, 5), decks = new Bucket(0.2, 3);
        /**
         * R15 live-friends: a seat's answers come as fast as the game asks (a mana payment or a long chain of quick
         * questions: 70+ in two seconds in the online test). Over the lobby's 20 a second the answer was DROPPED silently
         * and the game waited for it (the test's "both friends decide" timeout; a real table only recovers with its 10 s
         * resend). Game connections get a budget sized for that; floods are still cut (strikes).
         * 0.3.6: more than the relay lets through (60 a second, 300 at once: it slows down, it drops nothing), so nothing that came that far is over.
         */
        final Bucket gameMessages = new Bucket(80, 400);
        int strikes = 0;
        volatile boolean askingAgain;   // 0.3.3: see answerOverLimit
        private boolean concedeLet, limitSaid;   // onText's thread only
        private final Bucket settingsRate = new Bucket(5, 20);
        private JsonObject laterStops;   // settings over that rate, sent together a moment later (hold settingsRate)
        /** Answers that came with no question open: the game reads them at its next question only. */
        static final int MAX_UNASKED = 60;
        volatile int unasked;

        Session(Conn conn, Room r) {
            this.conn = conn;
            this.r = r;
            r.sessions.add(this);
        }

        void sendJson(JsonObject o) { conn.send(o.toString()); }

        void refuse(String text) {
            sendJson(simple("refused", text));
            conn.close(1008, "refused");
        }

        /** Refused, but somebody who was in the game gets back with a return code: the page asks for it. */
        private void refuseBack(String text) {
            JsonObject o = simple("refused", text);
            o.addProperty("back", true);
            sendJson(o);
            conn.close(1008, "refused");
        }

        /** 0.3.6: this page has been silent for too long: as if its connection had dropped. The seat is kept. */
        void gone() {
            Guest g = guest;
            System.err.println("Online: " + (g == null ? "a friend" : g.name) + " (" + kind + ") doesn't answer any more; the connection is cut, the seat is kept");
            if (g != null) g.cutAt = System.currentTimeMillis();
            conn.cut();
        }

        /** Back at once after being cut: that was a slow line. */
        private void backAlready(Guest g) {
            if (g.cutAt != 0 && System.currentTimeMillis() - g.cutAt < 6_000) g.patience = Math.min(4, g.patience * 2);
            g.cutAt = 0;
        }

        void onText(String text) {
            if (text.length() > MAX_FRAME) { conn.close(1009, "too big"); return; }
            if (pulse.heard(text)) return;
            if (!("game".equals(kind) ? gameMessages : messages).take()) {
                if (answerOverLimit(text)) return;
                if (++strikes == 1) System.err.println("Online: a friend's messages are over the limit; those are dropped");
                if (strikes > 20) conn.close(1008, "too many messages");
                return;
            }
            JsonObject msg;
            try {
                JsonElement e = JsonParser.parseString(text);
                if (!e.isJsonObject()) throw new IllegalArgumentException();
                msg = e.getAsJsonObject();
            } catch (RuntimeException | StackOverflowError e) {
                sendJson(simple("error", "not a JSON object"));
                return;
            }
            String type = str(msg, "type");
            try {
                if (kind == null) first(type, msg);
                else if (kind.equals("door")) { if (type.equals("leave")) conn.close(1000, "left"); }
                else if (kind.equals("copy")) { if (type.equals("copyAt")) r.sender.at(this, msg); }
                else if (kind.equals("lobby")) lobbyMessage(type, msg);
                else gameMessage(type, msg);
            } catch (RuntimeException e) {
                System.err.println("Online: a guest message failed: " + e);
                sendJson(simple("error", "The host could not handle that message."));
            }
        }

        /**
         * 0.3.3: an answer to a question came over the limit. The game waits for it, and stood still until the friend's page asked again
         * after 10 quiet seconds. Now the open question goes out once more a second later (the same "resend" the page would send; an
         * answer to an older question never counts twice). One at a time, whatever else comes meanwhile is dropped and counted.
         * Conceding goes through, once: the page counts itself out then, and would answer the question that comes again by itself.
         */
        private boolean answerOverLimit(String text) {
            if (!"game".equals(kind)) return false;
            try {
                JsonObject m = JsonParser.parseString(text).getAsJsonObject();
                if ("settings".equals(str(m, "type"))) { settings(m); return ++strikes <= 20; }   // Stop pressed: heard too
                if (m.has("type")) return false;
                if (!concedeLet && m.has("concede") && m.get("concede").getAsBoolean()) {
                    concedeLet = true;
                    if (guest != null) guest.decisionSince = 0;
                    up.send(friendAnswer(m).toString());
                    return true;
                }
                if (askingAgain || !m.has("seq")) return false;
            } catch (RuntimeException e) {
                return false;
            }
            askingAgain = true;
            if (!limitSaid) System.err.println("Online: a friend's answer came over the limit; the question is sent again (said once)");
            limitSaid = true;
            later(1000, "friend-ask-again", () -> { askingAgain = false; up.send("{\"type\":\"resend\"}"); });
            return true;
        }

        private void first(String type, JsonObject msg) {
            if (room != r) { refuse("This room is closed. Ask your host for a new link."); return; }
            if (type.equals("hello")) {
                if (!r.knows(str(msg, "room"))) { refuse("There is no room with this code. Ask your host for the link again."); return; }
                String mismatch = versionMismatch(msg);
                if (mismatch != null) { refuse(mismatch); return; }
                hello(msg);
            } else if (type.equals("copy")) {   // 0.3.8: a friend's own app, beside its page (HostSwitch)
                String k = str(msg, "key");
                Guest g = null;
                synchronized (OnlineHost.this) { if (!k.isEmpty()) for (Guest x : r.guests.values()) if (same(x.key, k)) g = x; }
                if (g == null || !r.knows(str(msg, "room"))) { refuse("There is no such seat in this room."); return; }
                guest = null;   // (not a page: nobody is "here" because of it)
                kind = "copy";
                pulse.on();
                r.sender.offer(this, g, msg);
            } else if (type.equals("join")) {
                String tok = str(msg, "token");
                Guest g = null;
                synchronized (OnlineHost.this) {
                    for (Guest x : r.guests.values()) if (java.security.MessageDigest.isEqual(x.ticket.getBytes(), tok.getBytes())) g = x;
                }
                if (g == null || !g.inGame || !app.gameHasToken(g.token)) {
                    // the table asks again with a plain join after this; that is refused the same way
                    sendJson(simple("error", "This seat is not in a running game. Join the room again from Play with friends."));
                    return;
                }
                guest = g;
                kind = "game";
                if (msg.has("pack")) conn.pack();   // (before anything is sent: the welcome is packed already)
                backAlready(g);
                if (msg.has("hb")) pulse.on();
                up = new Upstream(this);
                up.open(g.token, msg.has("hb"));
            } else {
                sendJson(simple("error", "Say hello first (Play with friends)."));
            }
        }

        private void hello(JsonObject msg) {
            synchronized (OnlineHost.this) {
                String key = str(msg, "key");
                Guest g = null;
                if (!key.isEmpty()) for (Guest x : r.guests.values()) if (java.security.MessageDigest.isEqual(x.key.getBytes(), key.getBytes())) { g = x; g.ask = null; }   // (the page has the key: its number is used up)
                String back = str(msg, "back"), ask = joinNumber(msg);
                if (g == null && ask != null) for (Guest x : r.guests.values()) if (x.ask != null && java.security.MessageDigest.isEqual(x.ask.getBytes(StandardCharsets.UTF_8), ask.getBytes(StandardCharsets.UTF_8))) { g = x; if (!g.inGame) g.name = freeName(msg, g); }   // the same join once more: its answer got lost
                if (g == null && !back.isEmpty()) {
                    g = comeBack(r, back);
                    if (g == null) {
                        if (!"relay".equals(conn.address())) wrongCode(conn.address());
                        refuseBack("That return code doesn't fit (any more). Ask your host for a new one.");
                        return;
                    }
                    g.ask = ask;
                }
                if (g == null) {
                    Pass pass = r.passes.remove(str(msg, "pass"));
                    if (pass == null && !r.code.equalsIgnoreCase(str(msg, "room"))) { refuse("Your host made a new link for this room, so this one is no longer good. Ask them for the new one."); return; }
                    if (r.started && anyInGame(r)) { wantsBack(r, msg); refuseBack("The game is already running. If you were in it, ask your host for a return code and type it here. If not, press Join again when it is over."); return; }
                    // who that is: what the relay said (the pass), or what their own key signed; a friend code alone is only a claim
                    String[] who = pass != null ? new String[] {pass.id, pass.code} : Friends.proven(str(msg, "friend"), str(msg, "room"), ask == null ? "" : ask);
                    String theirs = who == null ? "" : who[1];
                    if (friends != null && friends.blocks(theirs)) { refuse(NOT_HERE); return; }
                    freeEmptySeat(msg, pass != null);
                    // somebody who sat here before the game: the same seat again while it is free, with the deck; if an AI has it, the host is asked
                    String called = cleanName(str(msg, "name"), "Friend");
                    SeatPlan was = null;
                    for (SeatPlan p : r.plan) if (p.left != null && (same(p.left.key, key) || who != null && !who[0].isEmpty() && who[0].equals(p.left.friendId))) was = p;
                    boolean sure = was != null;
                    if (was == null && !r.open && !called.equals("Friend")) for (SeatPlan p : r.plan) if (p.left != null && called.equalsIgnoreCase(p.left.name)) was = p;
                    if (was != null && was.kind.equals("ai") && seatsFree(r, who == null ? "" : who[0]) < 1) { atTheDoor(msg, ask, theirs, was.sid); broadcastLobby(); return; }
                    if (seatsFree(r, who == null ? "" : who[0]) < 1) {   // (promised ones too)
                        r.turnedAway = cleanName(str(msg, "name"), "Friend");
                        if (r.open) r.turnedAway = CleanNames.clean(r.turnedAway);
                        r.turnedAwayAt = System.currentTimeMillis();
                        refuse("Every seat " + (r.open ? "" : "for a friend ") + "is taken. Ask your host for one more (they see your name and a button for it), then press Join again.");
                        return;
                    }
                    if (r.open && pass == null && (who == null || friends == null || !friends.friend(who[0])) && !(sure && was.how.equals("left"))) { atTheDoor(msg, ask, theirs, null); return; }
                    g = sure ? was.left : new Guest();
                    if (sure) {   // (their deck too, if the table still takes it)
                        if (g.deck != null && (r.commander != (g.deck.getCommanders() != null && !g.deck.getCommanders().isEmpty()) || r.strict && g.legality != null
                                || !r.houseRules && !HouseRules.banned(r.commander ? "commander" : "constructed", g.deck).isEmpty())) { g.deck = null; g.deckName = null; g.commander = null; g.legality = null; g.bannedNote = null; }
                        g.inGame = false; g.seat = 0; g.backCode = null;
                    }
                    if (pass != null) g.saidBracket = pass.bracket;
                    g.ask = ask;
                    g.proven = sure && g.proven || pass != null && (oldSeat == null || r.open);
                    if (theirs.matches("[A-HJ-NP-Z2-9]{12}")) { g.friend = theirs; g.friendId = who[0]; }
                    g.name = freeName(msg, g);
                    r.guests.put(g.id, g);
                    if (friends != null && who != null) friends.came(who[0]);
                    if (was != null) { if (was.kind.equals("friend") && was.guest == null) sit(was, g); else was.left = null; }
                    if (r.turnedAway != null && (r.open ? CleanNames.clean(cleanName(str(msg, "name"), "Friend")) : cleanName(str(msg, "name"), "Friend")).equalsIgnoreCase(r.turnedAway)) r.turnedAway = null;   // (here now)
                    System.err.println("Online: " + g.name + " joined room " + r.code + " (" + conn.via() + ")");
                }
                Session old = g.lobby;
                g.phone = bool(msg, "phone", false);
                g.lobby = this;   // (first: closing the old one must not count as leaving)
                g.awaySince = 0;
                if (old != null && old != this) {
                    old.sendJson(simple("replaced", "You opened the room in another window."));   // (the page knows it by the close code: 4000)
                    old.conn.close(4000, "replaced");
                }
                g.via = conn.via();
                g.code = str(msg, "room").toUpperCase(java.util.Locale.ROOT);
                forgetOldCodes(r);
                g.app = cleanVersion(str(msg, "app"));
                guest = g;
                kind = "lobby";
                if (msg.has("pack")) conn.pack();
                if (msg.has("hb")) pulse.on();
                sendJson(lobbyFor(r, g));
                if (g.inGame && app.gameHasToken(g.token)) sendStart(g);   // a reloaded page goes back to its table
                broadcastLobby();
            }
        }

        /**
         * Before the game: a friend who opened the link in the chat app's own browser, closed it and came again in the real one had two seats
         * ("Pia", "Pia (2)"), and people who left for good kept a full room full. The key of a seat that was given away is just a new join.
         */
        private void freeEmptySeat(JsonObject msg, boolean letIn) {
            long now = System.currentTimeMillis();
            String name = cleanName(str(msg, "name"), "Friend");
            Guest gone = null;
            for (Guest x : r.guests.values()) {
                if (x.lobby != null || x.awaySince == 0) continue;
                if (!r.open && !letIn && !name.equals("Friend") && name.equalsIgnoreCase(x.name) && now - x.awaySince >= SAME_NAME_MS) { gone = x; break; }
                if (now - x.awaySince >= GIVE_UP_SEAT_MS && (gone == null || x.awaySince < gone.awaySince)) gone = x;
            }
            if (gone == null || seatsFree(r) > 0 && !name.equalsIgnoreCase(gone.name)) return;
            System.err.println("Online: the empty seat of " + gone.name + " is free again");
            putOut(r, gone, "closed", "", "left");
        }

        /** The link of an open table goes from hand to hand: whoever is no friend waits until the host says yes, as from the open list. */
        private void atTheDoor(JsonObject msg, String ask, String code, String seat) {
            r.door.values().removeIf(v -> {
                boolean same = v.session == this || ask != null && ask.equals(joinNumber(v.hello));   // (the same join again after a break)
                if (same && v.session != this) v.session.conn.close(4000, "replaced");
                return same;
            });
            if (r.door.size() >= Friends.AT_THE_DOOR) { refuse("Too many people are asking to join right now. Press Join again in a minute."); return; }
            kind = "door";
            oldSeat = seat;
            if (msg.has("pack")) conn.pack();
            if (msg.has("hb")) pulse.on();
            String id = "link-" + randomId(9);
            r.door.put(id, new Visitor(id, CleanNames.clean(str(msg, "name").isBlank() ? "Player" : str(msg, "name")), code, this, msg.deepCopy(), seat));
            doorWords(true);
        }
        private String oldSeat;   // (waits because an AI has the seat they had)
        private boolean toldFull;
        /** Somebody else got the last seat meanwhile: whoever still waits reads it, and doesn't look at a turning wheel for nothing. */
        private void doorWords(boolean first) {
            boolean full = seatsFree(r) < 1;
            if (!first && full == toldFull) return;
            toldFull = full;
            sendJson(simple("waiting", oldSeat != null ? "An AI plays your seat now. Your host is asked to give it back to you." : full ? "Every seat is taken right now. You can wait for one, or try another table." : "The host is asked whether you may join."));
        }

        /**
         * 0.3.8: a player who is away opens the link on another device or in another browser. Only the host has the code for that, and once the AI had
         * the seat nothing at the host's table said so: the host reads it there, with a button for the code. A name is only a claim: the host decides.
         */
        private void wantsBack(Room r, JsonObject msg) {
            String n = cleanName(str(msg, "name"), "Friend");
            for (Guest g : r.guests.values()) {
                if (!g.inGame || g.lobby != null || !g.name.equalsIgnoreCase(n)) continue;
                long now = System.currentTimeMillis();
                if (now - g.askedBackAt < ASK_BACK_MS) return;   // (anybody with the link can type that name again and again)
                g.askedBackAt = now;
                if (g.awaySince == 0) g.awaySince = now;
                JsonObject m = new JsonObject();
                m.addProperty("type", "wantsBack");
                m.addProperty("name", g.name);
                m.addProperty("seat", g.seat);
                m.addProperty("since", g.awaySince);   // which absence: "Not now" counts for this one
                app.tellHost(m);
                return;
            }
        }

        /** The name in this hello, with a number if somebody else in the room has it. */
        private String freeName(JsonObject msg, Guest g) {
            List<String> taken = new ArrayList<>(List.of(AI_NAMES));
            taken.add(r.hostName);
            for (Guest x : r.guests.values()) if (x != g) taken.add(x.name);
            String n = cleanName(str(msg, "name"), r.open ? "Player" : "Friend");
            return unique(r.open || g.proven ? CleanNames.clean(n) : n, taken);
        }

        /** The page's own number for this join (lobby.js), or null: none, or nothing somebody couldn't guess. */
        private String joinNumber(JsonObject msg) {
            String a = str(msg, "ask");
            return a.length() < 16 || a.length() > 100 ? null : a;
        }

        private void lobbyMessage(String type, JsonObject msg) {
            Guest g = guest;
            g.ask = null;   // (whoever writes here has read the answer, the key with it)
            switch (type) {
                case "deck" -> {
                    if (!decks.take()) { sendJson(keeps("One deck at a time, please; try again in a few seconds.")); return; }
                    deckCheck.execute(() -> deck(g, msg));   // not here: a list full of typos takes a minute, and every friend's clicks come through this thread
                }
                case "ready" -> {
                    synchronized (OnlineHost.this) {
                        boolean want = bool(msg, "ready", true);
                        if (want && g.deck == null) { sendJson(simple("deckError", "Pick your deck first.")); return; }
                        g.ready = want;
                        broadcastLobby();
                    }
                }
                case "chat" -> chat(msg);
                case "leave" -> {
                    synchronized (OnlineHost.this) {
                        if (!g.inGame) vacate(r, g, "left");
                        g.lobby = null;
                        forgetOldCodes(r);
                        broadcastLobby();
                    }
                    conn.close(1000, "left");
                }
                case "ping" -> sendJson(simple("pong", ""));
                case "precons" -> {   // for the page in a browser: a ready-made deck by name
                    JsonObject o = new JsonObject();
                    o.addProperty("type", "precons");
                    JsonArray names = new JsonArray();
                    if (r.commander) LiveGame.preconNames().forEach(names::add);
                    o.add("names", names);
                    sendJson(o);
                }
                default -> sendJson(simple("error", "unknown lobby message"));
            }
        }

        private void gameMessage(String type, JsonObject msg) {
            switch (type) {
                case "" -> {
                    JsonObject a = friendAnswer(msg);
                    if (guest != null && guest.decisionSince == 0 && ++unasked > MAX_UNASKED) return;   // nobody asked: never piles up in the game
                    if (guest != null) guest.decisionSince = 0;   // R15 live-friends: an answer
                    up.send(a.toString());
                }
                case "settings" -> settings(msg);
                case "resend" -> up.send("{\"type\":\"resend\"}");
                case "nudge", "takeBack", "aiPlay" -> { if (seatWords.take()) up.send("{\"type\":\"" + type + "\"}"); }   // 0.3.6
                case "join" -> {   // the table joins again on the same connection: only ever with its own seat token
                    JsonObject j = new JsonObject();
                    j.addProperty("type", "join");
                    j.addProperty("token", guest.token);
                    if (up.pageAsks) j.addProperty("asks", true);
                    up.send(j.toString());
                }
                case "lookup" -> { if (lookups.take()) lookup(msg); }
                case "chat" -> chat(msg);
                case "newGame" -> { Room r = room; if (r != null && r.moved && guest == r.me && r.overAt != 0) app.movedRematch(); }   // 0.3.8: at a table that moved, whoever's app runs it
                default -> { /* "newGame" and anything else: the host decides; dropped */ }
            }
        }

        private void chat(JsonObject msg) {
            if (!chats.take()) { sendJson(simple("lobby".equals(kind) ? "notice" : "info", "That was too fast: your last message was not sent. Wait a moment and send it again.")); return; }
            String says = str(msg, "text");
            synchronized (OnlineHost.this) {
                TableChat.Line l = goesOut(r, guest, says);
                if (l.text() != null) { addChat(r, guest.name, l.text()); return; }
                says = l.why();
            }
            sendJson(simple("lobby".equals(kind) ? "notice" : "info", says));
        }

        /** Settings the friend changed while the game runs on: End turn stopped, a loop stopped, stops, pace. Never lost: too many at once go together. */
        private void settings(JsonObject msg) {
            JsonObject s = friendStops(msg.has("smartStops") ? msg.get("smartStops") : null);
            if (s.size() == 0) return;
            synchronized (settingsRate) {
                if (laterStops == null && settingsRate.take()) { sendStops(s); return; }
                boolean waits = laterStops != null;
                if (!waits) laterStops = new JsonObject();
                for (Map.Entry<String, JsonElement> e : s.entrySet()) laterStops.add(e.getKey(), e.getValue());   // the newest of each counts
                if (waits) return;
            }
            later(300, "friend-settings", () -> { synchronized (settingsRate) { sendStops(laterStops); laterStops = null; } });
        }

        private void sendStops(JsonObject s) {
            JsonObject m = new JsonObject();
            m.addProperty("type", "settings");
            m.add("smartStops", s);
            up.send(m.toString());
        }

        /** A card's text by its exact name. The search for a near name takes the host's PC a second each: not for a friend. */
        private void lookup(JsonObject msg) {
            String name = str(msg, "name");
            JsonObject m = new JsonObject();
            if (LiveGame.forgeReady() && name.length() <= 200 && CardLookup.exactName(name) != null) {
                m.addProperty("type", "lookup");
                m.addProperty("name", name);
            } else {
                m.addProperty("type", "card");
                m.addProperty("found", false);
                m.addProperty("query", name.length() > 200 ? "" : name);
                m.add("suggestions", new JsonArray());
            }
            if (msg.has("ref") && msg.get("ref").isJsonPrimitive()) m.add("ref", msg.get("ref"));
            if (m.has("found")) sendJson(m); else up.send(m.toString());
        }

        void onClose() {
            r.sessions.remove(this);
            if ("copy".equals(kind)) r.sender.left(this);
            conn.over();
            if (up != null) up.close();
            if ("door".equals(kind)) synchronized (OnlineHost.this) { r.door.values().removeIf(v -> v.session == this); }
            Guest g = guest;
            if (g != null && "lobby".equals(kind)) {
                synchronized (OnlineHost.this) {
                    if (g.lobby == this) {
                        g.lobby = null;
                        g.awaySince = System.currentTimeMillis();
                        // before the game: a friend who closes the page keeps the seat for a reload (same key), but is no longer ready
                        if (!g.inGame) g.ready = false;
                        broadcastLobby();
                    }
                }
            }
        }
    }

    /**
     * What a friend may set at their own seat, each with its kind: b = yes/no, a = list, v = one value. The host's own ("pause") and
     * Watch the AI ("watch") are not in it. The full list of what a friend may send is in docs/MULTIPLAYER.md.
     */
    static final Map<String, Character> FRIEND_STOPS = friendStopKinds();

    private static Map<String, Character> friendStopKinds() {
        Map<String, Character> m = new java.util.HashMap<>();
        for (String k : List.of("enabled", "stopWhenTargeted", "stopWhenAttacked", "stopOnMassEffects", "stopBeforeMyTurn", "stopOnEveryOpponentSpell",
                "endTurnInterrupts", "hold", "resolveAll", "autoEndTurn", "stopToPlay", "loopStop", "endTurn", "packStack", "packCards")) m.put(k, 'b');
        for (String k : List.of("myStops", "theirStops", "yieldTo", "holdUp")) m.put(k, 'a');
        for (String k : List.of("aiPaceMs", "oppPace", "payMode", "animSpeed")) m.put(k, 'v');
        return m;
    }

    /** The settings a friend sent, only the ones above and only of the right kind: a wrong one would throw in the middle of the host's game. */
    static JsonObject friendStops(JsonElement sent) {
        JsonObject out = new JsonObject();
        if (sent == null || !sent.isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> e : sent.getAsJsonObject().entrySet()) {
            Character kind = FRIEND_STOPS.get(e.getKey());
            JsonElement v = e.getValue();
            if (kind == null) continue;
            boolean fits = kind == 'a' ? plainList(v) : v.isJsonPrimitive() && (kind == 'b') == v.getAsJsonPrimitive().isBoolean();
            if (fits && e.getKey().equals("aiPaceMs")) try { v.getAsInt(); } catch (RuntimeException x) { fits = false; }
            if (fits) out.add(e.getKey(), v);
        }
        return out;
    }

    private static boolean plainList(JsonElement e) {
        if (!e.isJsonArray() || e.getAsJsonArray().size() > 500) return false;
        for (JsonElement x : e.getAsJsonArray()) if (!x.isJsonPrimitive()) return false;
        return true;
    }

    /** A friend's answer as the game may read it: the answer itself unchanged (the game checks it), the settings in it as above. */
    static JsonObject friendAnswer(JsonObject msg) {
        JsonObject a = msg.deepCopy();
        for (String k : List.of("type", "gone", "pause", "watch", "standIn")) a.remove(k);
        if (a.has("concede") && !(a.get("concede").isJsonPrimitive() && a.getAsJsonPrimitive("concede").isBoolean())) a.remove("concede");
        for (String k : List.of("packStack", "packCards")) if (a.has(k) && !(a.get(k).isJsonPrimitive() && a.getAsJsonPrimitive(k).isBoolean())) a.remove(k);
        if (a.has("autoPass") && !plainList(a.get("autoPass"))) a.remove("autoPass");
        if (a.has("smartStops")) a.add("smartStops", friendStops(a.get("smartStops")));
        return a;
    }

    static void later(long ms, String name, Runnable what) {
        Thread t = new Thread(() -> {
            try { Thread.sleep(ms); } catch (InterruptedException e) { return; }
            what.run();
        }, name);
        t.setDaemon(true);
        t.start();
    }

    /** {"type":"deck","name","text","commanders":[...]} | {"type":"deck","precon":"Name"} | {"type":"deck","random":true}; "forAi":true = offered for an AI seat. */
    private void deck(Guest g, JsonObject msg) {
        Room r = room;
        if (r == null || g == null || !r.guests.containsValue(g)) return;
        if (!LiveGame.forgeReady()) { tell(g, keeps("The host's card database is still loading; try again in a few seconds.")); return; }
        Deck d;
        String legality = null;
        List<String> banned = List.of();
        try {
            if (msg.has("text")) {
                String text = str(msg, "text");
                if (text.length() > MAX_DECK_TEXT) throw new IllegalArgumentException("That deck list is too long (max " + MAX_DECK_TEXT / 1024 + " KB).");
                if (text.split("\n", -1).length > MAX_DECK_LINES) throw new IllegalArgumentException("That deck list has too many lines (max " + MAX_DECK_LINES + ").");
                JsonObject req = new JsonObject();
                req.addProperty("name", cleanDeckName(str(msg, "name")));
                req.addProperty("text", text);
                if (msg.has("commanders") && msg.get("commanders").isJsonArray()) {
                    JsonArray cs = new JsonArray();
                    for (JsonElement e : msg.getAsJsonArray("commanders")) {
                        if (cs.size() < 2 && e.isJsonPrimitive() && e.getAsString().length() <= 120) cs.add(e.getAsString());
                    }
                    req.add("commanders", cs);
                }
                DeckImport.Result res = TesterServer.parsePasted(req, r.commander);
                if (!res.ok() && res.problems().size() == 1 && res.problems().get(0).startsWith("no commander") && res.parsed() != null) {
                    // 0.3.6: a list copied without its headings: the page asks which card it is (it sends the list again with "commanders")
                    List<String> maybe = DeckImport.commanderOptions(res.parsed());
                    if (!maybe.isEmpty()) {
                        JsonObject e = simple("deckError", "Which card is your commander? The list doesn't say.");
                        JsonArray c = new JsonArray();
                        maybe.stream().limit(40).forEach(c::add);
                        e.add("commanders", c);
                        noDeck(g, msg);
                        tell(g, e);
                        return;
                    }
                }
                if (!res.ok()) {
                    List<String> p = res.problems().size() > 8 ? new ArrayList<>(res.problems().subList(0, 8)) : res.problems();
                    throw new IllegalArgumentException(String.join("; ", p) + (res.problems().size() > 8 ? "; ..." : ""));
                }
                d = res.deck();
                legality = res.legality();
            } else if (msg.has("precon")) {
                String n = str(msg, "precon");
                if (n.length() > 120 || n.contains("/") || n.contains("\\") || n.contains("..")) throw new IllegalArgumentException("Unknown precon.");
                JsonObject spec = new JsonObject();
                spec.addProperty("precon", n);
                d = app.resolveDeck(spec, r.commander, new Random(), g.name);
            } else if (bool(msg, "random", false)) {
                // 0.3.2: "random precon" never hands a friend a deck the lobby then refuses: 2 of 184 precons hold a card
                // now on the Commander banned list (Dockside Extortionist, Trade Secrets); without house rules those are
                // drawn again (the suite's online tests failed now and then on exactly that)
                Random rnd = new Random();
                d = app.resolveDeck(JsonParser.parseString("{\"random\":true}"), r.commander, rnd, g.name);
                for (int tries = 0; tries < 12 && !r.houseRules && !HouseRules.banned(r.commander ? "commander" : "constructed", d).isEmpty(); tries++)
                    d = app.resolveDeck(JsonParser.parseString("{\"random\":true}"), r.commander, rnd, g.name);
            } else {
                throw new IllegalArgumentException("Send a deck list, a precon name or random.");
            }
            int cards = d.getAllCardsInASinglePool().countAll();
            if (cards < 1 || cards > MAX_DECK_CARDS) throw new IllegalArgumentException("A deck needs 1 to " + MAX_DECK_CARDS + " cards (this one has " + cards + ").");
            // 2026-12-17 house rules: banned cards only when the host allows them; then legality leaves the banned list out
            banned = HouseRules.banned(r.commander ? "commander" : "constructed", d);
            if (!banned.isEmpty() && !r.houseRules) throw new IllegalArgumentException(HouseRules.guestRefusal(banned));
            if (legality == null && r.commander) legality = forge.deck.DeckFormat.Commander.getDeckConformanceProblem(d);
            if (r.strict && legality != null) throw new IllegalArgumentException("Not legal for this format: " + legality + " (the host only allows legal decks).");
        } catch (Exception e) {
            noDeck(g, msg);
            tell(g, simple("deckError", e.getMessage() == null ? e.toString() : e.getMessage()));
            return;
        }
        if (bool(msg, "forAi", false)) {   // 0.3.6: for an AI seat: their own deck and "ready" stay as they are
            synchronized (this) {
                g.offer = d;
                tell(g, simple("deckOffered", d.getName()));
                broadcastLobby();
            }
            return;
        }
        JsonObject strong = r.commander ? strength(d) : null;
        synchronized (this) {
            g.deck = d;
            g.bracket = strong == null ? 0 : strong.get("bracket").getAsInt();
            g.why = "";
            if (strong != null) for (JsonElement e : strong.getAsJsonArray("reasons")) if (g.why.length() < 160) g.why += (g.why.isEmpty() ? "" : " \u00b7 ") + e.getAsString();
            g.deckName = d.getName();
            g.ownDeck = msg.has("text");
            g.commander = commanderNames(d);
            g.legality = legality;
            g.bannedNote = banned.isEmpty() ? null : HouseRules.warning(banned);
            g.ready = false;
            JsonObject ok = new JsonObject();
            ok.addProperty("type", "deckOk");
            ok.addProperty("name", g.deckName);
            if (g.commander != null) ok.addProperty("commander", g.commander);
            ok.addProperty("cards", d.getAllCardsInASinglePool().countAll());
            if (legality != null) ok.addProperty("legality", legality);
            if (g.bannedNote != null) ok.addProperty("banned", g.bannedNote);   // 2026-12-17
            tell(g, ok);
            broadcastLobby();
        }
    }

    /** They sent another deck and it was refused: the seat has none until they choose, or it would play the old one, and the host saw "Ready" with it. */
    private synchronized void noDeck(Guest g, JsonObject msg) {
        if (bool(msg, "forAi", false) || g.inGame || g.deck == null) return;
        g.deck = null; g.deckName = null; g.commander = null; g.legality = null; g.bannedNote = null;
        g.ready = false;
        broadcastLobby();
    }

    /** "Not now": nothing was looked at, the deck they have stays. */
    private static JsonObject keeps(String text) { JsonObject o = simple("deckError", text); o.addProperty("keeps", true); return o; }

    /** Friends' decks are checked one after the other, away from the connections. */
    private final java.util.concurrent.ExecutorService deckCheck = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "friend-decks");
        t.setDaemon(true);
        return t;
    });

    private static void tell(Guest g, JsonObject m) {
        Session l = g.lobby;   // (gone while their deck was checked: nobody to tell)
        if (l != null) l.sendJson(m);
    }

    /** R15 live-friends: "0.2.1" style, at most 40 characters, nothing else. */
    static String cleanVersion(String raw) {
        String v = raw == null ? "" : raw.replaceAll("[^0-9A-Za-z.\\-+]", "");
        return v.length() > 40 ? v.substring(0, 40) : v;
    }

    /**
     * R15 live-friends (M3): null when this friend's Proliferate can play with ours, else the friendly refusal. The hello's
     * "v" is the guest protocol (old friends send 1); "app" its app version, only quoted in the message.
     */
    static String versionMismatch(JsonObject hello) {
        int v = 1;
        try { if (hello.has("v")) v = hello.get("v").getAsInt(); } catch (RuntimeException e) { v = -1; }
        if (v == PROTOCOL) return null;
        String theirs = cleanVersion(str(hello, "app")), ours = Release.current();
        String yours = theirs.isEmpty() ? "" : " (" + theirs + ")", host = ours.isEmpty() ? "" : " (" + ours + ")";
        return v < PROTOCOL
                ? "Your Proliferate" + yours + " is older than your host's" + host + ", so you can't play together. Update Proliferate, then join again."
                : "Your host's Proliferate" + host + " is older than yours" + yours + ", so you can't play together. Ask your host to update, then join again.";
    }

    static String cleanDeckName(String raw) {
        String n = raw == null ? "" : raw.replaceAll("[\\p{Cntrl}<>\"`\\\\/]", "").trim();
        if (n.length() > 60) n = n.substring(0, 60).trim();
        return n.isEmpty() ? "Friend's deck" : n;
    }

    // ------------------------------------------------------------------ the friend's seat: a local connection to the game

    /** Forwards a friend's table to the game's own WebSocket (127.0.0.1:wsPort) and back. */
    final class Upstream implements Net.WsListener {
        final Session s;
        private Net.WebSocket ws;
        private final List<String> early = new ArrayList<>();
        private CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
        private volatile boolean closed, pageAsks;

        Upstream(Session s) { this.s = s; }

        /** asks = this page knows the AI at its seat and asks for the seat itself. */
        void open(String token, boolean asks) {
            pageAsks = asks;
            JsonObject j = new JsonObject();
            if (asks) j.addProperty("asks", true);
            j.addProperty("type", "join");
            j.addProperty("token", token);
            synchronized (this) { early.add(0, j.toString()); }
            connect(1);
        }

        /** R15 coordinator: a busy PC can drop one loopback connect; try three times, a second apart, before giving up. */
        private void connect(int attempt) {
            http.webSocket(URI.create("ws://127.0.0.1:" + app.wsPort() + "/"), Duration.ofSeconds(5), this)
                    .whenComplete((w, e) -> {
                        if (e != null && attempt < 3 && !closed) {
                            Thread retry = new Thread(() -> {   // R21 android: was CompletableFuture.delayedExecutor (Android 12+ only)
                                try { Thread.sleep(1000); } catch (InterruptedException ie) { return; }
                                connect(attempt + 1);
                            }, "friend-retry");
                            retry.setDaemon(true);
                            retry.start();
                            return;
                        }
                        if (e != null) {
                            // 0.3.6: no "error" before it: a page that was just reloaded throws its ticket away at one. The close makes it try again.
                            System.err.println("Online: the game doesn't take " + (s.guest == null ? "a friend" : s.guest.name) + "'s line: " + e);
                            s.conn.close(1011, "game unreachable");
                            return;
                        }
                        List<String> q;
                        synchronized (this) {
                            ws = w;
                            q = new ArrayList<>(early);
                            early.clear();
                        }
                        if (closed) { w.abort(); return; }
                        for (String t : q) send(t);
                    });
        }

        void send(String text) {
            synchronized (this) {
                if (ws == null) {   // still connecting: kept in order; far too many: the page joins again, nothing goes missing without a word
                    if (early.size() < 500) early.add(text); else s.conn.close(1013, "try again");
                    return;
                }
                Net.WebSocket w = ws;
                chain = chain.thenCompose(v -> w.sendText(text, true)).exceptionally(t -> null);
            }
        }

        void close() {
            closed = true;
            Net.WebSocket w;
            synchronized (this) { w = ws; }
            if (w == null) return;
            synchronized (this) {
                chain = chain.thenCompose(v -> w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "friend left")).exceptionally(t -> { w.abort(); return null; });
            }
        }

        @Override
        public void onText(Net.WebSocket w, String t) {   // R21 android: whole messages (Net joins the fragments)
            {
                Guest g = s.guest;   // R15 live-friends (M4): the game now waits for this friend's answer (cheap prefix test)
                if (g != null && t.startsWith("{\"type\":\"decision\"")) { s.unasked = 0; if (g.decisionSince == 0) g.decisionSince = System.currentTimeMillis(); }
                else if (g != null && t.startsWith("{\"type\":\"gameOver\"")) g.decisionSince = 0;
                if (g != null && t.startsWith("{\"type\":\"welcome\"")) {   // the page keeps the token in it: its own ticket, not the game's
                    JsonObject m = JsonParser.parseString(t).getAsJsonObject();
                    m.addProperty("token", g.ticket);
                    s.conn.send(m.toString());
                    JsonObject h = s.r.sender.heirs();   // 0.3.8: the news about it may have passed this welcome on the way
                    if (h != null) s.sendJson(h);
                    return;
                }
                s.conn.send(t);
            }
        }

        @Override
        public void onClose(Net.WebSocket w, int code, String reason) {
            if (!closed) s.conn.close(code, reason);
        }

        @Override
        public void onError(Net.WebSocket w, Throwable error) {
            if (closed) return;
            System.err.println("Online: the line between " + (s.guest == null ? "a friend" : s.guest.name) + " and the game broke: " + error);
            s.conn.close(1011, "game connection lost");
        }
    }

    // ------------------------------------------------------------------ home network: a listener for friends only

    private final Map<String, Integer> perIp = new ConcurrentHashMap<>(), socketsPerIp = new ConcurrentHashMap<>();
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>(), fileRequests = new ConcurrentHashMap<>();
    private final Map<String, Long> blockedUntil = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger guestConns = new java.util.concurrent.atomic.AtomicInteger();

    /** Rate limit for game/lobby socket attempts (WebSocket upgrades) per address. False = refuse. */
    boolean allowAttempt(String ip) {
        return !blocked(ip) && withinRate(attempts, ip, 120);   // at most 120 socket attempts a minute from one address
    }

    /**
     * R15 live-friends: any connection (file requests included). Each static file is its own connection (no keep-alive),
     * and the table alone is ~26 modules plus styles and pictures, so the old 30-a-minute limit for every connection made
     * a plain-browser friend's table fail to load (an empty screen) right when the game started.
     */
    boolean allowConnection(String ip) {
        sweepLimits();
        return !blocked(ip) && withinRate(fileRequests, ip, 600);
    }

    /**
     * R16 upnp: with the port open to the internet, scanners from thousands of addresses reach it; the per-address
     * entries were never forgotten. Once a minute, entries with nothing in the last minute (and ended blocks) go.
     */
    private volatile long lastSweep = System.currentTimeMillis();
    void sweepLimits() {
        long now = System.currentTimeMillis();
        if (now - lastSweep < 60_000) return;
        lastSweep = now;
        sweepAt(now);
    }

    /** Forget per-address entries idle at time now (tests pass a later time). */
    void sweepAt(long now) {
        blockedUntil.values().removeIf(t -> t < now);
        for (Map<String, Deque<Long>> m : List.of(attempts, fileRequests)) {
            m.entrySet().removeIf(e -> { Deque<Long> d = e.getValue(); synchronized (d) { return d.isEmpty() || now - d.peekLast() > 60_000; } });
        }
        if (wrongCodes.size() > 10_000) wrongCodes.clear();
    }

    /** Test hook: entries kept for the per-address limits. */
    int limitEntries() { return attempts.size() + fileRequests.size() + blockedUntil.size() + wrongCodes.size(); }

    boolean blocked(String ip) {
        Long until = blockedUntil.get(ip);
        return until != null && until > System.currentTimeMillis();
    }

    private static boolean withinRate(Map<String, Deque<Long>> map, String ip, int perMinute) {
        Deque<Long> d = map.computeIfAbsent(ip, k -> new ArrayDeque<>());
        long now = System.currentTimeMillis();
        synchronized (d) {
            while (!d.isEmpty() && now - d.peekFirst() > 60_000) d.removeFirst();
            if (d.size() >= perMinute) return false;   // (a refused one is not counted: who keeps trying gets in again)
            d.addLast(now);
            return true;
        }
    }

    private final Map<String, Integer> wrongCodes = new ConcurrentHashMap<>();

    void wrongCode(String ip) {
        int n = wrongCodes.merge(ip, 1, Integer::sum);
        if (n >= 10) {   // ten wrong room codes: that address waits 10 minutes
            blockedUntil.put(ip, System.currentTimeMillis() + 10 * 60_000);
            wrongCodes.remove(ip);
        }
    }

    final class LanListener {
        final Room r;
        EventLoopGroup boss, workers;
        io.netty.channel.Channel server;

        LanListener(Room r) { this.r = r; }

        void start() throws Exception {
            boss = new NioEventLoopGroup(1);
            workers = new NioEventLoopGroup(2);
            try {
                server = new ServerBootstrap().group(boss, workers).channel(NioServerSocketChannel.class)
                        .childHandler(new ChannelInitializer<SocketChannel>() {
                            @Override
                            protected void initChannel(SocketChannel ch) {
                                ch.pipeline().addLast(new HttpServerCodec(4096, 8192, 8192),
                                        new HttpObjectAggregator(16 * 1024),
                                        new GateHandler(r));
                                // R15 wire: permessage-deflate when the friend's browser asks for it (WireSize); inbound
                                // messages stay limited to MAX_FRAME after inflating
                                if (WireSize.DEFLATE) ch.pipeline().addLast(WireSize.deflateHandler(MAX_FRAME));
                                ch.pipeline().addLast(new WebSocketServerProtocolHandler("/", null, WireSize.DEFLATE, MAX_FRAME),
                                        new WebSocketFrameAggregator(MAX_FRAME),
                                        new GuestFrameHandler(r));
                            }
                        }).bind(new InetSocketAddress(bind, lanPort)).sync().channel();
            } catch (Exception e) {
                stop();
                throw e;
            }
        }

        void stop() {
            if (server != null) server.close();
            if (boss != null) boss.shutdownGracefully();
            if (workers != null) workers.shutdownGracefully();
        }
    }

    /**
     * R16 upnp (security): an internet-facing port must not let idle sockets pile up. A connection has HANDSHAKE_SECONDS
     * to send its request (a slowloris that trickles headers is cut), and a friend's socket has FIRST_MESSAGE_SECONDS to
     * say hello or join after the WebSocket opened.
     */
    static int HANDSHAKE_SECONDS = 10, FIRST_MESSAGE_SECONDS = 30;
    private static final io.netty.util.AttributeKey<Boolean> UPGRADED = io.netty.util.AttributeKey.valueOf("proliferate.upgraded");

    private static String ipOf(ChannelHandlerContext ctx) {
        var a = ctx.channel().remoteAddress();
        return a instanceof InetSocketAddress i && i.getAddress() != null ? i.getAddress().getHostAddress() : "?";
    }

    /** Lets through only "GET /r/<room code>" WebSocket upgrades; plain GETs may load the static table files. */
    private final class GateHandler extends SimpleChannelInboundHandler<FullHttpRequest> {
        final Room r;
        boolean counted;

        GateHandler(Room r) { super(false); this.r = r; }

        @Override
        public void channelActive(ChannelHandlerContext ctx) throws Exception {
            String ip = ipOf(ctx);
            if (!allowConnection(ip) || guestConns.get() >= MAX_GUEST_CONNS || perIp.getOrDefault(ip, 0) >= MAX_CONNS_PER_IP) {
                ctx.close();
                return;
            }
            counted = true;
            guestConns.incrementAndGet();
            perIp.merge(ip, 1, Integer::sum);
            // R16 upnp: no request (or no finished WebSocket handshake) in time: closed
            ctx.executor().schedule(() -> { if (ctx.channel().isActive() && !Boolean.TRUE.equals(ctx.channel().attr(UPGRADED).get())) ctx.close(); },
                    HANDSHAKE_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
            super.channelActive(ctx);
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            if (counted) {
                counted = false;
                guestConns.decrementAndGet();
                perIp.computeIfPresent(ipOf(ctx), (k, v) -> v <= 1 ? null : v - 1);
            }
            super.channelInactive(ctx);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, FullHttpRequest req) throws Exception {
            String path = req.uri().replaceAll("[?#].*", "");
            boolean upgrade = "websocket".equalsIgnoreCase(req.headers().get("Upgrade"));
            String code = path.matches("/r/[A-Za-z0-9]{4,12}/?") ? path.replaceAll("^/r/|/$", "") : null;
            boolean codeOk = code != null && room == r && r.knows(code);
            if (upgrade) {
                if (!allowAttempt(ipOf(ctx)) || socketsPerIp.getOrDefault(ipOf(ctx), 0) >= MAX_SOCKETS_PER_IP) {   // R15 live-friends: the strict limit is for sockets only
                    req.release();
                    respond(ctx, HttpResponseStatus.TOO_MANY_REQUESTS, "text/plain; charset=utf-8", "Slow down.".getBytes(StandardCharsets.UTF_8), false);
                    return;
                }
                if (!codeOk) {
                    wrongCode(ipOf(ctx));
                    req.release();
                    respond(ctx, HttpResponseStatus.NOT_FOUND, "text/plain; charset=utf-8", "No such room.".getBytes(StandardCharsets.UTF_8), false);
                    return;
                }
                req.setUri("/");
                ctx.fireChannelRead(req);   // the WebSocket handshake
                return;
            }
            try {
                if (!req.method().name().equals("GET") && !req.method().name().equals("HEAD")) {
                    respond(ctx, HttpResponseStatus.METHOD_NOT_ALLOWED, "text/plain", new byte[0], false);
                } else if (code != null) {
                    if (!codeOk) { wrongCode(ipOf(ctx)); respond(ctx, HttpResponseStatus.NOT_FOUND, "text/html; charset=utf-8", NO_ROOM.getBytes(StandardCharsets.UTF_8), false); }
                    else serveStatic(ctx, "join.html");
                } else if (path.startsWith("/app/")) {
                    serveStatic(ctx, path.substring("/app/".length()));
                } else if (path.equals("/pic")) {
                    respond(ctx, HttpResponseStatus.NO_CONTENT, "image/jpeg", new byte[0], true);   // friends' pictures come from Scryfall
                } else {
                    respond(ctx, HttpResponseStatus.NOT_FOUND, "text/plain; charset=utf-8", "Not found.".getBytes(StandardCharsets.UTF_8), false);
                }
            } finally {
                req.release();
            }
        }
    }

    /** 0.3.6: what a friend reads who opens the link of a room that is not there (any more). */
    static final String NO_ROOM = "<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width, initial-scale=1\"><title>No room here</title>"
            + "<body style=\"margin:0;min-height:100vh;display:grid;place-items:center;background:#0d1322;color:#e8edf8;font:17px/1.55 system-ui,sans-serif\"><main style=\"max-width:440px;padding:24px\">"
            + "<h1 style=\"font-size:25px;margin:0 0 10px;color:#f4b860\">No room here</h1><p>There is no room with this code. Your friend may have closed it or made a new link.</p><p>Ask them for the link again.</p></main></body></html>";

    /** Static files a friend's plain browser needs for the table; nothing else from the app folder. */
    static boolean staticAllowed(String rel) {
        if (rel.isEmpty() || rel.contains("..") || rel.contains("\\") || rel.contains(":") || rel.contains("\0") || rel.contains("//")) return false;
        if (rel.startsWith("table/fixtures/") || rel.equals("table/standalone.html")) return false;
        return rel.equals("join.html") || rel.equals("app.css") || rel.equals("online.css")
                || rel.startsWith("table/") || rel.startsWith("common/") || rel.startsWith("assets/");
    }

    private void serveStatic(ChannelHandlerContext ctx, String rel) throws IOException {
        Path root = app.appDir();
        Path f = root.resolve(rel).normalize();
        if (!staticAllowed(rel) || !f.startsWith(root) || !Files.isRegularFile(f)) {
            respond(ctx, HttpResponseStatus.NOT_FOUND, "text/plain; charset=utf-8", "Not found.".getBytes(StandardCharsets.UTF_8), false);
            return;
        }
        String type = AppServer.type(f.getFileName().toString());
        boolean audio = type.startsWith("audio/");
        respond(ctx, HttpResponseStatus.OK, type, Files.readAllBytes(f), audio);
    }

    private static void respond(ChannelHandlerContext ctx, HttpResponseStatus status, String type, byte[] body, boolean cache) {
        FullHttpResponse resp = new DefaultFullHttpResponse(HttpVersion.HTTP_1_1, status, Unpooled.wrappedBuffer(body));
        resp.headers().set("Content-Type", type);
        resp.headers().set("Content-Length", body.length);
        resp.headers().set("Cache-Control", cache ? "max-age=3600" : "no-store");
        resp.headers().set("X-Content-Type-Options", "nosniff");
        resp.headers().set("Referrer-Policy", "no-referrer");
        // R15 live-friends: say that the connection closes after this answer; without it a client could reuse the
        // closing connection for its next request (seen: an online test request that never got an answer)
        resp.headers().set("Connection", "close");
        ctx.writeAndFlush(resp).addListener(ChannelFutureListener.CLOSE);
    }

    /** A friend's WebSocket on the home-network listener. */
    private final class GuestFrameHandler extends SimpleChannelInboundHandler<WebSocketFrame> {
        final Room r;
        Session session;

        GuestFrameHandler(Room r) { this.r = r; }

        @Override
        public void userEventTriggered(ChannelHandlerContext ctx, Object evt) throws Exception {
            if (evt instanceof WebSocketServerProtocolHandler.HandshakeComplete) {
                io.netty.channel.Channel ch = ctx.channel();
                String ip = ipOf(ctx);
                session = new Session(new Conn() {
                    @Override public void send(String text) { if (ch.isActive()) { WireSize.noteSize("friend (home network)", text); ch.writeAndFlush(new TextWebSocketFrame(text)); } }   // R15 wire
                    @Override public void close(int code, String reason) {
                        if (!ch.isActive()) return;
                        int c = code == 1005 || code == 1006 || code < 1000 ? 1000 : code;
                        ch.writeAndFlush(new CloseWebSocketFrame(c, reason == null ? "" : reason)).addListener(ChannelFutureListener.CLOSE);
                    }
                    @Override public void cut() { ch.close(); }   // (a close frame would wait for a dead line)
                    @Override public String via() { return viaFor(ip); }   // R16 upnp: "internet" for a friend through the router
                    @Override public String address() { return ip; }
                }, r);
                // R16 upnp: the socket is open; it must say hello (lobby) or join (table) soon
                ch.attr(UPGRADED).set(true);
                socketsPerIp.merge(ip, 1, Integer::sum);
                Session s0 = session;
                ctx.executor().schedule(() -> { if (ch.isActive() && s0.kind == null) ch.close(); }, FIRST_MESSAGE_SECONDS, java.util.concurrent.TimeUnit.SECONDS);
            }
            super.userEventTriggered(ctx, evt);
        }

        @Override
        protected void channelRead0(ChannelHandlerContext ctx, WebSocketFrame frame) {
            if (!(frame instanceof TextWebSocketFrame t)) { ctx.close(); return; }
            if (session != null) session.onText(t.text());
        }

        @Override
        public void channelInactive(ChannelHandlerContext ctx) throws Exception {
            if (session != null) {
                socketsPerIp.computeIfPresent(ipOf(ctx), (k, v) -> v <= 1 ? null : v - 1);
                session.onClose();
            }
            session = null;
            super.channelInactive(ctx);
        }

        @Override
        public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
            ctx.close();   // too big, bad frame, broken connection: the friend's table reconnects
        }
    }

    // ------------------------------------------------------------------ online: the outgoing link to the relay

    /**
     * The host's link to the relay (tools/relay/Relay.java, docs/MULTIPLAYER.md). Text frames, first letter = kind:
     *   host -> relay  "H<room>:<key>" register (the key lets the same host take its room back after a drop),
     *                  "M<id>:<text>" to friend id, "C<id>:<code>:<reason>" close friend id
     *   relay -> host  "K<room>" registered, "E<reason>" refused (e.g. "Etaken"), "O<id>" a friend connected,
     *                  "M<id>:<text>" from friend id, "C<id>" friend id left
     *                  "P" both ways (0.3.6): are you still there?
     * The relay only forwards; it stores nothing. A dropped link is retried with growing pauses while hosting; the room keeps its code,
     * and no friend's time to come back runs out meanwhile.
     */
    static long PING_MS = 5_000;

    /** No link to the relay, in words. 429 and 5xx: it is there but takes nobody (say its requests of the day are used up). */
    static String noRelay(String why) {
        return why.matches("(?s).*(?i:status|response)\\D*(429|5\\d\\d)\\b.*") ? "The online rooms are too busy right now. It is tried again by itself. Friends on your home network can still join."
                : "Could not reach the relay (" + why + ").";
    }

    final class RelayLink implements Net.WsListener {
        final Room r;
        final String base;
        volatile String code;   // 0.3.6: each link stands for one code
        private volatile String status = "off";
        private volatile boolean down;
        private volatile Net.WebSocket ws;
        private CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
        private final Map<Integer, Session> sessions = new ConcurrentHashMap<>();
        private volatile boolean closed;
        /** R15 live-friends: the relay refused this room for good (traffic limit, too many rooms): no more retries. */
        private volatile boolean refused;
        private int backoff = 1;
        private volatile boolean blip;   // 0.3.6: a link that was fine broke: the first try comes at once
        private volatile long openedAt;
        private volatile long heardAt;
        private volatile boolean answersPings;   // (an older relay says nothing to "P")
        private volatile boolean binary;   // 0.3.6: this relay passes packed messages on (it says so when it opens the room)

        RelayLink(Room r, String base, String code) { this.r = r; this.base = base; this.code = code; }

        /** What the host's screen says about Online: the newest code's link. */
        private void say(String now, String error) {
            status = now;
            if (r.relay != this) return;
            boolean other = !now.equals(r.relayStatus);
            r.relayStatus = now;
            r.relayError = error;
            if (other && r.open) later(0, "open-table", OnlineHost.this::syncTable);   // (not here: this thread may not wait for a lock)
        }

        /** Friends come in by two links after "New code": the time of whoever is away stands still while one of them is down. */
        private void linkDown(boolean is) {
            down = is;
            boolean any = r.relay != null && r.relay.down;
            for (RelayLink o : r.oldRelays) any |= o.down;
            app.linkDown(any || is);
        }

        /** 0.3.6: heard of lately? (Else the friends' silence is the link's.) */
        boolean alive(long now) { return ws != null && (!answersPings || now - heardAt < PING_MS + 3_000); }

        void connect() {
            if (closed) return;
            say("connecting", r.relayError);
            http.webSocket(URI.create(base + "/host"), Duration.ofSeconds(10), this)
                    .whenComplete((w, e) -> {
                        if (e != null) {
                            say("error", noRelay(rootCause(e)));
                            retry();
                        }
                    });
        }

        private String rootCause(Throwable e) {
            Throwable t = e;
            while (t.getCause() != null) t = t.getCause();
            return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
        }

        private void retry() {
            if (closed || refused || room != r) { if (ticket != null) no(5); return; }
            boolean quick = blip;   // (once: the relay keeps the friends' links for a few seconds, so they notice next to nothing)
            blip = false;
            int wait = quick ? 0 : backoff;
            if (!quick) backoff = Math.min(5, backoff * 2);   // (friends wait for the host: it was 15 s)
            Thread t = new Thread(() -> {
                try { Thread.sleep(wait * 1000L + rnd.nextInt(500)); } catch (InterruptedException ie) { return; }   // (not all rooms at once after a restart)
                connect();
            }, "relay-retry");
            t.setDaemon(true);
            t.start();
        }

        void send(String text) {
            Net.WebSocket w = ws;
            if (w == null) return;
            synchronized (this) {
                chain = chain.thenCompose(v -> w.sendText(text, true)).exceptionally(t -> null);
            }
        }

        private void send(byte[] data) {
            Net.WebSocket w = ws;
            if (w == null) return;
            synchronized (this) {
                chain = chain.thenCompose(v -> w.sendBinary(data)).exceptionally(t -> null);
            }
        }

        /** The relay doesn't give this app the room (now). */
        private void no(int seconds) {
            if (ticket == null || closed) return;
            closed = true;
            Net.WebSocket w = ws;
            if (w != null) w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "no");
            refusedFor.accept(seconds);
        }

        void close() {
            closed = true;
            linkDown(false);
            for (Session s : sessions.values()) s.onClose();
            sessions.clear();
            Net.WebSocket w = ws;
            if (w != null) synchronized (this) { chain = chain.thenCompose(v -> w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "closed")).exceptionally(t -> { w.abort(); return null; }); }
        }

        @Override
        public void onOpen(Net.WebSocket w) {
            openedAt = System.currentTimeMillis();
            ws = w;
            synchronized (this) { chain = CompletableFuture.completedFuture(null); }   // (what the last link never got out must not hold this one up)
            heardAt = System.currentTimeMillis();
            binary = false;
            register();
            watch(w);
        }

        /** ":b" asks whether this relay takes binary messages; an older one takes it for a part of the key. */
        private void register() { send("H" + code + ":" + r.key + (ticket != null ? ":x" + ticket : HostSwitch.on() && !plain ? ":w" : "") + ":b"); }
        private volatile boolean plain;   // this room is known here by its key alone (the relay went back to one from before host switching)

        /** 0.3.8 host switching: hands = this relay gives the room to a friend's app when the host is gone. ticket = this is such an app, asking for it. */
        volatile boolean hands, registered;
        volatile String ticket;
        java.util.function.IntConsumer refusedFor;   // (seconds to wait, 0 = no)
        Runnable taken;

        static final long SILENT_MS = 3_500;   // (a slow line, or one that stops for 3 seconds, must not hold up anybody)
        volatile int asked;   // how often, for the tests
        private volatile long askedAt;   // the question "are you there?" that has no answer yet
        private volatile boolean more;
        /** Behind something that must not get lost: the relay's answer says that it has it too. (A line that dies silently is noticed only after 20 seconds otherwise.) */
        void ask() {
            if (!answersPings || ws == null) return;
            if (askedAt != 0) { more = true; return; }
            more = false;
            askedAt = System.currentTimeMillis();
            asked++;
            send("P");
        }
        boolean silent() { long at = askedAt; return at != 0 && System.currentTimeMillis() - at > SILENT_MS; }
        boolean has(Session s) { return sessions.containsValue(s); }

        boolean say(String word) {
            if (!hands || ws == null || !"ready".equals(status)) return false;
            if (word.equals("V")) refused = true;   // (never back by itself: the room is somebody else's from now on)
            send(word);
            return true;
        }

        /** The PC slept, or its Wi-Fi changed: the link is dead and nothing says so for minutes. Asked now and then, a silent one is replaced. */
        private void watch(Net.WebSocket w) {
            Thread t = new Thread(() -> {
                while (ws == w && !closed) {
                    try { Thread.sleep(PING_MS); } catch (InterruptedException e) { return; }
                    if (ws != w || closed) return;
                    if ((answersPings || !"ready".equals(status)) && System.currentTimeMillis() - heardAt > 4 * PING_MS) {
                        try { w.abort(); } catch (RuntimeException e) { /* gone */ }
                        lost(w, "no answer");
                        return;
                    }
                    send("P");
                }
            }, "relay-watch");
            t.setDaemon(true);
            t.start();
        }

        @Override
        public void onText(Net.WebSocket w, String t) {   // R21 android: whole messages (Net joins the fragments)
            if (w != ws) return;
            heardAt = System.currentTimeMillis();
            if (t.equals("P")) { answersPings = true; askedAt = 0; if (more) ask(); return; }
            try { handle(t); } catch (RuntimeException e) { System.err.println("Online: relay message failed: " + e); }
        }

        private void handle(String t) {
            if (t.isEmpty()) return;
            char k = t.charAt(0);
            String rest = t.substring(1);
            switch (k) {
                case 'K' -> {
                    hands = rest.matches(".*:w\\d+(:b)?");
                    registered = true;
                    if (ticket != null) {
                        if (!hands) { no(0); return; }
                        ticket = null;
                        taken.run();
                    }
                    if (HostSwitch.on()) { r.relayKey = hands || plain ? r.key : r.key + ":w"; r.sender.again(); }
                    binary = rest.endsWith(":b"); say("ready", null); backoff = 1; linkDown(false); System.err.println("Online: room " + code + " is open on the relay"); }
                case 'E' -> {
                    if (ticket != null) { System.err.println("[copy] the relay says no: " + rest); int s = 0; if (rest.startsWith("wait:")) try { s = Integer.parseInt(rest.substring(5).replaceAll("\\D.*", "")); } catch (NumberFormatException e) { s = 30; } no(s); return; }
                    if (rest.startsWith("moved")) { r.movedOn = true; refused = true; linkDown(false); later(0, "room-moved", () -> movedAway(r)); return; }
                    boolean otherWay = rest.startsWith("taken") && registered && !plain;   // (such a relay takes ":w" for a part of the key: the next try says it the other way, before the room gets a new code)
                    if (rest.startsWith("taken") && registered) plain = otherWay;
                    if (rest.startsWith("taken") && !otherWay) {
                        synchronized (OnlineHost.this) {
                            if (r.relay == this && r.guests.values().stream().noneMatch(g -> g.code.equalsIgnoreCase(code))) {   // nobody has the code yet: take another one
                                r.code = code = newCode();
                                register();
                                broadcastLobby();
                                return;
                            }
                        }
                    }
                    // R15 live-friends: the relay's traffic budget (M5) and other refusals in plain words
                    if (rest.startsWith("limit") || rest.startsWith("toomany")) refused = true;
                    say("error", rest.startsWith("limit") ? "The online relay's traffic limit for this room was reached, so online play stopped. Friends on your home network can still join; for online play, open a new room later."
                            : rest.startsWith("toomany") ? "The online relay allows only a few rooms from one internet address at a time. Close another room, then open this one again."
                            : rest.startsWith("full") ? "The online relay is full right now; it tries again by itself."
                            : rest.startsWith("taken") ? "The relay still has another link for this room's code; it tries again by itself."
                            : "The relay refused the room: " + rest);
                    if (refused) linkDown(false);
                }
                case 'O' -> {
                    int id = Integer.parseInt(rest.trim());
                    Session s = new Session(new Conn() {
                        private volatile FriendPack pack;
                        @Override public void send(String text) {
                            FriendPack p = pack;
                            if (p == null || text.equals(FriendPulse.BEAT)) { RelayLink.this.send("M" + id + ":" + WireSize.fitForRelay(text)); return; }   // R15 wire: never over the relay's 2 MB frame limit
                            synchronized (p) {   // (packed and sent in the same order)
                                byte[] b = p.pack("M" + id + ":", WireSize.fitForPage(text));
                                if (b != null) RelayLink.this.send(b);
                            }
                        }
                        @Override public void pack() { if (binary && pack == null) pack = new FriendPack(); }
                        @Override public void over() { if (pack != null) pack.end(); }
                        @Override public void close(int code, String reason) {
                            Session was = sessions.remove(id);
                            if (was == null) return;
                            int c = code == 1005 || code == 1006 || code < 1000 ? 1000 : code;
                            RelayLink.this.send("C" + id + ":" + c + ":" + (reason == null ? "" : reason.replace(':', ' ')));
                            was.onClose();   // 0.3.6: the relay says nothing more about it: the seat stayed "connected", with no time running
                        }
                        @Override public String via() { return "online"; }
                        @Override public String address() { return "relay"; }
                    }, r);
                    sessions.put(id, s);
                }
                case 'M' -> {
                    int c = rest.indexOf(':');
                    if (c < 0) return;
                    Session s = sessions.get(Integer.parseInt(rest.substring(0, c)));
                    if (s != null) s.onText(rest.substring(c + 1));
                }
                case 'C' -> {
                    int c = rest.indexOf(':');
                    Session s = sessions.remove(Integer.parseInt(c < 0 ? rest.trim() : rest.substring(0, c)));
                    if (s != null) s.onClose();
                }
                default -> { /* unknown: ignore (newer relay) */ }
            }
        }

        @Override
        public void onClose(Net.WebSocket w, int code, String reason) {
            lost(w, "the relay closed the link, " + code + (reason == null || reason.isEmpty() ? "" : ": " + reason));
        }

        @Override
        public void onError(Net.WebSocket w, Throwable error) {
            lost(w, rootCause(error));
        }

        private void lost(Net.WebSocket w, String why) {
            synchronized (this) {
                if (ws != w) return;   // (said twice)
                ws = null;
                askedAt = 0;
            }
            // (into the log: a line that drops now and then can only be explained with this)
            if (!closed) System.err.println("Online: room " + code + " lost its link to the relay (" + why + "), last heard " + (System.currentTimeMillis() - heardAt) + " ms ago, open " + (System.currentTimeMillis() - openedAt) / 1000 + " s");
            if (!closed && !refused) linkDown(true);
            for (Session s : sessions.values()) s.onClose();
            sessions.clear();
            if (closed || refused) return;   // R15 live-friends: a refusal keeps its message
            blip = "ready".equals(status) && System.currentTimeMillis() - openedAt > 5_000;
            say("connecting", "Reconnecting to the relay (" + why + ")...");
            retry();
        }
    }
}
