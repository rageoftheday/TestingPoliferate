# Commander bracket awareness and policy refresh

Status: planned, source audit verified December 23, 2026. No gameplay or updater changes yet.

## Authoritative policy

Wizards' October 2025 infographic is historical. The current policy inspected is [December 14, 2026 bracket update](https://magic.wizards.com/en/news/announcements/commander-brackets-beta-update-december-14-2026); [Commander format page](https://magic.wizards.com/en/formats/commander) and [ban/unban announcement](https://magic.wizards.com/en/news/announcements/commander-banned-and-restricted-december-14-2026) are separate official sources.

| Bracket | Name | Game Changer cap | Permanent Fast Mana Game Changer cap | Intended two-card game-ending/lock/infinite combos | Multiple extra turns intended | Mass land denial | Expected setup turns (not a game rule) |
|---|---|---|---|---|---|---|---|
| 1 | Exhibition | 0 | 0 | Avoid | Avoid | Avoid | ~9 |
| 2 | Battlecruiser | 0 | 0 | Avoid | Avoid | Avoid | ~8 |
| 3 | Clash | 3 | 0 | Avoid | Avoid | Avoid | ~7 |
| 4 | High-Power | 6 | 3 | Allowed | Allowed | Avoid | ~5 |
| 5 | Unlimited | No additional cap | No additional cap | Allowed | Allowed | Allowed | Any turn |

Banned list and normal format legality still apply. Table agreements and player intent matter; cEDH is within B5 but not synonymous with it. No scripted passing until a turn number; opponent-owned and accidental interactions are not automatically prohibited. Sol Ring is not a Game Changer.

## What 0.3.4 already does
Verified from source archive bf63ce768c43071185aea5b60a471f496470aea0:
- bridge/web/app/data/commander-brackets.json: policy version 3, rules date 2026-12-14, 59 Game Changer names, 12 Permanent Fast Mana names (all subset of Game Changers); 5 brackets, next review recorded 2027-03-08.
- BracketAnalyzer.java hardcodes the December limits and estimates the lowest qualifying bracket 2-5; B1 is thematic intent, not automatically assigned.
- OptimizerPlan.java uses those limits for deck upgrade/downgrade suggestions.
- ValuePack.java refreshList uses Scryfall for Game Changer names only. BracketAnalyzer.Data.withGameChangers retains existing fastMana list, so a category-only change or new fast-mana GC may not be represented. Refresh labels changed list with fetch date; actual effective policy date should remain distinct. Names-only refresh is not full rules refresh.
- ValuePack precon selection searches neighboring bracket distances if exact pool is too small; inspect behavior against requested table expectations and expose fallback explicitly.
- ValuePackTests.bracketsDec2026 contains regression assertions for current limits. Java suite not executed here.

## Planned implementation

- [ ] Separate official policy from estimated power and format legality. Versioned typed policy data, source/effective date, fetch/check time, category assignments and semantic constraints; no independent hardcoded duplicate caps.
- [ ] Detect official announcements and scheduled check-ins with conditional requests, periodic background check or check-on-launch, manual Refresh. Scryfall is cross-check for names, not authority for categories or rules. Do not let an LLM silently convert unreviewed article text into live rules.
- [ ] Produce reviewable candidate diff (added/removed/reclassified cards, new bracket definitions, bans/unbans, changed constraints); maintainer review before activation for semantic changes; validate schema and card IDs, category membership, policy version, known invariants; atomically retain last verified policy and rollback. Keep offline operation and stale-warning.
- [ ] Pin policy + combo catalog + engine revision per session; never change ongoing matches or benchmark definitions midgame. Recompute cached deck assessments, precon classifications and optimizer after policy change. No automatic deck edits.
- [ ] Share policy with AI deck selection, deck construction, tutors/strategy, simulation and reporting; label estimates and uncertainty. AI should play competently at every bracket—different strategies/decks and intent, not deliberate illegal or bad moves. User may opt into house rules or unrestricted play; warn explicitly on mismatch/fallback, never secretly handicap.
- [ ] Learn performance signals separately (goldfish and interactive win turn distributions, interaction, consistency, danger, resource acceleration, combo availability) from opted-in public/own information; don't redefine Wizards policy based on learned metrics. Distinguish theoretical legal line, planned intent and actual play. B1 theme and B5 cEDH intent require user context.
- [ ] Test: category-only change with unchanged GC names, addition/removal, GC fast-mana limits (0/3/4), GC counts (0/3/4/6/7), Sol Ring exception, land denial, extra-turn recurrence and intentionally included two-card combo, stolen/accidental interactions, stale/offline/incomplete update, cache invalidation, rollback, exact-bracket precon selection, no change to active match, separate history for old rules.
- [ ] Use actual Forge legal action validation and maintained combo knowledge base; old or unsupported cards reported separately. Test paired benchmark results by policy version, format, chosen bracket and archetype.

Implementation priority: policy awareness and validation before live automated AI changes; reuse existing source rather than introduce a rival bracket analyzer. Keep D:\Poliferate untouched.
