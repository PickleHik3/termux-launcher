#!/usr/bin/env python3
"""Checks the languages the app is fully translated into (LANGUAGES) against the English texts.

A text the app uses must be in every language, with the same placeholders, the plural forms that
language needs, and as many items in an array. A translation of a text that is gone is reported
too. Texts nothing refers to are skipped, as are ones without a word in them ("%1$d%%").

    scripts/check-translations.py        prints each problem, exits 1 if there is any

It cannot see that an English text changed and its translation did not: change them together.
"""
import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
MODULES = ("app", "termux-shared", "terminal-view")
CODE = MODULES + ("x11-server", "inapp-keyboard", "wayland-host")
LANGUAGES = {
    "pt": {"one", "many", "other"},
    "fr": {"one", "many", "other"},
    "ru": {"one", "few", "many", "other"},
    "es": {"one", "many", "other"},
    "de": {"one", "other"},
}
KINDS = ("string", "plurals", "string-array")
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


def main():
    used = used_names()
    count = 0
    for module in MODULES:
        res = ROOT / module / "src/main/res"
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
                    print(f"{module} {language} {key[1]}: {problem}")
            for key in translated.keys() - english.keys():
                count += 1
                print(f"{module} {language} {key[1]}: the English text is gone")
    print(f"translations: {count} problems")
    return 1 if count else 0


if __name__ == "__main__":
    sys.exit(main())
