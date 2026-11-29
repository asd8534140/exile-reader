"""Verify whole-query stat ranges through the public semantic planner."""
import argparse
import json
from pathlib import Path
from statistics import quantiles
from time import perf_counter

from match import CompositeMatcher
from semantic_plan import SemanticPlanner

LIFE = "pseudo.pseudo_total_life"
FIRE = "pseudo.pseudo_total_fire_resistance"
MOVEMENT = "explicit.stat_2250533757"
CASES = (
    ("tw", "戒指 生命70-90 火抗至少30%", {LIFE: (70, 90), FIRE: (30, None)}),
    ("tw", "鞋子 20%～35%移動速度", {MOVEMENT: (20, 35)}),
    ("tw", "戒指 生命 -5至-2", {LIFE: (-5, -2)}),
    ("tw", "戒指 火抗百分之20到40", {FIRE: (20, 40)}),
    ("tw", "戒指 生命點數90至70", None),
    ("tw", "戒指 火抗20%至40點", None),
    ("tw", "戒指 生命70%-90", None),
    ("en", "ring, life 70 to 90, fire resistance >=30%", {LIFE: (70, 90), FIRE: (30, None)}),
    ("en", "boots 20% to 35% MS", {MOVEMENT: (20, 35)}),
    ("en", "ring life 70-90 and life at least 80", {LIFE: (80, 90)}),
    ("en", "ring life 70-90 and life at most 65", None),
    ("en", "ring life 80-90 or life 100-110", None),
    ("en", "ring life 70-90-100", None),
    ("en", "ring life at least 70-90", None),
    ("en", "ring life 70-90 and unknown qualifier", None),
)


def verify(database):
    outputs, performance = [], {}
    for realm in ("tw", "en"):
        start = perf_counter()
        matcher = CompositeMatcher(database, realm)
        try:
            planner = SemanticPlanner(matcher)
            init_ms = (perf_counter() - start) * 1000
            cases = [(phrase, expected) for locale, phrase, expected in CASES if realm == locale]
            for phrase, expected in cases:
                plan = planner.plan(phrase)
                preview = plan["preview"]
                trade = preview["trade_json"]
                assert not preview["live_query"]
                for node in plan["nodes"]:
                    assert node["raw"] == phrase[node["start"]:node["end"]]
                if expected is None:
                    assert trade is None, plan
                else:
                    assert trade, plan
                    filters = {row["id"]: (row["value"].get("min"), row["value"].get("max"))
                               for group in trade["query"]["stats"] for row in group["filters"]}
                    assert filters == expected, plan
                if "unknown qualifier" in phrase:
                    (life,) = preview["parsed"]["conditions"]
                    assert (life["operator"], life["value"], life["upper"]) == ("range", 70, 90)
                outputs.append({"expected": expected, "plan": plan})
            timings = []
            for index in range(100):
                start = perf_counter()
                planner.plan(cases[index % len(cases)][0])
                timings.append((perf_counter() - start) * 1000)
            performance[realm] = {"init_ms": round(init_ms, 2),
                                  "warm_p95_ms": round(quantiles(timings, n=20)[18], 2),
                                  "warm_max_ms": round(max(timings), 2), "warm_samples": len(timings)}
        finally:
            matcher.affixes.db.close()
    return {"cases": outputs, "performance": performance}


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("database", type=Path)
    args = cli.parse_args()
    print(json.dumps(verify(args.database), ensure_ascii=False, indent=2))
