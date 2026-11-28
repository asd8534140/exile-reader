"""Compare downloaded source snapshots with the locked catalogue; never write the database."""
import argparse
from collections import Counter, defaultdict
import hashlib
import json
from pathlib import Path
import re
import sqlite3
import unicodedata
from urllib.parse import unquote, urlparse

from lxml import html


def clean(value):
    return " ".join(unicodedata.normalize("NFKC", value).casefold().split())


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def ndjson(path):
    with path.open(encoding="utf-8") as stream:
        for line in stream:
            if line.strip():
                yield json.loads(line)


def source_url(anchor):
    parts = urlparse(anchor.get("href", "")).path.strip("/").split("/")
    return unquote(parts[-1]).replace("_", " ")


def glossary_diff(root, pairs, old_aliases):
    poedb = html.parse(str(root / "poedb-glossary.html"))
    wiki = html.parse(str(root / "wiki-glossary.html"))
    tallies = Counter()
    staged = []
    for row in poedb.xpath('//*[@id="markContent"]//table/tbody/tr'):
        cells = row.xpath("./td")
        if len(cells) != 2:
            continue
        tallies["entries"] += 1
        links = cells[1].xpath(".//a[@href]")
        if len(links) != 1:
            continue
        anchor = links[0]
        alias, tw, en = map(clean, (cells[0].text_content(), anchor.text_content(), source_url(anchor)))
        if not alias or (en, tw) not in pairs or alias in (en, tw):
            continue
        status = "existing" if alias in old_aliases else "staging_only"
        tallies[status] += 1
        if status == "staging_only":
            staged.append({"alias": alias, "kind": sorted(pairs[en, tw]), "en": en, "tw": tw,
                           "source": "https://poedb.tw/tw/Glossary", "status": status})
    wiki_terms = {clean(node.text_content()) for node in wiki.xpath(
        '//*[@id="mw-content-text"]//dt'
    )}
    return {"poedb": dict(tallies), "wiki_defined_labels": len(wiki_terms),
            "wiki_exact_existing_terms": len(wiki_terms & old_aliases)}, staged


def audit(root, database):
    db = sqlite3.connect(database.resolve().as_uri() + "?mode=ro", uri=True)
    try:
        pairs = defaultdict(set)
        for kind, en, tw in db.execute("SELECT kind,en,tw FROM paired_entities"):
            pairs[clean(en), clean(tw)].add(kind)
        terms = {clean(x) for (x,) in db.execute("SELECT alias FROM terms WHERE alias IS NOT NULL")}
        ids = defaultdict(set)
        for realm, stat_id, wording in db.execute("SELECT realm,id,text FROM stats"):
            ids[realm].add(stat_id)
        official_pair_wordings = {
            (clean(en), clean(tw)) for en, tw in db.execute(
                "SELECT a.text,b.text FROM stats a JOIN stats b USING(id) WHERE a.realm='en' AND b.realm='tw'"
            )
        }
    finally:
        db.close()
    glossary, staged = glossary_diff(root, pairs, terms)
    manifest = read_json(root / "ppc-manifest.json")
    for row in manifest["files"]:
        path = root / ("ppc-" + row["name"])
        if path.exists() and hashlib.sha256(path.read_bytes()).hexdigest() != row["sha256"]:
            raise ValueError(f"Asset hash mismatch: {path}")
    ppc_ids = {stat for row in ndjson(root / "ppc-en-stats.ndjson")
               for group in row.get("trade", {}).get("ids", {}).values() for stat in group}
    translated = root / "repo-1/dist/poe1/base_items"
    en, tw = (read_json(translated / f"{lang}.json") for lang in ("en", "zh-Hant"))
    repoe = read_json(root / "repoe-base-items.min.json")
    market = read_json(root / "repo-2/data/ggpk.json")
    common_paths = en.keys() & tw.keys()
    source_pairs = {(clean(en[path]), clean(tw[path])) for path in common_paths if en[path] and tw[path]}
    market_pairs = {(clean(e), clean(t)) for e, t in market["statMap"].items() if t}
    reports = {
        "glossaries": glossary,
        "translation": {"shared_metadata_paths": len(common_paths), "distinct_name_pairs": len(source_pairs),
                        "existing_exact_pairs": len(source_pairs & pairs.keys()),
                        "pairs_without_exact_catalog_match": len(source_pairs - pairs.keys())},
        "repoe": {"base_metadata_paths": len(repoe),
                  "translation_metadata_path_overlap": len(repoe.keys() & common_paths)},
        "market": {"patch": market["meta"]["game_version"], "distinct_stat_wording_pairs": len(market_pairs),
                   "existing_same_official_id_pair_wording": len(market_pairs & official_pair_wordings),
                   "wording_without_exact_official_id_pair": len(market_pairs - official_pair_wordings)},
        "pricecheck": {"version": manifest["data_version"], "patch": manifest["game_patch"],
                       "trade_ids": len(ppc_ids), "existing_en_ids": len(ppc_ids & ids["en"]),
                       "existing_both_realms": len(ppc_ids & ids["en"] & ids["tw"]),
                       "ids_absent_in_frozen_en": len(ppc_ids - ids["en"]),
                       "item_rows": sum(1 for _ in ndjson(root / "ppc-en-items.ndjson")),
                       "pool_rows": sum(1 for _ in ndjson(root / "ppc-en-mod-pools.ndjson")),
                       "unique_rows": sum(1 for _ in ndjson(root / "ppc-en-unique-mods.ndjson"))},
    }
    return reports, staged


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("downloads", type=Path)
    cli.add_argument("catalog", type=Path)
    cli.add_argument("--private-staging", type=Path, required=True)
    args = cli.parse_args()
    report, staging = audit(args.downloads, args.catalog)
    args.private_staging.write_text(json.dumps(staging, ensure_ascii=False, indent=2))
    print(json.dumps(report, ensure_ascii=False, indent=2))
