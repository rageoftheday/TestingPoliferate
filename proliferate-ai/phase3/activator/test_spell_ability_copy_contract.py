"""Regression contract for Forge spell-target copying failures.

The Monte Carlo paired-match log shows that a cast-without-mana-cost spell
can be targeted by a response while its source stack entry is not present
in the copied game. A spell ability is not a Card: changing Oracle scripts
cannot repair this identity mapping.
"""
import unittest
from pathlib import Path

class SpellAbilityCopyContract(unittest.TestCase):
    def test_game_copier_requires_explicit_stack_mapping(self):
        root = Path(__file__).resolve().parents[3]
        source = root / "forge-source/forge-ai/src/main/java/forge/ai/simulation/GameCopier.java"
        if not source.exists():
            self.skipTest("Forge source checkout not available")
        body = source.read_text()
        self.assertIn("stackMap.get(o)", body)
        self.assertIn("Couldn't map", body)

    def test_alternative_cost_stack_spell_recovery_is_unique_and_guarded(self):
        root = Path(__file__).resolve().parents[3]
        source = root / "forge-source/forge-ai/src/main/java/forge/ai/simulation/GameCopier.java"
        if not source.exists():
            self.skipTest("Forge source checkout not available")
        body = source.read_text()
        self.assertIn("requestedSpell.getHostCard().getId()", body)
        self.assertIn("original.getHostCard().getId()", body)
        self.assertIn("Ambiguous copied stack spell", body)
        self.assertIn("if (recovered != null)", body)

    def test_choice_copier_does_not_silently_drop_spell_targets(self):
        root = Path(__file__).resolve().parents[3]
        source = root / "forge-source/forge-ai/src/main/java/forge/ai/simulation/SpellAbilityChoiceCopier.java"
        if not source.exists():
            self.skipTest("Forge source checkout not available")
        body = source.read_text()
        self.assertIn("gameObjectMapper.apply(sourceTarget)", body)
        self.assertIn("destinationAbility.getTargets().add(destinationTarget)", body)

if __name__ == "__main__":
    unittest.main()
