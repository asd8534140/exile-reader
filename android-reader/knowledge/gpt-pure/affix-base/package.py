#!/usr/bin/env python3
"""Build an additive, base-qualified update on top of the frozen r5 archive."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import sqlite3

HERE = Path(__file__).resolve().parent
VERSION = "gpt-pure-3.30-2026.11.26.5-handoff.1"
BASELINE_SHA = "13ddc6f0c6dee9fbb89fa4773118e092fb6582d57443409fed64296bd2f1cf9d"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def ring_life_tiers(db, research):
    life = research["life"]
    rows = []
    for mod_id in life["mod_ids"]:
        group, side, level, ranges, ids, tags, weights = db.execute(
            """SELECT affix_group,side,item_level,ranges,verified_trade_ids,spawn_tags,spawn_weights
               FROM affix_pool WHERE source=? AND id=?""", (life["pool_source"], mod_id)
        ).fetchone()
        assert group == life["family"] and side == "Prefix" and json.loads(ids) == [life["stat_id"]]
        pairs = dict(zip(json.loads(tags), json.loads(weights), strict=True))
        # The game's pool uses the first matching spawn tag. Ring 0 beats default 1000.
        weight = next((int(weight) for tag, weight in pairs.items() if tag in research["base_tags"]), 0)
        if weight:
            roll, = json.loads(ranges)
            match = re.fullmatch(r"\+\((\d+)-(\d+)\) to maximum Life", roll)
            assert match, (mod_id, roll)
            rows.append((level, *map(int, match.groups()), side, mod_id, weight))
    rows.sort(reverse=True)
    assert len(rows) == 8 and rows[0][:3] == (44, 100, 114)
    assert len({row[0] for row in rows}) == len(rows)
    return rows


def populate(db, research):
    en, tw = research["base_en"], research["base_tw"]
    assert db.execute(
        "SELECT 1 FROM paired_entities WHERE kind='base' AND en=? AND tw=?", (en, tw)
    ).fetchone()
    db.executescript("""
        CREATE TABLE base_affix_source(
            base_en TEXT NOT NULL, stat_id TEXT NOT NULL, method TEXT NOT NULL, data TEXT NOT NULL,
            PRIMARY KEY(base_en,stat_id,method)
        ) WITHOUT ROWID;
    """)
    life = research["life"]
    natural = []
    for tier, (level, low, high, side, mod_id, weight) in enumerate(ring_life_tiers(db, research), 1):
        db.execute("INSERT INTO natural_tier VALUES(?,?,?,?,?,?,?)",
                   (en, life["stat_id"], tier, level, low, high, side))
        natural.append({"tier": tier, "mod_id": mod_id, "weight": weight})
    db.execute("INSERT INTO base_affix_source VALUES(?,?,?,?)",
               (en, life["stat_id"], "natural", json.dumps({
                   "family": life["family"], "source": life["pool_source"],
                   "tiers": natural, "references": [research["base_source"], *life["references"]]
               })))
    charge = research["minimum_endurance"]
    for profile in charge["profiles"]:
        entry = {"family": charge["family"], **profile}
        for effect in profile["effects"]:
            stat_id = effect["stat_id"]
            assert db.execute("SELECT COUNT(DISTINCT realm) FROM stats WHERE id=?", (stat_id,)).fetchone()[0] == 2
            db.execute("INSERT INTO base_affix_source VALUES(?,?,?,?)",
                       (en, stat_id, profile["method"], json.dumps(entry)))
    return {"natural_tiers_added": len(natural), "source_profiles_added": len(charge["profiles"])}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("r5", type=Path, help="Extracted r5 format-2 ZIP")
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    source = args.r5 / "catalog.sqlite"
    lock = json.loads((args.r5 / "catalog.lock.json").read_text())
    assert sha(source) == lock["catalog_sha256"] == BASELINE_SHA
    args.output.mkdir()
    target = args.output / "catalog.sqlite"
    for path in args.r5.iterdir():
        if path.name not in ("manifest.json", "catalog.lock.json", "freeze.json"):
            shutil.copyfile(path, args.output / path.name)
    shutil.copyfile(HERE.parent / "make_zip.py", args.output / "make_zip.py")
    research = json.loads((HERE / "research.json").read_text())
    with sqlite3.connect(target.resolve().as_uri(), uri=True) as db:
        counts = populate(db, research)
        db.execute("ATTACH DATABASE ? AS r5", (source.resolve().as_uri() + "?mode=ro",))
        for table, in db.execute("SELECT name FROM r5.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            assert db.execute(
                f"SELECT * FROM r5.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1"
            ).fetchone() is None, table
            old_count = db.execute(f"SELECT COUNT(*) FROM r5.{table}").fetchone()[0]
            new_count = db.execute(f"SELECT COUNT(*) FROM main.{table}").fetchone()[0]
            assert new_count == old_count + (counts["natural_tiers_added"] if table == "natural_tier" else 0), table
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    lock["parent"] = {"version": lock["version"], "catalog_sha256": BASELINE_SHA}
    lock["version"] = VERSION
    lock["catalog_sha256"] = sha(target)
    lock["base_affix_research"] = {"counts": counts, "inputs": {
        name: sha(HERE / name) for name in ("research.json", "package.py", "semantic.py", "verify.py")
    }}
    (args.output / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    freeze = {key: lock[key] for key in ("parent", "version", "catalog_sha256", "base_affix_research")}
    (args.output / "freeze.json").write_text(json.dumps(freeze, indent=2) + "\n")
    print(json.dumps(freeze, indent=2))


if __name__ == "__main__":
    main()
