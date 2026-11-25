#!/usr/bin/env python3
"""Imports validated aliases into the app's knowledge file (assets/itemdb/search-knowledge.tsv).
Keeps the hand-picked seed lines, replaces everything produced by earlier imports, and never writes a word that
is already built in (validate_cases.py already dropped those). Run after validate_cases.py."""
import os, datetime
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "data", "accepted-aliases.tsv")
DST = os.path.join(HERE, "..", "..", "assets", "itemdb", "search-knowledge.tsv")
keep = [l.rstrip("\n") for l in open(DST, encoding="utf-8") if l.startswith("#") or l.rstrip("\n").endswith("\tseed")]
keep = [l for l in keep if not l.startswith("# v1 built") and not l.endswith("\tname")]
rows = [l.rstrip("\n").split("\t") for l in open(SRC, encoding="utf-8")] if os.path.exists(SRC) else []
seen = {l.split("\t")[0] for l in keep if not l.startswith("#")}
out = [f"# v1 built {datetime.date.today()} from tools/train data (validated, >=2 votes)"] + keep
n = 0
for alias, sid, zh, votes in rows:
    if alias in seen:
        continue
    out.append(f"{alias}\t{sid}\t{zh}\t{votes}")
    seen.add(alias); n += 1
# Deterministic (no AI): each candidate stat's own Chinese name, stripped of its #/%/+/增加/減少 wording, is a
# phrase players type verbatim ("召喚物最大生命增加13%" contains 召喚物最大生命). Skipped when two stats share it.
import re, sys
sys.path.insert(0, HERE)
import gen_cases
cands = gen_cases.candidates(gen_cases.load_index())
names, clash = {}, set()
for o in cands:
    if o["id"].startswith("pseudo."):
        continue
    t = re.sub(r"[#%％+＋\s]|增加|減少|獲得|有", "", o["zh"])
    if len(t) < 3 or len(t) > 12:
        continue
    if t in names and names[t][0] != o["id"]:
        clash.add(t)
    names.setdefault(t, (o["id"], o["zh"]))
named = 0
for t, (sid, zh) in names.items():
    if t in clash or t in seen:
        continue
    out.append(f"{t}\t{sid}\t{zh}\tname")
    seen.add(t); named += 1
print(f"stat-name phrases added: {named}")
open(DST, "w", encoding="utf-8").write("\n".join(out) + "\n")
print(f"search-knowledge.tsv: {n} imported words + {len(keep)} kept lines")
