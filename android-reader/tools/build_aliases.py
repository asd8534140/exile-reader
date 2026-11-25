#!/usr/bin/env python3
"""Search aliases for the reader: PoEDB 國服 (cn) names paired with 台服 (tw) names by page slug,
plus tools/aliases-manual.tsv (player slang / abbreviations, each checked to point at a real slug).

Output assets/itemdb/aliases.tsv: slug, 台服 name, category, aliases (comma separated).
Fetches each PoEDB index page once per language with a pause (polite, ~1 request / 1.5 s).
Usage: build_aliases.py <out.tsv> [cache dir]
"""
import html, pathlib, re, sys, time, urllib.request

PAGES = [  # PoEDB index page → category; specific pages first so each slug gets its own category
    ('Currency', '通貨'), ('Essence', '精髓'), ('Fossil', '化石'), ('Oil', '油瓶'), ('Omen', '預兆'),
    ('Skill_Gems', '技能寶石'), ('Support_Gems', '輔助寶石'), ('Transfigured_Gems', '變異寶石'),
    ('Divination_Cards', '命運卡'), ('Maps', '地圖'), ('Cluster_Jewel', '星團'), ('Ascendancy', '昇華'),
    ('Keystone', '關鍵天賦'), ('Atlas_passive_skill', '輿圖天賦'), ('Pinnacle_boss', '頭目'),
    ('Unique_item', '傳奇'), ('League', '聯盟'),
]
LINK = re.compile(r'<a\s[^>]*href="(?:/(?:tw|cn)/)?([A-Za-z0-9][A-Za-z0-9_%\'().,-]*)"[^>]*>(.*?)</a>', re.S)
UNIQUE_NAME = re.compile(r'<span class="uniqueName">(.*?)</span>', re.S)
TAG = re.compile(r'<[^>]+>')

def fetch(lang, page, cache):
    path = cache / f'{lang}_{page}.html'
    if path.exists():
        return path.read_text(encoding='utf-8')
    req = urllib.request.Request(f'https://poedb.tw/{lang}/{page}', headers={'User-Agent': 'Mozilla/5.0 (exile-reader alias build)'})
    try:
        with urllib.request.urlopen(req, timeout=60) as r:
            text = r.read().decode('utf-8', 'replace')
    except Exception as e:
        print('skip', lang, page, e)
        text = ''
    path.write_text(text, encoding='utf-8')
    time.sleep(1.5)
    return text

def names(text):
    out = {}
    body = text.split('page-content', 1)[-1]
    for slug, inner in LINK.findall(body):
        unique = UNIQUE_NAME.search(inner)
        name = html.unescape(TAG.sub('', unique.group(1) if unique else inner)).strip()
        name = re.sub(r'\s+', ' ', name)
        if name and len(name) <= 40 and slug not in out and not name.isdigit():
            out[slug] = name
    return out

def main(out_path, cache_dir='/tmp/poedb-alias-cache'):
    cache = pathlib.Path(cache_dir); cache.mkdir(parents=True, exist_ok=True)
    rows = {}
    for page, category in PAGES:
        tw, cn = names(fetch('tw', page, cache)), names(fetch('cn', page, cache))
        added = 0
        for slug, tw_name in tw.items():
            cn_name = cn.get(slug)
            if slug in rows or not cn_name:
                continue
            aliases = [cn_name] if cn_name != tw_name else []
            rows[slug] = [tw_name, category, aliases]
            added += 1
        print(f'{page}: tw {len(tw)} cn {len(cn)} → {added}')
    manual = pathlib.Path(__file__).with_name('aliases-manual.tsv')
    bad = []
    if manual.exists():
        for line in manual.read_text(encoding='utf-8').splitlines():
            if not line.strip() or line.startswith('#'):
                continue
            parts = line.split('\t')
            slug, words = parts[0], parts[1]
            if slug not in rows and len(parts) >= 4:   # page not on an index (e.g. legacy item): name + category given
                rows[slug] = [parts[2], parts[3], []]
            if slug not in rows:
                bad.append(slug); continue
            rows[slug][2].extend(w.strip() for w in words.split(',') if w.strip())
    with open(out_path, 'w', encoding='utf-8', newline='\n') as f:
        for slug in sorted(rows):
            tw_name, category, aliases = rows[slug]
            seen = []
            for a in aliases:
                if a not in seen and a != tw_name:
                    seen.append(a)
            f.write('\t'.join([slug, tw_name, category, ','.join(seen)]) + '\n')
    print(len(rows), 'entries;', sum(1 for r in rows.values() if r[2]), 'with aliases; manual slugs not found:', bad)

if __name__ == '__main__':
    main(*sys.argv[1:])
