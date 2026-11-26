#!/usr/bin/env python3
"""The searchable gear-affix catalog (free, offline): every explicit / implicit trade stat plus the pseudo stats the
trade site offers, minus content that is not gear (maps, Atlas, league encounters). One line per stat in
out/catalog.jsonl:  {id, kind, zh, en, common, slot, min, max, ph, group}
  common = natural prefix/suffix affix or pseudo stat (what most buyers ask for); ph = number of # placeholders.
Needs out/stat-index.jsonl (build_index.py).   python3 -I build_catalog.py
"""
import json, os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out")

NOT_GEAR = re.compile(r"^(Monsters|Area |Players in Area|Map |Your Maps|Maps |Contracts|Heist|Rogue|Delirium|Blight|Sanctum|Expedition|Mirror of|"
                      r"Sentinel|Syndicate|Zana|Kirac|Vaal Side|Atlas|Strongbox|Beyond|Breach|Legion|Ritual|Incursion|Metamorph|Ultimatum|"
                      r"Harvest|Tablet|Memory|Idol|Unique Boss|Rare and Unique Monsters|Magic Monsters|Normal Monsters|Natural inhabitants|"
                      r"Item Quantity|Item Rarity \(Map|Nearby Monsters|Slain Monsters|Necropolis|Lair of)", re.I)
NOT_GEAR_ZH = re.compile(r"(區域內|地圖|怪物.*死亡時|你地圖上|契約|傳奇頭目面前|巔峰頭目面前)")
QUALIFIERS = ["召喚物", "敵人", "圖騰", "陷阱", "地雷", "光環", "武器", "弓", "法杖", "盾牌", "技能", "寵物", "魔像"]

def main():
    idx = [json.loads(l) for l in open(os.path.join(OUT, "stat-index.jsonl"), encoding="utf-8")]
    cat, seen_zh = [], set()
    for o in idx:
        if not o["zh"] or not o["en"]:
            continue
        pseudo = o["id"].startswith("pseudo.")
        if pseudo and not o["id"].startswith("pseudo.pseudo_"):
            continue   # lake / league-event pseudo ids are not gear stats
        if not pseudo and o["kind"] not in ("explicit", "implicit"):
            continue
        if not pseudo and (NOT_GEAR.search(o["en"]) or NOT_GEAR_ZH.search(o["zh"])):
            continue
        key = (o["zh"], o["kind"] if not pseudo else "pseudo")
        if key in seen_zh:
            continue
        seen_zh.add(key)
        common = pseudo or o["slot"] in ("prefix", "suffix", "prefix/suffix")
        cat.append({"id": o["id"], "kind": "pseudo" if pseudo else o["kind"], "zh": o["zh"], "en": o["en"], "common": bool(common),
                    "slot": o["slot"] if o["slot"] != "pseudo" else "", "min": o["min"], "max": o["max"],
                    "ph": o["zh"].count("#"), "q": [q for q in QUALIFIERS if q in o["zh"]]})
    # related stats sit next to each other so one request shows the model their siblings (it must tell them apart)
    cat.sort(key=lambda o: (re.sub(r"[#%+\d\s,.，、]", "", o["en"]).lower(), o["id"]))
    for n, o in enumerate(cat):
        o["group"] = n
    with open(os.path.join(OUT, "catalog.jsonl"), "w", encoding="utf-8") as f:
        for o in cat:
            f.write(json.dumps(o, ensure_ascii=False) + "\n")
    c = sum(1 for o in cat if o["common"])
    print(f"catalog {len(cat)} stats (common {c}, explicit {sum(o['kind']=='explicit' for o in cat)}, implicit {sum(o['kind']=='implicit' for o in cat)}, pseudo {sum(o['kind']=='pseudo' for o in cat)})")

if __name__ == "__main__":
    main()
