import unittest
from apply_stack_elimination_guard import BEFORE, AFTER, patch

class StackEliminationGuardTest(unittest.TestCase):
    def test_exact_guard_and_idempotence(self):
        source = "prefix\n" + BEFORE + "\nunchanged suffix"
        expected = "prefix\n" + AFTER + "\nunchanged suffix"
        self.assertEqual(expected, patch(source))
        self.assertEqual(expected, patch(expected))

    def test_reject_unknown_or_ambiguous_body(self):
        for source in ("unknown", BEFORE + "\n" + BEFORE, AFTER + "\n" + BEFORE):
            with self.subTest(source=source), self.assertRaises(ValueError):
                patch(source)

if __name__ == "__main__":
    unittest.main()
