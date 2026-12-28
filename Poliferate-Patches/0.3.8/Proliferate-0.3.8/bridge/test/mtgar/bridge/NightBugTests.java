// Proliferate tests. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonObject;

/** 0.3.6, player reports of the night of Dec 25. Each entry of TESTS: name, "always" or "named" (runs only when named). */
final class NightBugTests {
    private NightBugTests() {}

    static final String[][] TESTS = { { "nightAtreus", "always" }, { "nightGathering", "always" }, { "nightSquirrels", "named" }, { "nightCoat", "always" }, { "nightRulebreaker", "always" },
        { "nightBorrowed", "always" }, { "nightGhyrson", "always" }, { "nightOptimizeTwice", "always" },
        { "nightMabel", "named" }, { "nightTroi", "named" }, { "nightEnduring", "always" }, { "nightCatsWipe", "always" }, { "nightRiteCounter", "always" }, { "nightMainStop", "always" }, { "nightSagaMana", "always" },
        { "nightThief", "always" }, { "nightJaceUsed", "always" }, { "nightJacePaid", "always" },
        { "nightWard", "always" }, { "nightNinja", "always" }, { "nightSmallWipe", "always" }, { "effectsOrderOnce", "always" } };

    static void run(String name) throws Exception {
        switch (name) {
            case "nightAtreus" -> atreus();
            case "nightGathering" -> gathering();
            case "nightSquirrels" -> squirrels();
            case "nightCoat" -> coat();
            case "nightRulebreaker" -> rulebreaker();
            case "nightBorrowed" -> borrowed();
            case "nightGhyrson" -> ghyrson();
            case "nightOptimizeTwice" -> optimizeTwice();
            case "nightMabel" -> mabel();
            case "nightTroi" -> troi();
            case "nightEnduring" -> enduring();
            case "nightCatsWipe" -> catsWipe();
            case "nightRiteCounter" -> riteCounter();
            case "nightMainStop" -> mainStop();
            case "nightSagaMana" -> sagaMana();
            case "nightThief" -> thief();
            case "nightJaceUsed" -> jaceUsed();
            case "nightJacePaid" -> jacePaid();
            case "nightWard" -> ward();
            case "nightNinja" -> ninja();
            case "nightSmallWipe" -> smallWipe();
            case "effectsOrderOnce" -> effectsOrderOnce();
            default -> throw new IllegalArgumentException("no such test " + name);
        }
    }

    private static HuntStopsTests.Seat seat(List<JsonObject> seen, String... wanted) {
        return new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
            JsonObject k = d.deepCopy();
            k.remove("state");
            seen.add(k);
            if (BoardsQaTests.is(d, "priority")) for (String w : wanted) {
                int o = BoardsQaTests.opt(d, w);
                if (o >= 0) return BoardsQaTests.pick(d, o);
            }
            return null;
        });
    }

    /** fb-0327: five experience counters, Atreus draws five cards (and discards one). */
    static void atreus() throws Exception {
        List<JsonObject> seen = new ArrayList<>();
        boolean[] done = { false };
        int[] hand = { -1 };
        HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
            if (BoardsQaTests.is(d, "priority") && !done[0]) {
                int o = BoardsQaTests.opt(d, "Atreus");
                if (o >= 0) { done[0] = true; return BoardsQaTests.pick(d, o); }
            }
            JsonObject k = d.deepCopy();
            k.remove("state");
            seen.add(k);
            return null;
        });
        HuntStopsTests.go(HuntStopsTests.board(2, "p0counters=EXPERIENCE=5", "p0battlefield=Atreus, Impulsive Son;Island;Mountain;Island;Mountain", "p0library=" + BoardsQaTests.many("Island", 20)),
                null, forge.game.GameType.Constructed, 1, you, HuntStopsTests.bot());
        LiveTests.check(done[0], "Atreus was activated");
        LiveTests.check(you.log.toString().contains("You draw five cards"), "five experience counters, five cards");
    }

    /** fb-0329: Gathering Stone's "put it into your graveyard?" says which card it looked at. */
    static void gathering() throws Exception {
        List<JsonObject> seen = new ArrayList<>();
        HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
            JsonObject k = d.deepCopy();
            k.remove("state");
            seen.add(k);
            if (BoardsQaTests.is(d, "choose")) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Elf"));
            if (BoardsQaTests.is(d, "confirm") && ScriptPolicy.str(d, "prompt").contains("Reveal")) return BoardsQaTests.pick(d, 1);
            return null;
        });
        HuntStopsTests.go(HuntStopsTests.board(2, "activeplayer=p1", "p0battlefield=Gathering Stone;Island", "p0library=Grizzly Bears;Island;Island;Island"),
                null, forge.game.GameType.Constructed, 2, you, HuntStopsTests.bot());
        JsonObject q = null;
        for (JsonObject k : seen) if (BoardsQaTests.is(k, "confirm") && ScriptPolicy.str(k, "prompt").contains("graveyard")) { q = k; break; }
        System.out.println("  asked: " + (q == null ? null : ScriptPolicy.str(q, "prompt")));
        LiveTests.check(q != null && ScriptPolicy.str(q, "prompt").contains("Grizzly Bears"), "the question names the card looked at");
        LiveTests.check(q.has("card") && "Grizzly Bears".equals(q.getAsJsonObject("card").get("name").getAsString()), "and carries it, so it is shown");
    }

    /** fb-0331: how long making many Squirrels takes. */
    static void squirrels() throws Exception {
        int want = Integer.parseInt(System.getenv().getOrDefault("SQ_N", "7"));
        String extra = System.getenv().getOrDefault("SQ_CARDS", "Parallel Lives");
        int[] n = { 0 };
        long[] last = { 0 };
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (!BoardsQaTests.is(d, "priority") || !BoardsQaTests.stackEmpty(d)) return null;
            if (last[0] != 0) {
                int have = BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", "Squirrel");
                System.out.println("  activation " + n[0] + " took " + (System.currentTimeMillis() - last[0]) + " ms, " + have + " tokens, view " + d.toString().length() / 1000 + " KB");
                last[0] = 0;
            }
            int o = BoardsQaTests.opt(d, "Squirrel Girl");
            if (o >= 0 && n[0] < want) { n[0]++; last[0] = System.currentTimeMillis(); return BoardsQaTests.pick(d, o); }
            return BoardsQaTests.concede();
        });
        you.smartStops = true;
        BigBoardTests.Prof prof = System.getenv("BB_PROF") == null ? null : new BigBoardTests.Prof();
        if (prof != null) prof.start();
        BoardsQaTests.play(BigNumberTests.board(new String[] { "p2library=" + BoardsQaTests.many("Mountain", 20), "p3library=" + BoardsQaTests.many("Swamp", 20), "p0life=40", "p1life=40", "p2life=40", "p3life=40", "p1battlefield=Island", "p2battlefield=Mountain", "p3battlefield=Swamp", "p0battlefield=The Unbeatable Squirrel Girl;" + extra + ";" + BoardsQaTests.many("Forest", 40) }), 90,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Ann", null), new BoardsQaTests.S("Ben", null), new BoardsQaTests.S("Cat", null));
        if (prof != null) prof.done();
    }

    /** fb-0331: Coat of Arms gives each creature the right number (a changeling and a creature of its own kind too), and 80 Squirrels with Cathars' Crusade stay playable. */
    static void coat() throws Exception {
        List<String> seen = new ArrayList<>();
        BoardsQaTests.Bot look = new BoardsQaTests.Bot(d -> {
            if (!BoardsQaTests.is(d, "priority")) return null;
            for (String who : new String[] { "You", "Ann" }) for (var e : BoardsQaTests.player(d.getAsJsonObject("state"), who).getAsJsonArray("battlefield")) {
                JsonObject c = e.getAsJsonObject();
                if (c.has("power") && !c.get("power").isJsonNull()) seen.add(ScriptPolicy.str(c, "name").replace(" Token", "") + " " + c.get("power").getAsString() + "/" + c.get("toughness").getAsString());
            }
            return BoardsQaTests.concede();
        });
        BoardsQaTests.play(BigNumberTests.board("p0life=20", "p1life=20", "p0battlefield=Forest;Coat of Arms;Grizzly Bears;Raging Goblin;Woodland Changeling;" + BoardsQaTests.many("T:g_1_1_squirrel", 3),
                "p1battlefield=Island;Grizzly Bears;Ornithopter;" + BoardsQaTests.many("T:g_1_1_squirrel", 2)), 60, new BoardsQaTests.S("You", look), new BoardsQaTests.S("Ann", null));
        java.util.Collections.sort(seen);
        LiveTests.check(seen.equals(List.of("Grizzly Bears 4/4", "Grizzly Bears 4/4", "Ornithopter 1/3", "Raging Goblin 2/2", "Squirrel 6/6", "Squirrel 6/6", "Squirrel 6/6", "Squirrel 6/6", "Squirrel 6/6", "Woodland Changeling 11/11")), "Coat of Arms: " + seen);

        int[] n = { 0 };
        long[] last = { 0 }, took = { -1 };
        int[] have = { 0 };
        BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
            if (!BoardsQaTests.is(d, "priority") || !BoardsQaTests.stackEmpty(d)) return null;
            if (n[0] == 4) { took[0] = System.currentTimeMillis() - last[0]; have[0] = BoardsQaTests.count(d.getAsJsonObject("state"), "You", "battlefield", "Squirrel"); return BoardsQaTests.concede(); }
            int o = BoardsQaTests.opt(d, "Squirrel Girl");
            if (o < 0) return BoardsQaTests.concede();
            n[0]++;
            last[0] = System.currentTimeMillis();
            return BoardsQaTests.pick(d, o);
        });
        you.smartStops = true;
        BoardsQaTests.play(BigNumberTests.board("p0life=40", "p1life=40", "p1battlefield=Island", "p0battlefield=The Unbeatable Squirrel Girl;Parallel Lives;Coat of Arms;Cathars' Crusade;" + BoardsQaTests.many("Forest", 40)), 60,
                new BoardsQaTests.S("You", you), new BoardsQaTests.S("Ann", null));
        System.out.println("  the fourth activation, 54 new Squirrels: " + took[0] + " ms, " + have[0] + " Squirrels");
        LiveTests.check(have[0] == 80 && took[0] < 9_000, "played in time: " + took[0] + " ms, " + have[0] + " Squirrels");

        for (String more : new String[] { "", ";Hardened Scales" }) {   // a pile gets its counters, and one that adds counters is still asked
            java.util.Set<String> sizes = new java.util.TreeSet<>();
            boolean[] cast = { false };
            BoardsQaTests.Bot bear = new BoardsQaTests.Bot(d -> {
                if (!BoardsQaTests.is(d, "priority") || !BoardsQaTests.stackEmpty(d)) return null;
                int o = cast[0] ? -1 : BoardsQaTests.opt(d, "Grizzly Bears");
                if (o >= 0) { cast[0] = true; return BoardsQaTests.pick(d, o); }
                if (!cast[0]) return null;
                for (var e : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield"))
                    if (ScriptPolicy.str(e.getAsJsonObject(), "name").startsWith("Squirrel")) sizes.add(e.getAsJsonObject().get("power").getAsString() + "/" + e.getAsJsonObject().get("toughness").getAsString());
                return BoardsQaTests.concede();
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p1life=20", "p1battlefield=Island", "p0hand=Grizzly Bears", "p0battlefield=Cathars' Crusade" + more + ";" + BoardsQaTests.many("Forest", 4) + ";" + BoardsQaTests.many("T:g_1_1_squirrel", 30)), 60,
                    new BoardsQaTests.S("You", bear), new BoardsQaTests.S("Ann", null));
            LiveTests.check(sizes.toString().equals(more.isEmpty() ? "[2/2]" : "[3/3]"), "30 Squirrels, a creature enters" + more + ": " + sizes);
        }
    }

    /** fb-0330: Maular lets creatures of mana value 7 or more and any basic land in, whatever their colour. */
    static void rulebreaker() throws Exception {
        forge.card.CardRules maular = forge.StaticData.instance().getCommonCards().getCard("Maular, the Next Evolution").getRules();
        List<String> in = new ArrayList<>(), out = new ArrayList<>();
        for (String name : new String[] { "Zacama, Primal Calamity", "Avacyn, Angel of Hope", "Island", "Mountain", "Serra Angel", "Counterspell" }) {
            forge.card.CardRules card = forge.StaticData.instance().getCommonCards().getCard(name).getRules();
            (DeckCheck.inIdentity(card, maular.getColorIdentity().getColor(), List.of(maular)) ? in : out).add(name);
        }
        LiveTests.check(in.equals(List.of("Zacama, Primal Calamity", "Avacyn, Angel of Hope", "Island", "Mountain")) && out.equals(List.of("Serra Angel", "Counterspell")),
                "Maular: in " + in + ", out " + out);
        // and the Deck Lab's own check says the same
        String list = "Commander\n1 Maular, the Next Evolution\n\nDeck\n1 Zacama, Primal Calamity\n1 Island\n1 Serra Angel\n96 Forest\n";
        JsonObject r = FormatCheckTests.check("commander", null, list);
        String identity = "";
        for (var e : r.getAsJsonArray("issues")) if ("identity".equals(e.getAsJsonObject().get("kind").getAsString())) identity = e.getAsJsonObject().get("text").getAsString();
        LiveTests.check("Outside the commander's color identity: Serra Angel.".equals(identity), "the deck check names only Serra Angel: " + r.getAsJsonArray("issues"));
    }

    /** What the AI attacked with, over all its turns of this board. */
    private static String attacks(AiChoiceTests.Seat s) {
        StringBuilder b = new StringBuilder();
        synchronized (s.log) { for (String l : s.log) if (l.startsWith("ATTACK Opponent")) b.append(l).append(' '); }
        return b.toString();
    }

    /** fb-0326: what the AI takes until end of turn, it attacks with. */
    static void borrowed() throws Exception {
        List<String> bad = new ArrayList<>();
        String reds = "p1battlefield=" + BoardsQaTests.many("Mountain", 8), theirs = ";Craw Wurm;Wall of Stone;Giant Spider;Giant Spider;Hill Giant";
        for (String card : new String[] { "Mass Mutiny", "Act of Treason", "Zealous Conscripts", "Insurrection", "Hijack" }) for (int players : new int[] { 2, 4 }) {
            if (players == 4 && !card.startsWith("Mass") && !card.startsWith("Ins")) continue;
            List<String> lines = new ArrayList<>(List.of("activeplayer=p" + (players == 2 ? 0 : 1), "p1hand=" + card, reds));
            for (int i = 0; i < players; i++) if (i != 1) lines.add("p" + i + "battlefield=Forest" + theirs);
            AiChoiceTests.Seat a = AiChoiceTests.board(players, 3, null, lines.toArray(new String[0]));
            boolean cast = !a.cast("Opponent", card).isEmpty();
            String with = attacks(a);
            System.out.println("  " + card + ", " + players + " players: " + (cast ? "cast" : "not cast") + ", attacks: " + with);
            if (cast && !with.contains("Craw Wurm")) bad.add(card + "/" + players);
            if (!cast) bad.add(card + "/" + players + " not cast");
        }
        LiveTests.check(bad.isEmpty(), "cast, and attacks with what it took; not so: " + bad);
    }

    /** fb-0298: Ghyrson Starn stays home when a blocker would kill it, and the pinger is used. */
    static void ghyrson() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String own : new String[] { "Prodigal Sorcerer", "Prodigal Sorcerer;Goblin Fireslinger;Hill Giant;Craw Wurm", "Hill Giant;Craw Wurm;Grizzly Bears" })
            for (String theirs : new String[] { "Hill Giant", "Giant Spider;Grizzly Bears", "Craw Wurm", "Grizzly Bears" }) {
                AiChoiceTests.Seat a = AiChoiceTests.board(2, 5, null, "p1battlefield=Island;Mountain;Island;Ghyrson Starn, Kelermorph;" + own, "p0battlefield=Forest;" + theirs, "p0life=20", "p1life=20");
                String with = attacks(a);
                int pings = a.cast("Opponent", "Prodigal").size() + a.cast("Opponent", "Goblin Fire").size();
                System.out.println("  with " + own + " against " + theirs + ": pings " + pings + ", attacks " + with);
                if (with.contains("Ghyrson")) bad.add(own + " / " + theirs);
                if (own.contains("Prodigal") && pings == 0) bad.add("no ping: " + own + " / " + theirs);
            }
        LiveTests.check(bad.isEmpty(), "Ghyrson isn't sent into a blocker that kills it: " + bad);
    }

    /** fb-0229: after saving the Deck Lab's own swaps, the next look doesn't take out what it just put in, nor bring back what it took out. */
    static void optimizeTwice() throws Exception {
        List<String> bad = new ArrayList<>();
        int[] shown = { 0 };
        String more = System.getenv("OPT_ALL");
        List<String> names = new ArrayList<>(List.of("Klingon Fury [TRC]", "Desert Bloom", "Built from Scratch [C14]", "Veloci-Ramp-Tor"));
        if (more != null) {   // every precon whose number fits: OPT_ALL=7/1
            java.io.File[] all = LiveGame.precon("Desert Bloom").getParentFile().listFiles((dir, f) -> f.endsWith(".dck"));
            java.util.Arrays.sort(all);
            names.clear();
            for (int i = 0; i < all.length; i++) if (i % Integer.parseInt(more.split("/")[0]) == Integer.parseInt(more.split("/")[1])) names.add(all[i].getName().replace(".dck", ""));
        }
        for (String n : names) for (Integer bracket : new Integer[] { null, 3, 4 }) {
            forge.deck.Deck d = forge.deck.io.DeckSerializer.fromFile(LiveGame.precon(n));
            java.util.Set<String> added = new java.util.HashSet<>(), removed = new java.util.HashSet<>();
            java.util.Map<String, String> why = new java.util.HashMap<>();
            StringBuilder told = new StringBuilder();
            for (int round = 1; round <= 3; round++) {
                JsonObject p = OptimizerPlan.plan(d, OptimizerTests.data(), null, bracket, null, List.of(), new ArrayList<>(added), false);
                List<String> in = LabPicksTests.names(p, "adds"), out = LabPicksTests.names(p, "cuts");
                told.append("  round ").append(round).append(" +").append(in.size()).append(" -").append(out.size());
                for (String c : out) if (added.contains(c)) bad.add(n + " B" + bracket + " round " + round + " cuts its own " + c + " " + p.getAsJsonArray("cuts").asList().stream().filter(x -> x.toString().contains(c)).toList() + " added as " + why.get(c));
                for (String c : in) if (removed.contains(c)) bad.add(n + " B" + bracket + " round " + round + " brings back " + c);
                for (var a : p.getAsJsonArray("adds")) why.put(a.getAsJsonObject().get("name").getAsString(), a.toString());
                added.addAll(in);
                removed.addAll(out);
                d = OptimizerPlan.apply(d, out, in);
                for (; shown[0] < bad.size(); shown[0]++) System.out.println("  BAD " + bad.get(shown[0]));
            }
            System.out.println("  " + n + ", Bracket " + bracket + ":" + told);
        }
        LiveTests.check(bad.isEmpty(), bad.size() + " swaps undo an earlier one");
    }

    private static List<String> zone(JsonObject state, String who, String zone) {
        List<String> out = new ArrayList<>();
        for (var x : BoardsQaTests.player(state, who).getAsJsonArray(zone)) out.add(ScriptPolicy.str(x.getAsJsonObject(), "name"));
        return out;
    }

    /** fb-0007: Mabel wears Swiftfoot Boots (hexproof) and three AI opponents hold every kind of exile. What is it that exiles her? */
    static void mabel() throws Exception {
        String lands = BoardsQaTests.many("Plains", 5) + ";" + BoardsQaTests.many("Swamp", 5);
        String[] hands = { "Path to Exile;Swords to Plowshares;Despark;Vindicate", "Winds of Abandon;Anguished Unmaking;Utter End", "Farewell", "Merciless Eviction", "Settle the Wreckage", "Vraska's Contempt;Fateful Absence;Disenchant" };
        for (String hand : hands) for (int players : new int[] { 2, 4 }) {
            List<String> lines = new ArrayList<>(List.of("p0battlefield=Mountain;Plains;Mabel, Heir to Cragflame|Id:801;Swiftfoot Boots|AttachedTo:801;Heartfire Hero;Emberheart Challenger"));
            for (int i = 1; i < players; i++) { lines.add("p" + i + "hand=" + hand); lines.add("p" + i + "battlefield=" + lands + ";Craw Wurm"); }
            AiChoiceTests.Seat a = AiChoiceTests.board(players, 1 + 2 * players, d -> BoardsQaTests.is(d, "attack") && BoardsQaTests.opt(d, "Mabel") >= 0 ? BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Mabel")) : null, lines.toArray(new String[0]));
            List<String> casts = new ArrayList<>();
            synchronized (a.log) { for (String l : a.log) if (l.startsWith("CAST") && !l.startsWith("CAST You")) casts.add(l.substring(5, Math.min(l.length(), 90))); }
            System.out.println("  MABEL against " + hand + ", " + players + " players: here " + zone(a.seen, "You", "battlefield").contains("Mabel, Heir to Cragflame") + ", exile " + zone(a.seen, "You", "exile") + ", casts " + casts);
            for (String c : casts) {   // once something hit the Boots she is fair game
                if (c.contains("-> [Swiftfoot Boots")) break;
                LiveTests.check(!c.contains("-> [Mabel"), "nobody targets Mabel in her boots: " + c);
            }
        }
    }

    /** fb-0288: Cmdr. Troi: on an opponent's turn he may cast a spell for free; the AI does. */
    static void troi() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String hand : new String[] { "Grizzly Bears;Shock;Divination", "Craw Wurm", "Serra Angel;Murder", "Shivan Dragon;Wrath of God;Forest", "Sol Ring;Rampant Growth" }) for (int players : new int[] { 2, 4 }) {
            boolean[] used = { false };
            List<String> lines = new ArrayList<>(List.of("p0battlefield=Cmdr. Troi, Outgoing Empath;Grizzly Bears"));
            for (int i = 1; i < players; i++) lines.add("p" + i + "hand=" + hand);
            AiChoiceTests.Seat a = AiChoiceTests.board(players, 4, d -> {
                if (BoardsQaTests.is(d, "target")) return BoardsQaTests.pick(d, 0);
                if (!BoardsQaTests.is(d, "priority") || used[0] || BoardsQaTests.turn(d) != 2 || !BoardsQaTests.stackEmpty(d)) return null;
                int o = BoardsQaTests.opt(d, "Troi");
                if (o < 0) return null;
                used[0] = true;
                return BoardsQaTests.pick(d, o);
            }, lines.toArray(new String[0]));
            long free = a.log.stream().filter(l -> l.startsWith("CAST ") && !l.startsWith("CAST You") && l.contains("turn 2")).count();
            System.out.println("  TROI " + hand + ", " + players + " players: used " + used[0] + ", cast on that turn " + free);
            if (used[0] && free == 0) bad.add(hand + "/" + players);
            if (!used[0]) bad.add("not used " + hand + "/" + players);
        }
        LiveTests.check(bad.isEmpty(), "the AI takes the free spell: " + bad);
    }

    /** Casts these in order on your first turn, then ends; asked = how often a question names `about`. */
    private static AiChoiceTests.Seat casts(String about, List<String> asked, String field, String hand, String... cards) throws Exception {
        int[] next = { 0 };
        return AiChoiceTests.board(2, 3, d -> {
            String prompt = ScriptPolicy.str(d, "prompt").replace('\n', ' ');
            if (BoardsQaTests.is(d, "confirm") && (prompt.contains(about) || BoardsQaTests.sourceName(d).contains(about))) { asked.add("asked"); return BoardsQaTests.pick(d, 0); }
            if (BoardsQaTests.is(d, "priority")) {
                if (BoardsQaTests.opt(d, "Cast " + about) >= 0) asked.add("CASTABLE");
                if (!BoardsQaTests.stackEmpty(d) || BoardsQaTests.turn(d) != 1 || next[0] >= cards.length) return null;
                int o = BoardsQaTests.opt(d, cards[next[0]]);
                if (o < 0) return null;
                next[0]++;
                return BoardsQaTests.pick(d, o);
            }
            if (BoardsQaTests.is(d, "number")) return null;
            for (String mine : new String[] { "Savannah Lions", about }) if (BoardsQaTests.opt(d, mine) >= 0 && !BoardsQaTests.is(d, "attack")) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, mine));
            return null;
        }, "p0battlefield=" + field, "p0hand=" + hand);
    }

    /** fb-0310, other ways to die: a board wipe, -13/-13, sacrificed as a cost, damage: back as an enchantment, never castable. */
    static void enduring() throws Exception {
        List<String> bad = new ArrayList<>();
        String lands = ";" + BoardsQaTests.many("Swamp", 6) + ";" + BoardsQaTests.many("Mountain", 6);
        for (String how : new String[] { "Damnation", "Tragic Slip", "Languish", "Village Rites", "Fleshbag Marauder", "Blasphemous Act", "Deadly Dispute" }) {
            List<String> asked = new ArrayList<>();
            AiChoiceTests.Seat a = casts("Enduring Tenacity", asked, "Enduring Tenacity" + lands, how, "Cast " + how);
            String c = "";
            for (var x : BoardsQaTests.player(a.seen, "You").getAsJsonArray("battlefield")) if ("Enduring Tenacity".equals(ScriptPolicy.str(x.getAsJsonObject(), "name"))) c = x.toString();
            boolean here = zone(a.seen, "You", "graveyard").contains(how), ok = c.contains("\"types\":[\"Enchantment\"]") && asked.isEmpty();
            System.out.println("  ENDURING by " + how + ": cast " + (here || a.cast("You", how).size() > 0) + ", " + asked + ", enchantment only " + c.contains("\"types\":[\"Enchantment\"]"));
            if (!ok && !how.equals("Tragic Slip")) bad.add(how);
        }
        LiveTests.check(bad.isEmpty(), "back as an enchantment that is no creature: " + bad);
    }

    /** fb-0286, fb-0295: Ajani and Sephiroth when several creatures die at once, or with him. */
    static void catsWipe() throws Exception {
        List<String> bad = new ArrayList<>();
        String lands = ";" + BoardsQaTests.many("Swamp", 6) + ";" + BoardsQaTests.many("Mountain", 6);
        for (String how : new String[] { "Pyroclasm", "Village Rites", "Deadly Dispute", "Goblin Bombardment", "Shock" }) {
            List<String> asked = new ArrayList<>();
            casts("Ajani", asked, "Ajani, Nacatl Pariah|Counters:P1P1=3;Savannah Lions;Savannah Lions;Goblin Bombardment" + lands, how.startsWith("Goblin") ? "" : how, how.startsWith("Goblin") ? how : "Cast " + how);
            System.out.println("  AJANI by " + how + ": " + asked);
            if (!asked.contains("asked")) bad.add("Ajani " + how);
        }
        LiveTests.check(bad.isEmpty(), "asked each time a Cat died: " + bad);
    }

    /** fb-0320: a counterspell paid by tapping creatures that Cryptolith Rite or Springleaf Drum lets tap for mana, automatically and by hand. */
    static void riteCounter() throws Exception {
        List<String> bad = new ArrayList<>();
        for (String mine : new String[] { "Cryptolith Rite;Grizzly Bears;Grizzly Bears", "Cryptolith Rite;Grizzly Bears;Island", "Springleaf Drum;Grizzly Bears;Island", "Relic of Legends;Yuriko, the Tiger's Shadow;Island" }) for (boolean byHand : new boolean[] { false, true }) {
            boolean[] cast = { false };
            List<String> stops = new ArrayList<>();
            BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
                if (BoardsQaTests.turn(d) >= 3) return BoardsQaTests.concede();
                if (BoardsQaTests.is(d, "target")) return BoardsQaTests.pick(d, 0);
                if (BoardsQaTests.opt(d, "BLUE") >= 0) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "BLUE"));
                if (!BoardsQaTests.is(d, "priority") || BoardsQaTests.stackEmpty(d)) return null;
                int tap = byHand ? BoardsQaTests.opt(d, "Tap for mana") : -1, c = BoardsQaTests.opt(d, "Cast Counterspell");
                stops.add((c >= 0 ? "castable" : "no") + (tap >= 0 ? " tap" : ""));
                if (tap >= 0) return BoardsQaTests.pick(d, tap);
                if (c >= 0 && !cast[0]) { cast[0] = true; return BoardsQaTests.pick(d, c); }
                return null;
            });
            you.smartStops = true;
            BoardsQaTests.play(BigNumberTests.board("turn=1", "activeplayer=p1", "p0life=40", "p0hand=Counterspell", "p0battlefield=" + mine, "p1life=40", "p1hand=Craw Wurm", "p1battlefield=" + BoardsQaTests.many("Forest", 7), "p0library=" + BoardsQaTests.many("Island", 9)), 40,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Opponent", null));
            boolean worked = zone(you.lastState, "Opponent", "graveyard").contains("Craw Wurm");
            System.out.println("  RITE " + mine + ", by hand " + byHand + ": " + stops + ", countered " + worked);
            if (!worked) bad.add(mine + "/" + byHand);
        }
        LiveTests.check(bad.isEmpty(), "the Counterspell is cast: " + bad);
    }

    /** fb-0283: with anything to do in main phase 1 the turn stops there, before the attack, whatever it is. */
    static void mainStop() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] boards = { { "Forest", "Grizzly Bears" }, { "Grizzly Bears", "Forest;Forest" }, { "Divination", "Island;Island;Island;Grizzly Bears" }, { "", "Thraben Inspector;Forest;Forest;Forest;Sakura-Tribe Elder;Whisper, Blood Liturgist|Id:5;Swamp" },
            { "", "Mazemind Tome;Island;Island;Grizzly Bears" }, { "Shock", "Mountain;Grizzly Bears" }, { "Counterspell", "Island;Island;Grizzly Bears" }, { "", "Forest;Grizzly Bears" } };
        for (String[] b : boards) for (boolean auto : new boolean[] { true, false }) {
            List<String> stops = new ArrayList<>();
            HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':" + auto + "}", d -> {
                if (BoardsQaTests.turn(d) >= 4) return BoardsQaTests.concede();
                if (BoardsQaTests.turn(d) == 3) stops.add(BoardsQaTests.phase(d) + (BoardsQaTests.is(d, "priority") ? "" : ":" + ScriptPolicy.str(d, "kind")));
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "p0hand=" + b[0], "p0battlefield=" + b[1], "p0library=" + BoardsQaTests.many("Wastes", 9)), null, forge.game.GameType.Constructed, 4, you, HuntStopsTests.bot());
            System.out.println("  MAIN hand " + b[0] + " | field " + b[1] + ", auto end " + auto + ": " + stops);
            if (stops.isEmpty() || !stops.get(0).equals("MAIN1")) bad.add(b[0] + " | " + b[1] + " " + auto + " " + stops);
        }
        LiveTests.check(bad.isEmpty(), "a stop in main phase 1 first (a Wastes is drawn each turn): " + bad);
    }

    /**
     * fb-0340: Urza's Saga's chapter III on the stack, and only its mana is of use (the Construct ability can't be paid): you are asked,
     * and the mana is there to cast with afterwards. Not asked when nothing needs that mana.
     */
    static void sagaMana() throws Exception {
        String tap = "Last chance to tap Urza's Saga";
        String[][] boards = {   // hand, other permanents, asked?
            { "Grizzly Bears", "Forest", "yes" }, { "", "Forest", "no" }, { "Grizzly Bears", "Forest;Forest;Forest;Forest", "construct" }, { "Shivan Dragon", "Mountain", "no" }, { "Elvish Mystic", "Forest", "no" },
            { "Elvish Mystic;Sol Ring", "Forest", "yes" }, { "Elvish Mystic;Llanowar Elves", "Forest", "no" } };
        List<String> bad = new ArrayList<>();
        for (String[] b : boards) {
            boolean[] cast = { false };
            HuntStopsTests.Seat you = new HuntStopsTests.Seat("{'autoEndTurn':true}", d -> {
                if (BoardsQaTests.turn(d) >= 6) return BoardsQaTests.concede();
                if (BoardsQaTests.turn(d) < 5 || !BoardsQaTests.is(d, "priority")) return null;
                if (ScriptPolicy.str(d, "stop").startsWith(tap)) return BoardsQaTests.pick(d, BoardsQaTests.opt(d, "Urza's Saga"));
                int o = b[2].equals("yes") && BoardsQaTests.stackEmpty(d) ? BoardsQaTests.opt(d, "Cast " + b[0].split(";")[0]) : -1;
                if (o >= 0 && !cast[0]) { cast[0] = true; return BoardsQaTests.pick(d, o); }
                return null;
            });
            HuntStopsTests.go(HuntStopsTests.board(2, "activephase=UPKEEP", "p0hand=" + b[0], "p0battlefield=Urza's Saga;" + b[1], "p0library=" + BoardsQaTests.many("Island", 9)),
                    null, forge.game.GameType.Constructed, 6, you, HuntStopsTests.bot());
            long asked = you.asks.stream().filter(a -> a.contains(tap)).count();
            System.out.println("  SAGA hand " + b[0] + " | " + b[1] + ": " + you.asks.stream().filter(a -> a.startsWith("T5")).toList());
            if (asked != (b[2].equals("yes") ? 1 : 0)) bad.add(b[0] + " | " + b[1] + " asked " + asked + " times");
            if (b[2].equals("construct") && you.asks.stream().noneMatch(a -> a.contains("Last chance to use Urza's Saga"))) bad.add("the Construct stop is gone");
            if (b[2].equals("yes") && !cast[0]) bad.add(b[0] + ": not cast afterwards");
        }
        LiveTests.check(bad.isEmpty(), "asked to tap the Saga for mana only when that mana is of use: " + bad);
    }

    /** fb-0346: the AI doesn't draw a pile of cards while an opponent's Notion Thief (or its like) takes them; without one it still does. */
    static void thief() throws Exception {
        List<String> bad = new ArrayList<>();
        String lands = "p1battlefield=" + BoardsQaTests.many("Plains", 3) + ";" + BoardsQaTests.many("Island", 3) + ";" + BoardsQaTests.many("Swamp", 2) + ";" + BoardsQaTests.many("Mountain", 2);
        for (String card : new String[] { "Sphinx's Revelation", "Night's Whisper", "Divination", "Sign in Blood", "Wheel of Fortune", "Mulldrifter" })
            for (String theirs : new String[] { "", "Notion Thief", "Hullbreacher" }) {
                AiChoiceTests.Seat a = AiChoiceTests.board(2, 5, null, "p1hand=" + card, lands, "p1life=38", "p0battlefield=Wastes" + (theirs.isEmpty() ? "" : ";" + theirs));
                boolean cast = !a.cast("Opponent", card).isEmpty();
                System.out.println("  THIEF " + card + " against " + (theirs.isEmpty() ? "nothing" : theirs) + ": " + (cast ? "cast" : "not cast"));
                boolean creature = card.equals("Mulldrifter");   // a body comes with it: only that it is still cast without a thief
                if (theirs.isEmpty() && !cast || !theirs.isEmpty() && cast && !creature) bad.add(card + " / " + theirs);
            }
        LiveTests.check(bad.isEmpty(), "draws for itself, never for an opponent's thief; not so: " + bad);
    }

    /** fb-0347: Jace, Multiverse Architect is used in the turn he comes, with few and with many cards in hand. */
    static void jaceUsed() throws Exception {
        List<String> bad = new ArrayList<>();
        for (int others : new int[] { 0, 3, 5, 6 }) {
            AiChoiceTests.Seat a = AiChoiceTests.board(2, 3, null, "p1hand=Jace, Multiverse Architect" + (others == 0 ? "" : ";" + BoardsQaTests.many("Colossal Dreadmaw", others)),
                    "p1battlefield=Plains;Island;Swamp;Mountain;Wastes", "p0battlefield=Wastes");
            int n = a.cast("Opponent", "Jace, Multiverse").size();
            System.out.println("  JACE with " + others + " other cards: " + (n == 0 ? "not cast" : n == 1 ? "cast, not used" : "cast and used"));
            if (n < 2) bad.add(others + " other cards: " + n);
        }
        LiveTests.check(bad.isEmpty(), "Jace is cast and uses an ability the same turn; not so: " + bad);
    }

    /** What the Opponent taps and attacks in each turn, for jacePaid. */
    public static final class Taxes {
        final forge.game.Game game;
        final java.util.Set<Integer> paid = new java.util.TreeSet<>(), atJace = new java.util.TreeSet<>(), attacked = new java.util.TreeSet<>();
        Taxes(forge.game.Game game) { this.game = game; }
        @com.google.common.eventbus.Subscribe
        public synchronized void on(forge.game.event.GameEvent e) {
            int turn = game.getPhaseHandler().getTurn();
            if (e instanceof forge.game.event.GameEventCardTapped t && t.tapped() && String.valueOf(t.card()).startsWith("Wastes")) paid.add(turn);
            if (e instanceof forge.game.event.GameEventAttackersDeclared d && String.valueOf(d.player()).equals("Opponent"))
                d.attackersMap().asMap().forEach((who, with) -> { if (!with.isEmpty()) { attacked.add(turn); if (String.valueOf(who).startsWith("Jace")) atJace.add(turn); } });
        }
    }

    /** fb-0347: {2} for the right to attack Jace is only paid by an AI that then attacks him. */
    static void jacePaid() throws Exception {
        List<String> bad = new ArrayList<>();
        int hits = 0, others = 0;
        String[][] boards = {   // your life, your creatures, Third's life, Third's creatures beside Jace, the Opponent's creatures
            { "8", "", "30", ";Wall of Stone;Wall of Stone", "Hill Giant;Hill Giant" }, { "3", "", "30", "", "Craw Wurm" }, { "12", "", "30", ";Wall of Stone", "Hill Giant;Craw Wurm;Grizzly Bears" },
            { "30", ";Wall of Stone;Wall of Stone;Wall of Stone", "8", "", "Hill Giant;Hill Giant" }, { "30", ";Wall of Stone", "30", ";Wall of Stone", "Grizzly Bears" } };
        for (String[] b : boards) {
            Taxes[] x = { null };
            AiChoiceTests.ask = g -> { x[0] = new Taxes(g); g.subscribeToEvents(x[0]); };
            AiChoiceTests.board(3, 9, null, "p0hand=Forest", "p1battlefield=Wastes;Wastes;" + b[4], "p0life=" + b[0], "p0battlefield=Forest" + b[1],
                    "p2life=" + b[2], "p2battlefield=Jace, Multiverse Architect|Counters:LOYALTY=4" + b[3]);
            LiveTests.check(x[0] != null, "the board was watched");
            System.out.println("  JACE TAX " + String.join(" | ", b) + ": paid in turns " + x[0].paid + ", attacked him in " + x[0].atJace + ", attacked in " + x[0].attacked);
            hits += x[0].atJace.size();
            others += x[0].attacked.size() - x[0].atJace.size();
            if (!x[0].paid.equals(x[0].atJace)) bad.add(String.join(" | ", b) + ": paid " + x[0].paid + ", attacked him " + x[0].atJace);
        }
        LiveTests.check(hits > 0 && others > 0, "the AI attacks Jace on some turns (" + hits + ") and somebody else on others (" + others + ")");
        LiveTests.check(bad.isEmpty(), "pays only for an attack on Jace; not so: " + bad);
    }

    /** fb-0351: Felix Five-Boots has ward {2}: the AI pays it for its first removal, and doesn't answer the ward with a second removal for him. */
    static void ward() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] boards = {   // the AI's hand, what it has beside The Wanderer or lands
            { "Swords to Plowshares", "The Wanderer|Counters:LOYALTY=5;Hill Giant;" + BoardsQaTests.many("Plains", 2) }, { "Swords to Plowshares", "The Wanderer|Counters:LOYALTY=5;" + BoardsQaTests.many("Plains", 1) },
            { "Swords to Plowshares;Path to Exile", "The Wanderer|Counters:LOYALTY=5;" + BoardsQaTests.many("Plains", 5) }, { "Swords to Plowshares;Path to Exile", BoardsQaTests.many("Plains", 9) } };
        for (int players : new int[] { 2, 4 }) for (String[] b : boards) {
            AiChoiceTests.Seat a = AiChoiceTests.board(players, 3, null, "p1hand=" + b[0], "p1battlefield=" + b[1], "p0battlefield=Wastes;Felix Five-Boots", "p1life=40");
            List<String> aimed = new ArrayList<>(a.cast("Opponent", ""));
            aimed.removeIf(c -> !c.contains("-> [Felix"));
            boolean gone = a.on("You", "Felix Five-Boots") == 0;
            System.out.println("  WARD " + players + " players, " + b[0] + " | " + b[1] + ": " + aimed + ", Felix " + (gone ? "gone" : "stays"));
            if (aimed.size() != 1 || !gone) bad.add(players + " players, " + b[0] + " | " + b[1]);
        }
        LiveTests.check(bad.isEmpty(), "one removal for one creature, with its ward paid; not so: " + bad);
    }

    /** fb-0352: a ninja in hand waits for the unblocked attacker when the mana is there for ninjutsu (worked before; the reported one was most likely the commander, cast from the command zone). */
    static void ninja() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] boards = {   // the ninja, its lands, the attacker, your creatures, "swap" (ninjutsu), "cast" or "any"
            { "Nashi, Moon Sage's Scion", "4", "Baleful Strix", "Hill Giant", "swap" }, { "Nashi, Moon Sage's Scion", "6", "Baleful Strix", "Hill Giant", "swap" },
            { "Nashi, Moon Sage's Scion", "2", "Baleful Strix", "Hill Giant", "cast" }, { "Nashi, Moon Sage's Scion", "4", "", "Hill Giant", "cast" },
            { "Okiba-Gang Shinobi", "4", "Baleful Strix", "Hill Giant", "swap" }, { "Okiba-Gang Shinobi", "5", "Baleful Strix", "Hill Giant", "swap" },
            { "Okiba-Gang Shinobi", "5", "Grizzly Bears", "Wall of Stone;Wall of Stone", "cast" } };
        for (String[] b : boards) {
            AiChoiceTests.Seat a = AiChoiceTests.board(2, 3, null, "p1hand=" + b[0], "p1battlefield=" + BoardsQaTests.many("Swamp", Integer.parseInt(b[1])) + (b[2].isEmpty() ? "" : ";" + b[2]),
                    "p0battlefield=Wastes;" + b[3]);
            List<String> c = a.cast("Opponent", b[0]);
            String how = c.isEmpty() ? "nothing" : c.get(0).contains("COMBAT") ? "swap" : "cast";
            System.out.println("  NINJA " + String.join(" | ", b) + ": " + how + " " + c);
            if (!how.equals(b[4])) bad.add(String.join(" | ", b) + ": " + how);
        }
        LiveTests.check(bad.isEmpty(), "ninjutsu for the unblocked attacker, the full price only without one; not so: " + bad);
    }

    /** fb-0398: one Ouroboroid trigger, twelve creatures, two (or three) effects that change the counters: the order is asked once and holds for all. */
    static void effectsOrderOnce() throws Exception {
        String[][] cases = {   // your effects, the order you give, the size of each Grizzly Bears after one Ouroboroid trigger (one counter before the effects)
            { "Hardened Scales;Branching Evolution", "Hardened Scales;Branching Evolution", "6/6" },
            { "Hardened Scales;Branching Evolution", "Branching Evolution;Hardened Scales", "5/5" },
            { "Hardened Scales;Branching Evolution;Doubling Season", "Branching Evolution;Hardened Scales;Doubling Season", "8/8" } };
        for (String[] c : cases) {
            List<String> asked = new ArrayList<>();
            java.util.Map<String, Integer> sizes = new java.util.TreeMap<>();
            BoardsQaTests.Bot you = new BoardsQaTests.Bot(d -> {
                if (BoardsQaTests.is(d, "order")) {
                    asked.add(ScriptPolicy.str(d, "prompt") + " min " + d.get("min") + " of " + d.getAsJsonArray("options").size());
                    List<Integer> ids = new ArrayList<>();
                    for (String n : c[1].split(";")) { int o = BoardsQaTests.opt(d, n); if (o >= 0) ids.add(o); }
                    return BoardsQaTests.pick(d, ids.stream().mapToInt(Integer::intValue).toArray());
                }
                if (!BoardsQaTests.is(d, "priority") || !BoardsQaTests.stackEmpty(d) || asked.isEmpty()) return null;
                for (var e : BoardsQaTests.player(d.getAsJsonObject("state"), "You").getAsJsonArray("battlefield"))
                    if (ScriptPolicy.str(e.getAsJsonObject(), "name").equals("Grizzly Bears")) sizes.merge(e.getAsJsonObject().get("power").getAsString() + "/" + e.getAsJsonObject().get("toughness").getAsString(), 1, Integer::sum);
                return BoardsQaTests.concede();
            });
            BoardsQaTests.play(BigNumberTests.board("p0life=20", "p1life=20", "p1battlefield=Island", "p0battlefield=Forest;Ouroboroid;" + c[0] + ";" + BoardsQaTests.many("Grizzly Bears", 12)), 60,
                    new BoardsQaTests.S("You", you), new BoardsQaTests.S("Ann", null));
            System.out.println("  " + c[1] + ": asked " + asked.size() + " " + new java.util.LinkedHashSet<>(asked) + ", Bears " + sizes);
            LiveTests.check(sizes.toString().equals("{" + c[2] + "=12}"), "your order for all twelve: " + sizes);
            LiveTests.check(asked.size() == 1, "asked once for the whole trigger, not " + asked.size() + " times");
        }
    }

    /** fb-0357: Blasphemous Act (and Wrath of God) is kept while there are only a few small creatures, and still cast against real threats. */
    static void smallWipe() throws Exception {
        List<String> bad = new ArrayList<>();
        String[][] boards = {   // yours, the AI's, Third's, Fourth's creatures, your life, the AI's life, cast?
            { "Elvish Mystic;Grizzly Bears;Elvish Mystic", "Goblin Piker", "Hill Giant;Elvish Mystic", "Elvish Mystic", "29", "40", "no" },
            { "Elvish Mystic;Grizzly Bears;Elvish Mystic", "", "Hill Giant;Elvish Mystic", "Elvish Mystic", "29", "40", "no" },
            { "Craw Wurm;Craw Wurm;Hill Giant", "Goblin Piker", "Craw Wurm", "Elvish Mystic", "29", "40", "yes" },
            { "Grizzly Bears;Grizzly Bears;Grizzly Bears;Grizzly Bears;Grizzly Bears;Grizzly Bears;Grizzly Bears", "", "Hill Giant", "Elvish Mystic", "29", "40", "yes" },
            { "Grizzly Bears;Grizzly Bears;Grizzly Bears", "", "Hill Giant", "", "29", "7", "yes" } };
        for (String wipe : new String[] { "Blasphemous Act", "Wrath of God" }) for (String[] b : boards) {
            AiChoiceTests.Seat a = AiChoiceTests.board(4, 3, null, "p1hand=" + wipe, "p1battlefield=" + BoardsQaTests.many(wipe.startsWith("W") ? "Plains" : "Mountain", 9) + (b[1].isEmpty() ? "" : ";" + b[1]),
                    "p0battlefield=Wastes;" + b[0], "p2battlefield=Wastes;" + b[2], "p3battlefield=Wastes" + (b[3].isEmpty() ? "" : ";" + b[3]), "p0life=" + b[4], "p1life=" + b[5], "p2life=39", "p3life=39");
            boolean cast = a.cast("Opponent", wipe).stream().anyMatch(c -> c.contains("@ turn 2 "));   // (four AIs play on for a while)
            System.out.println("  WIPE " + wipe + ": " + String.join(" | ", b) + ": " + (cast ? "cast" : "kept"));
            if (b[6].equals("yes") && !cast || b[6].equals("no") && cast) bad.add(wipe + ": " + String.join(" | ", b));
        }
        LiveTests.check(bad.isEmpty(), "a big wipe only for a board that is worth it; not so: " + bad);
    }
}
