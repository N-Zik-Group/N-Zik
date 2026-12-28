"""Regression coverage for the read-only Mobile checks."""

from collections import Counter
from functools import partial
import importlib.util
import json
import os
from pathlib import Path
import subprocess
import tempfile
import unittest
from unittest.mock import patch
import xml.etree.ElementTree as ET

# Windows drops empty GIT_CONFIG_VALUE_* entries when earlier tests restore
# os.environ. Pass the original environment explicitly to fixture subprocesses.
GIT_ENV = os.environ.copy()
SCRIPT = Path(__file__).resolve().parents[2] / "scripts" / "maintenance" / "check_maintenance.py"
SPEC = importlib.util.spec_from_file_location("check_maintenance", SCRIPT)
checks = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(checks)


class MaintenanceTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()

    def test_physical_lines_and_generated_outputs(self):
        (self.root / "build").mkdir()
        (self.root / "build/Fake.kt").write_text("generated")
        for newline in (b"\r\n", b"\n"):
            for end in (b"", newline):
                for size in (500, 501):
                    (self.root / f"{size}.kt").write_bytes(newline.join([b"x"] * size) + end)
                with patch.object(checks, "ROOT", self.root), patch.object(
                    checks, "git", side_effect=["H 500.kt\x00H 501.kt\0? build/Fake.kt\0", ""]
                ):
                    stage = self.root / "stage"
                    stage.mkdir(exist_ok=True)
                    counts = checks.stage(stage)
                self.assertEqual(counts, {"500.kt": 500, "501.kt": 501})
                self.assertEqual(checks.long_files(stage, counts), [
                    ("PhysicalLines", "501.kt", "Over 500 lines excluding imports", 501)
                ])

    def test_only_import_directives_are_discounted_and_locations_stay_physical(self):
        imports = ["import a.A; import b.B", "import a.b", "  import c.d as Alias // name", "import e.*;",
                   "import f.`when` /* trailing */", "import a /* part */ . b"]
        body = ["package sample", "", "// import fake.A", "/* outer /* nested */",
                "import fake.B", "*/", 'val example = """', "import fake.C", '"""',
                "val important = 1", "val importCount = 0", "import a.b; val x = 1"]
        lines = [body[0], *imports, *body[1:]] + ["// comment"] * (500 - len(body))
        for newline in ("\n", "\r\n"):
            for extra in ([], ["val last = 1"]):
                source = self.root / "Example.kt"
                source.write_bytes(newline.join(lines + extra).encode("utf-8-sig"))
                counts = {source.name: len(source.read_bytes().splitlines())}
                expected = [("PhysicalLines", source.name, "Over 500 lines excluding imports",
                             501 + len(imports))] if extra else []
                self.assertEqual(checks.long_files(self.root, counts), expected)

    def test_interpolated_comment_marker_after_imports_is_code(self):
        source = self.root / "Example.kt"
        lines = ["import a.b", 'val s = "${"/*"}"'] + ["// comment"] * 500
        source.write_text("\n".join(lines), encoding="utf-8")
        self.assertEqual(checks.long_files(self.root, {source.name: len(lines)}), [
            ("PhysicalLines", source.name, "Over 500 lines excluding imports", 502)
        ])

    def test_moved_lines_and_nearby_new_issues(self):
        key = ("UnusedParameter", "Example.kt", "Unused parameter a")
        file = self.root / "reference.json"
        file.write_text(json.dumps([[*key, "Public contract"]]))
        findings = [(*key, 22), (*key, 44), (*key[:2], "Unused parameter b", 23)]
        for _ in range(2):
            rows = list(checks.compare(findings, checks.reference(file)))
            self.assertEqual([row["line"] for row in rows if row["new"]], [44, 23])

    def test_invalid_exceptions(self):
        file = self.root / "reference.json"
        for row in (["UnusedImport", "*.kt", "import a", "too broad"],
                    ["UnusedImport", "Example.kt", "import a", ""],
                    ["typo", "Example.kt", "import a", "reason"], []):
            file.write_text(json.dumps([row]))
            with self.assertRaises(ValueError):
                checks.reference(file)

    def test_incomplete_inputs(self):
        with patch.object(checks, "git", side_effect=["", "160000 abc 0\tmodules/example\0"]):
            with self.assertRaisesRegex(ValueError, "Initialize submodule"):
                list(checks.sources(self.root))
        with patch.object(checks, "OUTPUT", self.root):
            with self.assertRaises(ValueError):
                list(checks.analyze(self.root, 1))
        with self.assertRaises(FileNotFoundError):
            list(checks.lint_findings(self.root / "lint.xml"))
        file = self.root / "fake.xml"
        file.write_text("<issues><issue id='LintError'/></issues>")
        with self.assertRaisesRegex(ValueError, "LintError"):
            list(checks.lint_findings(file))

    def test_unused_import_in_comment(self):
        file = self.root / "Player.kt"
        file.write_text("import androidx.compose.runtime.State\n// State\n")
        xml = ET.fromstring("""<checkstyle><file name="Player.kt">
            <error line="1" source="standard:no-unused-imports" message="Unused import"/>
            </file></checkstyle>""")
        findings = list(checks.kotlin_findings(self.root, {"Player.kt": 2}, "ktlint", xml))
        self.assertEqual(findings, [("UnusedImport", "Player.kt", "import androidx.compose.runtime.State", 1)])
        self.assertTrue(next(checks.compare(findings, Counter()))["new"])

    def test_replacing_an_overload_or_class_does_not_inherit_the_exception(self):
        def finding(owner, kind, prefix=""):
            text = prefix + f"class {owner} {{ fun render(item: {kind}, size: Int) = item }}"
            line = text.count("\n") + 1
            column = text.splitlines()[-1].index("size") + 1
            key = checks.parameter_owner(text, line, column)
            return "UnusedParameter", "View.kt", f"{key}: size", line

        old = finding("View", "Song")
        accepted = Counter([old[:3]])
        for owner, kind, expected in (("View", "Song", False), ("View", "Album", True),
                                      ("Card", "Song", True)):
            current = finding(owner, kind, "// unrelated edit\n\n")
            result = next(checks.compare([current], accepted.copy()))
            self.assertEqual(result["new"], expected)

    def test_incomplete_analyzer_configuration_is_fatal(self):
        with patch.object(checks, "OUTPUT", self.root), patch.object(checks, "analyze", return_value=[]):
            with self.assertRaisesRegex(ValueError, "smoke check mismatch"):
                list(checks.scan(self.root, {}))

    def test_six_regressions_remain_visible(self):
        app = "ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/"
        discord = "modules/discordrpc/src/main/kotlin/app/n_zik/android/discordrpc/"
        imports = [
            (app + "feature/player/screen/scene/Player.kt", "androidx.compose.runtime.State"),
            (app + "feature/player/screen/artwork/PlayerArtworkLayers.kt", "androidx.compose.foundation.background"),
            (discord + "gateway/GatewayWebSocket.kt", "kotlin.time.Duration.Companion.seconds"),
        ]
        parameters = [
            ("feature/rewind/screen/data/RewindDataFetcher.kt", "RewindDataFetcher",
             "monthGrid(year: Int, rows: List<RewindYearMonthStat>)", "year"),
            ("integration/discord/presence/DiscordPresenceManager.kt", "DiscordPresenceManager",
             "sendPausedPresence(duration: Long, now: Long, pausedPosition: Long)", "duration"),
            ("updater/ui/UpdateScreen.kt", "",
             "UpdateScreenContent(navController: NavController, settingsTarget: String)", "navController"),
        ]
        findings = [("UnusedImport", path, f"import {symbol}", 1) for path, symbol in imports]
        for path, owner, signature, param in parameters:
            source = self.root / (app + path)
            source.parent.mkdir(parents=True, exist_ok=True)
            text = f"private fun {signature} {{}}"
            if owner:
                text = f"class {owner} {{ {text} }}"
            source.write_text(text)
            column = text.index(param + ":") + 1
            xml = ET.fromstring(f"""<checkstyle><file name="{app + path}">
                <error line="1" column="{column}" source="detekt.UnusedParameter"
                    message="Function parameter `{param}` is unused."/>
                </file></checkstyle>""")
            findings.extend(checks.kotlin_findings(self.root, {app + path: 1}, "detekt", xml))
        accepted = checks.reference(checks.CONFIG / "reference.json")
        self.assertEqual(sum(r["new"] for r in checks.compare(findings, accepted)), 6)

    def test_real_git_submodule_and_handwritten_packages(self):
        def git(repo, *args):
            result = subprocess.run(["git", *args], cwd=repo, capture_output=True, env=GIT_ENV)
            self.assertEqual(result.returncode, 0, result.stderr)

        module = self.root / "modules/discordrpc"
        module.mkdir(parents=True)
        for repo in [self.root, module]:
            git(repo, "init", "-q")
        child = "modules/discordrpc/src/main/kotlin/example/GatewayWebSocket.kt"
        paths = [child, "src/main/kotlin/example/build/Foo.kt", "src/main/kotlin/generated/Foo.kt"]
        for path in paths:
            file = self.root / path
            file.parent.mkdir(parents=True)
            file.write_bytes(b"package example\n")
        git(module, "add", "src")
        git(module, "-c", "user.name=Test", "-c", "user.email=test@example.invalid",
            "-c", "commit.gpgSign=false", "commit", "-qm", "Fixture")
        git(self.root, "add", "src", "modules/discordrpc")
        stage = self.root / "stage"
        stage.mkdir()
        with patch.object(checks, "ROOT", self.root), patch.object(
            subprocess, "check_output", wraps=partial(subprocess.check_output, env=GIT_ENV)
        ):
            self.assertEqual(checks.stage(stage), dict.fromkeys(paths, 1))
        self.assertEqual((stage / child).read_bytes(), b"package example\n")

    def test_missing_sparse_source_is_fatal(self):
        with patch.object(checks, "git", return_value="S src/Foo.kt\0"):
            with self.assertRaisesRegex(ValueError, "Missing sparse"):
                list(checks.sources(self.root))

    def test_escape_only_real_helper_calls(self):
        data = (b'private fun context() = Unit\r\nval example = """\n  context()\n"""\n'
                b'/*\n  context()\n*/\n  context()\r\n')
        self.assertEqual(checks.analyzer_copy("Other.kt", data), data)
        root = "ComposeN-Zik/src/test/kotlin/app/n_zik/android/playback/services/automotive/"
        self.assertEqual(checks.CONTEXT_HELPERS, {
            root + "artwork/ArtworkBoundedPipelineTest.kt",
            root + "mapping/SessionMediaItemMapperLoadArtworkOffMainTest.kt",
        })
        for path in checks.CONTEXT_HELPERS:
            self.assertEqual(checks.analyzer_copy(path, data),
                             data.replace(b"  context()\r", b"  `context`()\r"))

    def test_scanner_counts_and_empty_xml(self):
        log = self.root / "tool.log"
        for tool, message in [("detekt", "2 kotlin files were analyzed.\n"),
                              ("ktlint", "CodeFormatter -- Finished with processing file 'x'\n" * 2)]:
            log.write_text(message)
            checks.check_coverage(tool, log, 2)
            with self.assertRaisesRegex(ValueError, "Incomplete"):
                checks.check_coverage(tool, log, 3)
        with patch.object(checks, "analyze", return_value=[("detekt", ET.fromstring("<checkstyle/>"))]):
            with self.assertRaisesRegex(ValueError, "smoke check"):
                list(checks.scan(self.root, {}))

    def test_nested_function_owners(self):
        text = "fun outer(callback: () -> Unit = fun() {}, unused: Int) {}"
        self.assertTrue(checks.parameter_owner(text, 1, text.index("unused") + 1).startswith("outer#"))
        for parameter in (True, False):
            owners = set()
            for parent in ("first", "second"):
                member = "fun render(unused: Int) {}" if parameter else "val unused = 1"
                source = f"class Test {{ fun {parent}() {{ {member} }} }}"
                owners.add(checks.declaration_owner(source, 1, source.index("unused") + 1, parameter))
            self.assertEqual(len(owners), 2)

    def test_companion_and_class_literal_preserve_declaration_scope(self):
        source = ("class Owner { companion object {\n"
                  "    fun bind(type: Any = String::class, unused: String = \")\") { val local = 1 }\n"
                  "    val next = 2\n}}")
        signature = source.splitlines()[1]
        owner = checks.parameter_owner(source, 2, signature.index("unused") + 1)
        self.assertRegex(owner, r"^Owner\.Companion\.bind#[0-9a-f]{16}$")
        self.assertEqual(checks.declaration_owner(source, 2, signature.index("local") + 1, False), owner)
        self.assertEqual(checks.declaration_owner(source, 3, 9, False), "Owner.Companion")

    def test_private_diagnostics_are_scoped(self):
        file = self.root / "View.kt"
        for rule in ("UnusedPrivateMember", "UnusedPrivateProperty"):
            xml = ET.fromstring(f"""<checkstyle><file name="View.kt">
                <error line="1" column="19" source="detekt.{rule}" message="unused"/>
                </file></checkstyle>""")
            def key(owner):
                file.write_text(f"class {owner} {{ private val unused = 1 }}")
                return next(checks.kotlin_findings(self.root, {"View.kt": 1}, "detekt", xml))[:3]
            self.assertNotEqual(key("A"), key("B"))

    def test_only_reviewed_mobile_resources_are_reported_separately(self):
        self.command_setup()
        (self.root / "reference.json").write_text("[]")
        issues = ET.Element("issues")

        def issue(path, resource):
            message = f"The resource `R.{resource}` appears to be unused"
            node = ET.SubElement(issues, "issue", id="UnusedResources", message=message)
            ET.SubElement(node, "location", file=path)

        base = "ComposeN-Zik/src/main/res/"
        for density in ("mdpi", "xxxhdpi", "anydpi-v26"):
            issue(base + f"mipmap-{density}/ic_launcher_round.xml", "mipmap.ic_launcher_round")
        issue("ComposeN-Zik/src/androidMain/res/values/colors.xml", "color.ic_launcher_background")
        issue(base + "drawable/ic_launcher_background.xml", "drawable.ic_launcher_background")
        issue(base + "mipmap-mdpi/ic_channel_new.png", "mipmap.ic_channel_new")
        issue(base + "mipmap-mdpi/ic_channel.png", "drawable.ic_channel")
        issue("modules/other/src/main/res/drawable/query_stats.xml", "drawable.query_stats")
        issue(base + "values/colors.xml", "color.ic_banner_background_dark")
        with patch.object(checks, "scan", return_value=[]), patch.object(
            checks.subprocess, "run", side_effect=lambda *a, **k: ET.ElementTree(issues).write(self.lint)
        ):
            self.assertEqual(checks.run(), 1)
        report = json.loads(self.report.read_bytes())
        self.assertEqual(report["summary"]["new"], 5)
        self.assertEqual(report["summary"]["reviewedResources"], 4)
        self.assertEqual(len(report["reviewedResources"]), 4)
        self.assertEqual(len(checks.REVIEWED_RESOURCES), 10)

    def test_command_reports_and_status(self):
        self.command_setup()
        config = self.root / "reference.json"
        key = ("UnusedImport", "Main.kt", "import a")
        config.write_text(json.dumps([[*key, "Known"]]))
        original = config.read_bytes()
        rows = [(*key, 1)]
        with patch.object(checks, "scan", return_value=rows), patch.object(
            checks.subprocess, "run", side_effect=lambda *a, **k: self.lint.write_text("<issues/>")
        ):
            self.assertEqual(checks.run(), 0)
            first = self.report.read_bytes()
            self.assertEqual(checks.run(), 0)
            self.assertEqual(self.report.read_bytes(), first)
            rows.append(("UnusedImport", "Main.kt", "import b", 2))
            self.assertEqual(checks.run(), 1)
            report = json.loads(self.report.read_bytes())
            self.assertEqual(report["findings"][1], dict(rule="UnusedImport", path="Main.kt",
                                                         message="import b", line=2, new=True))
            rows.clear()
            self.assertEqual(checks.run(), 0)
            report = json.loads(self.report.read_bytes())
            self.assertEqual(report["summary"]["stale"], 1)
            self.assertEqual(report["stale"][0]["message"], "import a")
            self.assertEqual(config.read_bytes(), original)

    def command_setup(self):
        self.lint = self.root / "lint.xml"
        self.report = self.root / "report.json"
        for name in ("ROOT", "CONFIG", "OUTPUT"):
            self.enter_patch(patch.object(checks, name, self.root))
        self.enter_patch(patch.object(checks, "stage", return_value={"Main.kt": 2}))

    def enter_patch(self, mock):
        mock.start()
        self.addCleanup(mock.stop)

    def test_old_lint_result_cannot_replace_missing_output(self):
        self.command_setup()
        self.lint.write_text("<issues/>")
        self.report.write_text("{}")
        with patch.object(checks.subprocess, "run"), patch.object(checks, "scan", return_value=[]):
            with self.assertRaises(FileNotFoundError):
                checks.run()
        self.assertFalse(self.report.exists())
        self.assertFalse(self.lint.exists())
