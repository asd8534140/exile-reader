#!/usr/bin/env python3
"""Specification-first test/training data (paid for the language part only; the gold is exact by construction).

1. SAMPLE (free, deterministic from --seed): a structured spec — stats with op/value, exclusions, rarity, category, links,
   empty prefix/suffix, corrupted, realm — drawn from the full catalog (out/catalog.jsonl).  The spec IS the gold label.
2. VERBALIZE (paid): the model only writes natural player sentences that express exactly that spec, in the given
   language/style (繁中、簡中、English、俗稱、簡稱、錯字、關鍵字串).
3. VERIFY (paid, --verify): a second request parses each sentence back, blind to the spec, against the spec's stats plus
   look-alike distractors. A sentence is kept only when the blind parse equals the spec — so label noise is removed instead
   of being scored against the app.  (For the test split the verifier is the stronger model.)
Splits keep to disjoint random streams:  train (seed 1…), dev (seed 5000…), test (seed 900000…, other styles, other model).
Output:  data/specs-<split>.jsonl  data/raw-verb-<split>.jsonl  data/raw-verify-<split>.jsonl  → build_cases.py (free) merges.

  python3 -I gen_specs.py --split train --n 2000                  # dry run
  python3 -I gen_specs.py --split train --n 2000 --run            # sample + verbalize
  python3 -I gen_specs.py --split train --verify --run            # verify what was verbalized
"""
import argparse, json, os, random, re, sys
import common

CAT_ZH = {"accessory.ring": ["戒指", "戒子", "ring"], "accessory.amulet": ["項鍊", "護身符", "amulet"], "accessory.belt": ["腰帶", "belt"],
          "armour.chest": ["胸甲", "衣服", "body armour"], "armour.helmet": ["頭盔", "帽子", "helmet"], "armour.gloves": ["手套", "gloves"],
          "armour.boots": ["鞋子", "靴子", "boots"], "armour.shield": ["盾牌", "盾", "shield"], "armour.quiver": ["箭袋", "quiver"],
          "jewel": ["珠寶", "jewel"], "weapon.bow": ["弓", "bow"], "weapon.wand": ["法杖", "wand"], "weapon.staff": ["長杖", "staff"],
          "weapon.dagger": ["匕首", "dagger"], "weapon.claw": ["爪", "claw"], "weapon.sceptre": ["權杖", "sceptre"]}
RARITY_ZH = {"unique": ["傳奇", "暗金", "橘裝"], "rare": ["稀有", "黃裝"], "magic": ["魔法", "藍裝"], "normal": ["普通", "白裝"]}
OPS = ["min", "max", "about", "none"]

STYLES = {
    "train": ["台灣玩家交易頻道的簡短口語（收／求／有嗎）", "簡體中文玩家的說法（用簡體字）", "英文與中文縮寫混用（ES、MS、DoT、ex、div）",
              "新手白話，偶爾打錯字或用同音字", "只丟關鍵字、不成句、不加標點", "完整客氣的詢問句", "老手黑話與極簡縮寫", "全英文（Path of Exile 玩家的英文說法）"],
    "dev": ["台灣玩家交易頻道的簡短口語", "簡體中文玩家", "英文與中文縮寫混用", "新手白話與錯字", "只丟關鍵字", "完整客氣的詢問句", "老手黑話", "全英文"],
    "test": ["語音輸入轉成的文字（口語、停頓詞、沒有標點）", "手機打字、嫌麻煩的極簡寫法與縮寫", "簡體中文，語氣隨意", "繁體中文，條列式：一行一個條件",
             "中英夾雜的資深玩家（ES、ms、dot、res、life）", "完整說明需求、帶一點背景（例如要拿來做什麼 build）", "全英文，口語", "有錯字、同音字或漏字的快速輸入"],
}
VERB_SCHEMA = {"type": "object", "properties": {"sentences": {"type": "array", "items": {"type": "string"}}}, "required": ["sentences"], "additionalProperties": False}
PARSE_SCHEMA = {"type": "object", "properties": {"parses": {"type": "array", "items": {"type": "object", "properties": {
    "conditions": {"type": "array", "items": {"type": "object", "properties": {"id": {"type": "string"}, "op": {"type": "string"}, "value": {"type": ["number", "null"]}},
                                              "required": ["id", "op", "value"], "additionalProperties": False}},
    "exclude": {"type": "array", "items": {"type": "string"}}, "rarity": {"type": "string"}, "category": {"type": "string"},
    "links": {"type": ["integer", "null"]}, "empty_prefix": {"type": ["integer", "null"]}, "empty_suffix": {"type": ["integer", "null"]},
    "corrupted": {"type": ["boolean", "null"]}, "unsure": {"type": "boolean"}},
    "required": ["conditions", "exclude", "rarity", "category", "links", "empty_prefix", "empty_suffix", "corrupted", "unsure"], "additionalProperties": False}}},
    "required": ["parses"], "additionalProperties": False}

def load_catalog():
    return [json.loads(l) for l in open(os.path.join(common.OUT, "catalog.jsonl"), encoding="utf-8")]

def value_for(o, rnd):
    if o["ph"] == 0 or o["ph"] >= 2:
        return None
    if o.get("min") is not None and o.get("max"):
        lo, hi = o["min"], o["max"]
        pts = sorted({lo, hi, (lo + hi) // 2, max(lo, (lo + hi) // 3), max(lo, (hi * 2) // 3)})
        v = rnd.choice(pts)
        return v
    en = o["en"]
    if "Level" in en or "level" in en:
        return rnd.choice([1, 1, 2, 3])
    if "%" in en:
        return rnd.choice([3, 5, 8, 10, 12, 15, 20, 25, 30, 40, 50])
    return rnd.choice([5, 10, 15, 20, 30, 40, 50, 80, 100, 150, 200])

def sample_spec(cat, common_pool, qualified, mid, rnd, n):
    nc = rnd.choices([1, 2, 3, 4], [30, 35, 25, 10])[0]
    chosen, used_zh = [], set()
    while len(chosen) < nc:
        r = rnd.random()
        pool = common_pool if r < 0.40 else (qualified if r < 0.48 else (mid if r < 0.75 else cat))
        o = rnd.choice(pool)
        if o["zh"] in used_zh or any(o["id"] == c["id"] for c in chosen):
            continue
        used_zh.add(o["zh"]); chosen.append(o)
    conds = []
    for o in chosen:
        v = value_for(o, rnd)
        op = "none" if v is None else rnd.choices(["min", "max", "about"], [75, 12, 13])[0]
        if o["id"].startswith("pseudo.pseudo_number_of_empty"):
            continue
        conds.append({"id": o["id"], "op": op, "value": v})
    if not conds:
        return None
    excl = []
    if rnd.random() < 0.28:
        for _ in range(1 if rnd.random() < 0.85 else 2):
            o = rnd.choice(common_pool if rnd.random() < 0.7 else cat)
            if o["id"] not in {c["id"] for c in conds} and o["id"] not in excl and o["zh"] not in used_zh and not o["id"].startswith("pseudo.pseudo_number"):
                excl.append(o["id"]); used_zh.add(o["zh"])
    spec = {"n": n, "conditions": conds, "exclude": excl, "rarity": "", "category": "", "links": None, "empty_prefix": None, "empty_suffix": None,
            "corrupted": None, "realm": None}
    if rnd.random() < 0.35:
        spec["rarity"] = rnd.choices(["unique", "rare", "magic", "normal"], [35, 45, 15, 5])[0]
    if rnd.random() < 0.6:
        spec["category"] = rnd.choice(list(CAT_ZH))
    if spec["category"] in ("armour.chest", "weapon.bow", "weapon.staff") and rnd.random() < 0.25:
        spec["links"] = rnd.choice([4, 5, 6, 6])
    if rnd.random() < 0.15:
        k = rnd.choice(["p", "s", "b"])
        if k in ("p", "b"): spec["empty_prefix"] = rnd.choice([1, 1, 2, 3])
        if k in ("s", "b"): spec["empty_suffix"] = rnd.choice([1, 1, 2, 3])
    if rnd.random() < 0.05:
        spec["corrupted"] = rnd.random() < 0.7
    if rnd.random() < 0.08:
        spec["realm"] = rnd.choice(["tw", "intl"])
    return spec

def describe(spec, byid):
    lines = []
    for c in spec["conditions"]:
        o = byid[c["id"]]
        if c["op"] == "none":
            w = "不指定數值（只要有這個詞綴）"
        else:
            w = {"min": f"{c['value']} 以上", "max": f"{c['value']} 以下", "about": f"約 {c['value']}（左右）"}[c["op"]]
        lines.append(f"- 要有：「{o['zh']}」（{o['en']}）；數值：{w}")
    for e in spec["exclude"]:
        o = byid[e]
        lines.append(f"- 不要有（排除）：「{o['zh']}」（{o['en']}）")
    if spec["rarity"]: lines.append(f"- 稀有度：{spec['rarity']}（可說 {'／'.join(RARITY_ZH[spec['rarity']])}）")
    if spec["category"]: lines.append(f"- 裝備種類：{spec['category']}（可說 {'／'.join(CAT_ZH[spec['category']])}）")
    if spec["links"]: lines.append(f"- {spec['links']} 連")
    if spec["empty_prefix"]: lines.append(f"- 要留 {spec['empty_prefix']} 個空前綴")
    if spec["empty_suffix"]: lines.append(f"- 要留 {spec['empty_suffix']} 個空後綴")
    if spec["corrupted"] is not None: lines.append("- " + ("已腐化" if spec["corrupted"] else "未腐化"))
    if spec["realm"]: lines.append("- 伺服器：" + ("台服" if spec["realm"] == "tw" else "國際服") + "（句子裡要提到）")
    return "\n".join(lines)

def verb_prompt(spec, byid, styles):
    return ("你是 Path of Exile 1（流亡黯道）的玩家，要在交易頻道或搜尋框打字找裝備。下面是你想找的東西（結構化條件）。\n"
            f"{describe(spec, byid)}\n\n"
            f"請寫 {len(styles)} 句不同的說法，每句用指定的風格，各自表達「全部」這些條件，不多也不少：\n"
            + "\n".join(f"{i + 1}. {s}" for i, s in enumerate(styles)) + "\n"
            "規則：\n- 詞綴要用玩家真的會講的說法（可以是縮寫、俗稱、描述，不必照抄上面的原文，但意思必須完全一樣，不能換成另一個詞綴）。\n"
            "- 條件裡的每個數字都要用阿拉伯數字寫進句子，且數字和「以上／以下／左右」的關係要正確；沒有數值的條件不要編數字。\n"
            "- 排除條件要明確說不要／不含／沒有；不要把排除的詞綴寫成想要。\n"
            "- 不要加上面沒有的條件（不要編造稀有度、種類、連線、價格）。不要提到 id，不要解釋，只輸出句子。")

def parse_prompt(sentences, spec, byid, cat, rnd):
    shown = [c["id"] for c in spec["conditions"]] + spec["exclude"]
    pool = {i: byid[i] for i in shown}
    # look-alikes: catalog neighbours (same wording family) + a few popular stats
    for i in list(shown):
        g = byid[i]["group"]
        for d in (-3, -2, -1, 1, 2, 3):
            if 0 <= g + d < len(cat):
                pool[cat[g + d]["id"]] = cat[g + d]
    extra = [o for o in cat if o["common"]]
    for o in rnd.sample(extra, min(8, len(extra))):
        pool[o["id"]] = o
    items = list(pool.values())
    rnd.shuffle(items)
    lst = "\n".join(f"{o['id']} | {o['zh']} | {o['en']}" for o in items)
    sent = "\n".join(f"{i + 1}. {s}" for i, s in enumerate(sentences))
    return ("你是 Path of Exile 1 的搜尋解析器。下面每一句是玩家要找的裝備。請把每句解析成結構化條件。\n"
            "詞綴只能用清單裡的 id；清單裡找不到對應詞綴就不要放進去，並把 unsure 設 true。op：min（以上）、max（以下）、about（左右）、none（沒講數值）。\n"
            "exclude＝玩家說不要／不含／沒有的詞綴。rarity：unique／rare／magic／normal／空字串；category 只能是 "
            + " ".join(CAT_ZH) + " 或空字串；links、empty_prefix（空前綴個數）、empty_suffix、corrupted（腐化 true／未腐化 false／沒講 null）沒講填 null。\n"
            "句子有歧義、有條件看不懂或你不確定時，unsure 設 true。\n"
            f"詞綴清單（id | 繁中 | English）：\n{lst}\n\n句子：\n{sent}")

def norm_cond(c):
    v = c["value"]
    return (c["id"], c["op"], None if v is None else float(v))

def same(spec, p):
    a = sorted(norm_cond(c) for c in spec["conditions"])
    b = sorted(norm_cond(c) for c in p["conditions"] if c["id"])
    if a != b: return False
    if sorted(spec["exclude"]) != sorted(p["exclude"]): return False
    for k in ("rarity", "category"):
        if (spec[k] or "") != (p.get(k) or ""): return False
    for k in ("links", "empty_prefix", "empty_suffix", "corrupted"):
        if spec[k] != p.get(k): return False
    return not p.get("unsure")

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", choices=["train", "dev", "test"], default="train")
    ap.add_argument("--n", type=int, default=2000, help="number of specs")
    ap.add_argument("--per", type=int, default=3, help="sentences per spec")
    ap.add_argument("--model", default=None)
    ap.add_argument("--verify-model", default=None)
    ap.add_argument("--seed", type=int, default=None)
    ap.add_argument("--verify", action="store_true")
    ap.add_argument("--cap", type=float, default=common.DEFAULT_CAP)
    ap.add_argument("--limit", type=int, default=0, help="stop after N new requests (acceptance tests)")
    ap.add_argument("--run", action="store_true")
    a = ap.parse_args()
    seed = a.seed if a.seed is not None else {"train": 1, "dev": 5000, "test": 900000}[a.split]
    model = a.model or ("claude-sonnet-5-5" if a.split == "test" else "claude-haiku-5-5")
    vmodel = a.verify_model or ("claude-sonnet-5-5" if a.split == "test" else "claude-haiku-5-5")
    cat = load_catalog()
    byid = {o["id"]: o for o in cat}
    common_pool = [o for o in cat if o["common"] and not o["id"].startswith("pseudo.pseudo_number")]
    qualified = [o for o in cat if o["q"]]
    mid = [o for o in cat if o["ph"] == 1 and o["kind"] == "explicit"]
    rnd = random.Random(seed)
    specs = []
    n = 0
    while len(specs) < a.n:
        s = sample_spec(cat, common_pool, qualified, mid, rnd, n)
        n += 1
        if s: specs.append(s)
    for i, s in enumerate(specs): s["id"] = f"{a.split}-{seed}-{i}"
    spath = os.path.join(common.DATA, f"specs-{a.split}.jsonl")
    vpath = os.path.join(common.DATA, f"raw-verb-{a.split}.jsonl")
    ppath = os.path.join(common.DATA, f"raw-verify-{a.split}.jsonl")
    styles_all = STYLES[a.split]
    if not a.verify:
        jobs = []
        for s in specs:
            srnd = random.Random(f"{seed}-{s['id']}")
            st = srnd.sample(styles_all, a.per)
            jobs.append({"key": s["id"], "prompt": verb_prompt(s, byid, st), "meta": {"spec": s, "styles": st}, "est_out": 60 * a.per + 60})
        label, model_used, out, schema, per_tok = "verbalize", model, vpath, VERB_SCHEMA, 120
    else:
        verb = common.load_saved(vpath)
        jobs = []
        for s in specs:
            r = verb.get(s["id"])
            if not r: continue
            try: sents = json.loads(r["reply"])["sentences"]
            except Exception: continue
            sents = [x for x in sents if isinstance(x, str) and x.strip()]
            if not sents: continue
            prnd = random.Random(f"verify-{seed}-{s['id']}")
            jobs.append({"key": s["id"], "prompt": parse_prompt(sents, s, byid, cat, prnd), "meta": {"spec": s, "sentences": sents}, "est_out": 120 * len(sents) + 40})
        label, model_used, out, schema, per_tok = "verify", vmodel, ppath, PARSE_SCHEMA, 0
    tin = sum(int(len(j["prompt"]) / 1.2) + 100 for j in jobs)
    tout = sum(j["est_out"] for j in jobs)
    print(f"{a.split}/{label}: {len(jobs)} requests · model {model_used} · est ${common.cost(model_used, tin, tout):.2f} "
          f"(×1.6 worst ${common.cost(model_used, tin, int(tout * 1.6)):.2f}) · spent {common.spent_total():.4f}/{a.cap:.2f}")
    if not a.run:
        print("dry run"); return
    os.makedirs(common.DATA, exist_ok=True)
    with open(spath, "w", encoding="utf-8") as f:
        for s in specs: f.write(json.dumps(s, ensure_ascii=False) + "\n")
    common.run_jobs(f"specs-{a.split}-{label}", jobs, out, common.make_client(), model_used, schema, a.cap, workers=8, max_tokens=4000, limit=a.limit)

if __name__ == "__main__":
    main()
