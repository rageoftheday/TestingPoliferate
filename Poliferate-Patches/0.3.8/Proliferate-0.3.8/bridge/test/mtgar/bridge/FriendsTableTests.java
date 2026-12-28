// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 0.3.6: tables where SEVERAL SEATS ARE PEOPLE (Anna, Ben, Cora, Dave; every seat has its own questions and answers, and the
 * app's own stop settings). Every game also checks: nobody sees another person's hand or library, no question comes back
 * with an error, no question goes to a person who can't answer it, and the game reaches the turns after the situation.
 *
 * Every seat holds one card it can never cast and draws only such cards, another one for each seat: a name that turns up
 * at another seat is a leak, and nothing else gets in the way of the scripted situation.
 */
final class FriendsTableTests {
    private FriendsTableTests() {}

    static final String[][] TESTS = {
        {"friendsTriggers", "always"},
        {"friendsWipe", "always"},
        {"friendsCounterWar", "always"},
        {"friendsCommanders", "always"},
        {"friendsEachChooses", "always"},
        {"friendsVotes", "always"},
        {"friendsPiles", "always"},
        {"friendsMayPay", "always"},
        {"friendsSecretChoice", "always"},
        {"friendsTaxes", "always"},
        {"friendsGoad", "always"},
        {"friendsMonarchLeaves", "always"},
        {"friendsExtraTurnLeaves", "always"},
        {"friendsMindslaver", "always"},
        {"friendsOppositionAgent", "always"},
        {"friendsRift", "always"},
        {"friendsTeferi", "always"},
        {"friendsLeaveAsked", "always"},
        {"friendsCombat", "always"},
        {"friendsControllerLeaves", "always"},
        {"friendsHiddenPicks", "always"},
        {"friendsExiledCommanders", "always"},
        {"friendsDiesMidStack", "always"},
        {"friendsSacrificeTogether", "always"},
        {"friendsExplorer", "always"},
        {"friendsDonated", "always"},
        {"friendsSleeperAgent", "always"},
        {"friendsHiveMind", "always"},
        {"friendsFaultGoadLimit", "always"},
        {"friendsGoadRefused", "always"},
        {"friendsGoadFree", "always"},
        {"friendsGoadersOnly", "always"},
        {"friendsGoadAi", "always"},
        {"friendsSameMoment", "always"},
    };

    static void run(String name) throws Exception {
        switch (name) {
            case "friendsTriggers" -> triggers();
            case "friendsSameMoment" -> sameMoment();
            case "friendsWipe" -> wipe();
            case "friendsCounterWar" -> counterWar();
            case "friendsCommanders" -> commanders();
            case "friendsEachChooses" -> eachChooses();
            case "friendsVotes" -> votes();
            case "friendsPiles" -> piles();
            case "friendsMayPay" -> mayPay();
            case "friendsSecretChoice" -> secretChoice();
            case "friendsTaxes" -> taxes();
            case "friendsGoad" -> goad();
            case "friendsMonarchLeaves" -> monarchLeaves();
            case "friendsExtraTurnLeaves" -> extraTurnLeaves();
            case "friendsMindslaver" -> mindslaver();
            case "friendsOppositionAgent" -> oppositionAgent();
            case "friendsRift" -> rift();
            case "friendsTeferi" -> teferi();
            case "friendsLeaveAsked" -> leaveAsked();
            case "friendsCombat" -> combat();
            case "friendsControllerLeaves" -> controllerLeaves();
            case "friendsHiddenPicks" -> hiddenPicks();
            case "friendsExiledCommanders" -> exiledCommanders();
            case "friendsDiesMidStack" -> diesMidStack();
            case "friendsExplorer" -> explorer();
            case "friendsDonated" -> donated();
            case "friendsSleeperAgent" -> sleeperAgent();
            case "friendsHiveMind" -> hiveMind();
            case "friendsFaultGoadLimit" -> faultGoadLimit();
            case "friendsGoadRefused" -> goadRefused();
            case "friendsGoadFree" -> goadFree();
            case "friendsGoadersOnly" -> goadersOnly();
            case "friendsGoadAi" -> goadAi();
            case "friendsSacrificeTogether" -> sacrificeTogether();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    // ------------------------------------------------------------------ harness

    static final String[] WHO = { "Anna", "Ben", "Cora", "Dave" };
    /** Never castable here, and different at every seat: in the hand, and the library. */
    private static final String[] HAND = { "Colossus of Sardia", "Scaled Wurm", "Leviathan", "Colossus of Akros" };
    private static final String[] LIBRARY = { "Draco", "Autochthon Wurm", "Darksteel Colossus", "Khalni Hydra" };

    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }
    private static boolean is(JsonObject d, String kind) { return kind.equals(str(d, "kind")); }

    /** One question and its answer, in the order the TABLE saw them (n), over all seats. */
    record Asked(int n, String who, JsonObject d, JsonObject r) {
        String kind() { return str(d, "kind"); }
        String prompt() { return str(d, "prompt"); }
        String source() { return d.has("source") && d.get("source").isJsonObject() ? str(d.getAsJsonObject("source"), "name") : ""; }
        int turn() { return d.getAsJsonObject("state").get("turn").getAsInt(); }
        List<String> chosen() {
            List<String> l = new ArrayList<>();
            if (r != null && r.has("choose")) for (JsonElement e : r.getAsJsonArray("choose")) l.add(str(d.getAsJsonArray("options").get(e.getAsInt()).getAsJsonObject(), "label"));
            return l;
        }
        @Override public String toString() {
            return n + " " + who + " " + kind() + " [" + source() + "] " + prompt().replace('\n', ' ') + " -> " + (r == null ? "?" : r.has("concede") ? "LEAVES" : r.has("choose") ? chosen() : r)
                    + " stack " + stack(d);
        }
    }

    /** An answer that waits for its question. kind "*": any question but priority and paying. when: "t1 MAIN1 empty stack:Counterspell" (all optional), about: part of the prompt or its source card. */
    private static final class Rule {
        final String kind, when, about;
        final String[] picks;
        boolean always;
        Function<JsonObject, JsonObject> answer;
        Rule(String kind, String when, String about, String... picks) { this.kind = kind; this.when = when; this.about = about; this.picks = picks; }
        @Override public String toString() { return kind + " " + when + " " + about + " " + List.of(picks); }
    }

    static final class Table {
        final int seats;
        final List<String> board = new ArrayList<>();
        final Map<String, List<Rule>> rules = new LinkedHashMap<>();
        final Map<String, Person> people = new LinkedHashMap<>();
        final List<Asked> asked = Collections.synchronizedList(new ArrayList<>());
        final Set<String> ai = new LinkedHashSet<>();
        final Set<String> maySee = new LinkedHashSet<>();     // "Ben>Cora t2": Ben sees her hand in turn 2 (he plays for her)
        final Map<Integer, JsonObject> boards = new java.util.concurrent.ConcurrentSkipListMap<>();   // turn -> the table as that turn began
        private boolean watching;
        final Map<String, Channel> lines = new LinkedHashMap<>();
        final Set<String> mayShow = new LinkedHashSet<>();   // cards a rule lets others see (revealed, searched)
        int maxTurns = 4, starts;
        String pace = "off";   // the speed every page asks for
        final Map<String, Long> died = new java.util.concurrent.ConcurrentHashMap<>();   // who -> when the first "CreatureDied" came
        JsonObject result;

        /** lines: "Anna.battlefield=Forest;Forest" and the like; starts = the seat whose first main phase it is. */
        Table(int seats, String starts, String... lines) {
            this.seats = seats;
            this.starts = List.of(WHO).indexOf(starts);
            board.add("turn=1");
            board.add("activeplayer=p" + this.starts);
            board.add("activephase=MAIN1");
            board.add("removesummoningsickness=true");
            for (int i = 0; i < seats; i++) {
                rules.put(WHO[i], new ArrayList<>());
                String hand = HAND[i], field = "Wastes";
                int life = 40, seat = i;
                for (String l : lines) {
                    if (!l.startsWith(WHO[i] + ".")) continue;
                    String k = l.substring(WHO[i].length() + 1, l.indexOf('=')), v = l.substring(l.indexOf('=') + 1);
                    if (k.equals("hand")) hand += ";" + v;
                    else if (k.equals("battlefield")) field = v;
                    else if (k.equals("life")) life = Integer.parseInt(v);
                    else board.add("p" + i + k + "=" + v);
                }
                board.add("p" + i + "life=" + life);
                board.add("p" + i + "hand=" + hand);
                board.add("p" + i + "battlefield=" + field);
                if (board.stream().noneMatch(b -> b.startsWith("p" + seat + "library="))) board.add("p" + i + "library=" + String.join(";", Collections.nCopies(12, LIBRARY[i])));
            }
        }

        Table on(String who, String kind, String when, String about, String... picks) {
            rules.get(who).add(new Rule(kind, when, about, picks));
            return this;
        }
        /** The same answer every time. */
        Table always(String who, String kind, String when, String about, String... picks) {
            Rule r = new Rule(kind, when, about, picks);
            r.always = true;
            rules.get(who).add(r);
            return this;
        }
        /** The first time this comes up: do something, then answer (null = the usual answer). */
        Table then(String who, String kind, String when, String about, Function<JsonObject, JsonObject> answer) {
            Rule rule = new Rule(kind, when, about);
            rule.answer = d -> { rules.get(who).remove(rule); return answer.apply(d); };
            rules.get(who).add(rule);
            return this;
        }
        Table cast(String who, String when, String card) { return on(who, "priority", when, "", "Cast " + card); }

        JsonObject play() throws Exception {
            List<LiveGame.Seat> list = new ArrayList<>();
            for (int i = 0; i < seats; i++) {
                Person p = ai.contains(WHO[i]) ? null : new Person(WHO[i], this);
                if (p != null) people.put(WHO[i], p);
                list.add(new LiveGame.Seat(WHO[i], LiveTests.MUTANT_MENACE, p == null ? null : connect(p)));
            }
            result = LiveGame.play(LiveTests.decksDir(), list, 42, board, forge.game.GameType.Commander, maxTurns, 150);
            Thread.sleep(300);
            for (Person p : people.values()) LiveTests.save(p, p.me);
            synchronized (asked) { for (Asked a : asked) if (a.kind().equals("priority") ? !a.chosen().toString().contains("Pass") : !a.kind().equals("mulligan") && (!a.kind().equals("payMana") || a.prompt().startsWith("Pay "))) System.out.println("    " + a); }
            System.out.println("  result: winner=" + result.get("winner") + " draw=" + result.get("draw") + " turns=" + result.get("turns") + " stoppedBy=" + result.get("stoppedBy")
                    + " timedOut=" + result.get("timedOut") + " eliminated=" + result.get("eliminated"));
            return result;
        }

        private Channel connect(Person p) {
            QueueChannel[] pair = QueueChannel.pair();
            lines.put(p.me, pair[1]);
            p.bridge = pair[0];
            LiveTests.runClient(pair[1], p);
            return pair[0];
        }

        /** From the first question on: the table as each turn begins, from the engine itself (a turn with nothing to do sends no state). */
        synchronized void watch(Person p) {
            if (watching) return;
            watching = true;
            forge.game.Game game = Decider.forChannel(p.bridge).game();
            game.subscribeToEvents(new Object() {
                @com.google.common.eventbus.Subscribe public void on(forge.game.event.GameEventTurnBegan e) {
                    boards.put(game.getPhaseHandler().getTurn(), ViewJson.view(game, game.getRegisteredPlayers().get(0)));
                }
            });
        }

        /** This person leaves now, while somebody else is asked (called from that one's answer). */
        void leavesNow(String who) {
            lines.get(who).send(Person.leave());
            try { Thread.sleep(200); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }

        /** The checks every table must pass. */
        void healthy() {
            Asked last = asked.isEmpty() ? null : asked.get(asked.size() - 1);
            check(!result.has("timedOut") && !result.has("stoppedBy"), "the game stands still; the last question was " + last);
            check(result.get("turns").getAsInt() >= maxTurns, "the game went on to turn " + maxTurns + ", not only " + result.get("turns"));
            for (Asked a : asked) check(!a.prompt().contains("Last try was invalid"), "an attack or block was refused: " + a);
            for (Asked a : asked) check(!a.d.has("lastError"), "an answer was refused: " + str(a.d, "lastError") + " at " + a);
            for (Person p : people.values()) {
                for (JsonObject m : p.messages()) check(!"error".equals(str(m, "type")), p.me + " got an error: " + str(m, "error"));
                secrets(p);
                if (!result.get("eliminated").toString().contains(p.me)) for (Rule r : rules.get(p.me)) check(r.always, p.me + " was never asked: " + r);
            }
        }

        /** Nothing a person is sent names a card only another person knows, or shows another hand or a library. */
        private void secrets(Person p) {
            Map<String, String> hidden = new LinkedHashMap<>();   // card -> whose
            for (int i = 0; i < seats; i++) {
                if (WHO[i].equals(p.me)) continue;
                String him = p.me + ">" + WHO[i];
                if (maySee.stream().anyMatch(m -> m.startsWith(him))) continue;   // the cards he saw; his board is checked below
                for (String b : board) if (b.startsWith("p" + i + "hand=") || b.startsWith("p" + i + "library="))
                    for (String c : b.substring(b.indexOf('=') + 1).split(";")) hidden.put(c.split("\\|")[0], WHO[i]);
            }
            int mine = List.of(WHO).indexOf(p.me);
            for (String b : board) if (b.startsWith("p" + mine) || b.contains("battlefield=") || b.contains("graveyard=") || b.contains("command=") || b.contains("exile="))
                for (String c : b.substring(b.indexOf('=') + 1).split(";")) hidden.remove(c.split("\\|")[0]);
            hidden.keySet().removeAll(mayShow);
            List<String> waiting = new ArrayList<>();   // an update can come before the state that shows what became public
            for (JsonObject m : p.messages()) {
                if ("gameOver".equals(str(m, "type"))) break;   // the end screen may show everything
                waiting.add(m.toString());
                if (!m.has("state") || !m.get("state").isJsonObject()) continue;
                JsonObject s = m.getAsJsonObject("state");
                StringBuilder open = new StringBuilder().append(s.get("stack"));
                for (JsonElement e : s.getAsJsonArray("players")) {
                    JsonObject q = e.getAsJsonObject();
                    check(!q.has("library"), p.me + " sees a library of " + str(q, "name"));
                    check(!q.has("hand") || str(q, "name").equals(p.me) || maySee.contains(p.me + ">" + str(q, "name") + " t" + s.get("turn").getAsInt()), p.me + " sees the hand of " + str(q, "name"));
                    open.append(q.get("battlefield")).append(q.get("graveyard")).append(q.get("exile")).append(q.get("command"));
                }
                hidden.keySet().removeIf(c -> open.indexOf(c) >= 0);
                for (String t : waiting) for (var h : hidden.entrySet())
                    check(!t.contains(h.getKey()), p.me + " is told of " + h.getValue() + "'s hidden " + h.getKey() + ": ..." + around(t, h.getKey()));
                waiting.clear();
            }
        }

        // ---- looking back

        List<Asked> of(Predicate<Asked> test) {
            List<Asked> l = new ArrayList<>();
            synchronized (asked) { for (Asked a : asked) if (test.test(a)) l.add(a); }
            return l;
        }
        List<Asked> about(String kind, String text) {
            return of(a -> (kind == null || a.kind().equals(kind)) && (a.source().contains(text) || a.prompt().contains(text)));
        }
        /** Whose turn each turn was. */
        String turns() {
            Map<Integer, String> m = new java.util.TreeMap<>();
            m.put(1, WHO[starts]);
            boards.forEach((t, b) -> { if (t > 1) m.put(t, str(b, "activePlayer")); });
            return m.toString();
        }
        /** The table as this turn began (before its untap step), so as the turn before it ended. */
        JsonObject turn(int t) {
            if (boards.containsKey(t)) return boards.get(t);
            throw new AssertionError("there was no turn " + t + ": " + turns());
        }
    }

    /** How many cards of this name a player has in a zone of this state. */
    static int count(JsonObject state, String who, String zone, String name) { return QaCmdTests.count(state, who, zone, name); }
    static int life(JsonObject state, String who) { return QaCmdTests.life(state, who); }
    static void lives(JsonObject state, int... want) {
        List<Integer> got = new ArrayList<>(), l = new ArrayList<>();
        for (int i = 0; i < want.length; i++) { got.add(life(state, WHO[i])); l.add(want[i]); }
        check(got.equals(l), "life totals of Anna, Ben, Cora, Dave: " + l + ", not " + got);
    }
    static void same(Object got, Object want, String what) { check(want.equals(got), what + ": " + want + ", not " + got); }
    /** Nobody is asked for priority twice while nothing at all happened in between (same stack, same step, no answer but passes). */
    private static void nothingTwice(Table t, int turn) {
        Map<String, String> last = new LinkedHashMap<>();
        for (Asked a : t.of(x -> x.turn() == turn)) {
            if (!a.kind().equals("priority")) { last.clear(); continue; }
            String at = str(a.d.getAsJsonObject("state"), "phase") + a.d.getAsJsonObject("state").getAsJsonArray("stack");
            check(!at.equals(last.get(a.who)), a.who + " is asked twice for the same moment: " + a);
            if (!a.chosen().toString().contains("Pass")) last.clear();
            last.put(a.who, at);
        }
    }

    static List<String> who(List<Asked> l) { return l.stream().map(Asked::who).toList(); }

    private static String around(String t, String part) {
        int i = t.indexOf(part);
        return t.substring(Math.max(0, i - 200), Math.min(t.length(), i + part.length() + 100));
    }

    static final class Person extends ScriptPolicy {
        final String me;
        final Table table;
        Channel bridge;   // the bridge's end of this seat's connection
        Person(String me, Table table) { super(new ArrayList<>()); this.me = me; this.table = table; }

        List<JsonObject> messages() { synchronized (received()) { return new ArrayList<>(received()); } }

        @Override public JsonObject onMessage(JsonObject m) {
            if ("CreatureDied".equals(str(m, "event"))) table.died.putIfAbsent(me, System.currentTimeMillis());
            return super.onMessage(m);
        }

        @Override
        protected JsonObject decide(JsonObject d) {
            table.watch(this);
            JsonObject r = null;
            List<Rule> mine = table.rules.get(me);
            for (Rule rule : new ArrayList<>(mine)) {
                if (rule.kind.equals("*") ? is(d, "priority") || is(d, "payMana") : !rule.kind.equals(str(d, "kind"))) continue;
                if (!when(rule.when, d)) continue;
                if (!rule.about.isEmpty() && !(str(d, "prompt") + " " + (d.has("source") ? d.get("source") : "")).contains(rule.about)) continue;
                r = rule.answer != null ? rule.answer.apply(d) : rule.picks.length == 1 && rule.picks[0].equals("LEAVE") ? leave() : picked(d, rule.picks);
                if (r == null) continue;   // not offered (yet)
                if (!rule.always) mine.remove(rule);
                break;
            }
            if (r == null) r = super.decide(d);
            table.asked.add(new Asked(table.asked.size(), me, d, r));
            if (!r.has("concede")) {
                JsonObject stops = new JsonObject();   // what the app sends with every answer (util.js)
                stops.addProperty("enabled", true);
                stops.addProperty("oppPace", table.pace);
                r.add("smartStops", stops);
            }
            return r;
        }

        static JsonObject leave() {
            JsonObject r = new JsonObject();
            r.addProperty("concede", true);
            return r;
        }

        /** One option for each wanted label part, or null. */
        static JsonObject picked(JsonObject d, String... picks) {
            if (picks.length == 1 && picks[0].startsWith("#")) {   // a number
                JsonObject r = new JsonObject();
                r.addProperty("seq", d.get("seq").getAsInt());
                r.addProperty("number", Integer.parseInt(picks[0].substring(1)));
                return r;
            }
            List<Integer> ids = new ArrayList<>();
            for (String w : picks) {
                int found = -1;
                for (int exact = 1; exact >= 0 && found < 0; exact--) for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    int id = o.get("id").getAsInt();
                    String l = str(o, "label"), card = o.has("card") ? str(o.getAsJsonObject("card"), "name") : "";
                    if (o.has("defender")) l = card + " -> " + str(o, "defender");
                    else if (o.has("attacker")) l = card + " blocks " + str(o.getAsJsonObject("attacker"), "name");
                    if (!ids.contains(id) && (exact == 1 ? l.equals(w) : l.contains(w))) { found = id; break; }
                }
                if (found < 0) return null;
                ids.add(found);
            }
            return choose(d, ids);
        }

        private static boolean when(String when, JsonObject d) {
            JsonObject s = d.getAsJsonObject("state");
            for (String w : when.split(" ")) {
                if (w.isEmpty()) continue;
                if (w.equals("empty")) { if (!s.getAsJsonArray("stack").isEmpty()) return false; }
                else if (w.startsWith("stack:")) { if (stack(d).isEmpty() || !stack(d).get(0).contains(w.substring(6).replace('_', ' '))) return false; }
                else if (w.matches("t\\d+")) { if (s.get("turn").getAsInt() != Integer.parseInt(w.substring(1))) return false; }
                else if (!w.equals(str(s, "phase"))) return false;
            }
            return true;
        }
    }

    /** The stack's cards, top first, each with who controls it. */
    static List<String> stack(JsonObject d) {
        List<String> l = new ArrayList<>();
        for (JsonElement e : d.getAsJsonObject("state").getAsJsonArray("stack")) {
            JsonObject o = e.getAsJsonObject();
            l.add((o.has("source") ? str(o.getAsJsonObject("source"), "name") : str(o, "text")) + "/" + str(o, "controller"));
        }
        return l;
    }

    // ------------------------------------------------------------------ 1: triggers of several people at once

    /**
     * Rules 603.3b, 101.4: triggers go on the stack in turn order from the active player, each person orders only their own, so
     * the last person's resolve first. Ben's turn (seat 2), so the order is Ben, Cora, Dave, Anna. First his Piker dies, then
     * (Grave Pact) one creature of each of the others at the same moment.
     */
    private static void triggers() throws Exception {
        Table t = new Table(4, "Ben",
                "Ben.battlefield=Grave Pact;Blood Artist;Goblin Piker;Swamp;Swamp", "Ben.hand=Doom Blade",
                "Cora.battlefield=Blood Artist;Falkenrath Noble;Runeclaw Bear",
                "Dave.battlefield=Falkenrath Noble;Blood Artist;Coral Merfolk",
                "Anna.battlefield=Blood Artist;Soul Warden;Silvercoat Lion");
        t.cast("Ben", "t1 MAIN1", "Doom Blade").on("Ben", "target", "", "Doom Blade", "Goblin Piker");
        t.always("Ben", "target", "", "Blood Artist", "Anna").always("Cora", "target", "", "", "Ben").always("Dave", "target", "", "", "Cora").always("Anna", "target", "", "", "Dave");
        t.on("Cora", "*", "", "Grave Pact", "Runeclaw Bear").on("Dave", "*", "", "Grave Pact", "Coral Merfolk").on("Anna", "*", "", "Grave Pact", "Silvercoat Lion");
        t.play();
        t.healthy();
        same(who(t.about(null, "sacrifice")), List.of("Cora", "Dave", "Anna"), "Grave Pact asks each other person once, in turn order");
        int pact = t.about(null, "sacrifice").get(0).n;
        List<Asked> first = t.of(a -> a.n < pact && a.kind().equals("target") && !a.source().equals("Doom Blade"));
        same(who(first), List.of("Ben", "Cora", "Cora", "Dave", "Dave", "Anna"), "targets for the first death, in turn order");
        for (Asked a : t.of(x -> x.kind().equals("order"))) for (JsonElement e : a.d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            check(!o.has("controller") || str(o, "controller").equals(a.who), a.who + " orders only their own triggers: " + o);
        }
        List<Asked> second = t.of(a -> a.n > pact && a.kind().equals("target"));
        same(who(second), List.of("Ben", "Ben", "Ben", "Cora", "Cora", "Cora", "Cora", "Cora", "Cora", "Dave", "Dave", "Dave", "Dave", "Dave", "Dave", "Anna", "Anna", "Anna"),
                "targets for the three deaths at once, in turn order");
        // drains: Ben 1+3 at Anna, Cora 2+6 at Ben, Dave 2+6 at Cora, Anna 1+3 at Dave; everyone gains what they drained
        lives(t.turn(2), 40 - 4 + 4, 40 - 8 + 4, 40 - 8 + 8, 40 - 4 + 8);
    }

    // ------------------------------------------------------------------ 2: a board wipe, death triggers at every seat

    private static void wipe() throws Exception {
        for (boolean yes : new boolean[] { true, false }) {
            Table t = new Table(4, "Ben",
                    "Ben.hand=Damnation", "Ben.battlefield=Swamp;Swamp;Swamp;Swamp;Doomed Traveler",
                    "Cora.battlefield=Solemn Simulacrum;Wastes", "Dave.battlefield=Perilous Myr;Goblin Arsonist",
                    "Anna.battlefield=Blood Artist;Silvercoat Lion");
            t.cast("Ben", "t1 MAIN1", "Damnation");
            t.on("Cora", "*", "t1", "Solemn Simulacrum", yes ? "Yes" : "No");
            t.on("Dave", "target", "t1", "Perilous Myr", "Ben").on("Dave", "target", "t1", "Goblin Arsonist", "Anna").on("Dave", "confirm", "t1", "Goblin Arsonist", yes ? "Yes" : "No");
            t.always("Anna", "target", "t1", "Blood Artist", "Dave");
            t.play();
            t.healthy();
            JsonObject s = t.turn(2);
            // Traveler, Solemn, Myr, Arsonist, Lion and the Artist itself: six drains
            lives(s, 40 + 6 - (yes ? 1 : 0), 38, 40, 34);
            check(count(s, "Ben", "battlefield", "Spirit") + count(s, "Ben", "battlefield", "Spirit Token") > 0, "Ben has his Spirit");
            same(QaCmdTests.pl(s, "Cora").get("handSize").getAsInt(), 1 + (yes ? 1 : 0), "Cora's hand");
            same(t.about("target", "Blood Artist").size(), 6, "Anna's targets");
            List<Asked> targets = t.of(a -> a.kind().equals("target") && a.turn() == 1);
            same(who(targets), List.of("Dave", "Dave", "Anna", "Anna", "Anna", "Anna", "Anna", "Anna"), "targets in turn order from Ben");
        }
    }

    // ------------------------------------------------------------------ 3: three people answer one spell

    /** Rules 117.3, 117.4: after a spell its caster has priority first, then the others in turn order; a spell resolves when all passed in a row. */
    private static void counterWar() throws Exception {
        String[] b = { "Ben.hand=Divination;Counterspell", "Ben.battlefield=Island;Island;Island;Island;Island",
                "Cora.hand=Counterspell", "Cora.battlefield=Island;Island", "Dave.hand=Counterspell", "Dave.battlefield=Island;Island",
                "Anna.hand=Counterspell", "Anna.battlefield=Island;Island" };
        Table t = new Table(4, "Ben", b);
        t.cast("Ben", "t1 MAIN1 empty", "Divination");
        t.on("Cora", "priority", "stack:Divination", "", "Cast Counterspell").on("Cora", "*", "", "Counterspell", "Divination");
        t.on("Dave", "priority", "stack:Counterspell/Cora", "", "Cast Counterspell").on("Dave", "*", "", "Counterspell", "Counterspell");
        t.on("Anna", "priority", "stack:Counterspell/Dave", "", "Cast Counterspell").on("Anna", "*", "", "Counterspell", "Counterspell");
        t.play();
        t.healthy();
        List<String> war = new ArrayList<>();
        for (Asked a : t.of(x -> x.turn() == 1 && x.kind().equals("priority") && !stack(x.d).isEmpty())) war.add(a.who + " at " + stack(a.d).get(0));
        same(war.subList(0, 4), List.of("Cora at Divination/Ben", "Dave at Counterspell/Cora", "Anna at Counterspell/Dave", "Ben at Counterspell/Anna"), "who gets the chance, in order");
        nothingTwice(t, 1);
        JsonObject s = t.turn(2);
        same(count(s, "Ben", "graveyard", "Divination"), 1, "Divination was countered");
        same(QaCmdTests.pl(s, "Ben").get("handSize").getAsInt(), 2, "Ben drew nothing");
        for (String w : List.of("Cora", "Dave", "Anna")) same(count(s, w, "graveyard", "Counterspell"), 1, w + "'s Counterspell is used");

        Table u = new Table(4, "Ben", b);   // two let it go, the third counters: then the two get another chance, once
        u.cast("Ben", "t1 MAIN1 empty", "Divination");
        u.on("Anna", "priority", "stack:Divination", "", "Cast Counterspell").on("Anna", "*", "", "Counterspell", "Divination");
        u.play();
        u.healthy();
        war.clear();
        for (Asked a : u.of(x -> x.turn() == 1 && x.kind().equals("priority") && !stack(x.d).isEmpty())) war.add(a.who + " at " + stack(a.d).get(0));
        same(war, List.of("Cora at Divination/Ben", "Dave at Divination/Ben", "Anna at Divination/Ben", "Ben at Counterspell/Anna", "Cora at Counterspell/Anna", "Dave at Counterspell/Anna"), "who gets the chance, in order");
        same(count(u.turn(2), "Ben", "graveyard", "Divination"), 1, "Divination was countered");
    }

    // ------------------------------------------------------------------ 4: two people's commanders in one wipe

    /** Rules 903.9a (its owner may put it into the command zone), 903.8 (two more for each time it was cast from there). */
    private static void commanders() throws Exception {
        for (String keeps : new String[] { "Anna", "Cora" }) {
            boolean anna = keeps.equals("Anna");
            Table t = new Table(4, "Anna",
                    "Anna.command=Isamaru, Hound of Konda|IsCommander", "Anna.battlefield=Plains;Plains;Plains;Plains",
                    "Cora.command=Norin the Wary|IsCommander", "Cora.battlefield=Mountain;Mountain;Mountain;Humility",
                    "Dave.hand=Damnation", "Dave.battlefield=Swamp;Swamp;Swamp;Swamp");
            t.maxTurns = 8;
            t.cast("Anna", "t1 MAIN1", "Isamaru").cast("Cora", "t3 MAIN1", "Norin").cast("Dave", "t4 MAIN1", "Damnation");
            t.on("Anna", "confirm", "t4", "Isamaru", anna ? "Yes" : "No").on("Cora", "confirm", "t4", "Norin", anna ? "No" : "Yes");
            if (anna) t.cast("Anna", "t5 MAIN1", "Isamaru"); else t.cast("Cora", "t7 MAIN1", "Norin");
            t.play();
            t.healthy();
            same(who(t.of(a -> a.kind().equals("confirm") && a.turn() == 4)), List.of("Anna", "Cora"), "each owner is asked about their own commander, once");
            same(t.of(a -> a.d.has("commanderMove")).size(), 2, "commander questions in the whole game");
            JsonObject s = t.turn(5);
            same(List.of(count(s, "Anna", "command", "Isamaru, Hound of Konda"), count(s, "Anna", "graveyard", "Isamaru, Hound of Konda"), count(s, "Cora", "command", "Norin the Wary"), count(s, "Cora", "graveyard", "Norin the Wary")),
                    anna ? List.of(1, 0, 0, 1) : List.of(0, 1, 1, 0), "Isamaru command / graveyard, Norin command / graveyard");
            String cost = t.of(a -> a.kind().equals("payMana") && a.turn() == (anna ? 5 : 7)).get(0).prompt();
            check(cost.contains(anna ? "{2}{W}" : "{2}{R}"), "the second time costs two more: " + cost);
            check(count(t.turn(8), keeps, "battlefield", anna ? "Isamaru, Hound of Konda" : "Norin the Wary") == 1, "the commander is back");
        }
    }

    // ------------------------------------------------------------------ 5: several people choose for one card

    /** Rule 101.4: the choices are made in turn order, then all creatures are sacrificed at the same moment. */
    private static void eachChooses() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Fleshbag Marauder", "Ben.battlefield=Swamp;Swamp;Swamp;Goblin Piker",
                "Cora.battlefield=Runeclaw Bear;Coral Merfolk", "Dave.battlefield=Silvercoat Lion;Hill Giant", "Anna.battlefield=Wind Drake;Giant Spider");
        t.cast("Ben", "t1 MAIN1", "Fleshbag Marauder");
        t.on("Ben", "*", "t1", "Fleshbag", "Goblin Piker").on("Cora", "*", "t1", "Fleshbag", "Coral Merfolk").on("Dave", "*", "t1", "Fleshbag", "Hill Giant").on("Anna", "*", "t1", "Fleshbag", "Giant Spider");
        t.play();
        t.healthy();
        List<Asked> q = t.of(a -> !a.kind().equals("priority") && !a.kind().equals("payMana") && a.turn() == 1);
        same(who(q), List.of("Ben", "Cora", "Dave", "Anna"), "each person chooses once, in turn order");
        for (Asked a : q) for (String c : List.of("Runeclaw Bear", "Coral Merfolk", "Silvercoat Lion", "Hill Giant", "Wind Drake", "Giant Spider", "Goblin Piker", "Fleshbag Marauder"))
            check(count(a.d.getAsJsonObject("state"), a.who, "battlefield", c) > 0 || QaCmdTests.opt(a.d, c) < 0, a.who + " is offered only their own creatures: " + QaCmdTests.labels(a.d));
        JsonObject s = t.turn(2);
        String[][] left = { { "Ben", "Fleshbag Marauder", "Goblin Piker" }, { "Cora", "Runeclaw Bear", "Coral Merfolk" }, { "Dave", "Silvercoat Lion", "Hill Giant" }, { "Anna", "Wind Drake", "Giant Spider" } };
        for (String[] l : left) check(count(s, l[0], "battlefield", l[1]) == 1 && count(s, l[0], "graveyard", l[2]) == 1, l[0] + " lost what " + l[0] + " chose");
    }

    /** Rule 701.38: each person votes, starting with the caster, in turn order. "You" on Council's Judgment is its caster. */
    private static void votes() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Council's Judgment;Capital Punishment", "Ben.battlefield=Plains;Plains;Plains;Swamp;Swamp;Swamp;Swamp;Swamp;Swamp;Goblin Piker",
                "Cora.hand=Air Elemental;Mahamoti Djinn", "Cora.battlefield=Runeclaw Bear;Coral Merfolk;Eager Cadet;Forest", "Dave.hand=Sea Eagle;Snapping Drake",
                "Dave.battlefield=Silvercoat Lion;Hill Giant;Craw Wurm;Forest", "Anna.hand=Benalish Hero;Serra Angel", "Anna.battlefield=Wind Drake;Giant Spider;Grizzly Bears;Wastes");
        t.cast("Ben", "t1 MAIN1 empty", "Council's Judgment").cast("Ben", "t1 MAIN1 empty", "Capital Punishment");
        t.on("Ben", "select", "", "Council's Judgment", "Runeclaw Bear").on("Cora", "select", "", "Council's Judgment", "Silvercoat Lion")
                .on("Dave", "select", "", "Council's Judgment", "Runeclaw Bear").on("Anna", "select", "", "Council's Judgment", "Silvercoat Lion");
        t.on("Ben", "choose", "", "Capital Punishment", "Death").on("Cora", "choose", "", "Capital Punishment", "Taxes").on("Dave", "choose", "", "Capital Punishment", "Death").on("Anna", "choose", "", "Capital Punishment", "Taxes");
        t.on("Cora", "select", "", "sacrifice", "Coral Merfolk", "Eager Cadet").on("Dave", "select", "", "sacrifice", "Hill Giant", "Craw Wurm").on("Anna", "select", "", "sacrifice", "Wind Drake", "Grizzly Bears");
        t.on("Cora", "select", "", "discard", "Air Elemental", "Mahamoti Djinn").on("Dave", "select", "", "discard", "Sea Eagle", "Snapping Drake").on("Anna", "select", "", "discard", "Benalish Hero", "Serra Angel");
        t.play();
        t.healthy();
        List<Asked> votes = t.of(a -> a.prompt().contains("Your vote?"));
        same(who(votes), List.of("Ben", "Cora", "Dave", "Anna", "Ben", "Cora", "Dave", "Anna"), "the votes, in turn order");
        for (Asked a : votes.subList(0, 4)) check(QaCmdTests.opt(a.d, "Goblin Piker") < 0, "Ben's own permanents can't be voted for: " + QaCmdTests.labels(a.d));
        JsonObject s = t.turn(2);
        check(count(s, "Cora", "exile", "Runeclaw Bear") == 1 && count(s, "Dave", "exile", "Silvercoat Lion") == 1, "a tie: both are exiled");
        for (String w : List.of("Cora", "Dave", "Anna")) same(QaCmdTests.pl(s, w).get("handSize").getAsInt(), 1, w + " discarded two");
        same(List.of(count(s, "Cora", "graveyard", "Coral Merfolk"), count(s, "Dave", "graveyard", "Craw Wurm"), count(s, "Anna", "graveyard", "Grizzly Bears"), count(s, "Anna", "battlefield", "Giant Spider")), List.of(1, 1, 1, 1), "what they chose");
    }

    private static void piles() throws Exception {
        String lib = "Air Elemental;Runeclaw Bear;Sea Eagle;Hill Giant;Wind Drake" + ";Autochthon Wurm".repeat(8);
        Table t = new Table(4, "Ben", "Ben.hand=Fact or Fiction;Steam Augury", "Ben.library=" + lib, "Ben.battlefield=Island;Island;Island;Island;Volcanic Island;Volcanic Island;Volcanic Island;Volcanic Island",
                "Cora.library=Darksteel Colossus" + ";Darksteel Colossus".repeat(8));
        t.mayShow.addAll(List.of("Air Elemental", "Runeclaw Bear", "Sea Eagle", "Hill Giant", "Wind Drake", "Autochthon Wurm"));   // revealed
        t.cast("Ben", "t1 MAIN1 empty", "Fact or Fiction").cast("Ben", "t1 MAIN1 empty", "Steam Augury");
        t.on("Ben", "select", "", "Fact or Fiction", "Dave").on("Dave", "select", "", "Fact or Fiction", "Air Elemental", "Hill Giant").on("Ben", "choose", "", "Fact or Fiction", "Pile 2");
        t.on("Ben", "select", "", "Steam Augury", "Anna").on("Anna", "choose", "", "Steam Augury", "Pile 2");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        same(List.of(count(s, "Ben", "graveyard", "Air Elemental"), count(s, "Ben", "graveyard", "Hill Giant"), count(s, "Ben", "graveyard", "Sea Eagle")), List.of(1, 1, 0), "Dave's first pile is in the graveyard");
        same(count(s, "Ben", "graveyard", "Autochthon Wurm") + QaCmdTests.pl(s, "Ben").get("handSize").getAsInt() - 1 - 3, 5, "Steam Augury's five cards");
        for (String w : List.of("Cora")) same(t.of(a -> a.who().equals(w) && (a.source().contains("Augury") || a.source().contains("Fiction"))).size(), 0, "questions to " + w + ", who has nothing to do with it");
    }

    private static void mayPay() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Browbeat;Alliance of Arms;Tempt with Vengeance", "Ben.battlefield=Mountain;Mountain;Mountain;Plains;Plains;Mountain;Mountain;Mountain",
                "Cora.battlefield=Plains;Plains", "Dave.battlefield=Plains;Plains", "Anna.battlefield=Plains;Plains");
        t.cast("Ben", "t1 MAIN1 empty", "Browbeat").on("Ben", "target", "", "Browbeat", "Ben");
        t.on("Ben", "confirm", "", "Browbeat", "No").on("Cora", "confirm", "", "Browbeat", "No").on("Dave", "confirm", "", "Browbeat", "Yes").on("Anna", "confirm", "", "Browbeat", "No");
        t.cast("Ben", "t1 MAIN1 empty", "Alliance of Arms").on("Ben", "number", "", "Alliance", "#1").on("Cora", "number", "", "Alliance", "#2").on("Dave", "number", "", "Alliance", "#0").on("Anna", "number", "", "Alliance", "#1");
        t.cast("Ben", "t1 MAIN1 empty", "Tempt with Vengeance").on("Ben", "number", "", "Tempt", "#1");
        t.on("Cora", "confirm", "", "Tempt", "Yes").on("Dave", "confirm", "", "Tempt", "No").on("Anna", "confirm", "", "Tempt", "Yes");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        lives(s, 40, 40, 40, 35);
        same(QaCmdTests.pl(s, "Ben").get("handSize").getAsInt(), 1, "Ben draws nothing: Dave took the damage");
        same(tokens(s, "Soldier"), List.of(4, 4, 4, 4), "Alliance of Arms: 1 + 2 + 0 + 1");
        same(tokens(s, "Elemental"), List.of(1, 3, 1, 0), "Tempt with Vengeance: Anna and Cora took it");
    }

    /** How many tokens of this kind Anna, Ben, Cora and Dave have. */
    private static List<Integer> tokens(JsonObject s, String kind) {
        List<Integer> l = new ArrayList<>();
        for (String w : WHO) {
            int n = 0;
            for (JsonElement e : QaCmdTests.pl(s, w).getAsJsonArray("battlefield")) {
                JsonObject c = e.getAsJsonObject();
                if (str(c, "name").contains(kind)) n += c.has("count") ? c.get("count").getAsInt() : 1;
            }
            l.add(n);
        }
        return l;
    }

    /** "Secretly": nobody learns a choice before everybody has made one. */
    private static void secretChoice() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Prisoner's Dilemma", "Ben.battlefield=Mountain;Mountain;Mountain;Mountain;Mountain");
        List<String> told = Collections.synchronizedList(new ArrayList<>());
        t.cast("Ben", "t1 MAIN1 empty", "Prisoner's Dilemma");
        t.on("Cora", "choose", "", "Dilemma", "Silence").on("Dave", "choose", "", "Dilemma", "Snitch");
        t.then("Anna", "choose", "", "Dilemma", d -> {
            try { Thread.sleep(300); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
            for (Person p : t.people.values()) for (JsonObject m : p.messages()) {
                JsonObject c = m.deepCopy();
                for (String k : List.of("state", "options", "prompt", "source", "abilityText")) c.remove(k);
                String x = c.toString().replaceAll("secretly chooses silence or snitch.*?Otherwise[^\"]*", "");
                if (x.contains("Cora cho") || x.contains("Dave cho") || x.contains("\"Silence\"") || x.contains("\"Snitch\"")) told.add(p.me + ": " + x);
            }
            return Person.picked(d, "Silence");
        });
        t.play();
        t.healthy();
        check(told.isEmpty(), "told before Anna has chosen: " + told);
        lives(t.turn(2), 28, 40, 28, 40);
    }

    // ------------------------------------------------------------------ 6: tax cards at three seats

    private static void taxes() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Divination", "Ben.battlefield=Island;Island;Island;Island;Island;Island;Island;Island;Island",
                "Cora.battlefield=Rhystic Study", "Dave.battlefield=Smothering Tithe", "Anna.battlefield=Esper Sentinel");
        t.cast("Ben", "t1 MAIN1 empty", "Divination");
        t.on("Ben", "payMana", "", "Pay {1} for Anna's Esper Sentinel", "Auto").on("Ben", "payMana", "", "Rhystic Study", "Don't pay").on("Cora", "confirm", "", "Rhystic Study", "Yes");
        t.on("Ben", "payMana", "", "Smothering Tithe", "Auto").on("Ben", "payMana", "", "Smothering Tithe", "Don't pay");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        same(List.of(QaCmdTests.pl(s, "Anna").get("handSize").getAsInt(), QaCmdTests.pl(s, "Ben").get("handSize").getAsInt(), QaCmdTests.pl(s, "Cora").get("handSize").getAsInt()), List.of(1, 3, 2), "hands: Anna was paid, Ben drew two, Cora one");
        same(tokens(s, "Treasure").get(3), 2, "Dave's Treasures: Ben paid for one of his two cards, Cora couldn't pay for the one Rhystic Study gave her");
        same(t.of(a -> a.kind().equals("payMana") && a.turn() == 1 && !a.who().equals("Ben")).size(), 0, "only Ben is asked to pay");
        nothingTwice(t, 1);
    }

    // ------------------------------------------------------------------ 7: goaded by two people, with an attack limit

    /**
     * Goaded by two people, and the only player who didn't goad can be attacked by two creatures at most (no. 46 at a table of
     * people): the attack his table fills in is accepted as it is, with all four creatures in it (rules 508.1d, 701.15b, 701.15c).
     */
    private static void goad() throws Exception {
        Table t = goadTable(true, "Ben", "Cora").then("Dave", "attack", "t3", "", FriendsTableTests::legalAttack);
        t.play();
        t.healthy();
        JsonObject rules = attackOf(t, "Dave").d.getAsJsonObject("state").getAsJsonObject("attackRules");
        same(rules.getAsJsonArray("each").toString(), "[{\"defender\":\"Anna\",\"max\":2}]", "Dave's table is told the limit");
        List<String> sent = attackOf(t, "Dave").chosen();
        same(sent.size(), 4, "creatures in the attack that is filled in " + sent);
        same(sent.stream().filter(l -> l.endsWith("attacks Anna")).count(), 2L, "creatures at Anna " + sent);
    }

    /** With two at Anna the other two creatures still attack if able: Ben or Cora, though both goaded them (rules 508.1d, 701.15b). */
    private static void faultGoadLimit() throws Exception {
        Table t = goadTable(true, "Ben", "Cora").on("Dave", "attack", "t3", "", "Hill Giant -> Anna", "Runeclaw Bear -> Anna", "Silvercoat Lion -> Ben", "Coral Merfolk -> Cora");
        t.play();
        t.healthy();
        JsonObject d = attackOf(t, "Dave").d;
        for (String who : new String[] { "Anna", "Ben", "Cora" }) {
            JsonObject o = d.getAsJsonArray("options").get(QaCmdTests.opt(d, "Silvercoat Lion", "attacks " + who)).getAsJsonObject();
            check(who.equals("Anna") ? o.get("mustBest").getAsBoolean() : o.has("mustNext"), "Anna first, Ben or Cora when she has her two: " + o);
        }
        lives(t.turn(4), 35, 38, 38, 40);
    }

    /** While there is room at Anna nobody attacks a player who goaded them, and nobody who can attack stays home; the refusal says which. */
    private static void goadRefused() throws Exception {
        String[] giantBear = { "Hill Giant -> Anna", "Runeclaw Bear -> Anna" };
        Table t = goadTable(true, "Ben", "Cora").on("Dave", "attack", "t3", "", giantBear)
                .on("Dave", "attack", "t3", "", "Hill Giant -> Anna", "Runeclaw Bear -> Ben", "Silvercoat Lion -> Ben", "Coral Merfolk -> Cora")
                .on("Dave", "attack", "t3", "", "Hill Giant -> Anna", "Runeclaw Bear -> Anna", "Silvercoat Lion -> Anna", "Coral Merfolk -> Cora")
                .on("Dave", "attack", "t3", "", "Hill Giant -> Cora", "Runeclaw Bear -> Anna", "Silvercoat Lion -> Anna", "Coral Merfolk -> Cora");
        t.play();
        List<String> said = new ArrayList<>();
        for (Asked a : t.of(a -> a.kind().equals("attack") && a.who().equals("Dave"))) said.add(a.prompt().replaceFirst("(?s)^.*?Last try was invalid: ", ""));
        same(said.size(), 4, "three attacks refused, the fourth accepted: " + said);
        check(said.get(1).contains("Must attack if able") && said.get(1).contains("Silvercoat Lion"), "two stay home: " + said.get(1));
        same(said.get(2), "Runeclaw Bear is goaded by Ben and Cora: 1 more creature must attack Anna first", "one at Ben, though Anna has room");
        same(said.get(3), "At most 2 creatures can attack Anna each combat (you sent 3)", "three at Anna");
        lives(t.turn(4), 36, 40, 35, 40);
    }

    /** No limit on the player who is left, or somebody else who can be attacked freely: as before, never a player who goaded them. */
    private static void goadFree() throws Exception {
        Table t = goadTable(false, "Ben", "Cora").then("Dave", "attack", "t3", "", FriendsTableTests::legalAttack);
        t.play();
        t.healthy();
        same(attacked(attackOf(t, "Dave").d), Set.of("Anna"), "goaded by Ben and Cora, no limit: who can be attacked");
        lives(t.turn(4), 40 - 9, 40, 40, 40);
        t = goadTable(true, "Ben").on("Dave", "attack", "t3", "", "Hill Giant -> Anna", "Runeclaw Bear -> Cora", "Silvercoat Lion -> Cora", "Coral Merfolk -> Cora");
        t.play();
        t.healthy();
        same(attacked(attackOf(t, "Dave").d), Set.of("Anna", "Cora"), "goaded by Ben, a limit at Anna, none at Cora: who can be attacked");
        lives(t.turn(4), 40 - 3, 40, 40 - 6, 40);
    }

    /** Nobody is left but the ones who goaded: they are attacked (rule 701.15b, "if able"), one of them or both; not a planeswalker of theirs. */
    private static void goadersOnly() throws Exception {
        String mine = "Hill Giant;Runeclaw Bear", lands = "Mountain;Mountain;Mountain;Mountain";
        Table t = new Table(2, "Anna", "Anna.hand=Disrupt Decorum", "Anna.battlefield=" + lands, "Ben.battlefield=" + mine);
        t.cast("Anna", "t1 MAIN1 empty", "Disrupt Decorum").then("Ben", "attack", "t2", "", FriendsTableTests::legalAttack);
        t.play();
        t.healthy();
        lives(t.turn(3), 40 - 5, 40);
        t = new Table(3, "Anna", "Anna.hand=Disrupt Decorum", "Anna.battlefield=" + lands + ";Jace Beleren|Counters:LOYALTY=3", "Ben.hand=Disrupt Decorum", "Ben.battlefield=" + lands, "Cora.battlefield=" + mine);
        t.cast("Anna", "t1 MAIN1 empty", "Disrupt Decorum").cast("Ben", "t2 MAIN1 empty", "Disrupt Decorum").on("Cora", "attack", "t3", "", "Hill Giant -> Anna", "Runeclaw Bear -> Ben");
        t.play();
        t.healthy();
        same(attacked(attackOf(t, "Cora").d), Set.of("Anna", "Ben"), "goaded by both opponents: who can be attacked");
        lives(t.turn(4), 40 - 3, 40 - 2, 40);
    }

    /** The same boards with Forge's AI as Dave. */
    private static void goadAi() throws Exception {
        for (boolean limit : new boolean[] { true, false }) {
            Table t = goadTable(limit, "Ben", "Cora");
            t.ai.add("Dave");
            t.play();
            t.healthy();
            JsonObject s = t.turn(4);
            int anna = 40 - life(s, "Anna"), others = 80 - life(s, "Ben") - life(s, "Cora");
            System.out.println("  limit " + limit + ": Anna lost " + anna + ", Ben and Cora " + others);
            same(anna + others, 9, "damage of the AI's four goaded creatures" + (limit ? ", two of them at Ben or Cora" : ""));
            check(limit ? anna == 4 || anna == 5 : anna == 9, "at Anna: " + (limit ? "two" : "all four") + " creatures, not " + anna + " damage");
        }
    }

    /** Dave has four creatures; these people goad them before his turn 3. limit: at most two creatures can attack Anna (Crawlspace). */
    private static Table goadTable(boolean limit, String... goaders) {
        Table t = new Table(4, "Ben", "Ben.hand=Disrupt Decorum", "Ben.battlefield=Mountain;Mountain;Mountain;Mountain",
                "Cora.hand=Disrupt Decorum", "Cora.battlefield=Mountain;Mountain;Mountain;Mountain",
                "Dave.battlefield=Hill Giant;Runeclaw Bear;Silvercoat Lion;Coral Merfolk", "Anna.battlefield=" + (limit ? "Crawlspace" : "Wastes"));
        for (String g : goaders) t.cast(g, g.equals("Ben") ? "t1 MAIN1 empty" : "t2 MAIN1 empty", "Disrupt Decorum");
        return t;
    }
    private static Asked attackOf(Table t, String who) { return t.of(a -> a.kind().equals("attack") && a.who().equals(who)).get(0); }
    private static Set<String> attacked(JsonObject d) {
        Set<String> s = new LinkedHashSet<>();
        for (JsonElement e : d.getAsJsonArray("options")) s.add(e.getAsJsonObject().has("defenderId") ? "a planeswalker" : str(e.getAsJsonObject(), "defender"));
        return s;
    }
    /** What the table fills in: "attackRules.legal". */
    private static JsonObject legalAttack(JsonObject d) {
        List<Integer> ids = new ArrayList<>();
        for (JsonElement l : d.getAsJsonObject("state").getAsJsonObject("attackRules").getAsJsonArray("legal")) for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject(), w = l.getAsJsonObject();
            if (o.getAsJsonObject("card").get("id").equals(w.get("card")) && o.get("defender").equals(w.get("defender"))) ids.add(o.get("id").getAsInt());
        }
        return ScriptPolicy.choose(d, ids);
    }

    // ------------------------------------------------------------------ 8, 9: somebody leaves who still has something coming

    /** Rule 724.4: the active player becomes the monarch; when it is the monarch's own turn, the next player in turn order. */
    private static void monarchLeaves() throws Exception {
        for (boolean ownTurn : new boolean[] { true, false }) {
            Table t = new Table(4, "Ben", "Ben.hand=Palace Jailer;Shock", "Ben.battlefield=Plains;Plains;Plains;Plains;Mountain", "Cora.hand=Shock", "Cora.battlefield=Hill Giant;Mountain", "Dave.battlefield=Silvercoat Lion");
            t.cast("Ben", "t1 MAIN1 empty", "Palace Jailer").on("Ben", "target", "", "Palace Jailer", "Silvercoat Lion");
            if (ownTurn) t.on("Ben", "priority", "t1 MAIN1 empty", "", "LEAVE");
            else t.then("Cora", "priority", "t2 MAIN1 empty", "", d -> { t.leavesNow("Ben"); return null; });
            t.play();
            t.healthy();
            JsonObject before = t.of(a -> a.who().equals("Ben") && a.kind().equals("order")).get(0).d.getAsJsonObject("state"), s = t.turn(3);
            same(str(before, "monarch"), "", "nobody is the monarch before");
            same(str(s, "monarch"), "Cora", "the monarch after Ben left on " + (ownTurn ? "his own" : "Cora's") + " turn");
            same(count(s, "Dave", "battlefield", "Silvercoat Lion"), 1, "Dave's Lion is back (an opponent of Ben became the monarch)");
        }
    }

    /** Rules 500.7, 800.4a: a player who left takes no turn; the next one is the next player's after the turn that was going on. */
    private static void extraTurnLeaves() throws Exception {
        for (String who : new String[] { "Ben", "Dave", "nobody" }) {
            Table t = new Table(4, "Ben", "Ben.hand=Time Warp;Shock", "Ben.battlefield=Island;Island;Island;Island;Island;Mountain");
            t.cast("Ben", "t1 MAIN1 empty", "Time Warp").on("Ben", "target", "", "Time Warp", who.equals("Ben") ? "Ben" : "Dave");
            if (who.equals("Ben")) t.on("Ben", "priority", "t1 empty", "", "LEAVE");
            if (who.equals("Dave")) t.then("Ben", "priority", "t1 empty", "", d -> { t.leavesNow("Dave"); return null; });
            t.play();
            t.healthy();
            same(t.turns().replaceAll(", 5=.*", "}"), switch (who) {
                case "Ben" -> "{1=Ben, 2=Cora, 3=Dave, 4=Anna}";
                case "Dave" -> "{1=Ben, 2=Cora, 3=Anna, 4=Ben}";
                default -> "{1=Ben, 2=Dave, 3=Cora, 4=Dave}";
            }, who + " leaves, turn order");
        }
    }

    // ------------------------------------------------------------------ 10: one person plays for another

    /** Rule 723: Ben makes every choice of Cora's turn; Cora makes none, and has her seat back afterwards. */
    private static void mindslaver() throws Exception {
        Table t = slaved();
        t.maxTurns = 7;
        t.on("Ben", "priority", "t2 MAIN1 empty", "", "Cast Runeclaw Bear").on("Cora", "priority", "t6 MAIN1 empty", "", "Cast Shock").on("Cora", "target", "t6", "Shock", "Ben");
        t.play();
        t.healthy();
        same(t.of(a -> a.who().equals("Cora") && a.turn() == 2).size(), 0, "questions to Cora in the turn Ben plays");
        same(count(t.turn(3), "Cora", "battlefield", "Runeclaw Bear"), 1, "Ben cast her Bear for her");
        same(life(t.turn(7), "Ben"), 38, "Cora has her turn back and Shocks Ben");
    }

    private static Table slaved() {
        Table t = new Table(4, "Ben", "Ben.battlefield=Mindslaver;Wastes;Wastes;Wastes;Wastes", "Cora.hand=Shock;Runeclaw Bear", "Cora.battlefield=Mountain;Forest;Forest");
        t.maySee.add("Ben>Cora t2");
        t.on("Ben", "priority", "t1 MAIN1 empty", "", "Mindslaver").on("Ben", "target", "", "Mindslaver", "Cora");
        return t;
    }

    /** Rule 800.4a: whoever leaves, the control ends with them. Cora is her own again at once, or gone with her turn. */
    private static void controllerLeaves() throws Exception {
        Table t = slaved();
        t.maxTurns = 5;
        t.on("Ben", "priority", "t2 MAIN1 empty", "", "LEAVE").on("Cora", "priority", "t2 empty", "", "Cast Runeclaw Bear");
        t.play();
        t.healthy();
        same(count(t.turn(3), "Cora", "battlefield", "Runeclaw Bear"), 1, "Ben is gone: Cora plays on in this very turn");
        same(t.turns().replaceAll(", 6=.*", "}"), "{1=Ben, 2=Cora, 3=Dave, 4=Anna, 5=Cora}", "the turns");
        Table u = slaved();
        u.maxTurns = 5;
        u.then("Ben", "priority", "t2 MAIN1 empty", "", d -> { u.leavesNow("Cora"); return null; });
        u.play();
        u.healthy();
        same(u.turns().replaceAll(", 6=.*", "}"), "{1=Ben, 2=Cora, 3=Dave, 4=Anna, 5=Ben}", "the turns when Cora leaves");
        check(QaCmdTests.out(u.turn(3), "Cora") && !QaCmdTests.out(u.turn(3), "Ben"), "Cora left, not Ben");
    }

    private static void oppositionAgent() throws Exception {
        for (boolean leaves : new boolean[] { false, true }) {
            Table t = new Table(4, "Cora", "Ben.battlefield=Opposition Agent;Wastes;Wastes", "Cora.hand=Demonic Tutor", "Cora.battlefield=Swamp;Swamp",
                    "Cora.library=Sol Ring;Hill Giant" + ";Autochthon Wurm".repeat(9));
            t.maySee.add("Ben>Cora t1");
            t.maxTurns = 5;
            t.cast("Cora", "t1 MAIN1 empty", "Demonic Tutor");
            if (leaves) t.on("Ben", "select", "", "Demonic Tutor", "LEAVE");
            else t.on("Ben", "select", "", "Demonic Tutor", "Sol Ring").cast("Ben", "t4 MAIN1 empty", "Sol Ring");
            t.play();
            t.healthy();
            if (leaves) continue;
            same(t.of(a -> a.who().equals("Cora") && a.source().equals("Demonic Tutor") && !a.kind().equals("payMana")).size(), 0, "Cora is not asked: Ben searches");
            same(count(t.turn(2), "Cora", "exile", "Sol Ring"), 1, "what he found is exiled");
            same(count(t.turn(5), "Ben", "battlefield", "Sol Ring"), 1, "Ben cast it on his turn");
        }
    }

    // ------------------------------------------------------------------ 11, 12: whole boards

    /** Everything Ben doesn't control goes to its OWNER's hand (rule 400.3), tokens are gone, a commander asks its owner. */
    private static void rift() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Cyclonic Rift", "Ben.battlefield=Island;Island;Island;Island;Island;Island;Island;Hill Giant|Owner:P2",
                "Cora.battlefield=Runeclaw Bear;T:w_1_1_soldier;Forest", "Dave.battlefield=Coral Merfolk|Owner:P2;Giant Spider|Owner:P1;Isamaru, Hound of Konda|IsCommander", "Anna.battlefield=Silvercoat Lion|Owner:P3");
        t.on("Ben", "priority", "t1 MAIN1 empty", "", "Overload").on("Dave", "confirm", "", "Isamaru", "No");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        List<Integer> hands = new ArrayList<>();
        for (String w : WHO) hands.add(QaCmdTests.pl(s, w).get("handSize").getAsInt());
        same(hands, List.of(1, 2, 3, 3), "hands of Anna, Ben (his Spider), Cora (Bear, Merfolk), Dave (Lion, Isamaru)");
        same(tokens(s, "Soldier"), List.of(0, 0, 0, 0), "tokens");
        same(count(s, "Ben", "battlefield", "Hill Giant"), 1, "Ben keeps the Giant he controls");
        same(count(s, "Cora", "battlefield", "Forest"), 1, "lands stay");
    }

    private static void teferi() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Damnation", "Ben.battlefield=Swamp;Swamp;Swamp;Swamp;Hill Giant", "Cora.battlefield=Blood Artist;Darksteel Myr",
                "Dave.hand=Teferi's Protection", "Dave.battlefield=Plains;Plains;Plains;Silvercoat Lion;Runeclaw Bear", "Anna.battlefield=Darksteel Myr;Wind Drake");
        t.cast("Ben", "t1 MAIN1 empty", "Damnation").on("Dave", "priority", "stack:Damnation", "", "Cast Teferi's Protection");
        t.always("Cora", "target", "t1", "Blood Artist", "Anna").on("Cora", "attack", "t2", "", "Darksteel Myr -> Dave");
        t.play();
        t.healthy();
        List<Asked> drains = t.about("target", "Blood Artist");
        same(drains.size(), 3, "deaths Cora's Blood Artist saw (Giant, Drake, itself; not Dave's phased out creatures)");
        for (Asked a : drains) check(QaCmdTests.opt(a.d, "Dave") < 0, "Dave has protection from everything: " + QaCmdTests.labels(a.d));
        JsonObject two = t.turn(2), three = t.turn(4);
        same(count(two, "Dave", "graveyard", "Silvercoat Lion"), 0, "Dave's Lion didn't die");
        lives(three, 37, 40, 43, 40);
        same(List.of(count(three, "Dave", "battlefield", "Silvercoat Lion"), count(three, "Dave", "battlefield", "Runeclaw Bear"), count(three, "Dave", "exile", "Teferi's Protection")), List.of(1, 1, 1), "Dave's board is back on his turn, the spell exiled");
    }

    // ------------------------------------------------------------------ 13: the person who must answer leaves

    /** Rule 800.4a, d: what the leaver controlled is gone, choices they had to make are not waited for, and the others' go on. */
    private static void leaveAsked() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String at : new String[] { "target of a trigger", "sacrifice", "order of triggers", "pay", "vote", "block", "pile", "may" }) {
            Table t = new Table(4, "Ben", "Ben.hand=Doom Blade;Divination;Council's Judgment;Fact or Fiction", "Ben.battlefield=Swamp;Swamp;Island;Plains;Plains;Island;Grave Pact;Goblin Piker;Hill Giant",
                    "Cora.battlefield=Runeclaw Bear;Wall of Stone", "Dave.battlefield=" + (at.startsWith("order") ? "Blood Artist;Falkenrath Noble" : at.equals("may") ? "Rhystic Study;Coral Merfolk" : "Blood Artist;Coral Merfolk"), "Anna.battlefield=Silvercoat Lion;Wind Drake" + (at.equals("pay") ? ";Rhystic Study" : ""));
            switch (at) {
                case "target of a trigger", "sacrifice", "order of triggers" -> {
                    t.cast("Ben", "t1 MAIN1", "Doom Blade").on("Ben", "target", "", "Doom Blade", "Goblin Piker");
                    if (at.equals("sacrifice")) t.on("Dave", "select", "", "sacrifice", "LEAVE");
                    else t.on("Dave", at.startsWith("order") ? "order" : "target", "", "", "LEAVE");
                }
                case "pay" -> t.cast("Ben", "t1 MAIN1", "Divination").on("Ben", "payMana", "", "Rhystic Study", "LEAVE");
                case "may" -> t.cast("Ben", "t1 MAIN1", "Divination").on("Ben", "payMana", "", "Rhystic Study", "Don't pay").on("Dave", "confirm", "", "Rhystic Study", "LEAVE");
                case "vote" -> t.cast("Ben", "t1 MAIN1", "Council's Judgment").on("Dave", "select", "", "vote", "LEAVE");
                case "pile" -> t.cast("Ben", "t1 MAIN1", "Fact or Fiction").on("Ben", "select", "", "Fact or Fiction", "Dave").on("Dave", "select", "", "Fact or Fiction", "LEAVE");
                default -> t.on("Ben", "attack", "t1", "", "Hill Giant -> Dave", "Goblin Piker -> Cora").on("Dave", "block", "", "", "LEAVE").on("Cora", "block", "", "", "Wall of Stone");
            }
            t.mayShow.addAll(List.of(LIBRARY[1]));   // Fact or Fiction shows it
            String gone = at.equals("pay") ? "Ben" : "Dave";
            System.out.println("   leaves at: " + at);
            try {
                t.play();
                t.healthy();
                check(t.of(a -> a.who().equals(gone) && a.r.has("concede")).size() == 1, gone + " was asked and left");
                JsonObject s = t.turn(2);
                check(QaCmdTests.out(s, gone) && QaCmdTests.pl(s, gone).getAsJsonArray("battlefield").isEmpty(), gone + " is out with everything they had");
                if (!at.equals("pay") && !at.equals("vote") && !at.equals("block") && !at.equals("may") && !at.equals("pile"))
                    same(who(t.of(a -> a.prompt().contains("sacrifice.") && !a.r.has("concede"))), List.of("Cora", "Anna"), "Grave Pact still asks the others");
                if (at.equals("vote")) same(t.of(a -> a.prompt().contains("Your vote?") && a.who().equals("Anna")).size(), 1, "Anna still votes");
                if (at.equals("pile")) same(QaCmdTests.pl(s, "Ben").get("handSize").getAsInt() + QaCmdTests.pl(s, "Ben").getAsJsonArray("graveyard").size(), 4 + 5 + 1, "Ben's cards: all five went somewhere");
                if (at.equals("may")) same(QaCmdTests.pl(s, "Ben").get("handSize").getAsInt(), 4 + 2, "Ben's Divination still resolves");
            } catch (AssertionError e) { bad.add(at + ": " + e.getMessage()); }
        }
        check(bad.isEmpty(), String.join("\n    ", bad));
    }

    /**
     * What happens is on every page at the same moment. One seat's pause (time to look at a fight) holds the game thread: what the other
     * seats held back for the next view must go out before it, or their pages show dead creatures for as long as the pause lasts.
     */
    private static void sameMoment() throws Exception {
        Table t = new Table(4, "Ben", "Ben.battlefield=Hill Giant;Craw Wurm;Runeclaw Bear", "Cora.battlefield=Coral Merfolk", "Dave.battlefield=Giant Spider;Silvercoat Lion", "Anna.battlefield=Eager Cadet");
        t.pace = "smart";
        t.maxTurns = 2;
        t.on("Ben", "attack", "t1", "", "Hill Giant -> Cora", "Craw Wurm -> Dave", "Runeclaw Bear -> Anna");
        t.on("Cora", "block", "", "", "Coral Merfolk blocks Hill Giant");
        t.on("Dave", "block", "", "", "Giant Spider blocks Craw Wurm");
        t.on("Anna", "block", "", "", "Eager Cadet blocks Runeclaw Bear");
        t.play();
        same(t.died.keySet(), Set.of("Anna", "Ben", "Cora", "Dave"), "who was told of the dead creatures");
        long first = Collections.min(t.died.values());
        Map<String, Long> late = new java.util.TreeMap<>();
        t.died.forEach((who, at) -> late.put(who, at - first));
        System.out.println("  told after (ms): " + late);
        check(Collections.max(late.values()) < 700, "everybody sees the creatures die at the same moment, not " + late + " ms after the first");
    }

    // ------------------------------------------------------------------ 14: combat against three people

    /** Rule 509.1: each defending person is asked about the creatures that attack them, and nobody else's. */
    private static void combat() throws Exception {
        Table t = new Table(4, "Ben", "Ben.battlefield=Hill Giant;Craw Wurm;Runeclaw Bear;Wind Drake", "Cora.battlefield=Coral Merfolk;Goblin Piker",
                "Dave.battlefield=Giant Spider;Silvercoat Lion", "Anna.battlefield=Eager Cadet");
        t.on("Ben", "attack", "t1", "", "Hill Giant -> Cora", "Craw Wurm -> Dave", "Runeclaw Bear -> Anna", "Wind Drake -> Cora");
        t.on("Cora", "block", "", "", "Coral Merfolk blocks Hill Giant", "Goblin Piker blocks Hill Giant");
        t.on("Dave", "block", "", "", "Giant Spider blocks Craw Wurm");
        t.on("Anna", "block", "", "");
        t.play();
        t.healthy();
        List<Asked> blocks = t.of(a -> a.kind().equals("block") && a.turn() == 1);
        same(who(blocks), List.of("Cora", "Dave", "Anna"), "who is asked for blocks, in turn order");
        Map<String, List<String>> at = Map.of("Cora", List.of("Hill Giant", "Wind Drake"), "Dave", List.of("Craw Wurm"), "Anna", List.of("Runeclaw Bear"));
        for (Asked a : blocks) for (JsonElement e : a.d.getAsJsonArray("options"))
            check(at.get(a.who).contains(str(e.getAsJsonObject().getAsJsonObject("attacker"), "name")), a.who + " is offered to block " + str(e.getAsJsonObject(), "label"));
        JsonObject s = t.turn(2);
        lives(s, 38, 40, 38, 40);
        same(List.of(count(s, "Ben", "graveyard", "Hill Giant"), count(s, "Dave", "graveyard", "Giant Spider"), count(s, "Ben", "battlefield", "Craw Wurm")), List.of(1, 1, 1), "who died");
    }

    /**
     * Rule 101.4 (this very text is its example): all are sacrificed at the same moment. Forge puts each creature away before the
     * next person is asked, but counts them as one moment: Cora's Anafenza still exiles what the others sacrifice after her.
     */
    private static void sacrificeTogether() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Fleshbag Marauder", "Ben.battlefield=Swamp;Swamp;Swamp;Goblin Piker",
                "Cora.battlefield=Anafenza, the Foremost;Coral Merfolk", "Dave.battlefield=Silvercoat Lion;Hill Giant", "Anna.battlefield=Wind Drake;Giant Spider");
        t.cast("Ben", "t1 MAIN1", "Fleshbag Marauder");
        t.on("Ben", "select", "t1", "Fleshbag", "Goblin Piker").on("Cora", "select", "t1", "Fleshbag", "Anafenza").on("Dave", "select", "t1", "Fleshbag", "Hill Giant").on("Anna", "select", "t1", "Fleshbag", "Giant Spider");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        same(List.of(count(s, "Ben", "exile", "Goblin Piker"), count(s, "Dave", "exile", "Hill Giant"), count(s, "Anna", "exile", "Giant Spider")), List.of(1, 1, 1), "exiled by Anafenza (Ben's, Dave's, Anna's)");
    }

    // ------------------------------------------------------------------ more of what several people meet

    /** Rule 101.4a: cards picked from hands stay unknown until everybody has picked. */
    private static void hiddenPicks() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Show and Tell;Syphon Mind", "Ben.battlefield=Island;Island;Island;Swamp;Swamp;Swamp;Swamp",
                "Cora.hand=Air Elemental;Sea Eagle", "Dave.hand=Serra Angel;Benalish Hero", "Anna.hand=Craw Wurm;Wind Drake");
        List<String> told = Collections.synchronizedList(new ArrayList<>());
        t.cast("Ben", "t1 MAIN1 empty", "Show and Tell").cast("Ben", "t1 MAIN1 empty", "Syphon Mind");
        String[][] picks = { { "Cora", "Air Elemental", "Sea Eagle" }, { "Dave", "Serra Angel", "Benalish Hero" }, { "Anna", "Craw Wurm", "Wind Drake" } };
        for (int i = 0; i < 3; i++) for (int k = 1; k <= 2; k++) {
            String[] mine = picks[i];
            int card = k, seat = i;
            t.then(mine[0], "*", k == 1 ? "stack:Show_and_Tell" : "stack:Syphon_Mind", "", d -> {
                for (int j = 0; j < seat; j++) if (d.toString().contains(picks[j][card])) told.add(mine[0] + " is shown " + picks[j][0] + "'s " + picks[j][card] + " before the pick");
                return Person.picked(d, mine[card]);
            });
        }
        t.play();
        t.healthy();
        check(told.isEmpty(), String.valueOf(told));
        JsonObject s = t.turn(2);
        for (String[] p : picks) check(count(s, p[0], "battlefield", p[1]) == 1 && count(s, p[0], "graveyard", p[2]) == 1, p[0] + " put down and discarded what " + p[0] + " picked");
        same(QaCmdTests.pl(s, "Ben").get("handSize").getAsInt(), 4 - (count(s, "Ben", "battlefield", HAND[1])), "Ben drew three");
    }

    /** Rule 903.9a: exile asks each owner too, all in one go. */
    private static void exiledCommanders() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Merciless Eviction", "Ben.battlefield=Plains;Plains;Plains;Swamp;Swamp;Swamp",
                "Cora.battlefield=Krenko, Mob Boss|IsCommander", "Dave.battlefield=Isamaru, Hound of Konda|IsCommander", "Anna.battlefield=Kytheon, Hero of Akros|IsCommander");
        t.cast("Ben", "t1 MAIN1 empty", "Merciless Eviction").on("Ben", "*", "", "Merciless Eviction", "Exile all creatures");
        t.on("Cora", "confirm", "t1", "Krenko", "No").on("Dave", "confirm", "t1", "Isamaru", "Yes").on("Anna", "confirm", "t1", "Kytheon", "Yes");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        same(List.of(count(s, "Cora", "exile", "Krenko, Mob Boss"), count(s, "Dave", "command", "Isamaru, Hound of Konda"), count(s, "Anna", "command", "Kytheon, Hero of Akros")), List.of(1, 1, 1), "Cora's in exile, Dave's and Anna's in the command zone");
        same(t.of(a -> a.d.has("commanderMove")).size(), 3, "commander questions");
    }

    /** Rule 800.4a: Cora dies of Anna's trigger while her own waits below it: hers is gone, one that targets her does nothing. */
    private static void diesMidStack() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Damnation", "Ben.battlefield=Swamp;Swamp;Swamp;Swamp", "Cora.life=5", "Cora.battlefield=Perilous Myr",
                "Dave.battlefield=Blood Artist", "Anna.battlefield=Kokusho, the Evening Star");
        t.cast("Ben", "t1 MAIN1 empty", "Damnation").on("Cora", "target", "", "Perilous Myr", "Ben").always("Dave", "target", "", "Blood Artist", "Cora");
        t.play();
        t.healthy();
        JsonObject s = t.turn(2);
        check(QaCmdTests.out(s, "Cora"), "Cora is out");
        same(List.of(life(s, "Anna"), life(s, "Ben"), life(s, "Dave")), List.of(55, 35, 35), "Anna, Ben, Dave");
        same(t.turns().replaceAll(", 4=.*", "}"), "{1=Ben, 2=Dave, 3=Anna}", "the turns");
    }

    /** Each player may search their own library: turn order, own cards only, "no" is fine. */
    private static void explorer() throws Exception {
        String lib = ";Autochthon Wurm".repeat(8);
        Table t = new Table(4, "Ben", "Ben.hand=Doom Blade", "Ben.battlefield=Swamp;Swamp;Veteran Explorer", "Ben.library=Island;Swamp" + lib,
                "Cora.library=Forest;Forest" + ";Darksteel Colossus".repeat(8), "Dave.library=Mountain;Mountain" + ";Khalni Hydra".repeat(8), "Anna.library=Plains;Plains" + ";Draco".repeat(8));
        t.mayShow.addAll(List.of("Island", "Swamp", "Forest", "Mountain", "Plains"));   // on every table
        t.cast("Ben", "t1 MAIN1 empty", "Doom Blade").on("Ben", "target", "", "Doom Blade", "Veteran Explorer");
        t.on("Cora", "confirm", "t1", "Veteran Explorer", "Yes").on("Dave", "confirm", "t1", "Veteran Explorer", "No").on("Anna", "confirm", "t1", "Veteran Explorer", "Yes").on("Ben", "confirm", "t1", "Veteran Explorer", "Yes");
        t.play();
        t.healthy();
        same(who(t.of(a -> a.kind().equals("confirm") && a.source().equals("Veteran Explorer"))), List.of("Ben", "Cora", "Dave", "Anna"), "who may search, in turn order");
    }

    /** Rule 800.4a: a donated permanent goes back when the one who got it leaves, and is gone when its owner leaves. */
    private static void donated() throws Exception {
        for (String who : new String[] { "Cora", "Ben" }) {
            Table t = new Table(4, "Ben", "Ben.hand=Donate;Shock", "Ben.battlefield=Island;Island;Island;Mountain;Hill Giant", "Dave.hand=Shock", "Dave.battlefield=Mountain");
            t.cast("Ben", "t1 MAIN1 empty", "Donate").on("Ben", "target", "", "Donate", "Cora").on("Ben", "target", "", "Donate", "Hill Giant");
            t.then("Ben", "priority", "t1 MAIN1 empty", "", d -> {
                check(count(d.getAsJsonObject("state"), "Cora", "battlefield", "Hill Giant") == 1, "Cora has the Giant");
                if (who.equals("Cora")) { t.leavesNow("Cora"); return null; }
                return Person.leave();
            });
            t.play();
            t.healthy();
            JsonObject s = t.turn(3);
            same(List.of(count(s, "Ben", "battlefield", "Hill Giant"), count(s, "Cora", "battlefield", "Hill Giant")), who.equals("Cora") ? List.of(1, 0) : List.of(0, 0), who + " leaves: Ben's / Cora's Giant");
        }
    }

    /** Xantcha: Ben's commander under Cora's control; anybody may pay {3}; when it dies Ben, its owner, is asked. */
    private static void sleeperAgent() throws Exception {
        Table t = new Table(4, "Ben", "Ben.command=Xantcha, Sleeper Agent|IsCommander", "Ben.battlefield=Swamp;Mountain;Mountain", "Dave.battlefield=Wastes;Wastes;Wastes",
                "Anna.hand=Terminate", "Anna.battlefield=Swamp;Mountain;Silvercoat Lion");
        t.maxTurns = 6;
        t.cast("Ben", "t1 MAIN1 empty", "Xantcha").on("Ben", "*", "t1", "Xantcha", "Cora");
        t.on("Cora", "attack", "t2", "", "Xantcha, Sleeper Agent -> Dave");
        t.on("Dave", "priority", "t3 MAIN1 empty", "", "Xantcha");
        t.cast("Anna", "t4 MAIN1 empty", "Terminate").on("Anna", "target", "", "Terminate", "Xantcha");
        t.on("Ben", "confirm", "t4", "Xantcha", "Yes");
        t.play();
        t.healthy();
        JsonObject s = t.turn(5);
        same(List.of(life(s, "Cora"), life(s, "Dave")), List.of(38, 35), "Cora lost 2 to Dave's activation, Dave took 5 in combat");
        same(QaCmdTests.cmdDamage(s, "Dave", "Xantcha, Sleeper Agent"), 5, "commander damage to Dave, though Cora attacked with it");
        same(count(s, "Ben", "command", "Xantcha, Sleeper Agent"), 1, "back in its owner's command zone");
        same(who(t.of(a -> a.d.has("commanderMove"))), List.of("Ben"), "who is asked about the commander");
    }

    /** Every other person gets a copy and may choose its target. */
    private static void hiveMind() throws Exception {
        Table t = new Table(4, "Ben", "Ben.hand=Shock", "Ben.battlefield=Mountain", "Dave.battlefield=Hive Mind");
        t.cast("Ben", "t1 MAIN1 empty", "Shock").on("Ben", "target", "", "Shock", "Anna");
        for (String[] w : new String[][] { { "Cora", "Ben" }, { "Dave", "Cora" }, { "Anna", "Dave" } })
            t.on(w[0], "target", "", "Shock", w[1]).always(w[0], "confirm", "", "", "Yes");
        t.play();
        t.healthy();
        lives(t.turn(2), 38, 38, 38, 38);
    }
}
