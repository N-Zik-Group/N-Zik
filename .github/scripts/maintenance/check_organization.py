"""Read-only inventory of Mobile repository and Kotlin source organization."""

import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import PurePosixPath
import re
import stat
import subprocess
import sys

import organization_layout
import organization_report
from organization_architecture import architecture
from check_maintenance import ROOT, git, sources

APP = ":ComposeN-Zik"
BASE = "app.n_zik.android"
MODULES = {
    "ComposeN-Zik": (APP, (BASE,)),
    "extensions/innertube": (":oldtube", ("app.n_zik.innertube",)),
    "extensions/musicbrainz": (":musicbrainz", (BASE + ".musicbrainz",)),
    **{f"extensions/{name}": (":" + name, ("app.n_zik." + name,))
       for name in ("kugou", "lrclib", "lastfm")},
    **{f"modules/{name}": (":" + name, (BASE + "." + name,))
       for name in ("betterlyrics", "discordrpc", "nextvisualizer")},
}
PREFIXES = dict(MODULES.values())
EXCEPTIONS = {
    "test": r"ComposeN-Zik/src/test/kotlin/(?:utils|painters/misc|app/n_zik/android/(?:lyrics|database))/\w+\.kt",
    "ui": (r"ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/"
           r"(?:feature/(?:metadata/components/insights|player/components/lyrics|onboarding/components"
           r"|settings/components/appearance/preview/store)"
           r"|updater/ui)/\w+(?:Screen|ViewModel)\.kt"),
}
IDENT = r"(?:`[^`\n]+`|[^\W\d]\w*)"
HEADER = re.compile(rf"(?m)^[ \t]*(package|import)\s+({IDENT}(?:[ \t]*\.[ \t]*{IDENT})*(?:\.\*)?)")
DECLARATION = re.compile(
    rf"(?m)^(?:(?:internal|public|data|sealed|open|abstract|enum|inline|suspend|const|value)[ \t]+)*"
    rf"(?:class|interface|object|fun|val|var|typealias)[ \t]+(?:[^\s(=]+\.)?({IDENT})"
)
LITERALS = re.compile(
    r'//[^\n]*|/\*|"""[\s\S]*?"""|"(?:\\.|[^"\\\n])*"|'
    r"'(?:\\.|[^'\\\n])*'"
)


BLOCK_MARKER = re.compile(r"/\*|\*/")


def mask_non_code(text, *, keep_literals=False):
    """Preserve line numbers and ignore nested Kotlin block comments."""
    parts = []
    pos = 0
    while match := LITERALS.search(text, pos):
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


def exceptions(file):
    rows = json.loads(file.read_text(encoding="utf-8"))
    if not isinstance(rows, list):
        raise ValueError("Organization exceptions must be an array")
    result = {}
    for row in rows:
        if (not isinstance(row, list) or len(row) != 3
                or not all(isinstance(value, str) and value.strip() for value in row)
                or row[0] not in EXCEPTIONS or not re.fullmatch(EXCEPTIONS[row[0]], row[1])
                or row[1] in result):
            raise ValueError(f"Invalid or duplicate organization exception: {row}")
        result[row[1]] = dict(kind=row[0], reason=row[2])
    return result


def owner(package):
    matches = [(len(prefix), module) for module, prefixes in PREFIXES.items()
               for prefix in prefixes if package == prefix or package.startswith(prefix + ".")]
    return max(matches)[1] if matches else None


def read_source(path, data, enums=None):
    parts = PurePosixPath(path).parts
    directory = next((key for key in MODULES if path.startswith(key + "/")), None)
    module = MODULES[directory][0] if directory else None
    local = parts[len(directory.split("/")):] if directory else parts
    source_set = local[1] if len(local) >= 3 and local[0] == "src" else None
    expected = None
    dotted = []
    if source_set and len(local) >= 4 and local[2] in ("kotlin", "java"):
        expected = ".".join(local[3:-1])
        dotted = [part for part in local[3:-1] if "." in part]
    text = data.decode("utf-8-sig")
    try:
        clean = mask_non_code(text)
    except ValueError as error:
        raise ValueError(f"{path}: {error}") from error
    if enums is not None and organization_layout.standalone_enum(path, clean):
        enums.add(path)
    package = None
    imports = []
    for match in HEADER.finditer(clean):
        name = re.sub(r"[ \t]*\.[ \t]*", ".", match[2]).replace("`", "")
        if match[1] == "package":
            package = name
        else:
            imports.append((name, clean.count("\n", 0, match.start()) + 1))
    test = bool(source_set and re.search("test", source_set, re.I))
    row = dict(path=path, module=module, sourceSet=source_set, test=test,
               package=package, expected=expected)
    if dotted:
        row["dottedDirectories"] = dotted
    return row, imports, sorted(set(DECLARATION.findall(clean)))


def screen_root(package):
    prefix = BASE + ".feature."
    if package.startswith(prefix):
        parts = package[len(prefix):].split(".")
        if "screen" in parts[1:]:
            return "feature/" + parts[0]
    return None


def inventory(root):
    tree = organization_layout.collect(root)
    for required_file in (organization_layout.CONFIG, organization_layout.SETTINGS):
        if tree[0].get(required_file) != "file":
            raise ValueError(f"Missing or unsafe inventory input: {required_file}")
    accepted = exceptions(root / organization_layout.CONFIG)
    enums = set()
    links = {item.split("\t", 1)[1] for item in git(root, "ls-files", "-s", "-z").split("\0")
             if item.startswith("160000 ")}
    required = {key for key in MODULES if key.startswith("modules/")}
    if required - links:
        raise ValueError(f"Missing Git submodules: {sorted(required - links)}")
    excluded = []
    files = []
    imports = {}
    names = defaultdict(list)
    hashes = defaultdict(list)
    packages = set()
    symbols = defaultdict(list)
    screens = defaultdict(list)
    counts = defaultdict(Counter)
    paths = {source.relative_to(root).as_posix(): source for source in sources(root, excluded=excluded)}
    for path, source in sorted(paths.items()):
        data = source.read_bytes()
        row, imports[path], declarations = read_source(path, data, enums)
        files.append(row)
        counts[row["module"] or "<unknown>"][row["sourceSet"] or "<unknown>"] += 1
        names[source.stem].append(path)
        if data.strip():
            hashes[hashlib.sha256(data).hexdigest()].append(path)
        if not row["test"] and row["package"] and row["expected"] is not None:
            packages.add((row["module"], row["package"]))
            for symbol in declarations:
                symbols[row["module"], row["package"] + "." + symbol.strip("`")].append(path)
            if row["module"] == APP and source.stem.endswith("Screen"):
                screens[source.stem].append(path)

    missing = sorted(module for module, _ in MODULES.values() if module not in counts)
    if missing:
        raise ValueError(f"No Kotlin sources for {missing}")
    discrepancies, review = [], []
    roots = Counter()
    for row in files:
        path, module, package = row["path"], row["module"], row["package"]
        stem = PurePosixPath(path).stem
        expected = row["expected"]
        evidence = dict(path=path, package=package, expected=expected, module=module)
        if expected is None or module is None:
            review.append(dict(evidence, rule="UnknownSourceRoot"))
        if package is None:
            discrepancies.append(dict(evidence, rule="MissingPackage"))
        elif "dottedDirectories" in row:
            discrepancies.append(dict(evidence, rule="PackagePathMismatch",
                                      dottedDirectories=row["dottedDirectories"]))
        elif expected is not None and expected != package:
            discrepancies.append(dict(evidence, rule="PackagePathMismatch"))

        for name, line in imports[path]:
            target = owner(name)
            if module and module != APP and target == APP:
                review.append(dict(evidence, rule="AppImport", line=line, imported=name,
                                   related=symbols.get((APP, name), [])))

        if not package or expected is None or not module:
            continue
        if path in accepted and expected == package:
            row["exception"] = accepted.pop(path)
        elif owner(package) != module:
            review.append(dict(evidence, rule="UnexpectedNamespace", prefixes=PREFIXES[module]))
        if row["test"]:
            if (module, package) not in packages and "exception" not in row:
                matches = [dict(imported=name, line=line, paths=symbols[module, name])
                           for name, line in imports[path] if (module, name) in symbols]
                related = sorted({p for match in matches for p in match["paths"]})
                review.append(dict(evidence, rule="NoProductionPackage", related=related, imports=matches))
        elif module == APP and stem.endswith(("Screen", "ViewModel")):
            location = screen_root(package)
            if location:
                roots[location] += 1
            related = screens.get(stem.removesuffix("ViewModel") + "Screen", []) if stem.endswith("ViewModel") else []
            if not location and "exception" not in row:
                review.append(dict(evidence, rule="CheckUiLocation", related=related))
            if related and all(PurePosixPath(p).parent != PurePosixPath(path).parent for p in related):
                review.append(dict(evidence, rule="ViewModelApartFromScreen", related=related))

    for rule, groups in (("IdenticalBytes", hashes), ("SharedFilename", names)):
        for value, paths in sorted(groups.items()):
            if len(paths) > 1:
                review.append(dict(rule=rule, value=value, paths=paths))
    summary = dict(files=len(files), modules=counts, excluded=len(excluded), uiRoots=roots,
                   exceptions=Counter(row["exception"]["kind"] for row in files if "exception" in row),
                   discrepancies=len(discrepancies), review=Counter(item["rule"] for item in review),
                   stale=len(accepted))
    layout = organization_layout.layout(root, tree, MODULES, files, imports, symbols, enums, mask_non_code)
    summary["layout"] = layout["summary"]
    index = architecture(root, links, layout, files, discrepancies, review)
    return dict(architecture=index, layout=layout, summary=summary, files=files,
                discrepancies=discrepancies, review=review,
                stale=accepted, excluded=sorted(p.relative_to(root).as_posix() for p in excluded))


def _validate(path, directory=False):
    try:
        info = path.lstat()
    except FileNotFoundError:
        return
    expected = stat.S_ISDIR if directory else stat.S_ISREG
    if (not expected(info.st_mode) or not directory and info.st_nlink != 1
            or getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT):
        raise ValueError(f"Unsafe report path: {path}")


def run_inventory(root):
    folder = root / "build/maintenance"
    reports = [folder / name for name in ("organization.json", "organization.html")]
    for directory in (folder.parent, folder):
        _validate(directory, directory=True)
        directory.mkdir(exist_ok=True)
    for path in reports:
        _validate(path)
        if path.resolve() != path or subprocess.run(
                ["git", "check-ignore", "-q", "--", path.relative_to(root).as_posix()], cwd=root
        ).returncode:
            raise ValueError(f"Unsafe report path: {path}")
    for path in reports:
        path.unlink(missing_ok=True)
    result = inventory(root)
    outputs = [json.dumps(result, indent=2, sort_keys=True) + "\n",
               organization_report.render(result["architecture"])]
    created = []
    try:
        for path, content in zip(reports, outputs):
            for directory in (folder.parent, folder):
                _validate(directory, directory=True)
            with path.open("x", encoding="utf-8", newline="\n") as stream:
                created.append(path)
                stream.write(content)
    except OSError:
        for path in created:
            _validate(folder.parent, directory=True)
            _validate(folder, directory=True)
            path.unlink(missing_ok=True)
        raise
    print(json.dumps(result["summary"], sort_keys=True), "-", *(p.relative_to(root) for p in reports), flush=True)


if __name__ == "__main__":
    argparse.ArgumentParser(description=__doc__).parse_args()
    try:
        run_inventory(ROOT)
    except (OSError, ValueError, subprocess.CalledProcessError) as error:
        print(f"Organization inventory incomplete: {error}", file=sys.stderr)
        sys.exit(2)
