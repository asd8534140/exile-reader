#!/usr/bin/env python3
"""Add the verified affix lookup index and semantic contract to a format-2 update."""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import shutil
import sqlite3
import unicodedata

HERE=Path(__file__).resolve().parent
VERSION="gpt-pure-3.30-2026.11.26.5"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def fold(text):
    return unicodedata.normalize("NFKC",text).strip().casefold()


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("parent",type=Path)
    p.add_argument("output",type=Path)
    a=p.parse_args()
    parent,output=a.parent.resolve(),a.output.resolve()
    baseline=parent/"catalog.sqlite"
    lock=json.loads((parent/"catalog.lock.json").read_text())
    assert sha(baseline)==lock["catalog_sha256"]
    output.mkdir()
    target=output/"catalog.sqlite"
    shutil.copyfile(baseline,target)
    contract=json.loads((HERE/"concepts.json").read_text())
    counts=Counter()
    with sqlite3.connect(target.as_uri(),uri=True) as db:
        db.executescript("""
        CREATE TABLE affix_concept(concept TEXT PRIMARY KEY,data TEXT NOT NULL);
        CREATE TABLE affix_alias(alias TEXT PRIMARY KEY,concept TEXT NOT NULL);
        CREATE TABLE affix_concept_id(stat_id TEXT NOT NULL,concept TEXT NOT NULL,PRIMARY KEY(stat_id,concept));
        CREATE TABLE affix_trade_link(stat_id TEXT NOT NULL,source TEXT NOT NULL,mod_id TEXT NOT NULL,
                  PRIMARY KEY(stat_id,source,mod_id));
        CREATE TABLE affix_contract(section TEXT PRIMARY KEY,data TEXT NOT NULL);
        CREATE INDEX stat_wordings_id ON stat_wordings(id,realm);
        """)
        official={key for key, in db.execute("SELECT id FROM stats GROUP BY id HAVING COUNT(DISTINCT realm)=2")}
        for c in contract["concepts"]:
            id=c["key"]
            db.execute("INSERT INTO affix_concept VALUES(?,?)",(id,json.dumps(c,ensure_ascii=False)))
            aliases={fold(term) for term in c["terms"]}
            db.executemany("INSERT INTO affix_alias VALUES(?,?)",[(term,id) for term in sorted(aliases)])
            assert set(c.get("ids",()))<=official,id
            db.executemany("INSERT INTO affix_concept_id VALUES(?,?)",[(stat,id) for stat in c.get("ids",())])
        for key in ("version","intent","sources"):
            db.execute("INSERT INTO affix_contract VALUES(?,?)",(key,json.dumps(contract[key],ensure_ascii=False)))
        for source,mid,data in db.execute("SELECT source,id,verified_trade_ids FROM affix_pool"):
            verified=json.loads(data)
            assert set(verified)<=official
            counts["pool_records"]+=1
            if verified: counts["pool_records_linked"]+=1
            else: counts["pool_records_without_verified_link"]+=1
            pairs={(sid,source,mid) for sid in verified}
            db.executemany("INSERT OR IGNORE INTO affix_trade_link VALUES(?,?,?)",sorted(pairs))
        db.commit()
        db.execute("ATTACH DATABASE ? AS prior",(baseline.as_uri()+"?mode=ro",))
        for table, in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            assert db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone() is None,table
        for tab in ("affix_concept","affix_alias","affix_concept_id","affix_trade_link"):
            counts[tab]=db.execute(f"SELECT COUNT(*) FROM {tab}").fetchone()[0]
        counts["distinct_ids_in_pool_links"]=db.execute("SELECT COUNT(DISTINCT stat_id) FROM affix_trade_link").fetchone()[0]
        counts["realm_stat_wordings"]=db.execute("SELECT COUNT(*) FROM stat_wordings").fetchone()[0]
        counts["legacy_gpt_terms"]=db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()[0]
        assert counts["legacy_gpt_terms"]==957
        assert db.execute("PRAGMA integrity_check").fetchone()==("ok",)
    lock["parent"]={"version":lock["version"],"catalog_sha256":lock["catalog_sha256"]}
    lock["version"]=VERSION
    lock["catalog_sha256"]=sha(target)
    lock["affix_semantics"]={"counts":dict(counts),"inputs":{name:sha(HERE/name) for name in
        ("concepts.json","semantic.py","verify.py","package.py")}}
    for name in ("sources.tsv","grammar.json","LICENSE-PathOfBuilding.md","LICENSE-ExileAppraiser.txt",
                 "LICENSE-Awakened-PoE-Trade.txt","NOTICE.md","make_zip.py"):
        shutil.copyfile(parent/name,output/name)
    (output/"catalog.lock.json").write_text(json.dumps(lock,ensure_ascii=False,indent=2)+"\n")
    (output/"freeze.json").write_text(json.dumps({"version":VERSION,"catalog_sha256":lock["catalog_sha256"],
        "parent":lock["parent"],"affix_semantics":lock["affix_semantics"]},ensure_ascii=False,indent=2)+"\n")
    print(json.dumps({"catalog_bytes":target.stat().st_size,"catalog_sha256":lock["catalog_sha256"],
                      "counts":dict(counts)},ensure_ascii=False,indent=2))


if __name__=="__main__":
    main()
