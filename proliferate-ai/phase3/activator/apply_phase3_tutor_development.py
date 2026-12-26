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

def patch(root: Path, check=False):
    file = root / SOURCE
    data = file.read_text(encoding="utf-8")
    if AFTER in data and HELPER_AFTER in data:
        return "already applied"
    if check or AFTER in data or HELPER_AFTER in data or data.count(BEFORE) != 1 or data.count(HELPER_BEFORE) != 1:
        raise RuntimeError("Unexpected tutor source; refusing to patch")
    file.write_text(data.replace(BEFORE, AFTER, 1).replace(HELPER_BEFORE, HELPER_AFTER, 1), encoding="utf-8")
    return "applied"

if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    print(patch(args.forge_root, args.check))
