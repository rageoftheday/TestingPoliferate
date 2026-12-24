# Phase 2A / 2B — local combat regression artifacts

These are **source-only test patches** archived after user-reported Windows PowerShell 5.1 test runs on 2026-12-24. No playable binaries are installed or changed.

- **Phase 2A:** `BasicBlockTests-Phase2A.patch` — Colossal Dreadmaw (6/6 trample), defending AI at 3 life, 2/2 and 6/4 blockers. The AI must use the 6/4. User-reported `BasicBlockTests`: **5 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- **Phase 2B:** `BasicBlockTests-Phase2B.patch` — 6/6 trample plus 3/3 attack into 5 life, with 6/4 and 2/2 blockers. The AI must allocate both. User-reported `BasicBlockTests`: **6 tests, 0 failures, 0 errors, 0 skipped; BUILD SUCCESS**.
- Apply **2A before 2B**. These are sequential diffs against the user's Proliferate 0.3.4 development source. The underlying `AiBlockController.java` change is also archived as `AiBlockController-Trample-EXPERIMENTAL.patch`. It remains **experimental**: its trample shield-damage heuristic is not validated for deathtouch+trample or every combat configuration. The tests alone do not install this fix.
- Original tested BAT installers and ZIP packages were generated in chat, but are not included in this repository folder. Do **not** interpret these patch files as independently CI-verified or production-ready. Run `git apply --check`, back up the target file, and build/test before applying in another checkout.
- Phase 2C deathtouch+trample damage assignment popup and strategic AI choices are **planned only**, not implemented. See the root `PATCHES-AND-FIXES.md`.

Windows test command (from `engine\forge`):

```powershell
mvn -pl forge-gui-desktop -am test '-Dtest=BasicBlockTests' '-Dsurefire.failIfNoSpecifiedTests=false'
```

Do not modify `D:\Proliferate` (installed game) when applying these source test patches.
