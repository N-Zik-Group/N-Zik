"""Exercise lexical probes, snapshot identity, safety and Git coverage."""

from html.parser import HTMLParser
import json
from pathlib import Path
import shutil
import subprocess
import sys
import unittest
from unittest.mock import patch

import test_organization

with patch.object(sys, "path", [str(Path(__file__).resolve().parents[2] / "scripts" / "maintenance"), *sys.path]):
    import check_optimization as scanner
    import optimization_duplicates as duplicates
    import optimization_report
    import optimization_review as review
    import optimization_rules as rules


class ReportScripts(HTMLParser):
    def __init__(self):
        super().__init__()
        self.bodies = {}
        self.current = None

    def handle_starttag(self, tag, attrs):
        if tag != "script":
            return
        attributes = dict(attrs)
        if not attrs:
            kind = "executable"
        elif len(attrs) == 2 and attributes == {"id": "snapshot", "type": "application/json"}:
            kind = "snapshot"
        else:
            raise ValueError("Unexpected report script")
        if kind in self.bodies:
            raise ValueError(f"Duplicate {kind} script")
        self.current = kind
        self.bodies[kind] = []

    def handle_data(self, data):
        if self.current is not None:
            self.bodies[self.current].append(data)

    def handle_endtag(self, tag):
        if tag == "script":
            if self.current is None or not "".join(self.bodies[self.current]).strip():
                raise ValueError("Unmatched or empty report script")
            self.current = None


def report_scripts(page):
    parser = ReportScripts()
    parser.feed(page)
    parser.close()
    if parser.current is not None or tuple(parser.bodies) != ("snapshot", "executable"):
        raise ValueError("Expected a complete snapshot before the executable script")
    return "".join(parser.bodies["snapshot"]), "".join(parser.bodies["executable"])


def scan(text, path="A.kt", test=False, index=None):
    code = duplicates.Kotlin(text)

    def location(i, owner):
        return dict(path=path, test=test, token=i, line=code.line[i], owner=owner)

    if index is None:
        index = duplicates.Index()
    index.scan(code, location)
    return list(rules.scan(code, path, location)) + list(index.findings())


CASES = {
    "compose-work": ("rows.sorted()", "remember { rows.sorted() }"),
    "effect-key": ("LaunchedEffect(Any()) {}", "LaunchedEffect(id) {}"),
    "collectors": ("f.collect {}; f.collect {}", "f.collect {}; g.collect {}"),
    "list-key": ("LazyColumn { items(rows) {} }", "LazyColumn { items(rows, key = { it.id }) {} }"),
    "animation": ("rememberInfiniteTransition()", "animateColorAsState(color)"),
    "artwork": ("AsyncImage(model)", "Image(bitmap)"),
    "refresh": ("adapter.notifyDataSetChanged()", "adapter.notifyItemChanged(0)"),
    "allocations": ("a.map { it }.toList()", "a.map { it }; b.toList()"),
    "nested-scan": ("rows.map { b.find { it } }", "rows.map { it }; b.find { it }"),
    "cache": ("val cache = mutableMapOf<Int, Int>()", "val cache = LruCache(3)"),
    "listener": ("player.addListener(a)", "player.removeListener(a)"),
    "scope": ("CoroutineScope(job)", "viewModelScope.launch {}"),
    "blocking": ("file.readText()", "file.name"),
    "room-repeat": ("songTable.get(x); songTable.get(x)", "songTable.get(x); db.get(x)"),
    "network-repeat": ("api.fetch(x); api.fetch(y)", "api.fetch(x); api.save(y)"),
    "loop-query": ("for (x in xs) { db.get(x) }", "xs.forEach {}; db.get(x)"),
    "full-load": ("db.getAllSongs()", "db.getSong(id)"),
    "pagination": ("client.loadNextPage()", "client.loadItem()"),
    "retry": ("flow.retry(3)", "flow.catch {}"),
    "resolution": ("resolveStream(x); resolveStream(y)", "resolveStream(x)"),
    "preload": ("prefetchArt(id)", "art(id)"),
    "queue-before-start": ("prepareQueue(); forcePlay(x)", "forcePlay(x); prepareQueue()"),
    "queue-cap": ("maxQueueSize?.coerceIn(1, n)", "n.coerceIn(1, size)"),
    "queue-unlimited": ("MaxSongs.Unlimited", "Mode.Unlimited"),
    "widget": ("manager.updateAppWidget(x)", "manager.getAppWidgetIds()"),
    "auto": ("notifyChildrenChanged(id)", "getProfileAccent()"),
}


class Probes(unittest.TestCase):
    def test_network_constructors_and_local_helpers(self):
        for call in ("Innertube.Info(x)", "Innertube.ItemsPage(x)", "Innertube.extractionTransport()",
                     "client.positionAtServerTime(x)", "Innertube.youtubeSessionSnapshot()"):
            with self.subTest(call=call):
                hits = scan(f"fun read() {{ {call}; {call}; api.fetch(x); api.fetch(y) }}")
                self.assertEqual(["api.fetch"], [h["pattern"] for h in hits if h["rule"] == "network-repeat"])

    def test_only_predicate_searches_inside_loops(self):
        for expression in ("xs.firstOrNull()", "xs.none()", "xs.any()"):
            self.assertNotIn("nested-scan", {r["rule"] for r in scan("fun f() { ys.map { " + expression + " } }")})
        for expression in ("xs.firstOrNull { it.ok }", "xs.none(pred)", "xs.any() { it.ok }"):
            self.assertIn("nested-scan", {r["rule"] for r in scan("fun f() { ys.map { " + expression + " } }")})

    def test_table_write_is_not_a_nested_traversal(self):
        hits = scan("fun f() { xs.forEach { songAlbumMapTable.map(it.id, albumId) } }")
        self.assertEqual(["loop-query"], [r["rule"] for r in hits])
        self.assertFalse(scan("fun f() { mutable.get(x); mutable.get(y) }"))

    def test_direct_opposite_arms(self):
        for call, rule in (("db.get(x)", "room-repeat"), ("api.fetch(x)", "network-repeat")):
            branch = "if (flag) { " + call + " } else { " + call + " }"
            self.assertNotIn(rule, {r["rule"] for r in scan("fun f() { " + branch + " }")})
            self.assertIn(rule, {r["rule"] for r in scan("fun f() { " + branch + "; " + call + " }")})

    def test_paired_fixtures(self):
        self.assertEqual(set(CASES), set(rules.RULES))
        for rule, cases in CASES.items():
            for expected, body in zip((True, False), cases):
                with self.subTest(rule=rule, body=body):
                    rows = scan("@Composable fun View() { " + body + " }", "automotive/A.kt")
                    self.assertEqual(expected, rule in {row["rule"] for row in rows})

    def test_boundaries(self):
        rows = scan('''
            /* /* two */ runBlocking { } */
            @Composable fun A() {
                val s = """db.get(x); runBlocking { }"""
                db.get(x)
                fun B() { db.get(x); rows.sorted() }
                // runBlocking {}
            }
            fun C() = rows.sorted()
            fun D() { db.get(x) }
        ''')
        self.assertFalse({"room-repeat", "blocking", "compose-work"} & {r["rule"] for r in rows})
        self.assertEqual("C", scan("fun C() = file.readText()")[0]["locations"][0]["owner"])

    def test_independent_lambdas_and_initial_values(self):
        rows = scan("""@Composable fun Queue() {
            produceState(System.currentTimeMillis(), stableKey) {}
            LazyRow { items(3) {} }
            val a = { prepareQueue() }
            val b = { play() }
            rows.asSequence().map { it }.toList()
            resolveCandidate(a)
            resolveCandidate(b)
        }""")
        self.assertEqual({"resolution", "compose-work"}, {row["rule"] for row in rows})

    def test_compose_annotation(self):
        for prefix, expected in [("import androidx.compose.runtime.Composable", False),
                                 ("@Composable", True), ("@androidx.compose.runtime.Composable", True)]:
            with self.subTest(prefix=prefix):
                rows = scan(prefix + "\nprivate fun A() { rows.sorted() }")
                self.assertEqual(expected, "compose-work" in {r["rule"] for r in rows})

    def test_lazy_arguments(self):
        for args, expected in [("rows, contentType = { it.key }", True), ("rows.map { it.key }", True),
                               ("merge(a, b),", True), ("items = fetch(key = 1)", True),
                               ("rows, { it.id },", False), ("rows, key = { it.id }", False),
                               ("rows, key = null", True), ("rows, contentType = body, key = id", False)]:
            with self.subTest(args=args):
                rows = scan("@Composable fun View() { LazyRow { itemsIndexed(" + args + ") {} } }")
                self.assertEqual(expected, "list-key" in {r["rule"] for r in rows})

    def test_cache_ownership(self):
        rows = scan("""val cache = safe()
            val x = mutableMapOf<String, Int>()
            fun Outer() {
                val cache = safe(); val y = HashMap()
                fun Inner() {
                    val cache: MutableMap<String, Int> =
                        mutableMapOf()
                }
            }
        """)
        self.assertEqual(["Inner"], [r["locations"][0]["owner"] for r in rows if r["rule"] == "cache"])

    def test_disjoint_fragments(self):
        first = " ".join(f"send(data, {i})" for i in range(13))
        second = " ".join(f"write(item, {i})" for i in range(13))
        rows = scan(f"fun A() {{ {first} foo() {second} }}\nfun B() {{ {first} bar() {second} }}")
        blocks = [r for r in rows if r["rule"] == "business-block"]
        self.assertEqual(2, len(blocks))
        for row in blocks:
            self.assertEqual(["A", "B"], [s["owner"] for s in row["locations"]])

    def test_structure(self):
        body = "val data = input.get(1); " + " ".join(f"send(data, {i})" for i in range(18))
        for prefix, block in (("@Composable ", "ui-block"), ("", "business-block")):
            with self.subTest(block=block):
                first = prefix + "fun A() { " + body + " }"
                second = prefix + "fun B() { /* x */ " + body + " }"
                exact = scan(first + "\n" + second + "\n" + second.replace("B()", "C()"))
                self.assertEqual(3, len(next(r for r in exact if r["rule"] == "function")["locations"]))
                near = scan(first + "\n" + second.replace("data", "local"))
                self.assertIn("near-copy", {r["rule"] for r in near})
                changed = scan(first + "\n" + second.replace("get(1)", "get(2)"))
                self.assertIn(block, {r["rule"] for r in changed})
                self.assertFalse({"function", "near-copy"} & {r["rule"] for r in changed})
                idx = duplicates.Index()
                scan(first, index=idx)
                self.assertFalse(scan(second, test=True, index=idx))

    def test_order_and_owners_across_lexical_and_structure_rules(self):
        rows = scan("""
            const val FIRST = "shared"
            const val SECOND = "shared"
            @Composable fun View() {
                val bitmapCache = mutableMapOf<Int, Int>()
                rows.map { loadArtwork(it) }.toList()
                prepareQueue()
                play()
            }
            fun Wrap() = forward(x)
        """, "automotive/View.kt")
        self.assertEqual([row["rule"] for row in rows], [
            "cache", "compose-work", "allocations", "artwork", "auto", "compose-work",
            "queue-before-start", "constant", "wrapper",
        ])
        self.assertEqual([site["owner"] for site in rows[-2]["locations"]], ["FIRST", "SECOND"])
        self.assertEqual(rows[-1]["locations"][0]["owner"], "Wrap")
        self.assertEqual(rows[6]["pattern"], "prepareQueue before play")

    def test_small_patterns(self):
        for rule, yes, no in [
            ("constant", 'const val A = "abcdef"\nconst val B = "abcdef"', 'const val A = "abcde"\nconst val B = "other"'),
            ("branches", "if (x) { f() } else { f() }", "if (x) { f() } else { g() }"),
            ("wrapper", "return forward(x)", "return forward(x + 1)"),
            ("complexity", "if (x) f(); " * 12, "if (x) f(); " * 11),
        ]:
            for expected, body in [(True, yes), (False, no)]:
                with self.subTest(rule=rule, expected=expected):
                    rows = scan("fun Test() { " + body + " }")
                    self.assertEqual(expected, rule in {r["rule"] for r in rows})

    def test_scope_and_literal_boundaries(self):
        tokens = duplicates.Kotlin("1..10 1..<3 10.toString() 3.14e-2f 0xFFu 1_000L").tokens
        self.assertEqual(["1", "..", "10", "1", "..<", "3", "10", ".", "toString", "(", ")",
                          "3.14e-2f", "0xFFu", "1_000L"], tokens)
        for local in ("fun inner() { return 1 }", "fun inner() = 1"):
            code = duplicates.Kotlin("fun outer(){ " + local + "\nreturn inner() }")
            indices = next(code.scopes())[2]
            self.assertEqual(["return", "inner", "(", ")"], [code.tokens[i] for i in indices])
        body = "\n".join(f"val v{k} = {k}" for k in range(18))
        a = "fun foo(x: Int){ fun inner(){ return 1 }\n" + body + "\nreturn inner() }"
        b = a.replace("Int", "Long")
        self.assertNotIn("function", {r["rule"] for r in scan(a+"\n"+b.replace("return 1", "return 2"))})
        self.assertEqual({"function"}, {r["rule"] for r in scan(a+"\n"+b)})

    def test_local_windows_have_one_owner(self):
        body = "\n".join(f"send(data, {k})" for k in range(25))
        code = "fun outer() { fun inner() { " + body + " }\ninner() }"
        self.assertNotIn("business-block", {r["rule"] for r in scan(code)})
        copies = scan(code + "\nfun other(){ " + body + " extra() }")
        blocks = [r for r in copies if r["rule"] == "business-block"]
        self.assertTrue(blocks)
        for block in blocks:
            self.assertEqual(["inner", "other"], [s["owner"] for s in block["locations"]])

    def test_remember_scopes_can_observe_the_same_state(self):
        result = scan("@Composable fun Header(){ Box { remember(id){ Database.albumTable.likeState(id) } };"
                      "remember(id){ Database.albumTable.likeState(id) } }")
        calls, = [r for r in result if r["rule"] == "room-repeat"]
        self.assertEqual(2, len(calls["locations"]))

    def test_review_regressions(self):
        for rule, yes, no in [
            ("branches", "if(x){return x}else{return x}", "if(x){}else{}"),
            ("collectors", "left.state.collect {}; left.state.collect {}", "left.state.collect {}; right.state.collect {}"),
            ("collectors", "f.collect {}; f.collect {}", "if(x){f.collect {}}else{f.collect {}}"),
            ("network-repeat", "onTap { api.get(); api.get() }", "onTap { api.get() }; onRetry { api.get() }"),
            ("network-repeat", "a.api.get(); a.api.get()", "a.api.get(); b.api.get()"),
            ("effect-key", "produceState(key1=Any(), initialValue=0) {}",
             "produceState(key1=id, initialValue=Any()) {}"),
            ("allocations", "xs.asSequence().toList().map { it }.filter { ok }",
             "xs.asSequence().map { it }.filter { ok }.toList()"),
            ("nested-scan", "for(x in xs){ys.asSequence().map { it }.toList()}",
             "ys.asSequence().map { it }.toList()"),
            ("queue-before-start", "play(); prepareQueue(); forcePlay(x)", "play(); prepareQueue()"),
        ]:
            for body, expected in ((yes, True), (no, False)):
                with self.subTest(body=body):
                    rows = scan("@Composable fun View(){ " + body + " }")
                    self.assertEqual(expected, rule in {row["rule"] for row in rows})

    def test_report_script_boundaries(self):
        report = {"reason": "</ScRiPt><script>&lt;script&gt;\nnext line"}
        payload, script = report_scripts(optimization_report.render(report))
        self.assertEqual(report, json.loads(payload))
        self.assertNotIn("<", payload)
        self.assertNotIn("next line", script)
        multiline = f'<ScRiPt ID="snapshot"\n TYPE="application/json">\n{payload}\n</sCrIpT>'
        body = '\nconst text = "&lt;script&gt;";\n'
        snapshot, executable = report_scripts(multiline + f"<SCRIPT>{body}</SCRIPT>")
        self.assertEqual(report, json.loads(snapshot))
        self.assertEqual(body, executable)

    def test_missing_or_ambiguous_report_scripts(self):
        snapshot = '<script id="snapshot" type="application/json">{}</script>'
        body = "<script>run()</script>"
        for page in (snapshot, body, body + snapshot, snapshot * 2 + body, snapshot + body * 2,
                     snapshot + "<script>run()", snapshot + "<script> </script>",
                     snapshot + '<script src="remote.js">run()</script>',
                     '<script id="snapshot">{}</script>' + body):
            with self.subTest(page=page), self.assertRaises(ValueError):
                report_scripts(page)

    @unittest.skipUnless(shutil.which("node"), "Optional JavaScript runtime unavailable")
    def test_offline_navigation(self):
        row = dict(priority="high", category="room", status="pending", change="new", rule="loop-query",
                   pattern="get", trigger="loop", verify="count", fingerprint="key",
                   locations=[dict(module="mobile", sourceSet="main", path="A.kt", line=1, owner="read", test=False)])
        page = optimization_report.render(dict(groups=[row]*81+[dict(row, priority="normal", pattern="unique")],
            summary=dict(status=dict(pending=82), modules=dict(mobile={})), revisions={}, excluded=[],
            metrics=dict(gaps=[]), resolved=[], stale=[]))
        snapshot, script = report_scripts(page)
        setup = """
const assert=require("node:assert/strict");
const doc=new Map();
const el=()=>({value:"",children:[],options:[],append(a){this.children.push(a)},add(a){this.options.push(a)},setAttribute(){},insertBefore(a){this.children.push(a)},querySelector(x){return document.getElementById(x)},replaceChildren(){this.children=[]}});
const document={createElement:el,getElementById(id){if(!doc.has(id))doc.set(id,el());return doc.get(id)}};

function Option(t,v){this.value=v}
"""
        assertions = """
assert.equal(shown,80);
assert.ok(document.getElementById("overview").children[0].textContent.includes("82 to review"));
assert.ok(document.getElementById("overview").children[1].textContent.includes("0 to review"));
more.onclick(); assert.equal(shown,82); assert.ok(more.hidden);
priority.value='high'; refresh(); assert.equal(visible.length,81);
search.value='UNIQUE'; refresh(); assert.equal(shown,0);
priority.value=''; refresh(); assert.equal(shown,1);
scope.value='test'; refresh(); assert.equal(visible.length,0);
scope.value=''; search.value='';
for(const choice of ['fix','measure','justified']){
  data.groups[0].status=choice; data.groups[0].reason='safe reason';
  statusFilter.value=choice; refresh();
  assert.equal(visible.length,1); assert.equal(shown,1);
  assert.ok(rows.children[0].children.some(c=>c.textContent.includes('safe reason')));
}
"""
        source = setup + "document.getElementById('snapshot').textContent=" + json.dumps(snapshot) + ";"
        subprocess.run(["node", "-"], input=source+script+assertions, text=True, check=True, timeout=15)

    def test_dispositions_reopen_when_source_changes(self):
        files = [dict(path="A.kt", sha256="a"*64)]
        loc = dict(path="A.kt", owner="load", token=1, test=False)
        def rows():
            return [dict(rule="cache", evidence=c*64, locations=[loc]) for c in "abcd"]

        fresh = review.compare(rows(), files, [])["groups"]
        registry = [dict(rule="cache", fingerprint=r["fingerprint"], status=status, reason="Named owner")
                    for r, status in zip(fresh, ["justified", "measure", "fix"])]
        result = review.compare(rows(), files, registry)
        self.assertEqual(["fix", "pending", "measure", "justified"], [r["status"] for r in result["groups"]])
        files[0]["sha256"] = "b"*64
        changed = review.compare(result["groups"], files, registry)
        self.assertEqual(len(changed["stale"]), 3)
        self.assertTrue(all(r["status"] == "pending" and "reason" not in r for r in changed["groups"]))

    def test_invalid_decisions(self):
        row = dict(rule="cache", fingerprint="a"*64, reason="bounded elsewhere")
        for bad in [None, {}, [row, row], [dict(row, reason=" ")], [dict(row, fingerprint="*")],
                    [dict(row, rule="unknown")], [dict(row, status="confirmed")], [dict(row, status="pending")], [dict(row, status=[])]]:
            with self.assertRaises(ValueError):
                review.decisions(bad)


class Inventory(unittest.TestCase):
    write = test_organization.OrganizationTest.write
    git = test_organization.OrganizationTest.git

    def setUp(self):
        test_organization.OrganizationTest.setUp(self)
        self.write(review.REGISTRY, "[]")
        self.git("add", ".")
        self.git("-c", "user.name=Fixture", "-c", "user.email=fixture@example.invalid",
                 "-c", "commit.gpgSign=false", "commit", "-qm", "Fixture")

    def test_comparison(self):
        self.write("build/X.kt", "")
        self.write("generated/F.kt", "")
        self.write(test_organization.TEST + "Test.kt", "// test")
        a = self.write(test_organization.MAIN + "A.kt", 'const val A = "abcdef"')
        self.write(test_organization.MAIN + "B.kt", 'const val B = "abcdef"')
        report = scanner.inspect(self.root)
        self.assertEqual(report, scanner.inspect(self.root))
        self.assertEqual((12, 1, 1), tuple(report["summary"][k] for k in ("files", "tests", "excluded")))
        expected = {name: {"main": 1} for name, _ in scanner.MODULES.values()}
        expected[":ComposeN-Zik"].update(androidMain=2, test=1)
        self.assertEqual(expected, report["summary"]["modules"])
        row, = report["groups"]
        self.write(review.REGISTRY, json.dumps([dict(rule=row["rule"], fingerprint=row["fingerprint"],
                                                   reason="</script><script>")]))
        repeated = scanner.inspect(self.root, previous=report)
        self.assertEqual("continuing", repeated["groups"][0]["change"])
        self.assertEqual("justified", repeated["groups"][0]["status"])
        page = optimization_report.render(repeated)
        payload, _ = report_scripts(page)
        self.assertEqual(repeated, json.loads(payload))
        self.assertNotIn("<", payload)
        b = a.with_name("B.kt")
        original = b.read_bytes()
        b.write_bytes(original + b"\nval newValue = 2")
        refreshed = scanner.inspect(self.root, previous=repeated)
        new, = refreshed["groups"]
        self.assertEqual(new["id"], row["id"])
        self.assertNotEqual(new["fingerprint"], row["fingerprint"])
        self.assertEqual("pending", new["status"])
        self.assertEqual(row["fingerprint"], refreshed["stale"][0]["fingerprint"])
        b.write_bytes(original)
        a.write_text(a.read_text() + "\nval other = 1")
        changed = scanner.inspect(self.root, previous=repeated)
        self.assertEqual("pending", changed["groups"][0]["status"])
        self.assertEqual(1, len(changed["stale"]))
        a.rename(a.with_name("Moved.kt"))
        moved = scanner.inspect(self.root, previous=changed)
        self.assertEqual("new", moved["groups"][0]["change"])
        a.with_name("Moved.kt").unlink()
        removed = scanner.inspect(self.root, previous=moved)
        self.assertEqual(1, len(removed["resolved"]))
        self.assertFalse(removed["groups"])

    def test_missing_and_unmapped(self):
        unknown = self.write("unknown/X.kt", "")
        with self.assertRaisesRegex(ValueError, "Unmapped"):
            scanner.inspect(self.root)
        unknown.unlink()
        self.git("rm", "-q", "--cached", "modules/discordrpc")
        with self.assertRaisesRegex(ValueError, "gitlinks"):
            scanner.inspect(self.root)

    def test_empty_extension(self):
        source, = (self.root / "extensions/kugou").rglob("Base.kt")
        self.git("rm", "-q", source.relative_to(self.root).as_posix())
        for test_only in (False, True):
            if test_only:
                self.write("extensions/kugou/src/test/kotlin/OnlyTest.kt", "class OnlyTest")
            with self.assertRaisesRegex(ValueError, "kugou"):
                scanner.inspect(self.root)

    def test_previous_index(self):
        report = scanner.inspect(self.root)
        files = report["files"]
        for invalid in [dict(format="optimization-v1", groups=[], files=[]),
                        dict(report, files=files+[files[0]]),
                        dict(report, files=[dict(files[0], sha256="x"), *files[1:]]),
                        dict(report, summary=dict(report["summary"], groups=10))]:
            with self.assertRaises(ValueError):
                review.previous_rows(invalid)

    def test_metrics_cli(self):
        sample = dict(revision="old", scenario="first-audio", device="Pixel", build="debug",
                      conditions="cold", metric="delay", unit="ms", samples=[20])
        path = self.write("samples.json", json.dumps(dict(before=[sample],
                          after=[dict(sample, revision="new", samples=[15])])))
        with patch.object(scanner, "ROOT", self.root), patch.object(sys, "argv", ["scan", "--metrics", str(path)]):
            self.assertEqual(0, scanner.main())
        metrics = json.loads(scanner.destinations(self.root)[0].read_text("utf8"))["metrics"]
        self.assertEqual("compared", metrics["status"])
        self.assertEqual(-5, metrics["comparisons"][0]["delta"])

    def test_strict_json(self):
        self.assertIsNone(review.load(self.write("null.json", "null")))
        self.assertIsInstance(review.load(self.write("limit.json", "["*64 + "]"*64)), list)
        for depth in (65, 2000):
            with self.assertRaisesRegex(ValueError, "nesting"):
                review.load(self.write("deep.json", "["*depth + "]"*depth))
        for number in ("NaN", "Infinity", "-Infinity", "1e999"):
            with self.subTest(number=number), self.assertRaises(ValueError):
                review.load(self.write("previous.json", '{"groups":[{"line":' + number + '}]}'))
        invalid = {"resolved": [{"line": float("inf")}]}
        with self.assertRaises(ValueError):
            optimization_report.render(invalid)
        with self.assertRaises(ValueError):
            scanner.publish(self.root, invalid)

    def test_failed_restore_preserves_backup_and_restores_peer(self):
        scanner.publish(self.root, {"version": 1})
        paths = scanner.destinations(self.root)
        before = [p.read_bytes() for p in paths]
        replace = Path.replace

        def fail_html(p, target):
            if target == paths[1]:
                raise OSError("locked")
            return replace(p, target)

        with patch.object(Path, "replace", fail_html), self.assertRaisesRegex(OSError, "Rollback incomplete") as err:
            scanner.publish(self.root, {"version": 2})
        self.assertEqual(before[0], paths[0].read_bytes())
        backup, = paths[1].parent.glob("*/optimization.old-html")
        self.assertIn(str(backup.parent), str(err.exception))
        self.assertEqual(before[1], backup.read_bytes())

    def test_preserve_pair(self):
        scanner.publish(self.root, {"version": 1})
        paths = scanner.destinations(self.root)
        before = [p.read_bytes() for p in paths]
        replace = Path.replace

        def fail_second(p, target):
            if target == paths[1] and p.name == target.name:
                raise OSError("disk")
            return replace(p, target)

        with patch.object(Path, "replace", fail_second), self.assertRaises(OSError):
            scanner.publish(self.root, {"version": 2})
        self.assertEqual(before, [p.read_bytes() for p in paths])

        def interrupt_after_move(p, target):
            result = replace(p, target)
            if p == paths[1]:
                raise KeyboardInterrupt
            return result

        with patch.object(Path, "replace", interrupt_after_move), self.assertRaises(KeyboardInterrupt):
            scanner.publish(self.root, {"version": 3})
        self.assertEqual(before, [p.read_bytes() for p in paths])
        paths[1].unlink()
        paths[1].hardlink_to(paths[0])
        with self.assertRaisesRegex(ValueError, "Unsafe"):
            scanner.publish(self.root, {})
        paths[1].unlink()
        self.write(".gitignore", "")
        with self.assertRaisesRegex(ValueError, "Unsafe"):
            scanner.publish(self.root, {})
        self.assertEqual(before[0], paths[0].read_bytes())
