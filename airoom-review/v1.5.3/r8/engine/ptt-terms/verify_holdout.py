#!/usr/bin/env python3
"""Grade R2 player questions that were collected after the catalog and terms were fixed."""
import argparse
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit
import json

from build_catalog import rows
from evaluate import grade, source_key
from query import Resolver
from extend import sha

HERE = Path(__file__).resolve().parent


def load_rows(path):
    return [json.loads(line) for line in path.read_text().splitlines() if line]


def thread_key(url):
    p = urlsplit(url)
    if p.netloc.removeprefix("www.") == "reddit.com" and "/comments/" in p.path:
        return ("reddit", p.path.split("/comments/", 1)[1].split("/", 1)[0])
    return str(source_key(url))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("catalog", type=Path, help="Frozen R2 package directory")
    parser.add_argument("--original", type=Path, required=True)
    parser.add_argument("--forum-holdout", type=Path, required=True)
    args = parser.parse_args()
    freeze = json.loads((args.catalog / "freeze.json").read_text())
    db = args.catalog / "catalog.sqlite"
    assert sha(db) == freeze["catalog_sha256"]
    for name, digest in freeze["input_sha256"].items():
        assert sha(HERE / name) == digest, name

    previous = load_rows(args.original / "evidence/holdout.jsonl") + load_rows(args.forum_holdout)
    excluded = {thread_key(row["source"]) for row in previous}
    for path in (args.catalog / "sources.tsv", args.forum_holdout.with_name("sources.tsv")):
        excluded.update(thread_key(r[1]) for r in rows(path) if r[0] != "id")
    q = Resolver(db)
    counts = Counter()
    results = []
    for row in load_rows(HERE / "holdout.jsonl"):
        key = thread_key(row["source"])
        assert key not in excluded, row["source"]
        excluded.add(key)
        actual = q.parse(row["input"], row["realm"])
        result = grade(row, actual)
        counts["tested"] += 1
        counts["pass"] += int(result["pass"])
        counts["needs_confirmation"] += int(actual["needs_confirmation"])
        counts["wrong_recognition"] += int(result["wrong_recognition"])
        counts["paid_ai"] += int(actual["paid_ai_calls"])
        results.append({"id": row["id"], **result, "actual": actual})
    print(json.dumps({"counts": dict(counts), "cases": results}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
