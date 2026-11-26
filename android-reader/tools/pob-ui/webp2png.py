#!/usr/bin/env python3
"""JVM-harness helper: ImageIO cannot read WebP, so write NAME.webp.png next to every .webp under the given folders
(PoB's tree art for the versions the harness uses). Android's BitmapFactory decodes WebP itself, so the app needs none of this."""
import os, sys
from PIL import Image
n = 0
for root in sys.argv[1:]:
    for d, _, files in os.walk(root):
        for f in files:
            if f.endswith(".webp"):
                p = os.path.join(d, f)
                if not os.path.exists(p + ".png"):
                    Image.open(p).convert("RGBA").save(p + ".png"); n += 1
print("converted", n)
