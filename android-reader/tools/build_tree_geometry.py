#!/usr/bin/env python3
"""Passive tree geometry for the 機體 simplified tree view.

Usage: python3 -I tools/build_tree_geometry.py <PathOfBuilding checkout> <tree version, e.g. 3_30> > assets/itemdb/tree-geometry.tsv

Reads Path of Building's src/TreeData/<ver>/tree.lua (MIT, Path of Building Community) with luajit and keeps, for every
main-tree node, the position (group centre + orbit radius/angle, with PoB's uneven angles for orbits of 16 and 40 nodes),
a type, its links and its group / orbit (same group and orbit = PoB draws an arc, otherwise a straight line).
Ascendancy, class-start and proxy (cluster jewel) nodes are left out, and so are links to them or to masteries — the same
connectors PoB's PassiveTree.lua builds.
Columns: id, x, y (integers), type (s small, N notable, K keystone, M mastery, J jewel socket), links (comma separated ids),
group, orbit, group centre x, group centre y.
"""
import math, subprocess, sys
from pathlib import Path

pob, ver = Path(sys.argv[1]), sys.argv[2]
lua = r'''
local t = dofile(os.getenv('TREE_LUA'))
local r, per = t.constants.orbitRadii, t.constants.skillsPerOrbit
-- PoB Classes/PassiveTree.lua CalcOrbitAngles: orbits of 16 and 40 nodes are NOT evenly spaced
local function angles(n)
  local a
  if n == 16 then a = {0,30,45,60,90,120,135,150,180,210,225,240,270,300,315,330}
  elseif n == 40 then a = {0,10,20,30,40,45,50,60,70,80,90,100,110,120,130,135,140,150,160,170,180,190,200,210,220,225,230,240,250,260,270,280,290,300,310,315,320,330,340,350}
  else a = {} for i = 0, n do a[i+1] = 360 * i / n end end
  for i, d in ipairs(a) do a[i] = math.rad(d) end
  return a
end
local byOrbit = {}
for o, n in ipairs(per) do byOrbit[o] = angles(n) end
local function kept(n)
  local g = n and n.group and t.groups[n.group]
  return g and not g.isProxy and not n.isProxy and not n.ascendancyName and not n.classStartIndex
end
local ids = {}
for id in pairs(t.nodes) do if tonumber(id) then ids[#ids+1] = id end end
table.sort(ids, function(a,b) return tonumber(a) < tonumber(b) end)
for _, id in ipairs(ids) do
  local n = t.nodes[id]
  if kept(n) then
    local g = t.groups[n.group]
    local orbit = (n.orbit or 0) + 1
    local ang = byOrbit[orbit][(n.orbitIndex or 0) + 1]
    local x = g.x + r[orbit] * math.sin(ang)
    local y = g.y - r[orbit] * math.cos(ang)
    local kind = n.isKeystone and "K" or n.isNotable and "N" or n.isMastery and "M" or n.isJewelSocket and "J" or "s"
    local out = {}
    -- PoB draws a connector only between nodes that are not ClassStart / Mastery / proxy and share the ascendancy
    if not n.isMastery then
      for _, o in ipairs(n.out or {}) do
        local other = t.nodes[o] or t.nodes[tonumber(o)]
        if kept(other) and not other.isMastery then out[#out+1] = o end
      end
    end
    print(string.format("%d\t%d\t%d\t%s\t%s\t%d\t%d\t%d\t%d", id, math.floor(x + 0.5), math.floor(y + 0.5), kind,
      table.concat(out, ","), n.group, n.orbit or 0, math.floor(g.x + 0.5), math.floor(g.y + 0.5)))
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
sys.stdout.write('# PoB TreeData %s (MIT, Path of Building Community); id\tx\ty\ttype\tlinks\tgroup\torbit\tgroupX\tgroupY\n' % ver)
sys.stdout.write(out.stdout)
