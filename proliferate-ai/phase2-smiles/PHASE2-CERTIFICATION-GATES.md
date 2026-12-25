# Phase 2 AI — certification gates and integration acceptance

Last updated: 2026-12-24 (UTC date of original audit). This file distinguishes **verified source** from **verified gameplay**.

## Evidence already established

| Gate | Evidence | Status |
| --- | --- | --- |
| Forge archive checksum integrity | [GitHub Actions run 51691287217](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51691287217): 185/185 SHA-256 and size matches | PASS |
| Outer source archive integrity | Same run: 1,032/1,032 SHA-256 and size matches | PASS |
| Reconstruct Forge overlay | [GitHub Actions run 51691002171](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51691002171): 185/185 source files reconstructed and verified | PASS |
| Historical targeted Forge build | `desktop-backup` final audit `MAVEN-TEST.log`: 35 tests, 0 failures, BUILD SUCCESS | HISTORICAL PASS, not independent CI |
| Independent clean Forge build | [CI workflow](../../.github/workflows/phase2-forge-build.yml) | NOT YET CERTIFIED |
| Full Forge regression suite | Not demonstrated | NOT YET CERTIFIED |
| Full Proliferate bridge regression | Earlier failures reported; no new green run | NOT YET CERTIFIED |
| Multiplayer Commander gameplay acceptance | No documented reproducible full-game scenario results | NOT YET CERTIFIED |
| Outer source changed-file attribution | No outer Git baseline; 1,032 candidate files cannot be called modified | NOT YET CERTIFIED |

## Phase 2 AI behavior acceptance matrix

Tests must use reproducible deck/game states and record decisions, legality, outcome, and regression result.

| Behavior | Required evidence |
| --- | --- |
| Lethal prevention | AI spends removal, counterspell, blockers, or sacrifice resource to survive when legal; does not hold value card and die |
| Counterspell threat selection | Distinguishes game-ending spells from low-impact spells, respects available mana and legal targets, and handles stack windows |
| Combat and multi-block | Evaluates total incoming damage, menace restrictions, trample overflow, multiple blockers, and sacrifice/blocker value |
| Attack taxes | Correctly pays or declines Ghostly Prison/Windborn Muse/Collective Restraint-style taxes without illegal attacks |
| Blink / ETB | Uses blink to protect creatures or gain meaningful ETB value; correctly handles Sword of Hearth and Home and Niko shard scenarios |
| Tutors and mana | Finds missing combo pieces when appropriate; favors land drops/ramp when mana-constrained |
| Multiplayer survival | Considers all opponents, threat concentration, kingmaking risk, and lethal attacks from the next player |
| No regressions | Existing Forge and Proliferate suites pass, or every failure is triaged against an established baseline |

## Integration requirements for Smiles

1. Use the immutable `desktop-backup` archive and SHA-256 manifests as source-of-truth; do not depend on the old `D:\` path.
2. Preserve original Forge/Proliferate licensing and attribution.
3. Apply the 185 verified Forge files to an isolated checkout of upstream Forge commit `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
4. The 1,032 outer files are candidates, not proven modifications; reconcile with an actual Proliferate baseline before merging.
5. Review the 15,140 excluded/untracked Forge entries for authored source omitted by exporter filters, and exclude generated resources from a source-only release.
6. Run Java 17 / Maven build, targeted AI tests, full regression, and representative Commander scenarios.
7. Include file manifest, checksums, build/test logs, known failures, dependencies, integration conflicts, and Windows DRY-RUN/APPLY/ROLLBACK scripts for any installable patch.

**Certification rule:** Passing source checksum checks does not imply compiling or working AI. Do not label the integrated Phase 2 application RELEASE-CERTIFIED until the build, regression, outer-source attribution, and gameplay acceptance gates have passed.
