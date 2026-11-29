#!/bin/sh
set -eu
cd "$(dirname "$0")"
work="$(mktemp -d)"
r8_pid=
cleanup() {
  if [ -n "$r8_pid" ]; then kill "$r8_pid" 2>/dev/null || true; fi
  rm -rf "$work"
}
trap cleanup EXIT
port="${AIROOM_TEST_PORT:-8766}"
PYTHONDONTWRITEBYTECODE=1 PORT="$port" python3 r8/service.py > "$work/r8.log" 2>&1 &
r8_pid=$!
python3 - "$port" <<'PY'
import socket, sys, time
for _ in range(60):
    try:
        with socket.create_connection(("127.0.0.1",int(sys.argv[1])),.2): break
    except OSError: time.sleep(.1)
else: raise SystemExit("r8 service did not start")
PY
AIROOM_BUILD="$PWD/candidate" AIROOM_R8_TEST="http://127.0.0.1:$port/plan" AIROOM_AUDIT_DIR="$work" \
AIROOM_V152_BUILD="$PWD/fixtures/v1.5.2" AIROOM_PREVIOUS_BUILD="$PWD/fixtures/archived-v1.5" \
node --test source/tests/*.test.*
PYTHONDONTWRITEBYTECODE=1 python3 tests/run_regression.py --baseline tests/prior-500 --out "$work/500"
