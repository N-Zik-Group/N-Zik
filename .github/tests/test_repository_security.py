"""Check security links and update coverage for Mobile and its checked-out libraries."""

from configparser import ConfigParser
from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[2]


def repositories():
    yield ROOT, "N-Zik"
    modules = ConfigParser()
    modules.read(ROOT / ".gitmodules", encoding="utf-8")
    for section in modules.sections():
        module = modules[section]
        yield ROOT / module["path"], module["url"].removesuffix(".git").rsplit("/", 1)[-1]


def text(path):
    return path.read_text(encoding="utf-8")


class RepositorySecurityTest(unittest.TestCase):
    def test_security_reports_use_the_private_form_for_each_repository(self):
        for root, name in repositories():
            with self.subTest(repository=name):
                templates = root / ".github/ISSUE_TEMPLATE"
                private_form = f"https://github.com/N-Zik-Group/{name}/security/advisories/new"
                self.assertIn(private_form, text(root / "SECURITY.md"))
                self.assertIn(private_form, text(templates / "config.yml"))
                self.assertFalse(list(templates.glob("security_report.y*ml")))

    def test_dependabot_covers_the_manifests_in_each_repository(self):
        for root, name in repositories():
            with self.subTest(repository=name):
                config = text(root / ".github/dependabot.yml")
                sections = re.split(r"(?m)^  - package-ecosystem: (\S+).*?$", config)
                blocks = dict(zip(sections[1::2], sections[2::2]))
                expected = {"gradle": {"/"}, "github-actions": {"/"}}
                if root == ROOT:
                    expected["gitsubmodule"] = {"/"}
                    expected["pip"] = {"/.github", "/assets/design/preview"}
                    self.assertIn("modules/**", blocks["gradle"])
                for action in (root / ".github/actions").glob("*/action.y*ml"):
                    expected["github-actions"].add("/" + action.parent.relative_to(root).as_posix())
                for ecosystem, paths in expected.items():
                    block = blocks[ecosystem]
                    self.assertIn("interval: weekly", block)
                    locations = re.findall(r"""(?m)^ +(?:directory: |- )["']?(/[^"'\s]*)""", block)
                    self.assertTrue(paths.issubset(locations), (ecosystem, paths, locations))
                    if ecosystem == "pip":
                        for path in paths:
                            self.assertTrue((root / path.lstrip("/") / "requirements.txt").is_file())

    def test_weekly_jobs_install_from_the_tracked_manifest_after_checkout(self):
        for job, script in (("contributors", "get_developers.py"), ("translators", "get_translators.py")):
            with self.subTest(job=job):
                data = text(ROOT / f".github/workflows/weekly-update-{job}.yaml")
                checkout = data.index("uses: actions/checkout@")
                install = data.index("python -m pip install -r .github/requirements.txt")
                self.assertLess(checkout, install)
                self.assertLess(install, data.index(f"run: python .github/scripts/{script}"))
