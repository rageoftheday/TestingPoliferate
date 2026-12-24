# Proliferate 0.3.4 — Phase 2D expanded threat-classifier tests

Experimental **test-source-only** patch. Does not change production Java classes or the installed game at `D:\Proliferate`.

## Changes
- Replaces the prior one-test `Phase2DThreatClassifierTest.java` with four TestNG scenarios:
  - Own Giant Growth is not a lethal threat.
  - Opponent Giant Growth on opponent's own creature is not a lethal threat.
  - Opponent Lightning Bolt on AI's Grizzly Bears is recognized as lethal.
  - Opponent Dismember on AI's Grizzly Bears is recognized as lethal.
- Runs the expanded tests plus existing `AiIllegalTargetCastTest` (expected nine total if all discovered).
- Does not assert the AI's *choice* of a defensive response; that is a separate integration-test milestone.

## Run from extracted ZIP directory (PowerShell)
```
.\INSTALL-TEST.bat DRY-RUN
.\INSTALL-TEST.bat APPLY
.\INSTALL-TEST.bat TEST
```
On failure, preserve the Maven output and run `.\INSTALL-TEST.bat ROLLBACK` to restore the prior test source. The BAT backs up any existing target before overwriting it. Do not run APPLY twice without ROLLBACK.

## Validation status
Authored against user-provided source snippets and previously passing TestNG baseline; **not yet compiled or executed** in the user's Windows Forge tree. If an assertion fails, it is diagnostic evidence rather than proof the installation failed. The target path is intentionally pinned to the user's 0.3.4 development source workspace.
