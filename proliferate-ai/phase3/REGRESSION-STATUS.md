# Phase 3 verification status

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
