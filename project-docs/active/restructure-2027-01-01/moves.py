#!/usr/bin/env python3
"""Checks plan.md's rule 1: a commit marked as a move changes paths, `package` and `import` lines, and nothing else.

    moves.py              every commit of this branch that is marked; scripts/contract-tests.sh runs it
    moves.py BASE..TIP    the same for the commits of TIP that BASE has not; scripts/merge-gated.sh runs it
    moves.py COMMIT...    these, marked or not

A commit is marked by a line of its message that says `Move: pure`. An import may only follow a class that the same
commit moved, or come or go: the same short name from another place is an edit, but for R and BuildConfig, which a file
that moved takes from its new module. A file's mode is an edit too, and a file that is new or gone. In this branch, a
commit that renames a source file and is not marked is named, but it fails nothing. What a merge brought from the
branches in RELEASES is theirs and is not looked at.
"""
import collections, difflib, re, subprocess, sys

SOURCE = re.compile(r'\.(?:java|kt|aidl)$')
MARK = re.compile(r'^Move: pure\s*$', re.M)
RELEASES = ('refs/remotes/origin/v2-redesign', 'refs/remotes/origin/trmx-edition')
LINE = re.compile(r'(package|import(?: static)?)\s+([\w.*]+)\s*;?\s*$')


def git(*args):
    return subprocess.run(['git', *args], capture_output=True, check=True).stdout


def split(path, data):
    """(what must not change, the package, {short name: full names} of the imports)"""
    if not SOURCE.search(path): return data, '', {}
    lines = data.decode(errors='surrogateescape').split('\n'); kept, package, comment = [], '', False
    imports = collections.defaultdict(set)
    for i, l in enumerate(lines):
        m = None if comment else LINE.match(l)
        if m and m[1] == 'package': package = m[2]
        elif m: imports[m[2].split('.')[-1]].add(m[2])
        elif comment or l.lstrip().startswith(('//', '/*')):
            kept.append(l); comment = '*/' not in l and (comment or l.lstrip().startswith('/*'))
        elif l.strip(): return '\n'.join(kept + lines[i:]), package, imports
    return '\n'.join(kept), package, imports


def problems(commit):
    if len(git('rev-list', '--parents', '-1', commit).split()) != 2: return ['is a merge or has no parent, so it is no move']
    raw = git('diff-tree', '-r', '-z', '--no-renames', '--no-commit-id', commit).decode(errors='surrogateescape').split('\0')
    old, new = {}, {}
    for head, path in zip(raw[::2], raw[1::2]):
        mode, mode2, blob, blob2, _ = head[1:].split(' ')
        if mode != '000000': old[path] = (mode, *split(path, git('cat-file', 'blob', blob)))
        if mode2 != '000000': new[path] = (mode2, *split(path, git('cat-file', 'blob', blob2)))
    at = collections.defaultdict(list)
    for p in new.keys() - old.keys(): at[new[p][:2]].append(p)
    name = lambda p: p.rsplit('/', 1)[-1]
    pairs = {p: p for p in old if p in new}
    for p in sorted(old.keys() - new.keys()):
        same = sorted(at[old[p][:2]], key=lambda q: name(q) != name(p))
        if same: pairs[p] = same[0]; at[old[p][:2]].remove(same[0])
    gone = {p for p in old if p not in pairs}; added = new.keys() - set(pairs.values())
    for p in sorted(gone):   # moved and edited: named as one, so that the edit can be shown
        q = next((q for q in sorted(added) if name(q) == name(p)), None)
        if q: pairs[p] = q; gone.discard(p); added.discard(q)
    full = lambda package, p: (package + '.' if package else '') + name(p).rsplit('.', 1)[0]
    moved = [(full(old[p][2], p), full(new[q][2], q)) for p, q in pairs.items() if SOURCE.search(p)]
    moved += [tuple(x.rpartition('.')[0] + '.*' for x in m) for m in moved]   # a wildcard follows its package
    follows = lambda a, b: any((a + '.').startswith(o + '.') and b == n + a[len(o):] for o, n in moved)
    out = [f'{p}: gone, and nothing like it is new' for p in sorted(gone)] + [f'{p}: new, and nothing like it went' for p in sorted(added)]
    for p, q in sorted(pairs.items()):
        (mode, text, _, was), (mode2, text2, _, now) = old[p], new[q]
        if mode != mode2: out.append(f'{q}: its mode went from {mode} to {mode2}')
        if text != text2:
            lines = [] if isinstance(text, bytes) and b'\0' in text + text2 else [
                l for l in difflib.unified_diff(*((t if isinstance(t, str) else t.decode(errors='replace')).split('\n') for t in (text, text2)), n=0, lineterm='')
                if not l.startswith(('---', '+++', '@@'))]
            out.append(f'{q}: edited' + ''.join(f'\n      {l}' for l in lines[:6]) + (f'\n      and {len(lines) - 6} lines more' if len(lines) > 6 else ''))
        for s in sorted(was.keys() & now.keys()):   # two static imports can share a short name
            if p != q and s in ('R', 'BuildConfig'): continue
            went, came = was[s] - now[s], now[s] - was[s]
            out += [f'{q}: {s} was {" ".join(sorted(went))} and is {b}, which this commit did not move' for b in sorted(came) if went and not any(follows(a, b) for a in went)]
    return out


def main(args):
    sys.stdout.reconfigure(errors='backslashreplace')   # a path need not be text
    span = args[0] if len(args) == 1 and '..' in args[0] else None
    commits = [] if span else [git('rev-parse', '--verify', a + '^{commit}').decode().strip() for a in args]
    if span or not args:
        main_branch = subprocess.run(['git', 'config', 'claude.mainBranch'], capture_output=True, text=True).stdout.strip()
        if not span and not main_branch: return print('moves: no claude.mainBranch is set, so this branch has no start')
        theirs = ['^' + r for r in RELEASES if subprocess.run(['git', 'rev-parse', '-q', '--verify', r], capture_output=True).returncode == 0]
        for l in git('log', '--no-merges', '--format=%H %B%x00', span or main_branch + '..HEAD', *theirs).decode(errors='replace').split('\0')[:-1]:
            commit, _, message = l.strip().partition(' ')
            if MARK.search(message): commits.append(commit)
            elif any(SOURCE.search(p) for p in git('diff-tree', '-r', '-M', '--diff-filter=R', '--name-only', '--no-commit-id', commit).decode(errors='replace').splitlines()):
                print('moves: not marked as a move, but it renames sources:', git('log', '-1', '--format=%h %s', commit).decode(errors='replace').strip())
    bad = 0
    for c in commits:
        found = problems(c); bad += bool(found)
        if found: print('NOT A MOVE', git('log', '-1', '--format=%h %s', c).decode(errors='replace').strip(), *found, sep='\n    ')
    print(f'moves: {len(commits)} looked at, {bad} not pure')
    return 1 if bad else 0


if __name__ == '__main__': sys.exit(main(sys.argv[1:]))
