#!/usr/bin/env python3
"""Mastery effects for the 機體 tree tab (天賦專精清單).

Usage: python3 -I tools/build_masteries.py <PathOfBuilding checkout> <tree version, e.g. 3_30> > assets/itemdb/mastery-effects.tsv

Reads Path of Building's src/TreeData/<ver>/tree.lua (MIT, Path of Building Community) with luajit and keeps, for every
mastery effect id, the mastery's English name and the effect's English stat lines — exactly what PoB shows for the
masteryEffects="{node,effect},…" attribute of a build's <Spec>. No translation is made here: Chinese comes only from an
imported, traceable language pack (TreeZh), otherwise the app shows the English original marked 未收錄.
Columns: effect id, mastery name, stat lines (one per column).
"""
import os, subprocess, sys, tempfile
from pathlib import Path

pob, ver = Path(sys.argv[1]), sys.argv[2]
lua = r'''
local t = dofile(os.getenv('TREE_LUA'))
local rows = {}
for id, n in pairs(t.nodes) do
  if n.isMastery and n.masteryEffects then
    for _, e in ipairs(n.masteryEffects) do
      local lines = {}
      for _, s in ipairs(e.stats or {}) do lines[#lines+1] = (s:gsub("[\t\r\n]+", " ")) end
      rows[#rows+1] = { e.effect, n.name, table.concat(lines, "\t") }
    end
  end
end
table.sort(rows, function(a, b) return a[1] < b[1] end)
local seen = {}
for _, r in ipairs(rows) do
  if not seen[r[1]] then seen[r[1]] = true; print(string.format("%d\t%s\t%s", r[1], r[2], r[3])) end
end
'''
with tempfile.NamedTemporaryFile('w', suffix='.lua', delete=False) as f:
    f.write(lua)
out = subprocess.run(['luajit', f.name], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=60,
                     env=dict(os.environ, TREE_LUA=str(pob / 'src/TreeData' / ver / 'tree.lua')))
os.unlink(f.name)
if out.returncode:
    sys.exit(out.stderr)
sys.stdout.write('# PoB TreeData %s (MIT, Path of Building Community) pinned 5606cc64; effect\tmastery\tstat lines…\n' % ver)
sys.stdout.write(out.stdout)
