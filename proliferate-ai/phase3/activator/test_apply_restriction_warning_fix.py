import unittest
from apply_restriction_warning_fix import patch, OLD, NEW

SOURCE = """        Player activator = sa.getActivatingPlayer();
        if (activator == null) {
            activator = c.getController();
""" + OLD + """        }
"""

class RestrictionWarningTests(unittest.TestCase):
    def test_preserves_activator_assignment(self):
        result = patch(SOURCE)
        self.assertIn("activator = c.getController();", result)
        self.assertIn("sa.setActivatingPlayer(activator);", result)
        self.assertIn(NEW, result)
        self.assertNotIn("System.out.println", result)

    def test_idempotent(self):
        self.assertEqual(patch(patch(SOURCE)), patch(SOURCE))

    def test_rejects_unexpected_source(self):
        with self.assertRaises(ValueError):
            patch("class SpellAbilityRestriction {}")

if __name__ == "__main__":
    unittest.main()
