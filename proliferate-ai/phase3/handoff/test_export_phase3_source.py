import csv
from pathlib import Path
import subprocess
import tempfile
import unittest
from export_phase3_source import export, verify, git
from apply_phase3_source import transaction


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


    def prepare_transaction(self):
        export(self.root, self.out, self.pin, "candidate", "1")
        git(self.root, "reset", "--hard", "HEAD")
        (self.root / "new-test.java").unlink()
        return Path(self.temp.name) / "backup"

    def test_windows_launchers_and_transaction(self):
        backup = self.prepare_transaction()
        for name in ("DRY-RUN-SOURCE.bat", "APPLY-SOURCE.bat", "ROLLBACK-SOURCE.bat"):
            self.assertTrue((self.out / name).is_file())
        transaction(self.out, self.root, backup, "dry-run")
        self.assertFalse(backup.exists())
        self.assertEqual("baseline", (self.root / "changed.java").read_text())
        transaction(self.out, self.root, backup, "apply")
        self.assertEqual("candidate", (self.root / "changed.java").read_text())
        self.assertFalse((self.root / "removed.java").exists())
        self.assertEqual("new test", (self.root / "new-test.java").read_text())
        transaction(self.out, self.root, backup, "rollback")
        self.assertEqual(b"", git(self.root, "status", "--porcelain"))
        self.assertTrue((backup / "transaction.json").exists())

    def test_dirty_checkout_refused_before_writes(self):
        backup = self.prepare_transaction()
        (self.root / "unchanged.java").write_text("local edit")
        with self.assertRaises(ValueError):
            transaction(self.out, self.root, backup, "apply")
        self.assertFalse(backup.exists())
        self.assertEqual("baseline", (self.root / "changed.java").read_text())

    def test_rollback_does_not_overwrite_new_edits(self):
        backup = self.prepare_transaction()
        transaction(self.out, self.root, backup, "apply")
        (self.root / "changed.java").write_text("new user edit")
        with self.assertRaises(ValueError):
            transaction(self.out, self.root, backup, "rollback")
        self.assertEqual("new user edit", (self.root / "changed.java").read_text())
        self.assertTrue((self.root / "new-test.java").exists())

    def test_tampered_backup_refused(self):
        backup = self.prepare_transaction()
        transaction(self.out, self.root, backup, "apply")
        (backup / "original" / "changed.java").write_text("tampered")
        with self.assertRaises(ValueError):
            transaction(self.out, self.root, backup, "rollback")
        self.assertEqual("candidate", (self.root / "changed.java").read_text())

if __name__ == "__main__":
    unittest.main()
