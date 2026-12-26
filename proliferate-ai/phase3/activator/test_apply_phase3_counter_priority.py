import unittest
from apply_phase3_counter_priority import BEFORE, AFTER, MARKER, HELPER, patch

class CounterPriorityPatchTest(unittest.TestCase):
    def test_exact_patch_and_idempotence(self):
        source = "prefix\n" + BEFORE + "\n" + MARKER + "\nsuffix"
        expected = "prefix\n" + AFTER + "\n" + HELPER + MARKER + "\nsuffix"
        self.assertEqual(expected, patch(source))
        self.assertEqual(expected, patch(expected))

    def test_reject_changed_or_ambiguous_anchors(self):
        for source in ("none", BEFORE, MARKER, BEFORE + BEFORE + MARKER,
                       BEFORE + MARKER + HELPER, AFTER + MARKER):
            with self.subTest(source=source), self.assertRaises(ValueError):
                patch(source)

if __name__ == "__main__":
    unittest.main()
