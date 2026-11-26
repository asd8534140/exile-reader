#!/usr/bin/env python3
"""Verify ring evidence with the existing semantic reference; no production trade call."""
import argparse
import json
from pathlib import Path
import sqlite3
import sys
from time import perf_counter

HERE = Path(__file__).resolve().parent


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("--reference", type=Path, default=HERE.parent / "affix-audit")
    options = parser.parse_args()
    sys.path.insert(0, str(options.reference))
    from semantic import Matcher

    start = perf_counter()
    matcher = Matcher(options.database, "tw")
    cold_ms = (perf_counter() - start) * 1000
    with sqlite3.connect(options.database.as_uri() + "?mode=ro", uri=True) as db:
        raw = db.execute("SELECT variant,data FROM affix_base_evidence WHERE base_en='Amethyst Ring'")
        evidence = {key: json.loads(value) for key, value in raw}
        assert len(evidence) == 16
        assert {row["ordinary_weight"] for row in evidence.values() if row["generation"] == "natural"} == {1000}
        assert "IncreasedLife8" not in evidence and "AllResistances6" not in evidence
        bench = evidence["minimum_endurance_bench"]
        veil = evidence["minimum_endurance_jun_veiled"]
        assert bench["group"] == veil["group"] == "MinimumEnduranceCharges"
        assert bench["generation"] != veil["generation"]
        assert bench["ordinary_weight"] == veil["ordinary_weight"] == 0
        assert bench["item_level_min"] is None and bench["requires_open_suffix"]
        assert veil["unveil_weights"]["ring"] == 1500 and veil["trade_id"] is None
        assert evidence["amethyst_ring_base_implicit"]["values"] == [13, 19]
        assert evidence["AllResistances5"]["values"] == [15, 16]
        assert evidence["IncreasedLife7"]["values"] == [100, 114]
        assert db.execute("""
            SELECT COUNT(*) FROM natural_tier WHERE base_en='Amethyst Ring' AND id='explicit.stat_3706959521'
            """).fetchone() == (0,)
    fixtures = [
        ("幫我找最小耐力球 70生命以上 39全抗性的紫晶戒指",
         [("minimum_endurance", "present", None), ("maximum_life", "min", 70),
          ("all_resistance_ambiguous", "min", 39)], True),
        ("紫晶戒指 39三抗總和 生命不低於70 最小耐力球+1",
         [("elemental_resistance_total", "min", 39), ("maximum_life", "min", 70),
          ("minimum_endurance", "min", 1)], False),
        ("紫晶戒指 生命>70 每種元素抗性>=13",
         [("maximum_life", "gt", 70), ("elemental_resistance_each", "min", 13)], False),
        ("紫晶戒指 能洗T1生命", [("explicit_flat_life", "present", None)], False),
        ("紫晶戒指 能洗T3生命", [("explicit_flat_life", "present", None)], False),
        ("紫晶戒指 能洗T9生命", [("explicit_flat_life", "present", None)], True),
        ("紫晶戒指 顯性全元素抗性39",
         [("explicit_all_elemental_resistance", "min", 39)], False),
    ]
    for query, expected, confirmation in fixtures:
        actual = matcher.match(query)
        fields = [(row["concept"], row["operator"], row.get("value")) for row in actual["conditions"]]
        assert actual["base"] == "紫晶戒指" and fields == expected, (query, actual)
        assert actual["needs_confirmation"] == confirmation, (query, actual)
    t1, = matcher.match(fixtures[3][0])["conditions"]
    t3, = matcher.match(fixtures[4][0])["conditions"]
    assert t1["tier_evidence"] == [{"item_level": 44, "min": 100, "max": 114, "side": "Prefix"}]
    assert t3["tier_evidence"] == [{"item_level": 30, "min": 70, "max": 84, "side": "Prefix"}]
    reverse = matcher.describe("explicit.stat_3299347043", "Amethyst Ring")
    assert len(reverse["exact_base_tiers"]) == 8
    assert {row["realm"] for row in reverse["official_wordings"]} == {"en", "tw"}
    start = perf_counter()
    for _ in range(20):
        for query, *_ in fixtures:
            matcher.match(query)
    warm_ms = (perf_counter() - start) * 1000 / (20 * len(fixtures))
    print(json.dumps({"concept_checks": len(fixtures), "source_rows": len(evidence),
                      "host_cold_ms": round(cold_ms, 2), "host_warm_mean_ms": round(warm_ms, 2)}))


if __name__ == "__main__":
    main()
