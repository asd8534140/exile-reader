#!/usr/bin/env python3
"""Resolve explicit official item and base selections without changing the app parser."""
import argparse
import json
from pathlib import Path
import re
import sqlite3
import unicodedata


class OfficialChoice:
    def __init__(self, database):
        self.db = sqlite3.connect(Path(database).resolve().as_uri() + "?mode=ro", uri=True)
        self.db.row_factory = sqlite3.Row

    def candidates(self, realm, name):
        # Match the normalization used by the frozen catalog builder.
        key = re.sub(r"[\s'’‘‐‑–_．·.]+", "", unicodedata.normalize("NFKC", name).casefold())
        return [dict(row) for row in self.db.execute(
            """SELECT DISTINCT kind, name, base, discriminator FROM items
               WHERE realm=? AND name_key=? AND kind IN ('unique', 'base')
               ORDER BY kind, name, base, discriminator""", (realm, key))]

    def draft(self, realm, name, base=None, kind=None):
        candidates = self.candidates(realm, name)
        choices = [row for row in candidates
                   if (kind is None or row["kind"] == kind)
                   and (base is None or row["base"] == base)]
        result = {"choices": choices or candidates, "item": None, "trade_json": None,
                  "status": "no_exact_match"}
        if not choices:
            return result
        if len(choices) != 1:
            result["status"] = "confirm_base_or_version"
            return result
        item = choices[0]
        if not item["base"]:
            result["status"] = "unsupported_base"
            return result

        query = {"status": {"option": "online"},
                 "stats": [{"type": "and", "filters": []}],
                 "type": item["base"]}
        if item["kind"] == "unique":
            query["name"] = item["name"]
        result.update(item=item, status="trade_draft",
                      trade_json={"query": query, "sort": {"price": "asc"}})
        return result


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database")
    parser.add_argument("name")
    parser.add_argument("--realm", choices=("tw", "en"), default="tw")
    parser.add_argument("--base")
    parser.add_argument("--kind", choices=("base", "unique"))
    args = parser.parse_args()
    print(json.dumps(OfficialChoice(args.database).draft(args.realm, args.name, args.base, args.kind),
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
