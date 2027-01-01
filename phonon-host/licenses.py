#!/usr/bin/env python3
"""Writes the "Phonon engine" section of THIRD_PARTY_LICENSES.txt: the licence text of every Rust
package linked into libtlphonon.so, from Cargo.lock and the sources cargo downloaded. Run by
scripts/build-phonon-host.sh. Packages with the same text share one copy of it."""
import json
import re
import subprocess
from pathlib import Path

HERE = Path(__file__).resolve().parent
OUT = HERE.parent / "THIRD_PARTY_LICENSES.txt"
TITLE = "===== Phonon engine: Rust crates ====="
RULE = "-" * 78
# Published without a licence file: the text is in the repository they come from.
FROM_REPOSITORY = json.loads((HERE / "licenses-missing.json").read_text())


def linked():
    meta = json.loads(subprocess.run(
        ["cargo", "metadata", "--format-version", "1", "--locked", "--filter-platform", "aarch64-linux-android"],
        cwd=HERE, check=True, capture_output=True, text=True).stdout)
    packages = {p["id"]: p for p in meta["packages"]}
    nodes = {n["id"]: n for n in meta["resolve"]["nodes"]}
    seen, todo = set(), [meta["resolve"]["root"]]
    while todo:
        node = todo.pop()
        if node in seen:
            continue
        seen.add(node)
        for dep in nodes[node]["deps"]:
            macro = any("proc-macro" in t["kind"] for t in packages[dep["pkg"]]["targets"])
            if not macro and any(kind["kind"] is None for kind in dep["dep_kinds"]):
                todo.append(dep["pkg"])
    seen.remove(meta["resolve"]["root"])
    return sorted((packages[i] for i in seen), key=lambda p: (p["name"], p["version"]))


def text_of(package):
    folder = Path(package["manifest_path"]).parent
    files = [f for f in sorted(folder.iterdir())
             if f.is_file() and re.match(r"(licen[cs]e|copying|unlicense)", f.name, re.I)]
    mit = [f for f in files if "mit" in f.name.lower()]
    plain = [f for f in files if not re.search(r"apache|bsl|boost|zlib|bsd|unlicense", f.name, re.I)]
    for chosen in (mit, plain, files):
        if chosen:
            return "\n".join(f.read_text(errors="replace").strip() for f in chosen[:1])
    entry = FROM_REPOSITORY.get(package["name"])
    if entry is None:
        raise SystemExit(f"no licence text for {package['name']} {package['version']} ({package['license']})")
    return entry.strip()


def section():
    texts = {}
    for package in linked():
        text = "\n".join(line.rstrip() for line in text_of(package).replace("\r\n", "\n").splitlines())
        texts.setdefault(text, []).append(package)
    out = [TITLE, "", "libtlphonon.so statically links the Rust standard library and the crates below. Where a",
           "crate offers a choice of licenses it is used under MIT if MIT is offered, otherwise under",
           "its first listed license. Generated from phonon-host/Cargo.lock by phonon-host/licenses.py.", ""]
    for text, packages in texts.items():
        out.append(RULE)
        for p in packages:
            out.append(f"{p['name']} {p['version']} — {p['license']} — {p['repository'] or 'https://crates.io/crates/' + p['name']}")
        out += ["", text, ""]
    return "\n".join(out) + "\n"


whole = OUT.read_text()
start = whole.find(TITLE)
if start >= 0:
    after = whole.find("\n===== ", start)
    whole = whole[:start] + (whole[after + 1:] if after >= 0 else "")
OUT.write_text(whole.rstrip("\n") + "\n\n\n" + section())
