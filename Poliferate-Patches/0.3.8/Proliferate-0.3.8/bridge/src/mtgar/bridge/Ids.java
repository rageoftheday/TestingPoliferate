// mtg-ar bridge. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.common.collect.MapMaker;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.card.CardView;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventShuffle;
import forge.game.player.PlayerView;
import forge.game.zone.ZoneType;

/**
 * 0.3.6 (play with friends): the numbers a person's page gets for cards. In a game with more than one person nobody is sent the
 * engine's own card numbers: they never change, so a card seen once (in a hand, a graveyard) could be recognised face down later.
 * Each person has stand-in numbers of their own, random, one per card:
 *  - it stays while that person could follow the card at a real table: on the battlefield, also when it is turned face down there,
 *    to the graveyard, the stack, face-up exile, the command zone, and from and to their own hand;
 *  - it is replaced whenever the card comes from or goes to somebody else's hand or any library, when a library is shuffled, when a
 *    card is turned face down in exile, and when one leaves exile face down (exiled piles may be mixed).
 *
 * How to use it: wherever a card's number goes into a message, write Ids.of(card, viewer), in a text too. What it returns is a
 * Number whose intValue() is the engine's number, so the bridge's own code can go on reading it out of the JSON it made; only its
 * text, which is what is sent, is the stand-in. A number that comes FROM a page goes through Ids.real.
 *
 * In a game with one person the numbers are the engine's, as before.
 */
final class Ids {
    private Ids() {}

    /** Reads as the engine's number inside the bridge, as the stand-in once it is written out. */
    static final class Standin extends Number {
        private final int real;
        private final String shown;
        final int alias;

        Standin(int real, int alias) { this.real = real; this.alias = alias; this.shown = String.valueOf(alias); }

        @Override public int intValue() { return real; }
        @Override public long longValue() { return real; }
        @Override public float floatValue() { return real; }
        @Override public double doubleValue() { return real; }
        @Override public String toString() { return shown; }
        @Override public int hashCode() { return real; }
        @Override public boolean equals(Object o) { return o instanceof Standin s && s.alias == alias && s.real == real; }
    }

    /** One card as one person knows it. */
    private static final class Known {
        final int real;
        Standin now;
        Standin elsewhere;       // for an older copy of the card (a trigger's source) while the card itself lies hidden somewhere
        ZoneType zone;
        boolean dark;            // shown to them as a card they can't identify, where it is now
        boolean check = true;    // not yet sure that they may identify it where it is now
        ZoneType early;          // it was shown in its new zone before the event of the move came: where it was before
        Known(int real) { this.real = real; }
    }

    private static final class Table {
        final java.lang.ref.WeakReference<Game> game;
        final java.lang.ref.WeakReference<PlayerView> who;
        final Map<Integer, Known> cards = new HashMap<>();
        final Map<Integer, Known> byAlias = new HashMap<>();
        final Set<Integer> used = new HashSet<>();
        final java.security.SecureRandom random = new java.security.SecureRandom();

        Table(Game game, PlayerView who) {
            this.game = new java.lang.ref.WeakReference<>(game);
            this.who = new java.lang.ref.WeakReference<>(who);
        }

        Standin fresh(int real) {
            int n;
            // six digits: longer than the engine's own, so a real number that slips through can be told apart (LeakTests)
            do { n = 100_000 + random.nextInt(used.size() < 300_000 ? 900_000 : 2_000_000_000); } while (!used.add(n));
            return new Standin(real, n);
        }

        void forget(Known k) {
            if (k.now != null) byAlias.remove(k.now.alias);
            k.now = null;
        }

        Standin number(Known k) {
            if (k.now == null) { k.now = fresh(k.real); byAlias.put(k.now.alias, k); }
            return k.now;
        }
    }

    /** By identity: a subgame's players are other objects with the same ids. */
    private static final Map<PlayerView, Table> TABLES = new MapMaker().weakKeys().makeMap();

    /** This person's page gets stand-in numbers in this game (Decider.attach). */
    static void guard(Game game, PlayerView viewer) {
        if (game != null && viewer != null) TABLES.putIfAbsent(viewer, new Table(game, viewer));
    }

    static boolean guarded(PlayerView viewer) { return viewer != null && TABLES.containsKey(viewer); }

    static Number of(Card c, PlayerView viewer) { return of(c, viewer, false); }

    /** known = this viewer knows the card although the engine doesn't show it to them (they are casting it from there). */
    static Number of(Card c, PlayerView viewer, boolean known) {
        Table t = viewer == null ? null : TABLES.get(viewer);
        return t == null ? (Number) c.getId() : of(t, CardView.get(c), viewer, known || !dark(c, viewer), known);
    }

    static Number of(CardView v, PlayerView viewer) {
        Table t = viewer == null ? null : TABLES.get(viewer);
        return t == null ? (Number) v.getId() : of(t, v, viewer, !dark(v, viewer), false);
    }

    /** For a card known only by its number. */
    static Number of(int real, PlayerView viewer) {
        Table t = viewer == null ? null : TABLES.get(viewer);
        if (t == null) return real;
        Game g = t.game.get();
        Card c = g == null ? null : g.findById(real);
        if (c != null) return of(c, viewer);
        synchronized (t) { return elsewhere(t, t.cards.computeIfAbsent(real, Known::new)); }
    }

    /** Can this viewer not tell which card it is? */
    static boolean dark(Card c, PlayerView viewer) { return forge.game.SecretExile.hides(c, viewer) || dark(CardView.get(c), viewer); }

    private static boolean dark(CardView v, PlayerView viewer) {
        return !v.canBeShownTo(viewer) || v.isFaceDown() && !v.canFaceDownBeShownTo(viewer);
    }

    private static Number of(Table t, CardView v, PlayerView viewer, boolean seen, boolean known) {
        synchronized (t) {
            Known k = t.cards.get(v.getId());
            if (k == null) {
                k = new Known(v.getId());
                t.cards.put(k.real, k);
                k.zone = v.getZone();
            }
            Card current = null;
            if (v.getZone() != k.zone) {   // moved a moment ago, or an older copy of the card
                current = current(t, k);
                ZoneType z = current == null ? null : CardView.get(current).getZone();
                if (current != null && z != k.zone) {
                    ZoneType from = k.zone;
                    moved(t, k, from, z, current, viewer);
                    k.early = from;
                }
            }
            if (!seen) {
                if (!k.dark && k.zone == ZoneType.Exile && v.getZone() == ZoneType.Exile) t.forget(k);   // turned face down there
                k.dark = k.check = true;
            } else if (k.check && !known) {
                if (current == null) current = current(t, k);
                // an older copy with its name, while the card itself lies where they can't tell it: never under the same number
                if (current != null && dark(current, viewer)) return elsewhere(t, k);
                if (k.dark && k.zone == ZoneType.Exile && v.getZone() == ZoneType.Exile) t.forget(k);   // turned up there, to be cast: which of the face-down cards it was is nobody's business
                k.dark = k.check = false;
            }
            return t.number(k);
        }
    }

    private static Card current(Table t, Known k) {
        Game g = t.game.get();
        return g == null ? null : g.findById(k.real);
    }

    private static Number elsewhere(Table t, Known k) {
        if (k.elsewhere == null) k.elsewhere = t.fresh(k.real);
        return k.elsewhere;
    }

    /** Is this a zone whose cards this viewer can't follow? */
    private static boolean closed(ZoneType z, CardView v, PlayerView viewer) {
        if (z == null) return false;
        return switch (z) {
            case Battlefield, Graveyard, Exile, Command, Stack, Merged, Flashback, Junkyard, Ante, None -> false;
            case Hand -> v == null || v.getOwner() != viewer;
            default -> true;   // libraries and the like
        };
    }

    private static void moved(Table t, Known k, ZoneType from, ZoneType to, Card now, PlayerView viewer) {
        CardView v = now == null ? null : CardView.get(now);
        if (closed(from, v, viewer) || closed(to, v, viewer) || from == ZoneType.Exile && (k.dark || v == null || v.isFaceDown())) {
            t.forget(k);
            k.elsewhere = null;
        }
        k.zone = to;
        k.dark = false;
        k.check = true;
        k.early = null;
    }

    /** A card moved or a library was shuffled: before anything about it is told to this viewer (Decider.onGameEvent). */
    static void onEvent(GameEvent event, PlayerView viewer) {
        boolean move = event instanceof GameEventCardChangeZone;
        if (!move && !(event instanceof GameEventShuffle)) return;
        Table t = viewer == null ? null : TABLES.get(viewer);
        if (t == null) return;
        synchronized (t) {
            if (event instanceof GameEventCardChangeZone e) {
                Known k = e.card() == null ? null : t.cards.get(e.card().getId());
                if (k == null || k.now == null && k.elsewhere == null) { if (k != null) t.cards.remove(k.real); return; }   // never shown
                ZoneType from = e.from() == null ? null : e.from().zoneType(), to = e.to() == null ? null : e.to().zoneType();
                if (k.early != null && k.early == from && k.zone == to) { k.early = null; return; }
                moved(t, k, from, to, current(t, k), viewer);
            } else {
                for (Known k : t.cards.values()) if (k.zone == ZoneType.Library) { t.forget(k); k.elsewhere = null; k.dark = false; k.check = true; }
            }
        }
    }

    /** The engine's number for one a page sent; -1 = not a number it has now (made up, or the card has moved on). */
    static int real(int given, PlayerView viewer) {
        Table t = viewer == null ? null : TABLES.get(viewer);
        if (t == null) return given;
        synchronized (t) {
            Known k = t.byAlias.get(given);
            return k == null ? -1 : k.real;
        }
    }

    /**
     * A list of cards for this viewer without what its order would tell: cards in somebody else's hand (the newest was last), cards
     * they can't tell in exile (a pile exiled face down may have been mixed) and a whole library (its order). They take each other's places, in the order of their stand-in numbers. Everything else stays put.
     */
    @SuppressWarnings("rawtypes")
    static List fair(List list, PlayerView viewer) { return fair(list, viewer, null); }

    /** For a question: the answer is a place in the list, so with a tape every copy of the game must have the same order (the stand-in numbers are not the same there). */
    @SuppressWarnings({ "unchecked", "rawtypes" })
    static List fair(List list, PlayerView viewer, GameTape tape) {
        if (list == null || list.size() < 2 || !guarded(viewer)) return list;
        List<Integer> at = new ArrayList<>();
        Map<PlayerView, Integer> library = new HashMap<>();
        for (Object o : list) { CardView v = view(o); if (v != null && v.getZone() == ZoneType.Library) library.merge(v.getOwner(), 1, Integer::sum); }
        for (int i = 0; i < list.size(); i++) {
            CardView v = view(list.get(i));
            if (v == null) continue;
            ZoneType z = v.getZone();
            if (z == ZoneType.Hand && v.getOwner() != viewer || z == ZoneType.Exile && dark(v, viewer) || z == ZoneType.Library && library.get(v.getOwner()) > 10
                    && library.get(v.getOwner()) >= v.getOwner().getZoneSize(ZoneType.Library)) at.add(i);
        }
        if (at.size() < 2) return list;
        List<Object> mixed = new ArrayList<>();
        for (int i : at) mixed.add(list.get(i));
        if (tape == null) mixed.sort(java.util.Comparator.comparingInt(o -> alias(of(view(o), viewer))));
        else mixed.sort(java.util.Comparator.comparingLong(o -> tape.mixed(viewer.getId(), view(o).getId())));
        List out = new ArrayList(list);
        for (int i = 0; i < at.size(); i++) out.set(at.get(i), mixed.get(i));
        return out;
    }

    private static CardView view(Object o) { return o instanceof CardView v ? v : o instanceof Card c ? CardView.get(c) : null; }

    static int alias(Number n) { return n instanceof Standin s ? s.alias : n.intValue(); }
}
