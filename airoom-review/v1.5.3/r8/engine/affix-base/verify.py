#!/usr/bin/env python3
"""Verify the added base/source behavior and actual r5 to handoff rollback."""
import argparse
import json
from pathlib import Path
import statistics
import sys
import tempfile
from time import perf_counter

from semantic import BaseMatcher

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
from import_check import read_archive, set_selection, store


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("db", type=Path)
    parser.add_argument("r5", type=Path)
    parser.add_argument("update", type=Path)
    args = parser.parse_args()
    start = perf_counter()
    tw = BaseMatcher(args.db, "tw")
    load = perf_counter() - start
    en = BaseMatcher(args.db, "en")
    assertions = []

    def check(phrase, judge, matcher=tw):
        actual = matcher.match(phrase)
        assert judge(actual), (phrase, actual)
        assertions.append((matcher, phrase, actual))

    def t1(result):
        life, = result["conditions"]
        return (result["intent"] == "craft" and not result["needs_confirmation"]
                and life["tier"] == 1 and life["availability"] == "natural_pool_evidence"
                and life["tier_evidence"] == [{"item_level": 44, "min": 100, "max": 114, "side": "Prefix"}])

    check("紫晶戒指 能洗T1生命", t1)
    check("Amethyst Ring can roll T1 life", t1, en)
    check("紫晶戒指 T1生命", lambda r: r["needs_confirmation"] and r["intent"] == "search")
    check("紫晶戒指 能洗T9生命", lambda r: r["needs_confirmation"]
          and r["conditions"][0]["availability"] == "unverified")
    check("紫晶戒指 工藝詞 +1最小耐力球", lambda r: not r["needs_confirmation"]
          and r["conditions"][0]["official_ids"] == ["crafted.stat_3706959521"])
    check("紫晶戒指 隱匿 +1最小耐力球", lambda r: r["needs_confirmation"]
          and r["conditions"][0]["official_ids"] == []
          and [p["method"] for p in r["conditions"][0]["base_source_evidence"]] == ["bench", "unveil"])
    check("紫晶戒指 工藝詞 70生命 +1最小耐力球", lambda r: r["needs_confirmation"]
          and r["source_conditions"][0]["applies_to"] == "unresolved")
    check("幫我找最小耐力球 70生命以上 39全抗性的紫晶戒指", lambda r:
          r["needs_confirmation"] and [(c["concept"], c.get("value")) for c in r["conditions"]]
          == [("minimum_endurance", None), ("maximum_life", 70), ("all_resistance_ambiguous", 39)])

    reverse = tw.describe("explicit.stat_3299347043", "Amethyst Ring")
    assert [row["tier"] for row in reverse["exact_base_tiers"]] == list(range(1, 9))
    life_evidence, = reverse["base_source_evidence"]
    assert life_evidence["tiers"][0] == {"tier": 1, "mod_id": "IncreasedLife7", "weight": 1000}
    unveiled, = tw.describe("explicit.stat_1054322244", "Amethyst Ring")["base_source_evidence"]
    bench, = tw.describe("crafted.stat_3706959521", "Amethyst Ring")["base_source_evidence"]
    assert unveiled["method"] == "unveil" and len(unveiled["effects"]) == 2
    assert bench["method"] == "bench" and bench["family"] == unveiled["family"]
    assert tw.describe("explicit.stat_3706959521", "Diamond Ring")["base_source_evidence"] == []

    durations = []
    for _ in range(20):
        for matcher, phrase, _ in assertions:
            mark = perf_counter()
            matcher.match(phrase)
            durations.append((perf_counter() - mark) * 1000)
    tw.db.close()
    en.db.close()

    r5_sha = read_archive(args.r5)[0]["catalog_sha256"]
    update_sha = read_archive(args.update)[0]["catalog_sha256"]
    assert r5_sha != update_sha
    with tempfile.TemporaryDirectory() as temp:
        root = Path(temp)
        store(root, args.r5)
        store(root, args.update)
        pointer = root / "state.json"
        assert json.loads(pointer.read_text()) == {"current": update_sha, "previous": r5_sha}
        set_selection(pointer, r5_sha, update_sha)
        assert json.loads(pointer.read_text())["current"] == r5_sha

    print(json.dumps({
        "cases": [{"realm": matcher.realm, "phrase": phrase, "actual": actual}
                  for matcher, phrase, actual in assertions],
        "reverse": {"life": life_evidence, "bench": bench, "unveil": unveiled},
        "actual_update_rollback_pass": True,
        "timing_ms": {"cold_load": round(load * 1000, 2), "queries": len(durations),
                      "warm_median": round(statistics.median(durations), 2),
                      "warm_p95": round(statistics.quantiles(durations, n=20)[18], 2)}
    }, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
