# Missing activator warning: source diagnosis and safe remediation

## Reproduced in pinned Forge source
At Forge commit `50b6a8fa93451e515a292cabe90690a4a1dbe299`,
`forge-game/src/main/java/forge/game/spellability/SpellAbilityCondition.java`
has this branch in `areMet(SpellAbility sa)`:

```java
Player activator = sa.getActivatingPlayer();
if (activator == null) {
    activator = sa.getHostCard().getController();
    System.out.println(sa.getHostCard().getName()
            + " Did not have activator set in SpellAbility_Condition.checkConditions()");
}
```

This executes during condition checks, including ordinary ability preview. The user's `Swamp` example is consistent with an ordinary mana-ability condition check. It does **not** by itself prove a failed action.

## Safe fix proposal
- Keep the controller fallback for preview-only condition evaluation. Do not mutate `sa.setActivatingPlayer()` from a predicate: that could incorrectly persist a controller as activator, particularly for copied, stolen or triggered abilities.
- Remove the unconditional `System.out.println` in the preview fallback **only after** confirming the intended caller contract.
- Add a separate diagnostic at actual activation/cast/stack-resolution boundaries where an activating player is mandatory. Prefer a structured logger with ability/source identifiers, and a strict test gate.
- Test Swamp basic mana activation, activated abilities with conditions, triggers, copied/stolen permanents, free casts, game-copy simulations, and multiplayer seat/controller changes.
- Ensure the baseline Forge version and integration overlay are pinned; no upstream source modification without reproducible tests.

## Status
Diagnosis verified against upstream pinned source. **Not fixed in the live AI or CI-certified.** This note exists to preserve the investigation across chats.

The user's card and token XML exports provide additional test fixture data but are not the source of the warning. See `../token-reference/`.
