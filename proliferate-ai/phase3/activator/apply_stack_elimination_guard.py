#!/usr/bin/env python3
"""Return no matching stack instance when a card has no cast ability."""
import argparse
from pathlib import Path

RELATIVE = Path("forge-game/src/main/java/forge/game/zone/MagicStack.java")
BEFORE = """    public final SpellAbilityStackInstance getInstanceMatchingSpellAbilityID(final SpellAbility sa) {
        for (final SpellAbilityStackInstance si : stack) {"""
AFTER = """    public final SpellAbilityStackInstance getInstanceMatchingSpellAbilityID(final SpellAbility sa) {
        // No cast ability means there is no ability ID to match.
        if (sa == null) {
            return null;
        }
        for (final SpellAbilityStackInstance si : stack) {"""

def patch(source):
    if source.count(AFTER) == 1 and BEFORE not in source:
        return source
    if source.count(BEFORE) != 1 or AFTER in source:
        raise ValueError("Pinned stack lookup signature or body differs")
    return source.replace(BEFORE, AFTER, 1)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.forge_root / RELATIVE
    original = path.read_text(encoding="utf-8")
    updated = patch(original)
    if args.check and original != updated:
        raise SystemExit("Stack elimination guard has not been applied")
    if original != updated:
        path.write_text(updated, encoding="utf-8")
    print("Stack elimination guard verified:", path)

if __name__ == "__main__":
    main()
