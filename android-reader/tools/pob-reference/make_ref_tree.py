#!/usr/bin/env python3
"""Copies a PoB package (src/ + runtime/lua/) and applies the same LuaJIT-extension rewrite the app applies
at load time (PobLua.rewrite: `x?.y` and `x ..= y` / `+=`…; desktop PoB's patched LuaJIT accepts them, stock
LuaJIT does not). Usage: make_ref_tree.py <package dir> <out dir>; then run ref.lua inside <out>/src."""
import os, re, shutil, sys

def rewrite(code):
    if "?." in code:
        code = code.replace(")?.:", "):").replace("?.", ".")
    return re.sub(r'(?m)^(\s*)([\w.\[\]"\']+)\s*(\.\.|\+|-|\*|/)=\s(.*)$', r'\1\2 = \2 \3 (\4)', code)

src, dst = sys.argv[1], sys.argv[2]
shutil.rmtree(dst, ignore_errors=True)
shutil.copytree(src, dst)
n = 0
for root, _, files in os.walk(dst):
    for f in files:
        if f.endswith(".lua"):
            p = os.path.join(root, f)
            s = open(p, encoding="utf-8", errors="surrogateescape").read()
            r = rewrite(s)
            if r != s:
                open(p, "w", encoding="utf-8", errors="surrogateescape").write(r); n += 1
print(f"rewrote {n} files")
