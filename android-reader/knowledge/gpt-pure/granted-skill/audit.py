#!/usr/bin/env python3
"""Link exact single-line skill grants to locked bilingual official effect wording."""
import argparse
from collections import Counter, defaultdict
from hashlib import sha256
import json
from pathlib import Path
import re
import shutil
import sqlite3

HERE = Path(__file__).resolve().parent
PARENT_SHA = "654ec4cd0611d951ca88273fad60898def65d2d33a29510a73d774d94b6cd41b"
VERSION = "gpt-pure-3.30-2026.11.26.6-handoff.3"
GRANT = re.compile(r"Grants Level (?P<level>[1-9][0-9]*) (?P<skill>[^\n]+)")
REFERENCES = [
    "https://poedb.tw/us/Maw_of_Mischief",
    "https://poedb.tw/tw/Doryanis_Fist",
    "https://poedb.tw/us/Icestorm",
]


def digest(path):
    return sha256(path.read_bytes()).hexdigest()


def scan(db):
    official = defaultdict(set)
    for effect_id, label in db.execute("""
        SELECT e.id,e.text FROM stat_wordings e
        WHERE e.realm='en' AND e.id GLOB 'explicit.effect_*'
          AND EXISTS(SELECT 1 FROM stats s WHERE s.realm='tw' AND s.id=e.id)
          AND EXISTS(SELECT 1 FROM stats s WHERE s.realm='en' AND s.id=e.id)
    """):
        official[label].add(effect_id)
    result = []
    metrics = Counter()
    for src, key, effects in db.execute("""
        SELECT p.source,p.id,p.ranges FROM affix_pool p
        WHERE p.verified_trade_ids='[]' AND NOT EXISTS (
            SELECT 1 FROM affix_effect_link l WHERE l.source=p.source AND l.mod_id=p.id)
        ORDER BY p.source,p.id
    """):
        metrics["reviewed_unlinked"] += 1
        lines = json.loads(effects)
        if len(lines) != 1 or (grant := GRANT.fullmatch(lines[0])) is None:
            continue
        metrics["grant_wording_candidates"] += 1
        ids = official[f'Grants Level # {grant["skill"]}'] | official[lines[0]]
        if len(ids) != 1:
            metrics["ambiguous_or_unmatched_grants"] += 1
            continue
        result.append((src, key, next(iter(ids)), int(grant["level"]), lines[0]))
    metrics["wording_links"] = len(result)
    metrics["distinct_effect_ids"] = len({row[2] for row in result})
    metrics["remaining_unlinked"] = metrics["reviewed_unlinked"] - len(result)
    return result, dict(metrics)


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
    with sqlite3.connect(target.resolve().as_uri(), uri=True) as db:
        data, counts = scan(db)
        db.executescript("""
            CREATE TABLE affix_grant_wording_link(
                source TEXT NOT NULL,mod_id TEXT NOT NULL,effect_id TEXT NOT NULL,
                skill_level INTEGER NOT NULL,wording_en TEXT NOT NULL,
                PRIMARY KEY(source,mod_id)
            ) WITHOUT ROWID;
            CREATE INDEX affix_grant_wording_effect ON affix_grant_wording_link(effect_id,skill_level);
        """)
        db.executemany("INSERT INTO affix_grant_wording_link VALUES(?,?,?,?,?)", data)
        db.execute("ATTACH DATABASE ? AS prior", (source.resolve().as_uri() + "?mode=ro",))
        for table, in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            assert db.execute(f"SELECT COUNT(*) FROM prior.{table}").fetchone() == db.execute(
                f"SELECT COUNT(*) FROM main.{table}").fetchone(), table
            assert not db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone(), table
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    lock["parent"] = {"version": lock["version"], "catalog_sha256": PARENT_SHA}
    lock["version"] = VERSION
    lock["catalog_sha256"] = digest(target)
    lock["granted_skill_wording"] = {"counts": counts, "source": "locked affix_pool and official TW/EN snapshots",
                                     "references": REFERENCES, "script_sha256": digest(Path(__file__))}
    (output / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    freeze = {key: lock[key] for key in ("parent","version","catalog_sha256","granted_skill_wording")}
    (output / "freeze.json").write_text(json.dumps(freeze, ensure_ascii=False, indent=2) + "\n")
    return freeze


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    print(json.dumps(build(args.parent,args.output),ensure_ascii=False,indent=2))


if __name__ == "__main__":
    main()
