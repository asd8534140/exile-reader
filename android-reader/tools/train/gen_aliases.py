#!/usr/bin/env python3
"""Aliases for EVERY catalog stat (paid, Haiku by default, capped by the shared budget in common.py).

Related stats are sent together (catalog order = sorted by English text) so the model sees the siblings and must
word each alias so it only fits its own stat. Each round shifts the grouping and changes the style, so the same alias
coming from independent requests becomes a vote.  Output: data/raw-aliases2.jsonl (resumable, saved per reply).

  python3 -I gen_aliases.py --rounds 3                 # dry run: plan + cost estimate
  python3 -I gen_aliases.py --rounds 3 --run --cap 30   # paid
"""
import argparse, json, os, sys
import common

STYLES = ["台灣玩家交易頻道的簡短口語、行話與縮寫", "簡體中文玩家與英文縮寫（例如 ES、MS、DoT、flask）",
          "新手的白話說法，偶爾打錯字或用同音字", "完整的描述（把詞綴的效果用自己的話講一遍，不照抄原文）",
          "老手極簡黑話（2–4 個字）"]
SCHEMA = {"type": "object", "properties": {"stats": {"type": "array", "items": {"type": "object", "properties": {
    "id": {"type": "string"}, "aliases": {"type": "array", "items": {"type": "string"}}},
    "required": ["id", "aliases"], "additionalProperties": False}}}, "required": ["stats"], "additionalProperties": False}

def prompt(group, style):
    lines = "\n".join(f"{o['id']} | {o['zh']} | {o['en']}" for o in group)
    return ("你是 Path of Exile 1（流亡黯道）的資深台服交易玩家。下面是一組相近的裝備詞綴（id | 繁中 | English）。\n"
            "對每一個詞綴，寫 5–9 個「玩家在搜尋或喊單時，會用來指這個詞綴」的詞或短語。\n"
            f"風格重點：{style}。可以混用繁體、簡體、英文縮寫、口語與常見錯字。\n"
            "規則：\n"
            "1. 只能回答清單內的 id；不得編造 id 或詞綴效果。\n"
            "2. 每個說法 2–12 個字，不含數字、不含「以上／以下／左右」，不是整句。\n"
            "3. 這一組裡的詞綴很相近：每個說法必須只符合它自己，不能同時也像另一個詞綴（例如「生命」不能同時給 最大生命 與 生命回復）。\n"
            "   原文有限定詞（召喚物、敵人、圖騰、陷阱、地雷、光環、武器、玩家自己…）時，說法要保留限定詞或明確指出誰受影響。\n"
            "4. 至少一個說法接近原文的關鍵詞（去掉數字和「增加」「減少」之類的詞），至少一個是玩家習慣的簡稱。\n"
            f"清單：\n{lines}")

def plan(rounds, size, start_round):
    cat = [json.loads(l) for l in open(os.path.join(common.OUT, "catalog.jsonl"), encoding="utf-8")]
    jobs = []
    for r in range(start_round, start_round + rounds):
        shift = (r * size // 2 + r * 3) % size if r else 0   # different neighbours every round
        order = cat[shift:] + cat[:shift]
        for i in range(0, len(order), size):
            g = order[i:i + size]
            jobs.append({"key": f"al2-r{r}-{g[0]['id']}", "prompt": prompt(g, STYLES[r % len(STYLES)]),
                         "meta": {"shown": [o["id"] for o in g], "round": r}, "est_out": len(g) * 120})
    return jobs

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--rounds", type=int, default=3)
    ap.add_argument("--start-round", type=int, default=0)
    ap.add_argument("--size", type=int, default=12)
    ap.add_argument("--model", default="claude-haiku-5-5", choices=list(common.PRICES))
    ap.add_argument("--cap", type=float, default=common.DEFAULT_CAP)
    ap.add_argument("--limit", type=int, default=0, help="stop after N new requests (acceptance tests)")
    ap.add_argument("--run", action="store_true")
    a = ap.parse_args()
    jobs = plan(a.rounds, a.size, a.start_round)
    tin = sum(int(len(j["prompt"]) / 1.2) + 100 for j in jobs)
    tout = sum(j["est_out"] for j in jobs)
    print(f"{len(jobs)} requests · model {a.model} · est input {tin:,} tok output {tout:,} tok → ${common.cost(a.model, tin, tout):.2f} "
          f"(output ×1.6 worst case ${common.cost(a.model, tin, int(tout * 1.6)):.2f}) · spent so far ${common.spent_total():.4f} / cap ${a.cap:.2f}")
    if not a.run:
        print("dry run — nothing sent."); return
    client = common.make_client()
    common.run_jobs("aliases2", jobs, os.path.join(common.DATA, "raw-aliases2.jsonl"), client, a.model, SCHEMA, a.cap, workers=8, max_tokens=6000, limit=a.limit)

if __name__ == "__main__":
    main()
