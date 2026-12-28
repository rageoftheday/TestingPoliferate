// mtg-ar bridge. Copyright (C) 2026 Tyler Domingue. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import forge.game.Game;
import forge.game.event.GameEvent;
import forge.game.event.GameEventAttackersDeclared;
import forge.game.event.GameEventBlockersDeclared;
import forge.game.event.GameEventCardDamaged;
import forge.game.event.GameEventGameOutcome;
import forge.game.event.GameEventLandPlayed;
import forge.game.event.GameEventPlayerDamaged;
import forge.game.event.GameEventPlayerPriority;
import forge.game.event.GameEventSpellAbilityCast;
import forge.game.event.GameEventSpellResolved;
import forge.game.event.GameEventTurnBegan;
import forge.game.event.GameEventTurnPhase;
import forge.game.phase.PhaseType;

/**
 * 0.3.6 "Next" (fb-0189, 0192, 0213, 0274, 0287, 0290: "it's so fast even in slow mode ... I'm using pause but have to read the
 * log to see the right order"): while a game is paused, one press lets exactly one thing happen, by any player, and the game
 * holds again. Shared by Watch the AI (WatchMode) and a normal game's Pause (GamePause).
 *
 *   - One thing = what a person sees as one: a new turn, a land, a spell / ability / trigger put on the stack, one of them
 *     resolving, attackers, blocks, a damage step.
 *   - The game holds again only once that thing is finished: what it does to the board (the creatures a board wipe kills, the
 *     whole damage step) still happens, up to the next player's priority, step or next thing.
 *   - Presses are counted: two quick ones are two things, one is never two.
 */
final class OneStep {

    private static final int MOST = 20;   // a held-down button does not play the game for minutes
    private int todo = 0;
    private boolean settling = false, took = false;
    private GameEvent shown;              // the event that ended the step (every seat of a game gets the same one)
    private String damageAt = "";

    synchronized void press() { todo = Math.min(MOST, todo + 1); }

    synchronized void clear() { todo = 0; settling = false; took = false; shown = null; }

    /** Presses that have not had their thing yet. */
    synchronized int todo() { return todo; }

    /** Paused, before this event is shown: may the game hold here? */
    synchronized boolean holdsAt(GameEvent e) {
        if (todo > 0 || (e != null && e == shown)) return false;
        if (settling && !starts(e)) return false;
        settling = false;
        return true;
    }

    /** True once after a step: the board on screen may be older than what the thing left behind (send a fresh state). */
    synchronized boolean took() { boolean t = took; took = false; return t; }

    /** At every event, right before it is sent: true when it is the one thing a press asked for (that press is used up). */
    synchronized boolean shows(GameEvent e, Game g) {
        if (e != null && e == shown) return true;
        if (!visible(e, g) || todo == 0) return false;
        todo--;
        shown = e;
        settling = took = true;
        return true;
    }

    /** Something a person sees happen, whoever did it (Decider.presentationMs paces the same things). */
    private boolean visible(GameEvent event, Game g) {
        if (event instanceof GameEventTurnBegan) return true;
        if (event instanceof GameEventLandPlayed e) return e.player() != null;
        if (event instanceof GameEventSpellAbilityCast e) return e.si() != null && e.sa() != null;
        if (event instanceof GameEventSpellResolved e) return e.spell() != null && e.spell().getHostCard() != null;
        if (event instanceof GameEventAttackersDeclared e) return !e.attackersMap().isEmpty();
        if (event instanceof GameEventBlockersDeclared e) {
            for (var m : e.blockers().values()) for (var b : m.entries()) if (b.getKey().getId() != b.getValue().getId()) return true;   // unblocked = itself
            return false;
        }
        if ((event instanceof GameEventPlayerDamaged || event instanceof GameEventCardDamaged) && g != null) {
            PhaseType ph = g.getPhaseHandler().getPhase();
            if (ph != PhaseType.COMBAT_DAMAGE && ph != PhaseType.COMBAT_FIRST_STRIKE_DAMAGE) return false;
            String at = g.getPhaseHandler().getTurn() + "|" + g.getPhaseHandler().getPhase();
            if (at.equals(damageAt)) return false;   // once per damage step
            damageAt = at;
            return true;
        }
        return false;
    }

    /** The thing before is over when one of these comes. */
    private static boolean starts(GameEvent e) {
        return e instanceof GameEventPlayerPriority || e instanceof GameEventTurnPhase || e instanceof GameEventTurnBegan
                || e instanceof GameEventLandPlayed || e instanceof GameEventSpellAbilityCast || e instanceof GameEventSpellResolved
                || e instanceof GameEventAttackersDeclared || e instanceof GameEventBlockersDeclared || e instanceof GameEventGameOutcome;
    }
}
