"""Exercise the Detekt method guard without a Gradle or network dependency."""

from contextlib import redirect_stderr, redirect_stdout
from io import StringIO
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[2] / "scripts" / "maintenance"), *sys.path]):
    import check_maintenance as checks
    import maintenance_complexity as complexity


def diagnostic(name="render", score=15, threshold=15):
    return (f"The function {name} appears to be too complex based on Cyclomatic Complexity "
            f"(complexity: {score}). Defined complexity threshold for methods is set to '{threshold}'")


class ComplexityTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.file = self.root / "complexity.json"
        self.path = "View.kt"
        self.source = "class View { fun render(item: Song, size: Int) = item }"
        self.measurement = self.measure(self.source)
        self.key = self.path, self.measurement.method, self.measurement.signature

    def measure(self, text, name="render", score=15):
        offset = text.rindex(name)
        line = text.count("\n", 0, offset) + 1
        prefix = text[:offset].split("\n")[-1]
        column = len(prefix.encode("utf-16-le")) // 2 + 1
        return checks.method_measurement(text, line, column, diagnostic(name.strip("`"), score))

    def reference(self, rows):
        data = {"version": 1, "threshold": 15, "ceilings": rows}
        self.file.write_text(json.dumps(data), encoding="utf-8")
        return complexity.reference(self.file)

    def test_inclusive_threshold_and_legacy_increases(self):
        for previous, score, fails in [(None, 15, True), (None, 16, True), (15, 15, False),
                                       (17, 15, False), (17, 17, False), (17, 18, True)]:
            with self.subTest(previous=previous, score=score):
                ceilings = self.reference([] if previous is None else [[*self.key, previous]])
                rows, stale = complexity.compare([(self.path, 2, self.measure(self.source, score=score))], ceilings)
                self.assertEqual(rows[0]["new"], fails)
                self.assertEqual(rows[0]["score"], score)
                self.assertEqual(rows[0]["previousCeiling"], previous)
                self.assertEqual(bool(stale), previous is not None and previous > score)
                if stale:
                    self.assertEqual(stale[0]["score"], score)
        rows, stale = complexity.compare([], {self.key: 17})
        self.assertEqual(rows, [])
        self.assertEqual(stale[0]["previousCeiling"], 17)
        self.assertIsNone(stale[0]["score"])

    def test_class_overloads_receivers_and_file_copies_do_not_inherit_ceilings(self):
        ceilings = {self.key: 19}
        for source in (self.source.replace("View", "Card"), self.source.replace("Song", "Album"),
                       self.source.replace("render", "Song.render"), self.source.replace("render", "Album.render")):
            with self.subTest(source=source):
                rows, stale = complexity.compare([(self.path, 1, self.measure(source))], ceilings)
                self.assertTrue(rows[0]["new"])
                self.assertIsNone(rows[0]["previousCeiling"])
                self.assertEqual(len(stale), 1)
        rows, stale = complexity.compare([(p, 1, self.measurement) for p in (self.path, "Copy.kt")], ceilings)
        self.assertEqual([r["path"] for r in rows if r["new"]], ["Copy.kt"])
        self.assertEqual(stale[0]["score"], 15)

    def test_class_and_receiver_on_the_same_line_are_bound_by_column(self):
        text = "class A { fun Foo.render() {} }; class B { fun Bar.render() {} }"
        first = checks.method_measurement(text, 1, text.index("render") + 1, diagnostic())
        second = self.measure(text)
        self.assertNotEqual(first.signature, second.signature)
        self.assertNotEqual(self.measure("fun Foo.render() {}"), self.measure("fun Bar.render() {}"))
        self.assertNotEqual(self.measure("fun outer(i: Int) { fun render() {} }"),
                            self.measure("fun outer(i: String) { fun render() {} }"))

    def test_saver_companion_and_anonymous_property_objects_do_not_share_a_ceiling(self):
        body = " { fun restore(value: Any?, fallback: () -> Appearance): Appearance = fallback() }"

        def saver(owner):
            return self.measure("class Appearance { " + owner + " : Saver<Appearance, Any>" + body + " }", "restore")

        companion = saver("companion object")
        first = saver("val first = object")
        second = saver("val second: Saver<Appearance, Any> = object")
        self.assertNotEqual(first.signature, second.signature)
        ceilings = {("Appearance.kt", companion.method, companion.signature): 15}
        for item, new in [(companion, False), (first, True), (second, True)]:
            rows, _ = complexity.compare([("Appearance.kt", 1, item)], ceilings)
            self.assertEqual(rows[0]["new"], new)

    def test_function_type_extension_binds_the_named_method_parameters(self):
        text = "private fun ((Int) -> String).cacheLabel(name: String): String = name"
        method = self.measure(text, "cacheLabel")
        self.assertEqual(method.method, "cacheLabel")
        self.assertNotEqual(method, self.measure(text.replace("Int", "Long"), "cacheLabel"))
        self.assertNotEqual(method, self.measure(text.replace("name: String", "name: Int"), "cacheLabel"))

    def test_trailing_parameter_comma_preserves_a_download_query_improvement(self):
        text = ("internal suspend fun SongTable.autoDownloadedSongs(\n"
                "    ids: Set<String>,\n    sort: SongSortBy,\n    order: SortOrder,\n): List<Song> = emptyList()")
        original = self.measure(text, "autoDownloadedSongs", 16)
        improved = self.measure(text.replace("SortOrder,", "SortOrder"), "autoDownloadedSongs", 15)
        path = "SongsBrowseHandler.kt"
        rows, stale = complexity.compare([(path, 1, improved)], {(path, original.method, original.signature): 16})
        self.assertFalse(rows[0]["new"])
        self.assertEqual(rows[0]["previousCeiling"], 16)
        self.assertEqual(stale[0]["score"], 15)
        self.assertEqual(self.measure("fun outer(n: Int,) { fun render() {} }"),
                         self.measure("fun outer(n: Int) { fun render() {} }"))

    def test_whitespace_comments_line_shifts_utf16_and_backticks(self):
        moved = '// fun render()\n\nclass View { /* \U0001f3b5 */ fun render(\n item: Song, size: Int ) = other }'
        self.assertEqual(self.measure(moved), self.measurement)
        name = "`render song`"
        self.assertEqual(self.measure(f"fun {name}() = Unit", name).method, "render song")
        self.assertNotEqual(self.measure('fun render(arg: String = ")") {}'),
                            self.measure('fun render(arg: String = "(") {}'))

    def test_malformed_or_ambiguous_evidence_is_incomplete(self):
        for message in ["", diagnostic(score="not-a-score"), diagnostic(score=14), diagnostic(score=15.5),
                        diagnostic(threshold=16), diagnostic(name="other"), diagnostic() + " 13"]:
            with self.subTest(message=message), self.assertRaises(ValueError):
                checks.method_measurement("fun render() {}", 1, 5, message)
        for text, line, col in [("fun render() {}", 1, 0), ("fun render() {}", 1, 99),
                                ("fun render() {}", 2, 5), ("fun render() {}", 1, 4),
                                ("render()", 1, 1), ("fun render(", 1, 5)]:
            with self.assertRaises(ValueError):
                checks.method_measurement(text, line, col, diagnostic())
        with self.assertRaisesRegex(ValueError, "Ambiguous"):
            complexity.compare([(self.path, 1, self.measurement)] * 2, {})

    def test_invalid_or_duplicate_ceilings(self):
        entry = [*self.key, 15]
        for rows in [[entry, entry], [[*self.key, 14]], [[*self.key, True]], [[*self.key, 15.5]],
                     [["../View.kt", *entry[1:]]], [["*.kt", *entry[1:]]], [["View.kt", "render", "", 15]],
                     [["View.kt", "render", "invalid", 15]], [entry[:-1]], ["unexpected"]]:
            with self.subTest(rows=rows), self.assertRaises(ValueError):
                self.reference(rows)
        for data in ["[]", "{", '{"version":2,"threshold":15,"ceilings":[]}',
                     '{"version":1,"threshold":14,"ceilings":[]}']:
            self.file.write_text(data, encoding="utf-8")
            with self.assertRaises(ValueError):
                complexity.reference(self.file)

    def run_command(self, analyzer):
        (self.root / "reference.json").write_text("[]", encoding="utf-8")

        def stage(directory):
            (directory / self.path).write_text(self.source, encoding="utf-8")
            return {self.path: 1}

        def gradle(*args, **kwargs):
            (self.root / "lint.xml").write_text("<issues/>", encoding="utf-8")

        output = StringIO()
        with patch.multiple(checks, ROOT=self.root, CONFIG=self.root, OUTPUT=self.root,
                            stage=stage, analyze=analyzer), patch.object(checks.subprocess, "run", gradle), \
                patch.object(sys, "argv", ["check_maintenance.py"]), redirect_stdout(output), redirect_stderr(output):
            status = checks.main()
        return status, output.getvalue()

    def analyzer(self, score, probe=15):
        def analyze(directory, expected):
            self.assertEqual(expected, 2)
            detekt, ktlint = ET.Element("checkstyle"), ET.Element("checkstyle")
            sample = "MaintenanceProbe.kt"
            imports = ET.SubElement(ktlint, "file", name=sample)
            for line in (2, 3, 4):
                ET.SubElement(imports, "error", line=str(line), source="standard:no-unused-imports", message="unused")
            smoke = ET.SubElement(detekt, "file", name=sample)
            for rule, lines in [("UnusedPrivateProperty", [7]), ("UnusedPrivateMember", [8, 9, 10, 11]),
                                ("UnusedParameter", [9, 10, 11])]:
                for line in lines:
                    source = (directory / sample).read_text(encoding="utf-8").splitlines()[line - 1]
                    column = source.index("(") + 2 if rule == "UnusedParameter" else 1
                    ET.SubElement(smoke, "error", line=str(line), column=str(column),
                                  source=f"detekt.{rule}", message="unused")
            if probe is not None:
                ET.SubElement(smoke, "error", line="12", column="5", source="detekt.CyclomaticComplexMethod",
                              message=diagnostic("complexityProbe", probe))
            if score is not None:
                file = ET.SubElement(detekt, "file", name=self.path)
                ET.SubElement(file, "error", line="1", column=str(self.source.index("render") + 1),
                              source="detekt.CyclomaticComplexMethod", message=diagnostic(score=score))
            return [("detekt", detekt), ("ktlint", ktlint)]
        return analyze

    def test_command_exit_status_reports_and_probe(self):
        self.reference([[*self.key, 16]])
        original = self.file.read_bytes()
        report = self.root / "report.json"
        for score, expected in [(None, 0), (15, 0), (16, 0), (17, 1)]:
            status, log = self.run_command(self.analyzer(score))
            self.assertEqual(status, expected, log)
            data = json.loads(report.read_bytes())
            self.assertEqual(data["summary"]["new"], expected)
            self.assertEqual(data["summary"]["staleComplexity"], int(score is None or score < 16))
            if score is not None:
                row = data["findings"][0]
                self.assertEqual([row[k] for k in ("path", "line", "method", "score", "previousCeiling")],
                                 [self.path, 1, "render", score, 16])
            if expected:
                self.assertIn("View.kt:1 CyclomaticComplexMethod render scores 17 (previous ceiling 16)", log)
        for score, probe in [(16, None), (16, 16), ("invalid", 15), (14, 15)]:
            status, log = self.run_command(self.analyzer(score, probe))
            self.assertEqual(status, 2, log)
            self.assertIn("Maintenance checks incomplete", log)
            self.assertFalse(report.exists())
        self.assertEqual(self.file.read_bytes(), original)
        self.file.unlink()
        self.assertEqual(self.run_command(self.analyzer(15))[0], 2)
