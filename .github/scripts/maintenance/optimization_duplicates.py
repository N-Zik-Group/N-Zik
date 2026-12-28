"""Index Kotlin bodies and selected token windows, without comparing file pairs."""

from collections import defaultdict, deque
from hashlib import sha256
from itertools import groupby
import re
from zlib import crc32

from check_maintenance import IDENT, LITERALS, mask_non_code

NUMBER = (r"(?:0[xX][\da-fA-F_]+|0[bB][01_]+)(?:[uU]L?|L)?"
          r"|(?:\d[\d_]*(?:\.\d[\d_]*)?|\.\d[\d_]*)(?:[eE][+-]?\d[\d_]*)?(?:[fF]|[uU]L?|L)?")
TOKEN = re.compile(LITERALS.pattern + "|" + IDENT + "|" + NUMBER + r"|\.\.<?|===|!==|==|!=|->|&&|\|\||\?\.|\?:|::|\S")
FUNCTION = re.compile(r"\bfun\s+(?:<[^{};=]{1,250}>\s*)?(?:[\w.<>?]+\.)?(" + IDENT + r")\s*\(")
RULES = {
    "function": "Repeated function body",
    "ui-block": "Repeated Compose fragment",
    "business-block": "Repeated non-UI fragment",
    "near-copy": "Body with renamed local bindings",
    "constant": "Repeated nontrivial constant",
    "branches": "Identical if and else bodies",
    "complexity": "At least 12 decision points",
    "wrapper": "Single forwarding call",
}


def digest(tokens):
    return sha256(repr(tuple(tokens)).encode()).hexdigest()


class Kotlin:
    def __init__(self, source):
        text = mask_non_code(source, keep_literals=True)
        matches = list(TOKEN.finditer(text))
        self.tokens = [m[0] for m in matches]
        self.line = []
        self.end = {}
        self.parent = []
        self.calls = {}
        self.functions = {}
        self._index_tokens(text, matches)
        self._index_functions(text, matches)

    def _index_tokens(self, text, matches):
        stacks = []
        line, offset = 1, 0
        for i, match in enumerate(matches):
            line += text.count("\n", offset, match.start())
            offset = match.start()
            self.line.append(line)
            self.parent.append(stacks[-1] if stacks else None)
            if match[0] in ("(", "[", "{"):
                stacks.append(i)
            elif match[0] in (")", "]", "}") and stacks:
                start = stacks.pop()
                self.end[start] = i
                self.end[i] = start
                if match[0] == "}":
                    prev = self.end.get(start - 1, start) - 1 if self.tokens[start - 1] == ")" else start - 1
                    self.calls[start] = self.tokens[prev] if prev >= 0 else ""

    def _index_functions(self, text, matches):
        positions = {m.start(): i for i, m in enumerate(matches)}
        for match in FUNCTION.finditer(text):
            start = positions.get(match.start())
            opening = positions.get(match.end() - 1)
            if start is None or opening not in self.end:
                continue
            bounds = self._body_bounds(self.end[opening] + 1)
            if bounds is not None:
                begin, stop = bounds
                self.functions[start] = (match[1], begin, stop, self._is_composable(start))

    def _body_bounds(self, body):
        boundaries = ("{", "=", "}", ";", "fun", "val", "var", "@",
                      "class", "object", "override", "private", "public", "internal")
        while body < len(self.tokens) and self.tokens[body] not in boundaries:
            body += 1
        if body == len(self.tokens) or self.tokens[body] not in ("{", "="):
            return None
        stop = self.end.get(body) if self.tokens[body] == "{" else self.expression_end(body + 1)
        if stop is None or stop <= body + 1:
            return None
        return body + 1, stop

    def _is_composable(self, start):
        a = start - 1
        while a >= 0 and self.tokens[a] not in ("}", "{", "=", "fun", "class", "val", "var", ";"):
            a = self.end.get(a, a) - 1 if self.tokens[a] == ")" else a - 1
        for pos in range(a + 1, start):
            if self.tokens[pos] != "@" or self.parent[pos] != self.parent[start]:
                continue
            annotation = pos + 1
            while annotation + 2 < start and self.tokens[annotation + 1] == ".":
                annotation += 2
            if self.tokens[annotation] == "Composable":
                return True
        return False

    def expression_end(self, i):
        t = self.tokens
        start = i
        while i < len(t) and t[i] not in (";", "}"):
            if (i > start and self.line[i] > self.line[i-1]
                    and t[i] not in (".", "?.", "?:", "else", "{", "&&", "||")
                    and t[i-1] not in ("=", ".", "?.", "?:", "->", "+", "&&", "||")):
                break
            i = self.end.get(i, i) + 1 if t[i] in ("(", "[", "{") else i + 1
        return i

    def enclosing(self, i, start):
        p = self.parent[i]
        while p is not None and p >= start:
            if p in self.calls:
                yield self.calls[p]
            p = self.parent[p]

    def scopes(self, *, full=False):
        for index in self.functions:
            name, begin, stop, compose = self.functions[index]
            indices = []
            i = begin
            while i < stop:
                if i in self.functions:
                    _, inner, end, _ = self.functions[i]
                    i = end + int(self.tokens[inner-1] == "{")
                else:
                    indices.append(i)
                    i += 1
            if indices:
                if full:
                    yield name, compose, indices, begin, stop
                else:
                    yield name, compose, indices


def anchors(tokens):
    """Winnow 48-token windows by their leading token sequence."""
    queue = deque()
    last = -1
    for i in range(len(tokens)-47):
        rank = crc32(repr(tokens[i:i+6]).encode())
        while queue and queue[-1][0] >= rank:
            queue.pop()
        queue.append((rank, i))
        if queue[0][1] <= i-16:
            queue.popleft()
        if (i >= 15 or i == len(tokens)-48) and queue[0][1] != last:
            last = queue[0][1]
            yield last


def _fragments(tokens, indices):
    # Only the owning scope indexes a fragment. A window cannot cross a local declaration.
    for _, run in groupby(enumerate(indices), key=lambda pair: pair[1]-pair[0]):
        positions = [pos for _, pos in run]
        if len(positions) < 48:
            continue
        segment = tokens[positions[0]:positions[-1]+1]
        for j in anchors(segment):
            fragment = segment[j:j+48]
            if len(set(fragment)) >= 12:
                yield positions[j], digest(fragment)


class Index:
    def __init__(self):
        self.groups = defaultdict(list)

    def add(self, rule, key, location, variant=None):
        self.groups[rule, location["test"], key].append((location, variant))

    def _constants(self, code, location):
        t = code.tokens
        for i, token in enumerate(t):
            if token == "const" and t[i+1:i+2] == ["val"]:
                eq = next((p for p in range(i+3, min(len(t), i+7)) if t[p] == "="), None)
                if eq is not None:
                    value = t[eq+1:code.expression_end(eq+1)]
                    if len(value) == 1 and len(value[0]) >= 5 and value[0][0] in '"0123456789':
                        self.add("constant", digest(value), location(i, t[i+2]))

    def _branches(self, code, indices, name, location):
        t = code.tokens
        for i in indices:
            if (t[i] == "else" and t[i-1] == "}" and t[i+1:i+2] == ["{"]
                    and i-1 in code.end and i+1 in code.end):
                a, b = code.end[i-1], code.end[i+1]
                if code.calls.get(a) == "if" and i-a > 2 and t[a+1:i-1] == t[i+2:b]:
                    self.add("branches", digest(t[a:b+1]), location(i, name))

    def _near_copy(self, body, first, exact):
        bindings = {}
        normalized = []
        for j, word in enumerate(body):
            if j and body[j-1] in ("val", "var") and word.isidentifier():
                bindings.setdefault(word, f"#{len(bindings)}")
            normalized.append(bindings.get(word, word) if body[j-1] not in (".", "?.") else word)
        if bindings:
            self.add("near-copy", digest(normalized), first, exact)

    def scan(self, code, location):
        t = code.tokens
        self._constants(code, location)
        for name, compose, indices, begin, stop in code.scopes(full=True):
            body = t[begin:stop]
            outer = [t[i] for i in indices]
            first = location(indices[0], name)
            if sum(x in ("if", "for", "while", "catch", "&&", "||", "?:") for x in outer) >= 12:
                self.add("complexity", digest(body), first)
            if re.fullmatch(r"(?:return )?(?:\w+ \. )*\w+ \( (?:\w+ (?:, \w+ )*)?\)", " ".join(body)):
                self.add("wrapper", digest(body), first)
            self._branches(code, indices, name, location)
            if len(body) < 32 or len(set(body)) < 10:
                continue
            exact = digest(body)
            self.add("function", exact, first)
            self._near_copy(body, first, exact)
            rule = "ui-block" if compose else "business-block"
            for position, key in _fragments(t, indices):
                self.add(rule, key, location(position, name), (exact, begin))

    def findings(self):
        last_window = {}
        for (rule, _, key), rows in self.groups.items():
            if rule not in ("complexity", "branches", "wrapper") and len(rows) < 2:
                continue
            sites = [site for site, _ in rows]
            if rule == "near-copy" and len({v for _, v in rows}) < 2:
                continue
            if rule.endswith("-block"):
                signature = tuple((s["path"], start, body) for s, (body, start) in rows)
                if len(set(signature)) == len(rows) and len({v[0] for _, v in rows}) == 1:
                    continue
                starts = tuple(s["token"] for s in sites)
                previous = last_window.get(signature)
                if previous and all(abs(a-b) < 48 for a, b in zip(previous, starts)):
                    continue
                last_window[signature] = starts
            yield dict(category="structure", rule=rule, pattern=RULES[rule], evidence=key,
                       trigger="Maintenance or repeated execution",
                       verify="Compare behavior, ownership, public contracts and execution frequency.",
                       locations=sites)
