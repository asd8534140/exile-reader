#!/usr/bin/env python3
"""Verify actual format-2 update and rollback, with batch-specific data checks."""
import argparse
import json
from pathlib import Path
import sqlite3
import sys
import tempfile

sys.path.insert(0,str(Path(__file__).resolve().parent.parent))
from import_check import read_archive, set_selection, store


def verify_pair(old_archive, new_archive, check):
    old = read_archive(old_archive)[0]["catalog_sha256"]
    new = read_archive(new_archive)[0]["catalog_sha256"]
    if old==new:
        raise ValueError("expected distinct catalog revisions")
    with tempfile.TemporaryDirectory() as directory:
        root = Path(directory)
        store(root,old_archive)
        store(root,new_archive)
        pointer = root/"state.json"
        assert json.loads(pointer.read_text()) == {"current":new,"previous":old}
        with sqlite3.connect((root/(new+".sqlite")).resolve().as_uri()+"?mode=ro",uri=True) as db:
            evidence = check(db)
        set_selection(pointer,old,new)
        assert json.loads(pointer.read_text()) == {"current":old,"previous":new}
    return {"actual_update_rollback_pass":True,**evidence}


def support_hybrids(db):
    total = db.execute("""
        SELECT COUNT(*),COUNT(DISTINCT support_id) FROM affix_support_hybrid h
        JOIN stats tw ON tw.id=h.support_id AND tw.realm='tw'
        JOIN stats en ON en.id=h.support_id AND en.realm='en'
    """).fetchone()
    assert total==(30,10)
    fire = db.execute("""
        SELECT h.support_level,h.damage_min,h.damage_max,p.item_level,
               p.spawn_tags,p.spawn_weights,p.side
        FROM affix_support_hybrid h JOIN affix_pool p ON p.source=h.source AND p.id=h.mod_id
        WHERE h.support_id='explicit.effect_1571191461' ORDER BY support_level
    """).fetchall()
    assert [row[:4] for row in fire]==[(16,101,115,68),(18,116,126,75),(20,127,134,80)]
    assert all(row[-1]=="Prefix" and "sword_shaper" in json.loads(row[4]) for row in fire)
    assert db.execute("SELECT COUNT(*) FROM affix_support_hybrid WHERE mod_id LIKE '%IronGrip%'").fetchone()==(0,)
    return {"two_realm_records":total[0],"added_fire_tiers":fire}


if __name__ == "__main__":
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old",type=Path)
    parser.add_argument("new",type=Path)
    args=parser.parse_args()
    print(json.dumps(verify_pair(args.old,args.new,support_hybrids),ensure_ascii=False,indent=2))
