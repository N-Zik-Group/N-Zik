"""Regression coverage for the public compatibility refresh, without network access."""

from fnmatch import fnmatchcase
import io
import json
from pathlib import Path
import re
import shlex
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / ".github/scripts"))
import compatibility as stats
from compatibility_badges import badge, render
from compatibility_sources import (
    APP_BUILD, APP_MANIFEST, CATALOG, LIBRARY_MANIFEST, MODULES, android, desktop, organization, sdk_values,
    themes, workspace,
)

LATEST = {"tag_name": "v8.7.3", "draft": False, "prerelease": False}
MANIFEST = """<manifest xmlns:android="http://schemas.android.com/apk/res/android">
    <uses-permission android:name="android.permission.BLUETOOTH" android:maxSdkVersion="30"/>
</manifest>"""
BUILD = """alias(libs.plugins.kotlin.multiplatform)
compileSdk = libs.versions.androidCompileSdk.get().toInt()
minSdk = libs.versions.androidMinSdk.get().toInt()
targetSdk = libs.versions.androidTargetSdk.get().toInt()
implementation(libs.compose.ui)
implementation(libs.media3.exoplayer)
"""


def release_files(minimum, version):
    return {
        CATALOG: f"""[versions]
androidMinSdk = "{minimum}"
androidCompileSdk = "37"
androidTargetSdk = "37"
nzikVersionName = "{version}"
kotlin = "test"
[libraries]
compose-ui = {{ group = "androidx.compose.ui", name = "ui", version.ref = "kotlin" }}
media3-exoplayer = {{ group = "androidx.media3", name = "media3-exoplayer", version.ref = "kotlin" }}
""",
        APP_BUILD: BUILD,
        APP_MANIFEST: MANIFEST,
    }


class AndroidCompatibilityTest(unittest.TestCase):
    def test_release_advances_only_with_its_own_tag_while_main_stays_unchanged(self):
        revisions = {"v8.7.3": ("a" * 40, release_files(24, "8.7.3")),
                     "v8.7.4": ("b" * 40, release_files(28, "8.7.4"))}
        current = release_files(26, "8.7.3")

        def git(command, *args):
            if command == "rev-parse":
                return next(sha for tag, (sha, _) in revisions.items() if args[-1] == f"refs/tags/{tag}^{{commit}}")
            self.assertEqual(command, "show")
            commit, path = args[0].split(":")
            return next(files[path] for sha, files in revisions.values() if sha == commit)

        with (patch.object(stats, "git", git),
              patch.object(stats, "other_project", return_value=lambda _: "test"),
              patch.object(stats, "desktop"), patch.object(stats, "themes"),
              patch.object(stats, "website"), patch.object(stats, "workspace"),
              patch.object(stats, "organization"), patch.object(stats, "MODULES", {}),
              patch.object(Path, "read_text", lambda path, **_: current[path.relative_to(ROOT).as_posix()])):
            old, new = [stats.collect({**LATEST, "tag_name": tag})["mobile"] for tag in revisions]
        self.assertEqual(old["main"], new["main"])
        self.assertEqual((old["main"]["minSdk"], old["main"]["android"]), (26, "8.0"))
        self.assertEqual((old["release"]["minSdk"], old["release"]["android"]), (24, "7.0"))
        self.assertEqual((new["release"]["minSdk"], new["release"]["android"]), (28, "9"))
        self.assertEqual(new["release"]["commit"], "b" * 40)
        self.assertEqual(new["main"]["targetSdk"], 37)
        self.assertIsNone(old["release"]["maxSdk"])
        self.assertIsNone(new["main"]["maxSdk"])

    def test_mismatched_draft_prerelease_and_unsafe_tags_fail_closed(self):
        with self.assertRaisesRegex(ValueError, "tag mismatch"):
            android(release_files(24, "8.7.3").__getitem__, tag="v9.0.0")
        for change in ({"draft": True}, {"prerelease": True}, {"prerelease": 0}, {"tag_name": "../main"},
                       {"tag_name": "-n"}, {"tag_name": "v1.2.3\n"}, {"tag_name": None}):
            with self.subTest(change=change), self.assertRaises(ValueError):
                stats.stable_tag({**LATEST, **change})
        with self.assertRaises(ValueError):
            stats.stable_tag({"tag_name": "v8.7.3"})

    def test_module_bounds_and_stacks_are_independent_without_an_invented_target(self):
        for i, key in enumerate(MODULES):
            module = ROOT / "modules" / key

            def read(path):
                if path == LIBRARY_MANIFEST:
                    return MANIFEST
                text = (module / path).read_text(encoding="utf-8")
                if path == "build.gradle.kts":
                    text = re.sub(r"minSdk = \d+", f"minSdk = {22 + i}", text)
                    text = re.sub(r"compileSdk = \d+", f"compileSdk = {34 + i}", text)
                return text

            with self.subTest(module=key):
                data = android(read, key)
                self.assertEqual((data["minSdk"], data["compileSdk"]), (22 + i, 34 + i))
                self.assertNotIn("targetSdk", data)
                self.assertIsNone(data["maxSdk"])
                self.assertIn("Kotlin", data["stack"])

    def test_uses_sdk_and_gradle_ceilings_count_but_permission_limits_do_not(self):
        build = "minSdk = 24\ncompileSdk = 37\n"
        self.assertIsNone(sdk_values(build, {}, MANIFEST, False)["maxSdk"])
        manifest = MANIFEST.replace("</manifest>", '<uses-sdk android:maxSdkVersion="34"/></manifest>')
        self.assertEqual(sdk_values(build, {}, manifest, False)["maxSdk"], 34)
        for key in ("maxSdk", "maxSdkVersion"):
            self.assertEqual(sdk_values(build + key + " = 35", {}, MANIFEST, False)["maxSdk"], 35)
        with self.assertRaises(ValueError):
            sdk_values(build + "maxSdk = 35", {}, manifest, False)

    def test_invalid_missing_or_ambiguous_platform_fields_are_rejected(self):
        for change in ("", "0", "24 + 1", "99", "true", "-8"):
            with self.subTest(value=change), self.assertRaises(ValueError):
                android(release_files(change, "8.7.3").__getitem__)
        for line in ("maxSdk = 19", "maxSdk = unresolved", "minSdk = 23", "maxSdk.set(32)"):
            with self.subTest(line=line), self.assertRaises(ValueError):
                sdk_values("minSdk = 24\ncompileSdk = 37\n" + line, {}, MANIFEST, False)
        with self.assertRaises(KeyError):
            sdk_values("minSdk = 24\ncompileSdk = 37", {}, MANIFEST, True)
        with self.assertRaises(ValueError):
            sdk_values("minSdk = 24\ncompileSdk = 37", {}, "<!DOCTYPE x><manifest/>", False)


class OtherSourcesTest(unittest.TestCase):
    def test_catalog_ranges_are_derived_from_both_validators_and_checked_against_indexes(self):
        files = {
            ".github/scripts/validate_catalog.py": "MINIMUM_PUBLISHED_VERSION_CODES = {1: 97, 2: 99, 3: 101}",
            ".github/scripts/validate_submission.cjs":
                "const minimumVersionCodeByAppearance = new Map([[1, 97], [2, 99], [3, 101]]);",
        }
        for i in (1, 2, 3):
            files[f"catalog/schemas/v{i}/theme.schema.json"] = json.dumps({
                "$schema": "https://json-schema.org/test",
                "properties": {"schemaVersion": {"const": i}, "compatibility": {"required": ["minVersionCode"]}},
            })
            suffix = "" if i == 1 else f"-v{i}"
            files[f"catalog/themes/index{suffix}.json"] = '{"legacyMaxVersionCode":98,"themes":[]}'
        self.assertEqual(themes(files.__getitem__)["formats"], {
            "v1": {"minimum": 97, "maximum": 98}, "v2": {"minimum": 99}, "v3": {"minimum": 101}})
        for path, before, after in ((".github/scripts/validate_catalog.py", "101", "102"),
                                    ("catalog/themes/index-v2.json", "98", "99")):
            with self.subTest(path=path), self.assertRaises(ValueError):
                themes({**files, path: files[path].replace(before, after)}.__getitem__)

    def test_desktop_uses_the_package_architecture_and_rejects_mismatched_runtime(self):
        requirements = {"windows": [11, 12], "pairedPhone": "Android"}
        files = {
            ".github/requirements.json": json.dumps(requirements),
            CATALOG: '[versions]\nkotlin="test"\nvlc-linux-tarball-url="https://example.test/vlc-3-linux-x64.tar.gz"\n'
                     '[libraries]\nvlcj={group="uk.co.caprica",name="vlcj",version.ref="kotlin"}',
            APP_BUILD: """alias(libs.plugins.kotlin.jvm)
implementation(compose.desktop.currentOs)
implementation(libs.vlcj)
val flatpakFileName = channelArtifactName("desktop-x86_64.flatpak")
val vlcLinuxTarballName = "vlc-$vlcVersion-linux-x64.tar.gz"
commandLine("flatpak", "build-bundle", flatpakFileName, flatpakAppId, "--arch=x86_64")
jvmToolchain(25)""",
        }
        self.assertEqual(desktop(files.__getitem__)["platforms"], "Windows 11/12 · Linux x64")
        self.assertEqual(desktop(files.__getitem__)["jdk"], 25)
        for path, before, after in ((APP_BUILD, "--arch=x86_64", "--arch=aarch64"),
                                    (APP_BUILD, "x86_64.flatpak", "aarch64.flatpak"),
                                    (APP_BUILD, "linux-x64", "linux-arm64"),
                                    (CATALOG, "linux-x64", "linux-arm64")):
            with self.subTest(path=path, declaration=before), self.assertRaises(ValueError):
                desktop({**files, path: files[path].replace(before, after)}.__getitem__)
        arm = {key: value.replace("x86_64", "aarch64").replace("linux-x64", "linux-arm64")
               for key, value in files.items()}
        self.assertEqual(desktop(arm.__getitem__)["platforms"], "Windows 11/12 · Linux arm64")

    def test_independent_workspace_and_workflow_declarations(self):
        files = {"skills-lock.json": '{"skills":{"bmad":{"skillPath":"s"}}}'}
        files[".github/requirements.json"] = '{"nodeMinimum":27,"tools":["Git","npm","uv"]}'
        self.assertEqual(workspace(files.__getitem__)["nodeMinimum"], 27)
        files[".github/requirements.json"] = '{"nodeMinimum":true,"tools":["npm"]}'
        with self.assertRaises(ValueError):
            workspace(files.__getitem__)
        workflow = "runs-on: linux-latest\nuses: actions/checkout@v1\npython4 .github/scripts/profile-contributors.py"
        self.assertEqual(organization(workflow)["scripts"], "Python 4")
        with self.assertRaises(ValueError):
            organization(workflow.replace("linux-latest", "https://example.test/"))


class PublicationTest(unittest.TestCase):
    @staticmethod
    def fixture_token():
        # Restoring os.environ on Windows can drop empty Git configuration values.
        return patch.object(stats, "os", SimpleNamespace(environ={"GITHUB_TOKEN": "fixture"}))

    def test_api_uses_only_fixed_public_repositories_and_sends_no_token_to_raw_content(self):
        with self.fixture_token(), patch.object(stats, "build_opener") as opener:
            response = opener.return_value.open
            response.side_effect = [io.BytesIO(b"a" * 40), io.BytesIO(b"data\r\n")]
            reader = stats.other_project("Better-Lyrics", local=False)
            self.assertEqual(reader(CATALOG), "data\n")
            api, raw = [call.args[0] for call in response.call_args_list]
            self.assertEqual(api.full_url, "https://api.github.com/repos/N-Zik-Group/Better-Lyrics/commits/main")
            self.assertEqual(api.get_header("Authorization"), "Bearer fixture")
            self.assertEqual(raw.full_url, "https://raw.githubusercontent.com/N-Zik-Group/Better-Lyrics/"
                             + "a" * 40 + "/" + CATALOG)
            self.assertIsNone(raw.get_header("Authorization"))
            with self.assertRaises(KeyError):
                stats.other_project("https://example.test/", local=False)
            self.assertIsNone(stats.NoRedirect().redirect_request(None, None, 302, "", {}, "https://example.test"))

    def test_limited_mobile_token_retries_only_the_same_public_endpoint_without_credentials(self):
        for status in (401, 403, 404):
            with (self.subTest(status=status), self.fixture_token(),
                  patch.object(stats, "build_opener") as opener):
                send = opener.return_value.open
                error = HTTPError("https://example.test", status, "denied", {}, None)
                self.addCleanup(error.close)
                send.side_effect = [error, io.BytesIO(b"b" * 40), io.BytesIO(b"metadata")]
                self.assertEqual(stats.other_project("Better-Lyrics", False)(CATALOG), "metadata")
                first, retry, content = [call.args[0] for call in send.call_args_list]
                self.assertEqual(first.full_url, retry.full_url)
                self.assertEqual(first.get_header("Authorization"), "Bearer fixture")
                self.assertIsNone(retry.get_header("Authorization"))
                self.assertIsNone(content.get_header("Authorization"))

    def test_network_failure_does_not_replace_a_complete_publication(self):
        snapshot = json.loads((ROOT / "assets/stats/compatibility.json").read_text(encoding="utf-8"))
        latest = {**LATEST, "tag_name": "v99.0.0"}
        with tempfile.TemporaryDirectory() as folder, patch.object(stats, "ROOT", Path(folder)):
            stats_path = Path(folder) / "assets/stats"
            stats.publish(snapshot, stats_path)
            previous = {f: f.read_bytes() for f in stats_path.rglob("*") if f.is_file()}
            with (patch.object(sys, "argv", ["compatibility", "--latest-stdin"]),
                  patch.object(sys, "stdin", io.StringIO(json.dumps(latest))),
                  patch.object(stats, "git", return_value="a" * 40),
                  patch.object(stats, "android", return_value={"tag": "v99.0.0", "minSdk": 31}),
                  patch.object(stats, "other_project", return_value=lambda _: ""),
                  patch.object(stats, "desktop", return_value=snapshot["desktop"]),
                  patch.object(stats, "themes", side_effect=TimeoutError), self.assertRaises(TimeoutError)):
                stats.main()
            self.assertEqual(previous, {f: f.read_bytes() for f in stats_path.rglob("*") if f.is_file()})
        error = HTTPError("https://example.test", 503, "failed", {}, None)
        self.addCleanup(error.close)
        with patch.object(stats, "github", side_effect=["a" * 40, error]), self.assertRaises(HTTPError):
            stats.other_project("Next-Visualizer", False)(LIBRARY_MANIFEST)

    def test_rollback_restores_both_outputs_on_replacement_failure(self):
        snapshot = json.loads((ROOT / "assets/stats/compatibility.json").read_text(encoding="utf-8"))
        with tempfile.TemporaryDirectory() as directory:
            output = Path(directory)
            stats.publish(snapshot, output)
            def files():
                return {path.name: path.read_bytes() for path in output.rglob("*") if path.is_file()}

            original = files()
            snapshot["mobile"]["release"]["tag"] = "v100.1"
            rename = Path.rename

            def broken(path, target):
                if path.name == "compatibility.json" and target.parent == output:
                    raise OSError("fixture")
                return rename(path, target)

            with patch.object(Path, "rename", broken), self.assertRaises(OSError):
                stats.publish(snapshot, output)
            self.assertEqual(files(), original)

    def test_checked_in_svg_files_match_the_snapshot_and_have_accessible_titles(self):
        folder = ROOT / "assets/stats"
        snapshot = json.loads((folder / "compatibility.json").read_text(encoding="utf-8"))
        expected = render(snapshot)
        self.assertEqual({p.stem for p in (folder / "badges").glob("*.svg")}, set(expected))
        for name, svg in expected.items():
            with self.subTest(name=name):
                self.assertEqual(svg, (folder / "badges" / (name + ".svg")).read_text(encoding="utf-8"))
                element = ElementTree.fromstring(svg)
                self.assertEqual(element.attrib["height"], "20")
                self.assertEqual(element.attrib["aria-label"], element.find("{*}title").text)
        self.assertEqual(ElementTree.fromstring(badge('x"', "<value> & data")).find("{*}title").text,
                         'x": <value> & data')


class StatsWorkflowTest(unittest.TestCase):
    source = (ROOT / ".github/workflows/metrics.yml").read_text(encoding="utf-8")

    def test_reusable_stats_keep_direct_triggers_and_only_check_out_main(self):
        triggers, rest = self.source.split("\npermissions:\n", 1)
        self.assertEqual(re.findall(r"^  (\w+):", triggers, re.MULTILINE),
                         ["release", "workflow_dispatch", "workflow_call", "schedule"])
        self.assertIn("release:\n    types: [published]", triggers)
        self.assertIn("schedule:\n    - cron: '0 */2 * * *'", triggers)
        self.assertNotIn("workflow_run", self.source)
        self.assertNotIn("secrets:", triggers)
        self.assertTrue(rest.startswith("  contents: write\n\nconcurrency:\n  group: project-stats-main\n"))
        self.assertEqual(self.source.count("uses: actions/checkout@"), 1)
        self.assertEqual(re.findall(r"(?m)^\s+ref: (.+)$", self.source), ["main"])
        self.assertIn("fetch-depth: 0", self.source)
        self.assertNotIn("download-artifact", self.source)
        self.assertEqual(set(re.findall(r"secrets\.(\w+)", self.source)), {"GITHUB_TOKEN"})
        self.assertIn("git push origin HEAD:refs/heads/main", self.source)

    def test_failed_release_refresh_exits_before_writing_or_staging_the_card(self):
        self.assertEqual(self.source.count("/releases/latest"), 1)
        history, card = self.source.split("cat > assets/stats/download-card.svg")
        self.assertLess(history.index("mv tmp.json assets/stats/history.json"), history.index("/releases/latest"))
        self.assertRegex(history, r'if ! LATEST_DATA=.*?/releases/latest"\) \|\|\s+'
                         r"""! printf '%s' "\$LATEST_DATA" \| python3 -B \.github/scripts/compatibility\.py --latest-stdin; then\s+"""
                         r'echo "::warning::[^\n]+"\s+exit 0\s+fi')
        self.assertNotIn("COMPATIBILITY_READY", history)
        self.assertIn('echo "COMPATIBILITY_READY=true" >> "$GITHUB_ENV"', card)
        self.assertIn("Generate Growth Charts", card)
        independent, gated = card.split('if [[ "${COMPATIBILITY_READY:-false}" == "true" ]]; then')
        self.assertIn("git add -- assets/stats/download-growth.svg assets/stats/star-growth.svg assets/stats/history.json",
                      independent)
        self.assertNotIn("download-card.svg", independent)
        self.assertEqual(gated.split("fi", 1)[0].strip(),
                         "git add -- assets/stats/download-card.svg assets/stats/compatibility.json assets/stats/badges/")

    def test_incomplete_release_data_never_reaches_publication(self):
        for data in ("", "{}", '{"draft":false,"prerelease":false}', json.dumps({**LATEST, "draft": True})):
            with (self.subTest(data=data), patch.object(sys, "argv", ["compatibility", "--latest-stdin"]),
                  patch.object(sys, "stdin", io.StringIO(data)), patch.object(stats, "publish") as publish,
                  patch.object(stats, "git") as git):
                with self.assertRaises(ValueError):
                    stats.main()
                git.assert_not_called()
                publish.assert_not_called()

    def test_rebase_rejects_changes_to_generation_inputs_only(self):
        before_rebase = self.source.split("if ! git rebase FETCH_HEAD; then")[0]
        check = before_rebase.split("if ! git diff --quiet HEAD^ FETCH_HEAD -- ", 1)[1]
        paths, failure = check.split("; then", 1)
        patterns = shlex.split(paths.replace("\\\n", " "))
        for path in (APP_BUILD, APP_MANIFEST, CATALOG, ".github/workflows/metrics.yml",
                     ".github/scripts/compatibility.py", ".github/scripts/compatibility_badges.py",
                     ".github/scripts/compatibility_sources.py", "README.md", ".github/scripts/compatibility.md"):
            self.assertEqual(any(fnmatchcase(path, pattern) for pattern in patterns), not path.endswith(".md"), path)
        self.assertRegex(failure, r'echo "::error::[^"]+Rerun the workflow\."\s+exit 1\s+fi')
