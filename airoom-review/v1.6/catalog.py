"""Build an exact local lookup from existing itemdb exports, without network access."""
import gzip
import hashlib
import json
from collections import defaultdict
from pathlib import Path
import re
import unicodedata

HERE = Path(__file__).resolve().parent
CATALOG = HERE / "catalog"
DIGESTS = {
    "stat-catalog.tsv.gz": "143fce51a9077700cb3a4d4e649441e52793ad6fc488745c6ae47008d87499e7",
    "search-knowledge.tsv.gz": "f8f633d3ad980222ddbbd8585e32f1fb04f760a0bc34876f4d5527133327e363",
}
CHARGES = {
    "227523295": ("暴擊", "爆", "藍", "蓝"),
    "1515657623": ("耐力", "紅", "红"),
    "4078695": ("狂怒", "綠", "绿"),
}


def lines(name):
    data = (CATALOG / name).read_bytes()
    if hashlib.sha256(data).hexdigest() != DIGESTS[name]:
        raise ValueError(f"Itemdb catalogue changed: {name}")
    return gzip.decompress(data).decode().splitlines()


def normalize(value):
    return "".join(unicodedata.normalize("NFKC", value).lower().split())


def numeric_name(value):
    if value.count("#") != 1:
        return None
    head, tail = value.strip().split("#")
    if not (head.strip(" +-") == "" or tail.strip(" %") == ""):
        return None
    return alias((head + tail).strip(" +-%"))


def alias(value):
    name = normalize(value)
    return name if 2 <= len(name) <= 96 and re.fullmatch(r"[^\W\d_]+", name) else None


def runtime_catalog():
    stats = {}
    for entry in lines("stat-catalog.tsv.gz"):
        fields = entry.split("\t")
        if len(fields) != 5:
            continue
        stat_id, _, tw, _, en = fields
        if not re.fullmatch(r"(?:explicit|implicit|crafted|fractured|enchant|scourge|pseudo)\.[a-z0-9_]+", stat_id):
            continue
        labels = [numeric_name(tw), numeric_name(en)]
        if all(labels):
            stats[stat_id] = [tw, en, set(labels)]

    knowledge = defaultdict(set)
    for entry in lines("search-knowledge.tsv.gz"):
        if entry.startswith("#"):
            continue
        columns = entry.split("\t")
        if len(columns) != 4:
            continue
        word, stat_id, _, weight = columns
        if weight.isdecimal() and int(weight) >= 80 and (key := alias(word)):
            knowledge[key].add(stat_id)
    ambiguous = []
    for key, ids in sorted(knowledge.items()):
        if len(ids) > 1:
            ambiguous.append(key)
            continue
        (stat_id,) = ids
        if stat_id in stats:
            stats[stat_id][2].add(key)

    # Reuse r8's reviewed terms for source-specific and aggregate resistances.
    r8 = HERE.parent / "v1.5.3/r8/engine/affix-audit/concepts.json"
    for concept in json.loads(r8.read_text())["concepts"]:
        if concept["key"] not in {
            "maximum_life", "elemental_resistance_total", "chaos_resistance",
            "explicit_all_elemental_resistance", "implicit_all_elemental_resistance",
        }:
            continue
        for stat_id in concept["ids"]:
            if stat_id in stats:
                stats[stat_id][2].update(k for word in concept["terms"] if (k := alias(word)))

    # The 3.30 official trade catalogue exports both namespaces for these IDs.
    for suffix, names in CHARGES.items():
        tw, en, terms = stats["explicit.stat_" + suffix]
        terms.update(prefix + name + "球" for prefix in ("", "最大") for name in names)
        stats["implicit.stat_" + suffix] = [tw, en, {"隱性最大" + name + "球" for name in names}]
    stats["explicit.stat_1909401378"][2].update(("基礎暴率", "基礎暴擊率"))
    packed = [[key, tw, en, sorted(words)] for key, (tw, en, words) in sorted(stats.items())]
    source = (HERE / "catalog.js").read_text()
    rings = json.loads((CATALOG / "ring-charge-sources.json").read_text())
    compact = lambda data: json.dumps(data, ensure_ascii=False, separators=(",", ":"))
    return (source.replace("__ITEMDB_ROWS__", compact(packed))
            .replace("__AMBIGUOUS_TERMS__", compact(ambiguous))
            .replace("__RING_CHARGE_SOURCES__", compact(rings))
            .replace("__CHARGE_IDS__", compact(list(CHARGES))))


def forbidden_options():
    rows = []
    for line in lines("stat-catalog.tsv.gz"):
        stat_id, _, tw, _, en = line.split("\t")
        match = re.fullmatch(r"explicit\.stat_(2460506030|1190333629)\|(\d+)", stat_id)
        english = re.fullmatch(r"Allocates (.+) if you have the matching modifier on Forbidden (?:Flesh|Flame)", en)
        if match and english and "，配置 " in tw:
            rows.append([match[1], int(match[2]), tw.split("，配置 ", 1)[1], english[1]])
    return rows


def scoped_options():
    watcher_ids = set(json.loads((CATALOG / "watchers-eye-ids.json").read_text()))
    watcher = {}
    implicit = {row[0]: row for row in json.loads((CATALOG / "implicit-trade.json").read_text())}
    for line in lines("stat-catalog.tsv.gz"):
        stat_id, _, tw, _, en = line.split("\t")
        if stat_id in watcher_ids and re.search(
            r"(?:受|被).+影響時|使用驕傲時|while (?:affected by|(?:you are )?using)", tw + " " + en, re.I
        ):
            watcher[stat_id] = [stat_id, tw, en]
        if re.fullmatch(r"implicit\.stat_\d+", stat_id):
            implicit[stat_id] = [stat_id, tw, en]
    if watcher.keys() != watcher_ids:
        raise ValueError("Watcher's Eye membership does not match the local catalogue")
    return list(watcher.values()), list(implicit.values())


def gemini_postings(items, affixes, implicits):
    """Index the exact packaged row offsets once, outside the Workers Free CPU budget."""
    index = defaultdict(list)
    for tag, rows in enumerate((items, affixes, implicits)):
        for position, row in enumerate(rows):
            if tag == 0:
                _, en, tw, en_base, tw_base, aliases = row
                names = (en, tw)
                words = (*names, en_base, tw_base, *aliases)
            else:
                stat_id, tw, en, *aliases = row
                names = (stat_id,)
                words = (tw, en, *(aliases[0] if aliases else ()))
            keys = {"@" + unicodedata.normalize("NFKC", value).lower() for value in names}
            for value in filter(None, words):
                word = unicodedata.normalize("NFKC", value).lower().strip()
                keys.update(word[i:i + 2] for i in range(len(word) - 1))
            for key in keys:
                index[key].append(position * 3 + tag)
    return json.dumps(index, ensure_ascii=False, separators=(",", ":"), sort_keys=True)
