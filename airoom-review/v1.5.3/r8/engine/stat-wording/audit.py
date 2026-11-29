#!/usr/bin/env python3
"""Index unambiguous explicit wording without flattening composite stats."""
import argparse
from collections import defaultdict
from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
import sqlite3
import unicodedata

HERE = Path(__file__).resolve().parent
PARENT_SHA = "129b6b1aa0d416d4efcdd99ec1fcefcf436a1bb6c9035b67bb0b0508dea5e242"
VERSION = "gpt-pure-3.30-2026.11.26.6-handoff.4"
NUMBER = r"[+-]?\d+(?:\.\d+)?"
RANGE = re.compile(rf"\({NUMBER}\s*[-–—]\s*{NUMBER}\)")
REFERENCES = ["https://poedb.tw/us/Modifiers_list", "https://poedb.tw/us/Conflux",
              "https://poedb.tw/us/Intuitive_Leap"]


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def normalized(value):
    text = unicodedata.normalize("NFKC", value).replace("−","-").casefold()
    # Preserve line order, line boundaries, signs and conditions.
    return "\n".join(" ".join(line.split()) for line in text.splitlines()).strip()


def scan(db):
    index = defaultdict(set)
    for stat_id, wording in db.execute("""
        SELECT id,text FROM stat_wordings w
        WHERE w.realm='en' AND w.id GLOB 'explicit.stat_*'
        AND EXISTS(SELECT 1 FROM stats s WHERE s.id=w.id AND s.realm='en')
        AND EXISTS(SELECT 1 FROM stats s WHERE s.id=w.id AND s.realm='tw')
    """):
        index[normalized(wording)].add(stat_id)
    matches, held = [], []
    checked = 0
    for source, mod_id, raw in db.execute("""
        SELECT source,id,ranges FROM affix_pool p
        WHERE p.verified_trade_ids='[]'
          AND NOT EXISTS (SELECT 1 FROM affix_effect_link a WHERE a.source=p.source AND a.mod_id=p.id)
          AND NOT EXISTS (SELECT 1 FROM affix_grant_wording_link g WHERE g.source=p.source AND g.mod_id=p.id)
        ORDER BY source,id
    """):
        checked += 1
        lines = json.loads(raw)
        wording = normalized("\n".join(lines))
        template = RANGE.sub("#",wording)
        exact_ids = index[wording]
        ids = exact_ids | index[template]
        if len(ids) == 1:
            matches.append((source,mod_id,next(iter(ids)),"exact" if exact_ids else "range_template",len(lines)))
        elif ids:
            held.append({"source":source,"mod_id":mod_id,"candidate_ids":sorted(ids),"lines":lines})
    return matches, held, checked


def build(parent, output):
    source = parent / "catalog.sqlite"
    lock = json.loads((parent / "catalog.lock.json").read_text())
    assert digest(source) == lock["catalog_sha256"] == PARENT_SHA
    output.mkdir()
    names = ("catalog.sqlite","sources.tsv","grammar.json","LICENSE-PathOfBuilding.md",
             "LICENSE-ExileAppraiser.txt","LICENSE-Awakened-PoE-Trade.txt","NOTICE.md")
    for name in names:
        shutil.copyfile(parent / name, output / name)
    shutil.copyfile(HERE.parent / "make_zip.py", output / "make_zip.py")
    target = output / "catalog.sqlite"
    with sqlite3.connect(target.resolve().as_uri(),uri=True) as db:
        matches, held, checked = scan(db)
        db.executescript("""
            CREATE TABLE affix_stat_wording_link(
                source TEXT NOT NULL,mod_id TEXT NOT NULL,stat_id TEXT NOT NULL,
                wording_match TEXT NOT NULL,line_count INTEGER NOT NULL,
                PRIMARY KEY(source,mod_id)
            ) WITHOUT ROWID;
            CREATE INDEX affix_stat_wording_reverse ON affix_stat_wording_link(stat_id);
        """)
        db.executemany("INSERT INTO affix_stat_wording_link VALUES(?,?,?,?,?)",matches)
        db.execute("ATTACH DATABASE ? AS prior",(source.resolve().as_uri()+"?mode=ro",))
        for table, in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            before = db.execute(f"SELECT COUNT(*) FROM prior.{table}").fetchone()
            assert before == db.execute(f"SELECT COUNT(*) FROM main.{table}").fetchone(), table
            assert not db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone(),table
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    counts = {"reviewed":checked,"wording_links":len(matches),"remaining_unlinked":checked-len(matches),
              "distinct_stat_ids":len({item[2] for item in matches}),
              "multiline_links":sum(item[4]>1 for item in matches),"ambiguous":len(held)}
    lock["parent"] = {"version":lock["version"],"catalog_sha256":PARENT_SHA}
    lock["version"] = VERSION
    lock["catalog_sha256"] = digest(target)
    lock["stat_wording"] = {"counts":counts,"references":REFERENCES,"script_sha256":digest(Path(__file__)),
                            "source":"locked PoB affix_pool and official bilingual stat_wordings"}
    (output/"catalog.lock.json").write_text(json.dumps(lock,ensure_ascii=False,indent=2)+"\n")
    freeze = {key:lock[key] for key in ("parent","version","catalog_sha256","stat_wording")}
    (output/"freeze.json").write_text(json.dumps(freeze,ensure_ascii=False,indent=2)+"\n")
    return {"freeze":freeze,"ambiguous":held}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent",type=Path)
    parser.add_argument("output",type=Path)
    args = parser.parse_args()
    print(json.dumps(build(args.parent,args.output),ensure_ascii=False,indent=2))


if __name__ == "__main__":
    main()
