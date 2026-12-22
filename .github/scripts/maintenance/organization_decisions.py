"""Recognize reviewed organization evidence without suppressing new findings."""

from collections import defaultdict
import hashlib
import json
from pathlib import PurePosixPath

REGISTRY = ".github/maintenance/organization-decisions.json"
ADVISORIES = {
    "Singleton", "GenericBucket", "GenericRole", "EnumLocation", "ParallelTrees",
    "SplitFeature", "TestCounterpart", "SharedFilename", "NoProductionPackage",
}


def load_decisions(root, entries):
    if REGISTRY not in entries:
        return {}
    if entries[REGISTRY] != "file":
        raise ValueError("Unsafe organization decision registry")
    rows = json.loads((root / REGISTRY).read_text(encoding="utf-8"))
    if not isinstance(rows, list):
        raise ValueError("Invalid organization decision registry")
    decisions = {}
    for row in rows:
        if (not isinstance(row, list) or len(row) != 4
                or not all(isinstance(s, str) and s.strip() for s in row)):
            raise ValueError("Invalid organization decision")
        rule, path, digest, reason = row
        if (rule not in ADVISORIES or len(digest) != 64 or digest in decisions
                or any(c not in "0123456789abcdef" for c in digest)):
            raise ValueError(f"Invalid or duplicate decision for {path}")
        decisions[digest] = (rule, path, reason)
    return decisions


def fingerprints(files, hashes):
    """Include nested membership and normalize line endings in Kotlin inputs."""
    children = defaultdict(list)
    for row in files:
        path = row["path"]
        for parent in PurePosixPath(path).parents:
            children[str(parent)].append((path, hashes.get(path, row["kind"])))

    def digest(item):
        paths = item.get("paths") or [item["path"]]
        related = set(paths).union(item.get("related", []))
        sources = [(p, hashes[p] if p in hashes else sorted(children[p])) for p in sorted(related)]
        raw = json.dumps([item, sources], sort_keys=True, separators=(",", ":"))
        return hashlib.sha256(raw.encode()).hexdigest()

    return digest


def classify(layout, review, hashes, decisions):
    """Reopen changed evidence. Never accept discrepancies or unknown rule types."""
    digest = fingerprints(layout["files"], hashes)
    matched = set()

    def pending(rows):
        result = []
        for item in rows:
            if item["rule"] not in ADVISORIES:
                result.append(item)
                continue
            paths = item.get("paths") or [item["path"]]
            key = digest(item)
            record = decisions.get(key)
            if not record or record[:2] != (item["rule"], paths[0]):
                result.append(dict(item, fingerprint=key))
                continue
            matched.add(key)
            layout["known"].append(dict(item, paths=paths, fingerprint=key, knownReason=record[2]))
        return result

    layout["review"] = pending(layout["review"])
    remaining = pending(review)
    stale = [dict(rule=r, path=p, fingerprint=k) for k, (r, p, _) in decisions.items() if k not in matched]
    return remaining, stale
