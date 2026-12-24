# Proliferate 0.3.4 / Spellweaver — Patches, Fixes & AI Roadmap

_Last updated: 2026-12-24. Working development tracker; status is based on reported Windows test output, not independent CI verification._

> **Project rules:** Proliferate remains credited to its upstream authors. Spellweaver is the proposed future app name. Keep the installed game at `D:\Proliferate` separate from development work. Only push gameplay/source changes after a successful build and relevant regression tests.

## Current test status

| Item | Status | Evidence / next action |
| --- | --- | --- |
| Forge/bridge setup | Previously completed | Forge revision `50b6a8fa93451e515a292cabe90690a4a1dbe299`; 34,469 cards and 864 tokens packed in prior run. |
| Kiki-Jiki zone-correction logging | Verified logging reduction | Unconditional log guard corrected; observed 574 → 0 original Kiki-Jiki messages after rebuild. **Does not prove gameplay fix.** |
| Missing `my-decks/firesong-v6b.txt` | **Local test-runner fix applied and verified** | Nine optional-private-fixture tests now report **SKIP**, rather than FAIL. Tests/assertions remain available when fixture is restored. |
| `lethalDoubtCost` | **OPEN** | One remaining reported failure; investigate flaky/strict timing threshold, not just increase limit without evidence. |
| Full regression after Firesong patch | **1 FAIL, 9 SKIP** | User's Windows console log ends: `FAILED TESTS: lethalDoubtCost`; `SKIPPED TESTS: 9 (missing optional private deck fixture)`; `1 LIVE TEST(S) FAILED`. Full PASS count was not shown in the provided excerpt. |
| Survival-first combat AI | **OPEN / design and tests** | See [issue #9](../../issues/9). No claim that production AI has been fixed. |

### Firesong missing-fixture patch

- Package name: `Proliferate-034-Missing-Firesong-Fixture-SKIP-PATCH.zip` (generated in chat; **not yet committed as a repository binary**).
- Installer: `INSTALL-FIRESONG-TEST-SKIP.bat`.
- User-confirmed installer output: `DRY-RUN OK`, then `APPLY OK`.
- Source backup: `firesong-test-skip-backup/LiveTests.java` within the source root.
- Verified outcome: nine tests skipped, one separate `lethalDoubtCost` failure.
- **Scope:** test harness only; does not change production gameplay, install game binaries, or restore the missing private deck.
- **Follow-up:** commit reviewed test-runner source change and portable patch package only after inspecting the exact locally applied source and validating repository alignment. Do not mark these nine tests as passing.

## Work queue

- [x] Identify the nine missing Firesong private-fixture test failures.
- [x] Apply local, backup-safe skip handling; verify nine SKIPs in user regression output.
- [ ] Investigate and fix `lethalDoubtCost` performance/timing test; establish reproducible timings and avoid masking actual regressions.
- [ ] Review the exact applied Firesong `LiveTests.java` diff, then commit verified patch/source to this development branch.
- [ ] Implement survival-first legal combat blocks, with focused failing-before/passing-after tests ([#9](../../issues/9)).
- [ ] Evaluate first/double strike, trample, menace, deathtouch, lifelink, protection, indestructible, multiple attackers and multiplayer targeting.
- [ ] Score Solemn Simulacrum death-draw, recursion, blink/ETB and future value **after** checking survival.
- [ ] Improve context-aware tutors, land recovery, Land Tax and combo feasibility ([#6](../../issues/6)).
- [ ] Improve counterspell timing, threat assessment and mana hold-up.
- [ ] Improve blink targets and triggers: Sword of Hearth and Home, Niko/Shards, Conjurer's Closet, Deadeye Navigator, Roon and Felidar Guardian.
- [ ] Audit Cyclonic Rift overload, Smothering Tithe, Training Grounds, Karmic Guide, Esika // The Prismatic Bridge, and attack-tax effects.
- [ ] Design opt-in human-game observation, deck-specific learning and deterministic record/replay.
- [ ] Validate against multiple MTG formats, especially multiplayer Commander.

## Patch release checklist

- [ ] Source changes reviewed against the exact Proliferate 0.3.4 baseline.
- [ ] Focused regression tests added and run.
- [ ] Forge/bridge build successful.
- [ ] Full regression run, with PASS / FAIL / SKIP counts and known exceptions documented.
- [ ] Windows BAT supports `DRY-RUN`, `APPLY`, `ROLLBACK`, and backups.
- [ ] ZIP includes README, per-phase changelog and prerequisites.
- [ ] Source-only package clearly says it **does not install playable game binaries**.
- [ ] Keep `D:\Proliferate` untouched without explicit approval.
- [ ] Push **only verified working patches** to GitHub.

## Useful links

- [AI Phase 2 — survival-first blocking, issue #9](../../issues/9)
- [AI tutor and mana-recovery roadmap, issue #6](../../issues/6)
- [AI Phase 01 test progress, issue #4](../../issues/4)

## Developer commands (Windows PowerShell 5.1)

From the existing development source folder:

```powershell
cd "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"
java bridge\Launcher.java test
```

Keep this document updated as patches are verified. **Planned** and **locally tested** are not the same as **committed**, **released**, or **production-ready**.
