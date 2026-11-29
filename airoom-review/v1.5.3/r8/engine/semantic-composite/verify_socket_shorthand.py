"""Score the same fixed cases on the old and current offline parser trees."""
import json
from pathlib import Path
from statistics import quantiles
import sys
from time import perf_counter

from match import CompositeMatcher
from semantic_plan import SemanticPlanner


# Positive cases exercise complete searches. The public excerpt is an attestation and
# a partial-understanding case; it is not an independent blind test or a search request.
CASES = (
    ("tw", "胸甲6S5L生命至少81", {"sockets": {"min": 6, "max": 6}, "links": {"min": 5}}, "synthetic"),
    ("tw", "手套4S全白洞物等至少78",
     {"sockets": {"min": 4, "max": 4, "w": 4}}, "synthetic"),
    ("en", "bow at least 5S 4L", {"sockets": {"min": 5}, "links": {"min": 4}}, "synthetic"),
    ("en", "boots at most 3s", {"sockets": {"max": 3}}, "synthetic"),
    ("tw", "胸甲四洞五連", None, "synthetic"),
    ("tw", "胸甲4S5L", None, "synthetic"),
    ("en", "helmet 4 seconds", None, "synthetic"),
    ("en", "5S", None, "synthetic"),
    ("tw", "5L~6L之間，並且一定要是6S", None, "public_excerpt"),
)


def verify(database):
    all_rows, times = [], []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        try:
            planner = SemanticPlanner(matcher)
            for lang, raw, expected, group in CASES:
                if lang != realm:
                    continue
                start = perf_counter()
                plan = planner.plan(raw)
                times.append((perf_counter() - start) * 1000)
                assert not plan["delegated"] and not plan["preview"]["live_query"]
                assert all(raw[n["start"]:n["end"]] == n["raw"] for n in plan["nodes"])
                trade = plan["preview"]["trade_json"]
                filters = trade["query"]["filters"].get("socket_filters", {}).get("filters") if trade else None
                all_rows.append({"realm": realm, "raw": raw, "group": group,
                                 "exact": filters == expected, "complete": trade is not None,
                                 "fields": filters, "expected": expected,
                                 "nodes": plan["nodes"], "reasons": plan["preview"]["reasons"],
                                 "live_query": False})
        finally:
            matcher.affixes.db.close()
    return {"correct": sum(row["exact"] for row in all_rows),
            "complete": sum(row["complete"] for row in all_rows),
            "wrong_ready": sum(row["complete"] and not row["exact"] for row in all_rows),
            "warm_p95_ms": round(quantiles(times, n=20, method="inclusive")[18], 3), "cases": all_rows}


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
