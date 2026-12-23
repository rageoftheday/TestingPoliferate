# Proliferate AI knowledge expansion — 0.3.4

Spellweaver is paused. This is an independent contribution workspace for upstream Proliferate, not a released patch. Original Proliferate by Smiles; preserve all licensing and attribution. Source pin bf63ce768c43071185aea5b60a471f496470aea0; Forge pin 50b6a8fa93451e515a292cabe90690a4a1dbe299. Windows workspace D:\Poliferate-Patches\0.3.4; installed D:\Poliferate is untouched.

## Repository ownership and handoff

TestingPoliferate is the canonical workspace for contributions to the main Proliferate application, including AI development, shared fixes, testing and upstream contribution work. Use `rageoftheday/TestingPoliferate` branch `development/proliferate-ai-0.3.4` for this roadmap and development changes; keep verified patch releases separate from experimental branch work. `rageoftheday/Proliferate-Enhanced` is reserved for Alex's personal projects and experiments (including paused Spellweaver). Do not continue main-program development there. The prior roadmap copy was retained for history, but this repository is authoritative for future changes. Preserve original licensing and attribution.

## Current capability and gaps

Packaged lists: 68 general entries, 2172 bracket pair rows, 4 supplemental AI pair rows (raw rows, not unique or verified combos). Forge's simulation package has DeckPlan, ComboPlan, ComboCatalog, ComboAssembly, TutorPlan, ComboGuard and StormSolver. ComboPlan stores at most three primary plans; Commander pair entries feed assembly, but source comments explicitly distinguish these from general catalog evaluation and opponent threat detection. Tutor selection has separate plan and general catalog paths. Don't confuse catalog membership with ability to legally execute a line.

Read-only audit confirmed no entry containing Niko, Light of Hope or Rootpath Purifier in these lists. Deadeye Navigator appears in two general entries and seven bracket rows. Rootpath Purifier / Wheel of Sun and Moon / Fabled Passage has no full entry. These are coverage observations, not proof of broken gameplay or that the three-card interaction wins or loops by itself.

## First executable tool

From this folder with Python 3:

```powershell
.\CHECK-AI-CATALOG.bat "D:\Poliferate-Patches\0.3.4\Proliferate-0.3.4-windows.zip" --card "Niko, Light of Hope" --recipe "Rootpath Purifier|Wheel of Sun and Moon|Fabled Passage"
```

`python -m unittest -v` passed four unit tests here. Real uploaded Windows package parsed successfully. BAT execution on Windows is untested. No files are installed or changed; no rollback needed.

## Knowledge source and architecture

Commander Spellbook publishes a periodically updated bulk variant dataset, https://json.commanderspellbook.com/variants.json.gz ; prefer it over paging the API. Official docs https://spacecowmedia.github.io/commander-spellbook-backend/api.html describe the export, alias mapping, deck lookup and consumer guidelines. Proliferate already uses Spellbook for Deck Lab in OptimizerOnline.java. Verify data reuse/redistribution terms separately from software MIT license; credit and link upstream. No live data imported or external deck data sent in this change.

- [x] Confirm existing Forge combo architecture and actual packaged list coverage.
- [x] Add read-only catalog audit and regression tests.
- [ ] Implement opt-in bulk import to a versioned local cache, validate schema/checksum, normalize Oracle IDs and aliases, preserve quantities, prerequisites, zones, steps, effects and format legality, atomic refresh/rollback.
- [ ] Index all supported known variants by card and deck, distinguish infinite mana, damage, life, tokens, mill, locks, value engines, wins. Unknown/unmodeled prerequisites remain unverified.
- [ ] Represent candidate lines as typed requirements, legal actions, state conditions, resource deltas, and outcome. Simulate through Forge, including timing, targets, costs, replacement effects, disruption, available outlets and termination.
- [ ] Rank goals by reachability, mana, turn, protection, payoff, risk and opponent public information; choose tutors, mulligans, ramp, discard, alternate faces and protection accordingly. Don't simply enable every known combo as a WIN.
- [ ] Teach opponent interaction using only public state; improve counterspell timing, combat, taxes, mana reservation, removal, threat detection.
- [ ] Build focused reproducible scenarios for Niko Shard value, blink/ETB, landfall, tutors, storm, reanimation, control, token engines, modal cards and alternative win paths. Negative controls: missing resource/outlet, disrupted sequence, losing line, invalid targets.
- [ ] Fix known benchmark reporting defects and add configuration-safe paired tests; report completion, wins, latency and uncertainty. Test against current AI on held-out precons/custom decks before enabling any improvement.
- [ ] Add bounded search for previously uncatalogued interactions from Forge scripts and game states; no guarantee of exhaustive combinations. Start with deck-local two-/three-card candidates and typed effect chains, then broaden.
- [ ] Verify Java/Windows build and upstream review before release.

This does not yet alter AI decisions, import Spellbook, simulate games or validate any combo. Only the audit tool and its tests are implemented.

## Commander policy intelligence

See [Commander bracket awareness and policy refresh](COMMANDER-BRACKETS.md). 0.3.4 already includes December 2026 bracket limits and a names-only Game Changer refresh; future work must extend the existing analyzer to safely detect and review category/rule changes, version sessions and train bracket-appropriate strategy without artificial misplays.

## Card and ability intelligence

See [All-card and ability intelligence](CARD-UNDERSTANDING.md). A read-only packed-script inventory and tests now distinguish rules support, strategic eligibility and verification. The 2,425 AI-exclusion markers are investigation targets, not a list to indiscriminately enable.

## Whole-game strategic intelligence

See [Strategic intelligence roadmap](STRATEGIC-INTELLIGENCE.md) for priority, resource sequencing, mulligans, threat assessment, multiplayer, hidden-information boundaries, multi-turn planning, format adaptation and safe learning. Proposed requirements and scenarios; no Java implementation or gameplay verification yet.

## Phase 1 implementation — survival-aware blocks

See [phase-01-combat-survival](phase-01-combat-survival/README.md). Experimental Java source patch and six focused in-game cases registered through existing bridge test framework. Patch applicability and split/reverse application verified against the audited 0.3.4 ZIP; pinned Forge compilation, actual baseline/candidate gameplay outcomes, Windows launcher execution and full regression remain pending. No installation attempted. This phase does not yet implement the comprehensive contextual valuation engine.
