#!/usr/bin/env python3
"""Rebuild the v1.7.9 item-database assets from ExileAppraiser v0.3.13 data/poe1.

The Lite hand-off omitted the generated files.  This generator recreates them from the
pinned upstream data with the row formats read by EquipmentHints.java and ItemEvidence.java:

  base-categories.tsv   refName <TAB> craftable.category                (ITEM namespace, en)
  gem-catalog.tsv       lang <TAB> name <TAB> refName                    (GEM namespace)
  poe1-330.tsv.gz       I <TAB> lang <TAB> namespace <TAB> name <TAB> refName <TAB> unique base
                        S <TAB> lang <TAB> primary trade type <TAB> matcher <TAB> ref <TAB> ids

Usage: build_itemdb.py <exile-appraiser>/data/poe1 <android-reader>/assets/itemdb
"""
import gzip
import json
import sys
from pathlib import Path

TYPE_ORDER = ["explicit", "implicit", "fractured", "crafted", "enchant", "scourge", "veiled", "imbued", "pseudo", "sanctum"]
data, out = Path(sys.argv[1]), Path(sys.argv[2])
out.mkdir(parents=True, exist_ok=True)


def rows(lang, name):
    with open(data / lang / name, encoding="utf-8") as source:
        for line in source:
            if line.strip():
                yield json.loads(line)


def clean(text):
    return text.replace("\t", " ").replace("\n", " ").strip()


categories = {}
for item in rows("en", "items.ndjson"):
    if item["namespace"] == "ITEM" and item.get("craftable", {}).get("category"):
        categories[item["refName"]] = item["craftable"]["category"]
(out / "base-categories.tsv").write_text(
    "".join(f"{ref}\t{cat}\n" for ref, cat in sorted(categories.items())), encoding="utf-8")

gems, database = [], []
for lang in ("cmn-Hant", "en"):
    for item in rows(lang, "items.ndjson"):
        ns = item["namespace"]
        if ns == "GEM":
            gems.append(f"{lang}\t{clean(item['name'])}\t{clean(item['refName'])}\n")
        if ns in ("ITEM", "UNIQUE"):
            base = item.get("unique", {}).get("base", "") if ns == "UNIQUE" else ""
            database.append("\t".join(["I", lang, ns, clean(item["name"]), clean(item["refName"]), clean(base)]) + "\n")
    for stat in rows(lang, "stats.ndjson"):
        ids_by_type = stat.get("trade", {}).get("ids", {})
        kinds = sorted(ids_by_type, key=lambda k: TYPE_ORDER.index(k) if k in TYPE_ORDER else 99)
        if not kinds:
            continue
        ids = ",".join(i for k in kinds for i in ids_by_type[k])
        seen = set()
        for matcher in stat.get("matchers", []):
            text = clean(matcher["string"])
            if not text or text in seen:
                continue
            seen.add(text)
            database.append("\t".join(["S", lang, kinds[0], text, clean(stat["ref"]), ids]) + "\n")

(out / "gem-catalog.tsv").write_text("".join(gems), encoding="utf-8")
with gzip.GzipFile(out / "poe1-330.tsv.gz", "wb", mtime=0) as target:
    target.write("".join(database).encode("utf-8"))
print(len(categories), "bases;", len(gems), "gem rows;", len(database), "database rows")
