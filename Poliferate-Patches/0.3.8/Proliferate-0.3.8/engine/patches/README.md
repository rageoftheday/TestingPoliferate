# Proliferate's changes to the Forge engine

Copied over a fresh Forge checkout (the commit in `engine/FORGE_COMMIT`) before it is built. The release workflow does this, and so does `java bridge/Launcher.java setup` (R15 release: it copies every file that differs, then rebuilds Forge and re-packs the cards if anything changed). By hand: copy `engine/patches/*` (not this README) over `engine/forge/`, then rebuild.

- `forge-ai/.../DrawAi.java`, `TapAi.java`, `TapOrUntapAi.java`, `PlayerControllerAi.java`: AI fixes, made 2026-12-09, so the AI chains untap effects with Princess Irulan Corrino activations. Originals are in `backups/2026-12-09_ai-fixes/`.
- `cardsfolder/f/freed_from_the_real.txt`, `m/magewrights_stone.txt`, `m/mind_over_matter.txt`: `AI:RemoveDeck:All` removed, so the AI uses them.
- `cardsfolder/d/dark_deal.txt`, `j/jaces_archivist.txt`, `p/psychosis_crawler.txt`, `v/vizier_of_tumbling_sands.txt`, `w/whispering_madness.txt`, `w/windfall.txt` (2026-12-09 12:26) and `d/dualcaster_mage.txt`, `r/riot_control.txt`, `t/timely_ward.txt` (2026-12-09 15:38): the same change (`AI:RemoveDeck:All`, and for Dark Deal and Whispering Madness also `AI:RemoveDeck:Random`, removed). They were made in the local engine/forge only; R15 release copied them here so CI releases match local builds (originals in `backups/2026-12-09_12-26-11_jaces_archivist_and_5_more/` and `backups/2026-12-09_15-38-17_dualcaster_mage_and_2_more/`, private).
- `cardsfolder/upcoming/*.txt`: hand-written scripts for Dune cards that Forge didn't have yet.
- `forge-core/.../token/TokenDb.java` (R15 release, 2026-12-10): every method that reads or fills the token cache is `synchronized`, and `iterator()` returns a copy. Forge fills that cache lazily and unsynchronised; Proliferate runs several games at once (the deck tester's parallel games, a live game beside them), and two games creating tokens together corrupted the cache: ConcurrentModificationException, or all game threads spinning forever inside `HashMultimap.containsKey` (reproduced with 8 threads: unpatched it hung at 100% CPU; patched, 20,472 lookups in 28 s with no error besides Forge's own deterministic `wrong token name:w_3_3_angel_flying_vigilance`). Only `synchronized` keywords and one copy were added; no behaviour change. (Internal QA round 14, finding G-8.)

- `forge-game/.../ability/effects/SacrificeEffect.java` (copied here 2026-12-12, R22): our earlier local change to the
  sacrifice message, plus R22 artsweep's Android fix (no `Matcher.replaceAll(Function)`, which needs Android 14). It had
  only been made in the local engine/forge; the Android build patches it into forge-game's jar
  (`android/app/build.gradle.kts`: `compileForgePatches`, `forgeGamePatched`).
- `forge-game/.../ability/effects/DamageAllEffect.java` (0.3.6): Arcbond on a creature that dies of the damage broke off the whole game (its
  effect had already forgotten the creature); the trigger still knows it, so the damage is dealt. Test: `LiveTests aiCastChances`.
- `forge-game/.../ability/effects/ChangeZoneEffect.java` (fb-0424): "return it" (Athreos, Pia's Revolution, Colossal Grave Reaver, about 15 cards)
  leaves a card alone that is no longer where the text looks for it (`Origin$` with only open zones). Test: `leftTheGraveyard`.
- `cardsfolder/s/sylvan_library.txt` (fb-0423): one question for each of the two cards, about that card; the ones not paid for go back together,
  in the order you like. Test: `sylvanLibrary`.
- `forge-game/.../ability/effects/CharmEffect.java` (fb-0421): a mode is possible as soon as one legal target is found. Counting all of them, each
  time the card's text is read, made a pile of 2,000 landfall triggers beside Retreat to Kazandu take minutes. Test: `modesOnAFullTable`.
- `forge-game/.../ability/effects/LifeLoseEffect.java` (0.3.3, F-2): the text on the stack uses the card's words only when
  they are about losing life; Exsanguinate said "each lose life equal to the life lost this way" (from its "You gain life
  equal to ...") and now says how much.
- `cardsfolder/v/villainous_wrath.txt`, `u/undercitys_embrace.txt`, `s/shahrazad.txt`, `t/their_number_is_legion.txt`,
  `r/riku_of_many_paths.txt`, `t/titanias_command.txt` (0.3.3): the stack said one sentence twice ("Then destroy all
  creatures. Destroy all creatures."), because the card's own words already tell what the sub-ability tells again. That
  sub-ability now has `StackDescription$ None` (both of them for Their Number Is Legion); nothing else is changed. Test: `rowsCastStackText`.
- `cardsfolder/g/gleeful_demolition.txt` (0.3.3): "creature three ... tokens" is "create three ... tokens", in all three texts. Test: `rowsCastStackText`.

- `forge-ai/.../ability/PumpAi.java`, `ComputerUtilCost.java`, `ability/ChangeZoneAllAi.java`, `forge-game/.../player/Player.java` (0.3.6, from whole games
  the AI played alone): Slobad's indestructible only for an own artifact in danger (`aiSlobad`), a small token given up for a card (`aiTokenForCard`), Soul-Guide
  Lantern kept until it answers something (`aiLantern`), the game can be copied after the monarchy changed hands (`aiCopyAfterMonarch`). The attack that kills a
  rival for sure and mana kept for spells are in `AiAttackController.java`, `AiController.java` and `FlatMonteCarloPicker.java` (`aiFinish`, `aiUpkeepMana`).
- `forge-ai/.../ComputerUtilCost.java` (fb-0486): X leaves the mana for a "counter it unless that player pays {1}" (Chancellor of the Annex, Nether Void); what that
  costs is now one method, `spellTax`. `ability/SacrificeWorth.java` (new here, fb-0491): the AI gives up a permanent that would otherwise deal it deadly damage
  (Enchanter's Bane). Plain Java. Tests: `LiveTests r27Tax r27Bane`.

Card, token and edition files here are never replaced by a card update (0.3.3, `OurCards.java`): `setup` lists them in
`forge-run/res/proliferate-cards.json`. When it overwrites such a file it adds the old version's hash to
`tools/release/card-files-before.txt`; commit that (a card no other text of was ever shipped: `# new: path`; `packed-check` stops
without one or the other). For 0.3.4: a card repaired in 0.3.3 and changed again needs its 0.3.3 hash there; `setup` on a fresh
checkout does not add it (compare with the release tag). To give a card back to Forge, delete its file here.

When `engine-refresh` moves `FORGE_COMMIT` to a newer Forge, check each file still applies cleanly. Forge may have changed the same class, or added the card itself.

## Moved to a newer Forge (2026-12-22 and 23)

From 50b6a8fa (2026-11-15) to f8a2b4f7, then to 59f88f8f (2026-12-23). The entries further down still describe why each change was made; where they
name one of the files below, this section is what counts now.

Given back to Forge (our file is deleted, Forge has the fix itself):
- `effects/SacrificeEffect.java`: Forge has the same loop without `Matcher.replaceAll(Function)`.
- `formats/Casual/Commander.txt`: Forge's list has the unbans of Dec 14 2026. It also no longer lists the un-cards (of those,
  Enter the Dungeon and Once More with Feeling have scripts) and has a new line `BannedAsCompanion:Lutri`.
- `effects/DiscoverEffect.java`: a discovered card that isn't cast goes to the hand (Forge #13456). Test: `huntDiscover`.
- Cards: `shredders_armor`, `leatherhead_swamp_stalker`, `timely_ward`, `revival_of_the_ancestors`, `dyfed_the_guiding_hand`.

Kept, with the part that Forge has now taken from Forge:
- `ChangeZoneAi` (F-74): the planned Intuition cards are in Forge's `AiCardMemory` (`PLANNED_FETCHES`, per player), not in our map.
- `PlayerControllerAi` (`TapOrUntap`), `ComputerUtilAbility` (`ValidCard` lists), `Player` (colour chosen for the commander),
  `HumanCostDecision` (the draw question), `PeekAndRevealEffect` (number of cards per player).

Adapted:
- `AiAttackController`: our half of the thinking time in `notNeededAsBlockers` is gone, Forge keeps a quarter of it for choosing
  the attack. Forge now offers creatures that stay home to the other opponents, but only those that could have attacked the
  chosen player, so our `attackOthersWithLeftOut` stays for the others (Assault Suit). Test: `rowsAiLeftOut`.
  Forge does that at every table; here only with "Spread around" on. In games of four with ready-made decks (two seats Forge's way, two
  the 0.3.4 AI) it won no more often, and 27 % of its attacks went at the weakest rival instead of 9 % (`tools/ai-duel.py`). Our setting
  picks once, not again for those extra attacks (`cleared`). Test: `aiSpreadSetting`.
- `ComputerUtilMana`: Forge now plans payments with sources held back and spends charge counters last (`counterXCaps`). Our
  chained filters, kept permanents and restored mana conversions go through the same new parameters: the trials for the
  counters use the same plan (`ChainedFilters`) as the payment that follows. Forge's refusal of a filter whose own cost has no
  free source is skipped when the chain is allowed, as the chain pays it.
- `AiController`: our commander exception and Forge's Scapeshift rule both stand; a play from the comparison that is no longer
  castable falls back to the approved plays, looked at again.
- `TapOrUntapAi`: Forge's Splinter Twin / Kiki-Jiki engine first, then our own tapped permanents. `DrawAi`: a full hand is no
  reason to stop for our draw engines, nor for Forge's Aluren plan. `LegalityGuard`: both sets of checks.
- `MulliganService`: also free for Forge's Rogue Commander. `SpellAbility`: our thread-safe ids, Forge's new parameter lists.
- `HumanCostDecision`: "exile all cards from your zone" keeps asking with `confirmPayment`; Forge's new
  `confirmPaymentWithCards` goes past the bridge, and its grid of cards is not shown in the app.
- Joined with the smarter AI (7fa24f36): `ControlGainAi` and `CounterAi` are Forge's NEW files plus our `STEAL` and `COUNTER` parts.
  `AiController`: overload and blink rules are asked first, Forge's `WouldBeRecast` still counts when they have no opinion.
  `ChangeZoneAi`: our blink choice first; its fallback uses Forge's `hasEnabledEtbTrigger`.
- `CombatUtil` (fb-0203): Forge's `canAttack` now gives a reason; our quick look in `mustBlockAnAttacker` stands. `AiController`: the
  pile-of-triggers shortcut (fb-0162) comes after Forge's `forgetOldFailedCasts`; `SmartPlan.frees` and Forge's Scapeshift rules both count.
- `effects/RollDiceEffect.java`: Forge rewrote the changes to a die roll (static abilities `RollDiceIncrement` and others), but a payment
  that was declined still came back for ever: ours, on the new code, asks once per card and roll. Also: the question says what was
  rolled, a single die isn't asked for, and "Choose a roll to modify?" is asked where nothing is rerolled. Tests: `diceDecline leaveDice`.
- `Card` (big numbers): Forge's new Stronghold Furnace line doubles with `BigNum` like the others.
- Bridge: `chooseCardsToDiscardFrom` gets a `DelayedReveal`, `CastBack.Refuse` knows `CostRemoveStoredRoll`.
- Bridge: Forge sends no text any more for an ability's own cost (Riddlesmith only asked "Draw 1 Cards?"); `getCostDecisionMaker` in
  `BridgeController` puts it back. Tests: `huntIfYouDo plainWords`.
- Bridge: a yes/no question about one card ("put Hill Giant into your hand?") no longer says which card it is about (Forge's new
  `AFFECTED_CARDS` grid); `BridgeController.confirmAction` keeps the card, so the table shows it and doesn't answer by itself. Tests:
  `oracleAnswer oracleOrders`.
- Bridge (no compile error said so): `IGuiGame.manipulateCardList` has other arguments and now asks surveil too (the questions
  stay as they were), `showAffectedCards` puts the names back where Forge writes "5 cards", new defaults in `GuiDefaults`.
- `upcoming/princess_irulan_corrino.txt` stays ours: Forge's new script draws for both with one ability, which the AI never
  uses on itself with our `DrawAi` rules. `scroll_rack.txt`: Forge has the face-down fix, ours only drops a doubled sentence.

- `forge-gui/res/formats/Casual/Commander.txt` (2026-12-16, Commander banned list of December 14 2026): Griselbrand and
  Sylvan Primordial removed from the `Banned:` line (Wizards unbanned them; no new bans). Everything else is Forge's line
  as it was (Iona, Shield of Emeria, Sundering Titan, Jeweled Lotus stay banned; Biorhythm was already legal). Setup copies
  it over `engine/forge/forge-gui/res`, deletes `forge-run/PACKED_FROM.txt` and packs again, which copies `res/formats`
  into `forge-run/res` (the folder the app and the Android build read). Oathbreaker, Brawl and PreDH keep their own ban
  lists (different rules committees / a frozen format), so they are unchanged. Original in
  `backups/2026-12-16_brackets/engine/forge/forge-gui/res/formats/Casual/Commander.txt`.

- `forge-game/.../player/Player.java` (2026-12-17): Lutri, the Spellchaser may not be a COMPANION in Commander
  (`Player.assignCompanion` skips it when the game has the Commander variant; new `Player.isBannedCompanion`). Wizards'
  Commander rules ban Lutri as a companion only (reaffirmed Feb 9 2026): it stays legal as a commander and in the 99,
  so it is NOT on the `Banned:` line of `formats/Casual/Commander.txt` (that would ban it everywhere). Forge offered it
  as a companion from the sideboard of any singleton deck. Other formats are unchanged (Brawl bans Lutri outright via its
  own list). Test: `LiveTests lutriNotCompanionInCommander` (bridge/test/mtgar/bridge/HouseRulesTests.java). The Android
  build gets it through forge-game's rebuilt jar (no Android-only API involved). Original in
  `backups/2026-12-17_houserules/engine/forge/forge-game/src/main/java/forge/game/player/Player.java`.
  0.3.3, same file: (1) the companion check counts the commander as part of the starting deck (CR 702.139b; Lurrus was offered with
  Teysa Karlov). Match calls it before the commander exists, so `commandersForCompanion` makes it from the registered deck. (2) A
  revealed companion is named in the game log. (3) "Put CARDNAME into your hand" (was "in to"). (4) `getCommanderColorID` adds the
  colour chosen for Clara Oswald, The Prismatic Piper or Faceless One (CR 903.4), so Command Tower makes it. Tests: `LiveTests
  rowsCompanion rowsChosenColour` (bridge/test/mtgar/bridge/RowsViewTests.java).

- `forge-ai/.../AiController.java`, `forge-ai/.../ability/PermanentAi.java`, `forge-ai/.../ComputerUtilAbility.java`
  (2026-12-18, QA 0.2.1): AI seats cast their commander. In 10 AI-vs-AI 4-player precon games (QaCmdTests qaCmdAiPods,
  seeds 5000-5009) 8-11 of 40 seats never cast it. Cause, traced per decision: `PermanentAi.checkPhaseRestrictions`
  holds every permanent for the second main phase, and there the hand's spells (sorted first) and mana spent in combat
  (e.g. Kessig Wolf Run) had used the mana, so the commander was `CantAfford` turn after turn; and a commander whose
  script says `AI:RemoveDeck:All` (Winter, Cynical Opportunist; Ghoulcaller Gisa) was dropped from the AI's list
  altogether. Now a spell that casts the commander from the command zone (new
  `ComputerUtilAbility.isCommanderCastFromCommandZone`) is not held for main 2, is tried first
  (`putCommanderCastsFirst` in `chooseSpellAbilitiesToPlayFromList`) and is kept despite `AI:RemoveDeck:All`; every
  other AI check (mana, tax, timing, bad ETB, curse effects) still applies. Same seeds afterwards: 2 of 40 (The
  Mimeoplasm, a 0/0 without creature cards in graveyards, and Derevi, which its own ability puts onto the battlefield).
  Also in `ComputerUtilAbility.paysOffFor`: a trigger's comma-separated `ValidCard` (Sevinne, the Chronoclasm) is split
  before `isValid`, which threw "No element named Graveyard,Sorcery.YouCtrl" and lost the AI that whole decision.
- `forge-gui/.../deck/io/CardThemedMatrixIO.java`, `CardThemedLDAIO.java` (2026-12-18): the deck-generation data read
  at every start goes through a 64 KB `BufferedInputStream` (it was read unbuffered: 7.4 s, now about 0.3 s). Same data.
  Originals of all five in `backups/2026-12-18_engine/engine/forge/`.

- `forge-ai/.../ComputerUtilMana.java` (2026-12-21, 0.2.4, player report: The Wise Mothman "1 short"): AI seats (and the
  human seat's Auto, which runs the same code) pay costs that need chained filters: Island pays Darkwater Catacombs' {1},
  its {U} pays Overflowing Basin's {1}; Island -> Izzet Signet -> Rakdos Signet. Forge's test payment refused a mana
  ability that costs mana right after another one ("chaining filters risks misplay"), so the AI never cast such spells
  (its commander included). Now, only when that usual test fails AND it refused a chained filter, the test runs again
  with chaining allowed (`ChainedFilters`); every other board is planned exactly as before. Such a plan is sound when
  carried out in reverse (each filter's cost was added after its mana was used, so sources chosen after it pay it), and
  the real payment does exactly that first (`activateChainedFilters`: activates the plan's sources last-to-first, a
  filter spending the floating mana the rest of the payment needs least, `CHAIN_SPEND`), then pays from the pool as
  usual. Forge's greedy real order had tapped the only Island for Rakdos Signet and left {1} unpaid ("Didn't find what
  to pay for {1}"). The same retry also covers PayAudit 0.2.4 buckets P2 (a card with a free {T}: Add {C} beside a
  costed multi-mana ability, Baxter Building / Crystal Quarry: the planner took the costed one and failed; the retry
  leaves such costed abilities out) and P5 (Phyrexian pips paid with coloured mana, then generic short; the retry pays
  them with 2 life each under Forge's own life rules); each retry change is used only when the usual plan failed and
  that thing happened in it. Tests: `LiveTests chainAiCasts chainAiNotPayable chainAuditBoards` (bridge/test/mtgar/bridge/ChainManaTests.java;
  scenarios `bridge/scenarios/castable-mothman-ai-*.state`, `castable-chain-*-ai.state`). Plain Java (no Android-only
  API); the Android build reads `forge-ai/target/forge-ai-<version>.jar`, so that jar must be rebuilt (or the two classes
  `ComputerUtilMana.class`, `ComputerUtilMana$ChainedFilters.class` swapped into it) as well as the desktop jar.
  Original in `backups/2026-12-21_chainpay-ai/engine/forge/forge-ai/src/main/java/forge/ai/ComputerUtilMana.java`.

- `forge-gui/src/main/java/forge/player/HumanCostDecision.java` (0.3.3, a player's report on Baron Helmut Zemo: "it counts
  cards and not pips"): an exile cost that counts mana symbols (`withTotalManaSymbols_Black_GE15`, Baron Helmut Zemo's
  Boast) asked "Select one or more to exile" with no symbol counts (Forge's tally used `totalM`, null on this path) and
  a choice with too few symbols failed without a word. Now the prompt names the goal and each card's symbols of that
  colour ("Choose cards with 15 or more black mana symbols ... Black symbols: Phyrexian Obliterator 4, Necropotence 3,
  ..."), and a short choice gets a message ("Those cards have 4 black mana symbols among their mana costs; this needs
  15."). Paying is unchanged (Forge's own check). Test: `LiveTests zemoBoastPips` (bridge/test/mtgar/bridge/ZemoPipsTests.java,
  scenario `bridge/scenarios/zemo-boast-pips.state`). The desktop jar needs the classes `forge/player/HumanCostDecision*.class`
  swapped in for a local Windows build (as for ComputerUtilMana); the Android build takes forge-gui from the same
  module.
  0.3.3 checklist rows, same file: escape asks for exactly N cards with Cancel (it asked "up to N", and a short choice took the
  cast back); exile by total mana value (The Capitoline Triad, Fabrication Foundry), by card types (Nethergoyf) and of cards
  that share a type (Eye of Ojer Taq) say what is wrong and ask again; the crew prompt lists what each creature really adds
  (Giant Ox its toughness, Pilots their bonus); and the choice inputs carry Forge's tally marker ("Power", "ManaSymbols_Black")
  so the bridge can send a goal and a value per card. Paying is unchanged. Test: `RowsCastTests rowsCastTotals`.
  0.3.3, same file: "Remove X +1/+1 counter from Simic Manipulator?" names the X you chose. Test: `LiveTests ownStealConfirm`.

- `forge-game/.../zone/MagicStack.java` (0.3.3, bug hunt: 56 Scute Swarms with Soul Warden ended as a silent draw): two of
  Forge's guards against endless loops also hit finite turns. (1) "The same mandatory trigger came back more than 50 times
  before the stack was empty" (`isRepeatingTrigger`): the count is now kept per stack size, and a trigger that comes back on
  a smaller stack forgets what was counted on a bigger one. A backlog that is being worked off never counts up; an endless
  loop has a lowest stack size it keeps returning to, so it is still a draw after at most 50 rounds (the limit is unchanged,
  and a loop that leaves the stack as big or bigger is stopped at exactly the same round as before). (2) "More than 999
  things on the stack": the biggest pile of triggers that were all waiting at once is allowed on top of the 999 (33 Zulaport
  Cutthroats dying together = 1,089), up to 4,000 of them (4,900 took 107 s and 227 MB on the test PC, 1,089 took 7 s). A
  stack that grows bit by bit still stops at 999. Tests: `LiveTests endgameScute endgameNested endgameBigPile endgameLoop
  endgameLoopGrows endgameLoopNobody` (bridge/test/mtgar/bridge/EndgameTests.java). Plain Java. The desktop jar needs the
  class `forge/game/zone/MagicStack.class` swapped in for a local build; the Android build takes it from forge-game's jar.
- `forge-ai/.../ComputerUtilMana.java` (0.3.3): AI seats add up the damage their own mana sources deal them (City of Brass,
  Ancient Tomb) over one payment at 10 life or less, and don't use the one that would kill them. Forge checked each source
  alone, so at 2 life the AI tapped two Cities of Brass and died. Only for AI players: a person's Auto is checked in the
  bridge. `forge-ai/.../ability/PermanentAi.java` (0.3.3): the check "don't cast a permanent whose upkeep life loss would
  kill you" now also sees a fixed loss that comes after something else (Phyrexian Arena: draw, then lose 1). Tests:
  `LiveTests endgameAiOwnLands endgameAiArena`.
- `forge-ai/.../ability/DestroyAllAi.java` (0.3.3, bug hunt batch 1 #13: a Team battle ally cast Wrath of God into its
  teammate's four Dreadmaws): `doMassRemovalLogic` (destroy-all and sacrifice-all effects) counts what the AI's whole team
  would lose (`ai.getYourTeam()`), not only its own permanents. Without teams that is the AI alone, the same cards in the
  same order. `ChangeZoneAllAi.java`: the same for mass bounce and exile, only for cards leaving the battlefield. Tests:
  `LiveTests huntAllyWrath huntWipeNoTeams huntAllyMassMove` (bridge/test/mtgar/bridge/HuntCardsTests.java). Plain Java; the
  desktop jar and the Android build need the classes `forge/ai/ability/DestroyAllAi.class` and `ChangeZoneAllAi.class`.
- `forge-game/.../ability/effects/DiscoverEffect.java` (0.3.3, bug hunt batch 2 #19): a discovered card you chose to cast
  but that can't be cast (Counterspell with an empty stack) goes to your hand instead of staying in exile (CR 701.57a).
  Test: `LiveTests huntDiscover` (HuntCardsTests.java). Plain Java; class `forge/game/ability/effects/DiscoverEffect.class`.

- `forge-game/.../replacement/ReplaceAddCounter.java` (0.3.3, A33): remembers which counters it was just asked about
  (`getCounterMap`), so the order question's Auto knows whether they are good or harmful. No change to the rules.
- `forge-game/.../Game.java`, `replacement/ReplacementEffect.java`, `spellability/SpellAbility.java`,
  `spellability/SpellAbilityStackInstance.java`, `staticability/StaticAbility.java`, `trigger/Trigger.java` (0.3.3, hunt: two
  games at once in one app silently lost triggered abilities): each class's id counter is one per app, and every game start
  set Trigger's back to 50000 (`Trigger.resetIDs`), so a running game was handed numbers it already used and
  `TriggerHandler` dropped those triggers. The six counters are `AtomicInteger`s now and `resetIDs` only ever moves
  Trigger's up. For this, only the counter lines differ from Forge's (`Game.java` also has the `BigNum` sums and `holdCombatView()`, see their entries). Measured: 36 repeated ids in 8 test games run two at a time
  without it, none with it. Test: `LiveTests triggerIdsTwoGames`.

0.3.3 checklist rows (tests: `LiveTests rows...` in bridge/test/mtgar/bridge/RowsEngineTests.java; the packed card files of a test
run don't have the script patches, so those tests put the patched script in place themselves):

- `cardsfolder/t/truth_or_consequences.txt`: the truth votes' draw also ran the damage (up to four times the damage, two opponents
  hit). `d/dyfed_the_guiding_hand.txt`: `SVar:X:Count$xPaid` was missing, so -X took the loyalty and untapped nothing.
  `h/hulks_thunderclap.txt`, `p/probe.txt`, `u/unstable_footing.txt`: the target that belongs to an extra cost was demanded without
  that cost paid (Hulk's Thunderclap couldn't be cast with no artifact around); `TargetMin$`/`TargetMax$` are now 1 only when it was
  paid, as in Forge's own Jilt. All 34,469 scripts were scanned for the three mistakes: no others.
- `forge-game/.../zone/MagicStack.java`: the 50-round rule for endless loops starts counting again when a library is smaller than it
  has been since the counting began: such a chain (Drogskol Reaver with Sheoldred, the Apocalypse) ends with an empty library. A
  loop that puts its cards back is still a draw.
- `forge-game/.../ability/effects/PeekAndRevealEffect.java`: "each player reveals the top card of their library" (Selvala, Explorer
  Returned) left out the library's owner and showed the activating player every card twice. Everyone now sees each card once. And one
  short library no longer cuts the number of cards down for the players after it.
- `forge-ai/.../ability/EffectAi.java`: the AI never cast a permanent whose own enter trigger makes an effect without `AILogic`
  (Kardur, Doomscourge; Seismic Elemental; 27 scripts). It now sees such a trigger as no reason to hold the card.
  It also pays "or your creatures can't attack this" (Jace, Multiverse Architect) only when the attack it is about to make goes there.
- `forge-ai/.../ability/DrawAi.java`: no draws of its own while an opponent's Notion Thief or Hullbreacher takes them (a one-card rider is
  still fine), and a planeswalker's draw that costs no loyalty is used with a full hand too.
- `forge-ai/.../AiAttackController.java` (new method `attackOthersWithLeftOut`, called from `AiController.declareAttackers`): the AI
  sends its whole attack at one player; a creature that can't attack that player (Assault Suit, Rite of the Raging Storm) stayed
  home. Those creatures, and only those, now get a second look at the other players.
- `forge-game/.../card/Card.java`: type changes were added up by timestamp even when Forge had applied one later because it depends
  on another (CR 613.8b), so Song of the Dryads under Blood Moon was a Forest. A change that was applied late is now counted late;
  everything else goes by timestamp as before.
- `forge-ai/.../SpecialCardAi.java` (Ugin, the Spirit Dragon), `ability/DamageAllAi.java`, `ability/PumpAllAi.java`: in a Team battle
  the AI weighed its sweep against its own permanents only, and swept its ally's board. The whole team's permanents count now.
- `cardsfolder/s/shredders_armor.txt` (G-1): one colon too few, so Forge read "ActivationLimit$ 1" as the name of the target: equip had
  no once-a-turn limit and showed script code. All Equip, Crew, Casualty, Specialize and Flashback lines with a parameter were
  checked against CardFactoryUtil and GameActionUtil: no other is in the wrong field.
- Prompts that named the wrong kind of target (G-10: `rides_end`, `swat_away`, `team_avatar`, `mjolnir_storm_hammer`) or had broken or
  missing words (G-11: `leatherhead_swamp_stalker`, `revival_of_the_ancestors`, `wizards_staff`, `mjolnir_hammer_of_thor`,
  `hulkbuster_armor`, `bilbos_ring`, `chocobo_kick`, `swooping_pteranodon`, `equipoise`, `recursive_recruitment`,
  `typhoid_mary_fractured`, `chandra_spark_hunter`, `perilous_snare`, `pride_of_the_road`, `songcrafter_mage`): words only.
- `forge-game/.../ability/effects/StoreSVarEffect.java` (0.3.3, checklist D54): join forces cards (Minds Aglow, Collective
  Voyage, Alliance of Arms, Shared Trauma, Mana-Charged Dragon) log each payment ("Alice pays {3} for Minds Aglow (3 so far)").
  One call after the total is stored, and one new method. Test: `LiveTests rowsJoinForces` (needs the patches compiled).

- `cardsfolder/t/trade_secrets.txt` (0.3.3, checklist F-13): the targeted opponent decides after each round whether to repeat
  (the card's text), instead of naming a number before seeing any card. A `Repeat` with an optional question to that player.
  `AICheckSVar` keeps the AI's old choice: it casts it only to run an opponent out of cards (`RepeatAi` alone always says yes).
- `cardsfolder/t/tempt_with_immortality.txt` (0.3.3, checklist F-19): `StackDescription$ None` on the two later steps, whose
  generated text read "return up to zero creature card you controls from their graveyard". The first step says it all.
  Both are played with the patched script by `LiveTests rowsPatchedScripts` (it reads these files, not the packed cards).
- `forge-ai/.../ComputerUtilMana.java` (0.3.3, checklist PC-3, PC-15, PC-16, PC-19, PC-5). (1) A test payment puts the mana pool's
  colour conversions back when it is done: it used to leave those of the card it asked about (Vizier of the Menagerie's "as
  though it were mana of any type") on the real pool, and the next spell was paid with them. (2) For a person's Auto only
  (`KeptForCost`): a source that sacrifices for mana never gives up a target of the spell, nor the last permanents the
  spell's own cost has to sacrifice (Phyrexian Altar with Village Rites), also when its mana pays for a Signet
  or in the Signet's own payment window (`MagicStack.getPaying`: what is being paid for, set by `PlaySpellAbility.playAbility`). (3) For a person's Auto, an "any colour" source
  that pays generic mana makes the colour of most of their permanents and of the card being paid for; their hand never
  decides a colour, because the log shows it to everyone. (4) `getManaAbilitiesToPayCost`: the abilities behind
  `getManaSourcesToPayCost`, so the bridge can tell a pain land's free {C} from its painful mana. AI seats: only (1) changes.
  New classes to swap in besides ComputerUtilMana: `ComputerUtilMana$KeptForCost.class`, `ComputerUtilMana$KeptForCost$1.class`.
  Tests: `LiveTests rowsPayConversions rowsPayPain rowsPayKept` (bridge/test/mtgar/bridge/RowsPayTests.java).
- `forge-core/.../token/TokenDb.java` (0.3.3, PC-10h): a token's artwork is picked with a random source of its own. Drawn from the
  game's, it counted as a random event and Undo refused after Deadly Dispute. Test: `LiveTests rowsPayWords`.
- `forge-game/.../player/PlaySpellAbility.java` (0.3.3, PC-10c): playing a mana ability no longer clears the mana pool's colour
  conversions, which the payment it belongs to still needs (Mycosynth Lattice: the second Island paid nothing). Three
  lines. Test: `LiveTests rowsPayConversions`. Also (0.3.3, E-10): a card a person casts from face down in exile is told to the
  stack (`MagicStack.setCastFaceDown`). When the stack refuses the spell after the payment, the log says "A spell" and the card is
  face down again; the log named it for everyone. Test: `LiveTests rowsRefusedFaceDown`.
- `forge-ai/.../PlayerControllerAi.java` (0.3.3, A-103 and ST-11): `chooseCardsForConvokeOrImprovise` also runs when the
  bridge asks "could this person pay?" for a human seat. For those seats it now counts every untapped creature (artifact for
  improvise, both for waterbend) that makes no mana, instead of planning the AI's blocks: Clever Concealment with four
  creatures glows on an opponent's turn, waterbend spells and Chord of Calling's X count what can be tapped, and a convoke
  card on a big board no longer takes seconds per step. AI seats are unchanged. Tests: `LiveTests affordHelpers affordBigBoard`.
- Log lines and damage events (0.3.3, checklist rows D15, D25, D64, D78, D87): `forge-game/.../card/Card.java`
  (`addDamageAfterPrevention`): `GameEventCardDamaged` was fired for creatures only, so nothing told the log or the table about
  damage to a planeswalker or a battle; it is now fired once for each damaged creature, planeswalker or battle.
  `event/GameEventDoorChanged.java`: the log names the door that was (un)locked, not the whole room. `zone/MagicStack.java`
  (`resolvedText`) and `GameLogFormatter.java`: the "resolved" line of an ability that gave its own card away (Wishclaw
  Talisman) is the text from before it resolved, because afterwards it was worded from the new controller's side; and
  something that fizzled says what that meant (a bestowed or mutating creature entered as a creature, an Equipment wasn't
  attached, anything else did nothing) instead of "X ability fizzles". No rules change. `GameLogFormatter.java` also writes a line of its
  own for each player's attackers and blockers (F-17: Team battle gave the ally's to you), names a card put from another player's
  library onto the battlefield (F-8, Bribery) and leaves out steps that are skipped (F-32; `phase/PhaseHandler.java` marks them
  "Skipped"). `ability/effects/RepeatEachEffect.java`: who accepts or declines a tempting offer (F-9). Tests: `LiveTests rowsLogSpells
  rowsLogFizzles rowsLogDamage rowsLogTaken rowsLogOffer rowsLogTeamCombat` (bridge/test/mtgar/bridge/RowsLogTests.java).
- Choices the card doesn't give: `rikala_homarid_king` (G-20), `berta_wise_extrapolator`, `virtual_assistant`, `carrion_cruiser` and its
  sibling `the_weaver_king` (G-22) could be declined; `temporal_intervention` (G-21) could target its own caster. A choice from a
  graveyard needs `Mandatory$ True`: without it Forge lets the player cancel even when `Optional$` is gone.
- `forge-ai/.../SpecialCardAi.java` (Fell the Mighty, which also ignored the AI's own creatures), `ComputerUtilCard.java` and
  `ability/ChooseColorAi.java` (Wash Out), `ability/ChooseNumberAi.java` (By Invitation Only, Expel the Interlopers),
  `ability/TapAllAi.java`: the AI's allies count in a Team battle, as in DamageAllAi above.
- `forge-ai/.../AiAttackController.java` (`notNeededAsBlockers`), `AiController.java` (AI-1): on a big board the AI ran out of thinking
  time and then attacked with nothing or passed. Choosing who stays home may use half of the time that is left, the search for more
  plays stops at half time once one is found, and running out of time while comparing plays the best one so far.
- "Target opponent" on the card, any player in the script: `the_torment_of_gollum`, `down_for_repairs`, `dread_rider`, `pilfering_imp`,
  `dispossess`, `corpse_traders`, `orcish_squatters_avatar`, `rag_man`. You, and an ally in a Team battle, are no longer offered.
- `forge-ai/.../ability/TapAllAi.java` (`doTriggerNoCost`): the counts of the AI's side and its opponents' were the wrong way round, so
  the AI never cast a creature that taps yours when it enters (Githzerai Monk, Subjugator Angel) while you had any. With a target it
  counts only what would be tapped, and no longer adds null when nobody can be targeted. `cardsfolder/s/silt_crawler.txt`: `AILogic$
  Always`, because it taps only its own lands and the AI should go on casting it.
- `forge-gui/res/cardsfolder/c/crashing_wave.txt` (0.3.3): `Announce$ X` added. Its Waterbend {X} is an additional cost, which
  Forge adds only when paying, so without the announcement X was never asked for and was always 0 (no creature could be
  tapped). Foggy Swamp Visions and Waterbender's Restoration have it already. Also `MinChoiceAmount$ 1`: the three stun
  counters go on any number of tapped creatures, not on exactly three. Test: `LiveTests affordWaterbendX`. Text only: the card's
  sentence is its `SpellDescription` and what the stack and the log say (Forge's script has none, and the stack said "among three
  tapped creature an opponent controlses"). Test: `LiveTests rowsCastStackText`.
- `cardsfolder/b/blessing_of_frost.txt`, `i/invasion_of_alara_awaken_the_maelstrom.txt`, `h/haphazard_bombardment.txt` (0.3.3, text
  only): the stack said "among three creature you controls" where any number may be chosen, how many cards Blessing of Frost would
  draw before the counters were there, and that Awaken the Maelstrom copies itself. Now the card's own words (Blessing of Frost
  with the number of counters). Haphazard Bombardment asked "Choose a card" for four permanents. Test: `LiveTests rowsCastStackText`.
- `forge-gui/.../gamemodes/match/input/InputSelectCardsForConvokeOrImprovise.java` (0.3.3, PC-7b): the waterbend question said
  "You may select up to -2 more artifact or creature(s)"; the subtraction was the wrong way round. Only that line differs
  from Forge's. Convoke and improvise have no such limit. Test: `LiveTests affordWaterbendX`.
  A creature's own free enter trigger with nothing to tap, or nobody to target, no longer holds the creature back (`isOwnEnterTrigger`).
  `simulation/LegalityGuard.java` (`etbWithoutTarget`) held it back before that was asked (Tempest Caller against Leyline of Sanctity):
  a creature whose trigger only taps is let through there. Cards like Oblivion Ring still wait for a target.
  The targeted versions choose the opponent with the most to tap (`opponentToTap`), in the trigger and in the spell (Sleep); they looked only
  at the one with the most life, whether that one could be targeted or not.
  A spell without a target (Blinding Light, Deluge) counts what every opponent has.
  In its own turn the AI needs an attacker that the spell doesn't tap as well.
- `forge-ai/.../ability/DamageAllAi.java` (`killsOwnTeam`): "don't kill yourself" looked at the AI's own life only. An AI ally in Archenemy
  could kill you with damage to every player; in a Team battle, where each of the two takes the damage from one life total, it counted
  half of it.
  A rival team that shares its life is counted the same way, and X is the least that kills them, also when
  the damage to one of them is prevented (`diesWithTeam`) or Obosh doubles it for an odd mana value only (`leastLethalX`).
  A fixed amount is tried as it is, not from 1 up (`determineOppToKill`): the AI killed itself or its own team with Flame Rift when less
  damage would have killed only a rival.
- `forge-ai/.../simulation/LegalityGuard.java` (`killsOwnSide`), asked by `AiController.java` (`saSideEffects`) for every play: what a card does
  to each player (damage, life loss, draws from too small a library) is added up over the whole card and its own enter trigger. The AI
  doesn't play it when it, or its team, would lose, or when that can't be worked out (a part with a condition counts as if it happens): Crushing Disappointment at 2 life, Howling Banshee at 6 for a team, Prosperity with
  an ally whose library is nearly empty, and what counts something of each player's (Sunspine Lynx, Stronghold Discipline). Taking an opponent along doesn't change that,
  except when the AI itself survives and no opponent does (Archenemy, where each hero has their own life): then its team wins, unless a human teammate would
  die. "May draw up to
  two" (Truce) doesn't count.
  Poison counters for each player count too (Ichor Rats at nine), and so does the X paid for a creature (Exocrine: X damage to each player when it enters).
  The creatures it would kill are judged with that mana value too (`withX`): Fault Line with Obosh could kill the AI itself.
- `forge-game/.../card/Card.java` (`staticReplaceDamage`): the AI knew that Obosh doubles damage to players, but not to creatures
  and other permanents. An X spell still in hand isn't counted as doubled: its real mana value isn't known there.
  `ComputerUtilCombat.java` (`dealsDamageAsBlocker`): a double-strike blocker's second strike was worked out from the first one's result,
  so Furnace of Rath or Obosh doubled it twice (6 times the power, not 4) and Lashknife Barrier took 1 off twice.
- `forge-ai/.../SpellAbilityAi.java` (`chkDrawbackWithSubs`): with the scripts above, a target that belongs to a kicker or another extra cost
  has a maximum of 0 when that isn't paid. The AI took that as a reason against the whole spell (`DestroyAi`), or chose a target anyway
  that made the cast illegal (`DiscardAi`). Such a part is passed over now, for `Count$Kicked` and `Count$OptionalGenericCostPaid` only.
  And for `Count$PromisedGift`: without a gift `TapAi` always turned Mind Spiral down, and `ChangeZoneAi` could turn Into the Flood Maw down
  in combat. The other Gift cards with such a part weren't blocked.
- `forge-ai/.../AiController.java` (`playWhenOutOfTime`, AI-1): the play made when time runs out goes through the same guard as every other
  play, needs its targets in every part, and is the one the rollouts chose when they had finished.
  The same after an error in the comparison (`playAfterFailedComparison`); a second error there means pass.
  The same in a response (`chooseReactively`): out of time while comparing, the AI passed with its counterspell in hand.
  Responses on another player's turn (`chooseReactively`) too, after an error and when the turn's time for comparing is used up; and the
  approved plays that stand in for a discovered one the guard turns down are looked at again.
- `forge-game/.../ability/effects/CountersPutEffect.java` (0.3.3): when counters are divided among creatures chosen on resolution
  (Crashing Wave, Invoke Justice, Vastwood Hydra), "how many on this one?" offered all of them each time. With two creatures the
  second could get none, and with three creatures an extra counter was made. Each question now leaves one for every creature
  still to come, since each chosen creature gets at least one. Only that maximum differs from Forge's. Tests: `LiveTests affordWaterbendX
  affordDivideCounters`.
- `forge-game/.../GameAction.java`, new `forge-game/.../SecretExile.java` (0.3.3, FC8: other players could read a card exiled face
  down): Forge moved the card to exile face up and turned it face down afterwards, and the board can be sent in between. One line
  in `changeZone`, just before the card enters its zone, turns it face down there when the effect says so (`ExileFaceDown$ True`,
  foretell, heist, a card conjured face down). What the effects do afterwards is unchanged. Test: `LiveTests rowsFaceDownMove`
  (bridge/test/mtgar/bridge/RowsViewTests.java).
  Same class and `forge-game/.../ability/effects/PlayEffect.java` (0.3.3, FC7: with Rabble Rousing the others could read the hidden
  card while its owner was asked "Do you want to play it?", and after a No): Forge turns the card face up in exile before it asks.
  PlayEffect tells SecretExile, and the bridge (ViewJson, CommanderTrack) shows such a card as face down to everyone else until it
  leaves exile. New: a card that wasn't played after all (nothing castable, or the cast was cancelled) is face down again; Forge
  left it face up. Test: `LiveTests rowsPlayHidden`.
  A cast cancelled at its targets or payment puts another object of the card back into exile, face up for a moment: SecretExile knows
  the card by its id too. Test: `LiveTests rowsCancelGonti`.

- `cardsfolder/s/scroll_rack.txt`, `a/apple_of_eden_isu_relic.txt` (0.3.3, FC8): both cards say "exile ... face down", but Forge's
  scripts exiled the cards face up, for everybody to read. Added `ExileFaceDown$ True`, and who may look: `WithMayLook$ True`
  (Scroll Rack: "look at the exiled cards"), `MayLookAt$ True` (Apple of Eden: the cards you may play). Test: `LiveTests rowsScriptFaceDown`.
  Scroll Rack's second part is silent on the stack: after the whole text it added "You look at the top zero cards of your library."
  Test: `LiveTests rowsCastStackText`.
- `cardsfolder/j/jeskai_infiltrator.txt`, `b/become_anonymous.txt` (0.3.3, FC8): "in a face-down pile", but the creature itself went to
  exile face up; only the cards from the library were face down. Added `ExileFaceDown$ True` to that line. Its name was public anyway.
  Test: `LiveTests rowsScriptFaceDown`.

- Hidden cards in the log (0.3.3): everyone at the table reads Forge's log. `forge-ai/.../ComputerUtil.java` (new here; two places in
  `handlePlayingSpellAbility`) and `zone/MagicStack.java` (`logText`, `isSecret`, `returnStrandedSpell`, `abortIllegalAddition`): a cast that
  came to nothing named the card, also one from the AI's hand. It says "A spell" now unless the card was face up in an open zone. A card the
  AI had face down in exile goes back face down (it came back face up); the cause `ExileFaceDown` is there for `SecretExile`, which turns
  it before it arrives. `player/Player.java` (`discard`): a discarded card that goes on top of the library (Library of Leng) is "a card".
  Test: `LiveTests rowsLogSecretCasts`.

- `forge-game/.../LeftGameStop.java` (new), `zone/MagicStack.java` (`resolveStack`), `GameAction.java`
  (`startGame`, `runPreOpeningHandActions`, `runOpeningHandActions`), `phase/PhaseHandler.java` (declare blockers), `ability/effects/ControlGainVariantEffect.java`
  (0.3.3, E-1: a game that never ended after somebody left): an effect that asks a player who left for ever is stopped and the
  others play on (`GoneSeat` in the bridge counts and throws), and four loops through the turn order no longer wait for a
  player who is gone (the next one starts the game). Tests: `LiveTests leaveOptional leaveKinds leaveMulligan leaveToss leaveTurnOrder leaveUnknown`. Plain Java.
  The log says "was stopped partway" (`resolveStack`), and `ability/effects/PlayEffect.java` cleans up in a finally: the face-down card it asked
  about is face down again, a player controlled for the cast is free again. Test: `LiveTests leaveSecret`.

- `forge-game/.../ability/effects/RollDiceEffect.java` (0.3.3, E-1; rewritten for the newer Forge, see above): changing a die roll (Night Shift of the Living Dead,
  Xenosquirrels): "Pay 1 life?" answered No came back for ever, and when the first payment made the second impossible the game
  looped without a question, also for an AI. A payment that isn't made: not this card for this roll, and each roll is offered once.

- `forge-game/.../Match.java` (`prepareAllZones`), `mulligan/MulliganService.java`, `phase/PhaseHandler.java` (`isSkippingPhase`)
  (0.3.3, E-1): leaving before turn 1: at the companion question the players are read from a copy of the list (an internal error
  for everybody before), and the free first mulligan and the skipped first draw go by how many players started. One line each.
  Test: `LiveTests leaveCompanion`.

- `forge-game/.../phase/PhaseHandler.java` (`beforePriority`, 0.3.3, J-2): who conceded while another person was asked, or while an
  AI was thinking, is out before the next player gets priority (set by `LiveGame`). Two lines. Test: `LiveTests leaveMeanwhile`. Plain Java.

  Tests: `LiveTests diceDecline leaveDice`. Plain Java.
  Test: `LiveTests rowsLogSecretCasts`. `returnStrandedSpell` also keeps what ties the card to exile (J-14, `CastTies`, noted by
  `GameAction.changeZone` before the card moves): the permanent that exiled it (hideaway), its foretold or plotted mark, its counters, and
  the effects in the command zone that let it be played ("you may play it this turn", `ExileOnMoved$ Exile`: Abbot of Keral Keep). Without
  them it could never be played again. `trigger/TriggerHandler.java` (new here; only `forgetStackMoves`): nothing triggers on the way to the
  stack and back of a cast that is reversed. `card/Card.java`: `keepPlotted`. Test: `LiveTests rowsRefusedLinks`.
- `forge-game/.../mana/ManaCostBeingPaid.java` (0.3.3, found with a player's Eluge report): "costs {U} less" (`subtractManaCost`:
  Eluge, Khalni Hydra, Offering) took nothing off a hybrid or Phyrexian symbol of that colour, only off a plain one or
  generic mana, so Mental Misstep ({U/P}) cost its full price with a flooded land. Order now: the plain symbol, a hybrid one
  ({U/R}, {2/U}), generic mana, and a Phyrexian one ({U/P}, {U/R/P}) only when no generic mana is left: that one can be paid with
  life, so Tezzeret's Gambit stays {2}{U/P} instead of {3}. Costs without such a symbol are reduced exactly as before. Tests:
  `LiveTests elugeSymbols elugeSorceries elugePhyrexian` (bridge/test/mtgar/bridge/Reports3Tests.java). Plain Java; class
  `forge/game/mana/ManaCostBeingPaid.class`.
- `forge-game/.../GameAction.java`, `ability/effects/TokenEffectBase.java`, `trigger/TriggerHandler.java`, `card/Card.java` and
  the new `staticability/BlockTextSources.java` (0.3.3, GitHub issue 6: 11 Mondraks, 6,144 tokens entering one by one): the
  first token of an effect enters as in Forge. When no replacement effect applied to it, plain tokens just like it follow
  without asking again, static abilities are applied once when all are there, and what they trigger waits until then (each
  token still triggers for itself). One by one as before: tokens with static abilities or replacement effects of their own,
  with counters or attached to something, blocking, attacking with a choice whom to attack, whenever the battlefield gives the
  first one another card type or controller (Bello), and whenever a replacement effect looks at the board (Kira Nerys). Separately,
  `Card.getAbilityText` searched the whole table for "can't be blocked by" texts for every creature; within a
  `BlockTextSources.open(game)` scope that search is made once. Careful with a newer Forge: triggers that check a token's
  power (Elemental Bond) read the copy made of it during the batch, before an anthem counts. That is right only because
  `CardZoneTable.triggerChangesZoneAll` renews those copies (`updateLKI`); without that they go wrong with no error, only
  `tokensSeen` shows it. Tests: `LiveTests tokensTogether tokensSeen tokensMore tokensPause
  tokensHelm`, the big cases by name: `tokensReport` (the reporter's own board) `tokensBig tokensWarden tokensGrowth` (bridge/test/mtgar/bridge/TokenBatchTests.java). Plain Java.
- `forge-ai/.../ComputerUtil.java` (0.3.3, F-64): in a vote on permanents in play (Council's Judgment, Trap the Trespassers,
  Prime Minister's Cabinet Room) an AI votes for, or joins a vote for, a card its team doesn't control. When all of them are
  its own it joins an open vote, so it loses one card and not two. Votes on cards in a graveyard are as before.
- `forge-ai/.../ability/DestroyAllAi.java` (0.3.3, F-65; also has the team change above): a wipe without a target is judged
  against all rivals together, one with a target against each rival in turn. Forge only ever looked at the first rival. An AI
  that would lose more than any single rival keeps it, unless their next attacks together would kill it.
- `forge-ai/.../ability/RepeatEachAi.java`, `ChooseCardAi.java` (0.3.3, F-67): "each player keeps some, the rest goes" (Promise
  of Loyalty, Single Combat, Divine Reckoning) isn't cast when the AI's side would lose about as much as its rivals together.
  `ChooseCardAi.java` (F-70): "all damage is dealt to the chosen permanent instead" (Gideon's Sacrifice) waits for blockers and
  is cast when it saves the AI or more than it costs; the cheapest one takes the damage.
- `forge-ai/.../ability/ChooseTypeAi.java` (0.3.3, F-71): an instant that pumps its creatures of a type waits for blockers, or
  answers something that would kill them.
- `forge-ai/.../ability/CountersMoveAi.java` (0.3.3, F-75): the AI can move counters between two targets (Tidus, Daghatar).
- `forge-ai/.../ability/CountersPutAi.java` (0.3.3, F-76): an amount that is rolled as part of the cost isn't looked up before.
  Tests for all of these: `LiveTests aiVoteOwn aiWipeAnyRival aiMustPickRival aiKeepOne aiShieldWaits aiTeamPumpWaits
  aiLifeForCards aiTwoGames aiMoveCounter aiDiceAmount` (bridge/test/mtgar/bridge/AiChoiceTests.java). Plain Java; the desktop
  jar and the Android build need the classes of these files.
- `forge-ai/.../ability/ChangeZoneAi.java` (0.3.3, F-66): "exile target permanent, it comes back" that can't be declined
  (Flickerwisp) takes a rival's best permanent, or its own creature with a good "when this enters", not its own land. Another
  target it has to pick on the battlefield is a rival's best, and only without one the cheapest of its own.
- `forge-ai/.../ability/DestroyAllAi.java`, `ComputerUtil.java`, `ComputerUtilAbility.java` (0.3.3, fb-0072): "if X is 5 or more, destroy
  all other creatures" (Martial Coup, White Sun's Twilight). When that wipe is right and the AI has the mana, it casts the card for
  the wipe before the mana goes elsewhere; when it is right but the mana isn't there yet and the AI survives the next attacks, it
  waits. Test: `LiveTests aiWipeAtX`.
- `forge-ai/.../ability/CountersPutAi.java`, `ComputerUtil.java` (0.3.3, fb-0071): "sacrifice two other artifacts and/or creatures: put an
  indestructible counter on this" (Mondrak, Zopandrel). The AI uses it when the creature would die, or at the end of the turn before
  its own, only ever gives up small tokens, and not when paying with life could leave it below 5. Test: `LiveTests aiIndestructible`.
- `forge-ai/.../ability/CountersProliferateAi.java` (0.3.3): the AI refused every "do something, then proliferate" (Tidus' card, Tezzeret's
  Gambit, Volt Charge): Forge rates a creature with a counter 1 and wants more than 30. As a follow-up it is no reason to say no any more,
  except when the spell's Phyrexian mana could leave the AI below 5 life; a spell that starts with it (Contentious Plan) needs one
  thing the AI would choose (a rival's stunned Sol Ring isn't), or Forge's old rule: counters worth its mana cost. Abilities that only proliferate (Karn's Bastion, Contagion Engine), Ripples of Potential (phases out what got a counter), modes, and what gets a counter are as in Forge. Test: `LiveTests aiProliferate`.
- `forge-core/.../util/Lang.java` (0.3.3, fb-0072: "Destroy all nonisremembered creatures" in the log): "not the ones the script noted down"
  (IsRemembered, IsImprinted, ChosenCard, ChosenCardStrict, TriggeredCard, TriggeredTarget) reads "other". Test: `LiveTests logOtherWords`.
- `forge-ai/.../AiController.java` (`playsFoundInTime`, 0.3.3): when the time is up, the thread that waits for the plays gave up a moment
  before the one that had found them. It waits up to 0.1 s longer and takes what can still be cast, and with no time left
  to compare Strong makes the first play in its own order. Test: `LiveTests aiLatePlay`.
- `forge-ai/.../ComputerUtil.java` (`hasLegalTargetsAsCast`), `AiController.java` (0.3.3): a card with one target more when its gift is
  promised (Mind Spiral, Into the Flood Maw) was refused with the gift, because the promise is read from the card's cast and that is
  empty while the card is in the hand. Test: `LiveTests aiGift`.
- `forge-ai/.../ability/LifeLoseAi.java` (0.3.3, F-72): an ability it can use again and again (Xantcha) and that costs only its
  own life stops at 10 life instead of 3. A teammate's life counts like its own (an ally's Xantcha in Team battle).
- `forge-ai/.../ability/ChangeZoneAi.java`, `simulation/FlatMonteCarloPicker.java` (0.3.3, F-74, two games at once in one app):
  the cards planned for Intuition are kept per player and not in one list for all games; the playout limit is per thread.
- Whole numbers in huge combo turns (0.3.3, checklist A-139 to A-142): new class `forge-core/.../forge/util/BigNum.java`; damage, life,
  counters, power and toughness and effect amounts are added and multiplied through it and stop at 1,000,000,000 (and -1,000,000,000)
  instead of wrapping past 2,147,483,647. Before: two unblocked 1.2-billion attackers left the opponent at 100 life, doubling 1.2
  billion counters stopped the engine, a creature near the limit died to Giant Growth, Beacon of Immortality said "becomes -1294967296".
  One limit everywhere, chosen so that two such numbers still fit in an int; below it every sum is what it was. Only the lines that name
  `BigNum` differ from Forge's (search for `forge.util.BigNum`; there are no import changes, so a newer Forge merges line by line), in:
  forge-core `util/Aggregates` (`sum`); forge-game `GameEntity`, `GameEntityCounterTable`, `Game`, `GameAction` (lifelink over several
  hits), `card/Card`, `card/CardDamageTable`, `card/CardDamageHistory`, `card/CardLists` (total power), `player/Player`,
  `ability/AbilityUtils` (`doXMath`, sums), `ability/effects/LifeGainEffect`, `LifeLoseEffect`, `CountersRemoveEffect`,
  `CountersRemoveAllEffect`, `replacement/ReplacementHandler`, `trigger/TriggerCounterAddedAll`, `TriggerDamageDealtOnce`,
  `TriggerDamageDoneOnce`; forge-ai `ComputerUtilCombat` (the AI's forecast of an attack; and `getEnoughDamageToKill`, which tried
  every amount from 1 up, so a billion-power attack into a billion-toughness blocker froze the game: after 10,000 it now halves the rest).
  `ability/DamageAllAi`: "damage to everything" (Time Bomb, Chandra, Flamecaller) tried every amount too: up to 1,000 as before, above
  that only the highest amount the AI and its allies survive and the highest that spares the AI itself and human teammates, or a few doublings when it picks X (tests `bignumBomb bignumFlamecaller
  bignumSweepSmall`). `simulation/XChoice` (`sweepPlan`): the search of the AI tried every X of a Planeswalker's "-X: X damage to each
  creature" as well; now only the X at which another creature dies, with the same answer (tests `bignumXChoice bignumFlamecallerSearch`).
  Forge also fires "a counter was added / removed" once per counter: a billion of them never ended. After 10,000 in one go
  (`BigNum.EVENTS`) the rest are left out, except the last one removed; the "one or more counters" triggers still see the full amount.
  Tests: `LiveTests bignumAttack bignumDouble bignumGrowth bignumBeacon ...` (bridge/test/mtgar/bridge/BigNumberTests.java). Plain Java. A
  local desktop jar needs the classes of all these files swapped in together (forge-core's `BigNum` first of all); the Android build needs
  forge-core, forge-game and forge-ai rebuilt.
- `forge-game/.../cost/CostSacrifice.java` and `staticability/StaticAbilityCantSacrifice.java` (0.3.3, GitHub issue 6, second half:
  with 11 Mondraks and 6,144 tokens every question took minutes): Mondrak's "sacrifice two others" counted all 6,144 tokens,
  and for each of them walked every card in play for a "can't be sacrificed". A fixed amount now stops counting when it has
  enough, and the cards with such an ability are found once per count. The answers are the same. Tests: `LiveTests
  tokensSacrifice`, times in `tokensReport`. Plain Java.
- `forge-game/.../trackable/TrackableTypes.java` (GitHub issue 6): the tracker no longer keeps every CombatView of a game. One is made for each change of the combat and nothing removed them, so an attack with 6,144 creatures ran out of memory.
- `forge-game/.../Game.java` (GitHub issue 6): `holdCombatView()`: while it is open `updateCombatForView` waits, and closing it makes the view once. Used by BridgeController for declaring attackers and blockers.
- `forge-game/.../combat/Combat.java` (GitHub issue 6): dealing combat damage looked through all attackers for every attacker before asking whether it is one of the two cards (Butcher Orgg, Cunning Giant) that need to know. The card's ability is asked first now, with the same answers. Test: `LiveTests tokensDamageCards`; the time is in `tokensBig`. Plain Java.
- `forge-core/.../card/CardDb.java` (after 0.3.3, fb-0098): a card's second name (`FlavorName`) that is in no loaded set file is
  skipped when the names are indexed. One missing or damaged set file threw `NoSuchElementException` there and no card loaded at all.
  Android's forge-core needs it too (its build patches forge-game only). Test: `LiveTests missingSetFile` (PlayerReportTests.java).
- `forge-game/.../ability/effects/VillainousChoiceEffect.java` (new here, for 0.3.4, fb-0200): the game log says what each player chose for a
  villainous choice, with the names in it ("Ann's villainous choice (Davros, Dalek Creator): Ann discards 1 card."). Nothing said it before.
  Plain Java. Tests: `LiveTests villainousLog villainousWords`.
- `forge-game/.../GameLogEntry.java` (new here, for 0.3.4, fb-0069): each entry of the game log also keeps the clock time it was written
  (`at`); Forge's own constructors stay. The saved log prints it (AppServer.logText). Test: `LiveTests rowsLogTimes`.

- **Smarter AI** (forge-ai, for 0.3.4). Every change has a switch in `SmartAi.java`. On in the app are all but those in `OFF`, which didn't win
  games against the old AI (whom to attack: 46 % of 150; trades by share of the starting life: 47 % of 195). A player can turn the first one on for one game in Play setup ("AI attacks: Spread around",
  `SmartAi.turnOn`). `AiDuel` turns them on and off to play old against new: `tools/ai-duel.py`. Tests: `LiveTests ai...` (AiChoiceTests.java). Ideas marked (R) are RageOfAbyss's,
  written anew here: by what a card does, without card names. New files: `SmartAi`, `SmartTiming` (Pact spells, borrowed creatures),
  `SmartBlink` (R: exile and return, played at all and only for a gain, a blink inside a blink counts for nothing: fb-0387; soulbond partner), `SafeDecision` (an error while the AI only thinks costs it that decision, not the game; not once the board has changed), `SmartOverload` (R), `SmartLand` (R: the
  colour the hand is short of). Copies of Forge's files with our changes marked "smarter AI": `AiBlockController` (gang blocks that
  stopped at the first attacker, and a triple block ruled out once for all (R); trades by share of the starting life), `ability/CounterAi`
  (what is worth a counterspell, per AI style), `ability/ControlGainAi` (R: two steals, two targets), `ability/BondAi`,
  `ability/TapAiBase` (the attacker of the player whose turn it is). Changed in files already here: `AiAttackController` (whom to attack,
  by what the attack does), `ChangeZoneAllAi` and `DestroyAllAi` (no wipe while safely ahead), `ComputerUtilAbility` (R: attack taxes under
  pressure and mana rocks early), `PlayerControllerAi` and `AiController` (R: combos of the list without Strong AI; the deck-aware opening hands were on already, `AiProps.FLAT_MC_MULLIGAN`;
  a full hand whose spells the deck's mana can never pay for goes back; a forced discard keeps one attack tax).
  `SmartPlan` (switch "plan", fb-0149, fb-0109): a small group of the cards marked `AI:RemoveDeck:All` is played without Strong AI, chosen
  by effect: a search of the own library for one card (Vampiric Tutor), a fixed amount of mana for a spell of the same turn (Culling the
  Weak), a creature or artifact put into play from the own hand or graveyard (Through the Breach). Called from `AiController`,
  `ComputerUtil`, `ComputerUtilAbility` and `ability/ChangeZoneAi`. Tests: `LiveTests aiPlan...` (AiPlanTests.java); decks for `AiDuel`:
  `bridge/test/combo-decks` (`-Dduel.decks=`).
  `SmartCasts` (switch "casts", 0.3.6): the list of cards marked `AI:RemoveDeck:All` that the AI plays in spite of the mark; Forge's card
  files stay as they are. Each was tried with and without the mark on boards of its own (bridge/test `AiCastScreen`; how to run it is in
  its header). A card that needs help has a small rule: `SmartOutlet` ("sacrifice a creature: ...", used for a creature that is lost
  anyway, a win, or a clearly better creature; hook in `ComputerUtil.chooseSacrificeType`), `SmartSpells` (Beast Within, X wipes, Rakdos
  Charm, Goblin Recruiter's order, attack and defence tricks), `SmartRedirect` (Bolt Bend and its kind; `chooseNewTargetsFor` in
  `PlayerControllerAi`). `SmartMore` (cards with a moment of their own: Past in Flames, Ad
  Nauseam, Final Fortune, Synthetic Destiny), `SmartAbilities` (abilities of permanents: Scroll Rack, Isochron Scepter, Mirror Entity),
  `SmartMoments` (cards that wait for their moment: Summoner's Pact only when lands alone pay for it at the next upkeep, Turnabout for the
  win, Reverse the Sands, Mandate of Peace; `first` = asked before the card it helps takes the mana; Split Decision answers the AI's own
  spell, hook in `AiController`, vote in `ComputerUtil.vote`), `SmartReturns` (cards that hurt their own player in whole games and may only
  be cast or used when they don't: Unspeakable Symbol, Claws of Gix, Winnowing) and, when all of these and Forge's own AI say no, `SmartAny`: it adds up what each part of a spell or ability is worth and casts it when the
  sum is clearly good. `AiCostDecision` (new patch) keeps the right cards when a cost discards or reveals. `SmartAi.playsAnyway` tells
  tests and our own reports (never the player) which marked cards are played: this list, lands, counterspells, and the groups above. To add a card: screen it, add its name to the list, and give it a board in `AiCastTests` when it has a rule.
- Next update: 86 more marked cards in `SmartCasts.PLAYS` (fogs, "draw a card" tricks, Cataclysm, Death Cloud, Gather Specimens, Bioshift,
  Dust of Moments and Timecrafting for suspended cards ...), rules in `SmartMoments` and `SmartReturns`. The number for Volcano Hellion is what
  kills its target (`PlayerControllerAi.announceRequirements` gave the mana left over). `AiController`: "the spell whose token pays for the
  next one goes first" now looks at the mark and the rule: it cast Covetous Elegy for a Treasure and gave up the AI's own creatures. Tests
  `aiCastWaits`, `aiCastFights`, `aiCastSense`. Off: cards that only change a word (Mind Bend ...), Tunnel Vision (its choice looks into the
  opponent's deck), Mirror of Fate, Standardize, Valor Made Real, Desperate Gambit, Cultural Exchange.

- `forge-ai/.../RepeatedTriggers.java` (0.3.4, new; fb-0162, fb-0183): an AI that passed on a trigger doesn't think in full about each of a
  big pile of the same ones, also when two kinds take turns or each one changes life. `ComputerUtil.filterCreaturesThatWillDieThisTurn`
  asks once per player what the stack threatens, not again for every creature. No trigger is dropped. Tests: `LiveTests sameTriggers
  squirrelTriggers`; `squirrelMeasure` prints times. Also when each trigger sets off another one (fb-0203, fb-0206: Scute Swarm beside
  Soul Warden, the stack doesn't get shorter): what counts is that every kind of trigger waiting has been thought about, never in a
  greater number, and that every other stack item is the same. `AiBlockController.wouldLikeToRandomlyTrade` counts each side's creatures
  once per block assignment, not again for every attacker and blocker, and `ComputerUtil.predictNextCombat` tries its blocks against
  12 + 2 per blocker of a crowd of identical attackers (`predictBlockersForCombat`; the rest count as unblocked; real blocks are
  untouched). `forge-game/.../combat/CombatUtil.java` (new copy): `mustBlockAnAttacker` looks up an attacker's blockers only when it
  has a lure, same answer. Tests: `swarmTriggers swarmAnswer`; `swarmMeasure` prints times.
  fb-0321 (0.3.6, Syr Konrad with Mindcrank): the AI's own library and graveyard changing with each trigger is no news either. New copy
  `forge-game/.../GameActionUtil.java`: `getAlternativeCosts` doesn't look at what a spell gets on the stack (Henzie's blitz, Anhelo's
  casualty) for a card in a graveyard that nobody lets this player cast. Tests: `konradMindcrank graveyardLook`; `konradGame` measures.
- `forge-ai/.../PlayerControllerAi.java` (0.3.5): `commanderComesBack` leaves the AI's commander in exile only if the permanent that
  exiled it gives it back ("until ~ leaves the battlefield", Oblivion Ring). Exiled for good by a permanent still in play, or by a
  rival's Valgavoth, Terror Eater when it died, it stayed in exile. Test: `aiCommanderHome`.
- `forge-gui/.../gamemodes/match/input/InputSelectCardsForConvokeOrImprovise.java` (0.3.6, fb-0217): with K'rrik out, or a Phyrexian
  symbol in the cost, a convoking creature of that colour can pay {1} instead, so life can pay the symbol. Asked only when both are left
  to pay. Test: `cardsConvokeLife`.
- `forge-game/.../spellability/SpellAbilityRestriction.java` (0.3.6, new copy): a creature chosen for Emerge or Offering can still be tapped
  for mana before it is sacrificed (CR 601.2g, 601.2h); not by an ability that moves the creature itself. Test: `cardsSacrificeMana`.
- `forge-game/.../Match.java` (`preparePlayerZone`, `setCardNumbers`; 0.3.6): the card numbers of a deck are dealt in random order. They
  followed the deck list, so in a game with friends a number alone said which card it was. The order comes from its own generator, never
  from `MyRandom`: draws and dice of a seeded game are what they were. Test: `leakNumbersMixed`.
- `forge-game/.../combat/AttackRequirement.java` (0.3.6, new copy), `CombatUtil.java`: goad with an attack limit (CR 701.15b, 701.15c,
  508.1d). Forge bans attacks on the player who goaded while another player can be attacked; with Crawlspace at that other player the
  third goaded creature could attack nobody. Now such a player doesn't count for the ban, and who attacks whom is counted: one
  requirement per goading player. Without a limit the ban stays as it was. Goaded by every opponent: a player, not a planeswalker of
  theirs. Tests: `friendsFaultGoadLimit friendsGoad friendsGoadRefused friendsGoadFree friendsGoadersOnly friendsGoadAi`.
- `forge-ai/.../PlayerControllerAi.java`, `forge-game/.../trigger/TriggerHandler.java` (`triggeredByGraveyard`), `zone/MagicStack.java`
  (`getSimultaneousStackEntries`) (0.3.6, fb-0253): the AI's commander stays in the graveyard when an ability of the AI's that has just
  triggered surely returns it to the battlefield (Marchesa, the Black Rose with a +1/+1 counter). Test: `aiCommanderHome`.
- `forge-ai/.../ability/ChooseCardAi.java` (0.3.6, fb-0254): no "choose a creature" when there is none and all that follows is about the
  chosen one, and indestructible alone only for a creature about to be destroyed (Final Showdown). Test: `aiShowdownWaits`.
- `forge-ai/.../ability/PermanentAi.java` (`nothingToEscape`; 0.3.6, fb-0231): Underworld Breach is kept until something in the
  graveyard can be cast with it this turn (enough mana left, enough other cards to exile). Test: `LiveTests aiBreachWaits`.
- `forge-ai/.../ComputerUtilCard.java` (`cantLoseBonus`; 0.3.6, fb-0258): removal takes what keeps its controller from losing (Platinum
  Angel) before creatures with better numbers, and before all else when that player is at 0 life or less. Test: `aiCantLoseFirst`.
- `forge-game/.../Game.java` (`handsTogether`), `mulligan/MulliganService.java` (`Table`), `mulligan/AbstractMulligan.java`, `mulligan/LondonMulligan.java` (new copies; `shuffleHandAway`,
  `newHand`, `putBack`: Forge's own steps, one by one): the bridge can ask several people for their opening hands at the same time (`OpeningHands`, friends' games only). Tests: `LiveTests handsTogether handsAnyOrder`.
- `forge-game/.../GameRules.java` (0.3.6, new copy; `isFirstMulliganFree`), `mulligan/MulliganService.java` (`isFirstMulliganFree`; fb-0242):
  a two-player game can be played with a free first mulligan (Play setup). Off by default. Test: `mulliganFreeFirst`.
- `forge-game/.../staticability/StaticAbilityContinuous.java` (0.3.6, new copy; `mayLookAtThis`): "each player may look at the cards they
  exiled" (Shared Fate) is worked out card by card. Forge kept one list for all cards: whoever exiled the first one could look at every
  face-down card, and the others not at their own. Found by `FriendsSoak`. Test: `leakSharedFate`.
- `forge-ai/.../AiAttackController.java` (`goesBackAtEndOfTurn`), `ability/UntapAllAi.java` (new copy, `borrowsEverything`; 0.3.6, fb-0326): a
  creature the AI took until end of turn (Mass Mutiny, Act of Treason, Zealous Conscripts, Hijack) attacks; before, it stayed home. And
  Insurrection is cast, before combat, when the power of all creatures decides something. Test: `nightBorrowed`.
- `forge-ai/.../AiAttackController.java` (`isDamageEngine`; 0.3.6, fb-0298): a creature that pays off the damage of the AI's other sources
  (Ghyrson Starn, Kelermorph) doesn't attack into a blocker that kills it, unless the attack wins. Test: `nightGhyrson`.
- **Big token boards (0.3.6, fb-0331).** From 80 cards on the battlefield the AI thinks about kinds of creatures, not about each one; smaller
  boards take the old path. The aim is the same answer as before, without asking the same question again for each token.
  `forge-game/.../Game.java` (`beginThought`, `endThought`, `isBigThought`, `inThought`, `forEachReplacingCard`): while one decision is being
  made nothing on the table changes, so an answer may be remembered for that decision and that thread; only cards with static or replacement
  abilities are asked for them. `forge-ai/.../Alike.java` (new, ours): what makes two creatures the same for a fight (`answer`, `some`, `many`).
  `AiBlockController`, `AiAttackController`, `AiController`, `ComputerUtil`, `ComputerUtilCard`, `ComputerUtilCombat`, `ability/PumpAiBase.java`
  (new copy), `ability/ChangeZoneAi.java`, `ability/PumpAllAi.java`: ask once per kind. `forge-game/.../combat/Combat.java` (`Finder`, lazy
  `getAttackConstraints`), `combat/AttackConstraints.java` (new copy, lazy "others"), `combat/CombatUtil.java`,
  `replacement/ReplacementHandler.java`: no walk over every attacker for every attacker. Tests: `bigBoardQuick` (300 against the AI, time and
  behaviour), `bigBoardTurns` (named; BB_* in the environment, prints times and a profile).
- **Hundreds of triggers on a token board (0.3.6, fb-0331, The Unbeatable Squirrel Girl).** `forge-game/.../staticability/StaticAbilityContinuous.java`
  (`affectedBonus`): Coat of Arms counts once for creatures with the same types. `GameEntityCounterTable.java` (`nobodyReplacesCounters`): a pile
  of counters asks once whether any card replaces them. `Game.java` (`countersAddedByCard`): this turn's counters by card id.
  `forge-core/.../card/CardType.java` (new copy, `hasCreatureType`): the card's own types are looked at first.
  `forge-ai/.../ComputerUtilAbility.java` (`getSpellAbilities`): one thought. Tests: `nightCoat`; `nightSquirrels` (named; SQ_N, SQ_CARDS, BB_PROF).
- **Thousands of the same trigger (0.3.6: 2,762 Scute Swarms).** `forge-game/.../zone/MassTriggers.java` (new, ours): after ten of the same
  trigger that nobody answered the rest resolves without giving priority (`PhaseHandler.resolvesWithPile`), one item after the other by the
  usual rules. It ends when anything else comes onto the stack, a player leaves or could be finished by the next one, or a player's
  controller says no (`MassTriggers.Voice`: Hold, Stop). "Light": between items that only make plain tokens, change life or put +1/+1 counters,
  on a board whose static abilities can't care, the checks that look at every card are done once per hundred items. (Never with
  a Glorious Anthem beside a card that asks for power, toughness or a keyword: Trostani would see the token too small.) `Game.java`
  (`addToLastState`, `freshenLastState`: the last known state grows by the new cards; `whileNothingChanges`: one look at the board for all taps,
  combat damage and attack constraints), `GameAction.java`, `Zone.java` (new copy, `latestAdded`), `trigger/TriggerChangesZone.java` (new copy),
  `trigger/TriggerHandler.java` (triggers by mode, ids in a set), `card/CardZoneTable.java` (new copy), `ability/AbilityUtils.java` (`ofType`),
  `replacement/ReplacementHandler.java`, `zone/MagicStack.java` (many triggers put on the stack: checked once), `combat/Combat.java`,
  `combat/AttackConstraints.java`. `MassTriggers.enabled = false` plays every item on its own: the tests compare the two. Tests: `mass*`.
  `player/Player.java` (`updateZoneForView`). `forge-ai/.../ability/DamageDealAi.java` (new copy) and `ComputerUtil.java` (`predictNextCombat0`): the
  AI with a Lightning Bolt looks at one of a kind and at as many attackers as could matter, instead of thinking 5 seconds at every priority.
- `forge-ai/.../ability/DamageAllAi.java`, `ability/DestroyAllAi.java` (`needsWipe`, fb-0357): a wipe spell (5 damage or more, or destroy all creatures) is kept while the
  creatures it kills are small, few and no danger. Test: `LiveTests nightSmallWipe`. Plain Java.
- `forge-ai/.../AiController.java` (`waitsToPayWard`, fb-0351): with the ward of its own target on the stack the AI pays before it casts anything else
  (it answered with a second removal for the same creature). Tests: `LiveTests nightWard` and `AiReports036Tests`. Plain Java.
- `forge-ai/.../AiAttackController.java` (new method `attackToDropFromHand`, called last from `AiController.declareAttackers`, fb-0479): a creature whose own
  attack puts a creature card from the hand onto the battlefield (Kaalia of the Vast, Preeminent Captain) attacks a player who can't block and kill it, or any
  player when the card is better than it, too expensive for the mana left and survives that player's blockers. Test: `LiveTests aiKaalia`. Plain Java.
- `engine/FixedOrder.java` + `forge-core/.../util/FixedOrder.java` (0.3.8, host switching): after the patches are copied, the hash maps and sets of
  forge-game and forge-ai are rewritten to the ones that keep the order things were put in (about 620 places). Equal things are then taken in the same
  order on every PC and at every start. Nothing else changes.
- `forge-core/.../util/GameClock.java` with `AITimeoutTracker`, `AiAttackController`, `AiController`, `RepeatedTriggers`, `StormSolver` (0.3.8): the AI's
  "is my time up?" goes through one place, so the copy of a friends' game on another player's PC gets the host's answers. No tape = as before.
- `forge-game/.../ability/effects/CharmEffect.java`, `forge-game/.../GameActionUtil.java`, `forge-ai/.../ComputerUtil.java` (`takeBackDilemma`, The Caretaker):
  an entwined spell counts as a dilemma (CR 702.42a), and a modal spell or ability that is taken back before it is cast no longer does (CR 733.1).
  Test: `LiveTests dilemmaCards dilemmaTurns`. Plain Java.
- `forge-ai/.../AiAttackController.java` (`chooseOpen`, `SmartAi.OPEN`, 0.3.8): with three players or more the AI still goes for the strongest board, but when the
  blockers there stop most of its attack and it does at least twice as much to somebody else, it attacks there; equal ones by chance. Who stays home to block is
  decided as before, against all rivals. A player far behind is attacked only for a reason (`worthHitting`, `paidAttackers`, `SmartAi.OPEN_STRICT`), and an attack that costs mana (Ghostly Prison) counts what it can pay for. Test: `LiveTests aiOpenPlayer`. Plain Java.
- `forge-ai/.../ability/DamageAllAi.java`, `CharmAi.java`, `PumpAllAi.java`, `DestroyAllAi.java` (`SmartAi.SWEEP`, 0.3.8): damage to each creature and
  -X/-X for each creature count what every rival loses, not only the one with the least (or the most) life, and a sweep is asked before a card's other
  modes when the AI is about to die. Test: `LiveTests aiSweepFirst`. Plain Java.
- `forge-ai/.../ability/DamageDealAi.java`, `ComputerUtilCard.java` (`nearLastAbility`) (`SmartAi.BURN`, 0.3.8): burn weighs what it kills on all rivals' boards;
  a planeswalker that survives is only worth a card when it is about to use its last ability. Test: `LiveTests aiBurnAnyRival`. Plain Java.
- `forge-ai/.../AiAttackController.java` (`worthAttacking`), `ability/ControlGainAi.java` (`SmartAi.WALKER`, 0.3.8): no attack at a planeswalker when its controller
  is dead in two attacks, or when it survives and is a small part of that board or loses less than half; stealing weighs it like any card. Test: `LiveTests aiWalkerOrPlayer`. Plain Java.
- `forge-ai/.../ComputerUtilCard.java` (`engineBonus`) (`SmartAi.VALUE`, 0.3.8): removal sees repeated card draw, tokens, mana, doublers and anthems, read from
  the card's own abilities; the danger of a rival's next attack counts for his creatures only. What only makes spells cheaper gets 20. Test: `LiveTests aiRemovalSeesEngines`. Plain Java.
- `forge-ai/.../ability/LifeLoseAi.java`, `DiscardAi.java`, `SacrificeAi.java` (`SmartAi.WHO`, 0.3.8): "target player loses life, discards, sacrifices" goes to
  who dies from it, else to the strongest board that has something to lose, by chance among nearly equal ones. Test: `LiveTests aiWhichPlayer`. Plain Java.
- `forge-ai/.../ability/SacrificeAi.java` (`billEatsTheTurn`, `SmartAi.UPKEEP`, 0.3.8): "pay or sacrifice this" is no longer paid when the bill takes more than
  half of the turn's mana and two mana or more of what could be cast. Test: `LiveTests aiPayOrLose`. Plain Java.
- `forge-ai/.../ability/DamageDealAi.java` (`SmartAi.RIVAL_FIRST`, 0.3.8): damage that has to hit something goes at the rival himself before the
  AI's own planeswalkers and creatures. Test: `LiveTests aiRivalFirst`. Plain Java.
- `forge-ai/.../AiAttackController.java` (`chooseCalm`, `SmartAi.CALM`, 0.3.8): a player whom another opponent attacked since the AI's own last turn isn't attacked
  again when he doesn't die from it, unless he clearly leads; the attack goes where it gets through, or stays home. Test: `LiveTests aiCalm`. Plain Java.
- `forge-ai/.../AiAttackController.java` (`chooseSureKill`, `SmartAi.SURE_KILL`, 0.3.8): a rival who dies in combat even when each blocker stops one of the best
  attackers is attacked before every other thought; before one who only dies with help from a spell or trigger. Test: `LiveTests aiSureKill`. Plain Java.
- `forge-ai/.../AiBlockController.java` (`stopsCommander`, `SmartAi.COMMANDER_21`, 0.3.8): the last blocker isn't moved to an attacker without trample when it keeps a
  trampling commander below 21 damage. Test: `LiveTests aiBlocksTrampler21`. Plain Java.
- `forge-ai/.../ComputerUtilCard.java` (`holdsOwnCreature`, `SmartAi.FREE_OWN`, 0.3.8): a rival's Aura that shuts off the AI's own creature (no abilities, no attack and
  block, no untap) is worth what that creature would be, a commander more, when removal chooses. Test: `LiveTests aiFreesOwn aiBrightPalm`. Plain Java.
- `forge-game/.../card/Card.java` (`runChangeControllerCommands`), `GameAction.java` (`controllerChangeZoneCorrection`; 0.3.8): two permanents that hold control of each
  other ("for as long as you control ..."), and one of them goes to a third player: the game ended with a stack overflow. Test: `LiveTests controlCircle`. Plain Java.
- `forge-game/.../card/Card.java` (`isSplitCard`, 0.3.8): a token copy of a face-down split card or Room, or one that became a copy of something else, has no halves:
  the game ended with an error. Test: `LiveTests halvesGone`. Plain Java.
- `forge-ai/.../ability/ChooseGenericAi.java` (0.3.8, fb-0506, new patch): "your choice of a +1/+1 counter or two charge counters on target artifact" (Inspirit, Flagship
  Vessel) names no AI logic, so the AI never chose a target. Now: charge counters where they do something, else +1/+1 on a creature. Test: `LiveTests r28Inspirit`. Plain Java.
- `forge-ai/.../ability/PlayAi.java` (0.3.8): `Valid$` without `ValidZone$` means the hand, as in PlayEffect; it was null, and the AI's whole decision ended with an error.
  `cardsfolder/t/the_face_of_boe.txt`: `+YouCtrl` added; it offered the suspend spells of every player's hand. Test: `LiveTests r28FaceOfBoe`. Plain Java.
- `forge-game/.../card/Card.java` (`getChosenSector`, 0.3.8): "" instead of null before a sector is chosen (the AI with Space Beleren). Test: `LiveTests halvesGone`. Plain Java.
