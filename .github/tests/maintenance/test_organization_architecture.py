"""Regression tests for the offline repository browser."""

from functools import partial
import json
from pathlib import Path
import subprocess
from unittest import TestCase
from unittest.mock import patch

import test_organization as fixture

org = fixture.org
MAIN = fixture.MAIN


class ArchitectureTest(TestCase):
    setUp = fixture.OrganizationTest.setUp
    write = fixture.OrganizationTest.write
    git = fixture.OrganizationTest.git
    scan = fixture.OrganizationTest.scan

    def run_reports(self):
        with patch.object(subprocess, "check_output", wraps=partial(
                subprocess.check_output, env=fixture.GIT_ENV)):
            org.run_inventory(self.root)

    def test_namespace_coverage_and_protection(self):
        self.write(MAIN + "Extra.kt", "package app.n_zik.android")
        self.write(MAIN + "one/two/note.md", "ok")
        self.write(".hidden/doc", "ok")
        self.write("!before-root/file.txt", "ok")
        self.write("ignored/doc", "")
        self.write("generated/drop", "")
        for name in ("a", "b", "c"):
            (self.root / "only" / name).mkdir(parents=True)
        localization = "ComposeN-Zik/src/androidMain/localization"
        for path in (localization + "/source", localization + "/translations/fr", "Updater", "fastlane"):
            self.write(path + "/Extra.kt", "package bad")
        self.write("crowdin.yml", "composeApp/old")
        report = self.scan()
        index = report["architecture"]
        self.assertEqual(index, self.scan()["architecture"])
        nodes = index["nodes"]
        self.assertIn(".hidden/doc", nodes)
        self.assertEqual(nodes["!before-root"]["repository"], ".")
        self.assertNotIn("ignored", nodes)
        self.assertNotIn("generated", nodes)
        self.assertIn(MAIN[:-1], index["mixed"])
        self.assertIn("only", index["wide"])
        self.assertIn("delete", nodes["only/a"]["actions"])
        self.assertIn("move", nodes[MAIN + "Extra.kt"]["actions"])
        self.assertEqual(nodes[MAIN[:-1]]["children"], [MAIN + "one", MAIN + "Extra.kt"])
        self.assertEqual(nodes["only"]["totalDirectories"], 3)
        for path, node in nodes.items():
            if path.startswith((localization, "Updater", "fastlane", "crowdin.yml")):
                self.assertEqual(node["decision"], "preserve", path)
                self.assertTrue(node["preserve"])
                self.assertFalse(node["actions"])
        self.assertTrue(any(f["rule"] == "OldProjectPath" for f in report["layout"]["review"]))
        children = [p for row in nodes.values() for p in row.get("children", [])]
        self.assertCountEqual(children + ["."], nodes.keys())
        for key in ("files", "directories"):
            self.assertEqual(sum(m[key] for m in index["modules"].values()), report["layout"]["summary"][key])

    def test_pending_matches_visible_findings_including_package_mismatches(self):
        self.write(MAIN + "Wrong.kt", "package app.n_zik.android.other")
        self.write("Updater/Extra.kt", "package bad")
        report = self.scan()
        index = report["architecture"]
        self.assertTrue(any(f["rule"] == "PackagePathMismatch" for f in index["findings"]))
        self.assertEqual(len(index["findings"]), report["summary"]["pending"])
        self.assertEqual(len(index["findings"]), index["pendingCount"])
        self.assertTrue(any(f.get("path") == "Updater/Extra.kt" for f in report["review"]))
        self.assertFalse(any("Updater/Extra.kt" in f["paths"] for f in index["findings"]))

    def test_known_test_imports_and_paths_survive_html_indexing(self):
        path = fixture.TEST + "app/n_zik/android/shortcuts/HomeShortcutConfigTest.kt"
        source = MAIN + "home/Pins.kt"
        self.write(source, "package app.n_zik.android.home\nfun pins() = Unit")
        self.write(path, "package app.n_zik.android.shortcuts\nimport app.n_zik.android.home.pins")
        item = next(f for f in self.scan()["review"] if f["rule"] == "NoProductionPackage" and f["path"] == path)
        reason = "Shared test </script><img src=x>"
        self.write(org.organization_decisions.REGISTRY, json.dumps([
            [item["rule"], path, item["fingerprint"], reason]
        ]))
        report = self.scan()
        page = org.organization_report.render(report["architecture"])
        self.assertNotIn(reason, page)
        index = json.loads(page.split('type="application/json">')[1].split("</script>")[0])
        entries = [index["known"][i] for i in index["nodes"][path]["known"]]
        self.assertEqual(len(entries), 1)
        self.assertEqual(entries[0]["related"], [source])
        self.assertEqual(entries[0]["imports"], [dict(imported="app.n_zik.android.home.pins", line=2, paths=[source])])
        self.assertEqual(entries[0]["knownReason"], reason)
        self.assertFalse(any(f["rule"] == item["rule"] and path in f["paths"] for f in index["findings"]))
        self.assertIn("entry.imported", page)
        self.assertNotIn("innerHTML", page)

    def test_nested_gitlink_and_merge(self):
        nested = "modules/discordrpc/vendor/lib"
        self.write(nested + "/assets/icon.bin", "asset")
        self.git("-C", nested, "init", "-q")
        self.git("-C", nested, "add", ".")
        self.git("-C", nested, "-c", "user.name=Fixture", "-c", "user.email=fixture@example.invalid",
                 "-c", "commit.gpgSign=false", "commit", "-qm", "Fixture")
        self.git("-C", "modules/discordrpc", "-c", "advice.addEmbeddedRepo=false", "add", "vendor/lib")
        for folder in ("a", "b"):
            self.write(MAIN + folder + "/ui/views/info.md", "ok")
        index = self.scan()["architecture"]
        self.assertTrue(index["nodes"][nested]["submodule"])
        self.assertEqual(index["repositories"][nested], {"files": 1, "directories": 2})
        self.assertEqual(index["nodes"][nested + "/assets/icon.bin"]["repository"], nested)
        self.assertIn("merge", index["nodes"][MAIN + "a/ui/views"]["actions"])

    def test_html_data_and_stale_outputs(self):
        path = fixture.TEST + "utils/Accepted.kt"
        source = self.write(path, "package utils")
        self.write("café & song.txt", "ok")
        reason = "</script><script>alert(1)</script>"
        self.config.write_text(json.dumps([["test", path, reason]]))
        self.run_reports()
        folder = self.root / "build/maintenance"
        report, html = folder / "organization.json", folder / "organization.html"
        page = html.read_text(encoding="utf-8")
        self.assertNotIn(reason, page)
        data = json.loads(page.split('type="application/json">')[1].split("</script>")[0])
        self.assertIn("café & song.txt", data["nodes"])
        self.assertEqual(data["nodes"][path]["preserve"], reason)
        self.assertEqual(data, json.loads(report.read_bytes())["architecture"])
        self.assertEqual(source.read_text(), "package utils")
        self.git("update-index", "--add", "--cacheinfo", "160000", "1" * 40, "modules/missing")
        with self.assertRaisesRegex(ValueError, "Initialize submodule"):
            self.run_reports()
        self.assertFalse(report.exists() or html.exists())

    def test_accepted_duplicate_is_context_only(self):
        accepted = fixture.TEST + "utils/Accepted.kt"
        ordinary = "extensions/kugou/src/test/kotlin/utils/Accepted.kt"
        for path in (accepted, ordinary):
            self.write(path, "package utils")
        self.config.write_text(json.dumps([["test", accepted, "historical"]]))
        index = self.scan()["architecture"]
        self.assertEqual(index["nodes"][accepted]["actions"], [])
        self.assertEqual(index["nodes"][accepted]["evidence"], [])
        findings = [index["findings"][i] for i in index["nodes"][ordinary]["evidence"]]
        for rule in ("SharedFilename", "IdenticalBytes"):
            finding = next(f for f in findings if f["rule"] == rule)
            self.assertEqual(finding["paths"], [ordinary])
            self.assertEqual(finding["protectedContext"], [accepted])

    def test_unsafe_destinations(self):
        for suffix in ("html", "json"):
            path = self.root / ("build/maintenance/organization." + suffix)
            path.parent.mkdir(parents=True, exist_ok=True)
            path.hardlink_to(self.config)
            with self.assertRaisesRegex(ValueError, "Unsafe report"):
                self.run_reports()
            self.assertEqual(self.config.read_text(), "[]")
            path.unlink()

    def test_second_write_failure(self):
        original = Path.open

        def fail_html(path, *args, **kwargs):
            if path.name == "organization.html":
                raise OSError("test failure")
            return original(path, *args, **kwargs)

        with patch.object(Path, "open", fail_html), self.assertRaisesRegex(OSError, "test failure"):
            self.run_reports()
        self.assertFalse((self.root / "build/maintenance/organization.json").exists())
