#!/usr/bin/env python3
"""Freeze natural local physical damage endpoint bounds for two reviewed bases."""
import argparse
import json
from pathlib import Path
import re

from base_spawn import first_matching_weight
from package import extend

PARENT="c11e2ec6874f59232a53ceb3c5b3ba0fba4465171343e9fa45ff5c1ba1a53157"
VERSION="gpt-pure-3.30-2026.11.27-handoff.12"
STAT_ID="explicit.stat_1940865751"
BASES=("Spine Bow","Woodsplitter")
SOURCES=[
    "https://poedb.tw/us/Physical_damage",
    "https://poedb.tw/us/Spine_Bow",
    "https://poedb.tw/us/Woodsplitter",
]
NATURAL_MOD=re.compile(r"LocalAddedPhysicalDamage(?P<two_hand>TwoHand)?(?P<rank>[1-9])")
ENDPOINT=r"(?:\((\d+)-(\d+)\)|(\d+))"
RAW_WORDING=re.compile(r"Adds "+ENDPOINT+" to "+ENDPOINT+r" Physical Damage")


def endpoint_bounds(text):
    match=RAW_WORDING.fullmatch(text)
    if match is None:
        raise ValueError(f"Unexpected endpoint wording {text!r}")
    lo_min,lo_max,lo_fixed,hi_min,hi_max,hi_fixed=match.groups()
    return [int(value) for value in (lo_min or lo_fixed,lo_max or lo_fixed,
                                    hi_min or hi_fixed,hi_max or hi_fixed)]


def populate(db):
    db.execute("""
        CREATE TABLE affix_damage_endpoint_pool(
            base_en TEXT NOT NULL, stat_id TEXT NOT NULL, source TEXT NOT NULL, mod_id TEXT NOT NULL,
            tier INTEGER NOT NULL, item_level INTEGER NOT NULL, side TEXT NOT NULL,
            lower_min INTEGER NOT NULL, lower_max INTEGER NOT NULL,
            upper_min INTEGER NOT NULL, upper_max INTEGER NOT NULL,
            matched_tag TEXT NOT NULL, raw_weight INTEGER NOT NULL,
            PRIMARY KEY(base_en,stat_id,source,mod_id)
        ) WITHOUT ROWID
    """)
    wordings=dict(db.execute("SELECT realm,text FROM stats WHERE id=?",(STAT_ID,)))
    assert wordings=={"tw":"附加 # 至 # 物理傷害 (部分)","en":"Adds # to # Physical Damage (Local)"}
    mods=[]
    for mod_id,item_level,side,raw_ranges,raw_tags,raw_weights in db.execute("""
        SELECT p.id,p.item_level,p.side,p.ranges,p.spawn_tags,p.spawn_weights FROM affix_pool p
        WHERE p.source='ModExplicit' AND EXISTS (
            SELECT 1 FROM json_each(p.verified_trade_ids) WHERE value=?
        ) ORDER BY p.id
    """, (STAT_ID,)):
        matched=NATURAL_MOD.fullmatch(mod_id)
        if matched is None:
            continue
        line,=json.loads(raw_ranges)
        bounds=endpoint_bounds(line)
        lo_min,lo_max,hi_min,hi_max=bounds
        assert 0<lo_min<=lo_max<hi_min<=hi_max and side=="Prefix",mod_id
        tier=10-int(matched["rank"])
        mods.append((mod_id,tier,item_level,side,bounds,json.loads(raw_tags),json.loads(raw_weights)))
    assert len(mods)==18
    counts={"bases":len(BASES),"pool_mods":len(mods),"base_pool_pairs":0,"positive_weight":0,"zero_weight":0}
    for base in BASES:
        tags_raw,=db.execute("SELECT tags FROM affix_verified_base_tags WHERE base_en=?",(base,)).fetchone()
        item_tags=set(json.loads(tags_raw))
        for mod_id,tier,item_level,side,bounds,tags,weights in mods:
            matched_tag,weight=first_matching_weight(item_tags,tags,weights)
            assert matched_tag in {"two_hand_weapon","default"},mod_id
            assert (weight>0)==("TwoHand" in mod_id),mod_id
            db.execute("INSERT INTO affix_damage_endpoint_pool VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
                       (base,STAT_ID,"ModExplicit",mod_id,tier,item_level,side,*bounds,matched_tag,weight))
            counts["base_pool_pairs"]+=1
            counts["positive_weight" if weight else "zero_weight"]+=1
    return {"counts":counts,"wordings":wordings}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"damage_endpoint_pool",populate,SOURCES),
                     ensure_ascii=False,indent=2))
