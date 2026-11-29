"""Check traceable socketed-support evidence without guessing a trade selector."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("en", "Woodsplitter; Socketed Gems are Supported by Level 18 Added Fire Damage Support; pdps at least 500",
         [18], {"axe_shaper"}, 75, [116, 126], 1),
        ("tw", "柴斧、插槽中的寶石被等級20的殘虐輔助、武器區域物理傷害至少140%",
         [20], {"axe_elder"}, 80, [127, 134], 1),
        ("en", "Spine Bow; Socketed Gems are Supported by Level 18 Added Fire Damage Support; pdps at least 500",
         [18], set(), 75, [116, 126], 1),
        ("en", "Spine Bow; Socketed Gems are Supported by Level 18 Faster Projectiles Support; pdps at least 500",
         [18], set(), 75, [116, 126], 1),
        ("en", "Woodsplitter; built-in Added Fire Damage Support", [16, 18, 20], {"axe_shaper"}, 68, [101, 115], 2),
        ("en", "Woodsplitter; Socketed Gems are Supported by Level 17 Added Fire Damage Support", [], set(), None, None, 1),
        ("en", "Woodsplitter; imbued with Added Fire Damage Support", [], set(), None, None, 1),
        ("tw", "插槽中的寶石被等級20的殘虐輔助", [20], set(), 80, [127, 134], 1),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        outputs = []
        for realm, phrase, levels, tags, ilvl, damage, group_count in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"] and result["trade_json"] is None, result
            support, = result["parsed"]["socketed_supports"]
            assert support["clause"] in phrase and len(support["source_candidates"]) == group_count
            pool = support.get("hybrid_pool_evidence", [])
            assert [row["support_level"] for row in pool] == levels
            assert {tag for row in pool for tag in row["matching_positive_spawn_tags"]} == tags
            if pool:
                assert pool[0]["item_level_min"] == ilvl and pool[0]["local_physical_damage_range"] == damage
                candidates = next(group["official_ids"] for group in support["source_candidates"]
                                  if group["scope"] == "socketed")
                assert pool[0]["stat_candidate"] in candidates and len(candidates) == 2
            if "Faster Projectiles" in phrase:
                assert not pool[0]["positive_spawn_tags"], pool
            outputs.append({"realm": realm, "phrase": phrase, "support": support,
                            "reasons": result["reasons"], "trade_json": None, "live_query": False})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
