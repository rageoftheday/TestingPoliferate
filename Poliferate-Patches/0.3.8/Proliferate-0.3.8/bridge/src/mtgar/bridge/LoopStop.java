// mtg-ar bridge. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.common.eventbus.Subscribe;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventSpellResolved;
import forge.game.event.GameEventTurnPhase;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.zone.ZoneType;

/**
 * fb-0390 (issue 40): the way out of every loop. Activated Sleeper as a copy of Cavalier of Night brought itself back over 1,000
 * times: "Always give this answer" said Yes for the player each time, so no question ever showed and nothing could stop it. All of
 * that happened while ONE ability resolved: as a copy of itself it may enter as a copy again, before it is on the battlefield at all.
 *
 * 1. A round. Each trigger on the stack remembers what it came from: the item that resolved just before it was put there. The rounds
 *    of a loop are how often the same trigger is in that line. 1,000 triggers of one event are one round, however many they are.
 *    Playing a spell or an ability, and a new step, start afresh. An answer by hand starts the count again (not the limit HAND).
 * 2. The question (before anybody gets priority): after KEPT rounds that a kept answer goes through, SAME rounds on a board that
 *    keeps coming back, LONG rounds otherwise, or at once when Stop is pressed. A loop that takes life or cards from somebody each
 *    round ends by itself, so it gets LONG x 5 (WINNING with a kept answer).
 *      - Somebody said Yes to an optional part of it: they are asked. "Stop this loop" answers No for them to those parts until the
 *        next step or their next play.
 *      - Nothing in it is optional: by rule 104.4b the game is a draw. Everybody at the table is asked, first the one whose cards make
 *        it; it is a draw when all agree. One can let it go on, or answer it with a card.
 *    With friends nobody can hold the others in it: after LAST_WORD more runs a loop that gets nowhere is stopped by its optional parts.
 *    The same question about the same card on the same board, KEPT times in one resolution with a kept answer, is such a loop too (see
 *    {@link #inOne}): it is asked right there.
 * 3. From SHOWN rounds on the table shows the counter and Stop of a repeating loop ({"type":"loop","running":true,"chain":true}).
 * 4. The AI says No to its own optional parts after AI_ROUNDS (forge.ai.RunawayLoop.deep).
 * All on the game's thread, except press().
 */
final class LoopStop {
    static final int KEPT = Integer.getInteger("mtgar.loopKept", 10), WINNING = 25, SAME = Integer.getInteger("mtgar.loopSame", 50),
            LONG = Integer.getInteger("mtgar.loopLong", 200), HAND = 200, SHOWN = 6, AI_ROUNDS = 40, LAST_WORD = 3, MOST = 1000;

    private static final Map<Game, LoopStop> ALL = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    static {
        forge.ai.RunawayLoop.deep = p -> { LoopStop l = ALL.get(p.getGame()); return l != null && l.newest != null && l.newest.whole.getOrDefault(l.newest.key, 0) >= AI_ROUNDS; };
    }

    private final Game game;
    private final List<Decider> seats;
    private final GameWatchdog dog;

    private static final class Node {
        String key, name;
        int owner, epoch;
        Map<String, Integer> rounds, whole;   // since the last answer by hand or "go on"; since the loop began
        int n() { return rounds.getOrDefault(key, 0); }
    }

    /** What a player was asked in this loop and could have turned down: how often. */
    private static final class Asked { final Map<String, Integer> times = new HashMap<>(); boolean kept; }

    private final Map<SpellAbilityStackInstance, Node> items = new IdentityHashMap<>();
    private Node last;               // resolved last
    private volatile Node newest;    // put on the stack last
    private int epoch = 0, resolved = 0, limit = 0, runs = 0, handRounds = 0;
    private final Map<Decider, Asked> asked = new HashMap<>();
    private final Map<Decider, Set<String>> declined = new HashMap<>();
    private final Map<String, int[]> saidNo = new HashMap<>();   // question -> {at which resolution, how often since}
    private final Set<Long> boards = new HashSet<>();
    private final Map<Integer, int[]> lowest = new HashMap<>();
    private int looks = 0, lastFall = -1000;
    private Node looked;
    private volatile Decider pressed;
    private String shown;
    private long shownAt;
    private boolean asking;

    LoopStop(Game game, Collection<Decider> seats, GameWatchdog dog) {
        this.game = game;
        this.seats = new ArrayList<>(seats);
        this.dog = dog;
        ALL.put(game, this);
        for (Decider d : seats) d.loopStop = this;
        game.getStack().setMaxTriggerRepeats(Integer.MAX_VALUE);   // Forge's own draw after 50 rounds: asked here instead
        game.subscribeToEvents(this);
    }

    Game game() { return game; }

    /** The game is over: ALL holds this LoopStop, which holds the game, so the weak key alone never let it go. */
    static void forget(Game game) { if (game != null) ALL.remove(game); }

    // ---------------------------------------------------------------- what comes from what
    @Subscribe
    public void onCast(GameEventSpellAbilityCast e) {
        try {
            SpellAbilityStackInstance item = e.si() == null ? null : find(si -> si.getView() == e.si());
            SpellAbility sa = item == null ? null : item.getSpellAbility();
            if (sa == null) return;
            if (!sa.isTrigger() && !game.getStack().isResolving()) { fresh(); return; }   // somebody did something
            Node p = last, n = new Node();
            n.name = sa.getHostCard() == null || sa.getHostCard().isFaceDown() || sa.getHostCard().getName().isEmpty() ? "The same ability" : sa.getHostCard().getName();
            n.owner = sa.getActivatingPlayer() == null ? -1 : sa.getActivatingPlayer().getId();
            n.key = n.owner + "|" + n.name + "|" + String.valueOf(sa.isTrigger() && sa.getTrigger() != null ? sa.getTrigger().toString() : sa.getDescription()).replaceAll("\\(\\d+\\)|\\d+", "#");
            n.epoch = epoch;
            n.rounds = p == null || p.epoch != epoch ? new HashMap<>() : new HashMap<>(p.rounds);
            n.whole = p == null ? new HashMap<>() : new HashMap<>(p.whole);
            n.rounds.merge(n.key, 1, Integer::sum);
            n.whole.merge(n.key, 1, Integer::sum);
            items.put(item, n);
            newest = n;
        } catch (RuntimeException x) {
            // only a guard
        }
    }

    @Subscribe
    public void onResolved(GameEventSpellResolved e) {
        try {
            resolved++;
            SpellAbilityStackInstance item = find(si -> si.getSpellAbility().getView() == e.spell());
            Node n = item == null ? null : items.remove(item);
            if (n != null) last = n;
            if (items.size() > 20_000) items.clear();
        } catch (RuntimeException x) {
            // only a guard
        }
    }

    @Subscribe
    public void onStep(GameEventTurnPhase e) { fresh(); }

    private SpellAbilityStackInstance find(java.util.function.Predicate<SpellAbilityStackInstance> test) {
        for (SpellAbilityStackInstance si : game.getStack()) if (test.test(si)) return si;
        return null;
    }

    private void fresh() {
        last = newest = looked = null;
        items.clear();
        asked.clear();
        declined.clear();
        saidNo.clear();
        runs = limit = handRounds = 0;
        pressed = null;
        again();
        hide();
    }

    /** Counts the rounds from here on again; what came before stays known. */
    private void again() {
        epoch++;
        boards.clear();
        lowest.clear();
        looks = 0;
        lastFall = -1000;
    }

    // ---------------------------------------------------------------- questions on the way
    /** The Stop button (any thread). */
    void press(Decider who) { if (shown != null) pressed = who; }

    static String key(String kind, JsonObject q) {
        return kind + "|" + CycleRepeat.steady(str(q, "prompt")).replaceAll("\\d+", "#").replaceAll("\\s+", " ").trim();
    }

    /** The answer that turns this question down, or null when it has none. */
    static JsonObject no(String kind, JsonObject q) {
        if (q == null || !q.has("options") || Set.of("priority", "order", "mulligan", "mulliganBottom", "attack", "block").contains(kind)
                || q.has("commanderMove") || q.has("reveal") || q.has("loopStop") || "payMana".equals(kind) && !q.has("unless") && !q.has("optional")) return null;
        int cancel = -1, no = -1;
        for (JsonElement x : q.getAsJsonArray("options")) {
            JsonObject o = x.getAsJsonObject();
            if ("cancel".equals(str(o, "button"))) cancel = o.get("id").getAsInt();
            if (!o.has("card") && str(o, "label").matches("(?i)(no|don.?t|do not|decline)\\b.*")) no = o.get("id").getAsInt();
        }
        JsonArray a = new JsonArray();
        if (no >= 0 || cancel >= 0) a.add(no >= 0 ? no : cancel);
        else if ("confirm".equals(kind) || !q.has("min") || q.get("min").getAsInt() != 0) return null;
        JsonObject r = new JsonObject();
        r.add("choose", a);
        r.addProperty("auto", "loop");
        return r;
    }

    /** "Stop this loop" was chosen: No to what this player said Yes to before; null: ask. */
    JsonObject declines(Decider d, String kind, JsonObject q) {
        Set<String> s = declined.get(d);
        String k = s == null ? null : key(kind, q);
        if (k == null || !s.contains(k)) return null;
        int[] n = saidNo.computeIfAbsent(k, x -> new int[2]);
        if (n[0] != resolved) { n[0] = resolved; n[1] = 0; }
        return ++n[1] > 50 ? null : no(kind, q);   // the same question straight away again: No doesn't end it
    }

    private String oneKey = "";
    private long oneAt = -1;
    private int oneTimes = 0, oneLimit = 0, oneRuns = 0;
    private boolean oneKept = false;

    /** Before this question goes out: the loop inside one resolution. The answer to give (No), or null: go on as always. */
    JsonObject inOne(Decider d, String kind, JsonObject q) {
        if (asking || no(kind, q) == null || !reachable(d)) return null;
        JsonObject about = q.has("card") && q.get("card").isJsonObject() ? q.getAsJsonObject("card") : q.has("source") && q.get("source").isJsonObject() ? q.getAsJsonObject("source") : null;
        String k = d.player().getId() + "|" + key(kind, q) + "|" + (about == null ? "" : about.get("id"));
        long at = resolved * 1_000_003L + GameWatchdog.boardState(game);
        if (!k.equals(oneKey) || at != oneAt) { oneKey = k; oneAt = at; oneTimes = oneLimit = oneRuns = 0; oneKept = false; }
        oneTimes++;
        String name = about == null || str(about, "name").isEmpty() ? "this card" : str(about, "name");
        if (pressed == null && (!oneKept || oneTimes <= (oneLimit > 0 ? oneLimit : KEPT))) {
            if (oneKept && oneTimes > SHOWN) show(name, oneTimes - 1 + (oneRuns > 0 ? oneBefore : 0));
            return null;
        }
        pressed = null;
        hide();
        Set<String> parts = declined.computeIfAbsent(d, x -> new HashSet<>());
        int times = oneTimes - 1 + (oneRuns > 0 ? oneBefore : 0);
        boolean others = seats.stream().filter(LoopStop::reachable).count() > 1;
        if (others && oneRuns >= LAST_WORD) {
            tell("The same question came " + times + " times and nothing changed, so the loop was ended: it is now answered No.");
        } else {
            int[] a = ask(d, name, times, "The same question about " + name + " has come " + times + " times in a row, and nothing changes" + (oneKept ? ". You chose “Always give this answer” for it, so Yes was said for you each time" : "")
                    + ".\nStop this loop: No is answered for you from now on, until the next step. Or let it go on for a while; then you are asked again.", "optional", new String[] { "Stop this loop" });
            if (a == null) return null;
            if (a[0] != 0) { oneRuns++; oneBefore = times; oneTimes = 1; oneLimit = Math.max(1, Math.min(MOST, a[1])); return null; }
        }
        oneKey = "";
        parts.add(key(kind, q));
        return no(kind, q);
    }
    private int oneBefore = 0;

    /** This question came round so often that a kept answer must not go through by itself (the table asks then). */
    boolean askAgain(String kind, JsonObject q) {
        Node n = last;
        return n != null && n.epoch == epoch && n.n() >= Math.max(limit, KEPT) + WINNING && no(kind, q) != null;
    }

    /** kept: the table gave a kept answer. plan: a repeat the player chose (LoopRepeat, CycleRepeat). */
    void answered(Decider d, String kind, JsonObject q, JsonObject reply, boolean kept, boolean plan) {
        if (!"priority".equals(kind)) oneKept = kept;
        if (asking || newest == null || "priority".equals(kind) || "order".equals(kind)) return;
        JsonObject no = no(kind, q);
        if (no != null && !no.get("choose").equals(reply.get("choose"))) {
            Asked a = asked.computeIfAbsent(d, x -> new Asked());
            if (a.times.size() < 100) a.times.merge(key(kind, q), 1, Integer::sum);
            a.kept |= kept;
        }
        if (handRounds == 0) handSum = sum();
        if (plan) handRounds = 0; else if (!kept) handRounds += last == null || last.epoch != epoch ? 0 : last.n();
        if (!kept) { limit = 0; again(); }
    }

    // ---------------------------------------------------------------- before anybody gets priority
    void beforePriority() {
        Node n = newest;
        if (n == null || asking || game.isGameOver()) return;
        try {
            look(n);
        } catch (RuntimeException e) {
            asking = false;
            System.err.println("[loop] " + e);   // only a guard: the game goes on
        }
    }

    private void look(Node n) {
        int rounds = n.epoch == epoch ? n.n() : 0;
        if (n != looked && rounds > 1) {
            looked = n;
            looks++;
            boards.add(GameWatchdog.boardState(game));
            boolean first = lowest.isEmpty();
            for (Player p : game.getPlayers()) {
                int[] now = { p.getLife(), p.getCardsIn(ZoneType.Library).size(), -p.getPoisonCounters() }, low = lowest.computeIfAbsent(p.getId(), x -> now.clone());
                for (int i = 0; i < now.length; i++) if (now[i] < low[i]) { low[i] = now[i]; if (!first) lastFall = rounds; }
            }
        }
        boolean falls = rounds - lastFall <= 5, same = boards.size() * 4L <= looks;
        boolean handed = handRounds >= HAND;
        if (handed && sum() < handSum) { handed = false; handRounds = 0; }   // by hand, and somebody has less than before: a combo on its way
        Decider press = pressed;
        if (rounds < SHOWN && !handed && press == null) return;
        if (seats.stream().anyMatch(d -> d.loop.running() || d.cycle.running())) { pressed = null; return; }   // it has its own counter, Stop and limits
        if (rounds >= SHOWN) show(n.name, whole(n));
        Decider can = null;
        for (Decider d : seats) if (reachable(d) && couldStop(d) && (can == null || d.player().getId() == n.owner)) can = d;
        boolean kept = can != null && asked.get(can).kept;
        int at = limit > 0 ? limit : kept ? falls ? WINNING : KEPT : falls ? LONG * 5 : game.getStack().isRepeating() ? SHOWN : same ? SAME : LONG;   // (isRepeating: 50 rounds, also when the board grows)
        if (press == null && rounds < at && !handed) return;
        pressed = null;
        handRounds = 0;
        hide();
        if (can != null) optional(can, n, falls, kept); else mandatory(n, falls, same, press);
    }

    private long handSum = 0;
    /** Everybody's life and cards in the library together. */
    private long sum() {
        long n = 0;
        for (Player p : game.getPlayers()) n += (long) p.getLife() + p.getCardsIn(ZoneType.Library).size();
        return n;
    }

    private static boolean reachable(Decider d) { return d.player() != null && !d.hasConceded() && d.present() && !d.watches() && !d.aiWanted(); }

    private boolean couldStop(Decider d) {
        Asked a = asked.get(d);
        return a != null && a.times.values().stream().anyMatch(t -> t > 1);
    }

    private void optional(Decider d, Node n, boolean falls, boolean kept) {
        int times = whole(n);
        if (seats.stream().filter(LoopStop::reachable).count() > 1 && !falls && runs >= LAST_WORD) {
            stop(d);
            tell(n.name + " went round " + times + " times and got nowhere, so the loop was ended: its optional parts are now answered No.");
            return;
        }
        String text = n.name + " has come back " + times + " times in a row" + (kept ? ", because you chose “Always give this answer”" : "") + ". It goes on as long as you keep saying Yes.\n"
                + "Stop this loop: No is answered for you from now on, until the next step. Or let it go on for a while; then you are asked again.";
        int[] a = ask(d, n, text, "optional", new String[] { "Stop this loop" });
        if (a == null) return;
        if (a[0] == 0) stop(d); else goOn(a[1]);
    }

    private void stop(Decider d) {
        declined.computeIfAbsent(d, x -> new HashSet<>()).addAll(asked.get(d).times.keySet());
        asked.remove(d);
        limit = 0;
        again();
    }

    private void goOn(int rounds) {
        runs++;
        limit = Math.max(1, Math.min(MOST, rounds));
        again();
    }

    private void mandatory(Node n, boolean falls, boolean same, Decider press) {
        List<Decider> all = new ArrayList<>();
        for (Decider d : seats) if (reachable(d)) all.add(d.player().getId() == n.owner ? 0 : all.size(), d);
        int times = whole(n);
        String began = n.name + " has come back " + times + " times in a row, and nobody can say No to any part of it.\n";
        if (falls && press != null && reachable(press) && times < LONG * 5) {
            int[] a = ask(press, n, began + "Somebody loses life or cards each time, so it ends by itself. You can let it go on, answer it with a card of yours, or concede in the menu.", "ends", new String[] { "I want to answer it" });
            if (a != null && a[0] == 0) { press.stops.rearmHold(); goOn(LONG); } else if (a != null) goOn(a[1]);
            return;
        }
        for (Decider d : all) {
            int[] a = ask(d, n, began + (falls ? "This would take very long. " : "") + "By the rules of Magic, a loop that nobody can stop makes the game a draw."
                    + (all.size() > 1 ? " It is a draw when everybody at the table agrees." : ""), "mandatory", new String[] { "End the game as a draw", "I want to answer it" });
            if (a == null) { if (game.isGameOver() || !reachable(d)) continue; return; }
            if (a[0] == 1) { d.stops.rearmHold(); goOn(SAME); return; }
            if (a[0] != 0) { goOn(a[1]); return; }
        }
        if (game.isGameOver()) return;
        if (all.isEmpty() && !same && times < LONG * 5) { goOn(LONG); return; }
        dog.byRules = game.getStack().isRepeating();
        dog.end("An endless loop that no one can stop (" + n.name + ", " + times + " times): the game is a draw (rule 104.4b)");
    }

    private static int whole(Node n) { return n.whole.getOrDefault(n.key, 0); }

    /** { button, rounds }: button -1 = let it go on. Null: they left, or nobody answers. */
    private int[] ask(Decider d, Node n, String text, String how, String[] buttons) { return ask(d, n.name, whole(n), text, how, buttons); }

    private int[] ask(Decider d, String name, int times, String text, String how, String[] buttons) {
        Decider.Options o = new Decider.Options();
        for (String b : buttons) o.add(b);
        int go = o.add("Let it go on 25 more times"), far = o.add("Let it go on 200 more times");
        JsonObject q = Decider.question("confirm", text, o, 1, 1), l = new JsonObject();
        l.addProperty("source", name);
        l.addProperty("count", times);
        l.addProperty("how", how);
        l.addProperty("go", go);
        l.addProperty("most", MOST);
        q.add("loopStop", l);
        q.addProperty("important", true);   // no kept answer
        // (no card name: it may be one that only this player sees)
        for (Decider x : seats) if (x != d && reachable(x)) x.note("info", d.player().getName() + " decides how the loop goes on.");
        asking = true;
        JsonObject r;
        try {
            r = d.askRaw(q, x -> Decider.validate(x, o.size(), 1, 1));
        } finally {
            asking = false;
        }
        if (r == null) return null;
        int c = Decider.chosen(r).get(0), rounds = c == far ? 200 : 25;
        if (c == go && r.has("rounds")) try { rounds = Decider.strictInt(r.get("rounds")); } catch (RuntimeException e) { /* 25 */ }
        return new int[] { c == go || c == far ? -1 : c, rounds };
    }

    private void tell(String text) { for (Decider d : seats) if (d.player() != null) d.note("notice", text); }

    // ---------------------------------------------------------------- the counter
    private void show(String name, int done) {
        long now = System.currentTimeMillis();
        if (now - shownAt < LoopRepeat.PROGRESS_MS) return;
        shownAt = now;
        shown = name;
        counter(true, done);
    }

    private void hide() {
        if (shown == null) return;
        counter(false, 0);
        shown = null;
    }

    private void counter(boolean running, int done) {
        JsonObject m = new JsonObject();
        m.addProperty("type", "loop");
        m.addProperty("running", running);
        m.addProperty("source", shown);
        m.addProperty("mode", "same");
        m.addProperty("done", done);
        m.addProperty("limit", 0);
        m.addProperty("chain", true);
        for (Decider d : seats) if (reachable(d)) d.sendLight(m);
    }

    private static String str(JsonObject o, String k) { return o != null && o.has(k) && o.get(k).isJsonPrimitive() ? o.get(k).getAsString() : ""; }
}
