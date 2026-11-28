#!/usr/bin/env python3
"""Gem facts for the 機體 skill cards: colour, tags, max level, support flag.

Usage: python3 -I tools/build_gem_info.py <PathOfBuilding checkout> > assets/itemdb/gem-info.tsv
Reads PoB src/Data/Gems.lua (MIT, Path of Building Community) with luajit. Columns: English name, colour (R/G/B/W),
kind (A active / S support), tags (English, comma separated), natural max level.
"""
import os, subprocess, sys, tempfile
from pathlib import Path
pob = Path(sys.argv[1])
lua = r'''
local t = dofile(os.getenv('GEMS_LUA'))
local names = {}
for id, g in pairs(t) do names[#names+1] = id end
table.sort(names)
for _, id in ipairs(names) do
  local g = t[id]
  if g.name and g.tagString ~= nil then
    local r, d, i = g.reqStr or 0, g.reqDex or 0, g.reqInt or 0
    local c = "W"
    if r > d and r > i then c = "R" elseif d > r and d > i then c = "G" elseif i > r and i > d then c = "B" end
    local kind = (g.tags and g.tags.support) and "S" or "A"
    print(string.format("%s\t%s\t%s\t%s\t%d", g.name, c, kind, (g.tagString or ""):gsub(", ", ","), g.naturalMaxLevel or 20))
  end
end
'''
with tempfile.NamedTemporaryFile('w', suffix='.lua', delete=False) as f:
    f.write(lua)
out = subprocess.run(['luajit', f.name], capture_output=True, text=True, stdin=subprocess.DEVNULL, timeout=60,
                     env=dict(os.environ, GEMS_LUA=str(pob / 'src/Data/Gems.lua')))
os.unlink(f.name)
if out.returncode:
    sys.exit(out.stderr)
seen = set()
sys.stdout.write('# PoB Data/Gems.lua (MIT, Path of Building Community); name\tcolour\tkind\ttags\tmaxLevel\n')
for line in out.stdout.splitlines():
    name = line.split('\t')[0]
    if name in seen:
        continue
    seen.add(name)
    sys.stdout.write(line + '\n')
