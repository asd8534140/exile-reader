#!/usr/bin/env python3
"""從 ExileAppraiser v0.3.13 的台服繁中資料產生本 App 的「台服官方字庫表」。

用法：python3 -I tools/build_dictionary.py <exile-appraiser>/data/poe1/cmn-Hant
（倉庫內的舊 App 分支也有同一份：android-reader/assets/appraiser/data/poe1/cmn-Hant）

輸出（純文字 TSV，一行一筆，用 Tab 分欄）：
  assets/dict/items.tsv  台服名稱  英文名稱  種類  底材台服名稱  底材英文名稱
  assets/dict/stats.tsv  台服詞綴文字（數字為 #）  英文原文  交易代碼（逗號分隔）
"""
import json
import sys
from pathlib import Path

source = Path(sys.argv[1])
out = Path(__file__).resolve().parent.parent / "assets" / "dict"
out.mkdir(parents=True, exist_ok=True)

KINDS = {"UNIQUE": "unique", "GEM": "gem", "DIVINATION_CARD": "card"}

def clean(text):
    return " ".join(str(text).replace("\t", " ").split())

items = [json.loads(line) for line in (source / "items.ndjson").open(encoding="utf-8") if line.strip()]
base_zh = {}
for item in items:
    if item["namespace"] == "ITEM" and item.get("craftable"):
        base_zh.setdefault(item["refName"], item["name"])

rows, seen = [], set()
for item in items:
    space = item["namespace"]
    if space == "ITEM":
        kind = "base" if item.get("craftable") else "other"
    elif space in KINDS:
        kind = KINDS[space]
    else:
        continue
    base_en = (item.get("unique") or {}).get("base", "")
    row = (clean(item["name"]), clean(item["refName"]), kind, clean(base_zh.get(base_en, "")), clean(base_en))
    if row[0] and row not in seen:
        seen.add(row)
        rows.append(row)
(out / "items.tsv").write_text("".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")

stats, seen = [], set()
for line in (source / "stats.ndjson").open(encoding="utf-8"):
    if not line.strip():
        continue
    stat = json.loads(line)
    ids = [i for group in (stat.get("trade") or {}).get("ids", {}).values() for i in group]
    if not ids:
        continue
    matchers = [m for m in stat.get("matchers", []) if "value" not in m] or stat.get("matchers", [])
    for matcher in matchers:
        row = (clean(matcher["string"]), clean(stat["ref"]), ",".join(ids))
        if row[0] and row not in seen:
            seen.add(row)
            stats.append(row)
(out / "stats.tsv").write_text("".join("\t".join(r) + "\n" for r in stats), encoding="utf-8")
print(f"items.tsv {len(rows)} 筆, stats.tsv {len(stats)} 筆")
