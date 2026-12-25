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
- [ ] Connect `MultiplayerThreatModel` to real multiplayer opponent targeting, threat, and response decisions. Candidate source now routes real public lethal pressure through `AiAttackController.choosePreferredDefenderPlayer`; actual legal targeting stays with Forge. Standalone tests passed locally; real Forge fixture/CI and broader response decisions remain pending.
- [x] Connect `CommanderThreatModel` to **per-source** commander damage and multiplayer Commander ramp/tax urgency. Commit `82fb5c70` passed [Forge regression 51864526684](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526684): 2,653 tests, 0 failures, 0 errors, 11 skipped (TestSuite: 2,654 / 12 skipped; three known separate Untap exclusions). This is a conservative eligible unblocked-attack warning, not full Commander target selection or win-rate evidence.
- [ ] Verify double-faced/MDFC face selection (including Esika // The Prismatic Bridge), land/spell modes, and transform permissions.
- [ ] Verify proactive survival blocking, attack taxes, counterspells, blink/ETB, tutoring, ramp and combo choices without rules regressions.
- [ ] Preserve legal attack permission and toughness-based combat damage from Arcades, High Alert and other card effects.
- [ ] Confirm no detrimental changes to Phase 2 features or existing formats.

## Match-level evidence
- [ ] Paired, seeded, seat-swapped Phase 2 vs Phase 3 AI-versus-AI matches with reproducible decks and seeds. Dedicated pinned-precon smoke harness committed in `1e2f0b52`; first [paired workflow 51866192505](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866192505) failed before gameplay due to raw HTTP 503; pinned-archive reconstruction fixed this, [paired rerun 51866769352](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352) reached the actual match test and is still running. See `PAIRED-MATCH-PROTOCOL.md`.
- [ ] Record raw results: win/loss/draw, turns survived, mana development, missed lethal, decision traces and sample size.
- [ ] Run multiplayer Commander and representative other formats; quantify both improvement and regressions.
- [ ] Investigate all failed or flaky tests; no unexplained failures hidden behind a green summary.

## Smiles delivery
- [x] Early integration handoff: `SMILES-PHASE3-INTEGRATION-HANDOFF.md`.
- [ ] Publish all production changed files, manifest with SHA-256, dependencies, integration diff, complete test evidence and known limitations.
- [ ] Provide a Windows BAT DRY-RUN/APPLY/ROLLBACK package with backups if delivering a patch ZIP.
- [ ] Smiles integration commit built and tested in the target application.

**Completion rule:** Mark Phase 3 100% only when all applicable boxes above are checked with verifiable run IDs, commits and raw results. Default-enabled is **not** the same as fully implemented or proven superior.
