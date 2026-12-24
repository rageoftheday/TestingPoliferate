# Proliferate 0.3.4 — Phase 2E Exile & Target Legality Regression

Experimental TEST-ONLY package. It does NOT modify production Java or D:\Proliferate.

## Adds three cases (expected focused suite: 19 tests)
- Path to Exile vs indestructible Darksteel Myr (targeted exile)
- Final Judgment vs indestructible Darksteel Myr (non-targeting exile)
- Final Judgment vs Grizzly Bears (non-targeting exile)

Also adds an explicit `target.canBeTargetedBy(ability)` assertion in the targeted spell fixture. This may expose a real fixture bug. A failure is diagnostic, not evidence of a game regression until the fixture is reviewed.

## Usage (PowerShell 5.1)
```powershell
.\INSTALL.bat DRY-RUN
.\INSTALL.bat APPLY
.\INSTALL.bat TEST
# Only if needed:
.\INSTALL.bat ROLLBACK
```

Backups are stored in `backup/` in the extracted package folder. Run ROLLBACK from that SAME folder. Existing source patch from prior phase remains untouched.

## Caveats
- Not compiled or executed in this package environment; run on the user's Forge checkout.
- The separate `Lightning Bolt ... failed to target` warning may originate from `AiIllegalTargetCastTest` rather than the threat classifier; this patch adds a legality assertion but does not claim to fix that warning.
- Do not upload this package's Java file as validated production code. Report Maven results before merging.
