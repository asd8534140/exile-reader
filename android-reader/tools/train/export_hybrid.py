#!/usr/bin/env python3
"""Free: data/raw-hybrid-<split>.jsonl → data/hybrid-replies-<split>.jsonl ({text, reply}) for  SearchEval --ai ."""
import json, os, sys
import common
split = sys.argv[1] if len(sys.argv) > 1 else "dev"
src = os.path.join(common.DATA, f"raw-hybrid-{split}.jsonl")
out = open(os.path.join(common.DATA, f"hybrid-replies-{split}.jsonl"), "w", encoding="utf-8")
n = 0
if os.path.exists(src):
    for l in open(src, encoding="utf-8"):
        if l.strip():
            r = json.loads(l); out.write(json.dumps({"text": r["meta"]["text"], "reply": r["reply"]}, ensure_ascii=False) + "\n"); n += 1
print(f"{split}: {n} replies exported")
