#!/usr/bin/env python3
"""Match a single fixed number against official two-realm stat wording."""
import argparse
from collections import defaultdict
import json
from pathlib import Path
import re
import unicodedata

from package import extend

PARENT="be1d6b5588fd83f63d4b03cbb39b8689ab116dabc19de536e94653ee927d0937"
VERSION="gpt-pure-3.30-2026.11.27-handoff.9"
NUMBER=re.compile(r"(?<![\w.])(?P<sign>[+-]?)(?P<value>\d+(?:\.\d+)?)(?![\w.])")
SPOTS={
    "SpellsAdditionalUnleashSealInfluence1":(
        "explicit.stat_1264919148","https://poedb.tw/Modifiers_list"
    ),
    "PierceChanceEssence7":(
        "explicit.stat_2067062068","https://poedb.tw/us/Onslaught"
    )
}
SOURCES=[url for _,url in SPOTS.values()]
UNLINKED="""
    FROM affix_pool p WHERE p.verified_trade_ids='[]'
    AND NOT EXISTS(SELECT 1 FROM affix_effect_link b WHERE b.source=p.source AND b.mod_id=p.id)
    AND NOT EXISTS(SELECT 1 FROM affix_grant_wording_link g WHERE g.source=p.source AND g.mod_id=p.id)
    AND NOT EXISTS(SELECT 1 FROM affix_stat_wording_link s WHERE s.source=p.source AND s.mod_id=p.id)
    AND NOT EXISTS(SELECT 1 FROM affix_support_hybrid h WHERE h.source=p.source AND h.mod_id=p.id)
"""


def normalize(text):
    folded=unicodedata.normalize("NFKC",text).replace("−","-").casefold()
    return " ".join(folded.split())


def template(text):
    if any(char in text for char in "()[]#"):
        return None
    matches=list(NUMBER.finditer(text))
    if len(matches)!=1:
        return None
    n=matches[0]
    # Only the magnitude becomes variable. Keep an explicit sign and every condition.
    return text[:n.start("value")]+"#"+text[n.end("value"):]


def populate(db):
    db.executescript("""
        CREATE TABLE affix_fixed_wording(
            source TEXT NOT NULL,mod_id TEXT NOT NULL,stat_id TEXT NOT NULL,
            evidence TEXT NOT NULL,reference TEXT,
            PRIMARY KEY(source,mod_id,stat_id)
        ) WITHOUT ROWID;
        CREATE INDEX affix_fixed_wording_reverse ON affix_fixed_wording(stat_id);
    """)
    by_wording=defaultdict(set)
    for stat_id,wording in db.execute("""
        SELECT w.id,w.text FROM stat_wordings w
        WHERE w.realm='en' AND w.id GLOB 'explicit.stat_*' AND instr(w.text,char(10))=0
        AND EXISTS(SELECT 1 FROM stats s WHERE s.realm='tw' AND s.id=w.id)
        AND EXISTS(SELECT 1 FROM stats s WHERE s.realm='en' AND s.id=w.id)
    """):
        by_wording[normalize(wording)].add(stat_id)
    discovered=[]
    corroborated=[]
    rows=db.execute("SELECT source,id,affix_group,side,item_level,ranges,spawn_tags,spawn_weights "+UNLINKED+
                    " ORDER BY source,id").fetchall()
    for source,mod_id,family,side,level,raw,tags,weights in rows:
        effects=json.loads(raw)
        if len(effects)!=1 or "\n" in effects[0]:
            continue
        candidates=by_wording.get(template(normalize(effects[0])),set())
        for stat_id in sorted(candidates):
            evidence="wording_candidate"
            reference=None
            if source=="ModExplicit" and mod_id in SPOTS:
                expected,reference=SPOTS[mod_id]
                assert candidates=={expected} and stat_id==expected
                evidence="poedb_corroborated_wording"
                corroborated.append({"source":source,"mod_id":mod_id,"stat_id":stat_id,"family":family,
                                     "side":side,"item_level":level,"raw":effects[0],"reference":reference,
                                     "tag_weights":list(zip(json.loads(tags),json.loads(weights),strict=True))})
            discovered.append((source,mod_id,stat_id,evidence,reference))
    assert len(corroborated)==len(SPOTS)
    db.executemany("INSERT INTO affix_fixed_wording VALUES(?,?,?,?,?)",discovered)
    unique=set((row[0],row[1]) for row in discovered)
    counts={"reviewed":len(rows),"sources_with_candidate":len(unique),"candidate_links":len(discovered),
            "corroborated":len(corroborated),"candidate_only":len(unique)-len(corroborated)}
    return {"counts":counts,"corroborated_examples":corroborated}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"fixed_wording",populate,SOURCES),
                     ensure_ascii=False,indent=2))
