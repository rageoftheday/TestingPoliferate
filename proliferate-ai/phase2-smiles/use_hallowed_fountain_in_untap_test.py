#!/usr/bin/env python3
"""Isolated diagnostic: restore Steam Vents and replace Nature's Revolt with Swamp.

This deliberately disables the animated-land Phantom Steed combo. It does not
fix the original priority test, which expects that combo to complete.
The original Forge test remains unchanged outside the isolated CI checkout.
"""
from pathlib import Path
import sys

root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
path = root / "forge-gui-desktop/src/test/java/forge/gamesimulationtests/priority/UntapStepCastTest.java"
source = path.read_text(encoding="utf-8")
old = 'addCard("Nature\'s Revolt", a);'
new = 'addCard("Swamp", a);'
if source.count(old) != 1 or source.count('final Card vents = addCard("Steam Vents", caster);') != 1:
    raise SystemExit("Unexpected test fixture; refusing to modify")
source = source.replace(old, new)
assert 'addCard("Nature\'s Revolt", a);' not in source
path.write_text(source, encoding="utf-8")
print("Isolated test fixture: Steam Vents retained; Nature's Revolt -> Swamp.")
