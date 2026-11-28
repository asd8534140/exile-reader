#!/usr/bin/env python3
"""Verify modern two-realm unique identities and separate skill/item slang."""
import argparse
import json
from pathlib import Path

from package import extend

HERE=Path(__file__).resolve().parent
PARENT="8757ad903dd9eca0730b24981c9363ed4b690dc9bacd7c2f2371ddfbdc62ddef"
VERSION="gpt-pure-3.30-2026.11.26-handoff.8"
RESEARCH=json.loads((HERE/"unique_usage.json").read_text())


def populate(db):
    db.executescript("""
        CREATE TABLE unique_usage_profile(target TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID;
        CREATE TABLE unique_usage_alias(
            alias TEXT PRIMARY KEY,target TEXT NOT NULL,canonical TEXT NOT NULL,status TEXT NOT NULL
        ) WITHOUT ROWID;
    """)
    counts={"profiles":0,"active":0,"hold-ambiguous":0}
    for profile in RESEARCH:
        for realm in ("tw","en"):
            assert db.execute("""
                SELECT COUNT(*) FROM items WHERE realm=? AND kind='unique' AND name=? AND base=?
                AND coalesce(discriminator,'')=''
            """,(realm,profile[realm],profile[f"base_{realm}"])).fetchone()==(1,),profile[realm]
        for mechanism in profile["mechanics"]:
            if (key:=mechanism.get("effect_id")):
                assert db.execute("SELECT COUNT(*) FROM stats WHERE id=?",(key,)).fetchone()==(2,),key
        db.execute("INSERT INTO unique_usage_profile VALUES(?,?)",
                   (profile["en"],json.dumps(profile,ensure_ascii=False)))
        counts["profiles"]+=1
        for alias in profile["aliases"]:
            prior=db.execute("SELECT kind,target FROM terms WHERE alias=?",(alias["term"],)).fetchall()
            if prior:
                assert alias["status"]=="hold-ambiguous" and set(prior)=={("unique",profile["en"])},alias["term"]
            db.execute("INSERT INTO unique_usage_alias VALUES(?,?,?,?)",
                       (alias["term"],profile["en"],profile["tw"],alias["status"]))
            counts[alias["status"]]+=1
    return {"counts":counts}


if __name__=="__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    sources=[url for profile in RESEARCH for url in profile["references"]]
    print(json.dumps(extend(args.parent,args.output,PARENT,VERSION,"unique_usage",populate,sources),
                     ensure_ascii=False,indent=2))
