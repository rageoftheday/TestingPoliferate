# Phase 3 X mana reducer verification — 2026-12-26

## Scope

No production cost or AI code was changed. The two new real Forge gameplay fixtures in `Phase3XCostReducerTest.java` exercise the existing mana/payment path in the pinned reconstructed Phase 3 runtime.

- `xSpellReducerAndTaxMatchActualPaidManaAndDraw`: Pull from Tomorrow at X=3 requires five mana before any applicable discount; opponent-owned Sapphire Medallion and own Training Grounds do not reduce it. An own Sapphire Medallion reduces to four, an opposing Sphere of Resistance restores five. Prediction does not tap lands, actual payment consumes five lands including two blue sources, stack retains X=3, resolution draws three and discards one.
- `doubleXCreatureAbilityReducerPreservesColorAndMonstrosityValue`: Hydra Broodmaster XXG at X=2 costs five before own Training Grounds; opponent-owned reducer, spell-cost reducer and spell-only tax do not change it. Own Training Grounds reduces generic cost by two to three, preserves green pip, actual payment consumes three sources, stack retains X=2, resolution puts two counters and creates two 2/2 Hydra tokens.

## Verified evidence

- [Combined run 51989330819](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51989330819), revision `0afa2e6c38e9cc3f78c8af0c3daeb0ac2eb8bce9`, passed. Desktop TestSuite XML 2,694 tests, 0 failures, 0 errors, 12 skipped entries (11 unique skip identities); Forge game and GUI suites 23 and 27 tests, respectively, 0 failures/errors/skips. All three Untap cases, 35 inherited targeted cases and both new named fixtures passed.
- [Raw report artifact 17928251637](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51989330819/artifacts/17928251637), SHA-256 `b27a64faa151ae52919486e223e6b19f7e3ca5d01a992eb4390989f79e456828`.
- [Tested source audit 17928356416](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51989330819/artifacts/17928356416), SHA-256 `24e3fa6c128c2a56ca6fa2787396ab9a48dda1bad7540238eb252473b7e3e0be`; independently verified 203 source files, zero deletions, 185 checked archived manifest paths.
- Runtime tested is identical to development commit `c772fc2736560c67113d8eebd8da7bb33d15a32a` (branch differs only in handoff docs and new fixture/workflow gate). Post-merge [combined 51989458935](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51989458935) and [paired 51989458966](https://github.com/rageoftheday/TestingPoliferate/actions/runs/51989458966) passed for that runtime. Raw post-merge paired artifact 17928947087 SHA-256 `3809b9b9cff9251de6d1d97198dcd9125bcf888033fb222fd18503bb1a514cfe`: 16 matches (15 natural, one turn-cap), 48 seat rows, 1,937 events, zero critical warnings/simulation diagnostic lines; Commander P3 4W/10L/2 censored vs P2 3W/11L/2 censored, Constructed both 4W/4L. Exploratory, not superiority evidence.

## Limits

These fixtures explicitly set the intended X and verify exact eligibility, payment and resolution, not the AI's ability to choose strategically optimal X, every reducer or variable mana mechanic. No change to the overall acceptance count, no installed game or Smiles target-app certification. Earlier Garruk dynamic resolution-only X warnings are a different category.
