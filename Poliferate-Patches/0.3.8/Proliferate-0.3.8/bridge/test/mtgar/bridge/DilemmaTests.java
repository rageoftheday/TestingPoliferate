// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

/**
 * "You face a dilemma as you choose one or more modes for a spell or ability" (Star Trek): the owner's deck with The Caretaker,
 * December 26, 2026. CR 700.2 (what a mode is), 700.2g (a copy keeps the modes, nobody chooses), 702.42a (entwine: you choose
 * all modes), 733.1 (a cast taken back never happened).
 *   dilemmaCards     every modal card of the deck, cast, triggered or activated: counted, once each; the others don't count
 *   dilemmaTurns     both players' end steps, a late Caretaker, a cast taken back, undo, an opponent's modes, copies of the trigger
 *   dilemmaFreeCast  what the Caretaker finds: every kind of card, a no, a card that can't be cast, an empty library
 */
final class DilemmaTests {
    private DilemmaTests() {}

    static final String CARETAKER = "The Caretaker", BEARS = "Grizzly Bears";
    static final String MANA = many("Island", 9) + ";" + many("Underground Sea", 3);

    static void run(String name) throws Exception {
        switch (name) {
            case "dilemmaCards" -> cards();
            case "dilemmaTurns" -> turns();
            case "dilemmaFreeCast" -> free();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    /** What one scripted game saw. */
    static final class Seen {
        final Map<Integer, Integer> faced = new TreeMap<>();   // turn -> dilemmas of "You" (the most seen that turn)
        final Map<Integer, Integer> fired = new TreeMap<>();   // turn -> creature cards the Caretaker's trigger has exiled so far
        final Map<Integer, Integer> theirs = new TreeMap<>();  // the same as faced, for all opponents together
        final List<String> asked = new ArrayList<>();          // every question that isn't priority or payment
        final List<String> did = new ArrayList<>();
        final Map<String, String> where = new TreeMap<>();     // card name -> where it was at the last question
        final List<String> log = new ArrayList<>();            // what the player is told (notices, game log lines)
        String could = "";                                     // what there was to do, the last time something could not be done
        String end = "";                                       // what the test's own question about the game said last, before the last turn's cleanup
        Runnable look;
        boolean listening;
        JsonObject last;
        int f(int turn) { return faced.getOrDefault(turn, -1); }
        int x(int turn) { int n = 0; for (var e : fired.entrySet()) if (e.getKey() <= turn) n = Math.max(n, e.getValue()); return n; }
    }

    /** A test's own question about the game, asked at every decision (null: none). */
    static java.util.function.Function<forge.game.Game, String> probe;

    /** What to do: "turn:option" at priority with an empty stack (turn:! = also with a stack), in this order; "=answer" picks in questions. */
    static Seen game(int last, String script, String answers, String... board) throws Exception {
        return game(last, script, answers, 1, board);
    }

    static Seen game(int last, String script, String answers, int opponents, String... board) throws Exception {
        Seen s = new Seen();
        List<String> todo = new ArrayList<>(script.isEmpty() ? List.of() : Arrays.asList(script.split(";")));
        List<String> says = new ArrayList<>(answers.isEmpty() ? List.of() : Arrays.asList(answers.split(";")));
        Bot[] me = { null };
        Runnable look = () -> {
            Decider dec = Decider.forChannel(me[0].server);
            if (dec == null || dec.game() == null) return;
            var game = dec.game();
            int t = game.getPhaseHandler().getTurn();
            if (!s.listening && t > 0) { s.listening = true; game.subscribeToEvents(new Object() { @com.google.common.eventbus.Subscribe public void on(forge.game.event.GameEvent e) { s.look.run(); } }); }
            boolean over = game.getPhaseHandler().getPhase() == forge.game.phase.PhaseType.CLEANUP || game.getPhaseHandler().getPhase() == null;
            Player you = game.getPlayers().get(0);
            for (Player p : game.getRegisteredPlayers()) if (p.getName().equals("You")) you = p;
            if (!over) s.faced.put(t, you.getDilemmasFacedThisTurn());
            int n = 0, other = 0;
            for (Player p : game.getRegisteredPlayers()) if (p != you) other += p.getDilemmasFacedThisTurn();
            if (!over) s.theirs.put(t, other);
            for (Player p : game.getRegisteredPlayers()) for (Card c : p.getCardsIn(ZoneType.Exile)) if (p != you && c.getName().equals(BEARS)) n++;
            s.fired.merge(t, n, Math::max);
            // up to the end step of the last turn: later there is your next draw, and "until end of turn" is over
            if (probe != null && !over && t > 0 && t <= last) try { s.end = String.valueOf(probe.apply(game)); } catch (RuntimeException e) { /* in the middle of something */ }
            s.where.clear();
            for (Player p : game.getRegisteredPlayers()) for (ZoneType z : List.of(ZoneType.Battlefield, ZoneType.Graveyard, ZoneType.Exile, ZoneType.Hand, ZoneType.Stack, ZoneType.Library))
                for (Card c : p.getCardsIn(z)) s.where.merge(c.getName(), (p == you ? "your " : "their ") + z, (x, y) -> x.contains(y) ? x : x + "+" + y);
        };
        s.look = look;
        me[0] = new Bot(d -> {
            look.run();
            int t = turn(d);
            s.last = d.getAsJsonObject("state");
            if (is(d, "priority")) {
                if (t > last) return concede();
                if (todo.isEmpty()) return null;
                String[] next = todo.get(0).split(":", 2);
                boolean any = next[1].startsWith("!");
                String what = any ? next[1].substring(1) : next[1];
                if (Integer.parseInt(next[0]) != t || (!any && !stackEmpty(d)) || (any && stackEmpty(d))) return null;
                if (what.equals("undo")) { todo.remove(0); s.did.add("undo"); return j("{'undo':true}"); }
                int o = opt(d, what);
                if (o < 0) { s.could = "turn " + t + ": " + d.getAsJsonArray("options").asList().stream().map(e -> ScriptPolicy.str(e.getAsJsonObject(), "label")).toList(); return null; }
                todo.remove(0);
                s.did.add(what);
                JsonObject r = pick(d, o);
                if (script.contains("!undo")) r.add("smartStops", j("{'enabled':true,'hold':true,'oppPace':'off'}"));
                return r;
            }
            if (is(d, "attack")) {   // "@1:Narset" among the answers: she attacks on turn 1
                List<Integer> go = new ArrayList<>();
                for (String a : answers.split(";")) if (a.startsWith("@" + t + ":")) { int o = optNot(d, a.substring(a.indexOf(':') + 1), go); if (o >= 0) go.add(o); }
                return go.isEmpty() ? null : pick(d, go.stream().mapToInt(Integer::intValue).toArray());
            }
            if (is(d, "payMana") || is(d, "mulligan")) return null;
            StringBuilder q = new StringBuilder(ScriptPolicy.str(d, "kind") + " \"" + ScriptPolicy.str(d, "prompt") + "\" [");
            for (JsonElement e : d.getAsJsonArray("options")) q.append(ScriptPolicy.str(e.getAsJsonObject(), "label")).append(" | ");
            s.asked.add(q + "]");
            int max = d.has("max") ? d.get("max").getAsInt() : 1;
            List<Integer> ids = new ArrayList<>();
            for (int i = 0; i < says.size() && ids.size() < Math.max(1, max); ) {
                int o = optNot(d, says.get(i), ids);
                if (o >= 0) { ids.add(o); says.remove(i); } else i++;
            }
            if (!ids.isEmpty()) return pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
            return is(d, "confirm") && q.toString().contains(BEARS) ? pick(d, opt(d, "No")) : null;
        }) {
            @Override
            public synchronized JsonObject onMessage(JsonObject msg) {   // everything the player is told, question or not
                if (msg.has("log")) for (JsonElement e : msg.getAsJsonArray("log")) s.log.add(e.toString());
                if (List.of("autoPassed", "message", "notice").contains(String.valueOf(ScriptPolicy.str(msg, "type")))) s.log.add(msg.toString());
                return super.onMessage(msg);
            }
        };
        List<S> seats = new ArrayList<>(List.of(new S("You", me[0])));
        for (int i = 1; i <= opponents; i++) seats.add(new S(opponents == 1 ? "Opponent" : "Opp" + i, null));
        List<String> b = new ArrayList<>(List.of("p0life=40", "p1life=40", "p1library=" + many("Island;" + BEARS, 15), "p0library=" + many("Forest", 25)));
        for (int i = 2; i <= opponents; i++) b.addAll(List.of("p" + i + "life=40", "p" + i + "library=" + many("Island;" + BEARS, 15)));
        b.addAll(List.of(board));
        play(BigNumberTests.board(b.toArray(new String[0])), 40, seats.toArray(new S[0]));
        for (JsonObject k : me[0].kept) s.log.add(k.toString());
        if (!todo.isEmpty()) s.did.add("NOT DONE " + todo);
        return s;
    }

    /** opt(), but an option already picked is not picked twice (the same mode three times: Mystic Confluence). */
    private static int optNot(JsonObject d, String text, List<Integer> not) {
        for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            if (ScriptPolicy.str(o, "label").contains(text) && !not.contains(o.get("id").getAsInt())) return o.get("id").getAsInt();
        }
        return -1;
    }

    private static void show(String what, Seen s) {
        System.out.println("  == " + what + ": did " + s.did + ", faced " + s.faced + ", Caretaker's finds " + s.fired);
        for (String a : s.asked) System.out.println("       " + a.replace("\r", "").replace("\n", " / "));
    }

    private static void cards() throws Exception {
        List<String> bad = new ArrayList<>();
        // {your hand, more of your battlefield, what you do, your answers, dilemmas this turn}
        String[][] cases = {
            { "Test of Priorities", "", "1:Cast Test of Priorities", "Power to Engines", "1" },
            { "Test of Priorities", "Runeclaw Bear", "1:Cast Test of Priorities", "Power to Life Support;Runeclaw Bear", "1" },
            { "Consider the Prime Directive", "", "1:Cast Consider the Prime Directive", "Observe", "1" },
            { "Archmage's Charm", "", "1:Cast Archmage's Charm", "draws two;You", "1" },
            { "Cryptic Command", "", "1:Cast Cryptic Command", "Tap all;Draw a card", "1" },
            { "Mystic Confluence", "", "1:Cast Mystic Confluence", "Draw a card;Draw a card;Draw a card", "1" },
            { "Three Steps Ahead", "", "1:Cast Three Steps Ahead", "Draw two;None", "1" },
            { "Three Steps Ahead", "Sol Ring", "1:Cast Three Steps Ahead", "Create a token;Draw two;Sol Ring", "1" },
            { "Sapphire Charm", "", "1:Cast Sapphire Charm", "draws a card;You", "1" },
            { "You See a Guard Approach", "", "1:Cast You See a Guard Approach", "Hide;Caretaker", "1" },
            { "You Come to a River", "", "1:Cast You Come to a River", "Find a Crossing;Caretaker", "1" },
            { "Dream's Grip", "", "1:Cast Dream's Grip", "Untap target;Island", "1" },
            { "Dream's Grip", "", "1:Cast Dream's Grip", "Entwine;Island;Island", "1" },
            { "Perplexing Test", "", "1:Cast Perplexing Test", "creature tokens", "1" },
            { "Subcommander T'Pol", "", "1:Cast Subcommander T'Pol", "Tap up to one", "1" },
            { "Aether Channeler", "", "1:Cast Aether Channeler", "Draw a card", "1" },
            { "Sol Ring", "Hullbreaker Horror", "1:Cast Sol Ring", "Return target nonland;Hullbreaker", "1" },
            { "Ni'Var Science Academy", "", "1:Play Ni'Var Science Academy", "Surveil 1", "1" },
            { "Sol Ring;Mind Stone", "The Vision", "1:Cast Sol Ring;1:Cast Mind Stone", "Solar Beam;Density Control", "2" },
            { "Opt", "Vision, Synthezoid Avenger", "2:Cast Opt", "+1/+1 counter", "0/1" },
            { "", "Disciple of the Ring", "1:Disciple of the Ring", "gets +1/+1;Opt", "1" },
            { "Test of Priorities;You See a Guard Approach", "", "1:Cast Test of Priorities;1:Cast You See a Guard Approach", "Power to Engines;Hide;Caretaker", "2" },
            // no modes: no dilemma
            { "Opt", "", "1:Cast Opt", "", "0" },
            { "Sol Ring", "Vision, Synthezoid Avenger", "1:Cast Sol Ring", "", "0" },   // your own turn: his trigger doesn't happen
            { "Cyclonic Rift", "", "1:Cast Cyclonic Rift", "", "0" },
            { "Quantum Misalignment", "Runeclaw Bear", "1:Cast Quantum Misalignment", "Runeclaw Bear", "0" },
            { "Sol Ring", "Hullbreaker Horror", "1:Cast Sol Ring", "None", "0" },   // "choose up to one": none chosen
        };
        for (String[] c : cases) {
            boolean later = c[4].contains("/");
            int end = later ? 2 : 1;
            Seen s = game(end, c[2], c[3], "p0hand=" + c[0], "p0battlefield=" + CARETAKER + ";" + MANA + (c[1].isEmpty() ? "" : ";" + c[1]),
                    "p0graveyard=" + (c[1].startsWith("Disciple") ? "Opt" : ""), "p1hand=", "p1battlefield=Goblin Piker");
            show(c[0] + " + " + c[1] + " (" + c[3] + ")", s);
            int want = Integer.parseInt(later ? c[4].substring(2) : c[4]);
            if (s.did.toString().contains("NOT DONE")) bad.add(c[0] + ": " + s.did);
            else if (s.f(end) != want) bad.add(c[0] + " + " + c[1] + " (" + c[3] + "): " + want + " dilemmas, got " + s.faced);
            if (later && s.f(1) != 0) bad.add(c[0] + ": counted before it happened");
            if (s.x(end + 1) != (want > 0 ? 1 : 0)) bad.add(c[0] + " (" + c[3] + "): the Caretaker's trigger, " + s.fired);
        }
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void turns() throws Exception {
        List<String> bad = new ArrayList<>();
        String guard = "You See a Guard Approach", hide = "Hide;Runeclaw Bear";
        // {what, your hand, more of your battlefield, your graveyard, what you do, your answers, dilemmas on turn 1 and 2, the Caretaker's finds up to turn 1 and 2}
        String[][] cases = {
            { "your turn, then theirs without one", guard, CARETAKER, "", "1:Cast " + guard, hide, "1,0,1,1" },
            { "their turn", guard, CARETAKER, "", "2:Cast " + guard, hide, "0,1,0,1" },
            { "both turns", guard + ";You Come to a River", CARETAKER, "", "1:Cast " + guard + ";2:Cast You Come to a River", hide + ";Find a Crossing;Runeclaw Bear", "1,1,1,2" },
            { "he comes after the dilemma", guard + ";" + CARETAKER, "", "", "1:Cast " + guard + ";1:Cast " + CARETAKER, hide, "1,0,1,1" },
            { "taken back at the target", guard, CARETAKER, "", "1:Cast " + guard, "Hide;Cancel", "0,0,0,0" },
            { "taken back, then cast", guard, CARETAKER, "", "1:Cast " + guard + ";1:Cast " + guard, "Hide;Cancel;" + hide, "1,0,1,1" },
            { "an ability taken back at the target", "", CARETAKER + ";Disciple of the Ring", "Opt", "1:Disciple of the Ring", "Untap target;Cancel", "0,0,0,0" },
            { "Spark Double is a second one", guard + ";Spark Double", CARETAKER, "", "1:Cast Spark Double;1:Cast " + guard, "Yes;The Caretaker;" + hide, "1,0,2,2" },
            { "Sakashima is a second one", guard + ";Sakashima of a Thousand Faces", CARETAKER, "", "1:Cast Sakashima;1:Cast " + guard, "Yes;The Caretaker;" + hide, "1,0,2,2" },
            { "Irenicus's Vile Duplication", guard + ";Irenicus's Vile Duplication", CARETAKER, "", "1:Cast Irenicus;1:Cast " + guard, "The Caretaker;" + hide, "1,0,2,2" },
            { "Roaming Throne, Elemental", guard + ";Roaming Throne", CARETAKER, "", "1:Cast Roaming Throne;1:Cast " + guard, "Elemental;" + hide, "1,0,2,2" },
            { "Strionic Resonator copies his trigger", guard, CARETAKER + ";Strionic Resonator", "", "1:Cast " + guard + ";1:!Strionic Resonator", hide + ";The Caretaker", "1,0,2,2" },
            { "Rings of Brighthearth: the copy has no new modes", "", CARETAKER + ";Disciple of the Ring;Rings of Brighthearth", "Opt", "1:Disciple of the Ring", "gets +1/+1;Opt;Yes", "1,0,1,1" },
        };
        for (String[] c : cases) {
            Seen s = game(2, c[4], c[5], "p0hand=" + c[1], "p0battlefield=Runeclaw Bear;" + MANA + ";" + many("Island", 4) + (c[2].isEmpty() ? "" : ";" + c[2]), "p0graveyard=" + c[3], "p1hand=", "p1battlefield=Island");
            show(c[0], s);
            String got = Math.max(0, s.f(1)) + "," + Math.max(0, s.f(2)) + "," + s.x(1) + "," + s.x(2);
            if (s.did.toString().contains("NOT DONE") || !got.equals(c[6])) bad.add(c[0] + ": " + c[6] + ", got " + got + " " + s.did);
        }
        // Isochron Scepter: the copy is cast, so its modes are chosen (CR 707.12); each time
        Seen sc = game(2, "1:Cast Isochron Scepter;1:Isochron Scepter;2:Isochron Scepter", "Yes;" + guard + ";Yes;" + hide + ";Yes;" + hide,
                "p0hand=Isochron Scepter;" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA, "p1hand=", "p1battlefield=Island");
        show("Isochron Scepter", sc);
        if (sc.f(1) != 1 || sc.x(1) != 1) bad.add("Isochron Scepter: " + sc.faced + " " + sc.fired + " " + sc.did);
        // Knowledge Pool: the modal card from your hand is cast (its modes chosen), exiled; the one you cast instead chooses its own
        Seen kp = game(1, "1:Cast " + guard, hide + ";Yes;You Come to a River;Find a Crossing;Runeclaw Bear",
                "p0hand=" + guard + ";Knowledge Pool", "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA + "", "p1hand=", "p1battlefield=Island");
        show("before Knowledge Pool", kp);
        Seen pool = game(1, "1:Cast Knowledge Pool;1:Cast " + guard, hide + ";Yes;You Come to a River;Find a Crossing;Runeclaw Bear",
                "p0hand=" + guard + ";Knowledge Pool", "p0library=You Come to a River;Forest;Forest;Forest;Forest;Forest", "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA, "p1hand=", "p1battlefield=Island");
        show("Knowledge Pool", pool);
        if (pool.f(1) != 2) bad.add("Knowledge Pool: two dilemmas, got " + pool.faced + " " + pool.did);
        // undo: the count goes back with the cast
        Seen un = game(1, "1:Cast " + guard + ";1:!undo", hide, "p0hand=" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA, "p1hand=", "p1battlefield=Island");
        show("undo " + un.log, un);
        if (un.did.size() != 2 || un.x(1) != 0) bad.add("undo: no trigger, " + un.fired + " " + un.did);
        // an opponent's modes are the opponent's dilemma
        Seen op = game(2, "", "", "p0hand=", "p0battlefield=" + CARETAKER + ";Island", "p1hand=Aether Channeler", "p1battlefield=Island;Island;Island;Island");
        show("theirs: " + op.theirs, op);
        if (op.theirs.getOrDefault(2, 0) != 1 || op.f(2) != 0 || op.x(2) != 0) bad.add("an opponent's dilemma: theirs " + op.theirs + ", yours " + op.faced + ", finds " + op.fired);
        // the AI with the Caretaker: its own dilemma, and it casts what it finds
        Seen ai = game(2, "", "", "p0hand=", "p0battlefield=Island", "p0library=" + many("Forest;" + BEARS, 15), "p1hand=Aether Channeler", "p1library=" + many("Island", 20), "p1battlefield=" + CARETAKER + ";Island;Island;Island;Island");
        show("the AI's Caretaker: " + ai.theirs + ", Bears " + ai.where.get(BEARS), ai);
        if (!String.valueOf(ai.where.get(BEARS)).contains("their Battlefield")) bad.add("the AI's Caretaker: dilemmas " + ai.theirs + ", Bears " + ai.where.get(BEARS));
        check(bad.isEmpty(), String.valueOf(bad));
    }

    private static void free() throws Exception {
        List<String> bad = new ArrayList<>();
        String guard = "You See a Guard Approach";
        // {the nonland card he finds, your answers, where it is afterwards, how often you are asked whether to cast it, more of your battlefield}
        String[][] cases = {
            { BEARS, "Yes", "your Battlefield", "1", "" },
            { BEARS, "No", "their Exile", "1", "" },
            { "Sol Ring", "Yes", "your Battlefield", "1", "" },
            { "Divination", "Yes", "their Graveyard", "1", "" },                 // a sorcery in the end step: the permission is now
            { "Pacifism", "Yes;Goblin Piker", "your Battlefield", "1", "" },
            { "Lightning Bolt", "Yes;Opponent", "their Graveyard", "1", "" },
            { "Fireball", "Yes;Goblin Piker", "their Graveyard", "1", "" },      // X is 0
            { "Walking Ballista", "Yes", "their Graveyard", "1", "" },           // X is 0: it dies
            { "Cryptic Command", "Yes;Tap all;Draw a card", "their Graveyard", "1", "" },
            { "Fire // Ice", "Yes;Ice;Goblin Piker", "their Graveyard", "1", "" },
            { "Delver of Secrets", "Yes", "your Battlefield", "1", "" },
            { "Shatterskull Smashing", "Yes", "their Graveyard", "1", "" },      // a land on its back: only the spell
            { "Valki, God of Lies", "Yes;Tibalt", "?", "1", "" },                // either face (CR 712.11b)
            { "Bonecrusher Giant", "Yes;Stomp;Opponent", "their Exile", "1", "" },
            { "Jace Beleren", "Yes", "your Battlefield", "1", "" },
            { "Living End", "Yes", "their Graveyard", "1", "" },                 // no mana cost: free is fine
            { "Altar's Reap", "Yes;Runeclaw Bear", "their Graveyard", "1", "" }, // the additional cost is still paid
            { "Rite of Replication", "Yes;Kicker;Runeclaw Bear", "their Graveyard", "1", "" },
            { "Emrakul, the Aeons Torn", "Yes", "your Battlefield", "1", "" },
            { "Counterspell", "Yes", "their Exile", "1", "" },                   // nothing to counter: can't be cast, and that is said
            { "Evermind", "Yes", "their Graveyard", "1", "" },                   // no mana cost either
        };
        for (String[] c : cases) {
            Seen s = game(1, "1:Cast " + guard, "Hide;Runeclaw Bear;" + c[1], "p0hand=" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA + (c[4].isEmpty() ? "" : ";" + c[4]),
                    "p1hand=", "p1battlefield=Goblin Piker", "p1library=Mountain;Mountain;" + c[0] + ";" + many("Island", 10));
            show(c[0] + " (" + c[1] + ")", s);
            String at = s.where.entrySet().stream().filter(e -> c[0].startsWith(e.getKey()) || e.getKey().startsWith(c[0]) || (c[0].startsWith("Valki") && e.getKey().contains("Tibalt"))).map(e -> e.getKey() + ": " + e.getValue()).toList().toString();
            long asked = s.asked.stream().filter(q -> q.contains("Do you want to play ")).count();
            if (c[3].equals("0") || asked == 0) System.out.println("       told: " + s.log);
            System.out.println("       -> " + at + ", Mountains " + s.where.get("Mountain") + ", asked " + asked + ", dilemmas " + s.f(1));
            if (!c[2].equals("?") && !at.contains(c[2])) bad.add(c[0] + ": " + c[2] + ", got " + at);
            if (c[0].equals("Counterspell") && s.log.stream().noneMatch(l -> l.contains("can't be cast right now"))) bad.add("Counterspell: not a word about why nothing happened");
            if (!c[3].equals("?") && asked != Integer.parseInt(c[3])) bad.add(c[0] + ": asked " + asked + " times");
            if (!"their Exile".equals(s.where.get("Mountain"))) bad.add(c[0] + ": the lands on the way are exiled, got " + s.where.get("Mountain"));
        }
        // Drannith Magistrate: not from exile. There is a target, so the reason must not be a missing one
        Seen no = game(1, "1:Cast " + guard, "Hide;Runeclaw Bear;Yes", "p0hand=" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA, "p1hand=", "p1library=Mountain;Lightning Bolt;" + many("Island", 10), "p1battlefield=Drannith Magistrate");
        show("Drannith Magistrate", no);
        if (!"their Exile".equals(no.where.get("Lightning Bolt")) || no.log.stream().anyMatch(l -> l.contains("nothing it can target"))) bad.add("Drannith Magistrate: " + no.where.get("Lightning Bolt") + " " + no.log);
        // an empty library, a library of lands, and the choice between opponents
        Seen none = game(1, "1:Cast " + guard, "Hide;Runeclaw Bear", "p0hand=" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA, "p1hand=", "p1library=Mountain;Mountain", "p1battlefield=Island");
        show("only lands: " + none.where.get("Mountain"), none);
        if (!"their Exile".equals(none.where.get("Mountain"))) bad.add("only lands: all exiled, got " + none.where.get("Mountain"));
        probe = g -> g.getPlayers().stream().filter(p -> p.getName().equals("You")).flatMap(p -> p.getCardsIn(ZoneType.Battlefield).stream()).anyMatch(c -> c.getName().equals("Serra Angel")) ? "the Angel is yours" : "";
        Seen three = game(1, "1:Cast " + guard, "Hide;Runeclaw Bear;Opp2;Yes", 3, "p0hand=" + guard, "p0battlefield=Runeclaw Bear;" + CARETAKER + ";" + MANA,
                "p2library=Mountain;Serra Angel;" + many("Plains", 10));
        probe = null;
        show("three opponents: " + three.end, three);
        if (!"the Angel is yours".equals(three.end) || three.asked.stream().noneMatch(q -> q.startsWith("target") && q.contains("Opp1") && q.contains("Opp3"))) bad.add("three opponents: you choose whose library, '" + three.end + "'");
        check(bad.isEmpty(), String.valueOf(bad));
    }
}
