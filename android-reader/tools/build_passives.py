#!/usr/bin/env python3
"""Passive tree nodes for the PoB viewer (練等看別人的 PoB).

Usage: python3 -I tools/build_passives.py <PathOfBuilding checkout> <tree version, e.g. 3_30> <exile-appraiser data/poe1> > assets/itemdb/passives.tsv

Reads Path of Building's src/TreeData/<ver>/tree.lua (MIT) and keeps only the nodes the viewer names:
notables, keystones, ascendancy notables and ascendancy starts. 台服 names come from the price core's
cmn-Hant stats (「Allocates X」 = 「配置 中文」, i.e. anointable notables), keystone aliases, then
tools/passives-zh-poedb.tsv (harvested from poedb.tw/tw ascendancy and notable pages).
Columns: id, type (N notable, K keystone, A ascendancy notable, a small ascendancy node, S ascendancy start,
C class start), English, 台服 (may be empty), ascendancy.
"""
import json, re, sys
from pathlib import Path

pob, ver, data = Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3])
tree = (pob / 'src/TreeData' / ver / 'tree.lua').read_text(encoding='utf-8')
start = tree.index('\t["nodes"] = {')
end = tree.index('\n\t["points"]', start)
zh = {}
for line in (data / 'cmn-Hant/stats.ndjson').read_text(encoding='utf-8').splitlines():
    if '"ref":"Allocates ' not in line:
        continue
    row = json.loads(line)
    for m in row.get('matchers', []):
        s = m.get('string', '')
        if s.startswith('配置 '):
            zh.setdefault(row['ref'][len('Allocates '):], s[3:].strip())
            break
alias = Path(__file__).resolve().parent.parent / 'assets/itemdb/aliases.tsv'
for line in alias.read_text(encoding='utf-8').splitlines():
    cells = line.split('\t')
    if len(cells) >= 3 and cells[2] in ('關鍵天賦',):
        zh.setdefault(cells[0].replace('_', ' '), cells[1])
# fallback: names harvested from PoEDB (tools/passives-zh-poedb.tsv, ascendancy + notable pages)
harvest = Path(__file__).resolve().parent / 'passives-zh-poedb.tsv'
for line in harvest.read_text(encoding='utf-8').splitlines():
    if line.startswith('#') or '\t' not in line:
        continue
    english, chinese = line.split('\t', 1)
    zh.setdefault(english, chinese)
out = []
for m in re.finditer(r'\n\t\t\[(\d+)\] = \{(.*?)\n\t\t\},', tree[start:end], re.S):
    nid, body = m.group(1), m.group(2)
    name = re.search(r'\["name"\] = "((?:[^"\\]|\\.)*)"', body)
    if not name:
        continue
    name = name.group(1).replace('\\"', '"')
    asc = re.search(r'\["ascendancyName"\] = "([^"]*)"', body)
    asc = asc.group(1) if asc else ''
    if '["isKeystone"] = true' in body:
        kind = 'K'
    elif '["isAscendancyStart"] = true' in body:
        kind = 'S'
    elif '["isNotable"] = true' in body:
        kind = 'A' if asc else 'N'
    elif asc:
        kind = 'a'            # small ascendancy node: not a tree point
    elif '["classStartIndex"]' in body:
        kind = 'C'            # class start: not a point
    else:
        continue
    out.append((int(nid), kind, name, zh.get(name, ''), asc))
out.sort()
print('# PoB TreeData %s (MIT, Path of Building Community) + ExileAppraiser cmn-Hant names; id\ttype\tenglish\tzh\tascendancy' % ver)
for row in out:
    print('\t'.join(str(c) for c in row))
named = sum(1 for r in out if r[3])
print('kept %d nodes, %d with 台服 names' % (len(out), named), file=sys.stderr)
