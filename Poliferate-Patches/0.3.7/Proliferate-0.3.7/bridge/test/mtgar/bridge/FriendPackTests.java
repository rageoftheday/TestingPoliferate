// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.zip.Inflater;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/**
 * 0.3.6: packed messages to friends over the relay (FriendPack).
 *   friendPack    every message comes out as it went in, whatever changed in between; big boards shrink a lot
 *   relayPacked   a whole game over the relay with one page that unpacks and one that can't: the same messages, and how much each took;
 *                 a relay that doesn't know packed messages gets plain ones
 * main(file): writes the examples test/web/packed.check.mjs reads with the page's own code.
 */
public class FriendPackTests {
    static void check(boolean ok, String what) { LiveTests.check(ok, what); }

    /** What the page does (common/packed.js), in Java. */
    static final class Unpack {
        final Inflater in = new Inflater(true);
        String last = "";
        long packed, plain;

        String read(byte[] frame) throws Exception {
            packed += frame.length;
            int n = (frame[0] & 255) << 24 | (frame[1] & 255) << 16 | (frame[2] & 255) << 8 | frame[3] & 255;
            in.setInput(frame, 4, frame.length - 4);
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int k; (k = in.inflate(buf)) > 0; ) b.write(buf, 0, k);
            check(b.size() == n, "the length in front is right: " + n + ", " + b.size());
            String t = apply(last, b.toString(StandardCharsets.UTF_8));
            if (t.length() > FriendPack.BIG) last = t;
            plain += t.length();
            return t;
        }
    }

    static String apply(String last, String step) {
        if (step.charAt(0) == '=') return step.substring(1);
        StringBuilder o = new StringBuilder();
        for (int at = 1; ; ) {
            int end = step.indexOf(';', at);
            String[] n = step.substring(at, end).split(",");
            int given = Integer.parseInt(n[0]);
            o.append(step, end + 1, end + 1 + given);
            if (n.length == 1) return o.toString();
            int from = Integer.parseInt(n[1]);
            o.append(last, from, from + Integer.parseInt(n[2]));
            at = end + 1 + given;
        }
    }

    static List<String> samples(int count, int size, long seed) {
        Random r = new Random(seed);
        String[] words = {"Llanowar Elves", "\"tapped\":true,", "Jötun Grunt", "\uD83D\uDC09", "\uD83D\uDC09\uD83D\uDC0A", "{\"id\":", "Sol Ring", ",\"counters\":{\"P1P1\":3}", "0", "123;45,6;", "~", "=", "火"};
        List<String> out = new ArrayList<>();
        StringBuilder b = new StringBuilder("{\"type\":\"update\"");
        while (b.length() < size) b.append(words[r.nextInt(words.length)]).append(r.nextInt(50));
        for (int i = 0; i < count; i++) {
            if (r.nextInt(3) == 0) { out.add("{\"type\":\"waitingFor\",\"name\":null,\"n\":" + r.nextInt(9) + "}"); continue; }
            while (b.length() < size / 2) b.append(words[r.nextInt(words.length)]).append(r.nextInt(50));
            for (int k = r.nextInt(6); k > 0; k--) {   // something changes, goes or comes, never half an emoji
                int at = r.nextInt(b.length() - 40), to = at + r.nextInt(40);
                if (Character.isLowSurrogate(b.charAt(at))) at++;
                if (to < b.length() && Character.isLowSurrogate(b.charAt(to))) to++;
                b.replace(at, Math.max(at, to), words[r.nextInt(words.length)] + (r.nextBoolean() ? words[r.nextInt(words.length)] : ""));
            }
            out.add(b.toString());
        }
        return out;
    }

    static byte[] without(byte[] b, int head) { return java.util.Arrays.copyOfRange(b, head, b.length); }

    static void friendPack() throws Exception {
        for (int seed = 0; seed < 30; seed++) {
            FriendPack p = new FriendPack();
            Unpack u = new Unpack();
            int n = 0;
            for (String t : samples(60, 500 + seed * 3000, seed)) {
                byte[] b = p.pack("M12:", t);
                check(new String(b, 0, 4, StandardCharsets.US_ASCII).equals("M12:"), "the friend's number stands in front");
                String got = u.read(without(b, 4));
                check(got.equals(t), "message " + n + " of set " + seed + " comes out as it went in");
                n++;
            }
            if (seed == 29) System.out.println("  " + n + " messages, " + u.plain / 1024 + " KB as " + u.packed / 1024 + " KB (" + u.plain / u.packed + "x)");
            p.end();
            check(p.pack("M12:", "x") == null, "nothing after the end");
        }
        check(apply("", FriendPack.changes("", "abc")).equals("abc"), "no last message");
        String same = "abcdefgh".repeat(2000);
        check(apply(same, FriendPack.changes(same, same)).equals(same) && FriendPack.changes(same, same).length() < 40, "the same again is a few characters");
    }

    static void relayPacked() throws Exception {
        try (var p = new FriendsLinkTests.Party(3, 0, true)) {
            var gus = p.join("Gus", true);
            var olga = p.join("Olga", true);
            var ben = p.join("Ben", true);
            gus.packs = ben.packs = true;
            p.start();
            OnlineTests.waitFor(() -> gus.asked.get() > 25 && olga.asked.get() > 25 && ben.asked.get() > 25 || gus.over, 240000, () -> "everybody plays: " + gus.asked + " " + olga.asked + " " + ben.asked + " " + gus.error);
            check(gus.ws.closeCode < 0 && olga.ws.closeCode < 0, "nobody was cut");
            check(gus.unpack != null && gus.unpack.packed > 0, "Gus gets packed messages");
            check(olga.unpack == null, "Olga, who can't read them, doesn't");
            System.out.println("  Gus: " + gus.unpack.plain / 1024 + " KB came as " + gus.unpack.packed / 1024 + " KB (" + gus.unpack.plain / Math.max(1, gus.unpack.packed) + "x)");
            check(gus.unpack.plain > 20 * gus.unpack.packed, "at least twenty times smaller");
            gus.ws.abort();   // a new connection starts from nothing
            gus.sit();
            OnlineTests.waitFor(() -> gus.rejoined, 20000, () -> "Gus is back: " + gus.error);
            int n = gus.asked.get();
            OnlineTests.waitFor(() -> gus.asked.get() > n + 2 || gus.over, 120000, "and plays on");
        }
    }

    public static void main(String[] a) throws Exception {
        JsonObject o = new JsonObject();
        JsonArray ms = new JsonArray(), fs = new JsonArray();
        FriendPack p = new FriendPack();
        for (String t : samples(24, 5000, 7)) { ms.add(t); fs.add(java.util.Base64.getEncoder().encodeToString(p.pack("", t))); }
        byte[] bomb = p.pack("", "0".repeat(3_000_000));
        o.add("messages", ms);
        o.add("frames", fs);
        o.addProperty("three", java.util.Base64.getEncoder().encodeToString(bomb));   // 3 MB of zeros
        java.nio.file.Files.writeString(java.nio.file.Path.of(a[0]), o.toString());
    }
}
