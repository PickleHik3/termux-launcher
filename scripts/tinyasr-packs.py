#!/usr/bin/env python3
"""Writes the table of app/src/main/java/com/termux/ai/TinyAsrPackTable.java: every language pack of
litert-community/TinyASR at one revision, with the size and SHA-256 of each file the CPU engine needs.

    scripts/tinyasr-packs.py REVISION > app/src/main/java/com/termux/ai/TinyAsrPackTable.java

The large files' hashes come from the Hugging Face API (LFS); config.json and tokens.json are plain git
blobs there, so they are downloaded and hashed. The languages are the pack's own list in config.json.
"""
import concurrent.futures
import hashlib
import json
import sys
import urllib.request

REPO = "litert-community/TinyASR"
FILES = ["encoder_int4.tflite", "decoder.tflite", "joiner.tflite", "config.json", "tokens.json"]


def get(url):
    with urllib.request.urlopen(url, timeout=60) as response:
        return response.read()


def main():
    revision = sys.argv[1]
    tree = json.loads(get(f"https://huggingface.co/api/models/{REPO}/tree/{revision}?recursive=true"))
    size = {x["path"]: x["size"] for x in tree if x["type"] == "file"}
    lfs = {x["path"]: x["lfs"]["oid"] for x in tree if x.get("lfs")}
    packs = sorted({p.split("/")[0] for p in size if p.endswith("/" + FILES[0])})

    def small(path):
        return path, get(f"https://huggingface.co/{REPO}/resolve/{revision}/{path}")

    with concurrent.futures.ThreadPoolExecutor(8) as pool:
        blobs = dict(pool.map(small, [f"{p}/{f}" for p in packs for f in FILES if f"{p}/{f}" not in lfs]))
    rows = []
    for pack in packs:
        text = json.loads(blobs[f"{pack}/config.json"])["text_config"]
        count = json.loads(blobs[f"{pack}/config.json"])["runtime_config"]["n_langs"]
        names = [text[f"lang.{i}"] for i in range(count)]
        files = []
        for name in FILES:
            path = f"{pack}/{name}"
            files.append(f"{size[path]} {lfs.get(path) or hashlib.sha256(blobs[path]).hexdigest()}")
        rows.append(f'        "{pack}|{" ".join(names)}|{"|".join(files)}"')
    print("""package com.termux.ai;

/**
 * Every language pack of {@code litert-community/TinyASR} at {@link #REVISION}: its folder there, the
 * languages it hears, then the size and SHA-256 of each file in {@link TinyAsrPacks#FILES}'s order.
 * Written by {@code scripts/tinyasr-packs.py}; read through {@link TinyAsrPacks}.
 */
final class TinyAsrPackTable {
    static final String REPOSITORY = "%s";
    static final String REVISION = "%s";

    static final String[] ROWS = {
%s
    };

    private TinyAsrPackTable() {}
}""" % (REPO, revision, ",\n".join(rows)))


main()
