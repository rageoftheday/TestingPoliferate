# All-card and ability intelligence

Goal: use Forge's executable card model as the rules authority, build strategic knowledge on top of it, and measure coverage rather than claim every card is understood.

## Verified packaged inventory (0.3.4)
Read inner card script ZIP of uploaded Windows release, not running Forge. 34,469 script files; 18,796 explicit A lines (11,021 AB activated, 7,774 SP spell, plus one not classified by this scanner), 17,505 trigger lines, 7,280 static lines, 1,751 replacement lines, 18,620 keyword lines and 61,755 SVar lines. These are raw script/line counts, not distinct cards/abilities, nor an engine completeness measure. Keywords may synthesize abilities not counted by A lines. 2,425 scripts have AI:RemoveDeck:All; SmartPlan/SmartBlink/other engine logic may selectively override these, so that is a triage flag not proof a card cannot be played. Package cardsync lists 105 incompatible update candidates, separate from AI coverage.

Tool: `CHECK-AI-CARDS.bat "D:\Poliferate-Patches\0.3.4\Proliferate-0.3.4-windows.zip"` (Python 3). Optional --include-exclusions prints all flagged script paths. Read-only, no backup/rollback needed. Two Python tests passed and real package analyzed; Windows BAT untested.

## Architecture
- Forge rules + parsed SpellAbility, Trigger, StaticAbility, ReplacementEffect, Keyword, cost/target/zone restrictions. Prefer engine APIs to regex-derived rules: this inventory only counts metadata. Include both faces, adventure, split, modal options, alternate costs, additional costs, X, targets, timing, counters, attachments, token and commander mechanics.
- Versioned card/ability knowledge index keyed by Oracle ID/Forge name, face, ability ID and engine revision. Tag supported strategic roles (mana, draw, removal, disruption, tutor, protection, evasion, ETB, blink, landfall, sacrifice, recursion, token, combo fuel/payoff, mana sink, blocker, alternate win), and track conditions, costs, opportunity cost and available resources.
- Separate rules support, legal-action enumeration, strategic evaluation, and scenario verification. A card may resolve correctly but AI refuses to cast or activates at bad times. Do not override every AI exclusion flag: many are intentional safeguards.
- Dynamic evaluation per own deck, commander, bracket, board, stack and available legal actions. Never read opponent hidden information; no hidden library order. Use context-aware valuation of cards and activated/triggered effects, counterspell threat, targeting, alternate modes, mana reservation, sacrifice/fodder, sequencing and combat risk.
- Teach effect patterns shared by thousands of cards before writing named special cases. Use Spellbook for known combinations, Forge for legal execution, and bounded simulations to verify payoff, blockers, disruption and resource costs. Recognize value engines separately from deterministic wins; no brute-force promise to discover all combos.
- Record outcomes of opt-in demonstrations and simulations, feature version, legal decisions, explanations and alternative actions. Held-out tests, baseline comparisons, policy barriers, rollback; never silently train from opponents' secret data.

## Cost-aware decision making and activation timing (proposed)

The rules engine must determine legality and actual payable costs. The AI must separately decide whether paying those costs is strategically worthwhile, and may intentionally pass even when a legal action is available.

- Evaluate full final costs using Forge, including cost reductions/increases, alternative and additional costs, colored/generic mana, life, Phyrexian mana, energy, counters, tap/untap, discard, sacrifice, exile and removal of resources. Check payment combinations and competing uses; never make up costs from printed text.
- Evaluate life as a resource using projected combat damage, opponent reach, life-loss effects, survival, protection and actual win prospects. Do not use one universal life cutoff. Enforce life-payment legality and account for resulting state-based losses; distinguish paying life from taking damage or losing life.
- Compare immediate benefit with the option to wait: end-step draw, holding interaction, activating before removal resolves, responding to triggers, waiting for better targets, retaining blockers and reserving combo resources. Evaluate both main phases and all relevant priority windows; do not assume every ability has a once-per-turn limit.
- Compare attack subsets against defender-specific restrictions and actual total taxes computed by Forge (including stacking tax effects), attack requirements, legal defending players/planeswalkers/battles, evasion, projected damage, counterattacks, blockers and postcombat mana needs. Re-evaluate after changes; use bounded search with legality validation, not a fixed mana penalty per opponent.
- For repeated activations, stop when marginal benefit is outweighed by cost or risk. Respect mandatory actions and optional choices, avoid runaway loops, support bounded legal combo execution and never promise that an unbounded sequence can automatically resolve.
- Log candidate actions, legal payment methods, actual cost, reserved resources, estimated payoff, survival risk and reason for activation/pass/attack; use public information and own hidden information only. Treat estimates as uncertain and verify final execution through Forge.

### Regression checklist (not yet executed)
- [ ] **Ghostly Prison / Propaganda / Collective Restraint / Windborn Muse:** compare attacks against taxed and untaxed opponents, multiple simultaneous taxes, unaffordable attacks, lethal attacks worth paying for, available blockers and mana kept for spells. Assert legal exact payment and appropriate target selection; test stacking taxes and multiplayer.
- [ ] **Sylvan Library:** test paying 0, 4, or 8 life for cards under differing life totals, draw replacement effects and threats; take only legal choices. Include low-life survival and a winning card when known to the AI.
- [ ] **Necropotence / Greed:** choose number of optional activations based on remaining life, expected card value, timing and danger; distinguish delayed acquisition from immediate draw; include a case where passing is best.
- [ ] **Fetchlands / shocklands / Phyrexian mana:** compare life versus mana/tempo, fixing, tapped land and passing; test legal alternatives and no unnecessary payment when mana is available.
- [ ] **Smothering Tithe:** decide whether to pay an opponent's optional tax using immediate resources, opponent payoff and interaction needs; test simultaneous triggers and budget depletion.
- [ ] **Niko Shards / sacrifice outlets / mana dorks:** compare drawing now with end step, preserving tokens for another effect, tapping for mana versus attacking/blocking and responding to threatened removal.
- [ ] **Training Grounds:** test actual discounted cost and repeat activations with competing mana needs; include minimum/non-reducible cost cases and targets that make activation unprofitable.
- [ ] **Counterspells and protection:** preserve mana for credible threats, pass on low-value spells, respond to decisive threats, test no legal target and unavailable mana. Never use secret opponent hand/library information.
- [ ] Add matched positive/negative scenarios for each cost family; verify actual payment, legal actions, resource deltas, chosen timing, survival and outcome. Audit Forge AI handlers before adding named overrides; benchmark across formats with same decks/seeds and record latency and failures.

## Dynamic permanent value and combat risk: Lotus Cobra (RageOfAbyss example)

A creature may be worth much more than its combat power because of its future mana, triggers, protection, continuous effects or combo role. Evaluate the loss of future value against the benefit of attacking or blocking. Lotus Cobra is a landfall mana engine (it does not need to tap to produce its landfall mana); use it as a representative regression fixture, not a universal named-card exception.

- Estimate remaining strategic value from own deck, known hand, land plays, known fetch effects, extra landfall triggers, available payoffs and expected future turns. Do not inspect hidden library order or opponent hands. Estimate combat survival using legal blockers, public abilities, interaction uncertainty, and postcombat effects.
- Compare holding back, attacking each legal defender and each legal attacker subset, and alternative use of resources. Respect mandatory attacks and other rules. An open opponent is an opportunity, not an unconditional attack: consider retaliation, flash interaction, needed blockers, attack triggers and taxes.
- Final-opponent lethal is a decisive benefit when supported by the current legal sequence; attacking even a valuable engine may be correct. Distinguish eliminating one player from winning the entire game; multiplayer elimination may still be worthwhile, but evaluate remaining opponents.
- Generalize to mana creatures, repeatable draw engines, cost reducers, token producers, utility commanders, combo pieces, static-effect creatures and creatures with death/sacrifice payoffs. Recompute values when game context changes rather than permanently flagging creatures as nonattackers.

### Combat regression cases (pending execution)
- [ ] Cobra against only unfavorable blockers, with imminent landfall mana payoff: preserve it if no overriding benefit or attack requirement.
- [ ] Cobra against an open opponent, no attack tax, no need to retain a blocker, no credible public punishment: attack for free damage when appropriate.
- [ ] Cobra supplies necessary lethal damage against the final opponent: attack when the legal line wins, even if it would otherwise be preserved.
- [ ] Cobra supplies lethal against one of three opponents: compare elimination benefit against loss of engine/blocker and threats from remaining players.
- [ ] Cobra with no current landfall payoffs versus Cobra enabling multiple known landfall triggers and a critical next-turn spell: verify contextual valuation differs.
- [ ] An apparently open opponent has a public punishing ability, attack tax or a legal flash blocker in a known-information fixture: reconsider; never assume unknown hand contents.
- [ ] Defending with Cobra: save it when damage is tolerable and future mana is essential; block when survival or decisive advantage outweighs future value.
- [ ] Repeat equivalent scenarios with other strategic creatures, including ordinary mana dorks whose tapping actually competes with attacking; do not conflate that mechanic with Cobra's landfall trigger.
- [ ] Track avoidable engine losses, missed safe damage, missed lethal, combat legality and retained resources across matched seeds. Inspect existing combat valuation before changing Java and add positive/negative controls.

## Contextual ETB, death and recursion value: Solemn Simulacrum (RageOfAbyss example)

The same permanent can alternate between a repeatable resource engine, expendable attacker/blocker, and recursion target. Solemn Simulacrum provides an optional basic-land search to the battlefield tapped on entering and an optional card draw when it dies. Blink normally does not cause a death trigger. Do not equate exile, bounce, or replacement of a graveyard move with dying. Evaluate benefits using the current Forge card definition and actual legal state.

- With usable repeatable blink (e.g. Conjurer's Closet, or available paid blink), remaining eligible basic lands and a meaningful ramp payoff, preserve Solemn against an unfavorable combat trade when the future land value exceeds the draw and combat payoff.
- If no useful blink is available, ramp is no longer valuable, or all eligible basics are known exhausted, lower the forecast ETB value. Consider safe attacks, useful trades, blocking, or sacrifice for the optional draw. Never assume a blocker will be declared or that death is guaranteed; include opponent choice and alternatives.
- With feasible graveyard recursion, price in the cost, timing, competing targets, graveyard interaction, and whether returned Solemn will actually trigger another useful basic-land search. A successful combat death followed by battlefield recursion can provide both draw and ramp; returning to hand requires another cast. Do not count an impossible search or a draw prevented by replacement effects.
- Avoid cheating: count own registered deck contents minus known zones where reliable, or use uncertainty from available information; do not inspect hidden library order or hidden card contents to choose plays. Forge resolves searches legally.
- Compare retaining a blocker, attacking safely, attacking into a beneficial trade, sacrificing before exile, blinking in response to removal where legal, or recursing another target. Account for effects that prevent ETBs (e.g. Torpor Orb), forbid useful searches, replace death with exile (e.g. Rest in Peace), or alter draws, plus actual mana and priority. Recompute future engine value when resources or effects change.

### Solemn regression cases (pending execution)
- [ ] Repeatable blink ready, eligible basics remain, ramp matters, unfavorable blocker: preserve future ETB value; matched case with safe attack and postcombat blink available.
- [ ] No valuable blink or no basics remaining, profitable trade and useful death draw: allow combat trade rather than preserve Solemn merely because it is a ramp-tagged card.
- [ ] Affordable battlefield recursion and basics remain: prefer a favorable death/draw/reanimate/ramp line when net value is higher; separately verify unaffordable recursion, stronger alternative target and known graveyard hate.
- [ ] Blink vs death: verify blink retriggers ETB without death draw; verify an actual death draws only if chosen and permitted; test exile replacement, ETB suppression and empty library/draw-risk cases.
- [ ] Defender choice: verify expected value if opponent blocks or declines; no assumption that attacking itself guarantees card draw. Test lethal damage, valuable blockers and the need to preserve a defensive creature.
- [ ] Generalize to other ETB/death/recursion payoffs and validate both preservation and expendability in identical cards with different board states.

## Survival-aware blocking and defensive combat (RageOfAbyss principle)

Preserving useful permanents is a conditional preference, not an absolute restriction. Future engine value is worthless if its controller loses before using it. Prefer a credible survival line over preserving a valuable creature when facing otherwise lethal damage, while considering legal alternatives, triggers, competing loss conditions, the chance to win earlier, and uncertainty. If no line survives, evaluate alternatives and reachable outcomes; do not blindly sacrifice everything or concede. Apply across all cards and formats, not just Solemn Simulacrum.

- Enumerate Forge-legal blocker assignments including no blocks, multi-blocks, menace, evasion, restrictions/requirements, additional costs, and creatures that can block multiple attackers; do not override legality in the evaluator. Evaluate simultaneous combat, first/double strike, trample, deathtouch, damage prevention, protection, indestructible, marked damage, equipment, combat triggers, lifelink and state-based actions. Use the actual current engine and damage assignment rules.
- Evaluate ordinary life loss, commander damage by individual commander, poison, alternate loss/win effects, threatened planeswalkers/battles, and multiplayer attackers still to act. A block that appears to save life may not stop lethal trample or a trigger; model actual outcomes rather than assuming one blocker stops all damage.
- Compare taking tolerable damage to preserve engines versus profitable trades, chump blocks, gang blocks, expendable tokens, defensive spells/abilities and combinations. Consider effects of death, sacrifice, recursion, available mana/responses, future blockers, retaliation and the next credible opportunity to stabilize or win.
- Prioritize surviving the current combat and turn when otherwise losing, but rank surviving alternatives by expected future win prospects; do not use a fixed life threshold or preserve life at every cost. Account for hidden-information uncertainty without inspecting secret hands/library order.
- Use existing Forge combat simulation/AI paths first, profile bounded candidate search, validate chosen assignment legally and log estimated life/poison/commander damage, permanent losses and why a high-value blocker is being risked. Mandatory blocks must still be honored.

### Blocking regression cases (pending execution)
- [ ] Solemn Simulacrum blocks an otherwise lethal nontrampling attacker despite blink/ramp value; verify survival and optional death draw when permitted, then next-turn opportunity.
- [ ] Matched nonlethal small hit, valuable repeatable Solemn ETB engine, no better death payoff: preserve it when taking damage is strategically preferable.
- [ ] Lotus Cobra, commander, combo engine or other high-value creature is the only legal effective blocker of lethal: use it if no better legal survival line; do not hardcode exclusions.
- [ ] Expendable token can prevent the same lethal as valuable engine: choose lower strategic cost when otherwise equivalent; compare survival at different resulting life totals and follow-up threats.
- [ ] Trample/deathtouch, menace, multiple attackers, first/double strike, evasion, lifelink, prevention and protection: assert exact legal blocking and actual damage and survival; include false-survival cases where a chump block is insufficient.
- [ ] Multi-block to remove a threatening attacker versus sacrificing one creature or allowing damage: evaluate legal assignments and tradeoffs; test avoidable loss of multiple blockers.
- [ ] Commander damage and poison lethal at otherwise comfortable life, and sequential multiplayer threats: preserve blockers or commit them based on relevant loss conditions.
- [ ] Defensive interaction (removal, prevention, blink, activation or protection) before/after blocks where legal versus accepting a trade; verify resources, target legality and damage resolution. Blinking a blocker may still allow trample damage and does not itself trigger death.
- [ ] Test where all lines lose unless an immediate legal win or other response is found; do not report impossible survival. Benchmark avoidable lethal accepted, unnecessary chumps, missed favorable multi-blocks, false survival estimates, illegal assignments, latency and eventual game outcome.

## Development checklist
- [x] Count packaged scripts and AI-exclusion metadata with read-only tool.
- [ ] Produce per-card ability coverage matrix: rules supported / usable / strategy evaluated / tested / known gaps, including AI flags and incompatible newer card scripts.
- [ ] Establish clean 0.3.4 baseline and fix benchmark reporter zero-turn and no-winner bugs before evaluating improvements.
- [ ] Inspect excluded engine cards by shared effect patterns and reason for exclusion, add legal positive and negative fixtures before enabling groups.
- [ ] Test ability choice: Niko Shards draw versus strategic use, Training Grounds cost reduction and payoff, Esika modal face, blink targets, Land Tax, mana dork preservation, Tithe/wheel sequencing, stack interaction, activated/triggered abilities and responses. Confirm expected choices under concrete game state; no bug claim before reproduction.
- [ ] Group tests by Forge ability types; cover modes, targets, costs, optional and mandatory triggers, replacement effects, multiplayer and multiple formats. Include mana/timing/resource insufficiency and opponent disruption as negative controls.
- [ ] Run paired deck/archetype and bracket benchmarks with actual results before changing default AI policy; track latency, legality, timeouts and win-rate confidence.
- [ ] Update index when rules/scripts change; pin version for ongoing matches, report unsupported cards and keep last verified catalog. Original Proliferate license/credits preserved. Installed D:\Poliferate untouched.

No Java AI behavior changed by this audit. No actual game, card legality or Windows launch tested.
