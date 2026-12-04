#!/usr/bin/env python3
"""截圖查價專用的「部位＋勢力」詞綴階級表與基底詞清單（從 Path of Building 公開資料整理）。

輸入：PoB 的 src/Data 資料夾（ModExplicit.lua、ModMaster.lua、Bases/*.lua）
輸出：<android-reader>/assets/itemdb/shot-tiers.tsv.gz
  V <TAB> 來源說明
  B <TAB> 基底英文名 <TAB> 階級表編號 <TAB> 基底詞 1 <TAB> 基底詞 2 …   （基底詞的範圍寫成下限數字）
  T <TAB> 階級表編號 <TAB> 勢力（- 是一般詞） <TAB> 交易代碼 <TAB> 階 <TAB> 需求等級 <TAB> 最小 <TAB> 最大 <TAB> prefix|suffix
  Y <TAB> 基底英文名 <TAB> 物品類型（PoB 的 type，例如 Shield、Body Armour）
  C <TAB> 物品類型 <TAB> 交易代碼（crafted.stat_…） <TAB> 階 <TAB> 需求等級 <TAB> 最小 <TAB> 最大   （工藝台詞，T1＝最高檔）

一般詞：和 build_tier_ladders.py 相同的規則（只排單一數值的詞，T1＝能出現的最高等級）。
勢力詞：只看那個勢力標籤（例如 shield_shaper）才出得來的詞，自己排一套 T 階，不和一般詞混排。
不動幫我買用的 tier-ladders.tsv.gz。

用法：build_shot_tiers.py <PoB src/Data> <輸出資料夾> [來源說明]
"""
import gzip
import re
import sys
from collections import defaultdict
from pathlib import Path

pob, out = Path(sys.argv[1]), Path(sys.argv[2])
source = sys.argv[3] if len(sys.argv) > 3 else "PathOfBuilding dev"
MOD = re.compile(r'^\t\["([^"]+)"\] = \{ type = "(Prefix|Suffix)", affix = "[^"]*", (.*)$')
STRINGS = re.compile(r'"((?:[^"\\]|\\.)*)"')
NUM = r'-?\d+(?:\.\d+)?'
RANGE = re.compile(rf'\(({NUM})-({NUM})\)')
FIXED = re.compile(rf'(?<![\d.])({NUM})(?![\d.])')
INFLUENCE = {"shaper": "shaper", "elder": "elder", "crusader": "crusader",
             "eyrie": "redeemer", "basilisk": "hunter", "adjudicator": "warlord"}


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
    mods.append({
        "kind": kind.lower(), "group": group.group(1), "level": int(level.group(1)),
        "trade": "explicit.stat_" + hashes[0], "min": int(low), "max": int(high),
        "weights": list(zip(lua_list(body, "weightKey"), lua_numbers(body, "weightVal"))),
    })


# 工藝台（ModMaster.lua）沒有交易代碼：用 statOrder 對回一般詞的交易代碼（同一個 statOrder 只有一個代碼時才用）。
order_hash = defaultdict(set)
for line in (pob / "ModExplicit.lua").read_text(encoding="utf-8").splitlines():
    match = MOD.match(line)
    if not match or "tradeHashes" not in line:
        continue
    orders = re.search(r'statOrder = \{([^}]*)\}', line)
    hashes = re.findall(r'\[(\d+)\] = \{', line.split("tradeHashes", 1)[1])
    if orders and len(hashes) == 1 and len(re.findall(r'\d+', orders.group(1))) == 1:
        order_hash[orders.group(1).strip().strip(",").strip()].add(hashes[0])
CRAFT = re.compile(r'^\t\{ type = "(Prefix|Suffix)", affix = "[^"]*", (.*)$')
crafted = defaultdict(list)
for line in (pob / "ModMaster.lua").read_text(encoding="utf-8").splitlines():
    match = CRAFT.match(line)
    if not match:
        continue
    body = re.sub(r'modTags = \{[^}]*\},?', '', match.group(2))
    texts = STRINGS.findall(body.split("statOrder", 1)[0])
    orders = re.search(r'statOrder = \{([^}]*)\}', body)
    level = re.search(r'level = (\d+)', body)
    group = re.search(r'group = "([^"]+)"', body)
    types = re.findall(r'\["([^"]+)"\] = true', body.split("types", 1)[1]) if "types" in body else []
    if len(texts) != 1 or not orders or not level or not group or not types:
        continue
    order = orders.group(1).strip().strip(",").strip()
    if not re.fullmatch(r'\d+', order) or len(order_hash.get(order, ())) != 1:
        continue
    text = texts[0]
    ranges = RANGE.findall(text)
    if len(ranges) == 1 and len(FIXED.findall(RANGE.sub("", text))) == 0:
        low, high = sorted((float(ranges[0][0]), float(ranges[0][1])))
    elif not ranges and len(FIXED.findall(text)) == 1:
        low = high = float(FIXED.findall(text)[0])
    else:
        continue
    if low != int(low) or high != int(high):
        continue
    trade = "crafted.stat_" + next(iter(order_hash[order]))
    for kind in types:
        crafted[(kind, trade, group.group(1))].append({"level": int(level.group(1)), "min": int(low), "max": int(high)})


def spawn_key(mod, tags):
    """第一個對到的標籤與權重（遊戲照 weightKey 順序判斷）。"""
    for key, value in mod["weights"]:
        if key in tags:
            return key, value
    return None, 0


def ladder(rows_by_family):
    best = {}
    for (trade, group, kind), rows in rows_by_family.items():
        if trade not in best or len(rows) > len(best[trade]):
            best[trade] = rows
    return {trade: sorted(rows, key=lambda m: (-m["level"], -m["max"])) for trade, rows in best.items()}


bases = {}
base_type = {}
for file in sorted((pob / "Bases").glob("*.lua")):
    for name, block in re.findall(r'itemBases\["([^"]+)"\] = \{(.*?)\n\}', file.read_text(encoding="utf-8"), re.S):
        tags = re.search(r'\n\ttags = \{([^}]*)\}', block)
        if not tags:
            continue
        influence = re.search(r'\n\tinfluenceTags = \{([^}]*)\}', block)
        influence_tags = tuple(sorted((INFLUENCE[k], v) for k, v in re.findall(r'(\w+) = "(\w+)"', influence.group(1)) if k in INFLUENCE)) if influence else ()
        implicit = re.search(r'\n\timplicit = "((?:[^"\\]|\\.)*)"', block)
        implicits = []
        if implicit:
            for part in implicit.group(1).split("\\n"):
                part = RANGE.sub(lambda m: m.group(1), part).strip()
                if part:
                    implicits.append(part)
        bases[name] = (frozenset(re.findall(r'(\w+) = true', tags.group(1))), influence_tags, implicits)
        kind = re.search(r'\n\ttype = "([^"]+)"', block)
        if kind:
            base_type[name] = kind.group(1)

tag_sets = {}
lines = [f"V\t{source}\n"]
tiers = []
for name, (tags, influence_tags, implicits) in sorted(bases.items()):
    key = (tags, influence_tags)
    if key not in tag_sets:
        tag_id = len(tag_sets)
        tag_sets[key] = tag_id
        natural = defaultdict(list)
        for mod in mods:
            tag, weight = spawn_key(mod, tags)
            if weight > 0:
                natural[(mod["trade"], mod["group"], mod["kind"])].append(mod)
        for trade, rows in sorted(ladder(natural).items()):
            for tier, mod in enumerate(rows, 1):
                tiers.append(f"T\t{tag_id}\t-\t{trade}\t{tier}\t{mod['level']}\t{mod['min']}\t{mod['max']}\t{mod['kind']}\n")
        for influence, influence_tag in influence_tags:
            only = defaultdict(list)
            for mod in mods:
                tag, weight = spawn_key(mod, tags | {influence_tag})
                if tag == influence_tag and weight > 0:
                    only[(mod["trade"], mod["group"], mod["kind"])].append(mod)
            for trade, rows in sorted(ladder(only).items()):
                for tier, mod in enumerate(rows, 1):
                    tiers.append(f"T\t{tag_id}\t{influence}\t{trade}\t{tier}\t{mod['level']}\t{mod['min']}\t{mod['max']}\t{mod['kind']}\n")
    lines.append("\t".join(["B", name, str(tag_sets[key])] + implicits) + "\n")

types = [f"Y\t{name}\t{kind}\n" for name, kind in sorted(base_type.items()) if name in bases]
best_craft = {}
for (kind, trade, group), rows in crafted.items():
    if (kind, trade) not in best_craft or len(rows) > len(best_craft[(kind, trade)]):
        best_craft[(kind, trade)] = rows
crafts = []
for (kind, trade), rows in sorted(best_craft.items()):
    for tier, mod in enumerate(sorted(rows, key=lambda m: (-m["level"], -m["max"])), 1):
        crafts.append(f"C\t{kind}\t{trade}\t{tier}\t{mod['level']}\t{mod['min']}\t{mod['max']}\n")
with gzip.GzipFile(out / "shot-tiers.tsv.gz", "wb", mtime=0) as target:
    target.write("".join(lines + tiers + types + crafts).encode("utf-8"))
print(len(mods), "rankable mods;", len(bases), "bases;", len(tag_sets), "tag sets;", len(tiers), "tier rows;", len(crafts), "crafted tier rows")
