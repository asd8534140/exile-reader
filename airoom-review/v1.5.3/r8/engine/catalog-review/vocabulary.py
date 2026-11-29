#!/usr/bin/env python3
"""Package bilingual general equipment concepts and verified bench recipe evidence."""
import argparse
import json
from pathlib import Path
import unicodedata

from package import extend

HERE=Path(__file__).resolve().parent
PARENT="0ba5c882c4d43af806b0af777c0c3d8e8e66aa35094c971fed321ee96147f53d"
VERSION="gpt-pure-3.30-2026.11.26-handoff.7"
VOCABULARY=json.loads((HERE/"vocabulary.json").read_text())
CRAFT=json.loads((HERE.parent/"craft-mana/recipes.json").read_text())


def fold(text):
    return unicodedata.normalize("NFKC",text).strip().casefold()


def check_ids(db, keys):
    for key in keys:
        assert db.execute("SELECT COUNT(DISTINCT realm) FROM stats WHERE id=?",(key,)).fetchone() == (2,),key


def populate(db):
    db.executescript("""
        CREATE TABLE affix_vocabulary(concept TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID;
        CREATE TABLE affix_bench_recipe(
            stat_id TEXT NOT NULL, craft_tier INTEGER NOT NULL, value_min INTEGER NOT NULL,
            value_max INTEGER NOT NULL, data TEXT NOT NULL,
            PRIMARY KEY(stat_id,craft_tier)
        ) WITHOUT ROWID;
    """)
    seen={row[0] for row in db.execute("SELECT alias FROM affix_alias")}
    original=len(seen)
    for concept in VOCABULARY["concepts"]:
        aliases={fold(term) for term in concept["terms"]}
        assert not (aliases & seen),concept["key"]
        seen.update(aliases)
        check_ids(db,concept["ids"])
        db.execute("INSERT INTO affix_vocabulary VALUES(?,?)",
                   (concept["key"],json.dumps(concept,ensure_ascii=False)))
    for variant in CRAFT["variants"]:
        check_ids(db,[variant["stat_id"]])
        data={k:v for k,v in CRAFT.items() if k!="variants"}
        data.update(scope=variant["scope"], evidence=variant["family_evidence"])
        for i,(lo,hi) in enumerate(variant["ranges"],1):
            assert lo<=hi<0
            db.execute("INSERT INTO affix_bench_recipe VALUES(?,?,?,?,?)",
                       (variant["stat_id"],i,lo,hi,json.dumps(data,ensure_ascii=False)))
    return {"counts":{"concepts":len(VOCABULARY["concepts"]),"aliases":len(seen)-original,
                      "bench_recipe_variants":db.execute("SELECT COUNT(*) FROM affix_bench_recipe").fetchone()[0]}}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"equipment_vocabulary",populate,
                            VOCABULARY["sources"]+CRAFT["references"]),ensure_ascii=False,indent=2))
