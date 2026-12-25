## Reconstruct all 185 archived Forge source files

The [Python reconstruction utility](reconstruct_forge_overlay.py) and [Windows BAT launcher](RECONSTRUCT-PHASE2.bat) can retrieve **all 185 files** directly from the archived `desktop-backup` source tree. Each file must match the checked-in SHA-256 digest and byte count before being written to an isolated `phase2-verified-forge-overlay` directory. This avoids depending on the legacy Windows D: drive or ZIP extraction and includes all 170 tracked modified files plus 15 untracked files.

Run `RECONSTRUCT-PHASE2.bat` on Windows with Python 3.10+ and network access, or `python reconstruct_forge_overlay.py --output phase2-verified-forge-overlay` on another platform. A JSON file records individual verification results. **This utility has been committed but has not been executed successfully in the current environment, where public GitHub raw-host DNS is unavailable.** Its existence is not a certification of source integrity, build, or regression results. Do not apply this overlay directly to a production Forge installation without reviewing the differences.

# Phase 2 — Smiles source and integration entry point

**Project:** Proliferate AI 0.3.4 (not the separate Spellweaver project).  
**Status:** Source handoff and manifests published; complete source integration and full regression **not certified**.  
**Source branch:** `desktop-backup`; **development branch:** `development/proliferate-ai-0.3.4`.  
**Working-tree reference:** `Poliferate-Patches/0.3.4/ai-survival-20261223-132011-f66e4bd5/Proliferate-main/`.

## Downloadable source and audit evidence

| Artifact | Purpose |
| --- | --- |
| [Forge changed-source ZIP](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Phase2-Compact-Source-Exporter-r2/Phase2-Compact-Source-Exporter-r2/output/Phase2-Changed-Source.zip) | Compact nested Forge source export; **not** the whole application |
| [Forge included manifest](FORGE-INCLUDED-FILES-SHA256.csv) | 185 included paths and SHA-256 values: 170 tracked changed + 15 untracked |
| [Forge exclusions](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Phase2-Compact-Source-Exporter-r2/Phase2-Compact-Source-Exporter-r2/output/EXCLUDED-REVIEW.csv) | 15,140 excluded/review entries; review for missing authored source |
| [Outer candidate ZIP](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Phase2-Outer-Source-Auditor/Phase2-Outer-Source-Auditor/output/Phase2-Outer-Source-Review.zip) | Outer Proliferate candidate source; **not** a verified diff |
| [Outer candidate manifest](OUTER-CANDIDATES-SHA256.csv) | 1,032 candidate files with SHA-256 values; no outer baseline |
| [Outer exclusions](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Phase2-Outer-Source-Auditor/Phase2-Outer-Source-Auditor/output/OUTER-EXCLUDED-REVIEW.csv) | 1,048 excluded/review entries |
| [Final audit summary](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Proliferate-Patches/Proliferate-Phase2-Final-Audit-r2/Proliferate-Phase2-Final-Audit-r2/reports/20261224-150243/SUMMARY.txt) | Scope and run metadata |
| [Git changes audit](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Proliferate-Patches/Proliferate-Phase2-Final-Audit-r2/Proliferate-Phase2-Final-Audit-r2/reports/20261224-150243/GIT-CHANGES.txt) | Nested Forge tracked changes and untracked status |
| [Full file checksum audit](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Proliferate-Patches/Proliferate-Phase2-Final-Audit-r2/Proliferate-Phase2-Final-Audit-r2/reports/20261224-150243/ALL-FILES-SHA256.csv) | 82,108 inventoried files, **not** 82,108 changes |
| [Targeted Maven test log](https://github.com/rageoftheday/TestingPoliferate/blob/desktop-backup/Poliferate-Patches/0.3.4/Proliferate-Patches/Proliferate-Phase2-Final-Audit-r2/Proliferate-Phase2-Final-Audit-r2/reports/20261224-150243/MAVEN-TEST.log) | 35 tests passed in the recorded run; full regression not established |
| [Original handoff](../PHASE2-SMILES-INTEGRATION-HANDOFF.md) | Architecture, scope, risks and integration overview |

## Verified source files published in this branch

All **15 untracked files** in the Forge compact export have now been copied into the `forge-overlay/` directory, including seven smart-AI helper classes, three test classes, game/core helper classes, and one card-data text file. The three tests were explicitly read-back compared with their archive originals; the other 12 require checksum verification by the automated archive verifier. This overlay still does **not** include the 170 tracked modified files.\n\nThe following three test files have been copied from the archived working tree into [`forge-overlay/forge-gui-desktop/src/test/java/forge/ai/`](forge-overlay/forge-gui-desktop/src/test/java/forge/ai/). Each was re-fetched from the destination branch and compared byte-for-byte as UTF-8 text with the backup source; all three matched:

- `Phase2DThreatClassifierTest.java`
- `Phase2GEmergencyCounterTest.java`
- `Phase2ILethalCounterProbeTest.java`

This is a **partial, directly browsable source overlay**. The remaining Forge source is still available in the archived source ZIP and working tree; no complete 185-file overlay has been pushed here. No new Maven test run was performed after this copy.

## Addition/change inventory

The Forge manifest identifies **170 tracked changes** and **15 untracked source files** included in the compact export, relative to nested Forge HEAD `50b6a8fa93451e515a292cabe90690a4a1dbe299`. These are exporter classifications, not evidence of successful cherry-picking. The original audit reports **171 tracked changes** overall; the compact export includes 170. Investigate the discrepancy before claiming completeness.

The outer manifest lists **1,032 candidate files**. Because the outer Proliferate working tree has no known original Git baseline, these cannot all be called additions or modifications. Some are ordinary upstream source, vendored code, and project tooling. Do **not** import all 1,032 indiscriminately.

**Primary work areas:** AI combat/block survival; threat assessment; reactive counters and lethal-counter probe; illegal-target avoidance; counters/proliferate AI; multiplayer/Commander behavior. Tests explicitly present include `Phase2DThreatClassifierTest`, `Phase2GEmergencyCounterTest`, and `Phase2ILethalCounterProbeTest`.

## Integration workflow for Smiles

1. Create a new integration branch from the **target app's** baseline; do not merge the entire backup branch.
2. Preserve attribution and licensing for Proliferate and Forge. Pin and record the intended Forge revision.
3. Extract the Forge ZIP into a **temporary source-review directory** and compare each included path with the intended Forge baseline; inspect `EXCLUDED-REVIEW.csv` for missing authored changes.
4. Inspect the outer candidate ZIP and establish a trustworthy outer baseline before selecting changes. Exclude compiled output, dependency caches, backups, logs and experimental patches unless independently required.
5. Validate checksums before integration. Example Windows PowerShell command: `Get-FileHash -Algorithm SHA256 .\path\to\file`. Compare with the matching manifest row.
6. Build with **Java 17** and **Maven 3.9.x**. Run the seven recorded targeted test classes, then the full application suite and multiplayer gameplay regressions. The uploaded Maven log is evidence of a historical run, **not** a fresh CI pass.
7. Publish the resulting integration commit and a **verified** per-file additions/modifications/deletions report, including conflict resolutions, dependencies, checksums and test results.
8. For any Windows patch package, provide BAT commands for `DRY-RUN`, `APPLY`, and `ROLLBACK`, with backups and safety checks. Do **not** write into `D:\Proliferate` during source review.

**CI reconstruction:** [`phase2-reconstruct-forge.yml`](../../../.github/workflows/phase2-reconstruct-forge.yml) runs the 185-file reconstruction/checksum process on GitHub-hosted Ubuntu and uploads the resulting verified source overlay as an Actions artifact. This is distinct from the archive integrity workflow and does not claim to build the complete game. If GitHub Actions is disabled for this repository or no run is produced, execution remains unverified.

## Windows verification\n\nRun [`VERIFY-PHASE2.bat`](VERIFY-PHASE2.bat) from its own folder on a machine with Python 3.10+ and internet access. This only checks archived source ZIP integrity and writes `phase2-integrity-results.json`; it does not install anything.\n\n## Automated source integrity check

- [Read-only ZIP/manifest verifier](verify_archives.py) downloads the two archived source ZIPs, validates every listed member's SHA-256 and byte count, and writes a JSON report. It does **not** execute or install archive contents.
- [GitHub Actions workflow](../../.github/workflows/phase2-source-integrity.yml) is committed to run this verifier on changes to the handoff and on manual dispatch, subject to GitHub Actions availability and repository settings.
- **Verification execution status:** the workflow files have been pushed and fetched back, but no workflow run is currently reported by the repository Actions API. The archive checks therefore remain **unexecuted/unverified**, not passed.
- This check covers only source archive integrity; it is not a Maven build or gameplay regression run.

## Known gaps that prevent a fully certified Phase 2 release

- The Forge exporter reports **171 tracked changed**, but only **170 tracked changed** were included. One needs reconciliation.
- The outer source lacks a proven baseline; no exhaustive outer changed-file inventory can be certified.
- The 15,140 Forge and 1,048 outer excluded/review entries have not been exhaustively triaged.
- Full application regression, real-game multiplayer scenarios, and an integration build on Smiles' target have **not** been verified.
- Earlier gameplay regression failures (including `lethalDoubtCost` and Firesong fixture dependencies) require follow-up; 35 passing targeted tests do not resolve them.

**Do not label this package a fully validated Phase 2 implementation.** It is an indexed, checksum-backed handoff of the available exports and audit evidence, with explicit integration gates.
