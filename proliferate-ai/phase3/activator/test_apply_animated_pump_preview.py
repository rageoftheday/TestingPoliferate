import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from apply_animated_pump_preview import PATCHES, patch

class AnimatedPumpPreviewPatchTest(unittest.TestCase):
    def setup_sources(self, root):
        for path, replacements in PATCHES:
            file = root / path
            file.parent.mkdir(parents=True, exist_ok=True)
            file.write_text("\n".join(before for before, _ in replacements), encoding="utf-8")

    def test_apply_check_and_idempotence(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.setup_sources(root)
            self.assertEqual("applied", patch(root))
            for path, replacements in PATCHES:
                self.assertEqual("\n".join(after for _, after in replacements),
                                 (root / path).read_text(encoding="utf-8"))
            self.assertEqual("already applied", patch(root, check=True))

    def test_drift_refuses_partial_write(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.setup_sources(root)
            (root / PATCHES[1][0]).write_text("drift", encoding="utf-8")
            before = {path: (root / path).read_text() for path, _ in PATCHES}
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual(before, {path: (root / path).read_text() for path, _ in PATCHES})
