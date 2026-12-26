from pathlib import Path
from tempfile import TemporaryDirectory
import unittest
from apply_trample_excess_choice import SOURCE, BEFORE, AFTER, patch

class TrampleExcessPatchTest(unittest.TestCase):
    def test_apply_and_check(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text(BEFORE, encoding="utf-8")
            self.assertEqual("applied", patch(root))
            self.assertEqual(AFTER, file.read_text())
            self.assertEqual("already applied", patch(root, check=True))

    def test_refuses_drift(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text("unexpected", encoding="utf-8")
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual("unexpected", file.read_text())
