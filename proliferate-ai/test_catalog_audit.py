import tempfile
import unittest
import zipfile
from pathlib import Path
from catalog_audit import audit, full_match, read_catalog, LISTS


class AuditTests(unittest.TestCase):
    def make_package(self, root, bad=False):
        path = Path(root) / "sample.zip"
        with zipfile.ZipFile(path, "w") as z:
            z.writestr("Proliferate\\home\\forge-run\\res\\lists\\" + LISTS[0],
                       "# comment\nwin | Example | Alpha / Beta | Gamma\n" if not bad else "invalid\n")
            z.writestr("Proliferate/home/forge-run/res/lists/" + LISTS[1],
                       "early_game | Alpha | Delta\n")
            z.writestr("Proliferate/home/forge-run/res/lists/" + LISTS[2],
                       "late_game | Beta | Delta\n")
        return path

    def test_exact_names_and_alternative_slots(self):
        with tempfile.TemporaryDirectory() as root:
            report = audit(read_catalog(self.make_package(root)),
                           ["ALPHA", "Alph", "Delta"], ["Gamma|Beta", "Alpha|Beta", "Alpha|Delta"])
            self.assertEqual(report["entry_counts"], dict.fromkeys(LISTS, 1))
            self.assertEqual(report["cards"]["ALPHA"][LISTS[0]], [2])
            self.assertEqual(report["cards"]["Alph"][LISTS[0]], [])
            self.assertEqual(report["recipes"]["Gamma|Beta"][LISTS[0]], [2])
            self.assertEqual(report["recipes"]["Alpha|Beta"][LISTS[0]], [])
            self.assertEqual(report["recipes"]["Alpha|Delta"][LISTS[1]], [1])

    def test_no_double_counting_or_partial_recipes(self):
        self.assertFalse(full_match([["a"], ["a", "b"]], ["a", "c"]))
        self.assertFalse(full_match([["a"], ["b"], ["c"]], ["a", "b"]))
        self.assertTrue(full_match([["a", "b"], ["a"]], ["a", "b"]))

    def test_malformed_input(self):
        with tempfile.TemporaryDirectory() as root:
            with self.assertRaises(ValueError):
                read_catalog(self.make_package(root, bad=True))
        with self.assertRaises(ValueError):
            audit({}, [], ["Alpha|"])

    def test_missing_lists(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "empty.zip"
            with zipfile.ZipFile(path, "w"):
                pass
            with self.assertRaises(ValueError):
                read_catalog(path)


if __name__ == "__main__":
    unittest.main()
