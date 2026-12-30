"""Check Gradle dependencies and shared tooling constraints."""

import os
from pathlib import Path
import re
import subprocess
import tomllib
import unittest


ROOT = Path(__file__).resolve().parents[2]
MODULES = ("betterlyrics", "discordrpc", "nextvisualizer")
LINT_TOOLS = {
    "tooling-bcprov": ("org.bouncycastle:bcprov-jdk18on", (1, 87)),
    "tooling-bcpkix": ("org.bouncycastle:bcpkix-jdk18on", (1, 87)),
    "tooling-bcutil": ("org.bouncycastle:bcutil-jdk18on", (1, 87)),
    "tooling-guava": ("com.google.guava:guava", (33, 8, 0)),
    "tooling-httpclient": ("org.apache.httpcomponents:httpclient", (4, 5, 14)),
    "commons-lang3": ("org.apache.commons:commons-lang3", (3, 22, 0)),
}
BUILD_TOOLS = {
    **LINT_TOOLS,
    "tooling-jose4j": ("org.bitbucket.b_c:jose4j", (0, 9, 7)),
    "tooling-jdom": ("org.jdom:jdom2", (2, 0, 6, 1)),
}


def catalog(root):
    with (root / "gradle/libs.versions.toml").open("rb") as stream:
        return tomllib.load(stream)


def module_name(library):
    if isinstance(library, str):
        return ":".join(library.split(":")[:2])
    if "module" in library:
        return library["module"]
    return f"{library['group']}:{library['name']}"


def is_retired_extractor(library):
    module = module_name(library)
    return (module == "com.github.MetrolistGroup:MetrolistExtractor"
            or module.startswith("com.github.MetrolistGroup.MetrolistExtractor:"))


def requests_retired_extractor(script):
    # Match quoted values and comments together so URLs do not start a comment.
    tokens = re.finditer(r"""//[^\n]*|/\*.*?\*/|(["'])(.*?)\1""", script, re.DOTALL)
    return any(is_retired_extractor(token[2]) for token in tokens if token[2])


def coordinate(data, key):
    library = data["libraries"][key]
    version = library["version"]
    if isinstance(version, dict):
        version = data["versions"][version["ref"]]
    return module_name(library), version


class ToolingConstraintsTest(unittest.TestCase):
    def assert_artifact(self, data, key, module, floor, variant=""):
        artifact, version = coordinate(data, key)
        self.assertEqual(artifact, module)
        number, _, classifier = version.partition("-")
        self.assertEqual(classifier, variant, key)
        self.assertGreaterEqual(tuple(map(int, number.split("."))), floor, key)
        return number

    def test_mobile_minimum_is_android_oreo(self):
        self.assertEqual(catalog(ROOT)["versions"]["androidMinSdk"], "26")
        script = (ROOT / "ComposeN-Zik/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn("minSdk = libs.versions.androidMinSdk.get().toInt()", script)

    def test_mobile_and_standalone_lint_keep_the_agp_engine(self):
        mobile = catalog(ROOT)
        for root in [ROOT, *(ROOT / "modules" / name for name in MODULES)]:
            with self.subTest(root=root.name):
                data = catalog(root)
                script = (root / "build.gradle.kts").read_text(encoding="utf-8")
                android = ROOT / "ComposeN-Zik" if root == ROOT else root
                consumer = (android / "build.gradle.kts").read_text(encoding="utf-8")
                lint = consumer.split('if (name == "androidLintTool") {', 1)[1].split("\n}", 1)[0]
                self.assertIn("project.dependencies.constraints {", lint)
                self.assertNotIn('add("androidLintTool"', consumer)
                for key, (module, floor) in BUILD_TOOLS.items():
                    self.assert_artifact(data, key, module, floor, "jre" if key == "tooling-guava" else "")
                    self.assertEqual(coordinate(data, key), coordinate(mobile, key))
                    accessor = "libs." + key.replace("-", ".")
                    self.assertIn(f'add("classpath", {accessor})', script)
                    if key in LINT_TOOLS:
                        self.assertIn(f"add(scope, {accessor})", lint)

    def test_processor_and_android_consumers_keep_their_own_guava_flavor(self):
        data = catalog(ROOT)
        guava = LINT_TOOLS["tooling-guava"]
        android = self.assert_artifact(data, "guava-android", *guava, "android")
        self.assertEqual(android, self.assert_artifact(data, "tooling-guava", *guava, "jre"))
        script = (ROOT / "ComposeN-Zik/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('add("kspAndroid", libs.tooling.guava)', script)
        self.assertIn('add("androidMainImplementation", libs.guava.android)', script)
        self.assertIn("implementation(libs.guava.android)", script)

    def test_mobile_does_not_request_the_retired_extractor(self):
        for alias, library in catalog(ROOT)["libraries"].items():
            with self.subTest(alias=alias):
                self.assertFalse(is_retired_extractor(library), module_name(library))

        scripts = subprocess.check_output(
            ["git", "ls-files", "-z", "--cached", "--others", "--exclude-standard", "--", "*.gradle", "*.gradle.kts"],
            cwd=ROOT, encoding="utf-8", env=os.environ.copy(),
        )
        for path in scripts.split("\0"):
            if path and (ROOT / path).is_file():
                with self.subTest(path=path):
                    script = (ROOT / path).read_text(encoding="utf-8")
                    self.assertFalse(requests_retired_extractor(script), path)

    def test_gradle_extractor_check_ignores_comments_and_unrelated_aliases(self):
        dependency = 'implementation("com.github.MetrolistGroup:MetrolistExtractor:f0a00f5")'
        self.assertFalse(requests_retired_extractor(f"// {dependency}\n/* {dependency} */"))
        self.assertFalse(requests_retired_extractor("implementation(libs.extractor.media3)"))
        self.assertTrue(requests_retired_extractor(f'val url = "https://jitpack.io"; {dependency}'))

    def test_codeql_maps_each_language_to_its_own_category(self):
        for root in [ROOT, *(ROOT / "modules" / name for name in MODULES)]:
            with self.subTest(root=root.name):
                script = (root / ".github/workflows/codeql.yml").read_text(encoding="utf-8")
                languages = {"actions", "python", "java-kotlin"}
                if root == ROOT:
                    languages.update({"c-cpp", "javascript-typescript"})
                for language in languages:
                    mode = "manual" if language == "java-kotlin" else "none"
                    self.assertIn(f"- language: {language}\n            build-mode: {mode}", script)
                self.assertIn('category: "/language:${{ matrix.language }}"', script)
                self.assertIn("if: matrix.build-mode == 'manual'", script)
