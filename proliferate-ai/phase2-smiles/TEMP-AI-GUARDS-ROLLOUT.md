# Phase 2 temporary AI casting guards — staged rollout

Status: **source rollout ready for integration testing; not production gameplay certified**.

## Scope

Only `forge-ai/src/main/java/forge/ai/AiController.java` is modified by `apply_phantom_steed_ai_guard.py`, after reconstructing the verified Phase 2 Forge overlay.

- Proliferate AI does not voluntarily cast **Nature's Revolt**.
- Proliferate AI does not cast **Phantom Steed** unless it controls another creature that is not also a land.
- Human players, scripted gameplay, card legality, mandatory triggers, and the Forge rules engine are unchanged.
- These restrictions do **not** stop Nature's Revolt entering via another effect, or Phantom Steed being cast by a human. They are temporary strategy restrictions.

## Verification

- [Source archive integrity](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51714802142): PASS.
- [AI guard source assertions and Forge AI compilation](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51715734976): PASS.
- [Untap regression comparison](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51715033854): baseline 3/3 PASS; Phase 2 1/3 PASS, **2 failures**. This is not resolved by AI-only guards.
- **Not yet verified:** dedicated AI decision gameplay tests, full Forge suite, Proliferate bridge suite, multiplayer Commander acceptance.

## Integration / rollback

Use an isolated checkout of Forge pinned to `50b6a8fa93451e515a292cabe90690a4a1dbe299`. Reconstruct the 185-file overlay and copy into that checkout. From this folder:

```bat
ROLL-OUT-TEMP-AI-GUARDS.bat DRY-RUN "C:\work\forge-phase2"
ROLL-OUT-TEMP-AI-GUARDS.bat APPLY "C:\work\forge-phase2"
ROLL-OUT-TEMP-AI-GUARDS.bat ROLLBACK "C:\work\forge-phase2"
```

APPLY saves `AiController.java.pre-phase2-ai-guards.bak`, refuses to overwrite an existing backup, and restores the original on patch failure. Do not apply to the production installation. The Python script refuses to patch the same source twice.

After APPLY, build using Java 17 and Maven 3.9.x:

```sh
mvn -B -ntp -pl forge-ai -am -DskipTests compile
```

The temporary guards are **not a replacement for the existing failing untap regression**. Keep that regression visible until the root cause is repaired, then remove both restrictions after gameplay validation.

## Handoff decision

Smiles can review or integrate the guards in a staging source branch now. **Do not label the entire Phase 2 AI as production certified or ship a final binary** until the remaining regression and gameplay gates pass.
