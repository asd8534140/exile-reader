#!/usr/bin/env python3
"""Build the additive ring evidence batch against the frozen r5 catalog."""
import argparse
import hashlib
import json
from pathlib import Path
import re
import shutil
import sqlite3

HERE = Path(__file__).resolve().parent
PARENT = "13ddc6f0c6dee9fbb89fa4773118e092fb6582d57443409fed64296bd2f1cf9d"
VERSION = "gpt-pure-3.30-2026.11.26.6"


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def json_text(data):
    return json.dumps(data, ensure_ascii=False, sort_keys=True)


def weight(tags, weights, base_tags):
    # PoB/PoE tables order specific tags before defaults. Zero still wins.
    return next((int(value) for tag, value in zip(tags, weights, strict=True)
                 if tag in base_tags), 0)


def natural_records(db, evidence):
    for family in evidence["natural"]:
        eligible = []
        for mod_id in family["examined"]:
            row = db.execute("""
                SELECT affix_group, side, item_level, ranges, verified_trade_ids,
                       spawn_tags, spawn_weights
                FROM affix_pool WHERE source='ModExplicit' AND id=?
                """, (mod_id,)).fetchone()
            assert row is not None, mod_id
            group, side, item_level, ranges, ids, tags, weights = row
            assert (group, side) == (family["group"], family["side"]), mod_id
            assert family["trade_id"] in json.loads(ids), mod_id
            ordinary_weight = weight(json.loads(tags), json.loads(weights), evidence["base"]["tags"])
            if ordinary_weight == 0:
                continue
            lines = json.loads(ranges)
            assert len(lines) == 1, mod_id
            legal = re.fullmatch(r"\+\((\d+)-(\d+)\)%? to .+", lines[0])
            assert legal, mod_id
            low, high = map(int, legal.groups())
            eligible.append({
                "key": mod_id, "effect": family["effect"], "group": group,
                "generation": "natural", "side": side, "unit": family["unit"],
                "item_level_min": item_level, "values": [low, high],
                "trade_id": family["trade_id"], "trade_id_status": "official_bilingual",
                "ordinary_weight": ordinary_weight, "sources": family["sources"],
            })
        for tier, record in enumerate(sorted(eligible, key=lambda row: row["values"], reverse=True), 1):
            yield {**record, "tier": tier}


def attach_records(db, evidence):
    base = evidence["base"]
    assert db.execute("SELECT 1 FROM paired_entities WHERE kind='base' AND en=? AND tw=?",
                      (base["en"], base["tw"])).fetchone()
    db.executescript("""
        CREATE TABLE affix_base_evidence(
          base_en TEXT NOT NULL, effect TEXT NOT NULL, variant TEXT NOT NULL,
          generation TEXT NOT NULL, trade_id TEXT, data TEXT NOT NULL,
          PRIMARY KEY(base_en,effect,variant)
        ) WITHOUT ROWID;
        CREATE INDEX affix_base_evidence_trade ON affix_base_evidence(trade_id,base_en);
        CREATE TABLE affix_base_contract(section TEXT PRIMARY KEY,data TEXT NOT NULL) WITHOUT ROWID;
        """)
    natural = list(natural_records(db, evidence))
    rows = [*natural, *evidence["other"]]
    for record in rows:
        assert set(record["sources"]) <= evidence["sources"].keys()
        stat = record["trade_id"]
        if stat:
            assert db.execute("SELECT COUNT(DISTINCT realm) FROM stats WHERE id=? AND realm IN ('en','tw')",
                              (stat,)).fetchone()[0] == 2, stat
        db.execute("INSERT INTO affix_base_evidence VALUES(?,?,?,?,?,?)",
                   (base["en"], record["effect"], record["key"], record["generation"], stat, json_text(record)))
    assert not db.execute("SELECT 1 FROM natural_tier WHERE base_en=?", (base["en"],)).fetchone()
    db.executemany("INSERT INTO natural_tier VALUES(?,?,?,?,?,?,?)", [
        (base["en"], row["trade_id"], row["tier"], row["item_level_min"], *row["values"], row["side"])
        for row in natural
    ])
    db.executemany("INSERT INTO affix_base_contract VALUES(?,?)", [
        (key, json_text(evidence[key])) for key in ("patch", "observed_taipei", "scope", "base", "sources", "aggregation")
    ])
    source_rows = [("ring-affix-" + key, url, "base and affix evidence", evidence["patch"], "cross-referenced")
                   for key, url in sorted(evidence["sources"].items()) if not key.startswith("official_")]
    db.executemany("INSERT INTO sources VALUES(?,?,?,?,?)", source_rows)
    return source_rows, len(natural), len(rows)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("parent", type=Path)
    parser.add_argument("output", type=Path)
    options = parser.parse_args()
    parent, out = options.parent.resolve(), options.output.resolve()
    prior = parent / "catalog.sqlite"
    lock = json.loads((parent / "catalog.lock.json").read_text())
    assert sha(prior) == lock["catalog_sha256"] == PARENT
    out.mkdir()
    target = out / "catalog.sqlite"
    shutil.copyfile(prior, target)
    evidence = json.loads((HERE / "evidence.json").read_text())
    with sqlite3.connect(target.as_uri(), uri=True) as db:
        source_rows, natural, records = attach_records(db, evidence)
        db.commit()
        db.execute("ATTACH DATABASE ? AS prior", (prior.as_uri() + "?mode=ro",))
        grown = {"natural_tier": natural, "sources": len(source_rows)}
        for table, in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table'"):
            assert table.isidentifier()
            before, after = (db.execute(f"SELECT COUNT(*) FROM {schema}.{table}").fetchone()[0]
                             for schema in ("prior", "main"))
            assert after - before == grown.get(table, 0), table
            assert not db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone(), table
        assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
    for path in parent.iterdir():
        if path.is_file() and path.name not in {"catalog.sqlite", "catalog.lock.json", "freeze.json"}:
            shutil.copyfile(path, out / path.name)
    with (out / "sources.tsv").open("a") as source_file:
        for row in source_rows:
            source_file.write("\t".join(row) + "\n")
    lock.update(parent={"version": lock["version"], "catalog_sha256": PARENT},
                version=VERSION, catalog_sha256=sha(target))
    batch = {"tables_added": 2, "records": records, "natural_tiers": natural,
             "source_links": len(source_rows), "catalog_bytes": target.stat().st_size,
             "inputs": {name: sha(HERE / name) for name in ("evidence.json", "package.py", "verify.py")}}
    lock["ring_affix_batch"] = batch
    (out / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    freeze = {key: lock[key] for key in ("version", "parent", "catalog_sha256", "ring_affix_batch")}
    (out / "freeze.json").write_text(json.dumps(freeze, ensure_ascii=False, indent=2) + "\n")
    print(json_text(freeze))


if __name__ == "__main__":
    main()
