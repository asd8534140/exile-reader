#!/usr/bin/env python3
"""Offline tables for the 編年史 (reader) tab.

cluster-enchants.tsv  size, tag, English name, 中文附魔, min-max passives, notables
                      notables = "中文|English|weight|level|sortOrder" joined by ';' (heaviest first);
                      sortOrder decides which notable slot each notable takes (PoB BuildSubgraph)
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

# PoB modTags that PoEDB does not show as chips (checked against poedb.tw Medium_Cluster_Jewel).
HIDDEN_TAGS = {'resource', 'flask', 'vaal', 'blue_herring'}

def all_mods(mod_text):
    mods = []
    for line in mod_text.splitlines():
        m = re.match(r'\s*\["([^"]+)"\] = \{ type = "(\w+)", affix = "([^"]*)", (.*?), statOrder', line)
        if not m:
            continue
        typ, affix, texts = m.group(2), m.group(3), re.findall(r'"([^"]*)"', m.group(4))
        keys = re.findall(r'"([^"]+)"', re.search(r'weightKey = \{([^}]*)\}', line).group(1))
        vals = [int(v) for v in re.findall(r'-?\d+', re.search(r'weightVal = \{([^}]*)\}', line).group(1))]
        group = re.search(r'group = "([^"]+)"', line).group(1)
        tag_match = re.search(r'modTags = \{([^}]*)\}', line)
        mod_tags = [t for t in re.findall(r'"([^"]*)"', tag_match.group(1) if tag_match else '')
                    if t and t not in HIDDEN_TAGS and not t.endswith('_damage')]
        level = int(re.search(r'level = (\d+)', line).group(1))
        mods.append((typ, affix, texts, keys, vals, group, level, mod_tags))
    return mods

RANGE_OR_NUMBER = re.compile(r'\((-?[\d.]+)-(-?[\d.]+)\)|(?<![\w#])-?\d+(?:\.\d+)?')

def translate(text, stats_by_ref):
    """English mod line with rolls → 中文 with the same rolls (via the '#' template)."""
    values = [('+' if m.start() > 0 and text[m.start() - 1] == '+' else '') + m.group(0)
              for m in RANGE_OR_NUMBER.finditer(text)]
    template = RANGE_OR_NUMBER.sub('#', text)
    zh = stats_by_ref.get(template)
    if zh is None or zh.count('#') != len(values):
        return ''
    for v in values:
        zh = zh.replace('#', v, 1)
    return zh

def main(cluster_lua, mod_lua, cards_json, maps_json, data, out):
    data, out = pathlib.Path(data), pathlib.Path(out)
    zh = stats_zh(data)
    by_tag = notables(pathlib.Path(mod_lua).read_text(encoding='utf-8'))
    cluster_text = pathlib.Path(cluster_lua).read_text(encoding='utf-8')
    order_block = cluster_text[cluster_text.index('notableSortOrder'):]
    sort_order = {k: int(v) for k, v in re.findall(r'\["([^"]+)"\] = (\d+),', order_block)}
    rows = []
    for size, tag, name, enchant, lo, hi in clusters(pathlib.Path(cluster_lua).read_text(encoding='utf-8')):
        zh_enchant = zh.get(enchant)
        if not zh_enchant:
            continue
        picks = []
        for notable, (weight, level) in sorted(by_tag.get(tag, {}).items(), key=lambda x: (-x[1][0], x[0])):
            zh_name = zh.get('1 Added Passive Skill is ' + notable, '')
            zh_name = re.sub(r'^1 個附加的?天賦為\s*', '', zh_name)
            picks.append(f'{zh_name or notable}|{notable}|{weight}|{level}|{sort_order.get(notable, 0)}')
        rows.append('\t'.join([size, tag, name, zh_enchant, f'{lo}-{hi}', ';'.join(picks)]))
    (out / 'cluster-enchants.tsv').write_text('\n'.join(rows) + '\n', encoding='utf-8')
    print(len(rows), 'cluster enchants')

    # Every non-notable mod each enchant can roll, with its weight on that jewel (first weightKey the
    # jewel has: enchant tag, size tag, default) — for the "all mods with weights" list.
    mods = all_mods(pathlib.Path(mod_lua).read_text(encoding='utf-8'))
    mod_rows, missing = [], 0
    for size, tag, name, enchant, lo, hi in clusters(pathlib.Path(cluster_lua).read_text(encoding='utf-8')):
        if not zh.get(enchant):
            continue
        tags = {tag, 'expansion_jewel_' + size.lower(), 'default'}
        for typ, affix, texts, keys, vals, group, level, mod_tags in mods:
            if typ not in ('Prefix', 'Suffix'):
                continue
            key = next((k for k in keys if k in tags), None)
            weight = dict(zip(keys, vals)).get(key, 0) if key else 0
            if weight <= 0:
                continue
            en = ' / '.join(texts)
            if texts[0].startswith('1 Added Passive Skill is '):
                zh_text = re.sub(r'^1 個附加的?天賦為\s*', '', zh.get(texts[0], ''))
            else:
                zh_text = ' / '.join(translate(t, zh) for t in texts)
            if not zh_text.replace(' / ', ''):
                missing += 1
            mod_rows.append('\t'.join([size, tag, typ, group, en, zh_text, str(weight), str(level), ','.join(mod_tags)]))
    (out / 'cluster-mods.tsv').write_text('\n'.join(mod_rows) + '\n', encoding='utf-8')
    print(len(mod_rows), 'enchant mods,', missing, 'without 中文')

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
