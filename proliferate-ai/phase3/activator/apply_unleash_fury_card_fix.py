#!/usr/bin/env python3
"""Fix the pinned Forge Unleash Fury card script using the Berserk power formula."""
import argparse
from pathlib import Path

RELATIVE = Path("forge-gui/res/cardsfolder/u/unleash_fury.txt")
OLD = "NumAtt$ Double"
NEW = "NumAtt$ +X"
FORMULA = "SVar:X:Targeted$CardPower"

def patch(source):
    if source.count(OLD) == 1 and FORMULA not in source:
        if "Name:Unleash Fury" not in source or "SP$ Pump" not in source:
            raise ValueError("Unexpected Unleash Fury definition")
        return source.replace(OLD, NEW, 1).replace(
            "Oracle:Double the power of target creature until end of turn.",
            FORMULA + "\nOracle:Double the power of target creature until end of turn.", 1)
    if source.count(NEW) == 1 and source.count(FORMULA) == 1 and OLD not in source:
        return source
    raise ValueError("Pinned Unleash Fury card definition differs; refusing to patch")

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.forge_root / RELATIVE
    before = path.read_text(encoding="utf-8")
    after = patch(before)
    if args.check:
        print("CHECK:", "already applied" if before == after else "applicable", path)
    elif before != after:
        path.write_text(after, encoding="utf-8")
        print("PATCHED:", path)
    else:
        print("ALREADY PATCHED:", path)

if __name__ == "__main__":
    main()
