"""Verify daily and beta APK provenance and release tags without credentials."""

import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
from urllib.error import HTTPError
from zipfile import ZipFile


SCRIPT = Path(__file__).resolve().parents[1] / "scripts" / "verify_release.py"
SPEC = importlib.util.spec_from_file_location("verify_release", SCRIPT)
release = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(release)
SHA = "a" * 40
OTHER = "b" * 40
ABIS = {"32": ("armeabi-v7a", "x86"), "64": ("arm64-v8a", "x86_64")}


def fixture(path, abis, revision=SHA):
    with ZipFile(path, "w") as archive:
        if revision is not None:
            archive.writestr(release.VCS_PATH, f'revision: "{revision}"')
        for abi in abis:
            archive.writestr(f"lib/{abi}/libmodule_loader.so", b"fixture")


class ReleaseVerificationTest(unittest.TestCase):
    def test_trigger_checkout_and_version_must_agree(self):
        for trigger, checkout, version in (
            (SHA, SHA, OTHER), (SHA, OTHER, SHA), (OTHER, SHA, SHA), ("", "", ""),
        ):
            with self.subTest(trigger=trigger, checkout=checkout, version=version):
                with patch.object(release.subprocess, "check_output", return_value=checkout + "\n"):
                    with self.assertRaises(ValueError):
                        release.verify_source(trigger, version)
        with patch.object(release.subprocess, "check_output", return_value=SHA + "\n") as git:
            release.verify_source(SHA, SHA)
            git.assert_called_once_with(["git", "rev-parse", "HEAD"], text=True)

    def test_every_release_checkout_and_target_uses_the_trigger(self):
        github = SCRIPT.parents[1]
        for workflow in (github / "workflows").glob("build-*"):
            with self.subTest(workflow=workflow.name):
                text = workflow.read_text(encoding="utf-8")
                self.assertGreater(text.count("uses: actions/checkout@"), 0)
                self.assertEqual(text.count("uses: actions/checkout@"), text.count("ref: ${{ github.sha }}"))
                self.assertIn('test "$(git rev-parse HEAD)" = "$GITHUB_SHA"', text)
                self.assertIn('verify_release.py source --version-sha "$VERSION_SHA"', text)
                if "target_commitish:" in text:
                    self.assertIn("target_commitish: ${{ github.sha }}", text)
                    self.assertIn("SOURCE_SHA: ${{ github.sha }}", text)
                    self.assertEqual(text.count("uses: ./.github/actions/build-stable-flavor"),
                                     text.count("version-sha: ${{ needs.versioning.outputs.sha }}"))
                self.assertNotIn("ref: ${{ needs.", text)
        action = (github / "actions/build-stable-flavor/action.yml").read_text(encoding="utf-8")
        self.assertLess(action.index("verify_release.py source"), action.index("./gradlew"))
        self.assertLess(action.index("verify_release.py apk"), action.index("uses: actions/upload-artifact"))
        self.assertIn("SOURCE_SHA: ${{ github.sha }}", action)

    def test_only_the_expected_abi_pair_may_reach_signing(self):
        with tempfile.TemporaryDirectory() as root:
            for kind in ("dev", "beta"):
                for bits, abis in ABIS.items():
                    variant = kind + bits
                    path = Path(root) / f"N-Zik-{variant}.apk"
                    with self.subTest(variant=variant):
                        fixture(path, abis)
                        release.verify_apk(path, SHA, variant)
                        for wrong in (abis[:1], ABIS["32" if bits == "64" else "64"]):
                            fixture(path, wrong)
                            with self.assertRaisesRegex(ValueError, "module_loader ABIs"):
                                release.verify_apk(path, SHA, variant)

    def test_missing_or_different_embedded_commit_is_rejected(self):
        with tempfile.TemporaryDirectory() as root:
            path = Path(root) / "N-Zik-dev64.apk"
            for revision in (None, OTHER):
                with self.subTest(revision=revision):
                    fixture(path, ABIS["64"], revision)
                    with self.assertRaisesRegex(ValueError, "embedded"):
                        release.verify_apk(path, SHA, "dev64")

    def test_existing_tag_must_resolve_to_the_verified_source(self):
        def annotated(path):
            if "/ref/tags/" in path:
                return {"object": {"type": "tag", "sha": OTHER}}
            self.assertTrue(path.endswith("/tags/" + OTHER))
            return {"object": {"type": "commit", "sha": SHA}}

        release.verify_tag("owner/project", "v1-beta", SHA, annotated)
        with self.assertRaisesRegex(ValueError, "refusing to publish"):
            release.verify_tag("owner/project", "v1-beta", OTHER, annotated)

    def test_only_a_missing_tag_allows_creation(self):
        replies = []

        def response(status):
            def get(path):
                reply = HTTPError(path, status, "not available", None, None)
                replies.append(reply)
                raise reply

            return get

        release.verify_tag("owner/project", "v1-dev-20261228", SHA, response(404))
        with self.assertRaises(HTTPError):
            release.verify_tag("owner/project", "v1-dev-20261228", SHA, response(503))
        self.assertEqual([reply.code for reply in replies], [404, 503])
        self.assertTrue(all(reply.closed for reply in replies))
