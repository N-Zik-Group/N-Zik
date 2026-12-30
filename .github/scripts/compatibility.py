"""Build the public compatibility snapshot from a local workspace or the stats checkout."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import sys
from tempfile import TemporaryDirectory
from urllib.error import HTTPError
from urllib.request import HTTPRedirectHandler, Request, build_opener

from compatibility_badges import render
from compatibility_sources import (
    LIBRARY_MANIFEST, MODULES, PROFILE_WORKFLOW, android, desktop, organization, require, themes, website, workspace,
)


ROOT = Path(__file__).resolve().parents[2]
OTHER_REPOS = {
    "N-Zik-Desktop-Compagnon": "../N-Zik-Desktop-Compagnon",
    "N-Zik-Website": "../N-Zik-Website",
    "N-Zik-Theme-Store": "../N-Zik-Theme-Store",
    "N-Zik-Workspace": "..",
    ".github": "../../NZik-Folder/.github",
    **{repository: "modules/" + module for module, repository in MODULES.items()},
}
LIMIT = 1024 * 1024


class NoRedirect(HTTPRedirectHandler):
    def redirect_request(self, *args):
        return None


def github(path, api=False):
    host = "api.github.com/repos" if api else "raw.githubusercontent.com"
    headers = {"User-Agent": "N-Zik-compatibility"}
    if api:
        headers["Accept"] = "application/vnd.github.sha"
        if token := os.environ.get("GITHUB_TOKEN"):
            headers["Authorization"] = "Bearer " + token
    request = Request(f"https://{host}/N-Zik-Group/{path}", headers=headers)
    opener = build_opener(NoRedirect)
    try:
        response = opener.open(request, timeout=20)
    except HTTPError as error:
        # A token scoped to Mobile can have less access than anonymous public reads.
        if error.code not in (401, 403, 404) or not request.has_header("Authorization"):
            raise
        error.close()
        headers.pop("Authorization")
        response = opener.open(Request(request.full_url, headers=headers), timeout=20)
    with response:
        payload = response.read(LIMIT + 1)
    require(len(payload) <= LIMIT, "Repository input is too large")
    return payload.decode("utf-8").replace("\r\n", "\n")


def other_project(repository, local):
    location = OTHER_REPOS[repository]
    if not local:
        commit = github(f"{repository}/commits/main", api=True).strip()
        require(re.fullmatch(r"[a-f0-9]{40}", commit), "Invalid main revision")

    def read(path):
        # Next-Visualizer currently has no manifest. Transport failures are never absence.
        optional = repository == MODULES["nextvisualizer"] and path == LIBRARY_MANIFEST
        if local:
            source = ROOT / location / path
            if optional and not source.exists():
                return None
            return source.read_text(encoding="utf-8")
        try:
            return github(f"{repository}/{commit}/{path}")
        except HTTPError as error:
            if optional and error.code == 404:
                return None
            raise

    return read


def stable_tag(release):
    require(isinstance(release, dict) and release.get("draft") is False and release.get("prerelease") is False,
            "Expected a published stable release")
    tag = release.get("tag_name")
    require(isinstance(tag, str) and re.fullmatch(r"v?[0-9]{1,6}(?:\.[0-9]{1,6}){1,3}", tag),
            "Invalid stable tag")
    return tag


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT, encoding="utf-8")


def collect(release, local=False):
    tag = stable_tag(release)
    commit = git("rev-parse", "--verify", f"refs/tags/{tag}^{{commit}}").strip()
    require(re.fullmatch(r"[a-f0-9]{40}", commit), "Invalid release revision")
    released = android(lambda path: git("show", f"{commit}:{path}"), tag=tag)
    released["commit"] = commit
    current = android(lambda path: (ROOT / path).read_text(encoding="utf-8"))
    return {
        "schema": 1,
        "mobile": {"release": released, "main": current},
        "libraries": {key: android(other_project(repo, local), key) for key, repo in MODULES.items()},
        "desktop": desktop(other_project("N-Zik-Desktop-Compagnon", local)),
        "themes": themes(other_project("N-Zik-Theme-Store", local)),
        "workspace": workspace(other_project("N-Zik-Workspace", local)),
        "website": website(other_project("N-Zik-Website", local)),
        "organization": organization(other_project(".github", local)(PROFILE_WORKFLOW)),
    }


def publish(snapshot, stats):
    badges = render(snapshot)
    stats.mkdir(parents=True, exist_ok=True)
    with TemporaryDirectory(dir=stats) as directory:
        staging = Path(directory)
        (staging / "badges").mkdir()
        for name, svg in badges.items():
            (staging / "badges" / (name + ".svg")).write_text(svg, encoding="utf-8", newline="\n")
        data = json.dumps(snapshot, ensure_ascii=False, indent=2) + "\n"
        (staging / "compatibility.json").write_text(data, encoding="utf-8", newline="\n")

        # Keep both previous outputs until the complete replacement succeeds.
        replaced = []
        try:
            for name in ("badges", "compatibility.json"):
                target = stats / name
                previous = staging / ("previous-" + name)
                if target.exists():
                    target.rename(previous)
                replaced.append((target, previous))
                (staging / name).rename(target)
        except OSError:
            for target, previous in reversed(replaced):
                if target.exists():
                    target.rename(staging / target.name)
                if previous.exists():
                    previous.rename(target)
            raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    source = parser.add_mutually_exclusive_group(required=True)
    source.add_argument("--latest-stdin", action="store_true", help="Read the metrics releases/latest response")
    source.add_argument("--local-tag", help="Use a known stable local tag and the sibling working trees")
    args = parser.parse_args()
    release = json.load(sys.stdin) if args.latest_stdin else {
        "tag_name": args.local_tag, "draft": False, "prerelease": False,
    }
    snapshot = collect(release, local=bool(args.local_tag))
    publish(snapshot, ROOT / "assets/stats")


if __name__ == "__main__":
    main()
