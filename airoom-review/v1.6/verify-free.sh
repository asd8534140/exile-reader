#!/bin/sh
set -eu
cd "$(dirname "$0")"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
export PYTHONDONTWRITEBYTECODE=1
unset AIROOM_R8_FIXTURE
python3 tests/catalog.test.py
python3 build.py "$work/worker"
node --check "$work/worker/worker-v1.5.mjs"
AIROOM_BUILD="$work/worker" node --test --test-isolation=none tests/*.test.mjs
AIROOM_BUILD="$work/worker" node --test --test-isolation=none \
  --test-name-pattern='Auth, origin|Deduplicates concurrent general|Confirms an explicit alias|Equipment ambiguity|Separates Claude failures|Existing and campaign budgets|Cancellation keeps billing|approved seed|User-confirmed Widowhail|Native price|Formal wording|Known true ambiguity|Answers missing clauses|Number-first composite|Short percent replies|Close and cancel' \
  ../v1.5.3/source/tests/worker-v15.test.mjs
