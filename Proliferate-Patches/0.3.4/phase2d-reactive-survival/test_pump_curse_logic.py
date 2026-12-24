"""Guard the Phase 2D source patch and its Boolean intent.

Run: python -m unittest -v test_pump_curse_logic.py
These are static/logic tests, NOT Forge gameplay tests.
"""
import re
import unittest
from pathlib import Path

HERE = Path(__file__).resolve().parent
PATCH = HERE / "ComputerUtil-PumpCurse-EXPERIMENTAL.patch"

OLD = "else if ((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll && topStack.isCurse())"
NEW = "else if (((threatApi == ApiType.Pump || threatApi == ApiType.PumpAll) && topStack.isCurse())"


def old_branch(api, curse):
    return api == "Pump" or (api == "PumpAll" and curse)


def corrected_branch(api, curse):
    return (api == "Pump" or api == "PumpAll") and curse


class PumpCurseTests(unittest.TestCase):
    def test_truth_table(self):
        cases = [
            ("Pump", False, False),
            ("Pump", True, True),
            ("PumpAll", False, False),
            ("PumpAll", True, True),
            ("Damage", True, False),
            ("Damage", False, False),
        ]
        for api, curse, expected in cases:
            with self.subTest(api=api, curse=curse):
                self.assertEqual(corrected_branch(api, curse), expected)

    def test_original_bug_reproduced(self):
        self.assertTrue(old_branch("Pump", False))
        self.assertFalse(corrected_branch("Pump", False))

    def test_patch_has_single_exact_replacement(self):
        patch = PATCH.read_text(encoding="utf-8")
        self.assertEqual(patch.count("-        " + OLD), 1)
        self.assertEqual(patch.count("+        " + NEW), 1)
        self.assertEqual(patch.count("\n@@ "), 1)
        self.assertIn("engine/patches/forge-ai/src/main/java/forge/ai/ComputerUtil.java", patch)
        self.assertNotIn("\r", patch)

    def test_patch_hunk_counts(self):
        patch = PATCH.read_text(encoding="utf-8")
        header = next(line for line in patch.splitlines() if line.startswith("@@ "))
        match = re.match(r"@@ -(\d+),(\d+) \+(\d+),(\d+) @@", header)
        self.assertIsNotNone(match)
        _, removed, _, added = map(int, match.groups())
        lines = patch.splitlines()
        start = lines.index(header) + 1
        hunk = lines[start:]
        self.assertEqual(sum(line.startswith((" ", "-")) for line in hunk), removed)
        self.assertEqual(sum(line.startswith((" ", "+")) for line in hunk), added)


if __name__ == "__main__":
    unittest.main()
