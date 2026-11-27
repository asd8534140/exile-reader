#!/usr/bin/env python3
"""Build an offline trade request preview for reviewed scalar equipment conditions."""
import argparse
import json
import math
from pathlib import Path

from match import CompositeMatcher
from trade_identity import parse_trade_identity
from trade_item_bounds import parse_item_bounds

# Only these single-field semantics were reviewed for this preview.
REVIEWED = {
    "maximum_life": "pseudo.pseudo_total_life",
    "fire_resistance": "pseudo.pseudo_total_fire_resistance",
    "cold_resistance": "pseudo.pseudo_total_cold_resistance",
    "lightning_resistance": "pseudo.pseudo_total_lightning_resistance",
    "chaos_resistance": "pseudo.pseudo_total_chaos_resistance",
    "elemental_resistance_total": "pseudo.pseudo_total_elemental_resistance",
    "spell_suppression": "explicit.stat_3680664274",
    "movement_speed": "explicit.stat_2250533757",
    "attack_speed": "explicit.stat_681332047",
    "explicit_local_weapon_physical": "explicit.stat_1509134228",
    "explicit_global_physical": "explicit.stat_1310194496",
}
UNREVIEWED_FIELDS = {
    "source_conditions": "詞綴來源限制尚未驗證",
    "granted_skills": "授予技能條件尚未驗證",
    "socketed_supports": "輔助技能條件尚未驗證",
    "unresolved_groups": "複合條件作用範圍待確認",
}


def finite_number(value):
    return type(value) is int or (type(value) is float and math.isfinite(value))


def scalar_bounds(condition):
    operator = condition["operator"]
    value = condition.get("value")
    if not finite_number(value):
        return None
    if operator in ("min", "max"):
        return {operator: value}
    if operator == "exact":
        return {"min": value, "max": value}
    upper = condition.get("upper")
    if operator == "range" and finite_number(upper) and value <= upper:
        return {"min": value, "max": upper}
    return None


def intersect(filters, bounds):
    for key, value in bounds.items():
        pick = max if key == "min" else min
        filters[key] = pick(value, filters.get(key, value))
    return "min" not in filters or "max" not in filters or filters["min"] <= filters["max"]


def preview(matcher, phrase):
    db, realm = matcher.affixes.db, matcher.affixes.realm
    remainder, item_bounds, reasons = parse_item_bounds(phrase, db, realm)
    remainder, names, corruption, identity_reasons = parse_trade_identity(remainder, db, realm)
    reasons.extend(identity_reasons)
    parsed = matcher.match(remainder)
    if not remainder.strip() and names:
        parsed.update(reasons=[], needs_confirmation=False)
    reasons.extend(parsed["reasons"])
    if parsed["needs_confirmation"] or parsed["leftover"]:
        reasons.append("原句含有待確認條件")
    if parsed["intent"] != "search":
        reasons.append("目前僅支援裝備搜尋意圖")
    reasons.extend(message for field, message in UNREVIEWED_FIELDS.items() if parsed[field])
    query = {"status": {"option": "online"}, "filters": {}}

    categories = parsed["item_categories"]
    if names:
        if categories or parsed["base"]:
            reasons.append("傳奇名稱與另外指定的基底或類別需核對")
        elif not identity_reasons:
            query["name"], query["type"] = names[0]["name"], names[0]["base"]
    elif len(categories) == 1 and not parsed["base"]:
        entry = db.execute(
            "SELECT data FROM trade_filters WHERE realm=? AND section='type_filters' AND id='category'",
            (realm,),
        ).fetchone()
        category = categories[0]["id"]
        options = json.loads(entry[0])["option"]["options"] if entry else []
        if any(option["id"] == category for option in options):
            query["filters"]["type_filters"] = {"filters": {"category": {"option": category}}}
        else:
            reasons.append("該類別未見於目標服官方快照")
    elif categories:
        reasons.append("裝備類別與基底或其他類別的組合待確認")
    elif not parsed["base"]:
        reasons.append("請指定裝備基底或類別")

    if parsed["base"] and not names:
        base_types = db.execute(
            "SELECT DISTINCT base,discriminator FROM items WHERE realm=? AND kind='base' AND name=?",
            (realm, parsed["base"]),
        ).fetchall()
        if len(base_types) == 1 and not base_types[0]["discriminator"]:
            query["type"] = base_types[0]["base"]
        else:
            reasons.append("該基底在目標服的正式型別或版本待確認")

    for option in item_bounds:
        fields = query["filters"].setdefault(option["section"], {"filters": {}})["filters"]
        if not intersect(fields.setdefault(option["field"], {}), option["bounds"]):
            reasons.append(f"「{option['term']}」的上下限互相衝突")
    if corruption:
        fields = query["filters"].setdefault("misc_filters", {"filters": {}})["filters"]
        fields["corrupted"] = {"option": corruption[0]["option"]}

    bounds_by_id = {}
    for condition in parsed["conditions"]:
        term = condition["term"]
        stat_id = REVIEWED.get(condition["concept"])
        if not stat_id or condition["official_ids"] != [stat_id] or condition["choices"] or "tier" in condition:
            reasons.append(f"「{term}」未驗證為單一交易條件")
            continue
        if not db.execute("SELECT 1 FROM stats WHERE realm=? AND id=?", (realm, stat_id)).fetchone():
            reasons.append(f"「{term}」的 ID 未見於目標服官方快照")
            continue
        bounds = scalar_bounds(condition)
        if bounds is None:
            reasons.append(f"「{term}」的比較或數值尚無等價轉換")
            continue
        if not intersect(bounds_by_id.setdefault(stat_id, {}), bounds):
            reasons.append(f"「{term}」的上下限互相衝突")

    if not bounds_by_id and not item_bounds and not names and not corruption:
        reasons.append("原句未提供已驗證的詞綴或物品條件")
    query["stats"] = [{"type": "and", "filters": [
        {"id": stat_id, "value": bounds, "disabled": False}
        for stat_id, bounds in sorted(bounds_by_id.items())
    ]}]
    return {
        "phrase": phrase,
        "realm": realm,
        "parsed": parsed,
        "item_bounds": item_bounds,
        "unique_candidates": names,
        "corruption": corruption,
        "reasons": list(dict.fromkeys(reasons)),
        "trade_json": None if reasons else {"query": query, "sort": {"price": "asc"}},
        "live_query": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("database", type=Path)
    parser.add_argument("phrase")
    parser.add_argument("--realm", choices=("tw", "en"), default="tw")
    args = parser.parse_args()
    matcher = CompositeMatcher(args.database, args.realm)
    try:
        print(json.dumps(preview(matcher, args.phrase), ensure_ascii=False, indent=2))
    finally:
        matcher.affixes.db.close()


if __name__ == "__main__":
    main()
