// mtg-ar bridge tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import mtgar.bridge.HuntStopsTests.Seat;

/**
 * 0.3.6, player reports of Dec 23, 2026: fb-0256 (Treasures and Mayhem Devil), fb-0248 (Isochron Scepter's loop and floating mana), fb-0221
 * (Yuriko's ninjutsu). Each entry of TESTS: name, "always" or "named" (runs only when named).
 */
final class Reports5Tests {
    private Reports5Tests() {}

    static final String[][] TESTS = {
        {"treasureStops", "always"}, {"treasureQuiet", "always"}, {"scepterLoop", "always"}, {"floatingFirst", "always"}, {"ninjutsuPod", "always"},
        {"jarQuiet", "always"}, {"jarStops", "always"},
    };

    static void run(String name) throws Exception {
        switch (name) {
            case "treasureStops" -> treasureStops();
            case "treasureQuiet" -> treasureQuiet();
            case "scepterLoop" -> scepterLoop();
            case "floatingFirst" -> floatingFirst();
            case "ninjutsuPod" -> ninjutsuPod();
            case "jarQuiet" -> jarQuiet();
            case "jarStops" -> jarStops();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static final String TREASURE = "T:c_a_treasure_sac";

    private static int treasure(JsonObject d) { return BoardsQaTests.is(d, "priority") ? BoardsQaTests.opt(d, "Tap for mana: Treasure") : -1; }

    /** The opponent's turn 2: they cast or attack as told; you sacrifice every Treasure you are offered while `use`, and aim the trigger at `aim`. */
    private static Seat theirTurn(String title, boolean use, String aim, String extra, String cast, String attacker, String... lines) throws Exception {
        List<String> bad = new ArrayList<>();
        Seat you = new Seat(extra, d -> {
            if (BoardsQaTests.turn(d) > 2) return BoardsQaTests.concede();
            int t = treasure(d);
            if (t >= 0 && !d.getAsJsonArray("options").get(t).getAsJsonObject().has("outlet")) bad.add("the Treasure isn't offered by hand");
            if (use && t >= 0 && BoardsQaTests.turn(d) == 2) return BoardsQaTests.pick(d, t);
            if (BoardsQaTests.is(d, "target")) for (JsonElement e : d.getAsJsonArray("options"))   // the player, not "Hill Giant (Opponent)"
                if (ScriptPolicy.str(e.getAsJsonObject(), "label").startsWith(aim)) return BoardsQaTests.pick(d, e.getAsJsonObject().get("id").getAsInt());
            return null;
        });
        var casts = HuntStopsTests.casts(cast.isEmpty() ? new String[0] : new String[] { cast });
        BoardsQaTests.Bot opp = new BoardsQaTests.Bot(d -> BoardsQaTests.is(d, "attack") ? attacker.isEmpty() || BoardsQaTests.opt(d, attacker) < 0 ? null
                : BoardsQaTests.pick(d, BoardsQaTests.opt(d, attacker)) : BoardsQaTests.turn(d) == 2 ? casts.apply(d) : null);
        List<String> all = new ArrayList<>(List.of("turn=2", "activeplayer=p1"));
        all.addAll(List.of(lines));
        HuntStopsTests.go(HuntStopsTests.board(2, all.toArray(new String[0])), null, forge.game.GameType.Constructed, 2, you, opp);
        you.show(title);
        LiveTests.check(bad.isEmpty(), title + ": " + bad);
        return you;
    }

    /** fb-0256: a Treasure is a free ability while Mayhem Devil, Disciple of the Vault or Marionette Master is there: you're asked when it can matter. */
    static void treasureStops() throws Exception {
        String two = ";" + TREASURE + ";" + TREASURE;
        String[][] rows = {   // title, your creature, the trigger's target, what they cast, who attacks, their creature, the stop, what the log says then
            { "removal at the Devil", "Mayhem Devil", "Opponent", "Murder>Mayhem Devil", "", "Hill Giant", "targets your Mayhem Devil", "" },
            { "a pump on a 2/2", "Mayhem Devil", "Grizzly Bears", "Giant Growth>Grizzly Bears", "", "Grizzly Bears", "your Treasure Token can respond", "" },
            { "attacked", "Mayhem Devil", "Opponent", "", "Hill Giant", "Hill Giant", "attacks you", "" },
            { "Disciple of the Vault, the last end step", "Disciple of the Vault", "Opponent", "", "", "Hill Giant", "Last chance before your turn", "" },
            { "Marionette Master, a wipe", "Marionette Master", "Opponent", "Damnation", "", "Hill Giant", "affects everyone", "" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] w : rows) {
            Seat you = theirTurn(w[0], true, w[2], "{'autoEndTurn':true}", w[3], w[4], "p0battlefield=" + w[1] + two,
                    "p1battlefield=" + w[5] + ";Swamp;Swamp;Swamp;Swamp;Forest", "p1hand=" + w[3].split(">")[0]);
            if (!you.asked("T2", w[6])) bad.add(w[0] + ": no stop " + w[6] + ": " + you.asks);
            JsonObject end = you.gameOver == null ? you.lastState : you.gameOver.getAsJsonObject("state"), foe = BoardsQaTests.player(end, "Opponent");
            boolean hit = w[2].equals("Opponent") ? foe != null && foe.get("life").getAsInt() < 30 : BoardsQaTests.count(end, "Opponent", "graveyard", w[2]) == 1;
            if (!hit) bad.add(w[0] + ": the Treasures did nothing: " + foe);
            if (BoardsQaTests.count(end, "You", "battlefield", "Treasure") > 0) bad.add(w[0] + ": Treasures left");
        }
        LiveTests.check(bad.isEmpty(), String.join(" || ", bad));
    }

    /** fb-0256: the stops stay few: no payoff, nothing the damage would kill, End turn. */
    static void treasureQuiet() throws Exception {
        String two = ";" + TREASURE + ";" + TREASURE;
        String[][] rows = {   // title, your battlefield, what they cast, who attacks, extra settings
            { "Treasures alone, removal and an attack", "Hill Giant" + two, "Murder>Hill Giant", "Grizzly Bears", "{'autoEndTurn':true}" },
            { "Mayhem Devil without a Treasure", "Mayhem Devil", "Giant Growth>Grizzly Bears", "", "{'autoEndTurn':true}" },
            { "a pump on a creature too big", "Mayhem Devil" + two, "Giant Growth>Craw Wurm", "", "{'autoEndTurn':true,'stopBeforeMyTurn':false}" },
            { "removal at another creature", "Mayhem Devil" + two, "Murder>Grizzly Bears", "", "{'autoEndTurn':true,'stopBeforeMyTurn':false}" },
            { "a creature spell", "Mayhem Devil" + two, "Grizzly Bears", "", "{'autoEndTurn':true,'stopBeforeMyTurn':false}" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] w : rows) {
            Seat you = theirTurn("quiet: " + w[0], false, "-", w[4], w[2], w[3], "p0battlefield=" + w[1],
                    "p1battlefield=Craw Wurm;Grizzly Bears;Swamp;Swamp;Swamp;Forest", "p1hand=" + w[2].split(">")[0]);
            if (!you.asks.isEmpty()) bad.add(w[0] + ": " + you.asks);
        }
        LiveTests.check(bad.isEmpty(), String.join(" || ", bad));
    }

    // ------------------------------------------------------------------ fb-0306

    private static Seat jar(String title, String mine, String cast) throws Exception {
        return theirTurn(title, false, "-", "{'autoEndTurn':true}", cast, "", "p0battlefield=" + mine,
                "p1battlefield=Craw Wurm;Swamp;Swamp;Swamp;Swamp;Mountain;Mountain;Plains", "p1hand=" + cast.split(">")[0]);
    }

    /** fb-0306: no stop for a Welding Jar (or a River Boa) that can't save what their removal is aimed at, nor in the last end step. */
    static void jarQuiet() throws Exception {
        String[][] rows = {   // title, your battlefield, what they cast
            { "Consuming Corruption at Jhoira (the player's board)", "Jhoira, Weatherlight Captain;Welding Jar", "Consuming Corruption>Jhoira" },
            { "Murder at Jhoira, Sol Ring there too", "Jhoira, Weatherlight Captain;Welding Jar;Sol Ring|Tapped", "Murder>Jhoira" },
            { "Swords to Plowshares at an artifact creature", "Ornithopter;Welding Jar", "Swords to Plowshares>Ornithopter" },
            { "Murder beside River Boa", "Hill Giant;River Boa;Forest", "Murder>Hill Giant" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] w : rows) {
            Seat you = jar("quiet: " + w[0], w[1], w[2]);
            if (!you.asks.isEmpty()) bad.add(w[0] + ": " + you.asks);
            String saved = w[2].split(">")[1];
            if (BoardsQaTests.count(you.gameOver == null ? you.lastState : you.gameOver.getAsJsonObject("state"), "You", "battlefield", saved) > 0) bad.add(w[0] + ": " + saved + " is still there: not cast?");
        }
        LiveTests.check(bad.isEmpty(), String.join(" || ", bad));
    }

    /** fb-0306: every stop where it can matter stays. */
    static void jarStops() throws Exception {
        String[][] rows = {   // title, your battlefield, what they cast, the stop
            { "Murder at an artifact creature", "Ornithopter;Welding Jar", "Murder>Ornithopter", "targets your Ornithopter" },
            { "Shatter at Sol Ring", "Sol Ring|Tapped;Welding Jar", "Shatter>Sol Ring", "targets your Sol Ring" },
            { "a wipe", "Ornithopter;Welding Jar", "Damnation", "affects everyone" },
            { "Disciple of the Vault gains from the sacrifice", "Disciple of the Vault;Welding Jar", "Murder>Disciple", "targets your Disciple" },
            { "Murder at River Boa", "River Boa;Forest", "Murder>River Boa", "targets your River Boa" },
            { "something else to answer with", "Jhoira, Weatherlight Captain;Welding Jar;Mogg Fanatic", "Murder>Jhoira", "targets your Jhoira" },
        };
        List<String> bad = new ArrayList<>();
        for (String[] w : rows) {
            Seat you = jar(w[0], w[1], w[2]);
            if (!you.asked("T2", w[3])) bad.add(w[0] + ": no stop " + w[3] + ": " + you.asks);
        }
        LiveTests.check(bad.isEmpty(), String.join(" || ", bad));
    }

    // ------------------------------------------------------------------ fb-0248

    private static int pool(JsonObject d) {
        JsonObject me = BoardsQaTests.player(d.getAsJsonObject("state"), "You");
        int n = 0;
        if (me != null && me.has("manaPool")) for (var e : me.getAsJsonObject("manaPool").entrySet()) n += e.getValue().getAsInt();
        return n;
    }

    /** Every payment with Auto, as the table does it: each round of the loop leaves one mana more, never less. */
    static void scepterLoop() throws Exception {
        List<Integer> floats = new ArrayList<>();
        List<String> plans = new ArrayList<>();
        Seat you = new Seat("{'autoEndTurn':true}", d -> {
            if (BoardsQaTests.is(d, "priority")) {
                if (!BoardsQaTests.stackEmpty(d)) return null;
                int s = BoardsQaTests.opt(d, "Activate Isochron Scepter");
                floats.add(pool(d));
                return s >= 0 && floats.size() < 6 ? BoardsQaTests.pick(d, s) : BoardsQaTests.concede();
            }
            if (BoardsQaTests.is(d, "payMana")) {
                plans.add(ScriptPolicy.str(d, "autoPayText"));
                return BoardsQaTests.pick(d, BoardsQaTests.okButton(d));
            }
            return BoardsQaTests.okButton(d) >= 0 ? BoardsQaTests.pick(d, BoardsQaTests.okButton(d)) : null;
        });
        HuntStopsTests.go(HuntStopsTests.board(2, "p0battlefield=Isochron Scepter|Id:901|Imprinting:900;Basalt Monolith;Island", "p0exile=Dramatic Reversal|Id:900|ExiledWith:901"),
                null, forge.game.GameType.Constructed, 1, you, HuntStopsTests.bot());
        System.out.println("  floating before each round: " + floats + ", " + plans);
        LiveTests.check(floats.equals(List.of(0, 1, 2, 3, 4, 5)), "one mana more each round: " + floats + " " + plans + " " + you.asks);
    }

    /** The usual order stays: floating mana first, then your lands. */
    static void floatingFirst() throws Exception {
        List<Integer> after = new ArrayList<>();
        Seat you = new Seat("{'autoEndTurn':true}", d -> {
            if (BoardsQaTests.is(d, "priority")) {
                if (after.isEmpty() && pool(d) == 0 && BoardsQaTests.opt(d, "Tap for mana: Basalt Monolith") >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Tap for mana: Basalt Monolith"));
                if (pool(d) == 3) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Cast Mind Stone"));
                after.add(pool(d));
                int taps = 0;
                for (JsonElement e : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield")) if (e.getAsJsonObject().has("tapped") && e.getAsJsonObject().get("tapped").getAsBoolean()) taps++;
                after.add(taps);
                return BoardsQaTests.concede();
            }
            return BoardsQaTests.is(d, "payMana") ? BoardsQaTests.pick(d, BoardsQaTests.okButton(d)) : null;
        });
        HuntStopsTests.go(HuntStopsTests.board(2, "p0hand=Mind Stone", "p0battlefield=Basalt Monolith;Island;Island"), null, forge.game.GameType.Constructed, 1, you, HuntStopsTests.bot());
        LiveTests.check(after.size() == 2 && after.get(0) == 1 && after.get(1) == 1, "Mind Stone from the floating mana, the Islands stay untapped: " + after);
    }

    // ------------------------------------------------------------------ fb-0221

    /** Four players, three attackers at three opponents (one is blocked), default stops: ninjutsu from your hand and from the command zone. */
    static void ninjutsuPod() throws Exception {
        List<String> bad = new ArrayList<>();
        for (boolean both : new boolean[] { false, true }) for (String extra : new String[] { "{'autoEndTurn':true}", "{'autoEndTurn':false}" }) {
            List<String> seen = new ArrayList<>();
            boolean[] attacked = { false };
            Seat you = new Seat(extra, d -> {
                if (BoardsQaTests.turn(d) > 1) return BoardsQaTests.concede();
                if (BoardsQaTests.is(d, "attack") && !attacked[0]) {
                    attacked[0] = true;
                    List<Integer> ids = new ArrayList<>();
                    String[] who = { "Ornithopter", "Memnite", "Phyrexian Walker" };   // each at another opponent
                    for (int k = 0; k < 3; k++) {
                        int nth = 0;
                        for (JsonElement e : d.getAsJsonArray("options"))
                            if (ScriptPolicy.str(e.getAsJsonObject(), "label").contains(who[k]) && nth++ == k) ids.add(e.getAsJsonObject().get("id").getAsInt());
                    }
                    return BoardsQaTests.pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
                }
                if (BoardsQaTests.is(d, "priority") && BoardsQaTests.phase(d).equals("COMBAT_DECLARE_BLOCKERS")) {
                    seen.add(ScriptPolicy.str(d, "stop"));
                    for (String n : both ? new String[] { "Yuriko, the Tiger", "Ninja of the Deep Hours" } : new String[] { "Yuriko, the Tiger" })
                        for (JsonElement e : d.getAsJsonArray("options")) {
                            JsonObject o = e.getAsJsonObject();
                            if (ScriptPolicy.str(o, "label").contains("Activate " + n) && !(o.has("affordable") && !o.get("affordable").getAsBoolean())) { seen.add("use " + n); return BoardsQaTests.pick(d, o.get("id").getAsInt()); }
                        }
                    return null;
                }
                if (!BoardsQaTests.is(d, "priority")) {
                    seen.add(ScriptPolicy.str(d, "kind") + " " + ScriptPolicy.str(d, "prompt"));
                    for (String n : new String[] { "Ornithopter", "Memnite" }) if ((BoardsQaTests.is(d, "select") || BoardsQaTests.is(d, "choose")) && BoardsQaTests.opt(d, n) >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, n));
                }
                return null;
            });
            BoardsQaTests.Bot block = new BoardsQaTests.Bot(d -> null);
            HuntStopsTests.go(HuntStopsTests.board(4, "p0battlefield=Ornithopter;Memnite;Phyrexian Walker;Island;Island;Island;Swamp;Swamp", "p0command=Yuriko, the Tiger's Shadow|IsCommander",
                    "p1command=Mister Fantastic|IsCommander", "p2command=Mister Fantastic|IsCommander", "p3command=Mister Fantastic|IsCommander", "p0hand=Ninja of the Deep Hours;Craw Wurm"),
                    null, forge.game.GameType.Commander, 2, you, block, HuntStopsTests.bot(), HuntStopsTests.bot());
            you.show("both " + both + " " + extra);
            System.out.println("  " + seen);
            JsonObject end = you.gameOver == null ? you.lastState : you.gameOver.getAsJsonObject("state");
            int y = BoardsQaTests.count(end, "You", "battlefield", "Yuriko, the Tiger's Shadow"), n = BoardsQaTests.count(end, "You", "battlefield", "Ninja of the Deep Hours");
            if (y != 1 || both && n != 1) bad.add("both " + both + " " + extra + ": Yuriko " + y + ", Ninja " + n + ": " + seen);
        }
        LiveTests.check(bad.isEmpty(), String.join(" || ", bad));
    }
}
