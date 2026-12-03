#!/usr/bin/env python3
"""Build natural prefix/suffix tier ladders from a pinned Path of Building checkout.

Inputs (PoB commit 0d3691db2f99f415a249d2ea3dc362d8af2b68db, src/Data):
  ModExplicit.lua  explicit mod pool with level, group, spawn weights and trade hashes
  Bases/*.lua      item bases with their spawn tags

Outputs into <android-reader>/assets/itemdb:
  tier-ladders.tsv.gz  B <TAB> base refName <TAB> tag-set id
                       T <TAB> tag-set id <TAB> trade id <TAB> tier <TAB> level <TAB> min <TAB> max <TAB> prefix|suffix
  rare-roll-bands.tsv  category <TAB> trade id <TAB> level <TAB> min <TAB> max   (legacy v1.7.9 format)

Only single-stat mods whose one value is a single "(a-b)" or fixed integer are ranked.  Tier 1 is
the highest-level mod of a group that can spawn on that tag set, matching the in-game advanced
item description.  Influence, essence, delve, veiled and other special pools are not included.

Usage: build_tier_ladders.py <PoB src/Data> <base-categories.tsv> <output dir>
"""
import gzip
import re
import sys
from collections import defaultdict
from pathlib import Path

pob, categories_file, out = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
MOD = re.compile(r'^\t\["([^"]+)"\] = \{ type = "(Prefix|Suffix)", affix = "[^"]*", (.*)$')
STRINGS = re.compile(r'"((?:[^"\\]|\\.)*)"')
NUM = r'-?\d+(?:\.\d+)?'
RANGE = re.compile(rf'\(({NUM})-({NUM})\)')
FIXED = re.compile(rf'(?<![\d.])({NUM})(?![\d.])')


def lua_list(body, key):
    match = re.search(key + r' = \{([^}]*)\}', body)
    return STRINGS.findall(match.group(1)) if match else []


def lua_numbers(body, key):
    match = re.search(key + r' = \{([^}]*)\}', body)
    return [int(x) for x in re.findall(r'-?\d+', match.group(1))] if match else []


mods = []
for line in (pob / "ModExplicit.lua").read_text(encoding="utf-8").splitlines():
    match = MOD.match(line)
    if not match:
        continue
    name, kind, body = match.groups()
    head = body.split("statOrder", 1)[0]
    texts = STRINGS.findall(head)
    hashes = re.findall(r'\[(\d+)\] = \{', body.split("tradeHashes", 1)[1]) if "tradeHashes" in body else []
    level = re.search(r'level = (\d+)', body)
    group = re.search(r'group = "([^"]+)"', body)
    if len(texts) != 1 or len(hashes) != 1 or not level or not group:
        continue
    text = texts[0]
    ranges = RANGE.findall(text)
    if len(ranges) == 1 and len(FIXED.findall(RANGE.sub("", text))) == 0:
        low, high = sorted((float(ranges[0][0]), float(ranges[0][1])))
        if re.search(r'-\(-?\d', text):
            low, high = sorted((-high, -low))
    elif not ranges and len(FIXED.findall(text)) == 1:
        low = high = float(FIXED.findall(text)[0])
    else:
        continue
    if low != int(low) or high != int(high):
        continue
    weights = dict()
    keys, values = lua_list(body, "weightKey"), lua_numbers(body, "weightVal")
    mods.append({
        "kind": kind.lower(), "group": group.group(1), "level": int(level.group(1)),
        "trade": "explicit.stat_" + hashes[0], "min": int(low), "max": int(high),
        "weights": list(zip(keys, values)),
    })

bases = {}
for file in sorted((pob / "Bases").glob("*.lua")):
    for name, block in re.findall(r'itemBases\["([^"]+)"\] = \{(.*?)\n\}', file.read_text(encoding="utf-8"), re.S):
        tags = re.search(r'\n\ttags = \{([^}]*)\}', block)
        if tags:
            bases[name] = frozenset(re.findall(r'(\w+) = true', tags.group(1)))


def spawns(mod, tags):
    for key, value in mod["weights"]:
        if key in tags:
            return value > 0
    return False


tag_sets = {}
ladders = {}
for name, tags in sorted(bases.items()):
    if tags in tag_sets:
        continue
    tag_id = len(tag_sets)
    tag_sets[tags] = tag_id
    families = defaultdict(list)
    for mod in mods:
        if spawns(mod, tags):
            families[(mod["trade"], mod["group"], mod["kind"])].append(mod)
    best = {}
    for (trade, group, kind), rows in families.items():
        if trade not in best or len(rows) > len(best[trade]):
            best[trade] = rows
    for trade, rows in best.items():
        rows = sorted(rows, key=lambda m: (-m["level"], -m["max"]))
        ladders[(tag_id, trade)] = rows

lines = [f"B\t{name}\t{tag_sets[tags]}\n" for name, tags in sorted(bases.items())]
for (tag_id, trade), rows in sorted(ladders.items()):
    for tier, mod in enumerate(rows, 1):
        lines.append(f"T\t{tag_id}\t{trade}\t{tier}\t{mod['level']}\t{mod['min']}\t{mod['max']}\t{mod['kind']}\n")
with gzip.GzipFile(out / "tier-ladders.tsv.gz", "wb", mtime=0) as target:
    target.write("".join(lines).encode("utf-8"))

categories = {}
for row in categories_file.read_text(encoding="utf-8").splitlines():
    ref, _, category = row.partition("\t")
    categories[ref] = category
bands = set()
for name, tags in bases.items():
    category = categories.get(name)
    if not category:
        continue
    for (tag_id, trade), rows in ladders.items():
        if tag_id == tag_sets[tags]:
            for mod in rows:
                bands.add((category, trade, mod["level"], mod["min"], mod["max"]))
(out / "rare-roll-bands.tsv").write_text(
    "".join("\t".join(map(str, row)) + "\n" for row in sorted(bands)), encoding="utf-8")
print(len(mods), "rankable mods;", len(bases), "bases;", len(tag_sets), "tag sets;", len(ladders), "ladders;", len(bands), "legacy bands")
