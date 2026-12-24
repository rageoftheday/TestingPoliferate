# Phase 2: Gameplay regression test (experimental)

Adds a TestNG test `lethalTramplePrefersEnoughToughnessToSurvive` to Forge `BasicBlockTests.java`.

**Scenario:** defender at 3 life; Colossal Dreadmaw (6/6 trample) attacks; defender has Grizzly Bears (2/2) and Craw Wurm (6/4). The AI must assign Craw Wurm, rather than only Bears. This is a gameplay decision test, not source inspection.

**Caution:** This test has not been compiled or executed in the user's Windows source tree. The test may expose an AI bug or need adjustment for the test harness. A successful installation does not mean the gameplay assertion passes.

Use `INSTALL-PHASE2-TEST.bat DRY-RUN "<Proliferate-main path>"`, then `APPLY` to add the test; `ROLLBACK` restores the backed-up file. This changes only the development source, never `D:\Proliferate`.

To run the focused Forge test, from the source root with Java 17 and Maven installed, try:

```
cd engine\forge
mvn -pl forge-gui-desktop -am test -Dtest=BasicBlockTests -Dsurefire.failIfNoSpecifiedTests=false
```

If the upstream test setup requires a different invocation, preserve the output and report it rather than interpreting a build failure as a gameplay failure.
