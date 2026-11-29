"""Ensure absent search scope stays absent and unknown conditions stay blocking."""
import json
from pathlib import Path
import sqlite3
import sys

from match import CompositeMatcher
from semantic_plan import SemanticPlanner
from trade_preview import preview

PREFIX = "pseudo.pseudo_number_of_empty_prefix_mods"
SUFFIX = "pseudo.pseudo_number_of_empty_suffix_mods"
FIRE = "pseudo.pseudo_total_fire_resistance"

POSITIVE = (
    ("tw", "火抗至少27%", {}, {FIRE: {"min": 27}}),
    ("tw", "空一後", {}, {SUFFIX: {"min": 1}}),
    ("tw", "空一前、空後綴至少2", {}, {PREFIX: {"min": 1}, SUFFIX: {"min": 2}}),
    ("tw", "Spine Bow", {"type": "脊弓"}, {}),
    ("tw", "頭盔", {"category": "armour.helmet"}, {}),
    ("en", "open suffix", {}, {SUFFIX: {"min": 1}}),
    ("en", "Harbinger Bow", {"type": "Harbinger Bow"}, {}),
    ("en", "shield", {"category": "armour.shield"}, {}),
)
NEGATIVE = (
    ("tw", "", "blank"),
    ("tw", " 、； ", "punctuation only"),
    ("tw", "神秘效果", "unknown only"),
    ("tw", "火抗至少27%、神秘效果", "unknown condition with supported stat"),
    ("tw", "脊弓 神秘效果", "unknown condition with supported base"),
    ("tw", "頭盔 神秘效果", "unknown condition with supported category"),
    ("tw", "三抗至少30%", "ambiguous aggregation"),
    ("tw", "ring", "category and base collision"),
    ("tw", "空前綴至少4", "unverified vacancy threshold"),
    ("tw", "空前綴等於0", "unverified zero vacancy"),
    ("tw", "魔血、空一前", "explicit unique with vacancy"),
    ("tw", "翠綠珠寶、空一後", "unsupported explicit jewellery exception"),
    ("tw", "火抗至少50%、火抗最多30%", "contradictory stat"),
    ("tw", "生命至少80%", "invalid unit"),
    ("tw", "未腐化、已腐化、生命80以上", "contradictory item state"),
    ("tw", "未腐化", "state only, outside the change"),
    ("tw", "物等80以上", "panel only, outside the change"),
    ("tw", "直購價 2D以下", "price only, outside the change"),
    ("en", "life at least 70 or fire resistance at least 30%", "unverified OR"),
    ("en", "fire resistance at least 30% without life", "unverified exclusion"),
    ("en", "boots and helmet", "conflicting categories"),
    ("en", "boots life at least 70 and", "dangling operator"),
)


def verify(database):
    records = []
    for realm in ("tw", "en"):
        matcher = CompositeMatcher(database, realm)
        db = matcher.affixes.db
        try:
            planner = SemanticPlanner(matcher)
            for locale, raw, identity, values in POSITIVE:
                if locale != realm:
                    continue
                plan = planner.plan(raw)
                result = plan["preview"]
                assert result["trade_json"], plan
                query = result["trade_json"]["query"]
                category = query["filters"].get("type_filters", {}).get("filters", {})
                assert category == ({"category": {"option": identity["category"]}} if "category" in identity else {}), plan
                assert "name" not in query and query.get("type") == identity.get("type"), plan
                assert {row["id"]: row["value"] for g in query["stats"] for row in g["filters"]} == values, plan
                assert not result["live_query"]
                records.append({"realm": realm, "raw": raw, "expected": "preview", "actual": result["trade_json"]})
            for locale, raw, case in NEGATIVE:
                if locale != realm:
                    continue
                result = planner.plan(raw)["preview"]
                assert not result["live_query"] and result["trade_json"] is None, result
                records.append({"realm": realm, "raw": raw, "expected": "blocked", "case": case,
                                "actual": result["trade_json"], "reasons": result["reasons"]})
            with sqlite3.connect(":memory:") as isolated:
                db.backup(isolated)
                isolated.row_factory = sqlite3.Row
                isolated.execute("DELETE FROM stats WHERE realm=? AND id=?", (realm, FIRE))
                matcher.affixes.db = isolated
                try:
                    result = preview(matcher, "火抗至少27%" if realm == "tw" else "fire resistance >= 27%")
                    assert result["trade_json"] is None and any("ID 未見" in r for r in result["reasons"]), result
                    records.append({"realm": realm, "case": "required official ID missing in isolated snapshot",
                                    "actual": result["trade_json"], "reasons": result["reasons"]})
                finally:
                    matcher.affixes.db = db
        finally:
            db.close()
    return records


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
