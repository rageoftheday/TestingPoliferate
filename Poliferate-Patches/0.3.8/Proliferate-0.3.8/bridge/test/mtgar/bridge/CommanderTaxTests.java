// mtg-ar bridge tests. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.Subscribe;
import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.GameType;
import forge.game.card.Card;
import forge.game.event.GameEvent;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

import static mtgar.bridge.BoardsQaTests.*;

/**
 * fb-0417 (Martin Sevilla: "opponent's 2nd summon of his commander yet he only paid 4 mana"): every cast of an AI's commander from
 * the command zone counts, and costs {2} more per earlier one (CR 903.8), however it is paid for and wherever it went in between.
 *   aiCommanderTax       Doctor Doom, King of Latveria: dies, is countered, exiled, bounced, put into the library, and is cast again;
 *                        paid with lands, Treasures, rocks and signets, also by the strong AI
 *   aiCommanderTaxPods   (named) every commander cast in AI pods with precons: -Dtax.games, -Dtax.seed
 */
final class CommanderTaxTests {
    private CommanderTaxTests() {}

    static final String DOOM = "Doctor Doom, King of Latveria";

    /** One cast of a commander, as it went on the stack. */
    record Cast(String who, String card, ZoneType from, int counted, int paid, int cmc, String how) {
        @Override public String toString() { return card + " by " + who + " from " + from + ", " + counted + " before, paid " + paid + " of " + cmc + " + " + 2 * counted + how; }
    }

    /** Listens to one game: what each commander cast cost, and whether the count has kept up with the casts from the command zone. */
    static final class Audit {
        final List<Cast> casts = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<String> wrong = java.util.Collections.synchronizedList(new ArrayList<>());
        final List<String> cheaper = java.util.Collections.synchronizedList(new ArrayList<>());
        private final Map<Integer, Integer> real = new HashMap<>();
        private final Game game;
        Audit(Game game) { this.game = game; }

        @Subscribe @AllowConcurrentEvents public synchronized void on(GameEvent e) {
            if (!(e instanceof GameEventSpellAbilityCast) || game.getStack().isEmpty()) return;
            SpellAbility sa = game.getStack().peekAbility();
            Card c = sa.getHostCard();
            if (!sa.isSpell() || sa.isCopied() || !c.isCommander()) return;
            Player p = sa.getActivatingPlayer();
            ZoneType from = c.getCastFrom() == null ? null : c.getCastFrom().getZoneType();
            int counted = c.getOwner().getCommanderCast(c), before = real.getOrDefault(c.getId(), 0);
            Cast cast = new Cast(p.getName(), c.getName(), from, counted, sa.getPayingMana().size(), c.getCMC(),
                    (sa.isAlternativeCost(forge.game.spellability.AlternativeCost.Flashback) ? " flashback" : "") + (sa.isBasicSpell() ? "" : " other way") + " turn " + game.getPhaseHandler().getTurn());
            casts.add(cast);
            int owed = c.getCMC() + (from == ZoneType.Command ? 2 * counted : 0);
            if (cast.paid < owed) {   // only with something that makes it cheaper
                List<String> why = new ArrayList<>();
                List<Card> all = new ArrayList<>(game.getCardsIn(ZoneType.Battlefield));
                all.addAll(game.getCardsIn(ZoneType.Command));
                all.add(c);
                for (Card x : all) for (forge.game.staticability.StaticAbility st : x.getStaticAbilities())
                    if (st.checkMode(forge.game.staticability.StaticAbilityMode.ReduceCost) && !why.contains(x.getName())) why.add(x.getName());
                for (var k : c.getKeywords()) if (k.getOriginal().matches("(?i)(convoke|improvise|delve|affinity|undaunted|assist|emerge|offering).*")) why.add(k.getOriginal());
                if (!sa.isBasicSpell()) why.add("another way to cast it");
                cheaper.add(cast + ", with " + why);
                if (why.isEmpty()) wrong.add("too cheap: " + cast);
            }
            if (counted != before) wrong.add("counted " + counted + " of " + before + " casts: " + cast);
            if (p.equals(c.getOwner()) && from == ZoneType.Command) real.merge(c.getId(), 1, Integer::sum);
        }

        /** After the game: the last cast counts too. */
        void end() {
            for (Player p : game.getRegisteredPlayers()) for (Card c : p.getCommanders()) {
                int n = real.getOrDefault(c.getId(), 0);
                if (p.getCommanderCast(c) != n) wrong.add("at the end " + c + ": counted " + p.getCommanderCast(c) + " of " + n);
            }
        }
    }

    static void run(String name) throws Exception {
        if (name.equals("aiCommanderTaxPods")) { pods(); return; }
        AiChoiceTests.Findings f = new AiChoiceTests.Findings();
        String lands = "p1battlefield=" + many("Island;Swamp;Mountain", 5);
        path(f, "it dies", "Murder", false, false, lands);
        path(f, "it is countered, the first cast too", "Counterspell", true, false, lands);
        path(f, "it is exiled", "Swords to Plowshares", false, false, lands);
        path(f, "it is bounced to the hand and cast from there: no tax, not counted", "Unsummon", false, false, lands);
        path(f, "it goes to the top of the library", "Totally Lost", false, false, lands);
        path(f, "Treasures", "Murder", false, false, "p1battlefield=" + many("T:c_a_treasure_sac", 3) + ";" + many("Island;Swamp;Mountain", 4));
        path(f, "rocks and a signet", "Murder", false, false, "p1battlefield=Island;Swamp;Mountain;Loki's Scepter;Izzet Signet;Dimir Signet;Sol Ring;Arcane Signet;Swamp;Mountain;Fellwar Stone");
        path(f, "scepter and three lands, as in the picture", "Murder", false, false, "p1battlefield=Loki's Scepter;Frostboil Snarl;Mountain;Mountain;Swamp;Island;Swamp;Island");
        path(f, "the strong AI", "Murder", false, true, lands);
        path(f, "the strong AI, countered", "Counterspell", true, true, lands);
        f.done();
    }

    private static void path(AiChoiceTests.Findings f, String what, String spell, boolean onStack, boolean strong, String lands) throws Exception {
        List<String> board = List.of("turn=1", "activeplayer=p1", "activephase=MAIN1", "removesummoningsickness=true", "p0life=80", "p1life=40",
                "p0hand=" + many(spell, 3), "p0battlefield=" + many("Island;Swamp;Plains", 9), "p0library=" + many("Wastes", 30), "p0command=Isamaru, Hound of Konda|IsCommander",
                "p1hand=", lands, "p1library=" + many("Wastes", 30), "p1command=" + DOOM + "|IsCommander");
        Audit[] audit = { null };
        Bot[] me = { null };
        me[0] = new Bot(d -> {
            if (d.has("state") && turn(d) >= 9) return concede();
            if (is(d, "priority") && opt(d, "Cast " + spell) >= 0) {
                Game g = Decider.forChannel(me[0].server).game();
                boolean there = onStack ? !g.getStack().isEmpty() && g.getStack().peekAbility().getHostCard().getName().equals(DOOM)
                        : g.getStack().isEmpty() && g.getCardsIn(ZoneType.Battlefield).stream().anyMatch(c -> c.getName().equals(DOOM));
                if (there) return pick(d, opt(d, "Cast " + spell));
            }
            if (is(d, "target") && opt(d, DOOM) >= 0) return pick(d, opt(d, DOOM));
            return null;
        }) {
            @Override public synchronized JsonObject onMessage(JsonObject msg) {
                if (audit[0] == null && server != null) {
                    Decider d = Decider.forChannel(server);
                    if (d != null && d.game() != null) d.game().subscribeToEvents(audit[0] = new Audit(d.game()));
                }
                return super.onMessage(msg);
            }
        };
        QueueChannel[] pair = QueueChannel.pair();
        LiveTests.runClient(pair[1], me[0]);
        me[0].server = pair[0];
        LiveGame.play(LiveTests.decksDir(), List.of(new LiveGame.Seat("You", "mono-green.dck", pair[0]), new LiveGame.Seat("Opponent", "mono-red.dck", null)), 42, board,
                GameType.Commander, 0, 120, new Shortcuts.Options(false, false, 2, strong));
        audit[0].end();
        List<Cast> doom = audit[0].casts.stream().filter(c -> c.card.equals(DOOM)).toList();
        System.out.println("  " + what + ":");
        for (Cast c : doom) System.out.println("     " + c);
        f.check(audit[0].wrong.isEmpty(), what + ": every cast is counted " + audit[0].wrong);
        f.check(doom.stream().filter(c -> c.from == ZoneType.Command).count() >= 2 || doom.size() >= 2 && spell.matches("Unsummon|Totally Lost"), what + ": it is cast twice " + doom);
        for (Cast c : doom) f.check(c.paid == c.cmc + (c.from == ZoneType.Command ? 2 * c.counted : 0), what + ": the price " + c);
    }

    private static void pods() throws Exception {
        int games = Integer.getInteger("tax.games", 20), seed = Integer.getInteger("tax.seed", 1);
        List<String> names = LiveGame.preconNames(), wrong = new ArrayList<>();
        int casts = 0, again = 0;
        for (int g = 0; g < games; g++) {
            java.util.Random r = new java.util.Random(seed + g);
            List<LiveGame.Seat> seats = new ArrayList<>();
            for (int i = 0; i < 4; i++) seats.add(LiveGame.Seat.ai("P" + i, forge.deck.io.DeckSerializer.fromFile(LiveGame.precon(names.get(r.nextInt(names.size()))))));
            Audit[] audit = { null };
            forge.ai.SmartAi.test = (p, piece) -> {   // the first look of an AI at its game
                synchronized (audit) { if (audit[0] == null) p.getGame().subscribeToEvents(audit[0] = new Audit(p.getGame())); }
                return true;
            };
            try { LiveGame.play(null, seats, seed + g, null, GameType.Commander, 80, 150, new Shortcuts.Options(false, true, 1, false)); }
            finally { forge.ai.SmartAi.test = null; }
            audit[0].end();
            for (Cast c : audit[0].casts) {
                casts++;
                if (c.from == ZoneType.Command && c.counted > 0) again++;
            }
            audit[0].cheaper.forEach(l -> System.out.println("     cheaper: " + l));
            wrong.addAll(audit[0].wrong);
        }
        System.out.println("  " + games + " games, " + casts + " commander casts, " + again + " with tax");
        LiveTests.check(wrong.isEmpty(), "every cast is counted, and paid in full: " + wrong);
    }
}
