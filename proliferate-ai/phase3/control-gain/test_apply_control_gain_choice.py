import importlib.util
from pathlib import Path
import tempfile
import unittest

HERE = Path(__file__).with_name("apply_control_gain_choice.py")
spec = importlib.util.spec_from_file_location("control_gain_patch", HERE)
patch = importlib.util.module_from_spec(spec)
spec.loader.exec_module(patch)

class ControlGainPatchTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        self.file = self.root / "forge-ai/src/main/java/forge/ai/ability/ControlGainAi.java"
        self.file.parent.mkdir(parents=True)
        self.original = "class ControlGainAi {\n" + patch.ANCHOR + " Player p) {}\n}"
        self.file.write_text(self.original)

    def test_applies_once_and_idempotent(self):
        self.assertEqual("applied", patch.apply(self.root))
        self.assertIn("getMostExpensivePermanentAI(candidates)", self.file.read_text())
        self.assertEqual("already applied", patch.apply(self.root))

    def test_refuses_unknown_source(self):
        self.file.write_text("class ControlGainAi {}")
        with self.assertRaises(RuntimeError):
            patch.apply(self.root)
        self.assertEqual("class ControlGainAi {}", self.file.read_text())

    def test_refuses_existing_override(self):
        self.file.write_text(self.original + "\nprotected Card chooseSingleCard() {}")
        with self.assertRaises(RuntimeError):
            patch.apply(self.root)

if __name__ == "__main__":
    unittest.main()
