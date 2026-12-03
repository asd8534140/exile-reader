#!/usr/bin/env python3
"""Free, offline alias mining from already-validated training cases (no API calls).

Input: KnowledgeMine output (one JSON per case: text, leftover, got, want).
A phrase becomes an alias for stat X only when, over the mined cases, it
  - sits in the part the parser could not place, in >= MIN_SUPPORT cases where X was the one missing stat,
  - and X is wanted in >= MIN_PRECISION of ALL cases whose text contains the phrase (not just the failing ones).
Phrases that are the built-in vocabulary, fillers, or qualifier words alone are skipped.
Usage: mine_aliases.py mine.jsonl existing-knowledge.tsv labels.tsv > new-aliases.tsv
"""
import collections, json, re, sys

MIN_SUPPORT = 2
MIN_PRECISION = 0.95
FILLER = re.compile(r"(的話|詞綴|裝備|物品|東西|道具|私我|密我|有的|來交易|價格|便宜|好談|好說|收|求|找|的|要|有|以上|以下|以內|左右|至少|最少|不要|沒有|不|可以|最好|就好|謝謝|麻煩|請問|想請問|想|幫我|一下|這把|才|值錢|也|都|不挑|隨便|急|出|大概|差不多|嗎|吧|喔|唷|啦|私|我|密|來|交易)")
QUAL = ("召喚物", "小人", "隨從", "敵人", "武器", "圖騰", "陷阱", "地雷", "光環", "技能", "minion")

def main():
    mine = [json.loads(l) for l in open(sys.argv[1], encoding="utf-8") if l.strip()]
    known = set()
    for l in open(sys.argv[2], encoding="utf-8"):
        if l.strip() and not l.startswith("#"):
            known.add(l.split("\t")[0].strip().lower())
    labels = {}
    for l in open(sys.argv[3], encoding="utf-8"):
        f = l.rstrip("\n").split("\t")
        if len(f) >= 2: labels[f[0]] = f[1]
    support = collections.defaultdict(set)   # (phrase, stat) -> case idx
    for i, c in enumerate(mine):
        missing = [x for x in c["want"] if x not in c["got"]]
        if len(missing) != 1 or c["n"] > 4: continue
        stat = missing[0]
        left = c["leftover"]
        # whole words the player typed (split on spaces / punctuation / numbers), not fragments of them
        for tok in re.split(r"[\s　,，、。！!？?~～:：;；()（）「」\"'+＋=＝<>＜＞/／\d%％]+", c["text"]):
            tok = re.sub(r"^(?:幫我|想請問|請問|有沒有|有的|求|收|找|要|想|的|也)+|(?:以上|以下|左右|的話|就好|都可以|可以|嗎|吧|喔|啦|的|也)+$", "", tok)
            if not (2 <= len(tok) <= 8) or tok in known or tok in QUAL: continue
            if FILLER.sub("", tok) != tok: continue
            if tok not in left: continue
            support[(tok, stat)].add(i)
    texts = [re.sub(r"[\s　,，、。·．\-]+", "", c["text"]) for c in mine]
    scored = []
    for (p, stat), idx in support.items():
        if len(idx) < MIN_SUPPORT or p in QUAL or (len(idx) < 3 and len(p) < 4): continue
        holders = [j for j, t in enumerate(texts) if p in t]
        good = sum(1 for j in holders if stat in mine[j]["want"])
        if holders and good / len(holders) >= MIN_PRECISION:
            scored.append((p, stat, len(idx), good, len(holders)))
    # keep the shortest phrase per (stat, support set) so one wording does not appear in five overlapping forms
    scored.sort(key=lambda r: (-r[2], len(r[0])))
    chosen, seen = [], set()
    for p, stat, n, good, held in scored:
        if any(p in q or q in p for q, s in seen if s == stat): continue
        seen.add((p, stat)); chosen.append((p, stat, n, good, held))
    for p, stat, n, good, held in chosen:
        print(f"{p}\t{stat}\t{labels.get(stat, stat)}\tmined:{n}/{good}/{held}")

main()
