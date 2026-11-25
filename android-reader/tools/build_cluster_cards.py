#!/usr/bin/env python3
"""Offline tables for the 編年史 (reader) tab.

cluster-enchants.tsv  size, tag, English name, 中文附魔, min-max passives, notables
                      notables = "中文|English|weight|level" joined by ';' (heaviest first)
  from PoB Data/ClusterJewels.lua + Data/ModJewelCluster.lua, Chinese text from
  ExileAppraiser data/poe1/{en,cmn-Hant}/stats.ndjson (same line order = same ref).
divination-drops.tsv  English map name (without " Map"), card English, card 中文, stack, art URL
  from deathbeam/maps-of-exile site/src/data/{cards,maps}.json (MIT), Chinese card names from
  ExileAppraiser data/poe1 items.ndjson. Only map areas (MapWorlds* ids listed in maps.json).

Card art: tools/card-art-poecdn.json (card → official web.poecdn.com art URL, each checked HTTP 200
on 2026-11-25) is preferred; poewiki URLs from cards.json are the fallback (poewiki blocks some clients).

Usage: build_cluster_cards.py <ClusterJewels.lua> <ModJewelCluster.lua> <cards.json> <maps.json> <exile-appraiser data/poe1> <out dir>
"""
import json, re, sys, pathlib

def stats_zh(base):
    zh = {}
    for l in open(base / 'cmn-Hant/stats.ndjson', encoding='utf-8'):
        o = json.loads(l)
        m = o.get('matchers') or []
        if m and m[0].get('string'):
            zh[o['ref']] = m[0]['string']
    return zh

def clusters(lua_text):
    out = []
    for size, body in re.findall(r'\["(Small|Medium|Large) Cluster Jewel"\] = \{(.*?)\n\t\t\},\n', lua_text, re.S):
        lo = int(re.search(r'minNodes = (\d+)', body).group(1))
        hi = int(re.search(r'maxNodes = (\d+)', body).group(1))
        for tag, name, enchant in re.findall(r'\["(affliction_[a-z_0-9]+)"\] = \{\s*name = "([^"]+)".*?enchant = \{\s*"([^"]+)"', body, re.S):
            out.append((size, tag, name, enchant, lo, hi))
    return out

def notables(mod_text):
    by_tag = {}
    for line in mod_text.splitlines():
        m = re.search(r'affix = "[^"]*", "1 Added Passive Skill is ([^"]+)".*?level = (\d+).*?weightKey = \{ ([^}]*)\}, weightVal = \{ ([^}]*)\}', line)
        if not m:
            continue
        name, level = m.group(1), int(m.group(2))
        keys = re.findall(r'"([^"]+)"', m.group(3))
        vals = [int(v) for v in re.findall(r'-?\d+', m.group(4))]
        for k, v in zip(keys, vals):
            if k.startswith('affliction_') and v > 0:
                by_tag.setdefault(k, {})[name] = (v, level)
    return by_tag

def main(cluster_lua, mod_lua, cards_json, maps_json, data, out):
    data, out = pathlib.Path(data), pathlib.Path(out)
    zh = stats_zh(data)
    by_tag = notables(pathlib.Path(mod_lua).read_text(encoding='utf-8'))
    rows = []
    for size, tag, name, enchant, lo, hi in clusters(pathlib.Path(cluster_lua).read_text(encoding='utf-8')):
        zh_enchant = zh.get(enchant)
        if not zh_enchant:
            continue
        picks = []
        for notable, (weight, level) in sorted(by_tag.get(tag, {}).items(), key=lambda x: (-x[1][0], x[0])):
            zh_name = zh.get('1 Added Passive Skill is ' + notable, '')
            zh_name = re.sub(r'^1 個附加的?天賦為\s*', '', zh_name)
            picks.append(f'{zh_name or notable}|{notable}|{weight}|{level}')
        rows.append('\t'.join([size, tag, name, zh_enchant, f'{lo}-{hi}', ';'.join(picks)]))
    (out / 'cluster-enchants.tsv').write_text('\n'.join(rows) + '\n', encoding='utf-8')
    print(len(rows), 'cluster enchants')

    names = {}
    for l in open(data / 'cmn-Hant/items.ndjson', encoding='utf-8'):
        o = json.loads(l)
        if o.get('namespace') == 'DIVINATION_CARD':
            names[o['refName']] = o['name']
    area_name = {}
    for m in json.load(open(maps_json, encoding='utf-8')):
        for i in m.get('ids', []):
            area_name[i] = re.sub(r' Map$', '', m['name'])
    art_file = pathlib.Path(__file__).with_name('card-art-poecdn.json')
    official = json.load(open(art_file, encoding='utf-8')) if art_file.exists() else {}
    lines = set()
    for card in json.load(open(cards_json, encoding='utf-8')):
        for area in card.get('drop', {}).get('areas', []):
            if not area.startswith('MapWorlds') or area not in area_name:
                continue
            art = official.get(card['name']) or card.get('art') or ''
            if not art.startswith('https://'):
                art = ''
            lines.add('\t'.join([area_name[area], card['name'], names.get(card['name'], ''), str(card.get('stack') or 1), art]))
    lines = sorted(lines)
    (out / 'divination-drops.tsv').write_text('\n'.join(lines) + '\n', encoding='utf-8')
    print(len(lines), 'map card drops,', len({l.split('\t')[0] for l in lines}), 'maps')

if __name__ == '__main__':
    main(*sys.argv[1:7])
