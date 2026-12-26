import unittest
from apply_simulation_terminal_guard import (
    patch, METHOD, NEXT, BEFORE_END, AFTER_END, PRE_GUARD, POST_GUARD
)

class TerminalGuardTest(unittest.TestCase):
    def test_patch_is_scoped_and_idempotent(self):
        body = METHOD + "\n" + BEFORE_END + "\n" + AFTER_END + "\n    }\n"
        original = BEFORE_END + "\n" + body + NEXT + "\n" + BEFORE_END
        result = patch(original)
        self.assertIn(PRE_GUARD, result)
        self.assertIn(POST_GUARD, result)
        self.assertEqual(result, patch(result))
        self.assertTrue(result.startswith(BEFORE_END))
        self.assertTrue(result.endswith(BEFORE_END))

    def test_unknown_method_fails_closed(self):
        with self.assertRaises(ValueError):
            patch(METHOD + "\n" + NEXT)

if __name__ == "__main__":
    unittest.main()
