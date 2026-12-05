#!/usr/bin/env python3
"""Build desktop-pet/data/*.tsv.gz (affix tier tables) -- development-time tool, not needed to run the pet.

Sources (same upstream the existing exile-reader project documents in android-reader/assets/itemdb/SOURCES.txt):
  * Path of Building Community  Data/ModExplicit.lua  (natural prefix/suffix, level, group, spawn weights, trade hashes)
  * Path of Building Community  Data/ModMaster.lua    (bench crafts)
  * Path of Building Community  Data/Bases/*.lua      (base type, spawn tags, influence tags)
  * exile-reader airoom-deploy/096319a-workers.tar.gz -> studio asset handoff-knowledge.js `pairs`
    (existing project's EN<->TW name table) to map Taiwan base names to English.
PoB is MIT licensed (see NOTICE.txt). Usage:  python3 tools/build_affix_data.py [--cache DIR]
"""
import argparse, gzip, json, os, re, sys, tarfile, urllib.request

RAW = "https://raw.githubusercontent.com/PathOfBuildingCommunity/PathOfBuilding/dev/src/Data/"
BASE_FILES = "amulet axe belt body boots bow claw dagger fishing flask gloves graft helmet jewel mace quiver ring shield staff sword tincture wand".split()
here = os.path.dirname(os.path.abspath(__file__))
root = os.path.dirname(here)
ap = argparse.ArgumentParser(); ap.add_argument("--cache", default=os.path.join(root, ".cache")); args = ap.parse_args()
os.makedirs(args.cache, exist_ok=True)

def fetch(rel):
    p = os.path.join(args.cache, rel.replace("/", "_"))
    if not os.path.exists(p):
        req = urllib.request.Request(RAW + rel, headers={"User-Agent": "poepet-data-builder"})
        open(p, "wb").write(urllib.request.urlopen(req, timeout=60).read())
    return open(p, encoding="utf-8").read()

NUM = r"-?\d+(?:\.\d+)?"
TOKEN = re.compile(r"\((" + NUM + r")-(" + NUM + r")\)|(" + NUM + r")")

def ranges(text):
    out = []
    for m in TOKEN.finditer(text):
        if m.group(1) is not None: out.append((m.group(1), m.group(2)))
        else: out.append((m.group(3), m.group(3)))
    return ";".join(a + "~" + b for a, b in out)

def norm(text):  # must mirror StatDb.Normalize intent: numbers/ranges -> '#'
    t = re.sub(r"\(" + NUM + "-" + NUM + r"\)", "#", text)
    t = re.sub(NUM, "#", t)
    t = re.sub(r"[+\-]#", "#", t)
    return re.sub(r"\s+", " ", t).strip().lower()

mods, text2hash = [], {}
for line in fetch("ModExplicit.lua").splitlines():
    m = re.match(r'\s*\["([^"]+)"\] = \{ type = "(Prefix|Suffix)", affix = "([^"]*)", (.*)$', line)
    if not m: continue
    mid, slot, rest = m.group(1), m.group(2), m.group(4)
    lvl = re.search(r"level = (\d+)", rest); grp = re.search(r'group = "([^"]+)"', rest)
    wk = re.search(r"weightKey = \{([^}]*)\}", rest); wv = re.search(r"weightVal = \{([^}]*)\}", rest)
    th = rest.find("tradeHashes = {")
    if not (lvl and grp and wk and wv) or th < 0: continue
    keys = re.findall(r'"([^"]+)"', wk.group(1)); vals = re.findall(r"\d+", wv.group(1))
    for hm in re.finditer(r'\[(\d+)\] = \{ ("(?:[^"\\]|\\.)*")', rest[th:]):
        h, txt = hm.group(1), json.loads(hm.group(2))
        text2hash.setdefault(norm(txt), h)
        mods.append(["N", h, mid, slot[0], grp.group(1), lvl.group(1), ranges(txt), ",".join(keys), ",".join(vals), ""])

crafts = 0
for line in fetch("ModMaster.lua").splitlines():
    m = re.match(r'\s*\{ type = "(Prefix|Suffix)", affix = "([^"]*)", modTags = \{[^}]*\}, (.*)$', line)
    if not m: continue
    rest = m.group(3)
    lines = re.findall(r'"((?:[^"\\]|\\.)*)"', rest.split("statOrder")[0])
    lvl = re.search(r"level = (\d+)", rest); grp = re.search(r'group = "([^"]+)"', rest)
    ty = re.search(r"types = \{(.*?)\}", rest)
    if not (lines and lvl and grp and ty) or len(lines) != 1: continue   # hybrid crafts: not inferred
    h = text2hash.get(norm(lines[0]))
    if not h: continue
    types = ",".join(re.findall(r'\["([^"]+)"\]', ty.group(1)))
    mods.append(["C", h, "craft", m.group(1)[0], grp.group(1), lvl.group(1), ranges(lines[0]), "", "", types]); crafts += 1

bases = []
for f in BASE_FILES:
    src = fetch("Bases/" + f + ".lua")
    for bm in re.finditer(r'itemBases\["([^"]+)"\] = \{(.*?)\n\}', src, re.S):
        body = bm.group(2)
        ty = re.search(r'\btype = "([^"]+)"', body); tg = re.search(r"\btags = \{([^}]*)\}", body)
        inf = re.search(r"influenceTags = \{([^}]*)\}", body)
        if not (ty and tg): continue
        tags = ",".join(t for t in re.findall(r"(\w+) = true", tg.group(1)))
        infl = ",".join(a + ":" + b for a, b in re.findall(r'(\w+) = "(\w+)"', inf.group(1))) if inf else ""
        bases.append([bm.group(1), ty.group(1), tags, infl])
base_names = {b[0] for b in bases}

tar = tarfile.open(os.path.join(root, "..", "airoom-deploy", "096319a-workers.tar.gz"))
legacy = None
for mem in tar.getmembers():
    if mem.name.endswith("worker-v1.5.mjs"): legacy = tar.extractfile(mem).read().decode("utf-8")
assets = json.loads(legacy[legacy.index("const STUDIO_ASSETS = ") + len("const STUDIO_ASSETS = "):].split("\n")[0].rstrip(";"))
hk = assets["handoff-knowledge.js"]
pairs = json.loads(hk[hk.index("=") + 1:].rstrip().rstrip(";"))["pairs"]
tw = sorted((t, e) for e, t in pairs if e in base_names)

def write(name, rows):
    data = ("\n".join("\t".join(r) for r in rows) + "\n").encode("utf-8")
    with gzip.GzipFile(os.path.join(root, "data", name), "wb", 9, mtime=0) as g: g.write(data)
    print(name, len(rows), "rows", len(data), "bytes raw")
write("affix-mods.tsv.gz", mods)
write("bases.tsv.gz", bases)
write("base-names-tw.tsv.gz", [list(x) for x in tw])
print("crafts:", crafts)
