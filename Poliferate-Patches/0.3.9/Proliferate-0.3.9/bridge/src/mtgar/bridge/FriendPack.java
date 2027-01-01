// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.Deflater;

/**
 * 0.3.6 play with friends: messages to one friend over the relay, packed (the page unpacks them: web/app/common/packed.js). The host's PC
 * uploads every table once per friend: at full speed on a long board that was 21 Mbit/s with three friends.
 *
 * Two steps, both remembering what this same connection got before (a new connection starts with nothing, so there is nothing to get out of step):
 *   1. a big message (over BIG characters) is written as what changed since the last big one: "~" and then, over and over,
 *      "<characters given here>,<start>,<characters to copy from the last big one>;" + the given characters; the last piece has only its
 *      count ("12;..."). Anything else is "=" + the message.
 *   2. all of that goes through one deflate stream (raw, flushed after every message).
 * One WebSocket message: 4 bytes = the length of step 1 in UTF-8 bytes (big endian), then the deflated bytes.
 * Only this direction: friends send little, and the host never unpacks anything from outside.
 */
final class FriendPack {
    static final int BIG = 2000, BLOCK = 32;
    /** The page refuses bigger ones (packed.js MAX); a message like that goes out without its board (WireSize.fit). */
    static final int MAX = 8 << 20;

    private final Deflater deflater = new Deflater(6, true);
    private String last = "";
    private boolean over;
    long in, out;   // characters and bytes so far (tests, the log)

    /** head + the packed message, or null when the connection is over. */
    synchronized byte[] pack(String head, String text) {
        if (over) return null;
        String step = "=" + text;
        if (text.length() > BIG) {
            if (!last.isEmpty()) {
                String d = changes(last, text);
                if (d.length() < text.length()) step = d;
            }
            last = text;
        }
        byte[] raw = step.getBytes(StandardCharsets.UTF_8);
        ByteArrayOutputStream b = new ByteArrayOutputStream(256 + raw.length / 8);
        byte[] h = head.getBytes(StandardCharsets.US_ASCII);
        b.write(h, 0, h.length);
        for (int s = 24; s >= 0; s -= 8) b.write(raw.length >>> s);
        deflater.setInput(raw);
        byte[] buf = new byte[8192];
        int n;
        do { n = deflater.deflate(buf, 0, buf.length, Deflater.SYNC_FLUSH); b.write(buf, 0, n); } while (n == buf.length);
        in += text.length();
        out += b.size();
        return b.toByteArray();
    }

    synchronized void end() {
        if (over) return;
        over = true;
        deflater.end();   // (its memory is not Java's: it would wait for the garbage collector)
        last = "";
    }

    /** b, written as pieces of a and what is new. Greedy: every BLOCK characters of a are known by their hash, a hit grows both ways. */
    static String changes(String a, String b) {
        int size = Integer.highestOneBit(Math.max(16, a.length() / BLOCK * 2)) * 2, mask = size - 1;
        int[] at = new int[size];
        Arrays.fill(at, -1);
        for (int i = 0; i + BLOCK <= a.length(); i += BLOCK) {
            int s = slot(hash(a, i), mask);
            if (at[s] < 0) at[s] = i;
        }
        int top = 1;
        for (int i = 1; i < BLOCK; i++) top *= 31;   // (what the first character of a block counts)
        StringBuilder o = new StringBuilder("~");
        int given = 0, j = 0, n = b.length();
        int h = n >= BLOCK ? hash(b, 0) : 0;
        while (j + BLOCK <= n) {
            int i = at[slot(h, mask)];
            if (i < 0 || !a.regionMatches(i, b, j, BLOCK)) {
                if (j + BLOCK < n) h = (h - b.charAt(j) * top) * 31 + b.charAt(j + BLOCK);
                j++;
                continue;
            }
            int s = j, e = j + BLOCK, k = i + BLOCK;
            while (s > given && i > 0 && a.charAt(i - 1) == b.charAt(s - 1)) { s--; i--; }
            while (e < n && k < a.length() && a.charAt(k) == b.charAt(e)) { e++; k++; }
            // never through the middle of an emoji: half of one can't be written as UTF-8
            if (Character.isLowSurrogate(b.charAt(s))) { s++; i++; }
            if (Character.isHighSurrogate(b.charAt(e - 1))) e--;
            o.append(s - given).append(',').append(i).append(',').append(e - s).append(';').append(b, given, s);
            given = e;
            j = Math.max(e, j + 1);
            if (j + BLOCK <= n) h = hash(b, j);
        }
        return o.append(n - given).append(';').append(b, given, n).toString();
    }

    private static int hash(String t, int from) {
        int h = 0;
        for (int i = from; i < from + BLOCK; i++) h = h * 31 + t.charAt(i);
        return h;
    }

    private static int slot(int h, int mask) { return (h ^ h >>> 15) * 0x9E3779B1 >>> 7 & mask; }
}
