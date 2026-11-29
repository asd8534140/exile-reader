#!/usr/bin/env python3
"""Apply only independently corroborated entries from an item screening batch."""
import argparse
import json
from pathlib import Path
import shutil
import sqlite3

from build_catalog import digest, norm
from verify import rows

VERSION="gpt-pure-3.30-2026.11.26.4"
ROOT=Path(__file__).resolve().parent


def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("prior",type=Path)
    p.add_argument("out",type=Path)
    args=p.parse_args()
    before=args.prior.resolve()
    out=args.out.resolve()
    lock=json.loads((before/"catalog.lock.json").read_text())
    old=before/"catalog.sqlite"
    assert digest(old)==lock["catalog_sha256"]
    out.mkdir()
    catalog=out/"catalog.sqlite"
    shutil.copyfile(old,catalog)
    added=[]
    with sqlite3.connect(catalog.as_uri(),uri=True) as db:
        for alias,locale,english,url,decision in rows("confirmed.tsv"):
            if decision!="ready":
                continue
            items=db.execute("SELECT tw FROM paired_entities WHERE en=? AND kind='unique'",(english,)).fetchall()
            assert len(items)==1,english
            tw=items[0][0]
            for realm,name in (("tw",tw),("en",english)):
                assert db.execute("SELECT 1 FROM items WHERE realm=? AND name=? AND kind='unique'",(realm,name)).fetchone()
            key=norm(alias)
            actives=db.execute("SELECT kind,target FROM terms WHERE key=? AND status='active'",(key,)).fetchall()
            assert all(row==("unique",english) for row in actives),alias
            if actives:
                continue
            source="screen01-"+str(len(added)+1)
            db.execute("INSERT INTO sources VALUES(?,?,?,?,?)",(source,url,"player usage","POE1 historic","community"))
            db.execute("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                       ("unique",alias,key,english,tw,"",source+"|item-live|item-en",locale,"POE1; names rechecked against 3.30","attested", "active","screen-01"))
            added.append((alias,source,url))
        db.commit()
        db.execute("ATTACH DATABASE ? AS prior",(old.as_uri()+"?mode=ro",))
        for table, in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            assert db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone() is None,table
        assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()==(957,)
        assert db.execute("PRAGMA integrity_check").fetchone()==("ok",)
        for table in ("terms","sources"):
            lock["counts"][table]=db.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0]
        lock["counts"]["term_status"]=db.execute(
            "SELECT origin,kind,status,COUNT(*) FROM terms GROUP BY origin,kind,status").fetchall()
    lock["parent"]={"version":lock["version"],"catalog_sha256":lock["catalog_sha256"]}
    lock["version"]=VERSION
    lock["catalog_sha256"]=digest(catalog)
    lock["item_screen_01"]={"inherited_candidates_activated":0,
        "new_aliases":[row[0] for row in added],"inputs":{name:digest(ROOT/name)
        for name in ("batch-01.tsv","confirmed.tsv","verify.py","results.json","build.py")}}
    for name in ("grammar.json","LICENSE-PathOfBuilding.md","LICENSE-ExileAppraiser.txt",
                 "LICENSE-Awakened-PoE-Trade.txt","NOTICE.md","make_zip.py"):
        shutil.copyfile(before/name,out/name)
    sources="".join(f"{key}\t{url}\tplayer usage\tPOE1 historic\tcommunity\n" for _,key,url in added)
    (out/"sources.tsv").write_text((before/"sources.tsv").read_text()+sources)
    (out/"catalog.lock.json").write_text(json.dumps(lock,ensure_ascii=False,indent=2)+"\n")
    (out/"freeze.json").write_text(json.dumps({"version":VERSION,"catalog_sha256":lock["catalog_sha256"],
        "parent":lock["parent"],"item_screen_01":lock["item_screen_01"]},ensure_ascii=False,indent=2)+"\n")
    print(catalog.stat().st_size,lock["catalog_sha256"],[row[0] for row in added])


if __name__=="__main__":
    main()
