# Phase 2I — Lethal counterspell valuation probe

A **test-only characterization package** for the existing `CounterAi.worth` decision signal. It tests whether an opposing Lightning Bolt aimed at the AI is scored as emergency priority at 2 life, and that a Bolt aimed at someone else is not. It does **not** prove the AI actually casts a counterspell; that is the next step.

Run from PowerShell: `./RUN.bat DRY-RUN`, `./RUN.bat APPLY`, `./RUN.bat TEST`. If needed: `./RUN.bat ROLLBACK`.

No production source or installed game changes. `APPLY` refuses to overwrite any existing file; `ROLLBACK` checks file hash before removing its own test. Compatible with Windows PowerShell 5.1. Test may fail due to a Forge API or fixture mismatch; please send the log and do not treat an unrun package as validated.

The existing `CounterAi.java` source shows lethal damage is assigned priority 10 in `worth`, but profile CMC/randomness gates may still prevent a counterspell being cast. This probe isolates the value signal before altering the decision path.
