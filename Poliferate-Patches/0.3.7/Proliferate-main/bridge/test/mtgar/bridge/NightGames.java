// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.PrintStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

import com.google.common.eventbus.Subscribe;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import forge.ai.ComputerUtilCard;
import forge.ai.ComputerUtilCombat;
import forge.ai.ComputerUtilMana;
import forge.ai.SmartAi;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameEntity;
import forge.game.GameLogEntry;
import forge.game.GameObject;
import forge.game.GameType;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.event.*;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbility;
import forge.game.spellability.SpellAbilityStackInstance;
import forge.game.spellability.TargetChoices;
import forge.game.zone.ZoneType;

/**
 * The PC plays whole games by itself (AI in every seat) and writes down what happened, for tools/night-judge.py.
 *
 *   java -cp build;forge.jar mtgar.bridge.NightGames <folder> <first> <games> <minutes> [own decks folder]
 *
 * Game i = format, decks, AI style and seed, all from i alone (see plan). For each: g<i>.log (the game's log and what the
 * engine printed) and g<i>.jsonl (one line per event; the last one, "end", is only there when the game is done, so a run can
 * be stopped and taken up again). ONE game at a time per process.
 */
public class NightGames {
    static final String[] NAMES = { "P1", "P2", "P3", "P4" };

    record Plan(String kind, int seats, String style, boolean strong) {}

    static Plan plan(int i) {
        if (Boolean.getBoolean("night.allOwn")) return new Plan("own", 4, "", false);   // every deck from the folder
        return switch (i % 10) {
            case 0, 5 -> new Plan("commander", 4, "", false);
            case 1 -> new Plan("commander", 4, "Hard", false);
            case 2 -> new Plan("constructed", 2, "", false);
            case 3 -> new Plan("commander", 4, "", true);
            case 4 -> new Plan("commander", 2, "", false);
            case 6 -> new Plan("own", 4, "", false);
            case 7 -> new Plan("commander", 4, "Cautious", false);
            case 8 -> new Plan("constructed", 2, "Hardest", true);
            default -> new Plan("commander", 4, "Reckless", false);
        };
    }

    public static void main(String[] args) throws Exception {
        Path dir = Path.of(args[0]);
        Files.createDirectories(dir);
        int first = Integer.parseInt(args[1]), games = Integer.parseInt(args[2]);
        int step = Integer.getInteger("night.step", 1);
        long end = System.currentTimeMillis() + (long) (Double.parseDouble(args[3]) * 60_000);
        File own = args.length > 4 ? new File(args[4]) : null;
        LiveGame.initForge();
        List<String> precons = new ArrayList<>(LiveGame.preconNames());
        Collections.sort(precons);
        List<File> sixty = new ArrayList<>();
        File[] q = new File("res/quest/precons").listFiles((d, n) -> n.endsWith(".dck"));
        if (q != null) sixty.addAll(List.of(q));
        Collections.sort(sixty);
        List<File> mine = new ArrayList<>();
        if (own != null) for (File f : own.listFiles()) mine.add(f);
        Collections.sort(mine);
        for (int i = first; i < first + games * step; i += step) {
            Path ev = dir.resolve("g" + i + ".jsonl");
            if (Files.exists(ev) && tail(ev).contains("\"e\":\"end\"")) continue;
            if (System.currentTimeMillis() > end) { System.out.println("TIME UP at " + i); System.exit(0); }
            if (Files.exists(dir.resolve("STOP"))) { System.out.println("STOPPED at " + i); System.exit(0); }
            one(i, dir, precons, sixty, mine);
        }
        System.out.println("ALL DONE");
        System.exit(0);
    }

    static String tail(Path p) throws Exception {
        List<String> l = Files.readAllLines(p);
        return l.isEmpty() ? "" : l.get(l.size() - 1);
    }

    static void one(int i, Path dir, List<String> precons, List<File> sixty, List<File> mine) throws Exception {
        Plan plan = plan(i);
        Random rnd = new Random(77_001L + 7919L * i);
        List<Deck> decks = new ArrayList<>();
        List<String> names = new ArrayList<>();
        boolean constructed = plan.kind().equals("constructed");
        while (decks.size() < plan.seats()) {
            if (constructed) {
                File f = sixty.get(rnd.nextInt(sixty.size()));
                Deck d = forge.deck.io.DeckSerializer.fromFile(f);
                if (d == null || d.getMain().countAll() < 40) continue;
                decks.add(d); names.add(f.getName().replace(".dck", ""));
            } else if (plan.kind().equals("own") && !mine.isEmpty() && (decks.size() < 2 || Boolean.getBoolean("night.allOwn"))) {
                File f = mine.get((Boolean.getBoolean("night.allOwn") ? i * 3 + decks.size() * 7 : i / 10 + decks.size()) % mine.size());
                Deck d;
                if (f.getName().endsWith(".dck")) d = forge.deck.io.DeckSerializer.fromFile(f);
                else {
                    DeckImport.Result r = DeckImport.read(f, true);
                    if (!r.ok()) throw new IllegalStateException(f + ": " + r.problems());
                    d = r.deck();
                }
                decks.add(d); names.add(f.getName());
            } else {
                String n = precons.get(rnd.nextInt(precons.size()));
                if (names.contains(n)) continue;
                decks.add(forge.deck.io.DeckSerializer.fromFile(LiveGame.precon(n))); names.add(n);
            }
        }
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        PrintStream oldErr = System.err;
        System.setErr(new PrintStream(err, true, StandardCharsets.UTF_8));
        long t0 = System.nanoTime();
        try (PrintWriter w = new PrintWriter(Files.newBufferedWriter(dir.resolve("g" + i + ".jsonl")))) {
            Watch watch = new Watch(w, err);
            JsonObject o = new JsonObject();
            o.addProperty("e", "start"); o.addProperty("game", i); o.addProperty("seed", 90_000L + i);
            o.addProperty("kind", plan.kind()); o.addProperty("style", plan.style()); o.addProperty("strong", plan.strong());
            JsonArray da = new JsonArray(); names.forEach(da::add); o.add("decks", da);
            w.println(o);
            List<LiveGame.Seat> seats = new ArrayList<>();
            Map<String, String> styles = new HashMap<>();
            for (int s = 0; s < decks.size(); s++) {
                seats.add(LiveGame.Seat.ai(NAMES[s], decks.get(s)));
                if (!plan.style().isEmpty()) styles.put(NAMES[s], plan.style());
            }
            SmartAi.test = (p, piece) -> {   // only to get hold of the game: from the second question on the app's own setting
                if (watch.see(p.getGame())) SmartAi.test = null;
                return !piece.equals(SmartAi.TARGET) && !piece.equals(SmartAi.BLOCK_TRADE);
            };
            JsonObject z = new JsonObject();
            z.addProperty("e", "end");
            try {
                int rounds = plan.seats() == 2 ? 60 : 160;
                JsonObject r = LiveGame.play(null, seats, 90_000L + i, null, constructed ? GameType.Constructed : GameType.Commander, rounds,
                        Integer.getInteger("night.maxSeconds", 200), new Shortcuts.Options(false, false, plan.strong() ? 5 : 0, plan.strong()),
                        styles.isEmpty() ? AiStyles.Setup.NONE : new AiStyles.Setup(styles, 0, true));
                for (String k : List.of("winner", "turns", "timedOut", "turnCapReached", "stoppedBy", "eliminated")) if (r.has(k)) z.add(k, r.get(k));
            } catch (Throwable e) {
                java.io.StringWriter sw = new java.io.StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                z.addProperty("exception", sw.toString().substring(0, Math.min(3000, sw.toString().length())));
            }
            SmartAi.test = null;
            z.addProperty("ms", (System.nanoTime() - t0) / 1_000_000);
            z.addProperty("judgeMs", watch.spent / 1_000_000);
            z.addProperty("judgeErrors", watch.faults);
            if (watch.lastFault != null) z.addProperty("judgeError", watch.lastFault);
            synchronized (watch) { watch.closed = true; w.println(z); }
            StringBuilder sb = new StringBuilder();
            if (watch.game != null) for (GameLogEntry g : watch.game.getGameLog().getAllEntries()) sb.append(g.type()).append(": ").append(g.message()).append('\n');
            sb.append("\n===== printed\n").append(err.toString(StandardCharsets.UTF_8));
            Files.writeString(dir.resolve("g" + i + ".log"), sb.toString());
            System.out.println("g" + i + " " + plan + " winner " + z.get("winner") + " turns " + z.get("turns") + " " + z.get("ms") + " ms (watching " + watch.spent / 1_000_000 + ")" + (z.has("exception") ? " EXCEPTION" : ""));
        } finally {
            System.setErr(oldErr);
        }
    }

    /** Writes the event lines. Runs on the game's thread, reads only. */
    public static final class Watch {
        final PrintWriter w;
        final ByteArrayOutputStream err;
        volatile Game game;
        volatile boolean closed;
        long spent, last = System.nanoTime();
        int faults, fx, stat, errAt;
        String lastFault, lastWhat = "";
        Map<String, int[]> before = new HashMap<>();   // life, board, hand of each player just before something resolves
        final Set<String> attackedLethal = new HashSet<>();

        Watch(PrintWriter w, ByteArrayOutputStream err) { this.w = w; this.err = err; }

        boolean see(Game g) {
            if (game == null && g != null) { game = g; g.subscribeToEvents(this); }
            return game != null;
        }

        interface Body { void run() throws Exception; }

        synchronized void safely(String what, Body b) {
            if (closed) return;
            long t = System.nanoTime();
            if (t - last > 3_000_000_000L) { JsonObject o = line("slow"); o.addProperty("ms", (t - last) / 1_000_000); o.addProperty("after", lastWhat); w.println(o); }
            try { b.run(); } catch (Throwable e) {
                faults++;
                StackTraceElement[] st = e.getStackTrace();
                lastFault = what + ": " + e + (st.length > 0 ? " at " + st[0] : "");
            }
            int size = err.size();
            if (size > errAt) {   // the engine printed something: where in the game
                String s = err.toString(StandardCharsets.UTF_8);
                JsonObject o = line("err");
                String part = s.length() > errAt ? s.substring(Math.min(errAt, s.length())) : "";
                o.addProperty("text", part.length() > 700 ? part.substring(0, 700) : part);
                errAt = size;
                w.println(o);
            }
            last = System.nanoTime();
            lastWhat = what;
            spent += last - t;
        }

        JsonObject line(String e) {
            JsonObject o = new JsonObject();
            o.addProperty("e", e);
            o.addProperty("t", game.getPhaseHandler().getTurn());
            PhaseType ph = game.getPhaseHandler().getPhase();
            o.addProperty("ph", ph == null ? "" : ph.name());
            Player ap = game.getPhaseHandler().getPlayerTurn();
            o.addProperty("ap", ap == null ? "" : ap.getName());
            return o;
        }

        static String id(Card c) { return c.getName() + "#" + c.getId(); }

        static int board(Player p) { return AiDuel.Watch.board(p); }

        static JsonObject creature(Card c) {
            JsonObject o = new JsonObject();
            o.addProperty("c", id(c)); o.addProperty("p", c.getNetPower()); o.addProperty("d", c.getNetToughness());
            o.addProperty("v", ComputerUtilCard.evaluateCreature(c));
            if (c.isToken()) o.addProperty("tok", true);
            return o;
        }

        JsonArray players() {
            JsonArray a = new JsonArray();
            for (Player p : game.getPlayers()) {
                JsonObject o = new JsonObject();
                int pow = 0, n = 0, un = 0;
                for (Card c : p.getCreaturesInPlay()) { n++; if (!c.isTapped()) un++; pow += Math.max(0, c.getNetCombatDamage()); }
                o.addProperty("n", p.getName()); o.addProperty("life", p.getLife()); o.addProperty("hand", p.getCardsIn(ZoneType.Hand).size());
                o.addProperty("lands", p.getLandsInPlay().size()); o.addProperty("board", board(p));
                o.addProperty("cr", n); o.addProperty("untapped", un); o.addProperty("pow", pow);
                a.add(o);
            }
            return a;
        }

        Map<String, int[]> values() {
            Map<String, int[]> m = new HashMap<>();
            for (Player p : game.getPlayers()) m.put(p.getName(), new int[] { p.getLife(), board(p), p.getCardsIn(ZoneType.Hand).size(), p.getCardsIn(ZoneType.Library).size() });
            return m;
        }

        Player of(PlayerView v) { if (v != null) for (Player p : game.getRegisteredPlayers()) if (p.getId() == v.getId()) return p; return null; }

        @Subscribe public void turn(GameEventTurnBegan e) { safely("turn", () -> { fx = stat = 0; attackedLethal.clear(); JsonObject o = line("turn"); o.add("pl", players()); w.println(o); }); }

        @Subscribe public void priority(GameEventPlayerPriority e) { safely("priority", () -> { fx = stat = 0; if (!game.getStack().isEmpty()) before = values(); }); }

        static String describe(SpellAbility sa) {
            StringBuilder b = new StringBuilder();
            for (SpellAbility s = sa; s != null; s = s.getSubAbility()) b.append(b.length() > 0 ? "+" : "").append(s.getApi() == null ? "Permanent" : s.getApi().name());
            return b.toString();
        }

        @Subscribe public void cast(GameEventSpellAbilityCast e) { safely("cast", () -> {
            SpellAbilityStackInstance si = game.getStack().isEmpty() ? null : game.getStack().peek();
            if (si == null) return;
            SpellAbility sa = si.getSpellAbility();
            Card h = sa.getHostCard();
            JsonObject o = line("cast");
            o.addProperty("p", sa.getActivatingPlayer().getName());
            o.addProperty("c", id(h));
            o.addProperty("k", sa.isTrigger() ? "trig" : sa.isSpell() ? "spell" : "act");
            o.addProperty("api", describe(sa));
            if (sa.isCopied()) o.addProperty("copy", true);
            if (sa.getPayCosts() != null && sa.getPayCosts().hasManaCost()) o.addProperty("cost", sa.getPayCosts().getTotalMana().getCMC());
            if (h.isCreature()) o.addProperty("isCr", true);
            o.addProperty("text", cut(sa.getStackDescription(), 160));
            JsonArray t = new JsonArray();
            for (SpellAbility s = sa; s != null; s = s.getSubAbility()) {
                TargetChoices tc = s.usesTargeting() ? s.getTargets() : null;
                if (tc == null) continue;
                for (GameObject g : tc) {
                    JsonObject x = new JsonObject();
                    x.addProperty("api", s.getApi() == null ? "" : s.getApi().name());
                    for (String k : List.of("NumAtt", "NumDef", "KW", "Destination", "NumDmg", "CounterType", "AILogic", "IsCurse", "Mandatory")) if (s.hasParam(k)) x.addProperty(k, s.getParam(k));
                    if (h.isAura() && s.getApi() == ApiType.Attach) x.addProperty("attachLogic", s.getParamOrDefault("AILogic", ""));
                    if (g instanceof Card c) {
                        x.addProperty("c", id(c)); x.addProperty("own", c.getController().getName()); x.addProperty("owner", c.getOwner().getName());
                        if (c.getZone() != null) x.addProperty("zone", c.getZone().getZoneType().name());
                        x.addProperty("type", c.isCreature() ? "creature" : c.isLand() ? "land" : c.getType().toString());
                        if (c.isCreature() && c.isInPlay()) x.addProperty("v", ComputerUtilCard.evaluateCreature(c));
                        x.addProperty("cmc", c.getCMC());
                        if (c.isToken()) x.addProperty("tok", true);
                    } else if (g instanceof Player p) { x.addProperty("pl", p.getName()); x.addProperty("life", p.getLife()); }
                    else if (g instanceof SpellAbility q) { x.addProperty("sa", id(q.getHostCard())); x.addProperty("own", q.getActivatingPlayer().getName()); x.addProperty("cmc", q.getHostCard().getCMC()); }
                    t.add(x);
                }
            }
            if (t.size() > 0) o.add("tg", t);
            w.println(o);
            before = values();
            fx = stat = 0;
        }); }

        static String cut(String s, int n) { s = s == null ? "" : s.replace('\n', ' '); return s.length() > n ? s.substring(0, n) : s; }

        @Subscribe public void resolved(GameEventSpellResolved e) { safely("resolve", () -> {
            SpellAbility sa = null;   // what it did may already lie on top of it
            for (SpellAbilityStackInstance si : game.getStack()) if (si.getSpellAbility().getId() == e.spell().getId()) sa = si.getSpellAbility();
            if (sa == null) return;
            JsonObject o = line("res");
            o.addProperty("p", sa.getActivatingPlayer().getName());
            o.addProperty("c", id(sa.getHostCard()));
            o.addProperty("k", sa.isTrigger() ? "trig" : sa.isSpell() ? "spell" : "act");
            o.addProperty("api", describe(sa));
            if (e.hasFizzled()) o.addProperty("fizzled", true);
            o.addProperty("fx", fx); o.addProperty("st", stat);
            if (fx == 0) {
                o.addProperty("text", cut(e.stackDescription(), 160));
                if (sa.isTrigger() && sa.getTrigger() != null && sa.getTrigger().hasParam("OptionalDecider")) o.addProperty("opt", true);
            }
            Map<String, int[]> now = values();
            JsonObject d = new JsonObject();
            for (var x : now.entrySet()) {
                int[] b = before.get(x.getKey()), n = x.getValue();
                if (b == null) continue;
                if (n[0] != b[0] || Math.abs(n[1] - b[1]) > 20 || n[2] != b[2]) d.addProperty(x.getKey(), (n[0] - b[0]) + "," + (n[1] - b[1]) + "," + (n[2] - b[2]) + "," + n[0] + "," + b[1]);
            }
            if (d.size() > 0) o.add("dv", d);
            if (sa.isSpell() && !e.hasFizzled()) {   // who could have countered it
                JsonArray could = new JsonArray();
                for (Player p : game.getPlayers()) if (p.isOpponentOf(sa.getActivatingPlayer())) for (Card c : p.getCardsIn(ZoneType.Hand)) for (SpellAbility s : c.getSpellAbilities()) {
                    if (s.getApi() != ApiType.Counter || !s.isSpell()) continue;
                    s.setActivatingPlayer(p);
                    if (s.usesTargeting() && s.canTargetSpellAbility(sa) && ComputerUtilMana.canPayManaCost(s, p, 0, false)) could.add(p.getName() + ":" + id(c));
                }
                if (could.size() > 0) { o.add("could", could); o.addProperty("cmc", sa.getHostCard().getCMC()); }
            }
            w.println(o);
            fx = stat = 0;
            before = now;
        }); }

        @Subscribe public void phase(GameEventTurnPhase e) { safely("phase " + e.phase(), () -> {
            Player p = game.getPhaseHandler().getPlayerTurn();
            if (p == null || p.hasLost()) return;
            if (e.phase() == PhaseType.COMBAT_BEGIN) {
                for (Player opp : p.getOpponents()) {
                    int[] r = sure(p, opp);
                    if (r[0] >= opp.getLife() && opp.getLife() > 0 && !opp.cantLoseForZeroOrLessLife()) {
                        JsonObject o = line("lethal");
                        o.addProperty("p", p.getName()); o.addProperty("on", opp.getName()); o.addProperty("sure", r[0]); o.addProperty("life", opp.getLife());
                        o.addProperty("attackers", r[1]); o.addProperty("blockers", r[2]);
                        w.println(o);
                    }
                }
            } else if (e.phase() == PhaseType.END_OF_TURN) {
                JsonObject o = line("eot");
                o.addProperty("mana", ComputerUtilMana.getAvailableManaEstimate(p, true));
                o.addProperty("landsThisTurn", p.getLandsPlayedThisTurn());
                JsonArray idle = new JsonArray();
                List<Card> cards = new ArrayList<>(p.getCardsIn(ZoneType.Hand));
                cards.addAll(p.getCardsIn(ZoneType.Command));
                for (Card c : cards) {
                    if (c.isLand()) { if (c.isInZone(ZoneType.Hand)) idle.add("L:" + id(c)); continue; }
                    if (c.isInZone(ZoneType.Command) && !c.isCommander()) continue;
                    for (SpellAbility s : c.getSpellAbilities()) {
                        if (!s.isSpell()) continue;
                        s.setActivatingPlayer(p);
                        if (s.usesTargeting() && !s.getTargetRestrictions().hasCandidates(s)) continue;
                        if (!ComputerUtilMana.canPayManaCost(s, p, 0, false)) continue;
                        boolean marked = c.getRules() != null && c.getRules().getAiHints().getRemAIDecks();
                        idle.add((marked ? "M:" : c.isInstant() || c.hasKeyword("Flash") ? "I:" : c.isCreature() ? "C:" : "S:") + id(c) + "|" + describe(s));
                        break;
                    }
                }
                o.add("idle", idle);
                w.println(o);
            }
        }); }

        static int hit(Card a, Player d) {
            int n = ComputerUtilCombat.predictDamageTo(d, a.getNetCombatDamage(), a, true);
            return a.hasKeyword(forge.game.keyword.Keyword.INFECT) ? 0 : a.hasDoubleStrike() ? 2 * n : n;
        }

        /** Damage that gets through to opp whatever it blocks (every untapped blocker stops the biggest attacker it can). */
        static int[] sure(Player p, Player opp) {
            List<Card> att = new ArrayList<>(), blk = new ArrayList<>();
            for (Card c : p.getCreaturesInPlay()) if (CombatUtil.canAttack(c, opp) && CombatUtil.getAttackCost(p.getGame(), c, opp) == null && c.getNetCombatDamage() > 0) att.add(c);
            for (Card c : opp.getCreaturesInPlay()) if (CombatUtil.canBlock(c)) blk.add(c);
            att.sort((a, b) -> b.getNetCombatDamage() - a.getNetCombatDamage());
            int sum = 0;
            for (Card a : att) {
                Card by = null;
                for (Card b : blk) if (CombatUtil.canBlock(a, b)) { by = b; break; }
                int dmg = hit(a, opp);
                if (by == null) sum += dmg; else blk.remove(by);
            }
            return new int[] { sum, att.size(), opp.getCreaturesInPlay().size() };
        }

        @Subscribe public void attack(GameEventAttackersDeclared e) { safely("attack", () -> {
            Combat c = game.getCombat();
            if (c == null || c.getAttackers().isEmpty()) return;
            JsonObject o = line("att");
            Player p = c.getAttackingPlayer();
            o.addProperty("p", p.getName());
            JsonArray a = new JsonArray();
            for (Card x : c.getAttackers()) {
                JsonObject j = creature(x);
                GameEntity d = c.getDefenderByAttacker(x);
                j.addProperty("at", d instanceof Card dc ? id(dc) + "@" + dc.getController().getName() : d == null ? "" : d.getName());
                if (x.isTapped()) j.addProperty("tap", true);
                if (x.isGoaded() || !forge.game.staticability.StaticAbilityMustAttack.entitiesMustAttack(x).isEmpty()) j.addProperty("must", true);
                a.add(j);
            }
            o.add("a", a);
            JsonArray home = new JsonArray();
            for (Card x : p.getCreaturesInPlay()) if (!c.isAttacking(x)) home.add(id(x) + (x.isTapped() ? " (tapped)" : ""));
            o.add("home", home);
            o.add("pl", players());
            w.println(o);
        }); }

        @Subscribe public void block(GameEventBlockersDeclared e) { safely("block", () -> {
            Combat c = game.getCombat();
            Player d = of(e.defendingPlayer());
            if (c == null || d == null) return;
            JsonObject o = line("blk");
            o.addProperty("p", d.getName()); o.addProperty("life", d.getLife());
            JsonArray a = new JsonArray(), un = new JsonArray();
            int through = 0;
            List<Card> open = new ArrayList<>();
            for (Card x : c.getAttackers()) {
                if (c.getDefendingPlayerRelatedTo(x) != d) continue;
                boolean face = c.getDefenderByAttacker(x) == d;
                List<Card> bl = new ArrayList<>();
                for (Card b : c.getBlockers(x)) bl.add(b);
                if (bl.isEmpty()) {
                    int dm = face ? hit(x, d) : 0;
                    through += dm;
                    if (face) open.add(x);
                    JsonObject j = creature(x); j.addProperty("dmg", dm); un.add(j);
                } else {
                    JsonObject j = creature(x);
                    j.addProperty("dies", ComputerUtilCombat.attackerWouldBeDestroyed(d, x, c));
                    j.addProperty("dmg", face ? hit(x, d) : 0);
                    if (x.hasKeyword(forge.game.keyword.Keyword.TRAMPLE)) j.addProperty("tr", true);
                    JsonArray bb = new JsonArray();
                    for (Card b : bl) { JsonObject y = creature(b); y.addProperty("dies", ComputerUtilCombat.blockerWouldBeDestroyed(d, b, c)); bb.add(y); }
                    j.add("by", bb);
                    a.add(j);
                }
            }
            o.add("b", a); o.add("open", un); o.addProperty("through", through);
            JsonArray idle = new JsonArray();
            int can = through;
            List<Card> left = new ArrayList<>();
            for (Card x : d.getCreaturesInPlay()) if (!c.isBlocking(x) && CombatUtil.canBlock(x)) left.add(x);
            open.sort((x, y) -> y.getNetCombatDamage() - x.getNetCombatDamage());
            for (Card x : open) for (Card b : left) if (CombatUtil.canBlock(x, b, c) && CombatUtil.canAttackerBeBlockedWithAmount(x, 1, c)) {
                can -= x.hasKeyword(forge.game.keyword.Keyword.TRAMPLE) ? Math.min(hit(x, d), b.getNetToughness()) : hit(x, d); left.remove(b); idle.add(id(b)); break;
            }
            o.add("idle", idle); o.addProperty("could", can);
            w.println(o);
        }); }

        @Subscribe public void zone(GameEventCardChangeZone e) { safely("zone", () -> {
            ZoneType f = e.from() == null ? null : e.from().zoneType(), t = e.to() == null ? null : e.to().zoneType();
            if (f != ZoneType.Stack || (!game.getStack().isEmpty() && e.card().getId() != game.getStack().peekAbility().getHostCard().getId())) fx++;
            if (f == ZoneType.Battlefield || (t == ZoneType.Battlefield && f != ZoneType.Stack)) {
                JsonObject o = line("z");
                o.addProperty("c", e.card().getName() + "#" + e.card().getId());
                o.addProperty("from", String.valueOf(f)); o.addProperty("to", String.valueOf(t));
                if (e.card().isToken()) o.addProperty("tok", true);
                if (e.card().getController() != null) o.addProperty("ctl", e.card().getController().getName());
                w.println(o);
            }
        }); }

        @Subscribe public void life(GameEventPlayerLivesChanged e) { safely("life", () -> { fx++; JsonObject o = line("life"); o.addProperty("p", e.player().getName()); o.addProperty("from", e.oldLives()); o.addProperty("to", e.newLives()); w.println(o); }); }
        @Subscribe public void pdmg(GameEventPlayerDamaged e) { fx++; }
        @Subscribe public void cdmg(GameEventCardDamaged e) { fx++; }
        @Subscribe public void counters(GameEventCardCounters e) { fx++; }
        @Subscribe public void pcounters(GameEventPlayerCounters e) { fx++; }
        @Subscribe public void token(GameEventTokenCreated e) { fx++; }
        @Subscribe public void tap(GameEventCardTapped e) { fx++; }
        @Subscribe public void attach(GameEventCardAttachment e) { fx++; }
        @Subscribe public void scry(GameEventScry e) { fx++; }
        @Subscribe public void surveil(GameEventSurveil e) { fx++; }
        @Subscribe public void shuffle(GameEventShuffle e) { fx++; }
        @Subscribe public void removed(GameEventSpellRemovedFromStack e) { stat++; }
        @Subscribe public void mana(GameEventManaPool e) { fx++; }
        @Subscribe public void dice(GameEventRollDie e) { fx++; }
        @Subscribe public void phased(GameEventCardPhased e) { fx++; }
        @Subscribe public void stats(GameEventCardStatsChanged e) { stat++; }
        @Subscribe public void land(GameEventLandPlayed e) { safely("land", () -> { JsonObject o = line("land"); o.addProperty("p", e.player().getName()); o.addProperty("c", e.land().getName()); w.println(o); }); }
        @Subscribe public void mull(GameEventMulligan e) { safely("mull", () -> { JsonObject o = line("mull"); o.addProperty("p", e.player().getName()); w.println(o); }); }
    }
}
