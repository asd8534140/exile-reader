#!/usr/bin/env python3
"""Reference for how a normalized item/count condition maps to an official trade draft."""
import argparse
import json
from pathlib import Path
import sqlite3


def draft(db, realm, entity, count, side=None):
    records = db.execute("SELECT value FROM semantic_study WHERE section='item_rolls'").fetchone()
    rules = {rule["entity"]: rule for rule in json.loads(records[0])}
    if entity not in rules:
        return {"needs_confirmation": True, "trade_json": None, "reason": "unknown item rule"}
    rule = rules[entity]
    if count not in rule["allowed"]:
        return {"needs_confirmation": True, "trade_json": None, "reason": "unsupported item roll"}
    stat_ids = rule["stat_ids"]
    if len(stat_ids) > 1:
        if side not in ("left", "right"):
            return {"needs_confirmation": True, "trade_json": None, "reason": "confirm left or right variant"}
        stat_ids = [stat_ids[0 if side == "left" else 1]]
    elif side is not None:
        return {"needs_confirmation": True, "trade_json": None, "reason": "unexpected variant"}
    item = db.execute("SELECT tw FROM paired_entities WHERE kind='unique' AND en=?", (entity,)).fetchone()
    name = item[0] if realm == "tw" else entity
    bases = db.execute("SELECT DISTINCT base FROM items WHERE realm=? AND kind='unique' AND name=?",
                       (realm, name)).fetchall()
    for stat in stat_ids:
        assert db.execute("SELECT 1 FROM stats WHERE realm=? AND id=?", (realm, stat)).fetchone()
    if len(bases) != 1:
        return {"needs_confirmation": True, "trade_json": None, "reason": "confirm item base"}
    filters = [{"id": stat, "value": {"min": count, "max": count}, "disabled": False} for stat in stat_ids]
    query = {"name": name, "type": bases[0][0], "status": {"option": "online"},
             "stats": [{"type": "and", "filters": filters}]}
    return {"needs_confirmation": False, "trade_json": {"query": query, "sort": {"price": "asc"}}}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("entity")
    cli.add_argument("count", type=int)
    cli.add_argument("--realm", choices=("tw", "en"), default="tw")
    cli.add_argument("--side", choices=("left", "right"))
    args = cli.parse_args()
    with sqlite3.connect(args.database.resolve().as_uri() + "?mode=ro", uri=True) as db:
        result = draft(db, args.realm, args.entity, args.count, args.side)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
