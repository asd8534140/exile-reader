#!/usr/bin/env python3
"""由 data/pet 的原版圖集與 manifest 產生動畫預覽（不重畫、不改幀）：總覽圖 + 動作 GIF。
用法：make_pet_preview.py <data/pet> <輸出資料夾>"""
import json, os, sys
from PIL import Image
src, out = sys.argv[1], sys.argv[2]
os.makedirs(out, exist_ok=True)
m = json.load(open(os.path.join(src, 'manifest.json'), encoding='utf-8'))
pages = {}
def page(f):
    if f not in pages: pages[f] = Image.open(os.path.join(src, f)).convert('RGBA')
    return pages[f]
def frames(a):
    return [page(a['pages'][f['page']]['file']).crop((f['rect'][0], f['rect'][1], f['rect'][0] + f['rect'][2], f['rect'][1] + f['rect'][3])) for f in a['frames']]
names = {}
for line in open(os.path.join(src, 'actions-zh.tsv'), encoding='utf-8'):
    p = line.rstrip('\n').split('\t')
    if len(p) >= 2: names[p[0]] = p[1]
ids = list(m['actions'])
# 總覽：29 個動作的第一格（原尺寸 192），6 欄
cols = 6; rows = (len(ids) + cols - 1) // cols
sheet = Image.new('RGBA', (cols * 192, rows * 192), (25, 22, 19, 255))
for i, k in enumerate(ids):
    fr = frames(m['actions'][k])[0]
    sheet.alpha_composite(fr, ((i % cols) * 192, (i // cols) * 192))
sheet.convert('RGB').save(os.path.join(out, 'all-29-actions-first-frame.png'), optimize=True)
def gif(k, name, limit=None):
    a = m['actions'][k]; fr = frames(a); ds = [f['duration_ms'] for f in a['frames']]
    if limit: fr, ds = fr[limit[0]:limit[1]], ds[limit[0]:limit[1]]
    bg = (25, 22, 19, 255)
    ims = []
    for f in fr:
        c = Image.new('RGBA', f.size, bg); c.alpha_composite(f); ims.append(c.convert('P', palette=Image.ADAPTIVE, colors=200))
    ims[0].save(os.path.join(out, name), save_all=True, append_images=ims[1:], duration=ds, loop=0, disposal=2)
gif('idle', 'idle.gif'); gif('jelly_bounce', 'click-q-bounce-tap-excerpt-frames12-17.gif', (12, 18)); gif('jelly_bounce', 'jelly_bounce-full.gif')
gif('wave', 'wave.gif'); gif('drag', 'drag.gif'); gif('land', 'land.gif'); gif('sleep_enter', 'sleep_enter.gif'); gif('sleep', 'sleep.gif'); gif('wake', 'wake.gif'); gif('think', 'think.gif')
print('preview done')
