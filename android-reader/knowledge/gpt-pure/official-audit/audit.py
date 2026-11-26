#!/usr/bin/env python3
"""Compare the catalog with the pinned official trade snapshots at row level."""
import argparse
import hashlib
import json
from pathlib import Path
import sqlite3

from build_catalog import namespace


def read_locked(directory, name, lock):
    contents = (directory / name).read_bytes()
    if hashlib.sha256(contents).hexdigest() != lock["files"][name]:
        raise ValueError(f"Snapshot has changed: {name}")
    return json.loads(contents)["result"]


def compare(db, snapshots, lock, realm):
    official_items = set()
    for group in read_locked(snapshots, f"{realm}-items.json", lock):
        for entry in group["entries"]:
            if "type" in entry:
                base = entry["type"]
                official_items.add((group["id"], namespace(group["id"], entry), entry.get("name", base),
                                    base, entry.get("disc", "")))
    stored_items = set(db.execute("SELECT category,kind,name,base,discriminator FROM items WHERE realm=?", (realm,)))
    official_stats = {(entry["id"], entry["text"]) for group in read_locked(snapshots, f"{realm}-stats.json", lock)
                      for entry in group["entries"] if "id" in entry and "text" in entry}
    stored_stats = set(db.execute("SELECT id,text FROM stats WHERE realm=?", (realm,)))
    wordings = stored_stats
    if db.execute("SELECT 1 FROM sqlite_master WHERE name='stat_wordings'").fetchone():
        wordings = set(db.execute("SELECT id,text FROM stat_wordings WHERE realm=?", (realm,)))
    report = {}
    for name, expected, stored in (("items", official_items, stored_items),
                                   ("unique", {r for r in official_items if r[1] == "unique"},
                                    {r for r in stored_items if r[1] == "unique"}),
                                   ("base", {r for r in official_items if r[1] == "base"},
                                    {r for r in stored_items if r[1] == "base"}),
                                   ("stat_ids", {r[0] for r in official_stats}, {r[0] for r in stored_stats}),
                                   ("stat_wordings", official_stats, wordings)):
        report[name] = {"official": len(expected), "matched": len(expected & stored),
                        "unexpected": len(stored - expected), "missing": sorted(expected - stored)}
    return report


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("lock", type=Path)
    cli.add_argument("snapshots", type=Path)
    args = cli.parse_args()
    lock = json.loads(args.lock.read_text())
    path = args.database.resolve()
    if hashlib.sha256(path.read_bytes()).hexdigest() != lock["catalog_sha256"]:
        raise ValueError("Catalog hash does not match the signed-off lock")
    with sqlite3.connect(path.as_uri() + "?mode=ro", uri=True) as db:
        results = {realm: compare(db, args.snapshots, lock, realm) for realm in ("tw", "en")}
        results["data_coverage_limits"] = {
            "official_realms": ["tw", "en"],
            "verified_cn_full_catalog": False,
            "natural_tier_rows": db.execute("SELECT COUNT(*) FROM natural_tier").fetchone()[0],
            "affix_pool_rows": db.execute("SELECT COUNT(*) FROM affix_pool").fetchone()[0],
            "legacy_terms_preserved": db.execute("SELECT COUNT(*) FROM terms WHERE origin='legacy'").fetchone()[0],
        }
    print(json.dumps(results, ensure_ascii=False, indent=2))
    if any(group[key]["missing"] for realm, group in results.items() if realm != "data_coverage_limits"
           for key in ("items", "stat_ids")):
        raise SystemExit(1)


if __name__ == "__main__":
    main()
