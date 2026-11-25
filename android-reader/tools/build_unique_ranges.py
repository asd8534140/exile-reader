#!/usr/bin/env python3
"""Unique roll ranges for the misread check: PoB Data/Uniques/*.lua -> unique-ranges.tsv.

Each output row: unique name, stat template with the range replaced by '#', min, max.
Only lines with exactly one (a-b) range and no other number are kept. When variants or
duplicate entries print the same template with different ranges, the union is stored, so
an old-variant roll is never reported as impossible.
Usage: build_unique_ranges.py <PoB Data/Uniques dir> <out.tsv>
"""
import re, sys, pathlib

RANGE = re.compile(r'\((-?\d+(?:\.\d+)?)-(-?\d+(?:\.\d+)?)\)')
NUMBER = re.compile(r'\d')
META = re.compile(r'^(Variant|Source|Requires|League|Implicits|LevelReq|Has Alt Variant|Selected Variant|Upgrade|Limited to|Radius|Item Level|Sockets|Quality|Crafted|Prefix|Suffix|Corrupted|Shaper|Elder|Note)\b')

def entries(text):
    for block in re.findall(r'\[\[(.*?)\]\]', text, re.S):
        lines = [l.strip() for l in block.strip().splitlines() if l.strip()]
        if len(lines) >= 2:
            yield lines[0], lines[2:]

def main(src, out):
    ranges = {}
    for lua in sorted(pathlib.Path(src).glob('*.lua')):
        for name, body in entries(lua.read_text(encoding='utf-8')):
            for line in body:
                line = re.sub(r'^(\{[^}]*\})+', '', line).strip()
                if META.match(line):
                    continue
                found = RANGE.findall(line)
                if len(found) != 1:
                    continue
                template = RANGE.sub('#', line, count=1)
                if NUMBER.search(template):
                    continue
                a, b = float(found[0][0]), float(found[0][1])
                key = (name, template)
                lo, hi = min(a, b), max(a, b)
                if key in ranges:
                    lo, hi = min(lo, ranges[key][0]), max(hi, ranges[key][1])
                ranges[key] = (lo, hi)
    fmt = lambda v: str(int(v)) if v == int(v) else str(v)
    with open(out, 'w', encoding='utf-8', newline='\n') as f:
        for (name, template), (lo, hi) in sorted(ranges.items()):
            f.write(f'{name}\t{template}\t{fmt(lo)}\t{fmt(hi)}\n')
    print(len(ranges), 'ranges,', len({n for n, _ in ranges}), 'uniques')

if __name__ == '__main__':
    main(sys.argv[1], sys.argv[2])
