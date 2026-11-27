"""Bidirectional lookup over reviewed concepts and the frozen trade vocabulary."""
import argparse
from collections import defaultdict
import json
from pathlib import Path

from match import CompositeMatcher, affixes
from trade_preview import REVIEWED


def reviewed_aliases(matcher):
    path = Path(__file__).with_name("reviewed-stat-aliases.json")
    rows = defaultdict(list)
    for row in json.loads(path.read_text(encoding="utf-8")):
        rows[affixes.clean(row["alias"])].append(row)
    return {term: group[0] for term, group in rows.items()
            if len(group) == 1 and term not in matcher.aliases
            and REVIEWED.get(group[0]["concept"]) in
            matcher.by_key.get(group[0]["concept"], {}).get("ids", ())}


def lookup(matcher, phrase):
    """Return every exact reviewed concept and its two official wordings."""
    aliases = reviewed_aliases(matcher)
    term = affixes.clean(phrase)
    out = []
    for concept, stat_id in REVIEWED.items():
        data = matcher.by_key.get(concept)
        if not data or stat_id not in data.get("ids", ()):
            continue
        official = dict(matcher.db.execute(
            "SELECT realm,text FROM stats WHERE realm IN ('tw','en') AND id=? ORDER BY realm",
            (stat_id,),
        ))
        if set(official) != {"en", "tw"}:
            continue
        approved = [record for record in aliases.values() if record["concept"] == concept]
        existing = tuple(data["terms"])
        names = (concept, stat_id, *existing, *official.values(), *(a["alias"] for a in approved))
        if any(term == affixes.clean(name) for name in names):
            out.append({"concept": concept, "official_stat_id": stat_id, "official_wording": official,
                        "unit": data["measure"], "semantic_scope": data["domain"],
                        "existing_terms": existing, "reviewed_aliases": approved})
    return out


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("phrase")
    args = parser.parse_args()
    matcher = CompositeMatcher(args.database, "tw").affixes
    try:
        print(json.dumps(lookup(matcher, args.phrase), ensure_ascii=False, indent=2))
    finally:
        matcher.db.close()
