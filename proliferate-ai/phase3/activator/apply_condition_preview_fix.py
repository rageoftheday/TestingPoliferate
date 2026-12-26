#!/usr/bin/env python3
"""Apply narrowly scoped Forge condition-preview diagnostic correction.

Only removes the unconditional stdout warning when an ability is inspected
before activation. Does not set or alter the activating player.
"""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/spellability/SpellAbilityCondition.java")
OLD = '''            System.out.println(sa.getHostCard().getName()
                    + " Did not have activator set in SpellAbility_Condition.checkConditions()");
'''
NEW = '''            // A condition can be inspected before an activating player is assigned.
            // Evaluate against the host controller without emitting a false alarm.
            // Do not persist the fallback as the activating player.
'''

def patch(source: str) -> str:
    if source.count(OLD) != 1:
        if NEW in source and OLD not in source:
            return source
        raise ValueError("Expected exactly one pinned Forge preview warning; source changed")
    if 'activator = sa.getHostCard().getController();' not in source:
        raise ValueError("Missing controller fallback; refusing to patch")
    return source.replace(OLD, NEW, 1)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("forge_root", type=Path)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
    path = args.forge_root / RELATIVE
    before = path.read_text(encoding="utf-8")
    after = patch(before)
    if args.check:
        print("PATCH CHECK:", "already applied" if before == after else "applicable", path)
    elif before != after:
        path.write_text(after, encoding="utf-8")
        print("PATCHED:", path)
    else:
        print("ALREADY PATCHED:", path)

if __name__ == "__main__":
    main()
