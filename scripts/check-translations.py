#!/usr/bin/env python3
"""Checks the languages the app is fully translated into (LANGUAGES) against the English texts.

A text the app uses must be in every language, with the same placeholders, the plural forms that
language needs, and as many items in an array. A translation of a text that is gone is reported
too. Texts nothing refers to are skipped, as are ones without a word in them ("%1$d%%").

    scripts/check-translations.py               prints each problem, exits 1 if there is any
    scripts/check-translations.py --since REF   lists what the changes since REF may have left behind

The list is for reading, not a pass or a fail: English texts whose words changed while a translation
stayed as it was, and places in the app's texts, the code and the guide that still say
a text's old words. Old words of three words or fewer turn up everywhere, so those are looked for only where they are
marked as a label (**Skip**, "Skip", `Skip`, Settings › Skip); an unmarked one is yours to find.
"""
import re
import subprocess
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
SOURCES = ("app/src/main", "app/src/trmx", "termux-shared/src/main", "terminal-view/src/main")
CODE = ("app", "termux-shared", "terminal-view", "x11-server", "inapp-keyboard", "wayland-host")
LANGUAGES = {
    "pt": {"one", "many", "other"},
    "fr": {"one", "many", "other"},
    "ru": {"one", "few", "many", "other"},
    "es": {"one", "many", "other"},
    "de": {"one", "other"},
}
KINDS = ("string", "plurals", "string-array")
# Where the app's own words are quoted. Not project-docs, docs/adr and docs/research: records keep the words of their day.
QUOTING = ("docs/en", "scripts", "*.md", "app/src/main/assets", ":(glob)*/src/*/java/**",
           ":(glob)*/src/main/res/values/*.xml",
           ":!project-docs", ":!docs/adr", ":!docs/research")
PLACEHOLDER = re.compile(r"%(?:\d+\$)?[-.\d]*[a-zA-Z]|%%")
REFERENCE = re.compile(r"@(?:\w+:)?string/[\w.]+")
USE = re.compile(r"(?:R\.(?:string|plurals|array)\.|@(?:\w+:)?(?:string|plurals|array)/)([\w.]+)")


def used_names():
    names = set()
    for module in CODE:
        for path in (ROOT / module / "src").rglob("*"):
            if path.suffix not in (".java", ".kt", ".xml") or "est" in path.relative_to(ROOT).parts[2]:
                continue
            if "/res/values-" in path.as_posix():
                continue
            names.update(n.replace(".", "_") for n in USE.findall(path.read_text(errors="ignore")))
    return names


def read(folder):
    """{(kind, name): element} of every text in a values folder."""
    texts = {}
    for path in sorted(folder.glob("*.xml")):
        for e in ET.parse(path).getroot():
            if e.tag in KINDS and e.get("translatable") != "false":
                texts[(e.tag, e.get("name"))] = e
    return texts


def text(e):
    return "".join(e.itertext())


def has_words(s):
    s = REFERENCE.sub("", PLACEHOLDER.sub("", s))
    return re.search(r"[A-Za-z]", re.sub(r"\\n|\\u[0-9a-fA-F]{4}", "", s)) is not None


def needs_translation(kind, name, e):
    if kind == "string-array":
        return not name.endswith("_values") and any(
            has_words(text(i)) and not re.fullmatch(r"\d[\d.]* (?:ms|s)", text(i)) for i in e)
    return has_words(text(e))


def placeholders(s):
    return sorted(set(PLACEHOLDER.findall(s)))


def tags(e):
    """The styles inside a text (<b>, <i>): a headline's accent words are one."""
    return sorted({child.tag for child in e.iter() if child is not e})


def stray_percent(s):
    return PLACEHOLDER.search(s) and "%" in PLACEHOLDER.sub("", s)


def problems_in(kind, english, translated, forms):
    if kind == "string":
        if placeholders(text(english)) != placeholders(text(translated)):
            yield f"placeholders {placeholders(text(translated))}, not {placeholders(text(english))}"
        if tags(english) != tags(translated):
            yield f"styles {tags(translated)}, not {tags(english)}"
    elif kind == "plurals":
        found = {i.get("quantity"): text(i) for i in translated}
        if set(found) != forms:
            yield f"plural forms {sorted(found)}, not {sorted(forms)}"
        # Every form, "one" too: it also counts 0 in French and 21 in Russian.
        wanted = placeholders(" ".join(text(i) for i in english))
        for quantity, form in found.items():
            if placeholders(form) != wanted:
                yield f"{quantity}: placeholders {placeholders(form)}, not {wanted}"
    elif len(translated) != len(english):
        yield f"{len(translated)} items, not {len(english)}"
    for item in [translated, *translated]:
        if stray_percent(text(item)):
            yield "a lone % in a formatted text needs to be %%"
        if re.search(r"(?<!\\)['\"]", item.text or ""):
            yield "a straight quote or apostrophe needs a backslash"


def git(*args):
    return subprocess.run(["git", "-C", str(ROOT), *args], capture_output=True, text=True).stdout


def texts_at(ref, paths):
    """{(kind, name): its words} of the texts in these files, at a commit or (None) as they are now."""
    out = {}
    for path in paths:
        try:
            xml = git("show", f"{ref}:{path}") if ref else (ROOT / path).read_text()
            root = ET.fromstring(xml)
        except (ET.ParseError, OSError):  # not there on this side
            continue
        for e in root:
            if e.tag in KINDS and e.get("translatable") != "false":
                words = [text(i) for i in e] if len(e) and e.tag != "string" else [text(e)]
                out[(e.tag, e.get("name"))] = [" ".join(re.sub(r"\\(['\"@?])", r"\1", w).split()) for w in words]
    return out


def bare(words):
    """What was said, without case, hyphens and punctuation: a change of those needs no new translation."""
    return [re.sub(r"[^\w%]+", " ", w).strip().lower() for w in words]


def as_written(words):
    """A pattern for these words in prose, or in a resource file with its escapes."""
    return re.escape(words).replace("'", r"\\?'").replace('"', r'\\?"').replace(r"\&", "&(?:amp;)?")


def old_words_pattern(old):
    """Finds these words where they stand for the text, or None for a text too short to look for."""
    words = as_written(old)
    if len(old.split()) > 3:
        return re.compile(rf"\b{words}(?!\w)", re.I)
    if not re.search(r"[A-Za-z]{3}", old):
        return None
    return re.compile(rf"\*\*{words}\*\*|[\"“`]{words}\\?[\"”`]|[›>] {words}(?!\w)|(?<!\w){words} [›>]")


def left_behind(ref):
    base = git("merge-base", ref, "HEAD").strip()
    if not base:
        print(f"wording: no commit in common with {ref}")
        return
    changed, said_now, kept = {}, set(), []
    for source in SOURCES:
        folder = f"{source}/res/values"
        paths = git("diff", "--name-only", base, "--", folder).split()
        if not paths:
            continue
        before, after = texts_at(base, paths), texts_at(None, paths)
        differ = {key: words for key, words in before.items() if after.get(key) != words}
        changed.update(differ)
        everywhere = [p.relative_to(ROOT).as_posix() for p in (ROOT / folder).glob("*.xml")]
        said_now.update(w for words in texts_at(None, everywhere).values() for w in words)
        reworded = {key for key in differ if key in after and bare(differ[key]) != bare(after[key])}
        languages = {key: [] for key in reworded}
        for language in LANGUAGES:
            files = [p.replace("/values/", f"/values-{language}/") for p in paths]
            was, stayed = texts_at(base, files), texts_at(None, files)
            for key in reworded & was.keys():
                if was[key] == stayed.get(key):
                    languages[key].append(language)
        kept += [f"  {key[1]} ({' '.join(ls)}): {differ[key][0][:70]!r} is now {after[key][0][:70]!r}"
                 for key, ls in sorted(languages.items()) if ls]
    if kept:
        print("wording: the English changed and these translations did not; still right?", *kept, sep="\n")

    old = {w.rstrip(".…"): key[1] for key, words in changed.items() for w in words if w not in said_now}
    find = {w: p for w in old if (p := old_words_pattern(w))}
    stand = []
    if find:
        wanted = "|".join(as_written(w) for w in find)  # one pattern: git takes seconds for many
        grep = subprocess.run(["git", "-C", str(ROOT), "grep", "-nIiP", "--untracked", wanted, "--", *QUOTING],
                              capture_output=True, text=True)
        if grep.returncode > 1:
            print(f"wording: could not look for the old words: {grep.stderr.strip()}")
        for path, n, said in (line.split(":", 2) for line in grep.stdout.split("\n") if line):
            stand += [f"  {path}:{n}: {m[0]!r} ({old[w]})" for w, p in find.items()
                      if (m := p.search(said)) and f'name="{old[w]}"' not in said]
    if stand:
        print("wording: these places still say a text's old words", *stand, sep="\n")


def main():
    if len(sys.argv) == 3 and sys.argv[1] == "--since":
        left_behind(sys.argv[2])
        return 0
    used = used_names()
    count = 0
    for source in SOURCES:
        res = ROOT / source / "res"
        english = read(res / "values")
        for language, forms in LANGUAGES.items():
            translated = read(res / f"values-{language}")
            for key, e in english.items():
                if key in translated:
                    found = list(problems_in(key[0], e, translated[key], forms))
                elif key[1].replace(".", "_") in used and needs_translation(*key, e):
                    found = ["not translated"]
                else:
                    found = []
                for problem in found:
                    count += 1
                    print(f"{source} {language} {key[1]}: {problem}")
            for key in translated.keys() - english.keys():
                count += 1
                print(f"{source} {language} {key[1]}: the English text is gone")
    print(f"translations: {count} problems")
    return 1 if count else 0


if __name__ == "__main__":
    sys.exit(main())
