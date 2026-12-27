# Phase 3 — Smiles integration handoff

**Target:** Proliferate AI 0.3.4. **Latest fully paired Forge checkpoint:** `13a54a2af12e3c25229dd71dbb338b734f12e371`; latest combined Forge checkpoint: `197235413cd8abef9dc953d8210515bfccf6e98b` (development branch). Phase 3 default enabled; 15/21 acceptance gates verified. Smiles target-app build remains open.

**INTERNAL CHECKPOINT — RELEASE HOLD.** User requires 100% (21/21) acceptance before final handoff. The archival references below are for internal verification and rollback only; no final release or delivery is authorized yet.

## Current internal integration checkpoint — December 26

Latest complete same-revision Forge regression + paired gameplay source: `13a54a2af12e3c25229dd71dbb338b734f12e371` (211 files). The later integrated network revision `197235413cd8abef9dc953d8210515bfccf6e98b` (213 files) has passed combined Forge regression, but its own paired run and current-source full network stress verification must finish before that becomes the fully paired checkpoint. Neither is a final release.

| Item | Verified reference |
|---|---|
| 211-file source | [17948299968](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52041646612/artifacts/17948299968) · ZIP SHA-256 `5108d27dd9580306960f12a6aab026d80679f25ed3db57ce7ac85c4f88e2ccaa` · manifest SHA-256 `1fbb2ad154e78a6ee84e398f80c74787cf23beb5e4983d2cacbdcd680befba5c` |
| Inventory | 211 paths (185 modified, 26 added, zero deleted); all 185 inherited paths verified. Modules: AI 53, game 57, core 5, GUI 81, desktop 15. |
| 211 combined raw regression | [17948637447](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52041646612/artifacts/17948637447) · SHA-256 `7e108080743f014ccdb7c164c82ad37dbf9b0a584e8c6c5de2e3fef414a7fc68`; desktop 2,705 entries, 6 opted-out network skips; game 23, GUI 28; zero failures/errors. |
| 211 paired raw | [17949317163](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52041646564/artifacts/17949317163) · SHA-256 `c48bed906f72f5ccff637fc40c2d8040b557db1657e15b76b99b1b10ac968395`; 48 natural games, 144 distinct seat rows, 10,833 events, 4,170 MC decisions. Commander P3 15/48 wins vs P2 9/48; constructed P3 11/24 vs P2 13/24. Mixed results, not general superiority; reused seeds across revisions are not independent samples. |
| 213 integrated source | [17949855890](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488687/artifacts/17949855890) · ZIP SHA-256 `99237f836efcfa5fc26b3c72bc53d7e8c34fdb606092443418326de65c0e6aa5` · manifest SHA-256 `5b7d5de3cd75b358afd359a1471d986250af5515db07b6946f30f3bb72bcdddb`; 187 modified, 26 added, zero deleted, 185 inherited. |
| 213 combined raw regression | [17949179367](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488687/artifacts/17949179367) · SHA-256 `087e3fc46cfdbc7af9351c4517e57988dc2881022062ca39cc0c58cb343bc1ad`; desktop 2,706 entries / 6 opted-out network skips, game 23, GUI 28; zero failures/errors. All 3 Untap and all 4 reconnect cases, original Vintage smoke, Bauble and God-Eternals fixtures pass. Compile [52043488599](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488599) and horizon [52043488627](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488627) green; paired [52043488592](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488592) pending at this update. |
| Separate bridge | [bridge/README.md](bridge/README.md), candidate blob `ae5667437915404a2cb7da26a0cbcb38ea86e60a`, not included in Forge-only ZIP. [Integrated bridge workflow 52043488597](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488597) tested 211 payload, 12/12 original test executions, zero skips; raw [17948549356](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52043488597/artifacts/17948549356), SHA-256 `e45b03ff39fe02d23963b88654467f4e2f6868f03d44d9b998baf5074c9a34ec`, lethal cost timings 2.640/2.609/1.998 ms (original 3 ms ceiling). Exact 213-file retest passed 12/12; see evidence immediately below. |

[213-file bridge repeat 52044584371](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52044584371) passed 12/12 original test executions, zero skips; [raw artifact 17950520604](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52044584371/artifacts/17950520604) independently verified SHA-256 `abeb82b5e4eee5c5db673019605c89fdcd0d414295fbaf986ad481d5e67b5572`. Source-info confirms exact integrated `197235413cd8abef9dc953d8210515bfccf6e98b` / 213 files, unchanged bridge blob `ae5667437915404a2cb7da26a0cbcb38ea86e60a`; 3 ms original cost threshold passed 1.950, 2.915 and 2.107 ms, respectively. Near-limit second sample means no universal timing guarantee.

Both manifests, hashes and raw reports independently checked; the two added 213 payload paths are the exact validated network runtime/reconnect test blobs. See [failure ledger](PHASE3-FAILED-RUN-AUDIT.md) for the 123 historical failed workflow investigations. 

**Safe reproduction:** extract one complete matching Forge source ZIP to a separate location. Use clean Forge pin `50b6a8fa93451e515a292cabe90690a4a1dbe299`, Git LF checkout, Java 17, Maven and Python 3. Run `VERIFY-SOURCE.bat`, then `DRY-RUN-SOURCE.bat <clean checkout> <new external backup directory>`, then `APPLY-SOURCE.bat` with the same arguments; `ROLLBACK-SOURCE.bat` refuses unexpected changes. Do not apply to installed games or mix checkpoint files. Use matching CI build recipe. Bridge is a separate source replacement with its own archived preimage and backup instructions. No current Windows validation or Smiles target-app build claimed. All 21 acceptance gates must pass before delivery.

## Historical 210-file checkpoint (superseded; retain for rollback only)

Historical checkpoint only. At the time, the newer `dbdad761` fetch-tempo policy was excluded until its gameplay certification completed.

| Item | Verified reference |
|---|---|
| Tested source revision | [478a2c8](https://github.com/rageoftheday/TestingPoliferate/commit/478a2c8c33967b1da8bbbc5e4da0799e3f264193) |
| Source archive | [17941345983](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52022253482/artifacts/17941345983) |
| Source ZIP SHA-256 | `b6623faa9702f8e25718df49d7fe91f04bc9aea6668a9cc26b83f32e5f5dceef` |
| Payload manifest SHA-256 | `240d7f5441ee54661edcee3aa26232b60163d7038dba1b00d2a4ae4018708e6c` |
| Inventory | 210 files (184 modified, 26 added, zero deleted), 185 archived Phase 2 paths checked |
| Raw regression reports | [17939984687](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52022253482/artifacts/17939984687) · SHA-256 `c63adef4c03d9623e36a330c011d2fc47b7ab97cea0fb41609892935435b9560` |
| Runtime compile / parity | [52022529484](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52022529484), 27 commands matched; no runtime edits in parity repair |
| Runtime paired | [52021808878](https://github.com/rageoftheday/TestingPoliferate/actions/runs/52021808878) passed on Land Tax source `a383fcb4`; later Oracle revision changes GUI test metadata only |

Downloaded source and reports; ZIP hashes, all 210 manifest-listed files' SHA-256 and lengths, exact payload/manifest path equality, and raw XML were independently checked. Module counts: forge-ai 53, forge-game 57, forge-core 5, forge-gui 81, forge-gui-desktop 14. Compared to verified 204-file `5ef5c773` snapshot, there are six new payload paths and two updated paths; **no removed paths**. New to the cumulative manifest (not necessarily new upstream files):

- `forge-game/src/main/java/forge/game/ability/effects/ChangeZoneEffect.java`
- `forge-game/src/main/java/forge/game/player/PlayerController.java`
- `forge-gui-desktop/src/test/java/forge/ai/simulation/Phase3RepeatableBlinkTest.java`
- `forge-gui-desktop/src/test/java/forge/ai/simulation/Phase3TutorDevelopmentTest.java`
- `forge-gui/src/test/java/forge/player/HumanControlledGame.java`
- `forge-gui/src/test/java/forge/player/PlayerControllerHumanShould.java`

Updated payloads: `forge-ai/src/main/java/forge/ai/PlayerControllerAi.java` and `forge-ai/src/main/java/forge/ai/ability/ChangeZoneAi.java`. The archive contains all earlier verified changes too, with a complete SHA256.csv manifest and source metadata.

**Additions since the older archive:** actual guarded tutor-to-hand development preference; Land Tax hand-cap/extra-land-play/unlimited-hand-size selection, Rootpath Purifier library basic-supertype fixture, battlefield land-type and Lantern/Orrery production/spending fixtures, repeatable Closet/Roon blink regressions, and explicit synthetic GUI Oracle metadata correction. The full combined regression produced 2,701 desktop XML entries, zero failures/errors, 12 skips; game 23 and GUI 28, zero failures/errors/skips. All targeted named gates passed. Paired Land Tax run completed 16 natural games with zero critical or simulation/event diagnostic lines; outcomes were mixed and do not establish general superiority.

**Apply safely:** Java 17, Maven, Python 3, Git. Extract the source ZIP separately. Use exactly Forge pin `50b6a8fa93451e515a292cabe90690a4a1dbe299`, clean checkout with `core.autocrlf=false` and `core.eol=lf` before checkout. Run `VERIFY-SOURCE.bat`, then `DRY-RUN-SOURCE.bat <clean checkout> <new external backup directory>`, then `APPLY-SOURCE.bat` with the same arguments only if dry run passes. On rollback use `ROLLBACK-SOURCE.bat`; it refuses unexpected source changes. Linux combined CI ran the actual 210-file source round-trip. Prior Windows verification was for a 200-file archive, not this archive. No overwriting installed games or already-overlaid trees. Match the tested revision's combined workflow for the Maven/Xvfb build. Smiles must independently build and verify target-app behavior, including bridge/Firesong legacy scope. See the [acceptance checklist](PHASE3-100-PERCENT-ACCEPTANCE.md) and [gameplay evidence](PHASE3-BEHAVIOR-EVIDENCE.md).

## Historical PR #34 delivery (superseded — retain for rollback/reference)

This was the earlier post-merge tested source snapshot. Use the current delivery above for new integration work.

| Item | Verified reference |
|---|---|
| Merged source revision | [5ef5c773](https://github.com/rageoftheday/TestingPoliferate/commit/5ef5c773a0d0a98d611c541d790f639dd82a4a41) |
| Source archive | [17931191154](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51996057960/artifacts/17931191154) |
| Source ZIP SHA-256 | `279e8b082aacfaa68a3c77e8d6b2f0a2e3f823c8aee62f73685d676cfd69f839` |
| Payload manifest SHA-256 | `9416ce059e6856354247b712f2065a1ac9e8c01cb712cec8c1112c54ecf7aed1` (`SHA256.csv`) |
| Inventory | 204 files (180 modified, 24 added, zero deleted); 185 archived Phase 2 paths checked |
| Raw combined reports | [17930857208](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51996057960/artifacts/17930857208) · SHA-256 `81a62de4c886c07b36a9d761c1ad1a74393e24bd01bfbcc9f608943bfe4d1ccf` |
| Runtime compile | [51996057949](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51996057949) passed |
| Final pre-merge paired runtime | [51994304846](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51994304846) passed, [raw 17931120065](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51994304846/artifacts/17931120065), SHA-256 `2abae247ae34c2f1dada6ae38d56780b64b07bb72a3f3f2f620e39c78915e4ae` |

Downloaded both postmerge artifacts and independently verified ZIP hashes and source manifest. The 204-file manifest is byte-identical to the final PR #34 tested archive. Relative to the previous audited 203-file PR #32 snapshot, exactly two payload differences exist: modified `forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java`, added `forge-gui-desktop/src/test/java/forge/ai/simulation/Phase3TrampleExcessChoiceTest.java`; no paths removed. The source package includes the full accumulated Phase 2/3 inventory, not just those two files. Module counts: forge-ai 53, forge-game 55, forge-core 5, forge-gui 79, forge-gui-desktop 12.

**Reproduction and safe application:** download the archive and extract to a separate directory. Java 17, Maven, Python 3, Git; start with the exact pinned clean Forge checkout `50b6a8fa93451e515a292cabe90690a4a1dbe299`, set `core.autocrlf=false` and `core.eol=lf` before checkout. Run `VERIFY-SOURCE.bat`, `DRY-RUN-SOURCE.bat <clean checkout> <new external backup folder>`, then `APPLY-SOURCE.bat` with the same arguments only when dry run succeeds; `ROLLBACK-SOURCE.bat` restores verified bytes and refuses unexpected edits. Use the matching revision's combined workflow for exact Maven commands and Xvfb on Linux. The actual 204-file source round-trip passed the combined Linux CI step; prior 200-file Windows round-trip was verified, not a new Windows execution of this archive. Do not apply to an installed application or already-overlaid checkout.

**Validated:** postmerge combined raw JUnit XML: 2,695 desktop entries, 0 failures/errors, 12 skip entries; separate game 23 and GUI 27 entries, 0 failures/errors/skips; three Untap and the individual/aggregate-lethal trample fixture passed. The final premerge paired runtime had 16 natural games, 48 seat rows, 1,955 events, no classified critical warnings or matching diagnostic lines. Both policies tied in wins in both formats. No broad performance superiority or no-regression claim. Independent seed block 50008–50011 is pending [51996580471](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51996580471); postmerge paired [51996057962](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51996057962) pending at this checkpoint.

**Not part of this archive:** draft [PR #35](https://github.com/rageoftheday/TestingPoliferate/pull/35) live tutor/Land Tax and draft [PR #36](https://github.com/rageoftheday/TestingPoliferate/pull/36) repeatable blink fixture. Do not integrate those candidates as verified. Bridge/Firesong legacy certification and Smiles' independently built and tested target application remain open. See [master acceptance](PHASE3-100-PERCENT-ACCEPTANCE.md) and [gameplay evidence](PHASE3-BEHAVIOR-EVIDENCE.md).

## Historical production overlay map (earlier checkpoint; use the complete verified archive above)

For manually reconstructing the earlier checkpoint, use the matching pinned workflow and archive. Use the current matching checkpoint manifest above for the authoritative complete inventory. Reconstruct the immutable Phase 2 archive first, then copy these overlay files from `proliferate-ai/phase2-smiles/forge-overlay/` to the identical paths in the isolated Forge checkout:

- `forge-ai/src/main/java/forge/ai/SmartAi.java` — default-enabled Phase 3, seat-local comparison, survival/ramp and tax urgency.
- `forge-ai/src/main/java/forge/ai/Phase3Planner.java` — eligible combined attack pressure and individual commander damage; candidate individual lethal opponent preference.
- `forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` — existing legal simulated candidates with sampled next-opponent-turn scoring.
- `forge-ai/src/main/java/forge/ai/AiAttackController.java` — live hostile preference and combat shortlist refinement (compile and regression passed).
- `forge-ai/src/main/java/forge/ai/simulation/GameCopier.java` — shared fix for eliminated seats, unmapped departed commander sources and historical damage in rollout copies (Forge regression verified). Source base is pinned upstream Forge (not a changed Phase 2 archive file).
- `forge-ai/src/main/java/forge/ai/AiController.java` — candidate Phase 3 two-land MDFC face preference and legal rollout candidates.
- `forge-ai/src/main/java/forge/ai/simulation/GameSimulator.java` — candidate shared copied legal LandAbility resolution and modal-face matching.

Copy these shared sources from `proliferate-ai/phase3/` into `forge-ai/src/main/java/phase3/`: `CommanderThreatModel.java`, `TurnHorizonScorer.java`, and candidate `MultiplayerThreatModel.java`. The original archived Phase 2 files remain unchanged. The new attack-controller source started from the exact Phase 2 manifest file (SHA-256 `0f3ccfc441f0a15f9380023d4cdbe7ab05231d4c5adcd7c6bc6fdc1f1672b23e`).

## Reproduce in an isolated checkout

- Java 17, Maven 3.9.x, Python 3.10+; Forge pin `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Follow `.github/workflows/phase3-forge-combined.yml` for pinned archive checkout and verification, source copies, compatibility guards, live test fixture, Xvfb and Maven tests. The archive checkout at `f0a17b17e636f29c034947b3b3be4730ab8ce2e8` avoids raw HTTP availability; do not alter the verified 185-file manifest or skip `apply_phantom_steed_ai_guard.py` / `exclude_steed_revolt_combo.py`.
- Follow `.github/workflows/phase3-paired-live-matches.yml` for the live paired-match fixture and raw output checks. Compare per-seat `SmartAi.setPhase3Enabled(Player, boolean)` on identical decks and seeds; do not globally mutate `SmartAi.test`.
- Do not overwrite an installed application. A Windows patch ZIP must include a BAT with DRY-RUN/APPLY/ROLLBACK, backups and checksums; this is currently a source handoff.

## Historical initial evidence / limitations (superseded by current delivery above)

- Archive reconstruction verified 185/185 source files and deliberately tampered archive rejected (local); [source integrity](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769358), [reconstruction](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769394), [targeted Phase 2](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769359), [Phase 3 compile](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769408) and [Phase 3 Forge regression](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769344) passed for `43d5ee98`. Final Maven summary 2,654 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,655 / 12 skipped). Three separate Untap cases remain intentionally excluded.
- [Paired match run 51866769352](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352) completed four live games with raw results, but contained rollout fallback and event-bus errors; see the latest findings below. First run 51866192505 failed before gameplay during reconstruction.
- Candidate threat ranking tests passed locally. New live fixture tests individually lethal threats, excluded seats, and per-source commander damage; CI still required. The model uses public battlefield/hand size, not hidden card identities. It estimates eligible unblocked damage, not full blocker/combat-trick probability or noncombat combo pressure. It does **not** force attacks or replace legality. Legacy Phase 2 preference remains unchanged with the Phase 3 flag disabled.
- Remaining: full suite including three Untap failures, legacy bridge/Firesong certification, broader live response/tutor/MDFC decisions, paired performance evidence, full changed-file checksums and Smiles target-app verification. **Do not tag this 100% complete.**

## Historical checkpoints (superseded where they describe earlier scope)

## Verified default-enabled regression (December 25)

- [Forge regression run 51834078598](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51834078598) completed successfully on commit `dc5c03db` (default-ON Phase 3). Maven reported **BUILD SUCCESS**, final module summary **2,643 tests, 0 failures, 0 errors, 11 skipped**; the TestSuite line reports 2,644 tests and 12 skipped. Three `UntapStepCastTest` cases remain explicitly excluded.
- The earlier failure [run 51831118795](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51831118795) was a real multiplayer fixture assertion still assuming default-OFF; test correction `5707491` compares default-ON behavior with a temporarily disabled Phase 2 baseline and restores the test hook in `finally`.
- [run 51833916804](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51833916804) failed during Phase 2 reconstruction on upstream HTTP 503, not a Forge test failure. Workflow retry commit `dc5c03d` subsequently passed.
- **Not established:** unmodified full suite, live multi-turn/Commander/MDFC integration, paired seeded match superiority, or Smiles target-app build.

## December 25 activation update

User explicitly requested Phase 3 enabled by default for Smiles's integration. `SmartAi.PHASE3` was removed from `OFF` in commit `2b1837d`; real Forge fixture default/Phase 2 comparison assertions updated in commit `3d5acc3`. **The documented Forge regression subsequently passed on commit `dc5c03d` (run 51834078598), with the stated exclusions.** This enables the implemented ramp gate only; standalone multi-turn and Commander models remain unwired. This is an intentional behavioral change from the earlier default-OFF integration recommendation.

## December 25 — Latest verified multiplayer safety handoff

- **Current verified source commit:** `da2b1f51a6c87b8305d5a5cc7c94a0dd8514ae94` on `development/proliferate-ai-0.3.4`.
- [Forge regression run 51848869677](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848869677): **success** on `da2b1f51`, with the workflow's documented three UntapStepCastTest exclusions. This is **not** an unmodified full-suite certification.
- [Horizon scorer tests run 51848869696](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848869696): **success** on `da2b1f51`; standalone scorer remains unwired into production decisions.
- [Forge integration compile run 51848851723](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848851723): **success** on production change `8bd26f3f`; [Forge regression 51848851789](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51848851789) also passed.
- Live `SmartAi.bigAttackThreatens` now considers **combined attacker count and combined eligible combat damage across opponents** when `PHASE3` is enabled. Phase 2-off comparison retains its single-opponent urgency rule. A real Forge fixture covers distributed attackers whose combined damage is below the damage threshold, as well as the previously tested combined-damage case.
- The safety guard rejects a null or zero-life AI seat for threat assessment; the real Forge fixture verifies zero-life behavior.
- **Integration file scope remains unchanged:** only the two production overlay files above are live; `Phase3LiveGameFixtureTest.java` is the integration test fixture. Pull the **current branch versions** rather than older archived copies.
- **Unresolved:** legal action candidate evaluation, state-copy horizon integration, per-source Commander damage, MDFC choice, paired seeded match results, Smiles target-app verification, and full suite without known exclusions. Do not tag this Phase 3 100%.


## Verified seat-local comparison and Commander warning

Verified source commit `82fb5c70211114ae6d609d4ae41ff03261930ff6` passed [production compile 51864526749](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526749), [Forge regression 51864526684](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51864526684), standalone model tests and Phase 2 archive integrity. The Maven final module summary was 2,653 tests, 0 failures, 0 errors, 11 skipped; TestSuite reported 2,654 / 12 skipped; three known Untap cases are separately excluded. It adds:

- `SmartAi.setPhase3Enabled(Player, boolean)` and `clearPhase3Override(Player)`: explicitly configure every comparison seat. The assignment uses distinct match rules objects and stable seat IDs, including ordinary simulation copies. Legacy `SmartAi.test` remains for earlier Phase 2 tests but Phase 3 fixtures no longer mutate it. No paired win-rate results yet.
- Live `Phase3Planner.commanderLethalThreat`: in the Commander variant, examine actual individual commander damage already taken and projected eligible unblocked combat damage (including inherent double strike). Never pool partners or different opponents. In Phase 3 this can veto ramp and raise the existing attack-tax urgency even at 40 life. Non-Commander variants retain their existing behavior.
- Both Forge workflows install the same `CommanderThreatModel.java` source, not a second copy that can drift. It is now a required production dependency.
- New real Forge fixtures exercise seat isolation, simulation copies and swapping policies, multiplayer partner/opponent damage isolation, and a lethal commander threshold. **Verified with the documented exclusions.** This is a conservative warning, not a full combat/probability simulation or complete Commander strategy.


## Verified live sampled next-turn rollout

Commit `1fdc5bdf38ceccc8ad089446d56131521cf6f9bf` includes **two additional required production sources**: `forge-overlay/forge-ai/src/main/java/forge/ai/simulation/FlatMonteCarloPicker.java` (under `proliferate-ai/phase2-smiles/`) and the shared `proliferate-ai/phase3/TurnHorizonScorer.java` (copy into `forge-ai/src/main/java/phase3/`). Both Forge workflows explicitly install these after verifying/reconstructing Phase 2. The archived original FlatMonteCarloPicker is unchanged; its SHA-256 was verified against the Phase 2 manifest before editing.

- The existing Phase 3 flag selects the actual next opponent instead of assuming the weakest opponent is active. Phase 2 retains its existing path. The existing one-opponent-turn and rollout time budget is preserved; extra turns for us and ally turns do not extend the opponent horizon.
- Forge still generates legal candidates and plays them on state copies through its existing rollout engine. For a successfully simulated candidate, the shared scorer now blends actual current and next-turn board evaluations and uses a bounded win/loss/draw value for sampled terminal outcomes rather than a small arbitrary deduction for losing. Actual immediate terminals keep their original sentinel.
- The generic standalone `Position` / `Candidate` ranking API is not independently used to replace Forge's spell legality or ranking. Multi-opponent full-cycle rollouts, actual paired match performance and MDFC/threat-targeting work remain open. Java standalone sampled-score tests passed locally and [in CI](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720519). [Production compile 51865720667](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720667) and [Forge regression 51865720507](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51865720507) passed: Maven 2,654 tests, 0 failures, 0 errors, 11 skipped (TestSuite 2,655 / 12 skipped), three separately excluded Untap cases.


## Paired match smoke harness

Commit `1e2f0b52f006592fa82f63acb0694d72facfdcbe` adds the dedicated `Phase3PairedDuelTest.java` and `phase3-paired-live-matches.yml`; [first paired run 51866192505](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866192505) is pending. See `PAIRED-MATCH-PROTOCOL.md` for seeds, pinned decks, seat assignments, time/turn caps and raw output. This is test infrastructure only; the verified production source commit remains `1fdc5bdf`. No superiority claim until actual results and adequate sample size exist.

## First paired live smoke results and discovered copy issue

[Run 51866769352](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352) on `43d5ee98` completed four actual AI-versus-AI games (one paired seed per format) and verified 12 seat rows, same deck and seed per swapped seat. Archived raw results: [artifact 17879378574](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51866769352/artifacts/17879378574).

| Format | Phase 2 (W/L/D/censored seats) | Phase 3 (W/L/D/censored seats) |
|---|---|---|
| Commander | 1 / 1 / 0 / 2 | 0 / 2 / 0 / 2 |
| Constructed | 1 / 1 / 0 / 0 | 1 / 1 / 0 / 0 |

This is a smoke test with tiny sample size, **not improved win-rate evidence**. Commander log exposed repeated `Couldn't map` rollout fallback for departed commanders and event-bus null active-seat exceptions. The new `GameCopier.java` overlay candidate preserves registered/active/lost seats, maps stable per-commander card IDs, and omits only absent commander ledger sources whose owner has left (not future damage sources) from the simulation; original historical damage is unchanged. This shared simulation correctness fix applies to both policy arms for fair comparison, not the immutable Phase 2 archive. New live elimination/ledger fixture and diagnostic gate are pending CI; later paired runs must upload the raw log and fail if these mapping/rollout/event exceptions recur. 

## Verified opponent preference and elimination-copy checkpoint

- Commit `d046d4baabb6618db25dfd6b18b92cfc1495b196`: [production compile 51867429502](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867429502) and [Forge regression 51867429563](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867429563) passed. Maven final module summary 2,655 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,656 / 12 skipped); the three known Untap tests remain separately excluded. Live individual lethal preference fixture and standalone ranking verified.
- Commit `7e3f7934fbee2be8d1c32bf330abecfa544ceaa9`: [production compile 51867820393](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820393) and [Forge regression 51867820499](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820499) passed; 2,656 tests / 0 failures / 0 errors / 11 skipped (TestSuite 2,657 / 12 skipped), including real elimination and commander mapping fixture. [Paired diagnostics 51867820523](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820523) passed: 12 seat rows, 392 gameplay events, **zero** simulation/event diagnostic lines, [raw artifact 17880792011](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51867820523/artifacts/17880792011). Same small-sample results as above; Phase 3 did not demonstrate Commander superiority. The observed copy fallback is resolved in this smoke run, not proof for all future matches.

## Modal face candidate (Forge CI pending)

Two more overlay production files: `forge-ai/src/main/java/forge/ai/AiController.java` (exact archived baseline SHA-256 `5fd85f014a6071d3cf403f6a2cc36e905e876b21f2dd29059390512887a02828`) and `forge-ai/src/main/java/forge/ai/simulation/GameSimulator.java` (pinned upstream baseline). Updated `FlatMonteCarloPicker.java` also tracks modal faces in the candidate deduplication key.

- Simulation uses a mapped, legally playable copied LandAbility and resolves it through the real engine instead of calling Player.playLand on a host with an original-game cause. It matches the same modal spell/land face (including Esika vs Bridge), not just matching description. Shared simulation correctness applies to both benchmark policy arms; no immutable Phase 2 archive changes.
- Phase 3 considers legal two-land MDFC faces independently in the existing capped rollout decision. For simple one-mana Pathways with no intrinsic replacement effect, the fallback compares visible hand needs using Forge's existing LandPlanner. Other or uncertain cases retain the normal ordering. This is not a full evaluation of spell-vs-land opportunity cost, transformation strategy, or proof that the AI always picks the better Esika/Bridge face.
- Three new actual Forge fixtures: Pathway choice and simulation, spell-land MDFC back face, and the payable Commander Bridge face. Verify these in Forge before claiming they pass.

## AI-only safety guard ordering (required)

With the new AiController source overlay, the Phase 2 guard scripts must run **after all Phase 3 source copies**. Applying the guard first then copying AiController would erase the temporary restriction. Every Phase 3 workflow now applies both guards last and verifies the markers; the live regression contains a two-policy fixture for skipped Nature's Revolt and Phantom Steed without a safe creature. The source-only `bbfaa30c` workflow order temporarily overwrote the AiController guard in regression/paired workflows and is **not** the guarded acceptance candidate. Use the corrected branch workflow. Human spell and target legality is unchanged.

## December 25 — guarded MDFC and Untap follow-up

- Guarded source commit `3a3454e` compiled ([51868854883](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854883)); [paired live run 51868854900](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854900) passed with zero checked simulation/event diagnostics. At the single paired seed, both arms were 1 win / 3 losses in Commander and 1 win / 1 loss in Constructed (no censored games). This is smoke evidence, not statistical superiority.
- [Guarded regression 51868854889](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51868854889) failed twice per attempt: `ensureAllLandsArePlayable` (Midgar's independently cast Reactor Raid adventure scored 555 vs baseline 560; its actual land play scored 666), and `esikaAndBridgeRemainSeparateLegalSpellCandidates` (no legal command-zone candidate before fixture static-effect refresh). The last Maven summary was 2,660 tests / 2 failures / 0 errors / 11 skipped; three Untap tests separately excluded. The prior 2,656-test green checkpoint remains historical, not current certification.
- [Untap rules isolation 51869232453](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51869232453) ran all three: non-active player's case passed, two failed at the Steam Vents exile assertion. The scripted controller previously intercepted static trigger resolution rather than the normal simultaneous-stack trigger path. The repair scripts legal targeting at the actual stack hook, verifies the scripted choice was consumed, and retains the original untap/priority assertions. No human rules or AI-only restrictions changed.
- Candidate fixes: land-play regression now evaluates actual land abilities, not unrelated spell modes, and a new exact Midgar test independently verifies the land and Adventure modes in copied state. Esika setup refreshes the actual Commander permission effect before requiring both spell faces. These test changes do not exclude a test or change its gameplay acceptance condition. **Await fresh CI before marking acceptance boxes.**


## Latest verified checkpoint — source audit delivery candidate

- [Paired 51905172365](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51905172365) on `3c8f10b`: 16 natural matches, 48 rows, 1,320 gameplay events, zero classified critical or simulation/event warnings; Commander 5W/11L Phase 3 vs 3W/13L Phase 2, Constructed 4W/4L each. Exploratory only.
- [Combined 51906917746](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51906917746) on `3ab7f55`: 2,667 tests, zero failures/errors, 11 skipped; all three Untap cases included and passed. Coveted Jewel transfer, draw and simulation isolation regression passed. This supersedes historical exclusion claims for the combined suite only.
- Use `.github/workflows/phase3-forge-combined.yml` for the complete guarded reconstruction, including all runtime patches. Its new `phase3-tested-source-audit` artifact (published in run 51908372180) exports actual Git-visible source changes against the pinned upstream before build and checks all 185 archived file paths, with original/updated SHA-256 values, new files, deletion notices and a Windows verification launcher. It is a **source audit**, not an installer. Do not apply it to an unverified base. Obtain the matching combined test report artifact below, build and test in Smiles' own isolated target application.

## Verified defender combat and source publication checkpoint

- [Combined run 51908372180](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180) on `9c78a6a4` passed: Maven final summary 2,669 tests, zero failures/errors, 11 skipped (TestSuite 2,670/12 skipped). All three Untap, Encore and twelve named Phase 3 fixtures explicitly passed, including Arcades and High Alert actual legal unblocked attacks dealing four damage from Wall of Omens and restoration of normal restrictions.
- The tested source audit reported **200 verified source files, zero deletion entries**, [artifact 17896901435](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896901435), ZIP SHA-256 `886920eb01afe216aef8a9006185f2a236b2b224fd6e714ae0a84a92aa0da921`. [Combined raw reports 17896284809](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51908372180/artifacts/17896284809). The workflow starts from the pinned Forge commit and checks the immutable Phase 2 source manifest; it publishes the verified changed files plus checksums and verification instructions.
- Acceptance is **11/21**: source publication is verified for this checkpoint. A further fixture independently checks Rolling Stones attack permission versus Doran toughness damage, and a new Surefire skip-identity inventory records reasons and report origins. These are pending CI; the broader defender and pinned-baseline gates remain open. The source audit is not a Windows installer or proof of Smiles' target build.


## December 26 — verified Phase 3 tribal token choice candidate (PR #30)

- Runtime: `apply_phase3_creature_type_fallback.py` adds a narrow Phase 3-only fallback in archived `forge-ai/src/main/java/forge/ai/ComputerUtil.java`. When generic creature subtype selection has no printed-type evidence, use Forge's token-aware prominence evaluator for an offered legal subtype. Existing choices, explicit card AILogic, Phase 2 seats and genuinely unsupported choices remain unchanged. No alphabetical fallback or warning suppression.
- Both combined and paired workflows use the same patch after reconstructing verified Phase 2. The application is exact-anchor checked, idempotent, and locally tested against the checksummed archived source. The combined export contains the patched Java and the new real Forge fixture; there is no need to separately reapply the patch to that exported snapshot.
- Combined [run 51983186753](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753) at `c09dddb2932ed2441ca17d0a76b6781eeb3d12ad` **passed**. Raw desktop TestSuite XML: 2,690 tests, 0 failures, 0 errors, 12 skipped entries; the deduplicated skip inventory contains 11 identities. Forge game and GUI TestSuite XMLs additionally contain 23 and 27 tests respectively, both zero failures/errors/skips. All three Untap and all 35 inherited targeted AI cases passed, as did `Phase3CreatureTypeChoiceTest.tokenProducerBreaksOtherwiseUnsupportedTribalChoice` (real Midnight Haunting, Llanowar Elves, paired policy enablement and offered options).
- [Raw CI report artifact 17926175934](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753/artifacts/17926175934), ZIP SHA-256 `0aa84016bd598174c87c6ca987a91a29695fb5c42a36525eff4a638e8c869145`. [Tested source audit artifact 17925074115](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983186753/artifacts/17925074115), ZIP SHA-256 `606696c3158cbc7d9b2e37e2b65db8e869bd1269d7b3ecb65fa31207574158e5`; independently verified 201 source files, zero deletion entries, 185 archived manifest paths checked. The source audit is not an installed game or Smiles target-app build.
- Paired [run 51983300893](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983300893) at `5c74e82c83b2446acfeefe859ab9a4afc29cd26b` **passed**; only paired workflow wiring differs from the combined runtime revision. Verified [raw artifact 17926401527](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51983300893/artifacts/17926401527), ZIP SHA-256 `55cbecd35bf0e3b81ac0653d06f61bfa62fde5964c97bbaca5bc7e89453682e1`: 16 natural games, 48 complete seat rows, 2,002 events, 0 classified critical warnings or simulation diagnostic lines. Commander Phase 3 5W/11L versus Phase 2 3W/13L; Constructed both 4W/4L. The 180 Coveted Jewel zone corrections are classified as 176 simulation and 4 live, not critical. Same exploratory seed block (50000–50003); no superiority claim or acceptance increment. Original land-only arbitrary subtype diagnostics remain visible. Runtime and documentation candidate eligible for merge; Smiles target-app build and broader acceptance remain open.


## December 26 — Garruk dynamic-X preview candidate (PR #31)

- Diagnostic [run 51985913408](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51985913408) verified actual loyalty-cost payment and the -3 resolution chain: forced mixed land/nonland discard results in one draw, a copied resolution against two nonlands resets X and draws zero, original state unchanged. This is distinct from the preview's missing-X diagnostics.
- Runtime candidate: `activator/apply_garruk_draw_preview.py` narrowly updates archived DrawAi for Garruk's Phase 3 subordinate draw preview, using public opponent count as an upper bound for library safety instead of reading insufficiently initialized or stale resolution-only X. No hidden hand inspection, no change to resolution or Phase 2; intentionally conservative and can decline an otherwise safe-in-hindsight draw. Not a general X-cost fix.
- [Combined run 51987310456](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51987310456) at `3ba91923658fe87c01a0df17ef89e388a9c9c92f` passed. Desktop TestSuite XML 2,692 tests, zero failures/errors, 12 skipped entries; Forge game and GUI suites 23 and 27 tests, respectively, zero failures/errors/skips. All three Untap and 35 targeted AI cases passed. Both `Phase3GarrukDynamicXTest` fixtures passed, including paired preview library safety and stale-X immutability. Raw [reports 17927841527](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51987310456/artifacts/17927841527) SHA-256 `c645c31e6756d3fe433b09fdf2b7986b9316cb2d750d10ef447051863b602c39`; [source audit 17928130015](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51987310456/artifacts/17928130015) SHA-256 `8ce9714c47c4d9f5520a67a50c5cf1a8e9878566c4dd9777e223740cec4713b1`, independently verified 202 files, no deletions, all 185 Phase 2 manifest entries checked.
- Five original undefined-X pairs persist in scenario #12892 and in the new actual-resolution test. One pair in the paired preview test is expected from its Phase 2 control. Do not claim warning elimination; the tested improvement is library-safety preview behavior. [Paired run 51987328860](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51987328860) at `93a1e480357cf978d3dcc68d0a7eaca5dfd3d1f5` **passed**; only paired workflow wiring differs from combined runtime revision. Verified [raw artifact 17928221439](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51987328860/artifacts/17928221439) ZIP SHA-256 `d23b502776db5e57e06ec6f12bdd1397a35fbf3c5f8dc060eaebdc2df66acf6b`: 16 games (15 natural, one Commander turn-cap), 48 seat rows, 1,964 events, zero classified critical warnings and zero simulation diagnostics. Commander Phase 3 3W/11L/2 censored vs Phase 2 4W/10L/2 censored; Constructed both 4W/4L. 91 Coveted Jewel zone corrections (87 simulation, 4 live); no superiority claim. Eligible for merge, no acceptance increment or target-app build certification.
