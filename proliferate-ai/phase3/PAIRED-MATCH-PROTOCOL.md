# Phase 3 paired live match protocol

**Purpose:** distinguish actual gameplay from compilation and hand-authored fixture assertions. This is a smoke benchmark until a substantially larger, predeclared sample with completed results exists.

## Reproduce

Run GitHub Actions `phase3-paired-live-matches.yml` on the Phase 3 branch. It reconstructs and checksum-verifies the same 185-file Phase 2 archive, applies the documented guards, then installs the five live Phase 3 production sources. It adds only the dedicated match fixture; no Untap cases are removed (the workflow selects this specific match test, not the full suite).

- Forge pin: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Java 17, Maven and virtual display.
- Default: one pair per format (four real games); manual input `pairs` accepts 1–4 pairs per format.
- Four-player Commander: pinned Draconic Destruction, First Flight, Grave Danger, Chaos Incarnate starter precons.
- Two-player Constructed: pinned Abzan Siege and Arcane Tempo precons.
- Both games in each pair use identical decks, deck checksums, seat order and seed (`50000 + pair index`); the Phase 3 seats are complemented. Every seat/deck runs both policies. All other SmartAi defaults and strong-AI settings stay the same. No legacy global SmartAi.test mutation.
- All seats have identical Strong AI configuration and AI thinking limit. Time budgets can still introduce run-to-run variation; seeded inputs are reproducible, not a guarantee of identical move sequences.
- Turn caps: 60 Commander, 40 Constructed. Per-game wall-clock limit 300 seconds, AI timeout 2 seconds. Natural outcomes are WIN/LOSS/DRAW. Turn caps are CENSORED; timeouts also CENSORED and fail the test. A stuck worker fails closed.

## Evidence

The artifact `phase3-paired-live-matches` contains `results.csv` (raw per-seat result, seed, deck SHA-256, phase assignment, termination, game/own turns, last surviving turn, final life, max observed mana sources, combat damage taken, spells cast, elapsed time) and `events.csv` (turn starts, spell casts, combat-damage events), plus Surefire reports and baseline verification.

The workflow validates complementary assignments and identical seeds/decks/checksums for every seat, expected row counts and recorded events. It prints observed natural wins/losses/draws and censored results separately. The recorded events are gameplay traces, not exhaustive AI decision explanations; missed-lethal instrumentation and stronger statistical evaluation remain open.

**Current status:** candidate smoke harness awaiting CI. No match outcomes or win-rate claims until results have been collected and inspected.
