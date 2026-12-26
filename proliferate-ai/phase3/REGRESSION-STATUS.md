## Stack-copy and permission-cast repair merged — 2026-12-26 UTC

- [PR #20](https://github.com/rageoftheday/TestingPoliferate/pull/20) merged at `d54ed9da458d3c8414b7c55dbcf680cf131a5167`. [Premerge combined 51967819034](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51967819034) passed: final Maven module summary 2,685 tests, 0 failures/errors, 11 existing skips (TestSuite 2,686 / 12 skipped), 28 mandatory gameplay fixtures, 3 Untap cases, 35 targeted Phase 2 cases. Verified source audit [17919129504](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51967819034/artifacts/17919129504) and reports [17920200622](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51967819034/artifacts/17920200622).
- [Original seed replay 51967820426](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51967820426) passed 16 games / 48 seats / 1,956 events, zero critical and unclassified diagnostics, 105 simulated and 5 live zone corrections. Commander Phase 3 3W/11L/2 censored versus Phase 2 4W/10L/2 censored; Constructed both 4W/4L. [Raw artifact 17919274842](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51967820426/artifacts/17919274842).
- [Independent seed replay 51964968663](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51964968663) passed 16 natural games / 48 seats / 2,025 events, zero critical diagnostics. Commander Phase 3 3W/13L versus Phase 2 5W/11L; Constructed both 4W/4L. [Raw artifact 17919600680](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51964968663/artifacts/17919600680). No performance superiority claim.
- Coveted Jewel zone corrections are expected physical zone reconciliation after actual control transfer; the scope label distinguishes copied rollouts from live games. Verified dedicated control-transfer and copy-isolation fixture; repeated simulation messages do not imply duplicate live transfers. Keep diagnostics; investigate unclassified, unexplained, or critical failures rather than suppressing.
- Postmerge [combined 51970919692](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51970919692) and [paired 51970919810](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51970919810) queued. Latest source bundle and Windows round-trip still require verification.
- [Issue #21](https://github.com/rageoftheday/TestingPoliferate/issues/21) isolated Phase 3 counter priority: [combined 51969163825](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51969163825) passed 2,686 final reported tests with 29 named fixtures, 0 failures/errors, 11 skips; [paired 51969163790](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51969163790) pending, no merge yet.
- Formal checklist remains **15/21**; outstanding strategic evidence, complete decision telemetry, investigation closure and Smiles target build remain pending.

## Windows handoff and combined integration certified — 2026-12-26 UTC

- [Combined 51952638819](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51952638819) successful retry: 2,679 regression tests, zero failures/errors, 11 existing skips; 22 mandatory named Phase 3 cases, all three Untap cases, 35 targeted Phase 2 cases. [PR #18](https://github.com/rageoftheday/TestingPoliferate/pull/18) merged at `9f628f65`. Earlier failure was Maven dependency retrieval, not failed gameplay assertions.
- [Windows source round-trip 51953929811](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51953929811) PASSED on uploaded [source artifact 17913544171](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51952638819/artifacts/17913544171), SHA-256 `5f6c09883d331d2076f1e53cfbd14512201384810fde61c75dd991ade2392740`. All 200 baseline paths matched manifest and pinned Git blob bytes; shipped VERIFY/DRY-RUN/APPLY/ROLLBACK BAT files all passed; pristine checkout after rollback. Both `core.autocrlf=false` and `core.eol=lf` must be set before checkout; checksum verification remained strict.
- Formal acceptance **15/21**. The source-only handoff is not an installed-game patch or an independently tested Smiles target build.
- New paired seed block 50004–50007 (Commander and Constructed) [run 51954034286](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51954034286) on isolated branch pending; no results assumed. Prior repeated-seed samples should not be treated as independent experiments.
- The merged revision's post-merge combined and paired runs 51953864290 and 51953864274 are pending; subsequent export documentation adds the verified LF requirement.

## Verified attack-tax and zone-diagnostic checkpoint — 2026-12-26 UTC

- [PR #17](https://github.com/rageoftheday/TestingPoliferate/pull/17) merged at `2c68c329` after [combined 51951121013](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51951121013) passed: Maven final module **2,679 tests / 0 failures / 0 errors / 11 existing skips**, all **22** named Phase 3 cases, all three Untap cases, all 35 original targeted Phase 2 cases. Actual AI mana payments and insufficient-mana rejection passed for Ghostly Prison, Propaganda, Windborn Muse and Collective Restraint under both policy settings. This verifies legal payment, not complete tactical tax avoidance.
- Scope-aware diagnostic [isolated paired 51948059679](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51948059679) passed: 148 simulation, 3 live, 0 unclassified, 0 critical; [retest 51950826917](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51950826917) passed with 79 simulation, 3 live, 0 unclassified, 0 critical, 48 matched seat rows, 1,988 events. The second run had two censored Commander seat rows per policy (one capped game) and observed Commander Phase 3 5W/9L versus 2W/12L for Phase 2; Constructed both 4W/4L. Reused seed families and censored/shared outcomes preclude a significance claim.
- [Full regression 51950816216](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51950816216) passed the scope-only diagnostic (2,675 tests, 0 failures/errors, 11 skips). [PR #18](https://github.com/rageoftheday/TestingPoliferate/pull/18) reconciles the scope diagnostic with the already merged 22-case tax gate; [combined 51952638819](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51952638819) is pending at writing. Do not merge before it passes. Superseded draft #16 is preserved in Git history.
- No new full acceptance checkbox: the attack-tax subset is verified, but broader strategic decision gates and Smiles target integration remain open.

## Diagnostic follow-up — 2026-12-26 UTC

- Commit `91348bb0`: all five CI workflows green: [combined](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51921541779), [paired live](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51921541778), [integration compile](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51921541758), [known-exclusion regression](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51921541803), [horizon tests](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51921541774).
- The paired workflow's **raw Maven log** warning classifier counted **73** zone corrections, all `Coveted Jewel` instance `620`; `critical_total=0`. Do not confuse this with 75 matching lines in the GitHub job log, which additionally echoes the warning example in JSON output. Previous run had 153 raw log occurrences, but seeded game trajectories and winners differed; this is **not** evidence that the diagnostic change fixed or reduced the underlying defect.
- [Issue #15](https://github.com/rageoftheday/TestingPoliferate/issues/15) remains open. Next step: instrument the zone-correction callsite to record old/new zones and distinguish simulated copies from live state; write deterministic reproduction before modifying card movement.

## Latest verified checkpoint — 2026-12-26 UTC

- [Combined Forge regression run 51918786570](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51918786570): **PASS** with control-gain choice patch applied. Maven summary: 2,675 tests, 0 failures, 0 errors, 11 skipped (TestSuite reports 2,676 / 12 skipped). Three control-gain Python patch tests passed. Existing exclusions remain; this is not unmodified Forge certification.
- [Paired live-match run 51918789763](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51918789763): **PASS**, 16 natural terminations (8 Commander, 8 Constructed). These are seeded fixtures, not evidence of statistically significant win-rate gains.
- **Outstanding diagnostic:** the paired run log contains **153** occurrences of `Correcting zone for Coveted Jewel (620)` (153 total `Correcting zone for` messages in this job log). See [issue #15](https://github.com/rageoftheday/TestingPoliferate/issues/15). This count is from the GitHub job log, not a per-game attribution; do not suppress the messages without determining the cause.
- Next: reproduce zone reconciliation with a deterministic fixture, inspect card instance vs copied-game zone state, and compare before/after counts while keeping rules and control-change behavior intact.

# Phase 3 verification status

**Latest checkpoint:** commit `43d5ee98` verified archive reconstruction and Phase 3 Forge regression ([51866769344](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769344)): 2,654 tests, 0 failures, 0 errors, 11 skipped (TestSuite 2,655 / 12 skipped; three separately excluded Untap cases). [Phase 2 targeted](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769359), [Phase 3 compile](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769408) and both reconstruction/integrity jobs passed. Phase 3 is enabled by default; the first live paired smoke completed (copy exceptions discovered); the new multiplayer threat candidate's Forge compile passed, full regression pending. Below are historical snapshots, not current activation or feature status.

Verified GitHub Actions:
- Standalone horizon, multiplayer and per-commander threat models: PASS, run 51729642537.
- Reconstructed Forge + Phase 3 live adapter Maven compilation: PASS, run 51729959467.
- Phase 2 archive integrity: PASS, run 51729937181.
- Phase 3 Forge Maven regression **with 3 UntapStepCastTest exclusions**: PASS, run 51730816339.

The above proves compilation and regression compatibility of a **disabled-by-default** Phase 3 ramp screen. It does **not** prove the feature is better in actual games.

## Required next certification

1. Build a reproducible Forge test fixture that creates a real Player with a lethal-capable opposing creature and invokes `SmartAi.turnOn(game, SmartAi.PHASE3)`.
2. Verify with a deterministic scenario that the same `SmartAi.rampsNow` decision differs only when Phase 3 is enabled. Also verify no-change behavior with the flag OFF.
3. Ensure `ComputerUtilCombat.canAttackNextTurn` is suitable for a worst-case survival check; current code does not account for blockers or combat tricks.
4. Compare seeded matches with equal decklists and seat swaps; report win/loss/draw, survival rate, action traces and sample sizes.
5. Run unmodified Forge suite and bridge regression separately; disclose remaining failures and missing fixtures.
6. Integrate the multi-turn scorer and per-commander threat model through Forge state adapters only after rules-aware testing.

Do not claim Phase 3 complete until gameplay certification and handoff have passed.

## Current CI checkpoint (2026-12-25 UTC)

- Phase 2 source reconstruction: PASS, run 51736991656.
- Phase 2 targeted Forge regression: PASS, run 51736991646.
- Phase 3 live Forge integration compilation and 10 deterministic budget/feature-gate checks: PASS, run 51736758501.
- Phase 3 full Forge regression with the 3 documented UntapStepCastTest exclusions **and** 10 budget/feature-gate checks: PASS, run 51737320983.
- Phase 3 remains OFF by default. None of the above establishes an improvement in match win rate.

## Next gameplay fixture acceptance criteria

1. Build a real Forge Game with two AI configurations using the same deck, board, turn, and RNG seed; explicitly enable `SmartAi.PHASE3` for only the treatment.
2. Verify the ramp decision changes only when projected combat damage meets/exceeds the budget threshold; include a control board with no attackers where both versions agree.
3. Add multiplayer board state with two opponents individually under the threshold but collectively over it. Record each opponent's projected attack damage and the resulting ramp choice.
4. Validate actual attack legality, blockers, mana costs, and response windows separately; the current damage budget is deliberately a screening heuristic.
5. Execute paired seed-and-seat-swapped matches; record per-game result, turns survived, mana development, missed lethal opportunities, and decision traces. Publish the complete raw results and sample count, not just a win percentage.

Engineering completion estimate: **45% of Phase 3**, based on foundation and CI milestones; this is not a measured performance score.

## Phase 3 hardening checkpoint (2026-12-25 UTC)

- Phase 3 compiled Forge adapter and **13/13** deterministic checks: PASS, run 51740043108.
- Phase 3 Forge Maven regression with three known `UntapStepCastTest` exclusions: PASS, run 51740043193.
- Damage aggregation uses saturating long arithmetic, preventing overflow from turning enormous combat damage into a negative threat.
- Feature remains OFF by default. This is not evidence of a higher match win rate.

### Real-game certification is still blocked on an executable Forge fixture

The deterministic harness verifies the live `SmartAi.phase3RampAllowed` gate with the feature OFF/ON, but uses a null Player for the ON case. That is an integration smoke test, **not** a real board-state test. A meaningful next fixture must instantiate a Game, players, opposing creatures, legal attack context and mana rock in hand; then compare actual `SmartAi.rampsNow` with the flag OFF versus ON on identical game states. Do not increase the engineering completion percentage for documentation or smoke tests alone.

## Policy benchmark checkpoint (2026-12-25 UTC)

- Forge integration run 51741318003: **PASS**; 13/13 deterministic checks and 8/8 scenario rows; 5/8 differ from permissive Phase 2 budget baseline.
- Added four additional edge scenarios (one-life survival and exact one-third threshold), bringing the next benchmark to 12 scenarios; **not yet certified by CI**.
- Note that `damageBudgetSafe(1, 0)` returns false because the minimum threshold is one. This is deliberately documented as a possible overconservative edge case, **not** a proven gameplay improvement. A future policy review should decide whether zero incoming damage at one life should permit ramp.
- Existing game-state and seeded-match acceptance criteria remain outstanding. Engineering estimate remains 45%.

## One-life survival edge fix

- Fixed `damageBudgetSafe(1, 0)` to allow ramp when **zero** incoming creature damage is projected; `damageBudgetSafe(1, 1)` remains false.
- Added two direct budget checks (15 total) and updated both one-life rows in the 12-scenario benchmark.
- This is a policy correctness fix, not a demonstrated win-rate gain. Await CI confirmation before claiming 15/15 or 12/12.

## Verified one-life policy checkpoint

- Forge integration run 51742383026 **PASS**: 15/15 deterministic checks, 12/12 policy scenarios, six scenarios differ from Phase 2 permissive budget baseline.
- Subsequent commit adds five low-life/threshold cases, targeting 17 total; CI verification pending.
- CI checks confirm pure budget behavior and Forge compilation, not actual improved gameplay. Real Game/Player fixtures and paired seeded matches remain open.

## Default-enabled Phase 3 regression checkpoint (December 25, 2026)

- Commit `dc5c03db`: [Forge regression run 51834078598](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51834078598) **PASS**; Maven BUILD SUCCESS, final module summary 2,643 tests, 0 failures, 0 errors, 11 skipped. The TestSuite line shows 2,644 tests, 12 skipped. Three additional UntapStepCastTest cases were explicitly excluded by workflow.
- Commit `5707491`: [horizon scorer run 51833916827](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51833916827) **PASS**.
- Previous regression run `51831118795` exposed a default-ON fixture assertion bug, corrected in `5707491`; run `51833916804` was blocked by a transient upstream 503 during reconstruction, addressed by retries in `dc5c03d`.
- This establishes documented default-ON regression compatibility only. The pure-data multi-turn, multiplayer threat, and per-source Commander models are still not live Forge decision integrations. Seeded paired matches, MDFC face choice and Smiles target-app certification remain open.

## First paired live smoke results and discovered copy issue

[Run 51866769352](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352) on `43d5ee98` completed four actual AI-versus-AI games (one paired seed per format) and verified 12 seat rows, same deck and seed per swapped seat. Archived raw results: [artifact 17879378574](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352/artifacts/17879378574).

| Format | Phase 2 (W/L/D/censored seats) | Phase 3 (W/L/D/censored seats) |
|---|---|---|
| Commander | 1 / 1 / 0 / 2 | 0 / 2 / 0 / 2 |
| Constructed | 1 / 1 / 0 / 0 | 1 / 1 / 0 / 0 |

This is a smoke test with tiny sample size, **not improved win-rate evidence**. Commander log exposed repeated `Couldn't map` rollout fallback for departed commanders and event-bus null active-seat exceptions. The new `GameCopier.java` overlay candidate preserves registered/active/lost seats, maps stable per-commander card IDs, and omits only absent commander ledger sources whose owner has left (not future damage sources) from the simulation; original historical damage is unchanged. This shared simulation correctness fix applies to both policy arms for fair comparison, not the immutable Phase 2 archive. New live elimination/ledger fixture and diagnostic gate are pending CI; later paired runs must upload the raw log and fail if these mapping/rollout/event exceptions recur. 

## Verified opponent preference and elimination-copy checkpoint

- Commit `d046d4baabb6618db25dfd6b18b92cfc1495b196`: [production compile 51867429502](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867429502) and [Forge regression 51867429563](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867429563) passed. Maven final module summary 2,655 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,656 / 12 skipped); the three known Untap tests remain separately excluded. Live individual lethal preference fixture and standalone ranking verified.
- Commit `7e3f7934fbee2be8d1c32bf330abecfa544ceaa9`: [production compile 51867820393](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820393) and [Forge regression 51867820499](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820499) passed; 2,656 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,657 / 12 skipped), including real elimination and commander mapping fixture. [Paired diagnostics 51867820523](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820523) passed: 12 seat rows, 392 gameplay events, **zero** simulation/event diagnostic lines, [raw artifact 17880792011](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820523/artifacts/17880792011). Same small-sample results as above; Phase 3 did not demonstrate Commander superiority. The observed copy fallback is resolved in this smoke run, not proof for all future matches.

## Modal face candidate (Forge CI pending)

Two more overlay production files: `forge-ai/src/main/java/forge/ai/AiController.java` (exact archived baseline SHA-256 `5fd85f014a6071d3cf403f6a2cc36e905e876b21f2dd29059390512887a02828`) and `forge-ai/src/main/java/forge/ai/simulation/GameSimulator.java` (pinned upstream baseline). Updated `FlatMonteCarloPicker.java` also tracks modal faces in the candidate deduplication key.

- Simulation uses a mapped, legally playable copied LandAbility and resolves it through the real engine instead of calling Player.playLand on a host with an original-game cause. It matches the same modal spell/land face (including Esika vs Bridge), not just matching description. Shared simulation correctness applies to both benchmark policy arms; no immutable Phase 2 archive changes.
- Phase 3 considers legal two-land MDFC faces independently in the existing capped rollout decision. For simple one-mana Pathways with no intrinsic replacement effect, the fallback compares visible hand needs using Forge's existing LandPlanner. Other or uncertain cases retain the normal ordering. This is not a full evaluation of spell-vs-land opportunity cost, transformation strategy, or proof that the AI always picks the better Esika/Bridge face.
- Three new actual Forge fixtures: Pathway choice and simulation, spell-land MDFC back face, and the payable Commander Bridge face. Verify these in Forge before claiming they pass.

## December 25 — guarded MDFC and Untap follow-up

- Guarded source commit `3a3454e` compiled ([51868854883](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854883)); [paired live run 51868854900](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854900) passed with zero checked simulation/event diagnostics. At the single paired seed, both arms were 1 win / 3 losses in Commander and 1 win / 1 loss in Constructed (no censored games). This is smoke evidence, not statistical superiority.
- [Guarded regression 51868854889](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854889) failed twice per attempt: `ensureAllLandsArePlayable` (Midgar's independently cast Reactor Raid adventure scored 555 vs baseline 560; its actual land play scored 666), and `esikaAndBridgeRemainSeparateLegalSpellCandidates` (no legal command-zone candidate before fixture static-effect refresh). The last Maven summary was 2,660 tests / 2 failures / 0 errors / 11 skipped; three Untap tests separately excluded. The prior 2,656-test green checkpoint remains historical, not current certification.
- [Untap rules isolation 51869232453](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51869232453) ran all three: non-active player's case passed, two failed at the Steam Vents exile assertion. The scripted controller previously intercepted static trigger resolution rather than the normal simultaneous-stack trigger path. The repair scripts legal targeting at the actual stack hook, verifies the scripted choice was consumed, and retains the original untap/priority assertions. No human rules or AI-only restrictions changed.
- Candidate fixes: land-play regression now evaluates actual land abilities, not unrelated spell modes, and a new exact Midgar test independently verifies the land and Adventure modes in copied state. Esika setup refreshes the actual Commander permission effect before requiring both spell faces. These test changes do not exclude a test or change its gameplay acceptance condition. **Await fresh CI before marking acceptance boxes.**

## Verified defender combat and source publication checkpoint

- [Combined run 51908372180](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180) on `9c78a6a4` passed: Maven final summary 2,669 tests, zero failures/errors, 11 skipped (TestSuite 2,670/12 skipped). All three Untap, Encore and twelve named Phase 3 fixtures explicitly passed, including Arcades and High Alert actual legal unblocked attacks dealing four damage from Wall of Omens and restoration of normal restrictions.
- The tested source audit reported **200 verified source files, zero deletion entries**, [artifact 17896901435](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896901435), ZIP SHA-256 `886920eb01afe216aef8a9006185f2a236b2b224fd6e714ae0a84a92aa0da921`. [Combined raw reports 17896284809](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896284809). The workflow starts from the pinned Forge commit and checks the immutable Phase 2 source manifest; it publishes the verified changed files plus checksums and verification instructions.
- Acceptance is **11/21**: source publication is verified for this checkpoint. A further fixture independently checks Rolling Stones attack permission versus Doran toughness damage, and a new Surefire skip-identity inventory records reasons and report origins. These are pending CI; the broader defender and pinned-baseline gates remain open. The source audit is not a Windows installer or proof of Smiles' target build.
