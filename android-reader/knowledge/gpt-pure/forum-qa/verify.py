#!/usr/bin/env python3
"""Evaluate source-disjoint, manually normalized forum questions against frozen rules."""
import argparse
import csv
import hashlib
import json
from pathlib import Path
from urllib.parse import parse_qs, urlsplit

from resolve import resolve

ROOT = Path(__file__).resolve().parent
BASE = ROOT.parent


def canonical(url):
    parts = urlsplit(url)
    host = parts.netloc.removeprefix("www.")
    if host.endswith("gamer.com.tw"):
        return ("gamer.com.tw", parse_qs(parts.query).get("snA", [parts.path])[0])
    if host == "reddit.com" and "/comments/" in parts.path:
        return ("reddit.com", parts.path.split("/comments/", 1)[1].split("/", 1)[0])
    return (host, parts.path.rstrip("/"))


def rows(name):
    return [json.loads(line) for line in (ROOT / name).read_text().splitlines() if line]


def sources(path):
    with path.open() as file:
        return {row[0]: row[1] for row in csv.reader(file, delimiter="\t")
                if row and not row[0].startswith("#") and row[0] != "id"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--catalog-dir", type=Path, default=BASE,
                        help="Parent catalog directory with sources.tsv")
    args = parser.parse_args()
    freeze = json.loads((ROOT / "freeze.json").read_text())
    for name, sha in freeze["files"].items():
        if hashlib.sha256((ROOT / name).read_bytes()).hexdigest() != sha:
            raise ValueError(f"Frozen input changed: {name}")

    known = sources(ROOT / "sources.tsv")
    excluded = {canonical(url) for url in known.values()}
    excluded.update(canonical(url) for url in sources(args.catalog_dir / "sources.tsv").values())
    original_holdout = args.catalog_dir / "evidence/holdout.jsonl"
    for line in original_holdout.read_text().splitlines():
        entry = json.loads(line)
        excluded.add(canonical(entry["source"]))

    rules = json.loads((ROOT / "rules.json").read_text())["rules"]
    rule_ids = {rule["id"] for rule in rules}
    if len(rule_ids) != len(rules):
        raise ValueError("Duplicate rule ID")
    for rule in rules:
        if set(rule["sources"]) - known.keys():
            raise ValueError(f"Missing source for {rule['id']}")
    for question in rows("questions.jsonl"):
        if question["source"] not in known or set(question["rules"]) - rule_ids:
            raise ValueError(f"Broken source or rule reference: {question}")

    verified = []
    for case in rows("holdout.jsonl"):
        key = canonical(case["source"])
        if key in excluded:
            raise ValueError(f"Holdout source overlap: {case['source']}")
        excluded.add(key)
        actual = resolve(case["context"], rules)
        expected = case["expected"]
        outcomes = sorted(fact["outcome"] for fact in actual["facts"])
        passed = (outcomes == sorted(expected["outcomes"])
                  and actual["needs_confirmation"] == expected["needs_confirmation"]
                  and actual["trade_json"] is None)
        verified.append({"id": case["id"], "pass": passed, "actual": actual})
    print(json.dumps({"passed": sum(row["pass"] for row in verified),
                      "tested": len(verified), "cases": verified}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
