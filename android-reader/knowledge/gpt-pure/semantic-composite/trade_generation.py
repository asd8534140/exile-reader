"""Attach existing natural generation evidence to a trade request, without changing filters."""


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
        matching = []
        for row in candidates:
            if ("min" in bounds and row["roll_max"]<bounds["min"]
                or "max" in bounds and row["roll_min"]>bounds["max"]
                or item_level_max is not None and row["item_level"]>item_level_max):
                continue
            matching.append(row)
        evidence.append({
            "trade_stat_id":stat_id, "natural_stat_id":normal_id, "base_en":base_en,
            "reviewed_natural_candidates":len(candidates),
            "overlapping_candidates":matching, "item_level_cap":item_level_max,
            "scope":"natural_pool_evidence_only",
        })
    return evidence
