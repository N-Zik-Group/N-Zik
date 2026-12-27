"""Strict, read-only decision registry and previous snapshot comparison."""

from collections import Counter, defaultdict
import hashlib
import json
import math
import re

import optimization_duplicates
import optimization_rules

REGISTRY = ".github/maintenance/optimization-decisions.json"
RULES = set(optimization_duplicates.RULES) | set(optimization_rules.RULES)
HASH = re.compile("[0-9a-f]{64}")


def load(path):
    def unique(items):
        data = dict(items)
        if len(data) != len(items):
            raise ValueError(f"Duplicate key in {path}")
        return data

    def finite(raw):
        number = float(raw)
        if not math.isfinite(number):
            raise ValueError(f"Non-finite number in {path}")
        return number

    try:
        data = json.loads(path.read_text(encoding="utf-8"), object_pairs_hook=unique,
                          parse_constant=finite, parse_float=finite)
    except RecursionError as error:
        raise ValueError(f"JSON nesting too deep in {path}") from error
    # Decoder recursion limits vary with the interpreter and native stack.
    pending = [(data, 1)] if isinstance(data, (dict, list)) else []
    while pending:
        item, depth = pending.pop()
        if depth > 64:
            raise ValueError(f"JSON nesting too deep in {path}")
        values = item.values() if isinstance(item, dict) else item
        pending.extend((v, depth+1) for v in values if isinstance(v, (dict, list)))
    return data


def valid_hash(value):
    return isinstance(value, str) and HASH.fullmatch(value)


ORDER = {"fix": 0, "pending": 1, "measure": 2, "justified": 3}


def decisions(rows):
    if not isinstance(rows, list):
        raise ValueError("Expected a list of decisions")
    entries = {}
    for entry in rows:
        if (not isinstance(entry, dict) or set(entry) - {"status"} != {"rule", "fingerprint", "reason"}
                or entry.get("status", "justified") not in ("justified", "measure", "fix")
                or not all(isinstance(s, str) and s.strip() for s in entry.values())
                or entry["rule"] not in RULES or not valid_hash(entry["fingerprint"])
                or entry["fingerprint"] in entries):
            raise ValueError("Invalid or duplicate optimization decision")
        entries[entry["fingerprint"]] = entry
    return entries


def hash_json(value):
    return hashlib.sha256(json.dumps(value, allow_nan=False, sort_keys=True, separators=(",", ":")).encode()).hexdigest()


def identity(row, hashes):
    participants = [(p["path"], p["owner"], p["token"]) for p in row["locations"]]
    stable = hash_json([row["rule"], row["evidence"], participants])
    return stable, hash_json([stable, sorted({(p, hashes[p]) for p, _, _ in participants})])


def previous_rows(previous):
    if previous is None:
        return {}
    if (not isinstance(previous, dict) or previous.get("format") != "optimization-v1"
            or not isinstance(previous.get("groups"), list) or not isinstance(previous.get("files"), list)):
        raise ValueError("Invalid previous optimization report")
    result = {}
    try:
        from check_organization import MODULES

        hashes, counts, production = {}, defaultdict(Counter), set()
        tests = 0
        for file in previous["files"]:
            path = file["path"]
            if (not isinstance(path, str) or not path.strip() or path in hashes
                    or not valid_hash(file["sha256"]) or type(file["test"]) is not bool
                    or not all(isinstance(file[k], str) and file[k].strip() for k in ("module", "sourceSet"))):
                raise ValueError("Invalid previous file index")
            hashes[path] = file["sha256"]
            counts[file["module"]][file["sourceSet"]] += 1
            if not file["test"]:
                production.add(file["module"])
            tests += file["test"]
        summary = previous["summary"]
        expected = {module for module, _ in MODULES.values()}
        if (production != expected or set(counts) != expected or summary["modules"] != counts
                or summary["files"] != len(hashes) or summary["tests"] != tests
                or summary["production"] != len(hashes)-tests or summary["groups"] != len(previous["groups"])
                or Counter(g["rule"] for g in previous["groups"]) != summary["rules"]):
            raise ValueError("Incomplete previous optimization inventory")
        for row in previous["groups"]:
            json.dumps(row, allow_nan=False)
            stable, key = identity(row, hashes)
            if (not row["locations"] or not valid_hash(row["evidence"]) or row["rule"] not in RULES or stable != row["id"]
                    or key != row["fingerprint"] or key in result):
                raise ValueError("Invalid previous evidence")
            result[key] = row
    except (KeyError, TypeError) as error:
        raise ValueError("Invalid previous report structure") from error
    return result


def compare(findings, files, registry, previous=None):
    known = decisions(registry)
    earlier = previous_rows(previous)
    hashes = {f["path"]: f["sha256"] for f in files}
    groups = []
    for row in findings:
        row["id"], key = identity(row, hashes)
        row["fingerprint"] = key
        row["change"] = "continuing" if earlier.pop(key, None) else "new"
        row["status"] = "pending"
        row.pop("reason", None)
        if key in known and known[key]["rule"] == row["rule"]:
            entry = known.pop(key)
            row.update(status=entry.get("status", "justified"), reason=entry["reason"])
        row["priority"] = ("test" if row["locations"][0]["test"] else
                           "high" if row["rule"] in optimization_rules.HIGH else "normal")
        groups.append(row)
    groups.sort(key=lambda r: (ORDER[r["status"]], r["priority"], r["rule"], r["id"]))
    return dict(groups=groups, stale=list(known.values()), resolved=list(earlier.values()))
