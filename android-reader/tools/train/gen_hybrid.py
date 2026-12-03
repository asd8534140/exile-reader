#!/usr/bin/env python3
"""Hybrid second opinion, measured the way the app uses it (paid, Haiku, capped by the shared fail-closed budget).

Input: data/hybrid-input-<split>.jsonl written by tests/CandidateDump (per case: text, the app's own AI prompt with the
local candidate stats, local_confident). Only sentences the local parser is NOT sure about are sent — exactly the ones the
app offers "問 AI 解析" for. The reply is plain text like in the app (no structured-output help).
Output: data/raw-hybrid-<split>.jsonl  →  export_hybrid.py (free) writes data/hybrid-replies-<split>.jsonl for SearchEval --ai.
  python3 gen_hybrid.py --split dev                 # dry run
  python3 gen_hybrid.py --split dev --run
"""
import argparse, hashlib, json, os, sys
import common

def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--split", default="dev")
    ap.add_argument("--model", default="claude-haiku-5-5", choices=list(common.PRICES))
    ap.add_argument("--cap", type=float, default=common.DEFAULT_CAP)
    ap.add_argument("--limit", type=int, default=0)
    ap.add_argument("--run", action="store_true")
    a = ap.parse_args()
    path = os.path.join(common.DATA, f"hybrid-input-{a.split}.jsonl")
    jobs, seen = [], set()
    for l in open(path, encoding="utf-8"):
        if not l.strip(): continue
        r = json.loads(l)
        if r.get("local_confident"): continue
        key = "hy-" + hashlib.sha256(r["text"].encode()).hexdigest()[:16]
        if key in seen: continue
        seen.add(key)
        jobs.append({"key": key, "prompt": r["prompt"], "meta": {"text": r["text"]}, "est_out": 260})
    tin = sum(int(len(j["prompt"]) / 1.2) + 100 for j in jobs)
    tout = sum(j["est_out"] for j in jobs)
    print(f"{a.split}: {len(jobs)} sentences need the second opinion · est ${common.cost(a.model, tin, tout):.2f} (×1.6 ${common.cost(a.model, tin, int(tout * 1.6)):.2f}) · spent {common.spent_total():.4f}/{a.cap:.2f}")
    if not a.run:
        print("dry run"); return
    common.run_jobs(f"hybrid-{a.split}", jobs, os.path.join(common.DATA, f"raw-hybrid-{a.split}.jsonl"), common.make_client(), a.model, None, a.cap,
                    workers=8, max_tokens=900, limit=a.limit)

if __name__ == "__main__":
    main()
