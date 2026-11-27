#!/usr/bin/env python3
"""Generate PoB game-text dictionaries from licensed local inputs."""

import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sqlite3

POB = "5606cc64fa9f15694e69001a52b90aa968d01a86"
DICT = "40e0525b4f2ac52410c5d557a6f6fbca881b3aa6"
STAGES = {"tree": 2, "gems": 3, "items": 4, "templates": 5}
CLASSES = dict(zip(
    ("Scion", "Marauder", "Ranger", "Witch", "Duelist", "Templar", "Shadow"),
    ("貴族", "野蠻人", "遊俠", "女巫", "決鬥者", "聖堂武僧", "暗影刺客"),
    strict=True,
))
ROOT = Path(__file__).resolve().parent
HAN = re.compile(r"[\u3400-\u9fff\U00020000-\U000323af]")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def write_json(path, data):
    path.write_text(json.dumps(data, ensure_ascii=False, sort_keys=True, indent=2) + "\n",
                    encoding="utf-8")
    return sha(path.read_bytes())


class Build:
    def __init__(self, args):
        self.args = args
        self.rows = []
        self.inputs = {}
        self.patterns = []

    def read(self, root, path):
        data = (root / path).read_bytes()
        self.inputs[f"{'pob' if root == self.args.pob else 'dict'}/{path}"] = sha(data)
        return data

    def dictionary(self, name):
        return json.loads(self.read(self.args.dictionary, name + ".json"))["entries"]

    def extract(self, stage):
        result = subprocess.run(
            [self.args.lua, str(ROOT / "extract.lua"), str(self.args.pob), stage],
            check=True, capture_output=True, encoding="utf-8",
        )
        return sorted(json.loads(line) for line in result.stdout.splitlines())

    def add(self, kind, key, english, zh, source):
        self.rows.append({"kind": kind, "id": key, "en": english,
                          "zh": zh if zh and HAN.search(zh) else None,
                          "source": source})

    def tree(self):
        self.read(self.args.pob, "src/TreeData/3_30/tree.lua")
        ids = self.dictionary("passives_by_id")
        names = self.dictionary("passives")
        asc = self.dictionary("ascendancy_by_id")
        official_path = self.args.official_tree
        official = {}
        if official_path:
            data = official_path.read_bytes()
            self.inputs["ggg/550fb34ae7fca9ec4d760a2ac845bb2ba1032ec3/data.json"] = sha(data)
            official = json.loads(data)["nodes"]
        for kind, key, *rest in self.extract("tree"):
            english = rest[-1]
            if kind in ("passive_effect", "mastery_effect"):
                continue
            if kind == "class":
                candidate, source = CLASSES.get(english), "TW class naming"
            elif kind == "ascendancy":
                candidate, source = asc.get(key), "ascendancy_by_id"
            elif kind == "alternate_ascendancy":
                candidate, source = names.get(english), "passives: exact display"
            elif kind == "ascendancy_node" and (key, english) == ("42469", "Fatal Flourish"):
                candidate, source = "致命繁榮", "PoEDB Fatal_Flourish / PassiveSkillsHash 42469"
            else:
                candidate, source = ids.get(key), "passives_by_id"
                by_name = names.get(english)
                official_name = official.get(key, {}).get("name")
                if candidate and official_name == english:
                    source = "passives_by_id + GGG 3.30 graph ID"
                elif candidate and by_name and candidate != by_name:
                    candidate, source = None, "ID/display disagreement"
                elif candidate and not by_name:
                    candidate, source = None, "ID without version corroboration"
                elif not candidate and by_name:
                    candidate, source = by_name, "passives: exact display"
            self.add(kind, key, english, candidate, source)

    def pure(self):
        if self.args.pure is None:
            return None
        path = self.args.pure.resolve()
        self.inputs["pure/handoff.15/catalog.sqlite"] = sha(path.read_bytes())
        return sqlite3.connect(path.as_uri() + "?mode=ro", uri=True)

    def gems(self):
        self.read(self.args.pob, "src/Data/Gems.lua")
        by_id = self.dictionary("gem_names_by_id")
        names = self.dictionary("gem_names")
        legacy = self.dictionary("gems")
        official = defaultdict(set)
        with self.pure() as db:
            for realm, disc, name, data in db.execute(
                "select realm,discriminator,name,data from items where kind='gem'"
            ):
                record = json.loads(data)
                official[realm].add((disc, record.get("text", name)))
        en_discriminators = defaultdict(set)
        for disc, name in official["en"]:
            en_discriminators[name].add(disc)
        verified = {
            ("GemDetonateMines", "Detonate Mines"): ("引爆地雷", "Detonate_Mines"),
            ("StormblastMine", "Stormblast Mine"): ("風暴地雷", "Stormblast_Mine"),
        }
        for kind, key, grant, variant, game_id, name, base in self.extract("gems"):
            for role, english in (("name", name), ("baseTypeName", base)):
                if role == "baseTypeName" and base == name:
                    continue
                direct = by_id.get(grant) if role == "name" else None
                display = names.get(english) or legacy.get(english)
                zh, source = (direct, "GrantedEffects.Id") if direct else (display, "gem exact display")
                if kind == "skill_gem" and direct and display and direct != display:
                    zh, source = None, "GrantedEffects/display disagreement"
                if zh is None and (grant, english) in verified:
                    zh, article = verified[grant, english]
                    source = "PoEDB /tw/" + article
                official_en = english
                if kind == "support_gem" and english not in en_discriminators:
                    official_en = english + " Support"
                if zh and any((disc, zh) in official["tw"]
                              for disc in en_discriminators[official_en]):
                    source += " + Pure TW name/discriminator"
                self.add(kind, key if role == "name" else key + "#baseTypeName", english, zh, source)
                self.rows[-1].update(grantedEffectId=grant, variantId=variant,
                                     gameId=game_id, displayField=role)

    def save(self):
        stage = self.args.stage
        out = self.args.output
        out.mkdir(parents=True, exist_ok=True)
        by_kind = defaultdict(Counter)
        candidates = defaultdict(set)
        unresolved_en = set()
        identifiers = set()
        for row in self.rows:
            kind, key, en, zh = (row[field] for field in ("kind", "id", "en", "zh"))
            if (kind, key) in identifiers:
                raise ValueError(f"duplicate identifier: {kind} / {key}")
            identifiers.add((kind, key))
            by_kind[kind]["total"] += 1
            if zh:
                by_kind[kind]["mapped"] += 1
                candidates[en].add(zh)
            else:
                unresolved_en.add(en)
        collisions = sorted(en for en, values in candidates.items()
                            if len(values) != 1 or en in unresolved_en)
        exact = {en: next(iter(values)) for en, values in candidates.items()
                 if en not in unresolved_en and len(values) == 1}
        meta = {"game": "poe1", "pobVersion": "2.69.0", "pobCommit": POB,
                "treeVersion": "3.30", "locale": "zh-Hant-TW",
                "packVersion": STAGES[stage], "source": "local authorised game text"}
        results = {}
        for name, data in (
            (f"{stage}.json", {"meta": meta, "exact": exact, "patterns": self.patterns}),
            (f"{stage}.by-id.json", self.rows),
            (f"{stage}.exact-conflicts.json", collisions),
        ):
            results[name] = write_json(out / name, data)
        glyphs = out / f"{stage}.glyphs.txt"
        glyphs.write_text("".join(sorted(set("".join(exact.values())))) + "\n", encoding="utf-8")
        results[glyphs.name] = sha(glyphs.read_bytes())
        report = {
            "stage": stage, "pobCommit": POB, "referenceDictionaryCommit": DICT,
            "packVersion": STAGES[stage], "countsByKind": by_kind,
            "evidenceBySource": Counter(row["source"] for row in self.rows),
            "exactKeys": len(exact), "omittedExactCollisions": len(collisions),
            "patterns": len(self.patterns), "inputsSha256": self.inputs,
            "outputsSha256": results, "runtimeJsonBytes": (out / f"{stage}.json").stat().st_size,
        }
        write_json(out / f"{stage}.report.json", report)


def main():
    cli = argparse.ArgumentParser()
    cli.add_argument("stage", choices=STAGES)
    cli.add_argument("--pob", type=Path, required=True)
    cli.add_argument("--dictionary", type=Path, required=True)
    cli.add_argument("--pure", type=Path)
    cli.add_argument("--official-tree", type=Path)
    cli.add_argument("--output", type=Path, required=True)
    cli.add_argument("--lua", default="texlua")
    args = cli.parse_args()
    if args.stage in ("gems", "items", "templates") and not args.pure:
        cli.error("--pure is required for official snapshot corroboration")
    build = Build(args)
    getattr(build, args.stage)()
    build.save()


if __name__ == "__main__":
    main()
