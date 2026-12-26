#!/usr/bin/env python3
"""Silence the expected canPlay() activator fallback diagnostic.

Preserve the original controller fallback and setActivatingPlayer call.
Pinned-source guard refuses unexpected Forge changes.
"""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/spellability/SpellAbilityRestriction.java")
OLD = '''            sa.setActivatingPlayer(activator);
            System.out.println(c.getName() + " Did not have activator set in SpellAbilityRestriction.canPlay()");
'''
NEW = '''            sa.setActivatingPlayer(activator);
            // canPlay may be queried before the activating player is assigned.
            // Preserve the original fallback; this is not an actionable warning.
'''

def patch(source):
    if source.count(OLD) == 1:
        if 'activator = c.getController();' not in source:
            raise ValueError("Expected controller fallback missing")
        return source.replace(OLD, NEW, 1)
    if NEW in source and OLD not in source:
        return source
    raise ValueError("Pinned Forge restriction warning differs; refusing to patch")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.forge_root / RELATIVE
    original = path.read_text(encoding="utf-8")
    updated = patch(original)
    if args.check:
        print("CHECK:", "already applied" if original == updated else "applicable", path)
    elif original != updated:
        path.write_text(updated, encoding="utf-8")
        print("PATCHED:", path)
    else:
        print("ALREADY PATCHED:", path)

if __name__ == "__main__":
    main()
