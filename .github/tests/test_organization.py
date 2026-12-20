"""Exercise the advisory Kotlin inventory against isolated Git working trees."""

from functools import partial
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch

GIT_ENV = os.environ.copy()
with patch.object(sys, "path", [str(Path(__file__).resolve().parents[1] / "scripts"), *sys.path]):
    import check_maintenance as maintenance
    import check_organization as org

MAIN = "ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/"
TEST = "ComposeN-Zik/src/test/kotlin/"


class OrganizationTest(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name).resolve()
        self.git("init", "-q")
        self.config = self.write(".github/maintenance/organization.json", "[]")
        self.write(".gitignore", "ignored/\n/build/\n")
        for directory, (_, namespaces) in org.MODULES.items():
            package = namespaces[0]
            self.write(f"{directory}/src/main/kotlin/{package.replace('.', '/')}/Base.kt",
                       f"package {package}")
            if directory.startswith("modules/"):
                self.git("-C", directory, "init", "-q")
                self.git("-C", directory, "add", ".")
                self.git("-C", directory, "-c", "user.name=Fixture", "-c", "user.email=fixture@example.invalid",
                         "-c", "commit.gpgSign=false", "commit", "-qm", "Fixture")
        self.git("-c", "advice.addEmbeddedRepo=false", "add", ".")

    def write(self, name, content):
        file = self.root / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(content, encoding="utf-8")
        return file

    def git(self, *args):
        subprocess.run(["git", *args], cwd=self.root, env=GIT_ENV, check=True)

    def scan(self):
        with patch.object(subprocess, "check_output", wraps=partial(subprocess.check_output, env=GIT_ENV)):
            return org.inventory(self.root)

    def test_inventory(self):
        self.write("ignored/Test.kt", "")
        self.write("generated/Test.kt", "")
        self.write(MAIN + "build/F.kt", "package app.n_zik.android.`build`")
        self.write(TEST + "app/n_zik/android/build/Test.kt", "package app.n_zik.android.build")
        self.write("other/F.kt", "package other")
        self.write(MAIN + "Wrong.kt", "package app.n_zik.androidx")
        self.write(MAIN + "Missing.kt", '/*\npackage fake\n*/\nval text = """\npackage fake\n"""')
        before = {p: p.read_bytes() for p in self.root.rglob("*.kt")}
        result = self.scan()
        self.assertEqual(result["summary"]["files"], 14)
        self.assertEqual(result["summary"]["modules"][":oldtube"], {"main": 1})
        self.assertEqual(result["excluded"], ["generated/Test.kt"])
        self.assertEqual([r["rule"] for r in result["discrepancies"]],
                         ["MissingPackage", "PackagePathMismatch"])
        self.assertEqual(result["summary"]["review"]["UnknownSourceRoot"], 1)
        self.assertEqual(result["summary"]["review"]["NoProductionPackage"], 0)
        with patch.object(subprocess, "check_output", wraps=partial(subprocess.check_output, env=GIT_ENV)):
            org.run_inventory(self.root)
            report = self.root / "build/maintenance/organization.json"
            first = report.read_bytes()
            org.run_inventory(self.root)
            self.assertEqual(first, report.read_bytes())
        self.assertEqual(before, {p: p.read_bytes() for p in self.root.rglob("*.kt")})

    def test_precision_and_stale(self):
        path = TEST + "utils/OldTest.kt"
        old = self.write(path, "package utils")
        self.write(TEST + "utils/NewOldTest.kt", "package utils")
        self.config.write_text(json.dumps([["test", path, "historical"]]))
        result = self.scan()
        self.assertEqual(result["summary"]["exceptions"], {"test": 1})
        self.assertEqual(result["summary"]["review"]["NoProductionPackage"], 1)
        old.write_text("package wrong")
        self.assertIn(path, self.scan()["stale"])
        old.unlink()
        self.assertIn(path, self.scan()["stale"])
        entry = ["test", path, "reason"]
        for invalid in ([entry, entry], [["test", TEST + "utils/*.kt", "reason"]],
                        [["ui", path, "reason"]], [["test", path, " "]], {}):
            self.config.write_text(json.dumps(invalid))
            with self.assertRaises(ValueError):
                org.exceptions(self.config)

    def test_review(self):
        for folder, name in (("components/ui/screens/a", "AScreen"), ("ui/screens/artist", "BScreen"),
                             ("ui/screens/new", "CScreen"), ("ui/screens/player", "AViewModel")):
            self.write(MAIN + folder + "/" + name + ".kt", "package app.n_zik.android." + folder.replace("/", "."))
        self.write("extensions/kugou/src/main/kotlin/app/n_zik/kugou/F.kt",
                   "package app.n_zik.kugou\nimport app.n_zik.android.Base as App\n"
                   "import app.n_zik.android.musicbrainz.Text\n// import app.n_zik.android.Other")
        self.write(MAIN + "Copy.kt", "package app.n_zik.android")
        review = self.scan()["summary"]["review"]
        for rule in ("AppImport", "IdenticalBytes", "SharedFilename", "CheckUiLocation", "ViewModelApartFromScreen"):
            self.assertEqual(review[rule], 1, rule)

    def test_case_and_dotted_paths(self):
        upper = self.write(MAIN + "a.b/File.kt", "package app.n_zik.android.a.b")
        lower = self.write(MAIN + "a.b/file.kt", "package app.n_zik.android.a.b")
        with patch.object(org, "sources", return_value=[*self.root.rglob("*.kt"), upper, lower, upper]):
            result = self.scan()
        self.assertEqual(result["summary"]["files"], 11)
        self.assertEqual([r["dottedDirectories"] for r in result["discrepancies"]], [["a.b"], ["a.b"]])

    def test_imported_extension_evidence(self):
        package = "app.n_zik.android.ui.screens.playlist"
        folder = MAIN + "ui/screens/playlist/"
        projection = folder + "PlaylistTrackProjection.kt"
        self.write(projection, f"package {package}\ninternal fun List<Item>?.applyFilter() = this")
        self.write(folder + "OnlinePlaylist.kt", f"package {package}\n// fun applyFilter()")
        self.write(TEST + "app/n_zik/android/components/playlist/PlaylistFilterTest.kt",
                   f"package app.n_zik.android.components.playlist\nimport {package}.applyFilter as filter")
        finding = next(item for item in self.scan()["review"] if item["rule"] == "NoProductionPackage")
        self.assertEqual(finding["related"], [projection])
        self.assertEqual(finding["imports"], [dict(imported=package + ".applyFilter", line=2, paths=[projection])])

    def test_only_app_production_screens_match(self):
        self.write(MAIN + "ui/screens/artist/AViewModel.kt", "package app.n_zik.android.ui.screens.artist")
        self.write(TEST + "app/n_zik/android/AScreen.kt", "package app.n_zik.android")
        self.write("extensions/kugou/src/main/kotlin/app/n_zik/kugou/AScreen.kt", "package app.n_zik.kugou")
        self.assertEqual(self.scan()["summary"]["review"]["ViewModelApartFromScreen"], 0)

    def test_failed_inventory_invalidates_maintenance_report(self):
        report = self.write("build/maintenance/report.json", "{}")
        with patch.object(maintenance, "OUTPUT", report.parent), patch.object(
            org, "run_inventory", side_effect=ValueError("incomplete")
        ), self.assertRaisesRegex(ValueError, "incomplete"):
            maintenance.run(organization=True)
        self.assertFalse(report.exists())

    def test_nested_comments_do_not_invent_imports(self):
        path = MAIN + "Source.kt"
        source = b'package app.n_zik.android\n/* /* nested */\nimport fake.Name\n*/\nimport real.Name\nval s = "/*"'
        row, imports, _ = org.read_source(path, source)
        self.assertEqual(row["package"], "app.n_zik.android")
        self.assertEqual(imports, [("real.Name", 5)])
        with self.assertRaisesRegex(ValueError, "Source.kt"):
            org.read_source(path, b"/* unclosed")

    def test_unknown_options_fail_before_running_checks(self):
        for script in (maintenance, org):
            result = subprocess.run([sys.executable, "-B", script.__file__, "--organizatoin"],
                                    capture_output=True, cwd=self.root, timeout=10)
            self.assertEqual(result.returncode, 2)
            self.assertIn(b"--organizatoin", result.stderr)

    def test_redirected_output_is_rejected_before_removing_report(self):
        report = self.write("build/maintenance/report.json", "{}")
        with patch.object(maintenance, "OUTPUT", report.parent), patch.object(
            Path, "resolve", return_value=self.root / "different"
        ), self.assertRaisesRegex(ValueError, "Unsafe maintenance"):
            maintenance.run(organization=True)
        self.assertEqual(report.read_text(), "{}")

    def test_missing_input(self):
        source = self.root / "modules/nextvisualizer/src/main/kotlin/painters/Base.kt"
        source.unlink()
        with self.assertRaisesRegex(ValueError, "Missing Kotlin"):
            self.scan()
        self.git("-C", "modules/nextvisualizer", "rm", "--cached", "-q", "src/main/kotlin/painters/Base.kt")
        with self.assertRaisesRegex(ValueError, "nextvisualizer"):
            self.scan()
        self.git("update-index", "--add", "--cacheinfo", "160000", "1" * 40, "modules/missing")
        with self.assertRaisesRegex(ValueError, "Initialize submodule"):
            self.scan()
