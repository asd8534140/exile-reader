#!/usr/bin/env python3
"""Normalize a pinned poe.re data snapshot and verify independent literal abbreviations."""
import argparse
import json
import re
import zlib
from pathlib import Path


HEADERS = (
    ["Item Class: Maps", "Rarity: Rare", "Map Tier: 17", "Item Quantity: +130%",
     "Item Rarity: +80%", "Monster Pack Size: +42%", "Unidentified", "Corrupted", "Quality: +20%",
     "Travel to this Map by using it in a personal Map Device"],
    ["物品種類: 異界地圖", "稀有度: 稀有", "地圖階級: 17", "物品數量: +130%",
     "物品稀有度: +80%", "怪物群大小: +42%", "未鑑定", "已汙染", "品質: +20%",
     "在個人地圖裝置中使用此道具傳送至此地圖"],
)


def examples(display):
    rows = re.split(r"[|\n]+", display.casefold())
    out = set()
    for line in rows:
        ranges = list(re.finditer(r"\((-?\d+)\s*[-–—]\s*(-?\d+)\)", line))
        if not ranges:
            out.add(line)
            continue
        # Symbols from several ranges are uncommon. Sample every value of each
        # range against both endpoints of the others.
        for special, m in enumerate(ranges):
            for value in range(int(m[1]), int(m[2]) + 1):
                for edge in (1, 2):
                    pieces = []
                    last = 0
                    for i, child in enumerate(ranges):
                        pieces.extend((line[last:child.start()], str(value) if i == special else child[edge]))
                        last = child.end()
                    pieces.append(line[last:])
                    out.add("".join(pieces))
    return out


def abbreviate(identity, display, all_examples, locale):
    other = set(HEADERS[locale])
    for other_id, variants in all_examples.items():
        if other_id != identity:
            other.update(variants)
    other_text = "\0".join(other).casefold()
    mark = re.compile(r"[a-z0-9 %+\-]+" if locale == 0 else r"[\u3400-\u9fff0-9 %+\-]+")
    parts = set()
    # The game's multi-stat modifier prints those lines together. A short phrase
    # from any required line can identify it, if no other modifier prints it.
    for row in re.split(r"[|\n]+", display):
        examples_for_line = examples(row)
        if not examples_for_line:
            continue
        sample = min(examples_for_line)
        for text in mark.findall(sample):
            for length in range(1, min(len(text), 28) + 1):
                for j in range(len(text) - length + 1):
                    part = text[j:j + length]
                    if part.strip() and all(part in line for line in examples_for_line):
                        parts.add(part)
    for phrase in sorted(parts, key=lambda part: (len(part), part.startswith(" "), part.endswith(" "), part)):
        if phrase not in other_text:
            return re.sub(r"[\\.^$|?*+()\[\]{}]",lambda m:"\\"+m[0],phrase)
    return ""


def catalog(en_file, zh_file, revision, seasonal):
    maps = [
        {row["id"]: row for row in json.loads(path.read_text())["tokens"]}
        for path in (en_file, zh_file)
    ]
    if maps[0].keys() != maps[1].keys():
        raise ValueError("Bilingual stable IDs do not match")
    for line in seasonal.read_text().splitlines():
        key,en,zh=line.split("\t")
        identity=zlib.crc32(("covens:"+key).encode())-2**31
        if identity in maps[0]:
            raise ValueError("Seasonal modifier ID collision")
        for table,name in zip(maps,(en,zh)):
            table[identity]={"rawText":name,"regex":"","options":{"prefix":False,"nm":False}}
    samples = [{key: examples(value["rawText"]) for key, value in locale.items()} for locale in maps]
    result = []
    for identity in maps[0]:
        en, zh = (source[identity] for source in maps)
        opts = en["options"]
        if (opts["prefix"], opts["nm"]) != (zh["options"]["prefix"], zh["options"]["nm"]):
            raise ValueError(f"Bilingual categories disagree for {identity}")
        codes = [abbreviate(identity, row["rawText"], by_id, i)
                 for i, (row, by_id) in enumerate(zip((en, zh), samples))]
        for i, (row, by_id) in enumerate(zip((en, zh), samples)):
            if codes[i]:
                continue
            # Generated patterns are in the permitted data, but may match multiple
            # modifiers. Keep a fallback only when it has zero observed collisions.
            proposed = row["regex"]
            try:
                pattern = re.compile(proposed, re.I)
            except re.error:
                continue
            found = {key for key, texts in by_id.items() if any(pattern.search(line) for line in texts)}
            if found == {identity} and all(pattern.search(line) for line in by_id[identity]) and not any(
                    pattern.search(line) for line in HEADERS[i]):
                codes[i] = proposed
        result.append([identity, bool(opts["prefix"]), bool(opts["nm"]),
                       en["rawText"], zh["rawText"], *codes])
    return {"schema": 1, "revision": revision, "rows": result}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("en", type=Path)
    parser.add_argument("zh", type=Path)
    parser.add_argument("revision")
    parser.add_argument("out", type=Path)
    parser.add_argument("--seasonal", type=Path, default=Path(__file__).with_name("map-regex-covens.tsv"))
    args = parser.parse_args()
    data = catalog(args.en, args.zh, args.revision, args.seasonal)
    with args.out.open("w", encoding="utf-8") as target:
        json.dump(data, target, ensure_ascii=False, separators=(",", ":"))
        target.write("\n")
