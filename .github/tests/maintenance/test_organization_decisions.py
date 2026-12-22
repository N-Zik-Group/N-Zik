"""Reopen reviewed findings when their evidence changes."""

import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[2] / "scripts" / "maintenance"), *sys.path]):
    import organization_decisions as decisions
    import organization_report


class OrganizationDecisionsTest(unittest.TestCase):
    def setUp(self):
        self.files = [{"path": "ui/card/View.kt", "kind": "file"}]
        self.hashes = {"ui/card/View.kt": "before"}
        self.item = dict(rule="Singleton", path="ui/card", reason="one file")
        self.key = decisions.fingerprints(self.files, self.hashes)(self.item)
        self.accepted = {self.key: ("Singleton", "ui/card", "Independent owner")}

    def classify(self, items, hashes):
        layout = dict(files=self.files, known=[], review=items)
        remaining, stale = decisions.classify(layout, [], hashes, self.accepted)
        self.assertEqual([], remaining)
        return layout, stale

    def test_exact_case_shows_reason_and_unrelated_new_case_stays_open(self):
        new = dict(self.item, path="new/card")
        layout, stale = self.classify([self.item, new], self.hashes)
        self.assertEqual([], stale)
        self.assertEqual(["new/card"], [r["path"] for r in layout["review"]])
        self.assertEqual("Independent owner", layout["known"][0]["knownReason"])
        self.assertEqual(["ui/card"], layout["known"][0]["paths"])

    def test_edit_or_new_child_reopens_only_that_decision(self):
        for hashes in ({"ui/card/View.kt": "after"}, self.hashes):
            if hashes == self.hashes:
                self.files.append({"path": "ui/card/nested/Other.kt", "kind": "file"})
            layout, stale = self.classify([self.item], hashes)
            self.assertEqual(0, len(layout["known"]))
            self.assertNotEqual(self.key, layout["review"][0]["fingerprint"])
            self.assertEqual(self.key, stale[0]["fingerprint"])

    def test_moved_path_wrong_rule_and_changed_related_file_do_not_match(self):
        item = dict(rule="TestCounterpart", path="ui/CardTest.kt", related=["ui/card/View.kt"])
        digest = decisions.fingerprints(self.files, self.hashes)(item)
        registry = {digest: ("TestCounterpart", item["path"], "Test owner")}
        for candidate, hashes in [(dict(item, path="other/CardTest.kt"), self.hashes),
                                  (dict(item, rule="EmptyDirectory"), self.hashes),
                                  (item, {"ui/card/View.kt": "changed"})]:
            layout = dict(files=self.files, known=[], review=[])
            pending, stale = decisions.classify(layout, [candidate], hashes, registry)
            self.assertEqual((1, 1, 0), (len(pending), len(stale), len(layout["known"])))

    def test_invalid_or_duplicate_record_is_rejected(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            path = root / decisions.REGISTRY
            path.parent.mkdir(parents=True)
            row = ["Singleton", "ui/card", self.key, "Independent owner"]
            for records in ([row, row], [row[:3] + [""]], [["EmptyDirectory", *row[1:]]]):
                path.write_text(json.dumps(records))
                with self.assertRaises(ValueError):
                    decisions.load_decisions(root, {decisions.REGISTRY: "file"})

    def test_decisions_render_without_executable_markup(self):
        page = organization_report.render({"knownReason": "</script><img src=x>"})
        self.assertNotIn("</script><img", page)
        self.assertIn('findings.length + " to review', page)
        self.assertIn("index.reviewedCount", page)
