#!/usr/bin/env python3
"""Build a variant-aware item triage ledger and validate source-attested alias targets."""
import argparse
import json
import sqlite3
from collections import Counter
from pathlib import Path
from urllib.parse import urlsplit

HERE = Path(__file__).resolve().parent


def rows(name):
    return [line.split("\t") for line in (HERE / name).read_text().splitlines()
            if line and not line.startswith("#")]


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    db = sqlite3.connect(args.database.resolve().as_uri()+"?mode=ro", uri=True)
    official = {tuple(x) for x in db.execute("SELECT DISTINCT realm,kind,name,base,discriminator FROM items WHERE kind IN ('base','unique')")}
    counts = Counter()
    scanned = set()
    identities = {}
    for en, decision, candidates, note in rows("batch-01.tsv"):
        assert decision in ("known", "uncertain", "none") and en not in identities
        assert bool(candidates) == (decision != "none")
        names = db.execute("SELECT kind,en,tw FROM paired_entities WHERE en=? AND kind IN ('base','unique')", (en,)).fetchall()
        assert len(names) == 1, en
        kind, en, tw = names[0]
        variants = [row for row in official if row[1] == kind and row[2] == (en if row[0] == "en" else tw)]
        assert {row[0] for row in variants} == {"tw", "en"}
        assert not (set(variants) & scanned), en
        scanned.update(variants)
        counts[decision] += len(variants)
        identities[en] = {"tw": tw, "kind": kind, "variants": sorted(variants), "triage": decision}
    review = []
    for alias, locale, en, source, decision in rows("confirmed.tsv"):
        assert en in identities and locale in ("tw", "cn", "en")
        assert urlsplit(source).scheme == "https"
        review.append({"alias": alias, "locale": locale, "en": en, "tw": identities[en]["tw"],
                       "decision": decision, "source": source})
    assert 100 <= len(scanned) <= 200
    print(json.dumps({"regional_rows": len(scanned), "identity_groups": len(identities),
                      "total_official_rows": len(official), "coverage_percent": round(len(scanned)/len(official)*100, 2),
                      "triage": dict(counts), "verified_ready": sum(x["decision"] == "ready" for x in review),
                      "historical_held": sum(x["decision"] != "ready" for x in review),
                      "alias_review": review, "identities": identities}, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
