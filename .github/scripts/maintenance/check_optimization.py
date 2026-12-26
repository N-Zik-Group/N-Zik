"""Generate a read-only offline Kotlin optimization inventory."""

import argparse
from collections import Counter, defaultdict
from hashlib import sha256
import json
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

from check_maintenance import ROOT, git, sources
from check_organization import MODULES, _validate, read_source
from optimization_duplicates import Index, Kotlin
import optimization_metrics
import optimization_report
import optimization_review
import optimization_rules


def inspect(root, previous=None, metrics=None):
    links = {item.split("\t")[1] for item in git(root, "ls-files", "-s", "-z").split("\0")
             if item.startswith("160000 ")}
    required = {d for d in MODULES if d.startswith("modules/")}
    if required - links:
        raise ValueError(f"Missing gitlinks: {sorted(required - links)}")
    revisions = {}
    for directory in [".", *sorted(required)]:
        path = root / directory
        _validate(path, directory=True)
        if directory != "." and not (path / ".git").exists():
            raise ValueError(f"Initialize {directory}")
        revisions[directory] = dict(revision=git(path, "rev-parse", "HEAD").strip(),
                                    dirty=bool(git(path, "status", "--porcelain", "--untracked-files=normal")))
    registry = root / optimization_review.REGISTRY
    _validate(registry)
    accepted = optimization_review.load(registry)
    optimization_review.decisions(accepted)
    measured = optimization_metrics.summarize(metrics)
    files, excluded, findings = [], [], []
    counts = defaultdict(Counter)
    index = Index()
    checked = set()
    for source in sorted(sources(root, excluded=excluded)):
        path = source.relative_to(root).as_posix()
        if path in checked or source.resolve() != source:
            raise ValueError(f"Duplicate or redirected source: {path}")
        checked.add(path)
        data = source.read_bytes()
        row, _, _ = read_source(path, data)
        if not row["module"] or not row["sourceSet"]:
            raise ValueError(f"Unmapped Kotlin source: {path}")
        text = data.decode("utf-8-sig").replace("\r\n", "\n")
        meta = {k: row[k] for k in ("path", "module", "sourceSet", "test")}
        files.append(dict(meta, sha256=sha256(text.encode()).hexdigest()))
        counts[row["module"]][row["sourceSet"]] += 1
        code = Kotlin(text)

        def location(i, owner):
            return dict(meta, owner=owner, line=code.line[i], token=i)

        index.scan(code, location)
        findings.extend(optimization_rules.scan(code, path, location))
    missing = {module for module, _ in MODULES.values()} - {f["module"] for f in files if not f["test"]}
    if missing:
        raise ValueError(f"No production Kotlin sources for {sorted(missing)}")
    findings.extend(index.findings())
    result = optimization_review.compare(findings, files, accepted, previous)
    groups = result["groups"]
    tests = sum(f["test"] for f in files)
    summary = dict(files=len(files), tests=tests, production=len(files)-tests, modules=counts,
                   excluded=len(excluded), groups=len(groups), stale=len(result["stale"]),
                   resolved=len(result["resolved"]), status=Counter(r["status"] for r in groups),
                   changes=Counter(r["change"] for r in groups), rules=Counter(r["rule"] for r in groups))
    return dict(format="optimization-v1", revisions=revisions, files=files, summary=summary,
                excluded=sorted(p.relative_to(root).as_posix() for p in excluded),
                metrics=measured, **result)


def destinations(root):
    folder = root / "build/maintenance"
    for parent in (folder.parent, folder):
        _validate(parent, directory=True)
    paths = [folder / f"optimization.{ext}" for ext in ("json", "html")]
    for path in paths:
        _validate(path)
        if path.resolve() != path or subprocess.run(
                ["git", "check-ignore", "-q", "--", path.relative_to(root).as_posix()], cwd=root
        ).returncode:
            raise ValueError(f"Unsafe report path: {path}")
    return paths


def publish(root, report):
    paths = destinations(root)
    folder = paths[0].parent
    folder.mkdir(exist_ok=True, parents=True)
    payloads = [json.dumps(report, allow_nan=False, sort_keys=True) + "\n", optimization_report.render(report)]
    temp = Path(tempfile.mkdtemp(dir=folder))
    failures = []
    disposable = False
    try:
        staged = [temp / p.name for p in paths]
        for stage, payload in zip(staged, payloads):
            stage.write_text(payload, encoding="utf-8", newline="\n")
        destinations(root)
        backups = []
        try:
            for path, stage in zip(paths, staged):
                backup = stage.with_suffix(".old-" + path.suffix[1:]) if path.exists() else None
                backups.append((path, backup))
                if backup:
                    path.replace(backup)
                stage.replace(path)
        except BaseException as error:
            for path, backup in reversed(backups):
                try:
                    if backup:
                        if backup.exists():
                            backup.replace(path)
                    else:
                        path.unlink(missing_ok=True)
                except BaseException as failure:
                    failures.append(f"{path.name}: {failure}")
            if failures:
                raise OSError(f"Rollback incomplete. Recovery files in {temp}: {failures}") from error
            disposable = True
            raise
        disposable = True
    finally:
        if disposable or not any(temp.glob("*.old-*")):
            shutil.rmtree(temp)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--previous", type=Path, help="Previous optimization.json")
    parser.add_argument("--metrics", type=Path, help="Local before/after samples")
    args = parser.parse_args()
    try:
        inputs = {}
        for key, path in vars(args).items():
            if path:
                inputs[key] = optimization_review.load(path)
                if inputs[key] is None:
                    raise ValueError(f"Unexpected null input: {path}")
        result = inspect(ROOT, **inputs)
        publish(ROOT, result)
        print(json.dumps(result["summary"], allow_nan=False, sort_keys=True))
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"Optimization inventory incomplete: {error}", file=sys.stderr)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())
