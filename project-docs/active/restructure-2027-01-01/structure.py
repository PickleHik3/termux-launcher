#!/usr/bin/env python3
"""Counts how the app is put together, and holds the counts of plan.md's rule 7. From #564, whose figures it makes,
but for `files` and `lines`: app/src/debug is read too.

    structure.py           every figure of the ticket's baseline
    structure.py --check   fails on an item that structure.txt does not list, and on a line there whose item went
    structure.py --write   writes structure.txt again, with the flags of boundaries.py; no one count may rise for another

structure.txt has a line for each: `update` (a method of TermuxActivity that brings something up to date), `call` (to one
of those, from TermuxActivity), `state` (a field that remembers an earlier state), `question` (to a host: an interface's
method that returns something) and `pair` (of areas that use each other both ways).

It goes by name and shape, for holding one commit against another; it is not exact. Changing a rule here changes every
figure, so then the baseline is counted again too.
"""
import collections, os, re, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import boundaries

NOISE = re.compile(r'/\*.*?\*/|//[^\n]*|"(?:\\.|[^"\\\n])*"', re.S)
HAND = re.compile(r'(?:sync|refresh|apply|update|reapply|restyle|redress|rebuild|invalidate|settle|reload)[A-Z]\w*$')
FIELD = re.compile(r'\b(m[A-Z]\w*)\s*(?:=(?!=)|;|$)')
METHOD = re.compile(r'\b(\w+)\s*\(')
ANNOTATION = re.compile(r'@\w+(\([^)]*\))?')
COPY = re.compile(r'\bm?(?:Last|Applied|Shown|Was|Told|Reported|Seen|Drawn|Stood|Held|Previous|Prev|Cached|last|applied|shown|was|told|reported|seen|drawn|stood|held|previous|prev|cached)[A-Z]\w*\s*(?:=(?!=)|;)')
DECLARED = re.compile(r'\s+(?:private |protected |public |static |volatile |final |@\w+ )*[\w.<>\[\]]+(?:, ?[\w.<>\[\]]+)* \w+\s*(?:=|;)')
# A pattern that starts with plain letters is searched ten times faster, so these two look back for the word's start.
HOST = re.compile(r'interface (?<!\winterface )(\w*(?:Host|Callbacks?|Listener|Surfaces|Owner|Desktop))\b')
USE = re.compile(r'com\.termux\.(?<!\wcom\.termux\.)([a-z]\w*(?:\.[a-z]\w*)*)\.[A-Z]')
KEYWORDS = ('return ', 'if ', 'if(', 'for ', 'while ', 'throw ', 'else', 'case ', 'new ', 'switch', 'super', 'this', '}', '@Override @', 'import', 'package')


def members(t):
    """The text of what is declared at the class's own level: indented by four."""
    return [l[4:] for l in t.split('\n') if l.startswith('    ') and len(l) > 4 and l[4] not in ' }*' and not l[4:].startswith(KEYWORDS)]


def fields(t):
    found = ((FIELD.search(l), l) for l in members(t) if '(' not in l.split('=')[0])
    return {m.group(1): l for m, l in found if m and m.start() > 0}


def methods(t):
    found = ((METHOD.search(ANNOTATION.sub('', l)), l) for l in members(t) if '=' not in l.split('(')[0])
    return [m.group(1) for m, l in found if m and not l.rstrip().endswith(';')]


def states(t):
    for l in t.split('\n'):
        if l[:4] == '    ' and l[4:12].strip() and (';' in l or '=' in l) and '(' not in l.split('=')[0] and not l.lstrip().startswith(KEYWORDS) \
                and l.index(l.lstrip()) <= 8 and (m := COPY.search(l)) and DECLARED.match(l[:160]):
            yield m.group().split()[0].rstrip(';=')


def body(t, i):
    depth = 0
    for x in re.compile('[{}]').finditer(t, i):
        depth += 1 if x.group() == '{' else -1
        if depth == 0: return t[i:x.start()]
    return t[i:]


def host_methods(cls, t):
    """(interface, method, whether it is a question) of each host, callback and listener interface in a file."""
    for x in HOST.finditer(t):
        lines = body(t, x.start()).split('\n')[1:]; name = x.group(1)
        if name in ('Host', 'Callbacks', 'Listener'): name = cls + '.' + name
        indent = min((len(l) - len(l.lstrip()) for l in lines if l.strip()), default=4)
        for l in lines:
            if len(l) - len(l.lstrip()) != indent: continue
            l = ANNOTATION.sub('', l).replace('default ', '').strip()
            q = METHOD.search(l)
            if not q or '=' in l[:q.start()] or not l[:q.start()].strip(): continue
            yield name, q.group(1), l[:q.start()].split()[-1] != 'void'


def app_files(files):
    """{path: text} of the app's own modules, without the vendors'."""
    return {p: t for p, t in files.items() if not boundaries.mod(p).startswith('vendor:') and p.endswith('.java')}


def inside(p):
    """The path under com/termux, which is the same in every module."""
    return boundaries.SOURCE.match(p)[2].removeprefix('com/termux/')


def count(src):
    """(the lines of structure.txt, the other figures of the baseline)"""
    code = {k: NOISE.sub(lambda m: '\n' * m.group().count('\n') if m.group()[0] == '/' else '""', v) for k, v in src.items()}
    ta = next(p for p in src if inside(p) == 'app/TermuxActivity'); activity = code[ta]; f, m = fields(activity), methods(activity); hand = sorted({x for x in m if HAND.match(x)})
    calls = collections.Counter(re.findall(r'(?<![\w.])(\w+)\(', activity))
    for k, t in code.items():  # a host that left the activity (step 5.1) still makes its calls
        if re.fullmatch(r'app/\w+', inside(k)) and k != ta: calls.update(re.findall(r'\bmActivity\.(\w+)\(', t))
    held = [f'update {h}' for h in hand] + [f'call {h}' for h in hand for _ in range(calls[h] - 1)]
    asks, uses, total, hosts = set(), collections.defaultdict(set), 0, 0
    area = lambda p: '/'.join(os.path.dirname(inside(p)).split('/')[:2])
    for k, t in code.items():
        cls = os.path.basename(k)[:-5]; hosts += len(HOST.findall(t))
        held += [f'state {cls} {s}' for s in states(t)]
        for name, method, question in host_methods(cls, t):
            total += 1
            if question: asks.add((name, method))
        uses[area(k)] |= {'/'.join(i.split('.')[:2]) for i in USE.findall(t)} - {area(k)}
    held += [f'question {n} {q}' for n, q in asks] + [f'pair {a} {b}' for a in uses for b in uses[a] if a < b and a in uses.get(b, ())]
    return held, {
        'TermuxActivity lines': src[ta].count('\n'), 'TermuxActivity fields': len(f),
        'TermuxActivity fields that change': sum(' final ' not in ' ' + l for l in f.values()), 'TermuxActivity methods': len(m),
        'Host, Callback and Listener interfaces': hosts, 'methods in them': total,
        'questions with the same name in 3 or more of them': sum(n >= 3 for n in collections.Counter(q for _, q in asks).values()),
        'files': len(src), 'lines': sum(t.count('\n') for t in src.values()), 'classes over 3,000 lines': sum(t.count('\n') > 3000 for t in src.values())}


def main(args):
    held, other = count(app_files(boundaries.tree()))
    kind = lambda line: line.split()[0]
    if args: return boundaries.hold('structure', held, args, kind, 'NEW raises a count of rule 7 in plan.md')
    for k, v in (collections.Counter(map(kind, held)) | collections.Counter(other)).items(): print(f'{v:>9,}  {k}')


if __name__ == '__main__': sys.exit(main(sys.argv[1:]))
