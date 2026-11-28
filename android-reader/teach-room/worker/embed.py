#!/usr/bin/env python3
"""把 index.html 重新嵌進 worker.js（單檔部署）。改完 index.html 後執行一次。"""
import os
d = os.path.dirname(os.path.abspath(__file__))
w = open(os.path.join(d, "worker.js"), encoding="utf-8").read()
i = w.index("const INDEX_HTML = `")
html = open(os.path.join(d, "index.html"), encoding="utf-8").read()
esc = html.replace("\\", "\\\\").replace("`", "\\`").replace("${", "\\${")
open(os.path.join(d, "worker.js"), "w", encoding="utf-8").write(w[:i] + "const INDEX_HTML = `" + esc + "`;\n")
print("embedded", len(html), "bytes")
