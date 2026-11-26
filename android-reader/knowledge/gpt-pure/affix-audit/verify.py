#!/usr/bin/env python3
"""Check compositional affix semantics and measure local reference latency."""
import argparse
import json
from pathlib import Path
import statistics
from time import perf_counter

from semantic import Matcher


def fields(result):
    return {row["concept"]:(row["operator"],row.get("value"),row.get("upper"))
            for row in result["conditions"]}


def main():
    cli=argparse.ArgumentParser(description=__doc__)
    cli.add_argument("db",type=Path)
    args=cli.parse_args()
    start=perf_counter()
    tw=Matcher(args.db,"tw")
    load=(perf_counter()-start)*1000
    en=Matcher(args.db,"en")
    results=[]
    for matcher,phrase,base,expected,confirm in [
        (tw,"幫我找最小耐力球 70生命以上 39全抗性的紫晶戒指","紫晶戒指",
         {"minimum_endurance":("present",None,None),"maximum_life":("min",70,None),
          "all_resistance_ambiguous":("min",39,None)},True),
        (tw,"紫晶戒指 生命不低於83 51三抗總和 紅球下限+1","紫晶戒指",
         {"minimum_endurance":("min",1,None),"maximum_life":("min",83,None),
          "elemental_resistance_total":("min",51,None)},False),
        (tw,"混抗最多30 的紫晶戒指","紫晶戒指",{"chaos_resistance":("max",30,None)},False),
        (tw,"紫晶戒指 >=39火冰電合計 生命70至100","紫晶戒指",
         {"elemental_resistance_total":("min",39,None),"maximum_life":("range",70,100)},False),
        (tw,"顯性全元素抗性12至16 三相戒指","三相戒指",
         {"explicit_all_elemental_resistance":("range",12,16)},False),
        (tw,"三相戒指 固定全部元素抗性8至10","三相戒指",
         {"implicit_all_elemental_resistance":("range",8,10)},False),
        (tw,"紫晶戒指 生命>70 每種元素抗性>=13","紫晶戒指",
         {"maximum_life":("gt",70,None),"elemental_resistance_each":("min",13,None)},False),
        (tw,"暮光法衣 15.5法壓","暮光法衣",
         {"spell_suppression":("min",15.5,None)},False),
        (tw,"紫晶戒指 能洗T1生命","紫晶戒指",{"explicit_flat_life":("present",None,None)},True),
        (tw,"紫晶戒指 空一後上工藝","紫晶戒指",{"open_suffix":("min",1,None)},False),
        (tw,"破裂紫晶戒指 70生命","紫晶戒指",{"maximum_life":("min",70,None)},True),
        (en,"Amethyst Ring with 90 life and 52 total elemental resistance","Amethyst Ring",
         {"maximum_life":("min",90,None),"elemental_resistance_total":("min",52,None)},False),
        (tw,"紫晶戒指 神奇音速9","紫晶戒指",{},True),
    ]:
        actual=matcher.match(phrase)
        assert actual["base"]==base and fields(actual)==expected and actual["needs_confirmation"]==confirm,(phrase,actual)
        if "T1" in phrase:
            assert actual["intent"]=="craft" and actual["conditions"][0]["tier"]==1
            assert actual["conditions"][0]["availability"]=="unverified"
        results.append({"phrase":phrase,"actual":actual})
    exact=tw.exact("+#% 全部元素抗性")
    assert "explicit.stat_2901986750" in exact["official_ids"]
    assert "implicit.stat_2901986750" in exact["official_ids"]
    assert exact["needs_confirmation"]
    desc=tw.describe("explicit.stat_3706959521","Amethyst Ring")
    assert {word["realm"] for word in desc["official_wordings"]}=={"tw","en"}
    assert any(record["affix_group"]=="MinimumEnduranceCharges" and record["side"]=="Suffix"
               for record in desc["raw_pool_evidence"])
    assert desc["base_tier_status"]=="unverified"
    unknown=tw.match("紫晶戒指 70糯米星形")
    assert unknown["needs_confirmation"] and all(x["concept"]!="maximum_life" for x in unknown["conditions"])
    durations=[]
    for _ in range(20):
        for result in results:
            mark=perf_counter()
            tw.match(result["phrase"])
            durations.append((perf_counter()-mark)*1000)
    print(json.dumps({"cases":results,"exact_lookup":exact,"reverse_endurance":desc,
         "timing":{"cold_load_ms":round(load,2),"queries":len(durations),
                   "warm_median_ms":round(statistics.median(durations),2),
                   "warm_p95_ms":round(statistics.quantiles(durations,n=20)[18],2)}},
         ensure_ascii=False,indent=2))


if __name__=="__main__":
    main()
