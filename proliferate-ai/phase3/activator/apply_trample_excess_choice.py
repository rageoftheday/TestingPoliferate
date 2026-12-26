#!/usr/bin/env python3
"""Narrow Phase 3 trample excess-damage choice, preserving existing lethal paths."""
from pathlib import Path
import argparse

SOURCE = Path("forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java")
BEFORE = '''                final int remainingDmg = dmgCanDeal - dmgToBlocker;
                // If Extra trample damage, assign to defending player/planeswalker (when there is one)
'''
AFTER = '''                // Aegar draws when a qualifying creature deals excess damage.
                // Deathtouch makes two actual damage points excess. Spend one
                // optional point only when it buys a draw and cannot displace
                // a lethal face hit. Restrict to one attacker total so we
                // cannot sacrifice aggregate lethal from several attackers.
                // Keep Phase 2 and other damage contexts.
                if (SmartAi.on(self, SmartAi.PHASE3) && defender instanceof Player p
                        && combat != null && combat.getAttackers().size() == 1
                        && combatant.getController() == self && combatant.isAttacking()
                        && combatant.hasKeyword(Keyword.DEATHTOUCH)
                        && !combatant.hasKeyword(Keyword.INFECT) && !combatant.isCommander()
                        && (combatant.getType().hasSubtype("Giant") || combatant.getType().hasSubtype("Wizard"))
                        && blocker.isCreature() && blocker.getController().isOpponentOf(self)
                        && !blocker.hasKeyword(Keyword.INDESTRUCTIBLE) && blocker.getTriggers().isEmpty()
                        && dmgToBlocker == 1 && dmgCanDeal >= 3
                        && predictDamageTo(blocker, 2, combatant, true) >= 2
                        && dmgCanDeal - 1 < p.getLife()
                        && predictDamageTo(p, dmgCanDeal - 1, combatant, true) < p.getLife()
                        && self.canDraw() && self.getCardsIn(ZoneType.Library).size() > 1
                        && self.getCardsIn(ZoneType.Battlefield).stream().anyMatch(card ->
                            "Aegar, the Freezing Flame".equals(card.getName()) &&
                            card.getTriggers().stream().anyMatch(t -> t.getMode() == TriggerType.ExcessDamage))) {
                    dmgToBlocker = 2;
                }
                final int remainingDmg = dmgCanDeal - dmgToBlocker;
                // If Extra trample damage, assign to defending player/planeswalker (when there is one)
'''

def patch(root: Path, check=False):
    file = root / SOURCE
    data = file.read_text(encoding="utf-8")
    if AFTER in data:
        return "already applied"
    if check or data.count(BEFORE) != 1:
        raise RuntimeError("Unexpected combat source; refusing to patch")
    file.write_text(data.replace(BEFORE, AFTER, 1), encoding="utf-8")
    return "applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
