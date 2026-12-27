import copy
import unittest
from verify_paired_evidence import verify, FORGE_PIN, SEATS

SOURCE = "a" * 40
RUN = "123"

def fixture():
    rows, events = [], []
    for fmt, n in SEATS.items():
        for game in ("0", "1"):
            for seat in range(n):
                ident = dict(format=fmt, pair="50000", seed="50000", game=game, seat=str(seat))
                rows.append(dict(ident, phase3=str(seat % 2 == int(game)).lower(),
                                 deck=f"deck-{seat}", deck_sha256=hex(seat+1)[2:]*64,
                                 termination="NATURAL", result="WIN" if seat == 0 else "LOSS",
                                 game_turns=str(n), own_turns="1", last_surviving_turn=str(n),
                                 final_life="1", max_mana_sources="1", combat_damage_taken="2",
                                 spells_cast="1", elapsed_ms="100"))
                t = str(seat+1)
                events.extend([dict(ident, turn=t, event=kind, detail=detail)
                               for kind, detail in (("TURN", ""), ("SPELL", "Fixture spell"),
                                   ("FLAT_MC_DECISION", "decision"), ("ATTACK_DECLARATION", "{}"),
                                   ("COMBAT_DAMAGE_TAKEN", "2"))])
    blocks=[dict(source_commit=SOURCE, workflow_run=RUN, workflow_attempt="1",
                 seed_base=50000, pairs_per_format=1, forge_pin=FORGE_PIN)]
    return rows, events, blocks

class IntegrityTests(unittest.TestCase):
    def run_fixture(self, change=None):
        rows, events, blocks = fixture()
        if change:
            change(rows, events, blocks)
        return verify(rows, events, blocks, SOURCE, RUN, [50000], 1)

    def test_valid(self):
        result = self.run_fixture()
        self.assertEqual((result["games"], result["seats"], result["events"],
                          result["counter_reconciliations"]), (4,12,60,36))

    def test_reject_unjoined_non_decision(self):
        with self.assertRaisesRegex(ValueError, "Unjoined event"):
            self.run_fixture(lambda r,e,b: e[1].update(seat="99"))

    def test_reject_event_loss_or_damage_change(self):
        for index, change in ((1, {"event":"BLOCK_DECLARATION"}), (4, {"detail":"3"})):
            with self.subTest(index=index), self.assertRaisesRegex(ValueError, "mismatch"):
                self.run_fixture(lambda r,e,b: e[index].update(change))

    def test_reject_missing_game_or_duplicate_seat(self):
        with self.assertRaisesRegex(ValueError, "Incomplete seats"):
            self.run_fixture(lambda r,e,b: r.pop())
        with self.assertRaisesRegex(ValueError, "Duplicate seat"):
            self.run_fixture(lambda r,e,b: r.append(copy.deepcopy(r[0])))

    def test_reject_two_winners(self):
        with self.assertRaisesRegex(ValueError, "Invalid game outcome"):
            self.run_fixture(lambda r,e,b: r[1].update(result="WIN"))

    def test_reject_phase_drift(self):
        with self.assertRaisesRegex(ValueError, "phase assignment"):
            self.run_fixture(lambda r,e,b: r[0].update(phase3="false"))

    def test_reject_deck_drift(self):
        with self.assertRaisesRegex(ValueError, "Deck drift"):
            self.run_fixture(lambda r,e,b: r[4].update(deck_sha256="f"*64))

    def test_reject_provenance_change(self):
        with self.assertRaisesRegex(ValueError, "provenance"):
            self.run_fixture(lambda r,e,b: b[0].update(source_commit="b"*40))

    def test_reject_bad_event_turn(self):
        with self.assertRaisesRegex(ValueError, "chronological"):
            self.run_fixture(lambda r,e,b: e[6].update(turn="0"))

    def test_validate_missed_lethal_estimate_and_coverage(self):
        def insert(r,e,b,detail):
            e.insert(4, dict(e[3], event="DECLINED_OPEN_BOARD_LETHAL_ESTIMATE", detail=detail))
        valid = self.run_fixture(lambda r,e,b: insert(r,e,b,"defender=1;life=2;unblocked_damage=3;attackers=[Creature]"))
        c = valid["observations"]["Commander"]["phase3"]
        self.assertEqual(c["DECLINED_OPEN_BOARD_LETHAL_ESTIMATE"],1)
        self.assertEqual(c["empty_attack_declarations"],4)
        with self.assertRaisesRegex(ValueError,"Invalid lethal estimate"):
            self.run_fixture(lambda r,e,b: insert(r,e,b,"defender=1;life=4;unblocked_damage=3;attackers=[Creature]"))

    def test_capped_is_censored_not_draw(self):
        def cap(r,e,b):
            for row in r[:4]:
                row.update(game_turns="5", termination="TURN_CAP", result="CENSORED")
        result = self.run_fixture(cap)
        self.assertEqual(result["natural_games"],3)

if __name__ == "__main__":
    unittest.main()
