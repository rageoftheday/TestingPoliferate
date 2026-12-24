# Proliferate Phase 2D/2E — source batch 1 (experimental)

## Actual source change

`ComputerUtil.predictThreatenedObjects` previously gated the negative-toughness branch on `topStack.isCurse()`. This source patch recognizes negative `NumDef` for Pump/PumpAll directly, including effects whose curse flag is absent. A guard prevents trying to calculate missing NumDef. This is a **narrow source behavior change**, not a complete board-wipe AI rewrite.

## Run (Windows PowerShell 5.1)

Extract ZIP to a NEW folder. From that folder:

```powershell
.\INSTALL.bat DRY-RUN
.\INSTALL.bat APPLY
.\INSTALL.bat TEST
```

If tests fail, use `.\INSTALL.bat ROLLBACK` **from this exact folder**. The installer refuses unexpected source versions or duplicate application. Backups live in the extracted package's `backup` directory. It never touches `D:\Proliferate`.

## Testing caveats

- Includes the 14 previously passing targeted/board-wipe test cases, plus AiIllegalTargetCastTest via Maven command.
- The package has not been compiled on the user's Windows checkout; results must be reviewed before GitHub promotion.
- The existing Lightning Bolt stack-targeting console warning may persist.
- More regression cases for Toxic Deluge, -X/-X and indestructible must be added before this is considered complete.
- This patch does not modify counterspell, blink, or multiplayer strategy.
