"""Probe recall, typing, expansion and conservative composition separately."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from verify_semantic_plan import evaluate


def verify(database):
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        planners = {realm: SemanticPlanner(matcher) for realm, matcher in matchers.items()}
        probes = (
            ("en", "Bone Rin", "base:Bone Ring:Bone Ring"),
            ("en", "life regenerat", "explicit.stat_3325883026"),
            ("en", "increased maximum lif", "explicit.stat_983749596"),
            ("tw", "全部最大元素抗", "explicit.stat_1978899297"),
            ("tw", "流順之", "explicit.stat_1085545682"),
            ("tw", "三抗", "concept:all_resistance_ambiguous"),
        )
        recall = []
        for realm, phrase, expected in probes:
            ranked = planners[realm].index.recall(phrase)
            ids = [result["entity"]["id"] for result in ranked]
            assert expected in ids and all(result["recall_only"] for result in ranked)
            recall.append({"realm": realm, "phrase": phrase, "expected": expected, "rank": ids.index(expected) + 1})
        tw = planners["tw"]
        triple = tw.plan("紫晶戒指三抗至少百分之42")
        assert not triple["preview"]["trade_json"] and triple["conditionGraph"]["operator"] == "AND"
        entity = triple["clarifications"][0]["candidates"][0]["entity"]
        assert entity["id"] == "concept:all_resistance_ambiguous" and len(entity["expandsTo"]) >= 4
        no_expand = SemanticPlanner(matchers["tw"], expand=False)
        assert not any(x["entity"]["expandsTo"] for x in no_expand.index.recall("三抗"))
        invalid = "紫晶戒指生命至少55%"
        strict = tw.segment(invalid)[1]
        untyped = SemanticPlanner(matchers["tw"], types=False).segment(invalid)[1]
        assert not strict and untyped and not tw.plan(invalid)["preview"]["trade_json"]
        combined = (
            ("tw", "術士長靴火抗至少百分之31生命至少52", "AND", True),
            ("tw", "暮光法衣 顯性詞綴：區域能量護盾至少82% 六連", "AND", True),
            ("tw", "鞋子火抗至少32%且", "AND", False),
            ("en", "Spine Bow 4L or total dps at least 435", "OR", False),
            ("en", "Bone Ring life at least 51 without fire resistance", "UNRESOLVED", False),
        )
        for realm, phrase, operator, ready in combined:
            plan = planners[realm].plan(phrase)
            assert bool(plan["preview"]["trade_json"]) == ready and plan["conditionGraph"]["operator"] == operator
            assert all(phrase[node["start"]:node["end"]] == node["raw"] for node in plan["nodes"])
        return {"retrieval": recall, "wrong_unit_complete_split_with_types": strict,
                "wrong_unit_complete_split_without_types": untyped, "ambiguity_expansions": entity["expandsTo"],
                "combined": combined}
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    database = Path(sys.argv[1])
    report = {"full": evaluate(database, "layered"), "layer_probes": verify(database), "ablations": {}}
    for switch in ("aliases", "types", "expand"):
        metrics = evaluate(database, "layered", **{switch: False})
        report["ablations"][switch] = {key: metrics[key] for key in (
            "segments_exact", "slot_micro_f1", "complete_correct", "wrong_ready", "correct_reject", "warm_p95_ms"
        )}
    print(json.dumps(report, ensure_ascii=False, indent=2))
