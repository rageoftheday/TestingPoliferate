// Copyright (C) 2026 Smiles; see NOTICE.md. GPL-3.0-or-later.
package forge.util;

/**
 * "Is the time up?", asked by the AI. Everything else in a game follows from its dice and the players' answers; this one depends on how
 * fast the PC is. When another player's Proliferate plays along (play with friends), the host's answers are written down and the copy gets
 * the same ones: it never looks at a clock of its own. Without a tape (every other game) nothing changes.
 */
public final class GameClock {
    private GameClock() {}

    /** One game's record of such answers: the host's writes them, a copy's reads them. One thread at a time (the game's, or the AI's while it waits). */
    public interface Tape {
        /** really = what this PC's clock says. Returns what counts. */
        boolean passed(boolean really);
        /** A copy waits for the host's answers and takes as long as it takes: no wait of its own may end by the clock. */
        boolean copies();
        /** Something happened that no copy can do alike (a thread had to be stopped by force). */
        void broken(String why);
    }

    private static final InheritableThreadLocal<Tape> TAPE = new InheritableThreadLocal<>();

    /** For the game's thread, before it starts any other. */
    public static void use(final Tape tape) { if (tape == null) { TAPE.remove(); } else { TAPE.set(tape); } }

    public static Tape tape() { return TAPE.get(); }

    public static boolean passed(final boolean really) {
        final Tape t = TAPE.get();
        return t == null ? really : t.passed(really);
    }

    /** How long a wait for the AI's own threads may last: with a tape two seconds more, so that they always stop by themselves. */
    public static long patience(final long nanos) {
        final Tape t = TAPE.get();
        return t == null ? nanos : t.copies() ? 3_600_000_000_000L : Math.max(0, nanos) + 2_500_000_000L;
    }
}
