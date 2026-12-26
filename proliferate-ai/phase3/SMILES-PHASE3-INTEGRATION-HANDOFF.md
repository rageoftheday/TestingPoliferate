# Phase 3 — Smiles integration handoff

**Target:** Proliferate AI 0.3.4. **Current verified source:** production `3c8f10b` and tested source/fixture checkpoint `9c78a6a4` (see the checkpoint appended below). Phase 3 is default enabled; the entire acceptance checklist and Smiles target application build remain open.

## Current production source map

Integrate from the **current branch**, not from outdated earlier checkpoint text. Reconstruct the immutable Phase 2 archive first, then copy these overlay files from `proliferate-ai/phase2-smiles/forge-overlay/` to the identical paths in the isolated Forge checkout:

- `forge-ai/src/main/java/forge/ai/SmartAi.java` — default-enabled Phase 3, seat-local comparison, survival/ramp and tax urgency.
- `forge-ai/src/main/java/forge/ai/Phase3Planner.java` — eligible combined attack pressure and individual commander damage; candidate individual lethal opponent preference.
- `forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` — existing legal simulated candidates with sampled next-opponent-turn scoring.
- `forge-ai/src/main/java/forge/ai/AiAttackController.java` — live hostile preference and combat shortlist refinement (compile and regression passed).
- `forge-ai/src/main/java/forge/ai/simulation/GameCopier.java` — shared fix for eliminated seats, unmapped departed commander sources and historical damage in rollout copies (Forge regression verified). Source base is pinned upstream Forge (not a changed Phase 2 archive file).
- `forge-ai/src/main/java/forge/ai/AiController.java` — candidate Phase 3 two-land MDFC face preference and legal rollout candidates.
- `forge-ai/src/main/java/forge/ai/simulation/GameSimulator.java` — candidate shared copied legal LandAbility resolution and modal-face matching.

Copy these shared sources from `proliferate-ai/phase3/` into `forge-ai/src/main/java/phase3/`: `CommanderThreatModel.java`, `TurnHorizonScorer.java`, and candidate `MultiplayerThreatModel.java`. The original archived Phase 2 files remain unchanged. The new attack-controller source started from the exact Phase 2 manifest file (SHA-256 `0f3ccfc441f0a15f9380023d4cdbe7ab05231d4c5adcd7c6bc6fdc1f1672b23e`).

## Reproduce in an isolated checkout

- Java 17, Maven 3.9.x, Python 3.10+; Forge pin `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Follow `.github/workflows/phase3-forge-combined.yml` for pinned archive checkout and verification, source copies, compatibility guards, live test fixture, Xvfb and Maven tests. The archive checkout at `f0a17b17e636f29c034947b3b3be4730ab8ce2e8` avoids raw HTTP availability; do not alter the verified 185-file manifest or skip `apply_phantom_steed_ai_guard.py` / `exclude_steed_revolt_combo.py`.
- Follow `.github/workflows/phase3-paired-live-matches.yml` for the live paired-match fixture and raw output checks. Compare per-seat `SmartAi.setPhase3Enabled(Player, boolean)` on identical decks and seeds; do not globally mutate `SmartAi.test`.
- Do not overwrite an installed application. A Windows patch ZIP must include a BAT with DRY-RUN/APPLY/ROLLBACK, backups and checksums; this is currently a source handoff.

## Latest evidence / limitations

- Archive reconstruction verified 185/185 source files and deliberately tampered archive rejected (local); [source integrity](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769358), [reconstruction](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769394), [targeted Phase 2](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769359), [Phase 3 compile](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769408) and [Phase 3 Forge regression](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769344) passed for `43d5ee98`. Final Maven summary 2,654 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,655 / 12 skipped). Three separate Untap cases remain intentionally excluded.
- [Paired match run 51866769352](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352) completed four live games with raw results, but contained rollout fallback and event-bus errors; see the latest findings below. First run 51866192505 failed before gameplay during reconstruction.
- Candidate threat ranking tests passed locally. New live fixture tests individually lethal threats, excluded seats, and per-source commander damage; CI still required. The model uses public battlefield/hand size, not hidden card identities. It estimates eligible unblocked damage, not full blocker/combat-trick probability or noncombat combo pressure. It does **not** force attacks or replace legality. Legacy Phase 2 preference remains unchanged with the Phase 3 flag disabled.
- Remaining: full suite including three Untap failures, legacy bridge/Firesong certification, broader live response/tutor/MDFC decisions, paired performance evidence, full changed-file checksums and Smiles target-app verification. **Do not tag this 100% complete.**

## Historical checkpoints (superseded where they describe earlier scope)

## Verified default-enabled regression (December 25)

- [Forge regression run 51834078598](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51834078598) completed successfully on commit `dc5c03db` (default-ON Phase 3). Maven reported **BUILD SUCCESS**, final module summary **2,643 tests, 0 failures, 0 errors, 11 skipped**; the TestSuite line reports 2,644 tests and 12 skipped. Three `UntapStepCastTest` cases remain explicitly excluded.
- The earlier failure [run 51831118795](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51831118795) was a real multiplayer fixture assertion still assuming default-OFF; test correction `5707491` compares default-ON behavior with a temporarily disabled Phase 2 baseline and restores the test hook in `finally`.
- [run 51833916804](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51833916804) failed during Phase 2 reconstruction on upstream HTTP 503, not a Forge test failure. Workflow retry commit `dc5c03d` subsequently passed.
- **Not established:** unmodified full suite, live multi-turn/Commander/MDFC integration, paired seeded match superiority, or Smiles target-app build.

## December 25 activation update

User explicitly requested Phase 3 enabled by default for Smiles's integration. `SmartAi.PHASE3` was removed from `OFF` in commit `2b1837d`; real Forge fixture default/Phase 2 comparison assertions updated in commit `3d5acc3`. **The documented Forge regression subsequently passed on commit `dc5c03d` (run 51834078598), with the stated exclusions.** This enables the implemented ramp gate only; standalone multi-turn and Commander models remain unwired. This is an intentional behavioral change from the earlier default-OFF integration recommendation.

## December 25 — Latest verified multiplayer safety handoff

- **Current verified source commit:** `da2b1f51a6c87b8305d5a5cc7c94a0dd8514ae94` on `development/proliferate-ai-0.3.4`.
- [Forge regression run 51848869677](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848869677): **success** on `da2b1f51`, with the workflow's documented three UntapStepCastTest exclusions. This is **not** an unmodified full-suite certification.
- [Horizon scorer tests run 51848869696](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848869696): **success** on `da2b1f51`; standalone scorer remains unwired into production decisions.
- [Forge integration compile run 51848851723](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848851723): **success** on production change `8bd26f3f`; [Forge regression 51848851789](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848851789) also passed.
- Live `SmartAi.bigAttackThreatens` now considers **combined attacker count and combined eligible combat damage across opponents** when `PHASE3` is enabled. Phase 2-off comparison retains its single-opponent urgency rule. A real Forge fixture covers distributed attackers whose combined damage is below the damage threshold, as well as the previously tested combined-damage case.
- The safety guard rejects a null or zero-life AI seat for threat assessment; the real Forge fixture verifies zero-life behavior.
- **Integration file scope remains unchanged:** only the two production overlay files above are live; `Phase3LiveGameFixtureTest.java` is the integration test fixture. Pull the **current branch versions** rather than older archived copies.
- **Unresolved:** legal action candidate evaluation, state-copy horizon integration, per-source Commander damage, MDFC choice, paired seeded match results, Smiles target-app verification, and full suite without known exclusions. Do not tag this Phase 3 100%.


## Verified seat-local comparison and Commander warning

Verified source commit `82fb5c70211114ae6d609d4ae41ff03261930ff6` passed [production compile 51864526749](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526749), [Forge regression 51864526684](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526684), standalone model tests and Phase 2 archive integrity. The Maven final module summary was 2,653 tests, 0 failures, 0 errors, 11 skipped; TestSuite reported 2,654 / 12 skipped; three known Untap cases are separately excluded. It adds:

- `SmartAi.setPhase3Enabled(Player, boolean)` and `clearPhase3Override(Player)`: explicitly configure every comparison seat. The assignment uses distinct match rules objects and stable seat IDs, including ordinary simulation copies. Legacy `SmartAi.test` remains for earlier Phase 2 tests but Phase 3 fixtures no longer mutate it. No paired win-rate results yet.
- Live `Phase3Planner.commanderLethalThreat`: in the Commander variant, examine actual individual commander damage already taken and projected eligible unblocked combat damage (including inherent double strike). Never pool partners or different opponents. In Phase 3 this can veto ramp and raise the existing attack-tax urgency even at 40 life. Non-Commander variants retain their existing behavior.
- Both Forge workflows install the same `CommanderThreatModel.java` source, not a second copy that can drift. It is now a required production dependency.
- New real Forge fixtures exercise seat isolation, simulation copies and swapping policies, multiplayer partner/opponent damage isolation, and a lethal commander threshold. **Verified with the documented exclusions.** This is a conservative warning, not a full combat/probability simulation or complete Commander strategy.


## Verified live sampled next-turn rollout

Commit `1fdc5bdf38ceccc8ad089446d56131521cf6f9bf` includes **two additional required production sources**: `forge-overlay/forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` (under `proliferate-ai/phase2-smiles/`) and the shared `proliferate-ai/phase3/TurnHorizonScorer.java` (copy into `forge-ai/src/main/java/phase3/`). Both Forge workflows explicitly install these after verifying/reconstructing Phase 2. The archived original FlatMonteCarloPicker is unchanged; its SHA-256 was verified against the Phase 2 manifest before editing.

- The existing Phase 3 flag selects the actual next opponent instead of assuming the weakest opponent is active. Phase 2 retains its existing path. The existing one-opponent-turn and rollout time budget is preserved; extra turns for us and ally turns do not extend the opponent horizon.
- Forge still generates legal candidates and plays them on state copies through its existing rollout engine. For a successfully simulated candidate, the shared scorer now blends actual current and next-turn board evaluations and uses a bounded win/loss/draw value for sampled terminal outcomes rather than a small arbitrary deduction for losing. Actual immediate terminals keep their original sentinel.
- The generic standalone `Position` / `Candidate` ranking API is not independently used to replace Forge's spell legality or ranking. Multi-opponent full-cycle rollouts, actual paired match performance and MDFC/threat-targeting work remain open. Java standalone sampled-score tests passed locally and [in CI](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720519). [Production compile 51865720667](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720667) and [Forge regression 51865720507](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720507) passed: Maven 2,654 tests, 0 failures, 0 errors, 11 skipped (TestSuite 2,655 / 12 skipped), three separately excluded Untap cases.


## Paired match smoke harness

Commit `1e2f0b52f006592fa82f63acb0694d72facfdcbe` adds the dedicated `Phase3PairedDuelTest.java` and `phase3-paired-live-matches.yml`; [first paired run 51866192505](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866192505) is pending. See `PAIRED-MATCH-PROTOCOL.md` for seeds, pinned decks, seat assignments, time/turn caps and raw output. This is test infrastructure only; the verified production source commit remains `1fdc5bdf`. No superiority claim until actual results and adequate sample size exist.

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

## AI-only safety guard ordering (required)

With the new AiController source overlay, the Phase 2 guard scripts must run **after all Phase 3 source copies**. Applying the guard first then copying AiController would erase the temporary restriction. Every Phase 3 workflow now applies both guards last and verifies the markers; the live regression contains a two-policy fixture for skipped Nature's Revolt and Phantom Steed without a safe creature. The source-only `bbfaa30c` workflow order temporarily overwrote the AiController guard in regression/paired workflows and is **not** the guarded acceptance candidate. Use the corrected branch workflow. Human spell and target legality is unchanged.

## December 25 — guarded MDFC and Untap follow-up

- Guarded source commit `3a3454e` compiled ([51868854883](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854883)); [paired live run 51868854900](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854900) passed with zero checked simulation/event diagnostics. At the single paired seed, both arms were 1 win / 3 losses in Commander and 1 win / 1 loss in Constructed (no censored games). This is smoke evidence, not statistical superiority.
- [Guarded regression 51868854889](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854889) failed twice per attempt: `ensureAllLandsArePlayable` (Midgar's independently cast Reactor Raid adventure scored 555 vs baseline 560; its actual land play scored 666), and `esikaAndBridgeRemainSeparateLegalSpellCandidates` (no legal command-zone candidate before fixture static-effect refresh). The last Maven summary was 2,660 tests / 2 failures / 0 errors / 11 skipped; three Untap tests separately excluded. The prior 2,656-test green checkpoint remains historical, not current certification.
- [Untap rules isolation 51869232453](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51869232453) ran all three: non-active player's case passed, two failed at the Steam Vents exile assertion. The scripted controller previously intercepted static trigger resolution rather than the normal simultaneous-stack trigger path. The repair scripts legal targeting at the actual stack hook, verifies the scripted choice was consumed, and retains the original untap/priority assertions. No human rules or AI-only restrictions changed.
- Candidate fixes: land-play regression now evaluates actual land abilities, not unrelated spell modes, and a new exact Midgar test independently verifies the land and Adventure modes in copied state. Esika setup refreshes the actual Commander permission effect before requiring both spell faces. These test changes do not exclude a test or change its gameplay acceptance condition. **Await fresh CI before marking acceptance boxes.**


## Latest verified checkpoint — source audit delivery candidate

- [Paired 51905172365](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51905172365) on `3c8f10b`: 16 natural matches, 48 rows, 1,320 gameplay events, zero classified critical or simulation/event warnings; Commander 5W/11L Phase 3 vs 3W/13L Phase 2, Constructed 4W/4L each. Exploratory only.
- [Combined 51906917746](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51906917746) on `3ab7f55`: 2,667 tests, zero failures/errors, 11 skipped; all three Untap cases included and passed. Coveted Jewel transfer, draw and simulation isolation regression passed. This supersedes historical exclusion claims for the combined suite only.
- Use `.github/workflows/phase3-forge-combined.yml` for the complete guarded reconstruction, including all runtime patches. Its new `phase3-tested-source-audit` artifact (published in run 51908372180) exports actual Git-visible source changes against the pinned upstream before build and checks all 185 archived file paths, with original/updated SHA-256 values, new files, deletion notices and a Windows verification launcher. It is a **source audit**, not an installer. Do not apply it to an unverified base. Obtain the matching combined test report artifact below, build and test in Smiles' own isolated target application.

## Verified defender combat and source publication checkpoint

- [Combined run 51908372180](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180) on `9c78a6a4` passed: Maven final summary 2,669 tests, zero failures/errors, 11 skipped (TestSuite 2,670/12 skipped). All three Untap, Encore and twelve named Phase 3 fixtures explicitly passed, including Arcades and High Alert actual legal unblocked attacks dealing four damage from Wall of Omens and restoration of normal restrictions.
- The tested source audit reported **200 verified source files, zero deletion entries**, [artifact 17896901435](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896901435), ZIP SHA-256 `886920eb01afe216aef8a9006185f2a236b2b224fd6e714ae0a84a92aa0da921`. [Combined raw reports 17896284809](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896284809). The workflow starts from the pinned Forge commit and checks the immutable Phase 2 source manifest; it publishes the verified changed files plus checksums and verification instructions.
- Acceptance is **11/21**: source publication is verified for this checkpoint. A further fixture independently checks Rolling Stones attack permission versus Doran toughness damage, and a new Surefire skip-identity inventory records reasons and report origins. These are pending CI; the broader defender and pinned-baseline gates remain open. The source audit is not a Windows installer or proof of Smiles' target build.


## December 26 — verified Phase 3 tribal token choice candidate (PR #30)

- Runtime: `apply_phase3_creature_type_fallback.py` adds a narrow Phase 3-only fallback in archived `forge-ai/src/main/java/forge/ai/ComputerUtil.java`. When generic creature subtype selection has no printed-type evidence, use Forge's token-aware prominence evaluator for an offered legal subtype. Existing choices, explicit card AILogic, Phase 2 seats and genuinely unsupported choices remain unchanged. No alphabetical fallback or warning suppression.
- Both combined and paired workflows use the same patch after reconstructing verified Phase 2. The application is exact-anchor checked, idempotent, and locally tested against the checksummed archived source. The combined export contains the patched Java and the new real Forge fixture; there is no need to separately reapply the patch to that exported snapshot.
- Combined [run 51983186753](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753) at `c09dddb2932ed2441ca17d0a76b6781eeb3d12ad` **passed**. Raw desktop TestSuite XML: 2,690 tests, 0 failures, 0 errors, 12 skipped entries; the deduplicated skip inventory contains 11 identities. Forge game and GUI TestSuite XMLs additionally contain 23 and 27 tests respectively, both zero failures/errors/skips. All three Untap and all 35 inherited targeted AI cases passed, as did `Phase3CreatureTypeChoiceTest.tokenProducerBreaksOtherwiseUnsupportedTribalChoice` (real Midnight Haunting, Llanowar Elves, paired policy enablement and offered options).
- [Raw CI report artifact 17926175934](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753/artifacts/17926175934), ZIP SHA-256 `0aa84016bd598174c87c6ca987a91a29695fb5c42a36525eff4a638e8c869145`. [Tested source audit artifact 17925074115](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753/artifacts/17925074115), ZIP SHA-256 `606696c3158cbc7d9b2e37e2b65db8e869bd1269d7b3ecb65fa31207574158e5`; independently verified 201 source files, zero deletion entries, 185 archived manifest paths checked. The source audit is not an installed game or Smiles target-app build.
- Paired [run 51983300893](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983300893) at `5c74e82c83b2446acfeefe859ab9a4afc29cd26b` **passed**; only paired workflow wiring differs from the combined runtime revision. Verified [raw artifact 17926401527](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983300893/artifacts/17926401527), ZIP SHA-256 `55cbecd35bf0e3b81ac0653d06f61bfa62fde5964c97bbaca5bc7e89453682e1`: 16 natural games, 48 complete seat rows, 2,002 events, 0 classified critical warnings or simulation diagnostic lines. Commander Phase 3 5W/11L versus Phase 2 3W/13L; Constructed both 4W/4L. The 180 Coveted Jewel zone corrections are classified as 176 simulation and 4 live, not critical. Same exploratory seed block (50000–50003); no superiority claim or acceptance increment. Original land-only arbitrary subtype diagnostics remain visible. Runtime and documentation candidate eligible for merge; Smiles target-app build and broader acceptance remain open.
