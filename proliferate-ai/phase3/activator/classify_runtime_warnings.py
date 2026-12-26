#!/usr/bin/env python3
"""Summarize actionable Forge AI diagnostics without hiding real failures."""
import argparse
import collections
import json
import re
from pathlib import Path

PATTERNS = {
    "missing_activator_preview": re.compile(r"Did not have activator set in SpellAbility_Condition\.checkConditions\(\)"),
    "default_confirm_action": re.compile(r"Warning: default .* implementation of confirmAction"),
    "invalid_attack_declaration": re.compile(r"AI Attack declaration invalid"),
    "monte_carlo_fallback": re.compile(r"Flat Monte Carlo rollout failed"),
    "game_copier_mapping": re.compile(r"Couldn't map "),
    "missing_mana_or_color": re.compile(r"has neither ManaCost nor Color"),
    "zone_correction": re.compile(r"Correcting zone for (?P<card>.+?) \((?P<id>\d+)\)"),
}
CRITICAL = {"invalid_attack_declaration", "monte_carlo_fallback", "game_copier_mapping"}

def classify(lines):
    counts = collections.Counter()
    examples = {}
    zone_cards = collections.Counter()
    for line in lines:
        for name, pattern in PATTERNS.items():
            if pattern.search(line):
                counts[name] += 1
                examples.setdefault(name, line.strip()[:400])
                if name == "zone_correction":
                    zone_cards[(pattern.search(line).group("card"), pattern.search(line).group("id"))] += 1
    return {"counts": {k: counts[k] for k in PATTERNS},
            "examples": examples,
            "zone_corrections_by_card": [{"card": card, "id": card_id, "count": count}
                for (card, card_id), count in sorted(zone_cards.items(), key=lambda item: (-item[1], item[0]))],
            "critical_total": sum(counts[k] for k in CRITICAL)}

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("log", type=Path)
    parser.add_argument("--fail-on-critical", action="store_true")
    parser.add_argument("--fail-on-activator", action="store_true")
    args = parser.parse_args()
    report = classify(args.log.read_text(encoding="utf-8", errors="replace").splitlines())
    print(json.dumps(report, indent=2))
    if args.fail_on_critical and report["critical_total"]:
        raise SystemExit(2)
    if args.fail_on_activator and report["counts"]["missing_activator_preview"]:
        raise SystemExit(3)

if __name__ == "__main__":
    main()
