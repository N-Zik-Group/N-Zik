"""Lexical performance probes. A match always needs measurement or code review."""

from collections import defaultdict
import re

from optimization_duplicates import digest

# category, runtime trigger, verification
RULES = {
    "compose-work": ("compose", "Recomposition", "Trace unremembered transforms and measure frame time."),
    "effect-key": ("compose", "Fresh effect key", "Count restarts and inspect key equality."),
    "collectors": ("compose", "Repeated Flow receiver", "Count active subscriptions per lifecycle."),
    "list-key": ("compose", "Lazy item changes", "Check positional keys and trace reordered rows."),
    "animation": ("compose", "Infinite animation or shimmer", "Check visibility, idle frames and cancellation."),
    "artwork": ("artwork", "Image request or decode", "Compare cache hits, dimensions and decode thread."),
    "refresh": ("data", "Full refresh", "Count invalidated items per change."),
    "allocations": ("memory", "Successive collection transforms", "Profile intermediate allocations at scale."),
    "nested-scan": ("memory", "Scan inside traversal", "Compare timings at two input sizes and inspect indexing."),
    "cache": ("memory", "Mutable cache declaration", "Check eviction, owner lifetime and retained heap."),
    "listener": ("lifecycle", "Listener registration", "Verify removal on disposal or owner destruction."),
    "scope": ("lifecycle", "Independent coroutine scope", "Check cancellation and retained references."),
    "blocking": ("io", "Potential synchronous work", "Inspect dispatcher and measure main thread stalls."),
    "room-repeat": ("room", "Same database call", "Count SQL executions and compare parameters."),
    "network-repeat": ("network", "Same client call", "Count requests and inspect caching and deduplication."),
    "loop-query": ("room", "Database call during iteration", "Count queries per item and check batching."),
    "full-load": ("data", "Whole collection read", "Check bounds, row count and heap use."),
    "pagination": ("network", "Page or continuation request", "Check page limits, cancellation and repeated cursors."),
    "retry": ("network", "Retry call", "Check attempt limits, delay and cancellation."),
    "resolution": ("playback", "Repeated resolver call", "Check media identity and cache misses."),
    "preload": ("playback", "Prefetch or preload", "Measure contention with time to first audio."),
    "queue-before-start": ("playback", "Preparation lexically before start", "Trace tap to first audio and queue publication separately."),
    "queue-cap": ("playback", "Queue limit", "Check actual conversion count for capped selections."),
    "queue-unlimited": ("playback", "Unlimited selection", "Check null limit and large queue publication cost."),
    "widget": ("integration", "Widget update", "Count redraws and artwork loads per playback event."),
    "auto": ("integration", "Auto browse or refresh", "Check page and artwork invalidation per profile."),
}
HIGH = {"queue-before-start", "loop-query", "nested-scan", "network-repeat", "room-repeat", "resolution"}
TRANSFORMS = {"map", "mapNotNull", "filter", "filterNotNull", "sorted", "sortedBy", "sortedWith",
              "distinct", "distinctBy", "groupBy", "flatMap", "toList", "toMutableList"}
LOOPS = {"for", "while", "forEach", "forEachIndexed", "map", "mapNotNull", "filter", "flatMap", "repeat"}
COMPOSE_WORK = TRANSFORMS | {"decodeByteArray", "decodeFile", "readText", "readBytes", "query"}
DEFERRED = {"remember", "derivedStateOf", "LaunchedEffect", "DisposableEffect", "produceState",
            "SideEffect", "launch", "withContext", "onClick"}
DB = re.compile(r"(?:(?i:db|database|dao)|\w+(?:Dao|DAO|Table))$")
NET = re.compile(r"(?:client|api|httpClient|network|Innertube|\w+Api)$", re.I)
RESOLVE = re.compile(r"resolve(?:Stream|Url|Media|Playback|DataSpec|Candidate|PlayerVideo|PlayableVideo)\w*")


def opposite_arms(code, first, second):
    """Two direct calls in opposite braced arms cannot repeat in one branch."""
    left, right = code.parent[first], code.parent[second]
    if left is None or right is None or code.calls.get(left) != "if":
        return False
    end = code.end[left]
    return right == end + 2 and code.tokens[end+1:right+1] == ["else", "{"]


def missing_key(code, opening, close):
    t = code.tokens
    starts = [opening+1]
    starts.extend(p+1 for p in range(opening+1, close) if t[p] == "," and code.parent[p] == opening)
    for position, start in enumerate(starts):
        if start >= close:
            continue
        if t[start+1] == "=":
            if t[start] == "key" and t[start+2] != "null":
                return False
        elif position == 1 and t[start] != "null":
            return False
    return not (close == opening+2 and t[opening+1].isdigit())


REPEATED = {"collectors", "network-repeat", "room-repeat", "resolution"}
FRESH = {"Any", "random", "randomUUID", "mutableListOf", "currentTimeMillis", "nanoTime"}


def qualified(code, i, start):
    t = code.tokens
    left = i-2
    while left >= start+2 and t[left-1] in (".", "?.") and t[left-2].isidentifier():
        left -= 2
    return "".join(t[left:i+1])


def callback(code, i, start):
    p = code.parent[i]
    while p is not None and p >= start:
        if p in code.calls:
            label = code.calls[p]
            if label == "=" or re.fullmatch("on[A-Z].*", label):
                return p
        p = code.parent[p]
    return None


def fresh_key(code, word, opening, close):
    t = code.tokens
    start = opening+1
    for end in range(start, close+1):
        if end != close and (t[end] != "," or code.parent[end] != opening):
            continue
        named = t[start+1:start+2] == ["="]
        label = t[start] if named else None
        initial = word == "produceState" and (label == "initialValue" or (not named and start == opening+1))
        if not initial and label not in ("producer", "block", "effect") and FRESH.intersection(t[start:end]):
            return True
        start = end+1
    return False


def _caches(code, location):
    t = code.tokens
    for i, word in enumerate(t):
        if word not in ("val", "var") or i+1 >= len(t) or "cache" not in t[i+1].lower():
            continue
        eq = i+2
        while eq < len(t) and t[eq] not in ("=", "by", ";", "{", "}", "val", "var", "fun", "class"):
            eq += 1
        if eq >= len(t) or t[eq] not in ("=", "by"):
            continue
        initializer = t[eq+1:code.expression_end(eq+1)]
        if {"mutableMapOf", "HashMap", "ConcurrentHashMap", "LinkedHashMap"}.intersection(initializer):
            owner = next((name for name, begin, end, _ in reversed(code.functions.values())
                          if begin <= i < end), t[i+1])
            yield finding("cache", word, [location(i, owner)])


class _FunctionScan:
    def __init__(self, code, path, location, name, indices):
        self.code = code
        self.path = path
        self.location = location
        self.name = name
        self.indices = indices
        self.start = indices[0]
        self.candidates = defaultdict(list)
        self.preparation = {}
        self.lazy_calls = set()

    def add(self, rule, index, detail=None):
        scope = callback(self.code, index, self.start) if rule in REPEATED else None
        key = rule, detail or self.code.tokens[index], scope
        self.candidates[key].append(self.location(index, self.name))

    def _compose(self, i, close, enclosing):
        word = self.code.tokens[i]
        if word in COMPOSE_WORK and not enclosing & DEFERRED:
            self.add("compose-work", i)
        if word in ("LaunchedEffect", "DisposableEffect", "produceState"):
            if fresh_key(self.code, word, i+1, close):
                self.add("effect-key", i)
        if word in ("items", "itemsIndexed") and any(x.startswith("Lazy") for x in enclosing):
            if missing_key(self.code, i+1, close):
                self.add("list-key", i)
        if word in ("rememberInfiniteTransition", "infiniteRepeatable", "shimmer", "Shimmer"):
            self.add("animation", i)

    def _resources(self, i, receiver):
        word = self.code.tokens[i]
        if (word in ("collectAsStateWithLifecycle", "collectAsState", "collect", "collectLatest")
                and receiver.isidentifier()):
            self.add("collectors", i, qualified(self.code, i, self.start))
        if word in ("AsyncImage", "rememberAsyncImagePainter", "loadArtwork", "decodeBitmap",
                    "decodeFile", "decodeByteArray", "loadImage", "SubcomposeAsyncImage"):
            self.add("artwork", i)
        if word in ("refreshAll", "notifyDataSetChanged", "invalidateAll", "reloadAll"):
            self.add("refresh", i)

    def _allocations(self, i, receiver, close):
        t = self.code.tokens
        word = t[i]
        lazy = (i in self.lazy_calls or receiver == "sequence" or
                (receiver == ")" and t[self.code.end.get(i-2, i)-1] == "asSequence"))
        tail = close+1
        if t[tail:tail+1] == ["{"]:
            tail = self.code.end.get(tail, tail)+1
        if tail+1 < len(t) and t[tail] in (".", "?.") and t[tail+1] in TRANSFORMS:
            if lazy and word not in {"toList", "toMutableList", "groupBy"}:
                self.lazy_calls.add(tail+1)
            else:
                self.add("allocations", i, word + "." + t[tail+1])

    def _nested_scan(self, i, close, table_write):
        t = self.code.tokens
        word = t[i]
        if word in LOOPS | {"any", "find", "firstOrNull", "indexOf", "indexOfFirst", "none"}:
            # A no-argument presence/first check need not walk the collection.
            no_predicate = (word in {"firstOrNull", "any", "none"} and t[i+1:close+1] == ["(", ")"]
                            and t[close+1:close+2] != ["{"])
            if not no_predicate and not table_write:
                self.add("nested-scan", i)

    def _lifecycle(self, i, receiver):
        word = self.code.tokens[i]
        if re.fullmatch(r"(?:add|register)\w*(?:Listener|Observer|Receiver)", word):
            self.add("listener", i)
        if word in ("CoroutineScope", "MainScope") or receiver == "GlobalScope":
            self.add("scope", i)
        if word in ("runBlocking", "readText", "readBytes", "writeBytes", "writeText", "sleep", "execute", "readLines"):
            self.add("blocking", i)

    def _requests(self, i, receiver, loop):
        word = self.code.tokens[i]
        if DB.fullmatch(receiver):
            self.add("room-repeat", i, qualified(self.code, i, self.start))
            if loop:
                self.add("loop-query", i)
        if (NET.fullmatch(receiver) and word[0].islower()
                and not word.endswith(("Snapshot", "Generation"))
                and (receiver, word) not in {("Innertube", "extractionTransport"),
                                             ("client", "positionAtServerTime")}):
            self.add("network-repeat", i, qualified(self.code, i, self.start))

    def _loads(self, i):
        word = self.code.tokens[i]
        if re.fullmatch(r"(get|load|fetch|read|query)All\w*", word):
            self.add("full-load", i)
        if re.fullmatch(r"(?:load|fetch|next|request|browse|get)\w*(?:Page|Continuation)\w*", word):
            self.add("pagination", i)
        if word in ("retry", "retryWhen", "retryWithBackoff", "retryOnFailure"):
            self.add("retry", i)

    def _playback(self, i):
        t = self.code.tokens
        word = t[i]
        if RESOLVE.fullmatch(word):
            self.add("resolution", i)
        if word.lower().startswith(("preload", "prefetch")):
            self.add("preload", i)
        if word in ("prepareQueue", "setMediaItems", "collectionQueueRemainder", "buildQueue") or (
                word in ("map", "mapNotNull", "toList") and "queue" in self.name.lower()):
            self.preparation[self.code.parent[i]] = i
        if word in ("play", "forcePlay", "startPlayback", "playCollectionSelection"):
            parent = self.code.parent[i]
            if parent in self.preparation:
                prior = self.preparation.pop(parent)
                self.add("queue-before-start", prior, t[prior] + " before " + word)

    def _integrations(self, i):
        word = self.code.tokens[i]
        if word in ("updateAppWidget", "notifyAppWidgetViewDataChanged", "updateWidgets") or (
                "widget" in self.path.lower() and word in ("update", "updateAll", "refresh")):
            self.add("widget", i)
        if "automotive" in self.path.lower() and word in (
                "notifyChildrenChanged", "loadArtwork", "getChildren", "invalidate", "loadPage", "getBitmap"):
            self.add("auto", i)

    def _call(self, i, compose):
        t = self.code.tokens
        close = self.code.end.get(i+1, i+1)
        receiver = t[i-2] if i >= self.start+2 and t[i-1] in (".", "?.") else ""
        enclosing = set(self.code.enclosing(i, self.start))
        loop = bool(enclosing & LOOPS)
        table_write = t[i] == "map" and DB.fullmatch(receiver) and t[i+1] == "("
        if compose and not table_write:
            self._compose(i, close, enclosing)
        self._resources(i, receiver)
        if t[i] in TRANSFORMS and not table_write:
            self._allocations(i, receiver, close)
        if loop:
            self._nested_scan(i, close, table_write)
        self._lifecycle(i, receiver)
        self._requests(i, receiver, loop)
        self._loads(i)
        self._playback(i)
        self._integrations(i)

    def scan(self, compose):
        t = self.code.tokens
        for i in self.indices:
            word = t[i]
            if not word.isidentifier():
                continue
            if word == "Unlimited" and ("queue" in self.name.lower() or t[i-2] == "MaxSongs"):
                self.add("queue-unlimited", i)
            if word in ("maxQueueSize", "maxSongsInQueueKey", "queueLimit", "maxSongsInQueue"):
                self.add("queue-cap", i)
            if i+1 < len(t) and t[i+1] in ("(", "{"):
                self._call(i, compose)
        yield from self._findings()

    def _findings(self):
        for (rule, detail, _), sites in self.candidates.items():
            if rule in REPEATED and len(sites) < 2:
                continue
            if (rule in REPEATED and len(sites) == 2
                    and opposite_arms(self.code, sites[0]["token"], sites[1]["token"])):
                continue
            yield finding(rule, detail, sites)


def scan(code, path, location):
    yield from _caches(code, location)
    for name, compose, indices in code.scopes():
        yield from _FunctionScan(code, path, location, name, indices).scan(compose)


def finding(rule, detail, sites):
    category, trigger, verify = RULES[rule]
    return dict(category=category, rule=rule, pattern=detail, trigger=trigger, verify=verify,
                locations=sites, evidence=digest([detail]))
