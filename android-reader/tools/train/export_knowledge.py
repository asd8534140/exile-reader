#!/usr/bin/env python3
"""Imports validated aliases into the app's knowledge file (assets/itemdb/search-knowledge.tsv).
Keeps the hand-picked seed lines, replaces everything produced by earlier imports, and never writes a word that
is already built in (validate_cases.py already dropped those). Run after validate_cases.py."""
import os, datetime
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "data", "accepted-aliases.tsv")
DST = os.path.join(HERE, "..", "..", "assets", "itemdb", "search-knowledge.tsv")
keep = [l.rstrip("\n") for l in open(DST, encoding="utf-8") if l.startswith("#") or l.rstrip("\n").endswith("\tseed")]
keep = [l for l in keep if not l.startswith("# v1 built")]
rows = [l.rstrip("\n").split("\t") for l in open(SRC, encoding="utf-8")] if os.path.exists(SRC) else []
seen = {l.split("\t")[0] for l in keep if not l.startswith("#")}
out = [f"# v1 built {datetime.date.today()} from tools/train data (validated, >=2 votes)"] + keep
n = 0
for alias, sid, zh, votes in rows:
    if alias in seen:
        continue
    out.append(f"{alias}\t{sid}\t{zh}\t{votes}")
    seen.add(alias); n += 1
open(DST, "w", encoding="utf-8").write("\n".join(out) + "\n")
print(f"search-knowledge.tsv: {n} imported words + {len(keep)} kept lines")
