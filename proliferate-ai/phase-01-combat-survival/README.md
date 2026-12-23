# Phase 1 — survival-aware chump blocking (experimental)

Source-only candidate against Proliferate 0.3.4 source snapshot bf63ce768c43071185aea5b60a471f496470aea0; Forge pin 50b6a8fa93451e515a292cabe90690a4a1dbe299. Original Proliferate by Smiles; preserve Forge and bridge GPL notices as present in the original files. No installer, game binaries or card assets are included.

## Change

- Stop emergency multi-block sacrifices once the existing Forge danger prediction reports that the assigned blocks remove danger. Recheck after a legal-size group is assigned, not after every candidate.
- Prefer lower existing creature-evaluation cost over power alone when choosing a chump group. This is an initial heuristic, not yet the contextual permanent-value system.
- Check the destination attacker's minimum/maximum blocker count when redirecting a single blocker away from a trampler.
- Register aiSurvivalChumps: paired preserve-or-chump cases for Lotus Cobra and Solemn Simulacrum, plus one-vs-two menace groups with Morkrut Behemoths and Llanowar Elves. Check survival and retained permanents, not just winner.

Existing Forge danger estimation, legal-block checks, and normal profitable-block logic remain in place. This is not a general optimal combat solver. The redirect check has no dedicated new fixture yet.

## Windows usage (PowerShell 5.1)

Download this directory together from the development branch. Use the original audited source ZIP previously supplied as Proliferate-main(6).zip (SHA256 4fffb63b8426603af8712c82f6829dd0135b28af2fc367bc3d5ad7688b98b22d); identical copies may be renamed. Requires Git, JDK 17+, Internet for upstream setup/Maven, and substantial disk space.

    .\TEST-COMBAT-SURVIVAL.bat DRY-RUN "D:\Poliferate-Patches\0.3.4\Proliferate-main(6).zip"
    .\TEST-COMBAT-SURVIVAL.bat APPLY "D:\Poliferate-Patches\0.3.4\Proliferate-main(6).zip"

Use the actual path to the ZIP if different. DRY-RUN verifies archive SHA and patch presence only. APPLY creates a new isolated run under D:\Poliferate-Patches\0.3.4, extracts that exact ZIP, applies test-only hunk first, runs upstream setup and targeted tests, applies engine hunk, rebuilds and repeats tests. A baseline regression failure is recorded, not treated as a candidate pass. The run logs stay available; no preexisting checkout or installed Proliferate is modified. No backup/rollback of installed files is required; discard the isolated run if unwanted. Setup may download Forge and Maven from upstream.

## Evidence

- [x] Inspected existing AiBlockController and ComputerUtilCombat, existing AiChoiceTests style.
- [x] Confirmed selected fixture cards in packaged card catalog / existing source.
- [x] git apply --check against original source and split patch application + reverse check on temporary copies succeeded.
- [ ] Compile Java against pinned Forge and run baseline/candidate targeted tests on Windows (no javac/Maven in the current execution host).
- [ ] Verify actual behavioral improvement for aiSurvivalChumps, with baseline comparison; tune fixture if existing behavior or test harness differs.
- [ ] Run full upstream test suite and multiplayer/large-board benchmark. Add targeted regression for trample redirect and more contextual valuation cases before release.

Share baseline-tests.log, candidate-tests.log, and Forge logs if anything fails. Do not install this candidate into the real game.
