#!/bin/sh
set -eu
cd "$(dirname "$0")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export PYTHONDONTWRITEBYTECODE=1
python3 build.py "$work/worker"
node --check "$work/worker/worker-v1.5.mjs"

# Exercise the real r8 planner and read-only index without opening a socket.
python3 - "$work/r8.json" <<'PY'
import json
from pathlib import Path
import sys
from r8_service import lookup, verify_db
from service import response

verify_db()
query = "explicit.stat_1090017486"
result = lookup({"query": query, "realm": "tw", "kind": "stat"})
assert [row["id"] for row in result["rows"]] == [query]
assert result["rows"][0]["recallOnly"]
alias = lookup({"query": "adorned jewel", "realm": "tw", "kind": "knowledge"})
assert alias["rows"][0]["label"] == "朝氣之靈"
assert alias["rows"][0]["source"] == "verified_brainpack"
try:
    lookup({"query": "最大生命", "realm": "tw", "kind": "stat", "sql": "SELECT 1"})
except ValueError:
    pass
else:
    raise AssertionError("Unexpected lookup fields must be rejected")
requests = ("法杖 物等83 沒瓦", "腰帶、續戰強韌詞綴")
Path(sys.argv[1]).write_text(json.dumps({"lookupQuery": query, "lookup": result,
    "plans": {text: response(text, "tw", []) for text in requests}}, ensure_ascii=False))
print("r8 offline: SHA-256, direct official lookup, verified BrainPack aliases and input shape passed")
PY

AIROOM_BUILD="$work/worker" AIROOM_R8_FIXTURE="$work/r8.json" \
  node --test --test-isolation=none tests/*.test.mjs

# Exercise the prior suite's shared entry points against the v1.6 overlay.
AIROOM_BUILD="$work/worker" node --test --test-isolation=none \
  --test-name-pattern='Auth, origin|Deduplicates concurrent general|Confirms an explicit alias|Equipment ambiguity|Separates Claude failures|Existing and campaign budgets|Cancellation keeps billing|approved seed|User-confirmed Widowhail|Retirement drops|Native price|Formal wording|Known true ambiguity|Answers missing clauses|Number-first composite|Short percent replies|Close and cancel' \
  ../v1.5.3/source/tests/worker-v15.test.mjs

python3 ../v1.5.3/tests/run_regression.py --baseline ../v1.5.3/tests/prior-500 --out "$work/regression"
