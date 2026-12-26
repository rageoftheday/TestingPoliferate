import unittest
from apply_permanent_confirm_action_fix import patch, OVERRIDE, ANCHOR

SOURCE = """package forge.ai.ability;
public class PermanentCreatureAi extends PermanentAi {
    protected boolean canPlayAI() { return true; }
}
"""

class ConfirmActionTests(unittest.TestCase):
    def test_preserves_inherited_true(self):
        result = patch(SOURCE)
        self.assertIn(OVERRIDE, result)
        self.assertIn("return true;", result)
        self.assertEqual(result.count("boolean confirmAction("), 1)

    def test_idempotent(self):
        self.assertEqual(patch(patch(SOURCE)), patch(SOURCE))

    def test_refuses_existing_override(self):
        with self.assertRaises(ValueError):
            patch(SOURCE.replace(ANCHOR, ANCHOR + "\nboolean confirmAction() {}"))

if __name__ == "__main__":
    unittest.main()
