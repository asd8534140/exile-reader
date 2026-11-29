#!/usr/bin/env python3
"""Build an offline trade request preview for reviewed scalar equipment conditions."""
import argparse
import json
import math
from pathlib import Path

from match import CompositeMatcher
from trade_attribute_sum import ATTRIBUTE_LIST, parse_attribute_sums
from trade_drop_tier import drop_tier_evidence
from trade_generation import generation_evidence, socket_generation_evidence
from trade_foulborn_variants import parse_foulborn_aliases, resolve_foulborn_variants, variant_reasons
from trade_identity import parse_trade_identity, supports_item_option, unique_build_context, unique_usage_context
from trade_influence import parse_influence_candidates
from trade_item_bounds import ITEM_QUALITY, SOCKET_COUNT, UNIDENTIFIED_TIER, parse_item_bounds, segment_equipment_bounds
from trade_price import FIELD as PRICE_FIELD, SECTION as PRICE_SECTION, parse_trade_prices
from trade_stat_sources import LOCAL_ENERGY_SHIELD, LOCAL_WEAPON_CRIT, MANA_CRAFT_STATS, parse_sourced_stats

# Only these single-field semantics were reviewed for this preview.
REVIEWED = {
    "maximum_life": "pseudo.pseudo_total_life",
    "strength": "pseudo.pseudo_total_strength",
    "dexterity": "pseudo.pseudo_total_dexterity",
    "intelligence": "pseudo.pseudo_total_intelligence",
    "open_prefix": "pseudo.pseudo_number_of_empty_prefix_mods",
    "open_suffix": "pseudo.pseudo_number_of_empty_suffix_mods",
    "attribute_catalyst_quality": "pseudo.pseudo_jewellery_attribute_quality",
    "resistance_catalyst_quality": "pseudo.pseudo_jewellery_resistance_quality",
    "elemental_catalyst_quality": "pseudo.pseudo_jewellery_elemental_quality",
    "caster_catalyst_quality": "pseudo.pseudo_jewellery_caster_quality",
    "attack_catalyst_quality": "pseudo.pseudo_jewellery_attack_quality",
    "defense_catalyst_quality": "pseudo.pseudo_jewellery_defense_quality",
    "resource_catalyst_quality": "pseudo.pseudo_jewellery_resource_quality",
    "physical_chaos_catalyst_quality": "pseudo.pseudo_jewellery_physical_chaos_quality",
    "speed_catalyst_quality": "pseudo.pseudo_jewellery_speed_quality",
    "critical_catalyst_quality": "pseudo.pseudo_jewellery_critical_quality",
    "prefix_catalyst_quality": "pseudo.pseudo_jewellery_prefix_quality",
    "suffix_catalyst_quality": "pseudo.pseudo_jewellery_suffix_quality",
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
    "avoid_elemental_ailments": "explicit.stat_3005472710",
    "avoid_bleeding": "explicit.stat_1618589784",
    "avoid_poisoned": "explicit.stat_4053951709",
    "avoid_ignited": "explicit.stat_1783006896",
    "avoid_shocked": "explicit.stat_1871765599",
}
ELEMENTAL_STAT_IDS = tuple(REVIEWED[key] for key in (
    "fire_resistance", "cold_resistance", "lightning_resistance",
))
REQUIRED_EACH = {
    "elemental_resistance_each": (ELEMENTAL_STAT_IDS, "每種元素抗性的條件未排除缺少該抗性的物品，待核對市集行為"),
    "attributes_each": (tuple(REVIEWED[key] for key in ("strength", "dexterity", "intelligence")),
                        "每項能力的條件未排除缺少該項數值的物品，待核對市集行為"),
}
UNREVIEWED_FIELDS = {
    "source_conditions": "詞綴來源限制尚未驗證",
    "granted_skills": "授予技能條件尚未驗證",
    "socketed_supports": "輔助技能條件尚未驗證",
    "unresolved_groups": "複合條件作用範圍待確認",
}
ELDRITCH_FIELDS = {"searing_item", "tangled_item"}
ELDRITCH_CATEGORIES = {"armour.chest", "armour.boots", "armour.gloves", "armour.helmet"}
ELDRITCH_BASE_TAGS = {"body_armour", "boots", "gloves", "helmet"}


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


def equipment_category(db, realm, query):
    category = query["filters"].get("type_filters", {}).get("filters", {}).get("category")
    if category:
        return category["option"].split(".", 1)[0]
    base = query.get("type")
    if base:
        rows = db.execute(
            "SELECT DISTINCT category FROM items WHERE realm=? AND kind='base' AND base=?",
            (realm, base),
        ).fetchall()
        if len(rows) == 1:
            return rows[0][0]
    return None


def equipment_scope_verified(db, realm, base, categories, allowed_categories, allowed_tags):
    if base:
        tag_table = db.execute(
            "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_verified_base_tags'"
        ).fetchone()
        if not tag_table:
            return False
        row = db.execute(
            "SELECT tags FROM affix_verified_base_tags WHERE (CASE ? WHEN 'tw' THEN base_tw ELSE base_en END)=?",
            (realm, base),
        ).fetchone()
        return bool(row and allowed_tags.intersection(json.loads(row[0])))
    return len(categories) == 1 and categories[0]["id"] in allowed_categories


def base_trade_type(db, realm, name):
    rows = db.execute(
        "SELECT DISTINCT base,discriminator FROM items WHERE realm=? AND kind='base' AND name=?",
        (realm, name),
    ).fetchall()
    if len(rows) == 1 and not rows[0]["discriminator"]:
        return rows[0]["base"]
    return None


def preview(matcher, phrase):
    db, realm = matcher.affixes.db, matcher.affixes.realm
    clauses = segment_equipment_bounds(matcher.trade_clause_text(phrase, (ATTRIBUTE_LIST,)), matcher)
    remainder, item_bounds, reasons = parse_item_bounds(clauses, db, realm)
    remainder, prices, price_reasons = parse_trade_prices(remainder, db, realm)
    reasons.extend(price_reasons)
    remainder, names, item_options, identity_reasons = parse_trade_identity(remainder, db, realm)
    if tier := next((o for o in item_bounds if o["field"] == UNIDENTIFIED_TIER), None):
        states = {o["option"] for o in item_options if o["field"] == "identified"}
        if "true" in states:
            reasons.append("已鑑定與未鑑定階級互相衝突")
        elif not states:
            if supports_item_option(db, realm, "misc_filters", "identified", "false"):
                item_options.append({"term": tier["term"], "section": "misc_filters",
                                     "field": "identified", "option": "false"})
            else:
                reasons.append("缺少已核對的未鑑定選項")
    reasons.extend(identity_reasons)
    remainder, foulborn_aliases = parse_foulborn_aliases(remainder, db, realm, names, item_options)
    remainder, sourced_stats, stat_source_reasons = parse_sourced_stats(remainder, matcher.affixes)
    reasons.extend(stat_source_reasons)
    remainder, influences = parse_influence_candidates(remainder, db, realm)
    if influences:
        reasons.append("勢力狀態有官方 ID 候選，交易篩選的存在條件仍待核對")
    remainder, attribute_sums = parse_attribute_sums(remainder, db, realm)
    parsed = matcher.match(remainder)
    parsed["unresolved_groups"].extend(attribute_sums)
    parsed["conditions"].extend(foulborn_aliases)
    foulborn_variants = resolve_foulborn_variants(db, realm, names, item_options, parsed)
    if not remainder.strip() and names:
        parsed.update(reasons=[], needs_confirmation=False)
    if attribute_sums:
        parsed["needs_confirmation"] = True
        parsed["reasons"].append("三項屬性合計的官方加權欄位及計算尚未核對")
    reasons.extend(parsed["reasons"])
    reasons.extend(variant_reasons(foulborn_variants, parsed["conditions"]))
    if parsed["needs_confirmation"] or parsed["leftover"]:
        reasons.append("原句含有待確認條件")
    if parsed["intent"] != "search":
        reasons.append("目前僅支援裝備搜尋意圖")
    reasons.extend(message for field, message in UNREVIEWED_FIELDS.items() if parsed[field])
    query = {"status": {"option": "online"}, "filters": {}}
    if prices:
        currencies = {price["option"] for price in prices}
        if len(currencies) != 1:
            reasons.append("同一價格條件指定不同標價通貨")
        else:
            bounds = {}
            if all(intersect(bounds, price["bounds"]) for price in prices):
                query["filters"][PRICE_SECTION] = {"filters": {PRICE_FIELD: {"option": currencies.pop(), **bounds}}}
            else:
                reasons.append("標價上下限互相衝突")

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

    if parsed["base"] and not names:
        if base_type := base_trade_type(db, realm, parsed["base"]):
            query["type"] = base_type
        else:
            reasons.append("該基底在目標服的正式型別或版本待確認")

    has_item_identity = "type" in query or "type_filters" in query["filters"]
    rarity = next((o["option"] for o in item_options if o["field"] == "rarity"), None)
    has_open_slots = any(c["concept"] in ("open_prefix", "open_suffix") for c in parsed["conditions"])
    catalyst_types = {c["concept"] for c in parsed["conditions"] if c["domain"] == "jewellery_catalyst_quality"}
    if len(catalyst_types) > 1:
        reasons.append("同一件飾品的兩種催化品質類型互相衝突")
    local_sources = {stat_id for c in sourced_stats for stat_id in c["official_ids"]}
    item_category = equipment_category(db, realm, query) if (
        item_bounds or has_open_slots or catalyst_types
        or local_sources.intersection({LOCAL_WEAPON_CRIT, LOCAL_ENERGY_SHIELD})
    ) else None
    for option in item_bounds:
        scope = {
            "weapon_filters": ({"weapon"}, "武器"),
            "armour_filters": ({"armour"}, "防具"),
            "req_filters": ({"weapon", "armour", "accessory"}, "武器、防具或飾品"),
        }.get(option["section"])
        if option["field"] == ITEM_QUALITY:
            scope = ({"weapon", "armour"}, "武器或防具")
        if option["field"] == UNIDENTIFIED_TIER:
            scope = ({"weapon", "armour", "accessory"}, "武器、防具或飾品")
        if option["field"] == SOCKET_COUNT:
            scope = ({"weapon", "armour", "accessory"}, "武器、防具或飾品")
        if option["field"] == "block" and not equipment_scope_verified(
            db, realm, parsed["base"], categories, {"armour.shield"}, {"shield"}
        ):
            reasons.append(f"「{option['term']}」需要可核對的盾牌類別")
            continue
        if scope:
            allowed_categories, label = scope
            if item_category not in allowed_categories:
                reasons.append(f"「{option['term']}」需要可核對的{label}基底或類別")
                continue
        fields = query["filters"].setdefault(option["section"], {"filters": {}})["filters"]
        if not intersect(fields.setdefault(option["field"], {}), option["bounds"]):
            reasons.append(f"「{option['term']}」的上下限互相衝突")
    socket_filters = query["filters"].get("socket_filters", {}).get("filters", {})
    if socket_filters.get("links", {}).get("min", 0) > socket_filters.get(SOCKET_COUNT, {}).get("max", 6):
        reasons.append("連線下限超過總插槽上限")
    if any(option.get("all_white") for option in item_bounds):
        sockets = socket_filters.get(SOCKET_COUNT, {})
        if sockets.get("min") is not None and sockets["min"] == sockets.get("max"):
            sockets["w"] = sockets["min"]
        else:
            reasons.append("全白洞需有可核對的確切總插槽數")
    for option in item_options:
        fields = query["filters"].setdefault(option["section"], {"filters": {}})["filters"]
        fields[option["field"]] = {"option": option["option"]}
    if any(o["field"] in ELDRITCH_FIELDS and o["option"] == "true" for o in item_options):
        if names or not equipment_scope_verified(
            db, realm, parsed["base"], categories, ELDRITCH_CATEGORIES, ELDRITCH_BASE_TAGS
        ):
            reasons.append("異能固定詞綴需要已核對的胸甲、鞋子、手套或頭盔範圍")

    bounds_by_id = {}
    for condition in [*parsed["conditions"], *sourced_stats]:
        term = condition["term"]
        stat_id = condition.get("trade_stat_id") or REVIEWED.get(condition["concept"])
        group = REQUIRED_EACH.get(condition["concept"])
        if condition.get("trade_stat_id"):
            ids = (condition["trade_stat_id"],)
        elif "source" in condition:
            ids = tuple(condition["official_ids"])
        else:
            ids = group[0] if group else (stat_id,) if stat_id else ()
        if not ids or tuple(condition["official_ids"]) != ids or condition["choices"] or "tier" in condition:
            reasons.append(f"「{term}」未驗證為可表達的交易條件")
            continue
        if any(not db.execute("SELECT 1 FROM stats WHERE realm=? AND id=?", (realm, key)).fetchone()
               for key in ids):
            reasons.append(f"「{term}」的 ID 未見於目標服官方快照")
            continue
        bounds = scalar_bounds(condition)
        if LOCAL_WEAPON_CRIT in ids and item_category != "weapon":
            reasons.append(f"「{term}」需要已核對的武器基底或類別")
            continue
        if LOCAL_ENERGY_SHIELD in ids and item_category != "armour":
            reasons.append(f"「{term}」需要已核對的防具基底或類別")
            continue
        if condition["concept"] == "mana_cost_bench" and (names or not equipment_scope_verified(
            db, realm, parsed["base"], categories, {"accessory.ring", "accessory.amulet"}, {"ring", "amulet"}
        )):
            reasons.append(f"「{term}」需要已核對的戒指或項鍊範圍")
            continue
        if condition["domain"] == "jewellery_catalyst_quality":
            if item_category != "accessory" or query.get("type") in {"Thief's Trinket", "盜賊飾品"}:
                reasons.append(f"「{term}」需要可核對的戒指、項鍊或腰帶範圍")
                continue
            if not bounds or "min" not in bounds or any(
                type(value) is not int or not 1 <= value <= 20 for value in bounds.values()
            ):
                reasons.append(f"「{term}」需確認催化品質在 1–20% 的正整數範圍及正下限")
                continue
        if condition["concept"] in ("open_prefix", "open_suffix"):
            if names or (rarity is not None and rarity != "rare") or (
                has_item_identity and item_category not in {"weapon", "armour", "accessory"}
            ):
                reasons.append(f"「{term}」與指定的稀有度或物品衝突，僅核對過武器、防具或飾品")
                continue
            if condition["operator"] == "present":
                bounds = {"min": 1}
            if not bounds or "min" not in bounds or any(
                type(value) is not int or not 1 <= value <= 3 for value in bounds.values()
            ):
                reasons.append(f"「{term}」需確認 1–3 格的正整數空位條件，或零空位的市集行為")
                continue
        if bounds is None:
            reasons.append(f"「{term}」的比較或數值尚無等價轉換")
            continue
        if group and bounds.get("min", 0) <= 0:
            reasons.append(group[1])
            continue
        if condition["concept"] == "attributes_each" and any(type(value) is not int for value in bounds.values()):
            reasons.append("各項能力的點數須為整數")
            continue
        for key in ids:
            if not intersect(bounds_by_id.setdefault(key, {}), bounds):
                reasons.append(f"「{term}」的上下限互相衝突")

    if any(o["field"] == "identified" and o["option"] == "false" for o in item_options):
        if names or bounds_by_id or any(o["section"] in ("weapon_filters", "armour_filters", "req_filters")
                                       for o in item_bounds):
            reasons.append("未鑑定裝備搭配傳奇名稱、詞綴或面板條件的市場行為待確認")
        if any(o["field"] == "crafted" for o in item_options):
            reasons.append("未鑑定與工藝狀態併用的市場行為待確認")
    if any(o["field"] == "crafted" and o["option"] == "false" for o in item_options) and any(
        stat_id.startswith("crafted.") for stat_id in bounds_by_id
    ):
        reasons.append("未工藝狀態與指定工藝詞綴互相衝突")
    if all(stat_id in bounds_by_id for stat_id in MANA_CRAFT_STATS):
        reasons.append("引導及非引導固定魔耗工藝屬同一互斥詞綴群")

    total = bounds_by_id.get(REVIEWED["elemental_resistance_total"], {})
    elemental = [bounds_by_id.get(key, {}) for key in ELEMENTAL_STAT_IDS]
    if "max" in total and all("min" in limits for limits in elemental):
        if sum(limits["min"] for limits in elemental) > total["max"]:
            reasons.append("三種抗性的個別下限合計高於總和上限")
    if "min" in total and all("max" in limits for limits in elemental):
        if sum(limits["max"] for limits in elemental) < total["min"]:
            reasons.append("三種抗性的個別上限合計低於總和下限")

    if any(key.startswith("fractured.") for key in bounds_by_id) and any(
        option["field"]=="fractured_item" and option["option"]=="false" for option in item_options
    ):
        reasons.append("指定破裂詞綴與未破裂物品互相衝突")
    if any(o["field"] == "synthesised_item" and o["option"] == "true" for o in item_options) and (
        any(o["field"] == "fractured_item" and o["option"] == "true" for o in item_options)
        or any(key.startswith("fractured.") for key in bounds_by_id)
    ):
        reasons.append("追憶與破裂同件裝備的組合需核對")
    if not bounds_by_id and not has_item_identity:
        if item_bounds or item_options or prices:
            reasons.append("僅指定面板、狀態或標價時，請指定裝備基底或類別")
        else:
            reasons.append("原句未提供已驗證的詞綴或物品條件")
    query["stats"] = [{"type": "and", "filters": [
        {"id": stat_id, "value": bounds, "disabled": False}
        for stat_id, bounds in sorted(bounds_by_id.items())
    ]}]
    context = unique_build_context(db, names[0]["name"], realm) if len(names)==1 else None
    candidate_names = {name["name"] for name in names}
    usage_context = (
        unique_usage_context(db, names[0]["name"], realm) if len(candidate_names) == 1 else None
    )
    if any(option["field"]=="mutated" for option in item_options) and not (context or {}).get("foulborn"):
        reasons.append("指定的傳奇尚無已核對的穢生版本資料")
    if any(option["field"] == "vestigial" for option in item_options):
        if len(names) != 1:
            reasons.append("殘存狀態需搭配一個已核對的正式傳奇名稱")
        if any(option["field"] == "mutated" and option["option"] == "true" for option in item_options):
            reasons.append("殘存與穢生同時指定的版本關係待確認")
    generation = [] if reasons else generation_evidence(
        matcher.affixes, realm, parsed["base"], bounds_by_id, query["filters"],
    )
    return {
        "phrase": phrase,
        "realm": realm,
        "parsed": parsed,
        "item_bounds": item_bounds,
        "unique_candidates": names,
        "unique_build_context": context,
        "unique_usage_context": usage_context,
        "foulborn_variants": foulborn_variants,
        "corruption": [{"term":opt["term"],"option":opt["option"]}
                       for opt in item_options if opt["field"]=="corrupted"],
        "item_options": item_options,
        "prices": prices,
        "sourced_stats": sourced_stats,
        "influence_candidates": influences,
        "generation_evidence": generation,
        "socket_generation_evidence": socket_generation_evidence(db, realm, query) if not reasons else None,
        "drop_tier_evidence": None if reasons else drop_tier_evidence(
            db, realm, parsed["base"], query["filters"]
        ),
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
