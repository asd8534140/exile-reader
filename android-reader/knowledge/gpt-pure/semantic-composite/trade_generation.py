"""Attach existing natural generation evidence to a trade request, without changing filters."""
import json
import re


ALL_ATTRIBUTES = "explicit.stat_1379411836"
ALL_ATTRIBUTES_ROLL = re.compile(r"\+\((\d+)-(\d+)\) to all Attributes")
SOCKET_LIMIT_BY_CATEGORY = {
    "weapon.bow": 6, "armour.chest": 6, "armour.shield": 3,
    "armour.helmet": 4, "armour.gloves": 4, "armour.boots": 4,
}
SOCKET_LIMIT_BY_TAG = {
    "two_hand_weapon": 6, "body_armour": 6, "shield": 3,
    "helmet": 4, "gloves": 4, "boots": 4,
}
NATURAL_SOCKET_LEVELS = {1: 1, 2: 1, 3: 2, 4: 25, 5: 35, 6: 50}


def socket_generation_evidence(db, realm, query):
    """Describe ordinary generation bounds independently of the trade filters."""
    if "name" in query:
        return None
    filters = query["filters"]
    sockets = filters.get("socket_filters", {}).get("filters", {})
    minimum = max(sockets.get("sockets", {}).get("min", 0), sockets.get("links", {}).get("min", 0))
    if minimum not in NATURAL_SOCKET_LEVELS:
        return None
    category = filters.get("type_filters", {}).get("filters", {}).get("category", {}).get("option")
    limit = SOCKET_LIMIT_BY_CATEGORY.get(category)
    base = query.get("type")
    base_reference = None
    if base and db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_verified_base_tags'"
    ).fetchone():
        found = db.execute("""
            SELECT tags,reference FROM affix_verified_base_tags
            WHERE (CASE ? WHEN 'tw' THEN base_tw ELSE base_en END)=?
        """, (realm, base)).fetchone()
        if found:
            limits = {SOCKET_LIMIT_BY_TAG[tag] for tag in json.loads(found[0]) if tag in SOCKET_LIMIT_BY_TAG}
            if len(limits) == 1:
                limit, = limits
                base_reference = found[1]
    if limit is None:
        return None
    required_level = NATURAL_SOCKET_LEVELS[minimum]
    level_cap = filters.get("misc_filters", {}).get("filters", {}).get("ilvl", {}).get("max")
    return {
        "scope": "ordinary_socket_generation", "required_socket_count": minimum,
        "ordinary_class_limit": limit, "above_class_limit": minimum > limit,
        "ordinary_minimum_item_level": required_level if minimum <= limit else None,
        "requested_item_level_max": level_cap,
        "below_ordinary_level": minimum <= limit and level_cap is not None and level_cap < required_level,
        "base_reference": base_reference, "reference": "https://poedb.tw/us/Item_socket",
    }


def all_attribute_base_pool(db, base_en):
    """Join the locked pool to the existing verified tag set of an unmodified base."""
    if not db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='affix_verified_base_tags'"
    ).fetchone():
        return None
    base = db.execute(
        "SELECT tags,reference FROM affix_verified_base_tags WHERE base_en=?", (base_en,)
    ).fetchone()
    if base is None:
        return None
    tags = set(json.loads(base["tags"]))
    entries = []
    for row in db.execute("""
        SELECT id,side,item_level,ranges,spawn_tags,spawn_weights FROM affix_pool p
        WHERE source='ModExplicit' AND id GLOB 'AllAttributes[1-8]' AND EXISTS
              (SELECT 1 FROM json_each(p.verified_trade_ids) WHERE value=?)
        ORDER BY item_level
    """, (ALL_ATTRIBUTES,)):
        effects = json.loads(row["ranges"])
        if len(effects) != 1 or not (roll := ALL_ATTRIBUTES_ROLL.fullmatch(effects[0])):
            continue
        weighted_tags = zip(json.loads(row["spawn_tags"]), json.loads(row["spawn_weights"]), strict=True)
        matched = next(((tag, int(weight)) for tag, weight in weighted_tags if tag in tags), None)
        if matched is None:
            continue
        entries.append({"mod_id": row["id"], "side": row["side"], "item_level": row["item_level"],
                        "roll_min": int(roll[1]), "roll_max": int(roll[2]),
                        "matched_tag": matched[0], "raw_weight": matched[1]})
    if not entries:
        return None
    return {"base_reference": base["reference"], "rows": entries,
            "scope": "unmodified_verified_base_tags"}


def overlaps_query(row, bounds, item_level_max):
    return not ("min" in bounds and row["roll_max"] < bounds["min"]
                or "max" in bounds and row["roll_min"] > bounds["max"]
                or item_level_max is not None and row["item_level"] > item_level_max)


def generation_evidence(matcher, realm, base, stat_bounds, item_filters):
    if not base:
        return []
    db = matcher.db
    if realm == "en":
        base_en = base
    else:
        names = db.execute(
            "SELECT DISTINCT en FROM paired_entities WHERE kind='base' AND tw=?",
            (base,),
        ).fetchall()
        if len(names) != 1:
            return []
        base_en = names[0][0]
    item_level_max = item_filters.get("misc_filters", {}).get("filters", {}).get("ilvl", {}).get("max")
    evidence = []
    for stat_id, bounds in sorted(stat_bounds.items()):
        prefix, _, suffix = stat_id.partition(".")
        if prefix not in ("explicit", "fractured"):
            continue
        normal_id = "explicit." + suffix
        if prefix == "fractured":
            same_wording = db.execute("""
                SELECT 1 FROM stats a JOIN stats b ON b.realm=a.realm AND b.text=a.text
                WHERE a.realm=? AND a.id=? AND b.id=?
            """, (realm, stat_id, normal_id)).fetchone()
            if not same_wording:
                continue
        candidates = [row for row in matcher.tier_sources(normal_id,base_en) if row["source"]=="ModExplicit"]
        matching = [row for row in candidates if overlaps_query(row, bounds, item_level_max)]
        record = {
            "trade_stat_id":stat_id, "natural_stat_id":normal_id, "base_en":base_en,
            "reviewed_natural_candidates":len(candidates),
            "overlapping_candidates":matching, "item_level_cap":item_level_max,
            "scope":"natural_pool_evidence_only",
        }
        if normal_id == ALL_ATTRIBUTES and (pool := all_attribute_base_pool(db, base_en)):
            pool["overlapping_positive_weight_mod_ids"] = [
                row["mod_id"] for row in pool["rows"]
                if row["raw_weight"] > 0 and overlaps_query(row, bounds, item_level_max)
            ]
            record["verified_tag_pool"] = pool
        evidence.append(record)
    return evidence
