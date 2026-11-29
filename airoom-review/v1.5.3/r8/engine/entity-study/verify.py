#!/usr/bin/env python3
"""Validate r3 glossary, prior answers and source-disjoint entity questions."""
import argparse
import hashlib
import json
from pathlib import Path
from urllib.parse import urlsplit

from evaluate import grade, source_key
from query import Resolver
from roll_contract import draft

HERE = Path(__file__).resolve().parent
CATALOG = HERE.parent


def read_jsonl(path):
    return [json.loads(raw) for raw in path.read_text().splitlines() if raw]


def thread_key(url):
    parts = urlsplit(url)
    if parts.netloc.removeprefix("www.") == "reddit.com" and "/comments/" in parts.path:
        return ("reddit", parts.path.split("/comments/", 1)[1].split("/", 1)[0])
    return str(source_key(url))


def compare_regression(prior, current, cases):
    old = [grade(row, prior.parse(row["input"], row["realm"])) for row in cases]
    new = [grade(row, current.parse(row["input"], row["realm"])) for row in cases]
    for row, before, after in zip(cases, old, new):
        assert not before["pass"] or after["pass"], row["id"]
        assert before["wrong_recognition"] or not after["wrong_recognition"], row["id"]
    return {"tested": len(cases), "old_pass": sum(x["pass"] for x in old),
            "new_pass": sum(x["pass"] for x in new)}


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("r2", type=Path)
    cli.add_argument("r3", type=Path)
    cli.add_argument("--sources", type=Path, required=True, help="r3 packed sources.tsv")
    cli.add_argument("--catalog-project", type=Path, default=CATALOG)
    args = cli.parse_args()
    lock = json.loads((CATALOG / "official-audit/freeze.json").read_text())
    assert hashlib.sha256(args.r3.read_bytes()).hexdigest() == lock["catalog_sha256"]
    before, current = Resolver(args.r2), Resolver(args.r3)
    previous_cases = [read_jsonl(args.catalog_project / rel) for rel in
                      ("evidence/holdout.jsonl", "ptt-terms/holdout.jsonl", "forum-qa/holdout.jsonl")]
    excluded = {thread_key(row["source"]) for group in previous_cases for row in group}
    excluded.update(thread_key(row.split("\t")[1]) for row in args.sources.read_text().splitlines()
                    if row and not row.startswith("#"))
    corpus = []
    for case in read_jsonl(HERE / "holdout.jsonl"):
        key = thread_key(case["source"])
        assert key not in excluded, case["source"]
        excluded.add(key)
        out = current.parse(case["input"], case["realm"])
        corpus.append({"id": case["id"], **grade(case, out), "actual": out})
    exact_names = []
    for text, expected in [("MB", "魔血"), ("HH", "獵首"), ("法师之血", "魔血"), ("害人之口", "頑皮裂齒獸")]:
        result = current.parse(text, "tw")
        assert result["item"]["name"] == expected
        assert result["trade_json"]["query"]["name"] == expected
        exact_names.append({"alias": text, "name": expected})
    ambiguous = []
    for text in ("MoM", "自爆頭", "小獵首"):
        result = current.parse(text, "tw")
        assert result["needs_confirmation"] and result["trade_json"] is None, result
        ambiguous.append({"input": text, "reference_candidate": result["item"],
                          "needs_confirmation": True, "trade_json": None, "reasons": result["reasons"]})
    roll_checks = []
    for realm, entity, count, side, id in (
        ("tw", "Voices", 1, None, "explicit.stat_1085446536"),
        ("en", "Voices", 7, None, "explicit.stat_1085446536"),
        ("tw", "Mageblood", 4, "left", "explicit.stat_2388347909"),
        ("en", "Mageblood", 4, "right", "explicit.stat_2651470813"),
    ):
        result = draft(current.db, realm, entity, count, side)
        actual = result["trade_json"]["query"]["stats"][0]["filters"][0]
        assert actual["id"] == id and actual["value"] == {"min": count, "max": count}, result
        roll_checks.append({"realm": realm, "entity": entity, "count": count, "side": side, "actual": result})
    for entity, count, side in (("Voices", 2, None), ("Mageblood", 4, None), ("Mageblood", 5, "left")):
        result = draft(current.db, "tw", entity, count, side)
        assert result["needs_confirmation"] and result["trade_json"] is None
        roll_checks.append({"entity": entity, "count": count, "side": side, "actual": result})
    output = {
        "independent_holdout": {"tested": len(corpus), "passed": sum(row["pass"] for row in corpus), "cases": corpus},
        "structured_contract_checks": roll_checks,
        "exact_alias_checks": exact_names,
        "ambiguous_alias_checks": ambiguous,
        "prior_regression": [compare_regression(before, current, rows) for rows in previous_cases[:2]],
    }
    print(json.dumps(output, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
