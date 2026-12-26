# Phase 3 paired-match validation — 2026-12-26

Validated commit: `e41fe2a431282f503014db892d9a2c3a8681df74`.

- Forge regression: https://github.com/rageoftheday/TestingPoliferate/actions/runs/51894285384 — success, 2,661 tests, 0 failures, 0 errors, 11 skipped.
- Paired live matches: https://github.com/rageoftheday/TestingPoliferate/actions/runs/51894285337 — success; one Maven test, 0 failures/errors.
- Horizon scorer: https://github.com/rageoftheday/TestingPoliferate/actions/runs/51894285344 — success.

## Paired-match diagnostic counts

| Category | Count |
| --- | ---: |
| Missing activator preview | 0 |
| Inherited confirmAction | 0 |
| Monte Carlo fallback | 0 |
| Game copier mapping | 0 |
| Invalid attack declaration | 3 |
| Missing mana or color | 1 |

The three invalid attack declarations involve Kangee's Lieutenant. Forge's AiController.java catches an invalid declaration after removeUnpayableAttackers, removes this player's attackers, tries the attack constraints' legal attackers, and falls back to heuristic declaration if necessary. Investigate the attack constraints and defender choice before changing this behavior. The diagnostic is not evidence that Kangee's Lieutenant has an incorrect card script.

The `hidden has neither ManaCost nor Color` message remains to be traced to its emitting code path; do not assign an Oracle correction without evidence.

## Remaining acceptance work

1. Add a reproducible Kangee's Lieutenant attack-constraint test, with the selected defenders, taxes, mandatory attackers and current phase.
2. Identify the hidden-card diagnostic source and whether it represents a legitimate face-down/hidden-information state.
3. Re-run paired Commander and Constructed games with zero unexpected errors. No diagnostic suppression.
4. Compare the current Cockatrice XML Oracle entries against Forge card scripts before modifying any card definitions. The GitHub connector cannot fetch the entire ~68 MB XML file in one response.

The alternative-cost stack spell mapping fix passed this CI sample; this is not proof that all possible stack states are handled.
