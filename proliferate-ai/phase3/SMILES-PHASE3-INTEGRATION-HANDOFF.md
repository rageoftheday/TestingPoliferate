# Phase 3 — Smiles integration handoff (December 25, 2026)

**Target:** Proliferate AI 0.3.4. **Deadline:** December 26, 2026. **Status:** limited, default-enabled Forge integration is ready for source review; full Phase 3 strategy is **not** complete or gameplay-certified.

## Integrate together as one reviewed source change

The *actual live integration* is these two overlay files and the shared Commander model, on top of the reconstructed Phase 2 Forge source:

1. `proliferate-ai/phase2-smiles/forge-overlay/forge-ai/src/main/java/forge/ai/SmartAi.java` — adds `SmartAi.PHASE3` (ON by default) and gates the existing ramp decision.
2. `proliferate-ai/phase2-smiles/forge-overlay/forge-ai/src/main/java/forge/ai/Phase3Planner.java` — estimates combined next-turn eligible attacker damage across opponents and screens risky ramp.
3. `proliferate-ai/phase3/CommanderThreatModel.java` — copy this same shared model into `forge-ai/src/main/java/phase3/CommanderThreatModel.java`; the planner consumes actual Forge per-commander damage history.

The following files are **test/experimental code, not additional production hooks**:

- `proliferate-ai/phase3/Phase3LiveGameFixtureTest.java` — real Forge Game/Player/Card integration fixtures; copy to `forge-gui-desktop/src/test/java/forge/ai/simulation/` for testing.
- `proliferate-ai/phase3/Phase3PlannerBudgetTest.java` — deterministic arithmetic and feature-gate checks.
- `proliferate-ai/phase3/Phase3RampPolicyBenchmark.java` — policy scenarios, **not win-rate measurements**.
- `proliferate-ai/phase3/TurnHorizonScorer.java`, `MultiplayerThreatModel.java` and their corresponding tests — standalone research prototypes; **not wired into Forge gameplay**.

## Reproduce the validated build

- Java 17, Maven 3.9.x, Python 3.10+.
- Pinned Forge revision: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Reconstruct and checksum-verify all 185 archived Phase 2 Forge files using `proliferate-ai/phase2-smiles/reconstruct_forge_overlay.py` (see `proliferate-ai/phase2-smiles/README.md`). Apply the verified Phase 2 overlay to an **isolated** checkout of the pinned Forge revision.
- Follow `.github/workflows/phase3-forge-regression.yml` exactly for the Phase 2 compatibility guards, two Phase 3 overlay files, shared Commander model, Forge fixture, Xvfb and Maven tests. Do not skip `apply_phantom_steed_ai_guard.py` or `exclude_steed_revolt_combo.py`.
- Keep `SmartAi.PHASE3` ON by default. Turn it on explicitly in an isolated test game with `SmartAi.turnOn(game, SmartAi.PHASE3)`.
- Do **not** overwrite `D:\Proliferate`. This is a source handoff, not a Windows binary installer. If distributing a Windows patch ZIP, add a BAT with DRY-RUN/APPLY/ROLLBACK, backups and checksums.

## Verified evidence and exclusions

- Successful Forge regression before the latest two High Alert removal/multiplayer commits: [run 51827784442](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51827784442). It includes real Forge tests of defender attack permissions, Arcades and High Alert.
- Newer regression runs for the High Alert removal and multiplayer controller-scope fixtures were **still running at the time this document was prepared**: [run 51829868953](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51829868953), [run 51829930383](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51829930383). Check their final status before claiming these cases passed.
- The Forge regression deliberately excludes the **three unresolved `UntapStepCastTest` cases**. Therefore a green workflow is not an unmodified full-suite pass.
- Standalone horizon tests pass in CI, but these tests do **not** establish production integration.
- Phase 2 historical bridge failures and the missing Firesong fixture remain separate certification gaps.

## What the current live feature does and does not do

**Does:** By default, veto some otherwise legal mana-development choices if estimated combined enemy creature attack damage exceeds a conservative life budget. The underlying Forge engine supplies combat attack eligibility and combat-damage evaluation, including tested Arcades/High Alert defender interactions.

**Does not:** Rewrite Forge combat rules, choose blockers, simulate opponent responses, evaluate commander damage by source, select modal double-faced card faces, use the standalone multi-turn horizon scorer, or demonstrate improved match win rate. Attack-damage estimates remain conservative and can overcount attackers that will attack other players or be blocked.

## Suggested integration sequence for December 26

1. Merge **Phase 2 verified reconstruction + the two Phase 3 production overlay files** into Smiles's integration branch, preserving the default-ON flag.
2. Run targeted real Forge fixture and full documented regression; review every failure and exclusion. Do not call an in-progress run green.
3. Smoke-test default-ON and explicitly overridden OFF decisions on the same multiplayer board. Ensure baseline decisions remain unchanged with the flag OFF.
4. Integrate the standalone models only as a later, separately gated change after a real Forge state adapter and paired, seat-swapped AI-versus-AI games exist.
5. Record the exact integration commit, changed-file manifest, source checksums, Forge pin, tests and known limitations before tagging a release.

**Release designation:** Phase 3 **early integration / preview**, not Phase 3 complete.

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
