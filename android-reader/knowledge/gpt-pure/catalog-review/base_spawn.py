#!/usr/bin/env python3
"""Evaluate ordered spawn weight evidence for documented unmodified bases."""
import argparse
import json
from pathlib import Path

from package import extend

PARENT="46ba8d06f3777cc4dd5d3db6dc496e7f1080a6e8fce7765989586d8b9736f748"
VERSION="gpt-pure-3.30-2026.11.27-handoff.10"
BASES=(
    ("Amethyst Ring","紫晶戒指","Amethyst_Ring","ring"),
    ("Bone Ring","骸骨之戒","Bone_Ring","ring_can_roll_minion_modifiers ring"),
    ("Twilight Regalia","暮光法衣","Twilight_Regalia","int_armour top_tier_base_item_type not_for_sale body_armour armour"),
    ("Glorious Plate","榮耀戰鎧","Glorious_Plate","str_armour top_tier_base_item_type body_armour armour"),
    ("Spiked Gloves","釦釘手套","Spiked_Gloves","not_for_sale atlas_base_type glovesatlasstr str_armour gloves armour"),
    ("Sorcerer Boots","術士長靴","Sorcerer_Boots","int_armour top_tier_base_item_type boots armour"),
    ("Woodsplitter","柴斧","Woodsplitter","axe two_hand_weapon twohand weapon"),
    ("Spine Bow","脊弓","Spine_Bow","top_tier_base_item_type bow ranged two_hand_weapon twohand weapon"),
)
RULE_SOURCES=["https://poedb.tw/pt/Modifiers","https://github.com/tskimmett/repoe/blob/master/RePoE/docs/mods.md"]


def source_url(slug):
    return "https://poedb.tw/us/"+slug


def first_matching_weight(item_tags, spawn_tags, spawn_weights):
    for tag,raw_weight in zip(spawn_tags, spawn_weights, strict=True):
        if tag in item_tags:
            weight=int(raw_weight)
            if weight<0:
                raise ValueError("negative spawn weight")
            return tag,weight
    return None,None


def populate(db):
    db.executescript("""
        CREATE TABLE affix_verified_base_tags(
            base_en TEXT PRIMARY KEY,base_tw TEXT NOT NULL,tags TEXT NOT NULL,reference TEXT NOT NULL
        ) WITHOUT ROWID;
        CREATE TABLE affix_tier_spawn_check(
            base_en TEXT NOT NULL,source TEXT NOT NULL,mod_id TEXT NOT NULL,
            matched_tag TEXT,raw_weight INTEGER,
            PRIMARY KEY(base_en,source,mod_id)
        ) WITHOUT ROWID;
    """)
    counts = {"bases":len(BASES),"base_pool_pairs":0,"positive_weight":0,
              "zero_weight":0,"no_matching_tag":0}
    per_base={}
    for en,tw,slug,tags in BASES:
        assert db.execute("SELECT 1 FROM paired_entities WHERE kind='base' AND en=? AND tw=?",(en,tw)).fetchone(),en
        item_tags={"default",*tags.split()}
        db.execute("INSERT INTO affix_verified_base_tags VALUES(?,?,?,?)",
                   (en,tw,json.dumps(sorted(item_tags)),source_url(slug)))
        base_result={"positive_weight":0,"zero_weight":0,"no_matching_tag":0}
        for source,mod_id,spawn_tags,spawn_weights in db.execute("""
            SELECT DISTINCT p.source,p.id,p.spawn_tags,p.spawn_weights
            FROM affix_tier_source_evidence e JOIN affix_pool p ON p.id=e.mod_id AND p.source=e.source
            WHERE e.base_en=? AND p.source='ModExplicit' ORDER BY p.source,p.id
        """, (en,)):
            tag,weight=first_matching_weight(item_tags,json.loads(spawn_tags),json.loads(spawn_weights))
            db.execute("INSERT INTO affix_tier_spawn_check VALUES(?,?,?,?,?)",(en,source,mod_id,tag,weight))
            key="no_matching_tag" if weight is None else "zero_weight" if weight==0 else "positive_weight"
            base_result[key]+=1
            counts[key]+=1
            counts["base_pool_pairs"]+=1
        assert sum(base_result.values())>0,en
        per_base[en]=base_result
    return {"counts":counts,"by_base":per_base}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    sources=RULE_SOURCES+[source_url(row[2]) for row in BASES]
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"base_spawn_assessment",populate,sources),
                     ensure_ascii=False,indent=2))
