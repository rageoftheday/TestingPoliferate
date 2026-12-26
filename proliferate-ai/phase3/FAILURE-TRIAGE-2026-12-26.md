# Phase 3 combined-regression diagnostic triage (2026-12-26)

Source: [combined run 51979993654](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51979993654), job 160714009263, tested development commit `7ecaea493748deb5ec79727ac16ddb185974b0fe`.

**Test result:** combined regression completed successfully with zero test failures/errors. Warnings in the job log must be attributed to individual Surefire test cases before treating them as production defects.

## Reproducible triage procedure

1. Download the run artifact `phase3-forge-combined-reports` (artifact 17924158736).
2. Open `forge-source/forge-gui-desktop/target/surefire-reports/TEST-TestSuite.xml`. Match warning text against each `testcase`'s `system-out` and `system-err`, not only against the aggregated job log.
3. For each warning, record testcase name, whether it passed, the game setup, whether a legal choice existed, and whether it occurred during a simulated copy or the live game.
4. Add a deterministic regression proving a *legal* choice is missed (or a game-state invariant violated) before changing production logic. Preserve intentionally rejected actions and multiplayer security checks.
5. Run targeted fixture, combined Forge regression, mandatory Phase 3 gates, and paired live matches before merging.

## Findings and required checks

| Log category | Count in job | Existing issue | Next action |
| --- | ---: | --- | --- |
| `Couldn't add to stack, failed to target` | 14 | #24 | Existing Surefire attribution indicated negative-path cases; independently verify legal targets in each fixture. |
| `AI has no idea how to choose Creature` | 6 (Pilot 5, Elemental 1) | #27 | Identify originating card-type chooser and exact testcase; add context-sensitive legal subtype choice without mutating simulation. |
| Garruk, Veiled Butcher missing `SVar X` | 5 warning pairs | #26 | Scenario #12892, Garruk -3 discard; inspect script and ability SVar lookup; do not equate this with an X mana cost. |
| Atog `payManaCost` not paid | 3 | #28 | Inspect available red sources and expected illegal-pay test; distinguish payment failure from AI misprediction. |
| Atog `AI failed to play` | 3 | #28 | Correlate with the payment warnings and exact test. |
| Goblin Bombardment `AI failed to play` | 2 | #24 | Confirm expected rejection against fixture. |
| `chooseSingleCard` default for Graf Rats/MeldAi | 1 | #28 | Add explicit override only if card-choice alternatives materially affect outcome. |
| `confirmAction` default for Invert Polarity/ChangeTargetsAi | 1 | #28 | Inspect legal retarget options and expected action. |
| Zone corrections (live and simulation) | multiple | #28 | Verify state ownership, controller changes, copy isolation; do not suppress all corrections. |
| Multiplayer deserialization rejections | 2 | #28 | Keep security rejection; verify negative tests assert it. |
| Missing music file | 1 | #28 | Validate headless path; separate packaging from AI behavior. |
| CI deprecations/locale/CRLF/JVM notices | multiple | #28 | Update workflows independently after gameplay issues. |

## Cost reducer acceptance requirements

- Spell `{X}{G}` with six payable mana and applicable generic reduction `{n}` has maximum affordable X `5+n`, subject to other costs, taxes, and restrictions.
- Announce X before applying cost modifiers; do **not** add the reduction to X *after* choosing it.
- Preserve announced X during payment, stack, simulation, and resolution.
- Distinguish spell cost reducers from activated-ability reducers; enforce any minimum-cost floor and colored requirements.
- Prefer strategically useful X rather than blindly spending all available mana.
- Do not treat undefined `SVar X` in Garruk's discard ability as evidence of a cost reduction problem.

This document records triage only. **No production behavior change is certified here.**

## Surefire XML attribution verified

Artifact `phase3-forge-combined-reports` (17924158736) was downloaded and each `TEST-TestSuite.xml` testcase's `system-out`/`system-err` was searched directly. The following cases **passed**:

- `forge.ai.simulation.SpellAbilityPickerSimulationTest.ensureAllLandsArePlayable`: all six creature-type fallback warnings (Pilot five, Elemental one), plus six zone-correction messages. This is a broad land playability enumeration; adjacency in the aggregate log cannot identify the responsible land.
- `forge.gamesimulationtests.util.PerfPatchFollowUpRulesTest.testVoloJournal`, `forge.gamesimulationtests.util.PerfPatchRulesTest.testVoloJournal`, and `forge.ai.simulation.GameSimulationTest.testVoloJournal`: Atog mana payment and failed-play messages (one of each per test).
- `forge.ai.simulation.SpellAbilityPickerSimulationTest.testPithingNeedlePreventsAbilitiesFromBeingChosen`: both Goblin Bombardment failed-play messages.
- `forge.ai.simulation.SpellAbilityPickerSimulationTest.threeDistinctTargetSpellCantBeCast`: four Incremental Growth failed-target messages.
- `forge.ai.AiIllegalTargetCastTest.targetsThatTurnIllegalWhilePayingGiveEverythingBack`: one failed-target message.
- `forge.ai.MagicStackIllegalTargetTest` cases `aCommanderGoesBackToTheCommandZone`, `anAbilityThatCannotBeAddedDoesNotTakeItsSourceAway`, `cabalTherapyFlashbackGoesBackToTheGraveyard`, `cabalTherapyIsNotLostFromHand`, `humanPathAlsoReturnsTheSpell`, `spellWithoutLegalTargetGoesBackToHand`, `theFailureCountStartsOverEachTurn` (two messages), `theManaIsGivenBack`: remaining illegal-target messages.
- `forge.ai.StickerApplyTest.testMeldedPermanentGetsBothCardsStickers`: Graf Rats / MeldAi inherited chooser warning.
- `forge.ai.AiReportScenarioTest.aiBehavesAsReported[#5897 Invert Polarity against a burn spell (should play Invert Polarity) [APPROX]](10)`: Invert Polarity / ChangeTargetsAi inherited confirmation warning.
- `forge.ai.AiReportScenarioTest.aiBehavesAsReported[#12892 Garruk, Veiled Butcher -3: each opponent discards two cards (creature cards in the hand included) [EXACT]](69)`: five Garruk undefined-X warning pairs.
- `forge.net.NetworkPlayIntegrationTest.testTrueNetworkTraffic`: missing headless music file warning.
- `forge.gamemodes.net.WireDeserializationTest.testRejectsAClassNestedInsideAllowedCollections`: multiplayer wire-class rejection (expected by test name).

**Conclusion:** The targeting, Atog, and Goblin Bombardment messages were emitted in specifically named regression scenarios which passed; no evidence from these warnings alone warrants a broad AI casting/payment fix. The creature-type fallback is reproduced by a *passed* enumeration test and still deserves targeted strategic-choice coverage. Warnings must not be suppressed without understanding their origin.
