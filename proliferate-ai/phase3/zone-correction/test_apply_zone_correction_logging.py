import unittest
from apply_zone_correction_logging import METHOD, GUARD, OLD, NEW, patch

class ZoneLoggingPatchTests(unittest.TestCase):
    def setUp(self):
        self.source = METHOD + "\n" + GUARD + "\n\n" + OLD + "\n        oldBattlefield.remove(c);\n    }\n\n    // Temporarily disable anything\n"

    def test_only_diagnostic_changes(self):
        patched = patch(self.source)
        self.assertEqual(patched.replace(NEW, OLD), self.source)
        self.assertLess(patched.index(GUARD), patched.index(NEW))
        self.assertIn('game.isSimulationCopy() ? "simulation" : "live"', patched)

    def test_idempotent(self):
        self.assertEqual(patch(patch(self.source)), patch(self.source))

    def test_rejects_unknown_or_missing_log(self):
        for source in (self.source.replace(OLD, ""), self.source.replace(GUARD, ""), self.source.replace(OLD, OLD + "\n" + OLD)):
            with self.subTest(source=source):
                with self.assertRaises(ValueError):
                    patch(source)

    def test_rejects_log_before_guard(self):
        with self.assertRaises(ValueError):
            patch(self.source.replace(GUARD + "\n\n" + OLD, OLD + "\n\n" + GUARD))

if __name__ == "__main__":
    unittest.main()
