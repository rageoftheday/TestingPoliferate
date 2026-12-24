import io
import tempfile
import unittest
import zipfile
from pathlib import Path
from card_audit import audit_package


class InventoryTests(unittest.TestCase):
    def test_script_types_and_exclusion(self):
        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as cards:
            cards.writestr("a/example.txt", "Name:Example\nAI:RemoveDeck:All\nA:AB$ Mana\nT:Mode$ ChangesZone\nS:Mode$ Continuous\nR:Event$ DamageDone\nK:Flying\nSVar:D:DB$ Draw\nA:SP$ Draw | AILogic$ Test\n")
            cards.writestr("b/example.txt", "Name:Second\nA:AB$ Mana\n")
            cards.writestr("README.md", "A:AB$ Ignore")
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "release.zip"
            with zipfile.ZipFile(path, "w") as release:
                release.writestr("Proliferate\\home\\forge-run\\res\\cardsfolder\\cardsfolder.zip", buf.getvalue())
            report = audit_package(path)
        self.assertEqual(report["counts"]["card_scripts"], 2)
        self.assertEqual(report["counts"]["activated_ability_lines"], 2)
        self.assertEqual(report["counts"]["spell_ability_lines"], 1)
        self.assertEqual(report["counts"]["ai_remove_deck_all"], 1)
        self.assertEqual(report["counts"]["scripts_with_ai_logic"], 1)
        self.assertEqual(report["counts"]["trigger_lines"], 1)
        self.assertEqual(report["counts"]["replacement_lines"], 1)
        self.assertEqual(report["ability_apis"]["Mana"], 2)
        self.assertEqual(report["ai_remove_deck_all_scripts"], ["a/example.txt"])

    def test_missing_archive(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "release.zip"
            with zipfile.ZipFile(path, "w"):
                pass
            with self.assertRaises(ValueError):
                audit_package(path)


if __name__ == "__main__":
    unittest.main()
