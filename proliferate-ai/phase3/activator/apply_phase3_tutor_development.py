#!/usr/bin/env python3
"""Guarded Phase 3 single-card tutor development preference."""
from pathlib import Path
import argparse

SOURCE = Path("forge-ai/src/main/java/forge/ai/ability/ChangeZoneAi.java")
BEFORE = '''        if (keycardFound == null && player == decider && player.getController() instanceof PlayerControllerAi
                && (ZoneType.Hand.equals(destination) || ZoneType.Library.equals(destination) && "0".equals(position))) {'''
AFTER = '''        if (keycardFound == null && player == decider && SmartAi.on(decider, SmartAi.PHASE3)
                && ZoneType.Hand.equals(destination) && origin.size() == 1 && origin.contains(ZoneType.Library)
                && sa.getApi() == ApiType.ChangeZone && sa.isSpell() && !sa.hasParam("AtRandom")
                && !sa.hasParam("RememberChanged") && "1".equals(sa.getParamOrDefault("ChangeNum", "1"))
                && ("BestCard".equals(sa.getParamOrDefault("AILogic", ""))
                    || "".equals(sa.getParamOrDefault("AILogic", "")))) {
            // Preserve explicit deck key cards and the preceding reanimation/combo paths.
            final Card development = phase3DevelopmentTutor(decider, fetchList);
            if (development != null) {
                return development;
            }
        }
        if (keycardFound == null && player == decider && player.getController() instanceof PlayerControllerAi
                && (ZoneType.Hand.equals(destination) || ZoneType.Library.equals(destination) && "0".equals(position))) {'''
HELPER_BEFORE = '''    private static Card considerRamp(Player ai, SpellAbility sa, CardCollection choices, Card keycardFound) {'''
HELPER_AFTER = '''    // Called only with the legal search pool at resolution, never opponent hidden cards.
    private static Card phase3DevelopmentTutor(final Player ai, final CardCollection choices) {
        final int lands = ai.getLandsInPlay().size();
        if (lands >= 4 || ai.getLife() <= 5 || ComputerUtil.aiLifeInDanger(ai, false, 0)
                || ai.getCardsIn(ZoneType.Hand).anyMatch(Card::hasPlayableLandFace)) {
            return null;
        }
        final boolean taxAlreadyAvailable = ai.getCardsIn(ZoneType.Hand, ZoneType.Battlefield)
                .anyMatch(c -> "Land Tax".equals(c.getName()));
        final boolean taxWouldTrigger = ai.getOpponents().stream().anyMatch(p -> p.getLandsInPlay().size() > lands);
        // Require evidence of a basic land in this legal search pool; do not inspect additional hidden cards.
        if (!taxAlreadyAvailable && taxWouldTrigger && choices.anyMatch(Card::isBasicLand)) {
            for (Card card : choices) {
                if ("Land Tax".equals(card.getName()) && canDevelopWith(ai, card)) {
                    return card;
                }
            }
        }
        // Only repeatable tap-to-produce mana, not one-shot sacrifice mana or other costly activations.
        for (boolean rock : new boolean[] {true, false}) {
            Card best = null;
            for (Card card : choices) {
                if (card.isLand() || (rock ? !card.isArtifact() || card.isCreature() : !card.isCreature())
                        || card.getCMC() > 2 || !canDevelopWith(ai, card)
                        || card.getManaAbilities().stream().noneMatch(mana -> mana.getPayCosts() != null
                            && !mana.getPayCosts().getCostParts().isEmpty()
                            && mana.getPayCosts().getCostParts().stream().allMatch(part -> part instanceof CostTap))) {
                    continue;
                }
                if (best == null || card.getCMC() < best.getCMC()
                        || card.getCMC() == best.getCMC() && card.getName().compareTo(best.getName()) < 0) {
                    best = card;
                }
            }
            if (best != null) {
                return best;
            }
        }
        // If no useful castable development permanent exists, select a legal land.
        final CardCollection legalLands = CardLists.filter(choices, CardPredicates.LANDS);
        return legalLands.isEmpty() ? null : basicManaFixing(ai, legalLands);
    }

    private static boolean canDevelopWith(final Player ai, final Card card) {
        final SpellAbility spell = card.getFirstSpellAbility();
        return spell != null && spell.isSpell()
                && ComputerUtilMana.hasEnoughManaSourcesToCast(spell.copy(ai), ai);
    }

''' + HELPER_BEFORE

# Keep the generic optional-selection hook default-true for every controller.
# The AI override is narrowly scoped to Land Tax; mandatory choices are unchanged.
CONTROLLER = Path("forge-game/src/main/java/forge/game/player/PlayerController.java")
AI_CONTROLLER = Path("forge-ai/src/main/java/forge/ai/PlayerControllerAi.java")
EFFECT = Path("forge-game/src/main/java/forge/game/ability/effects/ChangeZoneEffect.java")
CONTROLLER_BEFORE = '''    public abstract Card chooseSingleCardForZoneChange(ZoneType destination, List<ZoneType> origin, SpellAbility sa, CardCollection fetchList, DelayedReveal delayedReveal, String selectPrompt, boolean isOptional, Player decider);'''
CONTROLLER_AFTER = '''    public boolean shouldContinueOptionalZoneChangeSelection(ZoneType destination, List<ZoneType> origin,
            SpellAbility sa, Player owner, int selected, int remaining, int max) {
        return true;
    }

    public abstract Card chooseSingleCardForZoneChange(ZoneType destination, List<ZoneType> origin, SpellAbility sa, CardCollection fetchList, DelayedReveal delayedReveal, String selectPrompt, boolean isOptional, Player decider);'''
AI_CONTROLLER_BEFORE = '''    @Override
    public Card chooseSingleCardForZoneChange(ZoneType destination,'''
AI_CONTROLLER_AFTER = '''    // Optional quantity policy only; the rules engine supplies the legal pool size
    // and selected count. No access to unsearched cards or localization-dependent prompts.
    @Override
    public boolean shouldContinueOptionalZoneChangeSelection(ZoneType destination, List<ZoneType> origin,
            SpellAbility sa, Player owner, int selected, int remaining, int max) {
        if (player != owner || !SmartAi.on(player, SmartAi.PHASE3)
                || !"Land Tax".equals(sa.getHostCard().getName()) || max != 3
                || destination != ZoneType.Hand || origin.size() != 1 || !origin.contains(ZoneType.Library)
                || !getGame().getPhaseHandler().isPlayerTurn(player)
                || getGame().getPhaseHandler().getPhase() != PhaseType.UPKEEP
                || player.isUnlimitedHandSize() || player.getMaxLandPlaysInfinite()) {
            return true;
        }
        final int hand = player.getCardsIn(ZoneType.Hand).size();
        final long landsInHand = player.getCardsIn(ZoneType.Hand).stream().filter(Card::hasPlayableLandFace).count();
        final int available = Math.min(max, selected + remaining);
        final int landPlays = Math.max(0, player.getMaxLandPlays() - player.getLandsPlayedThisTurn());
        // Forecast one normal draw and the land plays available this turn. Preserve
        // enough lands to make those drops even if a cleanup discard is unavoidable.
        final int minimum = (int) Math.min(available, Math.max(0L, landPlays - landsInHand));
        int desired = minimum;
        for (int quantity = available; quantity >= minimum; quantity--) {
            final long plannedLandPlays = Math.min(landPlays, landsInHand + quantity);
            if (hand + quantity + 1L - plannedLandPlays <= player.getMaxHandSize()) {
                desired = quantity;
                break;
            }
        }
        return selected < desired;
    }

    @Override
    public Card chooseSingleCardForZoneChange(ZoneType destination,'''
EFFECT_BEFORE = '''                // one at a time
                for (int i = 0; i < changeNum; i++) {
                    if (sa.hasParam("DifferentNames")) {'''
EFFECT_AFTER = '''                // one at a time
                for (int i = 0; i < changeNum; i++) {
                    if (!mandatory && !defined && searchedLibrary && !changeType.isEmpty()
                            && !sa.hasParam("AtRandom") && !sa.hasParam("Exactly")
                            && !decider.getController().shouldContinueOptionalZoneChangeSelection(
                                    destination, origin, sa, player, chosenCards.size(), fetchList.size(), changeNum)) {
                        break;
                    }
                    if (sa.hasParam("DifferentNames")) {'''

FETCH_BEFORE = '''        if (ComputerUtil.playImmediately(ai, sa)) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }

        // don't use fetching to top of library/graveyard before main2'''
FETCH_AFTER = '''        // Preserve immediate mana when replacing this land would enter tapped
        // and the AI has a concrete spell that would use the land right now.
        if (!activateForCost && phase3DeferTappedFetchForSpell(ai, sa)) {
            return new AiAbilityDecision(0, AiPlayDecision.CantPlayAi);
        }

        if (ComputerUtil.playImmediately(ai, sa)) {
            return new AiAbilityDecision(100, AiPlayDecision.WillPlay);
        }

        // don't use fetching to top of library/graveyard before main2'''
FETCH_HELPER_BEFORE = '''    private static boolean canIgnoreEmptyDefinedPlayers(final Player ai, final SpellAbility sa,'''
FETCH_HELPER_AFTER = '''    private static boolean phase3DeferTappedFetchForSpell(final Player ai, final SpellAbility sa) {
        final Card land = sa.getHostCard();
        final PhaseHandler phase = ai.getGame().getPhaseHandler();
        if (!SmartAi.on(ai, SmartAi.PHASE3)
                || !phase.isPlayerTurn(ai) || (phase.getPhase() != PhaseType.MAIN1 && phase.getPhase() != PhaseType.MAIN2)
                || !ai.getGame().getStack().isEmpty()
                || !land.isLand() || land.isTapped() || !land.isInZone(ZoneType.Battlefield)
                || land.getController() != ai || !sa.isActivatedAbility()
                || !"Library".equals(sa.getParam("Origin")) || !"Battlefield".equals(sa.getParam("Destination"))
                || !"Land.Basic".equals(sa.getParam("ChangeType"))
                || !"True".equals(sa.getParam("Tapped")) || !"1".equals(sa.getParamOrDefault("ChangeNum", "1"))
                || sa.getPayCosts() == null || sa.getPayCosts().getCostParts().size() != 2
                || sa.getPayCosts().getCostParts().stream().noneMatch(part -> part instanceof CostTap)
                || sa.getPayCosts().getCostParts().stream().noneMatch(part -> part instanceof CostSacrifice && part.payCostFromSource())) {
            return false;
        }
        // A conditional untap of the fetched land at four lands can preserve mana;
        // otherwise avoid guessing about arbitrary follow-up effects.
        final SpellAbility sub = sa.getSubAbility();
        if (sub != null && (sub.getApi() != ApiType.Untap
                || !"Land.YouCtrl".equals(sub.getParam("ConditionPresent"))
                || !"GE4".equals(sub.getParam("ConditionCompare"))
                || ai.getLandsInPlay().size() >= 4)) {
            return false;
        }
        // Do not veto fetches if own permanents may benefit from a zone change
        // (landfall, sacrifice, enter/leave triggers, or untap-on-entry payoffs).
        for (Card permanent : ai.getCardsIn(ZoneType.Battlefield)) {
            if (permanent.getTriggers().stream().anyMatch(trig ->
                    trig.getMode() == forge.game.trigger.TriggerType.ChangesZone)) {
                return false;
            }
        }
        if (land.getManaAbilities().stream().noneMatch(mana -> mana.getPayCosts() != null
                && !mana.getPayCosts().getCostParts().isEmpty()
                && mana.getPayCosts().getCostParts().stream().allMatch(part -> part instanceof CostTap))) {
            return false;
        }
        // Use the real mana-payment planner, including cost adjustments, not printed
        // colors. The selected source must be part of a legal immediate payment.
        // Restrict the initial policy to untargeted, mana-only permanent spells.
        for (Card card : ai.getCardsIn(ZoneType.Hand)) {
            if (!(card.isCreature() || card.isArtifact() || card.isEnchantment() || card.isPlaneswalker())) {
                continue;
            }
            for (SpellAbility candidate : card.getAllPossibleAbilities(ai, true)) {
                if (!candidate.isSpell() || candidate.usesTargeting() || candidate.getPayCosts() == null
                        || candidate.getPayCosts().getCostParts().stream().anyMatch(part -> !(part instanceof CostPartMana))) {
                    continue;
                }
                final SpellAbility spell = candidate.copy(ai);
                if (!spell.canPlay()) {
                    continue;
                }
                final ManaCostBeingPaid cost = ComputerUtilMana.calculateManaCost(
                        spell.getPayCosts(), spell, ai, true, 0, false);
                final CardCollection sources = ComputerUtilMana.getManaSourcesToPayCost(cost, spell, ai, false);
                if (sources != null && sources.contains(land)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean canIgnoreEmptyDefinedPlayers(final Player ai, final SpellAbility sa,'''

PATCHES = (
    (SOURCE, ((BEFORE, AFTER), (HELPER_BEFORE, HELPER_AFTER),
              (FETCH_BEFORE, FETCH_AFTER), (FETCH_HELPER_BEFORE, FETCH_HELPER_AFTER))),
    (CONTROLLER, ((CONTROLLER_BEFORE, CONTROLLER_AFTER),)),
    (AI_CONTROLLER, ((AI_CONTROLLER_BEFORE, AI_CONTROLLER_AFTER),)),
    (EFFECT, ((EFFECT_BEFORE, EFFECT_AFTER),)),
)

def patch(root: Path, check=False):
    pending = []
    # Validate every source before writing any of them.
    for relative, replacements in PATCHES:
        file = root / relative
        data = file.read_text(encoding="utf-8")
        updated = data
        for before, after in replacements:
            if updated.count(after) == 1:
                continue
            if check or after in updated or updated.count(before) != 1:
                raise RuntimeError(f"Unexpected tutor source {relative}; refusing to patch")
            updated = updated.replace(before, after, 1)
        if updated != data:
            pending.append((file, updated))
    for file, updated in pending:
        file.write_text(updated, encoding="utf-8")
    return "applied" if pending else "already applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
