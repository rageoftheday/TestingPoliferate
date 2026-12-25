# Phase 3 — Smiles integration handoff (December 25, 2026)

**Target:** Proliferate AI 0.3.4. **Deadline:** December 26, 2026. **Status:** limited, opt-in Forge integration is ready for source review; full Phase 3 strategy is **not** complete or gameplay-certified.

## Integrate together as one reviewed source change

The *actual live integration* is exactly these two overlay files, on top of the reconstructed Phase 2 Forge source:

1. `proliferate-ai/phase2-smiles/forge-overlay/forge-ai/src/main/java/forge/ai/SmartAi.java` — adds `SmartAi.PHASE3` (ON by default) and gates the existing ramp decision.
2. `proliferate-ai/phase2-smiles/forge-overlay/forge-ai/src/main/java/forge/ai/Phase3Planner.java` — estimates combined next-turn eligible attacker damage across opponents and screens risky ramp.

The following files are **test/experimental code, not additional production hooks**:

- `proliferate-ai/phase3/Phase3LiveGameFixtureTest.java` — real Forge Game/Player/Card integration fixtures; copy to `forge-gui-desktop/src/test/java/forge/ai/simulation/` for testing.
- `proliferate-ai/phase3/Phase3PlannerBudgetTest.java` — deterministic arithmetic and feature-gate checks.
- `proliferate-ai/phase3/Phase3RampPolicyBenchmark.java` — policy scenarios, **not win-rate measurements**.
- `proliferate-ai/phase3/TurnHorizonScorer.java`, `MultiplayerThreatModel.java`, `CommanderThreatModel.java` and their corresponding tests — standalone research prototypes; **not wired into Forge gameplay**.

## Reproduce the validated build

- Java 17, Maven 3.9.x, Python 3.10+.
- Pinned Forge revision: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Reconstruct and checksum-verify all 185 archived Phase 2 Forge files using `proliferate-ai/phase2-smiles/reconstruct_forge_overlay.py` (see `proliferate-ai/phase2-smiles/README.md`). Apply the verified Phase 2 overlay to an **isolated** checkout of the pinned Forge revision.
- Follow `.github/workflows/phase3-forge-regression.yml` exactly for the Phase 2 compatibility guards, two Phase 3 overlay files, Forge fixture, Xvfb and Maven tests. Do not skip `apply_phantom_steed_ai_guard.py` or `exclude_steed_revolt_combo.py`.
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
