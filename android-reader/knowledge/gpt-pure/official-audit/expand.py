#!/usr/bin/env python3
"""Add official alternate wordings and reviewed entity profiles to a prior bundle."""
import argparse
import json
from pathlib import Path
import shutil
import sqlite3

from audit import compare, read_locked
from build_catalog import digest, norm, rows

STUDY = Path(__file__).resolve().parents[1] / "entity-study"
VERSION = "gpt-pure-3.30-2026.11.26.3"


def add_official_wordings(db, snapshots, lock):
    db.execute("""CREATE TABLE stat_wordings(
               realm TEXT NOT NULL, id TEXT NOT NULL, text TEXT NOT NULL,
               PRIMARY KEY(realm,id,text),
               FOREIGN KEY(realm,id) REFERENCES stats(realm,id))""")
    for realm in ("tw", "en"):
        source = read_locked(snapshots, f"{realm}-stats.json", lock)
        entries = {(realm, entry["id"], entry["text"])
                   for group in source for entry in group["entries"]
                   if "id" in entry and "text" in entry}
        db.executemany("INSERT INTO stat_wordings VALUES(?,?,?)", sorted(entries))
        report = compare(db, snapshots, lock, realm)
        assert all(not group["missing"] and group["unexpected"] == 0 for group in report.values()), realm


def add_profiles(db):
    db.executemany("INSERT INTO sources VALUES(?,?,?,?,?)", list(rows(STUDY / "sources.tsv")))
    known = {row[0] for row in db.execute("SELECT id FROM sources")}
    db.execute("""CREATE TABLE entity_research(
               target TEXT PRIMARY KEY, tw TEXT NOT NULL, cn TEXT,
               relations TEXT NOT NULL, sources TEXT NOT NULL)""")
    for profile in json.loads((STUDY / "profiles.json").read_text()):
        english = profile["target"]
        pairs = db.execute("SELECT tw FROM paired_entities WHERE kind='unique' AND en=?", (english,)).fetchall()
        assert len(pairs) == 1, english
        tw = pairs[0][0]
        assert set(profile["sources"]) <= known, english
        for realm, name in (("tw", tw), ("en", english)):
            assert db.execute("SELECT 1 FROM items WHERE realm=? AND kind='unique' AND name=?", (realm, name)).fetchone(), name
        source_ids = "|".join(profile["sources"])
        db.execute("INSERT INTO entity_research VALUES(?,?,?,?,?)",
                   (english, tw, profile.get("cn"), json.dumps(profile["relation"]), source_ids))
        key = "item_study_" + norm(english)
        db.execute("INSERT INTO mechanics VALUES(?,?,?,?,?)",
                   ("item", key, "3.30", source_ids, profile["fact"]))
        additions = [(a["text"], "unique", english, a["status"]) for a in profile["aliases"]]
        additions.append((tw + "機制", "context", key, "context"))
        for alias, kind, target, status in additions:
            prior = db.execute("SELECT kind,target FROM terms WHERE key=? AND status='active'", (norm(alias),)).fetchall()
            assert all(row == (kind, target) for row in prior), alias
            db.execute("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)",
                       (kind, alias, norm(alias), target, tw, "", source_ids, "mixed", "3.30",
                        "verified name or sourced community use; held candidates not active", status, "entity-study"))
    semantics = json.loads((STUDY / "semantics.json").read_text())
    for measurement in semantics["item_rolls"]:
        assert measurement["source"] in known
        assert db.execute("SELECT 1 FROM entity_research WHERE target=?", (measurement["entity"],)).fetchone()
        for id in measurement["stat_ids"]:
            assert db.execute("SELECT COUNT(*) FROM stats WHERE id=?", (id,)).fetchone() == (2,), id
    for rule in semantics["guards"]:
        assert rule["source"] in known
        assert rule["allow_auto_item"] is False
    db.execute("CREATE TABLE semantic_study(section TEXT PRIMARY KEY, value TEXT NOT NULL)")
    db.executemany("INSERT INTO semantic_study VALUES(?,?)",
                   [(key, json.dumps(value, ensure_ascii=False)) for key, value in semantics.items()])


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("prior", type=Path)
    cli.add_argument("snapshots", type=Path)
    cli.add_argument("output", type=Path)
    args = cli.parse_args()
    base, output = args.prior.resolve(), args.output.resolve()
    previous = base / "catalog.sqlite"
    lock = json.loads((base / "catalog.lock.json").read_text())
    assert digest(previous) == lock["catalog_sha256"]
    output.mkdir()
    target = output / "catalog.sqlite"
    shutil.copyfile(previous, target)
    with sqlite3.connect(target.as_uri(), uri=True) as db:
        db.execute("PRAGMA foreign_keys=ON")
        add_official_wordings(db, args.snapshots, lock)
        add_profiles(db)
        db.commit()
        db.execute("ATTACH DATABASE ? AS prior", (previous.as_uri() + "?mode=ro",))
        tables = [row[0] for row in db.execute("SELECT name FROM prior.sqlite_master WHERE type='table' ORDER BY name")]
        for table in tables:
            assert table.isidentifier()
            assert db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone() is None, table
        assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
        for table in ("stat_wordings", "entity_research", "terms", "mechanics", "sources"):
            lock["counts"][table] = db.execute(f"SELECT COUNT(*) FROM {table}").fetchone()[0]
        lock["counts"]["term_status"] = db.execute(
            "SELECT origin,kind,status,COUNT(*) FROM terms GROUP BY origin,kind,status").fetchall()
        added = dict(db.execute("SELECT status,count(*) FROM terms WHERE origin='entity-study' GROUP BY status"))
    inputs = {name: digest(STUDY / name) for name in ("profiles.json", "semantics.json", "sources.tsv")}
    inputs.update({"expand.py": digest(Path(__file__)), "audit.py": digest(Path(__file__).with_name("audit.py"))})
    lock["parent"] = {"version": lock["version"], "catalog_sha256": lock["catalog_sha256"]}
    lock["version"] = VERSION
    lock["catalog_sha256"] = digest(target)
    lock["entity_study"] = {"input_sha256": inputs, "new_terms_by_status": added}
    for name in ("grammar.json", "LICENSE-PathOfBuilding.md", "LICENSE-ExileAppraiser.txt",
                 "LICENSE-Awakened-PoE-Trade.txt", "NOTICE.md", "make_zip.py"):
        shutil.copyfile(base / name, output / name)
    (output / "sources.tsv").write_text((base / "sources.tsv").read_text() + (STUDY / "sources.tsv").read_text())
    (output / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    (output / "freeze.json").write_text(json.dumps({"version": VERSION, "parent": lock["parent"],
        "catalog_sha256": lock["catalog_sha256"], "inputs": inputs}, ensure_ascii=False, indent=2) + "\n")
    print(json.dumps({"version": VERSION, "catalog_bytes": target.stat().st_size,
                      "catalog_sha256": lock["catalog_sha256"], "new_terms_by_status": added}, ensure_ascii=False))


if __name__ == "__main__":
    main()
