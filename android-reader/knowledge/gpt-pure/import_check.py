#!/usr/bin/env python3
"""Host verifier for the exact native update ZIP contract and independent rollback."""
import hashlib
import json
import os
from pathlib import Path
import re
import sqlite3
import sys
import tempfile
import zipfile

REQUIRED={"items","stats","terms","paired_entities","mechanics"}
ALLOWED={"manifest.json","catalog.sqlite","catalog.lock.json","freeze.json","sources.tsv","grammar.json",
         "LICENSE-PathOfBuilding.md","LICENSE-ExileAppraiser.txt","LICENSE-Awakened-PoE-Trade.txt","NOTICE.md"}

def read_archive(path):
    if path.stat().st_size>20*1024*1024:
        raise ValueError("ZIP too large")
    with zipfile.ZipFile(path) as archive:
        entries=archive.infolist()
        names={entry.filename for entry in entries}
        if len(names)!=len(entries) or not {"manifest.json","catalog.sqlite"}<=names<=ALLOWED:
            raise ValueError("unsupported entries")
        for entry in entries:
            if entry.is_dir() or entry.file_size>(48*1024*1024 if entry.filename=="catalog.sqlite" else 128*1024):
                raise ValueError("entry too large or wrong type")
        m=json.loads(archive.read("manifest.json"))
        if [m.get(k) for k in ("format","profile","game","game_version")]!=[2,"gpt-pure","POE1","3.30"]:
            raise ValueError("wrong profile")
        if not re.fullmatch("[A-Za-z0-9._-]{1,64}",m["version"]):
            raise ValueError("version")
        db=archive.read("catalog.sqlite")
        if hashlib.sha256(db).hexdigest()!=m["catalog_sha256"]:
            raise ValueError("payload checksum")
        for name,sha in m.get("files",{}).items():
            if hashlib.sha256(archive.read(name)).hexdigest()!=sha:
                raise ValueError("attachment checksum")
        return m,db

def check_file(path):
    with sqlite3.connect(path.resolve().as_uri()+"?mode=ro",uri=True) as db:
        if db.execute("PRAGMA user_version").fetchone()[0]!=2:
            raise ValueError("DB version")
        tables=set()
        for type,name,sql in db.execute("SELECT type,name,sql FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'"):
            if type not in {"table","index"} or not sql or "virtual table" in sql.lower():
                raise ValueError("DB schema")
            if type=="table":
                tables.add(name)
        if not REQUIRED<=tables or db.execute("PRAGMA quick_check").fetchone()[0]!="ok":
            raise ValueError("DB integrity")
        if not db.execute("SELECT 1 FROM items WHERE realm='tw' AND name='魔血' AND kind='unique'").fetchone():
            raise ValueError("official smoke test")

def store(root, archive):
    manifest,content=read_archive(archive)
    sha=manifest["catalog_sha256"]
    target=root/(sha+".sqlite")
    tmp=root/"payload.tmp"
    tmp.write_bytes(content)
    check_file(tmp)
    os.replace(tmp,target)
    pointer=root/"state.json"
    state=json.loads(pointer.read_text()) if pointer.exists() else {}
    if state.get("current")!=sha:
        set_selection(pointer, sha, state.get("current"))

def set_selection(pointer,current,previous):
    tmp=pointer.with_suffix(".tmp")
    tmp.write_text(json.dumps({"current":current,"previous":previous}))
    os.replace(tmp,pointer)

def main():
    path=Path(sys.argv[1])
    with tempfile.TemporaryDirectory() as folder:
        root=Path(folder)
        store(root,path)
        state=root/"state.json"
        original=state.read_bytes()
        malformed=root/"bad.zip"
        with zipfile.ZipFile(malformed,"w") as bad:
            bad.writestr("../escape",b"invalid")
        try:
            store(root,malformed)
            raise AssertionError("malformed ZIP accepted")
        except ValueError:
            assert state.read_bytes()==original
        m,raw=read_archive(path)
        updated=root/"updated.sqlite"
        updated.write_bytes(raw)
        with sqlite3.connect(updated) as db:
            db.execute("CREATE TABLE proof_test(stage TEXT)")
        data=updated.read_bytes()
        m["version"]+="-verify"
        m["catalog_sha256"]=hashlib.sha256(data).hexdigest()
        m.pop("files",None)
        archive=root/"update.zip"
        with zipfile.ZipFile(archive,"w",compression=zipfile.ZIP_DEFLATED) as z:
            z.writestr("manifest.json",json.dumps(m))
            z.writestr("catalog.sqlite",data)
        store(root,archive)
        versions=json.loads(state.read_bytes())
        assert versions["current"]==m["catalog_sha256"] and versions["previous"]==json.loads(original)["current"]
        check_file(root/(versions["previous"]+".sqlite"))
        set_selection(state,versions["previous"],versions["current"])
        assert json.loads(state.read_bytes())["current"]==json.loads(original)["current"]
        print("PASS exact package, official smoke lookup, invalid archive leaves pointer intact, independent update and rollback")

if __name__=="__main__":
    main()
