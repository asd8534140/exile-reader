"""Verify a deferred attribute sum keeps its threshold, candidates and original phrase."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "黑曜護身符、力敏智合計至少116、生命70以上、未腐化", "min", 116),
        ("en", "Onyx Amulet; sum of strength, dexterity and intelligence 140 or less; required level 80 or less", "max", 140),
        ("tw", "紫晶戒指、三項屬性總和等於82、混抗20%以上", "exact", 82),
        ("tw", "紫晶戒指、力敏智總和至少100以下", None, None),
        ("tw", "紫晶戒指、力敏智合計至少90.5", None, None),
    )
    matches = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for realm, phrase, operator, value in cases:
            result = preview(matches[realm], phrase)
            assert result["phrase"] == phrase and result["trade_json"] is None and not result["live_query"], result
            parsed = result["parsed"]
            assert parsed["needs_confirmation"]
            (group,) = parsed["unresolved_groups"]
            assert group["text"] in phrase
            assert (group.get("operator"), group.get("value")) == (operator, value), group
            assert {c["official_id"] for c in group["component_candidates"]} == {
                "pseudo.pseudo_total_strength", "pseudo.pseudo_total_dexterity", "pseudo.pseudo_total_intelligence",
            }
            assert all(c["wording"] and c["weight"] == 1 for c in group["component_candidates"])
            if "生命" in phrase:
                assert any(c["concept"] == "maximum_life" and c["value"] == 70 for c in parsed["conditions"])
            outputs.append({k: result[k] for k in ("realm", "phrase", "parsed", "trade_json", "live_query")})
        return outputs
    finally:
        for matcher in matches.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
