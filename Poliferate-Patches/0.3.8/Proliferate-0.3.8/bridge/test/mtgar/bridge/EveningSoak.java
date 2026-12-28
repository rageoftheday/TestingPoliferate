// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import forge.deck.Deck;

/**
 * A whole evening of friends at once: many rooms on one relay, 2 to 4 people in each (some with an AI seat), whole games one after the other by
 * automatic players, everybody over the relay. Looks at: rooms that stand still, errors, hidden cards in what each friend is sent, whether what
 * arrives is what was sent, how long a question takes to arrive, memory. FriendsSoak plays one table at a time, with every kind of trouble.
 *
 *   java -Dproliferate.online=on ... mtgar.bridge.EveningSoak BRIDGE_DIR ROOMS SECONDS SEED      (RELAY=cloudflare: the relay as it is online)
 */
final class EveningSoak {
    private EveningSoak() {}

    /** What went wrong -> how often (the same with other numbers or names counts as one). */
    static final Map<String, Integer> faults = new java.util.LinkedHashMap<>();
    static final Set<String> kinds = new java.util.HashSet<>();
    static final Map<String, Integer> count = new TreeMap<>();
    static final List<Integer> delays = java.util.Collections.synchronizedList(new ArrayList<>());
    static final List<Integer> turns = java.util.Collections.synchronizedList(new ArrayList<>()), seconds = java.util.Collections.synchronizedList(new ArrayList<>());
    static void count(String k, int n) { synchronized (count) { count.merge(k, n, Integer::sum); } }
    static void fault(String t) { String kind = t.replaceAll("[A-Z][a-z]+\\d+|\\d+", "#"); synchronized (faults) { if (kinds.add(kind)) faults.put(t.length() > 700 ? t.substring(0, 700) : t, 1); else count("again: " + (kind.length() > 90 ? kind.substring(0, 90) : kind), 1); } }
    static volatile long until;

    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static JsonObject obj(String s) { return OnlineTests.obj(s); }
    private static Object field(Object o, String n) throws Exception { var f = o.getClass().getDeclaredField(n); f.setAccessible(true); return f.get(o); }

    static final AtomicInteger next = new AtomicInteger(1);

    /** One person: the lobby line, the table line, and an automatic player. */
    static final class Person {
        final String name, url, ip = "10.1." + next.get() / 250 + "." + next.getAndIncrement() % 250;   // (everybody from a home of their own: the relay allows 32 links per address)
        volatile OnlineTests.Ws lobby, ws;
        volatile GreedyPolicy policy;
        volatile String key = "", token = "";
        volatile JsonObject over;
        volatile long asked = -1;
        volatile boolean stop, welcome, wrong;
        int again;
        final RandomPolicy other = new RandomPolicy(5);
        final AtomicInteger answers = new AtomicInteger();
        LeakTests.Wire wire;
        final Map<Long, Long> sentAt = new ConcurrentHashMap<>();
        /** The last messages this seat was sent, as text: what arrives has to be one of them. */
        final Set<String> sent = ConcurrentHashMap.newKeySet();
        Person(String name, String url) { this.name = name; this.url = url; }

        void got(JsonObject m, java.util.function.Consumer<JsonObject> reply) {
            String type = str(m, "type");
            if (type.equals("welcome")) welcome = true;
            if (type.equals("gameOver")) over = m;
            if (type.equals("error")) { count("answers the game sent back with words", 1); wrong = true; }   // (this player sees only the simplest answer)
            if (m.has("state") && !type.equals("welcome")) { if (!sent.remove(m.toString())) count("arrived otherwise than sent: " + type, 1); else count("arrived as sent", 1); }
            if (!type.equals("decision")) return;
            long seq = m.get("seq").getAsLong();
            Long t = sentAt.remove(seq);
            if (t != null) delays.add((int) ((System.nanoTime() - t) / 1000));
            asked = System.currentTimeMillis();
            if (wrong) again++; else again = 0;
            if (again == 40) fault(name + " is asked the same again and again: " + str(m, "kind") + " " + str(m, "message"));
            JsonObject r = wrong ? other.onMessage(m) : policy.onMessage(m);
            wrong = false;
            answers.incrementAndGet();
            asked = -1;
            if (r != null) reply.accept(r);
        }

        void sit() {
            OnlineTests.Ws w = ws = OnlineTests.Ws.open(url, "X-Forwarded-For", ip);
            w.send("{\"type\":\"join\",\"token\":\"" + token + "\",\"hb\":1}");
            Thread t = new Thread(() -> {
                while (!stop && ws == w) try {
                    String s = w.next(200);
                    if (s == null) { if (w.closeCode >= 0) return; continue; }
                    JsonObject m = JsonParser.parseString(s).getAsJsonObject();
                    if (str(m, "type").equals("hb")) { w.send(s); continue; }
                    got(m, r -> w.send(r));
                } catch (InterruptedException e) { return; } catch (RuntimeException e) { if (ws == w && !stop && w.closeCode < 0) fault(name + "'s page broke: " + e + " " + Arrays.stream(e.getStackTrace()).limit(3).toList()); return; }
            }, "table-" + name);
            t.setDaemon(true);
            t.start();
        }
    }

    static void room(int no, int relayPort, long seed, List<String> precons) throws Exception {
        Random r = new Random(seed * 1000 + no);
        int people = 2 + no % 3, ai = no % 4 == 3 && people < 4 ? 1 : 0;
        Path tmp = Files.createTempDirectory("evening"), decks = Files.createDirectories(tmp.resolve("my-decks"));
        AppServer app = new AppServer(decks.toFile(), LiveTests.bridge.resolve("web"), OnlineTests.freePort());
        app.prefs = null;
        app.value.setRecords(tmp.resolve("rec.json"));
        app.configureOnline(OnlineTests.freePort(), "127.0.0.1", "ws://127.0.0.1:" + relayPort);
        OnlineHost on = app.online();
        List<Person> friends = new ArrayList<>();
        Person hana = new Person("Hana" + no, "");
        WebSocketClientChannel table = null;
        try {
            JsonArray seats = new JsonArray();
            for (int i = 1; i < people; i++) seats.add(obj("{'kind':'friend'}"));
            for (int i = 0; i < ai; i++) seats.add(obj("{'kind':'ai'}"));
            JsonObject h = obj("{'name':'" + hana.name + "','format':'commander','deck':{'random':true},'lan':false,'online':true}");
            h.add("seats", seats);
            JsonObject o = on.host(h);
            if (!o.has("code")) { fault("room " + no + " did not open: " + o); return; }
            String code = str(o, "code");
            OnlineTests.waitFor(() -> "ready".equals(str(on.hostView().getAsJsonObject("online"), "status")), 60000, "room " + no + " is online");
            for (int i = 1; i < people; i++) {
                Person f = new Person(new String[] {"Ann", "Ben", "Cid"}[i - 1] + no, "ws://127.0.0.1:" + relayPort + "/g/" + code);
                f.lobby = OnlineTests.Ws.open(f.url, "X-Forwarded-For", f.ip);
                f.lobby.send("{\"type\":\"hello\",\"room\":\"" + code + "\",\"name\":\"" + f.name + "\",\"v\":1}");
                JsonObject l = f.lobby.nextOfType("lobby", 20000);
                if (l == null) { fault("room " + no + ": " + f.name + " doesn't get in"); return; }
                f.key = str(l, "key");
                friends.add(f);
            }
            List<Person> all = new ArrayList<>(List.of(hana));
            all.addAll(friends);
            for (int game = 0; System.currentTimeMillis() < until - 20_000; game++) {
                for (Person f : friends) {
                    f.lobby.in.clear();
                    f.lobby.send("{\"type\":\"deck\",\"precon\":\"" + precons.get(r.nextInt(precons.size())) + "\"}");
                    if (f.lobby.nextOfType("deckOk", 30000) == null) { f.lobby.send("{\"type\":\"deck\",\"random\":true}"); f.lobby.nextOfType("deckOk", 30000); }
                    f.lobby.send("{\"type\":\"ready\",\"ready\":true}");
                }
                OnlineTests.waitFor(() -> { int n = 0; for (var s : on.hostView().getAsJsonArray("seats")) if (s.getAsJsonObject().has("id") && s.getAsJsonObject().get("ready").getAsBoolean()) n++; return n == friends.size(); }, 40000, () -> "room " + no + " all ready: " + on.hostView().getAsJsonArray("seats"));
                for (Person p : all) { p.over = null; p.welcome = false; p.policy = new GreedyPolicy(p.name); p.sent.clear(); p.sentAt.clear(); p.asked = -1; }
                long t0 = System.currentTimeMillis();
                JsonObject st = on.start(new JsonObject());
                if (!st.has("ws")) { fault("room " + no + " did not start: " + st); return; }
                LeakTests.Truth truth = listen(app, all);
                WebSocketClientChannel ht = table = new WebSocketClientChannel(st.get("ws").getAsString(), 1);
                Thread t = new Thread(() -> { try { JsonObject m; while ((m = ht.receive()) != null) hana.got(m, ht::send); } catch (RuntimeException e) { fault("the host's page broke: " + e); } }, "host-" + no);
                t.setDaemon(true);
                t.start();
                for (Person f : friends) {
                    JsonObject s = f.lobby.nextOfType("start", 20000);
                    if (s == null) { fault("room " + no + ": " + f.name + " isn't told that the game starts"); return; }
                    f.token = str(s, "token");
                    f.sit();
                }
                Person drops = r.nextInt(3) == 0 ? friends.get(r.nextInt(friends.size())) : null;
                int at = 15 + r.nextInt(60), last = -1;
                long moved = System.currentTimeMillis();
                boolean cut = false;
                while (!all.stream().allMatch(p -> p.over != null)) {
                    Thread.sleep(40);
                    long now = System.currentTimeMillis();
                    int n = all.stream().mapToInt(p -> p.answers.get()).sum();
                    if (n != last) { last = n; moved = now; }
                    if (drops != null && drops.answers.get() > at && drops.over == null) { drops.ws.abort(); Thread.sleep(300 + r.nextInt(1500)); drops.sit(); drops = null; count("dropped and back", 1); }
                    if (now - moved > 60_000 && ai == 0 || now - moved > 150_000) { fault("room " + no + " stands still for " + (now - moved) / 1000 + " s, turn " + turn(truth) + ": " + app.status()); cut = true; break; }
                    if (now > until + 30_000) { cut = true; break; }
                }
                for (Person p : all) {
                    if (p.wire != null) { count("messages looked through for hidden cards", p.wire.messages); count("hidden cards in them", p.wire.hiddenCards); p.wire.leaks.forEach((k, v) -> fault("LEAK to " + p.name + ": " + k + " x" + v + ": " + p.wire.first.get(k))); }
                    count("answers", p.answers.getAndSet(0));
                }
                if (cut) { count("games cut off at the end of the evening", 1); return; }
                count("whole games", 1); count("whole games with " + people + " people" + (ai > 0 ? " and an AI" : ""), 1);
                turns.add(turn(truth)); seconds.add((int) ((System.currentTimeMillis() - t0) / 1000));
                String w = String.valueOf(hana.over.get("winner"));
                for (Person f : friends) if (!w.equals(String.valueOf(f.over.get("winner")))) fault("room " + no + ": two winners, " + w + " and " + f.over.get("winner"));
                HttpCall c = (HttpCall) Proxy.newProxyInstance(HttpCall.class.getClassLoader(), new Class<?>[] { HttpCall.class }, (x, m, a) -> m.getName().equals("getRequestBody") ? new java.io.ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8)) : null);
                JsonObject again = null;
                for (int i = 0; i < 100 && (again == null || !again.has("code")); i++) { Thread.sleep(100); again = on.api(c, "/api/online/again", "POST"); }
                if (again == null || !again.has("code")) { fault("room " + no + " doesn't open again: " + again); return; }
                for (Person f : friends) if (f.lobby.closeCode >= 0) { f.lobby = OnlineTests.Ws.open(f.url, "X-Forwarded-For", f.ip); f.lobby.send("{\"type\":\"hello\",\"room\":\"" + code + "\",\"name\":\"" + f.name + "\",\"v\":1,\"key\":\"" + f.key + "\"}"); }
                Thread.sleep(1500);
            }
        } finally {
            for (Person f : friends) f.stop = true;
            on.stopHosting("test over");
            app.stop("test over");
            for (Person f : friends) { if (f.lobby != null) f.lobby.abort(); if (f.ws != null) f.ws.abort(); }
        }
    }

    private static int turn(LeakTests.Truth t) { return t == null || t.game == null ? 0 : t.game.getPhaseHandler().getTurn(); }

    /** Between the game and every person's connection: only looks. */
    static LeakTests.Truth listen(AppServer app, List<Person> all) throws Exception {
        Object session = field(app, "game");
        LeakTests.Truth truth = new LeakTests.Truth();
        List<Object> chans = new ArrayList<>(List.of(field(session, "human")));
        for (Object c : (List<?>) field(session, "remotes")) if (c != null) chans.add(c);
        @SuppressWarnings("unchecked") List<Deck> decks = (List<Deck>) field(session, "decks");
        Set<String> every = new java.util.HashSet<>(), commanders = new java.util.HashSet<>();
        StringBuilder texts = new StringBuilder();
        for (Deck d : decks) {
            if (d.has(forge.deck.DeckSection.Commander)) for (var c : d.get(forge.deck.DeckSection.Commander)) commanders.add(c.getKey().getName());
            for (var c : d.getAllCardsInASinglePool()) if (every.add(c.getKey().getName())) for (var face : c.getKey().getRules().getAllFaces()) texts.append(face.getName().equals(c.getKey().getName()) ? "" : face.getName()).append('\n').append(face.getOracleText()).append('\n');
            texts.append(d.getName()).append('\n');
        }
        String t = texts.toString();
        for (String n : every) if (n.length() >= 9 && n.contains(" ") && !commanders.contains(n) && !t.contains(n) && every.stream().noneMatch(o -> !o.equals(n) && o.contains(n))) truth.names.add(n);
        for (int i = 0; i < all.size(); i++) {
            Person p = all.get(i);
            LeakTests.Wire wire = p.wire = new LeakTests.Wire(p.name, truth);
            for (var c : decks.get(i).getAllCardsInASinglePool()) wire.knows.add(c.getKey().getName());
            var f = chans.get(i).getClass().getDeclaredField("inner");
            f.setAccessible(true);
            Channel inner = (Channel) f.get(chans.get(i));
            f.set(chans.get(i), Proxy.newProxyInstance(Channel.class.getClassLoader(), new Class<?>[] { Channel.class }, (x, m, a) -> {
                if (m.getName().equals("send")) {
                    JsonObject o = (JsonObject) a[0];
                    try { synchronized (truth) { if (o.has("state")) truth.begin(ViewJson.lastViewedGame()); wire.read(o); } } catch (RuntimeException e) { count("test: reading along broke: " + e, 1); }
                    if (o.has("state")) { if (p.sent.size() > 400) p.sent.clear(); p.sent.add(o.toString()); }
                    if ("decision".equals(str(o, "type"))) p.sentAt.put(o.get("seq").getAsLong(), System.nanoTime());
                }
                try { return m.invoke(inner, a); } catch (InvocationTargetException e) { throw e.getCause(); }
            }));
        }
        return truth;
    }

    static long heap() throws InterruptedException { for (int i = 0; i < 3; i++) { System.gc(); Thread.sleep(150); } return (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) >> 20; }
    private static String spread(List<Integer> l, double by) {
        List<Integer> s = new ArrayList<>(l);
        s.sort(null);
        if (s.isEmpty()) return "none";
        return String.format("%d, half under %.1f, 95 of 100 under %.1f, 99 under %.1f, worst %.1f", s.size(), s.get(s.size() / 2) / by, s.get(s.size() * 95 / 100) / by, s.get(s.size() * 99 / 100) / by, s.get(s.size() - 1) / by);
    }

    public static void main(String[] args) throws Exception {
        LiveTests.bridge = Path.of(args[0]);
        Files.createDirectories(LiveTests.bridge.resolve("out"));
        int rooms = Integer.parseInt(args[1]);
        long secs = Long.parseLong(args[2]), seed = Long.parseLong(args[3]);
        var out = System.out;
        System.setProperty("proliferate.online", "on");
        LiveGame.initForge();
        List<String> precons = LiveGame.preconNames();
        int port = OnlineTests.freePort();
        Process relay = OnlineTests.startRelay(port, "--rooms-per-ip", "400", "--trust-proxy", "true");
        long before = heap();
        until = System.currentTimeMillis() + secs * 1000;
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < rooms; i++) {
            int no = i;
            Thread t = new Thread(() -> { try { room(no, port, seed, precons); } catch (Throwable e) { fault("room " + no + " broke off: " + e + " " + Arrays.stream(e.getStackTrace()).filter(x -> x.getClassName().startsWith("mtgar")).limit(4).toList()); } }, "room-" + no);
            all.add(t);
            t.start();
            Thread.sleep(150);
        }
        StringBuilder mem = new StringBuilder();
        while (all.stream().anyMatch(Thread::isAlive)) {
            Thread.sleep(1000);
            if ((System.currentTimeMillis() - until + secs * 1000) / 60000 > mem.chars().filter(c -> c == ' ').count()) mem.append(heap()).append(' ');
        }
        Thread.sleep(3000);
        long after = heap(), rss = 0;
        for (ProcessHandle p : java.util.stream.Stream.concat(relay.descendants(), java.util.stream.Stream.of(relay.toHandle())).toList()) {
            Process w = new ProcessBuilder("tasklist", "/fi", "pid eq " + p.pid(), "/fo", "csv", "/nh").start();
            String s = new String(w.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            int k = s.lastIndexOf(",\"");
            if (k > 0) rss += Long.parseLong("0" + s.substring(k).replaceAll("\\D", "")) / 1024;
        }
        out.println("EVENING " + rooms + " rooms, " + secs + " s, seed " + seed);
        count.forEach((k, v) -> out.println("  " + k + ": " + v));
        out.println("  turns: " + spread(turns, 1) + "\n  seconds a game: " + spread(seconds, 1) + "\n  delay of a question from the game to the player, ms: " + spread(delays, 1000));
        out.println("  memory of the app, MB: " + before + " before, each minute " + mem + ", " + after + " after; relay " + rss + " MB; threads left " + Thread.activeCount());
        out.println("  faults: " + faults.size());
        faults.keySet().stream().limit(14).forEach(f -> out.println("  - " + f.replace('\n', ' ')));
        relay.destroy();
        System.exit(0);
    }
}
