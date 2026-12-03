#!/usr/bin/env python3
"""Structured stat index for the smart-search training tools (free, offline).

Reads assets/itemdb/poe1-330.tsv.gz (price core's trade stats, Traditional Chinese + English, same
trade ids on both realms) and tier-ladders.tsv.gz (PoB natural affix tiers: prefix/suffix, legal
ranges). Writes out/stat-index.jsonl, one stat per line:
  {id, kind, zh, en, slot, min, max, tiers}
slot = prefix|suffix when the stat is a natural gear affix, "pseudo" for trade pseudo stats, else "".
Run from anywhere:  python3 -I build_index.py
"""
import gzip, json, os, sys, collections

HERE = os.path.dirname(os.path.abspath(__file__))
ITEMDB = os.path.join(HERE, "..", "..", "assets", "itemdb")
OUT = os.path.join(HERE, "out", "stat-index.jsonl")

def rows(name):
    with gzip.open(os.path.join(ITEMDB, name), "rt", encoding="utf-8") as f:
        for line in f:
            yield line.rstrip("\n").split("\t")

def main():
    zh, en, kind = {}, {}, {}
    for r in rows("poe1-330.tsv.gz"):
        if r[0] != "S" or len(r) != 6:
            continue
        lang, typ, text, ids = r[1], r[2], r[4 - 1 + 0] if False else r[3], r[5]
        # columns: S, lang, type, text(this lang), English text, ids
        text = r[3]
        first = ids.split(",")[0]
        stat_id = first
        for cand in ids.split(","):
            if cand.startswith("explicit.") or cand.startswith("pseudo."):
                stat_id = cand
                break
        if lang == "cmn-Hant":
            # several Chinese variants share one id (e.g. a "no …" form): prefer the one with the # placeholder
            if stat_id not in zh or ("#" not in zh[stat_id] and "#" in text):
                zh[stat_id] = text
        else:
            en.setdefault(stat_id, r[4])
        kind.setdefault(stat_id, typ)
    ladders = collections.defaultdict(lambda: {"slot": set(), "min": None, "max": None, "tiers": 0})
    for r in rows("tier-ladders.tsv.gz"):
        if r[0] != "T" or len(r) != 8:
            continue
        sid, lo, hi, slot = r[2], int(r[5]), int(r[6]), r[7]
        d = ladders[sid]
        d["slot"].add(slot)
        d["min"] = lo if d["min"] is None else min(d["min"], lo)
        d["max"] = hi if d["max"] is None else max(d["max"], hi)
        d["tiers"] += 1
    out = []
    for sid in sorted(set(zh) | set(en)):
        d = ladders.get(sid)
        slot = "pseudo" if sid.startswith("pseudo.") else ("/".join(sorted(d["slot"])) if d else "")
        out.append({"id": sid, "kind": kind.get(sid, ""), "zh": zh.get(sid, ""), "en": en.get(sid, ""), "slot": slot,
                    "min": d["min"] if d else None, "max": d["max"] if d else None, "tiers": d["tiers"] if d else 0})
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        for o in out:
            f.write(json.dumps(o, ensure_ascii=False) + "\n")
    natural = sum(1 for o in out if o["slot"] in ("prefix", "suffix", "prefix/suffix"))
    print(f"stats {len(out)}  natural gear affixes {natural}  pseudo {sum(1 for o in out if o['slot']=='pseudo')}  -> {OUT}")

if __name__ == "__main__":
    main()
