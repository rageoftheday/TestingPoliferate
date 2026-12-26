# Phase 3 — 100% completion acceptance gate

Target: integration for Smiles, Proliferate AI 0.3.4. This is a **checklist**, not a claim of completion. Phase 3 is enabled by default as of commit `2b1837d`, and the currently integrated survival policies remain enabled by default; this is not completion certification.

## Integration and baseline
- [x] Real Forge `SmartAi.PHASE3` feature gate and `Phase3Planner` ramp screen implemented.
- [x] Phase 3 default-enabled source change committed.
- [x] Phase 2 verified 185-file source reconstruction workflow available.
- [x] Default-enabled change passes documented Forge regression on commit `dc5c03d`: [run 51834078598](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51834078598), BUILD SUCCESS; 2,643 tests, 0 failures, 0 errors, 11 skipped in final Maven summary. The TestSuite line reports 2,644 tests and 12 skipped; the three additional `UntapStepCastTest` exclusions are outside this suite. This certifies only the documented regression, not all Phase 3 features.
- [x] Phase 2 vs Phase 3 seat-level baseline comparison with no global `SmartAi.test` mutation by the Phase 3 fixtures. Commit `d7fd3601` passed [Forge regression 51864307880](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864307880): real same-table seat swaps, independent-match concurrent flag reads and Forge simulation-copy inheritance; Maven final module summary 2,651 tests, 0 failures, 0 errors, 11 skipped (TestSuite: 2,652 / 12 skipped; three separate Untap exclusions). This is not a paired-match win-rate result.
- [ ] No new failures relative to the pinned Phase 2 baseline; disclose three excluded UntapStepCastTest cases.

## Live gameplay strategy
- [x] Connect `TurnHorizonScorer`'s **sampled-rollout blend** to legal Forge spell/action candidates on state copies. `FlatMonteCarloPicker` applies it after Forge successfully plays and simulates the candidate, and looks at the actual next opposing seat. Commit `1fdc5bdf` passed [Forge compile 51865720667](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720667) and [Forge regression 51865720507](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720507), 2,654 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,655 / 12 skipped; known three separate Untap exclusions). The generic Position/Candidate ranking API and full-cycle multiplayer search are not implemented as separate production selectors.
- [ ] Connect `MultiplayerThreatModel` to real multiplayer opponent targeting, threat, and response decisions. Live public individual-lethal opponent preference via `AiAttackController.choosePreferredDefenderPlayer` is verified ([51867429563](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867429563)); broader response decisions and combo threat integration remain pending. Actual spell/attack legality stays with Forge.
- [x] Connect `CommanderThreatModel` to **per-source** commander damage and multiplayer Commander ramp/tax urgency. Commit `82fb5c70` passed [Forge regression 51864526684](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526684): 2,653 tests, 0 failures, 0 errors, 11 skipped (TestSuite: 2,654 / 12 skipped; three known separate Untap exclusions). This is a conservative eligible unblocked-attack warning, not full Commander target selection or win-rate evidence.
- [ ] Verify double-faced/MDFC face selection (including Esika // The Prismatic Bridge), land/spell modes, and transform permissions. Candidate modal land face heuristic and copied legal face resolution committed; Forge fixture and broader strategic/transformation certification pending.
- [ ] Verify proactive survival blocking, attack taxes, counterspells, blink/ETB, tutoring, ramp and combo choices without rules regressions.
- [ ] Preserve legal attack permission and toughness-based combat damage from Arcades, High Alert and other card effects.
- [ ] Confirm no detrimental changes to Phase 2 features or existing formats.

## Match-level evidence
- [x] Paired, seeded, seat-swapped Phase 2 vs Phase 3 AI-versus-AI smoke matches with reproducible decks and seeds. [Run 51867820523](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820523) verified four matches (one pair per format), 12 seat rows, 392 events and zero checked simulation/event diagnostic lines after copy repair. This is infrastructure and smoke evidence only, not sufficient sample size or performance superiority. See `PAIRED-MATCH-PROTOCOL.md`.
- [ ] Record raw results: win/loss/draw, turns survived, mana development, missed lethal, decision traces and sample size. First live paired artifact includes raw results and gameplay events, but sample is too small and simulation diagnostics require repair.
- [ ] Run multiplayer Commander and representative other formats; quantify both improvement and regressions.
- [ ] Investigate all failed or flaky tests; no unexplained failures hidden behind a green summary.

## Smiles delivery
- [x] Early integration handoff: `SMILES-PHASE3-INTEGRATION-HANDOFF.md`.
- [ ] Publish all production changed files, manifest with SHA-256, dependencies, integration diff, complete test evidence and known limitations.
- [ ] Provide a Windows BAT DRY-RUN/APPLY/ROLLBACK package with backups if delivering a patch ZIP.
- [ ] Smiles integration commit built and tested in the target application.

**Completion rule:** Mark Phase 3 100% only when all applicable boxes above are checked with verifiable run IDs, commits and raw results. Default-enabled is **not** the same as fully implemented or proven superior.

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


## December 26 — verified post-fix regression and Untap checkpoint

Corrective source/test commit [`9de0304`](https://github.com/rageoftheday/TestingPoliferate/commit/9de030417c077d729e1ff5756650917663dad6e9) has completed both queued workflows:

- [Forge regression 51871265302](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51871265302): **BUILD SUCCESS**. Final Maven module summary **2,661 tests, 0 failures, 0 errors, 11 skipped**; TestSuite reports **2,662 tests / 12 skipped**. The previously failing Midgar and Esika/Bridge fixture checks no longer fail. The workflow explicitly removes the three `UntapStepCastTest` cases before the main suite, so this is **not** an unmodified all-tests run. [Raw Surefire and verification artifact 17881878279](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51871265302/artifacts/17881878279), uploaded 258 files, ZIP SHA-256 `8830860a946fe35814d58190ba1482799410ca90b127f065e5f133c23312f96e`.
- [Untap isolation 51871265198](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51871265198): **BUILD SUCCESS**, **3 tests, 0 failures, 0 errors, 0 skipped** in `forge.gamesimulationtests.priority.UntapStepCastTest`. The job explicitly verified all three named cases without exclusions. [Raw Surefire artifact 17881539812](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51871265198/artifacts/17881539812), uploaded 20 files, ZIP SHA-256 `6f8f2461b235c0d3695bb587d860b97d427fdd47b22ce5f11da8ee43926a0792`.
- Phase 3 policy-budget gate verified **17 scenarios**, nine differing from the permissive Phase 2 baseline.

**Acceptance accounting:** remain at **9/21** fully checked until the broader baseline/no-regression criterion is substantiated, including documented skipped/excluded cases and comparisons to the pinned Phase 2 baseline. Separate green runs do not prove a combined unmodified full-suite pass, superiority in live matches, or Smiles' target-application build. Do not silently count these as additional checked boxes.

**Next verification:** (1) run a combined regression with all three Untap cases included and retain raw reports; (2) verify modal/transform and Arcades/High Alert live gameplay; (3) expand paired Commander/Constructed matches beyond smoke seeds with raw per-seat outcomes and decision evidence; (4) package the checksummed source manifest and obtain an independently reproduced Smiles build.

## December 26 — combined regression with Untap included

- Commit [`ebdc324`](https://github.com/rageoftheday/TestingPoliferate/commit/ebdc3244a832a715528c1a82b08adf2cc77c14bb) added a separate combined-suite workflow without removing `UntapStepCastTest`.
- [Combined Forge run 51874649875](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51874649875) **passed** (`BUILD SUCCESS`). Final Maven module summary: **2,664 tests, 0 failures, 0 errors, 11 skipped**; TestSuite: 2,665 tests / 12 skipped. Its explicit XML report gate printed **"Combined suite included and passed all three Untap cases"**. Phase 2 reconstruction verified 185/185 source files. Phase 3 budget verified 17 scenarios, nine differing from permissive Phase 2.
- [Combined raw test reports artifact 17882724711](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51874649875/artifacts/17882724711), ZIP SHA-256 `f18f960dfbc962441ec81ffa8011299109ae502e2560594339008344e6625b62`.
- **Scope:** this is the documented combined regression with the three repaired Untap cases restored; 11 other skips remain in Maven's final summary. The workflow installs dedicated Phase 3 and repaired rules fixtures and therefore does not establish an unmodified upstream Forge test run. The broader acceptance item stays open pending explicit pinned Phase 2 comparison and skip audit; the Phase 3 total remains 9/21. Gameplay superiority and Smiles target build remain unverified.

## December 26 — paired benchmark analyzer CI validation

- [Paired run 51875315383](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51875315383) passed: four live games, 12 matched seat rows, 352 gameplay events, zero simulation/event diagnostic lines. Commander each policy 1W/3L; Constructed each policy 1W/1L; no censored results. Analysis JSON produced, observed win-rate difference zero for both formats.
- [Paired run 51875385648](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51875385648) passed after commit [`bad16fc`](https://github.com/rageoftheday/TestingPoliferate/commit/bad16fca8d71e1f276d103ecebe10153b06bb16e): five analyzer unit tests passed, four live games, 12 matched seat rows, 382 gameplay events, zero simulation/event diagnostic lines. Same observed W/L outcomes, no censored results, JSON analysis generated.
- These two runs reuse the same single seed per format and are **not independent paired samples**. They do not support a superiority, parity, or statistical significance claim. Expand distinct seeds and inspect decision traces before checking match-level performance acceptance boxes. Keep acceptance at 9/21.

## December 26 — expanded paired-run failure (do not certify)

- [Run 51877393556](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51877393556) tested four distinct seeds per format (16 games), produced 48 player-seat rows and 1,342 events; Forge's paired-game test passed, but the workflow **failed** the zero-diagnostic gate. Raw artifact [17884492407](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51877393556/artifacts/17884492407), ZIP SHA-256 `58a4d5df15c6a4e80a6d28dd084f5f0fdf3150e0edfd24579ee6b18e43865dd5`.
- `simulation-diagnostics.txt` records two occurrences: `Flat Monte Carlo rollout failed, using the heuristic choice instead: java.lang.IllegalStateException: Phase.nextPhase() is called, but Stack isn't empty.` Stack: `PhaseHandler.onPhaseEnd` → `PhaseHandler.devAdvanceThroughTurnEnd` → `FlatMonteCarloPicker.withOpponentTurn` (line 1980) → `rolloutMain` (1812). The logged occurrences precede the Commander pair 3 game 0 completion. **This is a rollout-phase/stack-state defect, not a successful simulation.** Do not suppress the diagnostic or relax the gate.
- Descriptive raw outcomes: Commander Phase 2 4W/12L and Phase 3 4W/12L; Constructed both 4W/4L. These are not certified clean and cannot support superiority. Investigate stack resolution before calling `devAdvanceThroughTurnEnd` in the Phase 3 opponent-turn horizon; add a focused regression reproducing nonempty-stack transitions and verify no rules bypass.

## December 26 — expanded paired run 10 clean but Commander regression signal

- [Run 51878864552](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51878864552) on source commit `6bac94f6dd70ad7603d501268a084d6269b5d553` **passed**: seven analyzer unit tests, Forge live-match test, 16 games, 48 seat rows, 1,346 gameplay events, **zero simulation/event diagnostics**. Artifact [17885965182](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51878864552/artifacts/17885965182), SHA-256 `f250b87cd9658eaec64aea0b55572a7fc31a3666050654c491ab42263ac83ecb`.
- Commander Phase 2: 5W/9L/2 censored; Phase 3: 2W/12L/2 censored. Constructed: both 4W/4L. The clean run shows a **potential Commander regression**, not proof of population-level superiority or inferiority. The censored results and shared-game correlation prevent naive independent-seat significance tests.
- The previous [run 51877393556](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51877393556) still establishes a reproducible intermittent Monte Carlo stack-phase failure; a subsequent clean run does **not** repair it. Prioritize focused rollout stack-state tests and strategy decision tracing before checking further acceptance items. Acceptance remains 9/21.

## December 26 — stack-guard validation and distinct copied-ability mapping failures

- Commit [`97d384d`](https://github.com/rageoftheday/TestingPoliferate/commit/97d384d26ee826f4e5ef86e9ea2778e13b0ffcde) passed [standard regression 51881218898](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51881218898) (2,662 tests, 0 failures/errors, 12 skipped), [combined regression 51881218971](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51881218971) (2,665 tests, 0 failures/errors, 12 skipped), and integration compile.
- [Expanded paired run 51881218903](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51881218903) completed 16 games, 48 seat rows and 1,300 gameplay events, but failed zero-diagnostic gate with **two different errors from the earlier stack-phase failure**: `java.lang.RuntimeException: Couldn't map Coveted Jewel (without paying its mana cost)/1307410669` and `java.lang.RuntimeException: Couldn't map Nihil Spellbomb (without paying its mana cost)/193894325`. These exact messages were extracted from artifact [17885459447](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51881218903/artifacts/17885459447), SHA-256 `1c2c9f563921dca121dbc55649d97e4b65787f55bba75f7dfe72c98c9ab6e42c`.
- **Do not misattribute this run's failures to a stack-transition regression:** it instead exposes simulated spell-ability mapping of free-cast copies. No stack-phase error was observed in this run, but the intermittent stack defect remains unproven resolved. Next: trace `Couldn't map` throw site in the simulation ability copier, reproduce free-cast Coveted Jewel and Nihil Spellbomb, then test mapping and the stack guard together.
- Raw match outcomes: Commander each policy 3W/9L/4 censored; Constructed each policy 4W/4L. Do not certify AI superiority or mark additional acceptance boxes. Acceptance remains 9/21.

## December 26 — stable-ID free-cast mapping passes full CI; Commander remains weaker

- Commit [`41c219d`](https://github.com/rageoftheday/TestingPoliferate/commit/41c219def3c35f8065f130944bd4c611a5cd755c) fixes simulation host lookup for transient free-cast card views using an existing matching card ID in both games, rejecting unmappable offers rather than manufacturing cards.
- Integration compile, source-archive integrity, standard regression and combined Forge regression all **passed**; combined TestSuite **2,665 tests, 0 failures/errors, 12 skipped**.
- [Paired run 51883748807](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51883748807) **passed** with 16 games, 48 seat rows, 1,342 gameplay events, 7 analyzer tests and **zero diagnostics**. Artifact [17887117392](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51883748807/artifacts/17887117392), SHA-256 `2ddd91a09036fd8a6c29ae3463c3594b03be4b3820128b0143a943e79109d7d4`. The prior Coveted Jewel/Nihil Spellbomb mapping errors and phase-stack exception did not recur in this run; intermittent bugs still require targeted tests to claim full closure.
- Commander: Phase 2 **6W/8L/2 censored**, Phase 3 **1W/13L/2 censored**; Constructed both **4W/4L**. The Commander deficit is a strong investigation signal but not a statistically certified global win-rate claim. Prioritize seat-paired turn-by-turn decision logs and targeted Commander strategy fixes, rather than declaring Phase 3 stronger. Keep acceptance at 9/21 until the checklist's exact requirements are met.
