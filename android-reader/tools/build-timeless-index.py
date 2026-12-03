#!/usr/bin/env python3
"""Derive an Android index from PoB's exact pinned node mapping and Git tree."""
import argparse
import json
import re
from pathlib import Path

REVISION = "5606cc64fa9f15694e69001a52b90aa968d01a86"
TYPES = ("GloriousVanity", "LethalPride", "BrutalRestraint", "MilitantFaith",
         "ElegantHubris", "HeroicTragedy")


def build(mapping, tree):
    found = sorted((int(position), int(node), int(length)) for node, position, length in re.findall(
        r"nodeIDList\[(\d+)\] = \{ index = (\d+), size = (\d+) \}", mapping))
    if [row[0] for row in found] != list(range(1937)):
        raise ValueError("Invalid upstream node map")
    notables = int(re.search(r'nodeIDList\["sizeNotable"\] = (\d+)', mapping)[1])
    if notables != 454 or tree["sha"] != REVISION:
        raise ValueError("Unexpected PoB data revision")
    codes = [[] for _ in TYPES]
    for kind, local, global_id in re.findall(
            r'nodeIDList\["localIdToGlobalId"\]\[(\d+)\]\[(\d+)\] = (\d+)', mapping):
        kind = int(kind)
        if 1 <= kind <= len(TYPES):
            codes[kind-1].append([int(local), int(global_id)])
    parts = {}
    for jewel in TYPES:
        prefix = "src/Data/TimelessJewelData/" + jewel + ".zip"
        files = sorted((entry for entry in tree["tree"] if entry["path"] == prefix
                        or entry["path"].startswith(prefix + ".part")), key=lambda entry: entry["path"])
        if not files:
            raise ValueError("Missing upstream data for " + jewel)
        parts[jewel] = [[entry["path"].rsplit("/", 1)[-1], entry["size"], entry["sha"]] for entry in files]
    return {"revision": REVISION, "notables": notables, "nodes": [[node, length] for _, node, length in found],
            "codes": codes, "parts": parts}


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("mapping", type=Path)
    parser.add_argument("git_tree", type=Path)
    parser.add_argument("target", type=Path)
    args = parser.parse_args()
    result = build(args.mapping.read_text(), json.loads(args.git_tree.read_text()))
    args.target.write_text(json.dumps(result, separators=(",", ":")) + "\n")
