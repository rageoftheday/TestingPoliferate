#!/usr/bin/env python3
"""Add Phase 3 lethal and public winning-combo counter priority to pinned CounterAi."""
import argparse
from pathlib import Path

RELATIVE = Path("forge-ai/src/main/java/forge/ai/ability/CounterAi.java")
BEFORE = """        if (sa.usesTargeting()) {
            final SpellAbility topSA = ComputerUtilAbility.getTopSpellAbilityOnStack(game, sa);
            if ((topSA.isSpell()"""
AFTER = """        boolean phase3ComboPriority = false;
        if (sa.usesTargeting()) {
            SpellAbility topSA = ComputerUtilAbility.getTopSpellAbilityOnStack(game, sa);
            if (SmartAi.on(ai, SmartAi.PHASE3)) {
                final SpellAbility emergency = phase3EmergencyStackTarget(ai, sa);
                if (emergency != null) {
                    topSA = emergency;
                    // The helper returns a permanent spell only for a newly completed
                    // same-seat public WIN entry. Ordinary targets keep legacy valuation.
                    phase3ComboPriority = emergency.getApi() == ApiType.PermanentCreature
                            || emergency.getApi() == ApiType.PermanentNoncreature;
                }
            }
            if (topSA == null) {
                return new AiAbilityDecision(0, AiPlayDecision.TargetingFailed);
            }
            if ((topSA.isSpell()"""
MARKER = """    /** Emergency override applies only to threats already valued as immediately lethal to this AI. */"""
VALUE_BEFORE = """        final boolean emergency = tgtSA != null && emergencyCounterRequired(ai, tgtSA);"""
VALUE_AFTER = """        final boolean emergency = phase3ComboPriority
                || (tgtSA != null && emergencyCounterRequired(ai, tgtSA));"""
WORTH_BEFORE = """        if (!dontCounter && tgtSA != null && tgtSA.isSpell() && SmartAi.on(ai, SmartAi.COUNTER) && worth(ai, tgtSA) < needed(ai, sa)) {"""
WORTH_AFTER = """        if (!dontCounter && !phase3ComboPriority && tgtSA != null && tgtSA.isSpell()
                && SmartAi.on(ai, SmartAi.COUNTER) && worth(ai, tgtSA) < needed(ai, sa)) {"""
HELPER = """    /**
     * Phase 3: a hard counter may stop immediate fixed lethal damage or a
     * newly completed public winning combination below a harmless stack top.
     * Immediate lethal always outranks a catalog warning. This is not a
     * spell-chain solver; special targeting and tax counters keep the old policy.
     */
    private static SpellAbility phase3EmergencyStackTarget(final Player ai, final SpellAbility counter) {
        if (counter.hasParam("UnlessCost") || counter.hasParam("AITgts")
                || counter.hasParam("ConditionWouldDestroy") || counter.hasParam("AILogic")
                || !counter.usesTargeting() || counter.getTargetRestrictions()
                        .getMaxTargets(counter.getHostCard(), counter) != 1
                || ai.cantLose() || ai.getLife() <= 0) {
            return null;
        }
        counter.resetTargets();
        final boolean lifeDamageMatters = ai.canLoseLife() && !ai.cantLoseForZeroOrLessLife();
        SpellAbility combo = null;
        final java.util.List<SpellAbility> above = new java.util.ArrayList<>();
        for (final SpellAbilityStackInstance entry : ai.getGame().getStack()) {
            final SpellAbility threat = entry.getSpellAbility();
            if (threat != counter && threat.isSpell() && threat.getActivatingPlayer() != null
                    && threat.getActivatingPlayer().isOpponentOf(ai)
                    && threat.isCounterableBy(counter) && counter.canTargetSpellAbility(threat)
                    && above.stream().noneMatch(other -> other.getApi() == ApiType.Counter
                            && !other.hasParam("UnlessCost") && other.usesTargeting()
                            && other.getTargets().contains(threat)
                            && threat.isCounterableBy(other))) {
                if (lifeDamageMatters && isFixedLethalToAi(ai, threat)) {
                    return threat;
                }
                if (combo == null && Phase3Planner.wouldCompleteVisibleWinningCombo(ai, threat)) {
                    combo = threat;
                }
            }
            above.add(threat);
        }
        return combo;
    }

    private static boolean isFixedLethalToAi(final Player ai, final SpellAbility spell) {
        if (!spell.usesTargeting() || spell.getSubAbility() != null || spell.isDividedAsYouChoose()
                || spell.getTargets().size() != 1 || !spell.getTargets().contains(ai)) {
            return false;
        }
        final ApiType api = spell.getApi();
        if (api != ApiType.DealDamage && api != ApiType.LoseLife) {
            return false;
        }
        final String amount = spell.getParamOrDefault(api == ApiType.DealDamage ? "NumDmg" : "LifeAmount", "");
        if (!amount.matches("[0-9]{1,9}")) {
            return false;
        }
        final int raw = Integer.parseInt(amount);
        if (api == ApiType.LoseLife) {
            return raw >= ai.getLife();
        }
        if (spell.getHostCard().isInfectDamage(ai)) {
            return false;
        }
        return ComputerUtilCombat.predictDamageTo(ai, raw, spell.getHostCard(), false) >= ai.getLife();
    }

"""

def patch(source):
    if (source.count(AFTER) == 1 and source.count(HELPER) == 1
            and source.count(VALUE_AFTER) == 1 and source.count(WORTH_AFTER) == 1
            and BEFORE not in source and VALUE_BEFORE not in source and WORTH_BEFORE not in source):
        return source
    if (source.count(BEFORE) != 1 or source.count(MARKER) != 1
            or source.count(VALUE_BEFORE) != 1 or source.count(WORTH_BEFORE) != 1
            or HELPER in source or AFTER in source):
        raise ValueError("Pinned CounterAi target, valuation or emergency anchor changed")
    return (source.replace(BEFORE, AFTER, 1).replace(MARKER, HELPER + MARKER, 1)
            .replace(VALUE_BEFORE, VALUE_AFTER, 1).replace(WORTH_BEFORE, WORTH_AFTER, 1))

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("forge_root", type=Path)
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    path = args.forge_root / RELATIVE
    original = path.read_text(encoding="utf-8")
    patched = patch(original)
    if args.check and patched != original:
        raise SystemExit("Phase 3 CounterAi priority not applied")
    if original != patched:
        path.write_text(patched, encoding="utf-8")
    print("Phase 3 counter priority verified:", path)

if __name__ == "__main__":
    main()
