#!/usr/bin/env python3
"""Switch the Phase 2 untap test fixture to Hallowed Fountain, preserving shock-land behavior.

This is a TEST FIXTURE substitution, not a Forge rules or gameplay fix.
The archived Steam Vents source remains untouched for baseline regression comparisons.
"""
from pathlib import Path
import sys

root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
path = root / "forge-gui-desktop/src/test/java/forge/gamesimulationtests/priority/UntapStepCastTest.java"
source = path.read_text(encoding="utf-8")
old = 'final Card vents = addCard("Steam Vents", caster);'
new = 'final Card vents = addCard("Hallowed Fountain", caster);'
if source.count(old) != 1:
    raise SystemExit("Expected one Steam Vents fixture; refusing unsafe replacement")
if source.count('Steam Vents') < 5 or 'caster.setLife(2, null)' not in source:
    raise SystemExit("Unexpected untap test fixture; refusing unsafe replacement")
source = source.replace("Steam Vents", "Hallowed Fountain")
assert source.count(new) == 1
path.write_text(source, encoding="utf-8")
print("TEST FIXTURE ONLY: Steam Vents -> Hallowed Fountain; archived original preserved.")
