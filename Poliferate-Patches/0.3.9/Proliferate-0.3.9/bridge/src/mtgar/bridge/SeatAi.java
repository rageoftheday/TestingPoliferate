// Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.List;

import forge.ai.LobbyPlayerAi;
import forge.ai.PlayerControllerAi;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/**
 * 0.3.6 play with friends: Forge's AI plays a friend's seat with everything the friend had, for as long as the friend is away or the host
 * wants it so, and the friend takes the seat back at any time (WebSocketServer.Seat.ai says who plays).
 *
 * When the controllers change places: only at the start of a decision of its own, on the game's thread: priority, attack, block, "keep
 * this hand?". Forge has nothing half done for this player there (a spell half paid, a trigger half chosen), and reads the controller
 * again right after. Between such moments:
 *   - a question that is open when the AI takes over gets the stand-in answer that somebody who left gives (Decider.standsIn), and so does
 *     everything else until the next such moment: a cast is taken back, a "you may" is no;
 *   - a decision the AI has begun is finished by the AI, then the friend is asked again.
 * The seat's own controller stays with it, so everything it knows (undo, stops, what was shown) is there when the friend is back.
 */
final class SeatAi extends PlayerControllerAi {
    private final BridgeController own;
    private final Decider decider;

    private SeatAi(BridgeController own, Decider decider, Player p) {
        super(p.getGame(), p, lobby(p.getName()));
        this.own = own;
        this.decider = decider;
        getAi().setUseSimulation(null);
        try { setupAutoProfile(p.getRegisteredPlayer().getDeck()); } catch (RuntimeException e) { /* only how it likes to attack */ }
    }

    /** Forge's AI reads its style from an AI's lobby entry. The game keeps the friend's own (results and rematches go by it). */
    private static LobbyPlayerAi lobby(String name) {
        LobbyPlayerAi l = new LobbyPlayerAi(name, null);
        l.setAiProfile("Default");
        return l;
    }

    /**
     * The seat's own controller is about to decide something of its own: does the AI do it? Then the seat has the AI's controller from now
     * on, and the caller passes the question on to it. Also the end of what the host passed for this player (Decider.standDown).
     */
    static boolean instead(BridgeController c, Decider d) {
        if (d.isOut()) return false;
        Player p = c.getPlayer();
        d.standDown();
        if (!d.aiWanted()) return false;
        if (d.player() == null || p.getId() != d.player().getId() || p.getController() != c) return false;   // (a player this seat controls for a turn: stand-in answers)
        UndoSupport.barrier(p.getGame(), "The AI plays this seat");
        p.dangerouslySetController(new SeatAi(c, d, p));
        System.err.println("[game] the AI plays for " + p.getName() + " from here");
        return true;
    }

    /** The friend is back: their own controller has the seat again, and answers this question already. */
    private boolean back() {
        if (decider.aiWanted() || player.getController() != this) return false;
        UndoSupport.barrier(getGame(), "The player is back");
        decider.standDown();
        decider.stops.stopPassing();
        player.dangerouslySetController(own);
        System.err.println("[game] " + player.getName() + " plays again");
        return true;
    }

    @Override
    public List<SpellAbility> chooseSpellAbilityToPlay() { return back() ? own.chooseSpellAbilityToPlay() : super.chooseSpellAbilityToPlay(); }

    @Override
    public void declareAttackers(Player attacker, Combat combat) { if (back()) own.declareAttackers(attacker, combat); else super.declareAttackers(attacker, combat); }

    @Override
    public void declareBlockers(Player defender, Combat combat) { if (back()) own.declareBlockers(defender, combat); else super.declareBlockers(defender, combat); }

    @Override
    public boolean mulliganKeepHand(Player first, int cardsToReturn) { return back() ? own.mulliganKeepHand(first, cardsToReturn) : super.mulliganKeepHand(first, cardsToReturn); }
}
