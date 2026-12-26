import unittest
from apply_condition_preview_fix import OLD, NEW, patch

SOURCE = """public final boolean areMet(final SpellAbility sa) {
        Player activator = sa.getActivatingPlayer();
        if (activator == null) {
            activator = sa.getHostCard().getController();
""" + OLD + """        }
        final Game game = activator.getGame();
    }
"""

class PreviewFallbackTests(unittest.TestCase):
    def test_silences_preview_only(self):
        result = patch(SOURCE)
        self.assertIn(NEW, result)
        self.assertIn("activator = sa.getHostCard().getController();", result)
        self.assertNotIn("setActivatingPlayer", result)
        self.assertNotIn("System.out.println", result)

    def test_idempotent(self):
        self.assertEqual(patch(patch(SOURCE)), patch(SOURCE))

    def test_refuses_changed_source(self):
        with self.assertRaises(ValueError):
            patch("public class SpellAbilityCondition {}")

if __name__ == "__main__":
    unittest.main()
