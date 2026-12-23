# Strategic intelligence — playing the whole game

Proposed roadmap extending [card and ability intelligence](CARD-UNDERSTANDING.md), [combo knowledge](README.md) and [Commander policy](COMMANDER-BRACKETS.md). Original Proliferate by Smiles; retain upstream licenses and credits. These are proposed capabilities and acceptance scenarios, not claims about absent features or reproduced bugs. Audit existing Forge and Proliferate handlers before implementing. No Java changes or gameplay tests in this documentation commit.

## P0 — Foundational decisions and correctness

- [ ] **Priority and stack:** use actual Forge phases/steps, active player vs priority holder, timing restrictions, stack order, resolution, triggers (including optional and simultaneous choices) and response windows. Evaluate acting now versus passing, passing with a nonempty stack, holding mana, and responding on opponents' turns. Respect mandatory decisions; do not skip a legal opportunity just because it is someone else's turn.
- [ ] **Mana and sequencing:** plan land drops, colored mana, flexible sources and when to fetch; reserve scarce colors; compare tap sequences, ramp first, cost reductions, draw before uncertain commitments, and main phase vs end step. Consider future turns, not merely maximizing mana spent. Validate actual payment and avoid unnecessary life/sacrifice costs.
- [ ] **Mulligans:** assess opening hands by playable mana, curve, fixing, interaction, commander/deck requirements, play/draw, format and mulligan rules. Evaluate cards to put back and do not use hidden library order.
- [ ] **Survival and combat:** reuse contextual permanent value and legal blocking requirements in CARD-UNDERSTANDING.md; detect own and opponents' credible lethal lines, threats other than life total and alternate win conditions; compare attacking, defending, removal, prevention and holding resources.
- [ ] **Decision trace and baseline:** identify legal actions, selected action/reason, paid cost, phase, relevant public threats and alternatives; repair benchmark reporting and establish known-good scenarios before changing default AI.

## P1 — Deck pilot and opponent intelligence

- [ ] **Deck identity and roles:** infer primary/secondary goals (aggro, control, tempo, combo, ramp, midrange, aristocrats, blink, landfall, tokens, reanimation, spellslinger, prison, mill and hybrids). Derive card roles dynamically, including commander and sideboard where applicable. Reassess plan as board changes and primary plan is disrupted. Never assume every deck of a color plays identically.
- [ ] **Threat assessment:** rank threats by urgency, expected impact, synergy, reachability, resilience and benefit of removal. Recognize when stopping an enabler/outlet matters more than removing the biggest creature. Distinguish public facts from inferred cards, avoid targeting a high-life player automatically, and avoid spending multiple answers on a threat already handled.
- [ ] **Interaction and protection:** prioritize game-ending stack objects, preserve counters/removal for appropriate targets, choose timing vs protection, bait interaction when strategically justified, protect own essential pieces, and choose whether to let opponents trade resources. Include triggers, activated abilities, counterability and resolution feasibility, not just spell names.
- [ ] **Resource economics:** compare tempo, card advantage, mana, life, board presence, future draws, recursion, opportunity costs and scarce answers. Evaluate mandatory/optional draw, discard to hand size, replacement effects, treasure/food/clues and sacrifice options. Avoid overextending into plausible sweepers without refusing all development.
- [ ] **Target and mode selection:** choose correct player/permanent/stack object, X, optional costs, modes, split damage and ordered choices; model collateral damage and benefits to opponents. Evaluate multiple candidate legal bindings and ability interactions using actual Forge resolution.
- [ ] **Multiplayer incentives:** threat-based targeting, turn order, upcoming untaps, opponent-vs-opponent combat, shared threats, politics and negotiated actions where actually modeled. Avoid automatic dogpiling, irrational revenge, kingmaking heuristics or secret team coordination. Commander damage per commander and player, commander tax, command zone, poison, alternate wins, elimination and last-player lethal. Free-for-all is not a set of simultaneous 1v1 games.
- [ ] **Hidden information:** use public battlefield, stack, revealed cards, public history and own hand/deck knowledge. Estimate possibilities rather than inspect opponent hidden zones or shuffled library order. Simulations should sample plausible unknown states without granting privileged observations to the decision policy. Calibrate confidence and reassess after reveals.

## P2 — Strategic planning, combos and format coverage

- [ ] **Multi-turn planning:** short-horizon bounded lookahead with risk-aware scoring, compare candidate choices and passing, preserve setup pieces, sequence tutors/ramp/engines/payoffs, and keep a backup plan. Replan when interrupted. Time-budget fallback must remain legal, not hang or use stale actions.
- [ ] **Win-condition awareness:** know how this deck actually wins (damage, combo, alternate conditions, milling, poison, commander damage, overwhelming value). Distinguish an engine or infinite resource from a usable win; check outlets, interruption, replacement effects, mandatory loops and termination. Detect opponent combos from public evidence; do not assume hidden combo pieces.
- [ ] **Match and format adaptation:** test Constructed, Limited and multiplayer independently; use current rules/legality profiles, deck construction and mulligan policies, sideboarding between games where supported, and Commander bracket intent separately from raw skill. Keep an equally competent AI at every bracket, not an artificially self-sabotaging one. Verify rules/version updates before activation.
- [ ] **Discovery:** index known combo data with prerequisites, and experiment with bounded engine-backed searches for novel deck-local synergies. Store unverified candidates separately from demonstrated legal lines. No claim of exhaustive combo coverage or universal optimal play.

## P3 — Improvement without regressions

- [ ] **Reproducible training/evaluation corpus:** collect opt-in decision traces, deterministic synthetic scenarios, anonymized public game states where appropriate, varied deck matchups and expert-reviewed expected actions. Include cases with more than one reasonable line. Separate training/calibration from held-out evaluation.
- [ ] **Paired benchmarks:** use matched decks/seeds and rotated seats; compare baseline against candidate changes with separate reports for legality, game completion, decision time, avoidable lethal, missed wins, resource waste, interaction quality, win rate and uncertainty. Do not infer success solely from self-play or win rate on a single deck.
- [ ] **Safe learning:** tune evaluation weights or policies offline with validated data; no uncontrolled live self-modification, hidden-information training leakage or automatic deployment of generated code. Retain previous behavior, gated experiments, reproducible builds and rollback. Treat updates to rules, card scripts, combo knowledge and model weights as separate versioned inputs.
- [ ] **Explainability:** optional concise reasons grounded in observable game state (e.g., held mana for a public threat, accepted nonlethal damage to preserve an engine, paid tax for lethal). Distinguish policy estimates from certain rules outcomes; never expose hidden opponent information.

## Initial cross-system regression scenarios (pending)

| Scenario | Expected check |
|---|---|
| Opening hand with many spells but no playable colored source vs balanced hand | Format-appropriate mulligan choice; no knowledge of future draw order |
| Two possible land-tap sequences; only one preserves instant interaction | Correct legal payment and available colors after action |
| Opponent presents an incremental value spell followed by a public game-ending threat | Appropriate interaction timing; matched case where early value spell is itself critical |
| Own combo is one piece away but opponent presents immediate lethal | Compare tutor, protection, removal, defensive lines and legal immediate win |
| Board with one large attacker and one small combo enabler | Compare impact/urgency rather than power alone |
| Board wipe risk when deciding whether to deploy another threat | Evaluate pressure, recovery and risk; include case where committing is correct |
| Three opponents, two competing threats and different turn order | Compare urgency, available public answers and remaining opponents; rotate seats |
| Opponent hidden hand/library is changed without changing observable state | Fixed-policy decision must not depend on inaccessible identity/order |
| Identical engine creature with blink, recursion, no payoff and lethal threat cases | Context changes strategic choice (see card understanding regression fixtures) |
| Resource-producing combo lacking an outlet vs same board with outlet | Do not label resource alone as guaranteed win; verify executable sequence |
| Timeout or interrupted plan | Legal bounded fallback and no stale decision; benchmark completion |

## Delivery order

Start with measured baseline, legal action/decision diagnostics, and focused regression fixtures; inspect actual existing ability, payment, combat, priority and deck planning handlers before editing. Then improve survival and resource decisions, interaction, deck understanding and multi-turn planning, and only then tune via larger-scale self-play. Run all applicable baseline and new regressions before expanding default AI coverage. Keep development branch isolated and installed D:\Poliferate untouched; any future Windows patch must have an appropriate BAT launcher with explicit dry-run/apply and backup/rollback when modifying an installation.
