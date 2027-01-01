// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

/**
 * 0.3.6 play with friends: is this friend still there? A phone that loses its network says no goodbye: the relay noticed after two minutes,
 * a home network later still, and until then everybody sat at "Waiting for Bob..." with no word that Bob is gone.
 *
 * The host asks every connection now and then ({"type":"hb"}) and the page sends the same back at once, also from a tab in the background
 * (it answers from the message itself, no timer). Anything a friend sends counts as a sign of life. Nothing for GONE_MS: the connection is
 * cut, exactly as if it had dropped: the seat is "away" and kept, and the page goes back to it by itself as soon as it can.
 * Only pages that said they answer ("hb":1 in their hello or join) are asked: an older one stays as long as its connection does.
 */
final class FriendPulse {
    static final String BEAT = "{\"type\":\"hb\"}";
    /** At the table: asked this often, gone after this long. The lobby can wait. */
    static long EVERY_MS = 5_000, GONE_MS = 18_000;
    static final int LOBBY = 4;   // times that

    enum Do { NOTHING, ASK, CUT }

    private volatile boolean answers;
    private volatile long heardAt = System.currentTimeMillis();
    private long askedAt = heardAt;   // the watching thread's only

    /** This page answers. */
    void on() { heardAt = System.currentTimeMillis(); answers = true; }

    /** Something came from the friend. True = it was only the answer to our question. */
    boolean heard(String text) {
        heardAt = System.currentTimeMillis();
        return text.equals(BEAT);
    }

    /** patience = 1, or more for a friend whose slow line was taken for a dead one before. */
    Do next(long now, boolean table, int patience) {
        if (!answers) return Do.NOTHING;
        int times = table ? 1 : LOBBY;
        if (askedAt > heardAt && now - heardAt > GONE_MS * times * patience) return Do.CUT;
        if (now - askedAt < EVERY_MS * times) return Do.NOTHING;
        askedAt = now;
        return Do.ASK;
    }

    /** This PC slept, or did nothing for a while: that says nothing about the friend. */
    void again(long now) { heardAt = askedAt = now; }

    /** Looks after everybody in a room, once a second, for as long as it is open. */
    static void watch(OnlineHost.Room r, java.util.function.BooleanSupplier open) {
        Thread t = new Thread(() -> {
            long last = System.currentTimeMillis();
            while (open.getAsBoolean()) {
                try { Thread.sleep(1000); } catch (InterruptedException e) { return; }
                long now = System.currentTimeMillis();
                boolean slept = now - last > 5_000, link = r.linkAlive(now);
                last = now;
                java.util.List<OnlineHost.Session> all;
                synchronized (r.sessions) { all = new java.util.ArrayList<>(r.sessions); }
                for (OnlineHost.Session s : all) try {
                    if (slept || !link && "online".equals(s.conn.via())) { s.pulse.again(now); continue; }   // (the link itself is watched by RelayLink: then nobody in particular is gone)
                    Do d = s.pulse.next(now, "game".equals(s.kind), s.guest == null ? 1 : s.guest.patience);
                    if (d == Do.ASK) s.conn.send(BEAT);
                    if (d == Do.CUT) s.gone();
                } catch (RuntimeException e) {
                    System.err.println("Online: asking a friend's page failed: " + e);
                }
            }
        }, "friend-pulse");
        t.setDaemon(true);
        t.start();
    }
}
