# Proliferate AI 0.3.4 — Phase 3 roadmap

Status: PLANNING / BASELINE AUDIT (not implemented or certified).
Branch: `development/proliferate-ai-0.3.4`.
Forge baseline: `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
Java 17 / Maven 3.9.x. Preserve Forge and Proliferate attribution.

## Phase 2 handoff baseline

- Verified 185 Forge overlay source files; 35 targeted tests passed.
- Modified full Forge suite passed in run 51725087995 **with 3 UntapStepCastTest cases excluded**. Those regressions remain unresolved and must not be reported as fixed.
- Outer 1,032 files are review candidates, not confirmed modifications.
- AI-only Nature's Revolt and Phantom Steed casting restrictions and combo-catalog exclusion remain temporary.
- Proliferate bridge regression and multiplayer Commander gameplay remain uncertified.

## Phase 3 priorities and acceptance criteria

- [ ] **P3.0 Audit and baseline:** Reconstruct Phase 2 source in isolated Forge checkout, confirm tests and capture current AI decision entry points. Never modify installed `D:\Proliferate`.
- [ ] **P3.1 Multi-turn planner:** Evaluate candidate actions over turn cycles using survivability, tempo, card advantage, resource development and win probability. Compare against single-turn baseline on fixed seeded scenarios.
- [ ] **P3.2 Survival-first combat:** Recognize lethal, profitable multi-blocks, chump blocks, commander damage, protection, attack taxes and the value of retaining defenders. Include Solemn Simulacrum-style sacrifice-to-survive cases.
- [ ] **P3.3 Stack/counterspell intelligence:** Recognize immediate wins, interaction windows, bait, commander threats and multiplayer priority. Test emergency counter and hold-up-mana decisions.
- [ ] **P3.4 Multiplayer Commander threat model:** Track each opponent's board, mana, available interaction, commander pressure, combo potential and political incentives.
- [ ] **P3.5 Tutor/ramp planning:** Prioritize missing land drops, mana sources and combo pieces while avoiding dead tutor selections; include Land Tax and mana-dork scenarios.
- [ ] **P3.6 Blink/ETB/recursion:** Evaluate Sword of Hearth and Home, Niko shards, Solemn Simulacrum, Teleportation Circle and repeatable blink engines.
- [ ] **P3.7 Replay-based evaluation:** Record decision context, legal candidates, scores, selected action and observed outcome in deterministic test fixtures; no autonomous model training until consent and design review.
- [ ] **P3.8 Integration handoff:** Changed-file manifest, checksums, docs, test logs, known limitations and Windows DRY-RUN/APPLY/ROLLBACK BAT scripts.

## Engineering rules

1. Preserve MTG rules legality and do not alter Forge rules solely to make AI tests green.
2. Do not delete or suppress failing tests without recording their exclusion and impact.
3. Work in isolated source checkout; backup before any apply operation.
4. Implement one small measurable decision improvement at a time, with unit tests and reproducible CI.
5. Do not claim a feature is complete until a test demonstrates its intended behavior.
6. Maintain a Phase 3 change log and integration documentation for Smiles.
