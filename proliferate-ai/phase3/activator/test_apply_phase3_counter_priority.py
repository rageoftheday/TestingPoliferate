import unittest
from apply_phase3_counter_priority import (
    BEFORE, AFTER, MARKER, HELPER, VALUE_BEFORE, VALUE_AFTER,
    WORTH_BEFORE, WORTH_AFTER, patch,
)

class CounterPriorityPatchTest(unittest.TestCase):
    def source(self):
        return "\n".join(("prefix", BEFORE, VALUE_BEFORE, WORTH_BEFORE, MARKER, "suffix"))

    def test_exact_patch_and_idempotence(self):
        source = self.source()
        expected = "\n".join(("prefix", AFTER, VALUE_AFTER, WORTH_AFTER, HELPER + MARKER, "suffix"))
        self.assertEqual(expected, patch(source))
        self.assertEqual(expected, patch(expected))

    def test_reject_changed_or_ambiguous_anchors(self):
        source = self.source()
        for anchor in (BEFORE, MARKER, VALUE_BEFORE, WORTH_BEFORE):
            for invalid in (source.replace(anchor, "changed", 1), source + "\n" + anchor):
                with self.subTest(anchor=anchor, invalid=invalid), self.assertRaises(ValueError):
                    patch(invalid)
        for invalid in ("none", source + "\n" + HELPER, source + "\n" + AFTER):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                patch(invalid)

    def test_reject_partial_policy_application(self):
        full = patch(self.source())
        for patched, original in ((AFTER, BEFORE), (VALUE_AFTER, VALUE_BEFORE),
                                  (WORTH_AFTER, WORTH_BEFORE), (HELPER + MARKER, MARKER)):
            with self.subTest(patched=patched), self.assertRaises(ValueError):
                patch(full.replace(patched, original, 1))

if __name__ == "__main__":
    unittest.main()
