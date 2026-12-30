"""Compare pinned Detekt cyclomatic scores against reviewed declaration ceilings."""

import hashlib
import json
from pathlib import PurePosixPath
import re
from typing import NamedTuple

RULE = "CyclomaticComplexMethod"
THRESHOLD = 15
_DIAGNOSTIC = re.compile(
    r"The function (.+?) appears to be too complex based on Cyclomatic Complexity "
    rf"\(complexity: ([1-9][0-9]*)\)\. Defined complexity threshold for methods is set to '{THRESHOLD}'"
)


class Measurement(NamedTuple):
    method: str
    signature: str
    score: int


def split(findings):
    """Keep complexity measurements out of the message-based exception list."""
    regular, measurements = [], []
    for rule, path, message, line in findings:
        if rule == RULE:
            measurements.append((path, line, message))
        else:
            regular.append((rule, path, message, line))
    return regular, measurements


def diagnostic(text, line, column, message):
    match = _DIAGNOSTIC.fullmatch(message)
    if not match or not match[1].strip() or int(match[2]) < THRESHOLD:
        raise ValueError(f"Invalid Detekt complexity diagnostic: {message}")
    lines = text.split("\n")
    if not 1 <= line <= len(lines) or column < 1:
        raise ValueError(f"Invalid method location: {line}:{column}")
    # Detekt columns count UTF-16 code units, including both halves of a supplementary character.
    raw = lines[line - 1].encode("utf-16-le")
    if 2 * (column - 1) >= len(raw):
        raise ValueError(f"Invalid method column: {line}:{column}")
    prefix = raw[:2 * (column - 1)].decode("utf-16-le")
    offset = sum(len(s) + 1 for s in lines[:line - 1]) + len(prefix)
    return match[1], int(match[2]), offset


def unnamed_object_owner(tokens, i):
    if i and tokens[i - 1][0] == "companion":
        return "Companion"
    if i and tokens[i - 1][0] == "=":
        for j in range(i - 2, -1, -1):
            if tokens[j][0] in {"val", "var"}:
                return "object:" + tokens[j + 1][0]
            if tokens[j][0] in {"fun", "{", "}", ";", "="}:
                break
    return "<anonymous>"


def measurement(scope, text, line, column, message):
    """Anchor a diagnostic to the name token and hash its owner, receiver and parameter list."""
    name, score, offset = diagnostic(text, line, column, message)
    for i, token in enumerate(scope.tokens):
        if token.start() < offset:
            scope.advance(i)
            continue
        if (token.start() != offset or token[0].strip("`") != name or i + 1 not in scope.pairs
                or not scope.method_name(i)):
            break
        signature = scope.signature(scope.pairs[i + 1])
        digest = hashlib.sha256(json.dumps([scope.owners, signature]).encode()).hexdigest()
        return Measurement(name, digest, score)
    raise ValueError(f"No declaration for {name} at {line}:{column}")


def reference(file):
    data = json.loads(file.read_text(encoding="utf-8"))
    if (not isinstance(data, dict) or set(data) != {"version", "threshold", "ceilings"}
            or type(data["version"]) is not int or data["version"] != 1
            or type(data["threshold"]) is not int or data["threshold"] != THRESHOLD
            or not isinstance(data["ceilings"], list)):
        raise ValueError(f"Invalid complexity reference: {file}")
    ceilings = {}
    for row in data["ceilings"]:
        if (not isinstance(row, list) or len(row) != 4
                or not all(isinstance(s, str) and s.strip() for s in row[:3])
                or not row[0].endswith(".kt") or PurePosixPath(row[0]).is_absolute()
                or str(PurePosixPath(row[0])) != row[0] or ".." in PurePosixPath(row[0]).parts
                or any(c in row[0] for c in "*?\\:") or not re.fullmatch("[a-f0-9]{64}", row[2])
                or type(row[3]) is not int or row[3] < THRESHOLD):
            raise ValueError(f"Invalid complexity ceiling: {row}")
        key = tuple(row[:3])
        if key in ceilings:
            raise ValueError(f"Duplicate complexity ceiling: {key}")
        ceilings[key] = row[3]
    return ceilings


def compare(findings, ceilings):
    """Match once by file, method name and signature. Lower scores only request review."""
    rows = []
    observed = {}
    for path, line, measurement in sorted(findings):
        method, signature, score = measurement
        key = path, method, signature
        if key in observed:
            raise ValueError(f"Ambiguous complexity measurement: {path}:{line} {method}")
        observed[key] = score
        previous = ceilings.get(key)
        limit = THRESHOLD - 1 if previous is None else previous
        label = "maximum for a new method" if previous is None else "previous ceiling"
        rows.append(dict(rule=RULE, path=path, line=line, method=method, signature=signature,
                         score=score, previousCeiling=previous, new=score > limit,
                         message=f"{method} scores {score} ({label} {limit})"))
    stale = []
    for (path, method, signature), previous in sorted(ceilings.items()):
        score = observed.get((path, method, signature))
        if score is None or score < previous:
            stale.append(dict(path=path, method=method, signature=signature, previousCeiling=previous, score=score))
    return rows, stale


def show_obsolete(stale):
    for row in stale:
        action = "review removal" if row["score"] is None else f'tighten to {row["score"]}'
        print(f"Review complexity ceiling: {row['path']} {row['method']} "
              f"({row['signature'][:12]}) was {row['previousCeiling']}, {action}")
