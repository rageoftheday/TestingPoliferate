// Proliferate bridge. Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.SecureRandom;
import java.security.Signature;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Play with friends: the friends list and open tables (docs/MULTIPLAYER.md "Friends list and open tables"; the relay's side is
 * the relay's side).
 *
 * Who you are is a secret key this app makes for itself the first time Play with friends is opened. It stays in one file in the app's data
 * folder and is never sent, shown or logged; the relay gets the public half and, for each connection, a signature on its fresh question.
 * The friend code is a fingerprint of the public half. The list of friends is kept here only; the relay hears it while the line is open.
 * In a room the key speaks for itself too: whoever joins signs the room's code and the number of this join (proof / proven), so a friend code
 * that is only claimed counts for nothing there, also on a home network without any relay.
 *
 * The line is only there when it is of use: somebody is in the list (or asked), Play with friends is open, or your table is on the open list.
 */
final class Friends {
    static final int MAX_FRIENDS = 200, MAX_WANTS = 20, MAX_BLOCKED = 200, MAX_ASKS = 200, AT_THE_DOOR = 20;
    static final long INVITE_MS = 10 * 60_000, PAGE_MS = 90_000;
    static long PING_MS = 60_000;
    /** Ready sentences (common/findgame.js): the numbers a host has, those who asks has, and how many a host may send to one who asks (the relay's friends.js). */
    private static final int SAY = 3, ANSWER = 1, SAID = 3;
    /** Who knocks waits this long for the host's answer. */
    static long KNOCK_MS = 3 * 60_000;
    private static final String LINK = "[A-HJ-NP-Z2-9]{16}", CODE = "[A-HJ-NP-Z2-9]{12}", ID = "[A-Za-z0-9_-]{22}";

    /** A person: id (128 bits of the key's fingerprint; "" while only the code is known), code (12 letters), name as last heard. */
    private static final class Person {
        final String id, code;
        String name, state = "";       // "" = not there, "online", "game"
        String asked = "";             // our invite: "" | sent | coming (they said yes) | no | away | slow
        long askedAt;
        JsonObject deck;               // at our door: {bracket, commander: [names]} as their app says it, or null
        boolean words, changed;        // their app can show a ready sentence; they have brought another deck meanwhile
        JsonObject said;               // our last ready sentence to them: {n, t, d} (common/findgame.js), or null
        int sent, answer;              // how many of ours; the number of their answer (0 = none)
        boolean web;                   // at our door from a web browser: a key for this visit only, so nobody to add or to block
        long at = System.currentTimeMillis();
        Person(String id, String code, String name) { this.id = id; this.code = code; this.name = name; }
    }

    /** An invite to us. */
    private record Invite(String from, String name, String code, int free, String format, int bracket, int people, long at) {}

    private final Path dir;
    private final Net.Client http;
    /** Called without our lock when the line is ready (the room tells its open table again). */
    private final Runnable whenReady;
    /** Called without our lock: this person (id) is not at our door any more, nor on the way to the seat he was promised. */
    private final java.util.function.Consumer<String> whenLeft;
    private final SecureRandom rnd = new SecureRandom();

    // hold "this" for everything below
    private PrivateKey secret;
    private byte[] pub;
    private String id = "", code = "", name = "", relay = "";
    private final Map<String, Person> friends = new LinkedHashMap<>();   // by id
    private final Map<String, Person> wants = new LinkedHashMap<>();     // by code: our requests
    private final Map<String, Person> asks = new LinkedHashMap<>();      // by id: requests to us
    private final Map<String, String> blocked = new LinkedHashMap<>();   // code -> name
    private final Set<String> refused = new LinkedHashSet<>();           // codes we said no to: not asked again
    private final Map<String, Invite> invites = new LinkedHashMap<>();   // by who
    private final Map<String, Person> knocks = new LinkedHashMap<>();    // by id: who wants in at our open table
    private int games;                                                    // running with friends right now, about (the relay counts)
    private JsonArray tables = new JsonArray();
    private JsonObject myKnock;                                           // {table, state: waiting|in|no|full|gone|slow, deck?, said?, answer?, changed?, code?, pass?} and what the list said of that table
    private JsonObject table;                                             // our open table as the relay should have it; null = none
    private String tableSays = "";
    /** "Look for players on Discord" (the relay's seek.js). Null = this relay has no such channel: nothing of it is shown. */
    private JsonObject seekOffer;
    private JsonObject seek = new JsonObject();                           // {on, until, up, why, again}: as the relay said it last
    private JsonObject seekWish;                                          // asked for, but the table is not on the list yet
    private JsonObject link;                                              // the table of a link from Discord: {table, known, open, name, ...}
    private String note = "";
    private long noteAt, knockAt;
    private boolean playing, looking, looked;                             // (looked: the relay has said which tables there are)
    private boolean keyBusy, listBusy;                                    // the file is there, but something else (a virus scanner, a backup) holds it right now
    private final List<String> left = new ArrayList<>();                  // for whenLeft
    private boolean moved;                                               // an invite was answered: maybe a seat less or more is kept (the table is told, outside of our lock)

    private Net.WebSocket ws;
    private CompletableFuture<?> chain = CompletableFuture.completedFuture(null);
    private boolean ready, connecting, ticking, ended;
    private String status = "off";                                        // off | connecting | ready | old | elsewhere | full | error
    private long pageAt, heardAt, pingAt, nextTry, connectAt;
    private int backoff = 2;

    Friends(Path dir, Net.Client http, Runnable whenReady, java.util.function.Consumer<String> whenLeft) {
        this.dir = dir;
        this.http = http;
        this.whenReady = whenReady;
        this.whenLeft = whenLeft;
        loadKey();
        loadList();
    }

    static Path folder() { return Release.dataDir().resolve("friends"); }

    /** Has this app been to Play with friends and does it have anybody in its list? (Then the line opens with the app.) */
    static boolean used(Path dir) { return Files.isRegularFile(dir.resolve("friends.json")) && Files.isRegularFile(dir.resolve("key")); }

    // ------------------------------------------------------------------ who we are

    /**
     * The key. A file that can't be opened right now is not a broken one: a new key would make us somebody nobody knows, so we wait and try again
     * (keyBusy). Only one that was read and makes no sense is replaced, and kept beside it.
     */
    private void loadKey() {
        keyBusy = false;
        Path k = dir.resolve("key");
        if (!Files.exists(k)) return;
        String text;
        try { text = Files.readString(k, StandardCharsets.US_ASCII).trim(); }
        catch (java.nio.charset.CharacterCodingException e) { text = ""; }
        catch (IOException e) { keyBusy = true; System.err.println("Friends: the key file is busy; tried again"); return; }
        try {
            String[] two = text.split("\\s+");
            KeyFactory f = KeyFactory.getInstance("EC");
            keys(f.generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(two[0]))), (ECPublicKey) f.generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(two[1]))));
        } catch (Exception e) {
            System.err.println("Friends: the key file is broken; it is kept as key.bad, and a new one is made when it is needed");   // (nothing of it, not even the error's text)
            secret = null;
            try { Files.move(k, dir.resolve("key.bad"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException x) { keyBusy = true; }
        }
    }

    private void loadList() {
        listBusy = false;
        Path f = dir.resolve("friends.json");
        if (!Files.exists(f)) return;
        String text;
        try { text = Files.readString(f); }
        catch (java.nio.charset.CharacterCodingException e) { text = ""; }
        catch (IOException e) { listBusy = true; System.err.println("Friends: the friends list is busy; tried again"); return; }
        try {
            JsonObject o = JsonParser.parseString(text).getAsJsonObject();
            name = str(o, "name");
            relay = str(o, "relay");
            for (JsonObject p : list(o, "friends")) if (str(p, "id").matches(ID) && str(p, "code").matches(CODE)) friends.put(str(p, "id"), new Person(str(p, "id"), str(p, "code"), str(p, "name")));
            for (JsonObject p : list(o, "wants")) if (str(p, "code").matches(CODE)) wants.put(str(p, "code"), new Person("", str(p, "code"), str(p, "name")));
            for (JsonObject p : list(o, "blocked")) if (str(p, "code").matches(CODE)) blocked.put(str(p, "code"), str(p, "name"));
            for (JsonObject p : list(o, "refused")) if (str(p, "code").matches(CODE)) refused.add(str(p, "code"));
        } catch (Exception e) {
            System.err.println("Friends: the friends list can't be read (" + e.getClass().getSimpleName() + ")");
            try { Files.copy(f, dir.resolve("friends.json.bad"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException x) { /* nothing more to do */ }
        }
    }

    /** Files that were busy: once more. False = one still is. Hold this. */
    private boolean loaded() {
        if (keyBusy) loadKey();
        if (listBusy) loadList();
        return !keyBusy && !listBusy;
    }

    private void keys(PrivateKey k, ECPublicKey p) throws Exception {
        byte[] raw = new byte[65];
        raw[0] = 4;
        put(p.getW().getAffineX().toByteArray(), raw, 1);
        put(p.getW().getAffineY().toByteArray(), raw, 33);
        String[] me = person(raw);
        secret = k;
        pub = raw;
        id = me[0];
        code = me[1];
    }

    /** A public key (65 bytes) -> the person: {id, code}. The relay reckons the same (friends.js person). */
    private static String[] person(byte[] raw) throws Exception {
        byte[] h = MessageDigest.getInstance("SHA-256").digest(raw);
        StringBuilder c = new StringBuilder();
        for (int i = 0, bits = 0, have = 0; c.length() < 12; i++) {
            bits = (bits << 8 | h[i] & 255) & 0xffff;
            have += 8;
            while (have >= 5 && c.length() < 12) { have -= 5; c.append(OnlineHost.CODE_CHARS.charAt(bits >> have & 31)); }
        }
        return new String[] {b64(java.util.Arrays.copyOf(h, 16)), c.toString()};
    }

    /** A number's bytes, right-aligned in 32 bytes from there on. */
    private static void put(byte[] n, byte[] to, int from) {
        int skip = Math.max(0, n.length - 32);
        System.arraycopy(n, skip, to, from + 32 - (n.length - skip), n.length - skip);
    }

    private static String b64(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }

    private void makeKey() throws Exception {
        if (secret != null) return;
        KeyPairGenerator g = KeyPairGenerator.getInstance("EC");
        g.initialize(new ECGenParameterSpec("secp256r1"), rnd);
        KeyPair p = g.generateKeyPair();
        write("key", Base64.getEncoder().encodeToString(p.getPrivate().getEncoded()) + "\n" + Base64.getEncoder().encodeToString(p.getPublic().getEncoded()) + "\n");
        keys(p.getPrivate(), (ECPublicKey) p.getPublic());
    }

    private void write(String file, String text) throws IOException {
        Files.createDirectories(dir);
        Path to = dir.resolve(file), tmp = dir.resolve(file + ".tmp");
        Files.deleteIfExists(tmp);
        Files.createFile(tmp);
        try { Files.setPosixFilePermissions(tmp, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------")); } catch (UnsupportedOperationException e) { /* Windows: the user's own folder */ }
        Files.writeString(tmp, text);
        try { Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE); }
        catch (java.nio.file.AtomicMoveNotSupportedException e) { Files.move(tmp, to, StandardCopyOption.REPLACE_EXISTING); }
    }

    private void save() {
        JsonObject o = new JsonObject();
        o.addProperty("name", name);
        o.addProperty("relay", relay);
        o.add("friends", people(friends.values()));
        o.add("wants", people(wants.values()));
        List<Person> b = new ArrayList<>(), r = new ArrayList<>();
        blocked.forEach((c, n) -> b.add(new Person("", c, n)));
        refused.forEach(c -> r.add(new Person("", c, "")));
        o.add("blocked", people(b));
        o.add("refused", people(r));
        try { write("friends.json", o.toString()); }
        catch (IOException e) { System.err.println("Friends: the friends list can't be saved (" + e.getClass().getSimpleName() + ")"); say("Your friends list could not be saved on this PC."); }
    }

    private static JsonArray people(Collection<Person> all) {
        JsonArray a = new JsonArray();
        for (Person p : all) {
            JsonObject o = new JsonObject();
            if (!p.id.isEmpty()) o.addProperty("id", p.id);
            if (p.web) o.addProperty("web", true); else o.addProperty("code", p.code);
            o.addProperty("name", p.name);
            a.add(o);
        }
        return a;
    }

    /** The answer to the relay's question: P-256 / SHA-256, as r and s side by side (Java gives them wrapped in DER). */
    private String sign(String text) throws Exception {
        Signature s = Signature.getInstance("SHA256withECDSA");
        s.initSign(secret, rnd);
        s.update(text.getBytes(StandardCharsets.UTF_8));
        byte[] der = s.sign(), raw = new byte[64];
        int at = 2, n = der[at + 1];                                      // 30 len 02 n r 02 n s (always under 128 bytes)
        put(java.util.Arrays.copyOfRange(der, at + 2, at + 2 + n), raw, 0);
        at += 2 + n;
        n = der[at + 1];
        put(java.util.Arrays.copyOfRange(der, at + 2, at + 2 + n), raw, 32);
        return b64(raw);
    }

    // ------------------------------------------------------------------ who joins a room

    /** What somebody signs who joins: this room, this one join (lobby.js joinNumber). Worth nothing in another room or for another join. */
    private static byte[] seat(String room, String ask) { return ("proliferate-seat/1\n" + room.toUpperCase(Locale.ROOT) + "\n" + ask).getBytes(StandardCharsets.UTF_8); }

    /** POST /api/online/friends/proof {"room","ask"}: what our page says in its hello as "friend": our public key and the signature. "" = we have no key. */
    synchronized String proof(String room, String ask) {
        if (secret == null || !room.matches("[A-Za-z0-9]{6}") || ask.length() < 16 || ask.length() > 100) return "";
        try { return b64(pub) + "." + sign(new String(seat(room, ask), StandardCharsets.UTF_8)); } catch (Exception e) { return ""; }
    }

    /** Who that was: {id, code}, or null: nobody we could know (a browser, or a claim without the key). */
    static String[] proven(String proof, String room, String ask) {
        if (proof.length() > 200 || ask.isEmpty()) return null;
        try {
            String[] two = proof.split("\\.");
            byte[] key = Base64.getUrlDecoder().decode(two[0]), sig = Base64.getUrlDecoder().decode(two[1]);
            if (key.length != 65 || key[0] != 4 || sig.length != 64) return null;
            java.security.AlgorithmParameters curve = java.security.AlgorithmParameters.getInstance("EC");
            curve.init(new ECGenParameterSpec("secp256r1"));
            var point = new java.security.spec.ECPoint(new java.math.BigInteger(1, java.util.Arrays.copyOfRange(key, 1, 33)), new java.math.BigInteger(1, java.util.Arrays.copyOfRange(key, 33, 65)));
            Signature s = Signature.getInstance("SHA256withECDSA");
            s.initVerify(KeyFactory.getInstance("EC").generatePublic(new java.security.spec.ECPublicKeySpec(point, curve.getParameterSpec(java.security.spec.ECParameterSpec.class))));
            s.update(seat(room, ask));
            return s.verify(der(sig)) ? person(key) : null;
        } catch (Exception e) {
            return null;
        }
    }

    /** r and s side by side -> as Java wants them (the reverse of sign). */
    private static byte[] der(byte[] raw) {
        byte[] r = new java.math.BigInteger(1, java.util.Arrays.copyOf(raw, 32)).toByteArray(), s = new java.math.BigInteger(1, java.util.Arrays.copyOfRange(raw, 32, 64)).toByteArray();
        byte[] d = new byte[6 + r.length + s.length];
        d[0] = 0x30; d[1] = (byte) (4 + r.length + s.length);
        d[2] = 2; d[3] = (byte) r.length;
        System.arraycopy(r, 0, d, 4, r.length);
        d[4 + r.length] = 2; d[5 + r.length] = (byte) s.length;
        System.arraycopy(s, 0, d, 6 + r.length, s.length);
        return d;
    }

    /** The relay's name as it reads it itself (the signature is made for this relay only). */
    static String hostOf(URI u) {
        boolean usual = u.getPort() < 0 || u.getPort() == ("wss".equalsIgnoreCase(u.getScheme()) ? 443 : 80);
        return u.getHost().toLowerCase(Locale.ROOT) + (usual ? "" : ":" + u.getPort());
    }

    // ------------------------------------------------------------------ the page's requests (127.0.0.1 only, through OnlineHost)

    /** /api/online/friends and /api/online/friends/<what>. */
    JsonObject api(String what, JsonObject b, String defaultRelay) {
        String no = null;
        boolean tell = false;
        synchronized (this) {
            String who = str(b, "id"), c = clean(str(b, "code"));
            if (!loaded() && !what.isEmpty()) {
                pageAt = System.currentTimeMillis();
                JsonObject o = view();
                o.addProperty("ok", false);
                o.addProperty("error", BUSY);
                return o;
            }
            switch (what) {
                case "" -> pageAt = System.currentTimeMillis();
                case "open" -> no = open(str(b, "name"), OnlineHost.cleanRelay(str(b, "relay").isBlank() ? defaultRelay : str(b, "relay")), bool(b, "here"));
                case "state" -> { boolean is = bool(b, "playing"); if (is != playing) { playing = is; sendState(); } }
                case "add" -> no = add(c, str(b, "name"));
                case "accept" -> no = accept(who);
                case "refuse" -> { Person a = asks.remove(who); if (a != null) { remember(refused, a.code); save(); send("refuse", "to", who); } }
                case "forget" -> { if (wants.remove(c) != null) { save(); sendLists(); } }
                case "remove" -> { Person p = friends.remove(who); if (p != null) { wants.remove(p.code); invites.remove(who); save(); sendLists(); } }
                case "block" -> no = block(who, c, str(b, "name"));
                case "unblock" -> { if (blocked.remove(c) != null) { save(); sendLists(); } }
                case "answer" -> { if (invites.remove(who) != null) { JsonObject m = msg("answer"); m.addProperty("to", who); m.addProperty("ok", bool(b, "ok")); send(m); } }
                case "look" -> { looking = bool(b, "on"); looked = false; find(); }
                case "knock" -> no = knock(str(b, "table"), deckOf(b));
                case "deck" -> no = deck(deckOf(b));
                case "say" -> no = who.isEmpty() ? reply((int) num(b, "n")) : words(who, (int) num(b, "n"));
                case "peek" -> { String t = str(b, "table"); link = null; if (t.matches(LINK)) { link = new JsonObject(); link.addProperty("table", t); send("peek", "table", t); } }
                case "unknock" -> { if (myKnock != null && java.util.List.of("waiting", "in").contains(str(myKnock, "state"))) send(msg("unknock")); myKnock = null; if (link != null) send("peek", "table", str(link, "table")); }
                case "seen" -> note = "";
                default -> { return null; }
            }
            tell = no == null;
        }
        if (tell) tick();
        JsonObject o = view();
        if (no != null) { o.addProperty("ok", false); o.addProperty("error", no); }
        return o;
    }

    private static final String BUSY = "Another program is using your friends list right now. It is tried again by itself.";

    private String open(String called, String to, boolean here) {
        pageAt = System.currentTimeMillis();
        String n = OnlineHost.cleanName(called, name.isEmpty() ? "Player" : name);
        if (to == null) { status = "off"; return null; }
        try { makeKey(); }
        catch (Exception e) { return "Proliferate could not save your friends key on this PC, so the friends list is off. Is the disk full or the folder locked?"; }
        boolean moved = !to.equals(relay);
        if (moved || !n.equals(name)) {
            name = n;
            relay = to;
            save();
            if (moved) drop("another relay"); else sendState();
        }
        if (moved || status.equals("error") || here) nextTry = 0;
        return null;
    }

    private String add(String c, String called) {
        if (!c.matches(CODE)) return "A friend code has 12 letters and numbers, like K7QP-4MXA-W2TB. Ask your friend to copy it from their Play with friends page.";
        if (c.equals(code)) return "That is your own code. Send it to a friend, or type theirs here.";
        // (somebody who is never there may have taken us out of the list while we were away: then this asks again)
        for (Person p : friends.values()) if (p.code.equals(c)) { if (!p.state.isEmpty()) return p.name + " is already in your friends list."; called = p.name; }
        blocked.remove(c);
        refused.remove(c);
        for (Person a : asks.values()) if (a.code.equals(c)) return accept(a.id);   // (they asked first)
        if (wants.containsKey(c)) return null;
        if (wants.size() >= MAX_WANTS) return "You have " + MAX_WANTS + " open requests. Take one back first.";
        if (friends.size() >= MAX_FRIENDS) return "Your friends list is full (" + MAX_FRIENDS + ").";
        wants.put(c, new Person("", c, called.isBlank() ? "" : OnlineHost.cleanName(called, "")));
        save();
        sendLists();
        return null;
    }

    private String accept(String who) {
        Person a = asks.get(who);
        if (a == null) return "That request is gone.";
        if (friends.size() >= MAX_FRIENDS) return "Your friends list is full (" + MAX_FRIENDS + ").";
        asks.remove(who);
        wants.remove(a.code);
        friends.put(who, new Person(who, a.code, a.name));
        save();
        sendLists();
        return null;
    }

    /** By id (a friend, a request, somebody at the door) or by code (somebody in the room). */
    private String block(String who, String c, String called) {
        Person p = friends.getOrDefault(who, asks.getOrDefault(who, knocks.get(who)));
        if (p == null) for (Person f : friends.values()) if (f.code.equals(c)) p = f;
        if (p != null) { c = p.code; called = p.name; }
        if (!c.matches(CODE) || c.equals(code)) return "Nobody to block.";
        String cc = c;
        friends.values().removeIf(x -> x.code.equals(cc));
        asks.values().removeIf(x -> x.code.equals(cc));
        wants.remove(c);
        if (p != null) {
            invites.remove(p.id);
            if (knocks.remove(p.id) != null) let(p.id, false, null);
        }
        if (myKnock != null && c.equals(str(myKnock, "host"))) { if (called.isBlank()) called = str(myKnock, "name"); if ("waiting".equals(str(myKnock, "state"))) send(msg("unknock")); myKnock = null; }
        while (blocked.size() >= MAX_BLOCKED) blocked.remove(blocked.keySet().iterator().next());
        blocked.put(c, OnlineHost.cleanName(called, "Somebody"));
        save();
        sendLists();
        return null;
    }

    /** What of these are names of real cards. */
    private static JsonArray cards(JsonElement list, int most) {
        JsonArray names = new JsonArray();
        if (list != null && list.isJsonArray() && LiveGame.forgeReady()) for (JsonElement e : list.getAsJsonArray()) {
            if (names.size() >= most || !e.isJsonPrimitive() || e.getAsString().length() > 80) continue;
            String card = CardLookup.exactName(e.getAsString());
            if (card != null) names.add(card);
        }
        return names;
    }

    /** "deck" of a request or a message: {bracket: 1..5, commander: [at most two real card names]}, or null. (A name no card has is left out: nobody sends words this way.) */
    private static JsonObject deckOf(JsonObject m) {
        if (!m.has("deck") || !m.get("deck").isJsonObject()) return null;
        JsonObject d = m.getAsJsonObject("deck"), o = new JsonObject();
        int b = (int) num(d, "bracket");
        if (b >= 1 && b <= 5) o.addProperty("bracket", b);
        JsonArray names = cards(d.get("commander"), 2);
        if (names.size() > 0) o.add("commander", names);
        return o.size() == 0 ? null : o;
    }

    private String knock(String t, JsonObject deck) {
        if (!ready) return "The connection is not there yet. Try again in a moment.";
        if (!t.matches("[A-Za-z0-9_-]{6,40}")) return "That table is gone.";
        JsonObject m = msg("knock");
        m.addProperty("table", t);
        m.addProperty("w", 1);                                            // (this app shows a ready sentence of the host)
        if (deck != null) m.add("deck", deck);
        send(m);
        myKnock = new JsonObject();
        JsonObject row = link != null && t.equals(str(link, "table")) ? link : null;
        for (JsonElement e : tables) if (t.equals(str(e.getAsJsonObject(), "id"))) row = e.getAsJsonObject();
        if (row != null) for (String k : List.of("name", "format", "power", "bracket", "people", "free")) if (row.has(k)) myKnock.add(k, row.get(k));
        myKnock.addProperty("table", t);
        myKnock.addProperty("state", "waiting");
        if (deck != null) myKnock.add("deck", deck);
        knockAt = System.currentTimeMillis();
        return null;
    }

    private boolean asking() { return myKnock != null && "waiting".equals(str(myKnock, "state")); }

    /** Another deck while the host decides. */
    private String deck(JsonObject deck) {
        if (!asking()) return "That table has answered already.";
        JsonObject m = msg("deck");
        if (deck != null) m.add("deck", deck);
        send(m);
        myKnock.remove("deck");
        if (deck != null) myKnock.add("deck", deck);
        myKnock.addProperty("changed", true);
        knockAt = System.currentTimeMillis();
        return null;
    }

    /** Our one answer to the host's ready sentence. */
    private String reply(int n) {
        if (!asking() || !myKnock.has("said") || myKnock.has("answer") || n < 1 || n > ANSWER) return null;
        JsonObject m = msg("say");
        m.addProperty("n", n);
        send(m);
        myKnock.addProperty("answer", n);
        return null;
    }

    /** A ready sentence to somebody at our door. */
    private String words(String who, int n) {
        Person p = knocks.get(who);
        if (p == null) return "They are gone already.";
        int t = table == null ? 0 : (int) num(table, "bracket");
        if (!p.words || n < 1 || n > SAY || n == 1 && t == 0 || p.sent >= SAID) return null;
        JsonObject m = msg("say");
        m.addProperty("to", who);
        m.addProperty("n", n);
        send(m);
        p.said = said(n, t, p.deck);
        p.sent++;
        p.answer = 0;
        p.changed = false;
        return null;
    }

    /** {n: which sentence, t: the table's bracket, d: the deck's}: all the page needs for the words. */
    private static JsonObject said(int n, int t, JsonObject deck) {
        JsonObject o = new JsonObject();
        o.addProperty("n", n);
        o.addProperty("t", t);
        o.addProperty("d", deck == null ? 0 : (int) num(deck, "bracket"));
        return o;
    }

    /** Who is at our door, with what their app says about the deck and what we wrote. */
    private JsonArray knocksJson() {
        JsonArray a = people(knocks.values());
        int i = 0;
        for (Person p : knocks.values()) {
            JsonObject o = a.get(i++).getAsJsonObject();
            if (p.deck != null) o.add("deck", p.deck);
            if (p.words) o.addProperty("words", true);
            if (p.changed) o.addProperty("changed", true);
            if (p.said != null) { o.add("said", p.said); o.addProperty("sent", p.sent); }
            if (p.answer > 0) o.addProperty("answer", p.answer);
        }
        return a;
    }

    /** What Play with friends shows. Never the key; codes of rooms only where somebody invited us or let us in. */
    synchronized JsonObject view() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.addProperty("status", status);
        o.addProperty("code", code);
        o.addProperty("name", name);
        JsonArray f = new JsonArray();
        List<Person> all = new ArrayList<>(friends.values());
        all.sort(java.util.Comparator.<Person>comparingInt(p -> p.state.equals("online") ? 0 : p.state.equals("game") ? 1 : 2).thenComparing(p -> p.name.toLowerCase(Locale.ROOT)));
        for (Person p : all) {
            JsonObject x = new JsonObject();
            x.addProperty("id", p.id);
            x.addProperty("code", p.code);
            x.addProperty("name", p.name);
            x.addProperty("state", p.state.isEmpty() ? "offline" : p.state);
            if (!p.asked.isEmpty() && !late(p)) x.addProperty("invited", p.asked);
            f.add(x);
        }
        o.add("friends", f);
        o.add("asks", people(asks.values()));
        o.add("wants", people(wants.values()));
        List<Person> b = new ArrayList<>();
        blocked.forEach((c, n) -> b.add(new Person("", c, n)));
        o.add("blocked", people(b));
        o.add("invites", invitesJson());
        o.add("tables", tables);
        if (looked) o.addProperty("looked", true);
        if (looked && games > 0) o.addProperty("games", games);   // (running right now, about; a relay before this one doesn't say it)
        o.add("knocks", knocksJson());
        if (myKnock != null) o.add("knock", myKnock);
        if (link != null) o.add("link", link);
        if (seekOffer != null) o.add("seek", seekJson());
        if (!tableSays.isEmpty()) o.addProperty("tableSays", tableSays);
        if (!note.isEmpty() && System.currentTimeMillis() - noteAt < 60_000) o.addProperty("note", note);
        return o;
    }

    private JsonArray invitesJson() {
        long now = System.currentTimeMillis();
        invites.values().removeIf(i -> now - i.at > INVITE_MS);
        JsonArray a = new JsonArray();
        for (Invite i : invites.values()) {
            JsonObject x = new JsonObject();
            x.addProperty("id", i.from);
            x.addProperty("name", i.name);
            x.addProperty("code", i.code);
            x.addProperty("free", i.free);
            x.addProperty("format", i.format);
            if (i.bracket > 0) x.addProperty("bracket", i.bracket);
            if (i.people > 0) x.addProperty("people", i.people);
            x.addProperty("at", i.at);
            a.add(x);
        }
        return a;
    }

    /** For /api/status: what the window says on every page. Null = nothing going on. */
    synchronized JsonObject news() {
        if (secret == null || !wanted()) return null;
        JsonObject o = new JsonObject();
        o.addProperty("playing", playing);
        o.add("invites", invitesJson());
        o.add("asks", people(asks.values()));
        o.add("knocks", knocksJson());
        if (myKnock != null && "in".equals(str(myKnock, "state"))) o.addProperty("letIn", str(myKnock, "name"));   // (said also on the other pages: the seat waits a minute)
        if (asking() && myKnock.has("said")) { JsonObject s = myKnock.getAsJsonObject("said").deepCopy(); s.addProperty("name", str(myKnock, "name")); o.add("hostSays", s); }
        return o;
    }

    // ------------------------------------------------------------------ the card "somebody needs players" (OpenTables)

    private boolean listening;                                            // the menus want to know of open tables too, not only Join a game

    /** The line we have anyway brings the open tables. Null = we have none and want none: then OpenTables has its own, which says nothing about us. */
    synchronized JsonArray listen(boolean on) {
        boolean was = looking || listening;
        listening = on;
        if (was != (looking || listening)) find();
        return on && wanted() && secret != null ? tables.deepCopy() : null;
    }

    private void find() {
        JsonObject m = msg("find");
        m.addProperty("on", looking || listening);
        send(m);
        if (!looking && !listening) tables = new JsonArray();
    }

    /** Is this the table of somebody we blocked, or our own (another PC with our key)? by = the relay's scrambled number of the host's code (ears.js). */
    synchronized boolean not(String table, String by) {
        if (by.isEmpty()) return false;
        for (String c : blocked.keySet()) if (by.equals(scrambled(table, c))) return true;
        return !code.isEmpty() && by.equals(scrambled(table, code));
    }
    static String scrambled(String table, String code) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-256").digest((table + "\n" + code).getBytes(StandardCharsets.UTF_8));
            return String.format("%02x%02x%02x%02x", h[0], h[1], h[2], h[3]);
        } catch (java.security.NoSuchAlgorithmException e) { return ""; }
    }
    /** We asked at a table, or are let in: nothing else is offered. */
    synchronized boolean asks() { return myKnock != null && List.of("waiting", "in").contains(str(myKnock, "state")); }

    // ------------------------------------------------------------------ for the room (OnlineHost)

    synchronized boolean blocks(String c) { return blocked.containsKey(clean(c)); }
    synchronized boolean friend(String who) { return friends.containsKey(who); }
    synchronized boolean ready() { return ready; }

    /** Our code, for the others in a room; "" while the line isn't there. */
    synchronized String code() { return ready ? code : ""; }

    /** What the list of open tables should say of ours, or null: not (any more) on it. */
    synchronized void table(JsonObject t) {
        if (t == null ? table == null : t.equals(table)) return;
        boolean gone = t == null;
        table = t;
        if (gone) { knocks.clear(); tableSays = ""; seek = new JsonObject(); seekWish = null; }                      // (the relay tells them that the table is gone: nobody said no)
        sendTable();
        if (!gone) tick();
    }

    /** "Look for players on Discord" for so many minutes, or no more. The table may still be on its way to the list: then it goes out right after. */
    synchronized void seek(boolean on, int minutes, boolean talk) {
        JsonObject m = msg("seek");
        m.addProperty("on", on);
        m.addProperty("minutes", minutes);
        m.addProperty("talk", talk);
        seekWish = null;
        seek = new JsonObject();
        if (!on || tableSays.equals("listed")) send(m); else seekWish = m;
    }

    private JsonObject seekJson() {
        long now = System.currentTimeMillis();
        JsonObject o = seekOffer.deepCopy();                              // {where, talk}
        boolean on = bool(seek, "on");
        o.addProperty("on", on || seekWish != null);
        if (on) { o.addProperty("left", Math.max(0, seek.get("until").getAsLong() - now)); o.addProperty("up", bool(seek, "up")); }
        else if (seekWish == null && !str(seek, "why").isEmpty()) { o.addProperty("why", str(seek, "why")); o.addProperty("wait", seek.has("again") ? Math.max(0, seek.get("again").getAsLong() - now) : 0); }
        return o;
    }

    /** The relay about our search. */
    private void seekSays(JsonObject m) {
        boolean on = bool(m, "on"), was = bool(seek, "on");
        String why = str(m, "why");
        long now = System.currentTimeMillis();
        seek = new JsonObject();
        seek.addProperty("on", on);
        if (on) { seek.addProperty("until", now + num(m, "left")); seek.addProperty("up", bool(m, "up")); return; }
        if (table == null) return;                                        // (closed, or the game began: nothing to say)
        if (why.isEmpty() && was) why = "gone";                           // (we were away too long)
        seek.addProperty("why", why);
        seek.addProperty("again", now + num(m, "wait"));
    }

    private static long num(JsonObject o, String k) { try { return Math.max(0, Math.min(24 * 3600_000L, o.get(k).getAsLong())); } catch (RuntimeException e) { return 0; } }

    private void sendTable() {
        JsonObject m = table == null ? msg("table") : table.deepCopy();
        m.addProperty("t", "table");
        m.addProperty("open", table != null);
        send(m);
    }

    /** Invites a friend to our room. Null = on its way, else why not. */
    synchronized String invite(String who, String room, String key, int free, String format, int bracket, int people) {
        Person p = friends.get(who);
        if (p == null) return "That is nobody in your friends list.";
        if (p.state.isEmpty()) { p.asked = "away"; return p.name + " is not online. Copy the link and send it to them."; }
        JsonObject m = msg("invite");
        m.addProperty("to", who);
        m.addProperty("code", room);
        m.addProperty("key", key);                                        // (only the room's host may invite into it)
        m.addProperty("free", free);
        m.addProperty("format", format);
        if (bracket > 0) m.addProperty("bracket", bracket);
        m.addProperty("people", people);
        send(m);
        p.asked = "sent";
        p.askedAt = System.currentTimeMillis();
        OnlineHost.later(INVITE_MS + 100, "invite-over", whenReady);       // (no answer: at an open table the seat is free for others again)
        return ready ? null : "The connection is not there yet. Try again in a moment.";
    }

    /** Nobody waits for this invite any longer, and no seat is kept. */
    private static boolean late(Person p) { return p.asked.equals("sent") && System.currentTimeMillis() - p.askedAt > INVITE_MS || p.asked.equals("coming") && System.currentTimeMillis() - p.askedAt > OnlineHost.PASS_MS; }
    private static boolean open(Person p) { return (p.asked.equals("sent") || p.asked.equals("coming")) && !late(p); }

    /** Who is invited and may still come: {id, name}. At an open table each of them has a seat kept (OnlineHost.kept). */
    synchronized List<String[]> invited() {
        List<String[]> l = new ArrayList<>();
        for (Person p : friends.values()) if (open(p)) l.add(new String[] {p.id, p.name});
        return l;
    }

    /** The host takes an invite back. */
    synchronized void uninvite(String who) {
        Person p = friends.get(who);
        if (p == null || !open(p)) return;
        send("uninvite", "to", who);
        p.asked = "";
    }

    /** They sit at the table. (With the link instead of the invite: that one is over too.) */
    synchronized void came(String who) {
        Person p = friends.get(who);
        if (p == null) return;
        if (p.asked.equals("sent")) send("uninvite", "to", who);
        p.asked = "";
    }

    /** The room is closed, or its game has begun: nobody needs our invites any more. */
    synchronized void roomOver() {
        for (Person p : friends.values()) {
            if (p.asked.equals("sent")) send("uninvite", "to", p.id);
            p.asked = "";
        }
    }

    /** The host's answer to somebody at the door. The person (id, code, name, the bracket they said: "" = none), or null: gone. */
    synchronized String[] letIn(String who, boolean ok, String pass) {
        Person p = knocks.remove(who);
        if (p == null) return null;
        let(who, ok, pass);
        return new String[] {p.id, p.web ? "" : p.code, p.name, p.deck == null ? "" : str(p.deck, "bracket")};
    }

    private void let(String who, boolean ok, String pass) {
        JsonObject m = msg("let");
        m.addProperty("to", who);
        m.addProperty("ok", ok);
        if (pass != null) m.addProperty("pass", pass);
        send(m);
    }

    // ------------------------------------------------------------------ the line

    private boolean wanted() { return !friends.isEmpty() || !wants.isEmpty() || table != null || System.currentTimeMillis() - pageAt < PAGE_MS; }

    /** Every few seconds, from the first use on: the line is there when it is wanted, and noticed when it is dead. */
    void tick() {
        boolean go = false;
        synchronized (this) {
            if (ended) return;
            if (!ticking) {
                ticking = true;
                Thread t = new Thread(() -> { while (!ended) { try { Thread.sleep(Math.min(5_000, PING_MS)); } catch (InterruptedException e) { return; } tick(); } }, "friends-line");
                t.setDaemon(true);
                t.start();
            }
            long now = System.currentTimeMillis();
            boolean ok = loaded();
            if (myKnock != null && "waiting".equals(str(myKnock, "state")) && now - knockAt > KNOCK_MS) { send(msg("unknock")); myKnock.addProperty("state", "late"); }
            if (connecting && now - connectAt > 40_000) connecting = false;    // (whatever became of it)
            if (ws != null) {
                if (!wanted()) { drop("not needed"); status = "off"; return; }
                if (now - heardAt > 2 * PING_MS + 30_000) { Net.WebSocket w = ws; lost(w, 1006, "no answer"); w.abort(); }
                else if (now - pingAt > PING_MS) { pingAt = now; text("P"); }
            } else if (ok && !connecting && wanted() && secret != null && !relay.isEmpty() && now >= nextTry) {
                connecting = go = true;
                connectAt = now;
                if (!status.equals("old") && !status.equals("elsewhere")) status = "connecting";
            }
        }
        if (go) connect();
    }

    synchronized void end() { ended = true; drop("over"); }

    private void connect() {
        String base = relay;
        URI u = URI.create(base + "/friends");
        http.webSocket(u, Duration.ofSeconds(10), new Net.WsListener() {
            @Override public void onOpen(Net.WebSocket w) {
                synchronized (Friends.this) {
                    if (ended || ws != null || !base.equals(relay)) { connecting = false; nextTry = 0; w.abort(); return; }   // (another relay was set meanwhile)
                    ws = w; ready = false; connecting = false;
                    chain = CompletableFuture.completedFuture(null);
                    heardAt = pingAt = System.currentTimeMillis();
                }
            }
            @Override public void onText(Net.WebSocket w, String t) {
                boolean now;
                List<String> went;
                synchronized (Friends.this) {
                    if (ws != w) return;
                    heardAt = System.currentTimeMillis();
                    boolean was = ready;
                    try { if (!t.equals("P")) heard(JsonParser.parseString(t).getAsJsonObject(), u); }
                    catch (Exception e) { System.err.println("Friends: a message from the relay failed: " + e.getClass().getSimpleName()); }
                    now = ready && !was || moved;
                    moved = false;
                    went = new ArrayList<>(left);
                    left.clear();
                }
                if (now) whenReady.run();
                for (String who : went) whenLeft.accept(who);
            }
            @Override public void onClose(Net.WebSocket w, int code, String reason) { lost(w, code, reason); }
            @Override public void onError(Net.WebSocket w, Throwable e) { lost(w, 1006, e.getClass().getSimpleName()); }
        }).whenComplete((w, e) -> { if (e != null) OnlineHost.later(0, "friends-why", () -> refusedLine(base)); });
    }

    /** No line: is this an older relay (or one without friends), or is nobody there? */
    private void refusedLine(String base) {
        int says = 0;
        try (Net.Response r = http.send(Net.Request.get(base.replaceFirst("^ws", "http") + "/friends").timeout(Duration.ofSeconds(8)))) { says = r.statusCode(); }
        catch (IOException | InterruptedException | RuntimeException e) { /* nobody there */ }
        synchronized (this) {
            connecting = false;
            status = says == 404 ? "old" : says == 429 || says == 503 ? "full" : "error";
            nextTry = System.currentTimeMillis() + (says == 404 ? 30 * 60_000L : later());
        }
    }

    private long later() {
        long ms = backoff * 1000L + rnd.nextInt(backoff * 500);   // (not everybody at once after the relay restarted)
        backoff = Math.min(120, backoff * 2);
        return ms;
    }

    private synchronized void lost(Net.WebSocket w, int why, String reason) {
        if (ws != w) return;
        away();
        boolean other = why == 4000, no = why == 4003 || why == 1008 || why == 1002;
        status = other ? "elsewhere" : no ? "error" : "connecting";
        // (elsewhere: another Proliferate with the same friends key, say a second copy on this PC. The newest one has the line; we take it back only when somebody
        //  opens Play with friends here: two copies that take it from each other for ever help nobody)
        nextTry = other ? Long.MAX_VALUE : System.currentTimeMillis() + (no ? 10 * 60_000L : later());
        System.err.println("Friends: the line to the relay ended (" + why + (reason == null || reason.isEmpty() ? "" : " " + reason) + ")");
    }

    private void drop(String why) {
        Net.WebSocket w = ws;
        if (w == null) return;
        chain.thenCompose(v -> w.sendClose(Net.WebSocket.NORMAL_CLOSURE, "closed")).exceptionally(t -> { w.abort(); return null; });
        away();
        nextTry = 0;
    }

    /** Without the line nobody is known to be there. */
    private void away() {
        ws = null;
        ready = looked = false;
        tableSays = "";
        tables = new JsonArray();
        invites.clear();
        knocks.clear();
        asks.clear();                                                     // (told again by the next line)
        for (Person p : friends.values()) {
            p.state = "";
            if (p.asked.equals("sent")) p.asked = "";                      // (their side took the invite away with our line: no seat is kept for it)
        }
        if (myKnock != null && "waiting".equals(str(myKnock, "state"))) myKnock.addProperty("state", "gone");
    }

    private void text(String t) {
        Net.WebSocket w = ws;
        if (w != null) chain = chain.thenCompose(v -> w.sendText(t)).exceptionally(e -> null);
    }

    private void send(JsonObject m) { if (ready) text(m.toString()); }
    private void send(String t, String k, String v) { JsonObject m = msg(t); m.addProperty(k, v); send(m); }
    private static JsonObject msg(String t) { JsonObject m = new JsonObject(); m.addProperty("t", t); return m; }

    private void lists(JsonObject m) {
        JsonArray f = new JsonArray(), w = new JsonArray(), b = new JsonArray();
        friends.keySet().forEach(f::add);
        wants.keySet().forEach(w::add);
        blocked.keySet().forEach(b::add);
        m.add("friends", f);
        m.add("wants", w);
        m.add("blocked", b);
    }

    private void sendLists() { JsonObject m = msg("list"); lists(m); send(m); }
    private void sendState() { JsonObject m = msg("state"); m.addProperty("s", playing ? "game" : "online"); m.addProperty("name", name); send(m); }

    private void heard(JsonObject m, URI u) throws Exception {
        String from = str(m, "from"), who = str(m, "id"), c = str(m, "code"), called = OnlineHost.cleanName(str(m, "name"), "Player");
        switch (str(m, "t")) {
            case "prove" -> {
                JsonObject h = msg("hi");
                h.addProperty("v", 1);
                h.addProperty("key", b64(pub));
                h.addProperty("sig", sign("proliferate-friends/1\n" + hostOf(u) + "\n" + str(m, "n")));
                h.addProperty("name", name);
                h.addProperty("s", playing ? "game" : "online");
                lists(h);
                text(h.toString());
            }
            case "ready" -> {
                ready = true;
                status = "ready";
                backoff = 2;
                seekOffer = m.has("seek") && m.get("seek").isJsonObject() ? m.getAsJsonObject("seek") : null;
                if (seekOffer == null) { seek = new JsonObject(); seekWish = null; }
                if (link != null) send("peek", "table", str(link, "table"));
                if (table != null) sendTable();
                if (looking || listening) find();
            }
            case "on" -> {
                if (!who.matches(ID) || !c.matches(CODE)) return;
                Person p = friends.get(who);
                boolean asked = wants.remove(c) != null;
                if (p != null && asked) { save(); sendLists(); }
                if (p == null) {                                          // our request was accepted
                    if (!asked) return;
                    friends.put(who, p = new Person(who, c, called));
                    say(called + " is now in your friends list.");
                    sendLists();
                }
                boolean named = !called.equals(p.name) || p.state.isEmpty();
                p.name = called;
                p.state = "game".equals(str(m, "s")) ? "game" : "online";
                if (p.asked.equals("away")) p.asked = "";
                if (named) save();
            }
            case "off" -> {
                Person p = friends.get(who);
                if (p != null) { p.state = ""; if (open(p)) { p.asked = ""; moved = true; } }   // (their app forgets our invite with the line)
                invites.remove(who);
            }
            case "gone" -> { Person p = friends.remove(who); if (p != null) { wants.remove(p.code); invites.remove(who); save(); sendLists(); } }
            case "ask" -> {
                if (!who.matches(ID) || !c.matches(CODE) || blocked.containsKey(c)) return;
                if (refused.contains(c)) return;                          // (no answer: a second "no" at once would tell them whenever we are here)
                if (asks.size() < MAX_ASKS) asks.put(who, new Person(who, c, called));
            }
            case "unask" -> asks.remove(who);
            case "no" -> { Person p = wants.remove(c); if (p != null) { friends.values().removeIf(x -> x.code.equals(c)); save(); say((p.name.isEmpty() ? show(c) : p.name) + " did not take your friend request."); sendLists(); } }
            case "sent" -> {
                Person p = friends.get(str(m, "to"));
                if (p != null && !p.asked.equals("coming")) { p.asked = bool(m, "ok") ? "sent" : str(m, "why"); moved = true; }
            }
            case "answer" -> {
                Person p = friends.get(from);
                if (p == null || !open(p)) return;
                p.asked = bool(m, "ok") ? "coming" : "no";
                p.askedAt = System.currentTimeMillis();
                moved = true;
                if (bool(m, "ok")) OnlineHost.later(OnlineHost.PASS_MS + 100, "invite-over", whenReady);
            }
            case "invite" -> {
                if (!friends.containsKey(from) || !c.matches("[A-HJ-NP-Z2-9]{6}")) return;
                invites.remove(from);
                invites.put(from, new Invite(from, called, c, Math.max(1, Math.min(5, m.get("free").getAsInt())), "constructed".equals(str(m, "format")) ? "constructed" : "commander",
                        num(m, "bracket") <= 5 ? (int) num(m, "bracket") : 0, num(m, "people") <= 6 ? (int) num(m, "people") : 0, System.currentTimeMillis()));
            }
            case "uninvite" -> invites.remove(from);
            case "table" -> {
                tableSays = bool(m, "ok") ? "listed" : tableNo(str(m, "why"));
                if (seekWish != null && tableSays.equals("listed")) { send(seekWish); seekWish = null; seek.addProperty("on", true); seek.addProperty("until", System.currentTimeMillis()); }
                else if (seekWish != null && !tableSays.isEmpty()) { seekWish = null; seek.addProperty("why", "table"); }
            }
            case "seek" -> seekSays(m);
            case "peek" -> {
                if (link == null || !str(m, "table").equals(str(link, "table"))) return;
                m.remove("t");
                if (m.has("name")) m.addProperty("name", called);
                m.addProperty("known", true);
                link = m;
            }
            case "tables" -> {
                tables = (looking || listening) && m.get("list").isJsonArray() ? m.getAsJsonArray("list") : new JsonArray();
                looked = looking;
                games = looking ? (int) Math.max(0, Math.min(99_999, num(m, "games"))) : 0;
                for (JsonElement e : tables) if (e.isJsonObject() && e.getAsJsonObject().has("commander")) {   // (a stranger's words: only what a card is called)
                    JsonArray names = cards(e.getAsJsonObject().get("commander"), 6);
                    if (names.size() > 0) e.getAsJsonObject().add("commander", names); else e.getAsJsonObject().remove("commander");
                }
            }
            case "knock" -> {
                if (table == null || !c.matches(CODE) || !from.matches(ID)) return;
                if (knocks.size() < AT_THE_DOOR || knocks.containsKey(from)) {
                    Person p = new Person(from, c, called), was = knocks.get(from);
                    p.web = bool(m, "web");
                    p.words = bool(m, "words");
                    p.deck = deckOf(m);
                    if (was != null) {                                    // (still the same question: another deck, or our line is new)
                        p.said = was.said; p.sent = was.sent; p.answer = was.answer;
                        p.changed = was.changed || p.deck != null && !p.deck.equals(was.deck);
                    }
                    knocks.put(from, p);
                    return;
                }
                JsonObject n = msg("let");                                // (a full door says so)
                n.addProperty("to", from);
                n.addProperty("ok", false);
                n.addProperty("why", "busy");
                send(n);
            }
            case "said" -> {
                int n = (int) num(m, "n");
                if (!from.isEmpty()) { Person p = knocks.get(from); if (p != null && p.said != null && n >= 1 && n <= ANSWER) p.answer = n; return; }
                if (!asking() || n < 1 || n > SAY) return;
                int t = (int) num(m, "b");
                myKnock.add("said", said(n, t <= 5 ? t : 0, myKnock.has("deck") ? myKnock.getAsJsonObject("deck") : null));
                myKnock.remove("answer");
                myKnock.remove("changed");
                knockAt = System.currentTimeMillis();
            }
            case "unknock" -> { knocks.remove(from); left.add(from); }
            case "let" -> {
                if (myKnock == null || !"waiting".equals(str(myKnock, "state"))) return;   // (we never asked: nobody pulls us into a room)
                boolean in = bool(m, "ok") && c.matches("[A-HJ-NP-Z2-9]{6}");
                myKnock.addProperty("state", in ? "in" : str(m, "why").isEmpty() ? "gone" : str(m, "why"));
                if (in) { link = null; myKnock.addProperty("code", c); myKnock.addProperty("pass", str(m, "pass")); if (clean(str(m, "host")).matches(CODE)) myKnock.addProperty("host", str(m, "host")); }
            }
            default -> { /* a newer relay */ }
        }
    }

    /** The relay didn't take our table. Its room may not be there yet (both lines come up at the same time): once more in a moment. */
    private String tableNo(String why) {
        if (why.equals("many")) return "Only three open tables from one internet address at a time, so yours is not on the list.";
        if (why.equals("room")) OnlineHost.later(2000, "friends-table", () -> { synchronized (Friends.this) { if (table != null) sendTable(); } });
        return "";
    }

    private void say(String what) { note = what; noteAt = System.currentTimeMillis(); }

    // ------------------------------------------------------------------ small things

    private static void remember(Set<String> s, String c) { while (s.size() >= MAX_BLOCKED) s.remove(s.iterator().next()); s.add(c); }

    /** As typed or pasted -> 12 letters. */
    static String clean(String c) { return c == null ? "" : c.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", ""); }

    /** K7QP-4MXA-W2TB */
    static String show(String c) { return c.replaceAll("(.{4})(?=.)", "$1-"); }

    private static String str(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
    private static boolean bool(JsonObject o, String k) { return "true".equals(str(o, k)); }

    private static List<JsonObject> list(JsonObject o, String k) {
        List<JsonObject> l = new ArrayList<>();
        if (o.has(k) && o.get(k).isJsonArray()) for (JsonElement e : o.getAsJsonArray(k)) if (e.isJsonObject()) l.add(e.getAsJsonObject());
        return l;
    }
}
