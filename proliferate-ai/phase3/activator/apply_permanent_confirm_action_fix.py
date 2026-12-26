#!/usr/bin/env python3
"""Replace noisy inherited confirmAction on creature permanents.

This is deliberately behavior-preserving (the inherited implementation returns
true). Future strategic confirmation logic must be tested separately.
"""
import argparse
from pathlib import Path

RELATIVE = Path("forge-ai/src/main/java/forge/ai/ability/PermanentCreatureAi.java")
ANCHOR = "public class PermanentCreatureAi extends PermanentAi {"
OVERRIDE = """
    /**
     * Creature-permanent confirmation currently uses the inherited affirmative
     * decision. Declare it explicitly so expected confirmations do not emit
     * SpellAbilityAi's generic missing-implementation warning.
     *
     * This is NOT strategic confirmation AI; preserve existing behavior.
     */
    @Override
    public boolean confirmAction(final Player player, final SpellAbility sa,
            final forge.game.player.PlayerActionConfirmMode mode,
            final String message, final java.util.Map<String, Object> params) {
        return true;
    }
"""

def patch(source):
    if source.count(ANCHOR) != 1:
        raise ValueError("Pinned PermanentCreatureAi declaration differs")
    if OVERRIDE in source:
        return source
    if "boolean confirmAction(" in source:
        raise ValueError("Existing confirmAction override; refusing to overwrite")
    return source.replace(ANCHOR, ANCHOR + "\n" + OVERRIDE, 1)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("forge_root", type=Path)
    ap.add_argument("--check", action="store_true")
    args = ap.parse_args()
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
