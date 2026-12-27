#!/usr/bin/env python3
"""Deterministic integrity checks for the paired-match report."""
import unittest
from analyze_paired_matches import analyze, summarize_decisions

def seat(game, flag, result, termination="NATURAL"):
    return dict(format="Constructed", pair="0", game=str(game), seat="0",
                phase3=str(flag).lower(), seed="50000", deck="Deck A",
                deck_sha256="abc", result=result, termination=termination,
                own_turns="8", last_surviving_turn="15",
                max_mana_sources="5", combat_damage_taken="3", spells_cast="4")

class PairedReportTests(unittest.TestCase):
    def test_swapped_natural_results(self):
        report = analyze([seat(0, True, "WIN"), seat(1, False, "LOSS")])
        item = report["formats"]["Constructed"]
        self.assertEqual(item["pairs"], 1)
        self.assertEqual(item["policies"]["phase3"]["natural_win_rate"], 1.0)
        self.assertEqual(item["phase3_minus_phase2_natural_win_rate"], 1.0)

    def test_censoring_does_not_inflate_win_rate(self):
        report = analyze([seat(0, True, "CENSORED", "TURN_CAP"),
                          seat(1, False, "LOSS")])
        self.assertIsNone(report["formats"]["Constructed"]["policies"]["phase3"]["natural_win_rate"])
        self.assertIsNone(report["formats"]["Constructed"]["phase3_minus_phase2_natural_win_rate"])


    def test_same_seat_deck_comparison(self):
        report = analyze([seat(0, True, "WIN"), seat(1, False, "LOSS")])
        paired = report["formats"]["Constructed"]["paired_seats"]
        self.assertEqual((paired["phase3_better"], paired["phase2_better"], paired["tied"]), (1, 0, 0))
        self.assertEqual(paired["by_deck"]["Deck A"]["phase3_better"], 1)
        self.assertEqual(paired["rows"][0]["win_delta"], 1)

    def test_censored_pair_not_scored_as_defeat(self):
        report = analyze([seat(0, True, "CENSORED", "TURN_CAP"), seat(1, False, "WIN")])
        paired = report["formats"]["Constructed"]["paired_seats"]
        self.assertEqual(paired["censored_pairs"], 1)
        self.assertEqual(paired["phase2_better"], 0)
        self.assertIsNone(paired["rows"][0]["win_delta"])

    def test_natural_pair_metric_deltas_exclude_censored_pairs(self):
        natural = [seat(0, True, "WIN"), seat(1, False, "LOSS")]
        natural[0]["max_mana_sources"] = "8"
        censored = [dict(seat(0, True, "CENSORED", "TURN_CAP"), pair="1", seed="50001"),
                    dict(seat(1, False, "LOSS"), pair="1", seed="50001")]
        censored[0]["max_mana_sources"] = "100"
        report = analyze(natural + censored)["formats"]["Constructed"]["paired_seats"]
        self.assertEqual(report["natural_both"], 1)
        self.assertEqual(report["mean_metric_deltas_natural_pairs"]["max_mana_sources"], 3.0)

    def test_natural_pair_metric_deltas_null_when_all_censored(self):
        report = analyze([seat(0, True, "CENSORED", "TURN_CAP"), seat(1, False, "LOSS")])
        self.assertIsNone(report["formats"]["Constructed"]["paired_seats"]
                          ["mean_metric_deltas_natural_pairs"]["max_mana_sources"])

    def test_rejects_missing_swap(self):
        with self.assertRaises(ValueError):
            analyze([seat(0, True, "WIN"), seat(1, True, "LOSS")])

    def test_rejects_capped_win(self):
        with self.assertRaises(ValueError):
            analyze([seat(0, True, "WIN", "TURN_CAP"), seat(1, False, "LOSS")])

    def test_rejects_duplicate_seat_row(self):
        with self.assertRaises(ValueError):
            analyze([seat(0, True, "WIN"), seat(0, True, "WIN"), seat(1, False, "LOSS")])

    def test_rejects_reused_seed_across_pairs(self):
        first = [seat(0, True, "WIN"), seat(1, False, "LOSS")]
        second = [dict(row, pair="1") for row in first]
        with self.assertRaises(ValueError):
            analyze(first + second)

    def test_rejects_mismatched_seed(self):
        other = seat(1, False, "LOSS")
        other["seed"] = "50001"
        with self.assertRaises(ValueError):
            analyze([seat(0, True, "WIN"), other])

    def test_combat_decision_join_and_deduplication(self):
        rows = [seat(0, True, "WIN"), seat(1, False, "LOSS")]
        event = dict(format="Constructed", pair="0", game="0", seed="50000", seat="0",
                     turn="7", event="DECLINED_OPEN_BOARD_LETHAL_ESTIMATE", detail="defender=1")
        attack = dict(event, event="ATTACK_DECLARATION")
        report = summarize_decisions(rows, [event, dict(event, detail="defender=2"), attack])
        counts = report["formats"]["Constructed"]["phase3"]
        self.assertEqual(counts["DECLINED_OPEN_BOARD_LETHAL_ESTIMATE"], 2)
        self.assertEqual(counts["distinct_turns_with_estimate"], 1)
        self.assertEqual(counts["ATTACK_DECLARATION"], 1)
        self.assertEqual(report["formats"]["Constructed"]["phase2"]["ATTACK_DECLARATION"], 0)
        with self.assertRaises(ValueError):
            summarize_decisions(rows, [dict(event, seed="99999")])

    def test_monte_carlo_decision_join_and_counts(self):
        rows = [seat(0, True, "WIN"), seat(1, False, "LOSS")]
        event = dict(format="Constructed", pair="0", game="0", seed="50000", seat="0",
                     turn="7", event="FLAT_MC_DECISION",
                     detail="context=RESPOND;reason=hold;candidates=3;rollouts=6;pruned=1;decided=true;hold=true")
        report = summarize_decisions(rows, [event])["formats"]["Constructed"]
        self.assertEqual(report["phase3"]["FLAT_MC_DECISION"], 1)
        self.assertEqual(report["phase3"]["flat_mc"]["reasons"], {"hold": 1})
        self.assertEqual(report["phase3"]["flat_mc"]["rollouts"], 6)
        self.assertEqual(report["phase3"]["flat_mc"]["hold"], 1)
        self.assertEqual(report["phase2"]["FLAT_MC_DECISION"], 0)
        with self.assertRaises(ValueError):
            summarize_decisions(rows, [dict(event, detail=event["detail"].replace("rollouts=6", "rollouts=-1"))])
        with self.assertRaises(ValueError):
            summarize_decisions(rows, [dict(event, detail="context=RESPOND")])

if __name__ == "__main__":
    unittest.main()
