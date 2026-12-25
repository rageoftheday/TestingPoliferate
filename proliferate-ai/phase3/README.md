# Phase 3 — integration engineering

**Current scope (December 25):** Default-enabled live survival/ramp and attack-tax urgency, real per-commander-source damage warnings, per-seat policy comparisons, and sampled next-opponent-turn rollout scoring have passed documented Forge regression. The new live multiplayer opponent preference candidate has passed standalone tests locally and awaits Forge CI. See `SMILES-PHASE3-INTEGRATION-HANDOFF.md` for the current production file map and exact evidence, and `PHASE3-100-PERCENT-ACCEPTANCE.md` for unfinished work. The sections below describe the historical foundation and do not supersede the current handoff.

## Verified current scope
Standalone Java 17 prototypes:
- `TurnHorizonScorer`: two-position heuristic with survival-first penalty.
- `MultiplayerThreatModel`: lethal, commander damage, combo urgency ranking.
- Deterministic executable assertion tests; GitHub Actions run 51727560377 passed.

**These are not yet used by the live Forge AI.** No Phase 3 gameplay improvement has been measured.

## Forge integration audit (2026-12-24)

Phase 2 source was inspected in `desktop-backup`:
- `forge-ai/src/main/java/forge/ai/simulation/SpellAbilityPicker.java`: `getCandidateSpellsAndAbilities()` obtains legal/payable spell ability candidates through `canPlayAndPayForSim`. The picker already has simulation and plan state. This is a candidate entry point, **not** proof that all AI decisions pass through it.
- `forge-ai/src/main/java/forge/ai/simulation/GameStateEvaluator.java`: `getScoreForGameState` runs combat simulation; `getScoreForGameStateImpl` evaluates hands, mana, battlefield and opponents. Its terminal scoring already discounts delayed wins/losses.
- `forge-ai/src/main/java/forge/ai/AiController.java`: AI orchestrator with simulation picker and fallback choices.
- `forge-ai/src/main/java/forge/ai/SmartAi.java`: existing per-seat feature flags. Two improvements are deliberately OFF because they performed worse in earlier AI-vs-AI games.

## Integration plan and safety gates

1. Reconstruct all 185 Phase 2 files in an isolated Forge checkout at pinned baseline `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
2. Instrument `SpellAbilityPicker` to capture the legal candidate set, simulator score, selected action and turn context **without changing selection**. Compare traces with baseline and seed reproducibly.
3. Add a Phase 3 feature flag to `SmartAi` defaulting OFF. Integrate a planner adapter **only for already legal actions**. Avoid double-counting mana, board and win-state scoring already present in `GameStateEvaluator`.
4. Use Forge game copies and real next-turn simulation where possible. A standalone numeric estimate must not be treated as a rules-accurate forecast.
5. Run targeted Forge tests, all unmodified Forge tests, Proliferate bridge tests and Commander multiplayer scenarios. Report every excluded test; never call the 3 excluded untap tests fixed.
6. Benchmark seeded Phase 2 versus Phase 3 matches (same decks, seats and seeds) and require improved survival and decision quality with no rules regressions.
7. Publish full changed-file manifest, SHA-256, source, BAT DRY-RUN/APPLY/ROLLBACK and reproducible handoff for Smiles.

## Known limitations

The standalone threat model accepts aggregate commander damage already taken; real Commander needs **per-opponent commander damage tracking**. The horizon scorer uses supplied future estimates, not actual game rollouts. These models require refinement before production wiring.

## First live Forge hook (commits c109624, d72e97f)

The Phase 2 overlay now adds `SmartAi.PHASE3`, **OFF by default**, and calls `Phase3Planner.rampSafe(ai)` from `SmartAi.rampsNow` only when the flag is enabled. The adapter checks each opponent's potentially attacking creatures for estimated next-turn lethal damage and vetoes ramp when lethal is plausible. It does **not** override legality, simulate blockers, predict spells, implement the standalone two-turn scorer, or apply to all action selection. It has not yet been compiled or gameplay-certified against reconstructed Forge; treat it as an integration candidate.
