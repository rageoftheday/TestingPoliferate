# Proliferate 0.3.3 — cumulative source checkpoint 1.2.4-preview-r2

**Independent source-only testing candidate. No game binary or complete engine build.** Supersedes the 1.2.3-preview source bundle. It can start from the same clean 0.3.3 source ZIP (extracted), or from the exact 1.2.3 checkpoint. It does not replace the real game or change the app/card updater settings.

## Revision 2 delivery fix

The first 1.2.4 package failed on Windows at the final AiAttackController.java output checksum. The exact cause has not been measured; Git line-ending conversion is a likely cause. Stage 4 now uses byte-for-byte replacement payloads, validated against the same before/after SHA-256 hashes, not Git-generated outputs. Java implementation is unchanged from 1.2.4. The build runner verifies all 11 stage 4 overlays before launching Maven and checks the active Forge files after the launcher returns (including on Maven failure). The reference unified diff remains included for review.

Run APPLY-AND-BUILD.bat to apply and build in one step. If apply fails, the build does not start.

## Included stages

| Stage | Source changes |
|---|---|
| 1 | Existing 14-file engine/bridge patch and Forge pin upgrade to f8a2b4f710559fc52e64bd5a300bb4e3e8768930 |
| 2 | Original Card.java damage prevention signature repair |
| 3 | Original Player.java commander/snapshot and GameAction.java lookahead repairs |
| 4 | Eleven source files reconcile the missing interfaces from the forge-ai build |

Stage 4 targets the errors reported in the December 22 build log. It restores:
- Game.markPlayerAsLeft and Combat.refreshAttackConstraints (copied games and combat).
- Failed cast detection and simultaneous Valakut trigger counting in AiController.
- Mana color choice and shortfall, life-payment eligibility, external mana tap damage and payment estimates.
- Sacrifice punishment, untap evaluation, chosen basic land type detection.
- Creature-entry response detection, self-unblockable effect and opponent blocker prediction.
- Wasted burn and land requirements.
- Defender prediction; potential combat creature forecasting through the existing 0.3.3 forecast, with cost-memory save/restore.
- Planned-attacker damage and poison overloads; target-aware Card damage prevention while keeping the old one-argument API.

## Windows

Default source: **D:\Poliferate-Patches\0.3.3\Source\Proliferate-main**.

1. Extract this bundle to a separate folder under D:\Poliferate-Patches\0.3.3.
2. Close any active source build. Double-click CHECK-PATCH.bat. This stages all 27 cumulative paths; no live source files change.
3. If CHECK succeeds, double-click APPLY-PATCH.bat. It changes only necessary files and backs up each original to D:\Poliferate-Patches\0.3.3\Backups\1.2.4-preview-r2.
4. Run BUILD-ENGINE.bat from this package. Supply the generated phase2-BUILD log if errors remain. It builds source only with Java and Git, not the installed game.
5. ROLLBACK-PATCH.bat restores the files changed by this bundle to their exact pre-apply state if they have not subsequently been modified. The Forge checkout and generated build outputs need separate synchronization. No existing 1.2.3 backup is overwritten.

For a different extracted source folder, pass it as the BAT's first argument. From PowerShell use .\CHECK-PATCH.bat or .\APPLY-PATCH.bat. Do not apply to D:\Proliferate.

## Validation performed

- Java 17 source-level syntax parse: all 11 new/modified Java files passed.
- Original 0.3.3 source archive: 14-file stage 1 patch applied to a staging directory; compile fixes matched original checks; stage 4 applied with exact SHA-256 before/after checks.
- All 11 stage 4 files reversed to the exact input hashes; already-applied source checks confirmed.
- ZIP CRC test and checksum.
- Exact replacement payload checks verified locally. The revised Windows BATs still need an actual test. No Maven compile, game runtime test, or card updater test was performed in this session.

## Remaining work

- Confirm Forge/bridge build on the Windows workspace; additional missing references may appear.
- The full upstream attack resource reservation algorithms and mana payment planner are not merged here. The earlier 0.3.3 chained-filter/human Auto logic is deliberately retained. The compatibility forecast uses its existing combat creature estimator instead of the new reservation-aware implementation.
- The four legacy conflict hunks and chained-filter regression remain a separate reconciliation task.
- Validate all 106 unsupported card updates and test AI/gameplay and app/card updates before deployment.

This is a candidate to clear the *reported* compilation errors; it is not a claim that Forge compiles or that the new AI behavior is validated.

## Credits

Proliferate by cmiles7888, Forge by Card-Forge/forge. Original source copyright and GPL headers retained; Forge GPL-3.0 license included. Source patches only.
