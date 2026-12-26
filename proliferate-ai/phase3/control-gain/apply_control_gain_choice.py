#!/usr/bin/env python3
"""Apply a narrowly scoped ControlGainAi choice override to pinned Forge source.

Usage: python apply_control_gain_choice.py /path/to/forge-checkout
Fails closed if the upstream insertion anchor differs.
"""
from pathlib import Path
import sys

ANCHOR = "    @Override\n    protected Player chooseSinglePlayer("
OVERRIDE = """    @Override
    protected Card chooseSingleCard(Player ai, SpellAbility sa, Iterable<Card> options,
            boolean isOptional, Player targetedPlayer, Map<String, Object> params) {
        // The inherited implementation selects the first option (notably Stardew Valley).
        // Work exclusively from the already-legal options supplied by Forge.
        final List<Card> candidates = Lists.newArrayList(options);
        if (candidates.isEmpty()) {
            return null;
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }

        // Prioritize the most valuable permanent rather than relying on iteration order.
        // This remains a heuristic; timing, temporary control and multiplayer politics
        // need additional game-state tests before certification.
        final Card best = ComputerUtilCard.getMostExpensivePermanentAI(candidates);
        return best != null && candidates.contains(best) ? best : candidates.get(0);
    }

"""
def apply(root: Path) -> str:
    file = root / "forge-ai/src/main/java/forge/ai/ability/ControlGainAi.java"
    source = file.read_text(encoding="utf-8")
    if OVERRIDE.strip() in source:
        return "already applied"
    if source.count(ANCHOR) != 1:
        raise RuntimeError("Unexpected Forge source: unique insertion anchor not found")
    if "protected Card chooseSingleCard(" in source:
        raise RuntimeError("Existing override detected; refusing to overwrite")
    file.write_text(source.replace(ANCHOR, OVERRIDE + ANCHOR), encoding="utf-8")
    return "applied"

if __name__ == "__main__":
    if len(sys.argv) != 2:
        raise SystemExit("Usage: apply_control_gain_choice.py FORGE_CHECKOUT")
    print(apply(Path(sys.argv[1])))
