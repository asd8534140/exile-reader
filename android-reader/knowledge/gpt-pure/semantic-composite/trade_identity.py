"""Resolve complete official unique names and explicit corruption state."""
import json

from match import BLOCK_SEPARATORS, affixes

CORRUPTION = {
    "已腐化": "true", "已汙染": "true", "已污染": "true", "corrupted": "true",
    "未腐化": "false", "未汙染": "false", "未污染": "false", "uncorrupted": "false",
}


def parse_trade_identity(phrase, db, realm):
    remaining, names, flags, reasons = [], [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        label = affixes.clean(part).removesuffix("。")
        if not label:
            continue
        option = CORRUPTION.get(label)
        if option is not None:
            row = db.execute(
                "SELECT data FROM trade_filters WHERE realm=? AND section='misc_filters' AND id='corrupted'",
                (realm,),
            ).fetchone()
            options = json.loads(row[0])["option"]["options"] if row else []
            if any(entry["id"] == option for entry in options):
                flags.append({"term": part.strip(), "option": option})
            else:
                reasons.append("目標服尚無經核對的腐化狀態選項")
            continue
        items = db.execute(
            "SELECT DISTINCT name,base,discriminator FROM items WHERE realm=? AND kind='unique' "
            "AND lower(name)=? ORDER BY name,base,discriminator",
            (realm, label),
        ).fetchall()
        if items:
            names.extend(dict(item) for item in items)
        else:
            remaining.append(part)
    names = list({tuple(name.values()): name for name in names}.values())
    if len(names)>1 or any(n["discriminator"] for n in names):
        reasons.append("正式傳奇名稱對應多種基底或版本")
    if len({flag["option"] for flag in flags})>1:
        reasons.append("腐化與未腐化條件互相衝突")
    if not names and not flags and not reasons:
        return phrase, names, flags, reasons
    return "、".join(remaining), names, flags, reasons


def unique_build_context(db, name, realm):
    """Return verified character-level context for a fully identified item."""
    if not db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='unique_avoidance_profile'"
    ).fetchone():
        return None
    row = db.execute(
        "SELECT data FROM unique_avoidance_profile WHERE json_extract(data, ?) = ?",
        ("$." + realm, name),
    ).fetchone()
    if row is None:
        return None
    return json.loads(row[0]) | {"scope": "character_modifier", "separate_from_item_filters": True}
