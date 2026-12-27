#!/usr/bin/env python3
"""Independently cross-check raw aggregated paired Forge evidence.

Read only the raw CSV/JSON. No simulation, replay, or inference of missing wins.
Fail closed on malformed/incomplete aggregate or unjoined event rows.
"""
import argparse
import csv
import io
import json
import re
from collections import Counter, defaultdict
from pathlib import Path
from zipfile import ZipFile

FORGE_PIN = "50b6a8fa93451e515a292cabe90690a4a1dbe299"
SEATS = {"Commander": 4, "Constructed": 2}
KEY = ("format", "pair", "game", "seed", "seat")
GAME = KEY[:-1]
KINDS = {"TURN", "SPELL", "COMBAT_DAMAGE_TAKEN", "ATTACK_DECLARATION",
         "BLOCK_DECLARATION", "BLOCK_OPTIONS_SNAPSHOT", "HELD_ATTACK_LETHAL_ESTIMATE", "FLAT_MC_DECISION", "DECLINED_OPEN_BOARD_LETHAL_ESTIMATE"}
NONNEGATIVE = ("game_turns", "own_turns", "last_surviving_turn",
               "max_mana_sources", "combat_damage_taken", "spells_cast", "elapsed_ms")

def require(ok, message):
    if not ok:
        raise ValueError(message)

def key(row, fields):
    return tuple(row[k] for k in fields)

def integer(value, label, minimum=0):
    if not re.fullmatch(r"-?\d+", str(value)) or int(value) < minimum:
        raise ValueError("Invalid " + label + ": " + str(value))
    return int(value)

def verify(rows, events, blocks, source, run, bases, pairs=4):
    require(re.fullmatch(r"[0-9a-f]{40}", source), "Invalid expected source")
    require(pairs > 0 and len(set(bases)) == len(bases) and bool(bases),
            "Invalid expected blocks")
    seeds = {base + i: i for base in bases for i in range(pairs)}
    require(len(seeds) == len(bases) * pairs, "Overlapping expected seed blocks")
    require(len(blocks) == len(bases), "Wrong block count")
    seen_bases = set()
    for block in blocks:
        base = block["seed_base"]
        require(base in bases and base not in seen_bases, "Unexpected/duplicate seed block")
        require(block["source_commit"] == source and str(block["workflow_run"]) == str(run)
                and block["forge_pin"] == FORGE_PIN and block["pairs_per_format"] == pairs,
                "Block provenance mismatch")
        integer(block["workflow_attempt"], "workflow attempt", 1)
        seen_bases.add(base)
    identity, games, decks = {}, defaultdict(list), {}
    for row in rows:
        ident = key(row, KEY)
        require(ident not in identity, "Duplicate seat row: " + str(ident))
        fmt, pair, game, seed_text, seat_text = ident
        seed = integer(seed_text, "seed")
        seat = integer(seat_text, "seat")
        require(fmt in SEATS and seed in seeds and pair == seed_text and game in {"0", "1"}
                and seat < SEATS[fmt], "Unexpected seat identity: " + str(ident))
        require(row["phase3"] == str((seat + seeds[seed]) % 2 == int(game)).lower(),
                "Incorrect complementary phase assignment: " + str(ident))
        require(bool(row["deck"]) and re.fullmatch(r"[0-9a-f]{64}", row["deck_sha256"]),
                "Missing deck or hash: " + str(ident))
        deck = (row["deck"], row["deck_sha256"])
        require(decks.setdefault((fmt, seat), deck) == deck, "Deck drift: " + str(ident))
        for field in NONNEGATIVE:
            integer(row[field], field)
        integer(row["final_life"], "final_life", -2**31)
        require(int(row["own_turns"]) <= int(row["last_surviving_turn"]) <= int(row["game_turns"]),
                "Impossible turn metrics: " + str(ident))
        identity[ident] = row
        games[key(row, GAME)].append(row)
    expected_games = {(fmt, str(seed), game, str(seed)) for fmt in SEATS
                      for seed in seeds for game in ("0", "1")}
    require(set(games) == expected_games, "Missing or unexpected games")
    for game, seats in games.items():
        require({int(r["seat"]) for r in seats} == set(range(SEATS[game[0]])),
                "Incomplete seats: " + str(game))
        for metric in ("termination", "game_turns", "elapsed_ms"):
            require(len({r[metric] for r in seats}) == 1, "Game-level disagreement: " + metric)
        term = seats[0]["termination"]
        results = Counter(r["result"] for r in seats)
        require((term == "NATURAL" and (results == {"WIN": 1, "LOSS": len(seats)-1}
                 or results == {"DRAW": len(seats)}))
                or (term == "TURN_CAP" and results == {"CENSORED": len(seats)}),
                "Invalid game outcome: " + str(game))
    counts, amounts, turn_events, last_event_turn = Counter(), Counter(), defaultdict(list), {}
    empty_declarations = set()
    declarations = set()
    observations = {fmt: {policy: Counter() for policy in ("phase2", "phase3")} for fmt in SEATS}
    for event in events:
        ident = key(event, KEY)
        require(ident in identity, "Unjoined event: " + str(ident))
        row = identity[ident]
        kind = event["event"]
        require(kind in KINDS, "Unrecognized event: " + kind)
        game = key(event, GAME)
        turn = integer(event["turn"], "event turn")
        require(turn <= int(row["game_turns"]) and turn >= last_event_turn.get(game, 0),
                "Event turn outside chronological game trace: " + str(ident))
        last_event_turn[game] = turn
        counts[ident, kind] += 1
        policy = "phase3" if row["phase3"] == "true" else "phase2"
        counter = observations[row["format"]][policy]
        counter[kind] += 1
        if kind == "BLOCK_OPTIONS_SNAPSHOT":
            require(re.fullmatch(
                r"life=-?\d+;attacker=\d+;power=-?\d+;assigned=\[.*\];"
                r"creatures=id:tapped:pairwise:power:toughness"
                r"(?:\|\d+:(?:true|false):(?:true|false):-?\d+:-?\d+)*",
                event["detail"]), "Invalid block options snapshot")
        elif kind == "TURN":
            turn_events[game].append(turn)
        elif kind == "COMBAT_DAMAGE_TAKEN":
            amounts[ident] += integer(event["detail"], "damage")
        elif kind == "ATTACK_DECLARATION":
            declarations.add((ident, turn))
            if event["detail"] == "{}":
                counter["empty_attack_declarations"] += 1
                empty_declarations.add((ident, turn))
        elif kind == "HELD_ATTACK_LETHAL_ESTIMATE":
            m = re.fullmatch(r"defender=(\d+);route=(life|commander);threshold=(\d+);committed=(\d+);held=(\d+);source=(\d+)", event["detail"])
            require(m is not None and (ident, turn) in declarations, "Missing declaration or malformed held attack")
            defender, route, threshold, committed, held, source = m.groups()
            require(0 <= int(defender) < SEATS[row["format"]] and defender != row["seat"],
                    "Invalid held attack defender")
            require(int(committed) < int(threshold) <= int(committed) + int(held), "Invalid held damage")
            if route == "commander":
                require(row["format"] == "Commander" and int(threshold) == 21 and int(source) > 0,
                        "Invalid commander estimate")
        elif kind == "DECLINED_OPEN_BOARD_LETHAL_ESTIMATE":
            match = re.fullmatch(r"defender=(\d+);life=(\d+);unblocked_damage=(\d+);attackers=\[(.+)\]",
                                 event["detail"])
            require(match is not None and (ident, turn) in empty_declarations,
                    "Lethal estimate without matching empty declaration")
            defender, life, damage = map(int, match.groups()[:3])
            require(defender != int(row["seat"]) and defender < SEATS[row["format"]]
                    and life > 0 and damage >= life, "Invalid lethal estimate")
    for ident, row in identity.items():
        for field, kind in (("own_turns", "TURN"), ("spells_cast", "SPELL")):
            require(int(row[field]) == counts[ident, kind], "Counter mismatch: " + field + " " + str(ident))
        require(int(row["combat_damage_taken"]) == amounts[ident], "Damage mismatch: " + str(ident))
    for game, seats in games.items():
        # The turn-cap callback stops the game before recording that turn.
        final_turn = int(seats[0]["game_turns"]) - (seats[0]["termination"] == "TURN_CAP")
        require(turn_events[game] == list(range(1, final_turn + 1)), "Incomplete turn trace: " + str(game))
    for fmt in SEATS:
        for policy in observations[fmt]:
            c = observations[fmt][policy]
            require(c["FLAT_MC_DECISION"] > 0 and c["ATTACK_DECLARATION"] > 0,
                    "Missing decision trace for " + fmt + " " + policy)
            for kind in sorted(KINDS | {"empty_attack_declarations"}):
                c.setdefault(kind, 0)
    return {"source_commit": source, "workflow_run": str(run),
            "seed_bases": sorted(bases), "games": len(games), "seats": len(identity),
            "events": len(events), "counter_reconciliations": 3 * len(identity),
            "natural_games": sum(seats[0]["termination"] == "NATURAL" for seats in games.values()),
            "observations": observations,
            "limitations": ("Empty-attack counts are declaration coverage, not eligible lethal opportunities. "
                            "The existing missed-lethal estimate excludes most legal winning lines. "
                            "Raw consistency does not establish optimality or general superiority.")}

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("artifact", type=Path)
    p.add_argument("--source", required=True)
    p.add_argument("--run", required=True)
    p.add_argument("--bases", nargs="+", type=int, default=[50012, 50016, 50020])
    p.add_argument("--pairs", type=int, default=4)
    args = p.parse_args()
    with ZipFile(args.artifact) as z:
        for name in ("blocks.json", "results.csv", "events.csv"):
            require(z.namelist().count(name) == 1, "Missing or duplicate file: " + name)
        blocks = json.loads(z.read("blocks.json"))
        rows = list(csv.DictReader(io.TextIOWrapper(z.open("results.csv"), encoding="utf-8", newline="")))
        events = list(csv.DictReader(io.TextIOWrapper(z.open("events.csv"), encoding="utf-8", newline="")))
    print(json.dumps(verify(rows, events, blocks, args.source, args.run, args.bases, args.pairs),
                     indent=2, sort_keys=True))

if __name__ == "__main__":
    main()
