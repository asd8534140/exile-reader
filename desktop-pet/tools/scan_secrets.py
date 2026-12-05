#!/usr/bin/env python3
"""Fail if the desktop-pet tree contains something that looks like a hard-coded secret
(API keys, bearer tokens, ROOM_TOKEN values) in source, data, settings or log files."""
import os, re, sys
root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
pats = [
    (re.compile(r"sk-[A-Za-z0-9_\-]{16,}"), "OpenAI/Anthropic style key"),
    (re.compile(r"Bearer\s+[A-Za-z0-9_\-\.]{20,}"), "literal bearer token"),
    (re.compile(r"(?i)(api[_-]?key|room[_-]?token|admin[_-]?token|secret)\s*[=:]\s*[\"'][^\"']{12,}[\"']"), "hard-coded key assignment"),
    (re.compile(r"\b[0-9a-f]{40,}\b"), "long hex string"),
    (re.compile(r"AKIA[0-9A-Z]{16}"), "AWS key"),
    (re.compile(r"gh[pousr]_[A-Za-z0-9]{30,}"), "GitHub token"),
]
skip_dirs = {".cache", ".git", "bin"}
bad = 0
for d, dirs, files in os.walk(root):
    dirs[:] = [x for x in dirs if x not in skip_dirs]
    for f in files:
        if f.endswith((".gz", ".exe", ".dll", ".png")): continue
        p = os.path.join(d, f)
        try: text = open(p, encoding="utf-8", errors="ignore").read()
        except OSError: continue
        for rx, what in pats:
            for m in rx.finditer(text):
                line = text[:m.start()].count("\n") + 1
                print("%s:%d: %s" % (os.path.relpath(p, root), line, what)); bad += 1
# compressed data files: scan decompressed content too
import gzip
for f in os.listdir(os.path.join(root, "data")):
    if f.endswith(".gz"):
        text = gzip.open(os.path.join(root, "data", f), "rt", encoding="utf-8").read()
        for rx, what in pats[:3] + pats[4:]:
            if rx.search(text): print("data/%s: %s" % (f, what)); bad += 1
print("secret scan:", "FAIL (%d)" % bad if bad else "clean")
sys.exit(1 if bad else 0)
