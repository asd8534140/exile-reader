#!/usr/bin/env python3
"""把 Android 1.29.12 桌寵的 orange-maid WebP 圖集無損轉成 PNG（不縮放、不重畫、不改幀）。
用法：convert_pet_assets.py <orange-maid 來源資料夾> <輸出資料夾>
manifest.json 的 rect／時間軸／定位點原封不動，只把頁面檔名 .webp 改成 .png。"""
import json, os, sys
from PIL import Image
src, dst = sys.argv[1], sys.argv[2]
os.makedirs(dst, exist_ok=True)
m = json.load(open(os.path.join(src, 'manifest.json'), encoding='utf-8'))
done = set()
for name, a in m['actions'].items():
    for p in a['pages']:
        f = p['file']
        im = Image.open(os.path.join(src, f)).convert('RGBA')
        assert im.size == (p['width'], p['height']), (f, im.size)
        out = f[:-5] + '.png'
        if f not in done:
            im.save(os.path.join(dst, out), optimize=True)
            done.add(f)
        p['file'] = out
json.dump(m, open(os.path.join(dst, 'manifest.json'), 'w', encoding='utf-8'), ensure_ascii=False, indent=1)
print(len(m['actions']), 'actions', len(done), 'pages')
