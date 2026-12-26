import importlib.util
import unittest
from pathlib import Path

spec = importlib.util.spec_from_file_location("zone_logging", Path(__file__).with_name("apply_zone_correction_logging.py"))
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)

class ZoneLoggingPatchTests(unittest.TestCase):
    def setUp(self):
        self.source = (
            "    public final void controllerChangeZoneCorrection(final Card c) {\n"
            + module.OLD + "\n"
            + "        if (oldBattlefield == null) { return; }\n"
            + module.ANCHOR + "\n"
            + "    }\n"
            + "\n    // Temporarily disable anything\n"
        )

    def test_logging_after_guards_only(self):
        patched = module.patch(self.source)
        self.assertNotIn(module.OLD, patched)
        self.assertIn("Report only genuine controller/zone mismatches", patched)
        self.assertIn('" from " + oldBattlefield.getZoneType()', patched)
        self.assertLess(patched.index("oldBattlefield == null"), patched.index('System.out.println("Correcting zone for'))
        self.assertEqual(module.patch(patched), patched)

    def test_previously_silenced_reconstructed_source_is_preserved(self):
        silenced = self.source.replace(module.OLD, module.NEW)
        self.assertEqual(module.patch(silenced), silenced)

    def test_rejects_changed_source(self):
        with self.assertRaises(ValueError):
            module.patch(self.source.replace(module.ANCHOR, "other guard"))

if __name__ == "__main__":
    unittest.main()
