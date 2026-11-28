"""Exercise comparison scope and the known roll bounds of reviewed variants."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def main(database):
    cases = (
        ("tw", "風暴籠罩、穢生、感電效果至少31%、最多43%感電效果、未複製",
         "explicit.stat_2527686725", {"min": 31, "max": 43}, ("mirrored", "false")),
        ("en", "Ancestral Vision; Foulborn; spell suppression at most 9%; uncorrupted",
         "explicit.stat_3680664274", {"max": 9}, ("corrupted", "false")),
        ("tw", "先祖預視、穢生、額外阻止壓抑傷害5%以下、未腐化",
         "explicit.stat_4116705863", {"max": 5}, ("corrupted", "false")),
        ("tw", "風暴籠罩、穢生、感電效果至少42%、感電效果最多39%", "互相衝突", None, None),
        ("tw", "先祖預視、穢生、額外阻止壓抑傷害3.5%", "整數百分點", None, None),
        ("tw", "風暴籠罩、穢生、感電效果至少38%以下", "待確認", None, None),
        ("tw", "先祖預視、穢生、法壓最多4%", "5–10 範圍", None, None),
        ("en", "Stormshroud; not Foulborn; shock effect at most 40%", "待確認", None, None),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    try:
        outputs = []
        for realm, phrase, expected, bounds, flag in cases:
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"], result
            draft = result["trade_json"]
            if bounds is None:
                assert draft is None and any(expected in reason for reason in result["reasons"]), result
            else:
                assert draft is not None, result
                query = draft["query"]
                assert query["stats"][0]["filters"] == [
                    {"id": expected, "value": bounds, "disabled": False},
                ]
                assert query["filters"]["misc_filters"]["filters"] == {
                    "mutated": {"option": "true"},
                    flag[0]: {"option": flag[1]},
                }
                assert all(v["stat_id"] == expected for v in result["foulborn_variants"])
            outputs.append({k: result[k] for k in (
                "realm", "phrase", "trade_json", "reasons", "live_query", "foulborn_variants",
            )})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(main(Path(sys.argv[1])), ensure_ascii=False, indent=2))
