#!/usr/bin/env python3
"""Move noisy Forge zone-correction print after all no-op guards.

This does not alter control-change behavior or suppress actual corrections.
"""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/GameAction.java")
METHOD = "    public final void controllerChangeZoneCorrection(final Card c) {"
OLD = '''        System.out.println("Correcting zone for " + c.toString());
        final Zone oldBattlefield = game.getZoneOf(c);'''
NEW = '''        final Zone oldBattlefield = game.getZoneOf(c);'''
ANCHOR = '''        if (newBattlefield == null || oldBattlefield.equals(newBattlefield)) {
            return;
        }

        // 702.94e'''
REPLACEMENT = '''        if (newBattlefield == null || oldBattlefield.equals(newBattlefield)) {
            return;
        }

        // Report only genuine controller/zone mismatches; all no-op guards passed.
        System.out.println("Correcting zone for " + c.toString()
                + " from " + oldBattlefield.getZoneType()
                + " (" + original + ") to " + newBattlefield.getZoneType()
                + " (" + controller + ")");

        // 702.94e'''

def patch(source):
    if source.count(METHOD) != 1:
        raise ValueError("Pinned GameAction method missing or ambiguous")
    start = source.index(METHOD)
    end = source.index("\n    // Temporarily disable", start)
    body = source[start:end]
    if REPLACEMENT in body and OLD not in body:
        return source
    if body.count(OLD) != 1 or body.count(ANCHOR) != 1:
        raise ValueError("Pinned GameAction zone correction guards differ")
    body = body.replace(OLD, NEW).replace(ANCHOR, REPLACEMENT)
    return source[:start] + body + source[end:]

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    file = args.forge_root / RELATIVE
    original = file.read_text(encoding="utf-8")
    updated = patch(original)
    if args.check and updated != original:
        raise SystemExit("Zone correction diagnostic patch not applied")
    if updated != original:
        file.write_text(updated, encoding="utf-8")
    print("Verified guarded zone correction diagnostics:", file)

if __name__ == "__main__":
    main()
