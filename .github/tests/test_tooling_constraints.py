"""Keep standalone and integrated tool constraints in sync."""

from pathlib import Path
import tomllib
import unittest


ROOT = Path(__file__).resolve().parents[2]
MODULES = ("betterlyrics", "discordrpc", "nextvisualizer")
TOOLS = {
    "tooling-bcprov": ("org.bouncycastle:bcprov-jdk18on", "1.85"),
    "tooling-bcpkix": ("org.bouncycastle:bcpkix-jdk18on", "1.85"),
    "tooling-bcutil": ("org.bouncycastle:bcutil-jdk18on", "1.85"),
    "tooling-guava": ("com.google.guava:guava", "33.7.2-jre"),
    "tooling-httpclient": ("org.apache.httpcomponents:httpclient", "4.5.14"),
    "commons-lang3": ("org.apache.commons:commons-lang3", "3.18.0"),
}


def catalog(root):
    with (root / "gradle/libs.versions.toml").open("rb") as stream:
        return tomllib.load(stream)


def coordinate(data, key):
    library = data["libraries"][key]
    version = library["version"]
    if isinstance(version, dict):
        version = data["versions"][version["ref"]]
    return library["module"], version


class ToolingConstraintsTest(unittest.TestCase):
    def test_mobile_and_standalone_lint_keep_the_agp_engine(self):
        for root in [ROOT, *(ROOT / "modules" / name for name in MODULES)]:
            with self.subTest(root=root.name):
                data = catalog(root)
                script = (root / "build.gradle.kts").read_text(encoding="utf-8")
                android = ROOT / "ComposeN-Zik" if root == ROOT else root
                consumer = (android / "build.gradle.kts").read_text(encoding="utf-8")
                lint = consumer.split('if (name == "androidLintTool") {', 1)[1].split("\n}", 1)[0]
                self.assertIn("project.dependencies.constraints {", lint)
                self.assertNotIn('add("androidLintTool"', consumer)
                for key, expected in TOOLS.items():
                    self.assertEqual(coordinate(data, key), expected)
                    accessor = "libs." + key.replace("-", ".")
                    self.assertIn(f'add("classpath", {accessor})', script)
                    self.assertIn(f"add(scope, {accessor})", lint)

    def test_processor_and_android_consumers_keep_their_own_guava_flavor(self):
        data = catalog(ROOT)
        self.assertEqual(coordinate(data, "guava-android"), ("com.google.guava:guava", "33.7.2-android"))
        script = (ROOT / "ComposeN-Zik/build.gradle.kts").read_text(encoding="utf-8")
        self.assertIn('add("kspAndroid", libs.tooling.guava)', script)
        self.assertIn('add("androidMainImplementation", libs.guava.android)', script)
        self.assertIn('listOf("androidMainImplementation", "androidTestImplementation")', script)
        for key in ("wire-runtime", "wire-jvm"):
            self.assertEqual(coordinate(data, key)[1], "6.4.5")
            self.assertIn(f"add(scope, libs.{key.replace('-', '.')})", script)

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
