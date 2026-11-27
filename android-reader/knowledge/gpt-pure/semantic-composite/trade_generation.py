"""Attach existing natural generation evidence to a trade request, without changing filters."""
import json
import re


ALL_ATTRIBUTES = "explicit.stat_1379411836"
ALL_ATTRIBUTES_ROLL = re.compile(r"\+\((\d+)-(\d+)\) to all Attributes")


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
