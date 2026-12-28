"""Index the existing inventory without re-reading working files."""

from collections import Counter, defaultdict
from pathlib import PurePosixPath

from check_maintenance import git


ACTIONS = {
    "merge": {"ParallelTrees", "IdenticalBytes", "SplitFeature"},
    "rename": {"NameVariant", "PackageCase", "LegacyHome", "SharedFilename"},
    "move": {"RootPackageFile", "GenericRole", "EnumLocation", "TestCounterpart",
             "LooseFile", "CheckUiLocation", "ViewModelApartFromScreen", "PackagePathMismatch"},
    "delete": {"EmptyDirectory"},
}
PROTECTED = {
    "ComposeN-Zik/src/androidMain/localization": "Gradle localization input and Crowdin mapping",
    "crowdin.yml": "Crowdin configuration",
    "Updater": "Published updater history",
    "fastlane": "Store listings and release metadata",
}


def _boundaries(root, links):
    pending = sorted(links)
    while pending:
        path = pending.pop()
        yield path
        for entry in git(root / path, "ls-files", "-s", "-z").split("\0"):
            if entry.startswith("160000 "):
                pending.append(path + "/" + entry.split("\t", 1)[1])


def _preserve(path, node, exceptions):
    for base, reason in PROTECTED.items():
        if path == base or path.startswith(base + "/"):
            return reason
    if path in exceptions:
        return exceptions[path]["reason"]
    if node["location"] == "accepted":
        return "Contains only accepted files"
    if node["location"] == "protected":
        return "Reserved resource, schema, asset or documentation location"
    if node["kind"] == "link":
        return "Link target outside analysis"
    return None


def _index_nodes(layout, boundaries, exceptions):
    nodes = {}
    modules = defaultdict(Counter)
    repositories = defaultdict(Counter)
    directories = sorted(layout["directories"], key=lambda p: (p != ".", p))
    for path in directories:
        stats = layout["directories"][path]
        nodes[path] = dict(stats, kind="directory", children=[], totalDirectories=0,
                           mixed=bool(stats["directFiles"] and stats["childDirectories"]))
    for row in layout["files"]:
        nodes[row["path"]] = dict(row)

    for path, node in nodes.items():
        parent = str(PurePosixPath(path).parent) if path != "." else None
        if parent:
            nodes[parent]["children"].append(path)
        repo = path if path in boundaries or not parent else nodes[parent]["repository"]
        bucket = "directories" if node["kind"] == "directory" else "files"
        for counts in (modules[node["module"]], repositories[repo]):
            counts[bucket] += 1
            counts.setdefault("files", 0)
        node.update(parent=parent, repository=repo, submodule=path in boundaries,
                    preserve=_preserve(path, node, exceptions), known=[], evidence=[], actions=[])

    return nodes, directories, modules, repositories


def _index_context(nodes, directories, known):
    for path in reversed(directories):
        node = nodes[path]
        if node["parent"]:
            nodes[node["parent"]]["totalDirectories"] += 1 + node["totalDirectories"]
    for number, item in enumerate(known):
        for path in item["paths"]:
            nodes[path]["known"].append(number)


def _eligible_finding(nodes, item):
    paths = item["paths"] if "paths" in item else [item["path"]]
    eligible = [p for p in paths if p in nodes and not nodes[p]["preserve"]]
    if item["rule"] in {"SharedFilename", "IdenticalBytes"} and eligible and len(eligible) < len(paths):
        item = dict(item, protectedContext=[p for p in paths if p in nodes and nodes[p]["preserve"]])
    elif len(eligible) < min(2, len(paths)):
        return None
    return item, eligible


def _index_findings(nodes, items):
    findings = []
    for item in items:
        result = _eligible_finding(nodes, item)
        if result is None:
            continue
        item, eligible = result
        action = next((name for name, rules in ACTIONS.items() if item["rule"] in rules), "inspect")
        for path in eligible:
            node = nodes[path]
            node["evidence"].append(len(findings))
            if action not in node["actions"]:
                node["actions"].append(action)
        findings.append(dict(item, action=action, paths=eligible))

    return findings


def architecture(root, links, layout, files, discrepancies, review):
    """Build a flat adjacency index so JSON nesting is independent of path depth."""
    boundaries = set(_boundaries(root, links))
    exceptions = {row["path"]: row["exception"] for row in files if "exception" in row}
    nodes, directories, modules, repositories = _index_nodes(layout, boundaries, exceptions)
    _index_context(nodes, directories, layout["known"])
    findings = _index_findings(nodes, [*layout["review"], *discrepancies, *review])
    for node in nodes.values():
        node["decision"] = ("preserve" if node["preserve"] else "review" if node["actions"]
                            else "known" if node["known"] else "ordinary")

    def rank(flag, metric):
        return sorted((p for p in layout["directories"] if nodes[p][flag]),
                      key=lambda p: (-nodes[p][metric], p))

    return dict(nodes=nodes, modules=modules, repositories=repositories, findings=findings, known=layout["known"],
                mixed=rank("mixed", "directFiles"), wide=rank("childDirectories", "childDirectories"))
