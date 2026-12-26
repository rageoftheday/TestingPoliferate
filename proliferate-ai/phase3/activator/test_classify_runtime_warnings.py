import unittest
from classify_runtime_warnings import classify

class RuntimeWarningClassificationTests(unittest.TestCase):
    def test_distinguishes_preview_from_real_simulation_failure(self):
        report = classify([
            "Island Did not have activator set in SpellAbility_Condition.checkConditions()",
            "Warning: default (ie. inherited from base class) implementation of confirmAction is used by Gisa and Geralf for forge.ai.ability.PermanentCreatureAi.",
            "AI Attack declaration invalid, defaulting to: {}",
            "Flat Monte Carlo rollout failed, using the heuristic choice instead: java.lang.RuntimeException",
            "Couldn't map Vizier of the Scorpion",
        ])
        self.assertEqual(report["counts"]["missing_activator_preview"], 1)
        self.assertEqual(report["counts"]["default_confirm_action"], 1)
        self.assertEqual(report["critical_total"], 3)

    def test_zone_corrections_are_counted_per_instance_without_masking_failures(self):
        report = classify([
            "Correcting zone for Coveted Jewel (620)",
            "Correcting zone for Coveted Jewel (620)",
            "Correcting zone for Coveted Jewel (621)",
            "Correcting zone for Kiki-Jiki, Mirror Breaker (131)",
            "Flat Monte Carlo rollout failed",
        ])
        self.assertEqual(report["counts"]["zone_correction"], 4)
        self.assertEqual(report["critical_total"], 1)
        self.assertEqual(report["zone_corrections_by_card"][0],
                         {"card": "Coveted Jewel", "id": "620", "count": 2})
        self.assertEqual(len(report["zone_corrections_by_card"]), 3)

    def test_clean_log_is_zero(self):
        report = classify(["PHASE3_PAIRED Commander pair=0", "BUILD SUCCESS"])
        self.assertEqual(report["critical_total"], 0)
        self.assertTrue(all(v == 0 for v in report["counts"].values()))

    def test_distinct_mana_color_warning(self):
        report = classify(["hidden has neither ManaCost nor Color"])
        self.assertEqual(report["counts"]["missing_mana_or_color"], 1)
        self.assertEqual(report["critical_total"], 0)

if __name__ == "__main__":
    unittest.main()
