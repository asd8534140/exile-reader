#!/usr/bin/env python3
"""Verify additive semantic clauses, conservative scoping and local timing."""
import json
from pathlib import Path
from statistics import median, quantiles
import sys
from time import perf_counter

from match import CompositeMatcher

CASES = [
    ("tw", "喚骨頭盔、70生命以上、混抗低於−5%、附帶等級20的咒死",
     "喚骨頭盔", (("maximum_life", "min", 70), ("chaos_resistance", "lt", -5)),
     (("explicit.effect_1543118831", 20),), None),
    ("tw", "紫晶戒指、30等傲貓祝福、三抗總和≥39",
     "紫晶戒指", (("elemental_resistance_total", "min", 39),),
     (("explicit.effect_771254875", 30),), None),
    ("en", "Vile Staff, grants level 1 Icestorm",
     "Vile Staff", (), (("explicit.effect_3952702255", 1),), None),
    ("en", "Vile Staff, grants Icestorm",
     "Vile Staff", (), (("explicit.effect_3952702255", None),), None),
    ("en", "Amethyst Ring, life not less than 70",
     "Amethyst Ring", (("maximum_life","min",70),), (), None),
    ("en", "Amethyst Ring, life at least 1,001",
     "Amethyst Ring", (("maximum_life","min",1001),), (), None),
    ("tw", "70生命、加權總和至少100、三抗總和45",
     None, (), (), "weighted_or_alternative_scope"),
    ("tw", "紫晶戒指 或 三相戒指",
     None, (), (), "weighted_or_alternative_scope"),
    ("en", "Amethyst Ring with either maximum life or chaos resistance",
     None, (), (), "weighted_or_alternative_scope"),
    ("tw", "紫晶戒指、不要30等傲貓祝福、生命70",
     "紫晶戒指", (("maximum_life","min",70),), (), "exclusion_scope"),
    ("en", "Amethyst Ring, excluding chaos resistance",
     "Amethyst Ring", (), (), "exclusion_scope"),
]


def main(database):
    t0 = perf_counter()
    matchers = {realm: CompositeMatcher(database,realm) for realm in ("tw","en")}
    start_ms = (perf_counter()-t0)*1000
    logged = []
    try:
        for realm, text, base, stats, grants, held in CASES:
            result = matchers[realm].match(text)
            assert result["base"] == base, (text,result)
            assert tuple((s["concept"],s["operator"],s.get("value")) for s in result["conditions"]) == stats, (text,result)
            assert tuple((s["official_ids"][0],s["skill_level"]) for s in result["granted_skills"]) == grants, (text,result)
            assert result["needs_confirmation"] is bool(held), (text,result)
            assert [x["reason"] for x in result["unresolved_groups"]] == ([held] if held else []), (text,result)
            logged.append({"realm":realm,"phrase":text,"actual":result})
        unknown = matchers["tw"].match("紫晶戒指、附帶等級20的未知技能")
        assert unknown["needs_confirmation"] and not unknown["granted_skills"]
        assert "未知技能" in unknown["leftover"]
        durations = []
        for _ in range(20):
            for realm, text, *_ in CASES:
                t0 = perf_counter()
                matchers[realm].match(text)
                durations.append((perf_counter()-t0)*1000)
        report = {"cases":logged,"unknown":unknown,"host_ms":{
            "two_realms_cold_init": round(start_ms,2), "runs": len(durations),
            "warm_median": round(median(durations),2),
            "warm_p95": round(quantiles(durations,n=20)[18],2)}}
        print(json.dumps(report,ensure_ascii=False,indent=2))
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    main(Path(sys.argv[1]))
