#!/usr/bin/env python3
"""Summarize paired live AI games without treating seats as independent matches."""
import argparse
import csv
import json
from collections import defaultdict
from pathlib import Path

METRICS = ("own_turns", "last_surviving_turn", "max_mana_sources",
           "combat_damage_taken", "spells_cast")
RESULTS = {"WIN", "LOSS", "DRAW", "CENSORED"}

def analyze(rows):
    grouped = defaultdict(list)
    for row in rows:
        if row["result"] not in RESULTS:
            raise ValueError("Unknown outcome: " + str(row))
        if row["termination"] not in {"NATURAL", "TURN_CAP"}:
            raise ValueError("Invalid termination: " + str(row))
        if row["termination"] == "TURN_CAP" and row["result"] != "CENSORED":
            raise ValueError("Turn-capped result was not censored")
        key = (row["format"], row["pair"], row["seat"])
        grouped[key].append(row)
    by_format = defaultdict(list)
    seeds = defaultdict(dict)
    for key, games in grouped.items():
        if len(games) != 2 or {g["game"] for g in games} != {"0", "1"}:
            raise ValueError("Expected two seat-swapped games for " + str(key))
        if {g["phase3"] for g in games} != {"true", "false"}:
            raise ValueError("Phase assignment not complementary: " + str(key))
        for field in ("seed", "deck", "deck_sha256"):
            if games[0][field] != games[1][field]:
                raise ValueError("Unmatched " + field + ": " + str(key))
        fmt, pair, _seat = key
        prior_seed = seeds[fmt].get(pair)
        if prior_seed is not None and prior_seed != games[0]["seed"]:
            raise ValueError("Inconsistent seed within pair: " + str(key))
        seeds[fmt][pair] = games[0]["seed"]
        by_format[fmt].extend(games)
    # Within-seat comparisons control for the same deck and seat position.
    # Do not assign a win/loss delta to a censored pair.
    paired_by_format = defaultdict(list)
    for (fmt, pair, seat), games in grouped.items():
        p3 = next(g for g in games if g["phase3"] == "true")
        p2 = next(g for g in games if g["phase3"] == "false")
        natural = p3["termination"] == p2["termination"] == "NATURAL"
        paired_by_format[fmt].append({
            "pair": pair, "seat": seat, "deck": p3["deck"],
            "phase3_result": p3["result"], "phase2_result": p2["result"],
            "natural_both": natural,
            "win_delta": (int(p3["result"] == "WIN") - int(p2["result"] == "WIN")) if natural else None,
            "metric_deltas": {m: round(float(p3[m]) - float(p2[m]), 3) for m in METRICS},
        })
    for fmt, pair_seeds in seeds.items():
        if len(set(pair_seeds.values())) != len(pair_seeds):
            raise ValueError("Distinct pairs reuse a seed in " + fmt)
    report = {"warning": "Exploratory descriptive statistics only; seats in a multiplayer game are correlated. No superiority claim or significance test.", "formats": {}}
    for fmt, games in sorted(by_format.items()):
        policies = {}
        for flag, label in (("false", "phase2"), ("true", "phase3")):
            selected = [g for g in games if g["phase3"] == flag]
            counts = {name: sum(g["result"] == name for g in selected) for name in sorted(RESULTS)}
            natural = counts["WIN"] + counts["LOSS"] + counts["DRAW"]
            metrics = {m: round(sum(float(g[m]) for g in selected) / len(selected), 3) for m in METRICS}
            policies[label] = {"seats": len(selected), "outcomes": counts,
                               "natural_win_rate": round(counts["WIN"] / natural, 4) if natural else None,
                               "mean_metrics_all_seats": metrics}
        report["formats"][fmt] = {
            "paired_seats": {
                "natural_both": sum(p["natural_both"] for p in paired_by_format[fmt]),
                "mean_metric_deltas_natural_pairs": {
                    metric: (round(sum(p["metric_deltas"][metric] for p in paired_by_format[fmt]
                                       if p["natural_both"]) /
                                   sum(p["natural_both"] for p in paired_by_format[fmt]), 3)
                             if any(p["natural_both"] for p in paired_by_format[fmt]) else None)
                    for metric in METRICS
                },
                "phase3_better": sum(p["win_delta"] == 1 for p in paired_by_format[fmt]),
                "phase2_better": sum(p["win_delta"] == -1 for p in paired_by_format[fmt]),
                "tied": sum(p["win_delta"] == 0 for p in paired_by_format[fmt]),
                "censored_pairs": sum(not p["natural_both"] for p in paired_by_format[fmt]),
                "by_deck": {
                    deck: {
                        "phase3_better": sum(p["win_delta"] == 1 for p in paired_by_format[fmt] if p["deck"] == deck),
                        "phase2_better": sum(p["win_delta"] == -1 for p in paired_by_format[fmt] if p["deck"] == deck),
                        "tied": sum(p["win_delta"] == 0 for p in paired_by_format[fmt] if p["deck"] == deck),
                        "censored_pairs": sum(not p["natural_both"] for p in paired_by_format[fmt] if p["deck"] == deck),
                    } for deck in sorted({p["deck"] for p in paired_by_format[fmt]})
                },
                "rows": sorted(paired_by_format[fmt], key=lambda p: (int(p["pair"]), int(p["seat"]))),
            },
            "pairs": len({g["pair"] for g in games}),
            "games": len({(g["pair"], g["game"]) for g in games}),
            "policies": policies,
            "phase3_minus_phase2_natural_win_rate": (
                round(policies["phase3"]["natural_win_rate"] - policies["phase2"]["natural_win_rate"], 4)
                if policies["phase3"]["natural_win_rate"] is not None
                and policies["phase2"]["natural_win_rate"] is not None else None),
        }
    return report

def summarize_decisions(rows, events):
    """Join recorded public gameplay decisions to the exact seat and seed."""
    keys = ("format", "pair", "game", "seed", "seat")
    identity = {tuple(row[k] for k in keys): row["phase3"] for row in rows}
    kinds = ("ATTACK_DECLARATION", "BLOCK_DECLARATION", "DECLINED_OPEN_BOARD_LETHAL_ESTIMATE", "FLAT_MC_DECISION")
    totals = {fmt: {policy: {kind: 0 for kind in kinds}
                    for policy in ("phase2", "phase3")}
              for fmt in sorted({row["format"] for row in rows})}
    estimated_turns = set()
    rollout = {fmt: {policy: {"reasons": {}, "contexts": {}, "candidates": 0,
                             "rollouts": 0, "pruned": 0, "decided": 0, "hold": 0}
                     for policy in ("phase2", "phase3")}
               for fmt in totals}
    for event in events:
        if event["event"] not in kinds:
            continue
        key = tuple(event[k] for k in keys)
        if key not in identity:
            raise ValueError("Unmatched combat decision event: " + str(key))
        policy = "phase3" if identity[key] == "true" else "phase2"
        totals[event["format"]][policy][event["event"]] += 1
        if event["event"] == kinds[2]:
            estimated_turns.add((event["format"], policy, key, event["turn"]))
        elif event["event"] == "FLAT_MC_DECISION":
            fields = dict(part.split("=", 1) for part in event["detail"].split(";"))
            if set(fields) != {"context", "reason", "candidates", "rollouts", "pruned", "decided", "hold"}:
                raise ValueError("Incomplete Monte Carlo decision: " + str(event))
            if not fields["reason"] or not fields["context"] or any(fields[k] not in {"true", "false"} for k in ("decided", "hold")):
                raise ValueError("Invalid Monte Carlo decision: " + str(event))
            target = rollout[event["format"]][policy]
            for key_name, field in (("reasons", "reason"), ("contexts", "context")):
                counter = target[key_name]
                counter[fields[field]] = counter.get(fields[field], 0) + 1
            for field in ("candidates", "rollouts", "pruned"):
                value = int(fields[field])
                if value < 0:
                    raise ValueError("Negative Monte Carlo decision counter: " + str(event))
                target[field] += value
            for field in ("decided", "hold"):
                target[field] += int(fields[field] == "true")
    for fmt, policies in totals.items():
        for policy, counts in policies.items():
            counts["distinct_turns_with_estimate"] = sum(
                entry[0] == fmt and entry[1] == policy for entry in estimated_turns)
            counts["flat_mc"] = rollout[fmt][policy]
    return {
        "warning": ("Only observed empty attacks with a legal tax-free open-board lethal damage estimate. "
                    "Not confirmed missed wins; excludes blockers, other damage paths, responses and many decisions. "
                    "Flat MC entries are picker decisions, not proof of actions or strategic quality."),
        "formats": totals,
    }

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("results", type=Path)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--events", type=Path)
    args = parser.parse_args()
    with args.results.open(newline="", encoding="utf-8") as handle:
        rows = list(csv.DictReader(handle))
    if not rows:
        raise SystemExit("No match results to analyze")
    report = analyze(rows)
    if args.events is not None:
        with args.events.open(newline='', encoding='utf-8') as handle:
            report['decision_observations'] = summarize_decisions(rows, list(csv.DictReader(handle)))
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(report, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print(json.dumps(report, indent=2, sort_keys=True))

if __name__ == "__main__":
    main()
