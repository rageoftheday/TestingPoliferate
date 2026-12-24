# Phase 2E — Final Judgment diagnostic (no production source changes)

Windows regression log shows 17/19 passing; both Final Judgment tests fail. This package adds diagnostic output for Final Judgment's actual Forge SpellAbility chain and effect parameters. It does not presume whether the root issue is a source bug or an incorrect fixture.

From extracted folder in PowerShell:

```powershell
.\INSTALL.bat DRY-RUN
.\INSTALL.bat APPLY
.\INSTALL.bat TEST
```

**Expected:** The same two tests may fail; that's intentional. Send the `PHASE2E_DIAG` lines and Maven summary. Do not treat this as a green test package.

`ROLLBACK` restores the prior test file, from THIS package folder. `D:\Proliferate` installed game is untouched. The existing `ComputerUtil.java` source patch is untouched.

The Lightning Bolt warning remains an independent fixture issue.
