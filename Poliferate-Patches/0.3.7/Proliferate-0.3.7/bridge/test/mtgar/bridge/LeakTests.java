// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.common.eventbus.Subscribe;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameType;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventShuffle;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;

/**
 * 0.3.6: can a player who reads the raw messages of their own page work out a card they may not know? Every message of every seat is
 * compared with the true game, at the moment it is sent. Names:
 *   leakNumbersMixed   a deck's card numbers follow neither its list nor the library; the same seed deals the same ones
 *   leakWholeGames     whole games of four people, full of morphs, manifests, foretold cards, tutors, hand reveals and undo
 *   leakSeatAi         the same games while the AI takes two of the seats and gives them back, over and over (SeatAi)
 *   leakFollow         a creature everybody knows goes back to the hand and is cast face down: no message ties the two together
 *   leakPile           a creature is exiled face down in a pile, mixed and manifested: nobody can tell which one it is
 *   leakAnswers        numbers a page sends back ("keep mana open") reach the right card; old and made-up ones are ignored
 *   leakSolo           a game with one person keeps the engine's numbers
 *   leakSpeed          (named) time and size of a view of a big board
 *   leakSharedFate     Shared Fate: only who exiled a card may look at it
 */
final class LeakTests {
    private LeakTests() {}

    static final String[][] TESTS = {
        { "leakNumbersMixed", "always" }, { "leakWholeGames", "always" }, { "leakSeatAi", "always" }, { "leakFollow", "always" }, { "leakPile", "always" }, { "leakTop", "always" }, { "leakFaceDownHand", "always" },
        { "leakAnswers", "always" }, { "leakSolo", "always" }, { "leakSpeed", "named" }, { "leakSharedFate", "always" },
    };

    static void run(String name) throws Exception {
        switch (name) {
            case "leakNumbersMixed" -> numbersMixed();
            case "leakWholeGames" -> wholeGames(false);
            case "leakSeatAi" -> wholeGames(true);
            case "leakFollow" -> follow();
            case "leakPile" -> pile();
            case "leakTop" -> top();
            case "leakFaceDownHand" -> faceDownHand();
            case "leakAnswers" -> answers();
            case "leakSolo" -> solo();
            case "leakSpeed" -> speed();
            case "leakSharedFate" -> sharedFate();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static void check(boolean ok, String what) { LiveTests.check(ok, what); }
    private static String str(JsonObject o, String k) { return ScriptPolicy.str(o, k); }

    // ------------------------------------------------------------------ the truth

    /** What everybody at the table knows, kept beside the game. */
    static final class Truth {
        final List<Wire> seats = new ArrayList<>();
        volatile Game game;
        /** Card names of all decks (basic lands left out: everybody has them). */
        final Set<String> names = new HashSet<>();

        synchronized void begin(Game g) {
            if (g == null || g == game) return;
            if (game != null && g.getMaingame() == null) for (Wire w : seats) w.forget();   // play again (FriendsSoak)
            game = g;
            g.subscribeToEvents(this);
            look();
        }

        /** The last events, for a readable failure. */
        final java.util.ArrayDeque<String> last = new java.util.ArrayDeque<>();
        @Subscribe public void any(forge.game.event.GameEvent e) {
            String t = e.getClass().getSimpleName().replace("GameEvent", "") + " " + e;
            last.addLast(t.length() > 110 ? t.substring(0, 110) : t);
            if (last.size() > 14) last.removeFirst();
        }

        // these come before the seats' own listeners: they ask for exactly this event, a seat for every event
        @Subscribe public void on(GameEventCardChangeZone e) {
            if (e.card() == null) return;
            look();
            ZoneType from = e.from() == null ? null : e.from().zoneType(), to = e.to() == null ? null : e.to().zoneType();
            Card now = game.findById(e.card().getId());
            // who searches or scries knows what went on top of the own library, also when the AI or a stand-in answer chose it (leakSeatAi, seed 22: Vampiric Tutor)
            forge.game.spellability.SpellAbility by = game.getStack().getResolvingAbility();
            if (from == ZoneType.Library && to == ZoneType.Library && now != null && by != null && by.getActivatingPlayer() == now.getOwner())
                for (Wire w : seats) if (w.view() == now.getOwner().getView()) w.knows.add(now.getName());
            // rule 708.9: a face-down permanent that leaves the battlefield is shown to everybody
            if (from == ZoneType.Battlefield && now != null) for (Wire w : seats) if (now.getPaperCard() != null) w.knows.add(now.getPaperCard().getName());
            for (Wire w : seats) {
                PlayerView me = w.view();
                if (me == null) continue;
                boolean mine = e.card().getOwner() == me, down = from == ZoneType.Exile && (now == null || now.isFaceDown() || w.dark.contains(e.card().getId()));
                if (closed(from, mine) || closed(to, mine) || down) w.lost.merge(e.card().getId(), 1, Integer::sum);
                w.dark.remove(e.card().getId());
                w.lastMove.put(e.card().getId(), to == null || to == from ? -1 : to.ordinal());
                w.story.computeIfAbsent(e.card().getId(), k -> new ArrayList<>()).add(from + ">" + to + "@" + w.messages);
            }
        }
        /** Shuffles while a spell or ability resolves. */
        int shuffles = 0;
        @Subscribe public void on(GameEventShuffle e) {
            if (game.getStack().getResolvingAbility() != null) shuffles++;
            for (Player p : game.getPlayers()) if (p.getView() == e.player())
                for (Card c : p.getCardsIn(ZoneType.Library)) for (Wire w : seats) w.lost.merge(c.getId(), 1, Integer::sum);
        }

        private static boolean closed(ZoneType z, boolean mine) {
            return z == ZoneType.Library || z == ZoneType.Hand && !mine || z == ZoneType.Sideboard;
        }

        /** Every card a seat may identify right now is known to it from now on. */
        void look() {
            for (Card c : game.getCardsInGame()) for (Wire w : seats) {
                PlayerView me = w.view();
                if (me == null || dark(c, me)) { if (me != null && c.isInZone(ZoneType.Exile)) w.dark.add(c.getId()); continue; }
                w.dark.remove(c.getId());   // (exiled face down, and now this seat may look at it: not out of sight when it is played from there)
                if (!w.knows.contains(c.getName())) w.knows.add(c.getName());
                if (c.getPaperCard() != null) w.knows.add(c.getPaperCard().getName());
                if (c.getAlternateState() != null) w.knows.add(c.getAlternateState().getName());
            }
        }
    }

    static boolean dark(Card c, PlayerView viewer) {
        CardView v = CardView.get(c);
        return forge.game.SecretExile.hides(c, viewer) || !v.canBeShownTo(viewer) || v.isFaceDown() && !v.canFaceDownBeShownTo(viewer);
    }

    // ------------------------------------------------------------------ one seat

    /** Keys whose number is a card's. */
    private static final Set<String> CARD_KEYS = Set.of("targetCards", "attackingId", "band", "attachedTo", "card", "attacker", "blockers", "defenderId",
            "source", "targetId", "legal", "holdUp");
    /** What a card nobody told you may still say. */
    private static final Set<String> SECRET = Set.of("set", "collectorNumber", "art", "text", "manaCost", "cmc", "pt", "otherFace", "imageKey", "commander",
            "colorIdentity", "tokenSet", "tokenNumber", "lockedDoors", "cantCast");
    private static final Pattern HASH = Pattern.compile("#(\\d+)"), PAREN = Pattern.compile("([\\p{L}'] )\\((\\d{1,7})\\)");

    /** A seat's connection: looks through every message on the game's thread, before it goes out. */
    static final class Wire implements Channel {
        final String name;
        final Truth truth;
        final Channel inner;
        final Set<String> knows = java.util.concurrent.ConcurrentHashMap.newKeySet();
        final Set<Integer> dark = new HashSet<>();
        /** card -> how often this seat lost sight of it */
        final Map<Integer, Integer> lost = new HashMap<>();
        /** Numbers shown for a card this seat couldn't tell. */
        final Set<Integer> hiddenAs = new HashSet<>();
        /** card -> the zone its last move went to, -1 when it began there */
        final Map<Integer, Integer> lastMove = new HashMap<>();
        /** card -> its moves, for a readable failure */
        final Map<Integer, List<String>> story = new HashMap<>();
        /** number shown -> {card, how often it had been lost then} */
        final Map<Integer, int[]> shown = new HashMap<>();
        /** number shown -> where that was, for a readable failure */
        final Map<Integer, String> shownAt = new HashMap<>();
        /** kind of leak -> how often, and the first one */
        final Map<String, Integer> leaks = new TreeMap<>();
        final Map<String, String> first = new LinkedHashMap<>();
        final List<String> texts = new ArrayList<>();
        java.util.function.Consumer<JsonObject> look = m -> { };
        boolean keep = false;
        int messages = 0, hiddenCards = 0, handLists = 0, handInOrder = 0;
        long bytes = 0;
        private PlayerView view;

        Wire(String name, Truth truth, ScriptPolicy policy) { this.name = name; this.truth = truth; inner = LiveTests.connect(policy); truth.seats.add(this); }

        /** FriendsSoak: only looks; the messages go out by themselves. */
        Wire(String name, Truth truth) { this.name = name; this.truth = truth; inner = null; truth.seats.add(this); }

        /** Another game at the same table: the cards of the last one are nobody's any more. */
        void forget() { view = null; dark.clear(); lost.clear(); hiddenAs.clear(); lastMove.clear(); story.clear(); shown.clear(); shownAt.clear(); }

        PlayerView view() {
            if (view == null && truth.game != null) for (Player p : truth.game.getRegisteredPlayers()) if (p.getName().equals(name)) view = p.getView();
            return view;
        }

        @Override public void send(JsonObject m) {
            if (m.has("state")) truth.begin(ViewJson.lastViewedGame());
            read(m);
            look.accept(m);
            inner.send(m);
        }
        /** Everything this message says, against what this seat may know right now. */
        void read(JsonObject m) {
            String text = m.toString();
            messages++;
            if (ai) aiMessages++;
            bytes += text.length();
            if (keep) texts.add(text);
            if (truth.game != null && !truth.game.isGameOver() && !"gameOver".equals(str(m, "type"))) {   // at the end everything is turned up
                truth.look();
                walk(m, "", text);
                names(text);
            }
        }
        @Override public JsonObject receive() {
            JsonObject r = inner.receive();
            if (swaps < 0 || r == null || !ai && ++asked % 9 != 0) return r;
            if (!ai) { ai = true; since = messages; swaps++; }   // in the middle of a question: it gets the stand-in answer
            return Channel.standIn(r.has("seq") ? r.get("seq").getAsInt() : -1);
        }
        /** The AI takes this seat at every ninth question and gives it back 25 messages later (swaps -1 = never). */
        int swaps = -1, asked = 0, since = 0, aiMessages = 0;
        boolean ai = false;
        @Override public boolean aiPlays() { if (ai && messages > since + 25) ai = false; return ai; }
        @Override public void onSettings(java.util.function.Consumer<JsonObject> sink) { inner.onSettings(sink); }

        private void leak(String kind, String what) {
            leaks.merge(kind, 1, Integer::sum);
            first.putIfAbsent(kind, what.length() > 2600 ? what.substring(0, 2600) : what);
        }

        /** Where the cards of that name are, and who may tell them. */
        private String where(String n) {
            StringBuilder b = new StringBuilder("\n      now:");
            for (Card c : truth.game.getCardsInGame()) if (c.getName().equals(n) || c.getState(forge.card.CardStateName.Original).getName().equals(n)) {
                b.append(' ').append(c).append(" of ").append(c.getOwner()).append(" in ").append(c.getZone()).append(c.isFaceDown() ? " face down" : "").append(", by ").append(c.getExiledBy()).append(", may play:");
                for (Player p : truth.game.getPlayers()) if (!c.mayPlay(p).isEmpty()) b.append(' ').append(p);
                b.append(", may look:");
                for (Player p : truth.game.getPlayers()) if (!dark(c, p.getView())) b.append(' ').append(p);
                b.append(';');
            }
            return b.toString();
        }

        private void names(String text) {
            for (String n : truth.names) if (!knows.contains(n) && text.contains(n)) {
                if (text.contains(" names " + n + " (") || text.contains(" triggered " + n) || text.contains(" clashed and put " + n + " to the ")) { knows.add(n); continue; }   // somebody named that card (Liar's Pendulum), or showed it (miracle, clash)
                int at = text.indexOf(n);
                leak("name of an unknown card", n + ": ..." + text.substring(Math.max(0, at - 150), Math.min(text.length(), at + 420)) + where(n) + "\n      after " + truth.last + "\n      in " + text.substring(0, Math.min(text.length(), 300)));
            }
        }

        private void number(JsonPrimitive p, String where) {
            int real = p.getAsInt(), says = Integer.parseInt(p.getAsString());
            if (real < 0) return;
            if (says == real) { leak("the engine's own number", where + " = " + says); }
            follow(says, real, where);
        }

        /** The same number again: the same card, and never lost sight of in between. */
        private void follow(int says, int real, String where) {
            int now = lost.getOrDefault(real, 0);
            Card is = truth.game.findById(real);
            int zone = is == null || is.getZone() == null ? -1 : is.getZone().getZoneType().ordinal();
            int[] before = shown.putIfAbsent(says, new int[] { real, now, zone });
            if (before == null && is != null) shownAt.put(says, "in " + where + " at message " + messages + ", lost " + now + ", " + is.getZone() + (is.isFaceDown() ? ", face down" : ", face up") + (dark(is, view) ? ", they can't tell it" : ", they may tell it"));
            if (before == null) return;
            if (before[0] != real) leak("one number for two cards", where + " = " + says);
            else if (before[1] != now) {
                // the board was sent between the move and its event: then the number was already the new one
                if (before[1] == now - 1 && lastMove.getOrDefault(real, -1) == before[2]) { before[1] = now; return; }
                // outside the board a message may still name the card as it was (it dealt damage, then was exiled); the new number is on the board
                if (!where.startsWith(".state")) return;
                Card c = truth.game.findById(real);
                leak("a card followed out of sight", where + " = " + says + (c == null ? "" : dark(c, view) ? " (they can't tell it)" : " (they may tell it)") + ", first shown " + shownAt.get(says) + ", " + c + " in " + (c == null ? null : c.getZone()) + " lost " + before[1] + " -> " + now + ", moves " + story.get(real) + ", message " + messages);
                before[1] = now;   // told once
            }
        }

        private void walk(JsonElement e, String path, String text) {
            if (e.isJsonArray()) { for (JsonElement x : e.getAsJsonArray()) walk(x, path, text); return; }
            String key = path.substring(path.lastIndexOf('.') + 1);
            if (e.isJsonPrimitive()) {
                JsonPrimitive p = e.getAsJsonPrimitive();
                if (p.isNumber() && CARD_KEYS.contains(key)) number(p, path);
                if (p.isString()) said(p.getAsString(), path);
                return;
            }
            if (!e.isJsonObject()) return;
            JsonObject o = e.getAsJsonObject();
            if (o.has("id") && o.has("name") && o.get("id").isJsonPrimitive() && o.getAsJsonPrimitive("id").isNumber()) {
                number(o.getAsJsonPrimitive("id"), path + ".id");
                card(o, path);
            }
            if (path.endsWith("players") && o.has("hand") && !name.equals(str(o, "name"))) hand(o);
            for (var x : o.entrySet()) walk(x.getValue(), path + "." + x.getKey(), text);
        }

        /** A card this seat can't identify now, shown as such, says nothing more. */
        private void card(JsonObject o, String path) {
            boolean closed = "(hidden)".equals(str(o, "name")) || o.has("faceDown");
            Card c = truth.game.findById(o.get("id").getAsInt());
            boolean unknown = c != null && dark(c, view());
            int says = Integer.parseInt(o.get("id").getAsString());
            if (!closed) {
                if (unknown && hiddenAs.contains(says) && !path.startsWith(".state")) leak("a hidden card's number with a name", path + " " + says + " " + str(o, "name"));
                return;
            }
            hiddenCards++;
            if (!unknown) return;
            hiddenAs.add(says);
            for (String k : SECRET) if (o.has(k) && !(k.startsWith("comm") || k.equals("colorIdentity")) || o.has(k) && !CommanderTrack.shows(c, view())) leak("a hidden card says \"" + k + "\"", path + " " + o);
        }

        private void hand(JsonObject p) {
            List<Integer> at = new ArrayList<>(), real = new ArrayList<>();
            for (JsonElement c : p.getAsJsonArray("hand")) at.add(c.getAsJsonObject().get("id").getAsInt());
            for (Player q : truth.game.getPlayers()) if (q.getName().equals(str(p, "name"))) for (Card c : q.getCardsIn(ZoneType.Hand)) real.add(c.getId());
            if (at.size() < 4 || at.size() != real.size() || !new HashSet<>(at).equals(new HashSet<>(real))) return;
            handLists++;
            if (at.equals(real)) handInOrder++;
        }

        /** Numbers inside a text. */
        private void said(String s, String path) {
            if (s.indexOf('(') < 0 && s.indexOf('#') < 0) return;
            Matcher m = HASH.matcher(s);
            while (m.find()) if (raw(m.group(1), s, m.start())) leak("the engine's own number in a text", path + ": " + s);
            m = PAREN.matcher(s);
            while (m.find()) if (raw(m.group(2), s, m.start())) leak("the engine's own number in a text", path + ": " + s);
        }

        private boolean raw(String digits, String s, int at) {
            if (digits.length() > 7) return false;
            Card c = truth.game.findById(Integer.parseInt(digits));
            // "Bears (Bob, #12)", "Bears (12)": a real number, if there is such a card and it stands in its place
            return c != null && (s.charAt(at) == '#' || !c.getName().isEmpty() && s.substring(0, at + 1).endsWith(c.getName()));
        }

        String report() {
            StringBuilder b = new StringBuilder();
            for (var x : leaks.entrySet()) b.append("\n    ").append(name).append(": ").append(x.getValue()).append(" x ").append(x.getKey()).append(", first: ").append(first.get(x.getKey()));
            return b.toString();
        }
    }

    // ------------------------------------------------------------------ whole games

    private static final String[][] SPELLS = {
        { "Thoughtseize", "Duress", "Telepathy", "Gitaxian Probe", "Demonic Tutor", "Behold the Multiverse", "Saw It Coming", "Silumgar Assassin", "Peek",
          "Unsummon", "Boomerang", "Jeskai Infiltrator", "Cloudform", "Write into Being", "Reality Shift", "Mystic of the Hidden Way", "Silent Arbiter",
          "Echoing Truth", "Mastery of the Unseen", "Necropotence" },
        { "Soul Summons", "Lightform", "Ainok Tracker", "Abzan Guide", "Sagu Archer", "Whisperwood Elemental", "Wildcall", "Formless Nurturing", "Hooded Hydra",
          "Woolly Loxodon", "Snowhorn Rider", "Den Protector", "Ixidron", "Glasses of Urza", "Time Ebb", "Windfall", "Sylvan Tutor", "Eladamri's Call",
          "Secret Plans", "Trail of Mystery" },
        { "Rageform", "Fathom Seer", "Willbender", "Exalted Angel", "Battering Craghorn", "Zombie Cutthroat", "Grinning Demon", "Skinthinner", "Hystrodon",
          "Vampiric Tutor", "Bribery", "Praetor's Grasp", "Gonti, Lord of Luxury", "Wheel of Fortune", "Evacuation", "Venser, Shaper Savant", "Time Reversal",
          "Coax from the Blind Eternities", "Primordial Mist", "Scroll of Fate" },
        { "Brainstorm", "Ponder", "Future Sight", "Courser of Kruphix", "Oracle of Mul Daya", "Coiling Oracle", "Mental Note", "Winds of Change", "Memory Lapse",
          "Void Snare", "Augury Raven", "Doomskar Oracle", "Depart the Realm", "Poison the Cup", "Crush the Weak", "Field Marshal", "Liar's Pendulum",
          "Lay of the Land", "Mulldrifter", "Cloudshift" },
    };

    static Deck deck(int i, Set<String> names) {
        StringBuilder b = new StringBuilder();
        for (String s : SPELLS[i]) b.append("2 ").append(s).append('\n');
        b.append("8 Mana Confluence\n6 City of Brass\n2 Forest\n2 Island\n1 Swamp\n1 Plains\n");
        DeckImport.Result r = DeckImport.parse("leak " + i, b.toString(), false);
        Deck d = r.deck() != null ? r.deck() : r.parsed();
        check(d != null && d.getMain().countAll() == 60, "leak deck " + i + " was read: " + r.problems());
        if (names != null) names.addAll(List.of(SPELLS[i]));
        return d;
    }

    /** Plays a lot of cards, takes things back, and otherwise anything the engine offers. */
    static final class Wild extends RandomPolicy {
        private final Random r;
        Wild(long seed) { super(seed); r = new Random(seed + 1); }

        @Override protected JsonObject decide(JsonObject d) {
            if ("priority".equals(str(d, "kind"))) {
                if (d.has("undo") && d.get("undo").isJsonObject() && d.getAsJsonObject("undo").has("can") && d.getAsJsonObject("undo").get("can").getAsBoolean() && r.nextInt(6) == 0) {
                    JsonObject u = new JsonObject();
                    u.addProperty("seq", d.get("seq").getAsInt());
                    u.addProperty("undo", true);
                    return u;
                }
                List<Integer> good = new ArrayList<>();
                int land = -1;
                for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject();
                    String l = str(o, "label");
                    if (l == null || o.has("affordable") && !o.get("affordable").getAsBoolean()) continue;
                    if (l.startsWith("Play ")) land = o.get("id").getAsInt();
                    if (l.startsWith("Cast ") || l.startsWith("Activate ") || l.contains("face up")) good.add(o.get("id").getAsInt());
                }
                if (land >= 0) return choose(d, List.of(land));
                if (!good.isEmpty() && r.nextInt(3) > 0) return choose(d, List.of(good.get(r.nextInt(good.size()))));
            }
            return super.decide(d);
        }
    }

    private static final String[] WHO = { "Ann", "Ben", "Cora", "Dan" };

    static Truth play(long seed, int turns, int seconds) throws Exception { return play(seed, turns, seconds, false); }

    static Truth play(long seed, int turns, int seconds, boolean ai) throws Exception {
        Truth t = new Truth();
        List<LiveGame.Seat> seats = new ArrayList<>();
        for (int i = 0; i < 4; i++) seats.add(new LiveGame.Seat(WHO[i], "leak" + i, new Wire(WHO[i], t, new Wild(seed * 10 + i)), deck(i, t.names)));
        if (ai) t.seats.get(1).swaps = t.seats.get(2).swaps = 0;
        LiveGame.play(LiveTests.decksDir(), seats, seed, null, GameType.Constructed, turns, seconds);
        return t;
    }

    private static void wholeGames(boolean ai) throws Exception {
        StringBuilder bad = new StringBuilder();
        int swaps = 0, aiMessages = 0, messages = 0, hidden = 0, lists = 0, ordered = 0, turns = 0;
        List<Long> seeds = new ArrayList<>();
        // -DleakSeeds=100,101,...: other games than the usual four (the stand-ins are random, so no two runs are quite the same)
        for (String s : System.getProperty("leakSeeds", "11,22,33,44").split(",")) seeds.add(Long.parseLong(s.trim()));
        for (long seed : seeds) {
            Truth t = play(seed, 28, 150, ai);
            for (Wire w : t.seats) if (w.swaps > 0) { swaps += w.swaps; aiMessages += w.aiMessages; }
            turns += t.game.getPhaseHandler().getTurn();
            for (Wire w : t.seats) {
                messages += w.messages; hidden += w.hiddenCards; lists += w.handLists; ordered += w.handInOrder;
                if (!w.leaks.isEmpty()) bad.append("\n  seed ").append(seed).append(w.report());
            }
        }
        System.out.println("  " + seeds.size() + " games, " + turns + " turns, " + messages + " messages, " + hidden + " hidden cards in them, somebody else's hand listed " + lists + " times (" + ordered + " in its order)");
        if (ai) System.out.println("  the AI took a seat " + swaps + " times, " + aiMessages + " messages went to those seats meanwhile");
        if (ai) check(swaps > 20 && aiMessages > 300, "BOARD NOT REACHED: the AI played the seats");
        check(hidden > 500 && turns > 60, "BOARD NOT REACHED: the games had hidden cards to give away (" + hidden + " in " + turns + " turns)");
        check(bad.isEmpty(), "nothing a player may not know was sent to them:" + bad);
        check(lists < 20 || ordered < lists / 2, "a revealed hand is not listed in the order it was drawn (" + ordered + " of " + lists + ")");
    }

    // ------------------------------------------------------------------ the numbers themselves

    /** name -> numbers, per player, of all cards at the first question. */
    private static List<String> dealt(long seed) throws Exception {
        List<String> out = new ArrayList<>();
        Truth t = new Truth();
        Wire a = new Wire("Ann", t, new ScriptPolicy(new ArrayList<>()));
        a.look = m -> {
            if (!out.isEmpty() || t.game == null) return;
            List<Card> all = new ArrayList<>();
            for (Player p : t.game.getPlayers()) for (Card c : p.getAllCards()) if (c.getPaperCard() != null) all.add(c);
            all.sort(java.util.Comparator.comparingInt(Card::getId));
            for (Card c : all) out.add(c.getOwner().getName() + "|" + c.getId() + "|" + c.getPaperCard().getName());
        };
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "leak0", a, deck(0, null)), new LiveGame.Seat("Zed", "leak1", null, deck(1, null))), seed, null, GameType.Constructed, 1, 60);
        return out;
    }

    private static void numbersMixed() throws Exception {
        List<String> one = dealt(5), again = dealt(5), two = dealt(6);
        check(one.size() >= 100, "BOARD NOT REACHED: the cards of both decks were read (" + one.size() + ")");
        check(one.equals(again), "the same seed deals the same numbers");
        check(!one.equals(two), "another seed deals others");
        int up = 0, pairs = 0;
        for (int i = 1; i < one.size(); i++) {
            String[] x = one.get(i - 1).split("\\|"), y = one.get(i).split("\\|");
            if (!x[0].equals(y[0]) || x[2].equals(y[2])) continue;
            pairs++;
            if (x[2].compareTo(y[2]) < 0) up++;
        }
        System.out.println("  " + up + " of " + pairs + " neighbours are in alphabetical order");
        check(up < pairs * 0.7, "the numbers don't follow the deck list (" + up + " of " + pairs + " neighbours in alphabetical order)");
    }

    /** The numbers a seat's states showed for the cards that fit, in the order they first came. */
    private static Set<Integer> numbers(List<JsonObject> states, String who, String zone, java.util.function.Predicate<JsonObject> fits) {
        Set<Integer> out = new LinkedHashSet<>();
        for (JsonObject s : states) for (JsonElement p : s.getAsJsonArray("players")) if (who.equals(str(p.getAsJsonObject(), "name")) && p.getAsJsonObject().has(zone))
            for (JsonElement c : p.getAsJsonObject().getAsJsonArray(zone)) if (fits.test(c.getAsJsonObject())) out.add(Integer.parseInt(c.getAsJsonObject().get("id").getAsString()));
        return out;
    }

    private static List<JsonObject> states(Wire w) {
        List<JsonObject> out = new ArrayList<>();
        for (String s : w.texts) { JsonObject m = com.google.gson.JsonParser.parseString(s).getAsJsonObject(); if (m.has("state")) out.add(m.getAsJsonObject("state")); }
        return out;
    }

    private static final String ISLANDS = "Island;Island;Island;Island;Island;Island;Island;Island;Island;Island";

    private static void clean(Truth t) {
        StringBuilder bad = new StringBuilder();
        for (Wire w : t.seats) bad.append(w.report());
        check(bad.isEmpty(), "nothing a player may not know was sent to them:" + bad);
    }

    private static void follow() throws Exception {
        Truth t = new Truth();
        t.names.addAll(List.of("Fathom Seer", "Willbender"));
        ScriptPolicy a = LiveTests.policy("{'kind':'priority','if':{'stack':'empty','phase':'MAIN1'},'pick':'Cast Unsummon'}", "{'kind':'target','pick':'Fathom Seer'}",
                "{'kind':'priority','if':{'stack':'empty'},'pick':'Morph (face down'}");
        Wire ann = new Wire("Ann", t, a), ben = new Wire("Ben", t, new ScriptPolicy(new ArrayList<>()));
        ann.keep = ben.keep = true;
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "mono-green.dck", ann), new LiveGame.Seat("Ben", "mono-red.dck", ben)), 42, List.of(
                "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p0hand=Unsummon;Willbender;Willbender", "p0battlefield=Fathom Seer;Island;Island;Island;Island;Island;Island",
                "p0library=" + ISLANDS, "p1life=20", "p1library=" + ISLANDS), GameType.Constructed, 2);
        List<JsonObject> bens = states(ben), anns = states(ann);
        Set<Integer> open = numbers(bens, "Ann", "battlefield", c -> "Fathom Seer".equals(str(c, "name"))), down = numbers(bens, "Ann", "battlefield", c -> c.has("faceDown"));
        System.out.println("  Ben saw Fathom Seer as " + open + ", then a face-down creature as " + down);
        check(!open.isEmpty() && !down.isEmpty(), "BOARD NOT REACHED: Ben saw Fathom Seer, and then a face-down creature");
        check(open.stream().noneMatch(down::contains), "the face-down creature doesn't have a number Ben knows");
        check(down.size() == 1, "it keeps its number while it lies there (" + down + ")");
        check(numbers(anns, "Ann", "battlefield", c -> c.has("faceDown") && ("Fathom Seer".equals(str(c, "name")) || "Willbender".equals(str(c, "name")))).size() == 1, "Ann sees what she cast");
        clean(t);
    }

    /** Portent on Ben's library: Ann knows what is on top now, Ben doesn't: his view and his messages don't say it. */
    private static void top() throws Exception {
        Truth t = new Truth();
        t.names.addAll(List.of("Air Elemental", "Hill Giant", "Serra Angel"));
        for (String spell : List.of("Portent", "Vampiric Tutor", "Scheming Symmetry")) {
            Wire ann = new Wire("Ann", t, LiveTests.policy("{'kind':'priority','if':{'stack':'empty','phase':'MAIN1'},'pick':'Cast " + spell + "'}", "{'kind':'target','pick':'" + (spell.equals("Portent") ? "Ben" : "Ann") + "'}",
                    spell.equals("Portent") ? "{'kind':'confirm','pick':'No'}" : "{'kind':'target','pick':'Ben'}")), ben = new Wire("Ben", t, new ScriptPolicy(new ArrayList<>()));
            ann.keep = ben.keep = true;
            String lib = "Air Elemental;Hill Giant;Serra Angel";
            LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "mono-green.dck", ann), new LiveGame.Seat("Ben", "mono-red.dck", ben)), 42, List.of(
                    "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p0hand=" + spell, "p0battlefield=Island;Swamp", "p0library=" + lib + ";" + ISLANDS, "p1life=20", "p1library=" + lib + ";" + ISLANDS), GameType.Constructed, 1);
            check(ann.texts.stream().anyMatch(s -> s.contains("Resolved: " + spell)), "BOARD NOT REACHED: " + spell + " resolved");
            if (spell.equals("Portent")) check(t.shuffles == 0, "BOARD NOT REACHED: Ann leaves Ben's library as she put it back");
            boolean both = spell.equals("Scheming Symmetry");   // each of the two searches: each knows their own
            check(both == ben.texts.stream().anyMatch(s -> s.contains("nextDraw") || s.contains("on top of your library")), spell + (both ? ": Ben knows the card he searched for" : ": Ben isn't told what is on top"));
            if (!spell.equals("Portent")) check(ann.texts.stream().anyMatch(s -> s.contains("nextDraw")), "Ann knows the card she searched for");
            if (!spell.equals("Portent")) check(t.shuffles == (both ? 2 : 1), "a search shuffles: " + t.shuffles);
            if (!both) clean(t);
            t = new Truth();
            t.names.addAll(List.of("Air Elemental", "Hill Giant", "Serra Angel"));
        }
    }

    /** A creature that was face down comes back to its player's hand: for a moment it is still face down there, and says nothing about itself. */
    private static void faceDownHand() throws Exception {
        String[] seen = { null };
        AiChoiceTests.ask = g -> {
            Player you = g.getPlayers().get(0);
            Card c = you.getCardsIn(ZoneType.Hand).get(0);
            String before = hand(g, you);
            c.setState(forge.card.CardStateName.FaceDown, true);
            c.setFaceDown(true);
            try { seen[0] = before + " / " + hand(g, you); } finally { c.setFaceDown(false); c.setState(forge.card.CardStateName.Original, true); }
        };
        try { AiChoiceTests.board(2, 2, null, "p0hand=Colossal Dreadmaw", "p0battlefield=Forest"); } finally { AiChoiceTests.ask = null; }
        System.out.println("  " + seen[0]);
        String[] x = String.valueOf(seen[0]).split(" / ");
        check(x.length == 2 && x[0].contains("cantCast") && x[1].contains("faceDown"), "BOARD NOT REACHED: a card with a reason, then face down: " + seen[0]);
        check(!x[1].contains("cantCast"), "face down it says nothing: " + x[1]);
    }

    private static String hand(Game g, Player p) {
        for (JsonElement e : ViewJson.view(g, p).getAsJsonArray("players")) if (p.getName().equals(str(e.getAsJsonObject(), "name"))) return e.getAsJsonObject().get("hand").toString();
        return "";
    }

    private static void pile() throws Exception {
        // Jeskai Infiltrator: "When it deals combat damage to a player, exile it and the top card of your library in a face-down pile, shuffle that pile, then manifest those cards."
        Truth t = new Truth();
        t.names.addAll(List.of("Jeskai Infiltrator", "Air Elemental"));
        ScriptPolicy a = LiveTests.policy("{'kind':'attack','pick':'Jeskai Infiltrator'}");
        Wire ann = new Wire("Ann", t, a), ben = new Wire("Ben", t, new ScriptPolicy(new ArrayList<>()));
        ann.keep = ben.keep = true;
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "mono-green.dck", ann), new LiveGame.Seat("Ben", "mono-red.dck", ben)), 42, List.of(
                "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p0battlefield=Jeskai Infiltrator;Island",
                "p0library=" + ISLANDS.replace("Island", "Air Elemental"), "p1life=20", "p1library=" + ISLANDS), GameType.Constructed, 2);
        List<JsonObject> bens = states(ben);
        Set<Integer> open = numbers(bens, "Ann", "battlefield", c -> "Jeskai Infiltrator".equals(str(c, "name"))), down = numbers(bens, "Ann", "battlefield", c -> c.has("faceDown"));
        System.out.println("  Ben saw Jeskai Infiltrator as " + open + ", then two face-down creatures as " + down);
        check(!open.isEmpty() && down.size() == 2, "BOARD NOT REACHED: Ben saw Jeskai Infiltrator, and then two face-down creatures: " + open + down);
        check(open.stream().noneMatch(down::contains), "neither has the number Jeskai Infiltrator had");
        clean(t);
    }

    /** FriendsSoak, seed 42001: only who exiled a card with Shared Fate may look at it. The first card's player could look at all of them. */
    private static void sharedFate() throws Exception {
        Truth t = new Truth();
        t.names.addAll(List.of("Air Elemental", "Hill Giant", "Grizzly Bears"));
        String[] who = { "Ann", "Ben", "Cora" }, decks = { "mono-green.dck", "mono-red.dck", "mono-green.dck" };
        List<LiveGame.Seat> seats = new ArrayList<>();
        Set<String> right = new TreeSet<>(), wrong = new TreeSet<>();
        for (int i = 0; i < 3; i++) {
            Wire w = new Wire(who[i], t, new ScriptPolicy(new ArrayList<>()));
            w.look = m -> {
                if (!"priority".equals(str(m, "kind"))) return;
                for (Card c : t.game.getCardsIn(ZoneType.Exile)) if (c.isFaceDown() && c.getExiledBy() != null) for (Player p : t.game.getPlayers()) {
                    boolean may = !dark(c, p.getView()), his = c.getExiledBy() == p;
                    (may == his ? right : wrong).add(p + (may ? " may look at " : " may not look at ") + c.getId() + " of " + c.getOwner() + ", exiled by " + c.getExiledBy());
                }
            };
            seats.add(new LiveGame.Seat(who[i], decks[i], w));
        }
        LiveGame.play(LiveTests.decksDir(), seats, 42, List.of(
                "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p0battlefield=Shared Fate", "p0library=" + ISLANDS.replace("Island", "Air Elemental"),
                "p1life=20", "p1library=" + ISLANDS.replace("Island", "Hill Giant"), "p2life=20", "p2library=" + ISLANDS.replace("Island", "Grizzly Bears")), GameType.Constructed, 7);
        System.out.println("  " + right.size() + " right, " + wrong.size() + " wrong: " + wrong);
        check(right.stream().filter(s -> s.contains(" may look at ")).map(s -> s.substring(0, 3)).distinct().count() == 3, "BOARD NOT REACHED: all three exiled a card: " + right);
        check(wrong.isEmpty(), "who exiled it may look, nobody else: " + wrong);
        clean(t);
    }

    private static void answers() throws Exception {
        Truth t = new Truth();
        List<String> found = new ArrayList<>();
        Wire[] w = new Wire[2];
        ScriptPolicy a = new ScriptPolicy(new ArrayList<>()) {
            @Override protected JsonObject decide(JsonObject d) {
                JsonObject r = super.decide(d);
                JsonObject wire = com.google.gson.JsonParser.parseString(d.toString()).getAsJsonObject();   // what a page reads
                for (JsonElement p : wire.getAsJsonObject("state").getAsJsonArray("players")) if (p.getAsJsonObject().has("hand")) for (JsonElement c : p.getAsJsonObject().getAsJsonArray("hand"))
                    if ("Serra Angel".equals(str(c.getAsJsonObject(), "name"))) {
                        JsonArray ids = new JsonArray();
                        ids.add(c.getAsJsonObject().get("id").getAsInt());
                        ids.add(7); ids.add(123456); ids.add("x");
                        JsonObject s = new JsonObject();
                        s.add("holdUp", ids);
                        r.add("smartStops", s);
                    }
                return r;
            }
        };
        w[0] = new Wire("Ann", t, a);
        w[1] = new Wire("Ben", t, new ScriptPolicy(new ArrayList<>()));
        w[0].look = m -> {
            Decider d = Decider.forChannel(w[0]);
            if (d != null && t.game != null && !d.stops.holdUp().isEmpty()) {
                List<String> l = new ArrayList<>();
                for (int id : d.stops.holdUp()) l.add(String.valueOf(t.game.findById(id)));
                if (!found.contains(l.toString())) found.add(l.toString());
            }
        };
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "mono-green.dck", w[0]), new LiveGame.Seat("Ben", "mono-red.dck", w[1])), 42, List.of(
                "turn=1", "activeplayer=p0", "activephase=MAIN1", "p0life=20", "p0hand=Serra Angel;Island", "p0battlefield=Plains", "p0library=" + ISLANDS, "p1life=20", "p1library=" + ISLANDS),
                GameType.Constructed, 3);
        System.out.println("  kept open for: " + found);
        check(found.size() == 1 && found.get(0).startsWith("[Serra Angel") && !found.get(0).contains(","), "only the pinned card is kept open for: " + found);
        clean(t);
    }

    private static void solo() throws Exception {
        Truth t = new Truth();
        Wire a = new Wire("Ann", t, new ScriptPolicy(new ArrayList<>()));
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("Ann", "leak0", a, deck(0, null)), new LiveGame.Seat("Zed", "leak1", null, deck(1, null))), 5, null, GameType.Constructed, 3, 60);
        boolean only = a.leaks.keySet().stream().allMatch(k -> k.startsWith("the engine's own number"));
        check(a.leaks.containsKey("the engine's own number"), "alone at the table the numbers are the engine's");
        System.out.println("  " + a.report());
    }

    // ------------------------------------------------------------------ speed

    /** A view of a big board, 3,000 times for each of four people, warmed up: median time and size. */
    private static void speed() throws Exception {
        Truth t = new Truth();
        List<LiveGame.Seat> seats = new ArrayList<>();
        Wire[] w = new Wire[4];
        for (int i = 0; i < 4; i++) seats.add(new LiveGame.Seat(WHO[i], "mono-green.dck", w[i] = new Wire(WHO[i], t, new ScriptPolicy(new ArrayList<>()))));
        List<String> board = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1"));
        for (int i = 0; i < 4; i++) {
            board.add("p" + i + "life=40");
            board.add("p" + i + "hand=Grizzly Bears;Shock;Serra Angel;Counterspell;Hill Giant;Forest");
            board.add("p" + i + "battlefield=" + "Forest;Island;Plains;Sol Ring;Grizzly Bears;Serra Angel;Hill Giant;Llanowar Elves;".repeat(4) + "Ainok Tracker|FaceDown;Fathom Seer|FaceDown");
            board.add("p" + i + "graveyard=" + "Shock;Divination;Giant Growth;".repeat(5) + "Opt");
            board.add("p" + i + "exile=Saw It Coming|Foretold;Opt");
            board.add("p" + i + "library=" + ISLANDS + ";" + ISLANDS);
        }
        String[] said = { null };
        w[0].look = m -> {
            if (said[0] != null || !"decision".equals(str(m, "type")) || t.game == null || t.game.getPhaseHandler().getTurn() < 1 || t.game.getCardsIn(ZoneType.Battlefield).size() < 100) return;
            List<Player> ps = new ArrayList<>(t.game.getRegisteredPlayers());
            long size = 0;
            List<Long> ns = new ArrayList<>();
            for (int n = 0; n < 3600; n++) for (Player p : ps) {
                long at = System.nanoTime();
                String s = ViewJson.view(t.game, p).toString();
                at = System.nanoTime() - at;
                if (n >= 600) ns.add(at);
                size = s.length();
            }
            ns.sort(null);
            said[0] = "view of " + t.game.getCardsIn(ZoneType.Battlefield).size() + " permanents: median " + ns.get(ns.size() / 2) / 1000 + " us, fastest tenth " + ns.get(ns.size() / 10) / 1000 + " us, " + size + " characters";
        };
        LiveGame.play(LiveTests.decksDir(), seats, 42, board, GameType.Constructed, 1, 300);
        System.out.println("  SPEED " + said[0]);
        check(said[0] != null, "BOARD NOT REACHED: the big board");
    }
}
