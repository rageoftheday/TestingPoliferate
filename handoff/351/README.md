# RageOfAbyss AI • Phase 3.5.1 source update for Proliferate 0.3.9

Original Proliferate by Smiles. Modified 1 January 2027 for integration review. GPL v3 or later, see LICENSE and NOTICE.md. This package contains source changes for Smiles, with no game binary or logo. Preserve the original credits and display the modification date and changes to users of any derived build.

## Apply to disposable source only

1. Download [the original source](https://github.com/cmiles7888/Proliferate/tree/3edd76a209c3f30062ab3a65c2a89c547e0fddb3). Extract to a short path. Keep this ZIP's contents outside that folder. Use Python 3.9+ with the Windows py launcher, Git, Maven and JDK 17.
2. Run DRY-RUN.bat and supply the root containing version.txt, engine and bridge. Stop on any mismatch. Run APPLY.bat against the same folder. Keep the sibling .before-phase351 backup. On Linux use python3 patch.py dry-run /path/to/source then repeat with apply.
3. From the patched root run `java bridge/Launcher.java setup` then `java bridge/Launcher.java build`. Setup needs Internet. Use a fresh engine/forge checkout at 59f88f8f8e79f15e79fb993e5833ef74e2a562d0. Do not reuse 0.3.8 build products.
4. ROLLBACK.bat (or rollback in patch.py) restores the original files if unchanged. Empty directories can remain. Discard generated engine/forge and build outputs in the disposable tree before rebuilding. Keep the backup until you verify recovery.

## Scope

The manifest lists 52 paths including 21 replacements and 31 additions to the application tree. Some additions override files in pinned Forge. A dash indicates an absent path. Manifest hashes normalize CRLF to LF. CHECKSUMS.sha256 covers exact package bytes except itself. The separate paired harness is for testing only.

- AiAttackController keeps upstream forced defenders and adds hypothetical attacker and alternate defender evaluation. AiController orders modal lands before comparing legal faces. CounterAi starts with upstream stack targeting and checks Phase 3 emergencies.
- FlatMonteCarloPicker filters illegal attacks and runs the next player's turn in the Phase 3 simulation. GameSimulator resolves a copied legal land ability on the selected face. GameCopier handles decorated casts and preserves upstream permission matching.
- PhaseHandler and MagicStack keep the upstream end-of-game and missing-spell guards. The update restores Phase3Planner, CommanderThreatModel, MultiplayerThreatModel and TurnHorizonScorer and their regression interfaces. Existing SmartTwoTurns remains in place.
- Retains the Phase 3.5 runtime and fixture corrections including board-dependent attack locks, simulation snapshots, reconnect checks, simultaneous entry and Untap setup. Test fixture changes mean the total differs from stock. Phase 4 is excluded.

## Reproduce

See VERIFICATION.txt for results. The two YAML files show all commands and revisions. From patched engine/forge run `xvfb-run -a mvn -B -ntp -pl forge-gui-desktop -am test` on Linux with Xvfb. Run the paired harness in a separate checkout as in regress039.yml. The release omits bridge/test. The bridge job imports preview tests and adjusts four tableTalk calls in unrelated tests in that temporary checkout only. Do not ship preview tests as release runtime.

## Baseline expectations that changed in 0.3.9

With the Phase 3 switch disabled, 0.3.9 now selects Spirit for Midnight Haunting, plays the actual next seat through combat and targets a lethal Lightning Bolt beneath Opt. The tests require these behaviors with the switch off and on. The counter test clears the previous target before its four-life nonlethal check. ControlGainAi retains the upstream best-card evaluation with explicit legal-option guards. The rollout checks the first heuristic for legality and uses stock filtering on the remaining candidates.

The 53rd prior path, unleash_fury.txt, is intentionally omitted. The 0.3.8 override used a variable power bonus. Stock 0.3.9 PumpAiBase reads the Double parameter on the pinned Forge card. Keep that card intact for aiDoublePower.

Thirteen AiReportScenarioTest poison setups now identify the opposing player as the source of the seeded poison counters. This avoids null event arguments in the Forge game log without changing the starting totals or decision assertions.
