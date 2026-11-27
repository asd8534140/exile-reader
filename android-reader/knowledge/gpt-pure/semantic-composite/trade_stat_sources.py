"""Resolve a locally scoped source on reviewed numeric official wordings."""
import re

from match import BLOCK_SEPARATORS, affixes

SOURCE_PREFIX = re.compile(
    r"(?P<source>破裂詞綴|工藝詞綴|顯性詞綴|fractured affix|crafted affix|explicit affix)"
    r"(?:\s*:\s*|\s+)(?P<wording>.+)"
)
SOURCE_CODES = {
    "破裂詞綴": "fractured", "fractured affix": "fractured",
    "工藝詞綴": "crafted", "crafted affix": "crafted",
    "顯性詞綴": "explicit", "explicit affix": "explicit",
}
REVIEWED_FRACTURED_CRAFTED = frozenset(("stat_3299347043", "stat_1509134228", "stat_681332047"))
REVIEWED_BY_SOURCE = {
    "fractured": REVIEWED_FRACTURED_CRAFTED,
    "crafted": REVIEWED_FRACTURED_CRAFTED,
    "explicit": frozenset(("stat_1379411836",)),
}
PARTIAL_LOCK = re.compile(
    r"(?:鎖(?P<count>[12一二兩])條?(?P<side>前綴|後綴)|"
    r"(?P<tw_count>[12一二兩])\s*條\s*(?P<tw_side>前綴|後綴)詞綴無法被變更|"
    r"(?P<en_count>[12])\s+(?P<en_side>Prefix|Suffix) Modifiers? cannot be changed)"
    r"(?:\s*(?P<comparison>以上|以下|or more|or less))?", re.I
)
LOCK_STATS = {
    "前綴": "crafted.stat_181387736", "prefix": "crafted.stat_181387736",
    "後綴": "crafted.stat_2390914662", "suffix": "crafted.stat_2390914662",
}
LOCK_COUNTS = {"1": 1, "一": 1, "2": 2, "二": 2, "兩": 2}
ALL_LOCK_STATS = {
    "crafted.stat_181387736": "crafted.stat_2879723104",
    "crafted.stat_2390914662": "crafted.stat_3464137628",
}
LOCK_OPERATORS = {"以上": "min", "以下": "max", "or more": "min", "or less": "max"}


def partial_lock_condition(wording, original, matcher):
    lock = PARTIAL_LOCK.fullmatch(wording)
    if not lock:
        return None
    side = lock["side"] or lock["tw_side"] or lock["en_side"].lower()
    count = lock["count"] or lock["tw_count"] or lock["en_count"]
    stat_id = LOCK_STATS[side]
    official = matcher.db.execute(
        "SELECT text FROM stats WHERE realm=? AND id=?", (matcher.realm, stat_id)
    ).fetchone()
    if not official or official[0].count("#") != 1:
        return None
    comparison = lock["comparison"]
    choices = []
    if comparison:
        choices.append({"id": stat_id, "text": official[0]})
        full_id = ALL_LOCK_STATS[stat_id]
        full = matcher.db.execute(
            "SELECT text FROM stats WHERE realm=? AND id=?", (matcher.realm, full_id)
        ).fetchone()
        if full:
            choices.append({"id": full_id, "text": full[0]})
        if LOCK_OPERATORS[comparison.lower()] == "max":
            choices.append({"source": "none", "meaning": "未上部分鎖綴工藝"})
    return {
        "concept": "partial_metamod_lock", "term": original.strip(), "source": "crafted",
        "domain": "official_numeric", "operator": LOCK_OPERATORS[comparison.lower()] if comparison else "exact",
        "value": LOCK_COUNTS[count], "unit": None, "official_ids": [stat_id],
        "official_template": official[0], "choices": choices,
    }


def parse_sourced_stats(phrase, matcher):
    remaining, sourced, reasons = [], [], []
    for part in BLOCK_SEPARATORS.split(phrase):
        text = affixes.clean(part).removesuffix("。")
        match = SOURCE_PREFIX.fullmatch(text)
        if not match or SOURCE_CODES[match["source"]] == "crafted":
            lock = partial_lock_condition(match["wording"] if match else text, part, matcher)
            if lock:
                sourced.append(lock)
                continue
        if match is None:
            if part.strip():
                remaining.append(part)
            continue
        source = SOURCE_CODES[match["source"]]
        condition = matcher.numeric_official_condition(match["wording"])
        if not condition or condition["domain"] != "official_numeric":
            reasons.append(f"「{part.strip()}」的完整詞綴模板待核對")
            continue
        ids = [key for key in condition["official_ids"] if key.startswith(source+".")]
        if len(ids) != 1 or ids[0].partition(".")[2] not in REVIEWED_BY_SOURCE[source]:
            reasons.append(f"「{part.strip()}」缺少經核對的單一來源 ID")
            continue
        if source == "explicit" and (type(condition["value"]) is not int or condition["value"] <= 0):
            reasons.append(f"「{part.strip()}」的顯性全能力數值須為正整數")
            continue
        sourced.append(condition | {
            "term": part.strip(), "source": source, "official_ids": ids,
        })
    if not sourced and not reasons:
        return phrase, sourced, reasons
    return "、".join(remaining), sourced, reasons
