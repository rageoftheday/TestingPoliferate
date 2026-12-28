// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.File;
import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Decks from the PC to the phone (PhoneDecks), two apps on one computer. */
final class PhoneDeckTests {
    private PhoneDeckTests() {}

    static void sendAndGet() throws Exception {
        System.setProperty("proliferate.phoneLoopback", "true");
        System.setProperty("proliferate.phone", "on");
        PhoneDecks.findPort = 17783;
        Path dir = Files.createTempDirectory("phone-decks");
        File pc = dir.resolve("pc").toFile(), phone = dir.resolve("phone").toFile();
        pc.mkdirs();
        String elves = "1 Llanowar Elves (M19) 314\r\n99 Forest\r\n";
        Files.writeString(pc.toPath().resolve("Elves.txt"), elves);
        Files.writeString(pc.toPath().resolve("Æther & Søn.txt"), "100 Island");
        Files.writeString(pc.toPath().resolve("Secret.txt"), "100 Swamp");
        PhoneDecks a = new PhoneDecks(pc), b = new PhoneDecks(phone);
        try {
            check(!ok(call(a, "send", "{\"files\":[]}")) && !ok(call(a, "send", "{\"files\":[\"../prefs.json\"]}")), "nothing chosen, or a file that is no deck: refused");
            JsonObject s = call(a, "send", "{\"files\":[\"Elves.txt\",\"Æther & Søn.txt\"]}");
            String code = s.get("code").getAsString(), link = s.get("link").getAsString();
            check(ok(s) && s.get("open").getAsBoolean() && code.matches("[A-Z2-9]{6}") && link.endsWith("/d/" + code) && link.length() < 60, "a code and a short link: " + link);

            JsonObject g = call(b, "get", "{\"take\":true}");
            check(!ok(g), "nothing is taken that was not shown: " + g);
            g = call(b, "get", "{\"link\":\"" + link + "\"}");
            check(ok(g) && !g.get("pc").getAsString().isEmpty() && g.getAsJsonArray("decks").size() == 2 && g.toString().contains("Elves.txt") && !phone.exists(), "shown first: which computer, which decks; nothing is kept yet");
            check(call(a, "send", null).get("taken").getAsInt() == 0, "the PC does not say done before that");
            g = call(b, "get", "{\"take\":true}");
            check(ok(g) && g.getAsJsonArray("saved").size() == 2 && !new File(phone, "Secret.txt").exists(), "both chosen decks came, the other stayed: " + g);
            check(Files.readString(phone.toPath().resolve("Elves.txt")).equals(elves), "with the same art");
            check(ok(call(b, "get", "{\"code\":\"" + code.toLowerCase() + "\"}")), "the typed code finds the PC by itself");
            g = call(b, "get", "{\"take\":true}");
            check(ok(g) && g.getAsJsonArray("same").size() == 2 && g.getAsJsonArray("saved").isEmpty(), "nothing twice: " + g);

            Files.writeString(phone.toPath().resolve("Elves.txt"), "100 Forest");
            call(b, "get", "{\"link\":\"" + link + "\"}");
            g = call(b, "get", "{\"take\":true}");
            check(g.getAsJsonArray("changed").size() == 1 && Files.readString(phone.toPath().resolve("Elves.txt")).equals("100 Forest"), "a deck changed on the phone is not written over unasked: " + g);
            g = call(b, "get", "{\"take\":true,\"replace\":true}");
            check(g.getAsJsonArray("saved").size() == 1 && phone.list((d, n) -> n.startsWith("Elves (before")).length == 1, "replaced when asked, the old list is kept");
            for (int i = 0; i < 50 && call(a, "send", null).get("taken").getAsInt() < 3; i++) Thread.sleep(100);
            check(call(a, "send", null).get("taken").getAsInt() == 3, "the PC sees that they were taken");

            String base = link.substring(0, link.indexOf("/d/"));
            check(status(base + "/d/" + code) == 200 && status(base + "/decks/ZZZZZZ") == 404 && status(base + "/") == 404 && status(base + "/decks/../Secret.txt") == 404, "nothing without the code");
            check(!ok(call(b, "get", "{\"link\":\"http://93.184.216.34:80/d/" + code + "\"}")) && !ok(call(b, "get", "{\"link\":\"hello\"}")) && !ok(call(b, "get", "{\"code\":\"12\"}")), "only the home network is asked");
            for (int i = 0; i < PhoneDecks.MAX_WRONG; i++) try { status(base + "/decks/ZZZZZZ"); } catch (java.io.IOException closed) { break; }
            check(!call(a, "send", null).get("open").getAsBoolean(), "too many wrong codes close it");

            s = call(a, "send", "{\"files\":[\"Elves.txt\"]}");
            a.stop();
            g = call(b, "get", "{\"code\":\"" + s.get("code").getAsString() + "\"}");
            check(!ok(g) && g.has("notFound"), "closed on the PC: said so");
        } finally {
            a.stop();
            System.clearProperty("proliferate.phone");
            try (var w = Files.walk(dir)) { w.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete()); }
        }
    }

    /** The window with the code is gone without a word: the port closes by itself. While the page asks, it stays; never longer than the code. */
    static void closesWithTheWindow() throws Exception {
        try (Pc pc = new Pc()) {
            PhoneDecks.leaseMs = 2500;
            for (int i = 0; i < 6; i++) { Thread.sleep(1000); check(call(pc.app, "send", null).get("open").getAsBoolean(), "the page asks: open after " + (i + 1) + " s"); }
            check(pc.said().startsWith("HTTP/1.1 200"), "and answers");
            long from = System.nanoTime();
            while (pc.listens() && System.nanoTime() - from < 8_000_000_000L) Thread.sleep(100);
            check(!pc.listens(), "nobody asks: the port is closed after " + (System.nanoTime() - from) / 1_000_000 + " ms");
            check(!call(pc.app, "send", null).get("open").getAsBoolean(), "and the page would say so");
        } finally { PhoneDecks.leaseMs = 60_000; }
        check(PhoneDecks.leaseMs == 60_000 && PhoneDecks.OPEN_MINUTES == 15, "a minute without the page, 15 minutes at most");
        // the page goes (loaded again, or the app closed) and says stop: at once, and that is no page that came back (TesterServer.pageClosed)
        String s = Files.readString(LiveTests.bridge.resolve("web/app/common/decklink.js"));
        check(s.contains("addEventListener('pagehide', gone)") && s.contains("sendBeacon('/api/phone/send/stop'"), "the page says stop when it goes");
    }

    /** Callers that connect and say nothing, or a letter a second, never keep the phone out. */
    static void silentCallers() throws Exception {
        List<Socket> silent = new ArrayList<>();
        try (Pc pc = new Pc()) {
            for (int i = 0; i < 60; i++) silent.add(new Socket("127.0.0.1", pc.port));
            long from = System.nanoTime();
            String r = pc.said();
            long ms = (System.nanoTime() - from) / 1_000_000;
            check(r.startsWith("HTTP/1.1 200") && ms < 1000, "60 silent callers, and the phone gets its decks in " + ms + " ms");
            Socket slow = new Socket("127.0.0.1", pc.port);
            silent.add(slow);
            from = System.nanoTime();
            boolean out = false;
            for (int i = 0; i < 12 && !out; i++) {
                try { slow.getOutputStream().write('G'); slow.getOutputStream().flush(); Thread.sleep(400); slow.setSoTimeout(1); out = slow.getInputStream().read() < 0; }
                catch (java.net.SocketTimeoutException e) { /* still there */ } catch (java.io.IOException e) { out = true; }
            }
            ms = (System.nanoTime() - from) / 1_000_000;
            check(out && ms < 4000, "a caller that says a letter now and then is gone after " + ms + " ms");
        } finally { for (Socket s : silent) s.close(); }
    }

    /** release.properties phone=off (today's): no trace. The switch alone brings it back. */
    static void hiddenUntilSwitchedOn() throws Exception {
        System.clearProperty("proliferate.phone");
        check(!Release.phoneEnabled(), "off in this build (release.properties)");
        Path dir = Files.createTempDirectory("phone-off"), decks = Files.createDirectories(dir.resolve("decks")), web = Files.createDirectories(dir.resolve("web"));
        Files.writeString(decks.resolve("Elves.txt"), "99 Forest");
        TesterServer t = new TesterServer(decks.toFile(), Files.createDirectories(dir.resolve("results")).toFile(), web.resolve("tester.html").toFile());
        int port;
        try (ServerSocket free = new ServerSocket(0)) { port = free.getLocalPort(); }
        t.enableApp(port + 1);
        t.start(port);
        String base = "http://127.0.0.1:" + port;
        System.setProperty("proliferate.phoneLoopback", "true");
        PhoneDecks.findPort = 17783;
        try {
            for (String p : List.of("/api/phone/send", "/api/phone/send/stop", "/api/phone/get")) check(post(base + p, "{\"files\":[\"Elves.txt\"]}").startsWith("404"), "off: " + p + " does not exist");
            check(status(base + "/api/phone/send") == 404 && !text(base + "/api/status").contains("sendToPhone"), "off: the page is not told of it");
            System.setProperty("proliferate.phone", "on");
            check(text(base + "/api/status").contains("sendToPhone") && post(base + "/api/phone/send", "{\"files\":[\"Elves.txt\"]}").startsWith("200"), "on: there");
            check(post(base + "/api/phone/send/stop", "").startsWith("200") && text(base + "/api/phone/send").contains("\"open\": false"), "an empty stop, as the page sends it when it goes");
        } finally {
            System.clearProperty("proliferate.phone");
            t.shutdown();
        }
    }

    /** A PC that sends one deck. */
    private static final class Pc implements AutoCloseable {
        final Path dir = Files.createTempDirectory("phone-pc");
        final PhoneDecks app = new PhoneDecks(dir.toFile());
        final String code;
        final int port;
        Pc() throws Exception {
            System.setProperty("proliferate.phone", "on");
            System.setProperty("proliferate.phoneLoopback", "true");
            PhoneDecks.findPort = 17783;
            Files.writeString(dir.resolve("Elves.txt"), "99 Forest");
            JsonObject s = call(app, "send", "{\"files\":[\"Elves.txt\"]}");
            code = s.get("code").getAsString();
            port = java.net.URI.create(s.get("link").getAsString()).getPort();
        }
        String said() throws Exception {
            try (Socket c = new Socket("127.0.0.1", port)) {
                c.setSoTimeout(5000);
                c.getOutputStream().write(("GET /decks/" + code + " HTTP/1.1\r\n\r\n").getBytes());
                return new String(c.getInputStream().readAllBytes());
            }
        }
        boolean listens() { try (Socket c = new Socket("127.0.0.1", port)) { return true; } catch (java.io.IOException e) { return false; } }
        @Override public void close() throws Exception { app.stop(); System.clearProperty("proliferate.phone"); Files.deleteIfExists(dir.resolve("Elves.txt")); Files.delete(dir); }
    }

    private static String text(String url) throws Exception { try (var in = new URL(url).openStream()) { return new String(in.readAllBytes()); } }
    private static String post(String url, String body) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setRequestMethod("POST");
        c.setDoOutput(true);
        c.getOutputStream().write(body.getBytes());
        return c.getResponseCode() + "";
    }

    private static int status(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setReadTimeout(5000);
        return c.getResponseCode();
    }

    private static JsonObject call(PhoneDecks p, String what, String body) throws Exception {
        return p.api(null, "/api/phone/" + what, body == null ? "GET" : "POST", body == null ? null : JsonParser.parseString(body).getAsJsonObject());
    }

    private static boolean ok(JsonObject o) { return o.has("ok") && o.get("ok").getAsBoolean(); }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("  ok: " + what);
    }
}
