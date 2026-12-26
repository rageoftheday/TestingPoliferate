import unittest
from apply_unleash_fury_card_fix import patch

SOURCE = """Name:Unleash Fury
ManaCost:1 R
Types:Instant
A:SP$ Pump | ValidTgts$ Creature | NumAtt$ Double | StackDescription$ REP target creature_{c:Targeted} | SpellDescription$ Double the power of target creature until end of turn.
Oracle:Double the power of target creature until end of turn.
"""

class UnleashFuryTests(unittest.TestCase):
    def test_replaces_missing_double_variable_with_current_power(self):
        actual = patch(SOURCE)
        self.assertIn("NumAtt$ +X", actual)
        self.assertIn("SVar:X:Targeted$CardPower", actual)
        self.assertNotIn("NumAtt$ Double", actual)
        self.assertIn("Oracle:Double the power", actual)

    def test_idempotent(self):
        self.assertEqual(patch(patch(SOURCE)), patch(SOURCE))

    def test_rejects_unexpected_card(self):
        with self.assertRaises(ValueError):
            patch("Name:Other\nNumAtt$ Double\n")

if __name__ == "__main__":
    unittest.main()
