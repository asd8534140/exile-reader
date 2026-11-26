#!/usr/bin/env python3
"""Build a versioned GPT overlay and preserve the baseline file as an exact prefix."""
import argparse
import collections
import gzip
import hashlib
import json
from pathlib import Path
import re

HERE = Path(__file__).resolve().parent
PUNCT = re.compile(r"[\s　'’`´,，、。·．\-_/／()（）\[\]「」『』\"“”:：;；!！?？~～%％+＋#]+")
NAMES = {"base": "ITEM", "item": "ITEM", "unique": "UNIQUE"}

def read(path):
    data = path.read_bytes()
    return gzip.decompress(data) if data.startswith(b"\x1f\x8b") else data

def tsv(data):
    if isinstance(data, Path):
        data = read(data)
    for line in data.decode("utf-8").splitlines():
        if line and not line.startswith("#"):
            yield line.split("\t")

def objects(path):
    return [json.loads(line) for line in read(path).splitlines() if line.strip()]

def git_sha(data):
    return hashlib.sha1(b"blob " + str(len(data)).encode() + b"\0" + data).hexdigest()

def digest(path):
    return {"git_blob": git_sha(path.read_bytes()), "content_sha256": hashlib.sha256(read(path)).hexdigest()}

def write_tsv(path, header, records):
    body = "\n".join("\t".join(str(field) for field in row) for row in records)
    path.write_text("# " + "\t".join(header) + "\n" + body + "\n", encoding="utf-8")

def official_ids(rows):
    return {stat_id for row in rows for ids in row.get("trade", {}).get("ids", {}).values() for stat_id in ids}

def parser_words(source, key):
    words = collections.defaultdict(set)
    for table in ("STATS", "CATEGORIES", "RARITIES"):
        body = re.search(r"\b" + table + r"\s*=\s*\{(.*?)\n    \};", source, re.S)
        if not body:
            raise ValueError("missing parser table " + table)
        for row in re.findall(r"\{([^}]+)\}", body[1]):
            fields = re.findall(r'"([^"]*)"', row)
            if len(fields) == 3:
                for alias in fields[2].split("|"):
                    words[key(alias)].add(fields[0])
    for word in ("國際服", "台服", "臺服", "穢生", "腐化", "未腐化", "三抗", "連", "6l"):
        words[key(word)].add("parser-reserved")
    return words

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for field in ("baseline", "catalog", "aliases", "items_tw", "items_en", "stats_tw", "stats_en", "core"):
        parser.add_argument("--" + field.replace("_", "-"), type=Path, required=True)
    parser.add_argument("--commit", required=True)
    parser.add_argument("--baseline-git-blob", help="Git blob of the compressed source, when input came from a verified APK")
    parser.add_argument("--out", type=Path, required=True)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    core = args.core.read_text()
    simp, trad = (re.search(name + r'="([^"]+)"', core)[1] for name in ("SIMP", "TRAD"))
    mapping = {}
    for s, t in zip(simp, trad):
        mapping.setdefault(ord(s), t)
    def key(text):
        return PUNCT.sub("", text.lower()).translate(mapping)

    original = read(args.baseline)
    if not original.endswith(b"\n"):
        raise ValueError("baseline must end at a complete row")
    catalog = {r[0]: r for r in tsv(args.catalog)}
    base_index = collections.defaultdict(set)
    for alias, stat_id, *_ in tsv(original):
        base_index[key(alias)].add(stat_id)
    builtin = parser_words(core, key)
    class_block = re.search(r"String\[\]\[\] pairs\s*=\s*\{(.*?)\};", core, re.S)
    if not class_block:
        raise ValueError("missing parser item classes")
    base_classes = set(re.findall(r'\{"([^"]+)","[^"]+"\}', class_block[1]))
    stats_tw, stats_en = (official_ids(objects(p)) for p in (args.stats_tw, args.stats_en))
    official_both = stats_tw & stats_en
    items_tw, items_en = (objects(p) for p in (args.items_tw, args.items_en))
    by_ref = {(row["namespace"], row["refName"]): row for row in items_tw}
    intl_items = {(row["namespace"], row["refName"]) for row in items_en}
    labels = collections.defaultdict(set)
    for (ns, ref), row in by_ref.items():
        for name in (row["name"], ref):
            labels[key(name)].add(ref)
    for slug, name, _, *variants in tsv(args.aliases):
        for name in (name, slug, *(v for f in variants for v in f.split("|"))):
            if name:
                labels[key(name)].add(slug.replace("_", " "))
    conflicts = []
    choices = {}
    stats = {}
    parser_conflicts = {(key(alias), sid): reason for alias, sid, reason in tsv(HERE / "parser-conflicts.tsv")}
    for family, stat_id, aliases in tsv(HERE / "stat-seeds.tsv"):
        if stat_id not in catalog:
            raise ValueError("missing from local catalog: " + stat_id)
        if stat_id not in official_both:
            raise ValueError("missing from official snapshot intersection: " + stat_id)
        for alias in aliases.split("|"):
            k = key(alias)
            if len(k) < 3:
                raise ValueError("short active alias: " + alias)
            reason = parser_conflicts.get((k, stat_id))
            if reason:
                conflicts.append(("stat", alias, stat_id, reason, "hold-parser-conflict"))
            else:
                choices.setdefault(k, []).append((alias, stat_id, family))
    for k, proposals in sorted(choices.items()):
        ids = {p[1] for p in proposals}
        existing = base_index.get(k, set()) | builtin.get(k, set())
        vocabulary = labels.get(k, set())
        if existing or vocabulary or len(ids) != 1:
            present = existing | vocabulary
            for alias, sid, _ in proposals:
                outcome = "existing-same" if present == {sid} else "keep-original" if present else "ambiguous-new"
                conflicts.append(("stat", alias, sid, "|".join(sorted(present or ids)), outcome))
            continue
        alias, sid, family = proposals[0]
        stats[k] = (alias, sid, catalog[sid][2], 100, family)
    term_choices = collections.defaultdict(list)
    for kind, target, aliases, *note in tsv(HERE / "term-seeds.tsv"):
        row = by_ref.get((NAMES.get(kind), target))
        if kind in NAMES and (row is None or (NAMES[kind], target) not in intl_items
                              or (kind == "base" and not row.get("craftable"))):
            raise ValueError("missing bilingual trade entity: " + target)
        canonical = row["name"] if row else ""
        for alias in aliases.split("|"):
            k = key(alias)
            if len(k) < 2:
                raise ValueError("short term alias: " + alias)
            if kind == "base" and row["craftable"]["category"] not in base_classes:
                conflicts.append((kind, alias, target, row["craftable"]["category"], "hold-parser-category"))
            else:
                term_choices[k].append((kind, alias, target, canonical, note[0] if note else ""))
    terms = []
    term_seen = set()
    for k, proposals in sorted(term_choices.items()):
        targets = {p[2] for p in proposals}
        existing = labels.get(k, set()) | builtin.get(k, set()) | base_index.get(k, set())
        for row in proposals:
            kind, alias, target, canonical, note = row
            if existing or k in stats or len(targets) > 1:
                conflicts.append((kind, alias, target, "|".join(sorted(existing or targets)),
                                  "existing-same" if existing == {target} else "keep-original" if existing else "ambiguous-new"))
                if kind not in {"build", "craft-context"}:
                    continue
                # Existing wording can still have a glossary note. It does not enter the rewrite table.
            identity = kind, k, target
            if identity not in term_seen:
                terms.append(row)
                term_seen.add(identity)
    for alias, op, components, note in tsv(HERE / "compound-seeds.tsv"):
        if op != "and_each" or any(key(word) not in builtin for word in components.split("|")):
            raise ValueError("unknown compound parser word: " + alias)
        if key(alias) in labels or key(alias) in builtin or key(alias) in base_index or key(alias) in stats:
            existing = labels.get(key(alias), set()) | builtin.get(key(alias), set()) | base_index.get(key(alias), set())
            if key(alias) in stats:
                existing.add(stats[key(alias)][1])
            conflicts.append(("compound", alias, components, "|".join(sorted(existing)), "guarded-each"))
        terms.append(("compound", alias, components, op, note))
    stat_rows = [v[:4] for v in stats.values()]
    write_tsv(args.out / "stat-delta.tsv", ("alias", "id", "label", "weight"), stat_rows)
    write_tsv(args.out / "term-delta.tsv", ("kind", "alias", "target", "canonical", "usage"), terms)
    write_tsv(args.out / "conflicts.tsv", ("kind", "alias", "candidate", "present", "resolution"), conflicts)
    merged = original + (args.out / "stat-delta.tsv").read_bytes()
    with (args.out / "search-knowledge.gpt.tsv.gz").open("wb") as raw:
        with gzip.GzipFile(filename="", fileobj=raw, mode="wb", mtime=0) as out:
            out.write(merged)
    assert read(args.out / "search-knowledge.gpt.tsv.gz").startswith(original)
    paths = ("baseline", "catalog", "aliases", "items_tw", "items_en", "stats_tw", "stats_en", "core")
    inputs = {f: digest(getattr(args, f)) for f in paths}
    if args.baseline_git_blob:
        if not re.fullmatch(r"[a-f0-9]{40}", args.baseline_git_blob):
            raise ValueError("invalid source Git blob")
        if args.baseline.read_bytes().startswith(b"\x1f\x8b") and inputs["baseline"]["git_blob"] != args.baseline_git_blob:
            raise ValueError("baseline compressed Git blob changed")
        inputs["baseline"]["git_blob"] = args.baseline_git_blob
    manifest = {
        "format": 1, "version": "gpt-2026.11.26.1", "baseline_commit": args.commit,
        "inputs": inputs,
        "original_alias_rows": sum(1 for _ in tsv(original)),
        "aliases_added": dict(sorted(collections.Counter(r[4] for r in stats.values()).items())),
        "terms_added": dict(sorted(collections.Counter(r[0] for r in terms).items())),
        "stat_targets_referenced": len({r[1] for r in stat_rows}),
        "retained_catalog_rows": len(catalog),
        "retained_item_alias_rows": sum(1 for _ in tsv(args.aliases)),
        "retained_trade_items_tw": len(items_tw),
        "retained_unique_reference_names_tw": len({row["refName"] for row in items_tw if row["namespace"]=="UNIQUE"}),
        "collision_audit": dict(sorted(collections.Counter(r[4] for r in conflicts).items())),
        "delta_sha256": {name: hashlib.sha256((args.out / name).read_bytes()).hexdigest()
                         for name in ("stat-delta.tsv", "term-delta.tsv", "conflicts.tsv")},
    }
    (args.out / "manifest.json").write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n")
    print(json.dumps(manifest, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
