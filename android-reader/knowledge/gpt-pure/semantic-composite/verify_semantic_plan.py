"""Score frozen, raw-input acceptance cases for the offline research parser."""
import argparse
import json
from pathlib import Path
from statistics import quantiles
from time import perf_counter

from match import BLOCK_SEPARATORS, CompositeMatcher, affixes
from trade_item_bounds import segment_equipment_bounds
from trade_preview import preview, scalar_bounds


def projection(result):
    if result["trade_json"]:
        query = result["trade_json"]["query"]
        fields = {key: query[key] for key in ("name", "type") if key in query}
        for section, values in query["filters"].items():
            fields.update({f"{section}.{key}": value for key, value in values["filters"].items()})
        fields.update({row["id"]: row["value"] for group in query["stats"] for row in group["filters"]})
        return fields
    parsed = result["parsed"]
    fields = {"type": parsed["base"]} if parsed["base"] else {}
    for row in [*parsed["conditions"], *result["sourced_stats"]]:
        if len(row["official_ids"]) == 1 and not row["choices"] and (bounds := scalar_bounds(row)):
            fields[row["official_ids"][0]] = bounds
    for row in [*result["item_options"], *result["item_bounds"]]:
        fields[f"{row['section']}.{row['field']}"] = row.get("bounds", {"option": row.get("option")})
    return fields


def evaluate(database, engine, fixture_path=None, **options):
    fixture_path = fixture_path or Path(__file__).with_name("semantic-plan-fixtures.json")
    fixture = json.loads(fixture_path.read_text())
    matchers = {realm: CompositeMatcher(database, realm) for realm in {r[1] for r in fixture["cases"]}}
    if engine == "layered":
        from semantic_plan import SemanticPlanner
        planners = {realm: SemanticPlanner(matcher, **options) for realm, matcher in matchers.items()}
    rows, timings = [], []
    try:
        for group, realm, raw, expected_segments, expected in fixture["cases"]:
            matcher = matchers[realm]
            start = perf_counter()
            if engine == "legacy":
                result = preview(matcher, raw)
                segments = BLOCK_SEPARATORS.split(segment_equipment_bounds(matcher.trade_clause_text(raw), matcher))
            else:
                layered = planners[realm].plan(raw)
                result = layered["preview"]
                segments = [node["raw"] for node in layered["nodes"]]
            timings.append((perf_counter() - start) * 1000)
            actual = projection(result)
            ready = bool(result["trade_json"])
            assert not result["live_query"]
            rows.append({"group": group, "realm": realm, "phrase": raw, "ready": ready,
                         "correct": ready and actual == expected if expected else not ready,
                         "exact_segmentation": list(map(affixes.clean, segments)) ==
                         list(map(affixes.clean, expected_segments)), "actual": actual, "gold": expected})
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()
    positive = [row for row in rows if row["gold"]]
    negative = [row for row in rows if not row["gold"]]
    # A slot atom is a field identity, a comparator and its value. Numeric units are fixed
    # by the frozen Stat IDs; arbitrary slot units and polarity need a separate labelled corpus.
    def atoms(fields):
        return {(key, op, value) for key, v in fields.items()
                for op, value in (v.items() if isinstance(v, dict) else [("identity", v)])}
    tp = fp = fn = 0
    for row in positive:
        actual, gold = atoms(row["actual"]), atoms(row["gold"])
        tp += len(actual & gold)
        fp += len(actual - gold)
        fn += len(gold - actual)
    by_group = {}
    for row in rows:
        bucket = by_group.setdefault(row["group"], {"n": 0, "segmented": 0, "correct": 0})
        bucket["n"] += 1
        bucket["segmented"] += row["exact_segmentation"]
        bucket["correct"] += row["correct"]
    return {"engine": engine, "options": options, "catalog": fixture["catalog"],
            "baseline_revision": fixture["baseline_revision"], "segments_exact": sum(r["exact_segmentation"] for r in rows),
            "n": len(rows), "slot_micro_f1": round(2 * tp / (2 * tp + fp + fn), 4),
            "slot_counts": {"tp": tp, "fp": fp, "fn": fn},
            "complete_correct": sum(r["correct"] for r in positive), "answerable": len(positive),
            "wrong_ready": sum(r["ready"] and not r["correct"] for r in rows),
            "ready": sum(r["ready"] for r in rows),
            "correct_reject": sum(r["correct"] for r in negative), "negative": len(negative),
            "warm_p95_ms": round(quantiles(timings, n=20, method="inclusive")[18], 3),
            "by_group": by_group, "cases": rows}


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    cli.add_argument("--engine", choices=("legacy", "layered"), required=True)
    cli.add_argument("--without", choices=("aliases", "types", "expand"))
    cli.add_argument("--fixture", type=Path)
    args = cli.parse_args()
    options = {args.without: False} if args.without else {}
    print(json.dumps(evaluate(args.database, args.engine, args.fixture, **options), ensure_ascii=False, indent=2))
