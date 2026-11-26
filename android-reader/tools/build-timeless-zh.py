#!/usr/bin/env python3
"""Build cmn-Hant effect data for the six PoB 3.30 LUTs. Requires pinned original Lua."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import re

REVISION = "5606cc64fa9f15694e69001a52b90aa968d01a86"
ADDITIONS = 337
JEWELS = {
    "GLORIOUS_VANITY": ["輝煌的虛榮", [[337, "賽巴昆"], [339, "阿呼阿娜"], [340, "多里亞尼"]]],
    "LETHAL_PRIDE": ["致命的驕傲", [[415, "岡姆"], [416, "拉其塔"], [418, "艾古亞"]]],
    "BRUTAL_RESTRAINT": ["殘酷的紀律", [[420, "貝爾巴拉"], [421, "安賽娜絲"], [422, "納西瑪"]]],
    "MILITANT_FAITH": ["激進的信仰", [[424, "瑪薩里歐斯"], [425, "神主"], [426, "伊爾莉斯"]]],
    "ELEGANT_HUBRIS": ["優雅的高傲", [[442, "卡迪羅"], [443, "維多里奧"], [445, "卡斯皮羅"]]],
    "HEROIC_TRAGEDY": ["英勇的悲劇", [[516, "Vorana"], [517, "Uhtred"], [518, "Medved"]]],
}
NO_FIXED_STATS = {
    413: "隨種子改成多個偏攻擊類的詞綴",
    414: "隨種子改成多個偏防禦類的詞綴",
    446: "原有小天賦詞綴移除",
}
NUMBER = r"\d+(?:\.\d+)?"
AMOUNT = re.compile(rf"\(({NUMBER})-({NUMBER})\)|({NUMBER})")
LUA_STRING = r'"(?:\\.|[^"])*"'


def effects(section):
    result = {}
    for row in re.finditer(r"^\t\t\[(\d+)\] = \{\n(.*?)^\t\t\},", section, re.M | re.S):
        body = row[2]
        name = re.search(r'\["dn"\] = (' + LUA_STRING + ')', body)
        key = re.search(r'\["id"\] = (' + LUA_STRING + ')', body)
        lines = re.search(r'\["sd"\] = \{(.*?)^\t\t\t\},', body, re.M | re.S)
        if name and key and lines:
            result[int(row[1])] = (
                json.loads(key[1]), json.loads(name[1]).strip(),
                [json.loads(x) for x in re.findall(r'= (' + LUA_STRING + '),', lines[1])],
            )
    return result


def normal(text):
    return AMOUNT.sub("#", text.strip()).lower()


def stats_phrases(stats):
    alternatives = defaultdict(set)
    for line in stats.splitlines():
        row = json.loads(line)
        ref = row.get("ref", "")
        if ref.count("#") != 1:
            continue
        for value in row.get("matchers", []):
            if not isinstance(value, dict) or value.get("negate"):
                continue
            zh = value.get("string", "")
            if zh.count("#") == 1 and re.search("[一-龥]", zh):
                alternatives[normal(ref)].add(zh.replace("#", "{1}"))
    return {k: sorted(v, key=lambda x: (len(x), x))[0] for k, v in alternatives.items()}


def translate(line, phrases):
    values = [f"({m[1]}–{m[2]})" if m[1] else m[3] for m in AMOUNT.finditer(line)]
    key = normal(line)
    template = phrases.get(key)
    if template is None:
        raise ValueError(f"No translation for {line!r}")
    if template and key.startswith("+") and not template.startswith("+") and key.count("#") == 1:
        template = "+" + template
    return template.format(None, *values)


def build(index, lua, stats, overrides, names):
    if index["revision"] != REVISION:
        raise ValueError("Different data revision")
    additions = effects(lua.split('\t["additions"] = {')[1].split('\t["groups"] = {')[0])
    replacements = effects(lua.split('\t["nodes"] = {')[1])
    if len(additions) != ADDITIONS or len(replacements) != 381:
        raise ValueError("Unexpected PoB 3.30 LegionPassives tables")
    localized = stats_phrases(stats)
    localized.update(line.split("\t", 1) for line in overrides.splitlines()
                     if "\t" in line and not line.startswith("# Standardized") and not line.startswith("# Use"))
    codes = {code for table in index["codes"] for _, code in table}
    entries = []
    for code in sorted(codes):
        replacement = code >= ADDITIONS
        source, offset = (replacements, ADDITIONS) if replacement else (additions, 0)
        key, en, lines = source[code - offset + 1]
        zh = [translated for line in lines if (translated := translate(line, localized))]
        if not zh:
            zh = [NO_FIXED_STATS[code]]
        entries.append([code, key, en, names.get(key, ""), zh])
    return {"schema": 1, "revision": REVISION, "locale": "cmn-Hant", "jewels": JEWELS, "effects": entries}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    for argument in ("index", "lua", "stats", "output"):
        parser.add_argument(argument, type=Path)
    args = parser.parse_args()
    inputs = Path(__file__).parent
    data = build(json.loads(args.index.read_text()), args.lua.read_text(), args.stats.read_text(),
                 (inputs / "timeless-zh-overrides.tsv").read_text(), json.loads((inputs / "timeless-zh-names.json").read_text()))
    args.output.write_text(json.dumps(data, ensure_ascii=False, separators=(",", ":")) + "\n")
