# Proliferate AI Phase 2H — defensive-response baseline

Run `RUN.bat DRY-RUN`, then `RUN.bat TEST` from PowerShell or Command Prompt.

**Read-only:** no APPLY or ROLLBACK needed. Does not touch `D:\Proliferate` or Java sources.

Runs the known threat and illegal-target test classes **plus any existing `*Counter*Test.java` classes** in the desktop test source tree, each isolated. Collects Maven exit codes, summary, and warning evidence. It does **not** yet prove that the AI chooses the best counterspell, blink, protection, or survival play; those require behavioral fixtures and assertions. Do not label this as a completed defensive AI patch.

Send the generated `logs\<timestamp>\SUMMARY.txt`, and failed logs if any. The next source change should be based on actual behavior and compile-tested in the Windows checkout.

## Existing source audit

In the inspected `CounterAi.java` snapshot, `checkApiLogic` checks legal stack targeting, `UnlessCost`, configurable minimum CMC and randomness, and a `SmartAi.COUNTER` worth/needed comparison. An ability without discard/sacrifice/exile costs overrides `dontCounter` and counters anyway; that may be desirable for free repeatable counter abilities, but needs scenario testing before modification. This package intentionally makes no speculative change.
