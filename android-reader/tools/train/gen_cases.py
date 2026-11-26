#!/usr/bin/env python3
"""Batch AI generator for smart-search training data (paid: the user's own Anthropic key, api.anthropic.com only).

Default is a DRY RUN: builds the real prompts, prints the plan and a cost estimate, calls nothing.
A paid run needs --run, ANTHROPIC_API_KEY in the environment, and stops by itself before --budget-usd
would be exceeded (cost is counted from each response's usage, not estimated).

  python3 -I gen_cases.py --phase aliases            # dry run
  python3 -I gen_cases.py --phase aliases --run --budget-usd 0.30

Phases
  aliases   per stat: player slang / short names / simplified / English abbreviations, plus buyer sentences
  compound  2–4 stats at once: negation, empty prefix/suffix, each-vs-total, comparisons, rarity/category/links
The model only ever sees (and may only answer with) stat ids from the shown list; validate_cases.py drops
anything else. Output: data/raw-<phase>.jsonl (resumable: finished groups are skipped).
"""
import argparse, json, os, random, re, sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "out")          # generated (stat index), not committed
DATA = os.path.join(HERE, "data")        # raw model replies + accepted results: committed, so the budget total survives across runs
INDEX = os.path.join(OUT, "stat-index.jsonl")
PRICES = {"claude-haiku-5-5": (0.10, 0.50), "claude-sonnet-5-5": (2.00, 10.00)}   # USD per million tokens (<=100K prompt)
GROUP = {"aliases": 16, "compound": 8}
# extra explicit stats the tier ladders do not cover but players buy for (matched by English text)
EXTRA_EN = [r"^#% increased Attack Speed$", r"^#% increased Physical Damage$", r"^Adds # to # Physical Damage$",
            r"^\+#% to Critical Strike Multiplier$", r"^#% increased Critical Strike Chance$",
            r"^#% increased Spell Damage$", r"^#% increased Damage$", r"^#% increased maximum Life$",
            r"^#% increased Armour$", r"^#% increased Evasion Rating$", r"^\+# to Armour$", r"^\+# to Evasion Rating$",
            r"^\+# to maximum Energy Shield$", r"^\+# to Accuracy Rating$", r"^#% increased Rarity of Items found$",
            r"^\+# to Level of all Minion Skill Gems$", r"^#% chance to Suppress Spell Damage$"]
CATEGORIES = "accessory.ring accessory.amulet accessory.belt armour.chest armour.helmet armour.gloves armour.boots armour.shield armour.quiver jewel weapon.bow weapon.wand weapon.staff weapon.dagger weapon.claw weapon.sceptre"

def load_index():
    return [json.loads(l) for l in open(INDEX, encoding="utf-8")]

def candidates(idx):
    out, seen = [], set()
    for o in idx:
        if o["slot"] in ("prefix", "suffix", "prefix/suffix") and o["zh"] and o["en"] and o["id"] not in seen:
            out.append(o); seen.add(o["id"])
    for pat in EXTRA_EN:
        for o in idx:
            if o["kind"] == "explicit" and o["id"] not in seen and re.search(pat, o["en"]) and o["zh"]:
                out.append(o); seen.add(o["id"]); break
    for o in idx:   # the trade pseudo stats the app already searches with
        if o["id"].startswith("pseudo.pseudo_total_") or o["id"] in ("pseudo.pseudo_increased_movement_speed",) \
                or o["id"].startswith("pseudo.pseudo_number_of_empty"):
            if o["id"] not in seen and o["zh"]:
                out.append(o); seen.add(o["id"])
    return out

def line(o):
    rng = f" 合法範圍 {o['min']}–{o['max']}" if o.get("min") is not None else ""
    return f"{o['id']} | {o['zh']} | {o['en']} | {o['slot'] or o['kind']}{rng}"

RULES = ("規則：只能使用下面清單裡出現的 id；不得編造 id、詞綴或數值；句子裡的數字必須落在該詞綴的合法範圍內"
         "（沒有範圍的自行合理取值）；用台灣玩家的口吻，可混用繁體、簡體與英文縮寫；不要重複。")

def prompt_aliases(group, style):
    stats = "\n".join(line(o) for o in group)
    return (f"你是 Path of Exile 1（流亡黯道）的資深台服交易玩家。{RULES}\n"
            f"風格重點：{style}\n"
            "對下面每個詞綴：\n"
            "1. aliases：玩家實際會用來指這個詞綴的簡稱／俗稱／簡體／英文縮寫／常見錯字（2–8 個，每個 2–8 字，不含數字，"
            "不要用整句，不要和別的詞綴的通用叫法混淆）。\n"
            "2. sentences：3 句玩家買裝備時的自然說法（含這個詞綴；可帶「以上／以下／左右」；text 是整句，"
            "min/max 是句子裡明講的數值，沒講就填 null）。\n"
            f"詞綴清單（id | 繁中 | English | 前綴後綴 合法範圍）：\n{stats}")

def prompt_compound(group, style):
    stats = "\n".join(line(o) for o in group)
    return (f"你是 Path of Exile 1 的資深台服交易玩家，現在要寫「買裝備」的搜尋句子並附上標準答案。{RULES}\n"
            f"風格重點：{style}\n"
            "從清單挑 2–4 個詞綴組合成一句，寫 8 句，涵蓋：否定／排除（不要某詞綴、沒有生命）、留空前綴或後綴"
            "（empty_prefix／empty_suffix 個數）、三抗各 N 與三抗合計 N 的差別（用 pseudo 抗性 id）、以上／以下／左右、"
            "稀有度（傳奇 unique／稀有 rare／魔法 magic，沒講填空字串）、種類（只能是："
            f"{CATEGORIES}，沒講填空字串）、連線數（links，沒講 null）。\n"
            "conditions 每項 {id, op, value}：op 是 min／max／none，value 是句子明講的數字（op=none 時 null）；"
            "要排除的詞綴放 exclude。句子沒講的條件不要加，也不要自己補硬性數值。note 一句話說明這句的重點。\n"
            f"詞綴清單（id | 繁中 | English | 前綴後綴 合法範圍）：\n{stats}")

STYLES = ["簡短口語、像在交易頻道喊話", "簡體字與英文縮寫混用的玩家", "新手的說法，偶爾打錯字", "老手黑話與縮寫（例如百血、跑速、補抗）",
          "完整句子、客氣的詢問語氣", "只丟幾個關鍵字、不成句"]

ALIAS_SCHEMA = {"type": "object", "properties": {"stats": {"type": "array", "items": {"type": "object", "properties": {
    "id": {"type": "string"}, "aliases": {"type": "array", "items": {"type": "string"}},
    "sentences": {"type": "array", "items": {"type": "object", "properties": {
        "text": {"type": "string"}, "min": {"type": ["number", "null"]}, "max": {"type": ["number", "null"]}},
        "required": ["text", "min", "max"], "additionalProperties": False}}},
    "required": ["id", "aliases", "sentences"], "additionalProperties": False}}},
    "required": ["stats"], "additionalProperties": False}

COMPOUND_SCHEMA = {"type": "object", "properties": {"cases": {"type": "array", "items": {"type": "object", "properties": {
    "text": {"type": "string"}, "rarity": {"type": "string"}, "category": {"type": "string"},
    "conditions": {"type": "array", "items": {"type": "object", "properties": {
        "id": {"type": "string"}, "op": {"type": "string"}, "value": {"type": ["number", "null"]}},
        "required": ["id", "op", "value"], "additionalProperties": False}},
    "exclude": {"type": "array", "items": {"type": "string"}},
    "empty_prefix": {"type": ["integer", "null"]}, "empty_suffix": {"type": ["integer", "null"]},
    "links": {"type": ["integer", "null"]}, "note": {"type": "string"}},
    "required": ["text", "rarity", "category", "conditions", "exclude", "empty_prefix", "empty_suffix", "links", "note"],
    "additionalProperties": False}}}, "required": ["cases"], "additionalProperties": False}

def plan(phase, rounds, requests, seed):
    cand = candidates(load_index())
    rnd = random.Random(seed)
    jobs = []
    if phase == "aliases":
        for r in range(rounds):
            order = cand[:]
            rnd.shuffle(order)
            for i in range(0, len(order), GROUP[phase]):
                jobs.append({"key": f"aliases-r{r}-{i}", "group": order[i:i + GROUP[phase]], "style": STYLES[r % len(STYLES)], "round": r})
    else:
        pseudo = [o for o in cand if o["id"].startswith("pseudo.")]
        natural = [o for o in cand if not o["id"].startswith("pseudo.")]
        for n in range(requests):
            group = rnd.sample(natural, GROUP[phase] - 2) + rnd.sample(pseudo, 2)
            jobs.append({"key": f"compound-{seed}-{n}", "group": group, "style": STYLES[n % len(STYLES)], "round": n})
    return jobs

def estimate(job, phase):
    prompt = (prompt_aliases if phase == "aliases" else prompt_compound)(job["group"], job["style"])
    tin = int(len(prompt) / 1.4) + 60                      # CJK + ids: ~1.4 chars per token (conservative)
    tout = len(job["group"]) * 330 if phase == "aliases" else 8 * 400   # measured in round 1: aliases ~330 tok/stat, compound ~3,000 tok/request
    return prompt, tin, tout

def cost(model, tin, tout):
    pi, po = PRICES[model]
    return (tin * pi + tout * po) / 1e6

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--phase", choices=["aliases", "compound"], required=True)
    ap.add_argument("--model", default="claude-haiku-5-5", choices=list(PRICES))
    ap.add_argument("--rounds", type=int, default=3, help="aliases: passes over all stats, each with another style")
    ap.add_argument("--requests", type=int, default=60, help="compound: number of requests")
    ap.add_argument("--budget-usd", type=float, default=1.0, help="TOTAL cap across all runs and phases")
    ap.add_argument("--seed", type=int, default=1)
    ap.add_argument("--run", action="store_true", help="really call the API (paid)")
    a = ap.parse_args()
    jobs = plan(a.phase, a.rounds, a.requests, a.seed)
    est_in = est_out = 0
    for j in jobs:
        _, tin, tout = estimate(j, a.phase)
        est_in += tin; est_out += tout
    base = cost(a.model, est_in, est_out)
    print(f"phase {a.phase} · model {a.model} · {len(jobs)} requests · stats in pool {len(candidates(load_index()))}")
    print(f"estimate: input ~{est_in:,} tok, output ~{est_out:,} tok → ${base:.3f} "
          f"(with reasoning/formatting overhead on output ×2: ${cost(a.model, est_in, est_out * 2):.3f}; Batch API would halve it)")
    if not a.run:
        print("dry run — nothing was sent. Add --run (and ANTHROPIC_API_KEY) to spend, capped by --budget-usd.")
        return
    key = os.environ.get("ANTHROPIC_API_KEY")
    if not key:
        sys.exit("ANTHROPIC_API_KEY is not set")
    import anthropic
    client = anthropic.Anthropic(api_key=key, base_url="https://api.anthropic.com")   # only api.anthropic.com
    os.makedirs(DATA, exist_ok=True)
    path = os.path.join(DATA, f"raw-{a.phase}.jsonl")
    done = set()
    if os.path.exists(path):
        done = {json.loads(l)["key"] for l in open(path, encoding="utf-8")}
    schema = ALIAS_SCHEMA if a.phase == "aliases" else COMPOUND_SCHEMA
    # the budget is a TOTAL across every run and phase: start from what the saved records already cost
    spent = 0.0
    for name in (os.listdir(DATA) if os.path.isdir(DATA) else []):
        if name.startswith("raw-") and name.endswith(".jsonl"):
            for l in open(os.path.join(DATA, name), encoding="utf-8"):
                r = json.loads(l)
                spent += cost(r["model"] if r["model"] in PRICES else a.model, r["usage"][0], r["usage"][1])
    ledger = os.path.join(DATA, "ledger.tsv")      # "lost" lines: spend whose replies were not saved (counted, never forgotten)
    if os.path.exists(ledger):
        for l in open(ledger, encoding="utf-8"):
            f = l.rstrip("\n").split("\t")
            if len(f) >= 3 and f[0] == "lost":
                spent += float(f[2])
    print(f"already spent in earlier runs (saved usage + ledger): ${spent:.4f}")
    import concurrent.futures as cf
    def call(j, prompt):
        resp = client.messages.create(model=a.model, max_tokens=12000,
            output_config={"effort": "low", "format": {"type": "json_schema", "schema": schema}},
            messages=[{"role": "user", "content": prompt}])
        return j, resp
    todo = [j for j in jobs if j["key"] not in done]
    WORKERS = 6
    with open(path, "a", encoding="utf-8") as out:
        for c in range(0, len(todo), WORKERS):
            chunk = []
            worst = 0.0
            for j in todo[c:c + WORKERS]:
                prompt, tin, tout = estimate(j, a.phase)
                worst += cost(a.model, tin, int(tout * 1.5))
                chunk.append((j, prompt))
            if spent + worst > a.budget_usd:
                print(f"budget guard: spent ${spent:.4f}, the next {len(chunk)} requests could exceed ${a.budget_usd:.2f} → stop"); break
            with cf.ThreadPoolExecutor(WORKERS) as pool:
                results = list(pool.map(lambda jp: call(*jp), chunk))
            for j, resp in results:
                spent += cost(a.model, resp.usage.input_tokens, resp.usage.output_tokens)
                if resp.stop_reason != "end_turn":
                    print(f"{j['key']}: stop_reason={resp.stop_reason}, skipped"); continue
                text = "".join(b.text for b in resp.content if b.type == "text")
                out.write(json.dumps({"key": j["key"], "phase": a.phase, "model": a.model, "round": j["round"],
                                      "shown": [o["id"] for o in j["group"]], "usage": [resp.usage.input_tokens, resp.usage.output_tokens],
                                      "reply": text}, ensure_ascii=False) + "\n")
                out.flush()
                print(f"{j['key']}: in {resp.usage.input_tokens} out {resp.usage.output_tokens} · spent ${spent:.4f}")
    print(f"total spent ${spent:.4f} (counted from usage)")

if __name__ == "__main__":
    main()
