#!/usr/bin/env python3
"""Combine the existing UI assets with locally authorised game dictionaries."""

import argparse
from collections import defaultdict
import json
from pathlib import Path

from build import POB, STAGES, sha, write_json

CORE = ("ui", "calculations")
MAX_BYTES = 10_000_000


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--core", type=Path, required=True)
    parser.add_argument("--generated", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    dictionaries = {}
    values = defaultdict(dict)
    for stage in (*CORE, *STAGES):
        directory = args.core if stage in CORE else args.generated
        data = json.loads((directory / f"{stage}.json").read_bytes())
        meta = data["meta"]
        version = 1 if stage in CORE else STAGES[stage]
        expected = {"pobCommit": POB, "pobVersion": "2.69.0", "treeVersion": "3.30",
                    "locale": "zh-Hant-TW", "packVersion": version, "game": "poe1"}
        if any(meta.get(key) != value for key, value in expected.items()) or data["patterns"]:
            raise ValueError(f"Incompatible release dictionary: {stage}")
        dictionaries[stage] = data
        for en, zh in data["exact"].items():
            values[en][stage] = zh

    collisions = {}
    for english, matches in values.items():
        translated = set(matches.values())
        if len(translated) > 1:
            collisions[english] = matches
        chosen = next((stage for stage in CORE if stage in matches), None)
        if chosen is None and len(translated) == 1:
            chosen = next(iter(matches))
        for stage in matches:
            if stage != chosen:
                del dictionaries[stage]["exact"][english]

    out = args.output
    payload = out / "runtime"
    payload.mkdir(parents=True, exist_ok=True)
    files = {}
    glyphs = set()
    for name, data in dictionaries.items():
        path = payload / f"{name}.json"
        files[path.name] = write_json(path, data)
        glyphs.update("".join(data["exact"].values()))
    total = sum((payload / name).stat().st_size for name in files)
    if total > MAX_BYTES:
        raise ValueError(f"Runtime dictionaries are {total} bytes, above {MAX_BYTES}")
    glyph_file = out / "glyphs.txt"
    glyph_file.write_text("".join(sorted(glyphs)) + "\n", encoding="utf-8")
    write_json(out / "collision-review.json", collisions)
    write_json(out / "assembly.report.json", {
        "runtimeJsonBytes": total, "runtimeKeys": sum(len(d["exact"]) for d in dictionaries.values()),
        "crossDictionaryConflicts": len(collisions), "runtimeFilesSha256": files,
        "glyphsSha256": sha(glyph_file.read_bytes()),
    })


if __name__ == "__main__":
    main()
