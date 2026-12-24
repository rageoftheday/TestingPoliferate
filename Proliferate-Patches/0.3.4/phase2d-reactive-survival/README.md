# Proliferate 0.3.4 — Phase 2D: reactive survival AI

**Status:** implementation investigation started; no gameplay patch or passing Phase 2D test is claimed.

## Source audit (from the user-supplied Proliferate-main source archive)

Primary entry point: `engine/patches/forge-ai/src/main/java/forge/ai/AiController.java`, method `getSpellAbilityToPlay()`.

Observed current flow:
1. Reads top stack ability via `game.getStack().peekAbility()`.
2. Treats own stack objects specially; some combo-specific responses already exist.
3. If stack nonempty, calls `chooseCounterSpell(getPlayableCounters(cards))`, returning a heuristic counter immediately when reactive Monte Carlo is disabled.
4. Otherwise collects spell abilities and evaluates normal candidates.

**Gap to investigate:** A dedicated threat-aware response evaluation before the normal action selection is not evident at this entry point. Do not assume no other protective behavior exists; inspect `SpellAbilityAi`, ability handlers, reactive Monte Carlo, and `ComputerUtilAbility` before modifying.

## First implementation slice — effect-aware threat recognition

- [ ] Trace stack objects and resolving effect/sub-abilities for mass -X/-X, destroy, exile, bounce, sacrifice and targeted control change.
- [ ] Determine affected AI permanents and value of predicted losses, without assuming all opposing spells are hostile.
- [ ] Enumerate legal, affordable, timely responses; respect priority, targets, alternative costs, convoke and split second.
- [ ] Distinguish protection mechanisms: indestructible vs destroy/damage, phasing vs most wipes, delayed blink vs immediate blink, target invalidation vs untargeted effects.
- [ ] Compare protecting, countering and passing, including card/mana opportunity cost and multiplayer outcomes.
- [ ] Integrate with existing counterspell/Monte Carlo decisions without bypassing legality checks or causing repeat-cast loops.

## Mandatory regression matrix

| Threat | Response | Expected decision constraint |
| --- | --- | --- |
| Toxic Deluge (-X/-X) | Heroic Intervention | Does not preserve zero-toughness creatures by indestructible alone |
| Toxic Deluge | Teferi's Protection | Phasing can protect affected permanents |
| Toxic Deluge | Eerie Interlude | Delayed return can preserve eligible nontoken creatures |
| Toxic Deluge | Momentary Blink | Immediate return alone does not protect from subsequent -X/-X resolution |
| Wrath of God | Heroic Intervention | Indestructible can preserve eligible creatures from destroy |
| Farewell (creatures mode) | Heroic Intervention | Indestructible cannot prevent exile |
| Agent of Treachery targeted ETB | Momentary Blink on targeted creature | New object invalidates original target when legally blinked before resolution |
| Agent of Treachery | Ward gained after targeting | Does not retroactively trigger ward |
| Opponent's harmless spell | Premium protection | Passing may be optimal |
| Hostile spell with split second | Ordinary instant response | Must obey split-second timing restriction |

These are behavioral requirements, **not** evidence that cards are implemented or tests have passed.

## Development safeguards

Keep `D:\Proliferate` untouched. Source workspace is `D:\Poliferate-Patches\0.3.4`. Before source edits, capture exact current `AiController.java` and response handlers from the locally modified Forge tree; the archived source may predate Phase 2C overlays. Any patch package must include a Windows BAT launcher, DRY-RUN/APPLY/TEST/ROLLBACK, backup verification and README. Do not promote untested source.

## Verified source inspection — user-uploaded current Java (2026-12-24)

The two copies of each uploaded file match. The three unique files are `AiController.java`, `ComputerUtilAbility.java`, and `SpellAbilityAi.java`.

- `AiController.getSpellAbilityToPlay()`: stack top is read, own-combo reactions are handled, and `reactiveMonteCarloMode(mustRespond)` is evaluated. When the stack is nonempty, `chooseCounterSpell(getPlayableCounters(cards))` is immediately returned if nonnull and reactive mode is null. When reactive mode is available, the counter is passed as one candidate to `chooseReactively`.
- `reactiveMonteCarloMode` refuses stack-ability cases (requires all objects on the stack to be spells). Thus targeted triggered theft such as Agent of Treachery's ETB cannot rely on this rollout pathway.
- `ComputerUtilAbility.getAvailableCards` includes hand, graveyard, top library cards, command, exile and battlefield; `getSpellAbilities` delegates to each card's `getAllPossibleAbilities`; `getOriginalAndAltCostAbilities` expands alternative/optional costs.
- `SpellAbilityAi.canPlayWithSubs` and `canPlayWithoutRestrict` perform API-specific willingness, phase, costs, conditions and sub-ability checks. Generic prioritization must not override these legality checks.
- `AiController.canPlayAndPayForFace` additionally checks affordability, targeting, timing and side effects. Preserve this pipeline.

**Implementation design:** Build a narrow effect-aware classifier for stack threats first, then add response-effect compatibility checks in the relevant API handlers. Only after a passing regression test should the heuristic early counter return be modified. Avoid speculative API enum names or pretending that a generic indestructible response handles -X/-X/exile. The uploaded files alone do not show all specialized `ProtectAi`, `ChangeZoneAi`, `PumpAi`, `CounterAi` and effect implementations; inspect these before behavioral modifications.

## Specialized handler audit — current user uploads

Received `ProtectAi.java`, `ChangeZoneAi.java`, `ChangeZoneAiTest.java`, `PumpAiBase.java`, `PumpAi.java`, `CounterAi.java`, `CounterAiCategory.java`, and a duplicate `CounterAi (1).java` (byte-identical to `CounterAi.java`). The `CounterAiCategory` enum is in `forge.game.card`, not the stack-countering AI.

- `ProtectAi.getProtectCreatures` uses `ComputerUtil.predictThreatenedObjects` and combat forecasts; `protectTgtAI` filters targets. Protection from a color is not equivalent to indestructible, and neither handles generic -X/-X.
- `ChangeZoneAi.knownOriginCanPlayAI` already implements defensive blink/bounce and integrates `SmartBlink.saves`, `SmartBlink.addThreatened`, `SmartBlink.choose`, and `ComputerUtil.predictThreatenedObjects`. Reuse and refine this rather than adding a competing blink picker.
- `PumpAi` and `PumpAiBase` have defensive keyword/toughness heuristics and phase gating; need to audit specific indestructible and toughness effects against wipe categories.
- `CounterAi.checkApiLogic` targets the top stack object and evaluates counterability, costs, targets, and profile thresholds. Its early heuristics can still be bypassed by `AiController` early counter return; retain target legality and unless-cost checks.
- `ChangeZoneAiTest` has existing test coverage for X-target bounce and graveyard retrieval; extend tests without modifying existing assertions.

**Next coding slice:** instrument threat/effect classification and response compatibility using these existing handlers. First add targeted tests showing (a) immediate blink does not save a creature from a subsequent global -X/-X resolution, (b) delayed blink does, (c) indestructible is not effective against -X/-X or exile, (d) countering targeted ETB theft is legal only for counter-ability effects. Avoid speculative source modifications before building in the matching full Forge tree. No Phase 2D build or gameplay test has passed yet.

## AI source collection audit — ai.zip (2026-12-24)

The user supplied a 48-entry selected `ai/` source archive (not the full Forge build). It includes `ComputerUtil.java`, `SmartBlink.java`, `SmartAi.java`, `SmartTiming.java`, `AiController.java`, combat controllers, and 25 ability-handler files. The archive has no Maven POM or full engine.

**Concrete implementation issue found:** In `ComputerUtil.predictThreatenedObjects(...)`, the -toughness threat branch is guarded by

```java
(threatApi == ApiType.Pump || threatApi == ApiType.PumpAll && topStack.isCurse())
```

Because `&&` binds tighter than `||`, any `ApiType.Pump` ability enters the branch even when it is not a curse. The first corrective candidate is:

```java
((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll) && topStack.isCurse())
```

This is a narrow classification fix, not a complete -X/-X solution. Add a regression proving friendly positive-toughness pumps are not classified as threats and a negative-toughness curse still is; compile and run tests before promoting. Note the existing threat-prediction branch has other mechanics-specific assumptions that require tests.

**Existing functionality:** `SmartBlink.saves` rejects immediate blink for untargeted stack threats but permits delayed return or invalidating a target; `SmartBlink.addThreatened` uses `ComputerUtil.predictThreatenedObjects`. The core classifier therefore directly affects defensive blink decisions. `AiController` still has an early counterspell return when reactive simulation is unavailable.

**Status:** code audit only. No gameplay source edits applied or tested in this commit.
