"""Describe scoped legacy-influence candidates while their trade encoding is unverified."""
from match import BLOCK_SEPARATORS, affixes


def parse_influence_candidates(phrase, db, realm):
    candidates, remaining = [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        wording = affixes.clean(part).removesuffix("。")
        if not any(marker in wording for marker in ("勢力", "底材", "底子", "influence")):
            remaining.append(part)
            continue
        rows = db.execute("""
            SELECT id,text FROM stats
            WHERE realm=? AND id GLOB 'pseudo.pseudo_has_*_influence'
              AND (lower(text)=? OR EXISTS (
                SELECT 1 FROM terms WHERE target=stats.id AND lower(alias)=?
              ))
            ORDER BY id
        """, (realm, wording, wording)).fetchall()
        if not rows:
            remaining.append(part)
            continue
        candidates.extend({
            "term": part.strip(), "wording": label, "official_id": stat_id,
            "domain": "item_influence", "trade_encoding": "unverified",
            "match": "official_wording" if affixes.clean(label) == wording else "legacy_alias_candidate",
        } for stat_id, label in rows)
    return ("、".join(p for p in remaining if p.strip()) if candidates else phrase), candidates
