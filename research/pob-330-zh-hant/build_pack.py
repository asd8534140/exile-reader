#!/usr/bin/env python3
"""Build the reviewed zh-Hant-TW dictionaries from a pinned PoB source tree."""

import argparse
import csv
import json
import re
from pathlib import Path

PACK_ROOT = Path(__file__).resolve().parent
POB_COMMIT = "5606cc64fa9f15694e69001a52b90aa968d01a86"
CATEGORIES = ("ui", "calculations")
LUA_LITERAL = re.compile(r'"((?:\\.|[^"\\])*)"')
COLOR_PREFIX = re.compile(r"^(?:\^(?:x[0-9a-fA-F]{6}|[0-9]))+")
MARKUP = re.compile(r"\^(?:x[0-9a-fA-F]{6}|[0-9])|[\r\n\t]")
FORMAT = re.compile(r"%%|%[-+#0 ]*\d*(?:\.\d+)?[cdeEfgGiouqsxX]|\{[^{}]*\}|#")


def dictionaries(source_root):
    source_lines = {}
    exact = {category: {} for category in CATEGORIES}
    global_lookup = {}
    with (PACK_ROOT / "review.tsv").open(encoding="utf-8", newline="") as stream:
        for row in csv.DictReader(stream, delimiter="\t"):
            category = row["category"]
            path = row["pob_path"]
            line_number = int(row["line"])
            location = f"{path}:{line_number}"
            if path not in source_lines:
                source_lines[path] = (source_root / path).read_text(encoding="utf-8").splitlines()
            lines = source_lines[path]
            if not 1 <= line_number <= len(lines):
                raise ValueError(f"Source line missing at {location}")
            line = lines[line_number - 1]
            literal = row["lua_literal"]
            if literal not in LUA_LITERAL.findall(line):
                raise ValueError(f"PoB source literal changed at {location}: {literal!r}")

            english = COLOR_PREFIX.sub("", literal)
            if row["transform"] == "label_colon":
                stat = re.search(r'\bstat = "([^"]+)"', line)
                if not stat or stat.group(1) != row["original_id"]:
                    raise ValueError(f"PoB stat key changed at {location}")
                english += ":"
            elif row["transform"] != "display":
                raise ValueError(f"Unknown source transform at {location}")

            translation = row["zh-Hant-TW"]
            if english != row["english"] or not translation.strip():
                raise ValueError(f"Invalid exact entry at {location}")
            if MARKUP.search(english) or MARKUP.search(translation):
                raise ValueError(f"Unsupported markup inside exact entry at {location}")
            if FORMAT.findall(english) != FORMAT.findall(translation):
                raise ValueError(f"Changed format placeholders at {location}")
            previous = global_lookup.setdefault(english, (category, translation))
            if previous != (category, translation):
                raise ValueError(f"Conflicting global exact entry: {english!r}")
            exact[category][english] = translation

    if not all(exact.values()):
        raise ValueError("Each shipped dictionary must contain reviewed entries")
    return exact


def outputs(source_root):
    exact = dictionaries(source_root)
    result = {}
    characters = set()
    for category in CATEGORIES:
        entries = dict(sorted(exact[category].items()))
        for text in entries.values():
            characters.update(text)
        pack = {
            "meta": {
                "game": "poe1",
                "pobVersion": "2.69.0",
                "locale": "zh-Hant-TW",
                "packVersion": 1,
                "source": "manual",
                "pobCommit": POB_COMMIT,
                "treeVersion": "3.30",
            },
            "exact": entries,
            "patterns": [],
        }
        result[f"assets/poe1/zh-Hant-TW/{category}.json"] = (
            json.dumps(pack, ensure_ascii=False, indent=2) + "\n"
        )
    result["glyphs.txt"] = "".join(sorted(characters)) + "\n"
    if sum(len(value.encode("utf-8")) for name, value in result.items()
           if name.startswith("assets/")) > 10_000_000:
        raise ValueError("JSON assets exceed the uncompressed size budget")
    return result, exact


def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("pob_source", type=Path, help=f"upstream PoB checkout at {POB_COMMIT}")
    cli.add_argument("--check", action="store_true", help="verify saved outputs byte for byte")
    args = cli.parse_args()
    result, exact = outputs(args.pob_source)
    for name, contents in result.items():
        path = PACK_ROOT / name
        expected = contents.encode("utf-8")
        if args.check:
            if path.read_bytes() != expected:
                raise SystemExit(f"Out-of-date output: {name}")
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(expected)
    print(", ".join(f"{name}={len(exact[name])}" for name in CATEGORIES))


if __name__ == "__main__":
    main()
