"""Resolve complete official unique names and reviewed item filter options."""
import json

from match import BLOCK_SEPARATORS, affixes

CORRUPTION = {
    "已腐化": "true", "已瓦": "true", "已汙染": "true", "已污染": "true", "corrupted": "true",
    "未腐化": "false", "未瓦": "false", "沒瓦": "false", "未汙染": "false", "未污染": "false", "uncorrupted": "false",
}
TWICE_CORRUPTED = {
    "雙重腐化": "true", "雙重汙染": "true", "twice corrupted": "true", "double corrupted": "true",
    "未雙重腐化": "false", "not twice corrupted": "false", "not double corrupted": "false",
}
FRACTURED_ITEM = {
    "破裂之物": "true", "fractured item": "true",
    "未破裂": "false", "non-fractured item": "false",
}
RARITY = {
    "稀有裝備": "rare", "稀有物品": "rare", "rare item": "rare",
    "魔法裝備": "magic", "魔法物品": "magic", "magic item": "magic",
    "非傳奇": "nonunique", "非傳奇道具": "nonunique", "non-unique": "nonunique",
}
IDENTIFICATION = {"已鑑定": "true", "identified": "true", "未鑑定": "false", "unidentified": "false"}
CRAFTED_STATUS = {
    "已工藝": "true", "已上工藝": "true", "crafted": "true",
    "未工藝": "false", "未上工藝": "false", "uncrafted": "false",
}
SYNTHESISED_STATUS = {
    "追憶之物": "true", "追憶物品": "true", "synthesised item": "true", "synthesized item": "true",
    "非追憶物品": "false", "非追憶之物": "false", "non-synthesised item": "false", "non-synthesized item": "false",
}
MIRRORED_STATUS = {
    "已複製": "true", "mirrored": "true",
    "未複製": "false", "not mirrored": "false", "unmirrored": "false",
}
SPLIT_STATUS = {
    "已分化": "true", "分化": "true", "split item": "true",
    "未分化": "false", "unsplit item": "false", "not split": "false",
}
EXARCH_STATUS = {
    "灼烙總督物品": "true", "searing exarch item": "true",
    "非灼烙總督物品": "false", "not a searing exarch item": "false",
}
EATER_STATUS = {
    "吞噬天地物品": "true", "eater of worlds item": "true",
    "非吞噬天地物品": "false", "not an eater of worlds item": "false",
}
FOULBORN = {"穢生": "true", "foulborn": "true", "非穢生": "false", "not foulborn": "false"}
VESTIGIAL = {"殘存": "true", "vestigial": "true", "非殘存": "false", "not vestigial": "false"}
ITEM_ENUMS = (
    ("misc_filters", "corrupted", CORRUPTION),
    ("misc_filters", "twice_corrupted", TWICE_CORRUPTED),
    ("misc_filters", "fractured_item", FRACTURED_ITEM),
    ("type_filters", "rarity", RARITY),
    ("misc_filters", "identified", IDENTIFICATION),
    ("misc_filters", "crafted", CRAFTED_STATUS),
    ("misc_filters", "synthesised_item", SYNTHESISED_STATUS),
    ("misc_filters", "mirrored", MIRRORED_STATUS),
    ("misc_filters", "split", SPLIT_STATUS),
    ("misc_filters", "searing_item", EXARCH_STATUS),
    ("misc_filters", "tangled_item", EATER_STATUS),
    ("misc_filters", "mutated", FOULBORN),
    ("misc_filters", "vestigial", VESTIGIAL),
)


def supports_item_option(db, realm, section, field, value):
    row = db.execute(
        "SELECT data FROM trade_filters WHERE realm=? AND section=? AND id=?",
        (realm, section, field),
    ).fetchone()
    return bool(row and any(entry["id"] == value for entry in json.loads(row[0])["option"]["options"]))


def parse_trade_identity(phrase, db, realm):
    remaining, names, flags, reasons = [], [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        label = affixes.clean(part).removesuffix("。")
        if not label:
            continue
        option = next(((section,field,aliases[label]) for section,field,aliases in ITEM_ENUMS
                       if label in aliases), None)
        if option:
            section,field,value = option
            if supports_item_option(db, realm, section, field, value):
                flags.append({"term":part.strip(),"option":value,"section":section,"field":field})
            else:
                reasons.append(f"「{part.strip()}」缺少經核對的目標服選項")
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
    for _,field,_ in ITEM_ENUMS:
        if len({flag["option"] for flag in flags if flag["field"]==field})>1:
            reasons.append(f"「{field}」的物品狀態互相衝突")
    if names and any(flag["field"] == "rarity" for flag in flags):
        reasons.append("正式傳奇名稱與魔法或稀有裝備條件互相衝突")
    if any(f["field"] == "twice_corrupted" and f["option"] == "true" for f in flags) and any(
        f["field"] == "corrupted" and f["option"] == "false" for f in flags
    ):
        reasons.append("雙重腐化與未腐化互相衝突")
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


def unique_usage_context(db, name, realm):
    if not db.execute(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='unique_usage_profile'"
    ).fetchone():
        return None
    row = db.execute(
        "SELECT data FROM unique_usage_profile WHERE json_extract(data, ?) = ?",
        ("$." + realm, name),
    ).fetchone()
    if not row:
        return None
    return json.loads(row[0]) | {"scope": "versioned_item_reference", "separate_from_item_filters": True}
