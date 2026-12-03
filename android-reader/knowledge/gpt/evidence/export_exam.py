#!/usr/bin/env python3
"""Export the original trade payloads from the byte-identical A/B exam files."""
import argparse
import json
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("evidence", type=Path)
parser.add_argument("output", type=Path)
args = parser.parse_args()
claude = (args.evidence / "claude.jsonl").read_bytes()
if claude != (args.evidence / "gpt.jsonl").read_bytes():
    raise SystemExit("not byte-identical; review the two raw results")
with args.output.open("w", encoding="utf-8") as out:
    for line in claude.splitlines():
        raw = json.loads(line)
        result = {k: raw[k] for k in ("id", "route", "sentence")}
        for k in ("realm", "request_other_realm", "send_allowed"):
            if k in raw:
                result[k] = raw[k]
        if "plan" in raw:
            p = raw["plan"]
            result.update(request=p.get("request"), needs_confirmation=p["needs_confirmation"], send_allowed=p["send_allowed"])
        elif "options" in raw:
            result["options"] = [{"id": x["id"], "realm": x["realm"], "request": x["plan"].get("request"),
                                  "needs_confirmation": x["plan"]["needs_confirmation"]} for x in raw["options"]]
            if "fallback_plan" in raw:
                result["fallback"] = raw["fallback_plan"].get("request")
        print(json.dumps(result, ensure_ascii=False, separators=(",", ":")), file=out)
