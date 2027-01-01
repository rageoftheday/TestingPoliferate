// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.google.common.eventbus.Subscribe;

import forge.game.Game;
import forge.game.GameLogEntryType;
import forge.game.card.Card;
import forge.game.event.GameEvent;
import forge.game.event.GameEventCardChangeZone;
import forge.game.event.GameEventPlayerPriority;
import forge.game.event.GameEventSpellResolved;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * fb-0439 (Narset attacks, nothing can be cast: "Narset triggers", "Nothing you can do", and not a word about the four cards): what
 * an effect exiles face up from a library is named, "Narset, Enlightened Master exiled Swamp, Shock and Island from the top of
 * your library", whether anything can be done with it or not. One line in the log for everybody; the player whose effect it is
 * and the one whose library it was also get it in their feed. Cards exiled face down are left out altogether.
 */
final class TopExiled {
    private static final int NAMED = 12;

    private final Game game;
    private final List<Decider> seats;
    private final Map<Player, List<Card>> cards = new LinkedHashMap<>();   // library owner -> what left it, in order
    private SpellAbility by = null;

    TopExiled(Game game, List<Decider> seats) {
        this.game = game;
        this.seats = seats;
        for (Decider d : seats) d.topExiled = this;
    }

    @Subscribe
    public void onEvent(GameEvent event) {
        if (event instanceof GameEventCardChangeZone e) moved(e);
        else if (event instanceof GameEventSpellResolved || event instanceof GameEventPlayerPriority) tell();
    }

    private void moved(GameEventCardChangeZone e) {
        if (e.from() == null || e.to() == null || e.card() == null || e.from().zoneType() != ZoneType.Library || e.to().zoneType() != ZoneType.Exile) return;
        SpellAbility sa = game.getStack().getResolvingAbility();
        for (SpellAbility s = sa; s != null; s = s.getSubAbility()) if (s.hasParam("ExileFaceDown") || s.hasParam("FaceDown")) return;
        Card c = game.findById(e.card().getId());
        if (c == null || e.from().player() == null) return;
        if (by != sa) tell();
        by = sa;
        cards.computeIfAbsent(game.getPlayer(e.from().player()), k -> new ArrayList<>()).add(c);
    }

    /** Before the next question, too: "Do you want to cast it?" comes after what was exiled on the way. */
    void tell() {
        if (cards.isEmpty()) return;
        Map<Player, List<Card>> now = new LinkedHashMap<>(cards);
        SpellAbility sa = by;
        cards.clear();
        by = null;
        try {
            for (Map.Entry<Player, List<Card>> e : now.entrySet()) {
                List<String> names = new ArrayList<>();
                // looked at now: a card turned face down right after it was exiled is nobody's business
                for (Card c : e.getValue()) if (c.isInZone(ZoneType.Exile) && !c.isFaceDown()) names.add(c.getName());
                if (names.isEmpty() || e.getKey() == null) continue;
                int more = names.size() - NAMED;
                if (more > 0) { names = new ArrayList<>(names.subList(0, NAMED)); names.add(more + " more"); }
                Player owner = e.getKey();
                String of = "You".equals(owner.getName()) ? "your" : owner.getName() + "'s";
                String what = BridgeController.andList(names), from = " from the top of ";
                String who = sa == null || sa.getHostCard() == null ? null : sa.getHostCard().getName();
                game.getGameLog().add(GameLogEntryType.INFORMATION, said(who, what, from + of + " library", names.size()));
                for (Decider d : seats) {
                    Player seat = d.player();
                    if (seat == null || d.game() != game || seat != owner && (sa == null || seat != sa.getActivatingPlayer())) continue;
                    d.note("message", said(who, what, from + (seat == owner ? "your" : owner.getName() + "'s") + " library", names.size()));
                }
            }
        } catch (RuntimeException e) {
            // only words: never let them break the game
        }
    }

    private static String said(String who, String what, String from, int n) {
        return who == null ? what + (n == 1 ? " was" : " were") + " exiled" + from : who + " exiled " + what + from;
    }
}
