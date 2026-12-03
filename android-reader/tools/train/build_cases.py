#!/usr/bin/env python3
"""Merges the saved verbalizations and blind re-parses into scored cases (free).
A sentence is kept only when the blind verifier's parse equals the spec (gen_specs.same) — label noise is removed here,
never by loosening the app's scoring.  Writes data/cases-<split>.jsonl (+ a one-line report).   python3 build_cases.py train|dev|test
"""
import json, os, sys
import common, gen_specs

def main():
    split = sys.argv[1] if len(sys.argv) > 1 else "train"
    verb = common.load_saved(os.path.join(common.DATA, f"raw-verb-{split}.jsonl"))
    ver = common.load_saved(os.path.join(common.DATA, f"raw-verify-{split}.jsonl"))
    out, n_sent, n_ok, n_unsure = [], 0, 0, 0
    for key, v in ver.items():
        try:
            parses = json.loads(v["reply"])["parses"]
        except Exception:
            continue
        spec, sents = v["meta"]["spec"], v["meta"]["sentences"]
        for s, p in zip(sents, parses):
            n_sent += 1
            if p.get("unsure"): n_unsure += 1
            if gen_specs.same(spec, p):
                n_ok += 1
                case = {k: spec[k] for k in ("conditions", "exclude", "rarity", "category", "links", "empty_prefix", "empty_suffix", "corrupted", "realm")}
                case.update({"text": s, "source": spec["id"], "kind": "spec"})
                out.append(case)
    with open(os.path.join(common.DATA, f"cases-{split}.jsonl"), "w", encoding="utf-8") as f:
        for c in out: f.write(json.dumps(c, ensure_ascii=False) + "\n")
    print(f"{split}: verbalized specs {len(verb)} · verified specs {len(ver)} · sentences {n_sent} · kept {n_ok} ({100.0 * n_ok / max(1, n_sent):.1f}%) · verifier unsure {n_unsure}")

if __name__ == "__main__":
    main()
