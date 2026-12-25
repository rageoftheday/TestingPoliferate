#!/usr/bin/env python3
"""Apply a temporary AI-only Phantom Steed casting policy to reconstructed Forge source."""
from pathlib import Path
import sys

root = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
path = root / "forge-ai/src/main/java/forge/ai/AiController.java"
source = path.read_text(encoding="utf-8")
anchor = """    public AiPlayDecision canPlaySa(SpellAbility sa) {
        if (hasFailedToCast(sa)) {"""
replacement = """    // TEMPORARY Phase 2 AI-only policy. Remove when animated-land ETB targeting is fixed.
    // Does not alter spell legality, human choices, or the rules engine.
    private boolean phantomSteedHasSafeEtbTarget(final SpellAbility sa) {
        if (!"Phantom Steed".equals(sa.getHostCard().getName()) || !sa.isSpell()) {
            return true;
        }
        for (final Card candidate : player.getCardsIn(forge.game.zone.ZoneType.Battlefield)) {
            if (candidate != sa.getHostCard() && candidate.isCreature() && !candidate.isLand()) {
                return true;
            }
        }
        return false;
    }

    public AiPlayDecision canPlaySa(SpellAbility sa) {
        // TEMPORARY: AI must not cast Nature\'s Revolt while animated-land interactions are under repair.\n        if (sa.isSpell() && "Nature\'s Revolt".equals(sa.getHostCard().getName())) {\n            return AiPlayDecision.NeedsToPlayCriteriaNotMet;\n        }\n        if (!phantomSteedHasSafeEtbTarget(sa)) {
            return AiPlayDecision.NeedsToPlayCriteriaNotMet;
        }
        if (hasFailedToCast(sa)) {"""
if source.count(anchor) != 1:
    raise SystemExit("Expected one AiController.canPlaySa anchor; refusing unsafe edit")
if "phantomSteedHasSafeEtbTarget" in source:
    raise SystemExit("Policy already installed")
path.write_text(source.replace(anchor, replacement, 1), encoding="utf-8")
print("Installed temporary AI-only Phantom Steed and Nature\'s Revolt casting restrictions:", path)
