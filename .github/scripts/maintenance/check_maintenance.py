"""Run focused Kotlin and Android checks from the Mobile checkout."""

import argparse
from collections import Counter
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parents[3]
CONFIG = ROOT / ".github/maintenance"
OUTPUT = ROOT / "build/maintenance"


def git(directory, *args):
    return subprocess.check_output(["git", *args], cwd=directory).decode("utf-8")


IDENT = r"(?:`[^`\n]+`|[^\W\d]\w*)"
LITERALS = re.compile(
    r'//[^\n]*|/\*|"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'
    r"'(?:\\.|[^'\\\n])*'"
)


BLOCK_MARKER = re.compile(r"/\*|\*/")


def mask_non_code(text, *, keep_literals=False, stop_after=None):
    """Preserve line numbers and ignore nested Kotlin block comments."""
    parts = []
    pos = 0
    while match := LITERALS.search(text, pos):
        if stop_after is not None and match.start() > stop_after:
            break
        parts.append(text[pos:match.start()])
        end = match.end()
        if keep_literals and not match[0].startswith("/"):
            parts.append(match[0])
            pos = end
            continue
        if match[0] == "/*":
            depth = 1
            for marker in BLOCK_MARKER.finditer(text, end):
                depth += 1 if marker[0] == "/*" else -1
                if not depth:
                    end = marker.end()
                    break
            else:
                raise ValueError("Unclosed Kotlin block comment")
        parts.append(" " + "\n" * text.count("\n", match.start(), end))
        pos = end
    return "".join(parts) + text[pos:]


def sources(directory, *, excluded=None):
    paths = git(directory, "ls-files", "-t", "-z", "--cached", "--others",
                "--exclude-standard", "--", "*.kt").split("\0")
    for entry in sorted(set(paths) - {""}):
        status, path = entry.split(" ", 1)
        source = directory / path
        parts = Path(path).parts
        outputs = parts[:parts.index("src")] if "src" in parts else parts
        if {"build", "generated", ".gradle", ".kotlin"}.intersection(outputs):
            if excluded is not None:
                excluded.append(source)
            continue
        if status == "S" and not source.is_file():
            raise ValueError(f"Missing sparse checkout source: {source}")
        if source.is_symlink():
            raise ValueError(f"Unexpected source symlink: {source}")
        if source.is_file():
            yield source
        elif excluded is not None:
            raise ValueError(f"Missing Kotlin source: {source}")
    for entry in git(directory, "ls-files", "-s", "-z").split("\0"):
        if entry.startswith("160000 "):
            module = directory / entry.split("\t", 1)[1]
            if not (module / ".git").exists() or git(module, "rev-parse", "--show-prefix").strip():
                raise ValueError(f"Initialize submodule {module}")
            yield from sources(module, excluded=excluded)


AUTO_TESTS = "ComposeN-Zik/src/test/kotlin/app/n_zik/android/playback/services/automotive/"
CONTEXT_HELPERS = {AUTO_TESTS + name for name in (
    "artwork/ArtworkBoundedPipelineTest.kt", "mapping/SessionMediaItemMapperLoadArtworkOffMainTest.kt"
)}


def analyzer_copy(path, data):
    if path not in CONTEXT_HELPERS or b"private fun context()" not in data:
        return data
    # Escape only standalone calls in code, never comments or quoted text.
    text = data.decode("utf-8")
    calls = {m.start(1) for m in re.finditer(r"(?m)^ +(context)\(\)(?=\r?$)", text)}
    return TOKEN.sub(lambda m: "`context`" if m.start() in calls else m[0], text).encode("utf-8")


def stage(directory):
    shutil.copyfile(CONFIG / "editorconfig", directory / ".editorconfig")
    counts = {}
    for source in sources(ROOT):
        path = source.relative_to(ROOT)
        target = directory / path
        target.parent.mkdir(parents=True, exist_ok=True)
        data = analyzer_copy(path.as_posix(), source.read_bytes())
        target.write_bytes(data)
        counts[path.as_posix()] = len(data.splitlines())
    if not counts:
        raise ValueError("No Kotlin sources")
    return counts


def check_coverage(tool, log, expected):
    # Checkstyle lists only files with findings. Use the pinned CLI counters.
    with log.open(encoding="utf-8", errors="replace") as stream:
        if tool == "detekt":
            count = next((int(m[1]) for line in stream
                          if (m := re.match(r"^(\d+) kotlin files? (?:was|were) analyzed", line))), None)
        else:
            count = sum("CodeFormatter -- Finished with processing file " in line for line in stream)
    if count != expected:
        raise ValueError(f"Incomplete {tool} coverage: {count} of {expected}. See {log}")


def analyze(directory, expected, output=None):
    output = output or OUTPUT
    for tool, options in [
        ("detekt", ["--input", ".", "--config", CONFIG / "detekt.yml",
                    "--report", f"xml:{output / 'detekt.xml'}"]),
        ("ktlint", ["--relative", "--log-level=debug",
                    f"--reporter=checkstyle,output={output / 'ktlint.xml'}", "**/*.kt"]),
    ]:
        jars = list((OUTPUT / "tools").glob(f"{tool}-cli-*-all.jar"))
        if len(jars) != 1:
            raise ValueError(f"Expected one {tool} CLI jar, found {len(jars)}")
        (output / f"{tool}.xml").unlink(missing_ok=True)
        print(f"Running {tool}", flush=True)
        java = Path(os.environ["JAVA_HOME"]) / "bin/java" if os.environ.get("JAVA_HOME") else "java"
        log = output / f"{tool}.log"
        with log.open("wb") as stream:
            run = subprocess.run([java, "-XX:ActiveProcessorCount=1", "-Xmx3g",
                                  "-jar", jars[0], *options], cwd=directory, stdout=stream,
                                 stderr=subprocess.STDOUT)
        if run.returncode and not (tool == "ktlint" and run.returncode == 1):
            raise ValueError(f"{tool} exited with {run.returncode}. See {log}")
        check_coverage(tool, log, expected)
        root = ET.parse(output / f"{tool}.xml").getroot()
        if root.tag != "checkstyle" or (run.returncode and not root.findall("file/error")):
            raise ValueError(f"Invalid {tool} report")
        yield tool, root


# Keep quoted literals atomic so punctuation inside defaults cannot end a signature.
TOKEN = re.compile(
    r'//[^\n]*|/\*[\s\S]*?\*/|"""[\s\S]*?"""|"(?:\\.|[^"\\])*"|'
    r"'(?:\\.|[^'\\])*'|`[^`]*`|\w+|\S"
)


def declaration_owner(text, line, column, parameter):
    offset = sum(map(len, text.splitlines(keepends=True)[:line - 1])) + column - 1
    tokens = [m for m in TOKEN.finditer(text) if not m[0].startswith(("//", "/*"))]
    # Match each function to its own parameter list, including nested defaults.
    pairs = {}
    stack = []
    for i, match in enumerate(tokens):
        if match[0] == "(":
            stack.append(i)
        elif match[0] == ")" and stack:
            pairs[stack.pop()] = i
    owners = []
    pending = {}
    depth = 0
    start = candidate = None
    for i, match in enumerate(tokens):
        token = match[0]
        if match.start() >= offset and not parameter:
            break
        if token in {"class", "object", "interface"} and i + 1 < len(tokens):
            if i >= 2 and tokens[i - 2][0] == tokens[i - 1][0] == ":":
                continue
            name = tokens[i + 1][0]
            pending[depth] = "Companion" if name == "{" else name
        elif token == "fun":
            start = i
            pending.pop(depth, None)
        elif token == "(":
            if start is not None and i in pairs:
                end = pairs[i]
                signature = " ".join(t[0] for t in tokens[start:end + 1])
                digest = hashlib.sha256(signature.encode()).hexdigest()[:16]
                owner = f"{tokens[i - 1][0]}#{digest}"
                pending[depth] = owner
                if parameter and match.start() <= offset < tokens[end].end():
                    # A nested declaration can supersede this candidate only
                    # when its own parameter list also contains the diagnostic.
                    candidate = ".".join(filter(None, [*owners, owner]))
                start = None
            depth += 1
        elif token == ")":
            pending.pop(depth, None)
            depth -= 1
        elif token == "{":
            owners.append(pending.pop(depth, None))
        elif token == "}" and owners:
            owners.pop()
            pending.pop(depth, None)
        elif token in {";", "val", "var"}:
            pending.pop(depth, None)
        if parameter and match.start() >= offset and candidate is not None:
            break
    if not parameter:
        return ".".join(filter(None, owners)) or "<file>"
    if candidate is None:
        raise ValueError(f"No function declaration for parameter on line {line}")
    return candidate


def parameter_owner(text, line, column):
    return declaration_owner(text, line, column, True)


def scan(directory, counts):
    source = """package sample
import androidx.compose.runtime.State
import androidx.compose.foundation.background
import kotlin.time.Duration.Companion.seconds

// State, background and seconds are only mentioned here.
private const val DEAD = 1
private fun orphan() = 0
private fun monthGrid(year: Int) = 0
private fun sendPausedPresence(duration: Long) = 0
private fun UpdateScreenContent(navController: Any) = 0
"""
    expected = {
        ("UnusedImport", 2), ("UnusedImport", 3), ("UnusedImport", 4),
        ("UnusedPrivateProperty", 7), ("UnusedPrivateMember", 8),
        ("UnusedPrivateMember", 9), ("UnusedPrivateMember", 10), ("UnusedPrivateMember", 11),
        ("UnusedParameter", 9), ("UnusedParameter", 10), ("UnusedParameter", 11),
    }
    probe = "MaintenanceProbe.kt"
    with (directory / probe).open("x", encoding="utf-8") as file:
        file.write(source)
    staged = {**counts, probe: len(source.splitlines())}
    actual = set()
    for tool, xml in analyze(directory, len(staged)):
        for finding in kotlin_findings(directory, staged, tool, xml):
            rule, path, _, line = finding
            if path == probe:
                actual.add((rule, line))
            else:
                yield finding
    if expected != actual:
        raise ValueError(f"Analyzer smoke check mismatch: {sorted(expected ^ actual)}")


def kotlin_findings(directory, counts, tool, root):
    for file in root.findall("file"):
        path = (directory / file.attrib["name"]).resolve().relative_to(directory).as_posix()
        if path not in counts:
            raise ValueError(f"Unknown source {path}")
        for error in file.findall("error"):
            line = int(error.attrib["line"])
            if not 1 <= line <= counts[path]:
                raise ValueError(f"Invalid {tool} location {path}:{line}")
            source = error.attrib["source"]
            rule = source.split(".")[-1]
            message = error.attrib["message"]
            if tool == "ktlint" and source.endswith("no-unused-imports"):
                rule = "UnusedImport"
                message = (directory / path).read_text(encoding="utf-8").splitlines()[line - 1].strip()
            elif rule == "UnusedParameter":
                text = (directory / path).read_text(encoding="utf-8")
                owner = parameter_owner(text, line, int(error.get("column", 1)))
                message = f"{owner}: {message}"
            elif rule in {"UnusedPrivateMember", "UnusedPrivateProperty"}:
                text = (directory / path).read_text(encoding="utf-8")
                owner = declaration_owner(text, line, int(error.get("column", 1)), False)
                message = f"{owner}: {message}"
            else:
                raise ValueError(f"Unexpected {tool} diagnostic {source}: {message}")
            yield rule, path, message, line


REVIEWED_RESOURCES = {
    "drawable.query_stats", "raw.ayp_youtube_player", "color.ic_launcher_foreground",
    "color.ic_banner_background", "color.ic_launcher_background", "drawable.ic_banner_foreground",
    "mipmap.ic_launcher_round", "mipmap.ic_channel", "mipmap.ic_channel_background",
    "mipmap.ic_channel_foreground",
}


def reviewed_resource(path, message):
    parts = path.split("/")
    if (len(parts) != 6 or parts[:2] != ["ComposeN-Zik", "src"]
            or parts[2] not in ("androidMain", "main") or parts[3] != "res"):
        return False
    match = re.fullmatch(r"The resource `R\.(\w+)\.(\w+)` appears to be unused", message)
    if not match or ".".join(match.groups()) not in REVIEWED_RESOURCES:
        return False
    kind, name = match.groups()
    folder = parts[4].split("-", 1)[0]
    if kind == "color":
        return folder == "values" and parts[5].endswith(".xml")
    return folder == kind and Path(parts[5]).stem == name


def lint_findings(report):
    root = ET.parse(report).getroot()
    if root.tag != "issues":
        raise ValueError("Invalid Android lint report")
    for issue in root.findall("issue"):
        if issue.attrib["id"] != "UnusedResources":
            raise ValueError(f"Unexpected lint diagnostic: {issue.attrib}")
        location = issue.find("location")
        if location is None:
            raise ValueError("Missing lint location")
        path = (ROOT / location.attrib["file"]).resolve().relative_to(ROOT)
        yield "UnusedResources", path.as_posix(), issue.attrib["message"], int(location.get("line", 1))


RULES = {"UnusedResources", "PhysicalLines", "UnusedParameter", "UnusedImport",
         "UnusedPrivateMember", "UnusedPrivateProperty"}


def reference(file):
    entries = Counter()
    rows = json.loads(file.read_text(encoding="utf-8"))
    if not isinstance(rows, list):
        raise ValueError("Reference must be an array")
    for row in rows:
        if (not isinstance(row, list) or len(row) != 4
                or not all(isinstance(value, str) and value.strip() for value in row)
                or row[0] not in RULES or Path(row[1]).is_absolute() or ".." in Path(row[1]).parts
                or any(c in row[1] for c in "*?\\:")):
            raise ValueError(f"Invalid maintenance exception: {row}")
        entries[tuple(row[:3])] += 1
    return entries


def compare(findings, accepted):
    for rule, path, message, line in sorted(findings):
        key = rule, path, message
        known = accepted[key] > 0
        if known:
            accepted[key] -= 1
        yield dict(rule=rule, path=path, message=message, line=line, new=not known)


IMPORT_DIRECTIVE = (
    rf"[ \t]*import[ \t]+{IDENT}(?:[ \t]*\.[ \t]*{IDENT})*"
    rf"(?:[ \t]*\.[ \t]*\*|[ \t]+as[ \t]+{IDENT})?[ \t]*"
)
IMPORT_LINE = re.compile(rf"{IMPORT_DIRECTIVE}(?:;{IMPORT_DIRECTIVE})*;?[ \t]*")
IMPORT_CANDIDATE = re.compile(r"(?m)^[ \t]*import\b[^\n]*")


def long_files(directory, counts):
    """Report the physical location of the 501st non-import line."""
    results = []
    for path, physical in counts.items():
        if physical <= 500:
            continue
        text = (directory / path).read_text(encoding="utf-8-sig")
        # Keep blank lines and comments in the budget. Masking only prevents
        # import-like text in a comment or raw string from receiving a discount.
        # Do not parse unrelated string interpolation in the implementation.
        last = max((m.end() for m in IMPORT_CANDIDATE.finditer(text)), default=-1)
        masked = mask_non_code(text, stop_after=last).split("\n")
        used = 0
        for line in range(1, physical + 1):
            if IMPORT_LINE.fullmatch(masked[line - 1]):
                continue
            used += 1
            if used == 501:
                results.append(("PhysicalLines", path, "Over 500 lines excluding imports", line))
                break
    return results


def run(*, organization=False):
    if OUTPUT.resolve() != OUTPUT or OUTPUT.is_symlink():
        raise ValueError(f"Unsafe maintenance directory: {OUTPUT}")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    report = OUTPUT / "report.json"
    report.unlink(missing_ok=True)
    if organization:
        from check_organization import run_inventory
        run_inventory(ROOT)
    lint = OUTPUT / "lint.xml"
    lint.unlink(missing_ok=True)
    wrapper = ROOT / ("gradlew.bat" if os.name == "nt" else "gradlew")
    with tempfile.TemporaryDirectory(dir=OUTPUT) as temp:
        directory = Path(temp)
        counts = stage(directory)
        subprocess.run([wrapper, "--no-daemon", "--max-workers=1", "--no-parallel", "-Pmaintenance",
                        "prepareMaintenanceTools", ":ComposeN-Zik:lintDebug"], cwd=ROOT, check=True)
        findings, reviewed = [], []
        for rule, path, message, line in lint_findings(lint):
            if reviewed_resource(path, message):
                reviewed.append(dict(rule=rule, path=path, message=message, line=line))
            else:
                findings.append((rule, path, message, line))
        findings.extend(long_files(directory, counts))
        findings.extend(scan(directory, counts))
    accepted = reference(CONFIG / "reference.json")
    rows = list(compare(findings, accepted))
    stale = [dict(rule=r, path=p, message=m, count=n)
             for (r, p, m), n in sorted(accepted.items()) if n]
    by_rule = Counter(row["rule"] for row in rows)
    summary = dict(stale=sum(item["count"] for item in stale), files=len(counts), findings=len(rows), new=sum(row["new"] for row in rows),
                   reviewedResources=len(reviewed), rules=dict(sorted(by_rule.items())))
    report.write_text(json.dumps(dict(summary=summary, findings=rows, stale=stale, reviewedResources=reviewed), indent=2) + "\n", encoding="utf-8")
    for item in stale:
        print("Review stale exception: {path} {rule} {message} x{count}".format(**item))
    for row in rows:
        if row["new"]:
            print("{path}:{line} {rule} {message}".format(**row))
    print(f"{summary} - {report.relative_to(ROOT)}")
    return int(summary["new"] > 0)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__, allow_abbrev=False)
    parser.add_argument("--organization", action="store_true", help="Run the repository organization inventory first")
    args = parser.parse_args()
    try:
        sys.exit(run(organization=args.organization))
    except (OSError, ValueError, KeyError, ET.ParseError, subprocess.CalledProcessError) as error:
        print(f"Maintenance checks incomplete: {error}", file=sys.stderr)
        sys.exit(2)
