# Proliferate AI 0.3.4 — Phase 2 release candidate (Smiles integration)

**Release classification: SOURCE RELEASE CANDIDATE — NOT FINAL GAMEPLAY CERTIFICATION.**

## Delivered

- Reproducible SHA-256 manifests: **185/185 Forge files** and **1,032/1,032 outer-source candidates** independently verified, zero mismatches ([successful integrity run](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51691287217)).
- All 185 Forge overlay files reconstructed and verified ([successful reconstruction run](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51691002171)).
- **35 targeted Phase 2 tests passed**, zero failures, Java 17/Maven build success in a fresh GitHub Actions runner ([targeted regression run](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51691894507)).
- Windows `VERIFY-PHASE2.bat` and `RECONSTRUCT-PHASE2.bat`, source manifests, integrity verifier, reconstruction script, acceptance matrix, and integration documentation.
- A full Forge regression CI workflow that runs under Xvfb to support desktop GUI tests. Its outcome must be recorded separately.

## AI work represented

Defensive AI, multiplayer survival, counterspell timing and emergency responses, lethal threat evaluation, combat blocking and trample, AI planning/land/blink/overload helpers, and targeted regression tests. **Presence of source code is not proof of gameplay success**; see `PHASE2-CERTIFICATION-GATES.md`.

## How Smiles integrates

1. Preserve `desktop-backup`, `Desktop-Backup`, and `main` branches. Do not use an old local Windows drive as a prerequisite.
2. Start from Forge commit `50b6a8fa93451e515a292cabe90690a4a1dbe299`, Java 17, Maven 3.9.x.
3. Reconstruct the 185-file overlay using `python proliferate-ai/phase2-smiles/reconstruct_forge_overlay.py --output phase2-overlay` from a clone of the development branch.
4. Copy the verified overlay contents to a **separate** Forge checkout; do not copy `PHASE2-VERIFICATION.json` into the engine.
5. Run `mvn -B -ntp -pl forge-gui-desktop -am test -Dsurefire.failIfNoSpecifiedTests=false -Dtest=Phase2DThreatClassifierTest,AiIllegalTargetCastTest,Phase2ILethalCounterProbeTest,Phase2GEmergencyCounterTest,FlatMonteCarloCounterWallTest,CountersProliferateAiTest,CountersPutAiTest`.
6. Review all 1,032 outer candidates against an independently established Proliferate baseline before merging any. They are **not** 1,032 confirmed changes.
7. Run complete Forge and bridge regression, plus representative multiplayer Commander scenarios, before a production merge.

## Known open gates

- Full Forge suite has not yet passed. Initial CI failed instantiating `forge.PanelTest` on a headless runner; a virtual-display rerun is configured.
- Outer-project baseline comparison is incomplete; complete modified/deleted outer file attribution is not proven.
- Complete Proliferate bridge regression has not passed independently. Earlier history includes Firesong fixture failures and `lethalDoubtCost`.
- Gameplay scenarios covering survival, attack taxes, stack decisions, blink, tutors and multiplayer Commander are not certified.
- The exporter classified 171 tracked Forge changes but the source overlay manifest contains 170 modified tracked files plus 15 untracked files. Investigate any omitted tracked deletion before claiming an exhaustive changed-file diff.
- Preserve original Forge and Proliferate licensing and attribution.

**Decision:** Suitable as a verified, targeted-test-passing **source release candidate for Smiles to review/integrate**, not a production-certified AI release.
