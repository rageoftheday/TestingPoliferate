"""Source-independent guard for Phase 2D's intended Boolean classification.

This is not a Forge gameplay test. Run: python -m unittest -v test_pump_curse_logic.py
"""
import unittest


def old_branch(api, curse):
    return api == "Pump" or api == "PumpAll" and curse


def corrected_branch(api, curse):
    return (api == "Pump" or api == "PumpAll") and curse


class PumpCurseTests(unittest.TestCase):
    def test_noncurse_single_target_pump_is_not_threat(self):
        self.assertTrue(old_branch("Pump", False))
        self.assertFalse(corrected_branch("Pump", False))

    def test_curse_single_target_pump_is_still_considered(self):
        self.assertTrue(corrected_branch("Pump", True))

    def test_noncurse_global_pump_is_not_threat(self):
        self.assertFalse(corrected_branch("PumpAll", False))

    def test_curse_global_pump_is_still_considered(self):
        self.assertTrue(corrected_branch("PumpAll", True))

    def test_other_api_not_matched(self):
        self.assertFalse(corrected_branch("Damage", True))


if __name__ == "__main__":
    unittest.main()
