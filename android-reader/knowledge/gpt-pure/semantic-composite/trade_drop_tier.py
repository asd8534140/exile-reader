"""Attach documented core-drop tier constraints without changing a trade query."""

from trade_item_bounds import UNIDENTIFIED_TIER

PATCH_NOTES = "https://www.pathofexile.com/forum/view-thread/4013680"
CORE_DROP_MINIMUMS = {"Steel Ring": 3, "Stygian Vise": 5}


def drop_tier_evidence(db, realm, base, filters):
    tiers = filters.get("misc_filters", {}).get("filters", {}).get(UNIDENTIFIED_TIER)
    if not base or not tiers:
        return None
    if realm == "tw":
        matches = db.execute("SELECT DISTINCT en FROM paired_entities WHERE kind='base' AND tw=?", (base,)).fetchall()
        if len(matches) != 1:
            return None
        base_en = matches[0][0]
    else:
        base_en = base
    minimum = CORE_DROP_MINIMUMS.get(base_en)
    if minimum is None:
        return None
    valid_tiers = [tier for tier in range(minimum, 6) if tiers.get("min", 2) <= tier <= tiers.get("max", 5)]
    return {
        "base_en": base_en, "scope": "core_magic_and_rare_drops",
        "minimum": minimum, "requested_tier_bounds": tiers.copy(),
        "overlapping_documented_tiers": valid_tiers, "reference": PATCH_NOTES,
    }
