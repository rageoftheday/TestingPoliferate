import csv
from pathlib import Path
import subprocess
import tempfile
import unittest
from export_phase3_source import export, verify, git


class SourceExportTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name) / "forge"
        self.root.mkdir()
        subprocess.run(["git", "init", "-q", str(self.root)], check=True)
        for name in ("changed.java", "removed.java", "unchanged.java"):
            (self.root / name).write_text("baseline")
        git(self.root, "add", ".")
        git(self.root, "-c", "user.name=Test", "-c", "user.email=test@example.invalid",
            "commit", "-qm", "base")
        self.pin = git(self.root, "rev-parse", "HEAD").decode().strip()
        self.out = Path(self.temp.name) / "snapshot"
        (self.root / "changed.java").write_text("candidate")
        (self.root / "removed.java").unlink()
        (self.root / "new-test.java").write_text("new test")

    def test_full_manifest_and_payload(self):
        export(self.root, self.out, self.pin, "candidate", "1")
        self.assertEqual((2, 1), verify(self.out))
        with (self.out / "SHA256.csv").open(newline="") as f:
            rows = {r["path"]: r for r in csv.DictReader(f)}
        self.assertEqual(set(rows), {"changed.java", "removed.java", "new-test.java"})
        self.assertEqual(rows["removed.java"]["change"], "D")
        self.assertEqual(rows["new-test.java"]["change"], "A")
        self.assertEqual(len(rows["changed.java"]["baseline_sha256"]), 64)
        self.assertTrue((self.out / "VERIFY-SOURCE.bat").exists())

    def test_detects_changed_bytes_and_extra_files(self):
        export(self.root, self.out, self.pin, "candidate", "1")
        (self.out / "files" / "changed.java").write_text("tampered")
        with self.assertRaises(ValueError):
            verify(self.out)
        (self.out / "files" / "changed.java").write_text("candidate")
        (self.out / "files" / "extra").write_text("unexpected")
        with self.assertRaises(ValueError):
            verify(self.out)

    def test_archive_manifest_requires_every_file(self):
        manifest = Path(self.temp.name) / "archive.csv"
        manifest.write_text("Path\nchanged.java\nunchanged.java\n")
        export(self.root, self.out, self.pin, "candidate", "1", manifest)
        self.assertEqual((2, 1), verify(self.out))
        manifest.write_text("Path\nabsent.java\n")
        with self.assertRaises(ValueError):
            export(self.root, Path(self.temp.name) / "other", self.pin, "candidate", "1", manifest)

    def test_wrong_pin_or_existing_output_rejected(self):
        with self.assertRaises(ValueError):
            export(self.root, self.out, "wrong", "candidate", "1")
        self.assertFalse(self.out.exists())
        self.out.mkdir()
        with self.assertRaises(ValueError):
            export(self.root, self.out, self.pin, "candidate", "1")


if __name__ == "__main__":
    unittest.main()
