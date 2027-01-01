#!/usr/bin/env python3
"""Checks the docs against the tree, and writes the two lists that are made from them.

    scripts/check-docs.py           prints each problem, exits 1 if there is any
    scripts/check-docs.py --write   first rewrites the lists: the table in GLOSSARY-MAP.md from
                                    docs/glossary/*.md, and docs/adr/README.md from the ADRs

What is checked:
- an inline link in a Markdown file, [text](path), leads to a file that is there, and its #anchor to a heading in it;
- a docs/ or project-docs/ .md path named in the code or in a living doc is there. Records (RECORDS)
  may name a deleted document: they keep the words of their day, and git history has the file;
- every ADR has a number of its own, a status and a date, and every ADR named by its number is there;
- a term is defined in one glossary file;
- the two lists are up to date.
"""
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
ADR = ROOT / "docs/adr"
ADR_INDEX = ADR / "README.md"
GLOSSARY = ROOT / "docs/glossary"
MAP = ROOT / "GLOSSARY-MAP.md"
RECORDS = ("docs/adr/", "docs/research/", "project-docs/")
# Not ours to check: other projects' files, and recorded output the tests read.
SKIP = (".agents/", ".claude/", "app/src/test/resources/", "LICENSES/")
# These name made-up pages, in a repository they build for themselves; so do the unit tests.
MADE_UP_PATHS = ("scripts/test_cut_prerelease.sh", "scripts/test_merge_gated.sh")
CODE = (".java", ".kt", ".rs", ".gradle", ".sh", ".py", ".yml", ".xml", ".steps")
STATUSES = ("proposed", "accepted", "superseded", "retired")
BEGIN = "<!-- made by scripts/check-docs.py --write: change docs/glossary/, not this table -->"
END = "<!-- end of the made table -->"

LINK = re.compile(r"\]\(<?([^()\s>]+)>?(?:\s+\"[^\"]*\")?\)")
DOC_PATH = re.compile(r"docs/([\w./-]+)\.md\b")
DOCS_FOLDER = re.compile(r"(?:(?:en|adr|glossary|research|agents)/)?[\w.-]+$")
ADR_NUMBERS = re.compile(r"\bADRs?[ -](\d{4}\b(?:(?:,? and |,? or | to |, )0\d{3}\b)*)")
TERM = re.compile(r"\*\*(.+?)\*\*(?:(?:,? or |, | / )(?=\*\*))?")


def tracked():
    out = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, text=True, check=True)
    return [p for p in out.stdout.split("\0") if p and not p.startswith(SKIP) and (ROOT / p).is_file()]


def without_fences(text):
    """The text with fenced code blanked, line for line."""
    lines, fence = [], None
    for line in text.split("\n"):
        mark = re.match(r"\s*(`{3,}|~{3,})(.*)", line)
        if fence is not None:
            # Closed by its own mark alone on a line, at least as long: a longer one can show a shorter one.
            if mark and mark[1].startswith(fence) and not mark[2].strip():
                fence = None
            line = ""
        elif mark:
            fence = mark[1]
            line = ""
        lines.append(line)
    return "\n".join(lines)


def anchors(path, cache={}):
    """The anchors GitHub gives a page's headings, and the ones written by hand."""
    if path not in cache:
        text = without_fences(path.read_text())
        found = set(re.findall(r"<a\s+(?:id|name)=\"([^\"]+)\"", text))
        seen = {}
        for heading in re.findall(r"^#{1,6}\s+(.*?)(?:\s+#+)?\s*$", text, re.M):
            heading = re.sub(r"\[([^\]]*)\]\([^)]*\)", r"\1", heading)
            heading = re.sub(r"(?<!\w)_([^_]+)_(?!\w)", r"\1", heading)
            slug = re.sub(r"[^\w\- ]", "", heading.strip().lower()).replace(" ", "-")
            count = seen.get(slug, 0)
            seen[slug] = count + 1
            found.add(f"{slug}-{count}" if count else slug)
        cache[path] = found
    return cache[path]


def doc_paths(text):
    """(position, path) of each docs/ or project-docs/ page named, as seen from the root."""
    for m in DOC_PATH.finditer(text):
        before = re.search(r"[\w./-]*$", text[max(0, m.start() - 80):m.start()])[0]
        while before.startswith("../"):
            before = before[3:]
        # Another docs/ folder, such as another repository's in a URL, is not ours.
        if before == "project-" or before == "" and DOCS_FOLDER.match(m[1]):
            yield m.start(), before + m[0]


def check_links(name, text, problems):
    text = re.sub(r"`[^`\n]*`", lambda m: " " * len(m[0]), without_fences(text))
    for m in LINK.finditer(text):
        target, _, anchor = m[1].partition("#")
        if re.match(r"[a-z][a-z0-9+.-]*:", m[1], re.I) or target.startswith("/"):
            continue
        at = f"{name}:{text.count(chr(10), 0, m.start()) + 1}"
        path = (ROOT / name).parent / target if target else ROOT / name
        if not path.exists():
            problems.append(f"{at}: nothing at the link {m[1]}")
        elif anchor and path.suffix == ".md" and anchor not in anchors(path.resolve()):
            problems.append(f"{at}: no heading for the link {m[1]}")


def adrs(problems):
    """[(number, path, title, front matter)] in order."""
    found = []
    for path in sorted(ADR.glob("*.md")):
        if path == ADR_INDEX:
            continue
        name = path.relative_to(ROOT)
        number = re.match(r"(\d{4})-[a-z0-9-]+\.md$", path.name)
        if not number:
            problems.append(f"{name}: an ADR is named 1234-what-was-decided.md")
            continue
        text = path.read_text()
        head = re.match(r"---\n(.*?)\n---\n", text, re.S)
        meta = dict(re.findall(r"^([\w-]+):[ \t]*(.*)$", head[1], re.M)) if head else {}
        if not re.match(rf"(?:{'|'.join(STATUSES)})\b", meta.get("status", "")):
            problems.append(f"{name}: its front matter needs a status: {', '.join(STATUSES)}")
        if not re.fullmatch(r"\d{4}-\d\d-\d\d", meta.get("date", "")):
            problems.append(f"{name}: its front matter needs a date: YYYY-MM-DD")
        title = re.search(r"^# (?:\d{4}[.:] )?(.+)$", text, re.M)
        if not title:
            problems.append(f"{name}: no title")
        found.append((number[1], path, title[1] if title else path.stem, meta))
    for (one, a, *_), (two, b, *_) in zip(found, found[1:]):
        if one == two:
            problems.append(f"docs/adr: {a.name} and {b.name} share a number; the newer one takes the next free")
    return found


def named(text):
    """The ADRs a front matter line is about: not the ones in the brackets that say what of them."""
    while (outer := re.sub(r"\([^()]*\)", "", text)) != text:
        text = outer
    return re.findall(r"(?<![\w-])0\d{3}\b", text)


def adr_index(found, problems):
    """An amendment counts from either side: the newer record's amends and supersedes, or the older one's amended-by."""
    files = {number: path.name for number, path, *_ in found}
    amended = {number: set() for number in files}
    gone = {number for number, _, _, meta in found if meta.get("status", "").startswith("superseded")}
    for number, path, _, meta in found:
        for field in ("status", "amended-by", "amends", "supersedes"):
            for other in named(meta.get(field, "")):
                if other not in files:
                    problems.append(f"{path.relative_to(ROOT)}: its {field} names {other}, and there is no such ADR")
                elif field in ("amends", "supersedes"):
                    amended[other].add(number)
                else:
                    amended[number].add(other)

    def links(numbers):
        return ", ".join(f"[{n}]({files[n]})" + (" (superseded)" if n in gone else "") for n in numbers)

    rows = []
    for number, path, title, meta in found:
        status = meta.get("status", "")
        word = status.split(" ")[0].strip(";,")
        by = [n for n in named(status) if n in files]
        if word == "superseded":
            word += " by " + links(by) if by else ""
        elif amended[number]:
            word += ", changed by " + links(sorted(amended[number]))
        rows.append(f"| [{number}]({path.name}) | {title.replace('|', chr(92) + '|')} | {word} |")
    return """# Decisions

<!-- made by scripts/check-docs.py --write: change the ADRs, not this page -->

Why the launcher is the way it is, one decision per record. A superseded record no longer holds: read
the one that replaced it. One that says "changed by" holds but for what the newer records say; the newest
wins. Some records name specs and research that are deleted since; find one with
`git log --all -- <path>`. How to add a record is in [CONTRIBUTING.md](../../CONTRIBUTING.md#docs).

| ADR | Decision | Status |
|---|---|---|
""" + "\n".join(rows) + "\n"


def glossary_terms(path):
    """The terms a glossary file defines: a paragraph that opens in bold."""
    terms = []
    lines = without_fences(path.read_text()).split("\n")
    for before, line in zip([""] + lines, lines):
        if before.strip() or not line.startswith("**"):
            continue
        at = 0
        while m := TERM.match(line, at):
            terms.append(m[1])
            at = m.end()
    return sorted(terms, key=str.casefold)


def glossary_map(problems):
    text = MAP.read_text()
    if text.count(BEGIN) != 1 or text.count(END) != 1:
        problems.append("GLOSSARY-MAP.md: the marks round its table are gone")
        return text
    rows, home = [], {}
    for path in sorted(GLOSSARY.glob("*.md")):
        terms = glossary_terms(path)
        for term in terms:
            if term.casefold() in home:
                problems.append(f"docs/glossary: {term} is defined in {home[term.casefold()]} and in {path.name}")
            home[term.casefold()] = path.name
        rows.append(f"| [{path.stem}](docs/glossary/{path.name}) | {', '.join(terms)} |")
    table = "\n".join([BEGIN, "", "| File | Terms |", "|---|---|", *rows, "", END])
    return text[:text.index(BEGIN)] + table + text[text.index(END) + len(END):]


def main():
    if sys.argv[1:] not in ([], ["--write"]):
        sys.exit(__doc__)
    write = bool(sys.argv[1:])
    problems = []
    found = adrs(problems)
    for path, text in ((ADR_INDEX, adr_index(found, problems)), (MAP, glossary_map(problems))):
        if path.exists() and path.read_text() == text:
            continue
        if write:
            path.write_text(text)
            print(f"wrote {path.relative_to(ROOT)}")
        else:
            problems.append(f"{path.relative_to(ROOT)}: out of date. Run scripts/check-docs.py --write and commit it")

    numbers = {number for number, *_ in found}
    for name in tracked():
        markdown = name.endswith(".md")
        if not markdown and not name.endswith(CODE):
            continue
        text = (ROOT / name).read_text(errors="ignore")
        if markdown:
            check_links(name, text, problems)
        for m in ADR_NUMBERS.finditer(text):
            for number in re.findall(r"\d{4}", m[1]):
                if number not in numbers:
                    problems.append(f"{name}:{text.count(chr(10), 0, m.start()) + 1}: there is no ADR {number}")
        if name.startswith(RECORDS) or name in MADE_UP_PATHS or "/src/test/" in name:
            continue
        for at, path in doc_paths(text):
            # The skills are packed with the guide beside them, as docs/ (scripts/pack-agent-skills.sh).
            there = path.replace("docs/", "docs/en/", 1) if name.startswith("resources/agent-skills/") else path
            if not (ROOT / there).exists():
                problems.append(f"{name}:{text.count(chr(10), 0, at) + 1}: there is no {path}")
    for problem in problems:
        print(problem)
    print(f"docs: {len(problems)} problem{'' if len(problems) == 1 else 's'}")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
