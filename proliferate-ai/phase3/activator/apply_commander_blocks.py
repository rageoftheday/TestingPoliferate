"""Apply the multiplayer blocker repair after verifying the original Phase 2 overlay."""
import argparse
from pathlib import Path

EDITS = (
    ("if (defenders.size() == 1 || !attackingCmd.isEmpty()) {",
     "if (defenders.size() == 1) {"),
    ("        return sortedAttackers;",
     """        // Keep all attacks we defend, even when another seat is listed first.
        if (!attackingCmd.isEmpty()) {
            sortedAttackers.sort(Comparator.comparingInt(c -> attackingCmd.contains(c) ? 0 : 1));
        }
        return sortedAttackers;"""),
    ("if (attacker.getNetCombatDamage() > damageAbsorbed) {",
     """if (attacker.getNetCombatDamage() > damageAbsorbed
                        && !(attacker.isCommander()
                            && ComputerUtilCombat.getLifeThreateningCommanders(ai, combat).contains(attacker))) {"""),
)

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.root / "forge-ai/src/main/java/forge/ai/AiBlockController.java"
    raw = path.read_bytes()
    newline = "\r\n" if b"\r\n" in raw else "\n"
    text = raw.decode().replace("\r\n", "\n")
    for old, new in EDITS:
        if text.count(new) == 1 and old not in text.replace(new, ""):
            continue
        if args.check or text.count(old) != 1 or new in text:
            raise SystemExit("Unexpected commander blocker source: " + old)
        text = text.replace(old, new)
    if not args.check:
        path.write_bytes(text.replace("\n", newline).encode())

if __name__ == "__main__":
    main()
