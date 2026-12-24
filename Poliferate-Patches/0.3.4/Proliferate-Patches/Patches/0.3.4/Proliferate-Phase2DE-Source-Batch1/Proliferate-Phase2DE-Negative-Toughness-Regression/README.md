# Phase 2D+2E — Negative-toughness boundary regression

Adds **two focused tests** to the existing 14-test suite (expected **16 tests** with AiIllegalTargetCastTest). No production AI files are modified.

1. `Dismember` must threaten indestructible `Darksteel Myr` (toughness reduction to zero is lethal).
2. `Dismember` must threaten `Serra Angel` (4 toughness vs -5).

These distinguish negative-toughness state-based actions from destruction, which indestructible prevents. Existing Wrath of God tests cover the latter.

Run in PowerShell from the extracted folder:

```powershell
.\INSTALL.bat DRY-RUN
.\INSTALL.bat APPLY
.\INSTALL.bat TEST
```

If any failure: `.\INSTALL.bat ROLLBACK` from **this same folder**. Backups are local to each package; do not rollback a different package.

**Status:** untested against user's Windows Forge checkout. Existing warning `Lightning Bolt ... Couldn't add to stack` is still an unresolved test-fixture concern; no claim of gameplay validation. Does not touch `D:\Proliferate` or personal deck fixtures such as `firesong-v6b.txt`.
