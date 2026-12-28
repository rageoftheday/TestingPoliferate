// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.Subscribe;

import forge.ai.SmartAi;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.Game;
import forge.game.GameType;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventLandPlayed;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventTurnBegan;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/**
 * "What should it play?": positions with a right answer, like chess puzzles (bridge/test/ai-puzzles/positions.txt says how they
 * are written). Every seat is an AI; only what the first seat does is judged.
 *
 *   java -cp build;forge.jar mtgar.bridge.AiPuzzles <positions.txt> <out.tsv> <normal|strong> <seeds> [ids or kinds, a comma list] [switches on, a comma list]
 *
 * A position counts by the share of seeds it is solved in. Per kind and type (plan = needs the next turn, act = waiting is wrong).
 */
public final class AiPuzzles {
    private AiPuzzles() { }

    static final class Position {
        String id, kind, type, title, why = "", right = "", then = "";
        final Map<String, String> board = new LinkedHashMap<>();
    }

    static List<Position> read(Path file) throws Exception {
        List<Position> all = new ArrayList<>();
        Position p = null;
        for (String l : Files.readAllLines(file)) {
            l = l.strip();
            if (l.isEmpty() || l.startsWith("#")) continue;
            if (l.startsWith("[")) {
                p = new Position();
                String[] head = l.substring(1, l.indexOf(']')).split(" ");
                p.id = head[0]; p.kind = head[1]; p.type = head[2];
                p.title = l.substring(l.indexOf(']') + 1).strip();
                all.add(p);
            } else if (l.startsWith("why:")) p.why = l.substring(4).strip();
            else if (l.startsWith("right:")) p.right = l.substring(6).strip();
            else if (l.startsWith("then:")) p.then = l.substring(5).strip();
            else p.board.put(l.substring(0, l.indexOf('=')), l.substring(l.indexOf('=') + 1));
        }
        return all;
    }

    private static String cards(String text) {
        List<String> out = new ArrayList<>();
        for (String c : text.split(";")) {
            int star = c.lastIndexOf('*');
            int n = star > 0 ? Integer.parseInt(c.substring(star + 1)) : 1;
            for (int i = 0; i < n; i++) out.add(star > 0 ? c.substring(0, star) : c);
        }
        return String.join(";", out);
    }

    static int seats(Position p) {
        int n = 2;
        for (String k : p.board.keySet()) n = Math.max(n, k.charAt(1) - '0' + 1);
        return n;
    }

    static List<String> board(Position p) {
        List<String> b = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1", "removesummoningsickness=true"));
        Map<String, String> all = new LinkedHashMap<>();
        String land = "Wastes";
        for (String c : p.board.getOrDefault("p0battlefield", "").split(";"))
            if (c.matches("(Plains|Island|Swamp|Mountain|Forest)(\\*\\d+)?")) { land = c.replaceAll("\\*.*", ""); break; }
        for (int i = 0; i < seats(p); i++) {
            all.put("p" + i + "life", "40");
            all.put("p" + i + "hand", i == 0 ? "" : "Wastes*4");
            all.put("p" + i + "battlefield", "");
            all.put("p" + i + "command", "");
            all.put("p" + i + "library", i > 0 ? "Wastes*30" : String.join(";", Collections.nCopies(5, "Craw Wurm;" + land + ";Craw Wurm;" + land + ";Craw Wurm")));
        }
        all.putAll(p.board);
        all.forEach((k, v) -> b.add(k + "=" + (v.isEmpty() || k.endsWith("life") ? v : cards(v))));
        return b;
    }

    /** What the first seat did, turn by turn, in order. */
    static final class Watch {
        final List<String> acts = new ArrayList<>();
        Game game;
        long firstTurnMs;
        private final long start = System.nanoTime();
        private String me;

        synchronized void see(Game g) {
            if (game != null || g == null) return;
            game = g;
            me = g.getRegisteredPlayers().get(0).getName();
            g.subscribeToEvents(this);
        }

        /** A rival did something in the first turn (used its Disk): from then on it is another position. */
        private boolean changed;

        /** 1 = its first turn, 2 = until its next one, 3 = its next turn. */
        private int part() {
            int t = game.getPhaseHandler().getTurn();
            Player p = game.getPhaseHandler().getPlayerTurn();
            return t <= 1 ? changed ? 0 : 1 : p != null && p.getName().equals(me) ? 3 : 2;
        }

        private synchronized void add(String what) { acts.add(part() + " " + what + " @" + game.getPhaseHandler().getPhase()); }

        @Subscribe @AllowConcurrentEvents
        public void cast(GameEventSpellAbilityCast e) {
            if (game.getStack().isEmpty()) return;
            SpellAbility top = game.getStack().peekAbility();
            if (top == null || top.isTrigger() || top.isCopied()) return;
            if (!e.si().getActivatingPlayer().getName().equals(me)) { if (part() == 1 && String.valueOf(top.getApi()).endsWith("All")) changed = true; return; }
            String target = e.targetDescription() == null || e.targetDescription().isEmpty() ? "" : " -> " + e.targetDescription();
            add((top.isSpell() ? "cast " : top.isEquip() ? "equip " : "use ") + top.getHostCard().getName() + target);
        }

        @Subscribe @AllowConcurrentEvents
        public void land(GameEventLandPlayed e) { if (e.player().getName().equals(me)) add("land " + e.land().getName()); }

        @Subscribe @AllowConcurrentEvents
        public void attack(GameEventAttackersDeclared e) {
            if (e.player().getName().equals(me)) for (var c : e.attackersMap().values()) add("attack " + c.getName());
        }

        @Subscribe @AllowConcurrentEvents
        public void turn(GameEventTurnBegan e) {
            if (firstTurnMs == 0 && game.getPhaseHandler().getTurn() > 1) firstTurnMs = Math.max(1, (System.nanoTime() - start) / 1_000_000);
        }
    }

    static boolean holds(String right, List<String> acts, String part, boolean won) {
        for (String c : right.split(" & ")) if (!one(c.strip(), acts, part, won)) return false;
        return true;
    }

    private static boolean one(String c, List<String> acts, String part, boolean won) {
        if (c.equals("win")) return won;
        boolean not = c.startsWith("!");
        if (not) c = c.substring(1);
        if (c.contains(" < ")) {
            String[] ab = c.split(" < ");
            int a = first(acts, part, verb(ab[0])), b = first(acts, part, verb(ab[1]));
            return (a >= 0 && (b < 0 || a < b)) != not;
        }
        boolean cycle = c.startsWith("cyc ");
        if (cycle) c = "cast " + c.substring(4);
        String[] at = c.split(" -> ");
        boolean found = false;
        for (String x : acts) {
            boolean when = cycle ? x.startsWith("1") || x.startsWith("2") : x.startsWith(part);
            found |= when && x.startsWith(at[0], 2) && (at.length == 1 || x.contains("-> " + at[1]) || x.contains("-> [" + at[1]));
        }
        return found != not;
    }

    private static String verb(String x) { x = x.strip(); return x.startsWith("land ") || x.startsWith("cast ") ? x : "cast " + x; }

    private static int first(List<String> acts, String part, String what) {
        for (int i = 0; i < acts.size(); i++) if (acts.get(i).startsWith(part) && acts.get(i).startsWith(what, 2)) return i;
        return -1;
    }

    record Try(boolean right, boolean then, List<String> acts, long ms, String error) { }

    static Try play(Position p, boolean strong, long seed, Set<String> on) throws Exception {
        Watch w = new Watch();
        Set<String> off = new HashSet<>(Set.of(SmartAi.TARGET, SmartAi.BLOCK_TRADE, "twoturns"));   // as in the app, but for what is asked for
        off.removeAll(on);
        SmartAi.test = (who, piece) -> { w.see(who.getGame()); return !off.contains(piece); };
        try {
            int n = seats(p);
            List<LiveGame.Seat> s = new ArrayList<>();
            List<String> decks = LiveGame.preconNames();
            for (int i = 0; i < n; i++) s.add(LiveGame.Seat.ai("P" + (i + 1), DeckSerializer.fromFile(LiveGame.precon(decks.get(i)))));
            LiveGame.play(null, s, seed, board(p), GameType.Commander, strong || p.then.isEmpty() ? n : n + 1, 90, new Shortcuts.Options(false, false, 0, strong), AiStyles.Setup.NONE);
            if (w.game == null) return new Try(false, false, List.of(), 0, "the AI was never asked");
            // a win counts when every rival is gone on the first turn
            boolean won = w.game.getRegisteredPlayers().stream().skip(1).allMatch(Player::hasLost) && w.firstTurnMs == 0;
            return new Try(holds(p.right, w.acts, "1", won), p.then.isEmpty() || holds(p.then, w.acts, "3", won), List.copyOf(w.acts), w.firstTurnMs, null);
        } finally { SmartAi.test = null; }
    }

    public static void main(String[] a) throws Exception {
        List<Position> all = read(Path.of(a[0]));
        boolean strong = a[2].equals("strong");
        int seeds = Integer.parseInt(a[3]);
        Set<String> only = a.length > 4 && !a[4].isEmpty() && !a[4].equals("all") ? Set.of(a[4].split(",")) : Set.of();
        Set<String> on = a.length > 5 && !a[5].isEmpty() ? Set.of(a[5].split(",")) : Set.of();
        LiveGame.initForge();
        Map<String, double[]> table = new TreeMap<>();
        List<Long> times = new ArrayList<>();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(Path.of(a[1])), true)) {
            for (Position p : all) {
                if (!only.isEmpty() && !only.contains(p.id) && !only.contains(p.kind)) continue;
                int right = 0, then = 0;
                String shown = "";
                for (int s = 1; s <= seeds; s++) {
                    Try t = play(p, strong, 1000L * s + 7, on);
                    if (t.right) right++;
                    if (t.then) then++;
                    if (t.ms > 0) times.add(t.ms);
                    if (t.error != null) System.out.println("!! " + p.id + " " + t.error);
                    String did = String.join("; ", t.acts);
                    if (s == 1 || !t.right && shown.startsWith("+")) shown = (t.right ? "+ " : "- ") + did;
                    out.println(p.id + "\t" + p.kind + "\t" + p.type + "\t" + s + "\t" + (t.right ? 1 : 0) + "\t" + (p.then.isEmpty() ? "" : t.then ? "1" : "0") + "\t" + t.ms + "\t" + did);
                }
                System.out.println("PZ " + p.id + " " + p.type + " " + right + "/" + seeds + (p.then.isEmpty() ? "" : " then " + then + "/" + seeds) + " | " + p.right + " | " + shown);
                table.computeIfAbsent(p.kind + " " + p.type, k -> new double[2])[0] += (double) right / seeds;
                table.get(p.kind + " " + p.type)[1]++;
            }
        }
        double[] sum = new double[4];
        for (var e : table.entrySet()) {
            System.out.printf("KIND %-16s %.1f of %.0f%n", e.getKey(), e.getValue()[0], e.getValue()[1]);
            int i = e.getKey().endsWith("plan") ? 0 : 2;
            sum[i] += e.getValue()[0]; sum[i + 1] += e.getValue()[1];
        }
        Collections.sort(times);
        System.out.printf("ALL plan %.1f of %.0f, act %.1f of %.0f; %s%s; own turn ms: middle %d, slowest %d%n", sum[0], sum[1], sum[2], sum[3], a[2], on.isEmpty() ? "" : " + " + on,
                times.isEmpty() ? 0 : times.get(times.size() / 2), times.isEmpty() ? 0 : times.get(times.size() - 1));
        System.exit(0);
    }
}
