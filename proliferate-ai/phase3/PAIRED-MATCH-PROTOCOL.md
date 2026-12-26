# Phase 3 paired live match protocol

**Purpose:** distinguish actual gameplay from compilation and hand-authored fixture assertions. This is a smoke benchmark until a substantially larger, predeclared sample with completed results exists.

## Reproduce

Run GitHub Actions `phase3-paired-live-matches.yml` on the Phase 3 branch. It reconstructs and checksum-verifies the same 185-file Phase 2 archive, applies the documented guards, then installs the five live Phase 3 production sources. It adds only the dedicated match fixture; no Untap cases are removed (the workflow selects this specific match test, not the full suite).

- Forge pin: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Java 17, Maven and virtual display.
- Default: four pairs per format (16 real games); manual input `pairs` accepts 1–4 pairs per format.
- Four-player Commander: pinned Draconic Destruction, First Flight, Grave Danger, Chaos Incarnate starter precons.
- Two-player Constructed: pinned Abzan Siege and Arcane Tempo precons.
- Both games in each pair use identical decks, deck checksums, seat order and seed (`50000 + pair index`); the Phase 3 seats are complemented. Every seat/deck runs both policies. All other SmartAi defaults and strong-AI settings stay the same. No legacy global SmartAi.test mutation.
- All seats have identical Strong AI configuration and AI thinking limit. Time budgets can still introduce run-to-run variation; seeded inputs are reproducible, not a guarantee of identical move sequences.
- Turn caps: 60 Commander, 40 Constructed. Per-game wall-clock limit 300 seconds, AI timeout 2 seconds. Natural outcomes are WIN/LOSS/DRAW. Turn caps are CENSORED; timeouts also CENSORED and fail the test. A stuck worker fails closed.

## Evidence

The artifact `phase3-paired-live-matches` contains `results.csv` (raw per-seat result, seed, deck SHA-256, phase assignment, termination, game/own turns, last surviving turn, final life, max observed mana sources, combat damage taken, spells cast, elapsed time) and `events.csv` (turn starts, spell casts, combat-damage events), plus Surefire reports and baseline verification.

The workflow validates complementary assignments and identical seeds/decks/checksums for every seat, expected row counts and recorded events. It prints observed natural wins/losses/draws and censored results separately. The recorded events are gameplay traces, not exhaustive AI decision explanations; missed-lethal instrumentation and stronger statistical evaluation remain open.

**Current status:** first run [51866192505](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866192505) failed before gameplay: raw.githubusercontent.com returned HTTP 503 while fetching the manifest on all four attempts. The next candidate obtains the archive and manifest from pinned Git checkout, checks the archive SHA-256 and each of the 185 source entries locally, then runs the same fixture. Local archive dry-run verified 185/185; an altered archive was rejected at 184/185. No match outcomes or win-rate claims until results have been collected and inspected.

## Reconstruction inputs

The backup archive is pinned to commit `f0a17b17e636f29c034947b3b3be4730ab8ce2e8`, Git blob `ed8d99d14688c786440d3bd35b8479796c794097`, archive SHA-256 `31b4515c4d05f89278ddeb40d384d95d1e627aad174d92e82269b482c2adec2f`. The manifest is checked out with the candidate branch. Explicit local `--archive` mode fails closed on an invalid entry and makes no raw HTTP requests. All source guards, production overlays and test criteria are unchanged.


## Latest clean exploratory checkpoint

[51905172365](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51905172365): all 16 games terminated naturally, 48 per-seat rows and 1,320 gameplay events. Zero classified critical warnings and zero simulation/event diagnostics. Commander observed Phase 3 31.25% (5/16 seats) vs Phase 2 18.75% (3/16); both Constructed 50% (4/8). Repeat seed families are not independent evidence and the small paired sample does not prove superiority. Missed-lethal and exhaustive decision explanations are still missing.

## Combat decision telemetry (pending paired CI)

The paired event trace additionally records actual attack and block declarations, with a narrowly defined `DECLINED_OPEN_BOARD_LETHAL_ESTIMATE` event when an empty attack could instead have declared a legal tax-free attack against an opponent with no creatures and sufficient estimated unblocked non-infect damage. The live combat constraints are checked without changing the declared combat. This is a review signal, **not a proven missed win**: unknown responses, replacement effects, other attackers and other lethal lines are not exhaustively simulated. The summary joins events by seed/game/seat and counts per policy, including distinct turn counts to avoid conflating multiple possible opponents with multiple turns.
