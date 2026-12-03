#!/usr/bin/env python3
"""Checks AI-generated training data against the real stat index (free, offline). Nothing the model says is
trusted until it passes here:
  * every stat id was shown in that request AND exists in out/stat-index.jsonl (no invented ids);
  * numbers the sentence states lie in the stat's legal range (natural affixes) or 1..1000, and really appear
    in the sentence text (no invented hard numbers);
  * aliases are 2–8 chars, no digits, not already a built-in word for ANOTHER stat (TradeFinder.STATS),
    and an alias claimed for two different stats is dropped as ambiguous;
  * compound cases: op in min/max/none, exclude never overlaps conditions, category/rarity from the allowed lists.
Alias consensus: an alias is accepted only when >= --min-votes independent requests produced it for the same stat.
Reads data/raw-*.jsonl, writes data/accepted-aliases.tsv, data/accepted-cases.jsonl, data/report.txt.   python3 -I validate_cases.py
"""
import argparse, collections, json, os, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out")
DATA = os.path.join(HERE, "data")
JAVA = os.path.join(HERE, "..", "..", "src", "tw", "poepocket", "reader", "TradeFinder.java")
CATS = set("accessory.ring accessory.amulet accessory.belt armour.chest armour.helmet armour.gloves armour.boots armour.shield armour.quiver jewel weapon.bow weapon.wand weapon.staff weapon.dagger weapon.claw weapon.sceptre".split()) | {""}
RARITIES = {"", "unique", "rare", "magic", "normal"}

def norm(s):
    return re.sub(r"[\s'’,，、。·．\-]+", "", s.lower())

def builtin_words():
    """{normalised word: stat id} from TradeFinder.STATS."""
    words = {}
    src = open(JAVA, encoding="utf-8").read()
    block = src[src.index("static final String[][] STATS"):src.index("};", src.index("static final String[][] STATS"))]
    for m in re.finditer(r'\{"([^"]+)","([^"]*)","([^"]*)"\}', block):
        for w in m.group(3).split("|"):
            words[norm(w)] = m.group(1)
    return words

def numbers_in(text):
    return {float(x) for x in re.findall(r"\d+(?:\.\d+)?", text)}

def in_range(o, v):
    if o.get("min") is not None:
        return 0 < v <= o["max"] * 1.25 + 1
    return 0 < v <= 1000

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--min-votes", type=int, default=2)
    a = ap.parse_args()
    idx = {o["id"]: o for o in (json.loads(l) for l in open(os.path.join(OUT, "stat-index.jsonl"), encoding="utf-8"))}
    built = builtin_words()
    votes = collections.defaultdict(lambda: collections.defaultdict(set))   # alias -> stat -> {request keys}
    rejected = collections.Counter()
    cases, sentences = [], 0
    for name in ("raw-aliases.jsonl", "raw-compound.jsonl"):
        path = os.path.join(DATA, name)
        if not os.path.exists(path):
            continue
        for rec in (json.loads(l) for l in open(path, encoding="utf-8")):
            shown = set(rec["shown"])
            try:
                data = json.loads(rec["reply"])
            except ValueError:
                rejected["reply not JSON"] += 1
                continue
            for st in data.get("stats", []):
                sid = st.get("id")
                if sid not in shown or sid not in idx:
                    rejected["unknown or unshown id (alias)"] += 1
                    continue
                for al in st.get("aliases", []):
                    k = norm(al)
                    if not (2 <= len(k) <= 8) or re.search(r"\d", k):
                        rejected["alias shape"] += 1; continue
                    if k in built and built[k] != sid:
                        rejected["alias collides with a built-in word of another stat"] += 1; continue
                    if k in built:
                        rejected["alias already built-in"] += 1; continue
                    votes[k][sid].add(rec["key"])
                for s in st.get("sentences", []):
                    sentences += 1
                    text, o = s.get("text", ""), idx[sid]
                    ok = bool(text.strip())
                    for v in (s.get("min"), s.get("max")):
                        if v is not None and (v not in numbers_in(text) or not in_range(o, v)):
                            ok = False
                    if ok:
                        cases.append({"text": text, "source": rec["key"], "kind": "single",
                                      "conditions": [{"id": sid, "op": "max" if s.get("max") is not None and s.get("min") is None else "min",
                                                      "value": s.get("min") if s.get("min") is not None else s.get("max")}] if (s.get("min") is not None or s.get("max") is not None) else [{"id": sid, "op": "none", "value": None}]})
                    else:
                        rejected["sentence number not in text / out of range"] += 1
            for c in data.get("cases", []):
                text, bad = c.get("text", ""), False
                conds, excl = c.get("conditions", []), set(c.get("exclude", []))
                if c.get("category") not in CATS or c.get("rarity") not in RARITIES:
                    rejected["compound: category/rarity not allowed"] += 1; continue
                ids = [x.get("id") for x in conds] + list(excl)
                if any(i not in shown or i not in idx for i in ids):
                    rejected["compound: unknown or unshown id"] += 1; continue
                if excl & {x.get("id") for x in conds}:
                    rejected["compound: id both wanted and excluded"] += 1; continue
                nums = numbers_in(text)
                for x in conds:
                    if x.get("op") not in ("min", "max", "none"):
                        bad = True
                    elif x.get("op") != "none" and (x.get("value") is None or x["value"] not in nums or not in_range(idx[x["id"]], x["value"])):
                        bad = True
                if bad or not text.strip():
                    rejected["compound: condition number/op"] += 1; continue
                cases.append(dict(c, source=rec["key"], kind="compound"))
    os.makedirs(DATA, exist_ok=True)
    acc, ambiguous = [], 0
    for k, per in votes.items():
        if len(per) > 1:
            ambiguous += 1
            continue
        sid, who = next(iter(per.items()))
        if len(who) >= a.min_votes:
            acc.append((k, sid, idx[sid]["zh"], len(who)))
    acc.sort(key=lambda r: (r[1], r[0]))
    with open(os.path.join(DATA, "accepted-aliases.tsv"), "w", encoding="utf-8") as f:
        for r in acc:
            f.write("\t".join(map(str, r)) + "\n")
    with open(os.path.join(DATA, "accepted-cases.jsonl"), "w", encoding="utf-8") as f:
        for c in cases:
            f.write(json.dumps(c, ensure_ascii=False) + "\n")
    lines = [f"aliases proposed {len(votes)}  accepted (>= {a.min_votes} votes) {len(acc)}  dropped as ambiguous {ambiguous}",
             f"sentences checked {sentences}  accepted cases {len(cases)}"] + [f"rejected: {k} × {v}" for k, v in rejected.most_common()]
    open(os.path.join(DATA, "report.txt"), "w", encoding="utf-8").write("\n".join(lines) + "\n")
    print("\n".join(lines))

if __name__ == "__main__":
    main()
