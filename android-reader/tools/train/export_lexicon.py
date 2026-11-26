#!/usr/bin/env python3
"""Builds the app's search lexicon (free, offline; run after any training step).

  assets/itemdb/stat-catalog.tsv.gz      id TAB kind TAB official zh text TAB common(0/1)           every searchable gear stat
  assets/itemdb/search-knowledge.tsv.gz  alias TAB id TAB label TAB weight                           everything players may call a stat

Sources, in order of trust:  hand-picked seed / curated lines (kept from the old file, weight 100)  >  AI aliases that
passed the checks below (weight = number of independent requests that produced the same alias for the same stat)  >
each stat's own official wording stripped of #/%/+ (weight 3, "name").
Checks (nothing the model says is trusted): the id was shown in that request and is in the catalog; the alias is 2–12
characters, no digits; it is not a built-in word of TradeFinder (those always win in the app anyway).
One alias may point to several stats — the app then asks instead of guessing.
  python3 -I export_lexicon.py [--min-votes 1]
"""
import argparse, collections, gzip, json, os, re, sys
HERE = os.path.dirname(os.path.abspath(__file__))
DATA, OUT = os.path.join(HERE, "data"), os.path.join(HERE, "out")
ITEMDB = os.path.join(HERE, "..", "..", "assets", "itemdb")
JAVA = os.path.join(HERE, "..", "..", "src", "tw", "poepocket", "reader", "TradeFinder.java")

def norm(s):
    s = s.lower()
    return re.sub(r"[\s　'’`´,，、。·．\-_/／()（）\[\]「」『』\"“”:：;；!！?？~～%％+＋#]+", "", s)

def builtin_words():
    src = open(JAVA, encoding="utf-8").read()
    i = src.index("static final String[][] STATS")
    block = src[i:src.index("};", i)]
    return {norm(w): m.group(1) for m in re.finditer(r'\{"([^"]+)","([^"]*)","([^"]*)"\}', block) for w in m.group(3).split("|")}

STRIP = re.compile(r"[#%％+＋\s,，、]|^(?:增加|減少|獲得|有|提高|降低)|(?<=[^\d])(?:增加|減少)")
def name_of(zh):
    t = re.sub(r"[#%％+＋\s]", "", zh)
    t = re.sub(r"^(?:增加|減少|獲得|有)", "", t)
    return t

COMMON_BONUS = 4   # a natural affix / pseudo stat is what a buyer most likely means when a word fits several stats

EN_LEAD = {"to", "of", "increased", "reduced", "more", "less", "additional", "you", "your", "have", "has", "gain", "gains", "grants", "a", "the", "an", "when", "while"}
def name_of_en(en):
    words = re.sub(r"[#%+]", " ", en.lower())
    words = re.sub(r"[^a-z' ]+", " ", words).split()
    while words and words[0] in EN_LEAD:
        words.pop(0)
    return " ".join(words)

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--min-votes", type=int, default=1)
    a = ap.parse_args()
    cat = {}
    for l in open(os.path.join(OUT, "catalog.jsonl"), encoding="utf-8"):
        o = json.loads(l); cat[o["id"]] = o
    built = builtin_words()
    dst = os.path.join(ITEMDB, "search-knowledge.tsv.gz")
    old = os.path.join(ITEMDB, "search-knowledge.tsv")
    kept = []   # hand-picked words live in curated-aliases.tsv only (version-controlled); this script never re-reads its own output
    curated = os.path.join(HERE, "curated-aliases.tsv")   # hand-curated common words (version-controlled, weight 100)
    if os.path.exists(curated):
        for l in open(curated, encoding="utf-8"):
            f2 = l.rstrip("\n").split("\t")
            if len(f2) >= 3 and not l.startswith("#") and f2[1] in cat:
                kept.append((norm(f2[0]), f2[1], f2[2], 100))
    votes = collections.defaultdict(lambda: collections.defaultdict(set))   # alias -> id -> request keys
    rejected = collections.Counter()
    for name in ("raw-aliases2.jsonl", "raw-aliases.jsonl"):
        p = os.path.join(DATA, name)
        if not os.path.exists(p): continue
        for l in open(p, encoding="utf-8"):
            if not l.strip(): continue
            rec = json.loads(l)
            shown = set(rec["meta"]["shown"]) if rec.get("meta") else set(rec.get("shown", []))
            try: data = json.loads(rec["reply"])
            except ValueError: rejected["reply not JSON"] += 1; continue
            for st in data.get("stats", []):
                sid = st.get("id")
                if sid not in shown or sid not in cat:
                    rejected["unknown or unshown id"] += 1; continue
                for al in st.get("aliases", []):
                    k = norm(al)
                    if not (2 <= len(k) <= 12) or re.search(r"\d", k):
                        rejected["alias shape"] += 1; continue
                    if k in built:
                        rejected["alias is a built-in word"] += 1; continue
                    votes[k][sid].add(rec["key"])
    rows, seen = [], set()
    for alias, sid, label, w in kept:
        rows.append((alias, sid, label, w)); seen.add((alias, sid))
    n_ai = 0
    for alias, per in votes.items():
        for sid, who in per.items():
            if len(who) >= a.min_votes and (alias, sid) not in seen and sid in cat:
                rows.append((alias, sid, cat[sid]["zh"], len(who) + (COMMON_BONUS if cat[sid]["common"] else 0))); seen.add((alias, sid)); n_ai += 1
    n_name = 0
    for sid, o in cat.items():
        bonus = COMMON_BONUS if o["common"] else 0
        for t in (norm(name_of(o["zh"])), norm(name_of_en(o["en"]))):
            if 3 <= len(t) <= 40 and t not in built and (t, sid) not in seen:
                rows.append((t, sid, o["zh"], 3 + bonus)); seen.add((t, sid)); n_name += 1
    rows.sort(key=lambda r: (r[0], -r[3], r[1]))
    with gzip.open(dst, "wt", encoding="utf-8") as f:
        f.write("# alias\tid\tlabel\tweight   (tools/train/export_lexicon.py; weight: 100 hand-picked, N = independent AI requests, 3 = official wording)\n")
        for r in rows: f.write("\t".join(map(str, r)) + "\n")
    with gzip.open(os.path.join(ITEMDB, "stat-catalog.tsv.gz"), "wt", encoding="utf-8") as f:
        for o in cat.values(): f.write(f"{o['id']}\t{o['kind']}\t{o['zh']}\t{1 if o['common'] else 0}\t{o['en']}\n")
    if os.path.exists(old): os.remove(old)
    multi = sum(1 for per in votes.values() if len(per) > 1)
    print(f"lexicon: {len(rows)} lines (kept {len(kept)}, AI {n_ai}, official names {n_name}) · aliases pointing to several stats {multi} · rejected {dict(rejected)}")

if __name__ == "__main__":
    main()
