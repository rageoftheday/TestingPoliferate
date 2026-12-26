#!/usr/bin/env python3
"""Narrow, idempotent Forge creature-subtype fallback patch.

Run against an isolated reconstructed Forge checkout; never an installed game.
"""
from pathlib import Path
import argparse

SOURCE = Path("forge-ai/src/main/java/forge/ai/ComputerUtil.java")
BEFORE = '''            if (!CardType.isACreatureType(chosen)) {
                chosen = validTypes.size() == 1 ? (String) validTypes.toArray()[0] :
                        ComputerUtilCard.getMostProminentType(ai.getAllCards(), validTypes, false);
                //chosen = "Sliver";
            }
'''
AFTER = '''            if (!CardType.isACreatureType(chosen) || !validTypes.contains(chosen)) {
                chosen = validTypes.size() == 1 ? validTypes.iterator().next() :
                        ComputerUtilCard.getMostProminentType(ai.getAllCards(), validTypes, false);
            }
            // A deck-wide lookup can return no type (e.g. land-only simulation
            // fixtures). Prefer the AI's battlefield synergies before choosing a
            // deterministic legal fallback. Never return an unoffered subtype.
            if (!validTypes.contains(chosen)) {
                chosen = ComputerUtilCard.getMostProminentType(
                        ai.getCardsIn(ZoneType.Battlefield), validTypes, false);
            }
            if (!validTypes.contains(chosen)) {
                chosen = validTypes.stream().filter(CardType::isACreatureType)
                        .sorted().findFirst().orElse("");
            }
'''

def patch(root: Path, apply: bool) -> str:
    file = root / SOURCE
    data = file.read_text(encoding="utf-8")
    if AFTER in data:
        return "already applied"
    if data.count(BEFORE) != 1:
        raise RuntimeError("Expected exactly one upstream creature fallback; refusing to patch")
    if apply:
        backup = file.with_suffix(file.suffix + ".phase3-creature-type.bak")
        if backup.exists():
            raise RuntimeError(f"Backup already exists: {backup}")
        backup.write_text(data, encoding="utf-8")
        file.write_text(data.replace(BEFORE, AFTER, 1), encoding="utf-8")
    return "applied" if apply else "dry-run: exact upstream match"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--apply", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.apply))
