"""Unit checks for safe, idempotent Forge source patching."""
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from apply_phase3_creature_type_fallback import SOURCE, BEFORE, AFTER, patch

class CreatureTypePatchTest(unittest.TestCase):
    def test_dry_run_and_apply_are_safe(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text("header\n" + BEFORE + "footer\n", encoding="utf-8")
            self.assertIn("dry-run", patch(root, False))
            self.assertIn(BEFORE, file.read_text())
            self.assertEqual("applied", patch(root, True))
            self.assertIn(AFTER, file.read_text())
            self.assertEqual("already applied", patch(root, True))
            self.assertTrue(file.with_suffix(".java.phase3-creature-type.bak").exists())

    def test_unknown_upstream_is_rejected(self):
        with TemporaryDirectory() as temp:
            root = Path(temp)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text("upstream changed", encoding="utf-8")
            with self.assertRaisesRegex(RuntimeError, "refusing"):
                patch(root, True)
            self.assertEqual("upstream changed", file.read_text())

if __name__ == "__main__":
    unittest.main()
