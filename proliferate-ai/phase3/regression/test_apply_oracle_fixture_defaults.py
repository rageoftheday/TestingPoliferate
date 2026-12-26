import unittest
from pathlib import Path
from tempfile import TemporaryDirectory
from apply_oracle_fixture_defaults import PATCHES, patch


class OracleFixturePatchTest(unittest.TestCase):
    def setup_sources(self, root):
        for path, before, _ in PATCHES:
            f = root / path
            f.parent.mkdir(parents=True, exist_ok=True)
            f.write_text(before, encoding="utf-8")

    def test_apply_check_and_idempotence(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.setup_sources(root)
            self.assertEqual("applied", patch(root))
            for path, _, after in PATCHES:
                self.assertEqual(after, (root / path).read_text(encoding="utf-8"))
            self.assertEqual("already applied", patch(root, check=True))

    def test_drift_prevents_partial_write(self):
        with TemporaryDirectory() as d:
            root = Path(d)
            self.setup_sources(root)
            (root / PATCHES[1][0]).write_text("drift", encoding="utf-8")
            with self.assertRaises(RuntimeError):
                patch(root)
            self.assertEqual(PATCHES[0][1], (root / PATCHES[0][0]).read_text(encoding="utf-8"))
