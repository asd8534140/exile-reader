#!/usr/bin/env python3
"""Field-by-field comparison of two dumps (key TAB value): real LuaJIT (ref.lua) vs the app's LuaJ (PobDump).
Usage: compare.py ref.txt luaj.txt [--tol 1e-6]. Exit 1 when any field differs beyond the relative tolerance."""
import sys

def load(p):
    d = {}
    for line in open(p, encoding="utf-8"):
        if "\t" in line:
            k, v = line.rstrip("\n").split("\t", 1)
            if v in ("true", "false"):
                d[k] = 1.0 if v == "true" else 0.0
            else:
                try: d[k] = float(v)
                except ValueError: pass
    return d

ref, got = load(sys.argv[1]), load(sys.argv[2])
tol = float(sys.argv[sys.argv.index("--tol") + 1]) if "--tol" in sys.argv else 1e-6
bad = []
for k in sorted(set(ref) | set(got)):
    if k not in ref: bad.append((k, "only in LuaJ", got[k], None))
    elif k not in got: bad.append((k, "only in LuaJIT", None, ref[k]))
    else:
        a, b = ref[k], got[k]
        if abs(a - b) > tol * max(1.0, abs(a), abs(b)): bad.append((k, "differs", b, a))
print(f"fields: reference {len(ref)}, LuaJ {len(got)}, common {len(set(ref) & set(got))}, mismatches {len(bad)}")
for k, why, g, r in bad[:60]:
    print(f"  {k:40s} {why:15s} LuaJ={g} LuaJIT={r}")
sys.exit(1 if bad else 0)
