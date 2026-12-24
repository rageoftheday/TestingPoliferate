# Phase 2B: Multi-attacker survival regression (experimental)

**Requires:** Phase 2 trample AI patch and Phase 2 single-attacker gameplay test already installed in the development source.

## Scenario
Defender at 5 life. Attackers: Colossal Dreadmaw (6/6 trample) and Centaur Courser (3/3). Blockers: Craw Wurm (6/4) and Grizzly Bears (2/2). Correct assignment is Craw Wurm to Dreadmaw (2 trample damage) and Bears to Courser (zero player damage). The defender survives at 3 life. The test asserts both assignments by calling the real AI blocker decision routine.

## Windows PowerShell 5.1
From the extracted ZIP folder, run:

```powershell
$root = 'D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main'
.\INSTALL-PHASE2B.bat DRY-RUN $root
.\INSTALL-PHASE2B.bat APPLY $root
.\INSTALL-PHASE2B.bat TEST $root
```

If necessary: `.\INSTALL-PHASE2B.bat ROLLBACK $root`. This restores the pre-Phase2B test file and keeps the earlier Phase 2 test intact. Do not run the original Phase 2 rollback first.

**Interpretation:** Six tests should run if both Phase 2 tests are present. A failing assertion can indicate an AI bug or an incorrect test harness; inspect the log. This test does not simulate combat damage or all legal combat interactions. No production installation is touched. No GitHub push until test results are reviewed.
