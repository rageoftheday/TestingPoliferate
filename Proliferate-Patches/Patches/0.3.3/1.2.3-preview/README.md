# Proliferate 0.3.3 — cumulative source checkpoint 1.2.3-preview

**Experimental source-only checkpoint, not an engine or game installer.** This is an independent testing package, not an official Proliferate version. The numbering refers to this combined patch series; it does not imply the engine has fully compiled.

## Included changes

| Stage | Contents | Evidence |
|---|---|---|
| 1 | Original 14-file partial engine/bridge patch; Forge pin advanced from `50b6a8fa93451e515a292cabe90690a4a1dbe299` to `f8a2b4f710559fc52e64bd5a300bb4e3e8768930` | Applied successfully on the testing source |
| 2 | Card.java damage-prevention signature fix | Applied to source overlay |
| 3 | Player.java commander/snapshot helpers and GameAction.java static-ability helper | Applied; subsequent build reached forge-ai compilation |
| Tools | Build diagnostics v2, native stderr handling for PowerShell 5.1; combined check/apply/rollback with staging and backups | Original build runner used on Windows; new wrapper not yet Windows-tested |

The original patch and three Java payloads are preserved byte-for-byte. This does **not** include the four conflicting legacy migration hunks, AI collector dumps, compiled jars, source checkout, or game installer.

## Windows use

1. Install JDK 17 and Git for Windows. Extract a clean Proliferate 0.3.3 source archive to `D:\Poliferate-Patches\0.3.3\Source\Proliferate-main` (or supply the path to an extracted source folder as the BAT's first argument). A Git checkout of the Proliferate source itself is not required.
2. Extract this package into a separate folder under `D:\Poliferate-Patches\0.3.3\`.
3. Run `CHECK-PATCH.bat`. This stages and checks all inputs without changing the source. It recognizes the exact already-applied checkpoint when possible; unexpected changes are refused.
4. Run `APPLY-PATCH.bat` only if the check passes. All changed files are backed up under `D:\Poliferate-Patches\0.3.3\Backups\1.2.3-preview\` before applying.
5. Run `CHECK-ENGINE.bat` or, for development diagnostics only, `BUILD-ENGINE.bat` (expected to fail at forge-ai until the remaining compatibility work is done). Logs go to the workspace Logs folder. A partial existing Forge checkout must be repaired separately; the runner will not delete or reset it.
6. `ROLLBACK-PATCH.bat` restores only source files changed by this combined package, from the matching backup, if they are unchanged since apply. It cannot undo an older independently applied patch or revert the Forge checkout/build outputs. `TEST-ENGINE.bat` is for use once a full build works.

In PowerShell, launch BAT files with a leading `.\`, for example `.\CHECK-PATCH.bat`. The package does not install to `D:\Proliferate` or alter updater settings.

## Known blockers

- Forge AI compilation errors still remain; the full engine and bridge build have not passed.
- Legacy conflicts in ChainPay, AiController, ComputerUtilMana and Player must be reconciled. The Player compile helper fix is not a complete legacy merge.
- Known chained-filter AI mana regression.
- The 106 rejected card updates are not yet proven compatible.
- The combined BAT wrapper has not been run on Windows in this packaging session. Source archive/tag correspondence and runtime behavior still require verification.

## Credits and licensing

Built on Proliferate by cmiles7888 and the open-source Forge project (Card-Forge/forge). Original Java copyright and license headers are retained. Forge's GPL-3.0-or-later license is included in COPYING-Forge.txt. The package distributes source modifications only, not game binaries or artwork. Respect the upstream licenses.
