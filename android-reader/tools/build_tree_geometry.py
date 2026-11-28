#!/usr/bin/env python3
"""Passive tree geometry for the 機體 simplified tree view.

Usage: python3 -I tools/build_tree_geometry.py <PathOfBuilding checkout> <tree version, e.g. 3_30> > assets/itemdb/tree-geometry.tsv

Reads Path of Building's src/TreeData/<ver>/tree.lua (MIT, Path of Building Community) with luajit and keeps, for every
main-tree node, the position (group centre + orbit radius/angle), a type and its links. Ascendancy-tree nodes are left out.
Columns: id, x, y (integers), type (s small, N notable, K keystone, M mastery, J jewel socket), links (comma separated ids).
"""
import math, subprocess, sys
from pathlib import Path

pob, ver = Path(sys.argv[1]), sys.argv[2]
lua = r'''
local t = dofile(os.getenv('TREE_LUA'))
local r, per = t.constants.orbitRadii, t.constants.skillsPerOrbit
local ids = {}
for id in pairs(t.nodes) do if tonumber(id) then ids[#ids+1] = id end end
table.sort(ids, function(a,b) return tonumber(a) < tonumber(b) end)
for _, id in ipairs(ids) do
  local n = t.nodes[id]
  local g = n.group and t.groups[n.group]
  if g and not n.ascendancyName and not n.classStartIndex then
    local orbit = (n.orbit or 0) + 1
    local ang = 2 * math.pi * (n.orbitIndex or 0) / per[orbit]
    local x = g.x + r[orbit] * math.sin(ang)
    local y = g.y - r[orbit] * math.cos(ang)
    local kind = n.isKeystone and "K" or n.isNotable and "N" or n.isMastery and "M" or n.isJewelSocket and "J" or "s"
    local out = {}
    for _, o in ipairs(n.out or {}) do out[#out+1] = o end
    print(string.format("%d\t%d\t%d\t%s\t%s", id, math.floor(x + 0.5), math.floor(y + 0.5), kind, table.concat(out, ",")))
  end
end
'''
import os, tempfile
with tempfile.NamedTemporaryFile('w', suffix='.lua', delete=False) as f:
    f.write(lua)
out = subprocess.run(['luajit', f.name], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=60,
                     env=dict(os.environ, TREE_LUA=str(pob / 'src/TreeData' / ver / 'tree.lua')))
os.unlink(f.name)
if out.returncode:
    sys.exit(out.stderr)
sys.stdout.write('# PoB TreeData %s (MIT, Path of Building Community); id\tx\ty\ttype\tlinks\n' % ver)
sys.stdout.write(out.stdout)
