"""Inventory the Forge card script metadata in a Proliferate release ZIP.
Counts are script/line counts, not unique Oracle cards or tested AI capabilities.
"""
import argparse
import collections
import io
import json
import re
import zipfile

PREFIXES = {
    "A": "ability", "T": "trigger", "S": "static", "R": "replacement",
    "K": "keyword", "SVar": "svar",
}


def inventory(cards):
    counts = collections.Counter()
    apis = collections.Counter()
    exclusions = []
    for item in cards.infolist():
        if item.is_dir() or not item.filename.lower().endswith(".txt"):
            continue
        source = cards.read(item).decode("utf-8-sig")
        counts["card_scripts"] += 1
        if re.search(r"^AI:.*RemoveDeck:All", source, re.M):
            counts["ai_remove_deck_all"] += 1
            exclusions.append(item.filename)
        if "AILogic$" in source:
            counts["scripts_with_ai_logic"] += 1
        for prefix, name in PREFIXES.items():
            lines = re.findall(r"^" + prefix + r":.*", source, re.M)
            counts[name + "_lines"] += len(lines)
            if lines:
                counts["scripts_with_" + name] += 1
            if prefix == "A":
                for line in lines:
                    match = re.search(r"\b(SP|AB|DB)\$\s*(\w+)", line)
                    if match:
                        apis[match.group(2)] += 1
                        counts[{"SP": "spell", "AB": "activated", "DB": "sub"}[match.group(1)] + "_ability_lines"] += 1
    return {"counts": dict(sorted(counts.items())),
            "ability_apis": dict(apis.most_common()),
            "ai_remove_deck_all_scripts": sorted(exclusions)}


def audit_package(package):
    with zipfile.ZipFile(package) as outer:
        matches = [name for name in outer.namelist()
                   if name.replace("\\", "/").endswith("/res/cardsfolder/cardsfolder.zip")]
        if len(matches) != 1:
            raise ValueError(f"Expected one packed card script archive, found {len(matches)}")
        with zipfile.ZipFile(io.BytesIO(outer.read(matches[0]))) as cards:
            return inventory(cards)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("release_zip")
    parser.add_argument("--include-exclusions", action="store_true")
    args = parser.parse_args()
    try:
        result = audit_package(args.release_zip)
    except (OSError, ValueError, zipfile.BadZipFile) as exc:
        parser.exit(1, f"Audit failed: {exc}\n")
    if not args.include_exclusions:
        del result["ai_remove_deck_all_scripts"]
    print(json.dumps(result, indent=2, ensure_ascii=True))


if __name__ == "__main__":
    main()
