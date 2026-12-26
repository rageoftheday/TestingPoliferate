import unittest
from tempfile import TemporaryDirectory
from pathlib import Path
from apply_phase3_tutor_development import SOURCE, BEFORE, AFTER, HELPER_BEFORE, HELPER_AFTER, patch

class TutorDevelopmentPatchTest(unittest.TestCase):
    def test_apply_check_and_idempotence(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            f = root / SOURCE
            f.parent.mkdir(parents=True)
            f.write_text(BEFORE + "\n" + HELPER_BEFORE, encoding="utf-8")
            self.assertEqual("applied", patch(root))
            self.assertEqual(AFTER + "\n" + HELPER_AFTER, f.read_text())
            self.assertEqual("already applied", patch(root, check=True))

    def test_drift_never_partially_applies(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            f = root / SOURCE
            f.parent.mkdir(parents=True)
            f.write_text(BEFORE, encoding="utf-8")
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual(BEFORE, f.read_text())
