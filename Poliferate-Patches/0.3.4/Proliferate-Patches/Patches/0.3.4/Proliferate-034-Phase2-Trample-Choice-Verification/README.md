# Phase 2 trample choice verification (non-mutating)

Run `VERIFY-TRAMPLE-CHOICE.bat "D:\Poliferate-Patches\0.3.4\ai-survival-20261223-132011-f66e4bd5\Proliferate-main"`.

This checks that the *applied* source contains the exact reviewed trample-choice algorithm. It does not change files, rebuild, or validate the game behavior. Your earlier full regression reported only the known intermittent `lethalDoubtCost` failure.

## Actual gameplay acceptance scenarios (still required)
1. Defender at 4 life. Attacker is 8/8 with trample. Defender has legal untapped 1/1 and 5/5 creatures. The AI should block with the 5/5 (projected 3 trample damage) rather than the 1/1 (projected 7 damage).
2. Same board at 20 life: preserve the valuable 5/5 if taking damage is safe and there is no tactical reason to block.
3. Repeat with first strike, deathtouch, multiple attackers, menace, and a blocker that cannot legally block; no illegal blocks or false survival claims.

The comparator only runs once the AI enters its emergency chump-blocking branch. Passing the source check does not prove it reaches that branch. Do not merge to GitHub as a verified gameplay fix without the combat fixture.
