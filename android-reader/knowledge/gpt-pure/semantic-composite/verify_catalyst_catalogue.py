"""Exercise reviewed catalyst names for both trade realms."""
import json
from pathlib import Path
import sys

from match import CompositeMatcher
from trade_preview import preview


def verify(database):
    catalogue = (
        ("elemental", "洶湧的催化劑品質", "turbulent catalyst quality"),
        ("caster", "充能的催化劑品質", "imbued catalyst quality"),
        ("attack", "研磨的催化劑品質", "abrasive catalyst quality"),
        ("defense", "冶鍊的催化劑品質", "tempering catalyst quality"),
        ("resource", "富饒的催化劑品質", "fertile catalyst quality"),
        ("physical_chaos", "毒性催化劑品質", "noxious catalyst quality"),
        ("speed", "加速催化劑品質", "accelerating catalyst quality"),
        ("critical", "易變催化劑品質", "unstable catalyst quality"),
    )
    matchers = {realm: CompositeMatcher(database, realm) for realm in ("tw", "en")}
    outputs = []
    try:
        for index, (key, tw, en) in enumerate(catalogue, start=1):
            for realm, phrase in (
                ("tw", f"紫晶戒指、{tw}至少{10 + index}%、混抗至少21%"),
                ("en", f"Onyx Amulet; {en} at least {10 + index}%; life at least 62"),
            ):
                wanted = f"pseudo.pseudo_jewellery_{key}_quality"
                result = preview(matchers[realm], phrase)
                assert result["trade_json"] is not None and not result["live_query"], result
                query = result["trade_json"]["query"]
                stats = {s["id"]: s["value"] for s in query["stats"][0]["filters"]}
                additional = "chaos_resistance" if realm == "tw" else "life"
                assert stats == {wanted: {"min": 10 + index},
                                 f"pseudo.pseudo_total_{additional}": {"min": 21 if realm == "tw" else 62}}
                outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        for realm, phrase, reason in (
            ("tw", "紫晶戒指、毒性催化劑品質至少18%、加速催化劑品質至少12%", "兩種"),
            ("tw", "紫晶戒指、玷汙催化劑品質至少16%", "待確認"),
            ("en", "Spine Bow; abrasive catalyst quality at least 10%", "戒指、項鍊或腰帶"),
            ("en", "Onyx Amulet; fertile catalyst quality at least 25%", "1–20"),
            ("tw", "紫晶戒指、易變催化劑品質至少10%、易變催化劑品質8%以下", "正下限"),
        ):
            result = preview(matchers[realm], phrase)
            assert result["phrase"] == phrase and not result["live_query"]
            assert result["trade_json"] is None and any(reason in r for r in result["reasons"]), result
            outputs.append({k: result[k] for k in ("realm", "phrase", "trade_json", "reasons", "live_query")})
        return outputs
    finally:
        for matcher in matchers.values():
            matcher.affixes.db.close()


if __name__ == "__main__":
    print(json.dumps(verify(Path(sys.argv[1])), ensure_ascii=False, indent=2))
