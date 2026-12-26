#!/usr/bin/env python3
"""Add a narrow Phase 3 survival target preference to pinned CounterAi."""
import argparse
from pathlib import Path

RELATIVE = Path("forge-ai/src/main/java/forge/ai/ability/CounterAi.java")
BEFORE = """            final SpellAbility topSA = ComputerUtilAbility.getTopSpellAbilityOnStack(game, sa);
            if ((topSA.isSpell()"""
AFTER = """            SpellAbility topSA = ComputerUtilAbility.getTopSpellAbilityOnStack(game, sa);
            if (SmartAi.on(ai, SmartAi.PHASE3)) {
                final SpellAbility emergency = phase3EmergencyStackTarget(ai, sa);
                if (emergency != null) {
                    topSA = emergency;
                }
            }
            if (topSA == null) {
                return new AiAbilityDecision(0, AiPlayDecision.TargetingFailed);
            }
            if ((topSA.isSpell()"""
MARKER = """    /** Emergency override applies only to threats already valued as immediately lethal to this AI. */"""
HELPER = """    /**
     * Phase 3: a hard counter may stop a lethal targeted spell below a
     * harmless spell on the stack. This narrow public-information preference
     * is not a spell-chain solver: uncertain/dynamic damage, divided damage,
     * special targeting, tax counters, and other life paths keep the old policy.
     */
    private static SpellAbility phase3EmergencyStackTarget(final Player ai, final SpellAbility counter) {
        if (counter.hasParam("UnlessCost") || counter.hasParam("AITgts")
                || counter.hasParam("ConditionWouldDestroy") || counter.hasParam("AILogic")
                || !counter.usesTargeting() || counter.getTargetRestrictions()
                        .getMaxTargets(counter.getHostCard(), counter) != 1
                || !ai.canLoseLife() || ai.cantLose() || ai.cantLoseForZeroOrLessLife()
                || ai.getLife() <= 0) {
            return null;
        }
        counter.resetTargets();
        final java.util.List<SpellAbility> above = new java.util.ArrayList<>();
        for (final SpellAbilityStackInstance entry : ai.getGame().getStack()) {
            final SpellAbility threat = entry.getSpellAbility();
            if (threat != counter && threat.isSpell() && threat.getActivatingPlayer() != null
                    && threat.getActivatingPlayer().isOpponentOf(ai)
                    && threat.isCounterableBy(counter) && counter.canTargetSpellAbility(threat)
                    && isFixedLethalToAi(ai, threat)
                    && above.stream().noneMatch(other -> other.getApi() == ApiType.Counter
                            && !other.hasParam("UnlessCost") && other.usesTargeting()
                            && other.getTargets().getTargetSpells().contains(threat)
                            && threat.isCounterableBy(other))) {
                return threat;
            }
            above.add(threat);
        }
        return null;
    }

    private static boolean isFixedLethalToAi(final Player ai, final SpellAbility spell) {
        if (!spell.usesTargeting() || spell.getSubAbility() != null || spell.isDividedAsYouChoose()
                || spell.getTargets().size() != 1 || !spell.getTargets().getTargetPlayers().contains(ai)) {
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
    if source.count(AFTER) == 1 and source.count(HELPER) == 1 and BEFORE not in source:
        return source
    if source.count(BEFORE) != 1 or source.count(MARKER) != 1 or HELPER in source or AFTER in source:
        raise ValueError("Pinned CounterAi target or emergency anchor changed")
    return source.replace(BEFORE, AFTER, 1).replace(MARKER, HELPER + MARKER, 1)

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
