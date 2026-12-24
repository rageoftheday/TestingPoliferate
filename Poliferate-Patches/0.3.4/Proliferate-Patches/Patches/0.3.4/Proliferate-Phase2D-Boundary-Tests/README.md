# Phase 2D boundary tests — experimental

Test-only patch for Proliferate 0.3.4, based on the Windows-verified four-case Phase 2D test class. Adds three more cases (total **7** classifier tests plus **5** illegal-target tests = **12 expected**):

- Lightning Bolt vs Serra Angel (4/4) should not be classified lethal.
- Dismember vs Colossal Dreadmaw (6/6) should not be classified lethal.
- Opponent casting Giant Growth on AI-owned Grizzly Bears should not be classified lethal.

**Unverified:** New tests have not yet run against the user's Windows source. A failure may expose a real bug or test-fixture issue. Does not change AI production code or `D:\Proliferate`.

Run from PowerShell in extracted directory:

```powershell
.\INSTALL-TEST.bat DRY-RUN
.\INSTALL-TEST.bat APPLY
.\INSTALL-TEST.bat TEST
```

Rollback: `.\INSTALL-TEST.bat ROLLBACK` restores the previous Java test source from the `backup` folder. **Important:** If you previously applied another test package, its separate backup remains in its own folder; this package only restores the state at its own APPLY time. Don't delete the backup folder before rollback.

The installer targets the known 0.3.4 workspace, verifies the Forge root, and runs Maven from `engine\forge`. It does not install binaries into the game. The next stage is response-choice tests (counterspell / blink / protection) after validating this boundary suite.
