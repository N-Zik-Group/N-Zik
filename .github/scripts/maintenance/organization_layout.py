"""Repository layout evidence for the read-only Mobile inventory."""

from collections import Counter, defaultdict
import os
from pathlib import PurePosixPath
import re
import stat
import subprocess

from check_maintenance import git


def _output(path):
    parts = path.split("/")[:-1]
    return bool({"build", "generated", ".gradle", ".kotlin"}.intersection(
        parts[:parts.index("src")] if "src" in parts else parts
    ))


def _visible_dirs(repo, candidates):
    if not candidates:
        return []
    data = "".join(path + "/\0" for path in candidates).encode()
    result = subprocess.run(["git", "check-ignore", "-z", "--stdin"], cwd=repo,
                            input=data, stdout=subprocess.PIPE)
    if result.returncode not in (0, 1):
        result.check_returncode()
    ignored = set(result.stdout.decode().split("\0"))
    return [path for path in candidates if path + "/" not in ignored]


def _entries(root, repo, local, directories):
    directory = repo / local
    relative = directory.relative_to(root).as_posix()
    with os.scandir(directory) as entries:
        children = list(entries)
    directories[relative] = dict(directFiles=0, childDirectories=0, totalFiles=0, empty=not children)
    for entry in children:
        if entry.name == ".git":
            continue
        path = entry.name if local == "." else local + "/" + entry.name
        info = entry.stat(follow_symlinks=False)
        if stat.S_ISLNK(info.st_mode) or getattr(info, "st_file_attributes", 0) & stat.FILE_ATTRIBUTE_REPARSE_POINT:
            kind = "link"
        elif stat.S_ISDIR(info.st_mode):
            if _output(path + "/"):
                continue
            kind = "directory"
        else:
            kind = "file" if stat.S_ISREG(info.st_mode) else "special"
        yield path, directory / entry.name, kind


def _check_submodule(target, kind):
    if kind != "directory" or not (target / ".git").exists() or git(target, "rev-parse", "--show-prefix").strip():
        raise ValueError(f"Initialize submodule {target}")


def _check_missing(repo, visible, links):
    if visible:
        missing = min(visible)
        if missing in links:
            raise ValueError(f"Initialize submodule {repo / missing}")
        kind = "Kotlin source" if missing.endswith(".kt") else "inventory input"
        raise ValueError(f"Missing {kind}: {repo / missing}")


def _git_entries(repo):
    links = {item.split("\t", 1)[1] for item in git(repo, "ls-files", "-s", "-z").split("\0")
             if item.startswith("160000 ")}
    visible = set(git(repo, "ls-files", "--cached", "--others", "--exclude-standard",
                      "-z").split("\0")) - {""}
    visible = {p for p in visible if not _output(p)}
    parents = {str(parent) for path in visible for parent in PurePosixPath(path).parents}
    return links, visible, parents


def _walk(root, repo, files, directories):
    links, visible, parents = _git_entries(repo)
    pending = ["."]
    while pending:
        candidates = []
        while pending:
            local = pending.pop()
            for path, target, kind in _entries(root, repo, local, directories):
                if path in links:
                    _check_submodule(target, kind)
                    visible.remove(path)
                    _walk(root, target, files, directories)
                elif kind == "directory":
                    (pending if path in parents else candidates).append(path)
                elif path in visible:
                    if kind == "link" and path.endswith(".kt"):
                        raise ValueError(f"Unexpected source symlink: {target}")
                    if kind == "special":
                        raise ValueError(f"Unexpected file type: {target}")
                    visible.remove(path)
                    files[target.relative_to(root).as_posix()] = kind
        pending = _visible_dirs(repo, candidates)
    _check_missing(repo, visible, links)


def collect(root):
    """Check all ancestors before reading configuration or Kotlin sources."""
    files, directories = {}, {}
    _walk(root, root, files, directories)
    for path in files:
        parent = str(PurePosixPath(path).parent)
        directories[parent]["directFiles"] += 1
        directories[parent]["totalFiles"] += 1
    for path in sorted(directories, reverse=True):
        if path != ".":
            parent = directories[str(PurePosixPath(path).parent)]
            parent["childDirectories"] += 1
            parent["totalFiles"] += directories[path]["totalFiles"]
    return files, directories


ROOT_FILES = {
    "AGENTS.md", "CODE_OF_CONDUCT.md", "CONTRIBUTING.md", "LICENSE", "README.md",
    "SECURITY.md", "build.gradle.kts", "build.properties", "crowdin.yml", "gradle.properties",
    "gradlew", "gradlew.bat", "opencode.json", "privacy.md", "settings.gradle.kts", "terms.md",
}
BUCKETS = {"utils", "util", "helpers", "misc", "common", "enums", "models", "extensions"}


def _scope(path, modules):
    for directory, (module, _) in modules.items():
        if path == directory or path.startswith(directory + "/"):
            return module, path[len(directory):].lstrip("/")
    return "root", path


def _location(local):
    parts = local.split("/")
    if local in ROOT_FILES or local in {"", ".", "src", "modules", "extensions", "rules"}:
        return "conventional"
    if "/" not in local and local.endswith((".gradle", ".gradle.kts", "-rules.pro")):
        return "tooling"
    if parts[0].startswith(".") or parts[0] == "gradle":
        return "tooling"
    if parts[0] in {"assets", "schemas", "fastlane", "Updater", "docs"}:
        return "protected"
    if parts[0] == "src":
        if len(parts) <= 3:
            return "sourceRoot"
        if parts[2] not in {"kotlin", "java"}:
            return "protected"
        return "package"
    return "other"


def _normalize(name):
    return re.sub(r"[-_. ]", "", name.casefold())


# Android resolves these class names before the Compose saver runs.
SAVED_ENUM_PATHS = {
    "ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/data/settings/options/Countries.kt",
    "ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/data/recommendations/options/PlayEventsType.kt",
    "ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/core/options/SortOrder.kt",
}

CONVENTIONAL = {"app.n_zik.android." + name for name in ("utils", "playback.utils")}


def _directory_location(path, stats, modules, accepted):
    module, local = _scope(path, modules)
    location = _location(local)
    stats.update(module=module, location=location)
    if accepted[path] and accepted[path] == stats["totalFiles"]:
        stats["location"] = "accepted"
        return None
    if location not in {"package", "other"}:
        return None
    parts = local.split("/")
    if location == "package":
        parts = parts[3:]
        package = ".".join(parts)
        if any(prefix.startswith(package + ".") or prefix == package
               for directory, (_, prefixes) in modules.items()
               if path.startswith(directory + "/") for prefix in prefixes):
            stats["location"] = "namespace"
            return None
    scope = "/".join(local.split("/")[:3]) if location == "package" else "other"
    return dict(path=path, module=module, scope=scope), parts


def _directory_findings(evidence, stats, parts):
    if stats["empty"]:
        yield dict(evidence, rule="EmptyDirectory", reason="No physical entries")
    if stats["directFiles"] >= 30:
        yield dict(evidence, rule="DenseDirectory", reason="At least 30 direct files")
    if evidence["module"] == ":ComposeN-Zik" and ".".join(parts) in CONVENTIONAL:
        stats["location"] = "conventional"
        return
    if stats["directFiles"] == 1 and not stats["childDirectories"]:
        yield dict(evidence, rule="Singleton", reason="One direct file and no visible directories")
    name = parts[-1]
    if stats["location"] == "package" and name != name.lower():
        yield dict(evidence, rule="PackageCase", reason="Uppercase package segment")
    if name.casefold() in BUCKETS:
        yield dict(evidence, rule="GenericBucket", reason="Generic role name without feature")


def _related_directories(variants, parallel):
    for (scope, key), paths in sorted(variants.items()):
        if len({p.split("/")[-1] for p in paths}) > 1:
            yield dict(rule="NameVariant", module=scope[0], scope=scope[1], paths=paths,
                       reason="Different spellings normalize to " + key)
    covered = {frozenset(str(PurePosixPath(p).parent) for p in paths)
               for paths in parallel.values() if len(paths) > 1}
    for (scope, key), paths in sorted(parallel.items()):
        parents = {str(PurePosixPath(p).parent) for p in paths}
        if len(parents) > 1 and frozenset(paths) not in covered:
            yield dict(rule="ParallelTrees", module=scope[0], scope=scope[1], paths=paths,
                       reason="Shared two-segment suffix " + key)


def _directory_review(directories, modules, rows):
    accepted = Counter(str(parent) for row in rows if row.get("exception")
                       for parent in PurePosixPath(row["path"]).parents)
    variants, parallel = defaultdict(list), defaultdict(list)
    for path, stats in sorted(directories.items()):
        location = _directory_location(path, stats, modules, accepted)
        if location is None:
            continue
        evidence, parts = location
        yield from _directory_findings(evidence, stats, parts)
        if stats["location"] == "conventional" or not stats["totalFiles"]:
            continue
        scope = evidence["module"], evidence["scope"]
        variants[scope, _normalize(parts[-1])].append(path)
        if len(parts) >= 2:
            parallel[scope, "/".join(map(_normalize, parts[-2:]))].append(path)
    yield from _related_directories(variants, parallel)


SCREEN_ROOTS = ("components/ui/screens", "ui/screens")
TEST_TREES = {
    ("components/navigation", "legacyoffmain/components/navigation", "legacyoffmain/ui/components/navigation"),
    ("components/navigation/header", "legacyoffmain/ui/components/navigation/header"),
    ("components/navigation/nav", "legacyoffmain/components/navigation/nav"),
    ("components/ui/screens/settings", "legacyoffmain/ui/screens/settings"),
    ("legacyoffmain/ui/components", "ui/components"),
    ("components/ui/screens", "legacyoffmain/ui/screens", "ui/screens"),
}
LEGACY_TESTS = {
    "legacyoffmain/components/navigation/nav/HorizontalNavigationBarReactivityTest.kt",
    "legacyoffmain/components/navigation/nav/HorizontalNavigationBarSurfaceRenderingTest.kt",
    "legacyoffmain/ui/components/navigation/header/BurgerMenuAssemblyTest.kt",
    "legacyoffmain/ui/screens/settings/AboutCleanWiringTest.kt",
    "legacyoffmain/ui/screens/settings/BurgerMenuDeepLinkMappingTest.kt",
    "legacyoffmain/ui/screens/settings/BurgerMenuFocusScrollTest.kt",
    "legacyoffmain/ui/screens/settings/RewindMasterToggleSettingsTest.kt",
}


def _reviewed_children(base, roots, files):
    seen_names = set()
    children = defaultdict(set)
    for root in roots:
        prefix = base + root + "/"
        members = {path[len(prefix):] for path in files if path.startswith(prefix)}
        if root.startswith("legacyoffmain/"):
            expected = {p for p in LEGACY_TESTS if p.startswith(root + "/")}
            if {root + "/" + member for member in members} != expected:
                return None
        names = {p.rsplit("/", 1)[-1].casefold() for p in members if p.endswith((".kt", ".java"))}
        if seen_names.intersection(names):
            return None
        seen_names.update(names)
        for member in members:
            child, separator, _ = member.partition("/")
            if separator:
                children[_normalize(child)].add(root + "/" + child)

    return children


def _known_reason(item, files):
    if item["rule"] != "ParallelTrees" or item["module"] != ":ComposeN-Zik":
        return None
    scope = item["scope"]
    base = f"ComposeN-Zik/{scope}/app/n_zik/android/"
    roots = tuple(path.removeprefix(base) for path in item["paths"] if path.startswith(base))
    if len(roots) != len(item["paths"]):
        return None
    if scope == "src/androidMain/kotlin" and roots == SCREEN_ROOTS:
        reason = "Production screen domains and source names are disjoint"
    elif scope == "src/test/kotlin" and roots in TEST_TREES:
        reason = "Reviewed legacyoffmain test locations and their parent trees"
    else:
        return None

    children = _reviewed_children(base, roots, files)
    if children is None:
        return None
    # Parent leads can survive child deduplication when only some roots overlap.
    for paths in children.values():
        owners = {path.rsplit("/", 1)[0] for path in paths}
        if len(owners) > 1 and tuple(sorted(paths)) not in TEST_TREES:
            return None
    return reason


def standalone_enum(path, clean):
    """Match one file-named enum at top level in masked Kotlin."""
    if "enum" not in clean:
        return False
    depth = 0
    declarations = []
    pattern = r"[{}()]|\b(?:enum\s+class\s+(\w+)|class|interface|object|fun|val|var|typealias)\b"
    for token in re.finditer(pattern, clean):
        if token[0] in ("{", "("):
            depth += 1
        elif token[0] in ("}", ")"):
            depth -= 1
        elif depth == 0:
            declarations.append(token[1])
    return declarations == [PurePosixPath(path).stem]


def _test_counterparts(row, stem, evidence, production):
    counterparts = production.get((row["module"], re.sub(r"Tests?$", "", stem)), [])
    if stem.endswith(("Test", "Tests")) and counterparts and all(
            other["package"] != row["package"] for other in counterparts):
        yield dict(evidence, rule="TestCounterpart", reason="Same stem in another production package",
                   related=[other["path"] for other in counterparts])


def _production_findings(row, source, evidence, related, enums, features):
    module, path = row["module"], row["path"]
    stem, parent = source.stem, source.parent
    if (module == ":ComposeN-Zik" and parent.parts[-3:] == ("app", "n_zik", "android")
            and stem not in {"MainActivity", "MainApplication"}):
        yield dict(evidence, rule="RootPackageFile", related=related,
                   reason="Production file at app package root outside lifecycle entry points")
    if "quickpicks" in parent.parts and "Home" in stem:
        yield dict(evidence, rule="LegacyHome", reason="Home filename under quickpicks")
    if module == ":ComposeN-Zik":
        if path in enums and parent.name != "options":
            yield dict(evidence, rule="EnumLocation", related=related,
                       reason="Standalone enum outside domain options")
        if row["expected"] in CONVENTIONAL:
            return
    if parent.name in BUCKETS and stem.endswith(("Utils", "Helper", "Extensions")):
        yield dict(evidence, rule="GenericRole", related=related,
                   reason="Utility in a generic package")
    feature = re.match(r"[A-Z][a-z]+(?=[A-Z])", stem)
    if feature:
        features[module, row["sourceSet"], feature[0]].append(path)


def _split_features(features):
    for (module, scope, feature), paths in sorted(features.items()):
        folders = {str(PurePosixPath(p).parent) for p in paths}
        if len(folders) > 1 and any(p.split("/")[-1].casefold() == feature.casefold() for p in folders):
            yield dict(rule="SplitFeature", module=module, scope=scope, paths=paths,
                       reason=f"Shared {feature} prefix and matching directory across packages")


def _source_review(rows, imports, symbols, enums):
    production, features = defaultdict(list), defaultdict(list)
    for row in rows:
        if not row["test"]:
            production[row["module"], PurePosixPath(row["path"]).stem].append(row)
    for row in rows:
        module, path = row["module"], row["path"]
        if not module or row.get("exception") or not row["expected"]:
            continue
        source = PurePosixPath(path)
        evidence = dict(path=path, module=module, scope=row["sourceSet"])
        related = sorted({p for name, _ in imports[path] for p in symbols.get((module, name), [])})
        if row["test"]:
            yield from _test_counterparts(row, source.stem, evidence, production)
        else:
            yield from _production_findings(row, source, evidence, related, enums, features)
    yield from _split_features(features)


SETTINGS = "settings.gradle.kts"
CONFIG = ".github/maintenance/organization.json"


def _project_review(root, files, modules, mask_non_code):
    expected = {module: directory for directory, (module, _) in modules.items()}
    settings = mask_non_code((root / SETTINGS).read_text(encoding="utf-8-sig"), keep_literals=True)
    groups = re.findall(r"(?m)^\s*include\s*\(([^()]*)\)", settings)
    included = {name for group in groups for name in re.findall(r'"(:[\w:-]+)"', group)}
    mapped = dict(re.findall(
        r'(?m)^\s*project\s*\(\s*"([^"]+)"\s*\)\s*\.projectDir\s*=\s*file\s*\(\s*"([^"]+)"\s*\)', settings
    ))
    for module in sorted(included | expected.keys()):
        actual = mapped.get(module, module.lstrip(":")) if module in included else None
        if expected.get(module) != actual:
            yield dict(rule="ModuleMapping", path=SETTINGS, module=module, expected=expected.get(module),
                       actual=actual, reason="Literal Gradle mapping differs from Kotlin inventory")
    for path, kind in sorted(files.items()):
        if kind != "file" or path.startswith("modules/") or not (
                path.endswith(".gradle.kts") or path in {".gitignore", "crowdin.yml"}
                or path.startswith(".github/workflows/") and path.endswith((".yml", ".yaml"))):
            continue
        content = (root / path).read_text(encoding="utf-8-sig")
        if path.endswith(".gradle.kts"):
            content = mask_non_code(content, keep_literals=True)
        for line, text in enumerate(content.splitlines(), 1):
            if text.lstrip().startswith(("#", "//")):
                continue
            for match in re.finditer(r'project\s*\(\s*"(:[\w:-]+)"\s*\)|(?<![\w-])(?:composeApp/|:innertube:)', text):
                if match[1] not in expected:
                    yield dict(rule="OldProjectPath", path=path, line=line, value=match[0],
                               reason="Literal project reference outside the module map")


def layout(root, tree, modules, rows, imports, symbols, enums, mask_non_code):
    """Keep broad review leads independent of existing Kotlin diagnostics."""
    files, directories = tree
    review, known = [], []
    for item in _directory_review(directories, modules, rows):
        reason = _known_reason(item, files)
        if reason:
            known.append(dict(item, knownReason=reason))
        else:
            review.append(item)
    review.extend(_source_review(rows, imports, symbols, enums))
    review.extend(_project_review(root, files, modules, mask_non_code))
    entries = []
    for path, kind in sorted(files.items()):
        module, local = _scope(path, modules)
        location = _location(local)
        entries.append(dict(path=path, kind=kind, module=module, location=location))
        if "/" not in local and location == "other":
            review.append(dict(rule="LooseFile", path=path, module=module,
                               reason="Unrecognized repository or module root file"))
    summary = dict(files=len(files), directories=len(directories),
                   empty=sum(d["empty"] for d in directories.values()),
                   known=Counter(item["rule"] for item in known),
                   review=Counter(item["rule"] for item in review))
    return dict(files=entries, directories=directories, review=review, known=known, summary=summary)
