# Proliferate 0.3.4 — test-fixture diagnostics

## Evidence
The provided full-regression.log reports nine failed tests, each with `java.lang.AssertionError: my-decks/firesong-v6b.txt exists` from `OptimizerTests.firesong` or `OptimizerTests.firesongDeck`.

## Run (DRY-RUN / read-only)
From Windows CMD or PowerShell:

```
.\CHECK-TEST-FIXTURE.bat "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
```

This only checks the expected locations and searches for the exact file in the 0.3.4 workspace. It does not write files or run tests.

## APPLY / rollback
No APPLY action is provided because the correct original fixture has not yet been verified. No changes are made; rollback is unnecessary. Do **not** create a placeholder deck just to silence the assertions.

## Next steps
If the file exists elsewhere, inspect the source test's expected format and move/copy it only after confirming provenance and making a backup. If absent, retrieve the fixture from the matching source revision or update tests to generate a deterministic, valid fixture. Re-run the nine affected tests and then the full suite.

## Changelog
- Phase: diagnostics only; no source or installed-game changes.
- Identified a shared missing fixture dependency across nine failures.
- Added read-only BAT checker.
- Kiki-Jiki zone-correction issue remains separate and unresolved.
