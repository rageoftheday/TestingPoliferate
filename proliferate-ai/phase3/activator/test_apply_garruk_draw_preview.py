from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from apply_garruk_draw_preview import ANCHORS, SOURCE, patch

class GarrukPreviewPatchTest(unittest.TestCase):
    def test_apply_idempotent_and_check(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text("\n".join(before for before, after in ANCHORS), encoding="utf-8")
            self.assertEqual("applied", patch(root))
            self.assertEqual("already applied", patch(root, check=True))
            self.assertEqual("already applied", patch(root))
            self.assertTrue(all(after in file.read_text() for before, after in ANCHORS))

    def test_refuses_changed_source(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            file = root / SOURCE
            file.parent.mkdir(parents=True)
            file.write_text("unexpected source", encoding="utf-8")
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual("unexpected source", file.read_text())
