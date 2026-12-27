"""Offline browser with an inert copy of the complete JSON snapshot."""

import json


def render(report):
    data = json.dumps(report, allow_nan=False, sort_keys=True, separators=(",", ":")).replace("<", "\\u003c")
    return PAGE.replace("@DATA@", data)


PAGE = """<!doctype html>
<html lang="en"><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>N-Zik / Optimization inventory</title>
<style>
body{font:16px/1.5 system-ui;color:#193347;background:#f4f7fa;margin:auto;max-width:84rem;padding:1rem}
h1{font-size:1.55rem;margin:0}h2{font-size:1.2rem}small{color:#435d71}
header,article,details{padding:.75rem 1rem;margin:.5rem 0;background:white;border-radius:.45rem}
article{border-left:4px solid #337880;overflow-wrap:anywhere}article.high{border-color:#b95623}
form{display:flex;gap:.45rem;flex-wrap:wrap;background:#193347;padding:.8rem;border-radius:.45rem}
input,select,button{padding:.45rem;font:inherit;max-width:100%;border:0;border-radius:.25rem}
button,summary{cursor:pointer}pre{white-space:pre-wrap;overflow-wrap:anywhere}
p{margin:.4rem 0}code{display:block;font-size:.88rem;margin:.4rem 0}
</style>
<header><h1>N-Zik / Optimization inventory</h1><p id="overview"></p>
<small>Static leads only. High priority indicates what to measure first. A resolved match disappeared
from this snapshot. No performance improvement is implied.</small></header>
<section id="context"></section>
<form id="filters"><input type="search" aria-label="Search" placeholder="Search evidence">
<button type="reset">Reset</button></form>
<h2 id="count" aria-live="polite"></h2><section id="rows"></section>
<button id="more">Show more</button>
<script type="application/json" id="snapshot">@DATA@</script>
<script>
"use strict";
const byId=id=>document.getElementById(id);
const data=JSON.parse(byId("snapshot").textContent), stats=data.summary;
function element(parent,tag,text){
  const node=document.createElement(tag);
  node.textContent=text;
  parent.append(node);
  return node;
}
byId("overview").textContent=stats.production+" production files / "+stats.tests+" tests / "+
  stats.excluded+" excluded / "+(stats.status.fix||0)+" to fix / "+
  (stats.status.measure||0)+" to measure / "+(stats.status.pending||0)+" to review / "+
  (stats.status.justified||0)+" justified / Measurements: "+data.metrics.status;
for(const [label,isTest] of [["Production",false],["Tests",true]]){
  const counts={pending:0,measure:0,fix:0,justified:0};
  for(const g of data.groups)if(g.locations[0].test===isTest)counts[g.status]++;
  element(byId("overview"),"div",label+" / "+counts.fix+" to fix / "+counts.pending+" to review / "+
    counts.measure+" to measure / "+counts.justified+" justified");
}
function panel(title,content){
  const box=element(byId("context"),"details","");
  element(box,"summary",title);
  element(box,"pre",JSON.stringify(content,null,2));
}
panel("Coverage and revisions",{summary:stats,revisions:data.revisions,excluded:data.excluded});
panel("Measurements and gaps ("+data.metrics.gaps.length+")",data.metrics);
panel("Stale decisions ("+stats.stale+")",data.stale);
panel("Resolved evidence ("+stats.resolved+")",data.resolved);
const form=byId("filters"), search=form.querySelector("input");
function filter(label,choices){
  const select=document.createElement("select");
  select.setAttribute("aria-label",label);
  select.add(new Option(label,""));
  for(const name of choices)select.add(new Option(name,name));
  form.insertBefore(select,form.querySelector("button"));
  return select;
}
const category=filter("All categories",[...new Set(data.groups.map(g=>g.category))].sort());
const moduleFilter=filter("All modules",Object.keys(stats.modules));
const scope=filter("All sources",["production","test"]);
const priority=filter("All priorities",["high","normal","test"]);
const statusFilter=filter("All reviews",["fix","pending","measure","justified"]);
const change=filter("All changes",["new","continuing"]);
const initial=stats.status.fix?1:stats.status.pending?2:stats.status.measure?3:0;
statusFilter.options[initial].defaultSelected=true;
const rows=byId("rows"), more=byId("more");
const searchText=data.groups.map(g=>JSON.stringify(g).toLowerCase());
let visible=[],shown=0;
function append(){
  for(const g of visible.slice(shown,shown+80)){
    const card=element(rows,"article","");
    card.className=g.priority;
    element(card,"small",[g.priority,g.category,g.status,g.change].join(" / "));
    element(card,"strong",g.rule+" | "+g.pattern);
    element(card,"p",g.trigger+". "+g.verify);
    if(g.reason)element(card,"p",({fix:"To fix",measure:"To measure",justified:"Justified"}[g.status])+": "+g.reason);
    for(const site of g.locations)element(card,"code",site.module+" / "+site.sourceSet+" / "+
      site.path+":"+site.line+" · "+site.owner);
    element(card,"small","Fingerprint "+g.fingerprint);
    shown++;
  }
  more.hidden=shown>=visible.length;
  byId("count").textContent=shown+" of "+visible.length+" matching groups";
}
function refresh(){
  const q=search.value.toLowerCase().trim();
  visible=data.groups.filter((g,index)=>
    (!statusFilter.value||g.status===statusFilter.value)&&(!category.value||g.category===category.value)&&
    (!priority.value||g.priority===priority.value)&&(!change.value||g.change===change.value)&&g.locations.some(s=>
      (!scope.value||s.test===(scope.value==="test"))&&(!moduleFilter.value||s.module===moduleFilter.value))&&
    (!q||searchText[index].includes(q)));
  rows.replaceChildren();
  shown=0;
  append();
}
form.oninput=refresh;
form.onreset=()=>setTimeout(refresh,0);
form.onsubmit=e=>e.preventDefault();
more.onclick=append;
refresh();
</script></html>
"""
