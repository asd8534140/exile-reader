#!/usr/bin/env python3
"""Build the additive PTT catalog update from the frozen format-2 SQLite release."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import shutil
import sqlite3

from build_catalog import norm

HERE = Path(__file__).resolve().parent
RELEASE = "gpt-pure-3.30-2026.11.26.2"


def rows(path):
    with path.open() as file:
        return list(csv.reader((line for line in file if not line.startswith("#")), delimiter="\t"))


def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def build_terms(db, allowed_sources):
    all_terms = []
    for kind, alias, target, source, note in rows(HERE / "terms.tsv"):
        assert set(source.split("|")) <= allowed_sources, source
        key = norm(alias)
        canonical = ""
        status = "active"
        if kind in {"unique", "held-unique"}:
            pair = db.execute("SELECT tw FROM paired_entities WHERE kind='unique' AND en=?", (target,)).fetchall()
            assert len(pair) == 1, (alias, target, pair)
            canonical = pair[0][0]
            for realm, name in (("en", target), ("tw", canonical)):
                official = db.execute("SELECT 1 FROM items WHERE realm=? AND kind='unique' AND name=?",
                                      (realm, name)).fetchone()
                assert official, (realm, name)
            if kind == "held-unique":
                status = "hold-ambiguous"
                kind = "unique"
        elif kind == "stat":
            labels = dict(db.execute("SELECT realm,text FROM stats WHERE id=?", (target,)))
            assert set(labels) == {"tw", "en"}, (alias, target)
            canonical = labels["tw"]
        elif kind == "context":
            assert db.execute("SELECT 1 FROM mechanics WHERE key=?", (target,)).fetchone(), target
            status = "context"
        else:
            raise ValueError(f"Invalid term type {kind}")
        for prior_kind, prior_target in db.execute(
                "SELECT kind,target FROM terms WHERE key=? AND status='active'", (key,)):
            assert (prior_kind, prior_target) == (kind, target), (alias, prior_kind, prior_target)
        all_terms.append((kind, alias, key, target, canonical, note, source, "tw", "see sources",
                          "attested with official target or contextual", status, "ptt-questions"))
    db.executemany("INSERT INTO terms VALUES(?,?,?,?,?,?,?,?,?,?,?,?)", all_terms)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("base", type=Path, help="Directory with the verified first pack")
    parser.add_argument("output", type=Path, help="New empty release directory")
    args = parser.parse_args()
    base = args.base.resolve()
    output = args.output.resolve()
    baseline = base / "catalog.sqlite"
    lock = json.loads((base / "catalog.lock.json").read_text())
    assert sha(baseline) == lock["catalog_sha256"], "Base is not the verified release"
    output.mkdir()
    destination = output / "catalog.sqlite"
    shutil.copyfile(baseline, destination)
    with sqlite3.connect(destination.as_uri(), uri=True) as db:
        new_sources = rows(HERE / "sources.tsv")
        db.executemany("INSERT INTO sources VALUES(?,?,?,?,?)", new_sources)
        known_sources = {row[0] for row in db.execute("SELECT id FROM sources")}
        notes = rows(HERE / "mechanics.tsv")
        for note in notes:
            assert set(note[3].split("|")) <= known_sources, note
        db.executemany("INSERT INTO mechanics VALUES(?,?,?,?,?)", notes)
        build_terms(db, known_sources)
        for line in (HERE / "questions.jsonl").read_text().splitlines():
            case = json.loads(line)
            assert case["source"] in known_sources
            for stat in case["condition"].get("all_stats", ()):
                assert db.execute("SELECT COUNT(*) FROM stats WHERE id=?", (stat,)).fetchone() == (2,), stat
        status_counts = dict(db.execute("SELECT status, count(*) FROM terms WHERE origin='ptt-questions' GROUP BY status"))
        db.commit()
        db.execute("ATTACH DATABASE ? AS prior", (baseline.as_uri() + "?mode=ro",))
        for table in ("items", "stats", "static", "trade_filters", "paired_entities", "passive",
                      "affix_pool", "natural_tier", "related_source", "terms", "mechanics", "sources"):
            preserved = db.execute(f"SELECT * FROM prior.{table} EXCEPT SELECT * FROM main.{table} LIMIT 1").fetchone()
            assert preserved is None, table
        assert db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone() == (957,)
        assert db.execute("PRAGMA integrity_check").fetchone() == ("ok",)
        lock["counts"]["terms"] = db.execute("SELECT COUNT(*) FROM terms").fetchone()[0]
        lock["counts"]["mechanics"] = db.execute("SELECT COUNT(*) FROM mechanics").fetchone()[0]
        lock["counts"]["term_status"] = db.execute(
            "SELECT origin,kind,status,COUNT(*) FROM terms GROUP BY origin,kind,status").fetchall()

    updates = {name: sha(HERE / name) for name in ("terms.tsv", "sources.tsv", "mechanics.tsv", "questions.jsonl", "extend.py")}
    lock["parent"] = {"version": lock["version"], "catalog_sha256": lock["catalog_sha256"]}
    lock["version"] = RELEASE
    lock["catalog_sha256"] = sha(destination)
    lock["ptt_batch"] = {"input_sha256": updates, "terms_by_status": status_counts}
    (output / "catalog.lock.json").write_text(json.dumps(lock, ensure_ascii=False, indent=2) + "\n")
    (output / "freeze.json").write_text(json.dumps(
        {"parent": lock["parent"], "catalog_sha256": lock["catalog_sha256"], "input_sha256": updates},
        ensure_ascii=False, indent=2) + "\n")
    for name in ("grammar.json", "LICENSE-PathOfBuilding.md", "LICENSE-ExileAppraiser.txt",
                 "LICENSE-Awakened-PoE-Trade.txt", "NOTICE.md", "make_zip.py"):
        shutil.copyfile(base / name, output / name)
    (output / "sources.tsv").write_text((base / "sources.tsv").read_text() + (HERE / "sources.tsv").read_text())
    print(json.dumps({"status_counts": status_counts, "bytes": destination.stat().st_size,
                      "sha256": lock["catalog_sha256"]}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
