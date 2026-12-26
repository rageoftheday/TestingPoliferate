#!/usr/bin/env python3
"""Enrich real cross-controller corrections in the pinned Phase 2 archive.

Do not move or suppress the existing guarded log or modify game behavior.
"""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/GameAction.java")
GAME = Path("forge-game/src/main/java/forge/game/Game.java")
METHOD = "    public final void controllerChangeZoneCorrection(final Card c) {"
GUARD = '''        if (newBattlefield == null || oldBattlefield.equals(newBattlefield)) {
            return;
        }'''
OLD = '''        // Log only when a cross-controller zone move is actually required.
        System.out.println("Correcting zone for " + c.toString());'''
NEW = '''        // Log only when a cross-controller zone move is actually required.
        System.out.println("Correcting zone for " + c.toString()
                + " scope=" + (game.isSimulationCopy() ? "simulation" : "live")
                + " from=" + oldBattlefield.getZoneType() + ":" + original
                + " to=" + newBattlefield.getZoneType() + ":" + controller);'''

def patch(source):
    if source.count(METHOD) != 1:
        raise ValueError("Pinned GameAction method missing or ambiguous")
    start = source.index(METHOD)
    end = source.index("\n    // Temporarily disable", start)
    body = source[start:end]
    if body.count(GUARD) != 1:
        raise ValueError("Pinned GameAction guard differs")
    if body.count(NEW) == 1 and body.index(NEW) > body.index(GUARD):
        return source
    if body.count(OLD) != 1 or body.index(OLD) < body.index(GUARD):
        raise ValueError("Expected archived guarded zone-correction log missing")
    return source[:start] + body.replace(OLD, NEW) + source[end:]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    file = args.forge_root / RELATIVE
    game = (args.forge_root / GAME).read_text(encoding="utf-8")
    if "public boolean isSimulationCopy()" not in game:
        raise ValueError("Pinned Game simulation-copy API missing")
    original = file.read_text(encoding="utf-8")
    updated = patch(original)
    if args.check and updated != original:
        raise SystemExit("Zone diagnostic patch not applied")
    if updated != original:
        file.write_text(updated, encoding="utf-8")
    print("Verified scope-aware zone correction diagnostics:", file)

if __name__ == "__main__":
    main()
