import tempfile
import unittest
from pathlib import Path
from build_card_token_index import build

class CardTokenIndexTests(unittest.TestCase):
    def test_producer_link_and_card_metadata(self):
        with tempfile.TemporaryDirectory() as d:
            cards=Path(d)/"cards.xml"; tokens=Path(d)/"tokens.xml"
            cards.write_text('<root><card><name>Maker</name><text>Create tokens.</text><prop><manacost>2G</manacost><cmc>3</cmc><type>Creature</type><coloridentity>G</coloridentity></prop></card></root>')
            tokens.write_text('<root><card><name>Plant Token</name><text>Reach</text><prop><pt>1/1</pt></prop><reverse-related count="x">Maker</reverse-related><token>1</token></card></root>')
            result=build(cards,tokens)
            self.assertEqual(result["matched_producers"],1)
            self.assertEqual(result["cards"]["Maker"]["mana_cost"],"2G")
            self.assertEqual(result["cards"]["Maker"]["token_definitions"][0]["count_hint"],"x")

    def test_unmatched_and_non_token_ignored(self):
        with tempfile.TemporaryDirectory() as d:
            cards=Path(d)/"cards.xml"; tokens=Path(d)/"tokens.xml"
            cards.write_text("<root/>")
            tokens.write_text('<root><card><name>Treasure</name><reverse-related>Missing Maker</reverse-related><token>1</token></card><card><name>Not Token</name><reverse-related>Wrong</reverse-related></card></root>')
            result=build(cards,tokens)
            self.assertEqual(result["unmatched_producers"],["Missing Maker"])

if __name__=="__main__": unittest.main()
