#!/usr/bin/env python3
"""Cross-check per-base tiers against the locked source pool and official wording."""
import argparse
from collections import Counter, defaultdict
import json
from pathlib import Path
import re

from package import extend

PARENT = "c7635310f9e76e3154a4c686bbd73e3ae24eaea388346b9089d2f49442dc30c8"
VERSION = "gpt-pure-3.30-2026.11.26-handoff.6"
REFERENCES = ["https://poedb.tw/tw/Modifiers","https://poedb.tw/tw/Modifiers_list",
              "https://poedb.tw/tw/Spell_suppression"]
ROLL = re.compile(r"\(([+-]?\d+)-([+-]?\d+)\)")


def pool_by_tier_key(db):
    labels = defaultdict(set)
    for key, text in db.execute("SELECT id,text FROM stat_wordings WHERE realm='en'"):
        labels[key].add(text)
    known = defaultdict(list)
    for source, mod, side, item_level, raw, ids in db.execute("""
        SELECT source,id,side,item_level,ranges,verified_trade_ids FROM affix_pool
        WHERE source IN ('ModExplicit','ModJewel','ModJewelAbyss','ModJewelCluster')
          AND side IN ('Prefix','Suffix') AND verified_trade_ids!='[]'
        ORDER BY source,id
    """):
        effects = json.loads(raw)
        if len(effects)!=1:
            continue
        rolls = list(ROLL.finditer(effects[0]))
        if len(rolls)!=1:
            continue
        low,high = map(int,rolls[0].groups())
        template = ROLL.sub("#",effects[0])
        for stat_id in json.loads(ids):
            if template in labels[stat_id]:
                known[stat_id,item_level,low,high,side.casefold()].append((source,mod))
    return known


def populate(db):
    db.executescript("""
        CREATE TABLE affix_tier_source_evidence(
            base_en TEXT NOT NULL, stat_id TEXT NOT NULL, tier INTEGER NOT NULL,
            item_level INTEGER NOT NULL, roll_min INTEGER NOT NULL, roll_max INTEGER NOT NULL,
            side TEXT NOT NULL, source TEXT NOT NULL, mod_id TEXT NOT NULL,
            PRIMARY KEY(base_en,stat_id,tier,item_level,roll_min,roll_max,side,source,mod_id)
        ) WITHOUT ROWID;
        CREATE INDEX affix_tier_source_reverse ON affix_tier_source_evidence(source,mod_id);
    """)
    pool = pool_by_tier_key(db)
    counts = Counter()
    by_source = Counter()
    bases = set()
    ids = set()
    candidates = []
    checked = db.execute("""
        SELECT DISTINCT base_en,id,tier,item_level,min,max,lower(side)
        FROM natural_tier ORDER BY base_en,id,tier,item_level,min,max,lower(side)
    """)
    for base,stat_id,tier,ilvl,lo,hi,side in checked:
        counts["reviewed_distinct_tier_rows"] += 1
        matches = pool[stat_id,ilvl,lo,hi,side]
        if not matches:
            counts["no_wording_source_link"]+=1
            continue
        counts["tier_rows_with_source_evidence"] += 1
        counts["unique_source_rows" if len(matches)==1 else "multiple_source_rows"] += 1
        bases.add(base)
        ids.add(stat_id)
        for source,mod in matches:
            by_source[source]+=1
            candidates.append((base,stat_id,tier,ilvl,lo,hi,side,source,mod))
    db.executemany("INSERT INTO affix_tier_source_evidence VALUES(?,?,?,?,?,?,?,?,?)",candidates)
    counts["base_names_with_evidence"]=len(bases)
    counts["different_stat_ids_with_evidence"]=len(ids)
    counts["candidate_links"]=len(candidates)
    assert len(bases)>100 and counts["tier_rows_with_source_evidence"]>1000
    return {"counts":dict(counts),"candidate_links_by_source":dict(by_source)}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"tier_source_evidence",populate,REFERENCES),
                     ensure_ascii=False,indent=2))
