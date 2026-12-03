#!/usr/bin/env python3
"""產生 assets/itemdb/mastery-zh.tsv：天賦專精名稱與效果的 英文 → 台服繁中 對照。

來源：流亡編年史 poedb.tw 的專精頁（/tw/<名稱> 與 /us/<名稱> 是同一份資料的兩個語言版）。
只收「英文那一條和 mastery-effects.tsv 一字不差」的配對；對不上的不收，App 會照舊顯示英文。
用法：python3 tools/build-mastery-zh.py   （在 android-reader/ 底下執行）
"""
import html, re, sys, time, urllib.request

SRC = "assets/itemdb/mastery-effects.tsv"
OUT = "assets/itemdb/mastery-zh.tsv"

def fetch(lang, name):
    url = "https://poedb.tw/%s/%s" % (lang, name.replace(" ", "_"))
    req = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    for attempt in range(3):
        try:
            return urllib.request.urlopen(req, timeout=30).read().decode("utf-8")
        except Exception as e:
            time.sleep(2 * (attempt + 1)); err = e
    print("skip", url, err, file=sys.stderr); return ""

def parse(page):
    m = re.search(r'masteryPassivePopup.*?<span class="lc">(.*?)</span>(.*?)</ul>', page, re.S)
    if not m: return None, []
    title = html.unescape(re.sub(r"<[^>]+>", "", m.group(1))).strip()
    effects = []
    for li in re.findall(r"<li class='PassiveMastery'>(.*?)</li>", m.group(2), re.S):
        parts = re.split(r"<br\s*/?>", li)
        effects.append([" ".join(html.unescape(re.sub(r"<[^>]+>", "", p)).split()) for p in parts if re.sub(r"<[^>]+>", "", p).strip()])
    return title, effects

def norm(s): return " ".join(s.replace("’", "'").split()).lower()

masteries = {}
for line in open(SRC, encoding="utf-8"):
    if line.startswith("#") or not line.strip(): continue
    c = line.rstrip("\n").split("\t")
    masteries.setdefault(c[1], []).append(c[2:])

rows, missed = {}, 0
for name in sorted(masteries):
    zt, ze = parse(fetch("tw", name)); et, ee = parse(fetch("us", name))
    time.sleep(0.5)
    if not zt or not et or norm(et) != norm(name) or len(ze) != len(ee):
        print("no match:", name, file=sys.stderr); missed += len(masteries[name]); continue
    rows[name] = zt
    known = {norm(l) for eff in masteries[name] for l in eff}
    for z, e in zip(ze, ee):
        if len(z) != len(e): continue
        for zl, el in zip(z, e):
            if norm(el) in known: rows[el] = zl
    for eff in masteries[name]:
        for l in eff:
            if not any(norm(k) == norm(l) for k in rows): missed += 1; print("  line not found:", name, "|", l, file=sys.stderr)

with open(OUT, "w", encoding="utf-8") as f:
    f.write("# 天賦專精 英文→台服繁中（來源 poedb.tw 專精頁 tw／us 同一份資料，只收英文一字不差的配對）；tools/build-mastery-zh.py 產生\n")
    for en in sorted(rows): f.write("%s\t%s\n" % (en, rows[en]))
print("wrote", len(rows), "rows; unmatched lines:", missed, file=sys.stderr)
