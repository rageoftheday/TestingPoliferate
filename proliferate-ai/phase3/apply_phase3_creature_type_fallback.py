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
AFTER = BEFORE + '''            // Phase 3: generic tribal choices can benefit from tokens or token
            // producers even when no printed creature subtype matches.
            // Preserve scripted choices and the Phase 2 control group.
            if (logic == null && SmartAi.on(ai, SmartAi.PHASE3)
                    && !CardType.isACreatureType(chosen) && !validTypes.isEmpty()) {
                final String withTokens = ComputerUtilCard.getMostProminentType(
                        ai.getAllCards(), validTypes, true);
                if (CardType.isACreatureType(withTokens) && validTypes.contains(withTokens)) {
                    chosen = withTokens;
                }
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
