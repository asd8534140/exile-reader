"""Measure candidate recall and whole-plan safety separately on frozen public text."""
import argparse
import hashlib
import json
from pathlib import Path
from statistics import median, quantiles
from time import perf_counter

from jsonschema import validate

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from verify_semantic_plan import projection


FIXTURE = Path(__file__).with_name("public-player-recall-holdout-20261127.json")


def p95(values):
    return round(quantiles(values, n=20, method="inclusive")[18], 3)


def measure(database, variant, cases):
    rows, candidate_ms, plan_ms, startup_ms = [], [], [], []
    schema = json.loads(Path(__file__).with_name("semantic-plan.schema.json").read_text())
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            start = perf_counter()
            planner = SemanticPlanner(matcher, market_recall=variant)
            startup_ms.append(round((perf_counter() - start) * 1000, 3))
            for case in (row for row in cases if row["realm"] == realm):
                plan = None
                for _ in range(3):
                    start = perf_counter()
                    plan = planner.plan(case["raw"])
                    plan_ms.append((perf_counter() - start) * 1000)
                validate(plan, schema)
                assert not plan["delegated"] and not plan["preview"]["live_query"]
                assert all(plan["raw"][node["start"]:node["end"]] == node["raw"] for node in plan["nodes"])
                spans = []
                for span, gold in case["spans"]:
                    assert span in case["raw"] and gold in planner.index.entities
                    for _ in range(3):
                        start = perf_counter()
                        candidates = planner.index.recall(span, "STAT", 5)
                        candidate_ms.append((perf_counter() - start) * 1000)
                    ids = [x["entity"]["id"] for x in candidates]
                    assert all(x["recall_only"] for x in candidates)
                    spans.append({"span": span, "expected": gold, "ids": ids, "hit": gold in ids})
                query = plan["preview"]["trade_json"]
                exact = (query is not None and projection(plan["preview"]) ==
                         (case.get("filter", {}) | {"type_filters.category": {"option": "armour.boots"}}))
                rows.append({"id": case["id"], "ready": bool(query), "query": query, "exact": exact,
                             "positive": case["ready"], "spans": spans,
                             "reject_correct": not case["ready"] and not query,
                             "wrong_ready": bool(query) and (not case["ready"] or not exact)})
        finally:
            matcher.affixes.db.close()
    return {"spans": sum(len(row["spans"]) for row in rows),
            "recall_at_five": sum(span["hit"] for row in rows for span in row["spans"]),
            "complete_correct": sum(row["exact"] and row["positive"] for row in rows),
            "complete_cases": sum(row["positive"] for row in rows),
            "correct_reject": sum(row["reject_correct"] for row in rows),
            "wrong_ready": sum(row["wrong_ready"] for row in rows),
            "plan_median_ms": round(median(plan_ms), 3), "plan_p95_ms": p95(plan_ms),
            "candidate_median_ms": round(median(candidate_ms), 3), "candidate_p95_ms": p95(candidate_ms),
            "startup_ms_tw_en": startup_ms, "cases": rows}


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    fixture = FIXTURE.read_bytes()
    cases = json.loads(fixture)["cases"]
    baseline, alternative = (measure(args.database, flag, cases) for flag in (False, True))
    assert [row["query"] for row in baseline["cases"]] == [row["query"] for row in alternative["cases"]]
    print(json.dumps({"fixture_sha256": hashlib.sha256(fixture).hexdigest(),
                      "baseline": baseline, "market": alternative}, ensure_ascii=False, indent=2))
