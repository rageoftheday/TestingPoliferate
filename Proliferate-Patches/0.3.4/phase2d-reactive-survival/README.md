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
