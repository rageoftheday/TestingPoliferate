# Proliferate 0.3.4 / Proliferate — Patches, Fixes & AI Roadmap

_Last updated: 2026-12-24. Working development tracker; status is based on reported Windows test output, not independent CI verification._

> **Project rules:** Proliferate remains credited to its upstream authors. Keep the installed game at `D:\Proliferate` separate from development work. Only push gameplay/source changes after a successful build and relevant regression tests.

## Current test status

| Item | Status | Evidence / next action |
| --- | --- | --- |
| Forge/bridge setup | Previously completed | Forge revision `50b6a8fa93451e515a292cabe90690a4a1dbe299`; 34,469 cards and 864 tokens packed in prior run. |
| Kiki-Jiki zone-correction logging | Verified logging reduction | Unconditional log guard corrected; observed 574 → 0 original Kiki-Jiki messages after rebuild. **Does not prove gameplay fix.** |
| Missing `my-decks/firesong-v6b.txt` | **Local test-runner fix applied and verified** | Nine optional-private-fixture tests now report **SKIP**, rather than FAIL. Tests/assertions remain available when fixture is restored. |
| `lethalDoubtCost` | **OPEN** | One remaining reported failure; investigate flaky/strict timing threshold, not just increase limit without evidence. |
| Full regression after Firesong patch | **1 FAIL, 9 SKIP** | User's Windows console log ends: `FAILED TESTS: lethalDoubtCost`; `SKIPPED TESTS: 9 (missing optional private deck fixture)`; `1 LIVE TEST(S) FAILED`. Full PASS count was not shown in the provided excerpt. |
| Phase 2A + 2B — survival-first combat regression milestone | **COMPLETE — source synchronized, focused test PASS** | User reported `BasicBlockTests` 5/5 (2A) and 6/6 (2B), zero failures. After synchronizing overlay into main Forge source on Dec 24, repeated Maven run passed **6 tests / 0 failures / 0 errors / 0 skips; all six reactor modules BUILD SUCCESS**. Backup created at `phase2-sync-backup/AiBlockController.java`. Source-only experimental AI diff, regression test diffs, and README committed under [phase2-regressions](Proliferate-Patches/0.3.4/phase2-regressions/). Not a production release or full-combat validation. |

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
- [x] Complete and archive Phase 2A / 2B focused survival-first blocking regression milestone (5/5 and 6/6 local tests); production hardening remains open ([#9](../../issues/9)).
- [ ] Evaluate first/double strike, trample, menace, deathtouch, lifelink, protection, indestructible, multiple attackers and multiplayer targeting.
- [ ] Score Solemn Simulacrum death-draw, recursion, blink/ETB and future value **after** checking survival.
- [ ] Improve context-aware tutors, land recovery, Land Tax and combo feasibility ([#6](../../issues/6)).
- [ ] Improve counterspell timing, threat assessment and mana hold-up.
- [ ] Improve blink targets and triggers: Sword of Hearth and Home, Niko/Shards, Conjurer's Closet, Deadeye Navigator, Roon and Felidar Guardian.
- [ ] Audit Cyclonic Rift overload, Smothering Tithe, Training Grounds, Karmic Guide, Esika // The Prismatic Bridge, and attack-tax effects.
- [ ] Design opt-in human-game observation, deck-specific learning and deterministic record/replay.
- [ ] Validate against multiple MTG formats, especially multiplayer Commander.

## Phase 2C — deathtouch + trample manual damage assignment (DESIGN / NOT IMPLEMENTED)

**Primary feature scope:** When an attacker has **both deathtouch and trample**, offer its human controller a choice of legal damage assignments rather than forcing the usual 1-to-blocker / remainder-to-defender distribution. The attacker may assign more than lethal damage to blockers, including all available damage. Ordinary trample follows the same underlying rules, but a general-purpose popup for ordinary trample is **not a requirement of this phase**.

- **Rules example:** An 8/8 with deathtouch + trample blocked by one 7/7 may assign 1 through 8 damage to the blocker and the remainder (7 through 0) to the defender. Deathtouch makes 1 damage lethal for trample-assignment purposes, but does not force minimum assignment. Assigning more than the blocker's toughness is also permitted. Total damage assigned cannot exceed available power (subject to applicable rules/effects).
- **Human UI (deathtouch + trample):** Offer a combat-damage assignment popup with `Minimum lethal / Maximum trample`, `Custom amount`, and `All to blockers` choices. Preview the allocation and enforce legal assignments. An opt-in `Auto-assign` preference may bypass the popup; do not silently override an explicit legal choice.
- **Multiple blockers (deathtouch + trample):** Allow legal per-blocker allocation plus defender allocation, respecting lethal assignment constraints, applicable combat rules and damage-modifying effects.
- **AI (deathtouch + trample):** Score all meaningful legal allocations rather than automatically maximizing player damage. Consider lethal on defender, creature death, excess-damage payoffs, player-damage triggers, avoiding detrimental damage triggers, politics and multiplayer threat assessment. Defending AI must not assume maximum trample is the only legal assignment.
- **Timing:** Handle first/double strike with distinct damage steps and recalculate legal assignments based on the actual board state. Damage assigned within one damage step is dealt simultaneously; trample damage does not reset or multiply.
- **Test matrix:** (1) 8/8 deathtouch+trample vs 7/7: 1/7, 7/1, 8/0 all legal; (2) contrast ordinary trample's different minimum lethal requirement without mandating a new ordinary-trample popup; (3) two blockers; (4) custom allocation preserved through combat; (5) auto-assign optional; (6) AI chooses non-maximal trample when justified; (7) double strike and damage prevention interactions.
- **Status:** Notes only; no popup, combat-engine implementation, AI change, or regression for this requirement is claimed.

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

### Phase 2C preview verification — 2026-12-24

User executed `PHASE2C.bat DRY-RUN`, `APPLY`, and `TEST` against the separate 0.3.4 development source. The patch modified `engine/forge/forge-ai/src/main/java/forge/ai/ComputerUtilCombat.java`; backup stored at `phase2c-preview-backup/ComputerUtilCombat.java`. All six Maven reactor modules compiled and `forge.ai.blocking.BasicBlockTests` passed **6/6, 0 failures/errors/skips; BUILD SUCCESS** (11:33:34 -07:00). **Status: compilation and existing regression PASS only; not Phase 2C behavior-verified.** The single-blocker fallback was patched, but the multi-blocker fallback in `distributeAIDamage` still uses `Math.min(b.getLethalDamage(), dmgCanDeal)` and needs targeted rules-aware coverage. No installed-game update or production promotion.

### Phase 2C multi-blocker preview — 2026-12-24

User ran `PHASE2C-MULTI.bat DRY-RUN`, `APPLY`, `TEST`: source guards for both Phase 2C changes verified; `ComputerUtilCombat.java` backed up under `phase2c-multiblocker-backup`; Maven reactor **6/6 modules SUCCESS**; existing `forge.ai.blocking.BasicBlockTests` **6/6 passed**; **BUILD SUCCESS** at 11:46:36 -07:00. **Not yet behavior-verified:** focused deathtouch+trample assignment tests still needed (single/multiple blockers, indestructible, damage prevention, first/double strike). Keep experimental; do not promote to verified working patch or claim installed-game deployment.

## Phase 2D — reactive survival, board-wipe protection and counterspell timing (PLANNED)

- [ ] Detect opposing board wipes and other mass removal **on the stack**, assess affected permanents, mana availability, alternative costs, convoke, and priority windows before responding.
- [ ] Evaluate **Teferi's Protection** (phasing), **Clever Concealment** (selective phasing, convoke), **Eerie Interlude/Ghostway** (delayed-return blink), instant-speed bounce, and suitable counterspells as answers to **Toxic Deluge** (-X/-X until end of turn). Do **not** count indestructible as protection from toughness reduction.
- [ ] Distinguish delayed-return blink from immediate-return blink (e.g., **Momentary Blink**): creatures returned before Toxic Deluge resolves remain vulnerable.
- [ ] Match each defensive answer to the removal mechanism: destroy, exile, bounce, sacrifice, -X/-X, and damage; do not assume indestructible saves against exile, bounce, sacrifice or zero toughness.
- [ ] Assess legal targets and limitations, including Clever Concealment's **nonland** targets, number of permanents protected, timing and convoke costs; avoid tapping resources needed for other responses without evaluating tradeoffs.
- [ ] Decide when **not** to protect: compare own losses, opposing losses, threat level, saved card value, available follow-up, and multiplayer consequences. Avoid wasting premium protection on expendable boards.
- [ ] Add focused regression tests for Toxic Deluge with phasing, delayed blink, bounce, indestructible and counterspells; also Wrath of God, Farewell, overloaded Cyclonic Rift and Merciless Eviction. Test stack priority and responses with open mana and convoke.

**Status:** notes/requirements only; no implementation or test pass claimed. Counterspell prioritization should also be expanded in Phase 5.

- [ ] **Generalize beyond example cards:** Teferi's Protection, Clever Concealment, Eerie Interlude, Ghostway, Heroic Intervention, and Counterspell are illustrative test cases, **not** an exhaustive whitelist. Evaluate any legal instant-speed spell, activated ability, triggered ability, alternative cost, or other available response using actual Oracle/engine effects, stack timing, targets, zones, duration, and resulting board state. Include phase-out, delayed blink, bounce, countering, regeneration where applicable, hexproof/ward where relevant, indestructible, toughness buffs, replacement/prevention effects, sacrifice/recursion lines, and other context-sensitive defenses; account for what each effect can and cannot stop. Prefer effect-driven evaluation over hardcoded card-name matching.

### Phase 2D expansion — reactive protection against targeted theft and hostile abilities (PLANNED)

- [ ] Defend against targeted **control-change effects** (e.g., Agent of Treachery ETB, targeted theft spells/abilities), not only board wipes. Analyze the actual stack object, targets, controller, effect duration, and available responses.
- [ ] Consider instant-speed **Momentary Blink** and other immediate-return blink effects for eligible creature targets: exiling and returning creates a new object, invalidating the original target. Do not generalize blink to noncreature permanents or assume it protects against untargeted effects.
- [ ] Consider instant-speed **hexproof/shroud** granted by spells, enchantments or activated abilities when legal and relevant. Recheck target legality at resolution, including which player controls the hostile spell/ability. Distinguish hexproof from ward (ward generally taxes targeting when the target is chosen, so gaining ward afterward does not retroactively counter an existing ability).
- [ ] Consider **phasing**, bounce, sacrificing in response, ability-countering effects and other legal lines, comparing cost and board value. Avoid spending a card if the theft is harmless or a stronger response exists.
- [ ] Evaluate hostile **targeted removal, exile, bounce, theft, tap/disable and other targeted spells/abilities** generically by mechanics, not by a small hardcoded card-name whitelist. Consider effects from creatures, artifacts, enchantments, planeswalkers, spells and abilities.
- [ ] Test Agent of Treachery targeted ETB vs instant blink, hexproof and phasing; test illegal targets/fizzle, noncreature targets, multiple targets, and untargeted theft; verify stack-priority windows and post-blink ETB triggers.

**Status:** requirements only; no implementation or test pass claimed.

### Phase 2D card-data reference — 2026-12-24

User supplied updated Cockatrice XML v4 `cards(20261224-190617).xml` (~64 MB, 36,185 card entries / distinct names in local parse). XML header identifies Cockatrice 3.2.0-beta.8, generated 2026-12-23T20:29:39Z from MTGJSON AllPrintings 5.3.0+20261223. Confirmed examples: Agent of Treachery, Momentary Blink, Toxic Deluge, Clever Concealment, Teferi's Protection. Use as **broad card text reference and scenario-discovery input**, not as proof the Forge engine supports every card or as a substitute for stack/game-state rules. Plan import/audit to identify reactive responses and generate representative tests by effect categories; compare against Forge's implemented ability definitions, targeting legality, mana and timing. Do not commit the 64 MB XML or claim AI implementation without explicit review and testing.

### Phase 2D preliminary XML interaction audit (2026-12-24)

- Parsed 36,185 unique card entries from the supplied Cockatrice XML; simple Oracle-text pattern matching flagged 2,696 cards across one or more potential interaction categories: 75 phasing, 212 delayed blink, 234 immediate blink, 371 hexproof, 555 indestructible, 325 counterspell/ability-countering, 214 theft, 375 bounce, 182 mass destruction, 42 mass exile, 61 -X/-X, and 232 sacrifice. **These are rough text-search candidates, NOT verified mechanical classifications or Forge support counts; overlap, false positives and omissions are expected.**
- [ ] Review candidates against actual Forge effects and legal stack responses; prioritize targeted theft, delayed vs immediate blink, target invalidation, ward timing, mass removal and multi-target spells.
- [ ] Cover further edge cases: blink causing lost counters/attachments or new ETBs, token blink ceasing to exist, control ownership, Auras/Equipment attachment changes, multiplayer value, hexproof vs shroud vs ward, uncounterable spells, split-second restrictions, and protection timing.
- [ ] Convert representative findings into executable regression tests, then verify full Maven build before labeling Phase 2D implemented. Do not treat XML audit as completed AI code.

### Phase 2C regression verification — 2026-12-24

- **User-provided Windows PowerShell/Maven log:** `PHASE2C-TESTS.bat DRY-RUN` passed, `APPLY` inserted two experimental regression tests, and corrected launcher `TEST` passed after changing Maven working directory from `engine` to `engine\\forge`.
- **Verified test result:** `forge.ai.blocking.BasicBlockTests` **8 tests, 0 failures, 0 errors, 0 skipped**; all six Forge reactor modules **SUCCESS**, `BUILD SUCCESS`, 34.577 seconds; finished 2026-12-24T12:20:35-07:00.
- Covers the two added deathtouch+trample allocations (one blocker and two blockers) in addition to six prior survival-blocking tests. **Does not verify** full manual human damage-allocation UI, all prevention/indestructible/shield/first-strike edge cases, or release packaging.
- Phase 2C core regression gate: **PASS (user-run Windows build)**. Remaining coverage tasks stay open; Phase 2D is next.

## AI decision intelligence — curses and copy effects (planned)

**Scope:** Upstream Proliferate AI; no gameplay implementation or passing tests claimed. Build on Phase 2D threat-aware evaluation without conflating curse targeting with negative-toughness effect classification.

- [ ] **Curse target selection:** evaluate legal opponent targets, actual per-player effect, relative threat, likely future attacks, multiplayer politics, upkeep/trigger timing, and whether the effect harms or benefits its controller. Do not automatically choose the player with most life or the weakest opponent.
- [ ] **Curse opportunity cost:** compare playing now vs holding for better timing; avoid cursing a player about to lose unless an immediate payoff justifies it; account for opponent elimination and existing curses.
- [ ] **Copy permanents:** evaluate ETB, static/activated/death abilities, mana/draw/combo/protection value, clone restrictions, legend rule, controller/owner, and temporary duration; avoid copying merely the largest creature.
- [ ] **Copy spells/abilities:** respect legal targets and modes, target-retargeting permissions, X/cost-copy rules, stack timing, counterspell interactions, and whether the copied effect benefits the AI.
- [ ] **Why explanations:** log decision inputs, selected target, alternatives, and concise reason for testing/debugging; do not expose hidden information to opponents.
- [ ] **Regression scenarios:** Curse of Opulence with differing attack incentives; Curse of Misfortunes with/without library curses; copying a creature with ETB vs larger vanilla creature; legend-rule clone; temporary copy; copy spell with no legal useful targets; multiplayer curse target changes after elimination.

**Status:** roadmap only; requires handler-level source and tests before promotion.

### Copy-target defensive valuation (planned)

- [ ] Score copied **attack taxes** (Ghostly Prison, Propaganda, Windborn Muse, Collective Restraint) by effective per-attacker costs, opponent mana, number of threatening opponents, and whether the copy's effect is cumulative. Avoid assuming all taxes stack identically or affect all attackers.
- [ ] Score copied **shroud/hexproof/ward** effects by exactly which objects and players they cover; distinguish global vs individual protection, and shroud's restriction on friendly targeting.
- [ ] Score **indestructible, damage prevention, protection, regeneration, phasing** and other defensive effects by the specific incoming threat; don't treat them as interchangeable.
- [ ] Account for **copy-layer and attachment rules**: copies normally acquire copiable values, not counters, attached Auras, or temporary continuous buffs; check legality, legend rule, and what remains after the copy effect ends.
- [ ] Model **multiplayer attack deterrence** as opportunity-cost and survival value, without assuming every opponent will attack the AI.
- [ ] Add regression tests: two Ghostly Prison effects, copied Propaganda vs removal, copied hexproof anthem, shroud that blocks own targeting, exile vs indestructible, and clone of legendary protected permanent.

**Status:** requested roadmap addition, not a tested implementation.

### Copy priority: protect the protection source (planned)

- [ ] **Privileged Position vs Ghostly Prison:** When both are legal copy targets and the AI has a valuable board, generally favor copying **Privileged Position** before **Ghostly Prison** unless an imminent attack makes the additional attack tax more valuable for survival. This is a *contextual preference*, not a fixed card-name priority.
- [ ] **Single point of failure:** One Privileged Position gives **other permanents you control** hexproof, but does not protect itself. An opponent can remove it with targeted removal, then target the previously protected board. Value a second copy for eliminating that vulnerability: each Privileged Position grants the other hexproof against opponents' targeting.
- [ ] **Measure protection-chain value:** Estimate which key permanents become exposed if a protection source is removed, whether multiple sources protect one another, opponents' available targeted answers, and the cost of losing the protected engine/combo. Reassess after one protection piece leaves play.
- [ ] **Know the limits:** Two Privileged Positions do not prevent untargeted sweepers (e.g., Farewell), sacrifice effects, or effects that do not target. Copying Ghostly Prison generally adds another {2} per creature attacking its controller, but cannot retroactively tax attackers already declared; compare actual mana available and likely attacks. Respect exact card text and attack destinations.
- [ ] **Legality and timing:** Only consider the enchantments if the copy effect can legally copy them; account for clone duration, layer interactions, targets and stack timing. Do not assume creating protection always answers a spell already on the stack.
- [ ] **Regression cases:** (1) one Privileged Position vs two with targeted enchantment removal; (2) valuable protected board vs imminent lethal combat; (3) two Ghostly Prisons vs attackers with insufficient/sufficient mana; (4) untargeted Farewell vs doubled Privileged Position; (5) copying after attackers declared; (6) creature-only clone unable to copy either enchantment; (7) removal of one source and dynamic re-evaluation.

**Status:** design notes only; not implemented or tested.

### Phase 2D classifier compilation verification — 2026-12-24

- **User-run PowerShell 5.1:** `PHASE2D-CLASSIFIER.bat DRY-RUN` passed, `APPLY` updated `engine/forge/forge-ai/src/main/java/forge/ai/ComputerUtil.java` with backup at `.proliferate-backups/phase2d-classifier/ComputerUtil.java`, and `TEST` passed its source predicate check (old occurrences 0, new occurrences 1).
- **Launcher issue:** The BAT/PS1 TEST command invoked Maven from `engine/forge/forge-ai`, but `engine/forge/.mvn/maven.config` refers to `./.mvn/local-settings.xml` relative to the Forge root. This caused a missing-settings-file error before compilation. The launcher still needs its Maven working directory corrected.
- **Verified manual workaround:** From `engine/forge`, `mvn -pl forge-ai -am -DskipTests compile` completed **BUILD SUCCESS** at **2026-12-24T12:50:40-07:00**, total **22.653 seconds**. Forge Parent, Core, Game and AI modules all SUCCESS; zero Checkstyle violations. Warnings about deprecated/unchecked APIs were nonfatal.
- **Scope:** The classifier source change is **compile-verified only**; tests were skipped, and no defensive-behavior regression or installed-game deployment is claimed. Next: fix launcher, add focused negative-toughness curse classification and reactive survival regression tests, then rerun the test gate.

### Copy AI: target legality, shroud vs hexproof, and opponent permanents (planned)

- [ ] **Targeting is effect-specific:** `Extravagant Replication` targets **another nonland permanent you control**. `Court of Vantress` targets **up to one other enchantment or artifact** with no controller restriction; it may choose an opponent's legal permanent. Do not impose an own-permanent restriction on Court.
- [ ] **Shroud blocks friendly targeting too:** With `Sterling Grove` and `Greater Auramancy` in play, they give each other shroud and other controlled enchantments shroud. Neither upkeep trigger can target those shrouded enchantments, even when the AI controls the source. Extravagant Replication can still target its own other legal nonland permanents; Court can target eligible opposing artifacts/enchantments without shroud or opponent-granted hexproof.
- [ ] **Hexproof differs:** `Privileged Position` gives other controlled permanents hexproof, preventing opponents from targeting them, not their controller. An AI can still target its own hexproof enchantments with its copy abilities; an opposing hexproof enchantment is not a legal Court target. Check exact controller and protection source.
- [ ] **Nontargeting copy selection:** `Mirrormade`, `Copy Enchantment`, `Clever Impersonator` and similar 'enter as a copy' replacement effects can select shrouded objects if otherwise eligible, because selection does not target. Don't apply targeting restrictions to these effects.
- [ ] **Court's monarch branches:** If controller is monarch when Court's upkeep ability resolves, create a token copy of the targeted artifact/enchantment under that player's control; otherwise Court becomes a copy of that permanent **except it retains the upkeep ability**. The target is chosen when the triggered ability goes on the stack; check target legality again on resolution. `Up to one` allows zero targets, and Court says `other` so cannot target itself.
- [ ] **Copy target scoring:** Compare legal friendly vs enemy targets, copied static protection/taxes, ETB value (if entering as token), permanents with harmful static effects, risk of losing Court's original characteristics when not monarch, and the protection source's own vulnerability. Prefer beneficial legal targets, not simply strongest opposing permanent.
- [ ] **Regression tests:** Both Sterling Grove and Greater Auramancy on AI board; Replication cannot target protected enchantments but can target unshrouded own artifact/creature; Court can target opponent's unprotected artifact/enchantment but not an opponent's hexproof/shrouded permanent; Court can target AI-owned hexproof permanent; Court monarch/non-monarch outcomes; zero-target choice; nontargeting enter-as-copy bypasses shroud; two Privileged Positions protect each other while still permitting friendly targeted copying.

**Status:** requirements only; no AI implementation or behavioral tests claimed.

### Multiplayer copy targeting: protection on any battlefield (planned)

- [ ] Evaluate **all players'** protection-granting permanents and effects when identifying legal copy targets; do not special-case the AI's own board. Resolve actual controller, affected objects, targeting player, and whether the effect grants shroud, hexproof, ward, or another restriction.
- [ ] `Sterling Grove` / `Greater Auramancy` on an opponent's battlefield can give that opponent's other enchantments shroud (and protect each other where applicable); Court of Vantress cannot target shrouded enchantments regardless of who controls Court. Opposing `Privileged Position` grants that opponent's other permanents hexproof from the AI's targeting, while that opponent may still target their own hexproof permanents.
- [ ] Evaluate overlapping protection across multiple players, including controller changes and removal of a protection source; recompute legal targets before choosing and again on resolution. Respect `other` and `you control` restrictions independently of protection.
- [ ] Distinguish **ward** from outright target prohibition: legal targeting may trigger ward, and the AI should assess the actual ward payment/countering outcome. Nontargeting enter-as-copy effects may choose otherwise eligible shrouded or hexproof permanents.
- [ ] Add multiplayer regression cases with protective enchantments controlled by AI, opponent A, and opponent B; Court targeting opponent B while A's enchantments are shrouded; opposing hexproof; ward with/without payment; changed control and protection removal.

**Status:** multiplayer generalization noted; implementation/tests pending.

## Phase 2D — expanded threat-classifier regression (Windows verified 2026-12-24)

- **PASS:** User ran `INSTALL-TEST.bat DRY-RUN`, `APPLY`, and `TEST` from `Proliferate-Phase2D-Expanded-Tests`. Maven/TestNG reported **9 tests, 0 failures, 0 errors, 0 skipped** (4 classifier scenarios + 5 existing illegal-target tests), **6/6 reactor modules BUILD SUCCESS**, 0 Checkstyle violations, total 36.383 seconds.
- Tested source workspace: `D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main\engine\forge`. Installed `D:\Proliferate` unchanged. Source test file `forge-gui-desktop/src/test/java/forge/ai/Phase2DThreatClassifierTest.java`; backup in expanded-test package folder.
- Coverage reported: own/opponent harmless Giant Growth, lethal Lightning Bolt and Dismember; plus existing illegal-target casting tests. **This is focused test coverage, not proof of all defensive decisions or production readiness.** Further verify stack-response choices, mass -X/-X, destroy vs exile, indestructible, hexproof/shroud and blink/counterspell decisions.
- Expanded Java test source and installer are currently in the user's local Windows workspace; **not asserted committed to GitHub**. Next step: review exact test implementation and relevant AI diff before promoting code. 

### Phase 2D boundary regression — Windows run 2026-12-24

- **PASS:** `Proliferate-Phase2D-Boundary-Tests` DRY-RUN / APPLY / TEST. TestNG **12 tests, 0 failures, 0 errors, 0 skipped**, 6/6 Maven modules **BUILD SUCCESS**, zero Checkstyle violations, total 40.935s. Adds 3 boundary tests to prior 9-test baseline.
- **Caveat / action:** Test console emitted `Lightning Bolt (2): A spell - [Couldn't add to stack, failed to target][[]]`. Review test setup and assert the intended spell is legally on the stack before claiming lethal-damage prediction is fully validated. Current test helper directly calls `ability.getTargets().add(target); game.getStack().add(ability)`; strengthen setup/assertions before promoting source changes.
- **Next batch:** Combine 2D/2E (threat detection and board wipes) with valid-stack assertions; then 2F (counter/protection/blink) and 2G (multiplayer), keeping Windows BAT backup/rollback and installed game separate.

### Phase 2D+2E combined batch 1 — Hotfix 1 (2026-12-24)

- Windows `DRY-RUN`, `APPLY`, `TEST`: **14/14 focused tests passed**, 0 failures/errors/skips; **6/6 Forge modules BUILD SUCCESS**, 0 Checkstyle violations; **34.215 seconds** total.
- Original batch failed test compilation because `Iterable<GameEntity>` has no `.contains(Card)`; Hotfix 1 corrected it and compiled.
- `ROLLBACK` attempted from the new Hotfix 1 folder before applying it reported `No saved rollback state`; no production rollback was performed. Hotfix 1 APPLY subsequently created its own backup.
- **Unresolved:** console still says `Lightning Bolt (2): A spell - [Couldn't add to stack, failed to target][[]]` despite green tests. Review validity of targeted spell fixture and stack state; passing test suite alone does not establish all in-game defensive behavior. The package changes test source, not production AI logic.
- **Next:** actual source-level 2D/2E fixes with focused legal-target/board-wipe regression and backup/rollback; avoid pushing unverified Java.

### Phase 2D+2E source batch 1 — Windows result 2026-12-24

- `Proliferate-Phase2DE-Source-Batch1` **DRY-RUN and APPLY succeeded**. Installer applied `ComputerUtil.java` production AI change plus `Phase2DThreatClassifierTest.java` to source checkout (not installed game).
- `TEST`: **14 tests passed**, 0 failures/errors/skips; 6/6 Maven modules **BUILD SUCCESS**; 0 Checkstyle violations; **35.573s** total.
- This verifies compilation and focused regression only; it does **not** yet establish end-to-end gameplay behavior or prove the negative-toughness decision is correct in all board states.
- **Open test fixture concern:** `Lightning Bolt (2): A spell - [Couldn't add to stack, failed to target][[]]` still appears in console. Ensure targeted spell is legally on stack and correctly linked to target, and add direct behavioral assertions before declaring 2D/2E complete.
- Java source has not been pushed to GitHub pending review and more specific regression evidence.

### Phase 2D+2E negative-toughness regression (2026-12-24)

- Windows `DRY-RUN`, `APPLY`, `TEST` succeeded for test-only package; previous `ComputerUtil.java` source patch remains in place.
- Added Dismember scenarios vs indestructible Darksteel Myr and 4-toughness Serra Angel. **16/16 focused tests passed**, 0 failures/errors/skips; **6/6 Maven modules BUILD SUCCESS**; 0 Checkstyle violations; **36.125s**.
- **Open issue:** console still prints `Lightning Bolt (2): A spell - [Couldn't add to stack, failed to target][[]]`. Investigate test setup and require valid stack state; green suite does not prove every intended interaction is exercised.
- Next: legal-target fixture correction and targeted defensive AI regression before extending to exile/protection.

### Phase 2E ChangeZoneAll fix — Windows regression PASS (2026-12-24)

- Candidate `Proliferate-Phase2E-ChangeZoneAll-Fix-r2` successfully passed `DRY-RUN`, `APPLY`, and `TEST` in development workspace.
- Fix expands `ComputerUtil.predictThreatenedObjects()` to account for battlefield-wide `ChangeZoneAll` effects using `ChangeType`, enabling Final Judgment exile threat recognition against ordinary and indestructible creatures.
- Windows Maven: **19 tests, 0 failures, 0 errors, 0 skipped; 6/6 modules BUILD SUCCESS; 0 Checkstyle violations; 36.556 seconds**.
- Remaining caveat: `Lightning Bolt (2): A spell - [Couldn't add to stack, failed to target][[]]` still emitted. Fix targeting fixture and verify meaningful threat evaluation before declaring broader counterspell/survival behavior complete.
- Production source remains development-only; no change to installed `D:\Proliferate`.

### Phase 2F targeting warning isolation — PASS (2026-12-24)

- Read-only Windows isolation runner r2: `Phase2DThreatClassifierTest` **14/14 PASS**, no targeting warnings; `AiIllegalTargetCastTest` **5/5 PASS**, one Lightning Bolt targeting warning; both Maven runs **BUILD SUCCESS**.
- Warning is isolated to the intentional-illegal-target test class, not the threat classifier. Treat as consistent with expected rejection, pending inspection of the precise assertion/log if needed; do not classify as a production bug without further evidence.
- Next: promote validated Phase 2E Java change and tests; implement defensive-response choice tests (counterspell/blink/protection/survival) incrementally.

### Phase 2G board-wipe discrimination — Windows regression PASS (2026-12-24)

- `Proliferate-Phase2G-Boardwipe-Discrimination-Tests`: DRY-RUN, APPLY, TEST succeeded in development workspace.
- Added test-only noncreature safety regressions: Final Judgment and Wrath of God must not classify Sol Ring as threatened.
- Focused `Phase2DThreatClassifierTest`: **16 tests, 0 failures, 0 errors, 0 skipped**; six Maven modules **BUILD SUCCESS**; **0 Checkstyle violations**; 34.759 seconds.
- No production code changes in this package; this validates threat discrimination, not yet defensive response selection or full-game behavior.
- Next: test counterspell/blink/protection response choice against real legal stack scenarios.

### Phase 2H defensive AI baseline — Windows regression PASS (2026-12-24)

- Read-only `Proliferate-Phase2H-Defense-Baseline` DRY-RUN and TEST succeeded on Windows PowerShell 5.1.
- Five focused suites passed: Phase2DThreatClassifierTest **16**, AiIllegalTargetCastTest **5**, FlatMonteCarloCounterWallTest **5**, CountersProliferateAiTest **4**, CountersPutAiTest **1**; **31/31 total**, all Maven BUILD SUCCESS.
- Lightning Bolt failed-to-target warning appears only in AiIllegalTargetCastTest, consistent with prior isolation.
- No production Java or installed game changes; baseline does **not** establish defensive-choice quality.
- Next: explicit legal-stack response-selection tests covering counter, blink, protection, and survival; verify choices before promoting code.

### Phase 2I counterspell decision probe — in preparation (2026-12-24)

- Baseline source review: `CounterAi.worth()` recognizes targeted lethal player damage, but `checkApiLogic()` also applies CMC/chance gates before SmartAi worth comparisons. We need a direct regression to establish whether low-cost lethal threats are countered reliably.
- Plan: isolate a legal targeted Lightning Bolt against the AI at lethal versus nonlethal life totals; verify actual `CounterAi` choice before changing production behavior. Do not claim fix until Windows tests pass.

### Phase 2I lethal counter probe — PASS; consolidated Phase 2G (2026-12-24)

- Windows DRY-RUN and APPLY succeeded for test-only probe; TEST: `Phase2ILethalCounterProbeTest` **2 tests, 0 failures/errors/skips**, Maven **BUILD SUCCESS**, exit 0 (7.756s tests).
- Validates lethal-target threat evaluation probes, **not** actual counterspell casting or overall defensive response choice.
- Consolidated roadmap: **2F Threat Validation** (former 2F+2G; complete); **2G Intelligent Defense** (former 2H–2K; in progress); **2H Final Integration** (former 2L; pending).
- Do not promote unverified behavioral claims. Installed game unchanged.

### Phase 2G emergency counter production source patch — focused Windows PASS (2026-12-24)

- `Proliferate-Phase2G-Emergency-Counter-Fix`: DRY-RUN exact baseline match; APPLY completed for `CounterAi.java` and one test in development checkout; installed `D:\Proliferate` unchanged.
- TEST: **25 tests run, 0 failures, 0 errors, 0 skipped**, Maven **BUILD SUCCESS**, exit 0, test suite 5.324s.
- Patch aims to bypass ordinary counterspell chance/CMC gates for immediate lethal threats while retaining legality checks.
- This verifies focused compilation/regressions, **not yet actual live-stack counterspell selection or casting**. Java source is applied locally but has not been independently promoted to GitHub.
- Next: add a live-stack behavioral test and review exact production source before committing.

### Phase 2 final audit r2 — Windows focused regression PASS (2026-12-24)

- DRY-RUN successful; AUDIT completed and wrote reports under `Proliferate-Phase2-Final-Audit-r2/reports/20261224-150110`.
- TEST generated fresh audit reports under `reports/20261224-150243` and completed **35 tests, 0 failures, 0 errors, 0 skipped**, Maven **BUILD SUCCESS**, exit 0 (TestSuite 5.591s).
- Git change report/manifest contents have not yet been supplied for review; cannot assert complete source inventory or GitHub release readiness.
- Remaining release gates: review GIT-CHANGES and checksums, collect all modified nested Forge files, verify actual defensive-response behavior, publish tested source plus documentation, and reproduce integration checkout for Smiles.

### Phase 2 compact Forge source export — reviewed (2026-12-24)

- User supplied `Phase2-Changed-Source.zip`, `INCLUDED-FILES.csv`, `EXCLUDED-REVIEW.csv`, `SUMMARY.txt`, based on Forge Git HEAD `50b6a8fa93451e515a292cabe90690a4a1dbe299`.
- Archive contains **185 files** (170 tracked changes, 15 untracked additions); **all 185 SHA-256 checksums match**. Compressed size 921,371 bytes.
- Exclusions: 15,138 entries under `forge-run` (resource/runtime tree; dependency review needed) and two `GameAction.java.before-*` backups. Do not blindly commit runtime resources or backups.
- Includes modified `CounterAi.java`, `ComputerUtil.java`, combat controllers, game-rule source and focused Phase 2 tests. Export covers **nested Forge only**; changes in outer `Proliferate-main` remain to be inventoried separately.
- Not yet an integration-ready release: need upstream-diff attribution, review changes and resource dependencies, verify real defensive decisions, package outer-app changes, build reproducibility and integration docs before tagging/publishing.
