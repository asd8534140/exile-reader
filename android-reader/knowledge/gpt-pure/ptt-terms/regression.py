#!/usr/bin/env python3
"""Recheck the previous 16 cases and added aliases against the additive catalog."""
import argparse
import json
from pathlib import Path

from evaluate import grade
from query import Resolver

HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("original", type=Path)
    parser.add_argument("new_database", type=Path)
    args = parser.parse_args()
    before, after = Resolver(args.original / "catalog.sqlite"), Resolver(args.new_database)
    cases = [json.loads(line) for line in (args.original / "evidence/holdout.jsonl").read_text().splitlines()]
    regression = []
    for row in cases:
        previous = grade(row, before.parse(row["input"], row["realm"]))
        current = grade(row, after.parse(row["input"], row["realm"]))
        assert not previous["pass"] or current["pass"], row["id"]
        assert previous["wrong_recognition"] or not current["wrong_recognition"], row["id"]
        regression.append({"id": row["id"], "original": previous, "updated": current})
    aliases = []
    for term in after.db.execute(
            "SELECT kind,alias,target,canonical FROM terms WHERE origin='ptt-questions' AND status='active'"):
        for realm in ("tw", "en"):
            if term["kind"] == "stat":
                assert term["target"] in after.by_realm[realm]
                row = {"alias": term["alias"], "realm": realm, "stat_id": term["target"]}
            else:
                result = after.parse(term["alias"], realm)
                official_name = term["canonical"] if realm == "tw" else term["target"]
                assert result["item"]["name"] == official_name, (term["alias"], result)
                assert result["trade_json"]["query"]["name"] == official_name, (term["alias"], result)
                row = {"alias": term["alias"], "realm": realm, "trade_query": result["trade_json"]["query"]}
            aliases.append(row)
    print(json.dumps({"prior_suite": regression, "attested_alias_and_id_checks": aliases},
                     ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
