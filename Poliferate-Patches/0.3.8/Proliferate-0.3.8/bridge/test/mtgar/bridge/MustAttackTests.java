// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import static mtgar.bridge.BoardsQaTests.*;
import static mtgar.bridge.LiveTests.check;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

/**
 * 0.3.3 combat audit: Forge asks for the attack again until it is legal, so answering "no attack" for a player whose creature
 * must attack froze the game (2 million messages a minute). Registered in LiveTests.
 *   endTurnMustAttack    End turn pressed in main phase 1 with a Juggernaut, and with a goaded creature in a 3-player game: the
 *                        attack is asked (once) and the turn goes on; with plain Bears it is still skipped
 *   attackRulesLegal     two or three goaded creatures with Silent Arbiter or Crawlspace (no. 46): the view names an attack that
 *                        is accepted at the first try
 *   concedeMustAttack    conceding at the attack question with a Juggernaut: the other two players play on
 *   dummyMustAttack      Practice: the dummy's Juggernaut attacks instead of freezing the dummy's turn
 *   mustBeBlockedFrees   Canopy Stalker (must be blocked if able) and Hill Giant attack three bears: one bear on the Stalker is
 *                        enough, the others may block the Giant; leaving the Stalker unblocked is still refused
 */
final class MustAttackTests {
    private MustAttackTests() {}

    private static List<String> board(String... battlefields) {
        List<String> l = new ArrayList<>(List.of("turn=1", "activeplayer=p0", "activephase=MAIN1"));
        for (int i = 0; i < battlefields.length; i++) {
            l.add("p" + i + "life=20");
            l.add("p" + i + "hand=" + (i == 0 ? "Memnite;Forest" : ""));
            l.add("p" + i + "battlefield=" + battlefields[i]);
            l.add("p" + i + "library=" + "Plains;".repeat(29) + "Plains");
        }
        return l;
    }

    private static JsonObject options(JsonObject d, String labelRegex) {
        List<Integer> ids = new ArrayList<>();
        for (JsonElement e : d.getAsJsonArray("options")) {
            JsonObject o = e.getAsJsonObject();
            if (ScriptPolicy.str(o, "label").matches(labelRegex)) ids.add(o.get("id").getAsInt());
        }
        return pick(d, ids.stream().mapToInt(i -> i).toArray());
    }

    private static Bot counting(AtomicInteger messages, java.util.function.Function<JsonObject, JsonObject> brain) {
        return new Bot(brain) {
            @Override
            public synchronized JsonObject onMessage(JsonObject m) {
                messages.incrementAndGet();
                return super.onMessage(m);
            }
        };
    }

    static void endTurnMustAttack() throws Exception {
        for (String c : new String[] { "plain", "juggernaut", "goaded" }) {
            boolean goad = c.equals("goaded");
            List<String> sc = goad ? board("Grizzly Bears|Id:801;Plains", "Mountain", "Mountain")
                    : board((c.equals("plain") ? "Grizzly Bears" : "Juggernaut") + ";Plains", "Mountain");
            if (goad) sc.add("p1precast=Coronation of Chaos:DBGoad->801");
            AtomicInteger messages = new AtomicInteger(), attacks = new AtomicInteger();
            boolean[] pressed = { false }, nextTurn = { false };
            Bot you = counting(messages, d -> {
                if (is(d, "attack")) { attacks.incrementAndGet(); return options(d, ".*attacks " + (goad ? "Cara" : "Bob")); }
                if (d.has("state") && turn(d) > 1) { nextTurn[0] = true; return concede(); }
                if (is(d, "priority")) {
                    JsonObject r = pick(d, 0);
                    boolean press = !pressed[0] && phase(d).equals("MAIN1");
                    if (press) pressed[0] = true;
                    r.add("smartStops", j("{'enabled':true,'oppPace':'off'" + (press ? ",'endTurn':true" : "") + "}"));
                    return r;
                }
                return null;
            });
            JsonObject r = goad ? play(sc, 40, new S("You", you), new S("Bob", null), new S("Cara", null)) : play(sc, 40, new S("You", you), new S("Bob", null));
            check(pressed[0], c + ": End turn was pressed in main phase 1");
            check(!r.has("timedOut") || !r.get("timedOut").getAsBoolean(), c + ": the game went on, it did not run into the time cap");
            check(nextTurn[0] || r.get("turns").getAsInt() > 1, c + ": the turn ended (turns " + r.get("turns") + ")");
            check(messages.get() < 5000, c + ": no message storm (" + messages + ")");
            check(attacks.get() == (c.equals("plain") ? 0 : 1), c + ": attack questions " + attacks);
        }
    }

    /** No. 46: "attackRules" in the view names the limit and an attack Forge accepts; sending just that is accepted at once. */
    static void attackRulesLegal() throws Exception {
        for (String c : new String[] { "plain", "Silent Arbiter", "Crawlspace" }) {
            boolean plain = c.equals("plain");
            List<String> sc = board("Grizzly Bears|Id:801;Runeclaw Bear|Id:802;Bear Cub|Id:803;Plains", "Mountain", (plain ? "" : c + ";") + "Mountain");
            if (!plain) sc.add("p1precast=" + List.of(801, 802, 803).stream().map(id -> "Coronation of Chaos:DBGoad->" + id).collect(java.util.stream.Collectors.joining(";")));
            List<String> prompts = new ArrayList<>();
            JsonObject[] rules = { null };
            int[] sent = { 0 };
            Bot you = new Bot(d -> {
                if (!is(d, "attack")) return d.has("state") && turn(d) > 1 ? concede() : null;
                prompts.add(ScriptPolicy.str(d, "prompt"));
                if (prompts.size() > 1) return options(d, "none");
                rules[0] = d.getAsJsonObject("state").getAsJsonObject("attackRules");
                List<Integer> ids = new ArrayList<>();
                if (rules[0] != null) for (JsonElement l : rules[0].getAsJsonArray("legal")) for (JsonElement e : d.getAsJsonArray("options")) {
                    JsonObject o = e.getAsJsonObject(), w = l.getAsJsonObject();
                    if (o.getAsJsonObject("card").get("id").equals(w.get("card")) && o.get("defender").equals(w.get("defender"))) ids.add(o.get("id").getAsInt());
                }
                sent[0] = ids.size();
                return pick(d, ids.stream().mapToInt(i -> i).toArray());
            });
            play(sc, 40, new S("You", you), new S("Bob", null), new S("Cara", null));
            if (plain) { check(rules[0] == null, "nothing limits or forces an attack: no rules sent, got " + rules[0]); continue; }
            check(rules[0] != null, c + ": the rules are sent");
            boolean arbiter = c.equals("Silent Arbiter");
            check(arbiter ? rules[0].get("max").getAsInt() == 1 : rules[0].getAsJsonArray("each").toString().contains("\"defender\":\"Cara\",\"max\":2"), c + ": the limit is named: " + rules[0]);
            check(sent[0] == (arbiter ? 1 : 3), c + ": the attack named has " + sent[0] + " creatures (Crawlspace: the third attacks Bob, who goaded it)");
            check(prompts.size() == 1, c + ": and it is accepted at the first try: " + prompts);
        }
    }

    static void concedeMustAttack() throws Exception {
        AtomicInteger messages = new AtomicInteger(), attacks = new AtomicInteger();
        Bot you = counting(messages, d -> { if (is(d, "attack")) { attacks.incrementAndGet(); return concede(); } return null; });
        JsonObject r = play(board("Juggernaut;Plains", "Mountain", "Mountain"), 60, new S("You", you), new S("Bob", null), new S("Cara", null));
        check(attacks.get() == 1, "conceded at the attack question");
        check(r.get("turns").getAsInt() > 3, "the other two players play on (turns " + r.get("turns") + ")");
        check(messages.get() < 20000, "no message storm (" + messages + ")");
    }

    static void dummyMustAttack() throws Exception {
        AtomicInteger messages = new AtomicInteger();
        boolean[] mineAgain = { false };
        Bot you = counting(messages, d -> {
            if (d.has("state") && !is(d, "mulligan") && turn(d) >= 3) { mineAgain[0] = true; return concede(); }
            return null;
        });
        List<String> sc = board("Plains", "Juggernaut");
        sc.replaceAll(l -> l.startsWith("p1life") ? "p1life=999" : l);
        JsonObject r = LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("You", "mono-green.dck", LiveTests.connect(you)),
                new LiveGame.Seat(SandboxSupport.DUMMY_NAME, SandboxSupport.DUMMY_DECK, null, SandboxSupport.dummyDeck(false))),
                42, sc, forge.game.GameType.Constructed, 0, 30);
        check(mineAgain[0], "the dummy's turn ended and yours came (turns " + r.get("turns") + ", messages " + messages + ")");
        check(you.lastState != null && player(you.lastState, "You").get("life").getAsInt() == 15, "its Juggernaut attacked: 20 - 5 = 15");
    }

    static void mustBeBlockedFrees() throws Exception {
        List<String> sc = board("Grizzly Bears;Runeclaw Bear;Bear Cub;Plains", "Canopy Stalker;Hill Giant;Mountain");
        sc.set(1, "activeplayer=p1");
        List<String> prompts = new ArrayList<>();
        int[] giantOptions = { -1 };
        Bot you = new Bot(d -> {
            if (!is(d, "block")) return d.has("state") && turn(d) > 1 ? concede() : null;
            prompts.add(ScriptPolicy.str(d, "prompt"));
            if (giantOptions[0] < 0) {
                giantOptions[0] = 0;
                for (JsonElement e : d.getAsJsonArray("options")) if (ScriptPolicy.str(e.getAsJsonObject(), "label").matches(".*blocks Hill Giant.*")) giantOptions[0]++;
                return options(d, ".*blocks Hill Giant.*");   // leaves the Stalker unblocked: refused
            }
            return options(d, "(Grizzly Bears.*blocks Canopy Stalker.*|(Runeclaw Bear|Bear Cub).*blocks Hill Giant.*)");
        });
        Bot bob = new Bot(d -> is(d, "attack") ? options(d, ".*attacks You") : null);
        play(sc, 40, new S("You", you), new S("Bob", bob));
        check(giantOptions[0] == 3, "all three bears may block Hill Giant (options " + giantOptions[0] + ")");
        check(prompts.size() == 2 && prompts.get(1).contains("Last try was invalid"), "leaving Canopy Stalker unblocked is refused, then accepted: " + prompts);
        check(you.lastState != null && player(you.lastState, "You").get("life").getAsInt() == 20, "both attackers were blocked: still at 20");
    }
}
