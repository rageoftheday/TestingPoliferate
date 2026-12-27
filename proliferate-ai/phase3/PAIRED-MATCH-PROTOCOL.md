# Phase 3 paired live match protocol

**Purpose:** distinguish actual gameplay from compilation and hand-authored fixture assertions. This is a smoke benchmark until a substantially larger, predeclared sample with completed results exists.

## Reproduce

Run GitHub Actions `phase3-paired-live-matches.yml` on the Phase 3 branch. It reconstructs and checksum-verifies the same 185-file Phase 2 archive, applies the guarded runtime overlay and Phase 3 production sources using the exact workflow revision. It adds only the dedicated match fixture; no Untap cases are removed (the workflow selects this specific match test, not the full suite).

- Forge pin: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Java 17, Maven and virtual display.
- Development push: three independent seed blocks (50012–50015, 50016–50019, 50020–50023), four pairs per format per block, 48 games total. Manual input `pairs` accepts 1–4 pairs per format in one block; `seed_base` chooses the first seed.
- Four-player Commander: pinned Draconic Destruction, First Flight, Grave Danger, Chaos Incarnate starter precons.
- Two-player Constructed: pinned Abzan Siege and Arcane Tempo precons.
- Both games in each pair use identical decks, deck checksums, seat order and seed (`seed_base + pair index`); the Phase 3 seats are complemented. Every seat/deck runs both policies. All other SmartAi defaults and strong-AI settings stay the same. No legacy global SmartAi.test mutation.
- All seats have identical Strong AI configuration and AI thinking limit. Time budgets can still introduce run-to-run variation; seeded inputs are reproducible, not a guarantee of identical move sequences.
- Turn caps: 60 Commander, 40 Constructed. Per-game wall-clock limit 300 seconds, AI timeout 2 seconds. Natural outcomes are WIN/LOSS/DRAW. Turn caps are CENSORED; timeouts also CENSORED and fail the test. A stuck worker fails closed.

## Evidence

Each artifact `phase3-paired-live-matches-seed-<base>` contains `results.csv` (raw per-seat result, seed, deck SHA-256, phase assignment, termination, game/own turns, last surviving turn, final life, max observed mana sources, combat damage taken, spells cast, elapsed time) and `events.csv` (turn starts, spell casts, combat-damage events), plus Surefire reports and baseline verification.

The workflow validates complementary assignments and identical seeds/decks/checksums for every seat, expected row counts and recorded events. It prints observed natural wins/losses/draws and censored results separately. The recorded events are gameplay traces, not exhaustive AI decision explanations; missed-lethal instrumentation and stronger statistical evaluation remain open.

**Current status:** first run [51866192505](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866192505) failed before gameplay: raw.githubusercontent.com returned HTTP 503 while fetching the manifest on all four attempts. The next candidate obtains the archive and manifest from pinned Git checkout, checks the archive SHA-256 and each of the 185 source entries locally, then runs the same fixture. Local archive dry-run verified 185/185; an altered archive was rejected at 184/185. No match outcomes or win-rate claims until results have been collected and inspected.

## Reconstruction inputs

The backup archive is pinned to commit `f0a17b17e636f29c034947b3b3be4730ab8ce2e8`, Git blob `ed8d99d14688c786440d3bd35b8479796c794097`, archive SHA-256 `31b4515c4d05f89278ddeb40d384d95d1e627aad174d92e82269b482c2adec2f`. The manifest is checked out with the candidate branch. Explicit local `--archive` mode fails closed on an invalid entry and makes no raw HTTP requests. All source guards, production overlays and test criteria are unchanged.


## Latest clean exploratory checkpoint

[51905172365](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51905172365): all 16 games terminated naturally, 48 per-seat rows and 1,320 gameplay events. Zero classified critical warnings and zero simulation/event diagnostics. Commander observed Phase 3 31.25% (5/16 seats) vs Phase 2 18.75% (3/16); both Constructed 50% (4/8). Repeat seed families are not independent evidence and the small paired sample does not prove superiority. Missed-lethal and exhaustive decision explanations are still missing.

## Combat decision telemetry (verified on live paired runs)

The paired event trace additionally records actual attack and block declarations, with a narrowly defined `DECLINED_OPEN_BOARD_LETHAL_ESTIMATE` event when an empty attack could instead have declared a legal tax-free attack against an opponent with no creatures and sufficient estimated unblocked non-infect damage. The live combat constraints are checked without changing the declared combat. This is a review signal, **not a proven missed win**: unknown responses, replacement effects, other attackers and other lethal lines are not exhaustively simulated. The summary joins events by seed/game/seat and counts per policy, including distinct turn counts to avoid conflating multiple possible opponents with multiple turns.


## Independent aggregate integrity audit — December 26

The `phase3-paired-aggregate` artifact contains `blocks.json`, `results.csv`, `events.csv` and `summary.json`. After downloading the aggregate ZIP, run the independent read-only verifier, explicitly supplying the actual source commit and workflow ID:

```sh
python proliferate-ai/phase3/verify_paired_evidence.py aggregate.zip --source 13a54a2af12e3c25229dd71dbb338b734f12e371 --run 52041646564
python -m unittest discover -s proliferate-ai/phase3 -p 'test_verify_paired_evidence.py' -v
```

The verifier checks all seed blocks, source and workflow provenance, exact format/game/seat identity, complementary phase assignment, consistent deck/hash, all game-level outcomes, chronological events (including non-decision events), and reconciles every seat's `own_turns`, `spells_cast`, and `combat_damage_taken` against the unaggregated event trace. Capped games remain censored; timeout results are not accepted. It reports empty attack declarations separately from narrow open-board lethal estimates; empty declarations are not eligible lethal opportunities. It does not replay or prove tactical optimality. The historical aggregate [17949317163](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52041646564/artifacts/17949317163), SHA-256 `c48bed906f72f5ccff637fc40c2d8040b557db1657e15b76b99b1b10ac968395`, passed 432/432 metric reconciliations, 48/48 natural games, all 144 seat rows and all 10,833 event rows. Unit tests: 11/11 locally passing, including negative cases for data tampering, phase/deck/source drift, bad outcomes and missing/mismatched telemetry. This verifier is independent of the original aggregate summary. Current integrated 213-file paired run [52043488592](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488592) remains pending at this update.

| Format | Policy | Attack declarations | Empty declarations | Narrow lethal estimates | MC decision records |
|---|---|---:|---:|---:|---:|
| Commander | Phase 2 | 528 | 331 | 0 | 1415 |
| Commander | Phase 3 | 520 | 330 | 0 | 1447 |
| Constructed | Phase 2 | 254 | 171 | 0 | 651 |
| Constructed | Phase 3 | 254 | 170 | 0 | 657 |

Coverage: **1,556 attack declarations, 1,002 empty declarations**; absence of narrow lethal-estimate events is not proof that no lethal was missed. Broader legal attack/stack alternatives and response options are not exhaustively recorded. No acceptance scope was reduced.

## December 27 independent seed comparison

Downloaded and counted results.csv and events.csv from [50012–50023](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52081213022/artifacts/17965358345) and [50024–50035](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52150674933/artifacts/17993491078). Between revisions 19e5814 and 5a2a726 only documentation, regression fixture ordering and workflow configuration changed. The paired runtime was unchanged. Each sample contains 48 games, 144 seat records and 432 verified counter comparisons. Seat observations within one game are dependent.

| Seeds | Format | Phase | W/L/D | Censored | Mean last surviving turn | Mean peak mana sources | Mean combat damage taken | Mean spells |
|---|---|---|---|---|---|---|---|---|
| 50012–23 | Commander | 2 | 13/33/0 | 2 | 39.40 | 9.35 | 28.12 | 11.92 |
| 50012–23 | Commander | 3 | 10/36/0 | 2 | 39.44 | 9.21 | 31.52 | 11.73 |
| 50012–23 | Constructed | 2 | 12/12/0 | 0 | 21.42 | 8.54 | 15.46 | 13.88 |
| 50012–23 | Constructed | 3 | 12/12/0 | 0 | 21.42 | 8.54 | 15.25 | 13.88 |
| 50024–35 | Commander | 2 | 12/36/0 | 0 | 39.69 | 9.77 | 37.19 | 13.31 |
| 50024–35 | Commander | 3 | 12/36/0 | 0 | 40.52 | 10.23 | 31.71 | 13.73 |
| 50024–35 | Constructed | 2 | 11/13/0 | 0 | 17.12 | 7.00 | 14.17 | 9.75 |
| 50024–35 | Constructed | 3 | 13/11/0 | 0 | 17.12 | 6.92 | 12.46 | 9.83 |

Means include observed censored rows. Across both samples, natural seat wins were 22/94 vs 25/94 in Commander and 25/48 vs 23/48 in Constructed (Phase 3 first). Results vary by seed block. Keep format preservation open.

The traces contain 22,596 events including 7,947 Monte Carlo decisions, 656 response decisions within those, 2,982 attack declarations and 1,936 empty declarations. Zero open-board estimates were flagged. This cannot rule out missed wins from partial attacks, blockers, stack interactions or commander damage. Retain the broader decision-analysis gate.

## Held attacker review, December 27

[Run 52153851969](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52153851969) on e5fe921 passed all three blocks and reconciliation. [Raw artifact 17994523253](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52153851969/artifacts/17994523253) repeats seeds 50024–50035. Do not count these as additional independent seeds.

HELD_ATTACK_LETHAL_ESTIMATE keeps every chosen attack and tests adding one untaxed creature against a player. It checks attack constraints, excludes damage with a potential blocker or known prevention, and separately compares projected damage against life or the original commander's accumulated damage. The life check supplements the prior empty-declaration check. Commander checks include empty declarations.

The 48 games yielded 144 seats, 10,748 events, 3,719 picker decisions and 1,457 attack declarations (964 empty and 493 nonempty). Neither detector flagged a candidate. Synthetic verifier checks accepted 17 plus 4 and rejected 17 plus 3 at the commander threshold. A positive in-engine fixture is still needed. Joint changes to multiple attackers, attack taxes, spells and responses can change outcomes outside this measurement.

| Format | Policy | W/L/D | Mean last surviving turn | Mean peak mana sources |
|---|---|---|---|---|
| Commander | Phase 2 | 11/37/0 | 39.98 | 9.67 |
| Commander | Phase 3 | 13/35/0 | 40.85 | 10.25 |
| Constructed | Phase 2 | 13/11/0 | 17.38 | 6.92 |
| Constructed | Phase 3 | 11/13/0 | 17.38 | 6.96 |

No seats were censored. The Constructed result reversed from the prior run on these seeds. Preserve both results and keep format non-regression open.

## Seed 50024 policy controls

[Run 52165398301](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52165398301) used four repetitions of each two-game setup. Only the disposable fixture changed. All games ended naturally. Each policy assignment and deck identity was checked.

| Policies | Arcane Tempo wins | Abzan Siege wins |
|---|---:|---:|
| Both Phase 2 | 4 | 4 |
| Both Phase 3 | 8 | 0 |
| Swapped | 8 | 0 |

The swapped arm split policy wins 4–4. Baseline-only winner variation proves the seed alone does not reproduce the result. It does not explain why Abzan failed to win in the other two arms. Earlier traces first diverged in turn-three MAIN rollout counts (8–24). FlatMonteCarloPicker uses wall-clock deadlines, so rollout counts can vary even with a fixed random seed. This is a possible contributor, not a confirmed cause. These 24 games represent one seed. Do not pool them as independent samples or mark preservation complete.
