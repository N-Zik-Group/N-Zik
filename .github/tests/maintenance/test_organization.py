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
with patch.object(sys, "path", [str(Path(__file__).resolve().parents[2] / "scripts" / "maintenance"), *sys.path]):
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
        self.write("settings.gradle.kts", "".join(
            f'include("{module}")\nproject("{module}").projectDir = file("{directory}")\n'
            for directory, (module, _) in org.MODULES.items()))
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
        for folder, name in (("feature/search/screen", "AScreen"), ("feature/library/artists/screen", "BScreen"),
                             ("feature/new", "CScreen"), ("feature/player/screen/queue", "AViewModel")):
            self.write(MAIN + folder + "/" + name + ".kt", "package app.n_zik.android." + folder.replace("/", "."))
        self.write("extensions/kugou/src/main/kotlin/app/n_zik/kugou/F.kt",
                   "package app.n_zik.kugou\nimport app.n_zik.android.Base as App\n"
                   "import app.n_zik.android.musicbrainz.Text\n// import app.n_zik.android.Other")
        self.write(MAIN + "Copy.kt", "package app.n_zik.android")
        summary = self.scan()["summary"]
        self.assertEqual(summary["uiRoots"], {"feature/search": 1, "feature/library": 1, "feature/player": 1})
        review = summary["review"]
        for rule in ("AppImport", "IdenticalBytes", "SharedFilename", "CheckUiLocation", "ViewModelApartFromScreen"):
            self.assertEqual(review[rule], 1, rule)

    def test_extension_evidence_keeps_package_import_and_namespace_order(self):
        path = "extensions/kugou/src/main/kotlin/misplaced/Other.kt"
        self.write(path, "package outside\nimport app.n_zik.android.Base\n")
        report = self.scan()
        architecture = report["architecture"]
        node = architecture["nodes"][path]
        evidence = [architecture["findings"][number] for number in node["evidence"]]
        self.assertEqual([item["rule"] for item in evidence],
                         ["PackagePathMismatch", "AppImport", "UnexpectedNamespace"])
        self.assertEqual(evidence[1]["line"], 2)
        self.assertEqual(node["actions"], ["move", "inspect"])
        self.assertEqual(node["decision"], "review")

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
        source = self.root / "modules/nextvisualizer/src/main/kotlin/app/n_zik/android/nextvisualizer/Base.kt"
        source.unlink()
        with self.assertRaisesRegex(ValueError, "Missing Kotlin"):
            self.scan()
        self.git("-C", "modules/nextvisualizer", "rm", "--cached", "-q", "src/main/kotlin/app/n_zik/android/nextvisualizer/Base.kt")
        with self.assertRaisesRegex(ValueError, "nextvisualizer"):
            self.scan()
        self.git("update-index", "--add", "--cacheinfo", "160000", "1" * 40, "modules/missing")
        with self.assertRaisesRegex(ValueError, "Initialize submodule"):
            self.scan()

    def test_layout_coverage(self):
        (self.root / "empty/leaf").mkdir(parents=True)
        (self.root / "ignored/hidden").mkdir(parents=True)
        self.write("generated/drop.bin", "")
        self.write("notes.txt", "")
        self.write("ComposeN-Zik/proguard-rules.pro", "")
        self.write("ComposeN-Zik/packaging.gradle", "")
        self.write(".github/workflows/test.yml", "")
        self.write("modules/discordrpc/assets/new.txt", "")
        self.write("ComposeN-Zik/src/androidMain/res/values-fr/X.xml", "")
        self.write(MAIN + "utils/debug/One.kt", "package app.n_zik.android.utils.debug")
        for i in range(30):
            self.write(f"bulk/leaf/{i}.bin", "")
        layout = self.scan()["layout"]
        dirs = layout["directories"]
        paths = {f["path"] for f in layout["files"]}
        self.assertEqual(len(paths), len(layout["files"]))
        self.assertEqual(dirs["."]["totalFiles"], len(paths))
        self.assertEqual(dirs["bulk"]["directFiles"], 0)
        self.assertEqual(dirs["bulk"]["totalFiles"], 30)
        self.assertTrue(dirs["empty/leaf"]["empty"])
        self.assertNotIn("ignored", dirs)
        self.assertNotIn("generated/drop.bin", paths)
        self.assertIn(".github/workflows/test.yml", paths)
        self.assertIn("modules/discordrpc/assets/new.txt", paths)
        self.assertIn(MAIN + "utils/debug/One.kt", paths)
        counts = layout["summary"]["review"]
        for rule in ("DenseDirectory", "Singleton", "LooseFile", "EmptyDirectory"):
            self.assertEqual(counts[rule], 1, rule)
        for rule in ("PackageCase", "ModuleMapping", "ParallelTrees"):
            self.assertEqual(counts[rule], 0, rule)

    def write_tree(self, base, *paths):
        for path in paths:
            package = path.rsplit("/", 1)[0].replace("/", ".")
            self.write(base + path, "package app.n_zik.android." + package)

    def test_known_parallel_trees(self):
        self.write_tree(MAIN, "components/ui/screens/home/Home.kt", "ui/screens/player/Player.kt",
                        "ui/screens/new/New.kt", "left/foo/bar/A.kt", "right/foo/bar/B.kt")
        base = TEST + "app/n_zik/android/"
        self.write_tree(
            base, "components/navigation/nav/NavTest.kt", "components/navigation/header/HeaderTest.kt",
            "components/ui/screens/settings/SettingsTest.kt", "ui/screens/player/PlayerTest.kt",
            "ui/components/IconTest.kt",
            "legacyoffmain/components/navigation/nav/HorizontalNavigationBarReactivityTest.kt",
            "legacyoffmain/components/navigation/nav/HorizontalNavigationBarSurfaceRenderingTest.kt",
            "legacyoffmain/ui/components/navigation/header/BurgerMenuAssemblyTest.kt",
            "legacyoffmain/ui/screens/settings/AboutCleanWiringTest.kt",
            "legacyoffmain/ui/screens/settings/BurgerMenuDeepLinkMappingTest.kt",
            "legacyoffmain/ui/screens/settings/BurgerMenuFocusScrollTest.kt",
            "legacyoffmain/ui/screens/settings/RewindMasterToggleSettingsTest.kt",
        )
        result = self.scan()
        self.assertEqual(json.dumps(result, sort_keys=True), json.dumps(self.scan(), sort_keys=True))
        layout = result["layout"]
        self.assertEqual(result["summary"]["layout"]["known"], {"ParallelTrees": 7})
        self.assertEqual(len({tuple(i["paths"]) for i in layout["known"]}), 7)
        for item in layout["known"]:
            self.assertEqual(item["module"], ":ComposeN-Zik")
            self.assertTrue(item["knownReason"])
            self.assertTrue(item["reason"].startswith("Shared two-segment suffix "))
        self.assertEqual([i["paths"] for i in layout["review"] if i["rule"] == "ParallelTrees"],
                         [[MAIN + "left/foo/bar", MAIN + "right/foo/bar"]])
        self.assertTrue(any(i["rule"] == "NoProductionPackage" and "legacyoffmain" in i["path"]
                            for i in result["review"]))

        self.write_tree(base, "legacyoffmain/components/navigation/nav/ExtraTest.kt")
        changed = self.scan()["layout"]
        self.assertEqual(changed["summary"]["known"], {"ParallelTrees": 5})
        self.assertEqual({i["reason"].split()[-1] for i in changed["review"] if i["rule"] == "ParallelTrees"},
                         {"foo/bar", "components/navigation", "navigation/nav"})

        self.write_tree(base, "components/ui/screens/shared/FirstTest.kt", "ui/screens/shared/SecondTest.kt")
        parent = [base + root for root in ("components/ui/screens", "legacyoffmain/ui/screens", "ui/screens")]
        overlap = self.scan()["layout"]
        self.assertIn(parent, [i["paths"] for i in overlap["review"] if i["rule"] == "ParallelTrees"])
        self.assertNotIn(parent, [i["paths"] for i in overlap["known"]])

    def test_parallel_tree_variants_in_one_root(self):
        self.write_tree(MAIN, "components/ui/screens/ondevice/A.kt", "components/ui/screens/on_device/B.kt",
                        "ui/screens/player/C.kt")
        layout = self.scan()["layout"]
        self.assertEqual(layout["summary"]["review"]["NameVariant"], 1)
        self.assertEqual(layout["summary"]["known"], {"ParallelTrees": 1})

    def test_parallel_tree_changes(self):
        left, right = "components/ui/screens/home/A.kt", "ui/screens/player/B.kt"
        self.write_tree(MAIN, left)
        self.assertEqual(self.scan()["layout"]["known"], [])
        self.write_tree(MAIN, right, "other/ui/screens/new/C.kt")
        layout = self.scan()["layout"]
        self.assertEqual(layout["known"], [])
        group, = (i for i in layout["review"] if i["rule"] == "ParallelTrees")
        self.assertEqual(len(group["paths"]), 3)

    def test_parallel_tree_scope_and_overlap(self):
        left, right = "components/ui/screens/home/A.kt", "ui/screens/player/B.kt"
        self.write_tree(MAIN.replace("androidMain", "debug"), left, right)
        self.write_tree(MAIN, left, right, "ui/screens/new/A.kt")
        layout = self.scan()["layout"]
        self.assertEqual(layout["known"], [])
        self.assertEqual({i["scope"] for i in layout["review"] if i["rule"] == "ParallelTrees"},
                         {"src/debug/kotlin", "src/androidMain/kotlin"})
        (self.root / MAIN / "ui/screens/new/A.kt").unlink()
        self.write_tree(MAIN, "ui/screens/home/C.kt")
        layout = self.scan()["layout"]
        self.assertEqual(layout["known"], [])
        self.assertIn([MAIN + "components/ui/screens/home", MAIN + "ui/screens/home"],
                      [i["paths"] for i in layout["review"] if i["rule"] == "ParallelTrees"])

    def test_layout_review(self):
        for folder, name in (("components/navigation/nav", "NavItem"), ("ui/components/navigation/nav", "NavTab"),
                             ("quickpicks", "HomeFeed"), ("onDevice", "DeviceCard"), ("on_device", "Other"),
                             ("misc", "DeviceHelper"), ("device", "DeviceTile")):
            self.write(MAIN + folder + "/" + name + ".kt", "package app.n_zik.android." + folder.replace("/", "."))
        self.write(MAIN + "utils/Mode.kt", "package app.n_zik.android.utils\nenum class Mode { ON }")
        self.write(TEST + "app/n_zik/android/DeviceTileTest.kt", "package app.n_zik.android")
        self.write("build.gradle.kts", 'implementation(project(":innertube"))')
        settings = self.root / "settings.gradle.kts"
        settings.write_text(settings.read_text().replace("extensions/innertube", "extensions/old"))
        counts = self.scan()["layout"]["summary"]["review"]
        for rule in ("ParallelTrees", "PackageCase", "NameVariant", "LegacyHome", "TestCounterpart",
                     "ModuleMapping", "OldProjectPath"):
            self.assertEqual(counts[rule], 1, rule)
        self.assertEqual(counts["SplitFeature"], 2)
        self.assertEqual(counts["GenericRole"], 1)
        self.assertEqual(counts["EnumLocation"], 1)

    def test_layout_output_names_and_grouped_includes(self):
        self.write("tools/build", "")
        self.write("tools/generated", "")
        self.write("tools/cache/generated/skip", "")
        settings = self.root / "settings.gradle.kts"
        settings.write_text(settings.read_text().replace('include(":kugou")', 'include (\n ":kugou",\n ":lrclib",\n)')
                            .replace('include(":lrclib")', ""))
        layout = self.scan()["layout"]
        self.assertEqual({f["path"] for f in layout["files"] if f["path"].startswith("tools/")},
                         {"tools/build", "tools/generated"})
        self.assertEqual(layout["summary"]["review"]["ModuleMapping"], 0)

    def test_layout_gradle_comments_and_spacing(self):
        settings = self.root / "settings.gradle.kts"
        text = settings.read_text().replace('include(":kugou")', 'include(":kugou", // ":gone"\n)')
        text = text.replace('project(":oldtube").projectDir = file("extensions/innertube")',
                            'project ( ":oldtube" ).projectDir = file( "extensions/innertube" )')
        settings.write_text(text + '/*\ninclude(":removed")\nproject(":removed")\n*/\n')
        self.write("build.gradle.kts", 'val url = "https://example.org" // project(":old")\n'
                  'implementation(project ( ":missing" ))')
        leads = self.scan()["layout"]["review"]
        self.assertFalse(any(r["rule"] == "ModuleMapping" for r in leads))
        self.assertEqual([(r["path"], r["line"]) for r in leads if r["rule"] == "OldProjectPath"],
                         [("build.gradle.kts", 2)])

    def test_layout_conventional_and_enum_locations(self):
        for folder in ("enums", "utils", "playback/utils"):
            package = "package app.n_zik.android." + folder.replace("/", ".")
            self.write(MAIN + folder + "/Mode.kt", package + "\n" + (
                "enum class Mode { ON }" if folder == "enums" else "object Mode"))
            self.write(MAIN + folder + "/DeviceHelper.kt", package)
        for i in range(28):
            self.write(MAIN + f"enums/More{i}.kt", "package app.n_zik.android.enums")
        self.write(MAIN + "enums/lyrics/Scope.kt", "package app.n_zik.android.enums.lyrics\nenum class Scope { ALL }")
        self.write(MAIN + "feature/player/options/Control.kt",
                   "package app.n_zik.android.feature.player.options\nenum class Control { ON }")
        for name, code in (("Item", "internal enum class Item(val id: Int) { ON(1) }"),
                           ("Nested", "class Outer {\nenum class Nested { ON }\n}"),
                           ("Mixed", "enum class Mixed { ON }\nclass Other")):
            self.write(MAIN + f"device/{name}.kt", "package app.n_zik.android.device\n" + code)
        layout = self.scan()["layout"]
        for folder in ("utils", "playback/utils"):
            self.assertEqual(layout["directories"][MAIN + folder]["location"], "conventional")
        self.assertEqual(layout["summary"]["review"]["DenseDirectory"], 1)
        self.assertEqual(layout["summary"]["review"]["GenericBucket"], 1)
        self.assertEqual(layout["summary"]["review"]["GenericRole"], 1)
        self.assertEqual([r["path"] for r in layout["review"] if r["rule"] == "EnumLocation"],
                         [MAIN + "device/Item.kt", MAIN + "enums/Mode.kt", MAIN + "enums/lyrics/Scope.kt"])

    def test_only_exact_saved_enum_identities_are_accepted(self):
        for path in org.organization_layout.SAVED_ENUM_PATHS:
            self.write(path, f"package app.n_zik.android.enums\nenum class {Path(path).stem} {{ A }}")
        self.assertFalse(self.scan()["discrepancies"])
        invalid = {
            "enums/Fourth.kt": "package app.n_zik.android.enums\nenum class Fourth { A }",
            "core/options/Countries.kt": "package app.n_zik.android.enums\nenum class Countries { A }",
            "core/options/SortOrder.kt": "package app.n_zik.android.core.options\nenum class SortOrder { A }",
            "data/settings/options/Countries.kt": "package app.n_zik.android.enums\nclass Countries",
        }
        for path, code in invalid.items():
            self.write(MAIN + path, code)
        self.assertEqual({MAIN + path for path in invalid}, {row["path"] for row in self.scan()["discrepancies"]})

    def test_layout_accepted_only(self):
        folder = TEST + "painters/misc"
        path = folder + "/Accepted.kt"
        self.write(path, "package painters.misc")
        self.config.write_text(json.dumps([["test", path, "historical"]]))
        layout = self.scan()["layout"]
        self.assertEqual(layout["directories"][folder]["directFiles"], 1)
        self.assertFalse(any(f.get("path") == folder for f in layout["review"]))
        self.write(folder + "/Other.kt", "package painters.misc")
        self.assertTrue(any(f.get("path") == folder for f in self.scan()["layout"]["review"]))

    def test_root_package_review(self):
        for name in ("MiniplayerRouteVisibility", "GlobalVars", "MainActivity", "MainApplication"):
            self.write(MAIN + name + ".kt", "package app.n_zik.android")
        self.write(TEST + "app/n_zik/android/GlobalVarsTest.kt", "package app.n_zik.android")
        paths = {f["path"] for f in self.scan()["layout"]["review"] if f["rule"] == "RootPackageFile"}
        self.assertEqual(paths, {MAIN + "GlobalVars.kt", MAIN + "MiniplayerRouteVisibility.kt",
                                 MAIN.replace("androidMain", "main") + "Base.kt"})

    def test_missing_non_source(self):
        (self.root / "settings.gradle.kts").unlink()
        with self.assertRaisesRegex(ValueError, "settings.gradle.kts"):
            self.scan()

    def test_link_is_not_followed(self):
        with tempfile.TemporaryDirectory() as external:
            alias = self.root / "alias"
            if os.name == "nt":
                subprocess.run(["powershell", "-NoProfile", "-Command",
                                "New-Item -ItemType Junction -Path alias -Target $env:LINK_TARGET | Out-Null"],
                               env=dict(os.environ, LINK_TARGET=external), cwd=self.root, check=True)
            else:
                alias.symlink_to(external, target_is_directory=True)
            self.assertTrue(alias.exists())
            self.check_link_inventory()

    def check_link_inventory(self):
        layout = self.scan()["layout"]
        self.assertNotIn("alias", layout["directories"])
        self.assertFalse(any(f["path"].startswith("alias/") for f in layout["files"]))
