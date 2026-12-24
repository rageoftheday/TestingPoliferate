# Phase 2D — threat classifier precedence correction (experimental)

Source: `desktop-backup`, Proliferate 0.3.4, `engine/patches/forge-ai/src/main/java/forge/ai/ComputerUtil.java`. This is a **candidate**, not a released fix.

## Finding
In `predictThreatenedObjects`, the existing condition `Pump || PumpAll && isCurse` treats every `Pump` as a curse because Java evaluates `&&` before `||`. This patch requires `isCurse` for both APIs. It does not implement full threat-aware counterspell/blink behavior.

## Expected truth table
| API | isCurse | Before | After |
|---|---|---|---|
| Pump | false | true | false |
| Pump | true | true | true |
| PumpAll | false | false | false |
| PumpAll | true | true | true |

## Verification and deployment gate
1. Work only in a disposable development checkout, never `D:\Proliferate`.
2. From the source root, run `git apply --check <path-to-patch>` (patch paths are relative to the source root). Check if the overlay already contains the fix; do not apply twice.
3. Create a verified backup before `git apply`; retain rollback via `git apply -R` only when the exact candidate is applied.
4. Run focused Forge AI regression tests, including a friendly positive pump and a negative-toughness curse, then the full suite. A truth table alone is not a gameplay test.
5. Verify the `engine/patches` overlay is the active source for your build. Do not promote to production before compiling and observing behavioral tests.

**Status:** Source expression independently inspected in the GitHub backup. The candidate's Boolean behavior was checked, but Java compilation and game tests have **not** been run. No installed-game files changed.
