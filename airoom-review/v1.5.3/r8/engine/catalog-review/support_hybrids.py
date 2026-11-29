#!/usr/bin/env python3
"""Preserve innate support and local weapon damage as one generation record."""
import argparse
import json
from pathlib import Path
import re

from package import extend

PARENT = "a7150f66d6322a67d4c4fb52f8c4d80fc9bbc0708f08571a21ade7c4a4a44296"
VERSION = "gpt-pure-3.30-2026.11.26-handoff.5"
REFERENCES = ["https://poedb.tw/us/The_Elder","https://poedb.tw/The_Shaper",
              "https://poedb.tw/us/Physical_damage","https://poedb.tw/Fire_damage"]
SUPPORT = re.compile(r"Socketed Gems are Supported by Level (\d+) (.+ Support)")
LOCAL_DAMAGE = re.compile(r"\((\d+)-(\d+)\)% increased Physical Damage")
LOCAL_ID = "explicit.stat_1509134228"


def populate(db):
    db.executescript("""
        CREATE TABLE affix_support_hybrid(
            source TEXT NOT NULL, mod_id TEXT NOT NULL, support_id TEXT NOT NULL,
            support_level INTEGER NOT NULL, local_damage_id TEXT NOT NULL,
            damage_min INTEGER NOT NULL, damage_max INTEGER NOT NULL,
            PRIMARY KEY(source,mod_id)
        ) WITHOUT ROWID;
        CREATE INDEX affix_support_hybrid_reverse ON affix_support_hybrid(support_id,support_level);
    """)
    results, held = [], []
    rows = db.execute("""
        SELECT id,affix_group,side,item_level,ranges,spawn_tags,spawn_weights
        FROM affix_pool
        WHERE source='ModExplicit' AND verified_trade_ids='[]'
          AND id GLOB 'LocalIncreasedPhysicalDamagePercent*Uber*'
        ORDER BY id
    """)
    assert db.execute("SELECT COUNT(*) FROM stats WHERE id=?",(LOCAL_ID,)).fetchone() == (2,)
    for mid, family, side, ilvl, effects, tags, weights in rows:
        lines = json.loads(effects)
        if len(lines)!=2 or not (support := SUPPORT.fullmatch(lines[0])) or not (damage := LOCAL_DAMAGE.fullmatch(lines[1])):
            held.append(mid)
            continue
        ids = db.execute("""
            SELECT en.id FROM stats en JOIN stats tw ON tw.id=en.id
            WHERE en.realm='en' AND tw.realm='tw' AND en.id GLOB 'explicit.effect_*' AND en.text=?
        """,(f"Socketed Gems are Supported by Level # {support[2]}",)).fetchall()
        if len(ids)!=1:
            held.append(mid)
            continue
        assert side=="Prefix" and family.startswith(("LocalPhysicalDamagePercent","LocalIncreasedPhysicalDamagePercent")),mid
        weights = list(zip(json.loads(tags),map(int,json.loads(weights)),strict=True))
        level = int(support[1])
        lo,hi = map(int,damage.groups())
        assert weights[-1]==("default",0) and level in (16,18,20) and lo<=hi,mid
        db.execute("INSERT INTO affix_support_hybrid VALUES(?,?,?,?,?,?,?)",
                   ("ModExplicit",mid,ids[0][0],level,LOCAL_ID,lo,hi))
        results.append({"source_key":mid,"family":family,"item_level":ilvl,"support_id":ids[0][0],
                        "support_level":level,"local_damage":[lo,hi],"spawn_weights":weights})
    assert len(results)>=30
    counts = {"whole_source_records":len(results),"different_supports":len({r["support_id"] for r in results}),
              "held":len(held)}
    counts["newly_explained_records"] = db.execute("""
        SELECT COUNT(*) FROM affix_support_hybrid h
        WHERE NOT EXISTS(SELECT 1 FROM affix_stat_wording_link w WHERE w.source=h.source AND w.mod_id=h.mod_id)
          AND NOT EXISTS(SELECT 1 FROM affix_effect_link e WHERE e.source=h.source AND e.mod_id=h.mod_id)
          AND NOT EXISTS(SELECT 1 FROM affix_grant_wording_link g WHERE g.source=h.source AND g.mod_id=h.mod_id)
    """).fetchone()[0]
    return {"counts":counts,"held":held,"records":results}


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args = parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"support_hybrid",populate,REFERENCES),
                     ensure_ascii=False,indent=2))
