// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.InterfaceAddress;
import java.net.MulticastSocket;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Semaphore;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * Decks from the PC to the phone over the home Wi-Fi. Nothing leaves the house, no account, nothing kept anywhere else.
 *
 * PC: POST /api/phone/send {"files":[...]} opens a small port (7782, or a free one) and answers with a code and a link
 * http://<this PC>:7782/d/<CODE>, shown as a QR code. Only the decks picked, only to this network, only with the code; too many
 * wrong codes close it. Open while the window with the code is: the page asks GET /api/phone/send every 2 s and says stop when it
 * goes; without either it closes after leaseMs, and after OPEN_MINUTES in any case. Off unless release.properties says phone=on.
 * Phone: POST /api/phone/get {"link"} (scanned or opened) or {"code"} (typed: the PC is found on the Wi-Fi) only looks: the
 * computer's name and the decks' names. {"take":true} then puts what was shown into the phone's decks. A deck the phone already has
 * with other cards is only replaced with "replace":true, and its old list is kept (DeckUpdate).
 */
final class PhoneDecks {
    static final int PORT = 7782, OPEN_MINUTES = 15, MAX_WRONG = 40;
    /** The window with the code asks every 2 s (a covered one about once a minute): nobody asked for so long = it is gone. */
    static volatile long leaseMs = 60_000;
    /** A caller has this long to say what it wants; more than MAX_SILENT of them at once: the one that waits longest goes. */
    static final int READ_MS = 2000, MAX_SILENT = 16;
    /** The question a phone asks on the Wi-Fi with a typed code; only the PC with that code answers. */
    static volatile int findPort = Integer.getInteger("proliferate.phoneFindPort", 7783);
    private static final String ASK = "proliferate-decks/1 ", ANSWER = "proliferate-decks-here/1 ";
    private static final String CODE = "[A-HJ-NP-Z2-9]{6}";
    private static final int MAX_BYTES = 8 << 20, MAX_DECKS = 1000, MAX_DECK = 200_000;

    private final File decks;
    private Sender sender;
    /** The phone: what the computer sent last, until the player has said yes to it. */
    private byte[] offer;
    private String offerFrom;

    PhoneDecks(File decks) { this.decks = decks; }

    JsonObject api(HttpCall ex, String path, String method, JsonObject body) throws IOException {
        boolean post = method.equals("POST");
        switch (path) {
            case "/api/phone/send": if (!Release.phoneEnabled()) return null; return post ? send(body) : status();
            case "/api/phone/send/stop":
                if (!post || !Release.phoneEnabled()) return null;
                stop();
                return status();
            case "/api/phone/get": return post && (Platform.ANDROID || Release.phoneEnabled()) ? get(body) : null;
            default: return null;
        }
    }

    // ------------------------------------------------------------------ the PC gives

    private synchronized JsonObject send(JsonObject b) throws IOException {
        JsonArray out = new JsonArray();
        Set<String> names = new LinkedHashSet<>();
        if (b.has("files") && b.get("files").isJsonArray()) for (JsonElement e : b.getAsJsonArray("files")) if (e.isJsonPrimitive()) names.add(e.getAsString());
        for (String n : names) {
            File f = AppServer.plainFileIn(decks, n);
            if (f == null || !AppServer.isDeckName(n) || !f.isFile()) return AppServer.error("That deck is not there any more: " + n);
            JsonObject d = new JsonObject();
            d.addProperty("file", f.getCanonicalFile().getName());
            d.addProperty("text", DeckImport.readText(f.toPath()));
            out.add(d);
        }
        if (out.isEmpty()) return AppServer.error("Choose at least one deck.");
        if (OnlineHost.lanAddresses().isEmpty() && !Boolean.getBoolean("proliferate.phoneLoopback"))
            return AppServer.error("This computer is not on a home network. Connect it to the same Wi-Fi as your phone.");
        stop();
        JsonObject all = new JsonObject();
        all.addProperty("proliferate", 1);
        all.addProperty("pc", pcName());
        all.add("decks", out);
        sender = new Sender(all.toString().getBytes(StandardCharsets.UTF_8), out.size());
        return status();
    }

    synchronized void stop() {
        if (sender != null) sender.close();
        sender = null;
    }

    private synchronized JsonObject status() {
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        Sender s = sender;
        boolean open = s != null && s.open();
        if (open) s.asked = System.currentTimeMillis();
        o.addProperty("open", open);
        if (s != null) {
            o.addProperty("decks", s.count);
            o.addProperty("taken", s.taken);   // phones that have fetched them
        }
        if (open) {
            o.addProperty("code", s.code);
            o.addProperty("secondsLeft", Math.max(0, (s.until - System.currentTimeMillis()) / 1000));
            List<String> a = OnlineHost.lanAddresses();
            String host = a.isEmpty() ? "127.0.0.1" : a.get(0);
            o.addProperty("link", "http://" + host + ":" + s.port + "/d/" + s.code);
        }
        return o;
    }

    private static final class Sender {
        final String code = newCode();
        final byte[] decks;
        final int count, port;
        final long until = System.currentTimeMillis() + OPEN_MINUTES * 60_000L;
        final ServerSocket http;
        DatagramSocket find;
        volatile int taken, wrong;
        volatile long asked = System.currentTimeMillis();
        private final java.util.concurrent.LinkedBlockingDeque<Socket> silent = new java.util.concurrent.LinkedBlockingDeque<>();
        private final Semaphore answering = new Semaphore(8);

        Sender(byte[] decks, int count) throws IOException {
            this.decks = decks;
            this.count = count;
            ServerSocket s;
            try { s = bound(PORT); } catch (IOException busy) { s = bound(0); }
            http = s;
            port = s.getLocalPort();
            s.setSoTimeout(1000);
            daemon("phone-decks", this::serve);
            try {
                MulticastSocket m = new MulticastSocket(null);
                find = m;
                m.setReuseAddress(true);
                m.bind(new InetSocketAddress(findPort));
                m.setSoTimeout(1000);
                for (NetworkInterface ni : LanDiscovery.interfaces())
                    try { m.joinGroup(new InetSocketAddress(InetAddress.getByName(LanDiscovery.GROUP), 0), ni); } catch (IOException | RuntimeException e) { /* broadcast reaches us */ }
                daemon("phone-decks-find", this::answer);
            } catch (IOException e) {   // the link and its QR code work without it
                System.err.println("Decks to the phone: a typed code cannot be found (" + e.getMessage() + ")");
            }
        }

        private static ServerSocket bound(int port) throws IOException {
            ServerSocket s = new ServerSocket();
            try { s.bind(new InetSocketAddress(port)); } catch (IOException e) { s.close(); throw e; }
            return s;
        }

        boolean open() {
            long now = System.currentTimeMillis();
            return !http.isClosed() && now < until && now - asked < leaseMs && wrong < MAX_WRONG;
        }

        void close() {
            try { http.close(); } catch (IOException e) { /* closed */ }
            if (find != null) find.close();
        }

        private void serve() {
            while (open()) {
                try {
                    Socket c = http.accept();
                    if (!LanDiscovery.lanSource(c.getInetAddress()) || !open()) { c.close(); continue; }
                    silent.add(c);
                    if (silent.size() > MAX_SILENT) { Socket first = silent.poll(); if (first != null) first.close(); }   // callers that say nothing never keep a phone out
                    daemon("phone-decks-call", () -> { try (c) { one(c); } catch (IOException | RuntimeException e) { /* that phone is gone */ } finally { silent.remove(c); } });
                } catch (SocketTimeoutException e) {
                    // again: closes itself when the time is over
                } catch (IOException e) {
                    break;
                }
            }
            close();
        }

        /** One request: the page a phone's browser opens, or the decks for the app. */
        private void one(Socket c) throws IOException {
            long end = System.nanoTime() + READ_MS * 1_000_000L;
            InputStream in = c.getInputStream();
            StringBuilder head = new StringBuilder();
            while (head.length() < 8192 && (head.length() < 4 || head.indexOf("\r\n\r\n", head.length() - 4) < 0)) {
                long left = (end - System.nanoTime()) / 1_000_000;
                if (left <= 0) return;   // all of it within READ_MS: a letter now and then does not count
                c.setSoTimeout((int) left);
                int b = in.read();
                if (b < 0) break;
                head.append((char) b);
            }
            if (!silent.remove(c) || !answering.tryAcquire()) return;
            try { answer(c, head.toString()); } finally { answering.release(); }
        }

        private void answer(Socket c, String head) throws IOException {
            String[] first = head.split("\r\n", 2)[0].split(" ");
            String path = first.length > 1 ? first[1] : "", want = path.replaceFirst("^/(d|decks|got)/", "").toUpperCase(Locale.ROOT);
            if (first.length < 2 || !first[0].equals("GET") || !path.matches("/(d|decks|got)/[A-Za-z0-9]{6}")) { reply(c, "404 Not Found", "text/plain", "Not here"); return; }
            if (!want.equals(code)) {
                wrong++;
                reply(c, "404 Not Found", path.startsWith("/d/") ? "text/html" : "text/plain", path.startsWith("/d/") ? page("These decks are no longer being sent", "Press Send to phone on your computer again and scan the new code.", null) : "Wrong code");
            } else if (path.startsWith("/decks/")) {
                reply(c, "200 OK", "application/json", decks);
            } else if (path.startsWith("/got/")) {   // the player said yes on the phone
                taken++;
                reply(c, "200 OK", "text/plain", "Thanks");
            } else {
                String host = c.getLocalAddress().getHostAddress() + ":" + port;
                reply(c, "200 OK", "text/html", page(count == 1 ? "1 deck from your computer" : count + " decks from your computer",
                        "This phone and your computer have to be on the same Wi-Fi.", "proliferate://decks/" + host + "/" + code));
            }
        }

        private static String page(String title, String text, String link) {
            return "<!doctype html><html lang=\"en\"><meta charset=\"utf-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\"><title>Proliferate</title>"
                    + "<style>body{margin:0;min-height:100vh;display:grid;place-content:center;gap:16px;padding:24px;box-sizing:border-box;text-align:center;background:#12100e;color:#ece4d6;font:17px/1.5 system-ui,sans-serif}"
                    + "h1{font-size:24px;margin:0}p{margin:0;color:#b9ae9c}a{display:block;padding:16px 24px;border-radius:12px;background:#c9a45c;color:#1a1510;font-weight:600;text-decoration:none}</style>"
                    + "<h1>" + title + "</h1>" + (link == null ? "" : "<a href=\"" + link + "\">Open in Proliferate</a>") + "<p>" + text + "</p></html>";
        }

        private static void reply(Socket c, String status, String type, String text) throws IOException { reply(c, status, type, text.getBytes(StandardCharsets.UTF_8)); }

        private static void reply(Socket c, String status, String type, byte[] b) throws IOException {
            c.getOutputStream().write(("HTTP/1.1 " + status + "\r\nContent-Type: " + type + "; charset=utf-8\r\nContent-Length: " + b.length
                    + "\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            c.getOutputStream().write(b);
            c.getOutputStream().flush();
        }

        private void answer() {
            byte[] buf = new byte[256];
            while (open()) {
                try {
                    DatagramPacket p = new DatagramPacket(buf, buf.length);
                    find.receive(p);
                    String q = new String(buf, 0, p.getLength(), StandardCharsets.US_ASCII).trim();
                    if (!LanDiscovery.lanSource(p.getAddress()) || !q.startsWith(ASK)) continue;
                    if (!q.equals(ASK + code)) { wrong++; continue; }
                    byte[] a = (ANSWER + port).getBytes(StandardCharsets.US_ASCII);
                    find.send(new DatagramPacket(a, a.length, p.getSocketAddress()));
                } catch (SocketTimeoutException e) {
                    // again
                } catch (IOException e) {
                    if (find.isClosed()) return;
                }
            }
        }
    }

    // ------------------------------------------------------------------ the phone takes

    private synchronized JsonObject get(JsonObject b) throws IOException {
        if (b.has("take")) {
            if (offer == null) return AppServer.error("Get the decks from your computer again.");
            JsonObject o = keep(offer, b.has("replace") && b.get("replace").getAsBoolean());
            if (o.has("ok") && o.get("ok").getAsBoolean() && offerFrom != null) { ask(offerFrom); offerFrom = null; }
            return o;
        }
        offer = null;
        String link = str(b, "link").trim(), code = str(b, "code").trim().toUpperCase(Locale.ROOT).replace(" ", "").replace("-", ""), host = null;
        if (!link.isEmpty()) {
            var m = java.util.regex.Pattern.compile("(?:http://|proliferate://decks/)?(\\d{1,3}(?:\\.\\d{1,3}){3}:\\d{1,5})/(?:d/)?([A-Za-z0-9]{6})/?").matcher(link);
            if (!m.matches()) return AppServer.error("That is not a code from Send to phone.");
            host = m.group(1);
            code = m.group(2).toUpperCase(Locale.ROOT);
        }
        if (!code.matches(CODE)) return AppServer.error("The code has 6 letters and numbers.");
        // only ever asks the home network: a link from somewhere else gets nothing from this phone
        if (host != null && !LanDiscovery.lanSource(InetAddress.getByName(host.substring(0, host.indexOf(':'))))) return AppServer.error("That is not a code from Send to phone.");
        byte[] got = null;
        for (int i = 0; host != null && got == null && i < 2; i++) got = fetch(host, code);   // twice: a list cut short on a bad Wi-Fi is refused
        if (got == null && (host = find(code)) != null) got = fetch(host, code);   // the PC has several addresses, or only the code is known
        if (got == null) {
            JsonObject o = AppServer.error("Your computer was not found. Keep the Send to phone window open there, and have both on the same Wi-Fi.");
            o.addProperty("notFound", true);
            return o;
        }
        JsonObject o = look(got);
        if (o.has("decks")) { offer = got; offerFrom = "http://" + host + "/got/" + code; }
        return o;
    }

    /** What the computer sends, without keeping any of it. */
    private static JsonObject look(byte[] got) {
        JsonArray names = new JsonArray();
        String pc;
        try {
            JsonObject all = JsonParser.parseString(new String(got, StandardCharsets.UTF_8)).getAsJsonObject();
            pc = str(all, "pc").replaceAll("\\p{Cntrl}", "").trim();
            for (JsonElement e : all.getAsJsonArray("decks")) if (e.isJsonObject() && names.size() < MAX_DECKS && AppServer.isDeckName(str(e.getAsJsonObject(), "file"))) names.add(str(e.getAsJsonObject(), "file"));
        } catch (RuntimeException e) {
            return AppServer.error("Your computer sent something this version cannot read. Update Proliferate on both.");
        }
        if (names.isEmpty()) return AppServer.error("There are no decks in what your computer sent.");
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.addProperty("pc", pc.length() > 60 ? pc.substring(0, 60) : pc);
        o.add("decks", names);
        return o;
    }

    /** The computer hears that its decks arrived; nothing depends on it. */
    private static void ask(String url) {
        daemon("phone-decks-got", () -> {
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection(java.net.Proxy.NO_PROXY);
                c.setConnectTimeout(4000);
                c.setReadTimeout(4000);
                c.getResponseCode();
                c.disconnect();
            } catch (IOException | RuntimeException e) { /* it says "waiting" a little longer */ }
        });
    }

    /** This computer's name, as its owner knows it ("" when it takes too long to find out). */
    private static String pcName() {
        String n = System.getenv("COMPUTERNAME");
        if (n != null && !n.isBlank()) return n.trim();
        var name = new java.util.concurrent.CompletableFuture<String>();
        // a Mac's name from System Settings: asking the network for it (below) can take longer than the second, then there was none
        if (ProliferateMain.isMac()) daemon("phone-decks-mac", () -> {
            try {
                Process p = new ProcessBuilder("/usr/sbin/scutil", "--get", "ComputerName").redirectError(ProcessBuilder.Redirect.DISCARD).start();
                String s = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).trim();
                if (!s.isEmpty()) name.complete(s);
            } catch (IOException | RuntimeException e) { /* the network's answer then */ }
        });
        daemon("phone-decks-name", () -> { try { name.complete(InetAddress.getLocalHost().getHostName().replaceFirst("\\.(local|lan|home)$", "")); } catch (IOException | RuntimeException e) { name.complete(""); } });
        try { return name.get(1, java.util.concurrent.TimeUnit.SECONDS); } catch (InterruptedException | java.util.concurrent.ExecutionException | java.util.concurrent.TimeoutException e) { return ""; }
    }

    private static byte[] fetch(String host, String code) {
        try {
            HttpURLConnection c = (HttpURLConnection) new URL("http://" + host + "/decks/" + code).openConnection(java.net.Proxy.NO_PROXY);
            c.setConnectTimeout(4000);
            c.setReadTimeout(15_000);
            c.setInstanceFollowRedirects(false);
            try {
                if (c.getResponseCode() != 200) return null;
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] buf = new byte[16384];
                try (InputStream in = c.getInputStream()) {
                    for (int k; (k = in.read(buf)) > 0; ) { o.write(buf, 0, k); if (o.size() > MAX_BYTES) return null; }
                }
                int said = c.getContentLength();
                return said >= 0 && said != o.size() ? null : o.toByteArray();
            } finally {
                c.disconnect();
            }
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /** address:port of the PC that sends decks under this code, or null. */
    static String find(String code) {
        List<DatagramSocket> socks = new ArrayList<>();
        byte[] q = (ASK + code).getBytes(StandardCharsets.US_ASCII);
        try {
            for (NetworkInterface ni : LanDiscovery.interfaces()) for (InterfaceAddress ia : ni.getInterfaceAddresses()) {
                if (!(ia.getAddress() instanceof Inet4Address) || !LanDiscovery.lanSource(ia.getAddress())) continue;
                try {
                    MulticastSocket s = new MulticastSocket(new InetSocketAddress(ia.getAddress(), 0));
                    socks.add(s);
                    s.setTimeToLive(1);
                    s.setBroadcast(true);
                    try { s.setNetworkInterface(ni); } catch (IOException | RuntimeException e) { /* the default route */ }
                } catch (IOException | RuntimeException e) { /* the others may */ }
            }
            try { socks.add(new DatagramSocket(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0))); } catch (IOException e) { /* no loopback */ }
            for (int round = 0; round < 6; round++) {   // Wi-Fi drops such packets now and then: asked again
                if (round % 2 == 0) for (DatagramSocket s : socks) for (String to : List.of(LanDiscovery.GROUP, "255.255.255.255", "127.0.0.1"))
                    if (s.getLocalAddress().isLoopbackAddress() == to.startsWith("127.")) try { s.send(new DatagramPacket(q, q.length, InetAddress.getByName(to), findPort)); } catch (IOException | RuntimeException e) { /* not here */ }
                for (DatagramSocket s : socks) {
                    try {
                        byte[] buf = new byte[256];
                        DatagramPacket p = new DatagramPacket(buf, buf.length);
                        s.setSoTimeout(Math.max(20, 600 / socks.size()));
                        s.receive(p);
                        String a = new String(buf, 0, p.getLength(), StandardCharsets.US_ASCII);
                        if (LanDiscovery.lanSource(p.getAddress()) && a.matches(ANSWER + "\\d{1,5}")) return p.getAddress().getHostAddress() + ":" + a.substring(ANSWER.length());
                    } catch (IOException e) { /* nothing yet */ }
                }
            }
            return null;
        } finally {
            for (DatagramSocket s : socks) s.close();
        }
    }

    /** Into the phone's decks: new ones saved, equal ones left alone, others only with replace. */
    private JsonObject keep(byte[] got, boolean replace) throws IOException {
        JsonArray in;
        try {
            in = JsonParser.parseString(new String(got, StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("decks");
        } catch (RuntimeException e) {
            return AppServer.error("Your computer sent something this version cannot read. Update Proliferate on both.");
        }
        JsonArray saved = new JsonArray(), same = new JsonArray(), changed = new JsonArray();
        decks.mkdirs();
        for (JsonElement e : in) {
            if (!e.isJsonObject() || saved.size() + same.size() + changed.size() >= MAX_DECKS) continue;
            String name = str(e.getAsJsonObject(), "file"), text = str(e.getAsJsonObject(), "text");
            File f = AppServer.plainFileIn(decks, name);
            if (f == null || !AppServer.isDeckName(name) || text.isBlank() || text.length() > MAX_DECK) continue;
            if (!f.exists()) {
                AppServer.writeAtomic(f.toPath(), text);
                saved.add(name);
            } else if (DeckImport.readText(f.toPath()).replace("\r\n", "\n").trim().equals(text.replace("\r\n", "\n").trim())) {
                same.add(name);
            } else if (!replace) {
                changed.add(name);
            } else {
                Files.copy(f.toPath(), DeckUpdate.copyFile(f).toPath());   // the phone's own list stays, as "(before Dec 26)"
                AppServer.writeAtomic(f.toPath(), text);
                saved.add(name);
            }
        }
        JsonObject o = new JsonObject();
        o.addProperty("ok", true);
        o.add("saved", saved);
        o.add("same", same);
        o.add("changed", changed);   // on the phone with other cards: ask, then the same call with "replace":true
        return o;
    }

    private static String str(JsonObject o, String k) { return o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }

    private static String newCode() {
        String abc = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        java.security.SecureRandom r = new java.security.SecureRandom();
        StringBuilder s = new StringBuilder();
        while (s.length() < 6) s.append(abc.charAt(r.nextInt(abc.length())));
        return s.toString();
    }

    private static void daemon(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
    }
}
