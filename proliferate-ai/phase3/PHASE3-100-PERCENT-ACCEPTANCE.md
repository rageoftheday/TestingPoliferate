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
