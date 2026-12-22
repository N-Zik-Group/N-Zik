"""Offline tree viewer for the organization inventory."""

import json


def render(index):
    """Keep arbitrary paths and evidence out of executable markup."""
    data = json.dumps(index, sort_keys=True, separators=(",", ":")).replace("<", "\\u003c")
    return PAGE.replace("@DATA@", data)


PAGE = """<!doctype html>
<html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>N-Zik Mobile | Repository map</title>
<style>
body{margin:0 auto;max-width:90rem;font:16px/1.5 system-ui;color:#192f3c;background:#f6f9fc}
header,main,form{padding:1rem 2vw}h1,p{margin:.35rem 0}h1{font-size:1.55rem}
form{position:sticky;top:0;background:#163246;color:white;display:flex;flex-wrap:wrap;gap:.6rem;align-items:center}
input,select,button{font:inherit;padding:.45rem;border:1px solid #93aebb;border-radius:.35rem;max-width:100%}
button,summary{cursor:pointer}details>details,article{margin-left:1rem;border-left:1px solid #bdd2dd}
summary,span{white-space:pre-wrap}.peers small{overflow-wrap:anywhere;padding-left:1rem}
summary,article{padding:.35rem .65rem;overflow-wrap:anywhere;border-bottom:1px solid #dae5eb}
summary:hover,article:hover{background:#e5eff8}small{display:block;color:#475c69;white-space:pre-wrap}
b{font-size:.84rem;margin-left:.7rem;color:#395868}.review{color:#963808}.preserve,.known{color:#006550}
</style>
<header>
<h1>N-Zik Mobile / Repository map</h1>
<h2 id="queue"></h2>
<div id="pending"></div>
<details id="outdated"><summary>Outdated decisions</summary><div id="obsolete"></div></details>
<p id="totals"></p>
<p>Expand folders to compare direct files and folders with recursive totals.
Mixed folders have both. Width counts immediate folders. Neither implies a defect.</p>
<p><b class="review">Review</b> Check the evidence before changing anything.
<b class="preserve">Preserve</b> Protected or accepted.
<b>Known</b> Reviewed decision. Choose known to read the reasons. <b>Ordinary</b> No finding.
Static references cannot prove dead code.</p>
<details><summary>Module and Git repository totals</summary><div id="owners"></div></details>
</header>
<form id="filters">
<input id="query" type="search" placeholder="Search any path" aria-label="Path">
<select id="decision" aria-label="Decision">
<option value="">All decisions</option><option>review</option><option>preserve</option>
<option>known</option><option>ordinary</option>
</select>
<select id="action" aria-label="Review action">
<option value="">All review actions</option><option>move</option><option>rename</option>
<option>merge</option><option>delete</option><option>inspect</option>
</select>
<select id="shape" aria-label="Structure">
<option value="">All entries</option><option>mixed</option><option>submodule</option><option>empty</option>
</select>
<button type="reset">Restore</button>
<output id="count" aria-live="polite"></output>
</form>
<main>
<label>Limit to folder <select id="jump" form="filters"><option value="">All folders</option></select></label>
<section id="tree"></section>
</main>
<script id="data" type="application/json">@DATA@</script>
<script>
"use strict";
const get = id => document.getElementById(id);
const index = JSON.parse(get("data").textContent);
const {nodes, findings} = index;
const rows = new Map();
function add(parent, tag, text, style="") {
    const element = document.createElement(tag);
    element.textContent = text;
    element.className = style;
    parent.append(element);
    return element;
}
get("queue").textContent = findings.length + " to review · " +
    (index.reviewedCount ?? 0) + " justified";
for (const f of findings) {
    const group = add(get("pending"), "details", "");
    add(group, "summary", f.rule + " · " + f.paths[0], "review");
    add(group, "small", f.reason || f.value || f.action);
    for (const p of f.paths.slice(1)) add(group, "small", p);
}
get("outdated").hidden = !index.staleDecisions?.length;
for (const item of index.staleDecisions || []) add(get("obsolete"), "small", item.rule + " · " + item.path);
const totals = n => n.totalFiles + " files / " + n.totalDirectories + " folders";
get("totals").textContent = totals(nodes["."]) + " below root · " + index.mixed.length + " mixed folders";
for (const key of ["modules","repositories"]) {
    for (const [name,n] of Object.entries(index[key])) {
        add(get("owners"), "small", key + " / " + name + " · " + n.files + " files · " + n.directories + " folders");
    }
}
for (const key of ["mixed","wide"]) {
    const group = add(get("jump"), "optgroup", "");
    group.label = key === "mixed" ? "Mixed by direct files" : "Width by direct folders";
    for (const path of index[key]) {
        const n = nodes[path];
        add(group, "option", (key === "mixed" ? n.directFiles : n.childDirectories) + " · " + path).value = path;
    }
}
const pending = ["."];
while (pending.length) {
    const path = pending.pop(), n = nodes[path], folder = n.kind === "directory";
    const row = add(rows.get(n.parent) || get("tree"), folder ? "details" : "article", "");
    rows.set(path,row);
    const label = folder ? add(row,"summary",path) : add(row,"span",path);
    add(label,"b",n.decision,n.decision);
    let meta = [n.module,n.location,n.kind];
    if (folder) {
        row.open = path === ".";
        for (let i=n.children.length-1;i>=0;i--) pending.push(n.children[i]);
        meta.push(n.directFiles + " files / " + n.childDirectories + " folders directly",totals(n) + " below");
        for (const key of ["mixed","empty","submodule"]) if (n[key]) meta.push(key);
    }
    add(label,"small",meta.join(" · "));
    if (n.preserve) add(label,"small",n.preserve);
    for (const id of n.known) {
        const f = index.known[id];
        add(label,"small","Known: " + f.rule + " · " + f.knownReason, "known");
        showRelated(row, path, f);
    }
    for (const id of n.evidence) {
        const f = findings[id];
        const detail = [f.reason,f.line && "line " + f.line,f.value,f.imported,
            f.package && "package " + f.package,f.expected && "expected " + f.expected,
            f.actual && "actual " + f.actual].filter(Boolean);
        add(label,"small",["Review " + f.action, f.rule, ...detail].join(" · "),"review");
        showRelated(row, path, f);
    }
}
function showRelated(row, path, f) {
    const protectedPaths = new Set(f.protectedContext || []);
    const paths = new Set([...f.paths, ...(f.related || []), ...protectedPaths]);
    for (const entry of f.imports || []) for (const p of entry.paths) paths.add(p);
    paths.delete(path);
    if (!paths.size) return;
    const peers = add(row, "details", "", "peers");
    add(peers, "summary", f.rule + " · " + paths.size + " related paths");
    peers.ontoggle = () => {
        if (!peers.open) return;
        peers.ontoggle = null;
        for (const p of paths) {
            add(peers, "small", protectedPaths.has(p) ? "Protected context only: " + p : p);
            for (const entry of f.imports || []) {
                if (entry.paths.includes(p)) add(peers, "small", "Line " + entry.line + " · import " + entry.imported);
            }
        }
    };
}
let saved;
function filter() {
    const query = get("query").value.toLowerCase(), decision = get("decision").value;
    const action = get("action").value, shape = get("shape").value;
    const folder = get("jump").value;
    const scoped = folder && folder !== ".";
    const active = query || decision || action || shape || scoped;
    const visible = new Set(), expanded = new Set();
    let matches = 0;
    if (active && !saved) saved = new Set([...rows.keys()].filter(p => rows.get(p).open));
    for (const [path,row] of rows) {
        const n = nodes[path];
        if ((scoped && path !== folder && !path.startsWith(folder + "/")) ||
            !path.toLowerCase().includes(query) || (decision && decision !== n.decision &&
            !(decision === "known" && n.known.length)) || (action && !n.actions.includes(action)) ||
            (shape && !n[shape])) continue;
        matches++;
        visible.add(path);
        for (let p = n.parent; p && !expanded.has(p); p = nodes[p].parent) expanded.add(p);
    }
    for (const [path,row] of rows) {
        row.hidden = !visible.has(path) && !expanded.has(path);
        if (nodes[path].children) row.open = active ? expanded.has(path) : saved ? saved.has(path) : row.open;
    }
    if (!active) saved = null;
    get("count").textContent = matches + " matches";
}
get("filters").oninput = filter;
get("filters").onsubmit = event => event.preventDefault();
get("filters").onreset = () => setTimeout(filter, 0);
get("jump").onchange = filter;
filter();
</script></html>
"""
