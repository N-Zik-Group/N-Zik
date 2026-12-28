"""Validate the offline comparison contract with synthetic measurements."""

from pathlib import Path
import sys
import unittest
from unittest.mock import patch

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[2] / "scripts" / "maintenance"), *sys.path]):
    from optimization_metrics import SCENARIOS, summarize


def measurement(**changes):
    row = dict(revision="abc1234", scenario="first-audio", device="Pixel 8 API 35",
               build="release64", conditions="5000 tracks, cold cache", metric="tap-to-audio",
               unit="ms", samples=[150, 130])
    return {**row, **changes}


class OptimizationMetricsTest(unittest.TestCase):
    def test_absence_has_all_gaps(self):
        empty = dict(status="unmeasured", gaps=list(SCENARIOS), comparisons=[])
        self.assertEqual(summarize(), empty)
        self.assertEqual(summarize(dict(before=[], after=[])), empty)

    def test_pools_raw_samples_and_reports_signed_delta(self):
        before = [measurement(), measurement(samples=[140, 320])]
        after = [measurement(revision="def5678", samples=[120, 110, 150])]
        result = summarize(dict(before=before, after=after))
        self.assertEqual(result["status"], "compared")
        self.assertEqual(result["gaps"], [s for s in SCENARIOS if s != "first-audio"])
        row, = result["comparisons"]
        self.assertEqual(row["before"], dict(revision="abc1234", count=4, median=145))
        self.assertEqual(row["after"], dict(revision="def5678", count=3, median=120))
        self.assertEqual(row["delta"], -25)

    def test_each_dimension_splits_unlike_samples(self):
        for field, value in dict(scenario="scrolling", device="Pixel 9", build="debug",
                                 conditions="warm cache", metric="first-frame", unit="s").items():
            with self.subTest(field=field):
                result = summarize(dict(before=[measurement()], after=[measurement(**{field: value})]))
                self.assertEqual(result["status"], "incomparable")
                self.assertEqual(len(result["comparisons"]), 2)
                for row in result["comparisons"]:
                    self.assertIsNone(row["delta"])
                    self.assertEqual(row["status"], "incomparable")
                    self.assertNotEqual(row["before"] is None, row["after"] is None)

    def test_modes_separate_and_unmatched_rows_retained(self):
        rows = [measurement(scenario=s) for s in SCENARIOS]
        result = summarize(dict(before=rows, after=rows[:-1]))
        self.assertEqual(result["status"], "partial")
        self.assertEqual(result["gaps"], ["unlimited"])
        self.assertEqual(len(result["comparisons"]), 7)
        complete = summarize(dict(before=rows, after=rows))
        self.assertEqual(complete["gaps"], [])
        self.assertEqual(complete, summarize(dict(before=rows[::-1], after=rows[::-1])))

    def test_labels_and_revisions_are_checked_before_samples(self):
        mixed = measurement(revision="different", samples=[])
        with self.assertRaisesRegex(ValueError, "Mixed revisions in before"):
            summarize(dict(before=[measurement(), mixed], after=[]))
        mixed["unit"] = " "
        with self.assertRaisesRegex(ValueError, r"Invalid unit at after\[1\]"):
            summarize(dict(before=[], after=[measurement(), mixed]))

    def test_rejects_malformed_input_and_mixed_revisions(self):
        for data in ([], {}, dict(before=[]), dict(before=[], after={}, extra=1),
                     dict(before=None, after=[]), dict(before=[None], after=[]),
                     dict(before=[measurement(), measurement(revision="other")], after=[])):
            with self.subTest(data=data), self.assertRaises(ValueError):
                summarize(data)
        for changes in (dict(extra=1), dict(unit=" "), dict(device=None), dict(scenario="other"),
                        dict(revision=1), dict(samples=[]), dict(samples="120"), dict(samples=[True]),
                        dict(samples=[-1]), dict(samples=[float("nan")]), dict(samples=[float("inf")]),
                        dict(samples=[10 ** 400]), dict(samples=[1e308, 1e308])):
            with self.subTest(changes=changes), self.assertRaises(ValueError):
                summarize(dict(before=[], after=[measurement(**changes)]))
