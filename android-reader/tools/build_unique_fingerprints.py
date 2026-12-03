"""Build offline signatures from pinned PoB files and the existing ExileAppraiser index."""
import argparse
from collections import defaultdict
import gzip
from pathlib import Path
import re

args = argparse.ArgumentParser()
args.add_argument("pob_unique_dir", type=Path)
args.add_argument("item_index", type=Path)
args.add_argument("output", type=Path)
args.add_argument("--manual", type=Path, help="unique-manual.tsv rows replace generated rows of the same item")
paths = args.parse_args()
number = re.compile(r"[+-]?\d+(?:\.\d+)?")
roll = re.compile(r"\((-?\d+)-(-?\d+)\)")
tags = re.compile(r"\{([^}]+)\}")
bases = defaultdict(set)
stats = defaultdict(set)
zh = {}

def folded(text):
    return re.sub(r"\s+", "", text.lower()).replace("+#", "#").replace("-#", "#")

with gzip.open(paths.item_index, "rt", encoding="utf-8") as source:
    for row in source:
        fields = row.rstrip("\n").split("\t")
        if len(fields) != 6:
            continue
        kind, lang, category, label, ref, extra = fields
        if kind == "I" and category == "UNIQUE":
            bases[ref].add(extra)
        elif kind == "S":
            if lang == "en":
                stats[folded(label)].add(ref)
            elif category in ("explicit", "implicit"):
                zh.setdefault(ref, label)

def active_part(line, current):
    markers = tags.findall(line)
    for marker in markers:
        if marker.startswith("variant:"):
            if current is None or str(current) not in marker.partition(":")[2].split(","):
                return ""
        elif not marker.startswith(("tags:", "crafted", "fractured", "implicit")):
            return ""
    return tags.sub("", line).strip()

results = {}
for file in sorted(paths.pob_unique_dir.glob("*.lua")):
    for chunk in re.findall(r"\[\[(.*?)\]\]", file.read_text(encoding="utf-8"), re.S):
        lines = [line.strip() for line in chunk.splitlines() if line.strip()]
        if len(lines) < 3 or len(bases.get(lines[0], ())) != 1:
            continue
        name = lines[0]
        variants = [line.partition(":")[2].strip() for line in lines if line.startswith("Variant:")]
        if variants and variants.count("Current") != 1:
            continue
        current = variants.index("Current")+1 if variants else None
        start = next((i for i,line in enumerate(lines) if line.startswith("Implicits:")), None)
        if start is None or not any(active_part(line,current) in bases[name] for line in lines[1:start]):
            continue
        item = []
        implicit_count = int(lines[start].split(":",1)[1].strip())
        for position, raw in enumerate(lines[start+1:]):
            text = active_part(raw,current)
            if not text or text.startswith(("Requires ", "Radius:", "Limit:", "Has Alt Variant:")):
                continue
            numeric = roll.findall(text)
            templated = roll.sub("#",text)
            templated = number.sub("#",templated)
            refs = stats.get(folded(text),set()) | stats.get(folded(templated),set())
            # A single dictionary identity is needed to use this line as evidence.
            if len(refs)!=1:
                continue
            ref = next(iter(refs))
            label = zh.get(ref,text)
            if len(numeric)==1 and len(number.findall(text))==2:
                low, high = map(int,numeric[0])
                if re.search(r"-\(-?\d+-",text):
                    low,high=-low,-high
                low,high=map(str,sorted((low,high)))
            elif not numeric and len(number.findall(text))==1:
                val=number.search(text).group().lstrip("+")
                low, high=(val,val) if "." not in val else ("-","-")
            else:
                low, high="-","-"
            if "#" in label and low==high and low!="-":
                label=label.replace("#",low,1)
            source = "implicit" if position < implicit_count else "explicit"
            if "{crafted" in raw or "{fractured" in raw:
                source = "special"
            item.append((name,ref,label,low,high,source))
        if item:
            results.setdefault(name,item)

if paths.manual:
    manual = {}
    for row in paths.manual.read_text(encoding="utf-8").splitlines():
        if row.strip():
            parts = tuple(row.split("\t"))
            manual.setdefault(parts[0], []).append(parts)
    results.update(manual)

paths.output.write_text("".join("\t".join(part)+"\n" for key in sorted(results) for part in results[key]), encoding="utf-8")
print(len(results),"unique records;", sum(map(len,results.values())),"matched lines")
