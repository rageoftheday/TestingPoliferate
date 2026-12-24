"""Read-only audit of Forge combo-list entries in a packaged Proliferate ZIP.
Catalog matches are evidence of listing, not evidence of playable or winning lines.
"""
import argparse
import json
import zipfile
from pathlib import Path

LISTS = ("ai-combos.txt", "commander-bracket-combos.txt", "ai-commander-combos.txt")


def normalize(name):
    return " ".join(name.casefold().split())


def read_catalog(package):
    result = {}
    with zipfile.ZipFile(package) as archive:
        for name in LISTS:
            matches = [n for n in archive.namelist()
                       if n.replace("\\", "/").endswith("/res/lists/" + name)]
            if len(matches) != 1:
                raise ValueError(f"Expected exactly one {name}, found {len(matches)}")
            rows = []
            for number, line in enumerate(archive.read(matches[0]).decode("utf-8-sig").splitlines(), 1):
                line = line.split("#", 1)[0].strip()
                if not line:
                    continue
                fields = [s.strip() for s in line.split("|")]
                if name == LISTS[0]:
                    kind, slots = fields[0], fields[2:]
                    valid = kind in ("win", "lock") and len(fields) >= 4 and bool(fields[1])
                else:
                    kind, slots = fields[0], fields[1:]
                    valid = kind in ("early_game", "late_game") and len(fields) == 3
                alternatives = [[normalize(a) for a in slot.split(" / ")] for slot in slots]
                if not valid or not all(all(a for a in slot) for slot in alternatives):
                    raise ValueError(f"Malformed catalog row {name}:{number}")
                rows.append((number, alternatives))
            result[name] = rows
    return result


def full_match(slots, cards):
    """A full recipe requires distinct queried cards to fill every slot."""
    if len(slots) != len(cards):
        return False
    def visit(index, used):
        if index == len(slots):
            return True
        return any(i not in used and card in slots[index] and visit(index + 1, used | {i})
                   for i, card in enumerate(cards))
    return visit(0, set())


def audit(catalog, cards, recipes):
    result = {"entry_counts": {name: len(rows) for name, rows in catalog.items()},
              "cards": {}, "recipes": {}}
    for card in cards:
        query = normalize(card)
        result["cards"][card] = {
            name: [number for number, slots in rows if any(query in slot for slot in slots)]
            for name, rows in catalog.items()
        }
    for recipe in recipes:
        names = [normalize(c) for c in recipe.split("|")]
        if len(names) < 2 or not all(names):
            raise ValueError("Recipe must contain two or more nonblank card names separated by |")
        result["recipes"][recipe] = {
            name: [number for number, slots in rows if full_match(slots, names)]
            for name, rows in catalog.items()
        }
    return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", type=Path)
    parser.add_argument("--card", action="append", default=[])
    parser.add_argument("--recipe", action="append", default=[], help="Card A|Card B|Card C")
    args = parser.parse_args()
    try:
        result = audit(read_catalog(args.package), args.card, args.recipe)
    except (OSError, zipfile.BadZipFile, ValueError) as e:
        parser.exit(1, f"Audit failed: {e}\n")
    print(json.dumps(result, indent=2, ensure_ascii=True))
    print("Catalog evidence only; no game simulation or strategic validation.", file=__import__("sys").stderr)


if __name__ == "__main__":
    main()
