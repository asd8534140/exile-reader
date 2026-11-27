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
SLOT = re.compile(r"\{\d+(?::[^{}]+)?\}")
NUMBER = re.compile(r"[+−-]?\d+(?:[.,]\d+)*")
CAPTURE = re.compile(r"\{(\d+)(?::(\+?d))?\}|#")
COLOR = re.compile(r"\^(?:[0-9]|x[0-9A-Fa-f]{6})")
HAN = re.compile(r"[\u3400-\u9fff\U00020000-\U000323af]")


def sha(data):
    return hashlib.sha256(data).hexdigest()


def numerics(text):
    return sorted(n.replace("−", "-") for n in NUMBER.findall(SLOT.sub("", text)))


def compatible(english, zh):
    return (
        bool(zh and HAN.search(zh))
        and sorted(SLOT.findall(english)) == sorted(SLOT.findall(zh))
        and numerics(english) == numerics(zh)
        and COLOR.findall(english) == COLOR.findall(zh)
        and english.count("#") == zh.count("#")
        and english.count("%") == zh.count("%")
        and english.count("\n") == zh.count("\n")
    )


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
        self.screened = Counter()

    def read(self, root, path):
        data = (root / path).read_bytes()
        self.inputs[f"{'pob' if root == self.args.pob else 'dict'}/{path}"] = sha(data)
        return data

    def dictionary(self, name):
        return json.loads(self.read(self.args.dictionary, name + ".json"))["entries"]

    def extract(self, stage, paths=()):
        result = subprocess.run(
            [self.args.lua, str(ROOT / "extract.lua"), str(self.args.pob), stage, *paths],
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

    def items(self):
        pob = self.args.pob
        bases = sorted(p.relative_to(pob).as_posix() for p in (pob / "src/Data/Bases").glob("*.lua"))
        uniques = sorted(p.relative_to(pob).as_posix() for p in (pob / "src/Data/Uniques").glob("*.lua"))
        race = "src/Data/Uniques/Special/race.lua"
        generated = "src/Data/Uniques/Special/Generated.lua"
        files = bases + uniques + [race]
        for path in files:
            self.read(pob, path)
        generated_text = self.read(pob, generated).decode()
        base_names = self.dictionary("items")
        unique_names = self.dictionary("uniques")
        with self.pure() as db:
            official = defaultdict(set)
            for realm, kind, category, name, base in db.execute(
                "select realm,kind,category,name,base from items where kind in ('base','unique')"
            ):
                official[realm, kind, name].add((category, base))
        entries = self.extract("items", files)
        base_ids = Counter(row[1] for row in entries if row[0] == "base")
        base_id_by_name = {}
        for kind, base_id, item_type, name in (row for row in entries if row[0] == "base"):
            key = base_id if base_id and base_ids[base_id] == 1 else base_id + "#" + name
            base_id_by_name[name] = base_id
            verified_name = "Maelström Staff" if name == "Maelstrom Staff" else name
            candidate = base_names.get(verified_name)
            source = "items: exact base name" if verified_name == name else "PoB alias: Maelström Staff"
            if candidate and ({c for c, _ in official["en", "base", verified_name]}
                              & {c for c, _ in official["tw", "base", candidate]}):
                source += " + Pure TW name/category"
            self.add(kind, key, name, candidate, source)
            self.rows[-1].update(baseId=base_id, itemType=item_type)

        def record(key, name, base, source_path):
            zh = unique_names.get(name) or base_names.get(name)
            zh_base = base_names.get(base)
            source = "uniques/items: exact name"
            if (name, base) == ("Corpse Rose", "Imbued Wand") and not zh:
                zh, source = "屍綻血玫", "PoEDB /tw/Corpse_Rose"
            if zh and zh_base and any((category, zh_base) in official["tw", "unique", zh]
                                      for category, en_base in official["en", "unique", name]
                                      if en_base == base):
                source += " + Pure TW category/name/base"
            self.add("unique", key, name, zh, source)
            self.rows[-1].update(base=base, baseId=base_id_by_name.get(base),
                                 zhBase=zh_base, sourcePath=source_path)

        for _, path, ordinal, raw in (row for row in entries if row[0] == "unique"):
            lines = [s.strip() for s in raw.splitlines() if s.strip()]
            while lines and lines[0].startswith(("Item Class:", "Rarity:")):
                lines.pop(0)
            if len(lines) < 2:
                raise ValueError(f"Missing unique name/base at {path}:{ordinal}")
            name = lines[0]
            first_base = re.sub(r"^\{variant:[^}]+\}", "", lines[1])
            variant_bases = []
            for line in lines[1:]:
                if (line.startswith("{variant:") and line == lines[1]) or (
                    variant_bases and line.startswith("{variant:") and
                    re.sub(r"^\{variant:[^}]+\}", "", line) in base_id_by_name
                ):
                    variant_bases.append(re.sub(r"^\{variant:[^}]+\}", "", line))
                else:
                    break
            for base in dict.fromkeys(variant_bases or [first_base]):
                record(f"{path}:{ordinal}:{base}", name, base, path)

        variables = set(re.findall(r'table.insert\(data.uniques.generated, table.concat\((\w+),', generated_text))
        for match in re.finditer(r'local (\w+) = \{\s*(?:\[\[\s*([^\n]+)\n\s*([^\n]+)|"([^"]+)",\s*"([^"]+)")',
                                 generated_text):
            variable, block_name, block_base, quoted_name, quoted_base = match.groups()
            if variable not in variables:
                continue
            name = (block_name or quoted_name).strip()
            base = (block_base or quoted_base).strip()
            bases_for_unique = [base]
            if base.startswith("{variant:"):
                tail = generated_text[match.start(3):].splitlines()
                bases_for_unique = []
                for line in tail:
                    if not line.startswith("{variant:"):
                        break
                    bases_for_unique.append(line.split("}", 1)[1])
            for base in dict.fromkeys(bases_for_unique):
                record(f"{generated}:{variable}:{base}", name, base, generated)
            variables.remove(variable)
        if variables:
            raise ValueError(f"Generated uniques not recognized: {sorted(variables)}")
        if '"Forbidden " .. name' not in generated_text:
            raise ValueError("Generated Forbidden jewel naming changed")
        for name, base in (("Forbidden Flame", "Crimson Jewel"), ("Forbidden Flesh", "Cobalt Jewel")):
            record(f"{generated}:{name}:{base}", name, base, generated)

    def templates(self):
        self.read(self.args.pob, "src/Data/StatDescriptions/stat_descriptions.lua")
        self.read(self.args.pob, "src/TreeData/3_30/tree.lua")
        ids = self.dictionary("stats_by_id")
        passive_ids = self.dictionary("passive_stats_by_id")
        display = self.dictionary("stats")
        trees = self.dictionary("passives")
        direct = self.dictionary("ggpk_full")
        stat_groups = defaultdict(set)
        for key, zh in ids.items():
            head, source, _ = key.rsplit("|", 2)
            if source != "stat_descriptions.txt":
                continue
            terms, _, conditions = head.partition("|")
            limits = " ".join(bound.replace("|", ":") if "|" in bound else f"{bound}:{bound}"
                              for bound in conditions.split())
            stat_groups[terms, limits].add(zh)

        for kind, key, stats, limits, english in self.extract("stat_descriptions"):
            available = {zh for zh in stat_groups[stats, limits] if compatible(english, zh)}
            same_text = display.get(english)
            if same_text in available:
                zh, source = same_text, "game stat ID + limits + exact template"
            elif len(available) == 1 and not same_text:
                zh, source = next(iter(available)), "game stat ID + limits + unique numeric signature"
            else:
                zh, source = None, "unresolved game stat template"
            self.add(kind, key, english, zh, source)
            self.rows[-1].update(statIds=stats.split(), limits=limits.split())

        official = defaultdict(lambda: defaultdict(set))
        with self.pure() as db:
            for realm, key, text in db.execute(
                "select realm,id,text from stat_wordings where realm in ('en','tw')"
            ):
                official[key][realm].add(text)
        for key, languages in sorted(official.items()):
            en_set, zh_set = languages["en"], languages["tw"]
            self.screened["tradeIDs"] += 1
            if len(en_set) != 1 or len(zh_set) != 1:
                self.screened["tradeIDsMissingRealmOrMultipleWordings"] += 1
                continue
            english, zh = next(iter(en_set)), next(iter(zh_set))
            if english.count("#") > 1 or not compatible(english, zh):
                self.screened["tradeIDsUnsafeNumericsOrAnonymousSlots"] += 1
                continue
            self.add("trade_stat", key, english, zh, "Pure TW same trade ID, zero or one slot")

        rendered_templates = defaultdict(list)
        for row in self.rows:
            english, zh = row["en"], row["zh"]
            if not zh or "\n" in english:
                continue
            slots = list(CAPTURE.finditer(english))
            if not slots or len(slots) != len(list(CAPTURE.finditer(zh))):
                continue
            if SLOT.sub("", english).count("{") or len({slot.group() for slot in slots}) != len(slots):
                continue
            if row["kind"] == "item_template" and any(x != "#:#" for x in row["limits"]):
                continue
            prefix = english[:slots[0].start()]
            bucket = re.match(r"^[A-Za-z]+", prefix)
            parts, at = [], 0
            for slot in slots:
                number = r"[+−-]?[0-9]+(?:\.[0-9]+)?"
                if slot.group(2) == "+d":
                    number = r"[+−-][0-9]+(?:\.[0-9]+)?"
                parts.extend((re.escape(english[at:slot.start()]), f"({number})"))
                at = slot.end()
            parts.append(re.escape(english[at:]))
            rendered_templates[bucket.group().lower() if bucket else ""].append(
                (re.compile("".join(parts), re.IGNORECASE), [slot.group() for slot in slots], zh)
            )

        def rendered(english):
            prefix = re.match(r"^[A-Za-z]+", english)
            key = prefix.group().lower() if prefix else ""
            choices = set()
            for matcher, tokens, translation in rendered_templates[key]:
                match = matcher.fullmatch(english)
                if match:
                    values = dict(zip(tokens, match.groups(), strict=True))
                    value = CAPTURE.sub(lambda token: values.get(token.group(), token.group()), translation)
                    if compatible(english, value) and not CAPTURE.search(value):
                        choices.add(value)
            return next(iter(choices)) if len(choices) == 1 else None

        for kind, node_id, *fields in self.extract("tree"):
            if kind not in ("passive_effect", "mastery_effect"):
                continue
            *part, english = fields
            candidates = {zh for zh in (trees.get(english), direct.get(english))
                          if compatible(english, zh)}
            zh = next(iter(candidates)) if len(candidates) == 1 else None
            source = "exact passive effect + numeric signature" if zh else "unresolved passive effect"
            if not candidates:
                zh = rendered(english)
                if zh:
                    source = "anchored template + unambiguous captured numerics"
            self.add(kind, ":".join((node_id, *part)), english, zh, source)
            self.rows[-1].update(nodeId=node_id, passiveGameStatIds=(
                passive_ids.get(node_id, "").split() if kind == "passive_effect" else []
            ))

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
        templates = {}
        if stage == "templates":
            templates = {en: exact.pop(en) for en in sorted(exact)
                         if SLOT.search(en) or "#" in en or "\n" in en}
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
        if stage == "templates":
            name = f"{stage}.pending-format.json"
            results[name] = write_json(out / name, templates)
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
        if stage == "templates":
            report["pendingFormatKeys"] = len(templates)
            report["screened"] = self.screened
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
