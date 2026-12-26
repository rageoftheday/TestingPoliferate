import unittest
from tempfile import TemporaryDirectory
from pathlib import Path
from apply_phase3_tutor_development import PATCHES, EFFECT, patch


class TutorDevelopmentPatchTest(unittest.TestCase):
    def create_sources(self, root):
        for relative, replacements in PATCHES:
            f = root / relative
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text("\n".join(before for before, _ in replacements), encoding="utf-8")

    def test_apply_check_and_idempotence(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.create_sources(root)
            self.assertEqual("applied", patch(root))
            for relative, replacements in PATCHES:
                self.assertEqual("\n".join(after for _, after in replacements),
                                 (root / relative).read_text())
            self.assertEqual("already applied", patch(root, check=True))
            self.assertEqual("already applied", patch(root))

    def test_drift_never_partially_applies(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.create_sources(root)
            (root / EFFECT).write_text("unexpected source", encoding="utf-8")
            before = {path: (root / path).read_text() for path, _ in PATCHES}
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual(before, {path: (root / path).read_text() for path, _ in PATCHES})

    def test_check_does_not_write_unapplied_sources(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.create_sources(root)
            before = {path: (root / path).read_text() for path, _ in PATCHES}
            with self.assertRaises(RuntimeError):
                patch(root, check=True)
            self.assertEqual(before, {path: (root / path).read_text() for path, _ in PATCHES})
