// mtg-ar bridge. Copyright (C) 2026 Smiles. GPL-3.0-or-later (see bridge/LICENSE).
package mtgar.bridge;

import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import forge.game.Game;
import forge.game.GameEntity;
import forge.game.card.Card;
import forge.game.combat.AttackConstraints;
import forge.game.combat.Combat;
import forge.game.combat.GlobalAttackRestrictions;
import forge.game.phase.PhaseType;
import forge.game.player.Player;

/**
 * No. 46 (two goaded creatures and Silent Arbiter: the table filled in both, the attack was refused, and it filled them in
 * again): what the player who declares attackers may do, in their view while they are asked:
 * "attackRules": {"max": 1, "each": [{"defender": "Bob", "defenderId"?: 12, "max": 2}],
 *                 "legal": [{"card": 7, "defender": "Bob", "defenderId"?: 12}]}
 * max / each = how many creatures can attack at all / attack one player or planeswalker (Crawlspace); legal = the smallest
 * attack Forge accepts. Left out when nothing limits the attack and nothing has to attack.
 */
final class AttackRules {
    private AttackRules() {}

    static void addTo(JsonObject view, Game game, Player viewer) {
        try {
            if (!game.getPhaseHandler().is(PhaseType.COMBAT_DECLARE_ATTACKERS)) return;
            Combat combat = game.getCombat();
            Player turn = game.getPhaseHandler().getPlayerTurn();
            if (combat == null || turn == null || !combat.getAttackers().isEmpty()) return;
            boolean mine = false;
            for (Player p : turn.getSharedTeam()) if (Objects.requireNonNullElse(p.getDeclaresAttackers(), p) == viewer) mine = true;
            if (!mine) return;
            AttackConstraints rules = combat.getAttackConstraints();
            GlobalAttackRestrictions limits = rules.getGlobalRestrictions();
            JsonObject o = new JsonObject();
            if (limits.getMax() != null) o.addProperty("max", limits.getMax());
            JsonArray each = new JsonArray(), legal = new JsonArray();
            for (Map.Entry<GameEntity, Integer> e : limits.getDefenderMax().entrySet()) {
                JsonObject d = defender(e.getKey(), viewer.getView());
                d.addProperty("max", e.getValue());
                each.add(d);
            }
            if (!each.isEmpty()) o.add("each", each);
            // the search looks at every creature and defender (a thousand tokens): only when something limits or forces the attack
            boolean forced = rules.getRequirements().values().stream().anyMatch(forge.game.combat.AttackRequirement::hasRequirement);
            for (Player p : turn.getSharedTeam()) forced |= !forge.game.staticability.StaticAbilityMustAttack.mustAttackSpecific(p, combat.getDefenders()).isEmpty();
            if (o.size() == 0 && !forced) return;
            for (Map.Entry<Card, GameEntity> e : rules.getLegalAttackers().getLeft().entrySet()) {
                JsonObject d = defender(e.getValue(), viewer.getView());
                d.addProperty("card", Ids.of(e.getKey(), viewer.getView()));
                legal.add(d);
            }
            if (o.size() == 0 && legal.isEmpty()) return;   // nothing that must attack can
            o.add("legal", legal);
            view.add("attackRules", o);
        } catch (RuntimeException e) {
            // only a help for the table: Forge checks the attack
        }
    }

    private static JsonObject defender(GameEntity d, forge.game.player.PlayerView viewer) {
        JsonObject o = new JsonObject();
        o.addProperty("defender", d.getName());
        if (d instanceof Card c) o.addProperty("defenderId", Ids.of(c, viewer));
        return o;
    }
}
