# Proliferate AI 0.3.4 — Phase 2 handoff for Smiles

**Prepared:** 2026-12-24  
**Purpose:** Reproducible source review and integration handoff, not a claim of a fully verified release.  
**Development branch:** `development/proliferate-ai-0.3.4`  
**Source/archive branch:** `desktop-backup` (preserve as a recovery snapshot)

## Start here

The uploaded Windows workspace lives at `desktop-backup:Poliferate-Patches/0.3.4/`, particularly:
- `ai-survival-20261223-132011-f66e4bd5/Proliferate-main/` — project working tree, including nested Forge engine.
- `Phase2-Compact-Source-Exporter-r2/Phase2-Compact-Source-Exporter-r2/output/` — `Phase2-Changed-Source.zip`, `INCLUDED-FILES.csv`, `EXCLUDED-REVIEW.csv`, `SUMMARY.txt`. **Nested Forge only.**
- `Phase2-Outer-Source-Auditor/Phase2-Outer-Source-Auditor/output/` — `Phase2-Outer-Source-Review.zip`, `OUTER-INCLUDED.csv`, `OUTER-EXCLUDED-REVIEW.csv`, `OUTER-SUMMARY.txt`. **Candidate outer files, not proven changes.**
- `Proliferate-Patches/Proliferate-Phase2-Final-Audit-r2/Proliferate-Phase2-Final-Audit-r2/reports/20261224-150243/` — `SUMMARY.txt`, `GIT-CHANGES.txt`, `ALL-FILES-SHA256.csv`, `MAVEN-TEST.log`.
- `Proliferate-Patches/Patches/0.3.4/` — Phase 2 experimental patch scripts, tests, backups and logs. These are **history and review material**, not automatically an ordered patch series.

**Important:** Paths above are relative to `Poliferate-Patches/0.3.4/` unless already shown as full. For GitHub, prefix with `Poliferate-Patches/0.3.4/`. Do not treat backup or build-output files as installable source.

## Evidence from uploaded reports

- Compact Forge exporter: nested Forge Git HEAD `50b6a8fa93451e515a292cabe90690a4a1dbe299`; 171 tracked changed, 15,156 untracked, 185 included, 15,140 excluded/review. These counts describe exporter classifications, not a clean merged patch.
- Outer auditor: outer Git baseline **absent**; 2,080 visited, 1,032 included, 1,048 excluded/review, 0 deleted tracked paths reported. The 1,032 are **candidates**, not verified modifications.
- Final audit: 82,108 files inventoried excluding generated directories; one Git repository detected. `ALL-FILES-SHA256.csv` inventories files rather than only changes; `GIT-CHANGES.txt` is authoritative only for paths with preserved Git metadata.
- Uploaded Maven run finished 2026-12-24 15:04:44 -07:00, exit 0, BUILD SUCCESS: 35 tests, 0 failures, 0 errors, 0 skipped. The run targeted `Phase2DThreatClassifierTest`, `AiIllegalTargetCastTest`, `Phase2ILethalCounterProbeTest`, `Phase2GEmergencyCounterTest`, `FlatMonteCarloCounterWallTest`, `CountersProliferateAiTest`, and `CountersPutAiTest`. This is **not** evidence that the complete application regression suite passed.

## Changes and experiments to review

Phase 2 work focuses on defensive play, multiplayer survival, blocking and combat decisions, threat classification, counterspell emergency responses, lethal-counter probing, illegal-target avoidance and counter/proliferate AI. Relevant named test/patch materials in the uploaded workspace include:
- `Phase2DThreatClassifierTest.java`
- `Phase2GEmergencyCounterTest.java`
- `Phase2ILethalCounterProbeTest.java`
- `Proliferate-Phase2G-Emergency-Counter-Fix/`
- `Proliferate-Phase2H-Defense-Baseline/`
- `Proliferate-Phase2I-Lethal-Counter-Probe/`
- `phase2-regressions/` (includes experimental trample/blocking patches)
- `Phase2-Verified-Overlay-Sync/`
- `Phase2C-Controllers-Collector/` and other Phase2C preview packages.

These names identify **areas and artifacts for inspection**, not proof that every preview or experimental patch is present in the final working tree or passes regression tests. Compare the live source against the preserved nested Forge baseline before cherry-picking any patch.

## Recommended integration procedure

1. Preserve the `desktop-backup` branch and record its commit SHA. Work on a new branch based on the intended Proliferate integration target.
2. Retrieve the final audit reports and both compact exports. Check ZIP contents and manifest paths; review exclusions before concluding all relevant changes are included.
3. Use nested Forge baseline `50b6a8fa93451e515a292cabe90690a4a1dbe299` for tracked Forge diffs. Review untracked candidates individually; do not bulk-copy generated `target/`, `.class`, logs, local backups, dependency caches or third-party upstream source.
4. Establish a **separate known baseline** for the outer Proliferate project before calling any outer file a modification. Preserve original licenses and attribution to Forge and Proliferate.
5. Build using Java 17 and Maven (the source workspace used Temurin 17 and Maven 3.9.x). Run targeted tests listed above, then the full application regression suite and gameplay scenarios, especially multiplayer Commander.
6. Document every integrated file with original path, destination, change category, upstream/base SHA where available, SHA-256, test coverage, and any conflict resolution. Keep excluded/review files in a separate manifest.
7. Include Windows BAT entry points with DRY-RUN, APPLY, backups, and ROLLBACK for any distributable patch. Do not modify an installed `D:\Proliferate` game during source review.

## Known limitations / open gates

- **No complete outer-project baseline:** cannot certify that all modified outer files are identified.
- **Full regression not proven:** the reported 35 passing tests are targeted tests only.
- **Generated/third-party content:** must not be confused with authored source changes or indiscriminately uploaded into the development branch.
- **Integration-ready code bundle not yet certified:** this handoff indexes the uploaded evidence; it does not assert that all candidate source files are reviewed, merged, or releasable.
- **Unresolved AI behaviors:** humanlike threat prioritization, combo-aware tutoring, blink and ETB optimization, taxes, multi-block survival, multiplayer targeting and counterspell timing need continued scenario testing.

## Source integrity and provenance

The original per-file SHA-256 inventory is in the final audit folder. Git blob IDs are not SHA-256 checksums. For a distributable Phase 2 package, produce a *changed-files-only* SHA-256 manifest after the baseline comparison, alongside the complete addition/modification/deletion list, tests, dependencies and compatibility notes.

## For Smiles

**Do not import the entire backup as a patch.** Use the audited source exports and compare them against the correct Proliferate/Forge baselines. Treat experimental patch ZIPs as development history. The uploaded targeted Maven test report is positive, but a full integration test and final source-diff reconciliation are still required.

**Status:** Source and evidence uploaded; handoff index published; final exhaustive changed-file certification and complete integration validation remain open.
